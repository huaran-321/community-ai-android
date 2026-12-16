package com.community.gov.core.auth

import com.community.gov.core.network.ApiClient
import com.community.gov.core.network.ApiResult
import com.community.gov.core.network.DictsDto
import com.community.gov.core.network.TokenStore
import com.community.gov.core.network.UserDto
import com.community.gov.core.session.Account
import com.community.gov.core.session.Role
import com.community.gov.core.session.SessionMode
import com.community.gov.core.session.SessionStore

/** 鉴权全链路：登录、冷启动恢复、/auth/me 刷新、登出、改密、字典、文件。 */
class AuthRepository(
    val api: ApiClient,
    private val tokens: TokenStore,
    private val session: SessionStore,
) {
    val baseUrl: String get() = tokens.baseUrl
    val hasStoredSession: Boolean get() = tokens.hasSession
    val dataSource: String get() = tokens.dataSource

    fun setDataSource(value: String) {
        tokens.dataSource = value
    }

    fun setBaseUrl(value: String) {
        tokens.baseUrl = value
    }

    fun resetBaseUrl() {
        tokens.resetBaseUrl()
    }

    suspend fun login(username: String, password: String): ApiResult<Account> =
        when (val res = api.login(username.trim(), password)) {
            is ApiResult.Ok -> {
                tokens.save(res.data.accessToken, res.data.refreshToken, res.data.expiresIn, res.data.user.username)
                applyUser(res.data.user)
            }
            is ApiResult.Err -> res
            is ApiResult.Net -> res
        }

    /** 冷启动恢复：本地有令牌则用 /auth/me 校验；令牌失效清空，网络异常保留令牌等用户重试。 */
    suspend fun restore(): ApiResult<Account> {
        if (!tokens.hasSession) return ApiResult.Err(40105, "请先登录")
        return when (val res = api.me()) {
            is ApiResult.Ok -> applyUser(res.data)
            is ApiResult.Err -> {
                if (res.code == 40101 || res.code == 40102 || res.code == 40301) tokens.clearTokens()
                res
            }
            is ApiResult.Net -> res
        }
    }

    suspend fun me(): ApiResult<Account> = when (val res = api.me()) {
        is ApiResult.Ok -> applyUser(res.data)
        is ApiResult.Err -> res
        is ApiResult.Net -> res
    }

    suspend fun logout() {
        val refreshToken = tokens.refresh
        if (!refreshToken.isNullOrBlank()) api.logout(refreshToken)
        tokens.clearTokens()
    }

    suspend fun changePassword(oldPassword: String, newPassword: String): ApiResult<Unit> =
        api.changePassword(oldPassword, newPassword)

    suspend fun dicts(): ApiResult<DictsDto> = api.dicts()

    private fun applyUser(user: UserDto): ApiResult<Account> {
        val roles = user.roles.mapNotNull { Role.fromCode(it) }.distinct()
        if (roles.isEmpty()) {
            // 端侧角色为空＝该账号不属于安卓端：立即清掉本地令牌，避免 PC 角色令牌残留在设备上被再次 restore。
            tokens.clearTokens()
            val raw = user.roles.joinToString("、").ifBlank { "未分配角色" }
            return ApiResult.Err(1001, "该账号没有安卓端角色（" + raw + "），请联系管理员")
        }
        val org = user.dataScope.groups.takeIf { it.isNotEmpty() }?.joinToString(" · ")
            ?: user.dataScope.areas.takeIf { it.isNotEmpty() }?.joinToString(" · ")
            ?: "内网账号"
        // 能用后端账号登录/恢复，就说明当前走的是真实后端；同步数据源，避免「我的」显示真实接口、
        // 业务页仍按 useRemote=false 渲染样例数据的混合状态（0.7.8）。
        tokens.dataSource = TokenStore.SOURCE_SERVER
        val current = session.account?.currentRole?.takeIf { it in roles } ?: roles.first()
        val account = Account(
            userId = user.id,
            name = user.displayName,
            org = org,
            roles = roles,
            currentRole = current,
        )
        session.signIn(account, SessionMode.LIVE, user.permissions)
        return ApiResult.Ok(account)
    }
}
