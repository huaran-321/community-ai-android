package com.community.gov.core.auth

import com.community.gov.BuildConfig

/**
 * 联调账号清单：登录页「一键登录」用，点一下即填入账号密码并提交。
 * 账号来自后端 seed 的演示数据（口令在 RUN.md 第 4 节公开），不是真实凭据。
 *
 * 由 BuildConfig.QUICK_ACCOUNTS 控制：交付演示包为 true（现场要切 7 个角色），
 * 对外发布时改回 false，[all] 为空列表、登录页不渲染这段 UI
 * （2026-12-08 代码审查 S1 的规避方式）。
 */
data class QuickAccount(
    val role: String,
    val name: String,
    val username: String,
    val password: String,
    val note: String = "",
)

object QuickAccounts {
    /**
     * 7 个安卓端角色 + 1 个 PC 超管（后者用于验证「无安卓端角色」拒绝）。
     * 这里的 name 必须与后端 user 表 real_name 一致，否则登录前后人名对不上
     * （2026-12-09 修正：collector2 李红 / record 唐敏 / resident 张伟 /
     *  tenant 王芳 / teammate 张小海；DB 实测 account 翠花、patrol 灭建国、
     *  superadmin 超级管理员）。
     */
    val all: List<QuickAccount> = if (!BuildConfig.QUICK_ACCOUNTS) emptyList() else listOf(
        QuickAccount("收款人员", "李红", "collector2", "Collector2@12345", "COLLECTOR"),
        QuickAccount("抄表员", "唐敏", "record", "Record@12345", "METER_READER"),
        QuickAccount("小组会计", "翠花", "account", "Account@12345", "GROUP_ACCOUNTANT"),
        QuickAccount("居民", "张伟", "resident", "Resident@12345", "RESIDENT"),
        QuickAccount("承租方", "王芳", "tenant", "Tenant@12345", "TENANT"),
        QuickAccount("安全巡查员", "灭建国", "patrol", "Patrol@12345", "PATROL"),
        QuickAccount("联防队员", "张小海", "teammate", "Teammate@2026", "TEAM_MEMBER"),
        QuickAccount("超级管理员", "超级管理员", "superadmin", "Admin@12345", "PC 角色，安卓端应被拒绝"),
    )
}
