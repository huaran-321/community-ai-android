package com.community.gov.feature.utility

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 抄表页的文案与草稿恢复判定。A-01 曾把 1015 的读数套到 1011 上，DEF-05 曾把电表单位写成「吨」，
 * 两处都在这里钉住：户号不匹配时只允许切页签或拒绝，绝不落到 APPLY。
 */
class UtilityDraftTest {

    @Test
    fun draftWithoutContentIsDropped() {
        assertEquals(DraftRestore.DROP, draftRestoreAction(hasDraft = false, matchedIndex = -1, proactive = false))
        assertEquals(DraftRestore.DROP, draftRestoreAction(hasDraft = false, matchedIndex = 3, proactive = true))
    }

    @Test
    fun matchedHouseholdIsApplied() {
        assertEquals(DraftRestore.APPLY, draftRestoreAction(hasDraft = true, matchedIndex = 0, proactive = false))
        assertEquals(DraftRestore.APPLY, draftRestoreAction(hasDraft = true, matchedIndex = 2, proactive = true))
    }

    @Test
    fun unmatchedHouseholdNeverApplies() {
        assertEquals(
            DraftRestore.SWITCH_TO_PROACTIVE,
            draftRestoreAction(hasDraft = true, matchedIndex = -1, proactive = false),
        )
        assertEquals(DraftRestore.REJECT, draftRestoreAction(hasDraft = true, matchedIndex = -1, proactive = true))
    }

    @Test
    fun money_keepsTwoDecimalsAndDashesForUnknown() {
        assertEquals("72.00", money(72.0))
        assertEquals("0.00", money(0.0))
        assertEquals("151.20", money(151.2))
        assertEquals("—", money(Double.NaN))
    }

    @Test
    fun qty_followsMeterUnit() {
        assertEquals("100.0 度", qty(100.0, "度"))
        assertEquals("22.0 吨", qty(22.0, "吨"))
        assertEquals("—", qty(Double.NaN, "吨"))
    }

    @Test
    fun meterName_distinguishesElectricFromWater() {
        assertEquals("电表", MeterName.of("度"))
        assertEquals("水表", MeterName.of("吨"))
        assertTrue(MeterName.of("") == "水表")
    }
}
