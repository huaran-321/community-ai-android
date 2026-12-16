package com.community.gov.feature.collection

import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.composable

object CollectionRoutes {
    const val ITEMS = "collection/items"
    const val QR = "collection/qr/{itemId}"
    const val CONFIRM = "collection/confirm/{itemId}"
    const val RECORDS = "collection/records"
    fun qr(itemId: String) = "collection/qr/" + itemId
    fun confirm(itemId: String) = "collection/confirm/" + itemId
}

fun NavGraphBuilder.collectionRoutes(nav: NavHostController) {
    composable(CollectionRoutes.ITEMS) {
        CollectionItemsScreen(
            onOpenQr = { nav.navigate(CollectionRoutes.qr(it)) },
            onOpenConfirm = { nav.navigate(CollectionRoutes.confirm(it)) },
            onOpenRecords = { nav.navigate(CollectionRoutes.RECORDS) },
            onBack = { nav.popBackStack() },
        )
    }
    composable(CollectionRoutes.QR) { entry ->
        CollectionQrScreen(
            itemId = entry.arguments?.getString("itemId").orEmpty(),
            onOpenConfirm = { nav.navigate(CollectionRoutes.confirm(it)) },
            onBack = { nav.popBackStack() },
        )
    }
    composable(CollectionRoutes.CONFIRM) { entry ->
        CollectionConfirmScreen(
            itemId = entry.arguments?.getString("itemId").orEmpty(),
            onDone = { nav.popBackStack(CollectionRoutes.ITEMS, false) },
            onBack = { nav.popBackStack() },
        )
    }
    composable(CollectionRoutes.RECORDS) {
        CollectionRecordsScreen(onBack = { nav.popBackStack() })
    }
}
