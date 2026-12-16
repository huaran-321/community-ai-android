package com.community.gov.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.community.gov.app.AppContainer
import com.community.gov.core.network.NetStatus
import com.community.gov.ui.theme.GovAmber
import com.community.gov.ui.theme.GovAmberContainer
import kotlinx.coroutines.launch

/**
 * 全局连通性提示条：只在真实后端模式下、且设备离线或后端不可达时出现。
 * 本地样例模式完全不显示（离线是该模式的正常状态）。
 */
@Composable
fun ConnectivityBanner(modifier: Modifier = Modifier) {
    val remote = remember { runCatching { AppContainer.useRemote }.getOrDefault(false) }
    if (!remote) return
    if (NetStatus.deviceOnline && NetStatus.serverReachable != false) return

    val baseUrl = remember { runCatching { AppContainer.tokens.baseUrl }.getOrDefault("") }
    val scope = rememberCoroutineScope()
    var probing by remember { mutableStateOf(false) }

    val text = if (!NetStatus.deviceOnline) {
        "设备当前无网络，界面展示最近一次数据"
    } else {
        "无法连接服务器 " + baseUrl + "，请检查内网，或在「设置」里核对地址、改连本地样例"
    }

    Surface(color = GovAmberContainer, modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.Outlined.CloudOff,
                contentDescription = null,
                tint = GovAmber,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text,
                style = MaterialTheme.typography.bodySmall,
                color = GovAmber,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                enabled = !probing,
                onClick = {
                    probing = true
                    scope.launch {
                        runCatching { NetStatus.probe(AppContainer.api) }
                        probing = false
                    }
                },
            ) {
                Text(if (probing) "检测中…" else "重试", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}
