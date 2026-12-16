package com.community.gov.feature.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.community.gov.app.AppContainer
import com.community.gov.core.model.AgentTodo
import com.community.gov.core.model.Modules
import com.community.gov.core.model.TodoTone
import com.community.gov.core.network.ApiResult
import com.community.gov.core.network.errorMessage
import com.community.gov.ui.components.EmptyState
import com.community.gov.ui.components.ErrorBlock
import com.community.gov.ui.components.LoadableBlock
import com.community.gov.ui.components.LoadingBlock
import com.community.gov.ui.components.SectionCard
import com.community.gov.ui.components.SoftHint
import com.community.gov.ui.components.StatusChip
import com.community.gov.ui.theme.GovBlue
import com.community.gov.ui.theme.TextSecondary
import com.community.gov.ui.theme.TextTertiary
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InboxScreen(onOpenModule: (String) -> Unit) {
    val inbox = AppContainer.inbox
    val agent = AppContainer.agent
    val scope = rememberCoroutineScope()
    val unreadCount = inbox.unreadState.data
    var hint by remember { mutableStateOf<String?>(null) }
    // 0.7.9 修 A-18：「全部已读」加忙碌态，避免连点重复提交。
    var bulkBusy by remember { mutableStateOf(false) }

    var todos by remember { mutableStateOf<List<AgentTodo>>(emptyList()) }
    var todosLoading by remember { mutableStateOf(false) }
    var todosError by remember { mutableStateOf<String?>(null) }
    var todosAttempt by remember { mutableIntStateOf(0) }
    var opened by remember { mutableStateOf<AgentTodo?>(null) }
    var detailEventCount by remember { mutableStateOf(0) }
    var acking by remember { mutableStateOf(false) }

    LaunchedEffect(inbox.isRemote, todosAttempt) {
        if (!inbox.isRemote) return@LaunchedEffect
        todosLoading = true
        todosError = null
        when (val result = agent.todos()) {
            is ApiResult.Ok -> {
                todos = result.data
                detailEventCount = 0
            }
            is ApiResult.Err -> todosError = result.errorMessage
            is ApiResult.Net -> todosError = result.errorMessage
        }
        todosLoading = false
    }

    // 详情要带轨迹，所以点开时再取一次 GET /agent/todos/{id}。
    LaunchedEffect(opened?.id) {
        val current = opened ?: return@LaunchedEffect
        detailEventCount = current.events.size
        when (val result = agent.todo(current.id)) {
            is ApiResult.Ok -> {
                opened = result.data
                todos = todos.map { if (it.id == result.data.id) result.data else it }
                detailEventCount = result.data.events.size
            }
            is ApiResult.Err -> hint = "待办轨迹加载失败：" + result.errorMessage
            is ApiResult.Net -> hint = "待办轨迹加载失败：" + result.errorMessage
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
    ) {
        Text("待办与提醒", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(4.dp))
        Text(
            "账单确认、逾期、缴费成功等站内提醒统一收口，不依赖短信与微信",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
        )
        if (inbox.isRemote) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("未读 $unreadCount 条", style = MaterialTheme.typography.bodySmall, color = TextTertiary)
                TextButton(
                    onClick = {
                        if (bulkBusy) return@TextButton
                        bulkBusy = true
                        scope.launch {
                            hint = when (val result = inbox.markAllRead()) {
                                is ApiResult.Ok -> "已把全部提醒标记为已读。"
                                is ApiResult.Err -> result.errorMessage
                                is ApiResult.Net -> result.errorMessage
                            }
                            bulkBusy = false
                        }
                    },
                    enabled = unreadCount > 0 && !bulkBusy,
                ) { Text("全部已读") }
            }
        } else {
            Spacer(Modifier.height(10.dp))
        }
        hint?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            Spacer(Modifier.height(8.dp))
        }
        LoadableBlock(
            load = inbox.todosState,
            emptyText = if (inbox.isRemote) "暂无站内提醒：账单确认、逾期与缴费成功提醒会出现在这里。" else "有新的账单或整改任务时会出现在这里",
            isEmpty = { it.isEmpty() },
        ) { todos ->
            todos.forEach { todo ->
                SectionCard(modifier = Modifier.padding(bottom = 10.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                scope.launch { if (inbox.isRemote && !todo.read) inbox.markRead(todo.id) }
                                onOpenModule(todo.moduleKey)
                            },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(todo.title, style = MaterialTheme.typography.titleSmall)
                            Spacer(Modifier.height(3.dp))
                            Text(
                                todo.detail.ifBlank { "（后端未返回提醒正文）" },
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            StatusChip(
                                text = when (todo.tone) {
                                    TodoTone.DANGER -> "紧急"
                                    TodoTone.WARNING -> "待办"
                                    TodoTone.INFO -> "提醒"
                                },
                                tone = todo.tone,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(todo.timeText, style = MaterialTheme.typography.bodySmall, color = TextTertiary)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "所属模块：${Modules.byKey(todo.moduleKey)?.title ?: todo.moduleKey}" + if (todo.read) "" else " · 未读",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextTertiary,
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        SoftHint(
            if (inbox.isRemote) "真实后端模式：数据来自 /api/v1/notifications，点击提醒会标为已读并跳到对应模块。"
            else "待办当前由本地样例生成；接入后端后按角色与权限过滤，并支持已读/处理闭环。",
        )

        if (inbox.isRemote) {
            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("业务待办", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "账单待确认、逾期、隐患与联防异常按责任人推送，处理完仍需回业务页闭环",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextTertiary,
                    )
                }
                TextButton(onClick = { todosAttempt += 1 }, enabled = !todosLoading) {
                    Text(if (todosLoading) "刷新中…" else "刷新")
                }
            }
            Spacer(Modifier.height(8.dp))
            val error = todosError
            when {
                todosLoading && todos.isEmpty() -> LoadingBlock(text = "正在加载业务待办…")
                error != null -> ErrorBlock(message = error, onRetry = { todosAttempt += 1 })
                todos.isEmpty() -> {
                    EmptyState(
                        icon = Icons.Outlined.NotificationsNone,
                        title = "暂无业务待办",
                        description = "账单、租金、隐患与联防异常到达阈值后，智能体会按责任人建待办。",
                    )
                }
                else -> todos.forEach { todo ->
                    AgentTodoCard(todo = todo, onClick = { opened = todo })
                }
            }
            Spacer(Modifier.height(6.dp))
            SoftHint("数据来自 /api/v1/agent/todos：智能体只建待办并跟踪轨迹，改账单、整改隐患仍走原业务接口，待办不直接改业务状态。")
        }
        Spacer(Modifier.height(20.dp))
    }

    opened?.let { todo ->
        ModalBottomSheet(
            onDismissRequest = { opened = null },
            sheetState = rememberModalBottomSheetState(),
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 28.dp)) {
                Text(todo.title, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(todo.content.ifBlank { "（后端未返回待办正文）" }, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                Spacer(Modifier.height(10.dp))
                DetailLine("待办编号", todo.no.ifBlank { todo.id })
                DetailLine("来源", sourceText(todo.sourceType) + if (todo.sourceNo.isNotBlank()) " · " + todo.sourceNo else "")
                DetailLine("优先级", priorityText(todo.priority))
                DetailLine("状态", statusText(todo.status) + if (todo.areaText.isNotBlank()) " · 片区 " + todo.areaText else "")
                DetailLine("到期", todo.dueText)

                Spacer(Modifier.height(10.dp))
                Text("处理轨迹（" + detailEventCount + " 条）", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                if (todo.events.isEmpty()) {
                    Text("暂无轨迹：领取处理后这里会出现操作记录。", style = MaterialTheme.typography.bodySmall, color = TextTertiary)
                } else {
                    todo.events.forEach { event ->
                        Text(
                            "· " + TimeTextOf(event.atText) + " " + eventText(event.action) +
                                (if (event.operator.isNotBlank()) " · " + event.operator else "") +
                                (if (event.note.isNotBlank()) " · " + event.note else ""),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                        Spacer(Modifier.height(4.dp))
                    }
                }

                Spacer(Modifier.height(14.dp))
                if (todo.status == "PENDING") {
                    Button(
                        onClick = {
                            if (!acking) {
                                acking = true
                                scope.launch {
                                    hint = when (val result = agent.ackTodo(todo.id)) {
                                        is ApiResult.Ok -> "已领取该待办，状态变为处理中。"
                                        is ApiResult.Err -> "领取失败：" + result.errorMessage
                                        is ApiResult.Net -> "领取失败：" + result.errorMessage
                                    }
                                    acking = false
                                    opened = null
                                    todosAttempt += 1
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(46.dp),
                        enabled = !acking,
                        colors = ButtonDefaults.buttonColors(containerColor = GovBlue),
                    ) { Text(if (acking) "提交中…" else "领取处理") }
                } else {
                    SoftHint("该待办已" + statusText(todo.status) + "：业务闭环仍回到对应模块完成。")
                }
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun AgentTodoCard(todo: AgentTodo, onClick: () -> Unit) {
    SectionCard(modifier = Modifier.padding(bottom = 10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(todo.title, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(3.dp))
                Text(
                    todo.content.ifBlank { "（后端未返回待办正文）" },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
            Spacer(Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                StatusChip(text = priorityText(todo.priority), tone = priorityTone(todo.priority))
                Spacer(Modifier.height(4.dp))
                Text(statusText(todo.status), style = MaterialTheme.typography.bodySmall, color = TextTertiary)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            sourceText(todo.sourceType) + " · 到期 " + todo.dueText +
                if (todo.escalateLevel > 0) " · 已升级 " + todo.escalateLevel + " 级" else "",
            style = MaterialTheme.typography.bodySmall,
            color = TextTertiary,
        )
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = TextTertiary, modifier = Modifier.width(72.dp))
        Text(value.ifBlank { "—" }, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
    }
}

private fun TimeTextOf(raw: String): String = raw.ifBlank { "—" }

private fun priorityText(priority: String): String = when (priority) {
    "HIGH" -> "高优先"
    "LOW" -> "低优先"
    else -> "一般"
}

private fun priorityTone(priority: String): TodoTone = when (priority) {
    "HIGH" -> TodoTone.DANGER
    "LOW" -> TodoTone.INFO
    else -> TodoTone.WARNING
}

private fun sourceText(sourceType: String): String = when (sourceType) {
    "UTILITY_BILL" -> "水电账单"
    "RENT_PLAN" -> "租金计划"
    "PATROL_HAZARD" -> "巡查隐患"
    "TEAM_INCIDENT" -> "联防异常"
    "TEAM_CHECKIN" -> "联防签到"
    "REVIEW_FINDING" -> "账单核对问题"
    else -> sourceType.ifBlank { "其他来源" }
}

internal fun statusText(status: String): String = when (status) {
    "PENDING" -> "待处理"
    "PROCESSING" -> "处理中"
    "DONE" -> "已完成"
    "IGNORED" -> "已忽略"
    "EXPIRED" -> "已过期"
    else -> status
}

private fun eventText(action: String): String = when (action) {
    "CREATE" -> "生成待办"
    "ACK" -> "领取处理"
    "IGNORE" -> "忽略待办"
    "DONE" -> "业务已完成"
    "CLOSE" -> "业务已闭环"
    "ESCALATE" -> "升级"
    else -> action
}
