package com.community.gov.feature.collection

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.community.gov.app.AppContainer
import com.community.gov.core.util.TimeText
import com.community.gov.ui.components.AmountText
import com.community.gov.ui.components.DividerLine
import com.community.gov.ui.components.GovTopBar
import com.community.gov.ui.components.InfoRow
import com.community.gov.ui.components.LoadableBlock
import com.community.gov.ui.components.QrPlaceholder
import com.community.gov.ui.components.SectionCard
import com.community.gov.ui.components.SoftHint
import com.community.gov.ui.components.StatusChip
import com.community.gov.core.media.ImageStore
import com.community.gov.core.media.QrEncoder
import com.community.gov.core.model.CollectionQrCard
import com.community.gov.core.model.TodoTone
import com.community.gov.core.network.ApiResult
import com.community.gov.ui.theme.GovAmber
import com.community.gov.ui.theme.GovBlue
import com.community.gov.ui.theme.GovHeaderGradient
import com.community.gov.ui.theme.GovGreen
import com.community.gov.ui.theme.PageBackground
import com.community.gov.ui.theme.TextSecondary
import com.community.gov.ui.theme.TextTertiary
import kotlin.math.roundToLong

@Composable
fun CollectionItemsScreen(
    onOpenQr: (String) -> Unit,
    onOpenConfirm: (String) -> Unit,
    onOpenRecords: () -> Unit,
    onBack: () -> Unit,
) {
    val repo = AppContainer.collection
    val itemsLoad = repo.itemsState
    val summaryLoad = repo.summaryState
    val summary = summaryLoad.data
    LaunchedEffect(summaryLoad) {
        if (summaryLoad.isRemote && summaryLoad.version == 0) summaryLoad.refresh()
    }

    Scaffold(
        containerColor = PageBackground,
        topBar = {
            GovTopBar(title = "统一收款", subtitle = "一事项一码 · 流水留痕", onBack = onBack, actions = {
                Box(
                    modifier = Modifier
                        .padding(end = 8.dp)
                        .clickable(onClick = onOpenRecords)
                        .padding(6.dp),
                ) {
                    Icon(Icons.Outlined.History, contentDescription = "收款记录", tint = GovBlue)
                }
            })
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.linearGradient(GovHeaderGradient), RoundedCornerShape(RadiusCard))
                    .padding(18.dp),
            ) {
                Column {
                    Text("今日收款", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f))
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            if (summaryLoad.isInitialLoading || summaryLoad.error != null) {
                                "¥ --"
                            } else {
                                "¥" + TimeText.centsToText((summary.todayAmount * 100).roundToLong())
                            },
                            style = MaterialTheme.typography.headlineSmall,
                            color = Color.White,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            "  ·  " + summary.todayCount + " 笔",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.85f),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        if (summaryLoad.error != null) {
                            "本月累计 ¥ --"
                        } else {
                            "本月累计 ¥" + TimeText.centsToText((summary.monthAmount * 100).roundToLong()) +
                                " · " + summary.monthCount + " 笔"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.9f),
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            SectionCard(title = "我的收款事项") {
                LoadableBlock(
                    load = itemsLoad,
                    loadingText = "加载收款事项…",
                    emptyText = if (itemsLoad.isRemote) {
                        "本账号数据范围内没有已启用的收款事项（由 PC 端配置 area_id + items 数据范围）"
                    } else {
                        "本地样例：暂无收款事项"
                    },
                    isEmpty = { it.isEmpty() },
                ) { items ->
                    items.forEachIndexed { index, item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onOpenQr(item.id) }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.title, style = MaterialTheme.typography.titleSmall)
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    item.category + " · 编码 " + item.itemCode,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                AmountText(item.amountText.toDoubleOrNull() ?: 0.0, GovBlue, 16)
                                Spacer(Modifier.height(2.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        "确认收款",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = GovBlue,
                                        modifier = Modifier
                                            .clickable { onOpenConfirm(item.id) }
                                            .padding(horizontal = 4.dp, vertical = 2.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Icon(
                                        Icons.Outlined.QrCode2,
                                        contentDescription = null,
                                        tint = TextTertiary,
                                        modifier = Modifier.height(16.dp),
                                    )
                                }
                            }
                        }
                        if (index != items.lastIndex) DividerLine()
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            SoftHint(
                if (itemsLoad.isRemote) {
                    "事项、账户与人员由 PC 端配置下发；点事项看收款码，点「确认收款」登记流水。"
                } else {
                    "本地样例模式：事项为演示数据，未连接后端。「确认收款」只演示提交流程。"
                }
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
fun CollectionQrScreen(itemId: String, onOpenConfirm: (String) -> Unit, onBack: () -> Unit) {
    val repo = AppContainer.collection
    val itemsLoad = repo.itemsState
    val context = LocalContext.current

    Scaffold(
        containerColor = PageBackground,
        topBar = { GovTopBar(title = "收款码", subtitle = null, onBack = onBack) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
        ) {
            LoadableBlock(load = itemsLoad, loadingText = "加载收款码…") { items ->
                val item = items.firstOrNull { it.id == itemId }
                if (item == null) {
                    SoftHint("事项不存在或已被 PC 端停用。")
                    return@LoadableBlock
                }
                var savedMsg by remember(item.id) { mutableStateOf<String?>(null) }
                var card by remember(itemId) { mutableStateOf<CollectionQrCard?>(null) }
                val remote = itemsLoad.isRemote
                // 收款码页是给缴费人看的：要素拉取失败或本地样例模式一律静默保持原展示，不弹错误块。
                LaunchedEffect(itemId, remote) {
                    if (!remote) return@LaunchedEffect
                    when (val result = repo.qrCard(itemId)) {
                        is ApiResult.Ok -> card = result.data
                        else -> Unit
                    }
                }
                QrPlaceholder(code = item.itemCode, title = item.title + " · ¥" + item.amountText)

                card?.let { qr ->
                    Spacer(Modifier.height(10.dp))
                    QrStatusLine(qr.qrStatus)
                    Spacer(Modifier.height(10.dp))
                    SectionCard(title = "收款码要素") {
                        InfoRow("账户名称", qr.accountName)
                        InfoRow("户名", qr.accountHolder)
                        InfoRow("账号", if (qr.accountNoTail.isBlank()) "—" else "尾号 " + qr.accountNoTail)
                        InfoRow("收款人", qr.collectorName.ifBlank { "—" })
                        InfoRow("今日该事项收款", "今日 " + qr.todayCount + " 笔 · " + qr.todayAmountText)
                    }
                    if (qrStatusPending(qr.qrStatus)) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "后端尚未放行该码：事项或收款账户未启用，此时让缴费人扫码可能无法入账。",
                            style = MaterialTheme.typography.bodySmall,
                            color = GovAmber,
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = { onOpenConfirm(item.id) },
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = GovBlue),
                ) {
                    Icon(Icons.Outlined.Payments, contentDescription = null, modifier = Modifier.height(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("确认收款")
                }

                Spacer(Modifier.height(12.dp))
                SectionCard(title = "事项信息") {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("收款方", style = MaterialTheme.typography.bodySmall, color = TextTertiary)
                            Text(item.payeeName, style = MaterialTheme.typography.bodyMedium)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text("费用类别", style = MaterialTheme.typography.bodySmall, color = TextTertiary)
                            Text(item.category, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    if (item.note.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Text(item.note, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "收款码由本机按事项编码生成，不依赖服务端；核销以确认收款后写入的流水为准。",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextTertiary,
                    )
                }

                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = {
                        val bmp = QrEncoder.encode(item.itemCode, 640)
                        val fileName = item.itemCode + ".png"
                        savedMsg = if (bmp != null && ImageStore.saveBitmapToGallery(context, bmp, fileName)) {
                            "已保存到相册：Pictures/社区智治/" + fileName
                        } else {
                            "保存失败：请检查存储权限，或改用「转发给缴费人」"
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = GovBlue),
                ) {
                    Icon(Icons.Outlined.Download, contentDescription = null)
                    Spacer(Modifier.height(2.dp))
                    Text("  保存收款码图片")
                }
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = {
                        val bmp = QrEncoder.encode(item.itemCode, 640)
                        val ok = bmp != null && ImageStore.shareBitmap(
                            context, bmp, item.itemCode + ".png", "转发收款码 · " + item.title
                        )
                        if (!ok) savedMsg = "没有可用的转发目标，请先安装微信等应用"
                    },
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                ) {
                    Icon(Icons.Outlined.Share, contentDescription = null)
                    Text("  转发给缴费人")
                }
                savedMsg?.let {
                    Spacer(Modifier.height(10.dp))
                    SoftHint(it)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
fun CollectionRecordsScreen(onBack: () -> Unit) {
    val repo = AppContainer.collection
    val recordsLoad = repo.receiptsState
    val summaryLoad = repo.summaryState
    val summary = summaryLoad.data

    Scaffold(
        containerColor = PageBackground,
        topBar = { GovTopBar(title = "收款记录", subtitle = "日汇总 / 月汇总 · 流水留痕", onBack = onBack) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
        ) {
            SectionCard {
                LoadableBlock(load = summaryLoad, loadingText = "统计今日与本月…") {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("今日", style = MaterialTheme.typography.bodySmall, color = TextTertiary)
                            AmountText(it.todayAmount, GovBlue, 18)
                            Text(it.todayCount.toString() + " 笔", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        }
                        Box(modifier = Modifier.width(1.dp).height(56.dp).background(MaterialTheme.colorScheme.outline))
                        Column(modifier = Modifier.weight(1f).padding(start = 14.dp)) {
                            Text("本月", style = MaterialTheme.typography.bodySmall, color = TextTertiary)
                            AmountText(it.monthAmount, GovGreen, 18)
                            Text(it.monthCount.toString() + " 笔", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            SectionCard(title = "流水明细") {
                LoadableBlock(
                    load = recordsLoad,
                    loadingText = "加载收款流水…",
                    emptyText = if (recordsLoad.isRemote) "本账号还没有收款流水" else "本地样例：暂无收款流水",
                    isEmpty = { it.isEmpty() },
                ) { records ->
                    records.forEachIndexed { index, record ->
                        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(record.payerName + " · " + record.itemTitle, style = MaterialTheme.typography.bodyMedium)
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    record.timeText + " · " + record.method,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    "流水号 " + record.id,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextTertiary,
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                AmountText(record.amount, GovBlue, 15)
                                Spacer(Modifier.height(3.dp))
                                StatusChip(record.status, TodoTone.INFO)
                            }
                        }
                        if (index != records.lastIndex) DividerLine()
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            SoftHint(
                if (recordsLoad.isRemote) {
                    "流水与汇总来自后端（GET /payments、GET /payments/summary），只统计本人经手的收款；全社区对账在 PC 端完成。"
                } else {
                    "本地样例模式：流水与汇总为演示数据，未连接后端。"
                }
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

/**
 * §7.6 qr_status 兜底映射：GENERATED 码已可用 / PENDING 后端尚未放行。
 * 未识别的码原样显示，不谎称码可用。
 */
private fun qrStatusLabel(code: String): String = when (code.trim().uppercase()) {
    "GENERATED" -> "码已可用"
    "PENDING" -> "后端尚未放行该码"
    else -> code.trim().ifBlank { "—" }
}

private fun qrStatusPending(code: String): Boolean = code.trim().uppercase() == "PENDING"

@Composable
private fun QrStatusLine(qrStatus: String) {
    if (qrStatusPending(qrStatus)) {
        Text(qrStatusLabel(qrStatus), style = MaterialTheme.typography.bodySmall, color = GovAmber)
    } else {
        StatusChip(qrStatusLabel(qrStatus), TodoTone.INFO)
    }
}
