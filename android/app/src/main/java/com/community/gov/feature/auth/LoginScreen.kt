package com.community.gov.feature.auth

import com.community.gov.BuildConfig
import com.community.gov.ui.theme.RadiusBlock

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.community.gov.app.AppContainer
import com.community.gov.core.auth.QuickAccounts
import com.community.gov.core.network.ApiResult
import com.community.gov.core.network.TokenStore
import com.community.gov.core.network.errorMessage
import com.community.gov.core.session.DemoAccounts
import com.community.gov.core.session.SessionMode
import com.community.gov.ui.components.ServerSettingDialog
import com.community.gov.ui.theme.GovBlue
import com.community.gov.ui.theme.TextSecondary
import com.community.gov.core.session.SessionEvents
import com.community.gov.ui.theme.TextTertiary
import kotlinx.coroutines.launch

@Composable
fun LoginScreen(onSignedIn: () -> Unit) {
    val auth = AppContainer.auth
    val session = AppContainer.session
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var user by remember { mutableStateOf("") }
    var pwd by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    // 连不上服务器时给一个直接打开「连接设置」的入口，不用让用户自己去底部找（0.7.6）。
    var netError by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    // 只有真实后端模式才自动恢复会话；切到本地样例后重启不应被旧令牌拉回线上（0.7.8）。
    var restoring by remember {
        mutableStateOf(auth.hasStoredSession && auth.dataSource == TokenStore.SOURCE_SERVER)
    }
    var demoOpen by remember { mutableStateOf(false) }
    // 演示包默认展开：现场要连着切 7 个角色，少点一次是一次。
    var quickOpen by remember { mutableStateOf(QuickAccounts.all.isNotEmpty()) }
    var serverOpen by remember { mutableStateOf(false) }
    var baseUrl by remember { mutableStateOf(auth.baseUrl) }

    // 从会话失效跳回来时，把原因显示在登录页（用户能看到"为什么被踢出"）。
    LaunchedEffect(SessionEvents.reason) {
        if (SessionEvents.reason.isNotBlank() && error == null) error = SessionEvents.reason
    }

    LaunchedEffect(Unit) {
        if (auth.hasStoredSession) {
            when (val res = auth.restore()) {
                is ApiResult.Ok -> {
                    AppContainer.resetData()
                    onSignedIn()
                }
                // 恢复失败保留后端真实原因（无端侧角色 / 凭证失效 / 限流），不再统一改写成「登录状态已失效」（DEF-02）。
                is ApiResult.Err -> {
                    error = res.errorMessage
                    netError = false
                }
                is ApiResult.Net -> {
                    error = "无法连接服务器：请确认手机与后端在同一内网，或改用本地样例演示"
                    netError = true
                }
            }
            restoring = false
        }
    }

    // 一键登录直接带参提交，避免依赖 recomposition 后的 state（0.7.9）。
    fun submit(u: String = user, p: String = pwd) {
        if (busy || restoring) return
        if (u.isBlank() || p.isBlank()) {
            error = "请输入账号与密码"
            return
        }
        error = null
        netError = false
        busy = true
        scope.launch {
            when (val res = auth.login(u, p)) {
                is ApiResult.Ok -> {
                    AppContainer.resetData()
                    onSignedIn()
                }
                is ApiResult.Err -> {
                    error = res.errorMessage
                    netError = false
                }
                is ApiResult.Net -> {
                    error = res.errorMessage
                    netError = true
                }
            }
            busy = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp),
    ) {
        Spacer(Modifier.height(56.dp))
        Box(
            modifier = Modifier
                .size(48.dp)
                .background(GovBlue, RoundedCornerShape(RadiusBlock)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Outlined.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary)
        }
        Spacer(Modifier.height(18.dp))
        Text("社区智治", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(6.dp))
        Text(
            "人工智能进社区 · 移动端（安卓）",
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary,
        )
        Spacer(Modifier.height(24.dp))

        OutlinedTextField(
            value = user,
            onValueChange = { user = it; error = null },
            label = { Text("账号 / 手机号") },
            leadingIcon = { Icon(Icons.Outlined.Person, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = pwd,
            onValueChange = { pwd = it; error = null },
            label = { Text("密码") },
            leadingIcon = { Icon(Icons.Outlined.Lock, contentDescription = null) },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            modifier = Modifier.fillMaxWidth(),
        )

        if (error != null) {
            Spacer(Modifier.height(8.dp))
            Text(error!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            if (netError) {
                TextButton(onClick = { serverOpen = true }, contentPadding = PaddingValues(0.dp)) {
                    Text("打开连接设置", style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        Spacer(Modifier.height(20.dp))
        Button(
            onClick = { submit() },
            enabled = !busy && !restoring,
            modifier = Modifier.fillMaxWidth().height(48.dp),
            colors = ButtonDefaults.buttonColors(containerColor = GovBlue),
        ) {
            if (busy || restoring) {
                CircularProgressIndicator(
                    modifier = Modifier.size(20.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary,
                )
            } else {
                Text("登录")
            }
        }

        Spacer(Modifier.height(12.dp))
        if (AppContainer.useRemote && QuickAccounts.all.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().clickable { quickOpen = !quickOpen },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("一键登录（联调账号）", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.weight(1f))
                Text(
                    if (quickOpen) "收起" else "展开",
                    style = MaterialTheme.typography.bodySmall,
                    color = GovBlue,
                )
            }
            if (quickOpen) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "点一下即填入账号密码并登录；账号来自后端测试数据，不是离线演示数据。",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextTertiary,
                )
                Spacer(Modifier.height(8.dp))
                QuickAccounts.all.forEach { acc ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(RadiusBlock))
                            .clickable {
                                user = acc.username
                                pwd = acc.password
                                quickOpen = false
                                submit(acc.username, acc.password)
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text("${acc.role} · ${acc.name}", style = MaterialTheme.typography.titleSmall)
                            Text(
                                acc.username + " / " + acc.password,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        Text(acc.note, style = MaterialTheme.typography.bodySmall, color = TextTertiary)
                    }
                }
            }
        }

        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "服务器 " + baseUrl,
                style = MaterialTheme.typography.bodySmall,
                color = TextTertiary,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = { serverOpen = true }) {
                Icon(Icons.Outlined.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.size(4.dp))
                Text("设置", style = MaterialTheme.typography.bodySmall)
            }
        }
        Text(
            "内网部署 · 仅本社区人员可登录 · 操作全程留痕",
            style = MaterialTheme.typography.bodySmall,
            color = TextTertiary,
        )

        Spacer(Modifier.height(28.dp))
        Row(
            modifier = Modifier.fillMaxWidth().clickable { demoOpen = !demoOpen },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("离线演示（后端未联通时使用）", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.weight(1f))
            Text(if (demoOpen) "收起" else "展开", style = MaterialTheme.typography.bodySmall, color = GovBlue)
        }
        if (demoOpen) {
            Spacer(Modifier.height(6.dp))
            if (AppContainer.useRemote) {
                // 真实后端模式下演示账号不可用：DEMO 会话仍会走远程仓库且没有令牌（DEF-07）。
                Text(
                    "当前为真实后端模式，演示账号已隐藏。如需离线演示，请在「设置」里把数据源切到「本地样例」并重启 App。",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextTertiary,
                )
            } else {
                Text(
                    "以下账号不经过接口，仅用于演示界面与流程。",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextTertiary,
                )
                Spacer(Modifier.height(8.dp))
                DemoAccounts.all.forEach { account ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(RadiusBlock))
                            .clickable {
                                session.signIn(account, SessionMode.DEMO)
                                onSignedIn()
                            }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(account.name, style = MaterialTheme.typography.titleSmall)
                            Text(
                                account.roles.joinToString(" / ") { it.label },
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        Text(account.userId, style = MaterialTheme.typography.bodySmall, color = TextTertiary)
                    }
                }
                }
        }

        Spacer(Modifier.height(24.dp))
        Row(horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
            Text(
                if (com.community.gov.app.AppContainer.useRemote) {
                    "接口 " + BuildConfig.API_CONTRACT_VERSION + " 已适配 · 真实后端模式下数据来自服务端"
                } else {
                    "接口 " + BuildConfig.API_CONTRACT_VERSION + " 已适配 · 当前为本地样例数据"
                },
                style = MaterialTheme.typography.bodySmall,
                color = TextTertiary,
            )
        }
        Spacer(Modifier.height(24.dp))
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
                error = null
            },
        )
    }
}
