package com.community.gov.feature.inspection

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import com.community.gov.app.AppContainer
import com.community.gov.core.data.DraftStore
import com.community.gov.core.data.remote.HAZARD_LEVEL_CODES
import com.community.gov.core.data.remote.HAZARD_TYPE_CODES
import com.community.gov.core.data.remote.PatrolRecordView
import com.community.gov.core.data.remote.RemoteInspectionRepository
import com.community.gov.core.data.remote.hazardLevelText
import com.community.gov.core.data.remote.hazardTypeText
import com.community.gov.core.network.ApiResult
import com.community.gov.core.network.errorMessage
import com.community.gov.core.session.Perms
import com.community.gov.core.model.HazardSuggestion
import com.community.gov.core.model.InspectionRecord
import com.community.gov.core.model.InspectionStatus
import com.community.gov.ui.components.ChoiceChip
import com.community.gov.ui.components.DividerLine
import com.community.gov.ui.components.DraftNoticeBar
import com.community.gov.ui.components.EmptyState
import com.community.gov.ui.components.FieldLabel
import com.community.gov.ui.components.GovTopBar
import com.community.gov.ui.components.InfoRow
import com.community.gov.ui.components.LoadableBlock
import com.community.gov.ui.components.LoadingBlock
import com.community.gov.ui.components.PhotoPickerRow
import com.community.gov.ui.components.PhotoStrip
import com.community.gov.ui.components.SampleDataHint
import com.community.gov.ui.components.SectionCard
import com.community.gov.ui.components.SoftHint
import com.community.gov.ui.components.StatusChip
import com.community.gov.ui.theme.GovBlue
import com.community.gov.ui.theme.PageBackground
import com.community.gov.ui.theme.DividerSoft
import com.community.gov.ui.theme.GovGreen
import com.community.gov.ui.theme.RadiusBlock
import com.community.gov.ui.theme.TextSecondary
import com.community.gov.ui.theme.TextTertiary
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// ---------------- D4 巡查记录详情 / 编辑 / 整改闭环 ----------------

@Composable
fun InspectionRecordDetailScreen(
    recordId: String,
    onOpenHazard: (String) -> Unit,
    onBack: () -> Unit,
) {
    val remoteRepo = AppContainer.inspection as? RemoteInspectionRepository
    if (remoteRepo != null) {
        RemoteRecordDetailScreen(recordId = recordId, repo = remoteRepo, onOpenHazard = onOpenHazard, onBack = onBack)
    } else {
        DemoRecordDetailScreen(recordId = recordId, onOpenHazard = onOpenHazard, onBack = onBack)
    }
}

@Composable
private fun RemoteRecordDetailScreen(
    recordId: String,
    repo: RemoteInspectionRepository,
    onOpenHazard: (String) -> Unit,
    onBack: () -> Unit,
) {
    val detailLoad = repo.detailState
    LaunchedEffect(repo, recordId) { repo.openDetail(recordId) }
    val cached = repo.view(recordId)

    Scaffold(
        containerColor = PageBackground,
        topBar = {
            GovTopBar(
                title = "巡查记录详情",
                subtitle = cached?.location?.takeIf { it.isNotBlank() } ?: ("记录 " + recordId),
                onBack = onBack,
            )
        },
    ) { inner ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner)
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
        ) {
            LoadableBlock(load = detailLoad, loadingText = "加载巡查记录…") { view ->
                when {
                    view != null && view.id == recordId -> RemoteDetailBody(view, repo, onOpenHazard)
                    detailLoad.loading -> LoadingBlock("加载巡查记录…")
                    else -> SectionCard {
                        EmptyState(
                            icon = Icons.Outlined.Search,
                            title = "记录不存在",
                            description = "该巡查记录可能已被删除，请返回台账重新选择。",
                        )
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
            SampleDataHint()
        }
    }
}

@Composable
private fun RemoteDetailBody(
    view: PatrolRecordView,
    repo: RemoteInspectionRepository,
    onOpenHazard: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var editing by remember(view.id) { mutableStateOf(false) }
    var draftPlace by remember(view.id) { mutableStateOf(view.location) }
    var draftSummary by remember(view.id) { mutableStateOf(view.description) }
    var saving by remember(view.id) { mutableStateOf(false) }
    var hint by remember(view.id) { mutableStateOf<String?>(null) }
    var rectifyContent by remember(view.id) { mutableStateOf("") }
    var rectifyPhotos by remember(view.id) { mutableStateOf<List<String>>(emptyList()) }
    var closeContent by remember(view.id) { mutableStateOf("") }
    var closePhotos by remember(view.id) { mutableStateOf<List<String>>(emptyList()) }
    var busy by remember(view.id) { mutableStateOf(false) }
    // 整改/闭环需要 patrol:hazard:rectify；无权限时按钮禁用并说明原因。
    // 本地样例模式视为有全部权限，真实模式按后端下发的权限码判断。
    val canRectifyPermission = !AppContainer.useRemote || AppContainer.session.has(Perms.PATROL_RECTIFY)
    // 0.7.9 修 A-17：记录编辑除状态判定外还要 patrol:record:update。
    val canUpdatePermission = !AppContainer.useRemote || AppContainer.session.has(Perms.PATROL_RECORD_UPDATE)

    SectionCard(
        title = "巡查基本信息",
        trailing = { StatusChip(view.statusText, inspectionStatusCodeTone(view.statusCode)) },
    ) {
        InfoRow("记录编号", view.recordNo.ifBlank { view.id })
        InfoRow("后端分类", view.categoryText.ifBlank { "—" })
        InfoRow("四类巡查类别（推导）", InspectionRoutes.parseCategory(view.patrolTypeCode).label)
        InfoRow("片区", view.areaId.ifBlank { "—" })
        if (editing && view.canEdit) {
            FieldLabel("具体地点")
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = draftPlace,
                onValueChange = { draftPlace = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
        } else {
            InfoRow("具体地点", view.location)
        }
        InfoRow("巡查时间", view.patrolTimeText)
        InfoRow("巡查人", view.patrolUserName.ifBlank { "—" })
        InfoRow("现场照片", view.photoFileIds.size.toString() + " 张")
        view.closedAtText?.let { InfoRow("闭环时间", it) }
    }

    Spacer(Modifier.height(10.dp))
    SectionCard(title = "巡查情况描述") {
        if (editing && view.canEdit) {
            OutlinedTextField(
                value = draftSummary,
                onValueChange = { draftSummary = it },
                modifier = Modifier.fillMaxWidth(),
                minLines = 4,
            )
        } else {
            Text(
                view.description.ifBlank { "—" },
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }

    Spacer(Modifier.height(10.dp))
    SectionCard(title = "记录编辑") {
        if (!canUpdatePermission) {
            SoftHint("当前账号没有修改巡查记录的权限（patrol:record:update），只能查看。")
        } else if (!view.canEdit) {
            SoftHint("后端仅允许「无隐患 / 待整改」状态修改记录，当前状态「" + view.statusText + "」不可修改。")
        } else if (editing) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = {
                        if (!saving) {
                            saving = true
                            scope.launch {
                                when (
                                    val result = repo.updateRecord(
                                        recordId = view.id,
                                        place = draftPlace,
                                        summary = draftSummary,
                                        // 空列表表示不改动照片，避免用 [] 覆盖后端已有照片。
                                        photos = emptyList(),
                                    )
                                ) {
                                    is ApiResult.Ok -> {
                                        editing = false
                                        hint = "修改已保存，已同步至台账。"
                                    }
                                    is ApiResult.Err -> hint = result.errorMessage
                                    is ApiResult.Net -> hint = result.errorMessage
                                }
                                saving = false
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                    enabled = !saving,
                    colors = ButtonDefaults.buttonColors(containerColor = GovBlue),
                ) {
                    Text(if (saving) "保存中…" else "保存修改")
                }
                OutlinedButton(
                    onClick = {
                        draftPlace = view.location
                        draftSummary = view.description
                        editing = false
                        hint = null
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("取消")
                }
            }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = {
                        draftPlace = view.location
                        draftSummary = view.description
                        editing = true
                        hint = null
                    },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("编辑地点 / 描述")
                }
                OutlinedButton(
                    onClick = { onOpenHazard(view.id) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("登记隐患")
                }
            }
        }
        hint?.let {
            Spacer(Modifier.height(8.dp))
            SoftHint(it)
        }
    }

    Spacer(Modifier.height(10.dp))
    SectionCard(title = "隐患信息") {
        if (view.hasHazard) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(view.hazardTypeLabel, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.weight(1f))
                StatusChip(view.hazardLevelLabel, hazardCodeTone(view.hazardLevelCode))
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "后端一条记录只带一个隐患：本记录即该隐患的整改载体。",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
            )
        } else {
            Text("本次巡查未登记隐患。", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            Spacer(Modifier.height(4.dp))
            SoftHint("登记隐患会以同一片区/地点/巡查时间新建一条带隐患字段的记录。")
        }
    }

    Spacer(Modifier.height(10.dp))
    SectionCard(title = "照片") {
        PhotoStrip(count = view.photoFileIds.size)
        if (view.rectificationPhotoFileIds.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text(
                "整改照片 " + view.rectificationPhotoFileIds.size + " 张",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
            )
            PhotoStrip(count = view.rectificationPhotoFileIds.size)
        }
    }

    Spacer(Modifier.height(10.dp))
    SectionCard(title = "整改轨迹（" + view.actions.size + " 条）") {
        if (view.actions.isEmpty()) {
            Text("暂无整改轨迹。", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        } else {
            view.actions.forEachIndexed { index, action ->
                if (index > 0) {
                    DividerLine(Modifier.padding(vertical = 10.dp))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StatusChip(action.statusText, inspectionStatusCodeTone(action.statusCode))
                    Spacer(Modifier.weight(1f))
                    Text(action.timeText, style = MaterialTheme.typography.labelSmall, color = TextTertiary)
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    action.content.ifBlank { "（无说明）" },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    (action.operatorName.ifBlank { "—" }) +
                        (if (action.photoCount > 0) " · 附照片 " + action.photoCount + " 张" else ""),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextTertiary,
                )
            }
        }
    }

    Spacer(Modifier.height(10.dp))
    // 无 patrol:hazard:rectify（巡查员账号）时整个区块不渲染，避免出现点不动的按钮。
    if (canRectifyPermission) SectionCard(title = "整改与闭环") {
        if (!view.canRectify && !view.canClose) {
            Text(
                "当前状态「" + view.statusText + "」无需整改/闭环操作。",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
            )
        }
        if (view.canRectify) {
            FieldLabel("整改说明")
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = rectifyContent,
                onValueChange = { rectifyContent = it },
                modifier = Modifier.fillMaxWidth(),
                minLines = 3,
                placeholder = { Text("如：已清空消防通道并划线，责任人签字确认。") },
            )
            Spacer(Modifier.height(8.dp))
            PhotoPickerRow(
                photos = rectifyPhotos,
                onPhotosChange = { rectifyPhotos = it },
                max = 9,
                label = "整改照片",
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    if (!busy) {
                        if (rectifyContent.isBlank()) {
                            hint = "请填写整改说明后再提交。"
                        } else {
                            busy = true
                            scope.launch {
                                when (val result = repo.rectify(view.id, rectifyContent, rectifyPhotos)) {
                                    is ApiResult.Ok -> {
                                        rectifyContent = ""
                                        rectifyPhotos = emptyList()
                                        hint = "整改已提交，当前状态：" + result.data.statusText + "。"
                                    }
                                    is ApiResult.Err -> hint = "整改提交失败：" + result.message
                                    is ApiResult.Net -> hint = "整改提交失败：" + result.detail
                                }
                                busy = false
                            }
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = canRectifyPermission && !busy,
                colors = ButtonDefaults.buttonColors(containerColor = GovBlue),
            ) {
                Text(if (busy) "提交中…" else "提交整改")
            }
        }
        if (view.canClose) {
            if (view.canRectify) {
                Spacer(Modifier.height(12.dp))
                DividerLine()
                Spacer(Modifier.height(12.dp))
            }
            FieldLabel("复查结论")
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = closeContent,
                onValueChange = { closeContent = it },
                modifier = Modifier.fillMaxWidth(),
                minLines = 3,
                placeholder = { Text("如：现场复查已整改到位，隐患闭环。") },
            )
            Spacer(Modifier.height(8.dp))
            PhotoPickerRow(
                photos = closePhotos,
                onPhotosChange = { closePhotos = it },
                max = 9,
                label = "复查照片",
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    if (!busy) {
                        if (closeContent.isBlank()) {
                            hint = "请填写复查结论后再闭环。"
                        } else {
                            busy = true
                            scope.launch {
                                when (val result = repo.close(view.id, closeContent, closePhotos)) {
                                    is ApiResult.Ok -> {
                                        closeContent = ""
                                        closePhotos = emptyList()
                                        hint = "已复查闭环，当前状态：" + result.data.statusText + "。"
                                    }
                                    is ApiResult.Err -> hint = "闭环失败：" + result.message
                                    is ApiResult.Net -> hint = "闭环失败：" + result.detail
                                }
                                busy = false
                            }
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = canRectifyPermission && !busy,
                colors = ButtonDefaults.buttonColors(containerColor = GovBlue),
            ) {
                Text(if (busy) "提交中…" else "复查闭环")
            }
        }
        hint?.let {
            Spacer(Modifier.height(8.dp))
            SoftHint(it)
        }
    }

    Spacer(Modifier.height(10.dp))
    SoftHint("删除巡查记录仅管理员在后台操作，移动端不提供入口。")
}

@Composable
private fun DemoRecordDetailScreen(
    recordId: String,
    onOpenHazard: (String) -> Unit,
    onBack: () -> Unit,
) {
    val recordsLoad = AppContainer.inspection.recordsState
    val record = recordsLoad.data.firstOrNull { it.id == recordId }

    Scaffold(
        containerColor = PageBackground,
        topBar = {
            GovTopBar(
                title = "巡查记录详情",
                subtitle = if (record == null) "记录不存在" else record.category.label,
                onBack = onBack,
            )
        },
    ) { inner ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner)
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
        ) {
            LoadableBlock(load = recordsLoad, loadingText = "加载巡查记录…") { records ->
                val current = records.firstOrNull { it.id == recordId }
                if (current == null) {
                    SectionCard {
                        EmptyState(
                            icon = Icons.Outlined.Search,
                            title = "记录不存在",
                            description = "该巡查记录可能已被撤回，请返回列表重新选择。",
                        )
                    }
                } else {
                    RecordDetailBody(record = current, onOpenHazard = onOpenHazard)
                }
            }

            Spacer(Modifier.height(24.dp))
            SampleDataHint()
        }
    }
}

@Composable
private fun RecordDetailBody(record: InspectionRecord, onOpenHazard: (String) -> Unit) {
    var status by remember(record.id) { mutableStateOf(record.status) }
    var hint by remember(record.id) { mutableStateOf<String?>(null) }
    val editable = status == InspectionStatus.DRAFT

    SectionCard(title = "巡查基本信息", trailing = { StatusChip(status.label, inspectionStatusTone(status)) }) {
        InfoRow("巡查类别", record.category.label)
        InfoRow("建议频次", record.category.cycle)
        InfoRow("片区 / 楼栋", record.area)
        InfoRow("具体地点", record.place)
        InfoRow("巡查时间", record.timeText)
        InfoRow("现场照片", record.photoCount.toString() + " 张")
        InfoRow("记录编号", record.id)
    }

    Spacer(Modifier.height(10.dp))
    SectionCard(title = "巡查情况描述") {
        Text(record.summary, style = MaterialTheme.typography.bodyMedium)
    }

    Spacer(Modifier.height(10.dp))
    SectionCard(title = "隐患列表（" + record.hazards.size + " 条）") {
        if (record.hazards.isEmpty()) {
            Text(
                "本次巡查未登记隐患。",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
            )
        } else {
            record.hazards.forEachIndexed { index, hazard ->
                if (index > 0) {
                    DividerLine(Modifier.padding(vertical = 10.dp))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(hazard.type, style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.weight(1f))
                    StatusChip(hazard.level.label, hazardTone(hazard.level))
                }
                Spacer(Modifier.height(3.dp))
                Text(hazard.description, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                Spacer(Modifier.height(2.dp))
                Text(
                    "整改建议：" + hazard.suggestion,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextTertiary,
                )
            }
        }
    }

    Spacer(Modifier.height(10.dp))
    SectionCard(title = "现场照片") {
        PhotoStrip(count = record.photoCount)
    }

    Spacer(Modifier.height(10.dp))
    SectionCard(title = "台账状态") {
        if (editable) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = {
                        status = InspectionStatus.SUBMITTED
                        hint = "已提交（离线样例），不会写入后端。"
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = GovBlue),
                ) {
                    Text("提交")
                }
                OutlinedButton(
                    onClick = { onOpenHazard(record.id) },
                    modifier = Modifier.weight(1f),
                ) {
                    Text("登记隐患")
                }
            }
        } else {
            SoftHint("已提交至台账，移动端不可修改。整改与闭环需要连接真实后端。")
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = { onOpenHazard(record.id) }, modifier = Modifier.fillMaxWidth()) {
                Text("继续登记隐患")
            }
        }

        hint?.let {
            Spacer(Modifier.height(10.dp))
            SoftHint(it)
        }
    }
}

// ---------------- D5 隐患登记（一条隐患 = 一条巡查记录） ----------------

private val hazardJson = Json { ignoreUnknownKeys = true }

/** 隐患登记草稿：只存后端码值，等级码用后端 hazard_level。 */
@Serializable
private data class InspectionHazardDraft(
    val hazardTypeCode: String = "",
    val hazardLevelCode: String = "",
    val description: String = "",
    val photos: List<String> = emptyList(),
)

@Composable
fun InspectionHazardScreen(
    recordId: String,
    onSubmit: (Int) -> Unit,
    onBack: () -> Unit,
) {
    val repo = AppContainer.inspection
    val agent = AppContainer.agent
    val remoteRepo = repo as? RemoteInspectionRepository
    // NEW：新增记录尚未落库。后端一条记录只带一个隐患，必须挂在已入库的记录上。
    val landedId = recordId.takeIf { it.isNotBlank() && it != InspectionRoutes.NEW_RECORD_ID }
    val masterView = landedId?.let { remoteRepo?.view(it) }
    val demoRecord = if (remoteRepo == null) {
        repo.records().firstOrNull { it.id == recordId }
    } else {
        null
    }
    val context = LocalContext.current
    val draftKey = "inspection.hazard." + recordId
    var typeCode by remember(draftKey) { mutableStateOf(HAZARD_TYPE_CODES.first()) }
    var levelCode by remember(draftKey) { mutableStateOf("MEDIUM") }
    var description by remember(draftKey) { mutableStateOf("") }
    var photos by remember(draftKey) { mutableStateOf<List<String>>(emptyList()) }
    var hint by remember(draftKey) { mutableStateOf<String?>(null) }
    var draftAt by remember(draftKey) { mutableStateOf(DraftStore.savedAtText(context, draftKey)) }
    var submitting by remember(draftKey) { mutableStateOf(false) }
    var suggesting by remember(draftKey) { mutableStateOf(false) }
    var suggestion by remember(draftKey) { mutableStateOf<HazardSuggestion?>(null) }
    var suggestError by remember(draftKey) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val canSubmit = remoteRepo == null || landedId != null

    fun persistDraft() {
        if (description.isBlank() && photos.isEmpty()) return
        val draft = InspectionHazardDraft(
            hazardTypeCode = typeCode,
            hazardLevelCode = levelCode,
            description = description,
            photos = photos,
        )
        if (!DraftStore.save(context, draftKey, hazardJson.encodeToString(InspectionHazardDraft.serializer(), draft))) {
            hint = "草稿写入失败，请检查本机存储后重试。"
        }
    }

    fun restoreDraft() {
        val json = DraftStore.load(context, draftKey)
        val draft = json?.let {
            runCatching { hazardJson.decodeFromString(InspectionHazardDraft.serializer(), it) }.getOrNull()
        }
        if (draft == null) {
            hint = "草稿内容读取失败，请重新填写。"
        } else {
            typeCode = if (draft.hazardTypeCode in HAZARD_TYPE_CODES) draft.hazardTypeCode else HAZARD_TYPE_CODES.first()
            levelCode = if (draft.hazardLevelCode in HAZARD_LEVEL_CODES) draft.hazardLevelCode else "MEDIUM"
            description = draft.description
            photos = draft.photos
            hint = "已恢复本地草稿，隐患照片 " + photos.size + " 张。"
        }
        draftAt = null
    }

    Scaffold(
        containerColor = PageBackground,
        topBar = {
            GovTopBar(
                title = "登记隐患",
                subtitle = masterView?.location?.takeIf { it.isNotBlank() }
                    ?: (if (landedId != null) "记录 " + landedId else "新增巡查记录 · 待提交"),
                onBack = {
                    persistDraft()
                    onBack()
                },
            )
        },
    ) { inner ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner)
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
        ) {
            if (draftAt != null) {
                DraftNoticeBar(
                    savedAt = draftAt!!,
                    onRestore = { restoreDraft() },
                    onDiscard = {
                        DraftStore.clear(context, draftKey)
                        draftAt = null
                        hint = "本地草稿已丢弃。"
                    },
                )
                Spacer(Modifier.height(10.dp))
            }

            SectionCard(title = "所属记录") {
                when {
                    masterView != null -> {
                        InfoRow("记录编号", masterView.recordNo.ifBlank { masterView.id })
                        InfoRow("地点", masterView.location)
                        InfoRow("巡查时间", masterView.patrolTimeText)
                        InfoRow("当前状态", masterView.statusText)
                    }
                    demoRecord != null -> {
                        InfoRow("巡查类别", demoRecord.category.label)
                        InfoRow("具体地点", demoRecord.place)
                        InfoRow("巡查时间", demoRecord.timeText)
                    }
                    landedId != null -> Text(
                        "记录 " + landedId + " 的详情尚未加载，隐患记录会沿用该记录的片区/地点/巡查时间（以服务端为准）。",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                    else -> Text(
                        "新增巡查记录尚未提交：请先提交巡查记录，再登记隐患。",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            SectionCard(title = "隐患信息") {
                FieldLabel("隐患类型")
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HAZARD_TYPE_CODES.forEach { code ->
                        ChoiceChip(
                            text = hazardTypeText(code),
                            selected = code == typeCode,
                            onClick = { typeCode = code },
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                FieldLabel("隐患等级")
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    HAZARD_LEVEL_CODES.forEach { code ->
                        ChoiceChip(
                            text = hazardLevelText(code),
                            selected = code == levelCode,
                            onClick = { levelCode = code },
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                FieldLabel("隐患描述")
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 3,
                    placeholder = { Text("如：消防通道被纸箱占用，宽度不足 0.8 米。") },
                )
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(
                        onClick = {
                            val text = description.trim()
                            if (text.isEmpty()) {
                                suggestError = "请先填写隐患描述，再让智能体给建议。"
                            } else if (!suggesting) {
                                suggesting = true
                                suggestError = null
                                scope.launch {
                                    when (
                                        val result = agent.suggestHazard(
                                            description = text,
                                            category = masterView?.categoryCode?.takeIf { it.isNotBlank() },
                                            patrolType = masterView?.patrolTypeCode?.takeIf { it.isNotBlank() },
                                            photoIds = photos.filter { it.length == 36 },
                                        )
                                    ) {
                                        is ApiResult.Ok -> suggestion = result.data
                                        is ApiResult.Err -> suggestError = result.errorMessage
                                        is ApiResult.Net -> suggestError = result.errorMessage
                                    }
                                    suggesting = false
                                }
                            }
                        },
                        enabled = !suggesting,
                    ) { Text(if (suggesting) "分析中…" else "智能建议类型与等级") }
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "关键词规则匹配，仅供参考",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextTertiary,
                    )
                }
                suggestError?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
                suggestion?.let { current ->
                    Spacer(Modifier.height(8.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(RadiusBlock))
                            .border(1.dp, DividerSoft, RoundedCornerShape(RadiusBlock))
                            .padding(12.dp),
                    ) {
                        Text(
                            if (current.hazardType == null) {
                                "未识别到隐患类型与等级，请人工选择。"
                            } else {
                                "建议：" + hazardTypeText(current.hazardType) + " · " + hazardLevelText(current.hazardLevel) +
                                    "（置信度 " + (current.confidence * 100).toInt() + "%）"
                            },
                            style = MaterialTheme.typography.titleSmall,
                        )
                        if (current.hits.isNotEmpty()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "命中关键词：" + current.hits.joinToString("、"),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                        }
                        if (current.advice.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "提示：" + current.advice,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            current.disclaimer.ifBlank { "智能体结果仅供参考，请人工确认" },
                            style = MaterialTheme.typography.labelSmall,
                            color = TextTertiary,
                        )
                        if (current.decision == "PENDING" && current.hazardType != null) {
                            Spacer(Modifier.height(8.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Button(
                                    onClick = {
                                        val type = current.hazardType
                                        val level = current.hazardLevel
                                        if (type in HAZARD_TYPE_CODES && level != null && level in HAZARD_LEVEL_CODES) {
                                            typeCode = type
                                            levelCode = level
                                            scope.launch {
                                                when (val feedback = agent.hazardFeedback(current.id, "ACCEPTED")) {
                                                    is ApiResult.Ok -> {
                                                        suggestion = current.copy(decision = "ACCEPTED")
                                                        hint = "已采纳建议：" + hazardTypeText(type) + " · " + hazardLevelText(level) + "。"
                                                    }
                                                    is ApiResult.Err -> suggestError = "建议反馈失败：" + feedback.errorMessage
                                                    is ApiResult.Net -> suggestError = "建议反馈失败，请检查网络后重试。"
                                                }
                                            }
                                        } else {
                                            hint = "建议的类型/等级不在本页可选范围，请人工选择后提交。"
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = GovBlue),
                                ) { Text("采纳") }
                                Spacer(Modifier.width(10.dp))
                                OutlinedButton(
                                    onClick = {
                                        scope.launch {
                                            when (val result = agent.hazardFeedback(current.id, "REJECTED")) {
                                                is ApiResult.Ok -> suggestion = current.copy(decision = "REJECTED")
                                                is ApiResult.Err -> suggestError = "建议反馈失败：" + result.errorMessage
                                                is ApiResult.Net -> suggestError = "建议反馈失败，请检查网络后重试。"
                                            }
                                        }
                                    },
                                ) { Text("不采纳") }
                            }
                        } else {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                when (current.decision) {
                                    "ACCEPTED" -> "已采纳该建议"
                                    "MODIFIED" -> "已修改后采纳"
                                    "REJECTED" -> "已拒绝该建议"
                                    else -> current.decision
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = GovGreen,
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            SectionCard(title = "隐患照片") {
                PhotoPickerRow(
                    photos = photos,
                    onPhotosChange = { photos = it },
                    max = 9,
                    label = "隐患照片",
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    if (photos.isEmpty()) "后端最多 9 张，提交时先上传换 file_id。" else "已选 " + photos.size + " 张。",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextTertiary,
                )
            }

            Spacer(Modifier.height(10.dp))
            SoftHint(
                "后端一条隐患对应一条巡查记录：提交后会以本记录的片区/地点/巡查时间新建一条带隐患字段的记录，" +
                    "台账随后重新拉取。",
            )

            if (!canSubmit) {
                Spacer(Modifier.height(6.dp))
                SoftHint("请先提交巡查记录，才能登记隐患。")
            }

            hint?.let {
                Spacer(Modifier.height(10.dp))
                SoftHint(it)
            }

            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = {
                        persistDraft()
                        hint = "草稿已保存到本地（" + (DraftStore.savedAtText(context, draftKey) ?: "刚刚") + "）。"
                    },
                    modifier = Modifier.weight(1f),
                    enabled = !submitting,
                ) {
                    Text("保存草稿")
                }
                Button(
                    onClick = {
                        if (!submitting) {
                            if (description.isBlank()) {
                                hint = "请填写隐患描述后再提交。"
                            } else if (remoteRepo == null) {
                                DraftStore.clear(context, draftKey)
                                draftAt = null
                                onSubmit(1)
                            } else if (landedId != null) {
                                submitting = true
                                scope.launch {
                                    when (
                                        val created = remoteRepo.createHazardRecord(
                                            recordId = landedId,
                                            hazardTypeCode = typeCode,
                                            hazardLevelCode = levelCode,
                                            description = description,
                                            photos = photos,
                                        )
                                    ) {
                                        is ApiResult.Ok -> {
                                            DraftStore.clear(context, draftKey)
                                            draftAt = null
                                            onSubmit(1)
                                        }
                                        is ApiResult.Err -> hint = "隐患入库失败：" + created.message
                                        is ApiResult.Net -> hint = "隐患入库失败：" + created.detail
                                    }
                                    submitting = false
                                }
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                    enabled = canSubmit && !submitting,
                    colors = ButtonDefaults.buttonColors(containerColor = GovBlue),
                ) {
                    Text(if (submitting) "提交中…" else "提交隐患")
                }
            }

            Spacer(Modifier.height(24.dp))
            SampleDataHint()
        }
    }
}
