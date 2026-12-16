package com.community.gov.feature.patrol

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable

object PatrolRoutes {
    const val ENTRY = "patrol/on-duty"
    const val ON_DUTY = "patrol/on-duty"
    const val CHECKIN = "patrol/checkin"
    const val NEW_RECORD = "patrol/new"
    const val OFF_DUTY = "patrol/off-duty"
    const val RECORDS = "patrol/records"
}

fun NavGraphBuilder.patrolRoutes(nav: NavHostController) {
    composable(PatrolRoutes.ON_DUTY) {
        PatrolOnDutyScreen(
            onOpenCheckin = { nav.navigate(PatrolRoutes.CHECKIN) },
            onOpenNew = { nav.navigate(PatrolRoutes.NEW_RECORD) },
            onOpenOffDuty = { nav.navigate(PatrolRoutes.OFF_DUTY) },
            onOpenRecords = { nav.navigate(PatrolRoutes.RECORDS) },
            onBack = { nav.popBackStack() },
        )
    }
    composable(PatrolRoutes.CHECKIN) {
        PatrolCheckinScreen(
            onOpenNew = { nav.navigate(PatrolRoutes.NEW_RECORD) },
            onOpenRecords = { nav.navigate(PatrolRoutes.RECORDS) },
            onBack = { nav.popBackStack() },
        )
    }
    composable(PatrolRoutes.NEW_RECORD) {
        PatrolNewRecordScreen(
            onOpenCheckin = { nav.navigate(PatrolRoutes.CHECKIN) },
            onOpenRecords = { nav.navigate(PatrolRoutes.RECORDS) },
            onBack = { nav.popBackStack() },
        )
    }
    composable(PatrolRoutes.OFF_DUTY) {
        PatrolOffDutyScreen(
            onOpenOnDuty = { nav.navigate(PatrolRoutes.ON_DUTY) },
            onOpenRecords = { nav.navigate(PatrolRoutes.RECORDS) },
            onBack = { nav.popBackStack() },
        )
    }
    composable(PatrolRoutes.RECORDS) {
        PatrolRecordsScreen(onBack = { nav.popBackStack() })
    }
}
