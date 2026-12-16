package com.community.gov.core.network

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/** 统一响应体：{code,message,data,request_id}；code == 0 为成功。 */
@Serializable
data class ApiEnvelope<T>(
    val code: Int = 0,
    val message: String = "ok",
    val data: T? = null,
    @SerialName("request_id") val requestId: String? = null,
)

@Serializable
data class LoginRequest(
    val username: String,
    val password: String,
    val device: String = "android",
)

@Serializable
data class RefreshRequest(
    @SerialName("refresh_token") val refreshToken: String,
)

@Serializable
data class TokenPair(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("token_type") val tokenType: String = "Bearer",
    @SerialName("expires_in") val expiresIn: Int = 21600,
)

@Serializable
data class DataScope(
    val areas: List<String> = emptyList(),
    val items: List<String> = emptyList(),
    val groups: List<String> = emptyList(),
)

@Serializable
data class UserDto(
    val id: String,
    val username: String,
    @SerialName("real_name") val realName: String = "",
    val roles: List<String> = emptyList(),
    val permissions: List<String> = emptyList(),
    @SerialName("data_scope") val dataScope: DataScope = DataScope(),
) {
    val displayName: String get() = realName.ifBlank { username }
}

@Serializable
data class LoginData(
    @SerialName("access_token") val accessToken: String,
    @SerialName("refresh_token") val refreshToken: String,
    @SerialName("token_type") val tokenType: String = "Bearer",
    @SerialName("expires_in") val expiresIn: Int = 21600,
    val user: UserDto,
)

@Serializable
data class LogoutRequest(
    @SerialName("refresh_token") val refreshToken: String,
)

@Serializable
data class PasswordChangeRequest(
    @SerialName("old_password") val oldPassword: String,
    @SerialName("new_password") val newPassword: String,
)

@Serializable
data class DictEntry(
    val code: String,
    val label: String,
    val sort: Int = 0,
)

@Serializable
data class DictsDto(
    val role: List<DictEntry> = emptyList(),
    @SerialName("user_status") val userStatus: List<DictEntry> = emptyList(),
    val device: List<DictEntry> = emptyList(),
)

@Serializable
data class FileDto(
    val id: String,
    @SerialName("original_name") val originalName: String = "",
    @SerialName("content_type") val contentType: String = "",
    val size: Long = 0,
    val sha256: String = "",
    @SerialName("biz_type") val bizType: String? = null,
    @SerialName("biz_id") val bizId: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

@Serializable
data class FileUrlDto(
    val url: String,
    @SerialName("expires_in") val expiresIn: Int = 300,
)

/** 42201 参数校验失败时 data 为 [{field,message}]。 */
@Serializable
data class FieldError(
    val field: String = "",
    val message: String = "",
)

/** 40103 登录失败过多时 data 携带 retry_after。 */
@Serializable
data class RetryAfterData(
    @SerialName("retry_after") val retryAfter: Int = 0,
)

@Serializable
data class ErrorPayload(
    val errors: List<FieldError> = emptyList(),
    val raw: JsonElement? = null,
)
/** 统一分页信封：{items,total,page,size}（后端 M0 契约 4.4）。 */
@Serializable
data class PageDto<T>(
    val items: List<T> = emptyList(),
    val total: Int = 0,
    val page: Int = 1,
    val size: Int = 20,
)
