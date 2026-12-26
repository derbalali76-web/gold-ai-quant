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
    enum class Fam(val votes: Boolean) { TREND(true), MOMENTUM(true), VOLUME(true), STRENGTH(false), VOLATILITY(false) }
    /** [free]: open without a subscription after the launch months. [coins]: needs a traded volume, so not for spot gold. */
    enum class Id(val fam: Fam, val free: Boolean, val coins: Boolean = false) {
        EMA(Fam.TREND, true), SUPERTREND(Fam.TREND, false), RSI(Fam.MOMENTUM, true), STOCH(Fam.MOMENTUM, false), ADX(Fam.STRENGTH, false),
        MACD(Fam.MOMENTUM, false), BOLLINGER(Fam.MOMENTUM, false), ICHIMOKU(Fam.TREND, false), SAR(Fam.TREND, false), CCI(Fam.MOMENTUM, false),
        ATR(Fam.VOLATILITY, false), VWAP(Fam.VOLUME, false, true)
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
        Id.ATR to listOf(P("n", R.string.sch_p_period, 14.0, 5.0, 30.0)))
    fun params(id: Id, own: Map<String, Double>? = null) = PARAMS[id].orEmpty().associate { p -> p.key to (own?.get(p.key)?.coerceIn(p.min, p.max) ?: p.def) }

    /** A strip under the candles. [lo]..[hi] fixed, or null = fitted to what is visible (around zero when [zero]). */
    class Panel(val lines: List<Schools.Curve>, val hist: DoubleArray?, val guides: List<Double>, val lo: Double?, val hi: Double?, val zero: Boolean = false)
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

    /** Reads the CLOSED bars with one indicator. */
    fun read(id: Id, b: Schools.Bars, frame: String = "H1", own: Map<String, Double>? = null): Out {
        val p = params(id, own); fun i(k: String) = p.getValue(k).toInt()
        val z = b.n - 1; val px = b.c.last(); val up = Schools.Tone.UP; val dn = Schools.Tone.DOWN; val gold = Schools.Tone.GOLD
        fun none() = Out(id, false, 0, 0, null, Schools.Msg(R.string.sch_few), emptyList(), null)
        if (b.n < Schools.MIN_BARS) return none()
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
            Id.VWAP -> { val y = vwap(b, frame) ?: return none(); if (y[z].isNaN()) return none(); val how = Schools.Msg(R.string.sch_i_h_vwap, Schools.Msg(when (frame) { "H1" -> R.string.sch_i_day; "H4" -> R.string.sch_i_week; else -> R.string.sch_i_month }))
                Out(id, true, if (px > y[z]) 1 else if (px < y[z]) -1 else 0, 0, Assets.fmt(y[z], true), how, listOf(Schools.Curve(y, Schools.Tone.VIOLET, "VWAP", how)), null) }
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
}
