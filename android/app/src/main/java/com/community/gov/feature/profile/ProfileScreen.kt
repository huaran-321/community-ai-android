package com.community.gov.feature.profile

import com.community.gov.ui.theme.RadiusBlock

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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.community.gov.BuildConfig
import com.community.gov.app.AppContainer
import com.community.gov.core.network.ApiResult
import com.community.gov.core.network.DictsDto
import com.community.gov.core.network.NetworkLog
import com.community.gov.core.network.errorMessage
import com.community.gov.core.session.SessionMode
import com.community.gov.ui.components.DividerLine
import com.community.gov.ui.components.InfoRow
import com.community.gov.ui.components.SectionCard
import com.community.gov.ui.components.ServerSettingDialog
import com.community.gov.ui.components.SoftHint
import com.community.gov.ui.theme.GovBlue
import com.community.gov.ui.theme.GovBlueContainer
import com.community.gov.ui.theme.TextSecondary
import com.community.gov.ui.theme.TextTertiary
import kotlinx.coroutines.launch

@Composable
fun ProfileScreen(onSignOut: () -> Unit, onOpenNetworkLog: () -> Unit = {}) {
    val session = AppContainer.session
    val auth = AppContainer.auth
    val account = session.account ?: return
    val scope = rememberCoroutineScope()
    val isLive = session.mode == SessionMode.LIVE

    var baseUrl by remember { mutableStateOf(auth.baseUrl) }
    var serverOpen by remember { mutableStateOf(false) }
    var pwdOpen by remember { mutableStateOf(false) }
    var dicts by remember { mutableStateOf<DictsDto?>(null) }
    var dictNote by remember { mutableStateOf(if (isLive) "同步中…" else "离线演示未同步") }
    var loggingOut by remember { mutableStateOf(false) }

    LaunchedEffect(isLive) {
        if (!isLive) return@LaunchedEffect
        when (val res = auth.dicts()) {
            is ApiResult.Ok -> {
                dicts = res.data
                dictNote = "角色 " + res.data.role.size + " · 状态 " + res.data.userStatus.size + " · 端侧 " + res.data.device.size
            }
            is ApiResult.Err -> dictNote = "同步失败：" + res.message
            is ApiResult.Net -> dictNote = "网络不可用"
        }
    }

    fun signOutNow() {
        if (loggingOut) return
        loggingOut = true
        scope.launch {
            if (session.mode == SessionMode.LIVE) auth.logout()
            session.signOut()
            AppContainer.resetData()
            onSignOut()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
    ) {
        SectionCard {
            Row {
                Box(
                    modifier = Modifier
                        .background(GovBlueContainer, RoundedCornerShape(RadiusBlock))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Text(
                        account.name.take(1),
                        style = MaterialTheme.typography.titleLarge,
                        color = GovBlue,
                    )
                }
                Spacer(Modifier.padding(horizontal = 6.dp))
                Column {
                    Text(account.name, style = MaterialTheme.typography.titleMedium)
                    Text(account.org, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                }
                Spacer(Modifier.weight(1f))
                Text(
                    if (isLive) "真实接口" else "离线演示",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isLive) GovBlue else TextTertiary,
                )
            }
            Spacer(Modifier.height(12.dp))
            DividerLine()
            Spacer(Modifier.height(6.dp))
            InfoRow("账号", account.userId)
            InfoRow("当前角色", account.currentRole.label + "（" + account.currentRole.code + "）")
            InfoRow("职责", account.currentRole.duty)
            InfoRow("角色数量", account.roles.size.toString() + " 个")
            InfoRow(
                "权限",
                if (session.permissions.isEmpty()) "—" else session.permissions.joinToString("、"),
            )
        }

        if (account.roles.size > 1) {
            Spacer(Modifier.height(12.dp))
            SectionCard(title = "切换角色") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    account.roles.forEach { role ->
                        val selected = role == account.currentRole
                        Box(
                            modifier = Modifier
                                .background(
                                    if (selected) GovBlue else MaterialTheme.colorScheme.surfaceVariant,
                                    RoundedCornerShape(RadiusChip),
                                )
                                .clickable { session.switchRole(role) }
                                .padding(horizontal = 12.dp, vertical = 7.dp),
                        ) {
                            Text(
                                role.label,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) MaterialTheme.colorScheme.onPrimary else TextSecondary,
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        SectionCard(title = "系统信息") {
            Row(
                modifier = Modifier.fillMaxWidth().clickable { serverOpen = true },
            ) {
                Text("服务器", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                Spacer(Modifier.weight(1f))
                Text(
                    baseUrl + (if (isLive) "" else "（演示模式，未校验）"),
                    style = MaterialTheme.typography.bodySmall,
                    color = GovBlue,
                )
            }
            Spacer(Modifier.height(6.dp))
            InfoRow("版本", BuildConfig.VERSION_NAME)
            InfoRow(
                "接口版本",
                BuildConfig.API_CONTRACT_VERSION + "（第 " + BuildConfig.API_CONTRACT_REVISION + " 版契约）",
            )
            InfoRow("字典", dictNote)
            InfoRow("数据安全", "私有化内网 · 最小权限")
            Spacer(Modifier.height(8.dp))
            Text(
                "所有操作均写入审计日志；access 令牌 6 小时、refresh 30 天，退出登录即吊销。",
                style = MaterialTheme.typography.bodySmall,
                color = TextTertiary,
            )
        }

        Spacer(Modifier.height(12.dp))
        SectionCard(title = "联调诊断") {
            Row(
                modifier = Modifier.fillMaxWidth().clickable { onOpenNetworkLog() },
            ) {
                Text("网络日志", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                Spacer(Modifier.weight(1f))
                Text(
                    "最近 " + NetworkLog.entries.size + " 条请求",
                    style = MaterialTheme.typography.bodySmall,
                    color = GovBlue,
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        FileProbeCard(enabled = isLive)

        if (isLive) {
            Spacer(Modifier.height(12.dp))
            SectionCard(title = "账号安全") {
                OutlinedButton(
                    onClick = { pwdOpen = true },
                    modifier = Modifier.fillMaxWidth().height(44.dp),
                ) {
                    Text("修改登录密码")
                }
            }
        }

        Spacer(Modifier.height(18.dp))
        OutlinedButton(
            onClick = { signOutNow() },
            enabled = !loggingOut,
            modifier = Modifier.fillMaxWidth().height(46.dp),
        ) {
            Text(if (loggingOut) "退出中…" else "退出登录")
        }
        Spacer(Modifier.height(12.dp))
        SoftHint(
            if (isLive) {
                "退出登录会同时吊销本机 refresh 令牌；下次进入需重新登录。"
            } else {
                "离线演示不经过接口，仅用于界面与流程演示。"
            },
        )
        Spacer(Modifier.height(20.dp))
    }

    if (serverOpen) {
        ServerSettingDialog(
            current = baseUrl,
            currentSource = auth.dataSource,
            onDismiss = { serverOpen = false },
            onConfirm = { address, source ->
                auth.setBaseUrl(address)
                auth.setDataSource(source)
                baseUrl = auth.baseUrl
                serverOpen = false
            },
        )
    }

    if (pwdOpen) {
        ChangePasswordDialog(
            onDismiss = { pwdOpen = false },
            onSubmit = { old, new, done ->
                scope.launch {
                    when (val res = auth.changePassword(old, new)) {
                        is ApiResult.Ok -> {
                            done(null)
                            // 契约：改密成功后全部令牌失效，必须重新登录
                            session.signOut()
                            onSignOut()
                        }
                        is ApiResult.Err -> done(res.errorMessage)
                        is ApiResult.Net -> done(res.errorMessage)
                    }
                }
            },
        )
    }
}

@Composable
private fun ChangePasswordDialog(
    onDismiss: () -> Unit,
    onSubmit: (old: String, next: String, done: (String?) -> Unit) -> Unit,
) {
    var old by remember { mutableStateOf("") }
    var next by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun valid(pwd: String): Boolean = pwd.length >= 8 && pwd.any { it.isLetter() } && pwd.any { it.isDigit() }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("修改登录密码") },
        text = {
            Column {
                OutlinedTextField(
                    value = old,
                    onValueChange = { old = it; error = null },
                    label = { Text("当前密码") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = next,
                    onValueChange = { next = it; error = null },
                    label = { Text("新密码（≥8 位，含字母和数字）") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = confirm,
                    onValueChange = { confirm = it; error = null },
                    label = { Text("再次输入新密码") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                )
                error?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    when {
                        !valid(next) -> error = "新密码至少 8 位，且同时包含字母和数字"
                        next != confirm -> error = "两次输入的新密码不一致"
                        else -> {
                            busy = true
                            onSubmit(old, next) { message ->
                                busy = false
                                error = message
                            }
                        }
                    }
                },
            ) { Text(if (busy) "提交中…" else "确认修改") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = onDismiss) { Text("取消") } },
    )
}
