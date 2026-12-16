package com.community.gov.navigation

import com.community.gov.feature.agent.AgentRoutes
import com.community.gov.feature.collection.CollectionRoutes
import com.community.gov.feature.inspection.InspectionRoutes
import com.community.gov.feature.patrol.PatrolRoutes
import com.community.gov.feature.rent.RentRoutes
import com.community.gov.feature.utility.UtilityRoutes

object ModuleRoutes {
    fun entryFor(key: String): String = when (key) {
        "collection" -> CollectionRoutes.ITEMS
        "utility_staff" -> UtilityRoutes.STAFF
        "utility_resident" -> UtilityRoutes.MINE
        "rent" -> RentRoutes.ENTRY
        "inspection" -> InspectionRoutes.ENTRY
        "patrol" -> PatrolRoutes.ENTRY
        "agent" -> AgentRoutes.ENTRY
        else -> Routes.module(key)
    }
}
