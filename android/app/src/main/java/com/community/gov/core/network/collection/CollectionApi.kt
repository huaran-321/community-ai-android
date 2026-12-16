package com.community.gov.core.network.collection

import com.community.gov.core.network.ApiClient
import com.community.gov.core.network.ApiResult
import com.community.gov.core.network.map
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** GET /api/v1/collection/items 的条目（接口清单 v1.6 §7.2）。金额字段为整数分。 */
@Serializable
data class CollectionItemDto(
    val id: String = "",
    val code: String = "",
    val name: String = "",
    val category: String = "OTHER",
    @SerialName("area_id") val areaId: String = "",
    @SerialName("account_id") val accountId: String = "",
    @SerialName("account_name") val accountName: String = "",
    @SerialName("default_amount_fen") val defaultAmountFen: Long = 0,
    val status: String = "ENABLED",
    val description: String = "",
    val sort: Int = 0,
)

/** GET /api/v1/payments 的流水条目，也是 POST /api/v1/payments/confirm 的 201 响应体（§7.3/§7.4）。 */
@Serializable
data class PaymentDto(
    val id: String = "",
    @SerialName("payment_no") val paymentNo: String = "",
    @SerialName("biz_type") val bizType: String = "",
    val channel: String = "",
    @SerialName("item_id") val itemId: String = "",
    @SerialName("item_name") val itemName: String = "",
    @SerialName("area_id") val areaId: String = "",
    @SerialName("amount_fen") val amountFen: Long = 0,
    @SerialName("payer_name") val payerName: String = "",
    @SerialName("payer_phone") val payerPhone: String = "",
    @SerialName("payer_ref") val payerRef: String = "",
    @SerialName("collector_id") val collectorId: String = "",
    @SerialName("collector_name") val collectorName: String = "",
    @SerialName("paid_at") val paidAt: String? = null,
    val remark: String = "",
    @SerialName("created_at") val createdAt: String? = null,
)

/** GET /api/v1/payments/summary 的响应（§7.4）。 */
@Serializable
data class PaymentSummaryDto(
    @SerialName("total_amount_fen") val totalAmountFen: Long = 0,
    val count: Int = 0,
    @SerialName("group_by") val groupBy: String = "",
    val groups: List<PaymentSummaryGroupDto> = emptyList(),
)

@Serializable
data class PaymentSummaryGroupDto(
    val key: String = "",
    val name: String? = null,
    @SerialName("amount_fen") val amountFen: Long = 0,
    val count: Int = 0,
)

/** POST /api/v1/payments/confirm 请求体（§7.3）。可空字段为 null 时不发送。 */
@Serializable
data class ConfirmPaymentRequest(
    @SerialName("item_id") val itemId: String,
    @SerialName("amount_fen") val amountFen: Long,
    @SerialName("payer_name") val payerName: String,
    @SerialName("payer_ref") val payerRef: String? = null,
    @SerialName("payer_phone") val payerPhone: String? = null,
    @SerialName("paid_at") val paidAt: String? = null,
    val remark: String? = null,
)

/**
 * GET /api/v1/collection/items/{item_id}/qr-card 的要素（接口清单第 3 版 §7.6）。
 * 后端只下发要素，二维码图仍由本地 QrEncoder 编码事项 code 渲染。
 * 账户要素可能缺席，一律给默认值兜底。
 */
@Serializable
data class CollectionQrCardDto(
    @SerialName("item_id") val itemId: String = "",
    val code: String = "",
    val name: String = "",
    val category: String = "OTHER",
    @SerialName("area_id") val areaId: String = "",
    val status: String = "ENABLED",
    @SerialName("default_amount_fen") val defaultAmountFen: Long = 0,
    @SerialName("account_name") val accountName: String? = null,
    @SerialName("account_holder") val accountHolder: String? = null,
    @SerialName("account_no_tail") val accountNoTail: String? = null,
    /** GENERATED（事项与收款账户均启用）/ PENDING（否则）。 */
    @SerialName("qr_status") val qrStatus: String? = null,
    @SerialName("collector_name") val collectorName: String? = null,
    @SerialName("today_count") val todayCount: Int = 0,
    @SerialName("today_amount_fen") val todayAmountFen: Long = 0,
)

/**
 * A 统一收款接口（接口清单第 3 版 §7.2–§7.4、§7.6）。
 *
 * 收款码：第 3 版新增 qr-card 要素接口，但二维码图仍由本地 QrEncoder 编码事项 code 渲染，
 * 码里是事项编码，不是图片接口。
 */
class CollectionApi(private val api: ApiClient) {

    /** GET /api/v1/collection/items?page=&size=&status=ENABLED —— 只取已启用事项。 */
    suspend fun items(page: Int = 1, size: Int = 50): ApiResult<List<CollectionItemDto>> =
        api.pageJson(
            "api/v1/collection/items",
            mapOf(
                "page" to page.toString(),
                "size" to size.toString(),
                "status" to "ENABLED",
            ),
            CollectionItemDto.serializer(),
        ).map { it.items }

    /** GET /api/v1/payments?page=&size= —— 后端按当前登录收款人的数据范围过滤。 */
    suspend fun payments(page: Int = 1, size: Int = 50): ApiResult<List<PaymentDto>> =
        api.pageJson(
            "api/v1/payments",
            mapOf(
                "page" to page.toString(),
                "size" to size.toString(),
            ),
            PaymentDto.serializer(),
        ).map { it.items }

    /** GET /api/v1/payments/summary?group_by=&date_from=&date_to= —— 空日期由后端按当月处理。 */
    suspend fun summary(
        groupBy: String,
        dateFrom: String? = null,
        dateTo: String? = null,
    ): ApiResult<PaymentSummaryDto> =
        api.getJson(
            "api/v1/payments/summary",
            mapOf(
                "group_by" to groupBy,
                "date_from" to dateFrom,
                "date_to" to dateTo,
            ),
            PaymentSummaryDto.serializer(),
        )

    /**
     * POST /api/v1/payments/confirm —— 幂等键由 ApiClient 在 idempotent=true 时自动加 Idempotency-Key。
     * 成功返回 201，data 即写入的流水。
     */
    suspend fun confirmPayment(request: ConfirmPaymentRequest): ApiResult<PaymentDto> =
        api.postJson(
            "api/v1/payments/confirm",
            api.encoder.encodeToString(ConfirmPaymentRequest.serializer(), request),
            PaymentDto.serializer(),
        )

    /**
     * GET /api/v1/collection/items/{item_id}/qr-card —— 第 3 版新增的收款码要素（§7.6）。
     * 只下发账户尾号、码状态、今日收款等要素；二维码图仍由本地 QrEncoder 渲染。
     */
    suspend fun qrCard(itemId: String): ApiResult<CollectionQrCardDto> =
        api.getJson(
            "api/v1/collection/items/" + itemId + "/qr-card",
            emptyMap(),
            CollectionQrCardDto.serializer(),
        )
}
