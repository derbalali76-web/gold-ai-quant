package com.goldaiquant.app

import com.goldaiquant.app.PlanGate.V
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanGateTest {
    private fun plan(fc: String, level: Double, other: Double?, seq: Int = 7, strength: String? = "MEDIUM", fin: String? = null) =
        LedgerPlans.Plan(seq, 0L, SimpleAdvice.Kind.WAIT, null, null, null, null, Long.MAX_VALUE, fin, rule = "VIEW-1.1", forecast = fc,
            level = level, other = other, strength = strength)
    private fun sig(higher: String? = null, range: Boolean = false, up: Boolean = false, dn: Boolean = false, z: Double? = null) =
        PlanGate.Sig(Noise.R(null, null, null, range, higher, up, dn, z), z, emptyList(), 0L)
    private fun go(p: LedgerPlans.Plan, hold: Boolean, px: Double, s: PlanGate.Sig? = null, ev: Boolean = false,
                   ceil: Double? = null) = PlanGate.of(p.copy(price = p.price ?: px), "XAU", hold, "HOURS", px, ev, s, ceil)

    /** The owner's screenshot of 2026-12-28: 3601.73 between 3575.65 and 3626.08 (52 %). */
    @Test fun theOwnersScreenIsAWait() {
        val p = plan("DOWN", 3575.65, 3626.08)
        assertEquals(V.MID, go(p, true, 3601.73)); assertTrue(V.MID.wait)
        assertEquals(V.GO, go(p, true, 3618.0)); assertTrue(!V.GO.wait)
        assertEquals(V.GO, go(p, true, 3601.73, sig(z = -2.4)))              // a real move its way
    }

    @Test fun everyWaitOfTheCard() {
        val dn = plan("DOWN", 3575.65, 3626.08); val up = plan("UP", 3626.08, 3575.65)
        assertEquals(V.AGAINST, go(dn, true, 3618.0, sig(higher = "UP"))); assertEquals(V.GO, go(dn, true, 3618.0, sig(higher = "UP", dn = true)))
        assertEquals(V.WEAK_HOLD, go(plan("DOWN", 3575.65, 3626.08, strength = "WEAK"), true, 3618.0))
        assertEquals(V.GO, go(plan("DOWN", 3575.65, 3626.08, strength = "WEAK"), false, 3618.0))
        assertEquals(V.WEAK_CASH, go(plan("UP", 3626.08, 3575.65, strength = "WEAK"), false, 3585.0))
        assertEquals(V.EVENT, go(dn, true, 3618.0, ev = true)); assertEquals(V.GO, go(dn, false, 3618.0, ev = true))
        assertEquals(V.CEILING, go(up, false, 3585.0, ceil = 3590.0)); assertEquals(V.GO, go(up, true, 3585.0, ceil = 3590.0))
        assertEquals(V.NO_SUPPORT, go(plan("UP", 3626.08, null), false, 3585.0))
        assertEquals(V.STALE, go(dn, true, 3627.0)); assertEquals(V.BROKEN, go(dn, true, 3570.0))
        assertEquals(V.AT, go(dn, true, 3576.0)); assertEquals(V.HIT, go(dn, false, 3576.0))
        assertEquals(null, go(dn.copy(level = null), true, 3600.0))
    }

    private val q = 15 * 60_000L
    private fun closes(vararg c: Double) = PlanGate.Sig(null, null, c.mapIndexed { k, v -> (k + 1) * q to v }, c.size * q)

    /** Two phones, 2026-12-28 12:09: the same plan and candles give the same answer, whatever each saw before and holds. */
    @Test fun everyPhoneSaysTheSame() {
        val p = plan("DOWN", 3575.65, 3626.08).copy(price = 3606.5)         // first seen outside the middle
        val s = closes(3606.0, 3601.26)
        assertEquals(V.MID, go(p, true, 3600.59, s)); assertEquals(V.MID, go(p, false, 3600.59, s)); assertEquals(V.MID, go(p, true, 3603.9, s))
    }

    /** Only closed quarter hours count; it leaves by a real margin and comes back with a close inside. */
    @Test fun theMiddleDoesNotFollowTicks() {
        val p = plan("DOWN", 3575.0, 3625.0).copy(price = 3600.0)
        assertEquals(V.MID, go(p, true, 3612.0, closes(3601.0)))             // a tick away: still the last close
        assertEquals(V.MID, go(p, true, 3606.0, closes(3601.0, 3606.0)))     // 62 %: not yet a real margin
        assertEquals(V.GO, go(p, true, 3609.0, closes(3601.0, 3609.0)))
        assertEquals(V.GO, go(p, true, 3604.0, closes(3601.0, 3609.0, 3604.0)))
        assertEquals(V.MID, go(p, true, 3601.0, closes(3601.0, 3609.0, 3601.0)))
// six hours later an old visit to the middle is forgotten
        assertEquals(V.GO, go(p, true, 3608.0, closes(3600.0, *DoubleArray(24) { 3608.0 })))
    }

    /** «وصل السعر الى 3600 فقال اشتر وبع في 3626 ثم لحظات قال تغير بع الان»: the plan is recorded again on the other side. */
    @Test fun aNewPlanInTheMiddleIsStillAWait() {
        val s = closes(3603.28, 3601.26, 3598.0, 3596.0, 3601.0, 3596.5)
        for (hold in listOf(true, false)) for (px in listOf(3596.0, 3598.5, 3601.0)) {
            assertEquals(V.MID, go(plan("UP", 3626.08, 3575.65, seq = 1), hold, px, s))
            assertEquals(V.MID, go(plan("DOWN", 3575.65, 3626.08, seq = 2), hold, px, s))
        }
    }

    /** Candles that jump over the band (59 % → 42 %) are in the middle too; a real move of the range is not. */
    @Test fun jumpingOverTheMiddleIsAWait() {
        val p = plan("DOWN", 3575.0, 3625.0).copy(price = 3596.0, at = -1)
        assertEquals(V.MID, go(p, true, 3596.0, closes(3606.0, 3604.5, 3596.0)))
        assertEquals(V.GO, go(p, true, 3590.0, closes(3610.0, 3590.0)))
        assertEquals(V.GO, go(p, true, 3596.0, closes(3590.0, 3592.0, 3596.0)))          // came from below and never reached it
        assertEquals(V.MID, go(p.copy(price = 3600.4, at = 3 * q + 60_000), true, 3600.4, closes(3590.0, 3592.0, 3596.0)))   // recorded in the middle
    }

    @Test fun theSameQuarterHourForEveryone() {
        val t0 = 1_798_455_600L / 900 * 900                                 // a quarter hour, in seconds
        fun bars(step: Long, n: Int, end: Long) = (0 until n).map { k -> val t = end - step * (n - k); LocalEngine.Bar(t, 100.0, 101.0, 99.0, 100.0 + k % 3, 1.0, 0.5) }
        val h = bars(3600, 200, t0 / 3600 * 3600); val m = bars(900, 300, t0)
        val a = PlanGate.sig(h, m, (t0 + 300) * 1000)!!; val b = PlanGate.sig(h, m, (t0 + 1190) * 1000)!!
        assertEquals(a, b); assertEquals(t0 * 1000, a.cut)
        assertEquals(PlanGate.sig(h, m.dropLast(1), (t0 + 100) * 1000), PlanGate.sig(h, m, (t0 + 100) * 1000))     // one phone already has the new candle
        assertEquals(null, PlanGate.sig(h, m.dropLast(2), (t0 + 400) * 1000))                                    // old candles: not used
    }

    /** The notice of 2026-12-28 11:10: the forecast turned at 3603 between the same two levels. */
    @Test fun aTurnedForecastIsNotAMovedZone() = kotlinx.coroutines.runBlocking {
        val old = "DOWN|3575.26|3575.65"; val p = plan("UP", 3626.08, 3575.65)
        suspend fun at(px: Double) = PlanGate.news(old, "UP", 3626.08, 3637.42, 3626.08) { go(p, true, px) }
        assertEquals(PlanGate.News.LATER, at(3602.0))                       // the middle: the card says wait, no notice
        assertEquals(PlanGate.News.FLIP, at(3612.0))
        assertEquals(PlanGate.News.LATER, PlanGate.news(old, "UP", 3626.08, 3637.42, 3626.08) { null })   // no live price yet
        val same = "UP|3626.08|3637.42"
        assertEquals(PlanGate.News.DRIFT, PlanGate.news(same, "UP", 3626.5, 3637.0, 3626.5) { null })
        assertEquals(PlanGate.News.MOVED, PlanGate.news(same, "UP", 3640.0, 3650.0, 3640.0) { null })
        assertEquals(PlanGate.News.FIRST, PlanGate.news(null, "UP", 1.0, 2.0, 1.0) { null })
    }

    /** SOL week, 2026-12-29: «79 %» was said at 60.40 (62.02 against 56.76) and still shown at 58.86. */
    @Test fun aPercentageThePriceLeftBehindIsNotShown() {
        val p = plan("UP", 62.02, 56.76).copy(price = 60.40, grade = "A", gradePct = 79, reach = 0.44)
        fun v(px: Double, hold: Boolean = false, hz: String = "WEEK") = PlanGate.of(p, "SOL", hold, hz, px, false, null, null)
        assertEquals(V.GO, v(60.40)); assertEquals(V.GO, v(61.0)); assertEquals(V.GO, v(60.36))
        assertEquals(V.DRIFT, v(58.86)); assertEquals(V.DRIFT, v(58.86, true)); assertTrue(V.DRIFT.wait && PlanGate.unlit(V.DRIFT))
        assertEquals(null, PlanGate.fresh(p, "WEEK", 58.86).gradePct); assertEquals(null, PlanGate.fresh(p, "WEEK", 58.86).reach)
        assertEquals(79, PlanGate.fresh(p, "WEEK", 60.40).gradePct)
        assertEquals(V.STALE, v(56.0))                                               // past the other level: said already
        // the last closed quarter hour decides, the same on every phone
        assertEquals(V.GO, PlanGate.of(p, "SOL", false, "WEEK", 58.86, false, closes(60.4), null))
        // no grade: the week only once the level is no longer the nearer one, the hours never (said again every hour)
        val n = p.copy(grade = null, gradePct = null)
        assertEquals(V.GO, PlanGate.of(n, "SOL", false, "WEEK", 59.6, false, null, null)); assertEquals(V.DRIFT, PlanGate.of(n, "SOL", false, "WEEK", 58.86, false, null, null))
        assertTrue(!PlanGate.drifted(n, "HOURS", 58.86)); assertTrue(!PlanGate.drifted(p.copy(local = true), "WEEK", 58.86))
        // a buyer waiting for a lower support keeps his level
        val d = plan("DOWN", 58.0, 64.0).copy(price = 59.0, grade = "A", gradePct = 79)
        assertEquals(V.GO, PlanGate.of(d, "SOL", false, "WEEK", 61.0, false, null, null)); assertEquals(V.DRIFT, PlanGate.of(d, "SOL", true, "WEEK", 61.0, false, null, null))
    }
}
