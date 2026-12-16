package com.community.gov.core.session

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue

/**
 * 全局会话失效事件：ApiClient 收到 40101/40102（且静默刷新也失败）时置位，
 * 由 AppNavHost 统一跳回登录页——页面不会停在业务页只显示一个「登录已失效」错误块。
 */
object SessionEvents {

    /** 每次失效自增时间戳；0 表示本次进程还没失效过。 */
    var expiredAt by mutableLongStateOf(0L)
        private set

    /** 失效原因（展示用，例如 "登录已失效，请重新登录"）。 */
    var reason by androidx.compose.runtime.mutableStateOf("")
        private set

    fun onUnauthorized(message: String) {
        reason = message.ifBlank { "登录已失效，请重新登录" }
        expiredAt = System.currentTimeMillis()
    }

    /** 导航层消费一次后调用，避免重复跳转。 */
    fun consume() {
        expiredAt = 0L
    }
}
