package com.community.gov.core.session

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

enum class SessionMode { LIVE, DEMO }

class SessionStore {
    var account by mutableStateOf<Account?>(null)
        private set

    var mode by mutableStateOf(SessionMode.DEMO)
        private set

    var permissions by mutableStateOf<List<String>>(emptyList())
        private set

    fun signIn(account: Account, mode: SessionMode = SessionMode.DEMO, permissions: List<String> = emptyList()) {
        this.account = account
        this.mode = mode
        this.permissions = permissions
    }

    fun signOut() {
        account = null
        mode = SessionMode.DEMO
        permissions = emptyList()
    }

    /** 只允许切到本人拥有的角色；不拥有的角色是空操作——旧写法会把整个会话置空。 */
    fun switchRole(role: Role) {
        val current = account ?: return
        if (role !in current.roles) return
        account = current.copy(currentRole = role)
    }

    fun has(permission: String): Boolean = permission in permissions
}
