package com.community.gov.core.network.notify

import com.community.gov.core.network.ApiClient
import com.community.gov.core.network.ApiResult
import com.community.gov.core.network.PageDto
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * 站内提醒（接口清单 v1.7 §8.6）。
 *
 * v1.7 给出了完整报文：{id,type,title,content,body,is_read,biz_type,biz_id,read_at,created_at}，
 * 其中 body 与 content 完全等价（Android 取 body）、is_read 等价于 read_at != null。
 * 字段仍带默认值并兼容旧的 read 写法，缺字段只影响展示，不会解析失败。
 */
@Serializable
data class NotificationDto(
    val id: String = "",
    val type: String = "",
    val title: String = "",
    val body: String = "",
    val content: String = "",
    @SerialName("biz_type") val bizType: String = "",
    @SerialName("biz_id") val bizId: String = "",
    @SerialName("is_read") val isRead: Boolean = false,
    val read: Boolean = false,
    @SerialName("read_at") val readAt: String? = null,
    @SerialName("created_at") val createdAt: String = "",
    @SerialName("jump_route") val jumpRoute: String = "",
) {
    val readFlag: Boolean get() = isRead || read || !readAt.isNullOrBlank()
    val text: String get() = body.ifBlank { content }
}

class NotifyApi(private val api: ApiClient) {

    suspend fun list(unreadOnly: Boolean = false, page: Int = 1, size: Int = 20): ApiResult<PageDto<NotificationDto>> =
        api.pageJson(
            "api/v1/notifications",
            mapOf("page" to page.toString(), "size" to size.toString(), "unread_only" to unreadOnly.toString()),
            NotificationDto.serializer(),
        )

    /** 未读数量：可能是 {count:3}、{unread:3} 或直接一个数字，这里按 JsonObject 容错取值。 */
    suspend fun unreadCount(): ApiResult<Int> = when (val result = api.getJson("api/v1/notifications/unread-count", serializer = JsonObject.serializer())) {
        is ApiResult.Ok -> ApiResult.Ok(countOf(result.data))
        is ApiResult.Err -> result
        is ApiResult.Net -> result
    }

    suspend fun markRead(id: String): ApiResult<Unit> = api.patchUnit("api/v1/notifications/" + id + "/read")

    suspend fun markAllRead(): ApiResult<Unit> = api.postUnit("api/v1/notifications/read-all", idempotent = false)

    private fun countOf(data: JsonObject): Int {
        for (key in listOf("count", "unread", "unread_count", "unreadCount", "total")) {
            val value = data[key]
            if (value is JsonPrimitive) {
                val text = value.content
                if (text.toIntOrNull() != null) return text.toInt()
            }
        }
        return 0
    }
}
