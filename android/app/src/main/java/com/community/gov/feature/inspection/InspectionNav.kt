package com.community.gov.feature.inspection

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.community.gov.app.AppContainer
import com.community.gov.core.model.InspectionCategory

object InspectionRoutes {
    const val ENTRY = "inspection/categories"
    const val CATEGORIES = "inspection/categories"
    const val NEW = "inspection/new/{category}"
    const val RECORDS = "inspection/records?category={category}"
    const val RECORD_DETAIL = "inspection/record/{id}"
    const val HAZARD = "inspection/hazard/{recordId}"

    /** 新记录尚未落库时的临时标识，D5 用它区分“随新记录保存”与“追加到已有记录”。 */
    const val NEW_RECORD_ID = "NEW"

    fun newRecord(category: InspectionCategory) = "inspection/new/" + category.name

    fun records(category: InspectionCategory? = null): String =
        if (category == null) "inspection/records" else "inspection/records?category=" + category.name

    fun record(id: String) = "inspection/record/" + id

    fun hazard(recordId: String) = "inspection/hazard/" + recordId

    // 兼容两种入参：路由里的枚举名（SELF_BUILD_DAILY）与后端 v1.7 的 patrol_type 码（MERCHANT_DAILY）。
    fun parseCategory(raw: String?): InspectionCategory = when (raw) {
        "MERCHANT_DAILY" -> InspectionCategory.SELF_BUILD_DAILY
        "COMPLEX_PERIODIC" -> InspectionCategory.BUILDING_PERIODIC
        else -> InspectionCategory.values().firstOrNull { it.name == raw } ?: InspectionCategory.SELF_BUILD_DAILY
    }

    fun isCategoryToken(raw: String?): Boolean =
        InspectionCategory.values().any { it.name == raw }
}

fun NavGraphBuilder.inspectionRoutes(nav: NavHostController) {
    composable(InspectionRoutes.CATEGORIES) {
        InspectionCategoryScreen(
            onOpenRecords = { nav.navigate(InspectionRoutes.records(it)) },
            onNewRecord = { nav.navigate(InspectionRoutes.newRecord(it)) },
            onBack = { nav.popBackStack() },
        )
    }

    composable(
        route = InspectionRoutes.NEW,
        arguments = listOf(
            navArgument("category") {
                type = NavType.StringType
                defaultValue = ""
            },
        ),
    ) { entry ->
        val raw = entry.arguments?.getString("category")
        val saved = entry.savedStateHandle
        val hazardCount by saved.getStateFlow("hazardCount", 0).collectAsState()
        val hazardAdded by saved.getStateFlow("hazardAdded", 0).collectAsState()
        val createdRecordId by saved.getStateFlow<String?>("createdRecordId", null).collectAsState()
        InspectionNewScreen(
            category = InspectionRoutes.parseCategory(raw),
            routeCategoryValid = InspectionRoutes.isCategoryToken(raw),
            hazardCount = hazardCount,
            hazardAdded = hazardAdded,
            createdRecordId = createdRecordId,
            onRecordCreated = { id ->
                saved["createdRecordId"] = id
                AppContainer.inspection.reload()
            },
            onOpenHazard = { targetId -> nav.navigate(InspectionRoutes.hazard(targetId)) },
            onBack = { nav.popBackStack() },
        )
    }

    composable(
        route = InspectionRoutes.RECORDS,
        arguments = listOf(
            navArgument("category") {
                type = NavType.StringType
                defaultValue = ""
            },
        ),
    ) { entry ->
        val raw = entry.arguments?.getString("category")
        InspectionRecordsScreen(
            initialCategory = InspectionCategory.values().firstOrNull { it.name == raw },
            onOpenRecord = { nav.navigate(InspectionRoutes.record(it)) },
            onNewRecord = { nav.navigate(InspectionRoutes.newRecord(it)) },
            onBack = { nav.popBackStack() },
        )
    }

    composable(InspectionRoutes.RECORD_DETAIL) { entry ->
        InspectionRecordDetailScreen(
            recordId = entry.arguments?.getString("id").orEmpty(),
            onOpenHazard = { nav.navigate(InspectionRoutes.hazard(it)) },
            onBack = { nav.popBackStack() },
        )
    }

    composable(InspectionRoutes.HAZARD) { entry ->
        InspectionHazardScreen(
            recordId = entry.arguments?.getString("recordId").orEmpty(),
            onSubmit = { count ->
                val prev = nav.previousBackStackEntry
                if (prev != null) {
                    val current = prev.savedStateHandle.get<Int>("hazardCount") ?: 0
                    prev.savedStateHandle["hazardCount"] = current + count
                    prev.savedStateHandle["hazardAdded"] = count
                }
                nav.popBackStack()
            },
            onBack = { nav.popBackStack() },
        )
    }
}
