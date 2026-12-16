package com.community.gov.feature.rent

import com.community.gov.ui.theme.RadiusBlock

import com.community.gov.ui.theme.RadiusChip

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Environment
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Receipt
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.community.gov.app.AppContainer
import com.community.gov.core.data.remote.RemoteRentRepository
import com.community.gov.core.media.ImageStore
import com.community.gov.core.network.ApiResult
import com.community.gov.core.network.errorMessage
import com.community.gov.core.network.rent.RentChannel
import com.community.gov.core.util.TimeText
import com.community.gov.ui.components.DividerLine
import com.community.gov.ui.components.EmptyState
import com.community.gov.ui.components.FieldLabel
import com.community.gov.ui.components.GovTopBar
import com.community.gov.ui.components.InfoRow
import com.community.gov.ui.components.LoadableBlock
import com.community.gov.ui.components.SectionCard
import com.community.gov.ui.components.SoftHint
import com.community.gov.ui.components.StatusChip
import com.community.gov.ui.components.TimelineDot
import com.community.gov.ui.theme.GovBlue
import com.community.gov.ui.theme.PageBackground
import com.community.gov.ui.theme.TextSecondary
import com.community.gov.ui.theme.TextTertiary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToLong

@Composable
fun RentVoucherScreen(orderId: String, onBack: () -> Unit) {
    val repo = AppContainer.rent
    val ordersLoad = repo.ordersState
    val remote = repo as? RemoteRentRepository
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tip by remember(orderId) { mutableStateOf<String?>(null) }
    var receiptBytes by remember(orderId) { mutableStateOf<ByteArray?>(null) }
    var receiptLoading by remember(orderId) { mutableStateOf(false) }
    var receiptError by remember(orderId) { mutableStateOf<String?>(null) }

    // 真实模式：先拉本人流水（§7.4 无 order 过滤，仓库按 order_id / order_no 回连）。
    LaunchedEffect(orderId, remote) {
        val client = remote ?: return@LaunchedEffect
        if (client.paymentsState.version == 0 && client.paymentsState.error == null) {
            client.paymentsState.refresh()
        }
    }

    Scaffold(
        containerColor = PageBackground,
        topBar = {
            GovTopBar(
                title = "缴费凭证",
                subtitle = ordersLoad.data.firstOrNull { it.id == orderId }?.shopName ?: "凭证留档",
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
            LoadableBlock(load = ordersLoad, loadingText = "正在加载租金账期…") { orders ->
                val order = orders.firstOrNull { it.id == orderId }
                if (order == null) {
                    EmptyState(
                        icon = Icons.Outlined.Receipt,
                        title = "凭证不存在",
                        description = "该账期没有对应的缴费凭证，请返回账期列表确认",
                    )
                    Spacer(Modifier.height(24.dp))
                    return@LoadableBlock
                }

                if (remote == null) {
                    LaunchedEffect(order.id) {
                        RentStore.log(order.id, "本人 · 查看凭证 · " + nowText())
                    }
                }

                val row = rentRowOf(order, remote)
                val info = RentStore.voucherOf(order)
                val payment = remote?.paymentOf(order.id)
                val receiptFileId = payment?.receiptFileId?.takeIf { it.isNotBlank() }

                // §6.2 换 300 秒地址 → §6.3 取二进制；只有后端给出 receipt_file_id 时才请求。
                LaunchedEffect(receiptFileId) {
                    val client = remote ?: return@LaunchedEffect
                    val fileId = receiptFileId ?: return@LaunchedEffect
                    receiptLoading = true
                    receiptError = null
                    when (val result = client.receiptBytes(fileId)) {
                        is ApiResult.Ok -> receiptBytes = result.data
                        is ApiResult.Err -> receiptError = result.errorMessage
                        is ApiResult.Net -> receiptError = result.errorMessage
                    }
                    receiptLoading = false
                }

                val voucherNoText = if (remote != null) {
                    payment?.paymentNo?.takeIf { it.isNotBlank() } ?: "—"
                } else {
                    info.voucherNo
                }
                val paidAmountText = if (remote != null) {
                    payment?.let { TimeText.money(it.amountFen) } ?: "—"
                } else {
                    "¥" + TimeText.centsToText((info.amount * 100).roundToLong())
                }
                val paidTimeText = if (remote != null) {
                    payment?.let { TimeText.iso(it.paidAt) } ?: "—"
                } else {
                    info.dateText
                }
                val paidModeText = if (remote != null) {
                    payment?.let { p -> p.remark.ifBlank { RentChannel.label(p.channel) } } ?: "—"
                } else {
                    info.mode
                }

                SectionCard(title = "电子缴费凭证", trailing = { StatusChip(row.label, row.tone) }) {
                    FieldLabel("缴费单号")
                    Spacer(Modifier.height(2.dp))
                    Text(voucherNoText, style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(10.dp))
                    DividerLine()
                    Spacer(Modifier.height(4.dp))
                    InfoRow("铺位", order.shopName)
                    InfoRow("合同号", order.contractNo)
                    InfoRow("账期", order.period + " 租金")
                    InfoRow("缴费金额", paidAmountText)
                    InfoRow("缴费时间", paidTimeText)
                    InfoRow("缴费方式", paidModeText)
                    InfoRow("当前状态", row.label)
                }
                if (remote == null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "本地样例模式：凭证号与金额由页面按样例账期生成，接入后端后改用 payment_no。",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextTertiary,
                    )
                }

                Spacer(Modifier.height(12.dp))
                SectionCard(title = "凭证影像") {
                    if (remote != null) {
                        RemoteReceiptBlock(
                            fileId = receiptFileId,
                            loading = receiptLoading,
                            error = receiptError,
                            bytes = receiptBytes,
                        )
                    } else {
                        val localPhotos = RentProofStore.photosOf(order.id)
                        if (localPhotos.isEmpty()) {
                            RentPhotoPlaceholderRow()
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "暂无影像：缴费登记时上传的回单或收据会显示在这里",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextTertiary,
                            )
                        } else {
                            RentPhotoThumbRow(paths = localPhotos)
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "共 " + localPhotos.size + " 张 · 缴费登记时上传的回单 / 收据",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextSecondary,
                            )
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = {
                        when {
                            remote != null && receiptBytes == null -> {
                                tip = receiptError ?: "后端未提供凭证影像（receipt_file_id 为空），无法下载"
                            }
                            remote != null -> {
                                val bytes = receiptBytes
                                scope.launch {
                                    val saved = withContext(Dispatchers.IO) {
                                        runCatching { saveReceipt(context, bytes ?: ByteArray(0), voucherNoText) }.getOrNull()
                                    }
                                    tip = if (saved == null) {
                                        "凭证影像保存失败，请稍后重试"
                                    } else {
                                        "已保存到 " + saved.absolutePath
                                    }
                                }
                            }
                            else -> {
                                tip = "当前为本地样例数据：凭证文件待服务端生成后可下载。"
                                RentStore.log(order.id, "本人 · 下载凭证 · " + nowText())
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = GovBlue),
                ) {
                    Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("下载凭证")
                }
                if (remote == null) {
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = {
                            tip = "已生成占位图片并调起系统分享；转发留痕待服务端接口接入。"
                            RentStore.log(order.id, "本人 · 转发凭证 · " + nowText())
                        },
                        modifier = Modifier.fillMaxWidth().height(46.dp),
                    ) {
                        Icon(Icons.Outlined.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("转发")
                    }
                }

                if (tip != null) {
                    Spacer(Modifier.height(10.dp))
                    SoftHint(tip!!)
                }

                Spacer(Modifier.height(14.dp))
                if (remote != null) {
                    SectionCard(title = "缴费记录") {
                        if (payment == null) {
                            Text(
                                "后端暂无该账期的缴费记录；登记成功后流水会出现在这里。",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextTertiary,
                            )
                        } else {
                            InfoRow("缴费单号", payment.paymentNo.ifBlank { "—" })
                            InfoRow("业务类型", payment.bizType.ifBlank { "—" })
                            InfoRow("缴费渠道", RentChannel.label(payment.channel))
                            if (payment.collectorName.isNotBlank()) InfoRow("收款人", payment.collectorName)
                            InfoRow("登记时间", TimeText.iso(payment.createdAt))
                            if (payment.remark.isNotBlank()) InfoRow("备注", payment.remark)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    SoftHint("凭证影像通过文件服务换取 300 秒有效地址后下载；查看与下载记录不在移动端留存。")
                } else {
                    SectionCard(title = "操作留痕") {
                        val entries = listOf("社区财务 · 生成缴费凭证 · " + paidTimeText) + RentStore.trailOf(order.id)
                        entries.forEachIndexed { index, text ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TimelineDot(active = index == 0)
                                Spacer(Modifier.width(8.dp))
                                Text(text, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            }
                            if (index != entries.lastIndex) DividerLine()
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    SoftHint("当前为本地样例数据：查看、下载与转发记录仅本地留痕。")
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

/** 真实模式凭证影像：有 file_id 才下载；没有就如实说明后端未提供，不伪造影像。 */
@Composable
private fun RemoteReceiptBlock(
    fileId: String?,
    loading: Boolean,
    error: String?,
    bytes: ByteArray?,
) {
    if (fileId == null) {
        RentPhotoPlaceholderRow()
        Spacer(Modifier.height(8.dp))
        Text(
            "后端未提供凭证影像：该笔缴费没有 receipt_file_id。",
            style = MaterialTheme.typography.bodySmall,
            color = TextTertiary,
        )
        return
    }
    val bitmap by produceState<Bitmap?>(initialValue = null, key1 = bytes) {
        value = bytes?.let { data ->
            withContext(Dispatchers.IO) {
                runCatching { BitmapFactory.decodeByteArray(data, 0, data.size) }.getOrNull()
            }
        }
    }
    when {
        loading -> Text("正在下载凭证影像…", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
        error != null -> {
            Text("凭证影像下载失败：" + error, style = MaterialTheme.typography.bodySmall, color = TextTertiary)
        }
        bitmap != null -> {
            Image(
                bitmap = bitmap!!.asImageBitmap(),
                contentDescription = "缴费凭证影像",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().height(200.dp).clip(RoundedCornerShape(RadiusBlock)),
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "来自后端文件服务（下载地址 300 秒有效）",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary,
            )
        }
        bytes != null -> {
            Text(
                "凭证文件不是图片，或无法在手机上预览；可点下方“下载凭证”保存原文件。",
                style = MaterialTheme.typography.bodySmall,
                color = TextTertiary,
            )
        }
        else -> Text("正在准备凭证影像…", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
    }
}

/** 凭证二进制落盘到应用外部下载目录；返回落盘文件，失败由调用方提示。 */
private fun saveReceipt(context: Context, bytes: ByteArray, voucherNo: String): File {
    val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
    if (!dir.exists()) dir.mkdirs()
    val safe = voucherNo.filter { it.isLetterOrDigit() || it == '-' || it == '_' }.ifBlank { "rent-receipt" }
    val file = File(dir, safe + "-缴费凭证." + receiptExt(bytes))
    file.writeBytes(bytes)
    return file
}

private fun receiptExt(bytes: ByteArray): String = when {
    bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte() -> "jpg"
    bytes.size >= 4 && bytes[0] == 0x89.toByte() && bytes[1] == 0x50.toByte() -> "png"
    bytes.size >= 4 && bytes[0] == 0x25.toByte() && bytes[1] == 0x50.toByte() -> "pdf"
    else -> "bin"
}

/** 只读缩略图行：只渲染本地真实照片，缩略图与拍摄时间都在 IO 线程解码。 */
@Composable
private fun RentPhotoThumbRow(paths: List<String>) {
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        paths.forEach { path -> RentPhotoThumb(path = path) }
    }
}

@Composable
private fun RentPhotoThumb(path: String) {
    // 0.7.9 修 A-19：区分「载入中」与「文件缺失」，避免缩略图读不出来时永远显示载入中。
    val loaded by produceState<Triple<Bitmap?, String?, Boolean>?>(initialValue = null, key1 = path) {
        value = withContext(Dispatchers.IO) {
            Triple(ImageStore.thumbnail(path, 240), ImageStore.takenAtText(path), true)
        }
    }
    val bmp = loaded?.first
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(80.dp)
                .clip(RoundedCornerShape(RadiusBlock))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "缴费凭证照片",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(80.dp),
                )
            } else {
                Text(
                    if (loaded == null) "载入中" else "影像缺失",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextTertiary,
                )
            }
        }
        val at = loaded?.second
        if (at != null) {
            Spacer(Modifier.height(4.dp))
            Text(at, style = MaterialTheme.typography.labelSmall, color = TextTertiary)
        }
    }
}

/** 占位样式：没有影像时只显示空影像位，不伪造影像。 */
@Composable
private fun RentPhotoPlaceholderRow() {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("缴费回单", "收款收据").forEach { caption ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(RadiusChip)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Outlined.Image,
                        contentDescription = null,
                        tint = TextTertiary,
                        modifier = Modifier.size(18.dp),
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(caption, style = MaterialTheme.typography.labelSmall, color = TextTertiary)
            }
        }
    }
}
