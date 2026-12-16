package com.community.gov.core.data.remote

import com.community.gov.core.data.CollectionRepository
import com.community.gov.core.data.Loadable
import com.community.gov.core.model.CollectionItem
import com.community.gov.core.model.CollectionQrCard
import com.community.gov.core.model.ReceiptRecord
import com.community.gov.core.model.ReceiptSummary
import com.community.gov.core.network.ApiResult
import com.community.gov.core.network.collection.CollectionApi
import com.community.gov.core.network.collection.CollectionItemDto
import com.community.gov.core.network.collection.CollectionQrCardDto
import com.community.gov.core.network.collection.ConfirmPaymentRequest
import com.community.gov.core.network.collection.PaymentDto
import com.community.gov.core.util.TimeText
import java.time.LocalDate

/**
 * A 统一收款远端仓库（接口清单 v1.6 §7）。只做 DTO -> 域模型映射，页面不改排版。
 * 金额一律由 *_fen 整数分换算；时间一律经 TimeText.iso 转展示文案。
 */
class RemoteCollectionRepository(private val api: CollectionApi) : CollectionRepository {

    private val itemsLoad = Loadable<List<CollectionItem>>(emptyList()) {
        when (val result = api.items()) {
            is ApiResult.Ok -> ApiResult.Ok(result.data.map { it.toModel() })
            is ApiResult.Err -> result
            is ApiResult.Net -> result
        }
    }

    private val receiptsLoad = Loadable<List<ReceiptRecord>>(emptyList()) {
        when (val result = api.payments()) {
            is ApiResult.Ok -> ApiResult.Ok(result.data.map { it.toModel() })
            is ApiResult.Err -> result
            is ApiResult.Net -> result
        }
    }

    private val summaryLoad = Loadable(EMPTY_SUMMARY) { loadSummary() }

    override val itemsState: Loadable<List<CollectionItem>> get() = itemsLoad
    override val receiptsState: Loadable<List<ReceiptRecord>> get() = receiptsLoad
    override val summaryState: Loadable<ReceiptSummary> get() = summaryLoad

    override fun items(): List<CollectionItem> = itemsLoad.data
    override fun receipts(): List<ReceiptRecord> = receiptsLoad.data
    override fun summary(): ReceiptSummary = summaryLoad.data

    override fun reload() {
        itemsLoad.reload()
        receiptsLoad.reload()
        summaryLoad.reload()
    }

    /**
     * 今日/本月四值来自两次 /payments/summary 调用：group_by=day 取今天，group_by=month 取本月。
     * 任一失败整块失败——汇总不允许"今日成功、本月静默为 0"。
     */
    private suspend fun loadSummary(): ApiResult<ReceiptSummary> {
        val today = LocalDate.now().toString()
        val monthStart = LocalDate.now().withDayOfMonth(1).toString()
        val day = when (val result = api.summary("day", today, today)) {
            is ApiResult.Ok -> result.data
            is ApiResult.Err -> return result
            is ApiResult.Net -> return result
        }
        val month = when (val result = api.summary("month", monthStart, today)) {
            is ApiResult.Ok -> result.data
            is ApiResult.Err -> return result
            is ApiResult.Net -> return result
        }
        return ApiResult.Ok(
            ReceiptSummary(
                todayCount = day.count,
                todayAmount = TimeText.yuan(day.totalAmountFen),
                monthCount = month.count,
                monthAmount = TimeText.yuan(month.totalAmountFen),
            )
        )
    }

    /** POST /api/v1/payments/confirm；成功返回后端 payment_no，并刷新流水与汇总。 */
    override suspend fun createReceipt(
        itemId: String,
        amountCents: Long,
        payerName: String,
        payerRef: String,
        payerPhone: String,
        paidAt: String?,
        remark: String,
    ): ApiResult<String> {
        val request = ConfirmPaymentRequest(
            itemId = itemId,
            amountFen = amountCents,
            payerName = payerName,
            payerRef = payerRef.trim().ifBlank { null },
            payerPhone = payerPhone.trim().ifBlank { null },
            paidAt = paidAt?.trim()?.ifBlank { null },
            remark = remark.trim().ifBlank { null },
        )
        return when (val result = api.confirmPayment(request)) {
            is ApiResult.Ok -> {
                receiptsLoad.reload()
                summaryLoad.reload()
                ApiResult.Ok(result.data.paymentNo.ifBlank { result.data.id })
            }
            is ApiResult.Err -> result
            is ApiResult.Net -> result
        }
    }

    /** GET /api/v1/collection/items/{item_id}/qr-card（第 3 版 §7.6）；失败原样透传，页面不打断收款码展示。 */
    override suspend fun qrCard(itemId: String): ApiResult<CollectionQrCard> =
        when (val result = api.qrCard(itemId)) {
            is ApiResult.Ok -> ApiResult.Ok(result.data.toQrCard())
            is ApiResult.Err -> result
            is ApiResult.Net -> result
        }
}

private val EMPTY_SUMMARY = ReceiptSummary(todayCount = 0, todayAmount = 0.0, monthCount = 0, monthAmount = 0.0)

/** category 枚举兜底映射；未识别的码原样显示，不编造分类。 */
private fun collectionCategoryLabel(code: String): String = when (code.uppercase()) {
    "PROPERTY_FEE" -> "物业费"
    "SANITATION_FEE" -> "卫生费"
    "PARKING_FEE" -> "停车费"
    "OTHER" -> "其它"
    else -> code.ifBlank { "其它" }
}

/** 收款渠道兜底映射（§7.3 当前固定 MOCK_QR）。 */
private fun collectionChannelLabel(code: String): String = when (code.uppercase()) {
    "MOCK_QR" -> "扫码收款"
    "CASH" -> "现金"
    "BANK_TRANSFER" -> "银行转账"
    "WECHAT_OFFLINE" -> "微信线下"
    else -> code.ifBlank { "—" }
}

/** 事项：default_amount_fen -> 纯数字字符串（页面会 toDoubleOrNull，不能带 ¥）。 */
private fun CollectionItemDto.toModel(): CollectionItem = CollectionItem(
    id = id,
    title = name.ifBlank { code },
    itemCode = code,
    category = collectionCategoryLabel(category),
    amountText = TimeText.centsToText(defaultAmountFen),
    payeeName = accountName.ifBlank { "—" },
    note = description,
)

/** 流水：amount_fen -> AmountText 需要的元（Double）；paid_at -> 展示文案。 */
private fun PaymentDto.toModel(): ReceiptRecord = ReceiptRecord(
    id = paymentNo.ifBlank { id },
    itemTitle = itemName.ifBlank { itemId },
    payerName = payerName.ifBlank { "—" },
    amount = TimeText.yuan(amountFen),
    method = collectionChannelLabel(channel),
    timeText = TimeText.iso(paidAt ?: createdAt),
    status = COLLECTED_LABEL,
)

/** 收款码要素：金额分 -> 「¥x.xx」文案；账户要素缺席时给「—」，状态缺席按 PENDING 兜底（不谎称码可用）。 */
private fun CollectionQrCardDto.toQrCard(): CollectionQrCard = CollectionQrCard(
    itemId = itemId,
    itemCode = code,
    itemName = name.ifBlank { code },
    category = collectionCategoryLabel(category),
    areaId = areaId,
    amountText = TimeText.money(defaultAmountFen),
    accountName = accountName.orEmpty().ifBlank { "—" },
    accountHolder = accountHolder.orEmpty().ifBlank { "—" },
    accountNoTail = accountNoTail.orEmpty(),
    qrStatus = qrStatus.orEmpty().ifBlank { "PENDING" },
    collectorName = collectorName.orEmpty(),
    todayCount = todayCount,
    todayAmountText = TimeText.money(todayAmountFen),
)

/** /payments 已入账流水（同一事务写 payment_record + ledger_entry），列表里的每一行都已收款。 */
private const val COLLECTED_LABEL = "已收款"
