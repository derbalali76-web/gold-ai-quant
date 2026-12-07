package com.goldaiquant.app

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 2026-12-07: live gold only with the user's own Twelve Data key; the server is never asked for gold. */
class GoldOwnKeyTest {
    @Test fun noKeyMeansAddKeyNotServer() = runBlocking {
        val old = LocalDecision.tdKey
        try {
            LocalDecision.tdKey = null
            val e = try { ApiClient("https://example.invalid", "t").decision("LIVE", 0, "XAU"); null } catch (x: ApiException) { x }
            assertEquals(ErrorKind.NEEDS_GOLD_KEY, e?.kind)
            val m = MarketClient("https://example.invalid", "t")
            assertNull(m.bars("XAU", "H1")); assertNull(m.range("XAU")); assertNull(m.touch("XAU", listOf(2000.0)))
        } finally { LocalDecision.tdKey = old }
    }
}
