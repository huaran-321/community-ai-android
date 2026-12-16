package com.community.gov.core.session

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 权限门控与角色切换：界面按 permissions 渲染入口，判错会让缺权限的页签照样点进去吃 40301。 */
class SessionGateTest {

    private fun account(vararg roles: Role) = Account(
        userId = "u-1",
        name = "测试账号",
        org = "G01",
        roles = roles.toList(),
        currentRole = roles.first(),
    )

    @Test
    fun has_matchesExactPermissionCode() {
        val session = SessionStore()
        session.signIn(account(Role.RESIDENT), SessionMode.LIVE, listOf(Perms.BILL_READ, Perms.TEAM_POINT_READ))
        assertTrue(session.has(Perms.BILL_READ))
        assertTrue(session.has(Perms.TEAM_POINT_READ))
        assertFalse(session.has(Perms.BILL_CONFIRM))
        assertFalse(session.has(""))
    }

    @Test
    fun signOut_clearsAccountModeAndPermissions() {
        val session = SessionStore()
        session.signIn(account(Role.RESIDENT), SessionMode.LIVE, listOf(Perms.BILL_READ))
        session.signOut()
        assertNull(session.account)
        assertEquals(SessionMode.DEMO, session.mode)
        assertTrue(session.permissions.isEmpty())
        assertFalse(session.has(Perms.BILL_READ))
    }

    @Test
    fun switchRole_onlyAcceptsOwnRole() {
        val session = SessionStore()
        session.signIn(account(Role.METER_READER, Role.GROUP_ACCOUNTANT), SessionMode.LIVE, emptyList())
        session.switchRole(Role.GROUP_ACCOUNTANT)
        assertEquals(Role.GROUP_ACCOUNTANT, session.account?.currentRole)
        session.switchRole(Role.RESIDENT)
        assertEquals(Role.GROUP_ACCOUNTANT, session.account?.currentRole)
    }
}
