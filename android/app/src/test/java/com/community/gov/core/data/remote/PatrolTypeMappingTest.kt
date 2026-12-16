package com.community.gov.core.data.remote

import com.community.gov.core.model.InspectionCategory
import com.community.gov.feature.inspection.InspectionRoutes
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * patrol_type（v1.7 后端码）与四个巡查类别是两套词表：0.7.3 正是因为只认枚举名，
 * 把 COMPLEX_PERIODIC 显示成「自建房商户日常巡查」。这里把两个方向的映射都钉住。
 */
class PatrolTypeMappingTest {

    @Test
    fun backendCode_mapsToDomainCategory() {
        assertEquals(InspectionCategory.SELF_BUILD_DAILY, categoryOfPatrolType("MERCHANT_DAILY"))
        assertEquals(InspectionCategory.BUILDING_PERIODIC, categoryOfPatrolType("COMPLEX_PERIODIC"))
        assertEquals(InspectionCategory.LICENSE_INSTANT, categoryOfPatrolType("LICENSE_INSTANT"))
        assertEquals(InspectionCategory.FIRE_ARCHIVE, categoryOfPatrolType("FIRE_ARCHIVE"))
        assertEquals(InspectionCategory.SELF_BUILD_DAILY, categoryOfPatrolType("UNKNOWN"))
    }

    @Test
    fun domainEnum_stillAcceptedForBackwardCompatibility() {
        assertEquals(InspectionCategory.BUILDING_PERIODIC, categoryOfPatrolType("BUILDING_PERIODIC"))
        assertEquals(InspectionCategory.SELF_BUILD_DAILY, categoryOfPatrolType("SELF_BUILD_DAILY"))
    }

    @Test
    fun routeParseCategory_acceptsBothVocabularies() {
        assertEquals(InspectionCategory.BUILDING_PERIODIC, InspectionRoutes.parseCategory("COMPLEX_PERIODIC"))
        assertEquals(InspectionCategory.SELF_BUILD_DAILY, InspectionRoutes.parseCategory("MERCHANT_DAILY"))
        assertEquals(InspectionCategory.FIRE_ARCHIVE, InspectionRoutes.parseCategory("FIRE_ARCHIVE"))
        assertEquals(InspectionCategory.SELF_BUILD_DAILY, InspectionRoutes.parseCategory(null))
    }

    @Test
    fun patrolTypeCodeOrFallback_onlyPassesKnownCodes() {
        assertEquals("MERCHANT_DAILY", patrolTypeCodeOrFallback(null))
        assertEquals("MERCHANT_DAILY", patrolTypeCodeOrFallback("NOPE"))
        assertEquals("FIRE_ARCHIVE", patrolTypeCodeOrFallback("FIRE_ARCHIVE"))
        assertEquals(4, PATROL_TYPE_CODES.size)
    }

    @Test
    fun categoryCodeToPatrolType_fallsBackToMerchantDaily() {
        assertEquals("MERCHANT_DAILY", patrolTypeCodeOfCategory("FACILITY"))
        assertEquals("MERCHANT_DAILY", patrolTypeCodeOfCategory("OTHER"))
    }
}
