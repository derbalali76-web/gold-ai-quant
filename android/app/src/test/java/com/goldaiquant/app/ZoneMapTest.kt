package com.goldaiquant.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ZoneMapTest {
    private fun i(lo: Double, hi: Double, f: String, t: Int = 1, s: Boolean = false) = ZoneMap.Item(lo, hi, f, t, s)

    @Test fun weekAndHoursResistancesBecomeOneZone() {
        // the owner's screenshots: week 3627.67, hours 3636.58, price 3630.66, ATR H1 ≈ 10
        val m = ZoneMap.build(listOf(i(3626.0, 3629.0, "WEEK"), i(3635.0, 3638.0, "HOURS", s = true),
            i(3654.0, 3657.0, "HOURS"), i(3600.0, 3603.0, "HOURS"), i(3614.0, 3617.0, "HOURS")), 3630.66, 10.0)
        val z = m.inside!!
        assertEquals(3626.0, z.low, 1e-9); assertEquals(3638.0, z.high, 1e-9)
        assertEquals(listOf("HOURS", "WEEK"), z.frames)
        assertEquals(z, m.upTrigger); assertEquals(3654.0, m.upNext!!.low, 1e-9)
        assertEquals(z, m.downTrigger); assertEquals(3614.0, m.downNext!!.low, 1e-9)
    }

    @Test fun nearestZoneShownHoweverClose() {
        val m = ZoneMap.build(listOf(i(3632.0, 3633.0, "HOURS"), i(3660.0, 3661.0, "HOURS")), 3630.0, 10.0)
        assertNull(m.inside)
        assertEquals(3632.0, m.above.first().low, 3.0)   // 2 USD away: still the first obstacle (no 15 USD filter)
        assertEquals(2, m.above.size)
    }

    @Test fun zonesNeverGrowTooWide() {
        val chain = (0 until 10).map { k -> i(3600.0 + k * 4, 3601.0 + k * 4, "HOURS") }
        val m = ZoneMap.build(chain, 3500.0, 10.0)
        assertTrue(m.above.all { it.high - it.low <= 25.0 + 1e-9 })
        assertTrue(m.above.size >= 2)
    }
}
