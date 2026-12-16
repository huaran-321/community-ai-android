package com.community.gov.feature.utility

import com.community.gov.core.network.errorMessage
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Receipt
import androidx.compose.material.icons.outlined.Send
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import com.community.gov.app.AppContainer
import com.community.gov.core.model.BillStatus
import com.community.gov.core.model.TodoTone
import com.community.gov.core.network.ApiResult
import com.community.gov.ui.components.AmountText
import com.community.gov.ui.components.SampleDataHint
import com.community.gov.ui.components.DividerLine
import com.community.gov.ui.components.EmptyState
import com.community.gov.ui.components.GovTopBar
import com.community.gov.ui.components.InfoRow
import com.community.gov.ui.components.LoadableBlock
import com.community.gov.ui.components.SectionCard
import com.community.gov.ui.components.SoftHint
import com.community.gov.ui.components.StatusChip
import com.community.gov.ui.theme.GovBlue
import com.community.gov.ui.theme.GovGreen
import com.community.gov.ui.theme.GovRed
import com.community.gov.ui.theme.PageBackground
import com.community.gov.ui.theme.TextSecondary
import com.community.gov.ui.theme.TextTertiary
import kotlinx.coroutines.launch

@Composable
fun UtilityConfirmScreen(billId: String, onBack: () -> Unit) {
    val billsState = AppContainer.utility.billsState
    val bill = billsState.data.firstOrNull { it.id == billId }
    var confirmed by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val useRemote = AppContainer.useRemote
    var submitting by remember { mutableStateOf(false) }
    var confirmError by remember { mutableStateOf<String?>(null) }

    Scaffold(
        containerColor = PageBackground,
        topBar = {
            GovTopBar(
                title = "账单确认",
                subtitle = "小组会计核对并确认",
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
                EmptyState(Icons.Outlined.Receipt, "账单不存在", "请返回账单列表重新选择要确认的账单。")
                SampleDataHint()
                return@LoadableBlock
            }
            val status = if (confirmed) BillStatus.CONFIRMED else bill.status

            SectionCard(title = "待确认信息") {
                InfoRow(label = "户号", value = bill.household)
                InfoRow(label = "地址", value = bill.address)
                InfoRow(label = "周期", value = bill.period)
                DividerLine()
                Spacer(Modifier.height(6.dp))
                InfoRow(label = "上期读数", value = qty(bill.lastReading, bill.unit))
                InfoRow(label = "本期读数", value = qty(bill.currentReading, bill.unit))
                InfoRow(label = "用量", value = qty(bill.usage, bill.unit))
                InfoRow(
                    label = "计费单价",
                    value = if (useRemote) "以后端账单 unit_price_fen 为准" else money(UNIT_PRICE) + " 元/吨",
                )
                DividerLine()
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("应缴金额", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                    Spacer(Modifier.weight(1f))
                    AmountText(bill.amount, GovBlue, 22)
                }
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("当前状态", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                    Spacer(Modifier.weight(1f))
                    StatusChip(status.label, billTone(status))
                }
                InfoRow(label = "抄表人", value = if (useRemote) "见后端抄表记录" else "李秀兰（抄表员）")
                InfoRow(
                    label = "确认人",
                    value = if (!confirmed) {
                        "待确认"
                    } else if (useRemote) {
                        "当前登录账号（小组会计）"
                    } else {
                        "李秀兰（小组会计）"
                    },
                    valueColor = if (confirmed) GovGreen else TextTertiary,
                )
            }

            Spacer(Modifier.height(14.dp))
            if (status == BillStatus.PENDING) {
                Button(
                    onClick = {
                        if (!useRemote) {
                            confirmed = true
                            return@Button
                        }
                        submitting = true
                        confirmError = null
                        scope.launch {
                            when (val result = AppContainer.utility.confirmBill(billId)) {
                                is ApiResult.Ok -> confirmed = true
                                is ApiResult.Err -> confirmError = result.errorMessage
                                is ApiResult.Net -> confirmError = result.errorMessage
                            }
                            submitting = false
                        }
                    },
                    enabled = !submitting,
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = GovBlue),
                ) {
                    Text(if (submitting) "确认中…" else "确认账单")
                }
                val err = confirmError
                if (err != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(err, style = MaterialTheme.typography.bodyMedium, color = GovRed)
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    if (useRemote) {
                        "确认后状态变更为「待缴费」，后端同时生成缴费订单并自动下发 BILL_CONFIRMED 站内提醒。"
                    } else {
                        "确认后状态变更为「待缴费」，并进入待推送队列生成站内提醒。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = TextTertiary,
                )
            } else {
                SoftHint(
                    if (confirmed) {
                        if (useRemote) {
                            "已确认：状态由「待确认」变更为「待缴费」，后端已自动生成站内提醒并创建缴费订单。"
                        } else {
                            "已确认：状态由「待确认」变更为「待缴费」，站内提醒已生成待推送。"
                        }
                    } else {
                        "该账单当前状态为「" + status.label + "」，无需再次确认。"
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

@Composable
fun UtilityPushScreen(onBack: () -> Unit) {
    val billsState = AppContainer.utility.billsState
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var pushedIds by remember { mutableStateOf(emptySet<String>()) }
    var tip by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val useRemote = AppContainer.useRemote
    var pushing by remember { mutableStateOf(false) }
    var pushError by remember { mutableStateOf<String?>(null) }

    Scaffold(
        containerColor = PageBackground,
        topBar = {
            GovTopBar(
                title = if (useRemote) "账单提醒" else "账单推送",
                subtitle = if (useRemote) "后端确认时自动生成 · 只读" else "站内提醒 · 待办下发",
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
            val pushable = bills.filter { it.status == BillStatus.CONFIRMED || it.status == BillStatus.OVERDUE }
            if (useRemote) {
                // 后端没有「推送账单」接口：确认账单时已自动生成 BILL_CONFIRMED 站内提醒，此处只读展示。
                SectionCard(title = "已确认待缴账单（" + pushable.size + " 户）") {
                    if (pushable.isEmpty()) {
                        EmptyState(Icons.Outlined.Send, "暂无已确认待缴账单", "小组会计确认账单后，后端自动生成站内提醒。")
                    } else {
                        pushable.forEachIndexed { i, b ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(b.household, style = MaterialTheme.typography.titleSmall)
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        b.period + " · " + qty(b.usage, b.unit) + " · " + b.dueText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = TextSecondary,
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    AmountText(b.amount, GovBlue, 15)
                                    Spacer(Modifier.height(4.dp))
                                    StatusChip(b.status.label, billTone(b.status))
                                }
                            }
                            if (i != pushable.lastIndex) DividerLine()
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                SoftHint(
                    "后端未提供「推送账单」接口：小组会计确认账单时已自动生成 BILL_CONFIRMED 站内提醒，" +
                        "居民端「待办」可见，本页不再提供推送操作。",
                )
                Spacer(Modifier.height(12.dp))
            } else {
            SectionCard(
                title = "可推送账单（" + pushable.size + " 户）",
                trailing = {
                    Text(
                        if (selected.size == pushable.size && pushable.isNotEmpty()) "取消全选" else "全选",
                        style = MaterialTheme.typography.labelMedium,
                        color = GovBlue,
                        modifier = Modifier.clickable {
                            selected = if (selected.size == pushable.size) {
                                emptySet()
                            } else {
                                pushable.map { it.id }.toSet()
                            }
                        },
                    )
                },
            ) {
                if (pushable.isEmpty()) {
                    EmptyState(Icons.Outlined.Send, "暂无可推送账单", "账单经小组会计确认后进入待推送队列。")
                } else {
                    pushable.forEachIndexed { i, b ->
                        val pushed = pushedIds.contains(b.id)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !pushed) {
                                    selected = if (selected.contains(b.id)) selected - b.id else selected + b.id
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = pushed || selected.contains(b.id),
                                onCheckedChange = null,
                                enabled = !pushed,
                                colors = CheckboxDefaults.colors(checkedColor = GovBlue),
                            )
                            Spacer(Modifier.width(4.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(b.household, style = MaterialTheme.typography.titleSmall)
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    b.period + " · " + qty(b.usage, b.unit) + " · " + b.dueText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                AmountText(b.amount, GovBlue, 15)
                                Spacer(Modifier.height(4.dp))
                                if (pushed) {
                                    StatusChip("已推送", TodoTone.INFO)
                                } else {
                                    StatusChip(b.status.label, billTone(b.status))
                                }
                            }
                        }
                        if (i != pushable.lastIndex) DividerLine()
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Button(
                onClick = {
                    val ids = selected.toList()
                    if (!useRemote) {
                        pushedIds = pushedIds + selected
                        tip = "已向 " + ids.size + " 户推送站内提醒，居民端「待办」可见。"
                        selected = emptySet()
                        return@Button
                    }
                    pushing = true
                    pushError = null
                    scope.launch {
                        val done = mutableSetOf<String>()
                        var failure: String? = null
                        for (id in ids) {
                            when (val result = AppContainer.utility.pushBill(id)) {
                                is ApiResult.Ok -> {
                                    done.add(id)
                                }
                                is ApiResult.Err -> {
                                    if (failure == null) failure = result.errorMessage
                                }
                                is ApiResult.Net -> {
                                    if (failure == null) failure = result.errorMessage
                                }
                            }
                        }
                        pushedIds = pushedIds + done
                        selected = selected - done
                        tip = if (done.isEmpty()) "" else "已向 " + done.size + " 户推送站内提醒，居民端「待办」可见。"
                        pushError = failure
                        pushing = false
                    }
                },
                enabled = selected.isNotEmpty() && !pushing,
                modifier = Modifier.fillMaxWidth().height(46.dp),
                colors = ButtonDefaults.buttonColors(containerColor = GovBlue),
            ) {
                Text(if (pushing) "推送中…" else "站内推送（" + selected.size + "）")
            }
            if (tip.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                SoftHint(tip)
            }
            val err = pushError
            if (err != null) {
                Spacer(Modifier.height(10.dp))
                Text(err, style = MaterialTheme.typography.bodyMedium, color = GovRed)
            }
            }

            Spacer(Modifier.height(12.dp))
            SoftHint(
                if (useRemote) {
                    "账单提醒由后端在确认账单时自动生成，不依赖短信/微信。"
                } else {
                    "推送仅走站内提醒与待办，不依赖短信/微信。"
                },
            )
            Spacer(Modifier.height(10.dp))
            SampleDataHint()
            Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
fun UtilityPaymentsScreen(onBack: () -> Unit) {

    Scaffold(
        containerColor = PageBackground,
        topBar = {
            GovTopBar(
                title = "缴费记录",
                subtitle = "线下缴费登记流水",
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
            LoadableBlock(load = AppContainer.utility.paymentsState) { payments ->
            val groups = payments.groupBy { it.mode }
            val total = payments.sumOf { it.amount }
            SectionCard(title = "按缴费方式汇总") {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("合计金额", style = MaterialTheme.typography.bodySmall, color = TextTertiary)
                        AmountText(total, GovBlue, 20)
                        Text(payments.size.toString() + " 笔", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    }
                    StatusChip("已入账", TodoTone.INFO)
                }
                if (groups.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    DividerLine()
                    groups.forEach { (mode, rows) ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            StatusChip(mode, TodoTone.INFO)
                            Spacer(Modifier.weight(1f))
                            Text(rows.size.toString() + " 笔", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            Spacer(Modifier.width(10.dp))
                            AmountText(rows.sumOf { it.amount }, GovGreen, 15)
                        }
                    }
                }
            }

            if (payments.isEmpty()) {
                SoftHint(
                    if (AppContainer.useRemote) {
                        "暂无缴费记录 · 缴费登记成功后由后端返回缴费单号（payment_no）。"
                    } else {
                        "暂无缴费记录 · 缴费登记后在此查看凭证，数据由 PC 管理端汇总。"
                    },
                )
                Spacer(Modifier.height(10.dp))
            }
            Spacer(Modifier.height(12.dp))
            SectionCard(title = "流水明细") {
                when {
                    payments.isEmpty() -> EmptyState(Icons.Outlined.Payments, "暂无缴费记录", "缴费登记成功后在此查看凭证号。")
                    else -> payments.forEachIndexed { i, p ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(p.title, style = MaterialTheme.typography.titleSmall)
                                Spacer(Modifier.height(3.dp))
                                Text(p.timeText + " · " + p.mode, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                                Spacer(Modifier.height(2.dp))
                                Text("凭证号 " + p.voucherNo, style = MaterialTheme.typography.bodySmall, color = TextTertiary)
                            }
                            AmountText(p.amount, GovBlue, 16)
                        }
                        if (i != payments.lastIndex) DividerLine()
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            SampleDataHint()
            Spacer(Modifier.height(24.dp))
            }
        }
    }
}
