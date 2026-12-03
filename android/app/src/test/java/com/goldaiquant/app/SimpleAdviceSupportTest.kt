package com.goldaiquant.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2026-11-29 «اشترِ عند الدعم»: hours horizon buys at a (strong) support with measured reach / bounce chances. */
class SimpleAdviceSupportTest {
    private val strong = SimpleAdvice.Sup(70.5, 70.3, 70.6, true)
    private val weak = SimpleAdvice.Sup(68.5, 68.3, 68.6, false)
    private val sups = listOf(weak, strong)

    private fun d(trend: String, p: Double, s: List<SimpleAdvice.Sup> = sups, bp: Double? = null, asset: String = "SOL", btc: String? = null) =
        SimpleAdvice.decide(trend, p, s.map { it.price }, listOf(75.0), false, asset, 0.4, btc, bp, s)

    @Test fun aboveStrongSupportWaitsForIt() {
        val i = d("UP", 71.5)
        assertEquals(SimpleAdvice.Kind.WAIT_DIP, i.kind)
        assertEquals(70.6, i.buyAt!!, 1e-9)                 // zone top
        assertEquals(70.6 * 1.0065, i.sellAt!!, 1e-9)       // owner's +0.65 %
        assertEquals(70.3 - 0.5 * 0.4, i.invalid!!, 1e-9)   // break = zone low − 0.5 ATR
        assertTrue(i.support!!.strong)
        assertEquals(SimpleAdvice.BOUNCE_STRONG, i.pBounce!!, 1e-9)
        assertEquals(SimpleAdvice.reachProb((71.5 - 70.6) / 0.4), i.pReach!!, 1e-9)
    }

    @Test fun atTheZoneBuysNow() {
        val i = d("SIDEWAYS", 70.65)
        assertEquals(SimpleAdvice.Kind.BUY_NOW, i.kind)
        assertEquals(1.0, i.pReach!!, 1e-9)
        assertEquals(70.65 * 1.0065, i.sellAt!!, 1e-9)
    }

    @Test fun sellersOrBtcDownKeepItAPlacedBuy() {
        assertEquals(SimpleAdvice.Note.SELLERS, d("UP", 70.65, bp = 0.4).note)
        assertEquals(SimpleAdvice.Kind.WAIT_DIP, d("UP", 70.65, btc = "DOWN").kind)
    }

    @Test fun bestChanceWinsNotJustStrength() {
        val closerWeak = SimpleAdvice.Sup(71.0, 70.9, 71.1, false)
        val i = d("UP", 71.6, listOf(closerWeak, strong))
        assertEquals(71.1, i.buyAt!!, 1e-9)                 // 0.68 × 0.46 beats 0.44 × 0.60
        assertEquals(70.6, i.farStrong!!.zoneHigh, 1e-9)
        // the screenshot case: a strong support ~11 ranges below is ~10 % likely → the near one is shown
        val far = SimpleAdvice.Sup(67.4, 67.2, 67.46, true)
        val near = SimpleAdvice.Sup(71.5, 71.4, 71.6, false)
        assertEquals(71.6, d("UP", 72.07, listOf(near, far)).buyAt!!, 1e-9)
        val w = d("UP", 69.5, listOf(weak))
        assertEquals(SimpleAdvice.BOUNCE_WEAK, w.pBounce!!, 1e-9)
    }

    @Test fun fallingTrendWatchesTheSupport() {
        val i = d("DOWN", 71.5)
        assertEquals(SimpleAdvice.Kind.WAIT, i.kind)
        assertNull(i.sellAt)
        assertNotNull(i.support)
    }

    @Test fun reachTableIsMonotone() {
        var last = 1.0
        for (k in 0..80) { val p = SimpleAdvice.reachProb(k / 10.0); assertTrue(p <= last + 1e-12); last = p }
        assertEquals(0.74, SimpleAdvice.reachProb(1.0), 1e-9)
    }

    @Test fun withoutZonesTheOldRuleStays() {
        val i = SimpleAdvice.decide("UP", 71.5, listOf(70.5), listOf(75.0), false, "SOL", 0.4)
        assertNull(i.support)
    }

    @Test fun levelStrengthMapping() {
        val l = Level("S1", 70.5, 70.3, 70.6, null, "", 3, listOf("H1", "H4"), false)
        assertTrue(SimpleAdvice.supOf(l).strong)
        assertTrue(!SimpleAdvice.supOf(l.copy(tests = 2)).strong)
    }

    /** 2026-12-03: SOL at 65.24 above its only resistance 64.82 → never «sell near 64.82». */
    @Test fun noLevelOnTheWrongSideOfThePrice() {
        val h = SimpleAdvice.decide("DOWN", 65.24, listOf(64.16), listOf(64.82), true, "SOL", 0.3)
        assertTrue(h.kind != SimpleAdvice.Kind.NONE)
        h.sellAt?.let { assertTrue(it >= 65.24) }   // sell now (= price) or a target above it
        val c = SimpleAdvice.decide("UP", 60.0, listOf(64.16), listOf(64.82), false, "SOL", 0.3)
        c.buyAt?.let { assertTrue(it <= 60.0) }
    }

    /** review 2026-12-03: levels re-anchored to the live price can all sit on one side. */
    @Test fun priceAboveEveryLevelStillGivesAPlan() {
        val h = SimpleAdvice.decide("UP", 70.0, listOf(68.0, 67.0), emptyList(), true, "SOL", 0.4)
        assertTrue(h.kind != SimpleAdvice.Kind.NONE)
        h.sellAt?.let { assertTrue(it >= 70.0) }
    }

    @Test fun noSellRebuyToAMadeUpLevel() {
        // falling, price under every support: never «sell now, buy back one gap lower»
        val h = SimpleAdvice.decide("DOWN", 60.0, emptyList(), listOf(64.0, 66.0), true, "SOL", 0.4)
        assertTrue(h.kind != SimpleAdvice.Kind.SELL_REBUY)
    }
}
