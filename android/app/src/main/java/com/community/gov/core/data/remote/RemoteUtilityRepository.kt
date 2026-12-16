package com.community.gov.core.data.remote

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.community.gov.core.data.Loadable
import com.community.gov.core.data.UtilityRepository
import com.community.gov.core.model.BillStatus
import com.community.gov.core.model.MeterReadingDraft
import com.community.gov.core.model.PaymentRecord
import com.community.gov.core.model.ReadingHistory
import com.community.gov.core.model.ReconIssue
import com.community.gov.core.model.ReconResult
import com.community.gov.core.model.ReconSummary
import com.community.gov.core.model.UtilityBill
import com.community.gov.core.network.ApiResult
import com.community.gov.core.network.utility.ConfirmPaymentRequest
import com.community.gov.core.network.utility.GenerateBillsRequest
import com.community.gov.core.network.utility.OfflineRegisterRequest
import com.community.gov.core.network.utility.ReconIssueDto
import com.community.gov.core.network.utility.ReconciliationDto
import com.community.gov.core.network.utility.SubmitReadingRequest
import com.community.gov.core.network.utility.UtilityApi
import com.community.gov.core.network.utility.UtilityBillDto
import com.community.gov.core.network.utility.UtilityMeterDto
import com.community.gov.core.network.utility.UtilityPaymentDto
import com.community.gov.core.network.utility.UtilityReadingDto
import com.community.gov.core.util.TimeText
import java.time.LocalDate
import java.time.OffsetDateTime
import java.util.concurrent.ConcurrentHashMap

/** 最近一次「生成账单」的后端回执：created 与 skipped 原因，页面据此提示。 */
data class UtilityGenerateResult(
    val periodNo: String,
    val created: Int,
    val skipped: List<String>,
)

/**
 * 水电费 v1.6 远端实现（§8）。金额全部按后端整数分换算成元；
 * 时间走 TimeText；后端枚举码在映射层转中文，未识别的码不编造。
 *
 * 契约里账单只有 usage_value，没有上期/本期读数：读数从 /utility/readings 的
 * 同表计同账期记录补齐，补不到时置 NaN，页面显示「—」（不编造读数）。
 */
class RemoteUtilityRepository(private val api: UtilityApi) : UtilityRepository {

    /** meter_no -> meter_id。抄表页的 household 就是 meter_no（§8.2 表计档案）。 */
    private val meterIds = ConcurrentHashMap<String, String>()

    /** "meter_id|period_no" -> 抄表记录，用于给账单补上期/本期读数。 */
    private val readingIndex = ConcurrentHashMap<String, UtilityReadingDto>()

    /** 户号（meter_no）-> 该户全部抄表记录（账期倒序），供抄表页「历史读数参考」。 */
    private val historyByHousehold = ConcurrentHashMap<String, List<UtilityReadingDto>>()

    /** bill_id -> 账单 DTO，用于取 order_id / amount_fen（§8.5 传 order_id 而不是 bill_id）。 */
    private val billDtos = ConcurrentHashMap<String, UtilityBillDto>()

    /** biz_type -> 单价（元/单位），来自 /utility/prices；取不到时页面回落到样例单价。 */
    private val priceByBiz = ConcurrentHashMap<String, Double>()

    /** 最近一次账单生成结果（created + skipped），账单页读取后提示。 */
    var lastGenerate: UtilityGenerateResult? by mutableStateOf(null)
        private set

    override val readingsState: Loadable<List<MeterReadingDraft>> = Loadable<List<MeterReadingDraft>>(emptyList()) {
        when (val meters = api.meters(status = ENABLED)) {
            is ApiResult.Ok -> when (val readings = api.readings()) {
                is ApiResult.Ok -> {
                    fetchPrices()
                    ApiResult.Ok(rememberMeters(meters.data, readings.data))
                }
                is ApiResult.Err -> readings
                is ApiResult.Net -> readings
            }
            is ApiResult.Err -> meters
            is ApiResult.Net -> meters
        }
    }

    /** 全部启用表计（含本期已抄），供抄表员「主动抄表」手动选表。 */
    override val allMetersState: Loadable<List<MeterReadingDraft>> = Loadable<List<MeterReadingDraft>>(emptyList()) {
        when (val meters = api.meters(status = ENABLED)) {
            is ApiResult.Ok -> when (val readings = api.readings()) {
                is ApiResult.Ok -> {
                    fetchPrices()
                    indexMeters(meters.data, readings.data)
                    ApiResult.Ok(meters.data.mapNotNull { draftOf(it, readings.data.filter { row -> row.meterId == it.id }) })
                }
                is ApiResult.Err -> readings
                is ApiResult.Net -> readings
            }
            is ApiResult.Err -> meters
            is ApiResult.Net -> meters
        }
    }

    override fun history(household: String, limit: Int): List<ReadingHistory> =
        historyByHousehold[household].orEmpty().take(limit).map {
            ReadingHistory(
                    periodNo = it.periodNo,
                    currentReading = it.currentReading,
                    readAt = it.readAt.orEmpty(),
                )
        }

    override val billsState: Loadable<List<UtilityBill>> = Loadable<List<UtilityBill>>(emptyList()) {
        when (val page = api.bills(size = PAGE_SIZE)) {
            is ApiResult.Ok -> {
                // 账单不带读数，补一次抄表记录（失败不阻塞账单本身）。
                when (val readings = api.readings()) {
                    is ApiResult.Ok -> readings.data.forEach { readingIndex[key(it.meterId, it.periodNo)] = it }
                    else -> Unit
                }
                notePeriod(page.data.items.map { it.periodNo })
                val models = page.data.items
                    .filter { !it.status.equals(CANCELLED, ignoreCase = true) }
                    .map { dto ->
                        billDtos[dto.id] = dto
                        dto.toModel(readingIndex[key(dto.meterId, dto.periodNo)])
                    }
                ApiResult.Ok(models)
            }
            is ApiResult.Err -> page
            is ApiResult.Net -> page
        }
    }

    override val paymentsState: Loadable<List<PaymentRecord>> = Loadable<List<PaymentRecord>>(emptyList()) {
        when (val page = api.payments(size = PAGE_SIZE)) {
            is ApiResult.Ok -> ApiResult.Ok(page.data.items.map { it.toModel() })
            is ApiResult.Err -> page
            is ApiResult.Net -> page
        }
    }

    override fun bills(): List<UtilityBill> = billsState.data

    override fun bill(id: String): UtilityBill? = billsState.data.firstOrNull { it.id == id }

    override fun readings(): List<MeterReadingDraft> = readingsState.data

    override fun payments(): List<PaymentRecord> = paymentsState.data

    override suspend fun submitReading(
        household: String,
        currentReading: Double,
        photos: List<String>,
        remark: String,
    ): ApiResult<String> {
        var meterId = meterIdOf(household)
        if (meterId == null) {
            // 首次进页面可能还没拉过表计档案；补拉一次再查。
            readingsState.refresh()
            meterId = meterIdOf(household)
        }
        val resolved = meterId
            ?: return ApiResult.Err(40001, "未找到表计档案：" + household + "，请先刷新待抄表任务")

        // §8.3 photo_file_id 只能传 file_id，先上传本地照片。
        val photoFileId = photos.firstOrNull()?.let { path ->
            when (val uploaded = api.uploadPhoto(path)) {
                is ApiResult.Ok -> uploaded.data
                is ApiResult.Err -> return uploaded
                is ApiResult.Net -> return uploaded
            }
        }

        val request = SubmitReadingRequest(
            meterId = resolved,
            periodNo = currentPeriod(),
            currentReading = currentReading,
            readAt = OffsetDateTime.now().toString(),
            photoFileId = photoFileId,
            remark = remark,
        )
        return when (val result = api.submitReading(request)) {
            is ApiResult.Ok -> {
                readingsState.reload()
                allMetersState.reload()
                ApiResult.Ok(result.data.id.ifBlank { result.data.meterId.ifBlank { resolved } })
            }
            is ApiResult.Err -> result
            is ApiResult.Net -> result
        }
    }

    override suspend fun generateBills(period: String?): ApiResult<Int> {
        val periodNo = period?.takeIf { it.isNotBlank() } ?: currentPeriod()
        return when (val result = api.generateBills(GenerateBillsRequest(periodNo = periodNo))) {
            is ApiResult.Ok -> {
                val dto = result.data
                lastGenerate = UtilityGenerateResult(
                    periodNo = dto.periodNo.ifBlank { periodNo },
                    created = dto.created,
                    skipped = dto.skipped.map { row ->
                        listOf(row.meterNo.ifBlank { row.readingId }, row.reason)
                            .filter { it.isNotBlank() }
                            .joinToString("：")
                    },
                )
                billsState.reload()
                ApiResult.Ok(dto.created)
            }
            is ApiResult.Err -> result
            is ApiResult.Net -> result
        }
    }

    override suspend fun confirmBill(billId: String): ApiResult<Unit> =
        when (val result = api.confirmBill(billId)) {
            is ApiResult.Ok -> {
                billDtos[billId] = result.data
                billsState.reload()
                ApiResult.Ok(Unit)
            }
            is ApiResult.Err -> result
            is ApiResult.Net -> result
        }

    /**
     * 后端没有「推送账单」接口：小组会计确认账单时服务端已自动生成 BILL_CONFIRMED 站内提醒（§8.4/§8.6），
     * 所以这里明确返回未提供，而不是假装成功。
     */
    override suspend fun pushBill(billId: String): ApiResult<Unit> =
        ApiResult.Err(40904, "后端未提供账单推送接口：小组会计确认账单时已自动生成站内提醒。")

    /** 第 3 版 §8.6：对账明细（issue_type / severity 保留后端码值，页面负责中文文案）。 */
    override suspend fun reconciliation(period: String?, severity: String?): ApiResult<ReconResult> =
        when (
            val result = api.reconciliation(
                period = period?.trim()?.takeIf { it.isNotEmpty() },
                severity = severity?.trim()?.takeIf { it.isNotEmpty() },
            )
        ) {
            is ApiResult.Ok -> ApiResult.Ok(result.data.toModel())
            is ApiResult.Err -> result
            is ApiResult.Net -> result
        }

    /**
     * 第 3 版 §8.5 线下代登记缴费（[UtilityRepository] 契约实现）。
     * 入参 billId 是域 id：先取账单拿后端真实 order_id（§8.5 传 order_id 而不是 bill_id），
     * payMode 与凭证号后端无对应字段，按 rent 模块的写法合进 remark。
     */
    override suspend fun registerOfflinePayment(
        billId: String,
        amountCents: Long,
        payerName: String,
        payMode: String,
        receiptFileId: String?,
        paidAt: String?,
        remark: String,
    ): ApiResult<String> {
        val bill = when (val detail = api.bill(billId)) {
            is ApiResult.Ok -> detail.data.also { billDtos[billId] = it }
            is ApiResult.Err -> billDtos[billId] ?: return detail
            is ApiResult.Net -> billDtos[billId] ?: return detail
        }
        val orderId = bill.orderId.orEmpty().trim().takeIf { it.isNotEmpty() }
            ?: return ApiResult.Err(40904, "该账单还没有生成订单（需先确认账单），暂不能登记缴费")
        // 后端要求 amount_fen = payable_fen - paid_fen；0 元不再是「按账单全额」，直接拒绝（0.7.9 修 A-14）。
        val amountFen = amountCents
        if (amountFen <= 0L) return ApiResult.Err(40001, "实缴金额必须大于 0")
        val request = OfflineRegisterRequest(
            orderId = orderId,
            amountFen = amountFen,
            channel = UtilityApi.CHANNEL_OFFLINE,
            payerName = payerName.trim().ifBlank { bill.payerName }.takeIf { it.isNotBlank() },
            receiptFileId = receiptFileId?.trim()?.takeIf { it.isNotEmpty() },
            paidAt = paidAt ?: OffsetDateTime.now().toString(),
            remark = offlineRemark(payMode, remark),
        )
        return when (val result = api.registerOfflinePayment(request)) {
            is ApiResult.Ok -> {
                billsState.reload()
                paymentsState.reload()
                ApiResult.Ok(result.data.paymentNo.ifBlank { result.data.id })
            }
            is ApiResult.Err -> result
            is ApiResult.Net -> result
        }
    }

    override suspend fun createPayment(
        billId: String,
        amountCents: Long,
        payMode: String,
        paidAt: String?,
        voucherFiles: List<String>,
    ): ApiResult<String> {
        val bill = when (val detail = api.bill(billId)) {
            is ApiResult.Ok -> detail.data.also { billDtos[billId] = it }
            is ApiResult.Err -> billDtos[billId] ?: return detail
            is ApiResult.Net -> billDtos[billId] ?: return detail
        }
        val orderId = bill.orderId.orEmpty()
        if (orderId.isBlank()) {
            return ApiResult.Err(40001, "账单尚未生成订单（需先确认账单），无法登记缴费")
        }
        // 后端要求 amount_fen 必须等于订单待缴金额，所以以账单金额为准。
        val amountFen = if (bill.amountFen > 0L) bill.amountFen else amountCents
        if (amountFen <= 0L) return ApiResult.Err(40001, "账单金额为 0，无法登记缴费")

        val request = ConfirmPaymentRequest(
            orderId = orderId,
            amountFen = amountFen,
            payerName = bill.payerName.takeIf { it.isNotBlank() },
            payerRef = bill.payerRef.takeIf { it.isNotBlank() },
            paidAt = paidAt ?: OffsetDateTime.now().toString(),
            remark = paymentRemark(payMode, voucherFiles.size),
        )
        return when (val result = api.confirmPayment(request)) {
            is ApiResult.Ok -> {
                billsState.reload()
                paymentsState.reload()
                ApiResult.Ok(result.data.paymentNo.ifBlank { result.data.id })
            }
            is ApiResult.Err -> result
            is ApiResult.Net -> result
        }
    }

    override fun unitPrice(bizType: String): Double? = priceByBiz[bizType]

    /** 单价拉取失败不阻塞抄表：页面按样例单价显示并注明。 */
    private suspend fun fetchPrices() {
        when (val result = api.prices()) {
            is ApiResult.Ok -> {
                // 同一 biz_type 可能有多条价格（按 effective_from 分段），取生效日期最新的一条。
                priceByBiz.clear()
                result.data
                    .filter { it.bizType.isNotBlank() && it.unitPriceFen > 0 }
                    .groupBy { it.bizType }
                    .forEach { (bizType, rows) ->
                        val latest = rows.maxByOrNull { it.effectiveFrom }
                        if (latest != null) priceByBiz[bizType] = latest.unitPriceFen / 100.0
                    }
            }
            else -> Unit
        }
    }

    override fun reload() {
        billsState.reload()
        readingsState.reload()
        allMetersState.reload()
        paymentsState.reload()
    }

    /** 表计档案 + 抄表记录 -> 本期未抄表任务（同表计本期已有记录即视为已抄）。 */
    private fun rememberMeters(
        meters: List<UtilityMeterDto>,
        readings: List<UtilityReadingDto>,
    ): List<MeterReadingDraft> {
        // 先索引（顺带记录后端账期），再取账期，否则首次调用会退回设备时钟（0.7.9 修 A-02）。
        indexMeters(meters, readings)
        val period = currentPeriod()
        val byMeter = readings.groupBy { it.meterId }
        return meters.mapNotNull { meter ->
            val rows = byMeter[meter.id].orEmpty()
            if (rows.any { it.periodNo == period }) return@mapNotNull null
            draftOf(meter, rows)
        }
    }

    /** 缓存户号映射、本期读数索引与历史读数，供抄表、账单补读数、历史参考共用。 */
    private fun indexMeters(meters: List<UtilityMeterDto>, readings: List<UtilityReadingDto>) {
        meterIds.clear()
        historyByHousehold.clear()
        notePeriod(readings.map { it.periodNo })
        readings.forEach { readingIndex[key(it.meterId, it.periodNo)] = it }
        val byMeter = readings.groupBy { it.meterId }
        meters.forEach { meter ->
            if (meter.id.isBlank() || meter.meterNo.isBlank()) return@forEach
            meterIds[meter.meterNo] = meter.id
            meterIds[meter.meterNo.filterNot { it.isWhitespace() }] = meter.id
            historyByHousehold[meter.meterNo] = byMeter[meter.id].orEmpty().sortedByDescending { it.periodNo }
        }
    }

    /** 一个表计 -> 抄表草稿；上次读数取该表最近一期记录，没有记录时用表计初始读数。 */
    private fun draftOf(meter: UtilityMeterDto, rows: List<UtilityReadingDto>): MeterReadingDraft? {
        if (meter.id.isBlank() || meter.meterNo.isBlank()) return null
        val last = rows.maxByOrNull { it.periodNo }
        val previous = last?.currentReading ?: meter.initialReading
        return MeterReadingDraft(
            household = meter.meterNo,
            address = meter.payerRef.ifBlank { meter.holderName }.ifBlank { NO_VALUE },
            lastReading = previous,
            currentReading = previous,
            photos = 0,
            timeText = TimeText.iso(last?.readAt),
            unit = meter.unit.ifBlank { if (meter.bizType == "UTILITY_ELECTRIC") "度" else "吨" },
            bizType = meter.bizType.ifBlank { "UTILITY_WATER" },
        )
    }

    private fun meterIdOf(household: String): String? =
        meterIds[household] ?: meterIds[household.filterNot { it.isWhitespace() }]

    /** 后端没有 pay_mode 字段：缴费方式写进 remark（渠道固定 MOCK_QR）。 */
    private fun paymentRemark(payMode: String, voucherCount: Int): String {
        val mode = payMode.trim().ifBlank { "线下缴费" }
        val base = if (mode.contains(OFFLINE_MARK)) mode else mode + " · " + OFFLINE_MARK
        val withVoucher = if (voucherCount > 0) base + " · 凭证 " + voucherCount + " 张" else base
        return withVoucher.take(REMARK_MAX)
    }

    @Volatile private var latestPeriod: String? = null

    private fun key(meterId: String, periodNo: String): String = meterId + "|" + periodNo

    /**
     * 账期不取设备时钟（0.7.9 修 A-02）：设备时区/时钟偏移会把读数写进错误账期。
     * 优先用后端已下发的账期（抄表记录、账单里出现过的最大 period_no），没有任何服务端数据时才回落本地月份。
     */
    private fun currentPeriod(): String = latestPeriod
        ?: LocalDate.now().let { "%04d-%02d".format(it.year, it.monthValue) }

    private fun notePeriod(periods: Collection<String?>) {
        val max = periods.filterNotNull()
            .filter { it.length == 7 && it[4] == '-' }
            .maxOrNull() ?: return
        val known = latestPeriod
        if (known == null || max > known) latestPeriod = max
    }

    private companion object {
        const val ENABLED = "ENABLED"
        const val CANCELLED = "CANCELLED"
        const val NO_VALUE = "—"
        const val OFFLINE_MARK = "线下登记（渠道 MOCK_QR）"
        const val REMARK_MAX = 255
        const val PAGE_SIZE = 100
    }
}

/**
 * 账单 -> 域模型。契约里账单只有 usage_value；上期/本期读数取同表计同账期的抄表记录，
 * 取不到时置 NaN，页面显示「—」（不编造读数）。
 */
private fun UtilityBillDto.toModel(reading: UtilityReadingDto?): UtilityBill = UtilityBill(
    id = id,
    period = periodNo.ifBlank { "—" },
    household = payerRef.ifBlank { meterNo }.ifBlank { "—" },
    address = "—",
    lastReading = reading?.previousReading ?: Double.NaN,
    currentReading = reading?.currentReading ?: Double.NaN,
    usage = usageValue,
    amount = TimeText.yuan(amountFen),
    status = utilityBillStatus(status),
    dueText = dueDate.ifBlank { "—" },
    confirmedBy = payerName.takeIf { it.isNotBlank() },
    unit = if (bizType.equals("UTILITY_ELECTRIC", true)) "度" else "吨",
    unitPriceFen = unitPriceFen,
    fixedFeeFen = fixedFeeFen,
)

private fun UtilityPaymentDto.toModel(): PaymentRecord = PaymentRecord(
    id = id,
    title = itemName.ifBlank { bizTypeLabel(bizType) },
    amount = TimeText.yuan(amountFen),
    timeText = TimeText.iso(paidAt ?: createdAt),
    mode = payModeLabel(remark, channel),
    voucherNo = paymentNo.ifBlank { id },
)

/** §8.6 对账 data -> 域模型：金额分转「¥」文案，issue_type / severity 保留后端码值。 */
private fun ReconciliationDto.toModel(): ReconResult = ReconResult(
    summary = ReconSummary(
        checkedCount = summary.checkedCount,
        issueCount = summary.issueCount,
        highCount = summary.highCount,
        mediumCount = summary.mediumCount,
        lowCount = summary.lowCount,
    ),
    issues = items.map { it.toModel() },
)

private fun ReconIssueDto.toModel(): ReconIssue = ReconIssue(
    issueType = issueType,
    severity = severity,
    billNo = billNo.ifBlank { "—" },
    orderNo = orderNo.ifBlank { "—" },
    paymentNo = paymentNo.ifBlank { "—" },
    period = periodNo.ifBlank { "—" },
    bizType = bizTypeLabel(bizType),
    payerRef = payerRef.ifBlank { "—" },
    billAmountText = TimeText.money(billAmountFen),
    paidText = TimeText.money(paidFen),
    description = description.ifBlank { "—" },
    suggestion = suggestion,
)

/** 后端没有 pay_mode / receipt_no 字段：缴费方式、线下登记标记与凭证号合进 remark（§8.5）。 */
private fun offlineRemark(payMode: String, note: String): String {
    val parts = mutableListOf(payMode.trim().ifBlank { "银行转账" })
    parts += "线下登记"
    val extra = note.trim()
    if (extra.isNotEmpty()) parts += extra
    return parts.joinToString(" · ").take(255)
}

/** 后端账单状态码 -> 域枚举（不硬编码中文，label 由域模型给出）。 */
private fun utilityBillStatus(code: String): BillStatus = when (code.uppercase()) {
    "PENDING_CONFIRM", "PENDING" -> BillStatus.PENDING
    "CONFIRMED" -> BillStatus.CONFIRMED
    "PAID" -> BillStatus.PAID
    "OVERDUE" -> BillStatus.OVERDUE
    else -> BillStatus.PENDING
}

private fun bizTypeLabel(code: String): String = when (code.uppercase()) {
    "UTILITY_WATER" -> "水费"
    "UTILITY_ELECTRIC" -> "电费"
    "COLLECTION" -> "统一收款"
    else -> code.ifBlank { "水电费" }
}

/** 缴费方式优先取 remark 前段（我们写入的「银行转账 · 线下登记…」），否则按渠道码映射。 */
private fun payModeLabel(remark: String, channel: String): String {
    val head = remark.substringBefore(" · ").trim()
    val fromRemark = head.takeIf { it.isNotBlank() && it != remark.trim() }
    if (fromRemark != null) return fromRemark
    return when (channel.uppercase()) {
        "MOCK_QR" -> "扫码缴费（模拟）"
        "CASH" -> "现金"
        "BANK_TRANSFER" -> "银行转账"
        "WECHAT" -> "微信支付"
        "ALIPAY" -> "支付宝"
        else -> channel.ifBlank { "—" }
    }
}
