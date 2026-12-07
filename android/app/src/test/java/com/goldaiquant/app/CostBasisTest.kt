package com.goldaiquant.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** «سعر شرائي» (2026-12-06): the owner's own rule and fees. */
class CostBasisTest {
    @Test fun targetsFollowTheOwnersRule() {
        assertEquals(100.65, CostBasis.target("SOL", 100.0), 1e-9)
        assertEquals(4015.0, CostBasis.target("XAU", 4000.0), 1e-9)
    }

    @Test fun resultIsAfterRoundTripFees() {
        assertEquals(0.5, CostBasis.netPct("BTC", 100.0, 100.65), 1e-9)  // 0.65 gross − 0.15 fees
        assertEquals(-0.15, CostBasis.netPct("ETH", 100.0, 100.0), 1e-9)
        assertEquals(13.0 / 4000 * 100, CostBasis.netPct("XAU", 4000.0, 4015.0), 1e-9)  // 15 − 2 USD
    }

    @Test fun nearTheTarget() {
        val t = CostBasis.target("SOL", 100.0)  // 100.65
        assertEquals(false, CostBasis.near(100.0, t, 100.5))   // 77 %
        assertEquals(true, CostBasis.near(100.0, t, 100.53))   // 81 %
        assertEquals(false, CostBasis.near(100.0, t, 100.7))   // reached: its own alert
    }

    @Test fun typedPrices() {
        assertEquals(2105.5, CostBasis.parse(" 2 105,5 ")!!, 0.0)
        assertEquals(0.1234, CostBasis.parse("0.1234")!!, 0.0)
        assertNull(CostBasis.parse("")); assertNull(CostBasis.parse("-3")); assertNull(CostBasis.parse("abc"))
    }
}
