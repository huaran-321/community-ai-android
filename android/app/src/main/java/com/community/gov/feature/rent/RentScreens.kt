package com.community.gov.feature.rent

import com.community.gov.ui.theme.RadiusCard

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.Receipt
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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.community.gov.app.AppContainer
import com.community.gov.core.data.remote.RemoteRentRepository
import com.community.gov.core.model.RentOrder
import com.community.gov.core.model.RentStatus
import com.community.gov.core.model.TodoTone
import com.community.gov.core.network.ApiResult
import com.community.gov.core.network.errorMessage
import com.community.gov.core.network.rent.RentPlanStatus
import com.community.gov.core.util.TimeText
import com.community.gov.ui.components.AmountText
import com.community.gov.ui.components.ChoiceChip
import com.community.gov.ui.components.DividerLine
import com.community.gov.ui.components.EmptyState
import com.community.gov.ui.components.FieldLabel
import com.community.gov.ui.components.GovTopBar
import com.community.gov.ui.components.InfoRow
import com.community.gov.ui.components.LoadableBlock
import com.community.gov.ui.components.SampleDataHint
import com.community.gov.ui.components.SectionCard
import com.community.gov.ui.components.SoftHint
import com.community.gov.ui.components.StatusChip
import com.community.gov.ui.theme.GovBlue
import com.community.gov.ui.theme.GovHeaderGradient
import com.community.gov.ui.theme.PageBackground
import com.community.gov.ui.theme.TextSecondary
import com.community.gov.ui.theme.TextTertiary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToLong

internal data class RentVoucherInfo(
    val voucherNo: String,
    val amount: Double,
    val dateText: String,
    val mode: String,
)

// 本地样例状态：真实接口接入后由后端计划状态机替代（见 RentRow.code）。
internal object RentStore {
    val statusOverride = mutableStateMapOf<String, RentStatus>()
    val submitted = mutableStateMapOf<String, RentVoucherInfo>()
    private val trail = mutableStateMapOf<String, List<String>>()

    fun statusOf(order: RentOrder): RentStatus = statusOverride[order.id] ?: order.status

    fun voucherOf(order: RentOrder): RentVoucherInfo {
        submitted[order.id]?.let { return it }
        val digits = order.id.filter { it.isDigit() }
        return RentVoucherInfo(
            voucherNo = "ZJ-" + order.period.replace("-", "") + "-" + digits,
            amount = order.amount,
            dateText = order.dueText,
            mode = "线下缴费 · 已登记",
        )
    }

    fun markSubmitted(order: RentOrder, info: RentVoucherInfo) {
        statusOverride[order.id] = RentStatus.SUBMITTED
        submitted[order.id] = info
        log(order.id, "本人 · 提交缴费登记 · " + nowText())
    }

    fun trailOf(orderId: String): List<String> = trail[orderId] ?: emptyList()

    /** 切换账号 / 登出时清空本地覆盖状态（进程级单例，否则会串到下一个人）。 */
    fun clear() {
        statusOverride.clear()
        submitted.clear()
        trail.clear()
    }

    fun log(orderId: String, text: String) {
        val old = trail[orderId] ?: emptyList()
        trail[orderId] = listOf(text) + old
    }
}

/** 缴费登记时上传的本地照片路径，仅作内存缓存供凭证页只读展示；没有照片时不展示任何影像。 */
internal object RentProofStore {
    private val paths = mutableStateMapOf<String, List<String>>()

    fun photosOf(orderId: String): List<String> = paths[orderId] ?: emptyList()

    fun put(orderId: String, photos: List<String>) {
        paths[orderId] = photos
    }

    fun clear() {
        paths.clear()
    }
}

internal fun nowText(): String = SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date())

/**
 * 列表、详情、缴费页共用的一行：本地样例只看域状态 [RentStatus]，
 * 真实模式以 §9.2 后端计划状态码为准（域模型只有三态，表达不了 CANCELLED/OVERDUE）。
 */
internal data class RentRow(
    val order: RentOrder,
    val status: RentStatus,
    val code: String?,
    val cents: Long,
) {
    val label: String get() = RentPlanStatus.label(code) ?: status.label
    val tone: TodoTone get() = rentTone(status, code)
    val payable: Boolean get() = if (code != null) RentPlanStatus.isPayable(code) else status == RentStatus.TO_PAY
    val pendingConfirm: Boolean get() = if (code != null) RentPlanStatus.isPendingConfirm(code) else status == RentStatus.SUBMITTED
    val paid: Boolean get() = if (code != null) RentPlanStatus.isPaid(code) else status == RentStatus.PAID
    val cancelled: Boolean get() = code != null && RentPlanStatus.isCancelled(code)
}

/** 状态色调：真实模式看后端码，本地样例看域状态。 */
internal fun rentTone(status: RentStatus, code: String?): TodoTone = when {
    code == null -> when (status) {
        RentStatus.TO_PAY -> TodoTone.DANGER
        RentStatus.SUBMITTED -> TodoTone.WARNING
        RentStatus.PAID -> TodoTone.INFO
    }
    RentPlanStatus.isPaid(code) || RentPlanStatus.isCancelled(code) -> TodoTone.INFO
    RentPlanStatus.isPayable(code) -> TodoTone.DANGER
    else -> TodoTone.WARNING
}

internal fun rentRowOf(order: RentOrder, remote: RemoteRentRepository?): RentRow {
    val status = if (remote != null) order.status else RentStore.statusOf(order)
    val cents = remote?.amountFenOf(order.id) ?: (order.amount * 100).roundToLong()
    return RentRow(order = order, status = status, code = remote?.planStatus(order.id), cents = cents)
}

private enum class RentFilter(val label: String) {
    ALL("全部"),
    TO_PAY("待缴费"),
    PENDING("待确认"),
    PAID("已缴清"),
    ;

    fun match(row: RentRow): Boolean = when (this) {
        ALL -> true
        TO_PAY -> row.payable
        PENDING -> row.pendingConfirm
        PAID -> row.paid
    }
}

@Composable
fun RentOrdersScreen(onOpenOrder: (String) -> Unit, onBack: () -> Unit) {
    val repo = AppContainer.rent
    val ordersLoad = repo.ordersState
    val remote = repo as? RemoteRentRepository
    var filter by remember { mutableStateOf(RentFilter.ALL) }

    Scaffold(
        containerColor = PageBackground,
        topBar = { GovTopBar(title = "租金缴费", subtitle = "承租方 · 商铺租金账期", onBack = onBack) },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(14.dp),
        ) {
            LoadableBlock(load = ordersLoad, loadingText = "正在加载租金账期…") { orders ->
                val rows = orders.map { rentRowOf(it, remote) }
                val pending = rows.filter { it.payable }
                val pendingCents = pending.sumOf { it.cents }
                val visible = rows.filter { filter.match(it) }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Brush.linearGradient(GovHeaderGradient), RoundedCornerShape(RadiusCard))
                        .padding(18.dp),
                ) {
                    Column {
                        Text("待缴租金", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.85f))
                        Spacer(Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                TimeText.money(pendingCents),
                                style = MaterialTheme.typography.headlineSmall,
                                color = Color.White,
                            )
                            Text(
                                "  ·  " + pending.size + " 个账期待缴",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.85f),
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        val head = rows.firstOrNull()?.order
                        Text(
                            if (head == null) "当前账号暂无租金账期" else head.shopName + " · 合同 " + head.contractNo,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.9f),
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    RentFilter.values().forEach { f ->
                        ChoiceChip(text = f.label, selected = filter == f, onClick = { filter = f })
                    }
                }

                Spacer(Modifier.height(12.dp))
                if (visible.isEmpty()) {
                    SectionCard {
                        EmptyState(
                            icon = Icons.Outlined.Receipt,
                            title = "暂无租金账期",
                            description = "当前筛选条件下没有账期，可切换上方筛选查看全部",
                        )
                    }
                } else {
                    visible.forEach { row ->
                        RentOrderCard(row = row, onOpen = { onOpenOrder(row.order.id) })
                        Spacer(Modifier.height(12.dp))
                    }
                }
            }

            SampleDataHint()
            SoftHint("账期由社区集体资产管理员在 PC 端生成，移动端供承租方核对与线下缴费登记。")
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun RentOrderCard(row: RentRow, onOpen: () -> Unit) {
    val order = row.order
    SectionCard(modifier = Modifier.clickable(onClick = onOpen)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(order.shopName, style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(3.dp))
                Text(
                    "合同 " + order.contractNo + " · " + order.period + " 租金",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                )
            }
            StatusChip(row.label, row.tone)
        }
        Spacer(Modifier.height(10.dp))
        DividerLine()
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                FieldLabel("应缴金额")
                Spacer(Modifier.height(2.dp))
                Text(TimeText.money(row.cents), style = MaterialTheme.typography.titleMedium, color = GovBlue)
            }
            Column(horizontalAlignment = Alignment.End) {
                FieldLabel("截止日")
                Spacer(Modifier.height(2.dp))
                Text(order.dueText, style = MaterialTheme.typography.bodyMedium)
            }
            Icon(
                Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = TextTertiary,
                modifier = Modifier.padding(start = 6.dp).size(16.dp),
            )
        }
    }
}

@Composable
fun RentOrderDetailScreen(
    orderId: String,
    onOpenPay: (String) -> Unit,
    onOpenVoucher: (String) -> Unit,
    onBack: () -> Unit,
) {
    val repo = AppContainer.rent
    val ordersLoad = repo.ordersState
    val remote = repo as? RemoteRentRepository
    var detail by remember(orderId) { mutableStateOf<RentOrder?>(null) }
    var detailError by remember(orderId) { mutableStateOf<String?>(null) }

    // §9.2 详情：列表缓存可能是上次拉取的，这里按 plan_id 再取一次真实状态。
    LaunchedEffect(orderId, remote) {
        val client = remote ?: return@LaunchedEffect
        when (val result = client.refreshPlan(orderId)) {
            is ApiResult.Ok -> detail = result.data
            is ApiResult.Err -> detailError = result.errorMessage
            is ApiResult.Net -> detailError = result.errorMessage
        }
    }

    Scaffold(
        containerColor = PageBackground,
        topBar = {
            GovTopBar(
                title = "租金账期详情",
                subtitle = (detail ?: ordersLoad.data.firstOrNull { it.id == orderId })?.shopName,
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
                val order = detail ?: orders.firstOrNull { it.id == orderId }
                if (order == null) {
                    EmptyState(
                        icon = Icons.Outlined.Receipt,
                        title = "账期不存在",
                        description = "该账期可能已作废，或不属于当前承租方账号",
                    )
                    Spacer(Modifier.height(24.dp))
                    return@LoadableBlock
                }

                val row = rentRowOf(order, remote)
                val orderNo = remote?.orderIdOf(order.id)
                val paidFen = remote?.paidFenOf(order.id) ?: 0L

                SectionCard(title = "账期信息", trailing = { StatusChip(row.label, row.tone) }) {
                    InfoRow("铺位", order.shopName)
                    InfoRow("合同号", order.contractNo)
                    if (order.tenantName.isNotBlank() && order.tenantName != "—") InfoRow("承租方", order.tenantName)
                    if (order.areaSqm > 0.0) InfoRow("建筑面积", String.format("%.1f ㎡", order.areaSqm))
                    InfoRow("账期", order.period + " 租金")
                    InfoRow("截止日", order.dueText)
                    if (remote != null) {
                        remote.planNoOf(order.id)?.let { InfoRow("计划编号", it) }
                        remote.orderNoOf(order.id)?.let { InfoRow("待缴订单号", it) }
                    }
                }

                Spacer(Modifier.height(12.dp))
                SectionCard(title = "应缴金额") {
                    AmountText(order.amount, GovBlue, 26)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "本期租金合计 · 以社区资产管理员核定的账期金额为准",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                    )
                    if (paidFen > 0L) {
                        Spacer(Modifier.height(6.dp))
                        InfoRow("已缴金额", TimeText.money(paidFen))
                    }
                }

                Spacer(Modifier.height(16.dp))
                when {
                    row.payable -> Button(
                        onClick = { onOpenPay(order.id) },
                        enabled = remote == null || orderNo != null,
                        modifier = Modifier.fillMaxWidth().height(46.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = GovBlue),
                    ) {
                        Icon(Icons.Outlined.Payments, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("去缴费登记")
                    }
                    row.paid || (remote == null && row.status == RentStatus.SUBMITTED) -> OutlinedButton(
                        onClick = { onOpenVoucher(order.id) },
                        modifier = Modifier.fillMaxWidth().height(46.dp),
                    ) {
                        Icon(Icons.Outlined.Receipt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("查看缴费凭证")
                    }
                }

                Spacer(Modifier.height(12.dp))
                val hint = when {
                    row.cancelled -> "该账期已作废，无需缴费。"
                    row.payable && remote != null && orderNo == null ->
                        "后端还没有为这个账期生成待缴订单（当前状态：" + row.label + "），生成后才可登记缴费。"
                    row.payable -> if (remote != null) {
                        "线下缴费后在此登记：提交 order_id 与待缴金额，成功即生成缴费单号，待社区财务确认入账。"
                    } else {
                        "线下缴费后在此登记，社区财务确认后状态更新为“已确认”。"
                    }
                    row.pendingConfirm -> "账期待社区财务确认；确认后生成待缴订单，届时可登记缴费。"
                    row.paid -> "本期租金已确认入账，可查看缴费凭证留档。"
                    else -> "当前状态：" + row.label
                }
                SoftHint(hint)
                if (detailError != null) {
                    Spacer(Modifier.height(8.dp))
                    SoftHint("账期详情刷新失败：" + detailError)
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}
