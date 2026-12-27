package com.goldaiquant.app

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sqrt

/**
 * «مدارس التحليل» (owner 2026-12-26, mockups «نعم»): twelve schools of technical analysis read the same closed bars on the
 * phone by fixed rules — no server, no language model — and each says what it sees, why, and what would cancel it. It never
 * says buy or sell. A school that sees nothing says so. [merge] puts them together: related schools (moving averages and
 * Ichimoku, …) are one family with ONE voice, so a crowd of cousins does not look like agreement.
 * Pure Kotlin on arrays: tested on the JVM, including on random walks. Outside «صفقاتنا» and the frozen record.
 */
object Schools {
    class Bars(val t: LongArray, val o: DoubleArray, val h: DoubleArray, val l: DoubleArray, val c: DoubleArray, val v: DoubleArray?, val tb: DoubleArray? = null) {
        val n: Int get() = c.size
        fun slice(from: Int, to: Int) = Bars(t.copyOfRange(from, to), o.copyOfRange(from, to), h.copyOfRange(from, to),
            l.copyOfRange(from, to), c.copyOfRange(from, to), v?.copyOfRange(from, to), tb?.copyOfRange(from, to))
    }

    /** Four groups, four questions (owner 2026-12-26, mockup «نعم»): where to, how fast, does the volume agree, which prices
     *  matter. Each has ONE voice, however many schools and indicators are in it. */
    enum class Fam { TREND, MOMENTUM, VOLUME, STRUCTURE }
    /** [free]: stays open without a subscription after the launch months (owner 2026-12-26). [levels]: judged by its levels in [SchoolTest]. */
    enum class Id(val fam: Fam, val free: Boolean, val levels: Boolean) {
        CLASSIC(Fam.STRUCTURE, true, true), PATTERNS(Fam.STRUCTURE, false, false), CANDLES(Fam.STRUCTURE, false, false),
        FIB(Fam.STRUCTURE, false, true), MA(Fam.TREND, true, false), ICHIMOKU(Fam.TREND, false, false),
        MOMENTUM(Fam.MOMENTUM, false, false), BOLLINGER(Fam.MOMENTUM, false, false), SMC(Fam.STRUCTURE, false, true),
        HEAT(Fam.VOLUME, false, true), PIVOT(Fam.STRUCTURE, false, true), HARMONIC(Fam.STRUCTURE, false, false),
        ELLIOTT(Fam.STRUCTURE, false, false), WYCKOFF(Fam.STRUCTURE, false, false), GANN(Fam.STRUCTURE, false, false), CYCLES(Fam.STRUCTURE, false, false),
        FLOW(Fam.VOLUME, false, false), PITCHFORK(Fam.STRUCTURE, false, false), CHANNEL(Fam.TREND, false, false), HEIKIN(Fam.TREND, false, false);
        /** Needs a traded volume, so not for spot gold. */
        val coins get() = this == FLOW
    }

    /** One number the trader may change. */
    class Param(val key: String, val label: Int, val def: Double, val min: Double, val max: Double, val step: Double)
    val PARAMS: Map<Id, List<Param>> = mapOf(
        Id.CLASSIC to listOf(Param("w", R.string.sch_p_swing, 4.0, 2.0, 10.0, 1.0), Param("n", R.string.sch_p_look, 110.0, 50.0, 250.0, 10.0)),
        Id.PATTERNS to listOf(Param("w", R.string.sch_p_swing, 4.0, 2.0, 10.0, 1.0), Param("n", R.string.sch_p_look, 110.0, 50.0, 250.0, 10.0)),
        Id.FIB to listOf(Param("n", R.string.sch_p_look, 110.0, 30.0, 250.0, 10.0)),
        Id.MA to listOf(Param("a", R.string.sch_p_fast, 20.0, 5.0, 50.0, 1.0), Param("b", R.string.sch_p_mid, 50.0, 20.0, 100.0, 5.0),
            Param("c", R.string.sch_p_slow, 200.0, 100.0, 250.0, 10.0)),
        Id.ICHIMOKU to listOf(Param("a", R.string.sch_p_tenkan, 9.0, 5.0, 20.0, 1.0), Param("b", R.string.sch_p_kijun, 26.0, 15.0, 60.0, 1.0),
            Param("c", R.string.sch_p_senkou, 52.0, 30.0, 120.0, 2.0)),
        Id.MOMENTUM to listOf(Param("r", R.string.sch_p_rsi, 14.0, 5.0, 30.0, 1.0), Param("a", R.string.sch_p_macd_f, 12.0, 5.0, 20.0, 1.0),
            Param("b", R.string.sch_p_macd_s, 26.0, 21.0, 50.0, 1.0)),
        Id.BOLLINGER to listOf(Param("n", R.string.sch_p_period, 20.0, 10.0, 50.0, 1.0), Param("k", R.string.sch_p_dev, 2.0, 1.0, 3.0, 0.5)),
        Id.SMC to listOf(Param("w", R.string.sch_p_swing, 4.0, 2.0, 10.0, 1.0)),
        Id.HEAT to listOf(Param("n", R.string.sch_p_look, 110.0, 50.0, 250.0, 10.0)),
        Id.HARMONIC to listOf(Param("e", R.string.sch_p_tol, 5.0, 2.0, 10.0, 1.0)),
        Id.GANN to listOf(Param("u", R.string.sch_p_gann, 12.0, 4.0, 40.0, 2.0)), Id.CHANNEL to listOf(Param("n", R.string.sch_p_look, 100.0, 40.0, 250.0, 10.0), Param("k", R.string.sch_p_dev, 2.0, 1.0, 3.0, 0.5)),
        Id.FLOW to listOf(Param("n", R.string.sch_p_look, 10.0, 5.0, 30.0, 1.0)))

    /** A sentence: a string resource and its arguments (Double = a price, Int = a count, Msg = another sentence). */
    class Msg(val id: Int, vararg val args: Any)

    enum class Tone { UP, DOWN, GOLD, BLUE, VIOLET, GREY }
    sealed class Draw { abstract val tone: Tone; abstract val label: String; abstract val why: Msg; abstract val bars: List<Int> }
    /** A price band from bar [from] to the right edge. [bars] are the candles it was read from. */
    class Band(val from: Int, val lo: Double, val hi: Double, override val tone: Tone, override val label: String,
               override val why: Msg, override val bars: List<Int> = emptyList(), val dashed: Boolean = false,
               /** always inside the chart, however far from the candles */ val must: Boolean = false) : Draw()
    /** A line between two points; [extend] carries it to the right edge. */
    class Seg(val i0: Int, val p0: Double, val i1: Int, val p1: Double, override val tone: Tone, override val label: String,
              override val why: Msg, override val bars: List<Int> = emptyList(), val extend: Boolean = false, val dashed: Boolean = false,
              /** a name at its first point */ val start: String = "") : Draw()
    class Curve(val y: DoubleArray, override val tone: Tone, override val label: String, override val why: Msg) : Draw() { override val bars = emptyList<Int>() }
    /** Dots at a price (parabolic SAR); [side] 1 = under the candle. */
    class Points(val y: DoubleArray, val side: IntArray, override val why: Msg) : Draw() {
        override val tone = Tone.GOLD; override val label = "SAR"; override val bars = emptyList<Int>() }
    /** The volume traded at each price, as bars from the right edge; [x]..[y] hold 70 % of it. */
    class Profile(val p: Prof, override val why: Msg) : Draw() { override val tone = Tone.BLUE; override val label = ""; override val bars = emptyList<Int>() }
    /** A moment in time; [i] may lie after the last bar. */
    class Time(val i: Int, override val label: String, override val why: Msg) : Draw() { override val tone = Tone.VIOLET; override val bars = emptyList<Int>() }
    /** Candles drawn in place of the real ones (Heikin-Ashi). */
    class Candles(val o: DoubleArray, val h: DoubleArray, val l: DoubleArray, val c: DoubleArray, override val why: Msg) : Draw() {
        override val tone = Tone.GOLD; override val label = ""; override val bars = emptyList<Int>() }
    class Cloud(val a: DoubleArray, val b: DoubleArray, override val why: Msg) : Draw() {
        override val tone = Tone.GREY; override val label = ""; override val bars = emptyList<Int>() }
    /** A mark over ([above]) or under a candle. */
    class Dot(val i: Int, val above: Boolean, override val tone: Tone, override val label: String, override val why: Msg, override val bars: List<Int>) : Draw()
    class Heat(val from: Int, val lo: Double, val step: Double, val w: DoubleArray, override val why: Msg) : Draw() {
        override val tone = Tone.GOLD; override val label = ""; override val bars = emptyList<Int>() }
    /** The small panel under the chart: RSI (0–100) and the MACD histogram. */
    class Osc(val rsi: DoubleArray, val hist: DoubleArray)

    class Level(val lo: Double, val hi: Double)
    /** [vote]: 1 up, -1 down, 0 neutral; [seen] = false: nothing to see now. */
    class Result(val id: Id, val vote: Int, val seen: Boolean, val say: List<Msg>, val cancel: Msg?, val draws: List<Draw>,
                 val levels: List<Level>, val osc: Osc? = null, val panel: Indicators.Panel? = null)

    // ---------------------------------------------------------------- small tools
    fun atr(b: Bars, n: Int = 14): DoubleArray {
        val out = DoubleArray(b.n); var a = 0.0
        for (i in 0 until b.n) {
            val tr = if (i == 0) b.h[0] - b.l[0] else max(b.h[i] - b.l[i], max(abs(b.h[i] - b.c[i - 1]), abs(b.l[i] - b.c[i - 1])))
            a = if (i < n) (a * i + tr) / (i + 1) else a + (tr - a) / n
            out[i] = a
        }
        return out
    }
    /** NaN until [n] bars are there: a line is not drawn from too little data. */
    fun ema(x: DoubleArray, n: Int): DoubleArray {
        val out = DoubleArray(x.size) { Double.NaN }; if (x.size < n || n < 1) return out
        var e = 0.0; for (i in 0 until n) e += x[i]; e /= n; out[n - 1] = e
        val k = 2.0 / (n + 1); for (i in n until x.size) { e += (x[i] - e) * k; out[i] = e }
        return out
    }
    fun rsi(c: DoubleArray, n: Int): DoubleArray {
        val out = DoubleArray(c.size) { Double.NaN }; if (c.size <= n) return out
        var u = 0.0; var d = 0.0
        for (i in 1..n) { val g = c[i] - c[i - 1]; if (g > 0) u += g else d -= g }
        u /= n; d /= n; out[n] = if (u + d == 0.0) 50.0 else 100 * u / (u + d)
        for (i in n + 1 until c.size) {
            val g = c[i] - c[i - 1]; u = (u * (n - 1) + max(g, 0.0)) / n; d = (d * (n - 1) + max(-g, 0.0)) / n
            out[i] = if (u + d == 0.0) 50.0 else 100 * u / (u + d)
        }
        return out
    }
    /** Turning highs / lows: the extreme of [w] bars on each side, so only known [w] bars later. */
    fun pivots(b: Bars, w: Int, from: Int, high: Boolean): List<Int> {
        val x = if (high) b.h else b.l; val out = ArrayList<Int>()
        for (i in max(from, w) until b.n - w) {
            var ok = true
            for (j in i - w..i + w) if (j != i) { val worse = if (high) x[j] > x[i] || (x[j] == x[i] && j < i) else x[j] < x[i] || (x[j] == x[i] && j < i)
                if (worse) { ok = false; break } }
            if (ok) out += i
        }
        return out
    }
    internal fun hh(b: Bars, a: Int, z: Int): Double { var m = b.h[a]; for (i in a..z) m = max(m, b.h[i]); return m }
    internal fun ll(b: Bars, a: Int, z: Int): Double { var m = b.l[a]; for (i in a..z) m = min(m, b.l[i]); return m }

    fun params(id: Id, own: Map<String, Double>? = null): Map<String, Double> =
        PARAMS[id].orEmpty().associate { p -> p.key to (own?.get(p.key)?.coerceIn(p.min, p.max) ?: p.def) }

    const val MIN_BARS = 60
    /** Reads the CLOSED bars [b] (oldest first) with school [id]. [frame] "M15" | "H1" | "H4" | "D1" | "W1" (the pivot period follows it). */
    fun read(id: Id, b: Bars, frame: String = "H1", own: Map<String, Double>? = null): Result {
        if (b.n < MIN_BARS) return none(id, R.string.sch_few)
        val p = params(id, own); val a = atr(b).last()
        if (!(a > 0)) return none(id, R.string.sch_few)
        return when (id) {
            Id.CLASSIC -> classic(b, a, p); Id.PATTERNS -> patterns(b, a, p); Id.CANDLES -> candles(b, a); Id.FIB -> fib(b, a, p)
            Id.MA -> ma(b, a, p); Id.ICHIMOKU -> ichimoku(b, p); Id.MOMENTUM -> momentum(b, p); Id.BOLLINGER -> bollinger(b, p)
            Id.SMC -> smc(b, a, p); Id.HEAT -> heat(b, p); Id.PIVOT -> pivot(b, a, frame); Id.HARMONIC -> harmonic(b, a, p)
            Id.ELLIOTT -> MoreSchools.elliott(b, a); Id.WYCKOFF -> MoreSchools.wyckoff(b, a); Id.GANN -> MoreSchools.gann(b, a, p); Id.CYCLES -> MoreSchools.cycles(b); Id.FLOW -> MoreSchools.flow(b, p)
            Id.PITCHFORK -> MoreSchools.pitchfork(b, a); Id.CHANNEL -> MoreSchools.channel(b, a, p); Id.HEIKIN -> MoreSchools.heikin(b)
        }
    }
    internal fun none(id: Id, msg: Int, osc: Osc? = null) = Result(id, 0, false, listOf(Msg(msg)), null, emptyList(), emptyList(), osc)
    private fun Map<String, Double>.i(k: String) = getValue(k).toInt()

    // ---------------------------------------------------------------- 1. classic: zones, trend line, structure
    private class Zone(val lo: Double, val hi: Double, val bars: List<Int>)
    private fun zones(b: Bars, a: Double, his: List<Int>, los: List<Int>): List<Zone> {
        val pts = (his.map { it to b.h[it] } + los.map { it to b.l[it] }).sortedBy { it.second }
        val out = ArrayList<Zone>(); var cur = ArrayList<Pair<Int, Double>>()
        fun flush() { if (cur.isNotEmpty()) out += Zone(cur.first().second - a * 0.12, cur.last().second + a * 0.12, cur.map { it.first }.sorted()) }
        for (q in pts) {
            if (cur.isNotEmpty() && (q.second - cur.last().second > a * 0.5 || q.second - cur.first().second > a * 1.0)) { flush(); cur = ArrayList() }
            cur += q
        }
        flush(); return out
    }
    private fun classic(b: Bars, a: Double, p: Map<String, Double>): Result {
        val n = b.n; val from = max(0, n - p.i("n")); val px = b.c.last()
        val his = pivots(b, p.i("w"), from, true); val los = pivots(b, p.i("w"), from, false)
        val z = zones(b, a, his, los)
        val below = z.filter { it.hi < px }.sortedByDescending { it.hi }; val above = z.filter { it.lo > px }.sortedBy { it.lo }
        // the nearest zone, then the nearest one with more turns than it (a stronger one further away)
        fun two(l: List<Zone>) = l.firstOrNull()?.let { f -> listOfNotNull(f, l.drop(1).firstOrNull { it.bars.size > f.bars.size } ?: l.getOrNull(1)) }.orEmpty()
        val sup = two(below); val res = two(above); val d = ArrayList<Draw>()
        for (s in sup) d += Band(s.bars.first(), s.lo, s.hi, Tone.UP, "", Msg(R.string.sch_why_sup, s.bars.size), s.bars)
        for (s in res) d += Band(s.bars.first(), s.lo, s.hi, Tone.DOWN, "", Msg(R.string.sch_why_res, s.bars.size), s.bars)
        fun line(q: List<Int>, x: DoubleArray, up: Boolean) {
            if (q.size < 2) return; val i0 = q[q.size - 2]; val i1 = q.last(); val k = (x[i1] - x[i0]) / (i1 - i0)
            if (if (up) k <= 0 else k >= 0) return
            for (i in i1 + 1 until n) { val y = x[i1] + k * (i - i1); if (if (up) b.c[i] < y - a * 0.3 else b.c[i] > y + a * 0.3) return }
            d += Seg(i0, x[i0], i1, x[i1], Tone.GOLD, "", Msg(if (up) R.string.sch_why_line_up else R.string.sch_why_line_dn), listOf(i0, i1), extend = true)
        }
        line(los, b.l, true); line(his, b.h, false)
        var vote = 0
        if (his.size > 1 && los.size > 1) {
            val hu = b.h[his.last()] - b.h[his[his.size - 2]]; val lu = b.l[los.last()] - b.l[los[los.size - 2]]
            if (hu > 0 && lu > 0) vote = 1 else if (hu < 0 && lu < 0) vote = -1
            if (vote == 1 && px < b.l[los.last()] || vote == -1 && px > b.h[his.last()]) vote = 0     // the structure is already broken
        }
        val say = arrayListOf(Msg(when (vote) { 1 -> R.string.sch_cl_up; -1 -> R.string.sch_cl_dn; else -> R.string.sch_cl_mix }))
        sup.firstOrNull()?.let { say += Msg(R.string.sch_near_sup, it.lo, it.hi, it.bars.size) }
        res.firstOrNull()?.let { say += Msg(R.string.sch_near_res, it.lo, it.hi, it.bars.size) }
        val cancel = when (vote) { 1 -> Msg(R.string.sch_cancel_below, b.l[los.last()]); -1 -> Msg(R.string.sch_cancel_above, b.h[his.last()]); else -> null }
        return Result(Id.CLASSIC, vote, z.isNotEmpty(), say, cancel, d, (sup + res).map { Level(it.lo, it.hi) })
    }

    // ---------------------------------------------------------------- 2. chart patterns
    private fun patterns(b: Bars, a: Double, p: Map<String, Double>): Result {
        val n = b.n; val w = p.i("w"); val from = max(0, n - p.i("n"))
        val his = pivots(b, w, from, true); val los = pivots(b, w, from, false)
        class Hit(val at: Int, val r: Result)
        val hits = ArrayList<Hit>()
        // the first close beyond the neck line after the pattern, or -1
        fun broke(after: Int, y: (Int) -> Double, down: Boolean): Int {
            for (i in after + 1 until n) if (if (down) b.c[i] < y(i) else b.c[i] > y(i)) return i
            return -1
        }
        // head and shoulders, double top (and upside down): a neck line, then broken (fresh) or still forming
        fun add(ps: List<Int>, i0: Int, y0: Double, i1: Int, y1: Double, top: Boolean, name: Int, why: Int, edge: Double) {
            val k = if (i1 == i0) 0.0 else (y1 - y0) / (i1 - i0); val y = { i: Int -> y0 + k * (i - i0) }
            val end = ps.last(); val br = broke(end, y, top)
            if (br < 0 && n - end > 40 || br >= 0 && n - br > 20) return
            // the opposite extreme was passed: the pattern failed
            for (i in end + 1 until n) if (if (top) b.c[i] > edge else b.c[i] < edge) return
            val x = if (top) b.h else b.l; val t = if (top) Tone.DOWN else Tone.UP; val d = ArrayList<Draw>()
            for (j in 1 until ps.size) d += Seg(ps[j - 1], x[ps[j - 1]], ps[j], x[ps[j]], t, "", Msg(why), ps)
            d += Seg(i0, y0, max(i1, end), y(max(i1, end)), Tone.GOLD, "", Msg(R.string.sch_why_neck), listOf(i0, i1).distinct(), extend = true)
            val nk = y(n - 1)
            val say = listOf(Msg(name), if (br >= 0) Msg(if (top) R.string.sch_pt_broke_dn else R.string.sch_pt_broke_up, nk, n - 1 - br)
                else Msg(if (top) R.string.sch_pt_form_dn else R.string.sch_pt_form_up, nk))
            hits += Hit(max(end, br), Result(Id.PATTERNS, if (br < 0) 0 else if (top) -1 else 1, true, say,
                Msg(if (top) R.string.sch_cancel_above else R.string.sch_cancel_below, edge), d, listOf(Level(nk - a * 0.1, nk + a * 0.1))))
        }
        fun scan(ps: List<Int>, top: Boolean) {
            val x = if (top) b.h else b.l; val s = if (top) 1 else -1
            fun valley(i: Int, j: Int): Int { var m = i; for (k in i..j) if (if (top) b.l[k] < b.l[m] else b.h[k] > b.h[m]) m = k; return m }
            val y = if (top) b.l else b.h
            if (ps.size >= 3) { val (q, r, u) = ps.takeLast(3)
                val m1 = valley(q, r); val m2 = valley(r, u)
                if (s * (x[r] - x[q]) > a && s * (x[r] - x[u]) > a && abs(x[q] - x[u]) < a * 1.2 && abs(y[m1] - y[m2]) < a * 1.5 &&
                    s * (min(x[q] * s, x[u] * s) * s - max(y[m1] * s, y[m2] * s) * s) > a)
                    add(listOf(q, r, u), m1, y[m1], m2, y[m2], top, if (top) R.string.sch_pt_hs else R.string.sch_pt_ihs, R.string.sch_why_hs, x[r])
            }
            if (ps.size >= 2) { val (q, u) = ps.takeLast(2); val m = valley(q, u)
                if (abs(x[q] - x[u]) < a * 0.5 && u - q >= 8 && s * (min(x[q] * s, x[u] * s) * s - y[m]) > a * 2)
                    add(listOf(q, u), m, y[m], m, y[m], top, if (top) R.string.sch_pt_dt else R.string.sch_pt_db, R.string.sch_why_dbl,
                        if (top) max(x[q], x[u]) else min(x[q], x[u]))
            }
        }
        scan(his, true); scan(los, false)
        // triangles: the last two highs and the last two lows close in on each other, price still inside
        if (his.size >= 2 && los.size >= 2) {
            val (h0, h1) = his.takeLast(2); val (l0, l1) = los.takeLast(2)
            val kh = (b.h[h1] - b.h[h0]) / (h1 - h0); val kl = (b.l[l1] - b.l[l0]) / (l1 - l0)
            val up = { i: Int -> b.h[h1] + kh * (i - h1) }; val dn = { i: Int -> b.l[l1] + kl * (i - l1) }
            val s = min(h0, l0); val e = max(h1, l1); val g0 = up(s) - dn(s); val g1 = up(n - 1) - dn(n - 1); val flat = a * 0.03
            val inside = (e + 1 until n).all { b.c[it] < up(it) + a * 0.1 && b.c[it] > dn(it) - a * 0.1 }
            if (inside && g1 > 0 && g1 < g0 * 0.7 && g0 > a * 2.5 && n - e <= 30 && kh <= flat && kl >= -flat) {
                val name = if (kh > -flat) R.string.sch_pt_asc else if (kl < flat) R.string.sch_pt_desc else R.string.sch_pt_sym
                hits += Hit(e, Result(Id.PATTERNS, 0, true, listOf(Msg(name), Msg(R.string.sch_pt_wait, dn(n - 1), up(n - 1))), null, listOf(
                    Seg(h0, b.h[h0], h1, b.h[h1], Tone.DOWN, "", Msg(R.string.sch_why_tri), listOf(h0, h1), extend = true),
                    Seg(l0, b.l[l0], l1, b.l[l1], Tone.UP, "", Msg(R.string.sch_why_tri), listOf(l0, l1), extend = true)),
                    listOf(Level(dn(n - 1) - a * 0.1, dn(n - 1) + a * 0.1), Level(up(n - 1) - a * 0.1, up(n - 1) + a * 0.1))))
            }
        }
        return hits.maxByOrNull { it.at }?.r ?: none(Id.PATTERNS, R.string.sch_pt_none)
    }

    // ---------------------------------------------------------------- 3. Japanese candles
    /** The pattern ending at bar [i]: name and direction (0 = doji), read only after a move into it. */
    fun candleAt(b: Bars, a: Double, i: Int): Triple<Int, Int, Int>? {
        if (i < 12) return null
        val r = b.h[i] - b.l[i]; if (r < a * 0.35) return null
        val body = abs(b.c[i] - b.o[i]); val up = min(b.o[i], b.c[i]); val hi = max(b.o[i], b.c[i])
        val lowW = up - b.l[i]; val highW = b.h[i] - hi
        val before = b.c[i - 1] - b.c[i - 9]; val fell = before < -a * 1.2; val rose = before > a * 1.2
        fun bull(k: Int) = b.c[k] > b.o[k]
        fun bd(k: Int) = abs(b.c[k] - b.o[k])
        val b2 = b.c[i - 2] - b.c[i - 10]
        if (bd(i - 2) > a * 0.6 && bd(i - 1) < a * 0.3 && body > a * 0.6) {
            val mid = (b.o[i - 2] + b.c[i - 2]) / 2
            if (!bull(i - 2) && bull(i) && b.c[i] > mid && b2 < -a) return Triple(R.string.sch_cd_morning, 1, 3)
            if (bull(i - 2) && !bull(i) && b.c[i] < mid && b2 > a) return Triple(R.string.sch_cd_evening, -1, 3)
        }
        if (body > a * 0.5 && bd(i - 1) > a * 0.15) {
            if (fell && bull(i) && !bull(i - 1) && b.c[i] >= b.o[i - 1] && b.o[i] <= b.c[i - 1] + a * 0.05) return Triple(R.string.sch_cd_bull_eng, 1, 2)
            if (rose && !bull(i) && bull(i - 1) && b.c[i] <= b.o[i - 1] && b.o[i] >= b.c[i - 1] - a * 0.05) return Triple(R.string.sch_cd_bear_eng, -1, 2)
        }
        if (r > a * 0.8) {
            if (fell && lowW > body * 2 && lowW > r * 0.6 && highW < r * 0.15) return Triple(R.string.sch_cd_hammer, 1, 1)
            if (rose && highW > body * 2 && highW > r * 0.6 && lowW < r * 0.15) return Triple(R.string.sch_cd_star, -1, 1)
            if (body < r * 0.08 && (fell || rose)) return Triple(R.string.sch_cd_doji, 0, 1)
        }
        return null
    }
    private fun candles(b: Bars, a: Double): Result {
        val n = b.n; val at = atr(b); val d = ArrayList<Draw>(); var last: Pair<Int, Triple<Int, Int, Int>>? = null
        for (i in max(12, n - 60) until n) candleAt(b, at[i], i)?.let { x ->
            val (name, dir, k) = x; last = i to x
            d += Dot(i, dir < 0, if (dir > 0) Tone.UP else if (dir < 0) Tone.DOWN else Tone.GREY, "", Msg(R.string.sch_why_candle, Msg(name), Msg(when {
                dir > 0 -> R.string.sch_cd_m_up; dir < 0 -> R.string.sch_cd_m_dn; else -> R.string.sch_cd_m_0 })), (i - k + 1..i).toList())
        }
        val (i, x) = last ?: return none(Id.CANDLES, R.string.sch_cd_none)
        val fresh = n - 1 - i <= 3; val (name, dir, k) = x
        val lo = ll(b, i - k + 1, i); val hi = hh(b, i - k + 1, i)
        val alive = fresh && (dir > 0 && b.c.last() >= lo || dir < 0 && b.c.last() <= hi)
        return Result(Id.CANDLES, if (alive) dir else 0, true, listOf(Msg(R.string.sch_cd_last, Msg(name), n - 1 - i),
            Msg(if (!fresh || dir != 0 && !alive) R.string.sch_cd_old else when { dir > 0 -> R.string.sch_cd_m_up; dir < 0 -> R.string.sch_cd_m_dn; else -> R.string.sch_cd_m_0 })),
            if (!alive) null else Msg(if (dir > 0) R.string.sch_cancel_below else R.string.sch_cancel_above, if (dir > 0) lo else hi), d.takeLast(12), emptyList())
    }

    // ---------------------------------------------------------------- 4. Fibonacci on the largest move in view
    private fun fib(b: Bars, a: Double, p: Map<String, Double>): Result {
        val n = b.n; val from = max(0, n - p.i("n")); var iH = from; var iL = from
        for (i in from until n) { if (b.h[i] >= b.h[iH]) iH = i; if (b.l[i] <= b.l[iL]) iL = i }
        val hi = b.h[iH]; val lo = b.l[iL]; if (hi - lo < a * 3 || iH == iL) return none(Id.FIB, R.string.sch_fb_none)
        val up = iL < iH; val px = b.c.last(); val back = if (up) (hi - px) / (hi - lo) else (px - lo) / (hi - lo)
        val at = { r: Double -> if (up) hi - r * (hi - lo) else lo + r * (hi - lo) }
        val s = min(iH, iL); val d = ArrayList<Draw>()
        d += Seg(if (up) iL else iH, if (up) lo else hi, if (up) iH else iL, if (up) hi else lo, Tone.GREY, "", Msg(R.string.sch_why_leg), listOf(iL, iH).sorted(), dashed = true)
        val g0 = min(at(0.5), at(0.618)); val g1 = max(at(0.5), at(0.618))
        d += Band(s, g0, g1, Tone.GOLD, "", Msg(R.string.sch_why_gold), listOf(iL, iH).sorted())
        for (r in doubleArrayOf(0.0, 0.236, 0.382, 0.5, 0.618, 0.786, 1.0))
            d += Seg(s, at(r), n - 1, at(r), if (r == 0.5 || r == 0.618) Tone.GOLD else Tone.BLUE, pct(r), Msg(R.string.sch_why_fib, pct(r)), listOf(iL, iH).sorted(), extend = true)
        // the leg is alive while less than half is given back; past 78.6 % it is mostly undone
        val dir = if (up) 1 else -1; val vote = if (back < 0.5) dir else if (back > 0.786) -dir else 0
        val say = listOf(Msg(if (up) R.string.sch_fb_up else R.string.sch_fb_dn, if (up) lo else hi, if (up) hi else lo),
            Msg(R.string.sch_fb_back, "${Math.round(back * 100)}%"), Msg(if (back in 0.45..0.65) R.string.sch_fb_in else R.string.sch_fb_zone, g0, g1))
        return Result(Id.FIB, vote, true, say, Msg(if (up) R.string.sch_cancel_below else R.string.sch_cancel_above, if (up) lo else hi), d,
            listOf(0.236, 0.382, 0.5, 0.618, 0.786).map { Level(at(it) - a * 0.08, at(it) + a * 0.08) })
    }
    private fun pct(r: Double) = if (r == 0.0) "0%" else if (r == 1.0) "100%" else if (r == 0.5) "50%" else String.format(java.util.Locale.US, "%.1f%%", r * 100)

    // ---------------------------------------------------------------- 5. moving averages
    private fun ma(b: Bars, a: Double, p: Map<String, Double>): Result {
        val na = p.i("a"); val nb = max(p.i("b"), na + 1); val nc = p.i("c"); val n = b.n; val px = b.c.last()
        val f = ema(b.c, na); val m = ema(b.c, nb); val s = ema(b.c, nc)
        if (f.last().isNaN() || m.last().isNaN()) return none(Id.MA, R.string.sch_few)
        var cross = -1; var cu = false
        for (i in n - 1 downTo max(1, n - 60)) { if (m[i - 1].isNaN()) break
            if ((f[i] > m[i]) != (f[i - 1] > m[i - 1])) { cross = i; cu = f[i] > m[i]; break } }
        val vote = if (px > f.last() && f.last() > m.last()) 1 else if (px < f.last() && f.last() < m.last()) -1 else 0
        val d = arrayListOf<Draw>(Curve(f, Tone.GOLD, "EMA $na", Msg(R.string.sch_why_ema, na)), Curve(m, Tone.BLUE, "EMA $nb", Msg(R.string.sch_why_ema, nb)))
        if (!s.last().isNaN()) d += Curve(s, Tone.VIOLET, "EMA $nc", Msg(R.string.sch_why_ema, nc))
        val say = arrayListOf(Msg(when (vote) { 1 -> R.string.sch_ma_up; -1 -> R.string.sch_ma_dn; else -> R.string.sch_ma_mix }, na, nb))
        if (cross >= 0) { say += Msg(if (cu) R.string.sch_ma_cross_up else R.string.sch_ma_cross_dn, na, nb, n - 1 - cross)
            d += Dot(cross, !cu, if (cu) Tone.UP else Tone.DOWN, "✕", Msg(R.string.sch_why_cross, na, nb), listOf(cross)) }
        if (!s.last().isNaN()) say += Msg(if (px > s.last()) R.string.sch_ma_over else R.string.sch_ma_under, nc, s.last())
        val lv = listOf(m.last(), s.last()).filter { !it.isNaN() }.map { Level(it - a * 0.08, it + a * 0.08) }
        return Result(Id.MA, vote, true, say, when (vote) { 1 -> Msg(R.string.sch_cancel_below, m.last()); -1 -> Msg(R.string.sch_cancel_above, m.last()); else -> null }, d, lv)
    }

    // ---------------------------------------------------------------- 6. Ichimoku
    private fun ichimoku(b: Bars, p: Map<String, Double>): Result {
        val na = p.i("a"); val nb = max(p.i("b"), na + 1); val nc = max(p.i("c"), nb + 1); val n = b.n
        if (n < nc + nb + 2) return none(Id.ICHIMOKU, R.string.sch_few)
        fun mid(k: Int) = DoubleArray(n) { i -> if (i < k - 1) Double.NaN else (hh(b, i - k + 1, i) + ll(b, i - k + 1, i)) / 2 }
        val t = mid(na); val k = mid(nb); val sb = mid(nc)
        val ca = DoubleArray(n) { i -> if (i < nb) Double.NaN else (t[i - nb] + k[i - nb]) / 2 }       // the cloud is drawn nb bars ahead
        val cb = DoubleArray(n) { i -> if (i < nb) Double.NaN else sb[i - nb] }
        val px = b.c.last(); val lo = min(ca.last(), cb.last()); val hi = max(ca.last(), cb.last())
        val place = if (px > hi) 1 else if (px < lo) -1 else 0; val vote = if (place == 1 && t.last() > k.last()) 1 else if (place == -1 && t.last() < k.last()) -1 else 0
        val d = listOf(Cloud(ca, cb, Msg(R.string.sch_why_cloud)), Curve(t, Tone.GOLD, "Tenkan", Msg(R.string.sch_why_tenkan, na)), Curve(k, Tone.BLUE, "Kijun", Msg(R.string.sch_why_kijun, nb)))
        return Result(Id.ICHIMOKU, vote, true, listOf(Msg(when (place) { 1 -> R.string.sch_ic_over; -1 -> R.string.sch_ic_under; else -> R.string.sch_ic_in }, lo, hi),
            Msg(if (t.last() > k.last()) R.string.sch_ic_tk_up else if (t.last() < k.last()) R.string.sch_ic_tk_dn else R.string.sch_ic_tk_eq)),
            when (vote) { 1 -> Msg(R.string.sch_cancel_below, lo); -1 -> Msg(R.string.sch_cancel_above, hi); else -> null }, d, listOf(Level(lo, hi)).filter { it.hi < px || it.lo > px })
    }

    // ---------------------------------------------------------------- 7. momentum: RSI, MACD, divergence
    private fun momentum(b: Bars, p: Map<String, Double>): Result {
        val nr = p.i("r"); val na = p.i("a"); val nb = max(p.i("b"), na + 1); val n = b.n
        val r = rsi(b.c, nr); val f = ema(b.c, na); val s = ema(b.c, nb); val from = nb - 1
        if (n < nb + 12 || r.last().isNaN()) return none(Id.MOMENTUM, R.string.sch_few)
        val md = DoubleArray(n - from) { f[it + from] - s[it + from] }; val sg = ema(md, 9)
        val hist = DoubleArray(n) { if (it < from) Double.NaN else md[it - from] - sg[it - from] }
        val x = r.last(); val g = hist.last(); val say = ArrayList<Msg>(); val d = ArrayList<Draw>(); val ri = Math.round(x).toInt()
        say += Msg(when { x >= 70 -> R.string.sch_mo_over; x <= 30 -> R.string.sch_mo_under; else -> R.string.sch_mo_rsi }, ri)
        say += Msg(if (g > 0) R.string.sch_mo_macd_up else R.string.sch_mo_macd_dn)
        // divergence: price makes a new turning low while RSI does not (and the other way round); only a recent one
        fun div(low: Boolean): Boolean {
            val q = pivots(b, 4, max(0, n - 90), !low); if (q.size < 2) return false
            val (i, j) = q.takeLast(2); if (n - 1 - j > 15 || r[i].isNaN()) return false
            val y = if (low) b.l else b.h; val yes = if (low) y[j] < y[i] && r[j] > r[i] + 3 && r[i] < 45 else y[j] > y[i] && r[j] < r[i] - 3 && r[i] > 55
            if (yes) { d += Seg(i, y[i], j, y[j], if (low) Tone.UP else Tone.DOWN, "", Msg(if (low) R.string.sch_why_div_up else R.string.sch_why_div_dn), listOf(i, j))
                say += Msg(if (low) R.string.sch_mo_div_up else R.string.sch_mo_div_dn) }
            return yes
        }
        val du = div(true); val dd = div(false)
        val vote = if (x > 55 && g > 0 && !dd) 1 else if (x < 45 && g < 0 && !du) -1 else 0
        return Result(Id.MOMENTUM, vote, true, say, when (vote) { 1 -> Msg(R.string.sch_mo_cancel_up); -1 -> Msg(R.string.sch_mo_cancel_dn); else -> null }, d, emptyList(), Osc(r, hist))
    }

    // ---------------------------------------------------------------- 8. Bollinger
    private fun bollinger(b: Bars, p: Map<String, Double>): Result {
        val k = p.i("n"); val dev = p.getValue("k"); val n = b.n; if (n < k + 40) return none(Id.BOLLINGER, R.string.sch_few)
        val m = DoubleArray(n) { Double.NaN }; val u = m.copyOf(); val l = m.copyOf(); val w = m.copyOf()
        for (i in k - 1 until n) { var s = 0.0; for (j in i - k + 1..i) s += b.c[j]; s /= k; var q = 0.0; for (j in i - k + 1..i) q += (b.c[j] - s) * (b.c[j] - s)
            val sd = sqrt(q / k); m[i] = s; u[i] = s + dev * sd; l[i] = s - dev * sd; w[i] = sd }
        val from = max(k - 1, n - 120); val rank = (from until n).count { w[it] < w.last() }.toDouble() / (n - from); val squeeze = rank < 0.15
        val px = b.c.last(); val rise = m.last() - m[n - 6]
        val vote = if (squeeze) 0 else if (px > m.last() && rise > 0) 1 else if (px < m.last() && rise < 0) -1 else 0
        val say = arrayListOf(Msg(when { px > u.last() -> R.string.sch_bb_over; px < l.last() -> R.string.sch_bb_under; px > m.last() -> R.string.sch_bb_top; else -> R.string.sch_bb_low }))
        say += Msg(if (squeeze) R.string.sch_bb_squeeze else if (rank > 0.85) R.string.sch_bb_wide else R.string.sch_bb_normal)
        return Result(Id.BOLLINGER, vote, true, say, when (vote) { 1 -> Msg(R.string.sch_cancel_below, m.last()); -1 -> Msg(R.string.sch_cancel_above, m.last()); else -> null },
            listOf(Curve(u, Tone.BLUE, "", Msg(R.string.sch_why_bb, k)), Curve(m, Tone.GOLD, "SMA $k", Msg(R.string.sch_why_bbm, k)), Curve(l, Tone.BLUE, "", Msg(R.string.sch_why_bb, k))), emptyList())
    }

    // ---------------------------------------------------------------- 9. liquidity (SMC): break of structure, order block, gaps
    private fun smc(b: Bars, a: Double, p: Map<String, Double>): Result {
        val n = b.n; val w = p.i("w"); val from = max(2, n - 110); val his = pivots(b, w, max(0, from - 30), true); val los = pivots(b, w, max(0, from - 30), false)
        var bk = -1; var piv = -1; var dir = 0; var usedH = -1; var usedL = -1
        for (i in from until n) {
            val qh = his.lastOrNull { it + w <= i && it < i }; val ql = los.lastOrNull { it + w <= i && it < i }
            if (qh != null && qh != usedH && b.c[i] > b.h[qh]) { usedH = qh; bk = i; piv = qh; dir = 1 }
            if (ql != null && ql != usedL && b.c[i] < b.l[ql]) { usedL = ql; bk = i; piv = ql; dir = -1 }
        }
        val px = b.c.last(); val d = ArrayList<Draw>(); val lv = ArrayList<Level>(); val say = ArrayList<Msg>(); var vote = 0; var cancel: Msg? = null
        if (bk >= 0) {
            val y = if (dir > 0) b.h[piv] else b.l[piv]
            d += Seg(piv, y, bk, y, Tone.GOLD, "BOS", Msg(if (dir > 0) R.string.sch_why_bos_up else R.string.sch_why_bos_dn), listOf(piv, bk))
            say += Msg(if (dir > 0) R.string.sch_sm_up else R.string.sch_sm_dn, y, n - 1 - bk)
            val ob = (bk - 1 downTo max(0, bk - 14)).firstOrNull { if (dir > 0) b.c[it] < b.o[it] else b.c[it] > b.o[it] }
            if (ob != null) {
                val alive = (bk + 1 until n).none { if (dir > 0) b.c[it] < b.l[ob] else b.c[it] > b.h[ob] }
                if (alive) { vote = dir; lv += Level(b.l[ob], b.h[ob])
                    d += Band(ob, b.l[ob], b.h[ob], Tone.BLUE, "OB", Msg(R.string.sch_why_ob), listOf(ob)); say += Msg(R.string.sch_sm_ob, b.l[ob], b.h[ob])
                    cancel = Msg(if (dir > 0) R.string.sch_cancel_below else R.string.sch_cancel_above, if (dir > 0) b.l[ob] else b.h[ob]) }
                else say += Msg(R.string.sch_sm_dead)
            }
        } else say += Msg(R.string.sch_sm_none)
        // fair value gaps still (partly) open; the nearest two on each side
        class Gap(val i: Int, val lo: Double, val hi: Double)
        val gaps = ArrayList<Gap>()
        for (i in from until n) {
            if (b.l[i] > b.h[i - 2] + a * 0.15) { var t = b.l[i]; for (j in i + 1 until n) t = min(t, b.l[j]); if (t > b.h[i - 2] + a * 0.05) gaps += Gap(i - 1, b.h[i - 2], t) }
            if (b.h[i] < b.l[i - 2] - a * 0.15) { var t = b.h[i]; for (j in i + 1 until n) t = max(t, b.h[j]); if (t < b.l[i - 2] - a * 0.05) gaps += Gap(i - 1, t, b.l[i - 2]) }
        }
        val bel = gaps.filter { it.hi <= px }.sortedByDescending { it.hi }.take(2); val abv = gaps.filter { it.lo >= px }.sortedBy { it.lo }.take(2)
        for (g in bel + abv) { d += Band(g.i, g.lo, g.hi, Tone.VIOLET, "FVG", Msg(R.string.sch_why_fvg), listOf(g.i - 1, g.i, g.i + 1), dashed = true); lv += Level(g.lo, g.hi) }
        abv.firstOrNull()?.let { say += Msg(R.string.sch_sm_gap_up, it.lo, it.hi) }; bel.firstOrNull()?.let { say += Msg(R.string.sch_sm_gap_dn, it.lo, it.hi) }
        return Result(Id.SMC, vote, d.isNotEmpty(), say, cancel, d, lv)
    }

    // ---------------------------------------------------------------- 10. heat map: where the price traded (volume) or stayed (time)
    /** What was traded (or, without a volume, how long the price stayed) at each of [k] prices since bar [from]. */
    class Prof(val from: Int, val lo: Double, val step: Double, val w: DoubleArray, val poc: Int, val x: Int, val y: Int, val vol: Boolean) {
        val val0 get() = lo + step * x; val vah get() = lo + step * (y + 1); val pc get() = lo + step * (poc + 0.5) }
    fun profile(b: Bars, from: Int, k: Int = 44): Prof? {
        val n = b.n; val lo = ll(b, from, n - 1); val hi = hh(b, from, n - 1); val st = (hi - lo) / k
        if (!(st > 0)) return null
        val vol = b.v != null && (from until n).all { b.v[it] > 0 }; val w = DoubleArray(k)
        for (i in from until n) { val r = max(b.h[i] - b.l[i], st * 0.01); val m = if (vol) b.v!![i] else 1.0
            val j0 = ((b.l[i] - lo) / st).toInt().coerceIn(0, k - 1); val j1 = ((b.h[i] - lo) / st).toInt().coerceIn(0, k - 1)
            for (j in j0..j1) w[j] += m * max(0.0, min(b.h[i], lo + st * (j + 1)) - max(b.l[i], lo + st * j)) / r }
        val poc = w.indices.maxByOrNull { w[it] }!!; val sum = w.sum(); var x = poc; var y = poc; var acc = w[poc]
        while (acc < sum * 0.7 && (x > 0 || y < k - 1)) { val dn = if (x > 0) w[x - 1] else -1.0; val up = if (y < k - 1) w[y + 1] else -1.0
            if (up >= dn) { y++; acc += w[y] } else { x--; acc += w[x] } }
        return Prof(from, lo, st, w, poc, x, y, vol)
    }
    private fun heat(b: Bars, p: Map<String, Double>): Result {
        val n = b.n; val from = max(0, n - p.i("n")); val q = profile(b, from) ?: return none(Id.HEAT, R.string.sch_few)
        val k = q.w.size; val lo = q.lo; val st = q.step; val w = q.w; val poc = q.poc; val vol = q.vol; val sum = w.sum(); val val0 = q.val0; val vah = q.vah; val pc = q.pc; val px = b.c.last()
        val vote = if (px > vah) 1 else if (px < val0) -1 else 0
        val d = listOf(Heat(from, lo, st, DoubleArray(k) { w[it] / w[poc] }, Msg(if (vol) R.string.sch_why_heat_v else R.string.sch_why_heat_t)),
            Seg(from, pc, n - 1, pc, Tone.GOLD, "POC", Msg(if (vol) R.string.sch_why_poc_v else R.string.sch_why_poc_t), extend = true),
            Seg(from, vah, n - 1, vah, Tone.GREY, "VAH", Msg(R.string.sch_why_va), extend = true, dashed = true), Seg(from, val0, n - 1, val0, Tone.GREY, "VAL", Msg(R.string.sch_why_va), extend = true, dashed = true))
        // other hot places: local peaks well above the average
        val av = sum / k; val peaks = (1 until k - 1).filter { w[it] >= w[it - 1] && w[it] >= w[it + 1] && w[it] > av * 1.25 }
        return Result(Id.HEAT, vote, true, listOf(Msg(R.string.sch_ht_poc, pc), Msg(when (vote) { 1 -> R.string.sch_ht_over; -1 -> R.string.sch_ht_under; else -> R.string.sch_ht_in }, val0, vah),
            Msg(if (vol) R.string.sch_ht_src_v else R.string.sch_ht_src_t)), when (vote) { 1 -> Msg(R.string.sch_cancel_below, vah); -1 -> Msg(R.string.sch_cancel_above, val0); else -> null },
            d, (peaks + poc).distinct().map { Level(lo + st * it, lo + st * (it + 1)) })
    }

    // ---------------------------------------------------------------- 11. pivot points of the last finished day / week / month (UTC)
    fun period(t: Long, frame: String): Long {
        val d = java.time.Instant.ofEpochSecond(t).atZone(java.time.ZoneOffset.UTC).toLocalDate()
        return when (frame) { "M15", "H1" -> d.toEpochDay(); "H4" -> Math.floorDiv(d.toEpochDay() + 3, 7L); "W1" -> d.year.toLong(); else -> d.year * 12L + d.monthValue }
    }
    private fun pivot(b: Bars, a: Double, frame: String): Result {
        val n = b.n; val cur = period(b.t.last(), frame); var e = n - 1; while (e >= 0 && period(b.t[e], frame) == cur) e--
        if (e < 0) return none(Id.PIVOT, R.string.sch_few)
        var s = e; val pr = period(b.t[e], frame); while (s > 0 && period(b.t[s - 1], frame) == pr) s--
        // a stub (Sunday evening of gold, or a period cut by the first bar) is joined with the one before it
        val need = when (frame) { "M15" -> 48; "H1" -> 12; "H4" -> 15; "W1" -> 26; else -> 14 }
        if (e - s + 1 < need && s > 0) { val q = period(b.t[s - 1], frame); while (s > 0 && period(b.t[s - 1], frame) == q) s-- }
        val hi = hh(b, s, e); val lo = ll(b, s, e); val c = b.c[e]; val p = (hi + lo + c) / 3; val px = b.c.last()
        val r1 = 2 * p - lo; val s1 = 2 * p - hi; val r2 = p + hi - lo; val s2 = p - (hi - lo)
        val per = Msg(when (frame) { "M15", "H1" -> R.string.sch_pv_day; "H4" -> R.string.sch_pv_week; "W1" -> R.string.sch_pv_year; else -> R.string.sch_pv_month })
        val rows = listOf("P" to p, "R1" to r1, "S1" to s1, "R2" to r2, "S2" to s2)
        val d = rows.map { (k, y) -> Seg(e + 1, y, n - 1, y, if (k == "P") Tone.GOLD else if (k.startsWith("R")) Tone.DOWN else Tone.UP, k, Msg(R.string.sch_why_pivot, per, hi, lo, c), (s..e).toList(), extend = true) }
        val vote = if (px > p + a * 0.25) 1 else if (px < p - a * 0.25) -1 else 0
        val up = rows.filter { it.second > px }.minByOrNull { it.second }; val dn = rows.filter { it.second < px }.maxByOrNull { it.second }
        val say = arrayListOf(Msg(when (vote) { 1 -> R.string.sch_pv_over; -1 -> R.string.sch_pv_under; else -> R.string.sch_pv_at }, p, per))
        up?.let { say += Msg(R.string.sch_pv_up, it.first, it.second) }; dn?.let { say += Msg(R.string.sch_pv_dn, it.first, it.second) }
        return Result(Id.PIVOT, vote, true, say, when (vote) { 1 -> Msg(R.string.sch_cancel_below, p); -1 -> Msg(R.string.sch_cancel_above, p); else -> null }, d,
            rows.map { Level(it.second - a * 0.08, it.second + a * 0.08) })
    }

    // ---------------------------------------------------------------- 12. harmonic patterns (XABCD)
    /** Alternating turns, each at least [k] ATR from the one before; the last one is the running extreme. */
    fun zigzag(b: Bars, a: Double, k: Double, from: Int): List<Pair<Int, Double>> {
        val out = ArrayList<Pair<Int, Double>>(); var dir = 0; var iH = from; var iL = from
        for (i in from until b.n) {
            if (b.h[i] > b.h[iH]) iH = i; if (b.l[i] < b.l[iL]) iL = i
            if (dir >= 0 && b.h[iH] - b.l[i] >= a * k && iH < i) { out += iH to b.h[iH]; dir = -1; iL = i; iH = i }
            else if (dir <= 0 && b.h[i] - b.l[iL] >= a * k && iL < i) { out += iL to b.l[iL]; dir = 1; iH = i; iL = i }
        }
        if (dir > 0) out += iH to b.h[iH] else if (dir < 0) out += iL to b.l[iL]
        return out
    }
    private class Shape(val name: Int, val b0: Double, val b1: Double, val d: Double)
    private val SHAPES = listOf(Shape(R.string.sch_hm_gartley, 0.618, 0.618, 0.786), Shape(R.string.sch_hm_bat, 0.382, 0.5, 0.886),
        Shape(R.string.sch_hm_butterfly, 0.786, 0.786, 1.272), Shape(R.string.sch_hm_crab, 0.382, 0.618, 1.618))
    private fun harmonic(b: Bars, a: Double, p: Map<String, Double>): Result {
        val e = p.getValue("e") / 100; val n = b.n; val px = b.c.last(); var best: Triple<Shape, List<Pair<Int, Double>>, Double>? = null
        for (k in doubleArrayOf(1.5, 2.5, 4.0)) {
            val z = zigzag(b, a, k, max(0, n - 220))
            for (back in 0..1) { val q = z.dropLast(back).takeLast(5); if (q.size < 5) continue
                val (x, aa, bb, cc, dd) = q; val xa = abs(aa.second - x.second); val ab = abs(bb.second - aa.second); val bc = abs(cc.second - bb.second)
                if (xa < a * 3 || n - 1 - dd.first > 25) continue
                val rb = ab / xa; val rc = bc / ab; val rd = abs(dd.second - aa.second) / xa; if (rc < 0.382 - e || rc > 0.886 + e) continue
                for (s in SHAPES) { val err = max(max(s.b0 - rb, rb - s.b1), abs(rd - s.d)); if (max(s.b0 - rb, rb - s.b1) <= e && abs(rd - s.d) <= e && (best == null || err < best!!.third)) best = Triple(s, q, err) }
            }
        }
        val (s, q, _) = best ?: return none(Id.HARMONIC, R.string.sch_hm_none)
        val dd = q[4]; val bull = dd.second < q[3].second; val dead = if (bull) px < dd.second - a * 0.5 else px > dd.second + a * 0.5
        if (dead) return none(Id.HARMONIC, R.string.sch_hm_none)
        val t = if (bull) Tone.UP else Tone.DOWN; val why = Msg(R.string.sch_why_harm, Msg(s.name)); val ix = q.map { it.first }; val nm = "ABCD"
        val d = ArrayList<Draw>(); for (j in 1..4) d += Seg(q[j - 1].first, q[j - 1].second, q[j].first, q[j].second, t, nm[j - 1].toString(), why, ix, start = if (j == 1) "X" else "")
        d += Seg(q[0].first, q[0].second, q[2].first, q[2].second, Tone.GREY, "", why, ix, dashed = true); d += Seg(q[2].first, q[2].second, q[4].first, q[4].second, Tone.GREY, "", why, ix, dashed = true)
        return Result(Id.HARMONIC, if (bull) 1 else -1, true, listOf(Msg(R.string.sch_hm_seen, Msg(s.name)), Msg(if (bull) R.string.sch_hm_up else R.string.sch_hm_dn, dd.second)),
            Msg(if (bull) R.string.sch_cancel_below else R.string.sch_cancel_above, dd.second), d, listOf(Level(dd.second - a * 0.15, dd.second + a * 0.15)))
    }

    // ---------------------------------------------------------------- all together
    /** A place several schools see; [fams] how many groups they come from. */
    class Meet(val lo: Double, val hi: Double, val schools: List<Id>, val fams: Int)
    /** One voice inside a group: a school or an indicator. */
    class Voice(val school: Id?, val ind: Indicators.Id?, val vote: Int)
    class Merged(val results: List<Result>, val voices: Map<Fam, List<Voice>>, val fams: Map<Fam, Int>, val support: Meet?, val resistance: Meet?, val notes: List<Msg>) {
        val up = fams.values.count { it > 0 }; val down = fams.values.count { it < 0 }; val flat: Int get() = fams.size - up - down
        val lean: Int get() = leanOf(fams.values)
    }
    /** A group speaks when enough of its members take a side and clearly more of them the same way. */
    fun groupVote(v: List<Int>): Int { val on = v.count { it != 0 }; val s = v.sum(); return if (on == 0 || on * 4 < v.size || abs(s) * 3 < on) 0 else s.sign }
    /** What disagrees, said plainly; the strength of the trend comes from ADX when it was read. */
    fun conflicts(fams: Map<Fam, Int>, inds: List<Indicators.Out>): List<Msg> {
        val t = fams[Fam.TREND] ?: 0; val m = fams[Fam.MOMENTUM] ?: 0; val v = fams[Fam.VOLUME] ?: 0; val s = fams[Fam.STRUCTURE] ?: 0; val notes = ArrayList<Msg>()
        if (t > 0 && v < 0) notes += Msg(R.string.sch_g_vol_up) else if (t < 0 && v > 0) notes += Msg(R.string.sch_g_vol_dn)
        if (t * m < 0) notes += Msg(R.string.sch_g_tm); if (t * s < 0) notes += Msg(R.string.sch_g_ts)
        inds.firstOrNull { it.id == Indicators.Id.ADX && it.ready }?.let { if (it.state < 0) notes += Msg(R.string.sch_g_weak, it.value ?: "") }
        return notes
    }
    /** Most groups one way and at most one against; else 0. */
    fun leanOf(fams: Collection<Int>): Int { val up = fams.count { it > 0 }; val down = fams.count { it < 0 }; return if (up * 2 > fams.size && down <= 1) 1 else if (down * 2 > fams.size && up <= 1) -1 else 0 }
    /** Indicators a school already speaks for: not counted twice in the merge of everything. */
    private val SAME = setOf(Indicators.Id.BOLLINGER, Indicators.Id.ICHIMOKU, Indicators.Id.VPVR)
    /** [inds]: the indicators' readings, for the merge of everything; empty for the trader's own mix of schools. */
    fun merge(results: List<Result>, b: Bars, inds: List<Indicators.Out> = emptyList()): Merged {
        val a = atr(b).last(); val px = b.c.last(); val ok = results.filter { it.seen }; val vol = b.v != null
        val voices = LinkedHashMap<Fam, List<Voice>>()
        // cycles speak of time, not of a side; without a volume the heat map shows time spent: a matter of prices
        for (f in Fam.entries) { val q = ok.filter { it.id != Id.CYCLES && (if (it.id == Id.HEAT && !vol) Fam.STRUCTURE else it.id.fam) == f }.map { Voice(it.id, null, it.vote) } +
            inds.filter { it.ready && it.id !in SAME && it.id.fam.group == f }.map { Voice(null, it.id, it.vote) }; if (q.isNotEmpty()) voices[f] = q }
        val fams = voices.mapValues { (_, q) -> groupVote(q.map { it.vote }) }
        class P(val y: Double, val id: Id)
        val pts = ok.flatMap { r -> r.levels.map { P((it.lo + it.hi) / 2, r.id) } }
        fun best(below: Boolean): Meet? = pts.mapNotNull { q ->
            val w = pts.filter { abs(it.y - q.y) <= a * 0.45 }; val lo = w.minOf { it.y } - a * 0.1; val hi = w.maxOf { it.y } + a * 0.1; val ids = w.map { it.id }.distinct()
            val side = if (below) hi < px else lo > px; val dist = if (below) px - hi else lo - px
            if (!side || dist > a * 6 || ids.size < 2) null else Triple(Meet(lo, hi, ids.sortedBy { it.ordinal }, ids.map { it.fam }.distinct().size), ids.size, dist)
        }.maxWithOrNull(compareBy({ it.second }, { it.first.fams }, { -it.third }))?.first
        val notes = conflicts(fams, inds)
        return Merged(results, voices, fams, best(true), best(false), notes)
    }

    /** Flat bars of a closed market (gold at the weekend) are not candles. */
    fun open(b: Bars): Bars {
        val r = (0 until b.n).map { b.h[it] - b.l[it] }.sorted(); val m = r.getOrElse(r.size / 2) { 0.0 }; val k = (0 until b.n).filter { b.h[it] - b.l[it] > m * 0.08 }
        fun q(x: DoubleArray) = DoubleArray(k.size) { x[k[it]] }
        return Bars(LongArray(k.size) { b.t[k[it]] }, q(b.o), q(b.h), q(b.l), q(b.c), b.v?.let { q(it) }, b.tb?.let { q(it) })
    }
}
