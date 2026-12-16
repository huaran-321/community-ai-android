package com.community.gov.feature.agent

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable

object AgentRoutes {
    const val ENTRY = "agent/chat"
    const val CHAT = "agent/chat"
    const val SOURCE = "agent/source/{id}"
    fun source(id: String) = "agent/source/" + id
}

fun NavGraphBuilder.agentRoutes(nav: NavHostController) {
    composable(AgentRoutes.CHAT) {
        AgentChatScreen(
            onOpenSource = { nav.navigate(AgentRoutes.source(it)) },
            onBack = { nav.popBackStack() },
        )
    }
    composable(AgentRoutes.SOURCE) { entry ->
        AgentSourceScreen(
            sourceId = entry.arguments?.getString("id").orEmpty(),
            onBack = { nav.popBackStack() },
        )
    }
}
