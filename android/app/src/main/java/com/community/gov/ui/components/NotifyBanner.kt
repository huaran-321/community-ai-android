package com.community.gov.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.currentStateAsState
import androidx.compose.ui.unit.dp
import com.community.gov.app.AppContainer
import com.community.gov.core.notify.NotifyCenter
import com.community.gov.ui.theme.GovBlue
import com.community.gov.ui.theme.TextSecondary
import com.community.gov.ui.theme.TextTertiary
import kotlinx.coroutines.delay

/**
 * 站内提醒轮询：每 30 秒拉一次未读数，变大时取列表最新一条未读交给顶部弹条。
 * 后端暂无推送通道，所以只在前台轮询：生命周期退到 STARTED 以下（切后台/锁屏）即停，
 * 回到前台重新建立基线（previous = -1），避免后台期间积压的提醒一回来就连环弹。
 */
private const val POLL_INTERVAL_MS = 30_000L

@Composable
fun NotifyWatcher(enabled: Boolean) {
    val inbox = AppContainer.inbox
    val accountKey = AppContainer.session.account?.userId ?: ""
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val foreground = lifecycleState.isAtLeast(Lifecycle.State.STARTED)
    LaunchedEffect(enabled, foreground, accountKey, inbox) {
        if (!enabled || !foreground || !inbox.isRemote) {
            NotifyCenter.reset()
            return@LaunchedEffect
        }
        var previous = -1
        while (true) {
            inbox.unreadState.refresh()
            val count = inbox.unreadState.data
            if (previous in 0 until count) {
                inbox.todosState.refresh()
                val newest = inbox.todosState.data.firstOrNull { !it.read }
                    ?: inbox.todosState.data.firstOrNull()
                NotifyCenter.onPolled(count, newest)
            } else {
                NotifyCenter.onPolled(count, null)
            }
            previous = count
            delay(POLL_INTERVAL_MS)
        }
    }
}

/** 顶部新提醒弹条：8 秒自动收起，点「查看」跳到对应模块。 */
@Composable
fun NotifyBannerHost(onOpen: (moduleKey: String) -> Unit) {
    val item = NotifyCenter.banner

    LaunchedEffect(item?.id) {
        val shown = item ?: return@LaunchedEffect
        delay(8_000)
        if (NotifyCenter.banner?.id == shown.id) NotifyCenter.dismiss()
    }

    AnimatedVisibility(
        visible = item != null,
        enter = slideInVertically { -it } + fadeIn(),
        exit = slideOutVertically { -it } + fadeOut(),
    ) {
        val data = NotifyCenter.banner
        if (data != null) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 8.dp,
                tonalElevation = 2.dp,
            ) {
                Row(
                    modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        Icons.Outlined.NotificationsActive,
                        contentDescription = null,
                        tint = GovBlue,
                    )
                    Spacer(Modifier.padding(horizontal = 4.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "新提醒 · " + data.timeText,
                            style = MaterialTheme.typography.labelSmall,
                            color = TextTertiary,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            data.title,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            data.detail.ifBlank { "（后端未返回提醒正文）" },
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                            TextButton(onClick = { NotifyCenter.dismiss() }) { Text("忽略") }
                            TextButton(onClick = {
                                NotifyCenter.dismiss()
                                onOpen(data.moduleKey)
                            }) { Text("查看") }
                        }
                    }
                }
            }
        }
    }
}
