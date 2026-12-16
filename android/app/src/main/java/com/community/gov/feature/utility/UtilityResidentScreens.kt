package com.community.gov.feature.utility

import com.community.gov.core.network.errorMessage
import com.community.gov.ui.theme.RadiusCard
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.community.gov.core.model.BillStatus
import com.community.gov.core.model.TodoTone
import com.community.gov.core.network.ApiResult
import com.community.gov.ui.components.AmountText
import com.community.gov.ui.components.SampleDataHint
import com.community.gov.ui.components.DividerLine
import com.community.gov.ui.components.DraftNoticeBar
import com.community.gov.ui.components.EmptyState
import com.community.gov.ui.components.FieldLabel
import com.community.gov.ui.components.GovTopBar
import com.community.gov.ui.components.InfoRow
import com.community.gov.ui.components.LoadableBlock
import com.community.gov.ui.components.PayModeRow
import com.community.gov.ui.components.PhotoPickerRow
import com.community.gov.ui.components.SectionCard
import com.community.gov.ui.components.SoftHint
import com.community.gov.ui.components.StatusChip
import com.community.gov.ui.components.TimelineDot
import com.community.gov.ui.theme.GovBlue
import com.community.gov.ui.theme.GovHeaderGradient
import com.community.gov.ui.theme.GovGreen
import com.community.gov.ui.theme.GovRed
import com.community.gov.ui.theme.PageBackground
import com.community.gov.ui.theme.TextSecondary
import com.community.gov.ui.theme.TextTertiary
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

private const val MY_HOUSEHOLD = "3 组 12 号"

/** 后端 /payments/confirm 没有渠道字段（渠道固定 MOCK_QR）：缴费方式、凭证号与备注并入 remark。 */
private fun paymentModeText(mode: String, voucher: String, note: String): String {
    val parts = mutableListOf(mode)
    val voucherText = voucher.trim()
    if (voucherText.isNotEmpty()) parts.add("凭证 " + voucherText)
    val noteText = note.trim()
    if (noteText.isNotEmpty()) parts.add(noteText)
    return parts.joinToString(" · ")
}

internal const val PAY_DRAFT_KEY = "utility.pay"

@Serializable
internal data class UtilityPayDraft(
    val mode: String = "",
    val amountText: String = "",
    val voucher: String = "",
    val note: String = "",
    val photos: List<String> = emptyList(),
)

@Composable
private fun FlowStep(active: Boolean, title: String, note: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TimelineDot(active = active)
        Spacer(Modifier.width(8.dp))
        Text(
            title,
            style = MaterialTheme.typography.bodyMedium,
            color = if (active) MaterialTheme.colorScheme.onSurface else TextTertiary,
        )
        Spacer(Modifier.weight(1f))
        Text(note, style = MaterialTheme.typography.bodySmall, color = TextTertiary)
    }
}

@Composable
fun UtilityMineScreen(
    onOpenDetail: (String) -> Unit,
    onOpenPayments: () -> Unit,
    onBack: () -> Unit,
) {
    val billsState = AppContainer.utility.billsState
    val paymentsState = AppContainer.utility.paymentsState
    val useRemote = AppContainer.useRemote

    Scaffold(
        containerColor = PageBackground,
        topBar = {
            GovTopBar(
                title = "我的水电账单",
                subtitle = if (useRemote) "后端按本人账号返回账单" else "王海涛 · 第3居民小组",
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
            LoadableBlock(load = billsState) { bills ->
            // 真实模式：后端按缴费人账号只返回本人账单，前端不再按样例户号过滤。
            val myBills = if (useRemote) bills else bills.filter { it.household == MY_HOUSEHOLD }
            val dueBill = myBills.firstOrNull { it.status != BillStatus.PAID }
            if (dueBill == null) {
                SectionCard(title = "当前待缴") {
                    Text("本期无待缴账单，可查看历史缴费记录。", style = MaterialTheme.typography.bodyMedium)
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Brush.linearGradient(GovHeaderGradient), RoundedCornerShape(RadiusCard))
                        .padding(18.dp),
                ) {
                    Column {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "本期待缴 · " + dueBill.period,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.85f),
                            )
                            Spacer(Modifier.weight(1f))
                            StatusChip(dueBill.status.label, billTone(dueBill.status))
                        }
                        Spacer(Modifier.height(8.dp))
                        AmountText(dueBill.amount, Color.White, 30)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "户号 " + dueBill.household + " · " + dueBill.dueText,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.9f),
                        )
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = { onOpenDetail(dueBill.id) },
                            modifier = Modifier.fillMaxWidth().height(42.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = GovBlue,
                            ),
                        ) {
                            Text("立即缴费")
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            if (myBills.isEmpty()) {
                SoftHint("暂无账单数据 · 请在 PC 管理端完成抄表与账期配置后刷新。")
                Spacer(Modifier.height(10.dp))
            }
            SectionCard(title = "本户账单") {
                when {
                    myBills.isEmpty() -> EmptyState(Icons.Outlined.WaterDrop, "暂无账单", "抄表确认后账单会显示在此。")
                    else -> myBills.forEachIndexed { i, b ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenDetail(b.id) }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(b.period + if (useRemote) " 账单" else " 水费", style = MaterialTheme.typography.titleSmall)
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    "用量 " + qty(b.usage, b.unit) +
                                        (if (useRemote && b.unitPriceFen > 0) " × ¥" + money(b.unitPriceFen / 100.0) + "/" + b.unit else "") +
                                        " · " + b.dueText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                AmountText(b.amount, GovBlue, 16)
                                Spacer(Modifier.height(4.dp))
                                StatusChip(b.status.label, billTone(b.status))
                            }
                        }
                        if (i != myBills.lastIndex) DividerLine()
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            LoadableBlock(load = paymentsState) { payments ->
            SectionCard(title = "历史账单（已缴费）") {
                payments.forEachIndexed { i, p ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenPayments)
                            .padding(vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(p.title, style = MaterialTheme.typography.titleSmall)
                            Spacer(Modifier.height(3.dp))
                            Text(
                                p.timeText + " · " + p.mode,
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                        }
                        AmountText(p.amount, GovBlue, 15)
                        Icon(
                            Icons.Outlined.ChevronRight,
                            contentDescription = null,
                            tint = TextTertiary,
                            modifier = Modifier.padding(start = 6.dp),
                        )
                    }
                    if (i != payments.lastIndex) DividerLine()
                }
            }
            }

            Spacer(Modifier.height(12.dp))
            SectionCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenPayments)
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Outlined.Payments, contentDescription = null, tint = GovGreen)
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("缴费记录", style = MaterialTheme.typography.bodyMedium)
                        Spacer(Modifier.height(2.dp))
                        Text("按缴费方式汇总 · 凭证号可查", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    }
                    Icon(Icons.Outlined.ChevronRight, contentDescription = null, tint = TextTertiary)
                }
            }

            Spacer(Modifier.height(12.dp))
            SampleDataHint()
            Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
fun UtilityMineDetailScreen(
    billId: String,
    onOpenPay: (String) -> Unit,
    onBack: () -> Unit,
) {
    val billsState = AppContainer.utility.billsState
    val bill = billsState.data.firstOrNull { it.id == billId }
    val useRemote = AppContainer.useRemote

    Scaffold(
        containerColor = PageBackground,
        topBar = {
            GovTopBar(
                title = "账单详情",
                subtitle = if (bill == null) {
                    null
                } else {
                    bill.period + (if (useRemote) " 账单 · " else " 水费 · ") + bill.household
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
            LoadableBlock(load = billsState) { _ ->
            if (bill == null) {
                EmptyState(Icons.Outlined.WaterDrop, "账单不存在", "该账单可能已被撤回，请返回上一页重新选择。")
                SoftHint("无对应账单时不会发起缴费登记。")
                return@LoadableBlock
            }

            SectionCard {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            bill.period + if (useRemote) " 账单" else " 水费",
                            style = MaterialTheme.typography.titleSmall,
                            color = TextSecondary,
                        )
                        Spacer(Modifier.height(6.dp))
                        AmountText(bill.amount, GovBlue, 28)
                    }
                    StatusChip(bill.status.label, billTone(bill.status))
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    if (useRemote) {
                        billAmountText(bill)
                    } else {
                        "应缴金额 = 用水量 " + qty(bill.usage) + " × 单价 " + money(UNIT_PRICE) + " 元/吨"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextTertiary,
                )
            }

            Spacer(Modifier.height(12.dp))
            SectionCard(title = if (bill.unit == "度") "用电明细" else "用水明细") {
                InfoRow(label = "户号", value = bill.household)
                if (bill.address != "—") InfoRow(label = "地址", value = bill.address)
                InfoRow(label = "周期", value = bill.period + "（" + periodRange(bill.period) + "）")
                DividerLine()
                Spacer(Modifier.height(6.dp))
                InfoRow(label = "上期读数", value = qty(bill.lastReading, bill.unit))
                InfoRow(label = "本期读数", value = qty(bill.currentReading, bill.unit))
                InfoRow(label = "本期用量", value = qty(bill.usage, bill.unit))
                InfoRow(label = "截止日", value = bill.dueText)
                if (useRemote && !bill.currentReading.isFinite()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "读数明细由抄表员录入；居民端只展示账单快照的用量、单价与金额。",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextTertiary,
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            SectionCard(title = "单价与计费口径") {
                InfoRow(
                    label = "计费单价",
                    value = if (useRemote) billPriceText(bill) else money(UNIT_PRICE) + " 元/吨",
                )
                if (useRemote) {
                    InfoRow(
                        label = "固定费",
                        value = if (bill.unitPriceFen > 0) "¥" + money(bill.fixedFeeFen / 100.0) else "—",
                    )
                }
                InfoRow(
                    label = "核算周期",
                    value = if (useRemote) bill.period + "（" + periodRange(bill.period) + "）" else "按季度核算",
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    if (useRemote) {
                        billAmountText(bill) + "。单价为出账时的价格规则快照，改价格不影响已出账单。"
                    } else {
                        "依据《社区水费收缴管理办法（2026 版）》第 6 条：水费按季度核算，逾期 15 日以上纳入站内提醒名单，由小组会计发起催缴。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }

            Spacer(Modifier.height(12.dp))
            SectionCard(title = "办理进度") {
                FlowStep(active = true, title = "抄表员上传读数", note = "已完成")
                FlowStep(
                    active = bill.status != BillStatus.PENDING,
                    title = "小组会计确认账单",
                    note = if (bill.status == BillStatus.PENDING) "待确认" else "已确认",
                )
                FlowStep(
                    active = bill.status == BillStatus.CONFIRMED || bill.status == BillStatus.OVERDUE || bill.status == BillStatus.PAID,
                    title = if (useRemote) "后端生成站内提醒" else "站内提醒推送",
                    note = if (bill.status == BillStatus.PENDING) {
                        if (useRemote) "未生成" else "未推送"
                    } else {
                        if (useRemote) "已生成" else "已推送"
                    },
                )
                FlowStep(
                    active = bill.status == BillStatus.PAID,
                    title = "缴费完成",
                    note = if (bill.status == BillStatus.PAID) "已缴费" else "待缴费",
                )
            }

            Spacer(Modifier.height(14.dp))
            if (bill.status == BillStatus.PAID) {
                SoftHint("本账单已缴费，凭证可在「缴费记录」中查看。")
            } else {
                SoftHint("请在 " + bill.dueText + " 前完成缴费；线下缴费后由小组会计确认入账。")
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { onOpenPay(bill.id) },
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = GovBlue),
                ) {
                    Text("去缴费登记")
                }
            }

            Spacer(Modifier.height(12.dp))
            SampleDataHint()
            Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
fun UtilityPayScreen(billId: String, onBack: () -> Unit) {
    val billsState = AppContainer.utility.billsState
    val bill = billsState.data.firstOrNull { it.id == billId }
    val context = LocalContext.current
    var mode by remember(billId) { mutableStateOf("现金") }
    var amountText by remember(billId, bill?.amount) { mutableStateOf(if (bill == null) "" else money(bill.amount)) }
    var voucher by remember(billId) { mutableStateOf("") }
    var note by remember(billId) { mutableStateOf("") }
    var photos by remember(billId) { mutableStateOf(emptyList<String>()) }
    var submitted by remember(billId) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val useRemote = AppContainer.useRemote
    var submitting by remember(billId) { mutableStateOf(false) }
    var submitError by remember(billId) { mutableStateOf<String?>(null) }
    var voucherNo by remember(billId) { mutableStateOf<String?>(null) }
    var noticeAt by remember(billId) {
        mutableStateOf(
            if (DraftStore.has(context, PAY_DRAFT_KEY)) {
                DraftStore.savedAtText(context, PAY_DRAFT_KEY) ?: "刚刚"
            } else {
                null
            },
        )
    }
    val persistDraft: () -> Unit = {
        DraftStore.save(
            context,
            PAY_DRAFT_KEY,
            utilityDraftJson.encodeToString(
                UtilityPayDraft.serializer(),
                UtilityPayDraft(mode = mode, amountText = amountText, voucher = voucher, note = note, photos = photos),
            ),
        )
    }

    Scaffold(
        containerColor = PageBackground,
        topBar = {
            GovTopBar(
                title = "缴费登记",
                subtitle = "线下缴费 · 凭证留档",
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
                EmptyState(Icons.Outlined.Payments, "账单不存在", "无法为不存在的账单登记缴费，请返回重新选择。")
                SampleDataHint()
                return@LoadableBlock
            }

            // 上送金额取输入框的实缴额，未填才回落到应缴额（0.7.9 修 A-04：原先前端展示输入额、上送账单额）。
            val enteredCents = amountText.toDoubleOrNull()?.let { Math.round(it * 100) }
            val payAmountCents = enteredCents?.takeIf { it > 0L } ?: Math.round(bill.amount * 100)
            val notice = noticeAt
            if (notice != null) {
                DraftNoticeBar(
                    savedAt = notice,
                    onRestore = {
                        val json = DraftStore.load(context, PAY_DRAFT_KEY)
                        val restored = if (json == null) {
                            null
                        } else {
                            runCatching {
                                utilityDraftJson.decodeFromString(UtilityPayDraft.serializer(), json)
                            }.getOrNull()
                        }
                        if (restored != null) {
                            mode = restored.mode.ifEmpty { "现金" }
                            amountText = restored.amountText
                            voucher = restored.voucher
                            note = restored.note
                            photos = restored.photos
                            submitted = false
                        }
                        noticeAt = null
                    },
                    onDiscard = {
                        DraftStore.clear(context, PAY_DRAFT_KEY)
                        mode = "现金"
                        amountText = money(bill.amount)
                        voucher = ""
                        note = ""
                        photos = emptyList()
                        submitted = false
                        noticeAt = null
                    },
                )
                Spacer(Modifier.height(12.dp))
            }

            SectionCard(title = "待缴账单") {
                InfoRow(label = "户号", value = bill.household)
                InfoRow(label = "周期", value = bill.period)
                InfoRow(label = "应缴金额", value = "¥" + money(bill.amount))
                InfoRow(label = "截止日", value = bill.dueText)
            }

            Spacer(Modifier.height(12.dp))
            SectionCard(title = "缴费方式") {
                PayModeRow(
                    modes = listOf("现金", "银行转账", "微信线下"),
                    selected = mode,
                    onSelect = {
                        if (!submitted) {
                            mode = it
                            persistDraft()
                        }
                    },
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    if (useRemote) {
                        "后端缴费登记没有渠道字段（渠道固定 MOCK_QR）：缴费方式、凭证号与备注会写入缴费记录的 remark。"
                    } else {
                        "线下收取后由小组会计核对入账，登记信息与凭证号一并留档。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextTertiary,
                )
            }

            Spacer(Modifier.height(12.dp))
            SectionCard(title = "缴费信息") {
                FieldLabel("缴费金额（元）")
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { text ->
                        amountText = text.filter { it.isDigit() || it == '.' }
                        persistDraft()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    enabled = !submitted,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    placeholder = { Text("请输入实缴金额") },
                )
                Spacer(Modifier.height(10.dp))
                FieldLabel("缴费凭证号")
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = voucher,
                    onValueChange = { text ->
                        voucher = text
                        persistDraft()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    enabled = !submitted,
                    placeholder = { Text("如 SK-20260427-0007") },
                )
                Spacer(Modifier.height(10.dp))
                FieldLabel("备注")
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = note,
                    onValueChange = { text ->
                        note = text
                        persistDraft()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !submitted,
                    maxLines = 3,
                    placeholder = { Text("可填写代缴人、票据情况等") },
                )
            }

            Spacer(Modifier.height(12.dp))
            SectionCard(title = "缴费凭证") {
                PhotoPickerRow(
                    photos = photos,
                    onPhotosChange = {
                        photos = it
                        persistDraft()
                    },
                    max = 3,
                    label = "缴费凭证照片",
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    if (useRemote) {
                        "真实模式：后端缴费登记没有凭证字段，照片只在本地留档、不上传；凭证号请填在「缴费信息」里。"
                    } else {
                        "凭证照片与缴费登记一并留档，用于线下收款核对。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextTertiary,
                )
            }

            Spacer(Modifier.height(14.dp))
            Button(
                onClick = {
                    if (!useRemote) {
                        submitted = true
                        DraftStore.clear(context, PAY_DRAFT_KEY)
                        noticeAt = null
                        return@Button
                    }
                    submitting = true
                    submitError = null
                    scope.launch {
                        when (
                            val result = AppContainer.utility.createPayment(
                                billId = billId,
                                amountCents = payAmountCents,
                                payMode = paymentModeText(mode, voucher, note),
                                voucherFiles = photos,
                            )
                        ) {
                            is ApiResult.Ok -> {
                                voucherNo = result.data
                                submitted = true
                                DraftStore.clear(context, PAY_DRAFT_KEY)
                                noticeAt = null
                            }
                            is ApiResult.Err -> submitError = result.errorMessage
                            is ApiResult.Net -> submitError = result.errorMessage
                        }
                        submitting = false
                    }
                },
                enabled = !submitted && !submitting && (enteredCents ?: 0L) > 0L,
                modifier = Modifier.fillMaxWidth().height(46.dp),
                colors = ButtonDefaults.buttonColors(containerColor = GovBlue),
            ) {
                Text(
                    when {
                        submitting -> "提交中…"
                        submitted -> "已提交"
                        else -> "提交缴费登记"
                    },
                )
            }
            val err = submitError
            if (err != null) {
                Spacer(Modifier.height(10.dp))
                Text(err, style = MaterialTheme.typography.bodyMedium, color = GovRed)
            }

            if (submitted) {
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "登记状态",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                    Spacer(Modifier.width(8.dp))
                    StatusChip("已登记待确认", TodoTone.WARNING)
                }
                Spacer(Modifier.height(10.dp))
                val no = voucherNo
                SoftHint(
                    if (no != null) {
                        "已登记成功。方式：" + mode + " · 金额 ¥" + money(payAmountCents / 100.0) +
                            " · 后端缴费单号 " + no + "，账单状态已更新（以后端账单列表为准）。"
                    } else {
                        "已提交，待小组会计确认。方式：" + mode + " · 金额 ¥" + money(payAmountCents / 100.0) +
                            " · 凭证号 " + (if (voucher.isEmpty()) "待补录" else voucher)
                    },
                )
            }

            Spacer(Modifier.height(12.dp))
            SampleDataHint()
            Spacer(Modifier.height(24.dp))
            }
        }
    }
}
