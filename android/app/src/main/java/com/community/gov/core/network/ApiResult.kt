package com.community.gov.core.network

/** 网络调用结果：成功 / 业务错误（带后端错误码）/ 网络不可达。 */
sealed interface ApiResult<out T> {
    data class Ok<T>(val data: T) : ApiResult<T>
    data class Err(val code: Int, val message: String, val retryAfter: Int? = null) : ApiResult<Nothing>
    data class Net(val detail: String) : ApiResult<Nothing>
}

val ApiResult<*>.errorMessage: String?
    get() = when (this) {
        is ApiResult.Err -> if (retryAfter != null) "$message（${retryAfter} 秒后可再试）" else message
        is ApiResult.Net -> "无法连接服务器：$detail"
        is ApiResult.Ok -> null
    }

inline fun <T, R> ApiResult<T>.map(transform: (T) -> R): ApiResult<R> = when (this) {
    is ApiResult.Ok -> ApiResult.Ok(transform(data))
    is ApiResult.Err -> this
    is ApiResult.Net -> this
}
