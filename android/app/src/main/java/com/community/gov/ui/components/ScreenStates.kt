package com.community.gov.ui.components

import com.community.gov.ui.theme.RadiusBlock
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.community.gov.core.data.Loadable
import com.community.gov.ui.theme.TextSecondary
import com.community.gov.ui.theme.TextTertiary

/** 加载态：列表与详情在等数据时统一用这个，别让空白页冒充"没有数据"。 */
@Composable
fun LoadingBlock(text: String = "加载中…", modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 2.dp)
        Spacer(Modifier.height(12.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = TextTertiary)
    }
}

/** 失败态：说清失败原因并给出重试，内网部署最常见的错误是"连不上服务器"。 */
@Composable
fun ErrorBlock(
    message: String = "网络不可用，请检查内网连接后重试",
    modifier: Modifier = Modifier,
    retryText: String = "重试",
    onRetry: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 40.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(Icons.Outlined.CloudOff, contentDescription = null, tint = TextTertiary, modifier = Modifier.size(28.dp))
        Spacer(Modifier.height(10.dp))
        Text(
            message,
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
            textAlign = TextAlign.Center,
        )
        if (onRetry != null) {
            Spacer(Modifier.height(12.dp))
            Text(
                retryText,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clickable { onRetry() }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
}

/** 草稿提示条：本地有未提交内容时置顶显示，一键恢复或丢弃。 */
@Composable
fun DraftNoticeBar(
    savedAt: String,
    onRestore: () -> Unit,
    onDiscard: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f), RoundedCornerShape(RadiusBlock))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Icons.Outlined.Save, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(18.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text("发现未提交草稿", style = MaterialTheme.typography.labelLarge)
            Text("本地保存于 " + savedAt, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }
        Box(
            modifier = Modifier
                .clickable { onDiscard() }
                .padding(horizontal = 8.dp, vertical = 6.dp),
        ) {
            Text("丢弃", style = MaterialTheme.typography.labelMedium, color = TextTertiary)
        }
        Box(
            modifier = Modifier
                .clickable { onRestore() }
                .padding(horizontal = 8.dp, vertical = 6.dp),
        ) {
            Text("继续填写", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
    }
}
/**
 * 远端数据三态渲染：首次加载显示 LoadingBlock、失败显示 ErrorBlock（可重试）、
 * 成功交给 content。离线样例（load.isRemote == false）直接渲染，不发请求。
 * 首次进入时若还没成功加载过，自动触发一次 refresh。
 */
@Composable
fun <T> LoadableBlock(
    load: Loadable<T>,
    modifier: Modifier = Modifier,
    loadingText: String = "加载中…",
    emptyText: String? = null,
    isEmpty: ((T) -> Boolean)? = null,
    content: @Composable (T) -> Unit,
) {
    LaunchedEffect(load) {
        if (load.isRemote && load.version == 0 && load.error == null) load.refresh()
    }
    val message = load.error
    // 40301 是「账号没有这项权限」而不是「接口出错」，把后端原文换成能指导用户的话，
    // 否则抄表员点进水电子页只看到「无权限访问该接口」，看不出该找谁开通。
    val shown = if (load.errorCode == 40301) {
        // 后端原文常带比通用文案更具体的线索（如「当前账号未登记联防队花名册」），保留在第二行。
        val server = message?.takeIf { it.isNotBlank() && !it.contains("无权限访问该接口") }
        buildString {
            append("当前账号没有读取这块数据的权限（后端 40301）。请联系管理员为该角色开通对应权限后再试。")
            if (server != null) append("\n服务端说明：").append(server)
        }
    } else {
        message
    }
    when {
        load.isInitialLoading -> LoadingBlock(loadingText, modifier)
        shown != null -> ErrorBlock(message = shown, modifier = modifier, onRetry = { load.reload() })
        emptyText != null && isEmpty != null && isEmpty(load.data) -> Text(
            emptyText,
            style = MaterialTheme.typography.bodySmall,
            color = TextTertiary,
            modifier = modifier.fillMaxWidth().padding(vertical = 28.dp),
        )
        else -> content(load.data)
    }
}
