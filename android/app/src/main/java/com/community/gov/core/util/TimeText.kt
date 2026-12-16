package com.community.gov.core.util

import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 后端时间是 ISO8601（带时区），页面沿用原来的展示文案（"今天 09:30" / "11-16 14:20"），
 * 所以时区转换只在这一层做，UI 不改。
 */
object TimeText {
    private val zone: ZoneId = ZoneId.systemDefault()
    private val hm: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
    private val mdhm: DateTimeFormatter = DateTimeFormatter.ofPattern("MM-dd HH:mm")

    fun iso(raw: String?): String {
        if (raw.isNullOrBlank()) return "—"
        val local = runCatching { OffsetDateTime.parse(raw).atZoneSameInstant(zone) }.getOrNull()
            ?: runCatching { Instant.parse(raw).atZone(zone) }.getOrNull()
            ?: return raw
        return when (local.toLocalDate()) {
            LocalDate.now(zone) -> "今天 " + local.format(hm)
            LocalDate.now(zone).minusDays(1) -> "昨天 " + local.format(hm)
            else -> local.format(mdhm)
        }
    }

    /** 金额统一由后端给整数分，这里只做展示换算。 */
    fun yuan(cents: Long): Double = cents / 100.0

    fun money(cents: Long): String = "¥" + centsToText(cents)

    fun centsToText(cents: Long): String {
        val negative = cents < 0
        val abs = kotlin.math.abs(cents)
        val text = (abs / 100) .toString() + "." + (abs % 100).toString().padStart(2, '0')
        return if (negative) "-" + text else text
    }
}
