package com.community.gov.feature.home

import com.community.gov.ui.theme.RadiusChip
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.community.gov.app.AppContainer
import com.community.gov.core.model.Modules
import com.community.gov.core.session.Role
import com.community.gov.ui.components.MetricTile
import com.community.gov.ui.components.ModuleCard
import com.community.gov.ui.components.SectionCard
import com.community.gov.ui.components.SoftHint
import com.community.gov.ui.components.moduleAccent
import com.community.gov.ui.components.moduleIcon
import com.community.gov.ui.theme.GovBlue
import com.community.gov.ui.theme.GovHeaderGradient
import com.community.gov.ui.theme.GovGreen
import com.community.gov.ui.theme.TextSecondary

@Composable
fun HomeScreen(onOpenModule: (String) -> Unit) {
    val session = AppContainer.session
    val account = session.account ?: return
    val inbox = AppContainer.inbox
    val todosLoad = inbox.todosState
    val unreadLoad = inbox.unreadState
    val todos = todosLoad.data
    val firstLoad = inbox.isRemote && todosLoad.version == 0 && todosLoad.error == null
    val modules = Modules.forRole(account.currentRole)

    LaunchedEffect(inbox) { if (inbox.isRemote) inbox.reload() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        // 顶部角色区：一次登录多角色，工作台随角色切换
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.linearGradient(GovHeaderGradient))
                .padding(horizontal = 18.dp, vertical = 20.dp),
        ) {
            Text(
                "你好，${account.name}",
                style = MaterialTheme.typography.headlineSmall,
                color = Color.White,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "${account.org} · ${account.currentRole.label}",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.85f),
            )
            if (account.roles.size > 1) {
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    account.roles.forEach { role ->
                        RoleChip(
                            role = role,
                            selected = role == account.currentRole,
                            onClick = { session.switchRole(role) },
                        )
                    }
                }
            }
        }

        Column(modifier = Modifier.padding(14.dp)) {
            SectionCard(title = "今日概览") {
                Row(modifier = Modifier.fillMaxWidth()) {
                    MetricTile("待办事项", if (firstLoad) "—" else todos.size.toString(), GovBlue, Modifier.weight(1f))
                    MetricTile("涉及模块", modules.size.toString(), GovGreen, Modifier.weight(1f))
                    MetricTile("未读提醒", if (firstLoad) "—" else unreadLoad.data.toString(), TextSecondary, Modifier.weight(1f))
                }
            }
            Spacer(Modifier.height(12.dp))
            SectionCard(title = "我的工作台", trailing = {
                Text(
                    "${modules.size} 个模块",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }) {
                modules.chunked(2).forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        row.forEach { rawSpec ->
                            // 抄表员没有账单读权限，卡片副标题不能再写「账单 · 确认 · 推送」。
                            val spec = if (rawSpec.key == "utility_staff" && account.currentRole == Role.METER_READER) {
                                rawSpec.copy(subtitle = "抄表 · 读数上传 · 历史参考")
                            } else {
                                rawSpec
                            }
                            ModuleCard(
                                spec = spec,
                                icon = moduleIcon(spec.key),
                                accent = moduleAccent(spec.key),
                                onClick = { onOpenModule(spec.key) },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (row.size == 1) Box(Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(10.dp))
                }
            }
            Spacer(Modifier.height(12.dp))
            SectionCard(title = "待办提醒") {
                if (todos.isEmpty() && inbox.isRemote && todosLoad.error == null) {
                    Text(
                        if (firstLoad) "正在读取站内提醒…" else "暂无待办：账单确认、逾期与缴费成功提醒会出现在这里。",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                }
                val loadError = todosLoad.error
                if (loadError != null) {
                    Text(
                        "读取站内提醒失败：" + loadError,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                todos.take(3).forEach { todo ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenModule(todo.moduleKey) }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(todo.title, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                todo.detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                        }
                        Text(todo.timeText, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            SoftHint(
                if (inbox.isRemote) "工作台按当前角色动态生成；待办与未读数来自 /api/v1/notifications。"
                else "工作台按当前角色动态生成；待办为本地样例（离线演示）。",
            )
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun RoleChip(role: Role, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .background(
                if (selected) Color.White else Color.White.copy(alpha = 0.18f),
                RoundedCornerShape(RadiusChip),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Text(
            role.label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) GovBlue else Color.White,
        )
    }
}
