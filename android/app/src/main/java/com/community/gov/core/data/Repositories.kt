package com.community.gov.core.data

import com.community.gov.core.model.TodoItem
import com.community.gov.core.model.TodoTone
import com.community.gov.core.network.ApiResult
import com.community.gov.core.network.notify.NotificationDto
import com.community.gov.core.network.notify.NotifyApi
import com.community.gov.core.session.SessionStore
import com.community.gov.core.util.TimeText

interface InboxRepository {
    fun todos(): List<TodoItem>

    val todosState: Loadable<List<TodoItem>>

    /** 未读提醒数（顶部概览用）；样例模式固定给样例待办里的未读数。 */
    val unreadState: Loadable<Int>

    /** true 表示待办来自真实后端（可已读闭环），页面据此决定是否显示「全部已读」等操作。 */
    val isRemote: Boolean get() = false

    fun reload()

    suspend fun markRead(id: String): ApiResult<Unit>

    suspend fun markAllRead(): ApiResult<Unit>
}

class FakeInboxRepository : InboxRepository {
    private val items = listOf(
        TodoItem("T-01", "第3小组 2 户水费逾期未缴", "逾期 5 天 · 系统站内提醒", "今天 09:20", TodoTone.DANGER, "utility_staff"),
        TodoItem("T-02", "3 条巡查记录待整改", "隐患等级：中 · 待整改", "昨天 18:05", TodoTone.WARNING, "inspection"),
        TodoItem("T-03", "本月水电账单待会计确认", "共 46 户 · 待确认 12 户", "今天 08:10", TodoTone.INFO, "utility_staff"),
        TodoItem("T-04", "租金订单 1 笔待缴费", "沿街商铺 B-07 · 本月", "昨天 11:30", TodoTone.INFO, "rent"),
    )

    override val todosState: Loadable<List<TodoItem>> = Loadable(items)
    override val unreadState: Loadable<Int> = Loadable(3)

    override fun todos(): List<TodoItem> = items

    override fun reload() = Unit

    override suspend fun markRead(id: String): ApiResult<Unit> = ApiResult.Ok(Unit)

    override suspend fun markAllRead(): ApiResult<Unit> = ApiResult.Ok(Unit)
}

/**
 * 真实后端模式：站内提醒接口（清单 §8.6）。字段结构清单未给出，DTO 全字段带默认值，
 * 缺失只影响展示不影响解析。
 */
class RemoteInboxRepository(
    private val api: NotifyApi,
    private val session: SessionStore,
) : InboxRepository {
    override val isRemote = true

    override val todosState: Loadable<List<TodoItem>> = Loadable(emptyList()) {
        when (val page = api.list()) {
            is ApiResult.Ok -> {
                val role = roleCode()
                ApiResult.Ok(page.data.items.map { it.toTodo(role) })
            }
            is ApiResult.Err -> page
            is ApiResult.Net -> page
        }
    }

    override val unreadState: Loadable<Int> = Loadable(0) { api.unreadCount() }

    private fun roleCode(): String = session.account?.currentRole?.code ?: ""

    override fun todos(): List<TodoItem> = todosState.data

    override fun reload() {
        todosState.reload()
        unreadState.reload()
    }

    override suspend fun markRead(id: String): ApiResult<Unit> {
        val result = api.markRead(id)
        if (result is ApiResult.Ok) refreshQuietly()
        return result
    }

    override suspend fun markAllRead(): ApiResult<Unit> {
        val result = api.markAllRead()
        if (result is ApiResult.Ok) refreshQuietly()
        return result
    }

    private suspend fun refreshQuietly() {
        todosState.refresh()
        unreadState.refresh()
    }

    /** 待办类提醒不带业务类型，只能按收件人角色推断所属模块。 */
    private fun moduleOfRole(role: String): String = when (role) {
        "TEAM_MEMBER" -> "patrol"
        "PATROL" -> "inspection"
        "COLLECTOR" -> "collection"
        "RESIDENT" -> "utility_resident"
        "TENANT" -> "rent"
        else -> "utility_staff"
    }

    private fun NotificationDto.toTodo(role: String): TodoItem {
        val tone = when (type.uppercase()) {
            "BILL_OVERDUE" -> TodoTone.DANGER
            "BILL_CONFIRMED" -> TodoTone.WARNING
            else -> TodoTone.INFO
        }
        val biz = bizType.uppercase()
        val module = when {
            biz.contains("RENT") -> "rent"
            biz.contains("PATROL") || biz.contains("HAZARD") -> "inspection"
            biz.contains("COLLECTION") -> "collection"
            else -> moduleOfRole(role)
        }
        return TodoItem(
            id = id,
            title = title.ifBlank { "站内提醒" },
            detail = text,
            timeText = TimeText.iso(createdAt),
            tone = tone,
            moduleKey = module,
            read = readFlag,
        )
    }
}
