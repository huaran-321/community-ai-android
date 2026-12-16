package com.community.gov.feature.patrol

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.unit.dp
import com.community.gov.core.data.DraftStore
import com.community.gov.core.model.TeamIncident
import com.community.gov.app.AppContainer
import com.community.gov.core.network.ApiResult
import com.community.gov.core.network.errorMessage
import com.community.gov.core.session.Perms
import com.community.gov.ui.components.ChoiceChip
import com.community.gov.ui.components.DividerLine
import com.community.gov.ui.components.GovTopBar
import com.community.gov.ui.components.InfoRow
import com.community.gov.ui.components.LoadableBlock
import com.community.gov.ui.components.MetricTile
import com.community.gov.ui.components.PhotoPickerRow
import com.community.gov.ui.components.SampleDataHint
import com.community.gov.ui.components.SectionCard
import com.community.gov.ui.components.SoftHint
import com.community.gov.ui.components.StatusChip
import com.community.gov.ui.theme.GovRed
import com.community.gov.ui.theme.TextSecondary
import com.community.gov.ui.theme.TextTertiary
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 联防队 5 个页面（契约 v1.6 §11）：点位签到/签退、打卡台账、异常上报。
 * 真实模式下所有数据来自 /api/v1/team 各接口；离线样例由 FakePatrolRepository 提供同一形状。
 */

private val patrolJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

/** 异常上报草稿（未提交内容落盘，回来可续填）。 */
@Serializable
private data class PatrolIncidentDraft(
    val title: String = "",
    val description: String = "",
    val pointId: String? = null,
    val photos: List<String> = emptyList(),
)

private const val DRAFT_INCIDENT = "patrol.incident"

/** 打卡台账三态：远端读 /api/v1/team/checkins，离线读样例班次。 */
@Composable
private fun PatrolLedgerBlock(
    modifier: Modifier = Modifier,
    content: @Composable (List<PatrolCheckinRow>) -> Unit,
) {
    val remoteLedger = PatrolUiState.remoteLedger
    if (remoteLedger != null) {
        LoadableBlock(
            load = remoteLedger,
            modifier = modifier,
            loadingText = "正在加载打卡台账…",
        ) { content(PatrolUiState.rowsOf(it)) }
    } else {
        LoadableBlock(
            load = PatrolUiState.sampleLedger,
            modifier = modifier,
            loadingText = "正在加载打卡台账…",
        ) { content(PatrolUiState.rowsOfSample(it)) }
    }
}

@Composable
private fun TipLine(text: String, isError: Boolean) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = if (isError) GovRed else MaterialTheme.colorScheme.primary,
    )
}

@Composable
private fun NoticeLine(text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Text("·", style = MaterialTheme.typography.bodySmall, color = TextTertiary)
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
    }
}

/** E1/E4 顶部状态：由打卡台账最新一条的 status 推导，不伪造上下岗时间。 */
@Composable
private fun DutyBanner(modifier: Modifier = Modifier) {
    // 冷启动时首页不经过「打卡台账」页，必须在这里主动拉一次，否则恒显「未上岗 / 0 条」（DEF-04）。
    val ledger = PatrolUiState.remoteLedger
    LaunchedEffect(ledger) {
        if (ledger != null && ledger.isRemote && ledger.version == 0 && ledger.error == null) ledger.refresh()
    }
    val latest = PatrolUiState.latest
    val statusCode = latest?.statusCode.orEmpty()
    SectionCard(modifier = modifier, title = "签到状态") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(PatrolUiState.statusText(), style = MaterialTheme.typography.titleMedium)
                Text(
                    when {
                        latest == null -> "台账里还没有签到记录，选择点位后签到。"
                        latest.onDuty -> "签到 ${latest.checkinText} · ${latest.pointName}"
                        else -> "签退 ${latest.checkoutText ?: "—"} · ${latest.pointName}"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
            if (latest != null) StatusChip(checkinStatusText(statusCode), checkinStatusTone(statusCode))
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricTile("打卡记录", "${PatrolUiState.rows().size} 条", modifier = Modifier.weight(1f))
            MetricTile("异常上报", "${PatrolUiState.incidents().size} 条", modifier = Modifier.weight(1f))
            MetricTile("当班时长", PatrolUiState.dutyDurationText(), modifier = Modifier.weight(1f))
        }
    }
}

/** 打卡台账单行：时间一律来自后端 checkin_at / checkout_at。 */
@Composable
private fun CheckinRowItem(row: PatrolCheckinRow) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                row.pointName.ifBlank { "未记录点位" },
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.weight(1f),
            )
            StatusChip(checkinStatusText(row.statusCode), checkinStatusTone(row.statusCode))
        }
        InfoRow("签到", row.checkinText)
        InfoRow("签退", row.checkoutText ?: "未签退")
        if (row.areaId.isNotBlank()) InfoRow("片区", row.areaId)
        if (row.remark.isNotBlank()) InfoRow("备注", row.remark)
        if (row.photoCount > 0) InfoRow("照片", "${row.photoCount} 张")
    }
    DividerLine()
}

@Composable
private fun IncidentRowItem(incident: TeamIncident) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                incident.id.ifBlank { "—" },
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.weight(1f),
            )
            StatusChip(incidentStatusText(incident.status), incidentStatusTone(incident.status))
        }
        Text(incident.title, style = MaterialTheme.typography.titleSmall)
        if (incident.description.isNotBlank()) {
            Text(incident.description, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                incident.pointName.ifBlank { "未指定点位" },
                style = MaterialTheme.typography.bodySmall,
                color = TextTertiary,
                modifier = Modifier.weight(1f),
            )
            Text(
                incident.timeText.ifBlank { "—" },
                style = MaterialTheme.typography.bodySmall,
                color = TextTertiary,
            )
        }
        if (incident.photoCount > 0) {
            Text("照片 ${incident.photoCount} 张", style = MaterialTheme.typography.bodySmall, color = TextTertiary)
        }
    }
    DividerLine()
}

/**
 * 异常上报表单（E3 内嵌 + NEW_RECORD 独立页共用）：
 * 标题/描述必填、点位可选、照片最多 3 张，提交时先换 file_id 再 POST /api/v1/team/incidents。
 */
@Composable
private fun IncidentForm(
    modifier: Modifier = Modifier,
    onSubmitted: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        val points = PatrolUiState.pointsState
        if (points.isRemote && points.version == 0 && points.error == null) points.refresh()
    }
    val restored = remember {
        runCatching {
            DraftStore.load(context, DRAFT_INCIDENT)?.let {
                patrolJson.decodeFromString(PatrolIncidentDraft.serializer(), it)
            }
        }.getOrNull()
    }
    var title by remember { mutableStateOf(restored?.title.orEmpty()) }
    var description by remember { mutableStateOf(restored?.description.orEmpty()) }
    var pointId by remember { mutableStateOf(restored?.pointId) }
    var photos by remember { mutableStateOf(restored?.photos.orEmpty()) }
    var submitting by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var successNo by remember { mutableStateOf<String?>(null) }
    var draftHint by remember {
        mutableStateOf(!restored?.title.isNullOrBlank() || !restored?.description.isNullOrBlank())
    }

    fun persistDraft() {
        runCatching {
            DraftStore.save(
                context,
                DRAFT_INCIDENT,
                patrolJson.encodeToString(
                    PatrolIncidentDraft.serializer(),
                    PatrolIncidentDraft(title, description, pointId, photos),
                ),
            )
        }
    }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (draftHint) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                SoftHint("已恢复上次未提交的草稿", modifier = Modifier.weight(1f))
                TextButton(onClick = {
                    title = ""
                    description = ""
                    pointId = null
                    photos = emptyList()
                    DraftStore.clear(context, DRAFT_INCIDENT)
                    draftHint = false
                }) { Text("丢弃") }
            }
        }
        OutlinedTextField(
            value = title,
            onValueChange = {
                title = it
                persistDraft()
            },
            label = { Text("标题（必填）") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = description,
            onValueChange = {
                description = it
                persistDraft()
            },
            label = { Text("情况描述（必填）") },
            minLines = 3,
            modifier = Modifier.fillMaxWidth(),
        )
        Text("点位（可选）", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ChoiceChip("不指定点位", pointId == null, onClick = {
                pointId = null
                persistDraft()
            })
            PatrolUiState.pointsState.data.forEach { point ->
                ChoiceChip(point.name, pointId == point.id, onClick = {
                    pointId = point.id
                    persistDraft()
                })
            }
        }
        PhotoPickerRow(
            photos = photos,
            onPhotosChange = {
                photos = it
                persistDraft()
            },
            max = 3,
            hint = "最多 3 张 · 提交时自动上传",
        )
        errorText?.let { TipLine(it, isError = true) }
        successNo?.let { TipLine("上报成功，单号 $it", isError = false) }
        Button(
            onClick = {
                submitting = true
                errorText = null
                successNo = null
                scope.launch {
                    when (val result = PatrolUiState.reportIncident(title, description, pointId, photos)) {
                        is ApiResult.Ok -> {
                            successNo = result.data
                            title = ""
                            description = ""
                            pointId = null
                            photos = emptyList()
                            draftHint = false
                            DraftStore.clear(context, DRAFT_INCIDENT)
                            onSubmitted(result.data)
                        }
                        is ApiResult.Err -> errorText = result.errorMessage
                        is ApiResult.Net -> errorText = result.errorMessage
                    }
                    submitting = false
                }
            },
            enabled = title.isNotBlank() && description.isNotBlank() && !submitting,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (submitting) "提交中…" else "提交上报")
        }
    }
}

/** E1 上岗签到：必须先选点位（§11.3 point_id 必填）。 */
@Composable
fun PatrolOnDutyScreen(
    onOpenCheckin: () -> Unit,
    onOpenNew: () -> Unit,
    onOpenOffDuty: () -> Unit,
    onOpenRecords: () -> Unit,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var photos by remember { mutableStateOf(listOf<String>()) }
    var submitting by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var tipText by remember { mutableStateOf<String?>(null) }
    val selected = PatrolUiState.selectedPoint()
    // 真实模式按后端下发的权限码决定保留哪些区块；本地样例模式视为有全部权限。
    val canCheckin = !AppContainer.useRemote || AppContainer.session.has(Perms.TEAM_CHECKIN_CREATE)
    val canReadCheckin = !AppContainer.useRemote || AppContainer.session.has(Perms.TEAM_CHECKIN_READ)
    val canReportIncident = !AppContainer.useRemote || AppContainer.session.has(Perms.TEAM_INCIDENT_CREATE)

    Scaffold(
        topBar = {
            GovTopBar("上岗签到", "联防队 · 点位签到", onBack, actions = {
                if (canReadCheckin) TextButton(onClick = onOpenRecords) { Text("我的记录") }
            })
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            DutyBanner()

            if (!canCheckin) {
                SoftHint("当前账号没有上岗签到权限（team:checkin:create），签到表单已隐藏。")
            }
            if (canCheckin) {
            SectionCard(title = "选择签到点位") {
                LoadableBlock(
                    load = PatrolUiState.pointsState,
                    loadingText = "正在加载本片区点位…",
                    emptyText = "本片区暂无启用点位，请联系管理员。",
                    isEmpty = { it.isEmpty() },
                ) { points ->
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            points.forEach { point ->
                                ChoiceChip(
                                    text = point.name,
                                    selected = point.id == PatrolUiState.selectedPointId,
                                    onClick = { PatrolUiState.selectPoint(point.id) },
                                )
                            }
                        }
                        SoftHint(
                            if (selected == null) {
                                "请先选择点位"
                            } else {
                                "已选：${selected.name}（片区 ${selected.areaId.ifBlank { "—" }}）"
                            },
                        )
                    }
                }
            }

            SectionCard(title = "签到备注（可选）") {
                OutlinedTextField(
                    value = PatrolUiState.checkinRemark,
                    onValueChange = { PatrolUiState.checkinRemark = it },
                    label = { Text("备注") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            SectionCard(title = "签到照片（可选）") {
                PhotoPickerRow(
                    photos = photos,
                    onPhotosChange = { photos = it },
                    max = 1,
                    hint = "最多 1 张 · 签到前自动上传",
                )
            }

            errorText?.let { TipLine(it, isError = true) }
            tipText?.let { TipLine(it, isError = false) }

            Button(
                onClick = {
                    val pointId = PatrolUiState.selectedPointId ?: return@Button
                    submitting = true
                    errorText = null
                    tipText = null
                    scope.launch {
                        when (val result = PatrolUiState.checkIn(pointId, photos.firstOrNull(), PatrolUiState.checkinRemark)) {
                            is ApiResult.Ok -> {
                                tipText = result.data
                                photos = emptyList()
                            }
                            is ApiResult.Err -> errorText = result.errorMessage
                            is ApiResult.Net -> errorText = result.errorMessage
                        }
                        submitting = false
                    }
                },
                enabled = PatrolUiState.selectedPointId != null && !PatrolUiState.onDuty && !submitting,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (submitting) "签到中…" else "上岗签到")
            }

            when {
                PatrolUiState.onDuty -> SoftHint("当前已处于在岗状态，需先签退才能再次签到（后端返回 40904）。")
                PatrolUiState.selectedPointId == null -> SoftHint("请先选择点位")
            }

            SectionCard(title = "签到须知") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    NoticeLine("签到点位来自本片区启用点位接口，不支持手动填写。")
                    NoticeLine("同一队员存在未签退记录时不能重复签到。")
                    NoticeLine("照片会先上传为文件再提交，接口只收 file_id。")
                }
            }

            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (canReadCheckin) OutlinedButton(onClick = onOpenCheckin, modifier = Modifier.weight(1f)) { Text("打卡台账") }
                if (canReportIncident) OutlinedButton(onClick = onOpenNew, modifier = Modifier.weight(1f)) { Text("异常上报") }
            }
            if (canCheckin) OutlinedButton(onClick = onOpenOffDuty, modifier = Modifier.fillMaxWidth()) { Text("下岗签退") }

            SampleDataHint()
        }
    }
}

/** E2 打卡台账（只读，读 /api/v1/team/checkins 真实字段）。 */
@Composable
fun PatrolCheckinScreen(
    onOpenNew: () -> Unit,
    onOpenRecords: () -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(
        topBar = {
            GovTopBar("打卡台账", "联防队 · 签到/签退记录", onBack, actions = {
                TextButton(onClick = onOpenRecords) { Text("我的记录") }
            })
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            DutyBanner()

            SectionCard(title = "最近打卡") {
                PatrolLedgerBlock { rows ->
                    if (rows.isEmpty()) {
                        SoftHint("还没有打卡记录，回到上岗签到页选择点位签到。")
                    } else {
                        Column {
                            rows.take(20).forEach { CheckinRowItem(it) }
                        }
                    }
                }
            }

            if (!AppContainer.useRemote || AppContainer.session.has(Perms.TEAM_INCIDENT_CREATE)) {
                OutlinedButton(onClick = onOpenNew, modifier = Modifier.fillMaxWidth()) { Text("异常上报") }
            }
            SampleDataHint()
        }
    }
}

/** NEW_RECORD 路由：异常上报（§11.4）。 */
@Composable
fun PatrolNewRecordScreen(
    onOpenCheckin: () -> Unit,
    onOpenRecords: () -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(
        topBar = {
            GovTopBar("异常上报", "联防队 · 现场问题上报", onBack, actions = {
                TextButton(onClick = onOpenRecords) { Text("我的记录") }
            })
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!AppContainer.useRemote || AppContainer.session.has(Perms.TEAM_INCIDENT_CREATE)) {
                SectionCard(title = "上报内容") {
                    IncidentForm()
                }
            } else {
                SoftHint("当前账号没有异常上报权限（team:incident:create），上报表单已隐藏。")
            }

            SectionCard(title = "最近上报") {
                LoadableBlock(load = PatrolUiState.incidentsState, loadingText = "正在加载异常上报…") {
                    val list = PatrolUiState.incidents()
                    if (list.isEmpty()) {
                        SoftHint("还没有上报记录。")
                    } else {
                        Column { list.take(3).forEach { IncidentRowItem(it) } }
                    }
                }
            }

            if (!AppContainer.useRemote || AppContainer.session.has(Perms.TEAM_CHECKIN_READ)) {
                OutlinedButton(onClick = onOpenCheckin, modifier = Modifier.fillMaxWidth()) { Text("打卡台账") }
            }
            SampleDataHint()
        }
    }
}

/** E4 下岗签退：后端按未签退记录自动匹配点位（§11.3 check-out）。 */
@Composable
fun PatrolOffDutyScreen(
    onOpenOnDuty: () -> Unit,
    onOpenRecords: () -> Unit,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var photos by remember { mutableStateOf(listOf<String>()) }
    var remark by remember { mutableStateOf("") }
    var submitting by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var tipText by remember { mutableStateOf<String?>(null) }
    val onDuty = PatrolUiState.onDuty

    Scaffold(
        topBar = {
            GovTopBar("下岗签退", "联防队 · 签到台账", onBack, actions = {
                TextButton(onClick = onOpenRecords) { Text("我的记录") }
            })
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            DutyBanner()

            SectionCard(title = "当班信息") {
                PatrolLedgerBlock { rows ->
                    val latest = rows.firstOrNull()
                    if (latest == null) {
                        SoftHint("还没有签到记录。")
                    } else {
                        InfoRow("点位", latest.pointName.ifBlank { "—" })
                        InfoRow("签到时间", latest.checkinText)
                        InfoRow("签退时间", latest.checkoutText ?: "未签退")
                        InfoRow("当班时长", PatrolUiState.dutyDurationText())
                    }
                }
            }

            SectionCard(title = "签退照片与备注（可选）") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PhotoPickerRow(
                        photos = photos,
                        onPhotosChange = { photos = it },
                        max = 1,
                        hint = "最多 1 张 · 签退前自动上传",
                    )
                    OutlinedTextField(
                        value = remark,
                        onValueChange = { remark = it },
                        label = { Text("备注") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            errorText?.let { TipLine(it, isError = true) }
            tipText?.let { TipLine(it, isError = false) }

            Button(
                onClick = {
                    submitting = true
                    errorText = null
                    tipText = null
                    scope.launch {
                        when (val result = PatrolUiState.checkOut(photos.firstOrNull(), remark)) {
                            is ApiResult.Ok -> {
                                tipText = result.data
                                photos = emptyList()
                                remark = ""
                            }
                            is ApiResult.Err -> errorText = result.errorMessage
                            is ApiResult.Net -> errorText = result.errorMessage
                        }
                        submitting = false
                    }
                },
                enabled = onDuty && !submitting,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (submitting) "签退中…" else "下岗签退")
            }

            if (!onDuty) SoftHint("当前没有未签退的打卡记录，无需签退（后端返回 42201）。")

            SectionCard(title = "签退说明") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    NoticeLine("签退不需要再选点位，后端按当前未签退记录自动匹配。")
                    NoticeLine("签退成功后台账里这条记录的 status 变为 CHECKED_OUT。")
                }
            }

            OutlinedButton(onClick = onOpenOnDuty, modifier = Modifier.fillMaxWidth()) { Text("去上岗签到") }
            SampleDataHint()
        }
    }
}

/** E3 我的记录：打卡登记 + 异常上报（含上报表单）。 */
@Composable
fun PatrolRecordsScreen(onBack: () -> Unit) {
    var tab by remember { mutableStateOf(0) }
    val incidents = PatrolUiState.incidents()

    Scaffold(topBar = { GovTopBar("我的记录", "打卡登记 · 异常上报", onBack) }) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ChoiceChip("打卡登记", tab == 0, onClick = { tab = 0 })
                ChoiceChip("异常上报", tab == 1, onClick = { tab = 1 })
            }

            SectionCard(title = "概览") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile("打卡记录", "${PatrolUiState.rows().size} 条", modifier = Modifier.weight(1f))
                    MetricTile("异常上报", "${incidents.size} 条", modifier = Modifier.weight(1f))
                    MetricTile(
                        "待处置",
                        "${incidents.count { it.status == IncidentStatus.OPEN }} 条",
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            if (tab == 0) {
                SectionCard(title = "打卡登记") {
                    PatrolLedgerBlock { rows ->
                        if (rows.isEmpty()) {
                            SoftHint("还没有打卡记录。")
                        } else {
                            Column { rows.take(30).forEach { CheckinRowItem(it) } }
                        }
                    }
                }
            } else {
                SectionCard(title = "上报异常") {
                    IncidentForm()
                }
                SectionCard(title = "异常上报记录") {
                    LoadableBlock(load = PatrolUiState.incidentsState, loadingText = "正在加载异常上报…") {
                        if (incidents.isEmpty()) {
                            SoftHint("还没有上报记录。")
                        } else {
                            Column { incidents.forEach { IncidentRowItem(it) } }
                        }
                    }
                }
            }

            SampleDataHint()
        }
    }
}
