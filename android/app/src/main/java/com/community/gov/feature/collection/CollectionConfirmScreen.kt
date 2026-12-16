package com.community.gov.feature.collection

import com.community.gov.core.network.errorMessage

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Receipt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.community.gov.app.AppContainer
import com.community.gov.core.media.QrEncoder
import com.community.gov.core.model.CollectionItem
import com.community.gov.core.model.TodoTone
import com.community.gov.core.network.ApiResult
import com.community.gov.core.util.TimeText
import com.community.gov.ui.components.EmptyState
import com.community.gov.ui.components.GovTopBar
import com.community.gov.ui.components.InfoRow
import com.community.gov.ui.components.LoadableBlock
import com.community.gov.ui.components.SectionCard
import com.community.gov.ui.components.SoftHint
import com.community.gov.ui.components.StatusChip
import com.community.gov.ui.theme.DividerSoft
import com.community.gov.ui.theme.GovBlue
import com.community.gov.ui.theme.PageBackground
import com.community.gov.ui.theme.RadiusBlock
import com.community.gov.ui.theme.TextSecondary
import com.community.gov.ui.theme.TextTertiary
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.math.RoundingMode

/** §7.3 单笔金额上限 1000 万元（1_000_000_000 分）。 */
private const val MAX_AMOUNT_FEN = 1_000_000_000L

/**
 * A1/A2 的确认收款页：POST /api/v1/payments/confirm。
 * 金额以元录入，提交前换算成整数分；幂等键由 ApiClient 每次点击自动生成（§13）。
 */
@Composable
fun CollectionConfirmScreen(itemId: String, onDone: () -> Unit, onBack: () -> Unit) {
    val repo = AppContainer.collection
    val itemsLoad = repo.itemsState
    val scope = rememberCoroutineScope()

    var amountInput by remember(itemId) { mutableStateOf<String?>(null) }
    var payerName by remember(itemId) { mutableStateOf("") }
    var payerRef by remember(itemId) { mutableStateOf("") }
    var remark by remember(itemId) { mutableStateOf("") }
    var submitting by remember(itemId) { mutableStateOf(false) }
    var error by remember(itemId) { mutableStateOf<String?>(null) }
    var doneNo by remember(itemId) { mutableStateOf<String?>(null) }
    var doneCents by remember(itemId) { mutableStateOf(0L) }

    Scaffold(
        containerColor = PageBackground,
        topBar = { GovTopBar(title = "确认收款", subtitle = "登记后可查流水", onBack = onBack) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
        ) {
            LoadableBlock(load = itemsLoad, loadingText = "加载收款事项…") { items ->
                val item = items.firstOrNull { it.id == itemId }
                val paidNo = doneNo
                val err = error

                if (paidNo != null) {
                    SectionCard(title = "收款成功", trailing = { StatusChip("已收款", TodoTone.INFO) }) {
                        InfoRow("流水号", paidNo)
                        InfoRow("收款事项", item?.title ?: "—")
                        InfoRow("缴费人", payerName.trim().ifBlank { "—" })
                        InfoRow("收款金额", "¥" + TimeText.centsToText(doneCents))
                        if (payerRef.isNotBlank()) InfoRow("户号", payerRef.trim())
                    }
                    Spacer(Modifier.height(12.dp))
                    SoftHint(
                        if (itemsLoad.isRemote) {
                            "已写入后端收款流水，并计入今日与本月汇总。全社区对账在 PC 端完成。"
                        } else {
                            "本地样例模式：仅演示提交流程，未写入任何后端流水。"
                        }
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = onDone,
                        modifier = Modifier.fillMaxWidth().height(46.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = GovBlue),
                    ) {
                        Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("返回事项列表")
                    }
                    Spacer(Modifier.height(24.dp))
                    return@LoadableBlock
                }

                if (item == null) {
                    EmptyState(
                        icon = Icons.Outlined.Receipt,
                        title = "事项不可用",
                        description = "该收款事项不存在或已被停用，请返回列表重新选择",
                    )
                    Spacer(Modifier.height(24.dp))
                    return@LoadableBlock
                }

                val amountText = amountInput ?: item.amountText

                ConfirmQrCard(item = item, amountText = amountText, payerRef = payerRef, remote = itemsLoad.isRemote)
                Spacer(Modifier.height(12.dp))

                SectionCard(title = "收款事项") {
                    InfoRow("事项名称", item.title)
                    InfoRow("费用类别", item.category)
                    InfoRow("事项编码", item.itemCode)
                    InfoRow("收款方", item.payeeName)
                }

                Spacer(Modifier.height(12.dp))
                SectionCard(title = "缴费信息") {
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountInput = it; error = null },
                        label = { Text("收款金额（元）") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "默认金额 ¥" + item.amountText + " · 可按实收金额修改，单笔上限 1000 万元",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = payerName,
                        onValueChange = { payerName = it; error = null },
                        label = { Text("缴费人姓名（必填）") },
                        placeholder = { Text("填写实际缴费人") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = payerRef,
                        onValueChange = { payerRef = it; error = null },
                        label = { Text("户号 / 门牌号") },
                        placeholder = { Text("可不填，便于对账时核对") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = remark,
                        onValueChange = { remark = it; error = null },
                        label = { Text("备注") },
                        placeholder = { Text("可不填") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                if (err != null) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = {
                        val cents = parseAmountCents(amountText)
                        when {
                            payerName.isBlank() -> error = "请填写缴费人姓名"
                            cents == null -> error = "请填写正确的收款金额（元），最多两位小数"
                            cents > MAX_AMOUNT_FEN -> error = "单笔收款金额不能超过 1000 万元"
                            else -> {
                                error = null
                                submitting = true
                                scope.launch {
                                    val result = repo.createReceipt(
                                        itemId = item.id,
                                        amountCents = cents,
                                        payerName = payerName.trim(),
                                        payerRef = payerRef.trim(),
                                        payerPhone = "",
                                        paidAt = null,
                                        remark = remark.trim(),
                                    )
                                    when (result) {
                                        is ApiResult.Ok -> {
                                            doneCents = cents
                                            doneNo = result.data
                                        }
                                        is ApiResult.Err -> error = result.errorMessage
                                        is ApiResult.Net -> error = result.errorMessage
                                    }
                                    submitting = false
                                }
                            }
                        }
                    },
                    enabled = !submitting,
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = GovBlue),
                ) {
                    Icon(Icons.Outlined.Payments, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (submitting) "提交中…" else "确认收款")
                }
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onBack,
                    enabled = !submitting,
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                ) {
                    Text("返回")
                }

                Spacer(Modifier.height(12.dp))
                SoftHint(
                    if (itemsLoad.isRemote) {
                        "提交后由后端写入收款流水与台账（渠道固定为扫码收款），并返回流水号；每次提交使用新的幂等键，重复点击不会重复入账。"
                    } else {
                        "本地样例模式：确认收款仅演示流程，不会写入后端流水。"
                    }
                )
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

/**
 * 收款页顶部的收款码卡片：码内容与「收款码」页一致（本机按事项编码生成），
 * 便于工作人员登记线下实收时，让缴费人当场扫码自助缴费。
 */
@Composable
private fun ConfirmQrCard(item: CollectionItem, amountText: String, payerRef: String, remote: Boolean) {
    SectionCard(title = "收款码") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(132.dp)
                    .background(Color.White, RoundedCornerShape(RadiusBlock))
                    .border(1.dp, DividerSoft, RoundedCornerShape(RadiusBlock)),
                contentAlignment = Alignment.Center,
            ) {
                val qr = remember(item.itemCode) { QrEncoder.encode(item.itemCode, 640) }
                if (qr != null) {
                    Image(
                        bitmap = qr.asImageBitmap(),
                        contentDescription = "收款码",
                        modifier = Modifier.size(122.dp),
                    )
                } else {
                    Text("二维码生成失败", style = MaterialTheme.typography.bodySmall, color = TextTertiary)
                }
            }
            Spacer(Modifier.width(14.dp))
            Column {
                Text(item.title, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text("¥" + amountText, style = MaterialTheme.typography.titleLarge, color = GovBlue)
                Spacer(Modifier.height(4.dp))
                Text("收款方 " + item.payeeName, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                Text("事项编码 " + item.itemCode, style = MaterialTheme.typography.bodySmall, color = TextTertiary)
                if (payerRef.isNotBlank()) {
                    Text("户号 " + payerRef.trim(), style = MaterialTheme.typography.bodySmall, color = TextTertiary)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            if (remote) {
                "缴费人可先扫此码自助缴费；本页登记线下实收，两者以写入后端的流水为准。"
            } else {
                "本地样例模式：此码只演示展示效果，不产生线上缴费。"
            },
            style = MaterialTheme.typography.bodySmall,
            color = TextTertiary,
        )
    }
}

/** 元 -> 整数分（四舍五入到分）；空串、负数、非数字返回 null。 */
private fun parseAmountCents(raw: String): Long? {
    val value = raw.trim().toBigDecimalOrNull() ?: return null
    if (value <= BigDecimal.ZERO) return null
    return runCatching {
        value.movePointRight(2).setScale(0, RoundingMode.HALF_UP).toLong()
    }.getOrNull()
}
