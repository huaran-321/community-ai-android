package com.community.gov.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

/** 金额与时间文案是 29 个页面共用的唯一口径，改错会全站显示错。 */
class TimeTextTest {

    @Test
    fun centsToText_padsTwoDecimals() {
        assertEquals("120.00", TimeText.centsToText(12000))
        assertEquals("0.05", TimeText.centsToText(5))
        assertEquals("129.20", TimeText.centsToText(12920))
    }

    @Test
    fun centsToText_keepsMinusForRefund() {
        assertEquals("-129.20", TimeText.centsToText(-12920))
    }

    @Test
    fun money_addsYuanSign() {
        assertEquals("¥129.20", TimeText.money(12920))
    }

    @Test
    fun yuan_convertsCentsToDouble() {
        assertEquals(129.2, TimeText.yuan(12920), 0.0001)
    }

    @Test
    fun iso_blankGivesDash() {
        assertEquals("—", TimeText.iso(null))
        assertEquals("—", TimeText.iso("  "))
    }

    @Test
    fun iso_oldOffsetDateTime_becomesMonthDayHourMinute() {
        assertEquals("01-02 03:04", TimeText.iso("2025-01-02T03:04:05+08:00"))
    }

    @Test
    fun iso_utcInstant_isConvertedNotEchoed() {
        val text = TimeText.iso("2025-01-02T03:04:05Z")
        assertTrue("应转换为本地 MM-dd HH:mm，实际 " + text, Regex("\\d{2}-\\d{2} \\d{2}:\\d{2}").matches(text))
    }

    @Test
    fun iso_todayAndYesterday_useRelativeWords() {
        val zone = ZoneId.systemDefault()
        val today = ZonedDateTime.now(zone).withHour(9).withMinute(30).withSecond(0).withNano(0)
        assertEquals("今天 09:30", TimeText.iso(today.toOffsetDateTime().toString()))
        val yesterday = today.minusDays(1)
        assertEquals("昨天 09:30", TimeText.iso(yesterday.toOffsetDateTime().toString()))
    }

    @Test
    fun iso_unparsable_isReturnedAsIs() {
        assertEquals("刚刚", TimeText.iso("刚刚"))
    }
}
