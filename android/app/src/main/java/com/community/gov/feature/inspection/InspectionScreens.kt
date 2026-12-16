package com.community.gov.feature.inspection

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.outlined.Apartment
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.community.gov.app.AppContainer
import com.community.gov.core.data.DraftStore
import com.community.gov.core.data.InspectionRepository
import com.community.gov.core.data.remote.PatrolRecordView
import com.community.gov.core.data.remote.RemoteInspectionRepository
import com.community.gov.core.data.remote.STATUS_CLOSED
import com.community.gov.core.data.remote.STATUS_NORMAL
import com.community.gov.core.data.remote.STATUS_OPEN
import com.community.gov.core.data.remote.STATUS_RECTIFYING
import com.community.gov.core.data.remote.patrolStatusText
import com.community.gov.core.model.HazardLevel
import com.community.gov.core.model.InspectionCategory
import com.community.gov.core.model.InspectionRecord
import com.community.gov.core.model.InspectionStatus
import com.community.gov.core.model.TodoTone
import com.community.gov.core.network.ApiResult
import com.community.gov.core.session.Perms
import com.community.gov.ui.components.ChoiceChip
import com.community.gov.ui.components.DraftNoticeBar
import com.community.gov.ui.components.EmptyState
import com.community.gov.ui.components.FieldLabel
import com.community.gov.ui.components.GovTopBar
import com.community.gov.ui.components.LoadableBlock
import com.community.gov.ui.components.LocationTimeRow
import com.community.gov.ui.components.PhotoPickerRow
import com.community.gov.ui.components.SampleDataHint
import com.community.gov.ui.components.SectionCard
import com.community.gov.ui.components.SoftHint
import com.community.gov.ui.components.StatusChip
import com.community.gov.ui.theme.GovBlue
import com.community.gov.ui.theme.GovBlueContainer
import com.community.gov.ui.theme.GovHeaderGradient
import com.community.gov.ui.theme.GovRed
import com.community.gov.ui.theme.GovRedContainer
import com.community.gov.ui.theme.PageBackground
import com.community.gov.ui.theme.RadiusBlock
import com.community.gov.ui.theme.RadiusCard
import com.community.gov.ui.theme.RadiusChip
import com.community.gov.ui.theme.TextSecondary
import com.community.gov.ui.theme.TextTertiary
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// ---------------- 共用：等级/状态配色与派生计数 ----------------

// 隐患等级配色：一般=INFO、中=WARNING、重大/特别重大=DANGER
internal fun hazardTone(level: HazardLevel): TodoTone = when (level) {
    HazardLevel.LOW -> TodoTone.INFO
    HazardLevel.MEDIUM -> TodoTone.WARNING
    HazardLevel.HIGH -> TodoTone.DANGER
}

/** 后端 hazard_level 码值的配色（CRITICAL 在本域模型里没有对应枚举，只在远端视图出现）。 */
internal fun hazardCodeTone(code: String?): TodoTone = when (code) {
    "LOW" -> TodoTone.INFO
    "MEDIUM" -> TodoTone.WARNING
    "HIGH", "CRITICAL" -> TodoTone.DANGER
    else -> TodoTone.INFO
}

internal fun inspectionStatusTone(status: InspectionStatus): TodoTone = when (status) {
    InspectionStatus.DRAFT -> TodoTone.WARNING
    InspectionStatus.SUBMITTED -> TodoTone.INFO
    InspectionStatus.RECTIFIED -> TodoTone.INFO
}

/** 后端 4 态（NORMAL/OPEN/RECTIFYING/CLOSED）的配色。 */
internal fun inspectionStatusCodeTone(code: String): TodoTone = when (code) {
    STATUS_NORMAL -> TodoTone.INFO
    STATUS_CLOSED -> TodoTone.INFO
    STATUS_OPEN, STATUS_RECTIFYING -> TodoTone.WARNING
    else -> TodoTone.INFO
}

internal fun categoryIcon(category: InspectionCategory): ImageVector = when (category) {
    InspectionCategory.SELF_BUILD_DAILY -> Icons.Outlined.Storefront
    InspectionCategory.BUILDING_PERIODIC -> Icons.Outlined.Apartment
    InspectionCategory.LICENSE_INSTANT -> Icons.AutoMirrored.Outlined.Assignment
    InspectionCategory.FIRE_ARCHIVE -> Icons.Outlined.LocalFireDepartment
}

/**
 * 待整改隐患条数：后端一条隐患就是一条巡查记录，故「隐患条数 = 待整改记录条数」。
 * 远端模式读 4 态视图（NORMAL/OPEN/RECTIFYING/CLOSED），离线样例回落到域模型三态。
 */
internal fun pendingHazardCount(repo: InspectionRepository, records: List<InspectionRecord>): Int =
    if (repo is RemoteInspectionRepository) {
        records.count { record ->
            val view = repo.view(record.id)
            if (view != null) {
                view.hasHazard && (view.statusCode == STATUS_OPEN || view.statusCode == STATUS_RECTIFYING)
            } else {
                record.status != InspectionStatus.RECTIFIED && record.hazards.isNotEmpty()
            }
        }
    } else {
        records.count { it.status != InspectionStatus.RECTIFIED && it.hazards.isNotEmpty() }
    }

/** 台帐状态筛选：远端按后端码值比对，离线样例按域模型三态近似。 */
internal fun matchesStatusCode(record: InspectionRecord, view: PatrolRecordView?, code: String?): Boolean {
    if (code == null) return true
    if (view != null) return view.statusCode == code
    return when (code) {
        STATUS_NORMAL -> record.status == InspectionStatus.SUBMITTED && record.hazards.isEmpty()
        STATUS_OPEN -> record.status == InspectionStatus.SUBMITTED && record.hazards.isNotEmpty()
        STATUS_CLOSED -> record.status == InspectionStatus.RECTIFIED
        else -> false
    }
}

// ---------------- D1 巡查类别选择 ----------------

@Composable
fun InspectionCategoryScreen(
    onOpenRecords: (InspectionCategory) -> Unit,
    onNewRecord: (InspectionCategory) -> Unit,
    onBack: () -> Unit,
) {
    val repo = AppContainer.inspection
    val recordsLoad = repo.recordsState
    // 片区来自 /auth/me 的 data_scope.areas；为空时后端会拒绝新增（area_id 必须在授权片区内）。
    val areaLoad = (repo as? RemoteInspectionRepository)?.areasState
    LaunchedEffect(areaLoad) {
        if (areaLoad != null && areaLoad.isRemote && areaLoad.version == 0 && areaLoad.error == null) {
            areaLoad.refresh()
        }
    }
    val areaMissing = areaLoad != null && areaLoad.version > 0 && areaLoad.data.isEmpty()
    // 0.7.9 修 A-16：新增巡查还要有 patrol:record:create，不能只判片区。
    val canCreate = !AppContainer.useRemote || AppContainer.session.has(Perms.PATROL_RECORD_CREATE)

    Scaffold(
        containerColor = PageBackground,
        topBar = {
            GovTopBar(title = "安全巡查台账", subtitle = "四类巡查 · 隐患闭环", onBack = onBack)
        },
    ) { inner ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner)
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
        ) {
            LoadableBlock(load = recordsLoad, loadingText = "加载巡查台账…") { records ->
                val pending = pendingHazardCount(repo, records)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Brush.linearGradient(GovHeaderGradient), RoundedCornerShape(RadiusCard))
                        .padding(18.dp),
                ) {
                    Column {
                        Text(
                            "我的待整改隐患",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.85f),
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                pending.toString(),
                                style = MaterialTheme.typography.headlineSmall,
                                color = Color.White,
                            )
                            Text(
                                " 条",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.9f),
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "一条隐患对应一条巡查记录 · 闭环前持续跟踪",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.9f),
                        )
                    }
                }

                if (areaMissing) {
                    Spacer(Modifier.height(10.dp))
                    SoftHint("账号未配置片区（/auth/me 的 data_scope.areas 为空），无法新增巡查记录，请联系管理员配置片区授权。")
                } else if (!canCreate) {
                    Spacer(Modifier.height(10.dp))
                    SoftHint("当前账号没有新增巡查的权限（patrol:record:create），只能查看台账。")
                }

                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text("四类巡查类别", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.weight(1f))
                    Text("点击卡片查看我的记录", style = MaterialTheme.typography.bodySmall, color = TextTertiary)
                }
                Spacer(Modifier.height(8.dp))

                InspectionCategory.values().forEach { category ->
                    CategoryCard(
                        category = category,
                        recordCount = records.count { it.category == category },
                        newEnabled = !areaMissing && canCreate,
                        onOpenRecords = { onOpenRecords(category) },
                        onNewRecord = { onNewRecord(category) },
                    )
                    Spacer(Modifier.height(10.dp))
                }

                SoftHint("四类巡查类别随记录提交到后端的 patrol_type 字段；后端 category 由隐患类型/巡查类别推导，台账类别筛选按推导结果展示。")
                Spacer(Modifier.height(24.dp))
                SampleDataHint()
            }
        }
    }
}

@Composable
private fun CategoryCard(
    category: InspectionCategory,
    recordCount: Int,
    newEnabled: Boolean,
    onOpenRecords: () -> Unit,
    onNewRecord: () -> Unit,
) {
    Card(
        onClick = onOpenRecords,
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .background(GovRedContainer, RoundedCornerShape(RadiusBlock)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    categoryIcon(category),
                    contentDescription = null,
                    tint = GovRed,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(category.label, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(2.dp))
                Text(
                    "建议频次：" + category.cycle + " · 我的记录 " + recordCount + " 条",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .background(GovBlueContainer, RoundedCornerShape(RadiusChip))
                    .clickable(enabled = newEnabled, onClick = onNewRecord)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                Text(
                    "新增",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (newEnabled) GovBlue else TextTertiary,
                )
            }
            Spacer(Modifier.width(4.dp))
            Icon(
                Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = TextTertiary,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

// ---------------- D2 新增巡查记录 ----------------

private val inspectionJson = Json { ignoreUnknownKeys = true }

/** D2 表单的进程内暂存：跳去隐患登记页时 Compose 会销毁页面，靠它保住已填内容。 */
internal class InspectionNewForm {
    var area by mutableStateOf("")
    var place by mutableStateOf("")
    var photos by mutableStateOf<List<String>>(emptyList())
    var summary by mutableStateOf("")

    fun clear() {
        area = ""
        place = ""
        photos = emptyList()
        summary = ""
    }
}

internal object InspectionFormStore {
    private val forms = mutableStateMapOf<String, InspectionNewForm>()

    fun of(key: String): InspectionNewForm = forms.getOrPut(key) { InspectionNewForm() }

    /** 0.7.9 修 A-06：换账号/登出时清空进程级表单，避免把上一个人的片区与照片带进新会话。 */
    fun clearAll() = forms.clear()
}

/** 巡查填报草稿：照片只存落盘后的绝对路径，重进页面仍可继续提交。 */
@Serializable
private data class InspectionNewDraft(
    val area: String,
    val place: String,
    val photos: List<String> = emptyList(),
    val summary: String,
    val hazardCount: Int = 0,
)

@Composable
fun InspectionNewScreen(
    category: InspectionCategory,
    routeCategoryValid: Boolean,
    hazardCount: Int,
    hazardAdded: Int,
    createdRecordId: String? = null,
    onRecordCreated: (String) -> Unit = {},
    onOpenHazard: (String) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val draftKey = "inspection.new." + category.name
    val form = remember(draftKey) { InspectionFormStore.of(draftKey) }
    val repo = AppContainer.inspection
    val remoteRepo = repo as? RemoteInspectionRepository
    // 远端片区来自 /auth/me 的 data_scope.areas（area_id 必须在授权片区内）；离线样例取样例记录的片区。
    val areaLoad = remoteRepo?.areasState
    LaunchedEffect(areaLoad) {
        if (areaLoad != null && areaLoad.isRemote && areaLoad.version == 0 && areaLoad.error == null) {
            areaLoad.refresh()
        }
    }
    val areaOptions: List<String> = if (remoteRepo != null) {
        areaLoad?.data.orEmpty()
    } else {
        repo.records().map { it.area }.filter { it.isNotBlank() }.distinct()
    }
    // 以首个片区作为键：离线模式的 areaOptions 每次重组都是新列表，直接当键会让 effect 反复重启。
    LaunchedEffect(areaOptions.firstOrNull()) {
        if (form.area.isBlank() && areaOptions.isNotEmpty()) form.area = areaOptions.first()
    }
    val areaMissing = remoteRepo != null && areaLoad != null && areaLoad.version > 0 && areaOptions.isEmpty()

    var status by remember(draftKey) { mutableStateOf(InspectionStatus.DRAFT) }
    var hint by remember(draftKey) { mutableStateOf<String?>(null) }
    var draftAt by remember(draftKey) { mutableStateOf(DraftStore.savedAtText(context, draftKey)) }
    val scope = rememberCoroutineScope()
    var submitting by remember(draftKey) { mutableStateOf(false) }
    val submitted = status == InspectionStatus.SUBMITTED || createdRecordId != null

    fun draftJson(): String = inspectionJson.encodeToString(
        InspectionNewDraft.serializer(),
        InspectionNewDraft(
            area = form.area,
            place = form.place,
            photos = form.photos,
            summary = form.summary,
            hazardCount = hazardCount,
        ),
    )

    fun restoreDraft() {
        val json = DraftStore.load(context, draftKey)
        val draft = json?.let {
            runCatching { inspectionJson.decodeFromString(InspectionNewDraft.serializer(), it) }.getOrNull()
        }
        if (draft == null) {
            hint = "草稿内容读取失败，请重新填写。"
        } else {
            form.area = if (draft.area in areaOptions) draft.area else (areaOptions.firstOrNull() ?: "")
            form.place = draft.place
            form.photos = draft.photos
            form.summary = draft.summary
            hint = "已恢复本地草稿，现场照片 " + form.photos.size + " 张。"
        }
        draftAt = null
    }

    Scaffold(
        containerColor = PageBackground,
        topBar = {
            GovTopBar(
                title = "新增巡查记录",
                subtitle = if (routeCategoryValid) {
                    category.label + " · 建议频次：" + category.cycle
                } else {
                    "类别参数缺失 · 已回落：" + category.label + "（" + category.cycle + "）"
                },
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

            if (!routeCategoryValid) {
                SoftHint("类别参数缺失或非法，已回落到「" + category.label + "（" + category.cycle + "）」。")
                Spacer(Modifier.height(10.dp))
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusChip("当前状态：" + status.label, inspectionStatusTone(status))
                Spacer(Modifier.width(8.dp))
                Text(
                    "提交后由后端生成台账记录",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextTertiary,
                )
            }
            Spacer(Modifier.height(10.dp))

            SectionCard(title = "巡查对象") {
                FieldLabel("片区 / 楼栋（后端 area_id）")
                Spacer(Modifier.height(6.dp))
                if (areaOptions.isEmpty()) {
                    Text(
                        if (areaMissing) "账号未配置片区，无法提交巡查记录。" else "正在读取账号片区…",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                } else {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        areaOptions.forEach { item ->
                            ChoiceChip(text = item, selected = item == form.area, onClick = { form.area = item })
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                FieldLabel("具体地点")
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = form.place,
                    onValueChange = { form.place = it },
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("如：临街 12 号自建房商户") },
                    singleLine = true,
                )
            }

            Spacer(Modifier.height(10.dp))
            SectionCard(title = "现场照片") {
                PhotoPickerRow(
                    photos = form.photos,
                    onPhotosChange = { form.photos = it },
                    max = 9,
                    label = "巡查现场照片",
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    if (form.photos.isEmpty()) {
                        "后端最多 9 张；提交时先上传换 file_id 再随记录入库。"
                    } else {
                        "已选 " + form.photos.size + " 张，提交时先上传换取 file_id 再入库。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextTertiary,
                )
            }

            Spacer(Modifier.height(10.dp))
            SectionCard(title = "定位与时间") {
                LocationTimeRow(
                    location = "地点：以上方「具体地点」为准",
                    time = "时间：提交时后端按服务器时间记录",
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "不传 patrol_at 时后端默认取提交时刻，记录写入后不可修改。",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextTertiary,
                )
            }

            Spacer(Modifier.height(10.dp))
            SectionCard(title = "巡查情况描述") {
                OutlinedTextField(
                    value = form.summary,
                    onValueChange = { form.summary = it },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 4,
                    placeholder = { Text("记录现场情况，如：店内消防通道堆放纸箱、配电箱无防护罩。") },
                )
            }

            Spacer(Modifier.height(10.dp))
            SectionCard(title = "隐患登记") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "已登记隐患 " + hazardCount + " 条",
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                    )
                    Spacer(Modifier.weight(1f))
                    OutlinedButton(
                        onClick = { onOpenHazard(createdRecordId ?: InspectionRoutes.NEW_RECORD_ID) },
                        enabled = createdRecordId != null || remoteRepo == null,
                    ) { Text("登记隐患（" + hazardCount + "）") }
                }
                Spacer(Modifier.height(8.dp))
                when {
                    createdRecordId != null -> SoftHint(
                        "记录已入库（" + (remoteRepo?.view(createdRecordId)?.recordNo ?: createdRecordId) +
                            "）：隐患会以同一片区/地点/巡查时间另起一条记录。",
                    )
                    remoteRepo != null -> SoftHint(
                        "后端一条记录只带一个隐患：请先提交本条记录，再进入详情页登记隐患（隐患另起一条记录）。",
                    )
                    else -> SoftHint("离线样例模式：隐患登记只演示流程，不写入台账。")
                }
                if (hazardAdded > 0) {
                    Spacer(Modifier.height(6.dp))
                    SoftHint("已登记 " + hazardAdded + " 条隐患（每条各为一条巡查记录）。")
                }
            }

            hint?.let {
                Spacer(Modifier.height(10.dp))
                SoftHint(it)
            }

            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = {
                        status = InspectionStatus.DRAFT
                        val saved = DraftStore.save(context, draftKey, draftJson())
                        draftAt = null
                        hint = if (saved) {
                            "草稿已保存到本地（" + (DraftStore.savedAtText(context, draftKey) ?: "刚刚") + "）。"
                        } else {
                            "草稿保存失败，请检查本机存储后重试。"
                        }
                    },
                    modifier = Modifier.weight(1f),
                    enabled = !submitted,
                ) {
                    Text("保存草稿")
                }
                Button(
                    onClick = {
                        if (form.place.isBlank()) {
                            hint = "请先填写具体地点后再提交。"
                        } else if (remoteRepo != null && form.area.isBlank()) {
                            hint = "账号未配置片区，无法提交巡查记录。"
                        } else if (!submitting) {
                            if (remoteRepo == null) {
                                status = InspectionStatus.SUBMITTED
                                DraftStore.clear(context, draftKey)
                                draftAt = null
                                hint = "已提交（离线样例），含 " + form.photos.size + " 张现场照片。"
                            } else {
                                submitting = true
                                val photoCount = form.photos.size
                                scope.launch {
                                    when (
                                        val created = remoteRepo.createRecord(
                                            category = category,
                                            area = form.area,
                                            place = form.place,
                                            summary = form.summary,
                                            photos = form.photos,
                                        )
                                    ) {
                                        is ApiResult.Ok -> {
                                            status = InspectionStatus.SUBMITTED
                                            DraftStore.clear(context, draftKey)
                                            draftAt = null
                                            onRecordCreated(created.data)
                                            val recordNo = remoteRepo.view(created.data)?.recordNo
                                            form.clear()
                                            hint = "已提交，含 " + photoCount + " 张现场照片，记录号 " +
                                                (if (recordNo.isNullOrBlank()) created.data else recordNo) + "。"
                                        }
                                        is ApiResult.Err -> hint = created.message
                                        is ApiResult.Net -> hint = created.detail
                                    }
                                    submitting = false
                                }
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                    enabled = !submitted && !submitting && !areaMissing,
                    colors = ButtonDefaults.buttonColors(containerColor = GovBlue),
                ) {
                    Text(if (submitting) "提交中…" else "提交")
                }
            }

            Spacer(Modifier.height(24.dp))
            SampleDataHint()
        }
    }
}

// ---------------- D3 我的巡查记录 ----------------

@Composable
fun InspectionRecordsScreen(
    initialCategory: InspectionCategory?,
    onOpenRecord: (String) -> Unit,
    onNewRecord: (InspectionCategory) -> Unit,
    onBack: () -> Unit,
) {
    val repo = AppContainer.inspection
    val remoteRepo = repo as? RemoteInspectionRepository
    var categoryFilter by remember { mutableStateOf(initialCategory) }
    var statusFilter by remember { mutableStateOf<String?>(null) }
    var keyword by remember { mutableStateOf("") }
    var appliedKeyword by remember { mutableStateOf("") }
    // 状态/关键词走后端 query（status / keyword），类别没有后端字段，在本地按推导结果过滤。
    LaunchedEffect(remoteRepo, statusFilter, appliedKeyword) {
        if (remoteRepo == null) return@LaunchedEffect
        if (statusFilter == null && appliedKeyword.isBlank() && remoteRepo.recordsState.version == 0) {
            return@LaunchedEffect
        }
        remoteRepo.setFilter(status = statusFilter, keyword = appliedKeyword)
    }
    val recordsLoad = repo.recordsState

    fun shownOf(records: List<InspectionRecord>): List<InspectionRecord> {
        val key = appliedKeyword.trim()
        return records.filter { record ->
            (categoryFilter == null || record.category == categoryFilter) &&
                matchesStatusCode(record, remoteRepo?.view(record.id), statusFilter) &&
                (key.isEmpty() || record.place.contains(key, true) || record.summary.contains(key, true))
        }
    }

    val all = recordsLoad.data
    val shownCount = shownOf(all).size

    Scaffold(
        containerColor = PageBackground,
        topBar = {
            GovTopBar(
                title = "我的巡查记录",
                subtitle = "共 " + all.size + " 条 · 筛选后 " + shownCount + " 条",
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
            SectionCard(title = "筛选") {
                FieldLabel("类别筛选")
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ChoiceChip(text = "全部", selected = categoryFilter == null, onClick = { categoryFilter = null })
                    InspectionCategory.values().forEach { item ->
                        ChoiceChip(
                            text = item.label,
                            selected = categoryFilter == item,
                            onClick = { categoryFilter = item },
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                FieldLabel("状态筛选")
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ChoiceChip(text = "全部", selected = statusFilter == null, onClick = { statusFilter = null })
                    listOf(STATUS_NORMAL, STATUS_OPEN, STATUS_RECTIFYING, STATUS_CLOSED).forEach { code ->
                        ChoiceChip(
                            text = patrolStatusText(code),
                            selected = statusFilter == code,
                            onClick = { statusFilter = code },
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                FieldLabel("关键词")
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = keyword,
                        onValueChange = { keyword = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        placeholder = { Text("地点或描述关键词") },
                    )
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { appliedKeyword = keyword },
                        colors = ButtonDefaults.buttonColors(containerColor = GovBlue),
                    ) { Text("查询") }
                }
                if (remoteRepo != null) {
                    Spacer(Modifier.height(8.dp))
                    SoftHint("状态与关键词由后端筛选；类别没有对应后端字段，按 category 推导结果在本地过滤。")
                }
            }

            Spacer(Modifier.height(10.dp))
            SectionCard(title = "记录列表（" + shownCount + " 条）") {
                LoadableBlock(load = recordsLoad, loadingText = "加载巡查记录…") { records ->
                    val shown = shownOf(records)
                    if (shown.isEmpty()) {
                        EmptyState(
                            icon = Icons.Outlined.Search,
                            title = "没有符合条件的记录",
                            description = "换一个类别或状态筛选，或新增一条巡查记录。",
                        )
                    } else {
                        shown.forEachIndexed { index, record ->
                            if (index > 0) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(1.dp)
                                        .background(MaterialTheme.colorScheme.outline),
                                )
                            }
                            RecordRow(
                                record = record,
                                view = remoteRepo?.view(record.id),
                                onClick = { onOpenRecord(record.id) },
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { onNewRecord(categoryFilter ?: InspectionCategory.SELF_BUILD_DAILY) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = GovBlue),
                ) {
                    Text("新增巡查记录")
                }
            }

            Spacer(Modifier.height(24.dp))
            SampleDataHint()
        }
    }
}

@Composable
private fun RecordRow(record: InspectionRecord, view: PatrolRecordView?, onClick: () -> Unit) {
    val topLevel = record.hazards.maxByOrNull { it.level.ordinal }?.level
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(view?.location ?: record.place, style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(2.dp))
            Text(
                if (view != null) {
                    view.categoryText + " · " + (view.recordNo.ifBlank { view.id })
                } else {
                    record.category.label
                },
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                record.area + " · " + record.timeText + " · " + record.photoCount + " 张照片",
                style = MaterialTheme.typography.bodySmall,
                color = TextTertiary,
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                when {
                    view != null && view.hasHazard -> StatusChip(
                        view.hazardTypeLabel + " · " + view.hazardLevelLabel,
                        hazardCodeTone(view.hazardLevelCode),
                    )
                    view != null -> StatusChip("无隐患", TodoTone.INFO)
                    topLevel != null -> StatusChip(
                        "隐患 " + record.hazards.size + " 条 · " + topLevel.label,
                        hazardTone(topLevel),
                    )
                    else -> StatusChip("无隐患", TodoTone.INFO)
                }
                if (view != null) {
                    StatusChip(view.statusText, inspectionStatusCodeTone(view.statusCode))
                } else {
                    StatusChip(record.status.label, inspectionStatusTone(record.status))
                }
            }
        }
        Spacer(Modifier.width(6.dp))
        Icon(
            Icons.Outlined.ChevronRight,
            contentDescription = null,
            tint = TextTertiary,
            modifier = Modifier.size(16.dp),
        )
    }
}
