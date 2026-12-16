package com.community.gov.core.network.rent

import com.community.gov.core.network.ApiClient
import com.community.gov.core.network.ApiResult
import com.community.gov.core.network.PhotoUpload
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * 公共租金缴费计划（契约 §9.2，列表与详情同一结构）。金额单位为分。
 * 字段一律带默认值：后端可选的 confirmed_at/created_at 等可能不返回。
 */
@Serializable
data class RentPlanDto(
    val id: String = "",
    @SerialName("plan_no") val planNo: String = "",
    @SerialName("contract_id") val contractId: String = "",
    @SerialName("contract_no") val contractNo: String = "",
    @SerialName("tenant_user_id") val tenantUserId: String = "",
    @SerialName("tenant_name") val tenantName: String = "",
    @SerialName("property_ref") val propertyRef: String = "",
    @SerialName("area_id") val areaId: String = "",
    @SerialName("period_no") val periodNo: String = "",
    @SerialName("due_date") val dueDate: String? = null,
    @SerialName("amount_fen") val amountFen: Long = 0L,
    val status: String = "",
    @SerialName("bill_id") val billId: String = "",
    /** 计划确认后才生成的待缴订单；PENDING_CONFIRM 阶段为空。 */
    @SerialName("order_id") val orderId: String = "",
    @SerialName("order_no") val orderNo: String = "",
    @SerialName("order_status") val orderStatus: String = "",
    @SerialName("paid_fen") val paidFen: Long = 0L,
    @SerialName("confirmed_at") val confirmedAt: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
)

/**
 * 缴费记录（契约 §7.3 确认收款响应 / §7.4 收款流水同一结构）。
 * receipt_file_id 是租金线下登记时上传的凭证影像，流水可能不返回。
 */
@Serializable
data class RentPaymentDto(
    val id: String = "",
    @SerialName("payment_no") val paymentNo: String = "",
    @SerialName("biz_type") val bizType: String = "",
    val channel: String = "",
    @SerialName("item_id") val itemId: String = "",
    @SerialName("item_name") val itemName: String = "",
    @SerialName("area_id") val areaId: String = "",
    @SerialName("amount_fen") val amountFen: Long = 0L,
    @SerialName("payer_name") val payerName: String = "",
    @SerialName("payer_phone") val payerPhone: String = "",
    @SerialName("payer_ref") val payerRef: String = "",
    @SerialName("collector_id") val collectorId: String = "",
    @SerialName("collector_name") val collectorName: String = "",
    @SerialName("paid_at") val paidAt: String? = null,
    val remark: String = "",
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("receipt_file_id") val receiptFileId: String? = null,
    /** 流水按 order_id / order_no 回连计划；后端未返回时为空串。 */
    @SerialName("order_id") val orderId: String = "",
    @SerialName("order_no") val orderNo: String = "",
)

/**
 * 承租方线下缴费登记请求体（契约 §9.4）。
 * 后端没有 pay_mode / bank_serial 字段，缴费方式与银行流水号只能写进 remark。
 */
@Serializable
data class ConfirmRentPaymentRequest(
    @SerialName("order_id") val orderId: String,
    @SerialName("amount_fen") val amountFen: Long,
    /** §9.4：公共租金只允许 OFFLINE_REGISTER。 */
    val channel: String = RentChannel.OFFLINE_REGISTER,
    @SerialName("receipt_file_id") val receiptFileId: String? = null,
    @SerialName("paid_at") val paidAt: String? = null,
    val remark: String = "",
)

/** 缴费渠道码（契约 §9.4，字典 payment_channel 与 §7.x 一致）。 */
object RentChannel {
    const val OFFLINE_REGISTER = "OFFLINE_REGISTER"
    const val MOCK_QR = "MOCK_QR"
    const val CASH = "CASH"

    fun label(code: String?): String = when (code?.trim()?.uppercase()) {
        OFFLINE_REGISTER -> "线下登记"
        MOCK_QR -> "扫码缴费"
        CASH -> "现金"
        null, "" -> "—"
        else -> code!!.trim()
    }
}

/**
 * 计划状态码（契约 §9.2：PENDING_CONFIRM → CONFIRMED → PAID，可作废为 CANCELLED）。
 * 域模型 RentStatus 只有三态，所以状态文案在这一层统一翻译；未识别的码返回 null，页面回退而不编造。
 */
object RentPlanStatus {
    const val PENDING_CONFIRM = "PENDING_CONFIRM"
    const val PENDING = "PENDING"
    const val CONFIRMED = "CONFIRMED"
    const val OVERDUE = "OVERDUE"
    const val PAID = "PAID"
    const val CANCELLED = "CANCELLED"

    private fun norm(code: String?): String = code?.trim()?.uppercase().orEmpty()

    fun label(code: String?): String? = when (norm(code)) {
        PENDING_CONFIRM -> "待社区确认"
        PENDING -> "待缴费"
        CONFIRMED -> "已确认待缴"
        OVERDUE -> "已逾期"
        PAID -> "已缴清"
        CANCELLED -> "已作废"
        else -> null
    }

    /** 可发起线下缴费登记的状态；PENDING_CONFIRM 还没有订单，PAID/CANCELLED 不接受登记。 */
    fun isPayable(code: String?): Boolean = when (norm(code)) {
        PENDING, CONFIRMED, OVERDUE -> true
        else -> false
    }

    fun isPaid(code: String?): Boolean = norm(code) == PAID

    fun isCancelled(code: String?): Boolean = norm(code) == CANCELLED

    fun isPendingConfirm(code: String?): Boolean = norm(code) == PENDING_CONFIRM
}

/**
 * 公共租金接口（契约 §9 / §7.3 / §7.4 / §6）。
 * path 一律传相对形式，baseUrl 由 [ApiClient] 拼接；金额单位一律为分。
 */
class RentApi(private val api: ApiClient) {

    private val json get() = api.encoder

    /** §9.2 GET api/v1/rent/plans?page=&size=&status= —— 承租方本人的缴费计划分页。 */
    suspend fun plans(
        page: Int = 1,
        size: Int = 50,
        status: String? = null,
    ): ApiResult<List<RentPlanDto>> {
        val query = mutableMapOf<String, String?>(
            "page" to page.toString(),
            "size" to size.toString(),
        )
        if (!status.isNullOrBlank()) query["status"] = status.trim().uppercase()
        return when (val result = api.pageJson(PLANS, query, RentPlanDto.serializer())) {
            is ApiResult.Ok -> ApiResult.Ok(result.data.items)
            is ApiResult.Err -> result
            is ApiResult.Net -> result
        }
    }

    /** §9.2 GET api/v1/rent/plans/{plan_id} —— 详情。 */
    suspend fun plan(planId: String): ApiResult<RentPlanDto> =
        api.getJson(PLANS + "/" + planId, serializer = RentPlanDto.serializer())

    /** §9.4 POST api/v1/payments/confirm —— 传 order_id，金额须等于待缴金额，返回 payment_no。 */
    suspend fun confirmPayment(request: ConfirmRentPaymentRequest): ApiResult<RentPaymentDto> =
        api.postJson(
            PAYMENTS_CONFIRM,
            json.encodeToString(ConfirmRentPaymentRequest.serializer(), request),
            RentPaymentDto.serializer(),
        )

    /** §7.4 GET api/v1/payments?page=&size= —— 本人缴费流水；该接口没有 order 过滤参数，页面按 order_id 回连。 */
    suspend fun payments(page: Int = 1, size: Int = 50): ApiResult<List<RentPaymentDto>> =
        when (val result = api.pageJson(
            PAYMENTS,
            mapOf("page" to page.toString(), "size" to size.toString()),
            RentPaymentDto.serializer(),
        )) {
            is ApiResult.Ok -> ApiResult.Ok(result.data.items)
            is ApiResult.Err -> result
            is ApiResult.Net -> result
        }

    /** §6.1 先上传回单照片换 file_id；照片字段后端只收 file_id。 */
    suspend fun uploadReceipts(paths: List<String>): ApiResult<List<String>> =
        PhotoUpload.uploadAll(api, paths, BIZ_TYPE)

    /** §6.2 换 300 秒下载地址 → §6.3 取二进制；凭证影像缺失时返回 Err 由页面如实提示。 */
    suspend fun receiptBytes(fileId: String): ApiResult<ByteArray> {
        val url = when (val result = api.fileUrl(fileId)) {
            is ApiResult.Ok -> result.data.url
            is ApiResult.Err -> return result
            is ApiResult.Net -> return result
        }
        if (url.isBlank()) return ApiResult.Err(40401, "后端未返回凭证影像下载地址")
        return api.download(url)
    }

    private companion object {
        const val PLANS = "api/v1/rent/plans"
        const val PAYMENTS_CONFIRM = "api/v1/payments/confirm"
        const val PAYMENTS = "api/v1/payments"
        const val BIZ_TYPE = "rent_payment"
    }
}
