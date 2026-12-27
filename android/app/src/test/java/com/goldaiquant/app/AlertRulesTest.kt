package com.goldaiquant.app

import com.goldaiquant.app.AlertRules.Alert
import com.goldaiquant.app.AlertRules.Reading
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertRulesTest {
    private fun run(a: Alert, sides: List<Int>, ext: List<Int> = sides.map { 0 }): Pair<Alert, List<AlertRules.Event>> {
        var x = a; val all = ArrayList<AlertRules.Event>()
        sides.forEachIndexed { i, s -> val (n, e) = AlertRules.judge(x, Reading(s, ext[i]), 3600L * (i + 1), 7, 100.0 + i, 5L); x = n; all += e }
        return x to all
    }
    private val a = Alert(1, "EMA", "BTC", "H1")

    @Test fun theFirstReadingIsSilent() { assertTrue(run(a, listOf(1, 1, 1)).second.isEmpty()) }
    @Test fun aChangeOfSideIsSaidOnce() {
        val e = run(a, listOf(-1, -1, 1, 1, 0, 1, 0, -1)).second
        assertEquals(listOf(1, -1), e.map { it.side }); assertEquals(listOf(-1, 1), e.map { it.was }); assertEquals(3 * 3600L, e[0].bar)
    }
    @Test fun onlyTheWantedSide() { assertEquals(listOf(1, 1), run(a.copy(want = 1), listOf(-1, 1, -1, 1)).second.map { it.side }) }
    @Test fun theSameCandleIsNeverJudgedTwice() {
        val (x, _) = AlertRules.judge(a, Reading(-1, 0), 3600, 7, 1.0, 5); assertTrue(AlertRules.judge(x, Reading(1, 0), 3600, 7, 1.0, 5).second.isEmpty())
    }
    @Test fun otherNumbersStartAgainInSilence() {
        val (x, _) = AlertRules.judge(a, Reading(-1, 0), 3600, 7, 1.0, 5); val (y, e) = AlertRules.judge(x, Reading(1, 0), 7200, 8, 1.0, 5)
        assertTrue(e.isEmpty()); assertEquals(1, y.last)
    }
    @Test fun rsiSaysSeventyOnceUntilItCameBack() {
        val e = run(a.copy(what = "RSI"), listOf(1, 1, 1, 1, 0, 1, 1), listOf(0, 1, 0, 1, 0, 0, 1)).second
        assertEquals(2, e.size); assertTrue(e.all { it.ext && it.side == 1 })
    }
    @Test fun keptAndReadBack() {
        val (x, e) = run(a.copy(what = "G_TREND", asset = "XAU", frame = "D1", want = -1, on = false), listOf(1, -1))
        assertEquals(listOf(x, a), AlertRules.parse(AlertRules.write(listOf(x, a)))); assertEquals(e, AlertRules.parseLog(AlertRules.writeLog(e)))
        assertTrue(AlertRules.parse(null).isEmpty()); assertTrue(AlertRules.parse("1|NOPE|BTC|H1|0|1|0|0|0|0|0;broken").isEmpty())
    }
    @Test fun theWeekClosesOnMonday() { val x = AlertRules.nextClose(listOf(a.copy(frame = "W1")), 1_798_350_000L)!!; assertEquals(java.time.DayOfWeek.MONDAY, java.time.Instant.ofEpochSecond(x).atZone(java.time.ZoneOffset.UTC).dayOfWeek); assertTrue(x - 1_798_350_000L in 1L..604_800L) }
    @Test fun noAlertOnFifteenMinutes() { assertTrue(AlertRules.parse("1|EMA|BTC|M15|0|1|0|0|0|0|0").isEmpty()) }
    @Test fun theNextCandle() { assertEquals(7200L, AlertRules.nextClose(listOf(a, a.copy(frame = "D1")), 3700)); assertEquals(null, AlertRules.nextClose(listOf(a.copy(on = false)), 3700)) }
    @Test fun goldHasNoVolumeAlert() { assertTrue(AlertRules.needs("G_VOLUME", "XAU", emptyList()).isEmpty()); assertEquals(1, AlertRules.needs("RSI", "XAU", emptyList()).size) }
    /** 2026-12-27: the closed candle is looked for again for five minutes when its source is late, never without end. */
    @Test fun aLateCandleIsLookedForAgain() { val x = a.copy(on = true, bar = 7200L)   // hour 02:00, so the next one closes at 04:00
        fun at(t: Long, y: AlertRules.Alert = x) = AlertRules.late(listOf(y), t)
        assertEquals("H1", x.frame); assertTrue(!at(14_399)); assertTrue(at(14_400)); assertTrue(at(14_700)); assertTrue(!at(14_701))
        assertTrue(!at(14_400, x.copy(bar = 0))); assertTrue(!at(14_400, x.copy(on = false))); assertTrue(!at(14_400, x.copy(bar = 10_800))) }
}
