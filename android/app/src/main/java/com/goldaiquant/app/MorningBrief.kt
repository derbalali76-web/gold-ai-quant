package com.goldaiquant.app

import android.content.Context
import android.content.SharedPreferences
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime

/** owner 2026-12-21 (mockup «نعم»): «الملخص الصباحي» — one notification each morning at the chosen time (08:00 by
 *  default): gold first, then two more followed assets, with their price and zone, one sentence of what the market note
 *  says, and yesterday's result in «صفقاتنا» (buys and sells closed yesterday, UTC). Written on the phone by SignalWorker. */
object MorningBrief {
    const val ON = "morning_on"
    const val AT = "morning_at_min"
    const val SENT = "morning_sent_day"

    /** Due now: on, the chosen minute has passed today (local), before noon-ish (4 h late at most), not sent today. */
    fun due(p: SharedPreferences, now: ZonedDateTime = ZonedDateTime.now()): Boolean {
        if (!p.getBoolean(ON, true)) return false
        val at = p.getInt(AT, 480)
        val m = now.hour * 60 + now.minute
        return m >= at && m < at + 240 && p.getString(SENT, null) != now.toLocalDate().toString()
    }

    fun markSent(p: SharedPreferences, now: ZonedDateTime = ZonedDateTime.now()) =
        p.edit().putString(SENT, now.toLocalDate().toString()).apply()

    /** Assets for the summary: gold first if followed, then the others, three at most. */
    fun assets(follow: Collection<String>): List<String> =
        (listOf("XAU").filter { it in follow } + Assets.ALL.filter { it != "XAU" && it in follow }).take(3)

    /** The first sentence of the note's explanation (≤ 160 characters). */
    fun firstSentence(t: String): String {
        val x = t.trim()
        val i = x.indexOfAny(charArrayOf('.', '!', '?', '؟', '\n'))
        val s = if (i in 20..200) x.substring(0, i + 1) else x
        return if (s.length > 160) s.take(157).trimEnd() + "…" else s
    }

    data class Day(val wins: Int, val losses: Int, val net: Double)

    /** Trades of «صفقاتنا» (buys + sells) closed on [day] (UTC). */
    fun yesterday(buys: OurTrades.Stats?, sells: OurTrades.Stats?, day: LocalDate = LocalDate.now(ZoneOffset.UTC).minusDays(1)): Day? {
        val d = day.toString()
        val closed = listOfNotNull(buys, sells).flatMap { it.wins + it.stops }.filter { it.closed.startsWith(d) }
        if (closed.isEmpty()) return null
        return Day(closed.count { it.pct > 0 }, closed.count { it.pct <= 0 }, closed.sumOf { it.pct })
    }
}
