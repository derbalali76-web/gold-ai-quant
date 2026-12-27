package com.goldaiquant.app

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * «استراتيجيات» (owner 2026-12-27, mockup «نعم واجعل فيها أكبر عدد معروف»): well-known strategies written as fixed conditions
 * on CLOSED bars. The screen says which conditions are met; when all are, it shows an entry zone, a target twice as far as the
 * place that cancels the idea, and that place. Rises only. It never says buy or sell, and beside every plan stands what the
 * same rule did before on this asset and frame, losses included, with what entering at any moment did.
 * Pure rules, no Android here. Apart from «صفقاتنا» and the frozen record.
 */
object Strategies {
    enum class Group { TREND, BREAKOUT, REVERSAL, PRICE }
    /** [coins]: needs a traded volume. [frames]: only where the rule makes sense (null = all). */
    enum class Id(val group: Group, val coins: Boolean = false, val frames: Set<String>? = null) {
        PULLBACK(Group.TREND), GOLDEN(Group.TREND), EMACROSS(Group.TREND), SUPER(Group.TREND), MACD(Group.TREND),
        ICHI(Group.TREND), DMI(Group.TREND), SAR(Group.TREND), ALLIGATOR(Group.TREND), HEIKIN(Group.TREND),
        BREAKOUT(Group.BREAKOUT), TURTLE(Group.BREAKOUT), SQUEEZE(Group.BREAKOUT), INSIDE(Group.BREAKOUT), NR7(Group.BREAKOUT), LONDON(Group.BREAKOUT, frames = setOf("M15", "H1")),
        SUPPORT(Group.REVERSAL), BOLL(Group.REVERSAL), RSI30(Group.REVERSAL), RSI2(Group.REVERSAL), STOCH(Group.REVERSAL), VWAP(Group.REVERSAL, true, setOf("M15", "H1", "H4")), FIB(Group.REVERSAL),
        RETEST(Group.PRICE), ENGULF(Group.PRICE), PIN(Group.PRICE), DIVERG(Group.PRICE), DOUBLE(Group.PRICE), FVG(Group.PRICE), SWEEP(Group.PRICE);
        fun fits(asset: String, frame: String) = !(coins && asset == "XAU") && (frames == null || frame in frames)
    }
    /** The slowest line needs 200 bars, and some to settle. */
    const val MIN_BARS = 230
    private const val FROM = 210
    /** Target : risk. */
    const val RATIO = 2.0
    /** The usual cost of getting in and out: a share for coins, dollars for gold (the owner's own costs, 2026-11-27). */
    private const val FEE = 0.0015
    private const val FEE_GOLD = 2.0

    class Cond(val say: Schools.Msg, val ok: Boolean)

    /** The lines the rules read, each made once and only when asked for. Every value at a bar uses that bar and earlier ones. */
    class Lines(val b: Schools.Bars, val frame: String) {
        private fun nan() = DoubleArray(b.n) { Double.NaN }
        val atr by lazy { Indicators.wilder(Indicators.trueRange(b), 14) }
        private val emas = HashMap<Int, DoubleArray>(); fun ema(n: Int) = emas.getOrPut(n) { Schools.ema(b.c, n) }
        private val smas = HashMap<Int, DoubleArray>(); fun sma(n: Int) = smas.getOrPut(n) { Indicators.sma(b.c, n) }
        val rsi by lazy { Schools.rsi(b.c, 14) }; val rsi2 by lazy { Schools.rsi(b.c, 2) }; val adx by lazy { Indicators.adx(b, 14) }
        val stoK by lazy { Indicators.stochastic(b, 14, 3) }; val stoD by lazy { Indicators.sma(stoK, 3) }
        val macd by lazy { val f = Schools.ema(b.c, 12); val s = Schools.ema(b.c, 26); DoubleArray(b.n) { f[it] - s[it] } }
        val signal by lazy { val x = Schools.ema(macd.copyOfRange(min(25, b.n), b.n), 9); DoubleArray(b.n) { if (it < 25) Double.NaN else x[it - 25] } }
        val superT by lazy { Indicators.superTrend(b, 10, 3.0) }; val sar by lazy { Indicators.sar(b, 0.02) }
        val vwap by lazy { Indicators.vwap(b, frame) ?: nan() }
        private fun mid(n: Int) = DoubleArray(b.n) { if (it < n - 1) Double.NaN else (Schools.hh(b, it - n + 1, it) + Schools.ll(b, it - n + 1, it)) / 2 }
        val tenkan by lazy { mid(9) }; val kijun by lazy { mid(26) }
        /** The cloud that stands over each bar (made 26 bars before). */
        val cloudA by lazy { DoubleArray(b.n) { if (it < 26) Double.NaN else (tenkan[it - 26] + kijun[it - 26]) / 2 } }
        val cloudB by lazy { val s = mid(52); DoubleArray(b.n) { if (it < 26) Double.NaN else s[it - 26] } }
        val cloudTop by lazy { DoubleArray(b.n) { max(cloudA[it], cloudB[it]) } }
        private fun di(up: Boolean): DoubleArray { val m = DoubleArray(b.n); for (i in 1 until b.n) { val u = b.h[i] - b.h[i - 1]; val d = b.l[i - 1] - b.l[i]; if (up && u > d && u > 0) m[i] = u; if (!up && d > u && d > 0) m[i] = d }
            val w = Indicators.wilder(m, 14, 1); return DoubleArray(b.n) { 100 * w[it] / max(atr[it], 1e-12) } }
        val diP by lazy { di(true) }; val diM by lazy { di(false) }
        private fun jaw(n: Int, s: Int): DoubleArray { val x = Indicators.wilder(DoubleArray(b.n) { (b.h[it] + b.l[it]) / 2 }, n); return DoubleArray(b.n) { if (it < s) Double.NaN else x[it - s] } }
        val jaw by lazy { jaw(13, 8) }; val teeth by lazy { jaw(8, 5) }; val lips by lazy { jaw(5, 3) }
        private val dev by lazy { val m = sma(20); DoubleArray(b.n) { i -> if (i < 19) Double.NaN else { var q = 0.0; for (j in i - 19..i) q += (b.c[j] - m[i]) * (b.c[j] - m[i]); kotlin.math.sqrt(q / 20) } } }
        val bbLo by lazy { val m = sma(20); DoubleArray(b.n) { m[it] - 2 * dev[it] } }; val bbHi by lazy { val m = sma(20); DoubleArray(b.n) { m[it] + 2 * dev[it] } }
        /** Bollinger inside Keltner (1.5 ATR): the range got narrow. */
        val tight by lazy { BooleanArray(b.n) { 2 * dev[it] < 1.5 * atr[it] } }
        val haC by lazy { DoubleArray(b.n) { (b.o[it] + b.h[it] + b.l[it] + b.c[it]) / 4 } }
        val haO by lazy { val o = DoubleArray(b.n); for (i in 0 until b.n) o[i] = if (i == 0) (b.o[0] + b.c[0]) / 2 else (o[i - 1] + haC[i - 1]) / 2; o }
        /** A turning low is known only three bars later. */
        val turn by lazy { BooleanArray(b.n) { k -> k >= 3 && k + 3 < b.n && (k - 3..k + 3).all { it == k || b.l[it] > b.l[k] || b.l[it] == b.l[k] && it > k } } }
        fun lows(i: Int, back: Int): List<Int> = (max(3, i - back)..i - 3).filter { turn[it] }
        fun hour(i: Int) = Math.floorMod(b.t[i], 86_400L).toInt() / 3600
    }

    private fun m(id: Int, vararg a: Any) = Schools.Msg(id, *a)
    private val PRICE get() = m(R.string.sch_t_price)
    /** [x] stands over [y] and came over it within the last [k] bars. */
    private fun crossed(x: DoubleArray, y: DoubleArray, i: Int, k: Int) = x[i] > y[i] && (i - k + 1..i).any { x[it] > y[it] && x[it - 1] <= y[it - 1] }
    private fun lo(b: Schools.Bars, a: Int, z: Int) = Schools.ll(b, max(0, a), z)
    private fun hi(b: Schools.Bars, a: Int, z: Int) = Schools.hh(b, max(0, a), z)

    /** The last clear rise before bar [i]: its low bar and its high bar, or null. */
    private fun leg(x: Lines, i: Int): Pair<Int, Int>? { val b = x.b; val top = (i - 40..i - 3).maxByOrNull { b.h[it] } ?: return null; val bot = (max(0, top - 60)..top).minByOrNull { b.l[it] }!!
        return if (top - bot >= 3 && b.h[top] - b.l[bot] >= 4 * x.atr[i]) bot to top else null }
    /** The newest open upward gap between a high and the low two bars later, or 0. */
    private fun gap(x: Lines, i: Int): Int { val b = x.b; for (k in i - 2 downTo i - 20) if (b.l[k] - b.h[k - 2] >= 0.3 * x.atr[k] && (k..i).none { b.c[it] < b.h[k - 2] }) return k; return 0 }
    /** The highest and lowest price of this day's Asian hours (00–07 UTC), or null. */
    private fun asia(x: Lines, i: Int): Pair<Double, Double>? { val b = x.b; val d = Math.floorDiv(b.t[i], 86_400L); var h = -1e18; var l = 1e18; var n = 0; var j = i
        while (j >= 0 && Math.floorDiv(b.t[j], 86_400L) == d) { if (x.hour(j) < 7) { h = max(h, b.h[j]); l = min(l, b.l[j]); n++ }; j-- }
        return if (n >= 5) h to l else null }
    /** The two last turning lows at about the same price and the top between them. */
    private fun two(x: Lines, i: Int): Triple<Int, Int, Double>? { val l = x.lows(i, 60); val b = x.b; val q = l.lastOrNull()?.takeIf { it >= i - 25 } ?: return null
        val p = l.dropLast(1).lastOrNull { q - it >= 5 && abs(b.l[it] - b.l[q]) <= 0.6 * x.atr[i] } ?: return null; val neck = hi(b, p, q)
        return if (neck - min(b.l[p], b.l[q]) >= 1.5 * x.atr[i]) Triple(p, q, neck) else null }
    /** A resistance that was broken lately. */
    private fun old(x: Lines, i: Int) = hi(x.b, i - 50, i - 16)

    /** The conditions of [id] on the closed bar [i], in the order a trader looks at them. */
    fun conds(x: Lines, id: Id, i: Int): List<Cond> {
        val b = x.b; val c = b.c; val px = c[i]; val a = x.atr[i]; val green = px > b.o[i]
        fun over(y: DoubleArray, n: String) = Cond(m(R.string.sch_t_over, PRICE, n), px > y[i])
        fun strong(v: Int) = Cond(m(R.string.sch_t_strong, v), x.adx[i] > v)
        val long = { over(x.ema(200), "EMA 200") }
        val greenC = { Cond(m(R.string.sch_t_green), green) }
        val support = { r: Double -> Cond(m(R.string.sch_t_sup), r <= lo(b, i - 50, i - 3) + 0.5 * a) }
        return when (id) {
            Id.PULLBACK -> listOf(Cond(m(R.string.sch_t_over, "EMA 20", "EMA 50"), x.ema(20)[i] > x.ema(50)[i]), strong(25),
                Cond(m(R.string.sch_t_back, "EMA 20"), (i - 3..i).any { b.l[it] <= x.ema(20)[it] }), Cond(m(R.string.sch_t_green_over, "EMA 20"), green && px > x.ema(20)[i]))
            Id.GOLDEN -> listOf(Cond(m(R.string.sch_t_cross, "SMA 50", "SMA 200"), crossed(x.sma(50), x.sma(200), i, 5)), over(x.sma(50), "SMA 50"), greenC())
            Id.EMACROSS -> listOf(long(), strong(20), Cond(m(R.string.sch_t_cross, "EMA 9", "EMA 21"), crossed(x.ema(9), x.ema(21), i, 2)))
            Id.SUPER -> listOf(long(), strong(20), Cond(m(R.string.sch_t_flip, "SuperTrend"), x.superT.second.let { it[i] > 0 && it[i - 2] < 0 }))
            Id.MACD -> listOf(long(), Cond(m(R.string.sch_t_under, "MACD", "0"), x.macd[i] < 0), Cond(m(R.string.sch_t_cross, "MACD", m(R.string.sch_t_sig)), crossed(x.macd, x.signal, i, 2)))
            Id.ICHI -> listOf(Cond(m(R.string.sch_t_over, "Tenkan", "Kijun"), x.tenkan[i] > x.kijun[i]), Cond(m(R.string.sch_t_chikou), px > c[i - 26]), Cond(m(R.string.sch_t_cloud), crossed(c, x.cloudTop, i, 3)))
            Id.DMI -> listOf(strong(20), Cond(m(R.string.sch_t_rising, "ADX"), x.adx[i] > x.adx[i - 3]), Cond(m(R.string.sch_t_cross, "DI+", "DI−"), crossed(x.diP, x.diM, i, 3)))
            Id.SAR -> listOf(long(), strong(20), Cond(m(R.string.sch_t_flip, "SAR"), x.sar.second.let { it[i] > 0 && it[i - 1] < 0 }))
            Id.ALLIGATOR -> { fun up(j: Int) = x.lips[j] > x.teeth[j] && x.teeth[j] > x.jaw[j]
                listOf(Cond(m(R.string.sch_t_lines), up(i)), Cond(m(R.string.sch_t_lines_new), up(i) && !up(i - 5)), Cond(m(R.string.sch_t_green_over, m(R.string.sch_t_lips)), green && px > x.lips[i])) }
            Id.HEIKIN -> { fun clean(j: Int) = x.haC[j] > x.haO[j] && min(b.l[j], x.haO[j]) >= x.haO[j] - 0.05 * a
                listOf(over(x.ema(50), "EMA 50"), Cond(m(R.string.sch_t_ha_was), x.haC[i - 2] < x.haO[i - 2]), Cond(m(R.string.sch_t_ha), clean(i) && clean(i - 1))) }
            Id.BREAKOUT -> { val top = hi(b, i - 20, i - 1); listOfNotNull(long(), Cond(m(R.string.sch_t_calm), top - lo(b, i - 20, i - 1) < 6 * a), Cond(m(R.string.sch_t_high, 20), px > top),
                b.v?.let { v -> Cond(m(R.string.sch_t_vol), v[i] > 1.5 * (i - 20 until i).sumOf { v[it] } / 20) }) }
            Id.TURTLE -> listOf(long(), Cond(m(R.string.sch_t_over, "EMA 50", "EMA 200"), x.ema(50)[i] > x.ema(200)[i]), Cond(m(R.string.sch_t_high, 55), px > hi(b, i - 55, i - 1)))
            Id.SQUEEZE -> listOf(over(x.ema(50), "EMA 50"), Cond(m(R.string.sch_t_tight), (i - 6 until i).count { x.tight[it] } >= 4), Cond(m(R.string.sch_t_wide), !x.tight[i]), Cond(m(R.string.sch_t_out), px > x.bbHi[i]))
            Id.INSIDE -> listOf(over(x.ema(50), "EMA 50"), Cond(m(R.string.sch_t_inside), b.h[i - 1] < b.h[i - 2] && b.l[i - 1] > b.l[i - 2]), Cond(m(R.string.sch_t_mother), px > b.h[i - 2]))
            Id.NR7 -> listOf(over(x.ema(50), "EMA 50"), Cond(m(R.string.sch_t_nr7), (i - 7..i - 2).all { b.h[it] - b.l[it] > b.h[i - 1] - b.l[i - 1] }), Cond(m(R.string.sch_t_prev), px > b.h[i - 1]))
            Id.LONDON -> { val r = asia(x, i); listOf(Cond(m(R.string.sch_t_london), x.hour(i) in 7..10), over(x.ema(50), "EMA 50"), Cond(m(R.string.sch_t_asia), r != null && x.hour(i) >= 7 && px > r.first && (c[i - 1] <= r.first || x.hour(i - 1) < 7))) }
            Id.SUPPORT -> listOf(long(), support(lo(b, i - 2, i)), Cond(m(R.string.sch_t_dip, "RSI", 40), (i - 3..i).any { x.rsi[it] < 40 }), Cond(m(R.string.sch_t_prev), green && px > b.h[i - 1]))
            Id.BOLL -> listOf(long(), Cond(m(R.string.sch_t_band), (i - 2..i).any { b.l[it] <= x.bbLo[it] }), Cond(m(R.string.sch_t_in), green && px > x.bbLo[i]))
            Id.RSI30 -> listOf(Cond(m(R.string.sch_t_dip, "RSI", 30), (i - 5..i).any { x.rsi[it] < 30 }), Cond(m(R.string.sch_t_again, "RSI", 30), x.rsi[i] > 30 && (i - 2 until i).any { x.rsi[it] <= 30 }), greenC())
            Id.RSI2 -> listOf(over(x.sma(200), "SMA 200"), Cond(m(R.string.sch_t_under, PRICE, "SMA 5"), px < x.sma(5)[i]), Cond(m(R.string.sch_t_under, "RSI 2", 10), x.rsi2[i] < 10))
            Id.STOCH -> listOf(long(), Cond(m(R.string.sch_t_dip, "Stochastic", 20), (i - 3..i).any { x.stoK[it] < 20 }), Cond(m(R.string.sch_t_cross, "%K", "%D"), crossed(x.stoK, x.stoD, i, 1)))
            Id.VWAP -> listOf(over(x.ema(50), "EMA 50"), Cond(m(R.string.sch_t_back, "VWAP"), (i - 2..i).any { b.l[it] <= x.vwap[it] }), Cond(m(R.string.sch_t_green_over, "VWAP"), green && px > x.vwap[i]))
            Id.FIB -> { val q = leg(x, i); val s = q?.let { b.h[it.second] - b.l[it.first] } ?: 0.0; val h = q?.let { b.h[it.second] } ?: 0.0; val low = q?.let { lo(b, it.second, i) } ?: 0.0
                listOf(long(), Cond(m(R.string.sch_t_leg), q != null), Cond(m(R.string.sch_t_fib), q != null && low <= h - 0.5 * s && low >= h - 0.66 * s && lo(b, i - 3, i) <= h - 0.5 * s), Cond(m(R.string.sch_t_prev), green && px > b.h[i - 1])) }
            Id.RETEST -> { val r = old(x, i); val f = (i - 15..i - 2).firstOrNull { c[it] > r }
                listOf(Cond(m(R.string.sch_t_broke), f != null && (f..i).none { c[it] < r - 0.5 * a }), Cond(m(R.string.sch_t_retest), f != null && lo(b, max(f + 1, i - 2), i) <= r + 0.3 * a), Cond(m(R.string.sch_t_green_over, m(R.string.sch_t_it)), green && f != null && px > r)) }
            Id.ENGULF -> listOf(long(), support(min(b.l[i], b.l[i - 1])), Cond(m(R.string.sch_t_engulf), green && c[i - 1] < b.o[i - 1] && px >= b.o[i - 1] && b.o[i] <= c[i - 1]))
            Id.PIN -> { val body = abs(px - b.o[i]); val r = b.h[i] - b.l[i]; val tail = min(px, b.o[i]) - b.l[i]; listOf(long(), support(b.l[i]), Cond(m(R.string.sch_t_pin), r > 0.7 * a && tail >= 2 * body && tail >= 0.6 * r)) }
            Id.DIVERG -> { val l = x.lows(i, 45); val q = l.lastOrNull()?.takeIf { it >= i - 10 }; val p = q?.let { z -> l.lastOrNull { z - it >= 5 } }; val y = p != null && b.l[q] < b.l[p]
                listOf(Cond(m(R.string.sch_t_ll), y), Cond(m(R.string.sch_t_hl), y && x.rsi[p!!] < 40 && x.rsi[q!!] > x.rsi[p] + 2), Cond(m(R.string.sch_t_prev), green && px > b.h[i - 1])) }
            Id.DOUBLE -> { val q = two(x, i); listOf(Cond(m(R.string.sch_t_two), q != null), Cond(m(R.string.sch_t_neck), q != null && px > q.third && c[i - 1] <= q.third)) }
            Id.FVG -> { val k = gap(x, i); listOf(over(x.ema(50), "EMA 50"), Cond(m(R.string.sch_t_gap), k > 0), Cond(m(R.string.sch_t_fill), k > 0 && i - k >= 2 && lo(b, max(k + 1, i - 1), i) <= b.l[k]), greenC()) }
            Id.SWEEP -> { val q = lo(b, i - 30, i - 3); val down = min(b.l[i], b.l[i - 1]) < q; listOf(Cond(m(R.string.sch_t_sweep), down), Cond(m(R.string.sch_t_reclaim), down && px > q && (c[i - 1] <= q || b.l[i] < q)), greenC()) }
        }
    }

    /** What cancels the idea, kept between one and four usual candles away. */
    private fun stop(x: Lines, id: Id, i: Int): Double { val b = x.b; val a = x.atr[i]; val px = b.c[i]
        val s = when (id) { Id.PULLBACK -> min(x.ema(50)[i], px - 1.5 * a); Id.GOLDEN -> px - 3 * a; Id.SUPER -> x.superT.first[i]; Id.SAR -> x.sar.first[i]; Id.ICHI -> x.kijun[i]; Id.ALLIGATOR -> x.jaw[i]
            Id.MACD -> lo(b, i - 10, i) - 0.25 * a; Id.INSIDE -> b.l[i - 2]; Id.NR7 -> b.l[i - 1]; Id.LONDON -> asia(x, i)?.let { (it.first + it.second) / 2 } ?: (px - 2 * a)
            Id.SUPPORT, Id.BOLL, Id.RSI30, Id.STOCH -> lo(b, i - 3, i) - 0.5 * a; Id.RSI2 -> px - 2.5 * a; Id.VWAP -> min(lo(b, i - 2, i), x.vwap[i]) - 0.5 * a
            Id.FIB -> leg(x, i)?.let { (p, q) -> b.h[q] - 0.786 * (b.h[q] - b.l[p]) - 0.25 * a } ?: (px - 2 * a); Id.RETEST -> old(x, i) - a
            Id.ENGULF, Id.PIN, Id.SWEEP -> lo(b, i - 1, i) - 0.25 * a; Id.DIVERG -> lo(b, i - 10, i) - 0.25 * a; Id.DOUBLE -> two(x, i)?.let { min(b.l[it.first], b.l[it.second]) - 0.25 * a } ?: (px - 2 * a)
            Id.FVG -> gap(x, i).let { if (it > 0) b.h[it - 2] - 0.5 * a else px - 2 * a }; else -> px - 2 * a }
        return px - (px - s).coerceIn(a, 4 * a) }

    /** All conditions were met on bar [bar]. [end] the bar that decided it (-1: still open), [hit] the target came first. */
    class Trade(val bar: Int, val entry: Double, val stop: Double, val end: Int, val hit: Boolean, val r: Double) { val target get() = entry + RATIO * (entry - stop); val open get() = end < 0 }
    private fun cost(asset: String, p: Double) = if (asset == "XAU") FEE_GOLD else p * FEE
    /** In at the opening after bar [i], out at the target or where the idea is cancelled; both in one bar = cancelled. */
    private fun follow(b: Schools.Bars, asset: String, i: Int, s: Double): Trade? { val e = if (i + 1 < b.n) b.o[i + 1] else b.c[i]; if (e <= s) return null; val t = e + RATIO * (e - s); val fee = cost(asset, e) / (e - s)
        for (j in i + 1 until b.n) { if (b.l[j] <= s) return Trade(i, e, s, j, false, (min(b.o[j], s) - e) / (e - s) - fee); if (b.h[j] >= t) return Trade(i, e, s, j, true, RATIO - fee) }
        return Trade(i, e, s, -1, false, 0.0) }
    /** One after the other: a new one is looked for only when the last is decided. */
    fun trades(x: Lines, id: Id, asset: String): List<Trade> { val out = ArrayList<Trade>(); var i = FROM
        while (i < x.b.n) { if (conds(x, id, i).all { it.ok }) { val t = follow(x.b, asset, i, stop(x, id, i)); if (t != null) { out += t; if (t.open) break; i = t.end } }; i++ }
        return out }

    enum class State { WAIT, READY, RUNNING }
    /** [ago] bars since the conditions were met. */
    class Out(val id: Id, val ready: Boolean, val conds: List<Cond>, val state: State, val plan: Trade?, val ago: Int, val draws: List<Schools.Draw>) {
        val met get() = conds.count { it.ok }
        /** The upper edge is the price the past was counted with. */
        val zone get() = plan?.let { it.entry - 0.25 * (it.entry - it.stop) to it.entry }
    }
    fun read(id: Id, b: Schools.Bars, asset: String, frame: String, lines: Lines = Lines(b, frame), draw: Boolean = true): Out {
        if (b.n < MIN_BARS || !id.fits(asset, frame)) return Out(id, false, emptyList(), State.WAIT, null, 0, emptyList())
        val z = b.n - 1; val now = conds(lines, id, z); val t = trades(lines, id, asset).lastOrNull()?.takeIf { it.open }
        val ago = t?.let { z - it.bar } ?: 0
        return Out(id, true, if (t != null) conds(lines, id, t.bar) else now, if (t == null) State.WAIT else if (ago == 0) State.READY else State.RUNNING, t, ago, if (draw) draws(lines, id, t?.bar ?: z) else emptyList())
    }

    /** The lines the rule reads, so the trader can check it by eye. */
    private fun draws(x: Lines, id: Id, i: Int): List<Schools.Draw> { val b = x.b; val gold = Schools.Tone.GOLD; val blue = Schools.Tone.BLUE; val vio = Schools.Tone.VIOLET; val out = ArrayList<Schools.Draw>()
        val why = m(R.string.sch_t_reads)
        fun cv(y: DoubleArray, t: Schools.Tone, n: String) { out += Schools.Curve(y, t, n, why) }
        fun e(n: Int, t: Schools.Tone) = cv(x.ema(n), t, "EMA $n")
        fun level(from: Int, p: Double, t: Schools.Tone, w: Int) { out += Schools.Seg(max(0, from), p, i, p, t, "", m(w), extend = true, dashed = true) }
        when (id) {
            Id.PULLBACK -> { e(20, gold); e(50, blue) }; Id.GOLDEN -> { cv(x.sma(50), gold, "SMA 50"); cv(x.sma(200), blue, "SMA 200") }; Id.EMACROSS -> { e(9, gold); e(21, blue); e(200, vio) }
            Id.SUPER -> { val (y, s) = x.superT; for (q in listOf(1, -1)) cv(DoubleArray(b.n) { if (s[it] == q) y[it] else Double.NaN }, if (q > 0) Schools.Tone.UP else Schools.Tone.DOWN, if (q == s.last()) "SuperTrend" else ""); e(200, vio) }
            Id.SAR -> { out += Schools.Points(x.sar.first, x.sar.second, why); e(200, vio) }
            Id.ICHI -> { out += Schools.Cloud(x.cloudA, x.cloudB, why); cv(x.tenkan, gold, "Tenkan"); cv(x.kijun, blue, "Kijun") }
            Id.ALLIGATOR -> { cv(x.lips, Schools.Tone.UP, "5"); cv(x.teeth, Schools.Tone.DOWN, "8"); cv(x.jaw, blue, "13") }
            Id.HEIKIN -> { out += Schools.Candles(x.haO, DoubleArray(b.n) { max(b.h[it], x.haO[it]) }, DoubleArray(b.n) { min(b.l[it], x.haO[it]) }, x.haC, m(R.string.sch_why_ha)); e(50, blue) }
            Id.BREAKOUT -> { level(i - 20, hi(b, i - 20, i - 1), gold, R.string.sch_t_w_high); e(200, vio) }; Id.TURTLE -> { level(i - 55, hi(b, i - 55, i - 1), gold, R.string.sch_t_w_high); e(50, blue); e(200, vio) }
            Id.SQUEEZE, Id.BOLL -> { cv(x.bbHi, blue, "Bollinger"); cv(x.bbLo, blue, ""); if (id == Id.BOLL) e(200, vio) else e(50, gold) }
            Id.INSIDE -> { e(50, blue); level(i - 2, b.h[i - 2], gold, R.string.sch_t_w_high) }; Id.NR7 -> { e(50, blue); level(i - 1, b.h[i - 1], gold, R.string.sch_t_w_high) }
            Id.LONDON -> { e(50, blue); asia(x, i)?.let { (h, l) -> level(i - x.hour(i) * if (x.frame == "M15") 4 else 1, h, gold, R.string.sch_t_w_asia); level(i - x.hour(i) * if (x.frame == "M15") 4 else 1, l, Schools.Tone.GREY, R.string.sch_t_w_asia) } }
            Id.SUPPORT, Id.ENGULF, Id.PIN -> { val q = lo(b, i - 50, i - 3); out += Schools.Band(i - 50, q - 0.25 * x.atr[i], q + 0.5 * x.atr[i], Schools.Tone.UP, "", m(R.string.sch_t_w_sup), dashed = true); e(200, vio) }
            Id.RSI2 -> { cv(x.sma(5), gold, "SMA 5"); cv(x.sma(200), vio, "SMA 200") }; Id.VWAP -> { cv(x.vwap, vio, "VWAP"); e(50, blue) }
            Id.FIB -> { e(200, vio); leg(x, i)?.let { (p, q) -> val h = b.h[q]; val s = h - b.l[p]; out += Schools.Seg(p, b.l[p], q, h, Schools.Tone.GREY, "", m(R.string.sch_why_leg)); out += Schools.Band(q, h - 0.618 * s, h - 0.5 * s, gold, "", m(R.string.sch_t_fib), dashed = true) } }
            Id.RETEST -> level(i - 50, old(x, i), gold, R.string.sch_t_w_old); Id.SWEEP -> level(i - 30, lo(b, i - 30, i - 3), gold, R.string.sch_t_w_low)
            Id.DIVERG -> { val l = x.lows(i, 45); val q = l.lastOrNull()?.takeIf { it >= i - 10 }; val p = q?.let { z -> l.lastOrNull { z - it >= 5 } }; if (p != null && b.l[q] < b.l[p]) out += Schools.Seg(p, b.l[p], q, b.l[q], gold, "", m(R.string.sch_t_ll)) }
            Id.DOUBLE -> two(x, i)?.let { (p, q, n) -> for (k in listOf(p, q)) out += Schools.Dot(k, false, Schools.Tone.UP, "", m(R.string.sch_t_two), listOf(p, q)); level(p, n, gold, R.string.sch_t_w_neck) }
            Id.FVG -> { e(50, blue); val k = gap(x, i); if (k > 0) out += Schools.Band(k - 1, b.h[k - 2], b.l[k], gold, "", m(R.string.sch_why_fvg), dashed = true) }
            Id.STOCH, Id.MACD -> e(200, vio); Id.DMI, Id.RSI30 -> {}
        }
        return out }
    /** What the rule reads under the candles. */
    fun strip(id: Id, x: Lines): Indicators.Panel? { val why = m(R.string.sch_t_reads); fun one(y: DoubleArray, n: String, g: List<Double>, hi: Double = 100.0, more: List<Schools.Curve> = emptyList()) = Indicators.Panel(listOf(Schools.Curve(y, Schools.Tone.GOLD, n, why)) + more, null, g, 0.0, hi)
        return when (id) { Id.PULLBACK -> one(x.adx, "ADX", listOf(25.0), 60.0); Id.EMACROSS, Id.SUPER, Id.SAR -> one(x.adx, "ADX", listOf(20.0), 60.0)
            Id.DMI -> one(x.adx, "ADX", listOf(20.0), 60.0, listOf(Schools.Curve(x.diP, Schools.Tone.UP, "DI+", why), Schools.Curve(x.diM, Schools.Tone.DOWN, "DI−", why)))
            Id.SUPPORT -> one(x.rsi, "RSI", listOf(40.0)); Id.RSI30, Id.DIVERG -> one(x.rsi, "RSI", listOf(30.0, 70.0)); Id.RSI2 -> one(x.rsi2, "RSI 2", listOf(10.0))
            Id.STOCH -> one(x.stoK, "%K", listOf(20.0, 80.0), more = listOf(Schools.Curve(x.stoD, Schools.Tone.VIOLET, "%D", why)))
            Id.MACD -> Indicators.Panel(listOf(Schools.Curve(x.macd, Schools.Tone.GOLD, "MACD", why), Schools.Curve(x.signal, Schools.Tone.VIOLET, "", why)), DoubleArray(x.b.n) { x.macd[it] - x.signal[it] }, emptyList(), null, null, true)
            else -> null } }

    /** Too few cases say nothing. */
    const val FEW = 20
    /** The last [n] decided times, at most 100: [hit] reached the target; [r] what one time brought on average after costs, in
     *  units of its risk; [any] of 100 entries at any moment, with the same distances, that reached theirs. */
    class Past(val n: Int, val hit: Int, val r: Double, val any: Int, val from: Long) { val word get() = if (r > 0.05) 1 else if (r < -0.05) -1 else 0; val slight get() = abs(r) < 0.2 }
    fun past(id: Id, b: Schools.Bars, asset: String, frame: String): Past { if (b.n < MIN_BARS || !id.fits(asset, frame)) return Past(0, 0, 0.0, 0, 0)
        val x = Lines(b, frame); return sum(x, trades(x, id, asset), asset) }
    private fun sum(x: Lines, all: List<Trade>, asset: String): Past { val b = x.b; val t = all.filter { !it.open }.takeLast(100); if (t.isEmpty()) return Past(0, 0, 0.0, 0, 0)
        val wide = t.map { (it.entry - it.stop) / x.atr[it.bar] }.sorted()[t.size / 2]; var n = 0; var k = 0
        for (i in t[0].bar until b.n step 3) follow(b, asset, i, b.c[i] - wide * x.atr[i])?.takeIf { !it.open }?.let { n++; if (it.hit) k++ }
        return Past(t.size, t.count { it.hit }, t.sumOf { it.r } / t.size, if (n > 0) Math.round(100.0 * k / n).toInt() else 0, b.t[t[0].bar]) }

    // ---------------------------------------------------------------- «ادمج الكل» and «مزيجي» (owner 2026-12-27, mockup «نعم»)
    /** So many of all the strategies have to complete within [WINDOW] candles. */
    const val ALL_NEED = 6
    const val WINDOW = 3
    private fun bit(id: Id) = 1L shl id.ordinal
    fun set(ids: Collection<Id>) = ids.fold(0L) { a, i -> a or bit(i) }
    /** Every strategy judged once on every bar from [from] on: a mix is then only counting. */
    class Judged(val x: Lines, val asset: String, val frame: String, from: Int = FROM) {
        val ids = Id.entries.filter { it.fits(asset, frame) }
        val met = LongArray(x.b.n) { i -> if (i < max(FROM, from)) 0L else ids.fold(0L) { a, id -> if (conds(x, id, i).all { it.ok }) a or bit(id) else a } }
        /** Completed on bar [i] or up to two bars before it. */
        fun near(i: Int): Long { var m = 0L; for (k in max(0, i - WINDOW + 1)..i) m = m or met[k]; return m }
    }
    class Mix(val ids: List<Id>, val need: Int, val done: List<Id>, val state: State, val plan: Trade?, val ago: Int) { val zone get() = plan?.let { it.entry - 0.25 * (it.entry - it.stop) to it.entry } }
    /** One plan for the whole mix: in when enough agree, cancelled two usual candles away. */
    private fun mixTrades(j: Judged, pick: Long, need: Int): List<Trade> { val out = ArrayList<Trade>(); val b = j.x.b; var i = FROM
        while (i < b.n) { if (j.met[i] and pick != 0L && java.lang.Long.bitCount(j.near(i) and pick) >= need) { val t = follow(b, j.asset, i, b.c[i] - 2 * j.x.atr[i]); if (t != null) { out += t; if (t.open) break; i = t.end } }; i++ }
        return out }
    fun mix(j: Judged, picked: Collection<Id>, need: Int): Mix { val ids = j.ids.filter { it in picked }; val pick = set(ids); val z = j.x.b.n - 1
        val t = mixTrades(j, pick, need).lastOrNull()?.takeIf { it.open }; val m = j.near(t?.bar ?: z)
        return Mix(ids, need, ids.filter { m and bit(it) != 0L }, if (t == null) State.WAIT else if (t.bar == z) State.READY else State.RUNNING, t, t?.let { z - it.bar } ?: 0) }
    fun mixPast(j: Judged, picked: Collection<Id>, need: Int): Past = sum(j.x, mixTrades(j, set(j.ids.filter { it in picked }), need), j.asset)
}
