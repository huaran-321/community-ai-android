package com.community.gov.feature.utility

import com.community.gov.core.network.errorMessage

import com.community.gov.core.session.Perms
import com.community.gov.ui.theme.RadiusCard

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Receipt
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.community.gov.app.AppContainer
import com.community.gov.core.data.DraftStore
import com.community.gov.core.data.remote.RemoteUtilityRepository
import com.community.gov.core.model.BillStatus
import com.community.gov.core.model.MeterReadingDraft
import com.community.gov.core.model.ReconIssue
import com.community.gov.core.model.ReconResult
import com.community.gov.core.model.TodoTone
import com.community.gov.core.model.UtilityBill
import com.community.gov.core.network.ApiResult
import com.community.gov.core.util.TimeText
import com.community.gov.ui.components.AmountText
import com.community.gov.ui.components.SampleDataHint
import com.community.gov.ui.components.ChoiceChip
import com.community.gov.ui.components.DividerLine
import com.community.gov.ui.components.DraftNoticeBar
import com.community.gov.ui.components.EmptyState
import com.community.gov.ui.components.ErrorBlock
import com.community.gov.ui.components.FieldLabel
import com.community.gov.ui.components.GovTopBar
import com.community.gov.ui.components.InfoRow
import com.community.gov.ui.components.LoadableBlock
import com.community.gov.ui.components.LoadingBlock
import com.community.gov.ui.components.LocationTimeRow
import com.community.gov.ui.components.MetricTile
import com.community.gov.ui.components.PhotoPickerRow
import com.community.gov.ui.components.SectionCard
import com.community.gov.ui.components.SoftHint
import com.community.gov.ui.components.StatusChip
import com.community.gov.ui.components.TimelineDot
import com.community.gov.ui.theme.GovAmber
import com.community.gov.ui.theme.GovBlue
import com.community.gov.ui.theme.GovHeaderGradient
import com.community.gov.ui.theme.GovGreen
import com.community.gov.ui.theme.GovRed
import com.community.gov.ui.theme.PageBackground
import com.community.gov.ui.theme.TextSecondary
import com.community.gov.ui.theme.TextTertiary
import kotlin.math.max
import kotlin.math.roundToLong
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal const val UNIT_PRICE = 3.04

internal const val READING_DRAFT_KEY = "utility.reading"

internal val utilityDraftJson: Json = Json { ignoreUnknownKeys = true }

@Serializable
internal data class UtilityReadingDraft(
    val household: String = "",
    val lastReading: String = "",
    val currentReading: String = "",
    val photos: List<String> = emptyList(),
    val note: String = "",
)

/** 后端账单只有用量：读数补不到时置 NaN，这里显示「—」而不是编造 0。 */
internal fun money(v: Double): String = if (v.isFinite()) String.format("%.2f", v) else "—"

internal fun qty(v: Double): String = qty(v, "吨")

/** 带计量单位的用量文案：水表是吨、电表是度，单位随表计档案走。 */
/** 表计类型的中文名，界面上用来区分水表 / 电表（DEF-05）。 */
internal object MeterName {
    fun of(unit: String): String = if (unit == "度") "电表" else "水表"
}

internal fun qty(v: Double, unit: String): String =
    if (v.isFinite()) String.format("%.1f", v) + " " + unit else "—"

/** 账期 → 起止日文案：2026-12 → 2026-12-01 至 2026-12-31；解析不了就原样返回。 */
internal fun periodRange(period: String): String = runCatching {
    val ym = java.time.YearMonth.parse(period)
    ym.atDay(1).toString() + " 至 " + ym.atEndOfMonth().toString()
}.getOrDefault(period)

/** 账单快照单价文案；后端没给（0）时写「—」，不拿样例单价冒充后端。 */
internal fun billPriceText(bill: UtilityBill): String =
    if (bill.unitPriceFen > 0) "¥" + money(bill.unitPriceFen / 100.0) + " / " + bill.unit else "—"

/** 金额构成：用量 × 单价（+ 固定费）= 金额，各项都取后端快照。 */
internal fun billAmountText(bill: UtilityBill): String {
    if (bill.unitPriceFen <= 0) return "金额以账单为准（后端未返回单价快照）。"
    val unitPrice = money(bill.unitPriceFen / 100.0)
    val fixed = if (bill.fixedFeeFen > 0) " + 固定费 ¥" + money(bill.fixedFeeFen / 100.0) else ""
    return qty(bill.usage, bill.unit) + " × ¥" + unitPrice + fixed + " = ¥" + money(bill.amount)
}

/** 草稿恢复的四条出路；做成纯函数，让「绝不把读数套到别的户」这条（A-01）可以被单测钉住。 */
internal enum class DraftRestore { DROP, APPLY, SWITCH_TO_PROACTIVE, REJECT }

internal fun draftRestoreAction(hasDraft: Boolean, matchedIndex: Int, proactive: Boolean): DraftRestore =
    when {
        !hasDraft -> DraftRestore.DROP
        matchedIndex >= 0 -> DraftRestore.APPLY
        !proactive -> DraftRestore.SWITCH_TO_PROACTIVE
        else -> DraftRestore.REJECT
    }

internal fun billTone(status: BillStatus): TodoTone = when (status) {
    BillStatus.PENDING -> TodoTone.WARNING
    BillStatus.OVERDUE -> TodoTone.DANGER
    BillStatus.CONFIRMED, BillStatus.PAID -> TodoTone.INFO
}

internal fun shortHousehold(raw: String): String {
    val trimmed = raw.replace("3 组 ", "").replace("第3组 ", "")
    return if (trimmed == raw) raw else trimmed
}

@Composable
internal fun BillRow(bill: UtilityBill, note: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(bill.household, style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(3.dp))
            Text(note, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }
        Column(horizontalAlignment = Alignment.End) {
            AmountText(bill.amount, GovBlue, 16)
            Spacer(Modifier.height(4.dp))
            StatusChip(bill.status.label, billTone(bill.status))
        }
    }
}

@Composable
fun UtilityStaffScreen(
    onOpenReading: () -> Unit,
    onOpenBills: () -> Unit,
    onOpenPush: () -> Unit,
    onOpenMine: () -> Unit,
    onBack: () -> Unit,
) {
    val useRemote = AppContainer.useRemote
    val perms = AppContainer.session.permissions
    // 抄表员只被授予读数类权限（utility:reading:*）时不该看到账单管理与推送入口；
    // 账单页面本身会 40301，与其让用户点进去看错误，不如按权限不展示。样例模式保留全量演示。
    val billsAllowed = !useRemote || Perms.BILL_READ in perms
    // 反过来：小组会计没有 utility:reading:create，在线抄表点进去提交会 40301，也按权限不展示。
    val meteringAllowed = !useRemote || Perms.READING_CREATE in perms
    // 第 3 版 §8.6 对账需要 utility:summary:read；对账页挂在工作台内部，不改路由。
    val reconAllowed = !useRemote || Perms.UTILITY_SUMMARY_READ in perms
    var showRecon by remember { mutableStateOf(false) }
    if (showRecon && reconAllowed) {
        UtilityReconScreen(onBack = { showRecon = false })
        return
    }
    Scaffold(
        containerColor = PageBackground,
        topBar = {
            GovTopBar(
                title = "水电费管理",
                subtitle = if (billsAllowed) "第 3 居民小组 · 抄表与账单" else "第 3 居民小组 · 抄表与读数",
                onBack = onBack,
            )
        },
    ) { padding ->
        val readingLoad = AppContainer.utility.readingsState
        LaunchedEffect(readingLoad) {
            if (readingLoad.isRemote && readingLoad.version == 0 && readingLoad.error == null) {
                readingLoad.refresh()
            }
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
        ) {
            // 账单整块失败时不能让整页消失：抄表员没有 utility:bill:read 时 /utility/bills 会返回 40301，
            // 而抄表与读数提交（meters / readings）本身是通的。
            val billsLoad = AppContainer.utility.billsState
            LaunchedEffect(billsLoad) {
                if (billsLoad.isRemote && billsLoad.version == 0 && billsLoad.error == null) billsLoad.reload()
            }
            val bills = billsLoad.data
            val readingCount = AppContainer.utility.readingsState.data.size
            val settledBills = bills.count { it.status == BillStatus.CONFIRMED || it.status == BillStatus.PAID }
            val pendingCount = bills.count { it.status == BillStatus.PENDING }
            val toPushCount = bills.count { it.status == BillStatus.CONFIRMED || it.status == BillStatus.OVERDUE }
            val overdueCount = bills.count { it.status == BillStatus.OVERDUE }
            val paidCount = bills.count { it.status == BillStatus.PAID }
            val unpaidTotal = bills.filter { it.status != BillStatus.PAID }.sumOf { it.amount }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.linearGradient(GovHeaderGradient), RoundedCornerShape(RadiusCard))
                    .padding(18.dp),
            ) {
                Column {
                    Text(
                        "第 3 组 · 抄表工作台",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.85f),
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        listOfNotNull(
                            (if (meteringAllowed) "待抄 " + readingCount + " 户" else null),
                            (if (billsAllowed) "已出账 " + bills.size + " 户" else null),
                        ).joinToString(" · ").ifEmpty { "本角色没有抄表与账单权限" },
                        style = MaterialTheme.typography.headlineSmall,
                        color = Color.White,
                    )
                    Spacer(Modifier.height(10.dp))
                    if (billsAllowed) {
                        LinearProgressIndicator(
                            progress = {
                                if (bills.isEmpty()) 0f else settledBills.toFloat() / bills.size.toFloat()
                            },
                            modifier = Modifier.fillMaxWidth().height(6.dp),
                            color = Color.White,
                            trackColor = Color.White.copy(alpha = 0.28f),
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "待缴合计 ¥" + money(unpaidTotal) + " · 逾期 " + overdueCount + " 户",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.9f),
                        )
                    } else {
                        Text(
                            if (meteringAllowed) {
                                "录入表具读数并拍照上传；账单由小组会计生成并确认。"
                            } else {
                                "核对读数、生成并确认账单、发起站内提醒；抄表读数由抄表员录入。"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.9f),
                        )
                    }
                }
            }

            if (!billsAllowed && meteringAllowed) {
                Spacer(Modifier.height(12.dp))
                SectionCard(title = "抄表员职责") {
                    Text(
                        "只负责到现场抄表：录入水表 / 电表读数、拍照留证并上传；账单生成、确认与提醒由小组会计与收款员处理。",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "没有工单时也可以在「在线抄表」里主动选表计录入。",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextTertiary,
                    )
                }
            }

            if (billsAllowed) {
            Spacer(Modifier.height(12.dp))
            SectionCard(title = "本月待办") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenBills)
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("待确认账单", style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(2.dp))
                        Text("小组会计核对读数与金额", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    }
                    StatusChip(pendingCount.toString() + " 户", TodoTone.WARNING)
                }
                DividerLine()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenPush)
                        .padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            if (useRemote) "已确认待缴账单" else "待推送账单",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            if (useRemote) "确认时后端自动生成站内提醒" else "站内提醒 + 居民端待办",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    }
                    StatusChip(toPushCount.toString() + " 户", TodoTone.INFO)
                }
            }

            Spacer(Modifier.height(12.dp))
            SectionCard(title = "账单状态概览") {
                Row(modifier = Modifier.fillMaxWidth()) {
                    MetricTile(label = "待确认", value = pendingCount.toString(), accent = GovAmber, modifier = Modifier.weight(1f))
                    MetricTile(label = "待缴费", value = toPushCount.toString(), accent = GovBlue, modifier = Modifier.weight(1f))
                    MetricTile(label = "已缴费", value = paidCount.toString(), accent = GovGreen, modifier = Modifier.weight(1f))
                    MetricTile(label = "逾期", value = overdueCount.toString(), accent = GovRed, modifier = Modifier.weight(1f))
                }
            }
            }

            Spacer(Modifier.height(12.dp))
            SectionCard(title = "快捷入口") {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (meteringAllowed) {
                        OutlinedButton(
                            onClick = onOpenReading,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                        ) {
                            Text("在线抄表", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        }
                    }
                    if (billsAllowed) {
                        OutlinedButton(
                            onClick = onOpenBills,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                        ) {
                            Text("账单管理", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onOpenPush,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                        ) {
                            Text(
                                if (useRemote) "推送说明" else "账单推送",
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            if (reconAllowed) {
            Spacer(Modifier.height(12.dp))
            SectionCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showRecon = true }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("账单自动对账", style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "核对账单 / 订单 / 缴费流水三方一致（第 3 版 §8.6）",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                    }
                    Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = TextTertiary)
                }
            }
            }

            if (billsAllowed) {
            Spacer(Modifier.height(12.dp))
            SectionCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenMine)
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("切换居民视角", style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(2.dp))
                        Text("查看本户待缴账单与缴费登记入口", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    }
                    Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = TextTertiary)
                }
            }
            }

            if (billsLoad.error != null && billsAllowed) {
                Spacer(Modifier.height(12.dp))
                SoftHint(
                    "账单数据暂不可用：" + (billsLoad.error ?: "") +
                        " 已出账、待缴、待确认这些数字按 0 显示。",
                )
            }
            Spacer(Modifier.height(12.dp))
            SampleDataHint()
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
fun UtilityReadingScreen(onBack: () -> Unit) {
    val readingsState = AppContainer.utility.readingsState
    val allMeters = AppContainer.utility.allMetersState
    val context = LocalContext.current
    // false = 按本期工单抄（默认）；true = 主动抄表，从全部启用表计里选。
    var proactive by remember { mutableStateOf(false) }
    var index by remember { mutableStateOf(0) }
    var input by remember { mutableStateOf("") }
    var photos by remember { mutableStateOf(emptyList<String>()) }
    var note by remember { mutableStateOf("") }
    var submitted by remember { mutableStateOf<MeterReadingDraft?>(null) }
    var submitting by remember { mutableStateOf(false) }
    var remoteReceipt by remember { mutableStateOf<String?>(null) }
    var submitError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val useRemote = AppContainer.useRemote
    var restoreHint by remember { mutableStateOf<String?>(null) }
    var noticeAt by remember {
        mutableStateOf(
            if (DraftStore.has(context, READING_DRAFT_KEY)) {
                DraftStore.savedAtText(context, READING_DRAFT_KEY) ?: "刚刚"
            } else {
                null
            },
        )
    }
    val sourceList = if (proactive) allMeters.data else readingsState.data
    LaunchedEffect(proactive) {
        index = 0
        input = ""
        photos = emptyList()
        note = ""
        submitted = null
        remoteReceipt = null
        submitError = null
        // 主动抄表要拿全部启用表计，第一次切过去时才拉，避免白跑一趟接口。
        if (proactive && allMeters.isRemote && allMeters.version == 0 && allMeters.error == null) {
            allMeters.refresh()
        }
    }
    val persistDraft: () -> Unit = {
        val record = sourceList.getOrNull(index)
        if (record != null) {
            DraftStore.save(
                context,
                READING_DRAFT_KEY,
                utilityDraftJson.encodeToString(
                    UtilityReadingDraft.serializer(),
                    UtilityReadingDraft(
                        household = record.household,
                        lastReading = record.lastReading.toString(),
                        currentReading = input,
                        photos = photos,
                        note = note,
                    ),
                ),
            )
        }
    }

    Scaffold(
        containerColor = PageBackground,
        topBar = {
            GovTopBar(
                title = "在线抄表",
                subtitle = if (sourceList.isEmpty()) {
                    "第 3 组 · " + if (proactive) "主动抄表" else "本期无待抄表计"
                } else {
                    "第 3 组 · 第 " + (index + 1) + " / " + sourceList.size + " 户"
                },
                onBack = onBack,
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
        ) {
            if (useRemote) {
                SectionCard(title = "抄表方式") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ChoiceChip(
                            text = "按本期工单",
                            selected = !proactive,
                            onClick = { proactive = false },
                        )
                        ChoiceChip(
                            text = "主动抄表",
                            selected = proactive,
                            onClick = { proactive = true },
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (proactive) {
                            "主动抄表：从本账号数据范围内的全部启用表计里选择，适合临时查看或工单外补录；同一表计同一账期已有读数时后端会拒绝（40904）。"
                        } else {
                            "按本期工单：只列出本期还没有抄表记录的表计；没有工单时可切到「主动抄表」。"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextTertiary,
                    )
                }
                Spacer(Modifier.height(12.dp))
            }
            LoadableBlock(load = if (proactive) allMeters else readingsState) { readings ->
            if (readings.isEmpty()) {
                EmptyState(
                    Icons.Outlined.Receipt,
                    if (proactive) "没有可选的表计" else "暂无抄表任务",
                    if (proactive) {
                        "本账号数据范围内没有已启用的表计，请联系管理员建档。"
                    } else {
                        "本期工单已全部抄完或尚未下发；可切到「主动抄表」直接选表计录入。"
                    },
                )
                SampleDataHint()
                return@LoadableBlock
            }
            val notice = noticeAt
            if (notice != null) {
                DraftNoticeBar(
                    savedAt = notice,
                    onRestore = {
                        val json = DraftStore.load(context, READING_DRAFT_KEY)
                        val restored = if (json == null) {
                            null
                        } else {
                            runCatching {
                                utilityDraftJson.decodeFromString(UtilityReadingDraft.serializer(), json)
                            }.getOrNull()
                        }
                        // 0.7.9 修 A-01：按当前渲染的列表定位；户号不在列表里时绝不把读数套到别的户上。
                        val i = if (restored == null) -1 else readings.indexOfFirst { it.household == restored.household }
                        restoreHint = null
                        when (draftRestoreAction(restored != null, i, proactive)) {
                            DraftRestore.DROP -> noticeAt = null
                            DraftRestore.APPLY -> if (restored != null) {
                                index = i
                                input = restored.currentReading
                                photos = restored.photos
                                note = restored.note
                                submitted = null
                                noticeAt = null
                            }
                            // 草稿户号不在本期工单内：切到主动抄表，让用户再点一次继续填写。
                            DraftRestore.SWITCH_TO_PROACTIVE -> {
                                proactive = true
                                restoreHint = "草稿的户号 " + (restored?.household ?: "") +
                                    " 不在本期工单里，已切到「主动抄表」，请再点一次「继续填写」。"
                            }
                            DraftRestore.REJECT -> {
                                restoreHint = "草稿的户号 " + (restored?.household ?: "") + " 不在可抄表计范围内，未恢复。"
                                noticeAt = null
                            }
                        }
                    },
                    onDiscard = {
                        DraftStore.clear(context, READING_DRAFT_KEY)
                        input = ""
                        photos = emptyList()
                        note = ""
                        submitted = null
                        noticeAt = null
                    },
                )
                Spacer(Modifier.height(12.dp))
            }
            restoreHint?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = GovRed)
                Spacer(Modifier.height(8.dp))
            }
            val draft = readings[index.coerceIn(0, readings.lastIndex)]
            val current = input.toDoubleOrNull()
            val usage = if (current != null) max(0.0, current - draft.lastReading) else 0.0
            val valid = current != null && usage > 0.0

            SectionCard(title = "选择户号") {
                // 户号/表号可达 10 个以上，必须横向滚动；否则 Row 会把每个 chip 压窄到一字一行。
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    readings.forEachIndexed { i, d ->
                        ChoiceChip(
                            text = shortHousehold(d.household),
                            selected = i == index,
                            onClick = {
                                if (index != i) {
                                    index = i
                                    input = ""
                                    photos = emptyList()
                                    note = ""
                                    submitted = null
                                    remoteReceipt = null
                                    submitError = null
                                }
                            },
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                LocationTimeRow(location = draft.address, time = draft.timeText)
            }

            Spacer(Modifier.height(12.dp))
            SectionCard(title = "表具读数") {
                InfoRow(label = "上次读数", value = qty(draft.lastReading, draft.unit))
                DividerLine()
                Spacer(Modifier.height(10.dp))
                FieldLabel("本次读数（" + draft.unit + "）")
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = input,
                    onValueChange = { text ->
                        input = text.filter { it.isDigit() || it == '.' }
                        persistDraft()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    enabled = submitted == null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    placeholder = { Text("请输入表具本次读数") },
                )
                Spacer(Modifier.height(12.dp))
                // 单价优先取后端 /utility/prices（按 biz_type），取不到才回落到样例单价并注明。
                val backendPrice = AppContainer.utility.unitPrice(draft.bizType)
                val price = backendPrice ?: UNIT_PRICE
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("本次用量", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        Text(qty(usage, draft.unit), style = MaterialTheme.typography.titleMedium)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            when {
                                backendPrice != null -> "预估 · 单价 " + money(backendPrice) + " 元/" + draft.unit
                                useRemote -> "预估 · 样例单价 3.04 元/吨（实际以后端账单为准）"
                                else -> "估算金额 · 3.04 元/吨"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                        )
                        AmountText(usage * price, GovBlue, 18)
                    }
                }
                if (!valid && submitted == null) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (current == null) "请输入数字读数" else "本次读数需大于上次读数",
                        style = MaterialTheme.typography.bodySmall,
                        color = GovRed,
                    )
                }
                Spacer(Modifier.height(10.dp))
                FieldLabel("备注（可选）")
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = note,
                    onValueChange = { text ->
                        note = text
                        persistDraft()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = submitted == null,
                    maxLines = 2,
                    placeholder = { Text("如表具异常、代抄人等") },
                )
            }

            // 历史读数只用于人工核对（判断读数是否异常），不参与金额计算。
            val history = AppContainer.utility.history(draft.household)
            if (history.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                SectionCard(title = "历史读数参考") {
                    history.forEachIndexed { i, row ->
                        if (i > 0) DividerLine()
                        InfoRow(
                            label = row.periodNo,
                            value = qty(row.currentReading, draft.unit) + " · " + TimeText.iso(row.readAt),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "最近 " + history.size + " 期；本次读数应大于上期读数，异常时请在备注里写明原因。",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextTertiary,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            SectionCard(title = "现场凭证") {
                PhotoPickerRow(
                    photos = photos,
                    onPhotosChange = {
                        photos = it
                        persistDraft()
                    },
                    max = if (useRemote) 1 else 6,
                    // 现场凭证按表计类型命名：电表拍电表，水表拍水表（DEF-05）。
                    label = if (useRemote) {
                        "现场" + MeterName.of(draft.unit) + "照片（后端只保存 1 张）"
                    } else {
                        "现场" + MeterName.of(draft.unit) + "照片"
                    },
                )
                Spacer(Modifier.height(10.dp))
                LocationTimeRow(location = "定位：" + draft.address, time = draft.timeText)
                Spacer(Modifier.height(8.dp))
                Text(
                    if (useRemote) {
                        "真实模式：第一张照片先上传为后端 photo_file_id，随抄表记录归档。"
                    } else {
                        "照片用于核对表具与现场位置，随账单归档，确认后不可替换。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextTertiary,
                )
            }

            Spacer(Modifier.height(14.dp))
            Button(
                onClick = {
                    if (!useRemote) {
                        submitted = draft.copy(currentReading = current ?: draft.lastReading, photos = photos.size)
                        DraftStore.clear(context, READING_DRAFT_KEY)
                        noticeAt = null
                        return@Button
                    }
                    val value = current ?: return@Button
                    submitting = true
                    submitError = null
                    scope.launch {
                        when (
                            val result = AppContainer.utility.submitReading(
                                household = draft.household,
                                currentReading = value,
                                photos = photos,
                                remark = note,
                            )
                        ) {
                            is ApiResult.Ok -> {
                                remoteReceipt = result.data
                                submitted = draft.copy(currentReading = value, photos = photos.size)
                                DraftStore.clear(context, READING_DRAFT_KEY)
                                noticeAt = null
                                input = ""
                                photos = emptyList()
                                note = ""
                            }
                            is ApiResult.Err -> submitError = result.errorMessage
                            is ApiResult.Net -> submitError = result.errorMessage
                        }
                        submitting = false
                    }
                },
                enabled = valid && submitted == null && !submitting,
                modifier = Modifier.fillMaxWidth().height(46.dp),
                colors = ButtonDefaults.buttonColors(containerColor = GovBlue),
            ) {
                Text(
                    when {
                        submitting -> "提交中…"
                        submitted != null -> "已提交"
                        else -> "提交抄表"
                    },
                )
            }
            val err = submitError
            if (err != null) {
                Spacer(Modifier.height(10.dp))
                Text(err, style = MaterialTheme.typography.bodyMedium, color = GovRed)
            }
            val done = submitted
            if (done != null) {
                Spacer(Modifier.height(10.dp))
                val receipt = remoteReceipt
                SoftHint(
                    if (receipt != null) {
                        "已提交抄表：户号 " + done.household + "，本次读数 " + qty(done.currentReading, done.unit) +
                            "，后端抄表记录号 " + receipt + "，待小组会计生成并确认账单。"
                    } else {
                        "已提交抄表：户号 " + done.household + "，本次读数 " + qty(done.currentReading, done.unit) +
                            "，现场照片 " + done.photos + " 张，待小组会计确认后生成账单。"
                    },
                )
            }
            Spacer(Modifier.height(10.dp))
            SampleDataHint()
            Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
fun UtilityBillsScreen(
    onOpenBill: (String) -> Unit,
    onOpenPush: () -> Unit,
    onBack: () -> Unit,
) {
    var filter by remember { mutableStateOf("全部") }
    val filters = listOf("全部", "待确认", "待缴费", "已缴费", "逾期")
    val scope = rememberCoroutineScope()
    val useRemote = AppContainer.useRemote
    // 正在进行中的账单操作（"id:confirm" / "id:push"），用于禁用按钮并显示进度文案。
    var busy by remember { mutableStateOf<String?>(null) }
    var generating by remember { mutableStateOf(false) }
    var tip by remember { mutableStateOf<String?>(null) }
    var billError by remember { mutableStateOf<String?>(null) }
    // 第 3 版 §8.5：线下代登记缴费需要 utility:bill:confirm（抄表员没有该权限，不展示入口）。
    val perms = AppContainer.session.permissions
    val canConfirm = !useRemote || Perms.BILL_CONFIRM in perms
    var offlineBill by remember { mutableStateOf<UtilityBill?>(null) }
    val billPeriods = AppContainer.utility.billsState.data.map { it.period }.distinct().sorted()
    val periodLabel = when (billPeriods.size) {
        0 -> "暂无抄表周期"
        1 -> billPeriods.first() + " 抄表周期"
        else -> billPeriods.first() + "–" + billPeriods.last() + " 抄表周期"
    }

    Scaffold(
        containerColor = PageBackground,
        topBar = {
            GovTopBar(
                title = "账单管理",
                subtitle = periodLabel,
                onBack = onBack,
                actions = {
                    IconButton(onClick = onOpenPush) {
                        Icon(Icons.Outlined.Send, contentDescription = "账单推送", tint = GovBlue)
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
        ) {
            LoadableBlock(load = AppContainer.utility.billsState) { bills ->
            val filtered = bills.filter { b ->
                when (filter) {
                    "待确认" -> b.status == BillStatus.PENDING
                    "待缴费" -> b.status == BillStatus.CONFIRMED
                    "已缴费" -> b.status == BillStatus.PAID
                    "逾期" -> b.status == BillStatus.OVERDUE
                    else -> true
                }
            }
            val unpaidBills = bills.filter { it.status == BillStatus.CONFIRMED || it.status == BillStatus.OVERDUE }
            val paidBills = bills.filter { it.status == BillStatus.PAID }
            SectionCard {
                Row(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("待缴合计", style = MaterialTheme.typography.bodySmall, color = TextTertiary)
                        AmountText(unpaidBills.sumOf { it.amount }, GovBlue, 18)
                        Text(unpaidBills.size.toString() + " 笔", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    }
                    Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
                        Text("已缴合计", style = MaterialTheme.typography.bodySmall, color = TextTertiary)
                        AmountText(paidBills.sumOf { it.amount }, GovGreen, 18)
                        Text(paidBills.size.toString() + " 笔", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    }
                }
            }

            if (useRemote) {
                Spacer(Modifier.height(12.dp))
                SectionCard {
                    OutlinedButton(
                        onClick = {
                            generating = true
                            billError = null
                            tip = null
                            scope.launch {
                                when (val result = AppContainer.utility.generateBills()) {
                                    is ApiResult.Ok -> {
                                        val outcome = (AppContainer.utility as? RemoteUtilityRepository)?.lastGenerate
                                        tip = when {
                                            outcome == null -> "已生成 " + result.data + " 笔账单。"
                                            outcome.skipped.isEmpty() -> "已生成 " + outcome.created + " 笔，跳过 0 笔。"
                                            else -> "已生成 " + outcome.created + " 笔，跳过 " + outcome.skipped.size +
                                                " 笔：" + outcome.skipped.joinToString("；")
                                        }
                                    }
                                    is ApiResult.Err -> billError = result.errorMessage
                                    is ApiResult.Net -> billError = result.errorMessage
                                }
                                generating = false
                            }
                        },
                        enabled = !generating && busy == null,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(if (generating) "生成中…" else "按本期抄表生成账单")
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "按本期读数逐户生成账单，已存在或金额为 0 的记录由后端跳过（跳过原因随结果返回）。" +
                            "确认账单时后端自动生成站内提醒，没有独立的推送接口。",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextTertiary,
                    )
                }
            }
            val message = billError
            if (message != null) {
                Spacer(Modifier.height(10.dp))
                Text(message, style = MaterialTheme.typography.bodyMedium, color = GovRed)
            }
            val doneTip = tip
            if (doneTip != null) {
                Spacer(Modifier.height(10.dp))
                Text(doneTip, style = MaterialTheme.typography.bodyMedium, color = GovGreen)
            }

            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                filters.forEach { label ->
                    ChoiceChip(text = label, selected = label == filter, onClick = { filter = label })
                }
            }

            Spacer(Modifier.height(12.dp))
            if (bills.isEmpty()) {
                SectionCard {
                    SoftHint("暂无账单数据 · 请先在 PC 管理端完成抄表与账期配置，再来核对待确认账单。")
                }
                Spacer(Modifier.height(12.dp))
            }
            when {
                filtered.isEmpty() -> SectionCard {
                    EmptyState(Icons.Outlined.Receipt, "暂无该状态账单", "切换上方筛选条件查看其他账单。")
                }
                else -> SectionCard(title = "账单（" + filtered.size + " 笔）") {
                    filtered.forEachIndexed { i, b ->
                        BillRow(
                            bill = b,
                            note = b.period + " · 用量 " + qty(b.usage, b.unit) +
                (if (b.unitPriceFen > 0) " × ¥" + money(b.unitPriceFen / 100.0) + "/" + b.unit else "") +
                " · " + b.dueText,
                            onClick = { onOpenBill(b.id) },
                        )
                        val pending = b.status == BillStatus.PENDING
                        // 真实模式只留「确认账单」：后端没有推送接口，确认时自动生成站内提醒。
                        val confirming = busy == b.id + ":confirm"
                        // 第 3 版 §8.5：小组会计可对未缴费账单线下代登记缴费（需 utility:bill:confirm）。
                        val offlineAllowed = canConfirm && (pending ||
                            b.status == BillStatus.CONFIRMED || b.status == BillStatus.OVERDUE)
                        if ((useRemote && pending) || offlineAllowed) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                if (useRemote && pending) {
                                    OutlinedButton(
                                        onClick = {
                                            busy = b.id + ":confirm"
                                            billError = null
                                            tip = null
                                            scope.launch {
                                                when (val result = AppContainer.utility.confirmBill(b.id)) {
                                                    is ApiResult.Ok ->
                                                        tip = "已确认 " + b.household + " 的 " + b.period + " 账单，状态变为待缴费。"
                                                    is ApiResult.Err -> billError = result.errorMessage
                                                    is ApiResult.Net -> billError = result.errorMessage
                                                }
                                                busy = null
                                            }
                                        },
                                        enabled = busy == null,
                                    ) {
                                        Text(if (confirming) "确认中…" else "确认账单")
                                    }
                                }
                                if (offlineAllowed) {
                                    OutlinedButton(
                                        onClick = {
                                            billError = null
                                            tip = null
                                            offlineBill = b
                                        },
                                        enabled = busy == null,
                                    ) {
                                        Text("代登记缴费")
                                    }
                                }
                            }
                        }
                        if (i != filtered.lastIndex) DividerLine()
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            SampleDataHint()
            Spacer(Modifier.height(24.dp))
            }
        }
    }

    offlineBill?.let { bill ->
        OfflinePayDialog(
            bill = bill,
            onDismiss = { offlineBill = null },
            onSubmit = { amountCents, payMode, receiptNo, note ->
                val remark = buildString {
                    if (receiptNo.isNotBlank()) append("凭证 ").append(receiptNo)
                    if (note.isNotBlank()) {
                        if (isNotEmpty()) append("；")
                        append(note)
                    }
                }
                val result = AppContainer.utility.registerOfflinePayment(
                    billId = bill.id,
                    amountCents = amountCents,
                    payerName = bill.confirmedBy.orEmpty(),
                    payMode = payMode,
                    receiptFileId = null,
                    paidAt = null,
                    remark = remark,
                )
                if (result is ApiResult.Ok) {
                    billError = null
                    tip = "已代登记缴费，缴费单号 " + result.data
                }
                result
            },
        )
    }
}

@Composable
fun UtilityBillDetailScreen(
    billId: String,
    onOpenConfirm: (String) -> Unit,
    onOpenPay: (String) -> Unit,
    onOpenMineDetail: (String) -> Unit,
    onBack: () -> Unit,
) {
    val billsState = AppContainer.utility.billsState
    val bill = billsState.data.firstOrNull { it.id == billId }

    Scaffold(
        containerColor = PageBackground,
        topBar = {
            GovTopBar(
                title = "账单明细",
                subtitle = if (bill == null) null else bill.period + " · " + bill.household,
                onBack = onBack,
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
        ) {
            LoadableBlock(load = billsState) { _ ->
            if (bill == null) {
                EmptyState(Icons.Outlined.Receipt, "账单不存在", "该账单可能已被撤回或尚未生成，请返回列表重新选择。")
                SampleDataHint()
                return@LoadableBlock
            }

            SectionCard(title = "账单信息") {
                InfoRow(label = "户号", value = bill.household)
                if (bill.address != "—") InfoRow(label = "地址", value = bill.address)
                InfoRow(label = "周期", value = bill.period + "（" + periodRange(bill.period) + "）")
                DividerLine()
                Spacer(Modifier.height(6.dp))
                InfoRow(label = "上期读数", value = qty(bill.lastReading, bill.unit))
                InfoRow(label = "本期读数", value = qty(bill.currentReading, bill.unit))
                InfoRow(label = "用量", value = qty(bill.usage, bill.unit))
                InfoRow(label = "计费单价", value = billPriceText(bill))
                if (bill.unitPriceFen > 0 && bill.fixedFeeFen > 0) {
                    InfoRow(label = "固定费", value = "¥" + money(bill.fixedFeeFen / 100.0))
                }
                DividerLine()
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("金额", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                    Spacer(Modifier.weight(1f))
                    AmountText(bill.amount, GovBlue, 22)
                }
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("状态", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                    Spacer(Modifier.weight(1f))
                    StatusChip(bill.status.label, billTone(bill.status))
                }
                InfoRow(label = "截止日", value = bill.dueText)
                if (bill.unitPriceFen > 0) {
                    Text(
                        billAmountText(bill),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextTertiary,
                    )
                }
                InfoRow(
                    label = "确认人",
                    value = bill.confirmedBy ?: "待小组会计确认",
                    valueColor = if (bill.confirmedBy == null) GovAmber else MaterialTheme.colorScheme.onSurface,
                )
            }

            Spacer(Modifier.height(12.dp))
            SectionCard(title = "已推送记录（站内提醒）") {
                val useRemote = AppContainer.useRemote
                if (bill.status == BillStatus.PENDING) {
                    Text(
                        if (useRemote) {
                            "账单尚未确认；确认后由后端自动生成 BILL_CONFIRMED 站内提醒。"
                        } else {
                            "账单尚未确认，暂未生成推送记录；确认后进入待推送队列。"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TimelineDot(active = true)
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                if (useRemote) "后端已生成站内提醒（BILL_CONFIRMED）" else "站内提醒已推送至居民端待办",
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                bill.period + " 账单 · ¥" + money(bill.amount) + " · 不依赖短信/微信",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextTertiary,
                            )
                        }
                    }
                    if (bill.status == BillStatus.PAID) {
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TimelineDot(active = true)
                            Spacer(Modifier.width(8.dp))
                            Column {
                                Text("已收到缴费登记", style = MaterialTheme.typography.bodyMedium)
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    if (useRemote) "渠道 MOCK_QR · 凭证号见缴费记录" else "线下现金 · 小组会计已确认",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextTertiary,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            if (bill.status == BillStatus.PENDING) {
                Button(
                    onClick = { onOpenConfirm(bill.id) },
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = GovBlue),
                ) {
                    Text("去确认账单")
                }
                Spacer(Modifier.height(10.dp))
            }
            if (bill.status != BillStatus.PAID) {
                OutlinedButton(
                    onClick = { onOpenPay(bill.id) },
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                ) {
                    Text("缴费登记")
                }
                Spacer(Modifier.height(10.dp))
            }
            OutlinedButton(
                onClick = { onOpenMineDetail(bill.id) },
                modifier = Modifier.fillMaxWidth().height(46.dp),
            ) {
                Text("查看居民视角")
            }

            Spacer(Modifier.height(12.dp))
            SampleDataHint()
            Spacer(Modifier.height(24.dp))
            }
        }
    }
}

/** 第 3 版 §8.6 对账 severity 筛选项：(文案, 后端码)；null = 全部。 */
private val severityOptions: List<Pair<String, String?>> =
    listOf("全部" to null, "高" to "HIGH", "中" to "MEDIUM", "低" to "LOW")

private val severityOrder = listOf("HIGH", "MEDIUM", "LOW")

/**
 * 第 3 版 §8.6 账单自动对账（GET /api/v1/utility/reconciliation）。
 * 挂在水电费管理工作台内部（不改 AppNavHost），按 utility:summary:read 门控。
 */
@Composable
private fun UtilityReconScreen(onBack: () -> Unit) {
    val useRemote = AppContainer.useRemote
    val perms = AppContainer.session.permissions
    val allowed = !useRemote || Perms.UTILITY_SUMMARY_READ in perms
    val scope = rememberCoroutineScope()
    var period by remember { mutableStateOf("") }
    var severity by remember { mutableStateOf<String?>(null) }
    var load by remember { mutableStateOf<ReconResult?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun query() {
        loading = true
        error = null
        scope.launch {
            when (
                val result = AppContainer.utility.reconciliation(
                    period = period.trim().takeIf { it.isNotEmpty() },
                    severity = severity,
                )
            ) {
                is ApiResult.Ok -> load = result.data
                is ApiResult.Err -> error = result.errorMessage
                is ApiResult.Net -> error = result.errorMessage
            }
            loading = false
        }
    }

    LaunchedEffect(Unit) { if (allowed) query() }

    Scaffold(
        containerColor = PageBackground,
        topBar = {
            GovTopBar(
                title = "账单自动对账",
                subtitle = "账单 / 订单 / 缴费流水三方核对",
                onBack = onBack,
                actions = {
                    TextButton(onClick = { if (allowed) query() }, enabled = !loading) { Text("刷新") }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
        ) {
            if (!allowed) {
                // 与列表页同一口径：没有 utility:summary:read 时给可操作提示，不留白屏。
                ErrorBlock(
                    message = "当前账号没有读取这块数据的权限（后端 40301）。" +
                        "请联系管理员为该角色开通 utility:summary:read 后再试。",
                )
                return@Column
            }

            SectionCard(title = "筛选") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = period,
                        onValueChange = { period = it },
                        label = { Text("账期 YYYY-MM（可空）") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    Button(onClick = { query() }, enabled = !loading) {
                        Text(if (loading) "查询中…" else "查询")
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    severityOptions.forEach { (label, code) ->
                        ChoiceChip(
                            text = label,
                            selected = severity == code,
                            onClick = {
                                severity = code
                                query()
                            },
                        )
                    }
                }
            }

            val data = load
            when {
                data == null && loading -> LoadingBlock()
                data == null && error != null -> ErrorBlock(message = error.orEmpty(), onRetry = { query() })
                data == null -> LoadingBlock()
                else -> {
                    Spacer(Modifier.height(12.dp))
                    SectionCard(title = "对账汇总") {
                        Row(modifier = Modifier.fillMaxWidth()) {
                            MetricTile(
                                label = "已核对",
                                value = data.summary.checkedCount.toString(),
                                accent = GovBlue,
                                modifier = Modifier.weight(1f),
                            )
                            MetricTile(
                                label = "异常",
                                value = data.summary.issueCount.toString(),
                                accent = GovRed,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Row(modifier = Modifier.fillMaxWidth()) {
                            MetricTile(
                                label = "高危",
                                value = data.summary.highCount.toString(),
                                accent = GovRed,
                                modifier = Modifier.weight(1f),
                            )
                            MetricTile(
                                label = "中危",
                                value = data.summary.mediumCount.toString(),
                                accent = GovAmber,
                                modifier = Modifier.weight(1f),
                            )
                            MetricTile(
                                label = "低危",
                                value = data.summary.lowCount.toString(),
                                accent = GovBlue,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    if (data.issues.isEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        SectionCard {
                            EmptyState(
                                Icons.Outlined.Receipt,
                                "本期没有发现对账异常",
                                "账单、订单与缴费流水三方一致，无需处理。",
                            )
                        }
                    } else {
                        severityOrder.forEach { code ->
                            val group = data.issues.filter { it.severity.equals(code, ignoreCase = true) }
                            if (group.isEmpty()) return@forEach
                            Spacer(Modifier.height(12.dp))
                            SectionCard(title = severityLabel(code) + "危异常（" + group.size + " 条）") {
                                group.forEachIndexed { index, issue ->
                                    ReconIssueRow(issue)
                                    if (index != group.lastIndex) DividerLine()
                                }
                            }
                        }
                        // 后端以后新增的 severity 码不隐藏，原码展示。
                        val unknown = data.issues.filter { issue ->
                            severityOrder.none { it.equals(issue.severity, ignoreCase = true) }
                        }
                        if (unknown.isNotEmpty()) {
                            Spacer(Modifier.height(12.dp))
                            SectionCard(title = "其他异常（" + unknown.size + " 条）") {
                                unknown.forEachIndexed { index, issue ->
                                    ReconIssueRow(issue)
                                    if (index != unknown.lastIndex) DividerLine()
                                }
                            }
                        }
                    }

                    if (error != null) {
                        Spacer(Modifier.height(12.dp))
                        SoftHint("刷新失败：" + error.orEmpty())
                    }
                    Spacer(Modifier.height(12.dp))
                    SampleDataHint()
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}

/** 一条对账异常：按 severity 分组后，组内再按 issue_type 归类展示。 */
@Composable
private fun ReconIssueRow(issue: ReconIssue) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                issueTypeLabel(issue.issueType),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            StatusChip(
                severityLabel(issue.severity) + "危",
                when {
                    issue.severity.equals("HIGH", ignoreCase = true) -> TodoTone.DANGER
                    issue.severity.equals("MEDIUM", ignoreCase = true) -> TodoTone.WARNING
                    else -> TodoTone.INFO
                },
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            issue.bizType + " · 账期 " + issue.period + " · 户号 " + issue.payerRef,
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary,
        )
        InfoRow("账单号", issue.billNo)
        InfoRow("订单号", issue.orderNo)
        if (issue.paymentNo != "—") InfoRow("缴费单号", issue.paymentNo)
        InfoRow("账单金额", issue.billAmountText)
        InfoRow("已缴金额", issue.paidText)
        if (issue.description.isNotBlank() && issue.description != "—") {
            Spacer(Modifier.height(4.dp))
            Text(issue.description, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        }
        if (issue.suggestion.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text("建议：" + issue.suggestion, style = MaterialTheme.typography.bodySmall, color = TextTertiary)
        }
    }
}

/**
 * 第 3 版 §8.5 线下代登记缴费弹窗：金额默认账单金额，
 * 缴费方式与凭证号后端没有字段，由仓库合进 remark。
 */
@Composable
private fun OfflinePayDialog(
    bill: UtilityBill,
    onDismiss: () -> Unit,
    onSubmit: suspend (amountCents: Long, payMode: String, receiptNo: String, note: String) -> ApiResult<String>,
) {
    val scope = rememberCoroutineScope()
    var amount by remember { mutableStateOf(money(bill.amount)) }
    var mode by remember { mutableStateOf("银行转账") }
    var receiptNo by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val modes = listOf("现金", "银行转账", "微信线下")

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("代登记缴费") },
        text = {
            Column {
                Text(
                    shortHousehold(bill.household) + " · " + bill.period + " · 账单 " + money(bill.amount) + " 元",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = it; error = null },
                    label = { Text("缴费金额（元）") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                Spacer(Modifier.height(8.dp))
                FieldLabel("缴费方式")
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    modes.forEach { label ->
                        ChoiceChip(text = label, selected = label == mode, onClick = { mode = label })
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = receiptNo,
                    onValueChange = { receiptNo = it; error = null },
                    label = { Text("凭证号（可空）") },
                    singleLine = true,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("备注（可空）") },
                    singleLine = true,
                )
                SoftHint("金额必须等于订单待缴金额；渠道固定 MOCK_QR，缴费方式与凭证号写入备注。")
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
                    val cents = amount.trim().toDoubleOrNull()?.let { (it * 100).roundToLong() }
                    if (cents == null) {
                        error = "金额格式不正确"
                    } else if (cents <= 0L) {
                        // 0.7.9 修 A-14：0 元不再被后端/仓库静默替换成账单全额。
                        error = "实缴金额必须大于 0"
                    } else {
                        busy = true
                        error = null
                        scope.launch {
                            when (val result = onSubmit(cents, mode, receiptNo.trim(), note.trim())) {
                                is ApiResult.Ok -> onDismiss()
                                is ApiResult.Err -> error = result.errorMessage
                                is ApiResult.Net -> error = result.errorMessage
                            }
                            busy = false
                        }
                    }
                },
            ) { Text(if (busy) "提交中…" else "确认登记") }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onDismiss) { Text("取消") }
        },
    )
}

/** 后端 severity 码 -> 中文（码值本身不硬编码进文案）。 */
private fun severityLabel(code: String): String = when (code.uppercase()) {
    "HIGH" -> "高"
    "MEDIUM" -> "中"
    "LOW" -> "低"
    else -> code.ifBlank { "未知" }
}

/** 后端 issue_type 码 -> 中文（§8.6 的 8 类异常）。 */
private fun issueTypeLabel(code: String): String = when (code.uppercase()) {
    "BILL_AMOUNT_RULE_MISMATCH" -> "账单金额与计费规则不一致"
    "MISSING_ORDER" -> "账单缺少对应订单"
    "BILL_ORDER_AMOUNT_MISMATCH" -> "账单与订单金额不一致"
    "ORDER_PAID_MISMATCH" -> "订单已缴金额与流水不一致"
    "ORDER_STATUS_MISMATCH" -> "订单状态与缴费流水不一致"
    "DUPLICATE_ORDER_PAYMENT" -> "同一订单重复缴费"
    "BILL_STATUS_MISMATCH" -> "账单状态与订单不一致"
    "MISSING_PAYER_ACCOUNT" -> "缴费人缺少账户信息"
    else -> code.ifBlank { "未识别的异常类型" }
}
