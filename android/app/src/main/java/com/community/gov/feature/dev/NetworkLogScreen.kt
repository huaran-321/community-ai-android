package com.community.gov.feature.dev

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.community.gov.core.network.NetworkLog
import com.community.gov.core.network.NetStatus
import com.community.gov.ui.components.EmptyState
import com.community.gov.ui.components.GovTopBar
import com.community.gov.ui.components.SectionCard
import com.community.gov.ui.components.SoftHint
import com.community.gov.ui.theme.GovGreen
import com.community.gov.ui.theme.GovRed
import com.community.gov.ui.theme.GovRedContainer
import com.community.gov.ui.theme.PageBackground
import com.community.gov.ui.theme.RadiusBlock
import com.community.gov.ui.theme.TextSecondary
import com.community.gov.ui.theme.TextTertiary

/**
 * 联调诊断页：最近 60 次请求的方法、路径、HTTP 状态、耗时、业务码与 request_id。
 * 报障时把 request_id 直接发给后端即可定位那一条。
 */
@Composable
fun NetworkLogScreen(onBack: () -> Unit) {
    val entries = NetworkLog.entries
    val failed = entries.count { !it.ok }

    Scaffold(
        containerColor = PageBackground,
        topBar = {
            GovTopBar(
                title = "网络日志",
                subtitle = if (entries.isEmpty()) "尚无请求" else "共 " + entries.size + " 条 · 失败 " + failed + " 条",
                onBack = onBack,
            )
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).padding(14.dp)) {
            SectionCard(title = "连通性") {
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text("设备网络", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                    Spacer(Modifier.weight(1f))
                    Text(
                        if (NetStatus.deviceOnline) "在线" else "离线",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (NetStatus.deviceOnline) GovGreen else GovRed,
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text("后端可达", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                    Spacer(Modifier.weight(1f))
                    val reachable = NetStatus.serverReachable
                    Text(
                        when (reachable) {
                            true -> "可达"
                            false -> "不可达"
                            null -> "尚未请求"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = when (reachable) {
                            true -> GovGreen
                            false -> GovRed
                            null -> TextTertiary
                        },
                    )
                }
                NetStatus.lastFailText?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall, color = TextTertiary)
                }
                Spacer(Modifier.height(6.dp))
                TextButton(onClick = { NetworkLog.clear() }) { Text("清空日志") }
            }

            Spacer(Modifier.height(12.dp))

            if (entries.isEmpty()) {
                EmptyState(
                    icon = Icons.Outlined.CloudOff,
                    title = "还没有网络请求",
                    description = "切到真实后端并操作一次业务页即可记录。",
                )
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(entries, key = { it.id }) { entry -> LogRow(entry) }
                }
            }

            Spacer(Modifier.height(10.dp))
            SoftHint("最多保留最近 60 条；request_id 由后端返回，报障时直接提供该值。")
        }
    }
}

@Composable
private fun LogRow(entry: NetworkLog.Entry) {
    SectionCard {
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(entry.headline, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text(
                if (entry.status == 0) "失败" else entry.status.toString(),
                style = MaterialTheme.typography.labelMedium,
                color = if (entry.ok) GovGreen else GovRed,
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            entry.timeText + " · " + entry.ms + "ms" + (entry.code?.let { " · code " + it } ?: ""),
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
        )
        entry.requestId?.let {
            Spacer(Modifier.height(4.dp))
            Text("request_id " + it, style = MaterialTheme.typography.bodySmall, color = TextTertiary)
        }
        entry.note?.let {
            Spacer(Modifier.height(6.dp))
            Text(
                it,
                style = MaterialTheme.typography.bodySmall,
                color = GovRed,
                modifier = Modifier
                    .background(GovRedContainer, RoundedCornerShape(RadiusBlock))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}
