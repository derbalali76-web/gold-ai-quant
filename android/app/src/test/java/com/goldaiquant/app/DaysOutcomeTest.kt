package com.goldaiquant.app

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** OD_PREREG (2026-12-07): the week / month table is read exactly like attach_outcome3. */
class DaysOutcomeTest {
    private val t = JSONObject("""{"version":"outcome3-days-0.1.0","window_hours":7,"cells":{
        "1.0|2.0":[0.5,0.3,0.2,900,0.5,0.3,0.2,180,true],
        "1.0|1.0":[0.4,0.37,0.23,900,0.4,0.37,0.23,180,true],
        "2.0|2.0":[0.2,0.6,0.2,900,0.1,0.7,0.2,180,false]}}""")

    @Test fun usableCellWithLead() {
        val o = DaysOutcome.read(t, 100.0, 95.0, 110.0, 5.0)!!  // a = 1 ATR, b = 2 ATR
        assertEquals("DOWN", o.likely); assertEquals(0.5, o.pDown, 0.0); assertEquals(7, o.windowHours)
        assertEquals(95.0, o.downLevel, 0.0); assertEquals(110.0, o.upLevel, 0.0)
    }

    @Test fun snapsWithinQuarterAtr() {
        assertEquals("DOWN", DaysOutcome.read(t, 100.0, 94.0, 110.5, 5.0)?.likely)  // a = 1.2, b = 2.1
        assertNull(DaysOutcome.read(t, 100.0, 90.0, 110.0, 5.0))  // a = 2.0 -> cell 2.0|2.0 not usable
    }

    @Test fun noLeadMeansNoLikelyButOdds() {
        val o = DaysOutcome.read(t, 100.0, 95.0, 105.0, 5.0)!!  // 0.40 vs 0.37: lead 3 points
        assertNull(o.likely)
    }

    @Test fun priceMustBeBetweenTheLevels() {
        assertNull(DaysOutcome.read(t, 100.0, 101.0, 110.0, 5.0))
        assertNull(DaysOutcome.read(t, 100.0, 95.0, 110.0, 0.0))
        assertNull(DaysOutcome.read(null, 100.0, 95.0, 110.0, 5.0))
    }

    @Test fun dailyAtr() {
        val d1 = (0 until 20).map { LocalEngine.Bar(it * 86_400L, 100.0, 102.0, 98.0, 100.0) }
        assertEquals(4.0, DaysOutcome.atr14(d1)!!, 1e-12)
        assertNull(DaysOutcome.atr14(d1.take(10)))
    }
}
