package com.goldaiquant.app

import org.junit.Assert.assertEquals
import org.junit.Test

/** The phone's forecast uses the ledger's strength rule (ideas.py level_strength). */
class LocalViewTest {
    @Test fun strengthLikeTheLedger() {
        assertEquals("STRONG", LocalView.strength(3, 2, false))
        assertEquals("MEDIUM", LocalView.strength(3, 1, false))
        assertEquals("MEDIUM", LocalView.strength(2, 2, false))
        assertEquals("WEAK", LocalView.strength(2, 1, false))
        assertEquals("STRONG", LocalView.strength(3, 1, true))
        assertEquals("MEDIUM", LocalView.strength(2, 1, true))
        assertEquals("WEAK", LocalView.strength(1, 1, true))
    }

    @Test fun noAnalysisNoForecast() {
        assertEquals(null, LocalView.plan("BNB", false, "HOURS"))
    }
}
