package com.goldaiquant.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ZoneMapTest {
    private fun i(p: Double, f: String, t: Int = 1, s: Boolean = false) = ZoneMap.Item(p, p, f, t, s)

    @Test fun weekAndHoursResistancesBecomeOneZone() {
        // the owner's screenshots: week 3627.67, hours 3636.58, price 3620, ATR H1 ≈ 15
        val m = ZoneMap.build(listOf(i(3627.67, "WEEK"), i(3636.58, "HOURS", s = true), i(3655.0, "HOURS"),
            i(3601.0, "HOURS"), i(3570.8, "WEEK")), 3620.0, 15.0)
        val z = m.upTrigger!!
        assertEquals(listOf("HOURS", "WEEK"), z.frames)
        assertTrue(z.low < 3627.67 && z.high > 3636.58 && z.high - z.low < 15.0)
        assertEquals(3655.0, m.upNext!!.mid, 1e-9)
        assertEquals(3601.0, m.downTrigger!!.mid, 1e-9)
        assertEquals(3570.8, m.downNext!!.mid, 1e-9)
    }

    @Test fun zonesNeverOverlapAndStayNarrow() {
        val pts = listOf(3602.0, 3610.0, 3618.0, 3626.0, 3635.0, 3644.0, 3652.0, 3653.0).map { i(it, "HOURS") }
        val m = ZoneMap.build(pts, 3614.7, 25.0)
        val all = (m.above + m.below).distinct().sortedBy { it.low }
        assertTrue(all.zipWithNext().all { (a, b) -> a.high < b.low })
        assertTrue(all.all { it.high - it.low <= 25.0 * 1.5 + 1e-9 })
    }

    @Test fun insideZoneIsOnOneSideOnly() {
        val m = ZoneMap.build(listOf(i(3612.0, "HOURS"), i(3640.0, "HOURS"), i(3590.0, "HOURS")), 3613.0, 10.0)
        // price 3613 inside [3610.5–3613.5], above its middle → it is the support under the price
        assertEquals(3612.0, m.downTrigger!!.mid, 1e-9)
        assertEquals(3640.0, m.upTrigger!!.mid, 1e-9)
    }

    /** The owner's Sunday screenshot: flat weekend candles made the hourly move 0.84 $, and one level three zones. */
    @Test fun aClosedGoldMarketDoesNotSplitOneLevel() {
        val l = listOf(3862.0, 3641.3, 3640.6, 3639.3, 3638.4, 3601.0).map { i(it, "HOURS") }
        val z = ZoneMap.build(l, 3639.8, ZoneMap.unit(true, 0.84, 3639.8))
        assertEquals(1, (z.above + z.below).distinct().count { it.mid in 3630.0..3650.0 })
        assertEquals(3601.0, listOfNotNull(z.downTrigger, z.downNext).last().mid, 1e-9)
        assertEquals(11.6, ZoneMap.unit(true, 11.6, 3639.8)!!, 1e-9); assertEquals(0.84, ZoneMap.unit(false, 0.84, 60.0)!!, 1e-9); assertEquals(null, ZoneMap.unit(false, null, 60.0))
    }

    /** Whatever the measure, the next target never prints as the zone that has to break; none is said as none. */
    @Test fun theNextTargetIsAnotherPrice() {
        val z = ZoneMap.build(listOf(i(3638.2, "HOURS"), i(3639.3, "HOURS"), i(3601.0, "WEEK"), i(3641.0, "HOURS"), i(3642.0, "HOURS")), 3640.0, 0.84)
        assertEquals(3601.0, z.downNext!!.mid, 1e-9); assertEquals(null, z.upNext)
    }

    /** The owner's 2026-12-28 screenshot: «لا مقاومة فوق السعر» while the map shows a resistance 6 $ above. */
    @Test fun aLevelTooNearIsNotNoLevel() {
        val m = ZoneMap.build(listOf(i(3616.5, "HOURS"), i(3580.0, "HOURS"), i(3700.0, "WEEK")), 3609.3, 10.0)
        val t = ZoneMap.tooNear(m, "HOURS", 3609.3, 15.0, "HIGH")!!
        assertEquals(3615.0, t.res!!.low, 1e-9); assertEquals(null, t.sup); assertTrue(t.near)
        // the price moved away since the hourly plan was made: the level is there, but no longer too near
        assertTrue(!ZoneMap.tooNear(m, "HOURS", 3596.0, 15.0, "HIGH")!!.near)
        // really nothing in this frame (a week level is not an hours one): the old sentence stays
        assertEquals(null, ZoneMap.tooNear(m, "MONTH", 3609.3, 30.0, "HIGH"))
        val b = ZoneMap.tooNear(ZoneMap.build(listOf(i(3616.5, "HOURS"), i(3600.0, "HOURS")), 3609.3, 10.0), "HOURS", 3609.3, 15.0, null)!!
        assertTrue(b.res != null && b.sup != null)
        assertEquals(15.0, ZoneMap.gap(true, "HOURS", 3609.3, 10.0)!!, 1e-9); assertEquals(0.39, ZoneMap.gap(false, "HOURS", 60.0, 1.0)!!, 1e-9)
    }
}
