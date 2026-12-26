package com.goldaiquant.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** «مؤشرات»: known values, only closed bars, one voice for alike indicators, no direction from ADX / ATR. */
class IndicatorsTest {
    private fun bars(c: DoubleArray, w: Double = 1.0, vol: Boolean = true): Schools.Bars { val n = c.size; val o = DoubleArray(n) { if (it == 0) c[0] else c[it - 1] }
        return Schools.Bars(LongArray(n) { 1_700_006_400L + it * 3600L }, o, DoubleArray(n) { maxOf(o[it], c[it]) + w }, DoubleArray(n) { minOf(o[it], c[it]) - w }, c, if (vol) DoubleArray(n) { 1.0 + it % 5 } else null,
            if (vol) DoubleArray(n) { (1.0 + it % 5) * (if (c[it] > o[it]) 0.7 else if (c[it] < o[it]) 0.3 else 0.5) } else null) }
    private fun walk(n: Int, s: Long): Schools.Bars { val r = java.util.Random(s); var p = 1000.0; return bars(DoubleArray(n) { p += 3 * r.nextGaussian(); p }, 1.5) }

    @Test fun aRisingMarketIsUpEverywhereAndAFallingOneDown() {
        val up = bars(DoubleArray(300) { 1000.0 + it * 2 + 3 * Math.sin(it / 3.0) + it * it * 0.003 }); val dn = bars(DoubleArray(300) { 2000.0 - it * 2 - 3 * Math.sin(it / 3.0) - it * it * 0.003 })
        for (id in Indicators.Id.entries.filter { it.fam.votes && it != Indicators.Id.MACD && it != Indicators.Id.BOLLINGER && it != Indicators.Id.STOCHRSI }) {
            assertEquals("$id", 1, Indicators.read(id, up).vote); assertEquals("$id", -1, Indicators.read(id, dn).vote) }
        assertEquals(1, Indicators.read(Indicators.Id.ADX, up).state)
        for (id in listOf(Indicators.Id.ADX, Indicators.Id.ATR)) assertEquals(0, Indicators.read(id, up).vote)
    }

    @Test fun plainValues() {
        val b = bars(DoubleArray(80) { 100.0 + it }, 0.0)       // every bar: from yesterday's close up by one
        assertEquals(1.0, Indicators.wilder(Indicators.trueRange(b), 14).last(), 0.05)
        assertEquals(100.0, Indicators.stochastic(b, 14, 3).last(), 1e-9); assertEquals(100.0, Indicators.adx(b, 14).last(), 1e-9)
        // CCI of a straight line of [n] = 20: (19 / 2) / (0.015 * 5) in steps of one
        assertEquals(9.5 / (0.015 * 5.0), Indicators.cci(b, 20).last(), 1e-6)
        val v = Indicators.vwap(walk(100, 2), "H1")!!; assertTrue(v.all { !it.isNaN() })
        assertEquals(null, Indicators.vwap(bars(DoubleArray(80) { 1.0 }, vol = false), "H1")); assertFalse(Indicators.read(Indicators.Id.VWAP, bars(DoubleArray(80) { 5.0 + it }, vol = false)).ready)
    }

    @Test fun aLineNeverChangesWhenNewBarsCome() {
        val all = walk(400, 5); val part = all.slice(0, 330)
        for (id in Indicators.Id.entries.filter { it != Indicators.Id.BOLLINGER && it != Indicators.Id.ICHIMOKU }) { val a = Indicators.read(id, all); val b = Indicators.read(id, part)
            fun ys(o: Indicators.Out) = o.draws.mapNotNull { (it as? Schools.Curve)?.y ?: (it as? Schools.Points)?.y } + (o.panel?.lines?.map { it.y } ?: emptyList())
            for ((x, y) in ys(a).zip(ys(b))) for (i in y.indices) assertTrue("$id $i", x[i].isNaN() && y[i].isNaN() || Math.abs(x[i] - y[i]) < 1e-6) }
    }

    @Test fun anyMarketAndAnyNumbers() {
        for (s in 1L..5L) for (n in listOf(20, 60, 90, 300)) { val b = walk(n, s); for (f in SchoolStore.FRAMES) for (id in Indicators.Id.entries) {
            for (own in listOf(null, Indicators.PARAMS[id]?.associate { it.key to -1.0 }, Indicators.PARAMS[id]?.associate { it.key to 1e6 })) { val o = Indicators.read(id, b, f, own)
                assertTrue(o.vote in -1..1); if (!o.ready) assertEquals(0, o.vote); if (!id.fam.votes) assertEquals(0, o.vote) } } }
    }

    @Test fun volumeIndicatorsStaySilentWithoutAVolume() {
        val b = bars(DoubleArray(200) { 100 + 5 * Math.sin(it / 9.0) }, vol = false)
        for (id in Indicators.Id.entries.filter { it.coins }) assertFalse("$id", Indicators.read(id, b).ready)
        assertEquals(7, Indicators.Id.entries.count { it.coins }); assertEquals(30, Indicators.Id.entries.size); assertEquals(20, Schools.Id.entries.size)
        assertFalse(Schools.read(Schools.Id.FLOW, b).seen)
        // no volume: three groups
        assertFalse(Schools.Fam.VOLUME in Schools.merge(Schools.Id.entries.map { Schools.read(it, b) }, b, Indicators.Id.entries.map { Indicators.read(it, b) }).fams)
    }

    @Test fun alikeIndicatorsHaveOneVoice() {
        fun o(id: Indicators.Id, v: Int, st: Int = 0) = Indicators.Out(id, true, v, st, null, Schools.Msg(0), emptyList(), null)
        val a = Indicators.sum(listOf(o(Indicators.Id.RSI, 1), o(Indicators.Id.STOCH, 1), o(Indicators.Id.CCI, 1), o(Indicators.Id.EMA, -1)))
        assertEquals(0, a.lean); assertEquals(1, a.up); assertEquals(1, a.down); assertEquals(1, a.twins.size)
        val b = Indicators.sum(listOf(o(Indicators.Id.RSI, 1), o(Indicators.Id.EMA, 1), o(Indicators.Id.ADX, 0, -1))); assertEquals(1, b.lean); assertEquals(-1, b.strength)
        assertTrue(Indicators.sum(listOf(o(Indicators.Id.ADX, 0, 1))).fams.isEmpty())
    }

    @Test fun theMergeOfIndicatorsHasThreeVoices() {
        val b = walk(300, 4); val l = Indicators.Id.entries.map { Indicators.read(it, b) }; val m = Indicators.merge(l)
        assertEquals(listOf(Schools.Fam.TREND, Schools.Fam.MOMENTUM, Schools.Fam.VOLUME), m.fams.keys.toList()); assertEquals(28, m.voices.values.sumOf { it.size }); assertEquals(2, m.info.size)
        val g = Indicators.merge(Indicators.Id.entries.map { Indicators.read(it, bars(b.c, 1.5, vol = false)) }); assertEquals(2, g.fams.size); assertEquals(21, g.voices.values.sumOf { it.size })
        assertTrue(Indicators.merge(l.filter { !it.id.fam.votes }).fams.isEmpty())
    }

    @Test fun rsiAndStochasticShareAStrip() { val b = walk(300, 1); val l = listOf(Indicators.Id.RSI, Indicators.Id.STOCH, Indicators.Id.ADX, Indicators.Id.EMA).map { Indicators.read(it, b) }
        assertEquals(2, Indicators.panels(l).size); assertEquals(2, Indicators.panels(l)[0].lines.size) }
}
