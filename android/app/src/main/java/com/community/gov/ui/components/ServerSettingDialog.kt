package com.community.gov.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.community.gov.core.network.TokenStore
import com.community.gov.ui.theme.TextTertiary

/**
 * 连接设置：服务器地址 + 数据源（本地样例 / 真实后端）。
 * 数据源切换后需要重启 App —— 仓库实例在启动时按数据源装配一次，避免页面里混用两套数据。
 */
@Composable
fun ServerSettingDialog(
    current: String,
    currentSource: String,
    onDismiss: () -> Unit,
    onConfirm: (address: String, source: String) -> Unit,
) {
    var text by remember { mutableStateOf(current) }
    var source by remember { mutableStateOf(currentSource) }
    val addressUsable = TokenStore.isUsable(text)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("连接设置") },
        text = {
            Column {
                Text("数据源", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChoiceChip(
                        text = "本地样例",
                        selected = source == TokenStore.SOURCE_LOCAL,
                        onClick = { source = TokenStore.SOURCE_LOCAL },
                    )
                    ChoiceChip(
                        text = "真实后端",
                        selected = source == TokenStore.SOURCE_SERVER,
                        onClick = { source = TokenStore.SOURCE_SERVER },
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    if (source == TokenStore.SOURCE_SERVER) {
                        "走真实接口：需后端已部署，登录用后端分配的账号。"
                    } else {
                        "内置样例数据，不联网也能演示；答辩兜底用这个。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextTertiary,
                )
                Spacer(Modifier.height(12.dp))
                Text("服务器地址", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("例如 http://192.168.1.10:8000/") },
                    singleLine = true,
                    isError = !addressUsable,
                    supportingText = {
                        if (!addressUsable) Text("地址格式不正确，请写完整：http://主机:端口/")
                    },
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    "真机演示（一根数据线）：电脑先执行 " +
                        "adb reverse tcp:8000 tcp:8000 与 adb reverse tcp:8100 tcp:8100，" +
                        "地址填 http://127.0.0.1:8100/（本机网关，智能体走本地模型）；" +
                        "网关没起时填 http://127.0.0.1:8000/ 直连后端；" +
                        "同一 Wi-Fi 填部署机内网 IP；模拟器用 http://10.0.2.2:8000/",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextTertiary,
                )
                if (source != currentSource) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "数据源已改动：保存后请重启 App 生效。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = addressUsable,
                onClick = { onConfirm(TokenStore.normalize(text), source) },
            ) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    )
}
