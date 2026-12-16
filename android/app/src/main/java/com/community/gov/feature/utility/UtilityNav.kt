package com.community.gov.feature.utility

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable

object UtilityRoutes {
    const val ENTRY = "utility/staff"
    const val STAFF = "utility/staff"
    const val READING = "utility/reading"
    const val BILLS = "utility/bills"
    const val BILL_DETAIL = "utility/bill/{id}"
    const val CONFIRM = "utility/confirm/{id}"
    const val PUSH = "utility/push"
    const val MINE = "utility/mine"
    const val MINE_DETAIL = "utility/mine/{id}"
    const val PAY = "utility/pay/{id}"
    const val PAYMENTS = "utility/payments"

    fun billDetail(id: String) = "utility/bill/" + id
    fun confirm(id: String) = "utility/confirm/" + id
    fun mineDetail(id: String) = "utility/mine/" + id
    fun pay(id: String) = "utility/pay/" + id
}

fun NavGraphBuilder.utilityRoutes(nav: NavHostController) {
    composable(UtilityRoutes.STAFF) {
        UtilityStaffScreen(
            onOpenReading = { nav.navigate(UtilityRoutes.READING) },
            onOpenBills = { nav.navigate(UtilityRoutes.BILLS) },
            onOpenPush = { nav.navigate(UtilityRoutes.PUSH) },
            onOpenMine = { nav.navigate(UtilityRoutes.MINE) },
            onBack = { nav.popBackStack() },
        )
    }
    composable(UtilityRoutes.READING) {
        UtilityReadingScreen(onBack = { nav.popBackStack() })
    }
    composable(UtilityRoutes.BILLS) {
        UtilityBillsScreen(
            onOpenBill = { nav.navigate(UtilityRoutes.billDetail(it)) },
            onOpenPush = { nav.navigate(UtilityRoutes.PUSH) },
            onBack = { nav.popBackStack() },
        )
    }
    composable(UtilityRoutes.BILL_DETAIL) { entry ->
        UtilityBillDetailScreen(
            billId = entry.arguments?.getString("id").orEmpty(),
            onOpenConfirm = { nav.navigate(UtilityRoutes.confirm(it)) },
            onOpenPay = { nav.navigate(UtilityRoutes.pay(it)) },
            onOpenMineDetail = { nav.navigate(UtilityRoutes.mineDetail(it)) },
            onBack = { nav.popBackStack() },
        )
    }
    composable(UtilityRoutes.CONFIRM) { entry ->
        UtilityConfirmScreen(
            billId = entry.arguments?.getString("id").orEmpty(),
            onBack = { nav.popBackStack() },
        )
    }
    composable(UtilityRoutes.PUSH) {
        UtilityPushScreen(onBack = { nav.popBackStack() })
    }
    composable(UtilityRoutes.MINE) {
        UtilityMineScreen(
            onOpenDetail = { nav.navigate(UtilityRoutes.mineDetail(it)) },
            onOpenPayments = { nav.navigate(UtilityRoutes.PAYMENTS) },
            onBack = { nav.popBackStack() },
        )
    }
    composable(UtilityRoutes.MINE_DETAIL) { entry ->
        UtilityMineDetailScreen(
            billId = entry.arguments?.getString("id").orEmpty(),
            onOpenPay = { nav.navigate(UtilityRoutes.pay(it)) },
            onBack = { nav.popBackStack() },
        )
    }
    composable(UtilityRoutes.PAY) { entry ->
        UtilityPayScreen(
            billId = entry.arguments?.getString("id").orEmpty(),
            onBack = { nav.popBackStack() },
        )
    }
    composable(UtilityRoutes.PAYMENTS) {
        UtilityPaymentsScreen(onBack = { nav.popBackStack() })
    }
}
