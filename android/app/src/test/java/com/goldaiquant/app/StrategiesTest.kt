package com.goldaiquant.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StrategiesTest {
    private fun walk(n: Int, seed: Long): Schools.Bars { val r = java.util.Random(seed); var p = 1000.0; var vol = 1.0; val o = DoubleArray(n); val h = DoubleArray(n); val l = DoubleArray(n); val c = DoubleArray(n)
        for (i in 0 until n) { vol = Math.exp(0.97 * Math.log(vol) + 0.12 * r.nextGaussian()); o[i] = p; var x = p; var y = p; repeat(30) { p *= Math.exp(vol * 0.0009 * r.nextGaussian()); x = maxOf(x, p); y = minOf(y, p) }; h[i] = x; l[i] = y; c[i] = p }
        return Schools.Bars(LongArray(n) { 1_700_002_800L / 3600 * 3600 + it * 3600L }, o, h, l, c, DoubleArray(n) { 1 + r.nextDouble() }) }

    /** The same candle gives the same answer when everything after it is cut off. */
    @Test fun neverLooksAhead() { val b = walk(700, 4); val x = Strategies.Lines(b, "H1")
        for (i in 260 until 700 step 23) { val y = Strategies.Lines(b.slice(0, i + 1), "H1")
            for (id in Strategies.Id.entries) assertEquals("$id at $i", Strategies.conds(y, id, i).map { it.ok }, Strategies.conds(x, id, i).map { it.ok }) } }

    /** On prices that move by chance no rule may look better than entering at any moment. */
    @Test fun chanceStaysChance() { var hit = 0.0; var n = 0.0; var any = 0.0
        for (s in 1L..6L) { val b = walk(3000, s); for (id in Strategies.Id.entries) Strategies.past(id, b, "BTC", "H1").let { if (it.n >= Strategies.FEW) { hit += it.hit; n += it.n; any += it.any * it.n / 100.0 } } }
        assertTrue(n > 3000); assertTrue("${hit / n} against ${any / n}", Math.abs(hit / n - any / n) < 0.04) }

    @Test fun thePlanIsTwiceTheRiskAndCostsCount() { val b = walk(3000, 9); val x = Strategies.Lines(b, "H1"); var k = 0
        for (id in Strategies.Id.entries) for (t in Strategies.trades(x, id, "BTC")) { k++; assertTrue(t.stop < t.entry); assertEquals(2 * (t.entry - t.stop), t.target - t.entry, 1e-9)
            if (!t.open) { assertTrue(t.end > t.bar); assertTrue(if (t.hit) t.r < 2 && b.h[t.end] >= t.target else t.r < -1 && b.l[t.end] <= t.stop) } }
        assertTrue(k > 200) }

    @Test fun onlyWhereTheRuleMakesSense() { assertFalse(Strategies.Id.VWAP.fits("XAU", "H1")); assertTrue(Strategies.Id.VWAP.fits("BTC", "H1")); assertFalse(Strategies.Id.LONDON.fits("XAU", "D1"))
        assertFalse(Strategies.read(Strategies.Id.PULLBACK, walk(100, 1), "BTC", "H1").ready); assertEquals(30, Strategies.Id.entries.size); assertTrue(Strategies.Id.entries.groupBy { it.group }.all { it.value.size <= 10 }) }

    @Test fun rememberedByName() { assertEquals(Strategies.Id.FIB, SchoolStore.strategy("S_FIB")); assertEquals(null, SchoolStore.strategy("FIB")); assertEquals(null, SchoolStore.strategy("S_X")); assertEquals(30, Strategies.Id.entries.map { SchoolStore.name(it) }.toSet().size) }

    /** «ادمج الكل» / «مزيجي»: a mix counts strategies completed in the last three candles, and never looks ahead. */
    @Test fun aMixCountsAndNeverLooksAhead() { val b = walk(1500, 5); val j = Strategies.Judged(Strategies.Lines(b, "H1"), "BTC", "H1"); assertEquals(30, j.ids.size)
        val c = Strategies.Judged(Strategies.Lines(b.slice(0, 1200), "H1"), "BTC", "H1"); for (i in 0 until 1200) assertEquals("bar $i", c.met[i], j.met[i])
        val short = Strategies.Judged(Strategies.Lines(b, "H1"), "BTC", "H1", b.n - Strategies.WINDOW); assertEquals(j.near(b.n - 1), short.near(b.n - 1))
        val m = Strategies.mix(j, Strategies.Id.entries, Strategies.ALL_NEED); if (m.plan != null) assertTrue(m.done.size >= Strategies.ALL_NEED) else assertTrue(m.done.size <= 30)
        // the more must agree, the fewer the cases; the plan is the same two to one
        val n = (2..6).map { Strategies.mixPast(j, Strategies.Id.entries, it).n }; assertTrue("$n", n[0] > 10 && n[4] < n[0])
        val own = listOf(Strategies.Id.PULLBACK, Strategies.Id.VWAP, Strategies.Id.LONDON); assertEquals(3, Strategies.mix(j, own, 2).ids.size)
        assertEquals(listOf(Strategies.Id.PULLBACK), Strategies.mix(Strategies.Judged(Strategies.Lines(b, "D1"), "XAU", "D1"), own, 2).ids) }
}
