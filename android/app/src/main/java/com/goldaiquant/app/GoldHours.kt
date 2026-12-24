package com.goldaiquant.app

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** owner 2026-12-24 (mockup «نعم»): gold market hours — the weekly close, the exchange holidays (CME Globex full
 *  closures, cmegroup.com/trading-hours) and an early close or pause seen from the price itself.
 *  Keep in step with backend/goldquant/market_hours.py. Add the next year's holidays each December. */
object GoldHours {
    /** Full-closure days (UTC date) → name. */
    val HOLIDAYS: Map<LocalDate, Int> = mapOf(
        LocalDate.of(2026, 12, 25) to R.string.hol_christmas,
        LocalDate.of(2027, 1, 1) to R.string.hol_new_year,
        LocalDate.of(2027, 3, 26) to R.string.hol_good_friday,
        LocalDate.of(2027, 12, 24) to R.string.hol_christmas,
    )

    /** A price that has not moved for this long while the market should be open is shown as paused. */
    const val PAUSE_MS = 30L * 60 * 1000

    fun holiday(ns: Long): Int? {
        val z = Instant.ofEpochSecond(ns).atZone(ZoneOffset.UTC)
        return HOLIDAYS[z.toLocalDate()]?.takeIf { z.hour < 22 }   // the next session opens at 22:00 UTC
    }

    fun weekendClosed(ns: Long): Boolean {
        val z = Instant.ofEpochSecond(ns).atZone(ZoneOffset.UTC)
        val d = z.dayOfWeek.value; val h = z.hour  // Mon = 1 .. Sun = 7
        return d == 6 || (d == 7 && h < 22) || (d == 5 && h >= 21)
    }

    fun closed(ns: Long): Boolean = weekendClosed(ns) || holiday(ns) != null

    /** The holiday shown on a closed screen: today's, or the one the current weekend close belongs to. */
    fun holidayNear(ns: Long): Int? {
        var t = ns
        repeat(4 * 24) { holiday(t)?.let { return it }; if (!closed(t)) return null; t -= 900 }
        return null
    }

    /** When the market opens again (epoch seconds), or null if it is open. */
    fun reopens(ns: Long): Long? {
        if (!closed(ns)) return null
        var t = ns - ns % 900
        repeat(7 * 24 * 4) { t += 900; if (!closed(t)) return t }
        return null
    }
}
