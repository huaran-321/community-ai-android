package com.community.gov.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.community.gov.core.notify.NotifyCenter
import com.community.gov.core.session.SessionEvents
import com.community.gov.feature.agent.agentRoutes
import com.community.gov.feature.auth.LoginScreen
import com.community.gov.feature.collection.collectionRoutes
import com.community.gov.feature.dev.NetworkLogScreen
import com.community.gov.feature.home.HomeScreen
import com.community.gov.feature.inspection.inspectionRoutes
import com.community.gov.feature.home.InboxScreen
import com.community.gov.feature.module.ModulePlaceholderScreen
import com.community.gov.feature.patrol.patrolRoutes
import com.community.gov.feature.profile.ProfileScreen
import com.community.gov.feature.rent.rentRoutes
import com.community.gov.feature.utility.utilityRoutes
import com.community.gov.ui.components.ConnectivityBanner
import com.community.gov.ui.components.NotifyBannerHost
import com.community.gov.ui.components.NotifyWatcher
import com.community.gov.ui.theme.GovBlue
import com.community.gov.ui.theme.PageBackground
import com.community.gov.ui.theme.TextTertiary

object Routes {
    const val LOGIN = "login"
    const val HOME = "home"
    const val INBOX = "inbox"
    const val PROFILE = "profile"
    const val MODULE = "module/{key}"
    const val NET_LOG = "network-log"
    fun module(key: String) = "module/$key"
}

private data class Tab(val route: String, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab(Routes.HOME, "工作台", Icons.Outlined.Dashboard),
    Tab(Routes.INBOX, "待办", Icons.Outlined.Notifications),
    Tab(Routes.PROFILE, "我的", Icons.Outlined.Person),
)

@Composable
fun AppNavHost(navController: NavHostController = rememberNavController()) {
    // 会话失效（40101/40102 且静默刷新失败）：无论停在哪一页都回登录页，并带上原因。
    val expiredAt = SessionEvents.expiredAt
    LaunchedEffect(expiredAt) {
        if (expiredAt > 0L) {
            navController.navigate(Routes.LOGIN) { popUpTo(0) { inclusive = true } }
            SessionEvents.consume()
        }
    }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showTabs = currentRoute == Routes.HOME || currentRoute == Routes.INBOX || currentRoute == Routes.PROFILE
    val loggedIn = currentRoute != null && currentRoute != Routes.LOGIN

    // 前台轮询站内提醒（真实模式才跑），未读变大时顶部弹条 + 底部「待办」角标。
    NotifyWatcher(enabled = loggedIn)

    Box(modifier = Modifier.fillMaxSize()) {
    Scaffold(
        containerColor = PageBackground,
        topBar = { ConnectivityBanner() },
        bottomBar = {
            if (showTabs) {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    tabs.forEach { tab ->
                        NavigationBarItem(
                            selected = currentRoute == tab.route,
                            onClick = {
                                if (currentRoute != tab.route) {
                                    navController.navigate(tab.route) {
                                        popUpTo(Routes.HOME) { saveState = true }
                                        launchSingleTop = true
                                        restoreState = true
                                    }
                                }
                            },
                            icon = {
                                val badge = if (tab.route == Routes.INBOX) NotifyCenter.unread else 0
                                if (badge > 0) {
                                    BadgedBox(badge = {
                                        Badge { Text(if (badge > 99) "99+" else badge.toString()) }
                                    }) {
                                        Icon(tab.icon, contentDescription = tab.label)
                                    }
                                } else {
                                    Icon(tab.icon, contentDescription = tab.label)
                                }
                            },
                            label = { Text(tab.label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = GovBlue,
                                selectedTextColor = GovBlue,
                                unselectedIconColor = TextTertiary,
                                unselectedTextColor = TextTertiary,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            ),
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = Routes.LOGIN,
            modifier = Modifier.padding(padding),
        ) {
            composable(Routes.LOGIN) {
                LoginScreen(
                    onSignedIn = {
                        navController.navigate(Routes.HOME) {
                            popUpTo(Routes.LOGIN) { inclusive = true }
                        }
                    },
                )
            }
            composable(Routes.HOME) {
                HomeScreen(onOpenModule = { navController.navigate(ModuleRoutes.entryFor(it)) })
            }
            composable(Routes.INBOX) {
                InboxScreen(onOpenModule = { navController.navigate(ModuleRoutes.entryFor(it)) })
            }
            composable(Routes.PROFILE) {
                ProfileScreen(
                    onOpenNetworkLog = { navController.navigate(Routes.NET_LOG) },
                    onSignOut = {
                        navController.navigate(Routes.LOGIN) {
                            popUpTo(0) { inclusive = true }
                        }
                    },
                )
            }
            composable(Routes.NET_LOG) {
                NetworkLogScreen(onBack = { navController.popBackStack() })
            }
            compositionLocalRoutes(navController)
            composable(Routes.MODULE) { entry ->
                ModulePlaceholderScreen(
                    moduleKey = entry.arguments?.getString("key").orEmpty(),
                    onBack = { navController.popBackStack() },
                )
            }
        }
    }

        // 弹条盖在各页之上，但不挡系统状态栏。
        if (loggedIn) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                NotifyBannerHost(onOpen = { key -> navController.navigate(ModuleRoutes.entryFor(key)) })
            }
        }
    }
}

private fun androidx.navigation.NavGraphBuilder.compositionLocalRoutes(nav: NavHostController) {
    collectionRoutes(nav)
    utilityRoutes(nav)
    rentRoutes(nav)
    inspectionRoutes(nav)
    patrolRoutes(nav)
    agentRoutes(nav)
}
