package com.community.gov.core.session

/** 7 个安卓端角色，code 与后端冻结角色码一一对应（禁止自造）。 */
enum class Role(val code: String, val label: String, val duty: String) {
    COLLECTOR("COLLECTOR", "收款人员", "出示收款码、查看本人流水"),
    METER_READER("METER_READER", "抄表员", "在线抄表、上传表具照片"),
    GROUP_ACCOUNTANT("GROUP_ACCOUNTANT", "小组会计", "核对确认水电账单"),
    RESIDENT("RESIDENT", "居民", "水电账单、缴费登记、村务咨询"),
    TENANT("TENANT", "承租方", "租金订单、缴费登记、凭证留档"),
    PATROL("PATROL", "安全巡查员", "巡查建档、隐患标注"),
    TEAM_MEMBER("TEAM_MEMBER", "联防队员", "上下岗签到、片区打卡");

    companion object {
        fun fromCode(code: String): Role? = entries.firstOrNull { it.code.equals(code, ignoreCase = true) }
    }
}

data class Account(
    val userId: String,
    val name: String,
    val org: String,
    val roles: List<Role>,
    val currentRole: Role,
) {
    val demoTag: String get() = name + " · " + org
}

/** 离线演示账号：仅在后端不可达时使用，与真实账号体系无关。 */
object DemoAccounts {
    val all: List<Account> = listOf(
        Account("U1001", "陈建国", "第3居民小组", listOf(Role.COLLECTOR), Role.COLLECTOR),
        Account("U1002", "李秀兰", "第3居民小组", listOf(Role.METER_READER, Role.GROUP_ACCOUNTANT), Role.METER_READER),
        Account("U1003", "王海涛", "第3居民小组", listOf(Role.RESIDENT), Role.RESIDENT),
        Account("U1004", "赵敏", "沿街商铺", listOf(Role.TENANT), Role.TENANT),
        Account("U1005", "周志强", "社区安全办", listOf(Role.PATROL), Role.PATROL),
        Account("U1006", "孙浩", "社区联防队", listOf(Role.TEAM_MEMBER), Role.TEAM_MEMBER),
    )
}
