package com.community.gov.core.network.utility

import com.community.gov.core.network.ApiClient
import com.community.gov.core.network.ApiResult
import com.community.gov.core.network.PageDto
import com.community.gov.core.network.PhotoUpload
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement

/** 后端读数/用量有的给数字（25）、有的给字符串（"25.0"），统一容错解析。 */
object FlexibleDoubleSerializer : KSerializer<Double> {
    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("com.community.gov.core.network.utility.FlexibleDouble", PrimitiveKind.DOUBLE)

    override fun deserialize(decoder: Decoder): Double {
        val jsonDecoder = decoder as? JsonDecoder ?: return decoder.decodeDouble()
        val raw = (jsonDecoder.decodeJsonElement() as? JsonPrimitive)?.content
        return raw?.toDoubleOrNull() ?: 0.0
    }

    override fun serialize(encoder: Encoder, value: Double) = encoder.encodeDouble(value)
}

// ---------- 表计档案（§8.2） ----------

@Serializable
data class UtilityMeterDto(
    val id: String = "",
    @SerialName("meter_no") val meterNo: String = "",
    @SerialName("biz_type") val bizType: String = "",
    @SerialName("area_id") val areaId: String? = null,
    @SerialName("group_id") val groupId: String? = null,
    @SerialName("resident_user_id") val residentUserId: String? = null,
    @SerialName("holder_name") val holderName: String = "",
    @SerialName("payer_ref") val payerRef: String = "",
    @SerialName("initial_reading")
    @Serializable(with = FlexibleDoubleSerializer::class)
    val initialReading: Double = 0.0,
    val unit: String = "",
    val status: String = "",
    @SerialName("install_date") val installDate: String? = null,
    val remark: String = "",
)

// ---------- 抄表记录（§8.3） ----------

@Serializable
data class UtilityReadingDto(
    val id: String = "",
    @SerialName("meter_id") val meterId: String = "",
    @SerialName("meter_no") val meterNo: String? = null,
    @SerialName("period_no") val periodNo: String = "",
    @SerialName("previous_reading")
    @Serializable(with = FlexibleDoubleSerializer::class)
    val previousReading: Double = 0.0,
    @SerialName("current_reading")
    @Serializable(with = FlexibleDoubleSerializer::class)
    val currentReading: Double = 0.0,
    @SerialName("usage_value")
    @Serializable(with = FlexibleDoubleSerializer::class)
    val usageValue: Double = 0.0,
    @SerialName("read_at") val readAt: String? = null,
    @SerialName("photo_file_id") val photoFileId: String? = null,
    val status: String = "",
    val remark: String = "",
)

/** §8.3 抄表上报请求体。photo_file_id 为单张照片的 file_id（先走文件上传）。 */
@Serializable
data class SubmitReadingRequest(
    @SerialName("meter_id") val meterId: String,
    @SerialName("period_no") val periodNo: String,
    @SerialName("current_reading") val currentReading: Double,
    @SerialName("read_at") val readAt: String,
    @SerialName("photo_file_id") val photoFileId: String? = null,
    val remark: String = "",
)

// ---------- 账单（§8.4） ----------

@Serializable
data class UtilityBillDto(
    val id: String = "",
    @SerialName("bill_no") val billNo: String = "",
    @SerialName("biz_type") val bizType: String = "",
    @SerialName("period_no") val periodNo: String = "",
    @SerialName("payer_user_id") val payerUserId: String? = null,
    @SerialName("payer_name") val payerName: String = "",
    @SerialName("payer_ref") val payerRef: String = "",
    @SerialName("area_id") val areaId: String? = null,
    @SerialName("group_id") val groupId: String? = null,
    @SerialName("meter_id") val meterId: String = "",
    @SerialName("meter_no") val meterNo: String = "",
    @SerialName("usage_value")
    @Serializable(with = FlexibleDoubleSerializer::class)
    val usageValue: Double = 0.0,
    @SerialName("unit_price_fen") val unitPriceFen: Long = 0L,
    @SerialName("fixed_fee_fen") val fixedFeeFen: Long = 0L,
    @SerialName("amount_fen") val amountFen: Long = 0L,
    val status: String = "",
    @SerialName("due_date") val dueDate: String = "",
    @SerialName("order_id") val orderId: String? = null,
    @SerialName("order_no") val orderNo: String? = null,
    @SerialName("order_status") val orderStatus: String? = null,
)

@Serializable
data class GenerateBillsRequest(
    @SerialName("period_no") val periodNo: String? = null,
    @SerialName("biz_type") val bizType: String? = null,
    @SerialName("area_id") val areaId: String? = null,
    @SerialName("group_id") val groupId: String? = null,
    @SerialName("due_date") val dueDate: String? = null,
)

@Serializable
data class SkippedBillDto(
    @SerialName("reading_id") val readingId: String = "",
    @SerialName("meter_no") val meterNo: String = "",
    val reason: String = "",
)

/** §8.4 生成账单返回：{period_no, created, skipped:[{reading_id,meter_no,reason}]}。 */
@Serializable
data class GenerateBillsResultDto(
    @SerialName("period_no") val periodNo: String = "",
    val created: Int = 0,
    val skipped: List<SkippedBillDto> = emptyList(),
)

// ---------- 缴费（§7.3 / §8.5） ----------

/** §8.5 居民缴水电费：传 order_id（不是 bill_id），金额单位为分。后端没有 pay_mode 字段。 */
@Serializable
data class ConfirmPaymentRequest(
    @SerialName("order_id") val orderId: String,
    @SerialName("amount_fen") val amountFen: Long,
    @SerialName("payer_name") val payerName: String? = null,
    @SerialName("payer_ref") val payerRef: String? = null,
    @SerialName("paid_at") val paidAt: String? = null,
    val remark: String = "",
)

@Serializable
data class UtilityPaymentDto(
    val id: String = "",
    @SerialName("payment_no") val paymentNo: String = "",
    @SerialName("biz_type") val bizType: String = "",
    val channel: String = "",
    @SerialName("item_name") val itemName: String = "",
    @SerialName("amount_fen") val amountFen: Long = 0L,
    @SerialName("payer_name") val payerName: String = "",
    @SerialName("payer_ref") val payerRef: String = "",
    @SerialName("paid_at") val paidAt: String? = null,
    val remark: String = "",
    @SerialName("created_at") val createdAt: String? = null,
)

// ---------- 对账（第 3 版 §8.6） ----------

/** §8.6 对账汇总：后端实时计算，不落库。 */
@Serializable
data class ReconSummaryDto(
    @SerialName("checked_count") val checkedCount: Int = 0,
    @SerialName("issue_count") val issueCount: Int = 0,
    @SerialName("high_count") val highCount: Int = 0,
    @SerialName("medium_count") val mediumCount: Int = 0,
    @SerialName("low_count") val lowCount: Int = 0,
    @SerialName("rule_counts") val ruleCounts: Map<String, Int> = emptyMap(),
)

/** §8.6 单条对账异常（issue_type / severity 保留后端码值，中文文案在映射层给）。 */
@Serializable
data class ReconIssueDto(
    @SerialName("issue_type") val issueType: String = "",
    val severity: String = "",
    @SerialName("bill_id") val billId: String = "",
    @SerialName("bill_no") val billNo: String = "",
    @SerialName("order_id") val orderId: String = "",
    @SerialName("order_no") val orderNo: String = "",
    @SerialName("payment_no") val paymentNo: String = "",
    @SerialName("period_no") val periodNo: String = "",
    @SerialName("biz_type") val bizType: String = "",
    @SerialName("group_id") val groupId: String = "",
    @SerialName("area_id") val areaId: String = "",
    @SerialName("payer_ref") val payerRef: String = "",
    @SerialName("bill_amount_fen") val billAmountFen: Long = 0L,
    @SerialName("paid_fen") val paidFen: Long = 0L,
    val description: String = "",
    val suggestion: String = "",
    @SerialName("created_at") val createdAt: String? = null,
)

/** §8.6 GET api/v1/utility/reconciliation 的 data。 */
@Serializable
data class ReconciliationDto(
    val summary: ReconSummaryDto = ReconSummaryDto(),
    val items: List<ReconIssueDto> = emptyList(),
    val total: Int = 0,
    val page: Int = 1,
    @SerialName("size") val size: Int = 20,
)

/** §8.5 线下代登记缴费：显式 channel=OFFLINE_REGISTER，可附缴费凭证 file_id。 */
@Serializable
data class OfflineRegisterRequest(
    @SerialName("order_id") val orderId: String,
    @SerialName("amount_fen") val amountFen: Long,
    val channel: String = "OFFLINE_REGISTER",
    @SerialName("payer_name") val payerName: String? = null,
    @SerialName("receipt_file_id") val receiptFileId: String? = null,
    @SerialName("paid_at") val paidAt: String? = null,
    val remark: String = "",
)

/**
 * 水电费接口（v1.6 §8 表计/抄表/账单/统计 + §7.3 缴费确认 + 第 3 版 §8.6 对账）。
 * 写接口由 RemoteUtilityRepository 调用；本地样例模式仍走 Fake 实现。
 */
// ---------- 单价（§8.x /utility/prices） ----------

@Serializable
data class UtilityPriceDto(
    val id: String = "",
    @SerialName("biz_type") val bizType: String = "",
    @SerialName("area_id") val areaId: String? = null,
    @SerialName("unit_price_fen") val unitPriceFen: Long = 0L,
    @SerialName("fixed_fee_fen") val fixedFeeFen: Long = 0L,
    @SerialName("effective_from") val effectiveFrom: String = "",
    val status: String = "",
)

class UtilityApi(private val api: ApiClient) {

    /** §8.2 GET api/v1/utility/meters —— 表计档案（列表可能直接是数组，也可能是分页信封）。 */
    suspend fun meters(
        keyword: String? = null,
        areaId: String? = null,
        groupId: String? = null,
        status: String? = ENABLED,
    ): ApiResult<List<UtilityMeterDto>> = getList(
        METERS,
        buildMap {
            if (!keyword.isNullOrBlank()) put("keyword", keyword)
            if (!areaId.isNullOrBlank()) put("area_id", areaId)
            if (!groupId.isNullOrBlank()) put("group_id", groupId)
            if (!status.isNullOrBlank()) put("status", status)
        },
        UtilityMeterDto.serializer(),
    )

    /** GET api/v1/utility/prices —— 水电单价（分），抄表页预估金额按 biz_type 取用。 */
    suspend fun prices(
        bizType: String? = null,
        status: String? = ENABLED,
    ): ApiResult<List<UtilityPriceDto>> = getList(
        PRICES,
        buildMap {
            if (!bizType.isNullOrBlank()) put("biz_type", bizType)
            if (!status.isNullOrBlank()) put("status", status)
        },
        UtilityPriceDto.serializer(),
    )

    /** §8.3 GET api/v1/utility/readings —— 抄表记录，可按账期/表计过滤。 */
    suspend fun readings(
        meterId: String? = null,
        periodNo: String? = null,
        areaId: String? = null,
        groupId: String? = null,
        status: String? = null,
    ): ApiResult<List<UtilityReadingDto>> = getList(
        READINGS,
        buildMap {
            if (!meterId.isNullOrBlank()) put("meter_id", meterId)
            if (!periodNo.isNullOrBlank()) put("period_no", periodNo)
            if (!areaId.isNullOrBlank()) put("area_id", areaId)
            if (!groupId.isNullOrBlank()) put("group_id", groupId)
            if (!status.isNullOrBlank()) put("status", status)
        },
        UtilityReadingDto.serializer(),
    )

    /** §8.3 POST api/v1/utility/readings —— 抄表提交（同表计同账期重复返回 40904）。 */
    suspend fun submitReading(request: SubmitReadingRequest): ApiResult<UtilityReadingDto> =
        api.postJson(
            READINGS,
            json.encodeToString(SubmitReadingRequest.serializer(), request),
            UtilityReadingDto.serializer(),
        )

    /** §8.4 GET api/v1/utility/bills —— 账单分页（居民只返回本人账单）。 */
    suspend fun bills(
        periodNo: String? = null,
        status: String? = null,
        bizType: String? = null,
        areaId: String? = null,
        groupId: String? = null,
        keyword: String? = null,
        page: Int = 1,
        size: Int = 100,
    ): ApiResult<PageDto<UtilityBillDto>> = api.pageJson(
        BILLS,
        buildMap {
            put("page", page.toString())
            put("size", size.toString())
            if (!periodNo.isNullOrBlank()) put("period_no", periodNo)
            if (!status.isNullOrBlank()) put("status", status)
            if (!bizType.isNullOrBlank()) put("biz_type", bizType)
            if (!areaId.isNullOrBlank()) put("area_id", areaId)
            if (!groupId.isNullOrBlank()) put("group_id", groupId)
            if (!keyword.isNullOrBlank()) put("keyword", keyword)
        },
        UtilityBillDto.serializer(),
    )

    /** §8.4 GET api/v1/utility/bills/{bill_id} —— 账单详情，含 order_id / order_no / order_status。 */
    suspend fun bill(billId: String): ApiResult<UtilityBillDto> =
        api.getJson(BILLS + "/" + billId, serializer = UtilityBillDto.serializer())

    /** §8.4 POST api/v1/utility/bills/{bill_id}/confirm —— 仅 PENDING_CONFIRM 可确认，重复返回 42201。 */
    suspend fun confirmBill(billId: String): ApiResult<UtilityBillDto> =
        api.postJson(BILLS + "/" + billId + "/confirm", "{}", UtilityBillDto.serializer())

    /** §8.4 POST api/v1/utility/bills/generate —— 生成账期账单，返回 created 与 skipped。 */
    suspend fun generateBills(request: GenerateBillsRequest): ApiResult<GenerateBillsResultDto> =
        api.postJson(
            BILLS_GENERATE,
            json.encodeToString(GenerateBillsRequest.serializer(), request),
            GenerateBillsResultDto.serializer(),
        )

    /** §8.5 POST api/v1/payments/confirm —— 居民缴水电费（order_id + amount_fen，带 Idempotency-Key）。 */
    suspend fun confirmPayment(request: ConfirmPaymentRequest): ApiResult<UtilityPaymentDto> =
        api.postJson(
            PAYMENTS_CONFIRM,
            json.encodeToString(ConfirmPaymentRequest.serializer(), request),
            UtilityPaymentDto.serializer(),
        )

    /** §7.4 GET api/v1/payments —— 缴费流水分页（居民只看本人）。 */
    suspend fun payments(page: Int = 1, size: Int = 50): ApiResult<PageDto<UtilityPaymentDto>> =
        api.pageJson(
            PAYMENTS,
            mapOf("page" to page.toString(), "size" to size.toString()),
            UtilityPaymentDto.serializer(),
        )

    /**
     * 第 3 版 §8.6 GET api/v1/utility/reconciliation —— 账单/订单/流水三方对账。
     * 参数：period_no / biz_type / severity(HIGH|MEDIUM|LOW) / page / size（默认 1/20）。
     */
    suspend fun reconciliation(
        period: String? = null,
        bizType: String? = null,
        severity: String? = null,
        page: Int = 1,
        size: Int = 20,
    ): ApiResult<ReconciliationDto> = api.getJson(
        RECONCILIATION,
        mapOf(
            "period_no" to period,
            "biz_type" to bizType,
            "severity" to severity,
            "page" to page.toString(),
            "size" to size.toString(),
        ),
        ReconciliationDto.serializer(),
    )

    /** 第 3 版 §8.5 POST api/v1/payments/confirm —— 小组会计线下代登记缴费（order_id + OFFLINE_REGISTER）。 */
    suspend fun registerOfflinePayment(request: OfflineRegisterRequest): ApiResult<UtilityPaymentDto> =
        api.postJson(
            PAYMENTS_CONFIRM,
            json.encodeToString(OfflineRegisterRequest.serializer(), request),
            UtilityPaymentDto.serializer(),
        )

    /** 单张照片先上传拿 file_id（抄表现场照 / 缴费凭证）。 */
    suspend fun uploadPhoto(path: String, bizType: String = PHOTO_READING): ApiResult<String> =
        PhotoUpload.upload(api, path, bizType)

    private val json get() = api.encoder

    /**
     * 契约里 §8.2 / §8.3 的列表没写分页参数，实际返回可能是裸数组，也可能是 {items:[]}。
     * 这里统一按 data 的 JSON 形态解析，两种都给对。
     */
    private suspend fun <T> getList(
        path: String,
        query: Map<String, String?>,
        itemSerializer: KSerializer<T>,
    ): ApiResult<List<T>> = when (val result = api.getJson(path, query, JsonElement.serializer())) {
        is ApiResult.Ok -> decodeItems(result.data, itemSerializer)
        is ApiResult.Err -> result
        is ApiResult.Net -> result
    }

    private fun <T> decodeItems(element: JsonElement, itemSerializer: KSerializer<T>): ApiResult<List<T>> {
        val array = when (element) {
            is JsonArray -> element
            is JsonObject -> element["items"] as? JsonArray ?: JsonArray(emptyList())
            else -> JsonArray(emptyList())
        }
        return runCatching { array.map { json.decodeFromJsonElement(itemSerializer, it) } }
            .fold(
                onSuccess = { ApiResult.Ok(it) },
                onFailure = { ApiResult.Err(PARSE_ERROR, "解析接口返回失败：" + (it.message ?: "")) },
            )
    }

    companion object {
        const val METERS = "api/v1/utility/meters"
        const val READINGS = "api/v1/utility/readings"
        const val PRICES = "api/v1/utility/prices"
        const val BILLS = "api/v1/utility/bills"
        const val BILLS_GENERATE = "api/v1/utility/bills/generate"
        const val PAYMENTS = "api/v1/payments"
        const val PAYMENTS_CONFIRM = "api/v1/payments/confirm"
        const val RECONCILIATION = "api/v1/utility/reconciliation"
        const val CHANNEL_OFFLINE = "OFFLINE_REGISTER"
        const val PHOTO_READING = "meter"
        const val PHOTO_VOUCHER = "payment"
        private const val ENABLED = "ENABLED"
        private const val PARSE_ERROR = 50000
    }
}
