package com.community.gov.feature.rent

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable

object RentRoutes {
    const val ENTRY = "rent/orders"
    const val ORDER_DETAIL = "rent/order/{id}"
    const val PAY = "rent/pay/{id}"
    const val VOUCHER = "rent/voucher/{id}"

    fun order(id: String) = "rent/order/" + id
    fun pay(id: String) = "rent/pay/" + id
    fun voucher(id: String) = "rent/voucher/" + id
}

fun NavGraphBuilder.rentRoutes(nav: NavHostController) {
    composable(RentRoutes.ENTRY) {
        RentOrdersScreen(
            onOpenOrder = { nav.navigate(RentRoutes.order(it)) },
            onBack = { nav.popBackStack() },
        )
    }
    composable(RentRoutes.ORDER_DETAIL) { entry ->
        RentOrderDetailScreen(
            orderId = entry.arguments?.getString("id").orEmpty(),
            onOpenPay = { nav.navigate(RentRoutes.pay(it)) },
            onOpenVoucher = { nav.navigate(RentRoutes.voucher(it)) },
            onBack = { nav.popBackStack() },
        )
    }
    composable(RentRoutes.PAY) { entry ->
        RentPayScreen(
            orderId = entry.arguments?.getString("id").orEmpty(),
            onDone = { nav.popBackStack() },
            onOpenVoucher = { nav.navigate(RentRoutes.voucher(it)) },
            onBack = { nav.popBackStack() },
        )
    }
    composable(RentRoutes.VOUCHER) { entry ->
        RentVoucherScreen(
            orderId = entry.arguments?.getString("id").orEmpty(),
            onBack = { nav.popBackStack() },
        )
    }
}
