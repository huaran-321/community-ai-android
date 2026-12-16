package com.community.gov.app

import android.content.Context
import com.community.gov.core.auth.AuthRepository
import com.community.gov.core.data.AgentRepository
import com.community.gov.core.data.CollectionRepository
import com.community.gov.core.data.DraftStore
import com.community.gov.core.data.FakeAgentRepository
import com.community.gov.core.data.FakeCollectionRepository
import com.community.gov.core.data.FakeInboxRepository
import com.community.gov.core.data.FakeInspectionRepository
import com.community.gov.core.data.FakePatrolRepository
import com.community.gov.core.data.FakeRentRepository
import com.community.gov.core.data.FakeUtilityRepository
import com.community.gov.core.data.InboxRepository
import com.community.gov.core.data.InspectionRepository
import com.community.gov.core.data.LoadableScope
import com.community.gov.core.notify.NotifyCenter
import com.community.gov.feature.patrol.PatrolUiState
import com.community.gov.feature.rent.RentProofStore
import com.community.gov.feature.rent.RentStore
import com.community.gov.core.data.PatrolRepository
import com.community.gov.core.data.RemoteInboxRepository
import com.community.gov.core.data.RentRepository
import com.community.gov.core.data.UtilityRepository
import com.community.gov.core.data.remote.RemoteAgentRepository
import com.community.gov.core.media.ImageStore
import com.community.gov.feature.inspection.InspectionFormStore
import com.community.gov.core.data.remote.RemoteCollectionRepository
import com.community.gov.core.data.remote.RemoteInspectionRepository
import com.community.gov.core.data.remote.RemotePatrolRepository
import com.community.gov.core.data.remote.RemoteRentRepository
import com.community.gov.core.data.remote.RemoteUtilityRepository
import com.community.gov.core.network.ApiClient
import com.community.gov.core.network.NetStatus
import com.community.gov.core.network.TokenStore
import com.community.gov.core.network.agent.AgentApi
import com.community.gov.core.network.collection.CollectionApi
import com.community.gov.core.network.notify.NotifyApi
import com.community.gov.core.network.inspection.InspectionApi
import com.community.gov.core.network.patrol.PatrolApi
import com.community.gov.core.network.rent.RentApi
import com.community.gov.core.network.utility.UtilityApi
import com.community.gov.core.session.SessionStore

/**
 * 依赖装配。数据源由 TokenStore.dataSource 决定（设置里可切换，切换后重启 App）：
 *  - local：内置样例数据，离线也能演示；
 *  - server：真实后端（联调/验收用）。
 */
object AppContainer {
    private var initialized = false
    private lateinit var appContext: Context

    val session = SessionStore()

    lateinit var tokens: TokenStore
    lateinit var api: ApiClient
    lateinit var auth: AuthRepository

    private val fakeInbox: InboxRepository = FakeInboxRepository()

    /** 真实模式：/api/v1/notifications（清单 §8.6）。在 buildRepos 里随 ApiClient 重建。 */
    private var remoteInbox: InboxRepository = FakeInboxRepository()

    val inbox: InboxRepository
        get() = if (::tokens.isInitialized && useRemote) remoteInbox else fakeInbox

    lateinit var collection: CollectionRepository
    lateinit var utility: UtilityRepository
    lateinit var rent: RentRepository
    lateinit var inspection: InspectionRepository
    lateinit var patrol: PatrolRepository
    lateinit var agent: AgentRepository

    /** 当前是否走真实后端（读取后立即生效处也只用于装配，页面不直接判断）。 */
    val useRemote: Boolean get() = tokens.dataSource == TokenStore.SOURCE_SERVER

    /** 在 Application/Activity 启动时调用一次；重复调用无副作用。 */
    fun init(context: Context) {
        if (initialized) return
        initialized = true
        val appContext = context.applicationContext
        this.appContext = appContext
        tokens = TokenStore(appContext)
        NetStatus.watch(appContext)
        api = ApiClient(tokens)
        auth = AuthRepository(api, tokens, session)
        buildRepos()
    }

    /**
     * 切换账号或退出登录后重建仓库，丢弃上一个账号已加载的数据（否则新账号会先看到上一个人的账单）。
     */
    fun resetData() {
        if (!initialized) return
        // 0.7.9 修 A-05/A-06：换账号或登出时清掉本地草稿、落盘照片与进程级表单，
        // 否则下一个人能看到上一个人的现场照片与未提交的填报内容。
        DraftStore.clearAll(appContext)
        ImageStore.clearAll(appContext)
        InspectionFormStore.clearAll()
        // 2026-12-08 审查 A3：这三个是进程级单例，以前换账号会把上一个人的打卡、缴费登记与未读带过来。
        PatrolUiState.clear()
        RentStore.clear()
        RentProofStore.clear()
        NotifyCenter.reset()
        // 旧仓库的协程全部取消，避免上一个账号的请求回写到新会话（审查 A2）。
        LoadableScope.reset()
        buildRepos()
    }

    private fun buildRepos() {
        if (useRemote) {
            collection = RemoteCollectionRepository(CollectionApi(api))
            utility = RemoteUtilityRepository(UtilityApi(api))
            rent = RemoteRentRepository(RentApi(api))
            inspection = RemoteInspectionRepository(InspectionApi(api))
            patrol = RemotePatrolRepository(PatrolApi(api))
            remoteInbox = RemoteInboxRepository(NotifyApi(api), session)
            // 接口清单 v1.8 §15/§16/§19：待办、隐患建议、村务咨询三组已可接真实后端。
            agent = RemoteAgentRepository(AgentApi(api))
        } else {
            collection = FakeCollectionRepository()
            utility = FakeUtilityRepository()
            rent = FakeRentRepository()
            inspection = FakeInspectionRepository()
            patrol = FakePatrolRepository()
            agent = FakeAgentRepository()
        }
    }
}
