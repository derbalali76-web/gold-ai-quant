package com.goldaiquant.app

import com.goldaiquant.app.PlanGate.V
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanGateTest {
    private class Mem : PlanGate.Store { val m = HashMap<String, String>()
        override fun get(k: String) = m[k]; override fun put(k: String, v: String) { m[k] = v } }
    private fun plan(fc: String, level: Double, other: Double?, seq: Int = 7, strength: String? = "MEDIUM", fin: String? = null) =
        LedgerPlans.Plan(seq, 0L, SimpleAdvice.Kind.WAIT, null, null, null, null, Long.MAX_VALUE, fin, rule = "VIEW-1.1", forecast = fc,
            level = level, other = other, strength = strength)
    private fun sig(higher: String? = null, range: Boolean = false, up: Boolean = false, dn: Boolean = false, z: Double? = null) =
        PlanGate.Sig(Noise.R(null, null, null, range, higher, up, dn, z), z, 0L)
    private fun go(p: LedgerPlans.Plan, hold: Boolean, px: Double, s: PlanGate.Sig? = null, st: PlanGate.Store = Mem(), ev: Boolean = false,
                   ceil: Double? = null, now: Long = 0L) = PlanGate.of(p, "XAU", hold, "HOURS", px, ev, s, ceil, st, now)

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

    /** The side changes after 15 minutes clearly outside, not with a tick; another plan starts fresh. */
    @Test fun theMiddleDoesNotFlicker() {
        val p = plan("DOWN", 3575.0, 3625.0); val st = Mem(); val min = 60_000L
        assertEquals(V.MID, go(p, true, 3600.0, st = st, now = 1 * min))
        assertEquals(V.MID, go(p, true, 3604.0, st = st, now = 2 * min))
        assertEquals(V.MID, go(p, true, 3612.0, st = st, now = 3 * min))
        assertEquals(V.MID, go(p, true, 3600.0, st = st, now = 10 * min))        // came back: cancelled
        assertEquals(V.MID, go(p, true, 3612.0, st = st, now = 11 * min))
        assertEquals(V.MID, go(p, true, 3612.0, st = st, now = 25 * min))
        assertEquals(V.GO, go(p, true, 3612.0, st = st, now = 26 * min))
        val a = plan("DOWN", 3575.0, 3625.0, seq = -1); val b = plan("DOWN", 3560.0, 3615.0, seq = -1)
        assertEquals(V.MID, go(a, true, 3600.0, st = st, now = 30 * min)); assertEquals(V.GO, go(b, true, 3603.0, st = st, now = 31 * min))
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
}
