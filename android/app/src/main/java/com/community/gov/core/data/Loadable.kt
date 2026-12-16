package com.community.gov.core.data

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.community.gov.core.network.ApiResult
import com.community.gov.core.network.errorMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * 一次远端加载的可观察状态：loading / error / data / version。
 * 页面读 data 即参与重组；version 在成功刷新后自增，可用于 remember 的 key。
 * loader 为 null 时是不可变快照（离线样例数据），reload 为空操作。
 */
/**
 * 所有 Loadable 共用的协程作用域：切换账号 / 登出时整体取消（AppContainer.resetData 调用 [reset]）。
 * 以前每个实例自己 lazy 建一个 SupervisorJob，永不 cancel——每次登录重建仓库就泄漏一个作用域（审查 A2）。
 */
object LoadableScope {

    private var current = newScope()

    private fun newScope() = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    fun scope(): CoroutineScope = current

    fun reset() {
        current.cancel()
        current = newScope()
    }
}

class Loadable<T>(initial: T, private val loader: (suspend () -> ApiResult<T>)? = null) {

    private val scope: CoroutineScope get() = LoadableScope.scope()

    var data: T by mutableStateOf(initial)
        private set

    var loading: Boolean by mutableStateOf(false)
        private set

    var error: String? by mutableStateOf(null)
        private set

    /** 最近一次失败的业务错误码（40301 = 无权限），普通网络失败为 null。 */
    var errorCode: Int? by mutableStateOf(null)
        private set

    var version: Int by mutableIntStateOf(0)
        private set

    val isRemote: Boolean get() = loader != null

    /** 尚未拿到任何数据（用于判断首次加载是否该整块显示 LoadingBlock）。 */
    val isInitialLoading: Boolean get() = loading && version == 0

    /** 同一 Loadable 只允许一个在途请求，避免一屏多处引用时并发重复拉取（审查 A6）。 */
    private var inFlight = false

    suspend fun refresh() {
        val current = loader ?: return
        if (inFlight) return
        inFlight = true
        loading = true
        error = null
        errorCode = null
        try {
            when (val result = current()) {
                is ApiResult.Ok -> {
                    data = result.data
                    version += 1
                }
                is ApiResult.Err -> {
                    error = result.errorMessage
                    errorCode = result.code
                }
                is ApiResult.Net -> error = result.errorMessage
            }
        } finally {
            // loader 抛异常时也必须复位，否则界面永远停在骨架屏（审查 A2）。
            inFlight = false
            loading = false
        }
    }

    fun reload() {
        if (loader == null) return
        scope.launch { refresh() }
    }
}

/** 一个模块内多个 Loadable 的批量刷新入口。 */
class RemoteGroup {

    private val all = mutableListOf<Loadable<*>>()

    fun <T> of(initial: T, loader: (suspend () -> ApiResult<T>)?): Loadable<T> {
        val loadable = Loadable(initial, loader)
        all += loadable
        return loadable
    }

    fun reloadAll() {
        all.forEach { it.reload() }
    }
}
