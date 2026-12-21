package com.goldaiquant.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class MorningBriefTest {
    @Test fun goldFirstThreeAtMost() {
        assertEquals(listOf("XAU", "BTC", "ETH"), MorningBrief.assets(setOf("ETH", "SOL", "XAU", "BTC")))
        assertEquals(listOf("BTC"), MorningBrief.assets(setOf("BTC")))
    }

    @Test fun firstSentenceIsShort() {
        assertEquals("Gold is quiet before the US inflation data.",
            MorningBrief.firstSentence("Gold is quiet before the US inflation data. Liquidity is thin before the holidays."))
        assertTrue(MorningBrief.firstSentence("x".repeat(400)).length <= 160)
    }

    @Test fun yesterdayCountsBuysAndSells() {
        fun w(closed: String, pct: Double) = OurTrades.Win("XAU", 1.0, closed, 1.0, closed, pct, false, null)
        val sum = OurTrades.Sum(0, 0, 0, null, 0.0, 0.0, 0.0)
        val b = OurTrades.Stats(sum, emptyMap(), listOf(w("2026-12-20T10:00:00Z", 0.4), w("2026-12-19T10:00:00Z", 0.4)), emptyList(), null,
            listOf(w("2026-12-20T12:00:00Z", -0.6)))
        val s = OurTrades.Stats(sum, emptyMap(), listOf(w("2026-12-20T15:00:00Z", 0.5)), emptyList(), null)
        val d = MorningBrief.yesterday(b, s, LocalDate.parse("2026-12-20"))!!
        assertEquals(2, d.wins); assertEquals(1, d.losses); assertEquals(0.3, d.net, 1e-9)
        assertNull(MorningBrief.yesterday(b, s, LocalDate.parse("2026-12-18")))
    }
}
