package com.community.gov.core.model

import com.community.gov.core.session.Role

data class ModuleSpec(
    val key: String,
    val title: String,
    val subtitle: String,
    val screens: List<String>,
    val roles: Set<Role>,
)

object Modules {
    val all: List<ModuleSpec> = listOf(
        ModuleSpec(
            key = "collection",
            title = "统一收款",
            subtitle = "一事项一码 · 出示/保存/转发",
            screens = listOf("A1 我的收款事项", "A2 收款码出示", "A3 收款记录与汇总"),
            roles = setOf(Role.COLLECTOR),
        ),
        ModuleSpec(
            key = "utility_staff",
            title = "水电费管理",
            subtitle = "抄表 · 账单 · 确认 · 推送",
            screens = listOf("B1 小组工作台", "B2 在线抄表", "B3 账单列表", "B4 账单明细", "B5 账单确认", "B6 订单推送"),
            roles = setOf(Role.METER_READER, Role.GROUP_ACCOUNTANT),
        ),
        ModuleSpec(
            key = "utility_resident",
            title = "我的水电账单",
            subtitle = "账单明细 · 缴费登记 · 记录",
            screens = listOf("B7 我的水电账单", "B8 账单详情", "B9 缴费登记", "B10 缴费记录"),
            roles = setOf(Role.RESIDENT),
        ),
        ModuleSpec(
            key = "rent",
            title = "公共租金",
            subtitle = "待缴订单 · 缴费登记 · 凭证留档",
            screens = listOf("C1 待缴租金订单", "C2 订单详情", "C3 缴费登记", "C4 缴费凭证留档"),
            roles = setOf(Role.TENANT),
        ),
        ModuleSpec(
            key = "inspection",
            title = "安全巡查台账",
            subtitle = "四类巡查 · 隐患标注 · 我的记录",
            screens = listOf("D1 巡查类别选择", "D2 新增巡查记录", "D3 我的巡查记录", "D4 记录详情/编辑", "D5 隐患标注"),
            roles = setOf(Role.PATROL),
        ),
        ModuleSpec(
            key = "patrol",
            title = "联防队",
            subtitle = "签到签退 · 片区打卡 · 巡查上报",
            screens = listOf("E1 上岗签到", "E2 巡查打卡", "E3 巡查记录上传", "E4 下岗签退", "E5 我的记录与打卡登记"),
            roles = setOf(Role.TEAM_MEMBER),
        ),
        ModuleSpec(
            key = "agent",
            title = "村务咨询智能体",
            subtitle = "政策/收费/办事问答 · 知识库溯源",
            screens = listOf("F1 村务咨询对话", "F1-1 溯源条目详情"),
            roles = Role.entries.toSet(),
        ),
    )

    fun forRole(role: Role): List<ModuleSpec> = all.filter { role in it.roles }

    fun byKey(key: String): ModuleSpec? = all.firstOrNull { it.key == key }
}
