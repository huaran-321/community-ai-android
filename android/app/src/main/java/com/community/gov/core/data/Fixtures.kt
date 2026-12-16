package com.community.gov.core.data

import com.community.gov.core.model.BillStatus
import com.community.gov.core.model.ChatMessage
import com.community.gov.core.model.ChatRole
import com.community.gov.core.model.CollectionItem
import com.community.gov.core.model.Hazard
import com.community.gov.core.model.HazardLevel
import com.community.gov.core.model.InspectionCategory
import com.community.gov.core.model.InspectionRecord
import com.community.gov.core.model.InspectionStatus
import com.community.gov.core.model.KnowledgeSource
import com.community.gov.core.model.PatrolLog
import com.community.gov.core.model.PaymentRecord
import com.community.gov.core.model.ReceiptRecord
import com.community.gov.core.model.ReceiptSummary
import com.community.gov.core.model.RentOrder
import com.community.gov.core.model.RentStatus
import com.community.gov.core.model.ShiftRecord
import com.community.gov.core.model.ShiftType
import com.community.gov.core.model.UtilityBill

object Fixtures {

    val collectionItems = listOf(
        CollectionItem("CI-01", "2026 年度卫生费", "WS-2026-0301", "卫生费", "120.00", "第3居民小组", "按户收取，一事项一码"),
        CollectionItem("CI-02", "4 月农村合作医疗补缴", "YL-2026-04", "医疗", "380.00", "第3居民小组", "补缴截止 4 月 30 日"),
        CollectionItem("CI-03", "老年活动室会费", "HY-2026-01", "会费", "60.00", "老年协会", "自愿缴纳"),
    )

    val receipts = listOf(
        ReceiptRecord("R-1001", "2026 年度卫生费", "王海涛", 120.0, "现金", "今天 09:12", "已收款"),
        ReceiptRecord("R-1002", "2026 年度卫生费", "刘桂芳", 120.0, "现金", "今天 08:55", "已收款"),
        ReceiptRecord("R-1003", "4 月农村合作医疗补缴", "赵敏", 380.0, "微信转账", "昨天 17:40", "已收款"),
        ReceiptRecord("R-1004", "老年活动室会费", "孙浩", 60.0, "现金", "昨天 15:02", "已收款"),
    )

    val receiptSummary = ReceiptSummary(todayCount = 5, todayAmount = 860.0, monthCount = 42, monthAmount = 6840.0)

    val bills = listOf(
        UtilityBill("B-2001", "2026-04", "3 组 12 号", "第3组 12 号 2 楼", 312.0, 328.0, 16.0, 48.6, BillStatus.OVERDUE, "逾期 5 天"),
        UtilityBill("B-2002", "2026-04", "3 组 15 号", "第3组 15 号 1 楼", 205.5, 214.0, 8.5, 25.8, BillStatus.CONFIRMED, "4 月 25 日前"),
        UtilityBill("B-2003", "2026-04", "3 组 18 号", "第3组 18 号 3 楼", 98.0, 121.5, 23.5, 71.4, BillStatus.PENDING, "待会计确认"),
        UtilityBill("B-2004", "2026-04", "3 组 21 号", "第3组 21 号 2 楼", 400.0, 409.0, 9.0, 27.3, BillStatus.PAID, "已于 4 月 20 日缴费"),
    )

    val payments = listOf(
        PaymentRecord("P-3001", "2026-03 水费", 42.5, "2026-03-18", "线下现金 · 已登记", "SK-20260318-0021"),
        PaymentRecord("P-3002", "2026-02 水费", 38.0, "2026-02-16", "线下现金 · 已登记", "SK-20260216-0018"),
        PaymentRecord("P-3003", "2026-01 水费", 46.2, "2026-01-20", "线下现金 · 已登记", "SK-20260120-0033"),
    )

    val rentPayments = listOf(
        PaymentRecord("P-4101", "2026-03 公共租金 · 沿街商铺 B-07", 3200.0, "2026-03-12", "银行转账 · 已确认", "ZJ-20260312-0007"),
        PaymentRecord("P-4102", "2026-02 公共租金 · 沿街商铺 B-07", 3200.0, "2026-02-14", "银行转账 · 已确认", "ZJ-20260214-0005"),
    )

    val rentOrders = listOf(
        RentOrder("RO-4001", "HT-2026-018", "赵敏", "沿街商铺 B-07", "2026-04", 3200.0, RentStatus.TO_PAY, "4 月 30 日前", 62.0),
        RentOrder("RO-4002", "HT-2026-018", "赵敏", "沿街商铺 B-07", "2026-03", 3200.0, RentStatus.PAID, "已确认", 62.0),
        RentOrder("RO-4003", "HT-2026-018", "赵敏", "沿街商铺 B-07", "2026-02", 3200.0, RentStatus.SUBMITTED, "已登记待确认", 62.0),
    )

    val inspections = listOf(
        InspectionRecord(
            "IN-5001", InspectionCategory.SELF_BUILD_DAILY, "第3片区", "临街 12 号自建房商户",
            "今天 10:20", "店内消防通道堆放纸箱，配电箱无防护罩。", 3, InspectionStatus.SUBMITTED,
            listOf(
                Hazard("H-1", "消防通道堵塞", HazardLevel.MEDIUM, "通道宽度不足 0.8 米", "当场清理并划线", HazardLevel.MEDIUM),
                Hazard("H-2", "配电箱无防护", HazardLevel.HIGH, "裸漏接线，存在触电风险", "7 日内加装防护罩", HazardLevel.HIGH),
            ),
        ),
        InspectionRecord(
            "IN-5002", InspectionCategory.BUILDING_PERIODIC, "第5片区", "综合楼 A 座",
            "昨天 15:40", "定期巡查，消防设施完好，电梯年检在有效期内。", 4, InspectionStatus.SUBMITTED,
            emptyList(),
        ),
        InspectionRecord(
            "IN-5003", InspectionCategory.LICENSE_INSTANT, "第2片区", "小餐饮 3 号店",
            "前天 09:05", "新办经营许可现场核查，燃气软管老化需更换。", 2, InspectionStatus.DRAFT,
            listOf(Hazard("H-3", "燃气软管老化", HazardLevel.MEDIUM, "软管开裂", "3 日内更换不锈钢波纹管", HazardLevel.MEDIUM)),
        ),
    )

    val shifts = listOf(
        ShiftRecord("S-6001", ShiftType.ON_DUTY, "今天 08:02", "第3片区", "第3片区岗亭（定位已记录）"),
        ShiftRecord("S-6002", ShiftType.OFF_DUTY, "昨天 20:05", "第3片区", "第3片区岗亭（定位已记录）"),
    )

    val patrolLogs = listOf(
        PatrolLog("PL-7001", "第3片区", "今天 10:40", "沿街巡查，发现 1 处占道经营，已劝离。", true, "占道经营（已处理）", 2),
        PatrolLog("PL-7002", "第3片区", "今天 09:15", "晨间巡查，无异常。", false, null, 1),
        PatrolLog("PL-7003", "第5片区", "昨天 19:30", "夜间巡查，消防通道畅通。", false, null, 3),
    )

    val knowledge = listOf(
        KnowledgeSource("K-01", "社区水费收缴管理办法（2026 版）", "第 6 条：水费按季度核算，逾期 15 日以上纳入提醒名单…", "2026-01-12 更新"),
        KnowledgeSource("K-02", "公共租金合同管理细则", "第 3 条：承租方应于每月 30 日前缴纳当月租金，逾期按日 0.05% 计滞纳金…", "2026-02-03 更新"),
        KnowledgeSource("K-03", "自建房商户日常巡查指引", "巡查应覆盖消防通道、用电安全、燃气使用三方面…", "2026-03-08 更新"),
    )

    val chatSeed = listOf(
        ChatMessage("M-1", ChatRole.AGENT, "您好，我是村务咨询助手。可以问我收费政策、办事流程、巡查要求等问题，答复会标注知识库来源。", timeText = "09:00"),
        ChatMessage(
            "M-2", ChatRole.USER, "水费逾期多久会被提醒？", timeText = "09:01",
        ),
        ChatMessage(
            "M-3", ChatRole.AGENT,
            "根据《社区水费收缴管理办法（2026 版）》第 6 条，水费按季度核算，逾期 15 日以上会纳入站内提醒名单，并由小组会计发起催缴。",
            sources = listOf(knowledge[0]),
            timeText = "09:01",
        ),
    )
}
