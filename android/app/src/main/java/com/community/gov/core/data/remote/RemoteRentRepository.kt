package com.community.gov.core.data.remote

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.community.gov.core.data.Loadable
import com.community.gov.core.data.RentRepository
import com.community.gov.core.model.PaymentRecord
import com.community.gov.core.model.RentOrder
import com.community.gov.core.model.RentStatus
import com.community.gov.core.network.ApiResult
import com.community.gov.core.network.rent.ConfirmRentPaymentRequest
import com.community.gov.core.network.rent.RentApi
import com.community.gov.core.network.rent.RentChannel
import com.community.gov.core.network.rent.RentPaymentDto
import com.community.gov.core.network.rent.RentPlanDto
import com.community.gov.core.network.rent.RentPlanStatus
import com.community.gov.core.util.TimeText
import java.time.LocalDate
import java.time.OffsetDateTime

/**
 * 真实接口版租金仓库（契约 §9.2 计划 / §9.4 线下缴费登记 / §7.4 流水 / §6 凭证影像）。
 *
 * 域模型 [RentOrder] 只有 id 与三态状态，所以：
 * - 域 id 用计划 id（路由、详情、凭证页都按它取），待缴订单 id 由 [orderIdOf] 单独暴露；
 * - 后端状态码由 [planStatus] 暴露，页面文案以 [RentPlanStatus] 为准。
 *
 * 页面用 `AppContainer.rent as? RemoteRentRepository` 判断是否远端，离线 Fake 实例得到 null，行为不变。
 */
class RemoteRentRepository(private val api: RentApi) : RentRepository {

    /** 最近一次拉到的计划行：状态码、金额分、订单号都从这里取，避免页面二次请求。 */
    private var planRows by mutableStateOf<List<RentPlanDto>>(emptyList())

    /** §7.4 流水：接口没有 order 过滤，按 order_id / order_no 在本地回连计划。 */
    private var paymentRows by mutableStateOf<List<RentPaymentDto>>(emptyList())

    override val ordersState: Loadable<List<RentOrder>> = Loadable(emptyList()) {
        when (val result = api.plans()) {
            is ApiResult.Ok -> {
                planRows = result.data
                ApiResult.Ok(result.data.map { it.toModel() })
            }
            is ApiResult.Err -> result
            is ApiResult.Net -> result
        }
    }

    override val paymentsState: Loadable<List<PaymentRecord>> = Loadable(emptyList()) {
        when (val result = api.payments()) {
            is ApiResult.Ok -> {
                paymentRows = result.data
                ApiResult.Ok(result.data.map { it.toModel() })
            }
            is ApiResult.Err -> result
            is ApiResult.Net -> result
        }
    }

    override fun orders(): List<RentOrder> = ordersState.data

    override fun order(id: String): RentOrder? = ordersState.data.firstOrNull { it.id == id }

    override fun payments(): List<PaymentRecord> = paymentsState.data

    override fun reload() {
        ordersState.reload()
        paymentsState.reload()
    }

    private fun planRow(planId: String): RentPlanDto? = planRows.firstOrNull { it.id == planId }

    /** §9.2 计划状态码；还没拉到计划时为 null，页面回退到域模型标签。 */
    fun planStatus(planId: String): String? = planRow(planId)?.status?.takeIf { it.isNotBlank() }

    /** 计划编号（plan_no），真实模式下详情页照抄后端。 */
    fun planNoOf(planId: String): String? = planRow(planId)?.planNo?.takeIf { it.isNotBlank() }

    /** 计划对应的待缴订单 id；PENDING_CONFIRM 阶段后端还没生成订单，返回 null。 */
    fun orderIdOf(planId: String): String? = planRow(planId)?.orderId?.takeIf { it.isNotBlank() }

    fun orderNoOf(planId: String): String? = planRow(planId)?.orderNo?.takeIf { it.isNotBlank() }

    fun amountFenOf(planId: String): Long? = planRow(planId)?.amountFen

    fun paidFenOf(planId: String): Long? = planRow(planId)?.paidFen

    fun dueDateOf(planId: String): String? = planRow(planId)?.dueDate?.takeIf { it.isNotBlank() }

    /** §9.2 详情：确认单条计划的最新状态，并把列表缓存里那一行换成后端返回值。 */
    suspend fun refreshPlan(planId: String): ApiResult<RentOrder> =
        when (val result = api.plan(planId)) {
            is ApiResult.Ok -> {
                val row = result.data
                planRows = planRows.filterNot { it.id == row.id } + row
                ApiResult.Ok(row.toModel())
            }
            is ApiResult.Err -> result
            is ApiResult.Net -> result
        }

    /** §7.4 流水按 order_id / order_no 回连到计划；没有记录（含还没生成订单）返回 null。 */
    fun paymentOf(planId: String): RentPaymentDto? {
        val row = planRow(planId) ?: return null
        val orderId = row.orderId.takeIf { it.isNotBlank() }
        val orderNo = row.orderNo.takeIf { it.isNotBlank() }
        if (orderId == null && orderNo == null) return null
        return paymentRows.firstOrNull { pay ->
            (orderId != null && pay.orderId == orderId) || (orderNo != null && pay.orderNo == orderNo)
        }
    }

    /** §6 凭证影像字节（300 秒地址内部换取）；页面只在 receipt_file_id 非空时调用。 */
    suspend fun receiptBytes(fileId: String): ApiResult<ByteArray> = api.receiptBytes(fileId)

    /**
     * §9.4 线下缴费登记（[RentRepository] 契约实现）。
     * 入参 orderId 是域 id（计划 id）：这里换成后端真实的待缴订单 id；
     * payMode 与 bankSerial 后端无对应字段，按 §9.4 合进 remark。
     */
    override suspend fun submitPayment(
        orderId: String,
        amountCents: Long,
        payMode: String,
        bankSerial: String,
        paidAt: String?,
        voucherFiles: List<String>,
    ): ApiResult<String> {
        // 冷启动直接进缴费页（没走过列表）时补拉一次计划，否则拿不到 order_id。
        if (planRows.isEmpty()) ordersState.refresh()
        val row = planRow(orderId)
            ?: return ApiResult.Err(CODE_PLAN_MISSING, "未找到该账期的缴费计划，请返回列表刷新后重试")
        val realOrderId = row.orderId.takeIf { it.isNotBlank() }
            ?: return ApiResult.Err(
                CODE_STATE_CONFLICT,
                "该账期当前状态为“" + (RentPlanStatus.label(row.status) ?: row.status) +
                    "”，后端还没有生成待缴订单，暂时不能登记缴费",
            )
        val receipts = when (val upload = api.uploadReceipts(voucherFiles)) {
            is ApiResult.Ok -> upload.data
            is ApiResult.Err -> return upload
            is ApiResult.Net -> return upload
        }
        val request = ConfirmRentPaymentRequest(
            orderId = realOrderId,
            amountFen = amountCents,
            channel = RentChannel.OFFLINE_REGISTER,
            receiptFileId = receipts.firstOrNull(),
            paidAt = paidAt ?: OffsetDateTime.now().toString(),
            remark = rentPayRemark(payMode, bankSerial),
        )
        return when (val result = api.confirmPayment(request)) {
            is ApiResult.Ok -> ApiResult.Ok(result.data.paymentNo.ifBlank { result.data.id })
            is ApiResult.Err -> result
            is ApiResult.Net -> result
        }
    }

    private companion object {
        const val CODE_PLAN_MISSING = 40401
        const val CODE_STATE_CONFLICT = 40904
    }
}

/** 缴费方式与银行流水号合进 remark（契约 §9.4 没有 pay_mode / bank_serial 字段）。 */
private fun rentPayRemark(payMode: String, bankSerial: String): String {
    val parts = mutableListOf(rentPayModeLabel(payMode))
    val serial = bankSerial.trim()
    if (serial.isNotEmpty()) parts += "流水 " + serial
    parts += "线下登记"
    return parts.joinToString(" · ").take(255)
}

private fun RentPlanDto.toModel(): RentOrder = RentOrder(
    id = id,
    contractNo = contractNo.ifBlank { "—" },
    tenantName = tenantName.ifBlank { "—" },
    // 契约只给 property_ref（铺位/房屋描述），没有独立 shop_name 字段。
    shopName = propertyRef.ifBlank { "—" },
    period = periodNo.ifBlank { "—" },
    amount = TimeText.yuan(amountFen),
    status = codeToRentStatus(status),
    dueText = rentDueText(dueDate),
    // 契约没有建筑面积字段，0.0 表示"后端未提供"，页面按 >0 才展示。
    areaSqm = 0.0,
)

private fun RentPaymentDto.toModel(): PaymentRecord = PaymentRecord(
    id = id,
    title = itemName.ifBlank { remark }.ifBlank { "公共租金 · 线下登记" },
    amount = TimeText.yuan(amountFen),
    timeText = TimeText.iso(paidAt),
    mode = remark.ifBlank { RentChannel.label(channel) },
    voucherNo = paymentNo,
)

/** due_date → 页面沿用的 "M 月 D 日前" 口径。 */
private fun rentDueText(raw: String?): String {
    if (raw.isNullOrBlank()) return "—"
    val date = runCatching { LocalDate.parse(raw) }.getOrNull() ?: return raw
    return date.monthValue.toString() + " 月 " + date.dayOfMonth + " 日前"
}

/** 后端码 → 域模型三态；页面文案用 [RentPlanStatus.label]，这里只是兜底。 */
private fun codeToRentStatus(code: String): RentStatus = when (code.trim().uppercase()) {
    RentPlanStatus.PAID -> RentStatus.PAID
    RentPlanStatus.PENDING_CONFIRM -> RentStatus.SUBMITTED
    else -> RentStatus.TO_PAY
}

/** 缴费方式码 → 中文；未识别码原样保留，不编造含义。 */
private fun rentPayModeLabel(code: String): String = when (code.trim().uppercase()) {
    "CASH" -> "现金"
    "BANK_TRANSFER" -> "银行转账"
    "WECHAT_OFFLINE" -> "微信线下"
    else -> code.trim()
}
