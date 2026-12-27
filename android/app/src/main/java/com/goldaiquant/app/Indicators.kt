package com.goldaiquant.app

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign

/**
 * «مؤشرات» (owner 2026-12-26, mockup «ابني بهذا الشكل»): the trader picks up to [MAX] indicators; the phone draws them, says
 * what each one shows by a fixed rule, and sums up. Indicators that measure the same thing (RSI, stochastic, CCI, MACD) are
 * one family with ONE voice. ADX and ATR have no direction, so they never vote. Never buy or sell, never a promise.
 */
object Indicators {
    const val MAX = 5
    /** [group]: whose voice it joins in the merge of everything; ADX and ATR have none. */
    enum class Fam(val votes: Boolean, val group: Schools.Fam?) { TREND(true, Schools.Fam.TREND), MOMENTUM(true, Schools.Fam.MOMENTUM), VOLUME(true, Schools.Fam.VOLUME), STRENGTH(false, null), VOLATILITY(false, null) }
    /** [free]: open without a subscription after the launch months. [coins]: needs a traded volume, so not for spot gold. */
    enum class Id(val fam: Fam, val free: Boolean, val coins: Boolean = false) {
        EMA(Fam.TREND, true), SUPERTREND(Fam.TREND, false), RSI(Fam.MOMENTUM, true), STOCH(Fam.MOMENTUM, false), ADX(Fam.STRENGTH, false),
        MACD(Fam.MOMENTUM, false), BOLLINGER(Fam.MOMENTUM, false), ICHIMOKU(Fam.TREND, false), SAR(Fam.TREND, false), CCI(Fam.MOMENTUM, false),
        ATR(Fam.VOLATILITY, false), VWAP(Fam.VOLUME, false, true),
        // owner 2026-12-26 («أكبر عدد من المؤشرات»)
        SMA(Fam.TREND, false), HMA(Fam.TREND, false), AROON(Fam.TREND, false), VORTEX(Fam.TREND, false), DONCHIAN(Fam.TREND, false), KELTNER(Fam.TREND, false),
        WILLR(Fam.MOMENTUM, false), STOCHRSI(Fam.MOMENTUM, false), ROC(Fam.MOMENTUM, false), TRIX(Fam.MOMENTUM, false), AO(Fam.MOMENTUM, false), UO(Fam.MOMENTUM, false), MFI(Fam.MOMENTUM, false, true),
        VPVR(Fam.VOLUME, false, true), OBV(Fam.VOLUME, false, true), CVD(Fam.VOLUME, false, true), CMF(Fam.VOLUME, false, true), AD(Fam.VOLUME, false, true)
    }
    private fun P(k: String, l: Int, d: Double, a: Double, b: Double, s: Double = 1.0) = Schools.Param(k, l, d, a, b, s)
    val PARAMS: Map<Id, List<Schools.Param>> = mapOf(
        Id.EMA to listOf(P("a", R.string.sch_p_fast, 20.0, 5.0, 50.0), P("b", R.string.sch_p_mid, 50.0, 20.0, 200.0, 5.0)),
        Id.SUPERTREND to listOf(P("n", R.string.sch_p_period, 10.0, 5.0, 30.0), P("k", R.string.sch_p_dist, 3.0, 1.0, 6.0, 0.5)),
        Id.RSI to listOf(P("n", R.string.sch_p_period, 14.0, 5.0, 30.0)),
        Id.STOCH to listOf(P("n", R.string.sch_p_period, 14.0, 5.0, 30.0), P("s", R.string.sch_p_smooth, 3.0, 1.0, 10.0)),
        Id.ADX to listOf(P("n", R.string.sch_p_period, 14.0, 7.0, 30.0)),
        Id.MACD to listOf(P("a", R.string.sch_p_macd_f, 12.0, 5.0, 20.0), P("b", R.string.sch_p_macd_s, 26.0, 21.0, 50.0), P("s", R.string.sch_p_signal, 9.0, 3.0, 20.0)),
        Id.BOLLINGER to Schools.PARAMS.getValue(Schools.Id.BOLLINGER), Id.ICHIMOKU to Schools.PARAMS.getValue(Schools.Id.ICHIMOKU),
        Id.SAR to listOf(P("s", R.string.sch_p_accel, 0.02, 0.01, 0.05, 0.01)),
        Id.CCI to listOf(P("n", R.string.sch_p_period, 20.0, 10.0, 50.0)),
        Id.ATR to listOf(P("n", R.string.sch_p_period, 14.0, 5.0, 30.0)),
        Id.SMA to listOf(P("a", R.string.sch_p_fast, 20.0, 5.0, 50.0), P("b", R.string.sch_p_mid, 50.0, 20.0, 200.0, 5.0)), Id.HMA to listOf(P("n", R.string.sch_p_period, 20.0, 9.0, 60.0)),
        Id.AROON to listOf(P("n", R.string.sch_p_period, 25.0, 10.0, 50.0)), Id.VORTEX to listOf(P("n", R.string.sch_p_period, 14.0, 7.0, 40.0)), Id.DONCHIAN to listOf(P("n", R.string.sch_p_period, 20.0, 10.0, 60.0)),
        Id.KELTNER to listOf(P("n", R.string.sch_p_period, 20.0, 10.0, 50.0), P("k", R.string.sch_p_dev, 2.0, 1.0, 4.0, 0.5)), Id.WILLR to listOf(P("n", R.string.sch_p_period, 14.0, 5.0, 30.0)),
        Id.STOCHRSI to listOf(P("n", R.string.sch_p_period, 14.0, 7.0, 30.0)), Id.ROC to listOf(P("n", R.string.sch_p_period, 12.0, 5.0, 40.0)), Id.TRIX to listOf(P("n", R.string.sch_p_period, 15.0, 5.0, 20.0)),
        Id.MFI to listOf(P("n", R.string.sch_p_period, 14.0, 5.0, 30.0)), Id.VPVR to listOf(P("n", R.string.sch_p_look, 110.0, 50.0, 250.0, 10.0)), Id.CMF to listOf(P("n", R.string.sch_p_period, 20.0, 10.0, 50.0)),
        Id.OBV to listOf(P("n", R.string.sch_p_signal, 20.0, 5.0, 50.0)), Id.CVD to listOf(P("n", R.string.sch_p_signal, 20.0, 5.0, 50.0)), Id.AD to listOf(P("n", R.string.sch_p_signal, 20.0, 5.0, 50.0)))
    fun params(id: Id, own: Map<String, Double>? = null) = PARAMS[id].orEmpty().associate { p -> p.key to (own?.get(p.key)?.coerceIn(p.min, p.max) ?: p.def) }

    /** A strip under the candles. [lo]..[hi] fixed, or null = fitted to what is visible (around zero when [zero]). */
    class Panel(val lines: List<Schools.Curve>, val hist: DoubleArray?, val guides: List<Double>, val lo: Double?, val hi: Double?, val zero: Boolean = false,
                /** a strip of bars only: its name and its explanation */ val name: String = "", val why: Schools.Msg? = null) {
        /** What a touch on a strip of bars shows. */
        val own = why?.let { Schools.Curve(DoubleArray(0), Schools.Tone.GOLD, name, it) }
    }
    /** [vote] 1 / 0 / -1 (always 0 for ADX and ATR); [state] their word: 1 strong / high, 0 usual, -1 weak / low. [value] may be null. */
    class Out(val id: Id, val ready: Boolean, val vote: Int, val state: Int, val value: String?, val how: Schools.Msg, val draws: List<Schools.Draw>, val panel: Panel?)

    // ---------------------------------------------------------------- the usual formulas
    /** Wilder's smoothing; NaN before [n] values. */
    fun wilder(x: DoubleArray, n: Int, from: Int = 0): DoubleArray { val o = DoubleArray(x.size) { Double.NaN }; if (x.size < from + n) return o
        var e = 0.0; for (i in from until from + n) e += x[i]; e /= n; o[from + n - 1] = e; for (i in from + n until x.size) { e += (x[i] - e) / n; o[i] = e }; return o }
    fun trueRange(b: Schools.Bars) = DoubleArray(b.n) { i -> if (i == 0) b.h[0] - b.l[0] else max(b.h[i], b.c[i - 1]) - min(b.l[i], b.c[i - 1]) }
    /** The line and its side (1 under the price, -1 over it, 0 not known yet). */
    fun superTrend(b: Schools.Bars, n: Int, k: Double): Pair<DoubleArray, IntArray> {
        val a = wilder(trueRange(b), n); val y = DoubleArray(b.n) { Double.NaN }; val s = IntArray(b.n); var up = 0.0; var dn = 0.0; var side = 1
        for (i in n - 1 until b.n) { val m = (b.h[i] + b.l[i]) / 2; var u = m + k * a[i]; var d = m - k * a[i]
            if (i > n - 1) { if (!(u < up || b.c[i - 1] > up)) u = up; if (!(d > dn || b.c[i - 1] < dn)) d = dn
                if (side > 0 && b.c[i] < d) side = -1 else if (side < 0 && b.c[i] > u) side = 1 }
            up = u; dn = d; y[i] = if (side > 0) d else u; s[i] = side }
        return y to s
    }
    fun stochastic(b: Schools.Bars, n: Int, s: Int): DoubleArray { val k = DoubleArray(b.n) { i -> if (i < n - 1) Double.NaN else { var h = b.h[i]; var l = b.l[i]
            for (j in i - n + 1..i) { h = max(h, b.h[j]); l = min(l, b.l[j]) }; if (h > l) 100 * (b.c[i] - l) / (h - l) else 50.0 } }
        return DoubleArray(b.n) { i -> if (i < n + s - 2) Double.NaN else { var q = 0.0; for (j in i - s + 1..i) q += k[j]; q / s } } }
    fun adx(b: Schools.Bars, n: Int): DoubleArray { val p = DoubleArray(b.n); val m = DoubleArray(b.n)
        for (i in 1 until b.n) { val u = b.h[i] - b.h[i - 1]; val d = b.l[i - 1] - b.l[i]; if (u > d && u > 0) p[i] = u; if (d > u && d > 0) m[i] = d }
        val a = wilder(p, n, 1); val c = wilder(m, n, 1); val dx = DoubleArray(b.n) { if (a[it].isNaN() || a[it] + c[it] <= 0) 0.0 else 100 * abs(a[it] - c[it]) / (a[it] + c[it]) }
        return wilder(dx, n, n) }
    fun cci(b: Schools.Bars, n: Int): DoubleArray { val t = DoubleArray(b.n) { (b.h[it] + b.l[it] + b.c[it]) / 3 }
        return DoubleArray(b.n) { i -> if (i < n - 1) Double.NaN else { var m = 0.0; for (j in i - n + 1..i) m += t[j]; m /= n; var d = 0.0; for (j in i - n + 1..i) d += abs(t[j] - m); d /= n
            if (d > 0) (t[i] - m) / (0.015 * d) else 0.0 } } }
    /** Parabolic SAR: the dots and their side. */
    fun sar(b: Schools.Bars, step: Double, most: Double = 0.2): Pair<DoubleArray, IntArray> {
        val y = DoubleArray(b.n) { Double.NaN }; val s = IntArray(b.n); if (b.n < 3) return y to s
        var side = if (b.c[1] >= b.c[0]) 1 else -1; var ep = if (side > 0) max(b.h[0], b.h[1]) else min(b.l[0], b.l[1]); var x = if (side > 0) min(b.l[0], b.l[1]) else max(b.h[0], b.h[1]); var af = step
        for (i in 2 until b.n) { x += af * (ep - x); x = if (side > 0) min(x, min(b.l[i - 1], b.l[i - 2])) else max(x, max(b.h[i - 1], b.h[i - 2]))
            if (if (side > 0) b.l[i] < x else b.h[i] > x) { side = -side; x = ep; ep = if (side > 0) b.h[i] else b.l[i]; af = step }
            else if (if (side > 0) b.h[i] > ep else b.l[i] < ep) { ep = if (side > 0) b.h[i] else b.l[i]; af = min(most, af + step) }
            y[i] = x; s[i] = side }
        return y to s
    }
    /** Volume-weighted price since the day / week / month began (UTC), as the pivots do; null without a volume. */
    fun vwap(b: Schools.Bars, frame: String): DoubleArray? { val v = b.v ?: return null; var k = Long.MIN_VALUE; var a = 0.0; var q = 0.0; val y = DoubleArray(b.n) { Double.NaN }
        for (i in 0 until b.n) { val p = Schools.period(b.t[i], frame); if (p != k) { k = p; a = 0.0; q = 0.0 }; a += v[i] * (b.h[i] + b.l[i] + b.c[i]) / 3; q += v[i]; if (q > 0) y[i] = a / q }
        return y }

    fun sma(x: DoubleArray, n: Int): DoubleArray { val o = DoubleArray(x.size) { Double.NaN }; var s = 0.0; var bad = 0
        for (i in x.indices) { if (x[i].isNaN()) bad = i + 1 else s += x[i]; if (i - n >= 0 && !x[i - n].isNaN()) s -= x[i - n]; if (i - n + 1 >= bad && i >= n - 1) o[i] = s / n }; return o }
    fun wma(x: DoubleArray, n: Int) = DoubleArray(x.size) { i -> if (i < n - 1) Double.NaN else { var s = 0.0; for (j in 0 until n) s += x[i - j] * (n - j); s / (n * (n + 1) / 2.0) } }
    fun hma(x: DoubleArray, n: Int): DoubleArray { val a = wma(x, n / 2); val b = wma(x, n); return wma(DoubleArray(x.size) { 2 * a[it] - b[it] }, max(2, Math.round(kotlin.math.sqrt(n.toDouble())).toInt())) }
    private fun top(b: Schools.Bars, n: Int) = DoubleArray(b.n) { if (it < n - 1) Double.NaN else Schools.hh(b, it - n + 1, it) }
    private fun low(b: Schools.Bars, n: Int) = DoubleArray(b.n) { if (it < n - 1) Double.NaN else Schools.ll(b, it - n + 1, it) }
    /** How recent the highest / lowest bar of the last [n]+1 is: 100 = now. */
    fun aroon(b: Schools.Bars, n: Int, high: Boolean) = DoubleArray(b.n) { i -> if (i < n) Double.NaN else { var k = i - n; for (j in i - n..i) if (if (high) b.h[j] >= b.h[k] else b.l[j] <= b.l[k]) k = j; 100.0 * (n - (i - k)) / n } }
    fun vortex(b: Schools.Bars, n: Int, plus: Boolean): DoubleArray { val t = trueRange(b)
        return DoubleArray(b.n) { i -> if (i < n) Double.NaN else { var s = 0.0; var q = 0.0; for (j in i - n + 1..i) { s += if (plus) abs(b.h[j] - b.l[j - 1]) else abs(b.l[j] - b.h[j - 1]); q += t[j] }; if (q > 0) s / q else 1.0 } } }
    fun ultimate(b: Schools.Bars): DoubleArray { val bp = DoubleArray(b.n) { if (it == 0) 0.0 else b.c[it] - min(b.l[it], b.c[it - 1]) }; val t = trueRange(b); fun a(i: Int, n: Int): Double { var x = 0.0; var y = 0.0; for (j in i - n + 1..i) { x += bp[j]; y += t[j] }; return if (y > 0) x / y else 0.5 }
        return DoubleArray(b.n) { if (it < 28) Double.NaN else 100 * (4 * a(it, 7) + 2 * a(it, 14) + a(it, 28)) / 7 } }
    fun mfi(b: Schools.Bars, n: Int): DoubleArray { val v = b.v!!; val t = DoubleArray(b.n) { (b.h[it] + b.l[it] + b.c[it]) / 3 }
        return DoubleArray(b.n) { i -> if (i < n) Double.NaN else { var u = 0.0; var d = 0.0; for (j in i - n + 1..i) if (t[j] > t[j - 1]) u += t[j] * v[j] else if (t[j] < t[j - 1]) d += t[j] * v[j]; if (u + d > 0) 100 * u / (u + d) else 50.0 } } }
    /** Volume times where the close stands in the candle: +1 at its high, -1 at its low. */
    private fun money(b: Schools.Bars) = DoubleArray(b.n) { val r = b.h[it] - b.l[it]; if (r > 0) ((b.c[it] - b.l[it]) - (b.h[it] - b.c[it])) / r * b.v!![it] else 0.0 }
    fun cmf(b: Schools.Bars, n: Int): DoubleArray { val m = money(b); val v = b.v!!; return DoubleArray(b.n) { i -> if (i < n - 1) Double.NaN else { var x = 0.0; var y = 0.0; for (j in i - n + 1..i) { x += m[j]; y += v[j] }; if (y > 0) x / y else 0.0 } } }
    private fun sumUp(x: DoubleArray): DoubleArray { var s = 0.0; return DoubleArray(x.size) { s += x[it]; s } }
    fun obv(b: Schools.Bars) = sumUp(DoubleArray(b.n) { if (it == 0) 0.0 else sign(b.c[it] - b.c[it - 1]) * b.v!![it] })
    fun cvd(b: Schools.Bars) = sumUp(DoubleArray(b.n) { 2 * b.tb!![it] - b.v!![it] })

    /** Reads the CLOSED bars with one indicator. */
    fun read(id: Id, b: Schools.Bars, frame: String = "H1", own: Map<String, Double>? = null): Out {
        val p = params(id, own); fun i(k: String) = p.getValue(k).toInt()
        val z = b.n - 1; val px = b.c.last(); val up = Schools.Tone.UP; val dn = Schools.Tone.DOWN; val gold = Schools.Tone.GOLD
        fun none() = Out(id, false, 0, 0, null, Schools.Msg(R.string.sch_few), emptyList(), null)
        if (b.n < Schools.MIN_BARS || id.coins && b.v == null || id == Id.CVD && b.tb == null) return none()
        fun side(v: Double, a: Double, c: Double) = if (v > a) 1 else if (v < c) -1 else 0
        fun one(y: DoubleArray, how: Schools.Msg, t: Schools.Tone, name: String) = listOf(Schools.Curve(y, t, name, how))
        return when (id) {
            Id.EMA -> { val na = i("a"); val nb = max(i("b"), na + 1); val f = Schools.ema(b.c, na); val s = Schools.ema(b.c, nb); if (s[z].isNaN()) return none(); val how = Schools.Msg(R.string.sch_i_h_ema, na, nb)
                Out(id, true, if (px > f[z] && f[z] > s[z]) 1 else if (px < f[z] && f[z] < s[z]) -1 else 0, 0, "$na / $nb", how, listOf(Schools.Curve(f, gold, "EMA $na", how), Schools.Curve(s, Schools.Tone.BLUE, "EMA $nb", how)), null) }
            Id.SUPERTREND -> { val (y, s) = superTrend(b, i("n"), p.getValue("k")); val how = Schools.Msg(R.string.sch_i_h_super); val v = s[z]
                fun part(q: Int) = Schools.Curve(DoubleArray(b.n) { if (s[it] == q) y[it] else Double.NaN }, if (q > 0) up else dn, if (q == v) "SuperTrend" else "", how)
                Out(id, true, v, 0, Assets.fmt(y[z], true), how, listOf(part(1), part(-1)), null) }
            Id.RSI -> { val y = Schools.rsi(b.c, i("n")); val how = Schools.Msg(R.string.sch_i_h_rsi, i("n")); Out(id, true, side(y[z], 55.0, 45.0), 0, "${Math.round(y[z])}", how, emptyList(), Panel(one(y, how, gold, "RSI"), null, listOf(30.0, 70.0), 0.0, 100.0)) }
            Id.STOCH -> { val y = stochastic(b, i("n"), i("s")); val how = Schools.Msg(R.string.sch_i_h_stoch, i("n")); Out(id, true, side(y[z], 55.0, 45.0), 0, "${Math.round(y[z])}", how, emptyList(), Panel(one(y, how, Schools.Tone.VIOLET, "Stochastic"), null, listOf(30.0, 70.0), 0.0, 100.0)) }
            Id.ADX -> { val y = adx(b, i("n")); if (y[z].isNaN()) return none(); val how = Schools.Msg(R.string.sch_i_h_adx); Out(id, true, 0, if (y[z] >= 25) 1 else -1, "${Math.round(y[z])}", how, emptyList(), Panel(one(y, how, Schools.Tone.BLUE, "ADX"), null, listOf(25.0), 0.0, 60.0)) }
            Id.MACD -> { val na = i("a"); val nb = max(i("b"), na + 1); val f = Schools.ema(b.c, na); val s = Schools.ema(b.c, nb); val from = nb - 1; val md = DoubleArray(b.n - from) { f[it + from] - s[it + from] }; val sg = Schools.ema(md, i("s"))
                val how = Schools.Msg(R.string.sch_i_h_macd, na, nb); fun full(x: DoubleArray) = DoubleArray(b.n) { if (it < from) Double.NaN else x[it - from] }
                val m = full(md); val g = full(sg); if (g[z].isNaN()) return none()
                val hist = DoubleArray(b.n) { m[it] - g[it] }; Out(id, true, hist[z].let { if (it > 0) 1 else if (it < 0) -1 else 0 }, 0, null, how, emptyList(),
                    Panel(listOf(Schools.Curve(m, gold, "MACD", how), Schools.Curve(g, Schools.Tone.VIOLET, "", how)), hist, emptyList(), null, null, true)) }
            Id.BOLLINGER, Id.ICHIMOKU -> { val r = Schools.read(if (id == Id.BOLLINGER) Schools.Id.BOLLINGER else Schools.Id.ICHIMOKU, b, frame, own); if (!r.seen) return none()
                Out(id, true, r.vote, 0, null, Schools.Msg(if (id == Id.BOLLINGER) R.string.sch_i_h_boll else R.string.sch_i_h_ichi), r.draws, null) }
            Id.SAR -> { val (y, s) = sar(b, p.getValue("s")); val how = Schools.Msg(R.string.sch_i_h_sar); Out(id, true, s[z], 0, Assets.fmt(y[z], true), how, listOf(Schools.Points(y, s, how)), null) }
            Id.CCI -> { val y = cci(b, i("n")); val how = Schools.Msg(R.string.sch_i_h_cci, i("n")); Out(id, true, side(y[z], 50.0, -50.0), 0, "${Math.round(y[z])}", how, emptyList(), Panel(one(y, how, Schools.Tone.UP, "CCI"), null, listOf(-100.0, 100.0), null, null, true)) }
            Id.ATR -> { val y = wilder(trueRange(b), i("n")); val how = Schools.Msg(R.string.sch_i_h_atr, i("n")); val w = y.takeLast(120).filter { !it.isNaN() }; val rank = w.count { it < y[z] }.toDouble() / w.size
                Out(id, true, 0, if (rank > 0.8) 1 else if (rank < 0.2) -1 else 0, Assets.fmtLike(y[z], px), how, emptyList(), Panel(one(y, how, Schools.Tone.GREY, "ATR"), null, emptyList(), null, null)) }
            Id.VWAP -> { val y = vwap(b, frame) ?: return none(); if (y[z].isNaN()) return none(); val how = Schools.Msg(R.string.sch_i_h_vwap, Schools.Msg(when (frame) { "M15", "H1" -> R.string.sch_i_day; "H4" -> R.string.sch_i_week; "W1" -> R.string.sch_i_year; else -> R.string.sch_i_month }))
                Out(id, true, if (px > y[z]) 1 else if (px < y[z]) -1 else 0, 0, Assets.fmt(y[z], true), how, listOf(Schools.Curve(y, Schools.Tone.VIOLET, "VWAP", how)), null) }
            else -> more(id, b, p) ?: none()
        }
    }

    private fun more(id: Id, b: Schools.Bars, p: Map<String, Double>): Out? {
        val z = b.n - 1; val px = b.c.last(); val n = p["n"]?.toInt() ?: 0; val gold = Schools.Tone.GOLD; val blue = Schools.Tone.BLUE; val vio = Schools.Tone.VIOLET
        fun side(v: Double, a: Double, c: Double) = if (v > a) 1 else if (v < c) -1 else 0
        fun full(x: DoubleArray, from: Int) = DoubleArray(b.n) { if (it < from) Double.NaN else x[it - from] }
        fun strip(y: DoubleArray, name: String, how: Schools.Msg, vote: Int, guides: List<Double>, lo: Double? = null, hi: Double? = null, zero: Boolean = false, value: String = "${Math.round(y[z])}", tone: Schools.Tone = gold) =
            if (y[z].isNaN()) null else Out(id, true, vote, 0, value, how, emptyList(), Panel(listOf(Schools.Curve(y, tone, name, how)), null, guides, lo, hi, zero))
        /** A running total beside its own average: above it money comes in. */
        fun total(y: DoubleArray, name: String, how: Schools.Msg): Out? { val e = Schools.ema(y, n); if (e[z].isNaN()) return null
            return Out(id, true, sign(y[z] - e[z]).toInt(), 0, null, how, emptyList(), Panel(listOf(Schools.Curve(y, vio, name, how), Schools.Curve(e, Schools.Tone.GREY, "", how)), null, emptyList(), null, null)) }
        return when (id) {
            Id.SMA -> { val na = p.getValue("a").toInt(); val nb = max(p.getValue("b").toInt(), na + 1); val f = sma(b.c, na); val s = sma(b.c, nb); if (s[z].isNaN()) return null; val how = Schools.Msg(R.string.sch_i_h_ema, na, nb)
                Out(id, true, if (px > f[z] && f[z] > s[z]) 1 else if (px < f[z] && f[z] < s[z]) -1 else 0, 0, "$na / $nb", how, listOf(Schools.Curve(f, gold, "SMA $na", how), Schools.Curve(s, blue, "SMA $nb", how)), null) }
            Id.HMA -> { val y = hma(b.c, n); if (y[z - 1].isNaN()) return null; val how = Schools.Msg(R.string.sch_i_h_hma, n); Out(id, true, sign(y[z] - y[z - 1]).toInt(), 0, Assets.fmt(y[z], true), how, listOf(Schools.Curve(y, vio, "HMA $n", how)), null) }
            Id.AROON -> { val u = aroon(b, n, true); val d = aroon(b, n, false); val how = Schools.Msg(R.string.sch_i_h_aroon, n)
                Out(id, true, if (u[z] >= 70 && d[z] <= 50) 1 else if (d[z] >= 70 && u[z] <= 50) -1 else 0, 0, "${Math.round(u[z])} / ${Math.round(d[z])}", how, emptyList(), Panel(listOf(Schools.Curve(u, Schools.Tone.UP, "Aroon ↑", how), Schools.Curve(d, Schools.Tone.DOWN, "Aroon ↓", how)), null, listOf(30.0, 70.0), -4.0, 104.0)) }
            Id.VORTEX -> { val u = vortex(b, n, true); val d = vortex(b, n, false); val how = Schools.Msg(R.string.sch_i_h_vortex)
                Out(id, true, if (u[z] > d[z] * 1.03) 1 else if (d[z] > u[z] * 1.03) -1 else 0, 0, null, how, emptyList(), Panel(listOf(Schools.Curve(u, Schools.Tone.UP, "VI+", how), Schools.Curve(d, Schools.Tone.DOWN, "VI−", how)), null, emptyList(), null, null)) }
            Id.DONCHIAN -> { val u = top(b, n); val l = low(b, n); val m = DoubleArray(b.n) { (u[it] + l[it]) / 2 }; val how = Schools.Msg(R.string.sch_i_h_donch, n); val r = (px - l[z]) / max(u[z] - l[z], 1e-12)
                Out(id, true, side(r, 0.65, 0.35), 0, null, how, listOf(Schools.Curve(u, blue, "Donchian", how), Schools.Curve(m, gold, "", how), Schools.Curve(l, blue, "", how)), null) }
            Id.KELTNER -> { val m = Schools.ema(b.c, n); val a = wilder(trueRange(b), n); val k = p.getValue("k"); val how = Schools.Msg(R.string.sch_i_h_kelt, n); if (m[z - 5].isNaN()) return null
                Out(id, true, if (px > m[z] && m[z] > m[z - 5]) 1 else if (px < m[z] && m[z] < m[z - 5]) -1 else 0, 0, null, how, listOf(Schools.Curve(DoubleArray(b.n) { m[it] + k * a[it] }, vio, "Keltner", how), Schools.Curve(m, gold, "", how), Schools.Curve(DoubleArray(b.n) { m[it] - k * a[it] }, vio, "", how)), null) }
            Id.WILLR -> { val s = stochastic(b, n, 1); strip(DoubleArray(b.n) { s[it] - 100 }, "Williams %R", Schools.Msg(R.string.sch_i_h_willr, n), side(s[z], 55.0, 45.0), listOf(-80.0, -20.0), -100.0, 0.0) }
            Id.STOCHRSI -> { val r = Schools.rsi(b.c, 14); val k = DoubleArray(b.n) { i -> if (i < 14 + n - 1) Double.NaN else { var h = r[i]; var l = r[i]; for (j in i - n + 1..i) { h = max(h, r[j]); l = min(l, r[j]) }; if (h > l) 100 * (r[i] - l) / (h - l) else 50.0 } }
                val y = sma(k, 3); strip(y, "Stoch RSI", Schools.Msg(R.string.sch_i_h_srsi, n), side(y[z], 55.0, 45.0), listOf(20.0, 80.0), 0.0, 100.0, tone = blue) }
            Id.ROC -> { val y = DoubleArray(b.n) { if (it < n) Double.NaN else 100 * (b.c[it] / b.c[it - n] - 1) }; strip(y, "ROC", Schools.Msg(R.string.sch_i_h_roc, n), sign(y[z]).toInt(), emptyList(), zero = true, value = String.format(java.util.Locale.US, "%.2f%%", y[z])) }
            Id.TRIX -> { val e1 = Schools.ema(b.c, n); val e2 = Schools.ema(e1.copyOfRange(n - 1, b.n), n); if (e2.size < 2 * n) return null; val e3 = Schools.ema(e2.copyOfRange(n - 1, e2.size), n); val e = full(e3, 2 * n - 2)
                val y = DoubleArray(b.n) { if (it == 0) Double.NaN else 100 * (e[it] / e[it - 1] - 1) }; strip(y, "TRIX", Schools.Msg(R.string.sch_i_h_trix, n), if (y[z].isNaN()) 0 else sign(y[z]).toInt(), emptyList(), zero = true, value = String.format(java.util.Locale.US, "%.3f%%", y[z])) }
            Id.AO -> { val m = DoubleArray(b.n) { (b.h[it] + b.l[it]) / 2 }; val f = sma(m, 5); val s = sma(m, 34); val y = DoubleArray(b.n) { f[it] - s[it] }; val how = Schools.Msg(R.string.sch_i_h_ao)
                Out(id, true, sign(y[z]).toInt(), 0, null, how, emptyList(), Panel(emptyList(), y, emptyList(), null, null, true, "Awesome", how)) }
            Id.UO -> { val y = ultimate(b); strip(y, "Ultimate", Schools.Msg(R.string.sch_i_h_uo), side(y[z], 55.0, 45.0), listOf(30.0, 70.0), 0.0, 100.0) }
            Id.MFI -> { val y = mfi(b, n); strip(y, "MFI", Schools.Msg(R.string.sch_i_h_mfi, n), side(y[z], 55.0, 45.0), listOf(20.0, 80.0), 0.0, 100.0, tone = Schools.Tone.UP) }
            Id.VPVR -> { val q = Schools.profile(b, max(0, b.n - n), 40) ?: return null; if (!q.vol) return null; val how = Schools.Msg(R.string.sch_i_h_vp); fun ln(y: Double, nm: String, t: Schools.Tone, w: Schools.Msg, dash: Boolean) = Schools.Seg(q.from, y, z, y, t, nm, w, extend = true, dashed = dash)
                val e = Schools.Msg(R.string.sch_why_va); Out(id, true, if (px > q.vah) 1 else if (px < q.val0) -1 else 0, 0, "POC " + Assets.fmt(q.pc, true), how, listOf(Schools.Profile(q, how), ln(q.pc, "POC", gold, Schools.Msg(R.string.sch_why_poc_v), false), ln(q.vah, "VAH", Schools.Tone.GREY, e, true), ln(q.val0, "VAL", Schools.Tone.GREY, e, true)), null) }
            Id.OBV -> total(obv(b), "OBV", Schools.Msg(R.string.sch_i_h_obv)); Id.CVD -> total(cvd(b), "CVD", Schools.Msg(R.string.sch_i_h_cvd)); Id.AD -> total(sumUp(money(b)), "A/D", Schools.Msg(R.string.sch_i_h_ad))
            Id.CMF -> { val y = cmf(b, n); strip(y, "CMF", Schools.Msg(R.string.sch_i_h_cmf, n), side(y[z], 0.05, -0.05), emptyList(), zero = true, value = String.format(java.util.Locale.US, "%.2f", y[z]).let { if (it == "-0.00") "0.00" else it }, tone = Schools.Tone.UP) }
            else -> null
        }
    }

    /** RSI and the stochastic share one strip (both 0–100), every other one has its own. */
    fun panels(l: List<Out>): List<Panel> { val p = l.filter { it.panel != null }; val both = p.filter { it.id == Id.RSI || it.id == Id.STOCH }
        return (if (both.isEmpty()) emptyList() else listOf(Panel(both.flatMap { it.panel!!.lines }, null, listOf(30.0, 70.0), 0.0, 100.0))) + (p - both.toSet()).map { it.panel!! } }

    /** [fams] the families that have a direction; [strength] ADX's word or 0. */
    class Sum(val fams: Map<Fam, Int>, val strength: Int, val twins: List<List<Id>>) {
        val up = fams.values.count { it > 0 }; val down = fams.values.count { it < 0 }
        /** Most families one way and none against. */
        val lean = if (down == 0 && up * 2 > fams.size) 1 else if (up == 0 && down * 2 > fams.size) -1 else 0
    }
    fun sum(l: List<Out>): Sum { val ok = l.filter { it.ready }; val g = ok.filter { it.id.fam.votes }.groupBy { it.id.fam }
        return Sum(g.mapValues { (_, q) -> q.sumOf { it.vote }.sign }, ok.firstOrNull { it.id == Id.ADX }?.state ?: 0, g.values.filter { it.size > 1 }.map { q -> q.map { it.id } }) }

    /** «ادمج الكل» / «مزيجي» of the indicators (owner 2026-12-26, mockup «نعم»): three groups, one voice each. */
    class Merged(val voices: Map<Schools.Fam, List<Out>>, val info: List<Out>, val fams: Map<Schools.Fam, Int>, val notes: List<Schools.Msg>) {
        val up = fams.values.count { it > 0 }; val down = fams.values.count { it < 0 }; val lean = Schools.leanOf(fams.values) }
    fun merge(l: List<Out>): Merged { val ok = l.filter { it.ready }; val v = LinkedHashMap<Schools.Fam, List<Out>>()
        for (f in listOf(Schools.Fam.TREND, Schools.Fam.MOMENTUM, Schools.Fam.VOLUME)) ok.filter { it.id.fam.group == f }.let { if (it.isNotEmpty()) v[f] = it }
        val g = v.mapValues { (_, q) -> Schools.groupVote(q.map { it.vote }) }
        return Merged(v, ok.filter { !it.id.fam.votes }, g, Schools.conflicts(g, ok)) }
}
