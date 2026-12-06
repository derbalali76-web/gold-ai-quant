package com.goldaiquant.app

import org.junit.Assert.assertEquals
import org.junit.Test

/** 2026-12-06 (beginner-ideas-0.6): WEEK / MONTH gaps from a daily range, the same case as the ledger test v51. */
class SimpleAdviceDailyGapTest {
    @Test fun weekAndMonthScaleTheHourlyRangeToADay() {
        assertEquals(0.5, SimpleAdvice.atrFor("HOURS", 0.5)!!, 0.0)
        assertEquals(0.5 * Math.sqrt(24.0), SimpleAdvice.atrFor("WEEK", 0.5)!!, 1e-12)
        assertEquals(0.5 * Math.sqrt(24.0), SimpleAdvice.atrFor("MONTH", 0.5)!!, 1e-12)
        assertEquals(null, SimpleAdvice.atrFor("WEEK", null))
    }

    @Test fun holderSellRebuyNeedsTheDailyGapOnWeek() {
        fun k(h: String) = SimpleAdvice.decide("DOWN", 70.0, listOf(68.0), listOf(76.0), true, "SOL",
            SimpleAdvice.atrFor(h, 0.5)).kind
        assertEquals(SimpleAdvice.Kind.SELL_REBUY, k("HOURS"))
        assertEquals(SimpleAdvice.Kind.HOLD_SELL_ABOVE, k("WEEK"))
        assertEquals(SimpleAdvice.Kind.HOLD_SELL_ABOVE, k("MONTH"))
    }
}
