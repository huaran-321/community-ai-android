package com.community.gov.feature.rent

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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.community.gov.app.AppContainer
import com.community.gov.core.data.DraftStore
import com.community.gov.core.data.remote.RemoteRentRepository
import com.community.gov.core.network.ApiResult
import com.community.gov.core.network.errorMessage
import com.community.gov.core.network.rent.RentChannel
import com.community.gov.core.util.TimeText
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
import com.community.gov.ui.theme.GovBlue
import com.community.gov.ui.theme.PageBackground
import com.community.gov.ui.theme.TextSecondary
import com.community.gov.ui.theme.TextTertiary
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import kotlin.math.roundToLong

private val RentPayModes = listOf("银行转账", "现金", "微信线下")

/** 页面中文标签 -> 缴费方式码；真实模式下只用于 remark 文案（后端没有 pay_mode 字段）。 */
private fun rentPayModeCode(label: String): String = when (label) {
    "现金" -> "CASH"
    "银行转账" -> "BANK_TRANSFER"
    "微信线下" -> "WECHAT_OFFLINE"
    else -> "CASH"
}

/** 缴费日期文本框 -> ISO8601：空/"今天" 取当前时间，yyyy-MM-dd 取当天零点，其余返回 null 由页面提示。 */
private fun rentPaidAtIso(text: String): String? {
    val raw = text.trim()
    if (raw.isEmpty() || raw == "今天") return OffsetDateTime.now().toString()
    val date = runCatching { LocalDate.parse(raw) }.getOrNull() ?: return null
    return date.atStartOfDay(ZoneId.systemDefault()).toOffsetDateTime().toString()
}

@Serializable
private data class RentPayDraft(
    val mode: String = RentPayModes[0],
    val amountText: String = "",
    val voucherNo: String = "",
    val payDate: String = "今天",
    val photos: List<String> = emptyList(),
)

private val payDraftJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

@Composable
fun RentPayScreen(
    orderId: String,
    onDone: () -> Unit,
    onOpenVoucher: (String) -> Unit,
    onBack: () -> Unit,
) {
    val repo = AppContainer.rent
    val ordersLoad = repo.ordersState
    val cachedOrder = ordersLoad.data.firstOrNull { it.id == orderId }
    val context = LocalContext.current
    val draftKey = "rent.pay." + orderId
    val defaultAmount = cachedOrder?.let { TimeText.centsToText((it.amount * 100).roundToLong()) } ?: ""
    var mode by remember(orderId) { mutableStateOf(RentPayModes[0]) }
    var amountText by remember(orderId) { mutableStateOf(defaultAmount) }
    var voucherNo by remember(orderId) { mutableStateOf("") }
    var payDate by remember(orderId) { mutableStateOf("今天") }
    var photos by remember(orderId) { mutableStateOf<List<String>>(emptyList()) }
    var proof by remember(orderId) { mutableStateOf(false) }
    var error by remember(orderId) { mutableStateOf<String?>(null) }
    var done by remember(orderId) { mutableStateOf(RentStore.submitted.containsKey(orderId)) }
    var dirty by remember(orderId) { mutableStateOf(false) }
    var savedJson by remember(orderId) {
        mutableStateOf(if (done) null else DraftStore.load(context, draftKey))
    }
    var draftSavedAt by remember(orderId) {
        mutableStateOf(if (savedJson != null) DraftStore.savedAtText(context, draftKey) else null)
    }
    var showDraft by remember(orderId) { mutableStateOf(savedJson != null) }
    // 远端模式：只认后端返回的 payment_no 与 §9.2 真实计划状态；本地样例模式继续走 RentStore。
    val remote = repo as? RemoteRentRepository
    val scope = rememberCoroutineScope()
    var submitting by remember(orderId) { mutableStateOf(false) }
    var resultInfo by remember(orderId) { mutableStateOf<RentVoucherInfo?>(null) }
    var resultNo by remember(orderId) { mutableStateOf<String?>(null) }
    var resultCents by remember(orderId) { mutableStateOf<Long?>(null) }

    // 远端已登记的账期重进本页：先拉一次流水，结果卡用服务端真实数据而不是本地编造值。
    LaunchedEffect(orderId, remote) {
        if (remote != null && remote.paymentsState.version == 0 && remote.paymentsState.error == null) {
            remote.paymentsState.refresh()
        }
    }

    // 远端账期先到：默认金额拿到后回填一次，用户已改动则不动。
    LaunchedEffect(defaultAmount) {
        if (defaultAmount.isNotBlank() && amountText.isBlank()) amountText = defaultAmount
    }

    // 有改动才落草稿；字段回到初始状态时删掉草稿，避免留下空壳草稿。
    LaunchedEffect(mode, amountText, voucherNo, payDate, photos, done, dirty) {
        if (done || !dirty) return@LaunchedEffect
        val untouched = mode == RentPayModes[0] && amountText == defaultAmount &&
            voucherNo.isBlank() && payDate == "今天" && photos.isEmpty()
        if (untouched) {
            DraftStore.clear(context, draftKey)
            draftSavedAt = null
        } else {
            val json = payDraftJson.encodeToString(
                RentPayDraft.serializer(),
                RentPayDraft(
                    mode = mode,
                    amountText = amountText,
                    voucherNo = voucherNo,
                    payDate = payDate,
                    photos = photos,
                ),
            )
            DraftStore.save(context, draftKey, json)
            savedJson = json
            draftSavedAt = DraftStore.savedAtText(context, draftKey)
        }
    }

    val restoreDraft: () -> Unit = {
        val json = savedJson
        if (json != null) {
            val draft = runCatching {
                payDraftJson.decodeFromString(RentPayDraft.serializer(), json)
            }.getOrNull()
            if (draft != null) {
                mode = draft.mode.ifBlank { RentPayModes[0] }
                amountText = draft.amountText
                voucherNo = draft.voucherNo
                payDate = draft.payDate.ifBlank { "今天" }
                photos = draft.photos
                proof = draft.photos.isNotEmpty()
                dirty = true
            }
        }
        showDraft = false
    }

    val discardDraft: () -> Unit = {
        DraftStore.clear(context, draftKey)
        savedJson = null
        draftSavedAt = null
        showDraft = false
    }

    Scaffold(
        containerColor = PageBackground,
        topBar = { GovTopBar(title = "缴费登记", subtitle = cachedOrder?.shopName ?: "线下缴费", onBack = onBack) },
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
                val savedAt = draftSavedAt
                if (showDraft && !done && savedAt != null) {
                    DraftNoticeBar(
                        savedAt = savedAt,
                        onRestore = restoreDraft,
                        onDiscard = discardDraft,
                    )
                    Spacer(Modifier.height(12.dp))
                }

                if (order == null) {
                    EmptyState(
                        icon = Icons.Outlined.Receipt,
                        title = "账期不存在",
                        description = "无法为该账期登记缴费，请返回账期列表重新选择",
                    )
                    Spacer(Modifier.height(24.dp))
                    return@LoadableBlock
                }

                val isRemote = remote != null
                val row = rentRowOf(order, remote)
                val info = resultInfo ?: RentStore.voucherOf(order)
                val payment = remote?.paymentOf(order.id)
                val showResult = done || resultNo != null || (isRemote && !row.payable)

                val cardVoucherNo = if (isRemote) {
                    payment?.paymentNo?.takeIf { it.isNotBlank() } ?: resultNo ?: "—"
                } else {
                    info.voucherNo
                }
                val cardCents = if (isRemote) payment?.amountFen ?: resultCents else null
                val cardAmountText = if (isRemote) {
                    cardCents?.let { TimeText.money(it) } ?: "—"
                } else {
                    "¥" + TimeText.centsToText((info.amount * 100).roundToLong())
                }
                val cardModeText = if (isRemote) {
                    payment?.let { p -> p.remark.ifBlank { RentChannel.label(p.channel) } }
                        ?: if (resultNo != null) mode + " · 线下登记" else "—"
                } else {
                    info.mode
                }
                val cardDateText = if (isRemote) {
                    payment?.let { TimeText.iso(it.paidAt) }
                        ?: if (resultNo != null) payDate.ifBlank { "今天" } else "—"
                } else {
                    info.dateText
                }

                if (showResult) {
                    SectionCard(title = "登记结果", trailing = { StatusChip(row.label, row.tone) }) {
                        InfoRow("账期", order.period + " 租金")
                        InfoRow("合同号", order.contractNo)
                        if (isRemote) remote?.orderNoOf(order.id)?.let { InfoRow("待缴订单号", it) }
                        InfoRow("缴费单号", cardVoucherNo)
                        InfoRow("实缴金额", cardAmountText)
                        InfoRow("缴费方式", cardModeText)
                        InfoRow("缴费日期", cardDateText)
                        if (!isRemote) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "本地样例模式：缴费单号由页面生成，接入后端后使用后端返回的 payment_no。",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextTertiary,
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    SoftHint(
                        when {
                            row.cancelled -> "该账期已作废，无需缴费。"
                            row.paid || done || resultNo != null ->
                                "已提交社区财务确认，确认后状态更新为“已缴清”，可下载凭证留档。"
                            row.pendingConfirm -> "账期待社区确认；确认后生成待缴订单，届时可登记缴费。"
                            else -> "该账期当前状态为“" + row.label + "”。"
                        },
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = { onOpenVoucher(order.id) },
                        modifier = Modifier.fillMaxWidth().height(46.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = GovBlue),
                    ) {
                        Icon(Icons.Outlined.Receipt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("查看缴费凭证")
                    }
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(onClick = onDone, modifier = Modifier.fillMaxWidth().height(46.dp)) {
                        Text("返回账期详情")
                    }
                    Spacer(Modifier.height(24.dp))
                    return@LoadableBlock
                }

                SectionCard(title = "缴费信息") {
                    FieldLabel("缴费方式")
                    Spacer(Modifier.height(8.dp))
                    PayModeRow(modes = RentPayModes, selected = mode, onSelect = { mode = it; error = null; dirty = true })
                    Spacer(Modifier.height(14.dp))
                    DividerLine()
                    Spacer(Modifier.height(14.dp))
                    OutlinedTextField(
                        value = amountText,
                        onValueChange = { amountText = it; error = null; dirty = true },
                        label = { Text("实缴金额（元）") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "应缴 " + TimeText.money(row.cents) + " · " + order.period + " 租金" +
                            if (isRemote) "（后端按订单金额校验，须足额）" else "",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = voucherNo,
                        onValueChange = { voucherNo = it; error = null; dirty = true },
                        label = { Text("转账流水号 / 凭证号") },
                        placeholder = { Text("现金缴费可不填，由社区财务补录") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = payDate,
                        onValueChange = { payDate = it; dirty = true },
                        label = { Text("缴费日期") },
                        singleLine = true,
                        placeholder = { Text("默认今天") },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "默认今天，可按实际缴费日期修改（如 2026-11-05）",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextTertiary,
                    )
                }

                Spacer(Modifier.height(12.dp))
                SectionCard(title = "缴费凭证") {
                    PhotoPickerRow(
                        photos = photos,
                        onPhotosChange = { photos = it; proof = it.isNotEmpty(); dirty = true },
                        max = 3,
                        label = "缴费凭证照片",
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (proof) {
                            "已上传 " + photos.size + " 张 · 点照片右上角可删除，最多 3 张"
                        } else {
                            "点“拍照”或“相册”上传回单、收据照片"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (proof) TextSecondary else TextTertiary,
                    )
                    if (isRemote) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "照片先上传换 file_id，随登记一起提交作为凭证影像（receipt_file_id）",
                            style = MaterialTheme.typography.bodySmall,
                            color = TextTertiary,
                        )
                    }
                }

                if (error != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(error!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }

                Spacer(Modifier.height(16.dp))
                // 远端：POST api/v1/payments/confirm（传 order_id + 待缴金额）；本地样例仍走 RentStore。
                val submit: () -> Unit = {
                    val cents = ((amountText.trim().toDoubleOrNull() ?: 0.0) * 100).roundToLong()
                    val remoteRepo = remote
                    when {
                        submitting -> Unit
                        cents <= 0L -> error = "请填写正确的实缴金额"
                        mode == "银行转账" && voucherNo.isBlank() -> error = "银行转账请填写转账流水号"
                        remoteRepo == null -> {
                            error = null
                            RentStore.markSubmitted(
                                order,
                                RentVoucherInfo(
                                    voucherNo = voucherNo.ifBlank {
                                        "SK-" + System.currentTimeMillis().toString().takeLast(8)
                                    },
                                    amount = cents / 100.0,
                                    dateText = payDate.ifBlank { "今天" },
                                    mode = mode + " · 线下登记",
                                ),
                            )
                            RentProofStore.put(order.id, photos)
                            DraftStore.clear(context, draftKey)
                            savedJson = null
                            draftSavedAt = null
                            showDraft = false
                            dirty = false
                            done = true
                        }
                        else -> {
                            val expected = remoteRepo.amountFenOf(order.id)
                            val paidAtIso = rentPaidAtIso(payDate)
                            if (expected != null && cents != expected) {
                                error = "实缴金额须等于待缴金额 " + TimeText.money(expected)
                            } else if (paidAtIso == null) {
                                error = "缴费日期请按 2026-11-05 填写，留空表示今天"
                            } else {
                                error = null
                                submitting = true
                                scope.launch {
                                    val result = remoteRepo.submitPayment(
                                        orderId = order.id,
                                        amountCents = cents,
                                        payMode = rentPayModeCode(mode),
                                        bankSerial = voucherNo.trim(),
                                        paidAt = paidAtIso,
                                        voucherFiles = photos,
                                    )
                                    when (result) {
                                        is ApiResult.Ok -> {
                                            resultNo = result.data
                                            resultCents = cents
                                            RentProofStore.put(order.id, photos)
                                            DraftStore.clear(context, draftKey)
                                            savedJson = null
                                            draftSavedAt = null
                                            showDraft = false
                                            dirty = false
                                            repo.ordersState.refresh()
                                            repo.paymentsState.refresh()
                                        }
                                        is ApiResult.Err -> error = result.errorMessage
                                        is ApiResult.Net -> error = result.errorMessage
                                    }
                                    submitting = false
                                }
                            }
                        }
                    }
                }
                Button(
                    onClick = submit,
                    enabled = !submitting,
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = GovBlue),
                ) {
                    Icon(Icons.Outlined.Payments, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (submitting) "提交中…" else "提交缴费登记")
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (isRemote) {
                            "提交后由社区财务确认入账，状态以服务端为准。"
                        } else {
                            "提交后状态变为“已登记待确认”，社区财务确认后完成入账。"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextTertiary,
                    )
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}
