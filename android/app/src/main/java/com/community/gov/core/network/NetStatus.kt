package com.community.gov.core.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.Serializable

/** /healthz 的响应体；探活用，不参与业务。 */
@Serializable
data class HealthDto(
    val status: String = "",
    val service: String? = null,
    val version: String? = null,
    val time: String? = null,
)

/**
 * 全局连通性：设备有无网络（系统回调）+ 后端是否可达（每次 HTTP 交换打点）。
 * 只做状态与探活，不发业务请求；页面读它决定是否提示降级。
 */
object NetStatus {

    /** 设备侧网络（飞行模式、断 WiFi 时置 false）。 */
    var deviceOnline by mutableStateOf(true)
        private set

    /** 后端可达性；null = 本次启动还没有任何请求结果。 */
    var serverReachable by mutableStateOf<Boolean?>(null)
        private set

    var lastFailText by mutableStateOf<String?>(null)
        private set

    private var watching = false

    fun watch(context: Context) {
        if (watching) return
        watching = true
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        deviceOnline = cm.hasInternet()
        runCatching {
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    deviceOnline = true
                }

                override fun onLost(network: Network) {
                    deviceOnline = cm.hasInternet()
                }

                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    deviceOnline = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                }
            })
        }
    }

    /** 拿到任何 HTTP 响应（含 4xx/5xx）都算服务端可达，业务错误由 ApiResult 表达。 */
    fun onTransportOk() {
        serverReachable = true
        lastFailText = null
    }

    fun onTransportFail(detail: String) {
        serverReachable = false
        lastFailText = detail
    }

    /** 「重试」按钮唯一的动作：探活一次 /healthz，结果写回状态。 */
    suspend fun probe(api: ApiClient): Boolean {
        val ok = runCatching { api.healthz() is ApiResult.Ok }.getOrDefault(false)
        serverReachable = ok
        if (ok) lastFailText = null
        return ok
    }

    private fun ConnectivityManager.hasInternet(): Boolean {
        val caps = getNetworkCapabilities(activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}
