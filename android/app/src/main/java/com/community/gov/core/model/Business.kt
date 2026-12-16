package com.community.gov.core.model

// 说明：字段名与状态机在拿到后端 Swagger 后统一替换，当前仅用于页面骨架与演示数据

data class CollectionItem(
    val id: String,
    val title: String,
    val itemCode: String,
    val category: String,
    val amountText: String,
    val payeeName: String,
    val note: String,
)

data class ReceiptRecord(
    val id: String,
    val itemTitle: String,
    val payerName: String,
    val amount: Double,
    val method: String,
    val timeText: String,
    val status: String,
)

data class ReceiptSummary(
    val todayCount: Int,
    val todayAmount: Double,
    val monthCount: Int,
    val monthAmount: Double,
)

enum class BillStatus(val label: String) {
    PENDING("待确认"),
    CONFIRMED("待缴费"),
    PAID("已缴费"),
    OVERDUE("逾期"),
}

data class UtilityBill(
    val id: String,
    val period: String,
    val household: String,
    val address: String,
    val lastReading: Double,
    val currentReading: Double,
    val usage: Double,
    val amount: Double,
    val status: BillStatus,
    val dueText: String,
    val confirmedBy: String? = null,
    /** 计量单位（吨 / 度），由账单 biz_type 推导；样例数据都是水费。 */
    val unit: String = "吨",
    /** 后端账单快照单价（分/单位），0 表示后端没给（样例数据走 UNIT_PRICE）。 */
    val unitPriceFen: Long = 0L,
    /** 后端账单快照固定费（分），0 表示无固定费或后端没给。 */
    val fixedFeeFen: Long = 0L,
)

data class MeterReadingDraft(
    val household: String,
    val address: String,
    val lastReading: Double,
    val currentReading: Double,
    val photos: Int,
    val timeText: String,
    /** 计量单位（吨 / 度），来自表计档案；样例数据都是水表。 */
    val unit: String = "吨",
    /** UTILITY_WATER / UTILITY_ELECTRIC，抄表页据此取后端单价。 */
    val bizType: String = "UTILITY_WATER",
)

/** 抄表页「历史读数参考」用的一行：账期 + 当期读数 + 抄表时间。 */
data class ReadingHistory(
    val periodNo: String,
    val currentReading: Double,
    val readAt: String,
)

data class PaymentRecord(
    val id: String,
    val title: String,
    val amount: Double,
    val timeText: String,
    val mode: String,
    val voucherNo: String,
)

enum class RentStatus(val label: String) {
    TO_PAY("待缴费"),
    SUBMITTED("已登记待确认"),
    PAID("已确认"),
}

data class RentOrder(
    val id: String,
    val contractNo: String,
    val tenantName: String,
    val shopName: String,
    val period: String,
    val amount: Double,
    val status: RentStatus,
    val dueText: String,
    val areaSqm: Double,
)

enum class InspectionCategory(val label: String, val cycle: String) {
    SELF_BUILD_DAILY("自建房商户日常巡查", "日常"),
    BUILDING_PERIODIC("综合楼定期巡查", "1-3 个月"),
    LICENSE_INSTANT("经营许可类即时巡查", "即时"),
    FIRE_ARCHIVE("火警专档", "专项"),
}

enum class HazardLevel(val label: String) {
    LOW("一般"),
    MEDIUM("中"),
    HIGH("重大"),
}

data class Hazard(
    val id: String,
    val type: String,
    val level: HazardLevel,
    val description: String,
    val suggestion: String,
    val aiSuggestedLevel: HazardLevel? = null,
)

enum class InspectionStatus(val label: String) {
    DRAFT("草稿"),
    SUBMITTED("已提交"),
    RECTIFIED("已整改"),
}

data class InspectionRecord(
    val id: String,
    val category: InspectionCategory,
    val area: String,
    val place: String,
    val timeText: String,
    val summary: String,
    val photoCount: Int,
    val status: InspectionStatus,
    val hazards: List<Hazard>,
)

enum class ShiftType(val label: String) {
    ON_DUTY("上岗签到"),
    OFF_DUTY("下岗签退"),
}

data class ShiftRecord(
    val id: String,
    val type: ShiftType,
    val timeText: String,
    val area: String,
    val locationText: String,
)

data class PatrolLog(
    val id: String,
    val area: String,
    val timeText: String,
    val description: String,
    val abnormal: Boolean,
    val abnormalNote: String?,
    val photoCount: Int,
)

data class KnowledgeSource(
    val id: String,
    val title: String,
    val snippet: String,
    val updatedText: String,
)

enum class ChatRole { USER, AGENT }

data class ChatMessage(
    val id: String,
    val role: ChatRole,
    val text: String,
    val sources: List<KnowledgeSource> = emptyList(),
    val timeText: String = "",
    /** 后端 message_id（点踩/点赞要用），样例答复为空。 */
    val messageId: String = "",
    /** 检索置信度 0..1；样例答复为 null，界面不显示。 */
    val confidence: Double? = null,
    /** 知识库没有命中：后端不猜答案，界面提示转人工。 */
    val noAnswer: Boolean = false,
    val intent: String = "",
    /** 后端给的追问建议。 */
    val related: List<String> = emptyList(),
    /** 本人反馈：true 有帮助 / false 没帮助 / null 未反馈。 */
    val helpful: Boolean? = null,
)

/** POST /agent/patrol/suggest 的建议结果（接口清单 v1.8 §16.2）。 */
data class HazardSuggestion(
    val id: String,
    val hazardType: String?,
    val hazardLevel: String?,
    val confidence: Double,
    val advice: String,
    val hits: List<String> = emptyList(),
    val alternatives: List<String> = emptyList(),
    val disclaimer: String = "",
    /** 后端记录的反馈状态：PENDING / ACCEPTED / MODIFIED / REJECTED。 */
    val decision: String = "PENDING",
)

/** GET /collection/items/{item_id}/qr-card 的收款码卡片要素（接口清单第 3 版 §7.6）。二维码图仍由前端本地渲染。 */
data class CollectionQrCard(
    val itemId: String,
    val itemCode: String,
    val itemName: String,
    val category: String,
    val areaId: String,
    val amountText: String,
    val accountName: String,
    val accountHolder: String,
    val accountNoTail: String,
    /** GENERATED（码已可用）/ PENDING（后端尚未放行）。 */
    val qrStatus: String,
    val collectorName: String,
    val todayCount: Int,
    val todayAmountText: String,
)

/** GET /utility/reconciliation 的摘要（接口清单第 3 版 §8.6）。 */
data class ReconSummary(
    val checkedCount: Int = 0,
    val issueCount: Int = 0,
    val highCount: Int = 0,
    val mediumCount: Int = 0,
    val lowCount: Int = 0,
)

/** 对账异常一条：账单 / 订单 / 流水三方不一致的具体原因与处置建议。 */
data class ReconIssue(
    val issueType: String,
    val severity: String,
    val billNo: String,
    val orderNo: String,
    val paymentNo: String,
    val period: String,
    val bizType: String,
    val payerRef: String,
    val billAmountText: String,
    val paidText: String,
    val description: String,
    val suggestion: String,
)

data class ReconResult(
    val summary: ReconSummary,
    val issues: List<ReconIssue>,
)

