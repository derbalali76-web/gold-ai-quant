package com.goldaiquant.app

import org.junit.Assert.assertEquals
import org.junit.Test

/** 2026-12-06: a spike between two checks fires the alert (as the server did), never a move before it existed. */
class PriceAlertHitsTest {
    private fun bar(t: Long, h: Double, l: Double) = LocalEngine.Bar(t, (h + l) / 2, h, l, (h + l) / 2)
    private val up = PriceAlert("BTC", 100.0, "ABOVE", "R1", at = 1_000)
    private val down = PriceAlert("BTC", 90.0, "BELOW", "S1", at = 1_000)

    @Test fun spikeAfterLastCheckFires() {
        val bars = listOf(bar(1_060, 101.0, 95.0), bar(1_120, 96.0, 89.5))
        assertEquals(listOf(up, down), PriceAlerts.hits(listOf(up, down), 95.0, bars, lastCheck = 1_000))
    }

    @Test fun spikeBeforeAlertOrPreviousCheckIgnored() {
        val bars = listOf(bar(940, 105.0, 85.0), bar(1_200, 99.0, 91.0))
        assertEquals(emptyList<PriceAlert>(), PriceAlerts.hits(listOf(up, down), 95.0, bars, lastCheck = 1_100))
        val late = up.copy(at = 1_300)  // created after the spike bar started
        assertEquals(emptyList<PriceAlert>(), PriceAlerts.hits(listOf(late), 95.0, listOf(bar(1_200, 120.0, 90.0)), 1_000))
    }

    @Test fun currentPriceStillWorksWithoutBars() {
        assertEquals(listOf(up), PriceAlerts.hits(listOf(up, down), 100.0, emptyList(), lastCheck = 0))
        val old = up.copy(at = 0)  // saved before this version: no creation time, no bars used
        assertEquals(emptyList<PriceAlert>(), PriceAlerts.hits(listOf(old), 95.0, listOf(bar(10, 200.0, 1.0)), 0))
    }

    @Test fun creationTimeSurvivesStorage() {
        assertEquals(listOf(up, down), PriceAlerts.decode(PriceAlerts.encode(listOf(up, down))))
        assertEquals(0L, PriceAlerts.decode("XAU|ABOVE|2100.0|R1").single().at)  // old format still reads
    }
}
