package com.community.gov.feature.agent

import com.community.gov.ui.theme.RadiusCard

import com.community.gov.ui.theme.RadiusBlock

import com.community.gov.ui.theme.RadiusTag

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.community.gov.app.AppContainer
import com.community.gov.core.model.ChatMessage
import com.community.gov.core.model.ChatRole
import com.community.gov.core.model.KnowledgeSource
import com.community.gov.core.network.ApiResult
import com.community.gov.core.network.errorMessage
import com.community.gov.ui.components.ChoiceChip
import com.community.gov.ui.components.DividerLine
import com.community.gov.ui.components.EmptyState
import com.community.gov.ui.components.ErrorBlock
import com.community.gov.ui.components.GovTopBar
import com.community.gov.ui.components.InfoRow
import com.community.gov.ui.components.LoadableBlock
import com.community.gov.ui.components.LoadingBlock
import com.community.gov.ui.components.SectionCard
import com.community.gov.ui.components.SoftHint
import com.community.gov.ui.theme.DividerSoft
import com.community.gov.ui.theme.GovBlue
import com.community.gov.ui.theme.GovGreen
import com.community.gov.ui.theme.GovGreenContainer
import com.community.gov.ui.theme.PageBackground
import com.community.gov.ui.theme.TextPrimary
import com.community.gov.ui.theme.TextSecondary
import com.community.gov.ui.theme.TextTertiary
import kotlinx.coroutines.launch

private val agentQuickPrompts = listOf("政策咨询", "收费口径", "办事流程", "水电账单")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgentChatScreen(onOpenSource: (String) -> Unit, onBack: () -> Unit) {
    val repo = AppContainer.agent
    val knowledgeLoad = repo.knowledgeState
    val messages = remember { mutableStateListOf<ChatMessage>().apply { addAll(repo.seed()) } }
    var input by remember { mutableStateOf("") }
    var knowledgeOpen by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var sendError by remember { mutableStateOf<String?>(null) }
    var pendingQuestion by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    val send: (String) -> Unit = { raw ->
        val question = raw.trim()
        if (question.isNotEmpty() && !sending) {
            messages.add(
                ChatMessage(
                    id = "U-" + messages.size + "-" + System.currentTimeMillis(),
                    role = ChatRole.USER,
                    text = question,
                    timeText = "刚刚",
                )
            )
            input = ""
            pendingQuestion = question
            sendError = null
            sending = true
            scope.launch {
                when (val result = repo.ask(question)) {
                    is ApiResult.Ok -> messages.add(result.data)
                    is ApiResult.Err -> sendError = result.errorMessage
                    is ApiResult.Net -> sendError = result.errorMessage
                }
                sending = false
            }
        }
    }

    // §19.3 反馈：先按点击置位，失败回滚并把后端文案显示出来。
    val vote: (ChatMessage, Boolean) -> Unit = { message, helpful ->
        val at = messages.indexOfFirst { it.id == message.id }
        if (at >= 0 && message.messageId.isNotBlank() && message.helpful != helpful) {
            messages[at] = message.copy(helpful = helpful)
            scope.launch {
                val result = repo.feedback(message.messageId, helpful)
                if (result !is ApiResult.Ok) {
                    messages[at] = message.copy(helpful = null)
                    sendError = result.errorMessage
                }
            }
        }
    }

    LaunchedEffect(messages.size, sending) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex + if (sending) 1 else 0)
        }
    }

    Scaffold(
        containerColor = PageBackground,
        topBar = {
            GovTopBar(
                title = "村务咨询",
                subtitle = "政策 / 收费 / 办事 · 答复可溯源",
                onBack = onBack,
                actions = {
                    IconButton(onClick = { knowledgeOpen = true }) {
                        Icon(Icons.Outlined.Search, contentDescription = "知识库", tint = GovBlue)
                    }
                },
            )
        },
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding).imePadding()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                agentQuickPrompts.forEach { prompt ->
                    ChoiceChip(text = prompt, selected = false, onClick = { send(prompt) })
                }
            }

            if (messages.isEmpty()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    EmptyState(
                        icon = Icons.Outlined.AutoAwesome,
                        title = "还没有对话",
                        description = "点上方能力提示，或直接输入问题开始咨询",
                    )
                }
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(messages, key = { it.id }) { message ->
                        MessageBubble(
                            message = message,
                            onOpenSource = onOpenSource,
                            onAsk = { send(it) },
                            onFeedback = { helpful -> vote(message, helpful) },
                        )
                    }
                    if (sending) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    "正在检索知识库…",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextTertiary,
                                )
                            }
                        }
                    }
                    sendError?.let { message ->
                        item {
                            ErrorBlock(message = message, onRetry = { send(pendingQuestion) })
                        }
                    }
                    item {
                        Column {
                            SoftHint(
                                if (AppContainer.useRemote) "答复来自后端知识库检索（/api/v1/agent/consult/ask），只引用已发布条目，不上外网；智能体结果仅供参考，涉及缴费与办事口径请以社区确认为准。"
                                else "本地样例模式：本页答复为内置演示数据；切到真实后端后改走 /api/v1/agent/consult/ask。",
                            )
                            Spacer(Modifier.height(24.dp))
                        }
                    }
                }
            }

            DividerLine()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("输入你的问题…") },
                    maxLines = 3,
                    shape = RoundedCornerShape(RadiusBlock),
                )
                Spacer(Modifier.width(8.dp))
                IconButton(
                    onClick = { send(input) },
                    enabled = input.isNotBlank(),
                    modifier = Modifier.background(
                        if (input.isNotBlank()) GovBlue else DividerSoft,
                        RoundedCornerShape(RadiusBlock),
                    ),
                ) {
                    Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = "发送", tint = Color.White)
                }
            }
        }
    }

    if (knowledgeOpen) {
        ModalBottomSheet(
            onDismissRequest = { knowledgeOpen = false },
            sheetState = rememberModalBottomSheetState(),
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(bottom = 24.dp)) {
                Text("知识库条目", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "答复只引用以下条目，点击可查看原文",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(8.dp))
                LoadableBlock(load = knowledgeLoad, loadingText = "加载知识库…") { knowledge ->
                    knowledge.forEachIndexed { index, source ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    knowledgeOpen = false
                                    onOpenSource(source.id)
                                }
                                .padding(vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(source.title, style = MaterialTheme.typography.titleSmall)
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    source.updatedText + " · 编号 " + source.id,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                )
                            }
                            Icon(
                                Icons.Outlined.ChevronRight,
                                contentDescription = null,
                                tint = TextTertiary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        if (index != knowledge.lastIndex) DividerLine()
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(
    message: ChatMessage,
    onOpenSource: (String) -> Unit,
    onAsk: (String) -> Unit,
    onFeedback: (Boolean) -> Unit,
) {
    val isUser = message.role == ChatRole.USER
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 320.dp),
            horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
        ) {
            Box(
                modifier = Modifier
                    .background(
                        color = if (isUser) GovBlue else MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(RadiusCard),
                    )
                    .padding(horizontal = 13.dp, vertical = 10.dp),
            ) {
                Text(
                    message.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isUser) Color.White else TextPrimary,
                )
            }
            if (!isUser && (message.confidence != null || message.noAnswer)) {
                Spacer(Modifier.height(5.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (message.noAnswer) {
                        Text(
                            "知识库没有匹配条目，建议转人工确认",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    } else {
                        val percent = ((message.confidence ?: 0.0) * 100).toInt()
                        Text(
                            "检索置信度 " + percent + "%" + if (message.intent.isNotBlank()) " · 意图 " + message.intent else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = TextTertiary,
                        )
                    }
                }
            }
            if (message.sources.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                message.sources.forEach { source ->
                    SourceTraceCard(source = source, onClick = { onOpenSource(source.id) })
                    Spacer(Modifier.height(6.dp))
                }
                Text(
                    if (message.noAnswer) "知识库相关条目（未直接命中本问题）" else "答复依据知识库条目，仅供办事参考",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextTertiary,
                )
            }
            if (!isUser && message.related.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    message.related.take(3).forEach { question ->
                        ChoiceChip(text = question, selected = false, onClick = { onAsk(question) })
                    }
                }
            }
            if (!isUser && message.messageId.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { onFeedback(true) }) {
                        Text(
                            if (message.helpful == true) "已标记有帮助" else "有帮助",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (message.helpful == true) GovGreen else TextSecondary,
                        )
                    }
                    TextButton(onClick = { onFeedback(false) }) {
                        Text(
                            if (message.helpful == false) "已标记没帮助" else "没帮助",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (message.helpful == false) MaterialTheme.colorScheme.error else TextSecondary,
                        )
                    }
                }
            }
            if (message.timeText.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(message.timeText, style = MaterialTheme.typography.labelSmall, color = TextTertiary)
            }
        }
    }
}

@Composable
private fun SourceTraceCard(source: KnowledgeSource, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(RadiusBlock))
            .border(1.dp, DividerSoft, RoundedCornerShape(RadiusBlock))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .background(GovGreenContainer, RoundedCornerShape(RadiusTag)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Outlined.AutoAwesome,
                contentDescription = null,
                tint = GovGreen,
                modifier = Modifier.size(15.dp),
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                source.title,
                style = MaterialTheme.typography.bodySmall,
                color = TextPrimary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(source.updatedText, style = MaterialTheme.typography.labelSmall, color = TextTertiary)
        }
        Icon(
            Icons.Outlined.ChevronRight,
            contentDescription = null,
            tint = TextTertiary,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
fun AgentSourceScreen(sourceId: String, onBack: () -> Unit) {
    val repo = AppContainer.agent
    // 索引（本次会话已见条目）命中就直接用；深链进来索引为空时才去后端取正文。
    var fetched by remember(sourceId) { mutableStateOf<KnowledgeSource?>(null) }
    var fetching by remember(sourceId) { mutableStateOf(false) }
    var fetchError by remember(sourceId) { mutableStateOf<String?>(null) }
    var attempt by remember(sourceId) { mutableStateOf(0) }
    LaunchedEffect(sourceId, attempt) {
        if (repo.knowledge().any { it.id == sourceId }) return@LaunchedEffect
        fetching = true
        fetchError = null
        when (val result = repo.source(sourceId)) {
            is ApiResult.Ok -> fetched = result.data
            is ApiResult.Err -> fetchError = result.errorMessage
            is ApiResult.Net -> fetchError = result.errorMessage
        }
        fetching = false
    }
    val source = repo.knowledge().firstOrNull { it.id == sourceId } ?: fetched
    var copied by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current

    Scaffold(
        containerColor = PageBackground,
        topBar = { GovTopBar(title = "溯源条目", subtitle = source?.title, onBack = onBack) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
        ) {
            if (source == null && fetching) {
                LoadingBlock(text = "正在读取知识库条目…")
                return@Column
            }
            val errorText = fetchError
            if (source == null && errorText != null) {
                ErrorBlock(message = errorText, onRetry = { attempt += 1 })
                return@Column
            }
            if (source == null) {
                EmptyState(
                    icon = Icons.Outlined.Search,
                    title = "条目不存在",
                    description = "该知识库条目可能已下架，请返回对话重新提问",
                )
                Spacer(Modifier.height(12.dp))
                OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth().height(46.dp)) {
                    Text("返回对话")
                }
                return@Column
            }

            SectionCard(title = source.title) {
                Text(
                    "生效 / 更新：" + source.updatedText,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(10.dp))
                DividerLine()
                Spacer(Modifier.height(12.dp))
                Text(source.snippet, style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
                Spacer(Modifier.height(12.dp))
                DividerLine()
                Spacer(Modifier.height(8.dp))
                InfoRow(label = "来源", value = "社区知识库已发布条目")
                Spacer(Modifier.height(6.dp))
                InfoRow(label = "条目编号", value = source.id)
            }

            Spacer(Modifier.height(12.dp))
            SoftHint("以上为知识库条目原文，智能体答复以此为唯一依据；如与最新文件冲突以正式文件为准。")

            Spacer(Modifier.height(14.dp))
            Button(
                onClick = {
                    clipboard.setText(
                        AnnotatedString(source.title + "（" + source.updatedText + "）：" + source.snippet)
                    )
                    copied = true
                },
                modifier = Modifier.fillMaxWidth().height(46.dp),
                colors = ButtonDefaults.buttonColors(containerColor = GovBlue),
            ) {
                Text("复制条目要点")
            }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth().height(46.dp)) {
                Text("返回对话")
            }
            if (copied) {
                Spacer(Modifier.height(10.dp))
                SoftHint("已复制")
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}
