package com.goldaiquant.app

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** owner 2026-12-26 (mockup «نعم»): free until three months after the launch, at least 30 days for everyone. The server
 *  decides; this only reads the dates. Days are UTC, as on the server, so everybody sees the same date. */
object FreeUse {
    private fun t(s: String?): Instant? = try { s?.let { Instant.parse(it) } } catch (_: Exception) { null }

    fun isLaunch(start: String?, ends: String?): Boolean {
        val a = t(start) ?: return false; val b = t(ends) ?: return false
        return ChronoUnit.DAYS.between(a, b) > 45
    }

    /** «30 أبريل» from an instant or a plain day; null when it cannot be read. */
    fun day(s: String?, locale: Locale): String? {
        val d = t(s)?.atZone(ZoneOffset.UTC)?.toLocalDate()
            ?: try { s?.let { LocalDate.parse(it) } } catch (_: Exception) { null } ?: return null
        return d.format(DateTimeFormatter.ofPattern(if (locale.language == "en") "MMMM d" else "d MMMM", locale))
    }

    /** The reminder, once, in the last month of the launch months — not for an ordinary 30-day trial. */
    fun remind(s: Account.Status?): Boolean =
        s != null && s.launched && s.launchFree && (s.trialDaysLeft ?: 999) <= 30
}
