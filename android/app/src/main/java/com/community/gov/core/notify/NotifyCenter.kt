package com.community.gov.core.notify

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.community.gov.core.model.TodoItem

/**
 * 前台提醒中枢：NotifyWatcher 每 30 秒拉一次 /notifications/unread-count，
 * 未读数变大就把最新一条提醒交给顶部弹条；底部「待办」角标读 [unread]。
 *
 * 只在 App 前台（LaunchedEffect 存活期间）轮询。后端暂无 WebSocket/推送通道（接口清单 v1.8），
 * 所以进程被系统回收后自然停止，不做系统通知栏。
 */
object NotifyCenter {

    var unread by mutableIntStateOf(0)
        private set

    /** 待展示的新提醒；null 表示不显示弹条。 */
    var banner by mutableStateOf<TodoItem?>(null)
        private set

    /** 上一次轮询看到的未读数；-1 表示还没建立基线（登录后已有的未读不弹条，只进角标）。 */
    private var baseline: Int = -1
    private var bannerId: String? = null

    fun onPolled(count: Int, newest: TodoItem?) {
        val previous = baseline
        baseline = count
        unread = count
        if (previous < 0 || count <= previous) return
        val candidate = newest ?: return
        if (candidate.id == bannerId) return
        bannerId = candidate.id
        banner = candidate
    }

    fun dismiss() {
        banner = null
    }

    /** 退出登录或切换账号时清空，避免把上一个账号的未读带过来。 */
    fun reset() {
        unread = 0
        banner = null
        baseline = -1
        bannerId = null
    }
}
