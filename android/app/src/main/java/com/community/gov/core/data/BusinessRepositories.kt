package com.community.gov.core.data

import com.community.gov.core.model.AgentTodo
import com.community.gov.core.model.ChatMessage
import com.community.gov.core.model.ChatRole
import com.community.gov.core.model.CollectionItem
import com.community.gov.core.model.CollectionQrCard
import com.community.gov.core.model.HazardLevel
import com.community.gov.core.model.HazardSuggestion
import com.community.gov.core.model.InspectionCategory
import com.community.gov.core.model.InspectionRecord
import com.community.gov.core.model.KnowledgeSource
import com.community.gov.core.model.MeterReadingDraft
import com.community.gov.core.model.PatrolLog
import com.community.gov.core.model.PaymentRecord
import com.community.gov.core.model.ReadingHistory
import com.community.gov.core.model.ReconResult
import com.community.gov.core.model.ReconSummary
import com.community.gov.core.model.ReceiptRecord
import com.community.gov.core.model.ReceiptSummary
import com.community.gov.core.model.RentOrder
import com.community.gov.core.model.ShiftRecord
import com.community.gov.core.model.TeamIncident
import com.community.gov.core.model.TeamPoint
import com.community.gov.core.model.UtilityBill
import com.community.gov.core.network.ApiResult

/**
 * 业务数据层契约：同步读缓存 + 可观察的 Loadable 状态。
 * 页面读 xxxState.data 参与重组，失败读 xxxState.error，首次加载读 isInitialLoading。
 * 离线样例（Fake*）的 Loadable 没有 loader，reload() 是空操作。
 */
interface CollectionRepository {
    fun items(): List<CollectionItem>
    fun receipts(): List<ReceiptRecord>
    fun summary(): ReceiptSummary
    val itemsState: Loadable<List<CollectionItem>>
    val receiptsState: Loadable<List<ReceiptRecord>>
    val summaryState: Loadable<ReceiptSummary>
    fun reload()

    /** A1/A2 确认收款（POST /payments/confirm，amountCents 为整数分）。返回后端 payment_no。 */
    suspend fun createReceipt(
        itemId: String,
        amountCents: Long,
        payerName: String,
        payerRef: String = "",
        payerPhone: String = "",
        paidAt: String? = null,
        remark: String = "",
    ): ApiResult<String>

    /**
     * A2 收款码卡片要素（GET /collection/items/{id}/qr-card，第 3 版 §7.6）。
     * 后端只给要素不给图片：二维码图仍由本地 QrEncoder 编码 item_code。
     */
    suspend fun qrCard(itemId: String): ApiResult<CollectionQrCard>
}

interface UtilityRepository {
    fun bills(): List<UtilityBill>
    fun bill(id: String): UtilityBill?
    fun readings(): List<MeterReadingDraft>
    fun payments(): List<PaymentRecord>
    val billsState: Loadable<List<UtilityBill>>
    val readingsState: Loadable<List<MeterReadingDraft>>
    val paymentsState: Loadable<List<PaymentRecord>>

    /**
     * 全部启用表计（含本期已抄的户），供抄表员「主动抄表」时手动选表；
     * 与 [readingsState]（本期待抄工单）的区别只在于是否剔除已抄户。
     */
    val allMetersState: Loadable<List<MeterReadingDraft>> get() = readingsState

    /** 后端单价（元/单位），按 UTILITY_WATER / UTILITY_ELECTRIC 取；拿不到返回 null，页面回落到样例单价。 */
    fun unitPrice(bizType: String): Double? = null

    /** 某户（表计户号）最近几期历史读数，按账期倒序；没有历史时返回空。 */
    fun history(household: String, limit: Int = 3): List<ReadingHistory> = emptyList()

    fun reload()

    /** B2 抄表提交。household 是界面上的户名（如 "3 组 12 号"），远端实现内部换成 household_id。返回记录号。 */
    suspend fun submitReading(
        household: String,
        currentReading: Double,
        photos: List<String>,
        remark: String = "",
    ): ApiResult<String>

    /** B4 按账期生成账单，返回生成户数。 */
    suspend fun generateBills(period: String? = null): ApiResult<Int>

    /** B6 小组会计确认账单（待确认 -> 待缴费）。 */
    suspend fun confirmBill(billId: String): ApiResult<Unit>

    /** B7 推送账单站内提醒。 */
    suspend fun pushBill(billId: String): ApiResult<Unit>

    /** B9 居民缴费登记，返回缴费单号。amountCents 为整数分。 */
    suspend fun createPayment(
        billId: String,
        amountCents: Long,
        payMode: String,
        paidAt: String? = null,
        voucherFiles: List<String> = emptyList(),
    ): ApiResult<String>

    /**
     * 账单自动对账（GET /utility/reconciliation，第 3 版 §8.6，需 utility:summary:read）。
     * period 为账期 YYYY-MM，severity 为 HIGH / MEDIUM / LOW，均可空。
     */
    suspend fun reconciliation(period: String? = null, severity: String? = null): ApiResult<ReconResult>

    /**
     * 小组会计线下代登记缴费（§8.5 线下登记，需 utility:bill:confirm，channel=OFFLINE_REGISTER）。
     * 传的是账单对应的 order_id；返回后端缴费单号。
     */
    suspend fun registerOfflinePayment(
        billId: String,
        amountCents: Long,
        payerName: String,
        payMode: String = "银行转账",
        receiptFileId: String? = null,
        paidAt: String? = null,
        remark: String = "",
    ): ApiResult<String>
}

interface RentRepository {
    fun orders(): List<RentOrder>
    fun order(id: String): RentOrder?
    fun payments(): List<PaymentRecord>
    val ordersState: Loadable<List<RentOrder>>
    val paymentsState: Loadable<List<PaymentRecord>>
    fun reload()

    /** C3 承租方缴费登记，返回缴费单号。amountCents 为整数分。 */
    suspend fun submitPayment(
        orderId: String,
        amountCents: Long,
        payMode: String,
        bankSerial: String = "",
        paidAt: String? = null,
        voucherFiles: List<String> = emptyList(),
    ): ApiResult<String>
}

interface InspectionRepository {
    fun records(): List<InspectionRecord>
    fun record(id: String): InspectionRecord?
    val recordsState: Loadable<List<InspectionRecord>>
    fun reload()

    /** D3/D4 提交巡查记录（新建），返回记录 id。 */
    suspend fun createRecord(
        category: InspectionCategory,
        area: String,
        place: String,
        summary: String,
        photos: List<String>,
        capturedAt: String? = null,
    ): ApiResult<String>

    /** 已有记录的修改（地点/描述/照片）。 */
    suspend fun updateRecord(
        recordId: String,
        place: String,
        summary: String,
        photos: List<String>,
    ): ApiResult<Unit>

    /** D5 隐患入库，返回该记录累计隐患数。 */
    suspend fun registerHazard(
        recordId: String,
        type: String,
        level: HazardLevel,
        description: String,
        photos: List<String>,
        aiSuggestedLevel: HazardLevel? = null,
        finalLevel: HazardLevel? = null,
    ): ApiResult<Int>
}

interface PatrolRepository {
    fun shifts(): List<ShiftRecord>
    fun logs(): List<PatrolLog>
    val shiftsState: Loadable<List<ShiftRecord>>
    val logsState: Loadable<List<PatrolLog>>
    /** 本片区启用点位（GET /team/points），签到必须选点位。 */
    val pointsState: Loadable<List<TeamPoint>>
    /** 本人异常上报（GET /team/incidents）。 */
    val incidentsState: Loadable<List<TeamIncident>>
    fun reload()

    /** E1 上岗签到：pointId 来自 pointsState。photoPath 为本地照片路径，实现方负责上传换 file_id。 */
    suspend fun checkIn(pointId: String, photoPath: String? = null, remark: String = ""): ApiResult<Unit>

    /** E4 下岗签退：后端自动匹配未签退记录。 */
    suspend fun checkOut(photoPath: String? = null, remark: String = ""): ApiResult<Unit>

    /** E2 异常上报，返回异常单号。 */
    suspend fun reportIncident(
        title: String,
        description: String,
        pointId: String? = null,
        photos: List<String> = emptyList(),
    ): ApiResult<String>
}

interface AgentRepository {
    fun seed(): List<ChatMessage>
    fun answer(question: String): ChatMessage
    fun knowledge(): List<KnowledgeSource>
    val knowledgeState: Loadable<List<KnowledgeSource>>
    /** 远端问答（带溯源）；离线样例在实现里直接包装 [answer]。 */
    suspend fun ask(question: String): ApiResult<ChatMessage>
    /** 按条目 id 取正文：深链或进程重启后索引为空时，溯源页靠它自取。 */
    suspend fun source(docId: String): ApiResult<KnowledgeSource>
    fun reload()

    /** §19.3 答复点赞/点踩，只能反馈本人会话里的消息。 */
    suspend fun feedback(messageId: String, helpful: Boolean): ApiResult<Unit> =
        ApiResult.Err(0, "本地样例模式没有可反馈的后端答复。")

    /** §15 我的业务待办；样例模式没有待办队列。 */
    suspend fun todos(): ApiResult<List<AgentTodo>> = ApiResult.Ok(emptyList())

    /** §15.5 待办详情：带 events[] 轨迹。 */
    suspend fun todo(id: String): ApiResult<AgentTodo> = ApiResult.Err(0, "本地样例模式没有待办轨迹。")

    /** §15.5 领取处理：PENDING → PROCESSING。 */
    suspend fun ackTodo(id: String): ApiResult<Unit> = ApiResult.Err(0, "本地样例模式不支持领取待办。")

    /** §16.2 隐患类型与等级建议。 */
    suspend fun suggestHazard(
        description: String,
        category: String?,
        patrolType: String?,
        photoIds: List<String>,
    ): ApiResult<HazardSuggestion> = ApiResult.Err(0, "本地样例模式不提供智能建议，切到真实后端后可用。")

    /** §16.3 反馈采纳/修改/拒绝；同一建议只能反馈一次。 */
    suspend fun hazardFeedback(
        suggestionId: String,
        decision: String,
        finalType: String? = null,
        finalLevel: String? = null,
    ): ApiResult<Unit> = ApiResult.Err(0, "本地样例模式不支持建议反馈。")
}

class FakeCollectionRepository : CollectionRepository {
    override val itemsState = Loadable(Fixtures.collectionItems)
    override val receiptsState = Loadable(Fixtures.receipts)
    override val summaryState = Loadable(Fixtures.receiptSummary)
    override fun items() = itemsState.data
    override fun receipts() = receiptsState.data
    override fun summary() = summaryState.data
    override fun reload() = Unit

    override suspend fun createReceipt(
        itemId: String,
        amountCents: Long,
        payerName: String,
        payerRef: String,
        payerPhone: String,
        paidAt: String?,
        remark: String,
    ): ApiResult<String> = ApiResult.Ok("SK-LOCAL-" + itemId)

    // 离线样例：卡片要素从样例事项推导，二维码状态恒为 GENERATED（本地码总能画）。
    override suspend fun qrCard(itemId: String): ApiResult<CollectionQrCard> {
        val item = itemsState.data.firstOrNull { it.id == itemId }
            ?: return ApiResult.Err(40401, "收款事项不存在或已停用")
        return ApiResult.Ok(
            CollectionQrCard(
                itemId = item.id,
                itemCode = item.itemCode,
                itemName = item.title,
                category = item.category,
                areaId = "",
                amountText = item.amountText,
                accountName = item.payeeName,
                accountHolder = item.payeeName,
                accountNoTail = "",
                qrStatus = "GENERATED",
                collectorName = "",
                todayCount = summaryState.data.todayCount,
                todayAmountText = "¥" + summaryState.data.todayAmount,
            ),
        )
    }
}

class FakeUtilityRepository : UtilityRepository {
    override val billsState = Loadable(Fixtures.bills)
    override val readingsState = Loadable(
        listOf(
            MeterReadingDraft("3 组 12 号", "第3组 12 号 2 楼", 312.0, 328.0, 2, "今天 09:30"),
            MeterReadingDraft("3 组 15 号", "第3组 15 号 1 楼", 205.5, 214.0, 1, "今天 09:05"),
            MeterReadingDraft("3 组 18 号", "第3组 18 号 3 楼", 98.0, 121.5, 2, "昨天 16:20"),
        ),
    )
    override val paymentsState = Loadable(Fixtures.payments)
    override fun bills() = billsState.data
    override fun bill(id: String) = billsState.data.firstOrNull { it.id == id }
    override fun readings() = readingsState.data
    override fun payments() = paymentsState.data
    override fun reload() = Unit

    // 离线样例：写动作只回成功，不改样例数据（演示时页面用自己的本地状态给反馈）。
    override suspend fun submitReading(
        household: String,
        currentReading: Double,
        photos: List<String>,
        remark: String,
    ): ApiResult<String> = ApiResult.Ok("RD-" + household)

    override suspend fun generateBills(period: String?): ApiResult<Int> = ApiResult.Ok(0)

    override suspend fun confirmBill(billId: String): ApiResult<Unit> = ApiResult.Ok(Unit)

    override suspend fun pushBill(billId: String): ApiResult<Unit> = ApiResult.Ok(Unit)

    override suspend fun createPayment(
        billId: String,
        amountCents: Long,
        payMode: String,
        paidAt: String?,
        voucherFiles: List<String>,
    ): ApiResult<String> = ApiResult.Ok("JF-LOCAL-" + billId)

    // 离线样例：样例数据没有订单与流水台账，对账恒返回「已核对 0 条」。
    override suspend fun reconciliation(period: String?, severity: String?): ApiResult<ReconResult> =
        ApiResult.Ok(ReconResult(ReconSummary(), emptyList()))

    override suspend fun registerOfflinePayment(
        billId: String,
        amountCents: Long,
        payerName: String,
        payMode: String,
        receiptFileId: String?,
        paidAt: String?,
        remark: String,
    ): ApiResult<String> = ApiResult.Ok("SK-LOCAL-" + billId)
}

class FakeRentRepository : RentRepository {
    override val ordersState = Loadable(Fixtures.rentOrders)
    override val paymentsState = Loadable(Fixtures.rentPayments)
    override fun orders() = ordersState.data
    override fun order(id: String) = ordersState.data.firstOrNull { it.id == id }
    override fun payments() = paymentsState.data
    override fun reload() = Unit

    override suspend fun submitPayment(
        orderId: String,
        amountCents: Long,
        payMode: String,
        bankSerial: String,
        paidAt: String?,
        voucherFiles: List<String>,
    ): ApiResult<String> = ApiResult.Ok("ZJ-LOCAL-" + orderId)
}

class FakeInspectionRepository : InspectionRepository {
    override val recordsState = Loadable(Fixtures.inspections)
    override fun records() = recordsState.data
    override fun record(id: String) = recordsState.data.firstOrNull { it.id == id }
    override fun reload() = Unit

    override suspend fun createRecord(
        category: InspectionCategory,
        area: String,
        place: String,
        summary: String,
        photos: List<String>,
        capturedAt: String?,
    ): ApiResult<String> = ApiResult.Ok("IR-LOCAL")

    override suspend fun updateRecord(
        recordId: String,
        place: String,
        summary: String,
        photos: List<String>,
    ): ApiResult<Unit> = ApiResult.Ok(Unit)

    override suspend fun registerHazard(
        recordId: String,
        type: String,
        level: HazardLevel,
        description: String,
        photos: List<String>,
        aiSuggestedLevel: HazardLevel?,
        finalLevel: HazardLevel?,
    ): ApiResult<Int> = ApiResult.Ok(1)
}

class FakePatrolRepository : PatrolRepository {
    override val shiftsState = Loadable(Fixtures.shifts)
    override val logsState = Loadable(Fixtures.patrolLogs)
    override val pointsState = Loadable(
        listOf(
            TeamPoint("P-1", "东门岗亭", "一区"),
            TeamPoint("P-2", "中心广场", "二区"),
            TeamPoint("P-3", "沿街商铺北口", "三区"),
        ),
    )
    override val incidentsState = Loadable(emptyList<TeamIncident>())
    override fun shifts() = shiftsState.data
    override fun logs() = logsState.data
    override fun reload() = Unit

    override suspend fun checkIn(pointId: String, photoPath: String?, remark: String): ApiResult<Unit> =
        ApiResult.Ok(Unit)

    override suspend fun checkOut(photoPath: String?, remark: String): ApiResult<Unit> = ApiResult.Ok(Unit)

    override suspend fun reportIncident(
        title: String,
        description: String,
        pointId: String?,
        photos: List<String>,
    ): ApiResult<String> = ApiResult.Ok("LF-LOCAL")
}

class FakeAgentRepository : AgentRepository {
    override val knowledgeState = Loadable(Fixtures.knowledge)
    override fun seed() = Fixtures.chatSeed
    override fun knowledge() = knowledgeState.data
    override fun answer(question: String): ChatMessage {
        val source = Fixtures.knowledge.first()
        return ChatMessage(
            id = "M-" + System.currentTimeMillis(),
            role = ChatRole.AGENT,
            text = "（示例答复）按《" + source.title + "》" + source.snippet + " 具体口径以正式知识库条目为准。",
            sources = listOf(source),
            timeText = "刚刚",
        )
    }
    override suspend fun ask(question: String): ApiResult<ChatMessage> = ApiResult.Ok(answer(question))

    override suspend fun source(docId: String): ApiResult<KnowledgeSource> =
        Fixtures.knowledge.firstOrNull { it.id == docId }
            ?.let { ApiResult.Ok(it) }
            ?: ApiResult.Err(40401, "知识库条目不存在或已下架")

    override fun reload() = Unit
}
