package com.goldaiquant.app

import org.junit.Assert.*
import org.junit.Test

/** owner 2026-12-29 «التطبيق يلاحق السعر»: 3589 → 3575 → 3571 while gold came down. */
class KeptLevelTest {
    private fun plan(fc: String, lv: Double, ot: Double) = LedgerPlans.Plan(9, 0L, SimpleAdvice.Kind.WAIT_DIP, 3600.0, lv, null, null,
        Long.MAX_VALUE, null, "VIEW-1.1", forecast = fc, level = lv, other = ot)
    private val body = """{"at":"2026-12-28T08:00:00Z","plans":{},"kept":{"XAU":{"seq":5,"at":"2026-12-28T06:02:00Z","level":3589.38,"other":3626.08,
        "zone_low":3583.13,"zone_high":3589.38,"invalid":3577.0,"strength":"STRONG","reach":0.5,"bounce":53.2,"price":3606.0,"touched":false,"recorded":false}}}"""
    private val k = LedgerPlans.parseKept(body)["XAU"]!!
    private fun at(p: LedgerPlans.Plan, px: Double?, kk: LedgerPlans.Kept = k) = LedgerPlans.keep(p, kk, px, true)!!

    @Test fun aLowerLevelDoesNotReplaceIt() {
        val p = at(plan("DOWN", 3575.65, 3626.0), 3599.0)
        assertEquals(3589.38, p.level!!, 1e-9); assertEquals(5, p.seq); assertFalse(p.keptRecorded); assertNotNull(p.keptSince)
    }
    @Test fun aNearerLevelAndARiseWin() {
        assertEquals(3595.0, at(plan("DOWN", 3595.0, 3626.0), 3612.0).level!!, 1e-9)
        assertEquals("UP", at(plan("UP", 3613.0, 3575.0), 3596.0).forecast)
    }
    @Test fun theWholeZoneIsTheBuyZone() {
        for (px in listOf(3590.5, 3588.0, 3582.0)) {
            val p = at(plan("UP", 3605.0, 3571.0), px)
            assertEquals(3589.38, p.level!!, 1e-9)
            assertEquals(PlanGate.V.HIT, PlanGate.of(p, "XAU", false, "HOURS", px, false, null, null))
        }
        assertEquals(3571.3, at(plan("DOWN", 3571.3, 3612.0), 3578.0).level!!, 1e-9)       // through the zone
    }
    @Test fun afterTheVisitThePlanOfNow() {
        val t = k.copy(touched = true)
        assertEquals(3575.65, at(plan("DOWN", 3575.65, 3626.0), 3596.0, t).level!!, 1e-9)
        assertEquals(3589.38, at(plan("DOWN", 3575.65, 3626.0), 3588.0, t).level!!, 1e-9)
        assertEquals(3575.65, at(plan("DOWN", 3575.65, 3700.0), 3627.0).level!!, 1e-9)     // its other level was reached
    }
    @Test fun sameLevelKeepsItsClockAndTheRecord() {
        val p = at(plan("DOWN", 3589.38, 3626.0), 3606.0)
        assertTrue(p.keptRecorded); assertEquals(k.plan.keptSince, p.keptSince); assertEquals(9, p.seq)
    }
    @Test fun anOldFileHasNone() = assertTrue(LedgerPlans.parseKept("{}").isEmpty())

    /** owner 2026-12-29 «تعارض في الخطة واضح»: 3597.56 over 3593.37 — the holder read «منطقة بيع», the buyer «شراء عند 3593». */
    @Test fun soNearTheSupportNobodySells() {
        val p = plan("DOWN", 3593.37, 3634.87)
        fun v(hold: Boolean, px: Double) = PlanGate.of(p, "XAU", hold, "HOURS", px, false, null, null)
        for (h in listOf(true, false)) { assertEquals(PlanGate.V.NEAR, v(h, 3597.56)); assertNotEquals(PlanGate.V.NEAR, v(h, 3611.0)) }
        assertTrue(PlanGate.V.NEAR.wait); assertTrue(PlanGate.unlit(PlanGate.V.HIT)); assertFalse(PlanGate.unlit(PlanGate.V.GO)); assertTrue(PlanGate.quietSell(PlanGate.V.AT)); assertEquals(PlanGate.V.AT, v(true, 3594.0)); assertEquals(PlanGate.V.HIT, v(false, 3594.0))
    }
    @Test fun theHolderReadsTheSameLevel() {
        val s = LedgerPlans.keep(plan("DOWN", 3575.65, 3626.0).copy(kind = SimpleAdvice.Kind.SELL_REBUY, sellAt = 3594.5), k, 3594.5, true, true)!!
        assertEquals(3589.38, s.level!!, 1e-9); assertEquals(3589.38, s.buyAt!!, 1e-9); assertEquals(SimpleAdvice.Kind.SELL_REBUY, s.kind)
        assertEquals(9, s.seq); assertTrue(s.keptRecorded); assertEquals(PlanGate.V.NEAR, PlanGate.of(s, "XAU", true, "HOURS", 3594.5, false, null, null))
        assertEquals(PlanGate.V.AT, PlanGate.of(s, "XAU", true, "HOURS", 3585.0, false, null, null))
        assertEquals("UP", LedgerPlans.keep(plan("UP", 3613.0, 3575.0), k, 3588.0, true, true)!!.forecast)
    }
    @Test fun theZoneOfThePlanIsOnTheMap() {
        val m = ZoneMap.build(listOf(ZoneMap.Item(3602.0, 3602.0, "HOURS", 3, false), ZoneMap.Item(3572.0, 3572.0, "HOURS", 3, false),
            ZoneMap.Item(3586.0, 3586.0, "WEEK", 3, false)), 3597.5, 10.0)
        val w = ZoneMap.withPlan(m, 3582.4, 3593.4, true, "STRONG", 3597.5)
        assertEquals(3593.4, w.downTrigger!!.high, 1e-9); assertEquals(listOf("HOURS", "WEEK"), w.downTrigger!!.frames)
        assertTrue(w.downNext!!.high < 3575); assertEquals(m.upTrigger, w.upTrigger); assertEquals(m.below.size, w.below.size)
        val i = ZoneMap.withPlan(m, 3582.4, 3593.4, true, "STRONG", 3590.0)
        assertEquals(i.inside, i.downTrigger); assertFalse(i.inside in i.above)
    }
}
