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
}
