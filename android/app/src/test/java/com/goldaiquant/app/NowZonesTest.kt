package com.goldaiquant.app

import com.goldaiquant.app.NowZones.S
import org.junit.Assert.*
import org.junit.Test

/** owner 2026-12-30: one buy zone, one sell zone, one answer — for everybody. */
class NowZonesTest {
    private fun f(b: Pair<Double, Double>? = 3583.0 to 3589.0, s: Pair<Double, Double>? = 3626.0 to 3634.0, hz: String = "HOURS") = NowZones.Frame(hz,
        b?.let { NowZones.Side(it.second, it.first, it.second) }, s?.let { NowZones.Side(it.first, it.first, it.second) })
    private fun st(p: Double, x: NowZones.Frame = f(), ev: Boolean = false) = NowZones.state(x, "XAU", p, ev)

    @Test fun oneAnswer() {
        assertEquals(S.WAIT, st(3606.0)); assertEquals(S.BUY, st(3590.0)); assertEquals(S.BUY, st(3583.0)); assertEquals(S.UNDER, st(3580.0))
        assertEquals(S.SELL, st(3625.0)); assertEquals(S.SELL, st(3634.0)); assertEquals(S.OVER, st(3636.0))
        assertEquals(S.WAIT, st(3597.5)); assertEquals(S.NONE, st(3600.0, f(null, null)))
        assertEquals(S.EVENT, st(3588.0, ev = true)); assertEquals(S.UNDER, st(3580.0, ev = true))
        assertEquals(S.WAIT, st(3500.0, f(b = null))); assertEquals(S.BUY, st(3585.0, f(s = null)))
    }
    @Test fun theWeekAsksTheHours() {
        val w = f(3440.0 to 3465.0, 3610.0 to 3640.0, "WEEK")
        fun a(p: Double, h: NowZones.Frame = f()) = NowZones.answer(w, h, "XAU", p)
        assertEquals(S.WAIT, a(3600.0)); assertEquals(S.UNSURE_SELL, a(3612.0)); assertEquals(S.SELL, a(3628.0))
        assertEquals(S.UNSURE_SELL, a(3615.0, f(3610.0 to 3616.0, 3650.0 to 3655.0)))          // the hours say buy: never the opposite
        assertEquals(S.UNSURE_BUY, a(3460.0)); assertEquals(S.BUY, a(3460.0, f(3455.0 to 3462.0, 3480.0 to 3485.0))); assertEquals(S.OVER, a(3650.0))
        assertEquals(S.BUY, NowZones.answer(f(), f(), "XAU", 3588.0)); assertEquals(S.UNSURE_SELL, a(3628.0, f(null, null)))
    }
    @Test fun theMonthInOneWord() {
        assertEquals(false, NowZones.direction("DOWN", 3500.0, 3606.0)); assertEquals(true, NowZones.direction("UP", 3700.0, 3606.0))
        assertNull(NowZones.direction("DOWN", 3610.0, 3606.0)); assertNull(NowZones.direction("UP", 3600.0, 3606.0))      // reached already
        assertNull(NowZones.direction(null, 3500.0, 3606.0)); assertNull(NowZones.direction("WAIT", 3500.0, 3606.0)); assertNull(NowZones.direction("DOWN", 3500.0, null))
    }
    @Test fun theFarEdge() {
        fun lv(lo: Double, hi: Double) = Level("", hi, lo, hi, null, "", 3, emptyList(), false)
        assertEquals(3574.0, NowZones.side("XAU", "HOURS", true, 3589.0, 3583.0, emptyList()).lo, 1e-9)                   // gold: always 15 $
        assertEquals(99.6, NowZones.side("SOL", "HOURS", true, 100.0, null, listOf(lv(99.6, 100.01))).lo, 1e-9)       // the phone's own zone there
        assertEquals(100 - 0.65 / 3, NowZones.side("SOL", "HOURS", true, 100.0, null, emptyList()).lo, 1e-9)              // a third of 0.65 %
        assertEquals(3574.0, NowZones.side("XAU", "HOURS", true, 3589.0, 3500.0, emptyList()).lo, 1e-9)                   // never wider than 15 $
        NowZones.side("XAU", "HOURS", false, 3626.0, 3634.0, emptyList()).let { assertEquals(3626.0, it.lo, 1e-9); assertEquals(3641.0, it.hi, 1e-9) }
    }
    @Test fun aZoneThatWasPassedIsTold() {
        val b = LedgerPlans.Broken(false, 3546.21, 3561.21, 0L); val h = 3_600_000L
        NowZones.broken("XAU", 3566.0, h, b)!!.let { (buy, z) -> assertFalse(buy); assertEquals(3546.21, z.lo, 1e-9); assertEquals(3561.21, z.hi, 1e-9) }
        assertNull(NowZones.broken("XAU", 3566.0, 7 * h, b)); assertNull(NowZones.broken("XAU", 3540.0, h, b)); assertNull(NowZones.broken("XAU", null, h, b)); assertNull(NowZones.broken("XAU", 3566.0, h, null))
        val z = LedgerPlans.parseZones("""{"zones":{"XAU":{"broken":{"side":"buy","level":3515.0,"far":3500.0,"at":"2026-12-30T15:00:00Z"}}}}""")["XAU"]!!
        assertTrue(z.broken!!.buy); assertNull(z.buy)
    }
    @Test fun theMapStartsWithTheseZones() {
        val m = ZoneMap.build(listOf(3602.0, 3612.0, 3630.0, 3650.0, 3598.0, 3586.0, 3560.0).map { ZoneMap.Item(it, it, "HOURS", 3, false) }, 3606.0, 5.0)
        val x = NowZones.map(m, f(), "XAU", 3606.0)
        assertEquals(3626.0, x.upTrigger!!.low, 1e-9); assertEquals(3589.0, x.downTrigger!!.high, 1e-9)
        assertTrue(x.above.drop(1).all { it.low > 3634 } && x.below.drop(1).all { it.high < 3583 }); assertNull(x.inside)
        assertEquals(3589.0, NowZones.map(m, f(), "XAU", 3586.0).inside!!.high, 1e-9)
        assertEquals(m.above, NowZones.map(m, f(s = null), "XAU", 3606.0).above)
    }
    @Test fun noticesOnce() {
        val t = 1_000_000_000L; val h = 3_600_000L
        assertFalse(NowZones.again(null, null, 3589.0, "XAU", "HOURS", t)); assertTrue(NowZones.again(3589.0, t - 5 * h, 3592.0, "XAU", "HOURS", t))
        assertFalse(NowZones.again(3589.0, t - 7 * h, 3589.0, "XAU", "HOURS", t)); assertFalse(NowZones.again(3589.0, t - h, 3571.0, "XAU", "HOURS", t))
        assertTrue(NowZones.again(3589.0, t - 70 * h, 3589.0, "XAU", "WEEK", t))
        assertFalse(NowZones.moved(3588.0, 3627.0, f(), "XAU")); assertTrue(NowZones.moved(3580.0, 3627.0, f(), "XAU")); assertTrue(NowZones.moved(null, 3627.0, f(), "XAU"))
    }
    @Test fun theFile() {
        val z = LedgerPlans.parseZones("""{"zones":{"XAU":{"buy":{"seq":1,"at":"2026-12-30T10:00:00Z","level":3589.4,"far":3583.1,"touched":false,"strength":"STRONG","held":true,"recorded":true},
            "sell":{"seq":1,"at":"2026-12-30T10:00:00Z","level":3626.1,"far":null,"touched":true,"strength":null,"held":true,"recorded":false}},"BTC":{"buy":{"seq":2,"at":"2026-12-30T10:00:00Z","level":48000}}}}""")
        assertEquals(3583.1, z["XAU"]!!.buy!!.far!!, 1e-9); assertTrue(z["XAU"]!!.buy!!.recorded); assertNull(z["XAU"]!!.sell!!.far); assertTrue(z["XAU"]!!.sell!!.touched)
        assertNull(z["BTC"]!!.sell); assertEquals(0, LedgerPlans.parseZones("{}").size)
    }
    /** Tools are listed by what they draw at the zone; far from every candle there are none. */
    @Test fun toolsAtAZone() {
        val r = java.util.Random(7); var p = 3600.0; val n = 400
        val o = DoubleArray(n); val h = DoubleArray(n); val l = DoubleArray(n); val c = DoubleArray(n)
        for (i in 0 until n) { o[i] = p; p += r.nextGaussian() * 5; c[i] = p; h[i] = maxOf(o[i], c[i]) + 2; l[i] = minOf(o[i], c[i]) - 2 }
        val b = Schools.Bars(LongArray(n) { it * 3600L }, o, h, l, c, null)
        val e = Schools.ema(c, 200).last()
        assertTrue(ZoneTools.at(b, "XAU", "H1", e - 3, e + 3, true).contains(ZoneTools.Tool.Named("EMA 200")))
        assertTrue(ZoneTools.at(b, "XAU", "H1", 9000.0, 9010.0, true).isEmpty())
        val all = ZoneTools.at(b, "XAU", "H1", 1000.0, 9000.0, false); assertEquals(all.size, all.toSet().size); assertTrue(all.none { it is ZoneTools.Tool.Strat })
    }
}
