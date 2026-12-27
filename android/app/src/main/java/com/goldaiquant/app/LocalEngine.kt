package com.goldaiquant.app

import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/**
 * The analysis computed on the phone (owner 2026-12-04: «اجعل التطبيق هو من يقوم بالحساب في الهاتف»), step A:
 * the core of the server's crypto engine, line for line —
 *  - features.py: atr (Wilder, 14), ema (span), efficiency ratio (20);
 *  - trend.py: market_trend over M15 / M30 / H1 / H4;
 *  - levels.py: pivots, zones, band features, compute_levels (supports / resistances with tests, timeframes);
 *  - crypto_engine.py: buy pressure of the last 4 closed hours.
 * Not ported: the level-strength model (trained on history on the server; the phone shows tests and timeframes,
 * which is what «اشترِ عند الدعم» uses). Parity with the Python code is checked by LocalEngineParityTest on
 * fixtures written by backend/tools/engine_fixtures.py.
 */
object LocalEngine {
    /** One bar: open time (epoch seconds), OHLC, volume, taker-buy volume. */
    data class Bar(val t: Long, val o: Double, val h: Double, val l: Double, val c: Double,
                   val v: Double = 0.0, val tbv: Double = 0.0)

    data class Pivot(val t: Long, val price: Double, val origin: Int, val knownAt: Long, val tf: String)

    data class Level(val price: Double, val zoneLow: Double, val zoneHigh: Double, val tests: Int,
                     val timeframes: List<String>, val roleFlip: Boolean, val brokenRecently: Boolean,
                     val distanceAtr: Double, val lastTest: Long?, val strength: Int? = null,
                     val label: String = "UNRATED", val holdP: Double? = null)

    /** levels.export_model: the strength model the weekly / daily job trains (scaler + logistic weights when
     *  validated, the reference scores, the verdict). Without it every level reads «غير مُقيَّم». */
    class StrengthModel(val validated: Boolean, val probCalibrated: Boolean, val reference: DoubleArray,
                        val heuristic: DoubleArray, val mean: DoubleArray?, val scale: DoubleArray?,
                        val coef: DoubleArray?, val intercept: Double?, val trainedUntil: Long?) {
        val hasModel get() = coef != null && mean != null && scale != null && intercept != null
        fun score(x: DoubleArray): Double = if (validated && hasModel) {
            var z = intercept!!
            for (i in x.indices) z += coef!![i] * ((x[i] - mean!![i]) / scale!![i])
            z
        } else { var z = 0.0; for (i in x.indices) z += heuristic[i] * x[i]; z }
    }

    data class Levels(val supports: List<Level>, val resistances: List<Level>, val atrH1: Double)

    data class Trend(val direction: String, val strength: Int?, val agreement: Double, val perTf: Map<String, String>)

    val TF_MIN = mapOf("M15" to 15, "M30" to 30, "H1" to 60, "H4" to 240)
    private val PIVOT_K = mapOf("M15" to 4, "H1" to 3, "H4" to 2)
    private val LOOKBACK_DAYS = mapOf("M15" to 10, "H1" to 60, "H4" to 200)
    const val ZONE_TOL_ATR = 0.35
    const val TOUCH_TOL_ATR = 0.10
    const val REACT_BARS = 8
    const val BREAK_ATR = 0.5
    const val ZONE_MAX_WIDTH_TOL = 3.0
    private val WEIGHTS = mapOf("H4" to 0.35, "H1" to 0.30, "M30" to 0.20, "M15" to 0.15)
    const val SIDEWAYS_BELOW = 0.20
    const val RANGE_DAMP = 0.85  // market_trend(..., "RANGE") as the crypto engine calls it

    // ------------------------------------------------------------------ features.py
    /** pandas ewm(alpha, adjust=False, min_periods=n): NaN before index n-1, recursion from the first value. */
    private fun ewm(x: DoubleArray, alpha: Double, minPeriods: Int): DoubleArray {
        val out = DoubleArray(x.size) { Double.NaN }
        var y = Double.NaN
        var seen = 0
        for (i in x.indices) {
            val xi = x[i]
            if (xi.isNaN()) { if (seen >= minPeriods) out[i] = y; continue }
            // pandas' own update: ((1-a)*y + a*x) / ((1-a) + a), bit for bit
            y = if (y.isNaN()) xi else ((1 - alpha) * y + alpha * xi) / ((1 - alpha) + alpha)
            seen++
            if (seen >= minPeriods) out[i] = y
        }
        return out
    }

    fun atr(b: List<Bar>, n: Int = 14): DoubleArray {
        val tr = DoubleArray(b.size) { i ->
            val hl = b[i].h - b[i].l
            if (i == 0) hl else maxOf(hl, abs(b[i].h - b[i - 1].c), abs(b[i].l - b[i - 1].c))
        }
        return ewm(tr, 1.0 / n, n)
    }

    fun ema(x: DoubleArray, n: Int): DoubleArray = ewm(x, 2.0 / (n + 1), n)

    fun efficiencyRatio(c: DoubleArray, n: Int = 20): DoubleArray = DoubleArray(c.size) { i ->
        if (i < n) Double.NaN else {
            val net = abs(c[i] - c[i - n])
            var path = 0.0
            for (k in i - n + 1..i) path += abs(c[k] - c[k - 1])
            if (path == 0.0) Double.NaN else (net / path).coerceIn(0.0, 1.0)
        }
    }

    // ------------------------------------------------------------------ trend.py
    private fun clip(x: Double, lo: Double, hi: Double) = if (x.isNaN()) x else x.coerceIn(lo, hi)

    fun tfScore(b: List<Bar>): Double {
        if (b.isEmpty()) return 0.0
        val c = DoubleArray(b.size) { b[it].c }
        val a = atr(b); val e20 = ema(c, 20); val e50 = ema(c, 50); val er = efficiencyRatio(c, 20)
        val i = b.size - 1
        val slopeRaw = if (i >= 5) (e50[i] - e50[i - 5]) / a[i] else Double.NaN
        val distRaw = (c[i] - e20[i]) / a[i]
        // row.get(...) is NaN when missing: np.clip keeps NaN, raw NaN -> 0.0
        val slope = clip(slopeRaw / 0.6, -1.0, 1.0)
        val pos = clip(distRaw / 1.5, -1.0, 1.0)
        // 2026-12-27 (owner «نعم»): a price that did not move for 20 candles (gold on a holiday) has no path to divide by; it was
        // not a number and the whole analysis failed. No move = no efficiency. Every other case is as before.
        val e = clip(er[i], 0.0, 1.0).let { if (it.isNaN()) 0.0 else it }
        val raw = 0.55 * slope + 0.25 * pos
        return if (raw.isFinite()) clip(raw * (0.6 + 0.8 * e), -1.0, 1.0) else 0.0
    }

    private val VOL_DAMP = mapOf("STRONG_TREND" to 1.0, "RANGE" to 0.85, "HIGH_VOL" to 0.8, "EXCEPTIONAL" to 0.5)

    /** trend.market_trend; the coins pass "RANGE" (as the server's crypto engine does), gold its own regime. */
    fun trend(frames: Map<String, List<Bar>>, volRegime: String? = "RANGE"): Trend {
        val per = frames.filterKeys { it in WEIGHTS }.mapValues { tfScore(it.value) }
        if (per.isEmpty()) return Trend("UNKNOWN", null, 0.0, emptyMap())
        val w = per.keys.sumOf { WEIGHTS.getValue(it) }
        val combined = per.entries.sumOf { WEIGHTS.getValue(it.key) * it.value } / w
        val signs = per.values.filter { abs(it) > 0.1 }.map { kotlin.math.sign(it) }
        val agreement = if (signs.isNotEmpty()) abs(signs.sum()) / signs.size else 0.0
        val strength = abs(combined) * (0.5 + 0.5 * agreement) * (VOL_DAMP[volRegime] ?: 1.0)
        val dir = if (abs(combined) < SIDEWAYS_BELOW) "SIDEWAYS" else if (combined > 0) "UP" else "DOWN"
        return Trend(dir, pyRound(100 * min(1.0, strength)).toInt(), round2(agreement),
            per.mapValues { (_, v) -> if (v > 0.1) "UP" else if (v < -0.1) "DOWN" else "SIDEWAYS" })
    }

    // ------------------------------------------------------------------ levels.py
    fun pivots(b: List<Bar>, tf: String, k: Int = PIVOT_K.getValue(tf)): List<Pivot> {
        val out = ArrayList<Pivot>()
        val step = TF_MIN.getValue(tf) * 60L
        for (i in k until b.size - k) {
            var mx = Double.NEGATIVE_INFINITY; var mn = Double.POSITIVE_INFINITY
            for (j in i - k..i + k) { mx = max(mx, b[j].h); mn = min(mn, b[j].l) }
            val known = b[min(i + k, b.size - 1)].t + step
            if (b[i].h == mx && (i - k..i + k).count { b[it].h == b[i].h } == 1) out += Pivot(b[i].t, b[i].h, -1, known, tf)
            if (b[i].l == mn && (i - k..i + k).count { b[it].l == b[i].l } == 1) out += Pivot(b[i].t, b[i].l, +1, known, tf)
        }
        return out
    }

    class Zone(val low: Double, val high: Double, val center: Double, val pivots: Int, val tfs: List<String>,
               val firstKnown: Long)

    fun buildZones(piv: List<Pivot>, tol: Double): List<Zone> {
        if (piv.isEmpty()) return emptyList()
        val p = piv.sortedBy { it.price }
        val zones = ArrayList<Zone>()
        var start = 0
        for (i in 1..p.size) {
            if (i == p.size || p[i].price - p[i - 1].price > tol || p[i].price - p[start].price > ZONE_MAX_WIDTH_TOL * tol) {
                val g = p.subList(start, i)
                zones += Zone(g.minOf { it.price }, g.maxOf { it.price }, npSum(DoubleArray(g.size) { g[it].price }) / g.size, g.size,
                    g.map { it.tf }.toSortedSet().toList(), g.minOf { it.knownAt })
                start = i
            }
        }
        return zones
    }

    /** numpy's pairwise summation (what pandas' mean uses), so a zone centre matches the server to the last bit. */
    fun npSum(a: DoubleArray, from: Int = 0, n: Int = a.size): Double {
        if (n < 8) { var s = 0.0; for (i in from until from + n) s += a[i]; return s }
        if (n <= 128) {
            val r = DoubleArray(8) { a[from + it] }
            var i = 8
            while (i < n - n % 8) { for (j in 0 until 8) r[j] += a[from + i + j]; i += 8 }
            var res = ((r[0] + r[1]) + (r[2] + r[3])) + ((r[4] + r[5]) + (r[6] + r[7]))
            while (i < n) { res += a[from + i]; i++ }
            return res
        }
        var n2 = n / 2; n2 -= n2 % 8
        return npSum(a, from, n2) + npSum(a, from + n2, n - n2)
    }

    class Band(val tests: Int, val lastTestIdx: Int, val lastBreakIdx: Int, val roleFlip: Boolean,
               val rejection: Double = 0.0, val recency: Double = 0.0, val failedBreaks: Double = 0.0,
               val cleanBreaks: Double = 0.0) {
        /** FEATURES order: log_tests, rejection, recency, confluence, tf_count, failed_breaks, clean_breaks, role_flip */
        fun x(pivotsN: Int, tfCount: Int) = doubleArrayOf(kotlin.math.ln1p(tests.toDouble()), rejection, recency,
            pivotsN.toDouble(), tfCount.toDouble(), failedBreaks, cleanBreaks, if (roleFlip) 1.0 else 0.0)
    }

    private fun nanMean(a: DoubleArray, from: Int, to: Int): Double {
        var s = 0.0; var n = 0
        for (i in from until to) if (!a[i].isNaN()) { s += a[i]; n++ }
        return if (n == 0) Double.NaN else s / n
    }

    fun bandFeatures(h: DoubleArray, l: DoubleArray, c: DoubleArray, a: DoubleArray, lo: Double, hi: Double,
                     start: Int, end: Int, times: LongArray? = null): Band {
        if (end - start < 3) return Band(0, -1, -1, false)
        val mean = nanMean(a, start, end)
        val fill = if (mean.isFinite()) mean else 0.0
        val tests = ArrayList<Pair<Int, Int>>()
        var lastT = -10
        for (j in start until end) {
            val tol = TOUCH_TOL_ATR * (if (a[j].isNaN()) fill else a[j])
            if (!(l[j] <= hi + tol && h[j] >= lo - tol)) continue
            if (j - lastT >= 4 && j > 0) {
                val side = if (c[j - 1] > hi) 1 else if (c[j - 1] < lo) -1 else 0
                tests += j to side
            }
            lastT = j
        }
        val sides = HashSet<Int>()
        var lastBreak = -1
        val rej = ArrayList<Double>()
        var failed = 0.0; var clean = 0.0
        for ((j, side) in tests) {
            if (side == 0) continue
            sides += side
            val stop = min(end, j + 1 + REACT_BARS)
            if (stop <= j + 1) continue
            val aj = if (a[j].isFinite() && a[j] > 0) a[j] else mean
            val away = if (side > 0) { var m = Double.NEGATIVE_INFINITY; for (k in j + 1 until stop) m = max(m, h[k]); (m - hi) / aj }
                       else { var m = Double.POSITIVE_INFINITY; for (k in j + 1 until stop) m = min(m, l[k]); (lo - m) / aj }
            rej += maxOf(0.0, away)
            var beyond = -1
            for (k in j until stop) {
                if (if (side > 0) c[k] < lo - BREAK_ATR * aj else c[k] > hi + BREAK_ATR * aj) { beyond = k - j; break }
            }
            if (beyond >= 0) {
                val b = j + beyond
                val to = min(end, b + 4)
                var any = false
                for (k in b + 1 until to) {
                    val inside = (c[k] <= hi && c[k] >= lo) || (if (side > 0) c[k] > hi else c[k] < lo)
                    if (inside) { any = true; break }
                }
                if (to > b + 1 && any) failed += 1 else { clean += 1; lastBreak = b }
            }
        }
        val lastIdx = tests.lastOrNull()?.first ?: -1
        val recency = if (lastIdx >= 0 && times != null) exp(-((times[end - 1] - times[lastIdx]) / 86_400.0) / 5.0) else 0.0
        val rejection = if (rej.isEmpty()) 0.0 else npSum(rej.toDoubleArray()) / rej.size
        return Band(tests.size, lastIdx, lastBreak, sides.size == 2, rejection, recency, failed, clean)
    }

    /** levels.compute_levels(bars, as_of, price) without a strength model. asOf in epoch seconds. */
    fun levels(frames: Map<String, List<Bar>>, asOf: Long, price: Double, n: Int = 3, model: StrengthModel? = null): Levels? {
        val closed = frames.filterKeys { it in PIVOT_K }.mapValues { (tf, b) ->
            b.filter { it.t + TF_MIN.getValue(tf) * 60L <= asOf } }
        val h1 = closed["H1"] ?: return null
        if (h1.isEmpty()) return null
        val aH1 = atr(h1)
        val atrNow = aH1.last().takeIf { it.isFinite() }
            ?: h1.takeLast(50).map { it.h - it.l }.average()
        val piv = ArrayList<Pivot>()
        for (tf in listOf("M15", "H1", "H4")) {
            val b = closed[tf] ?: continue
            if (b.isEmpty()) continue
            val since = asOf - LOOKBACK_DAYS.getValue(tf) * 86_400L
            piv += pivots(b.filter { it.t >= since }, tf).filter { it.knownAt <= asOf }
        }
        val zones = buildZones(piv, ZONE_TOL_ATR * atrNow)
        val h = DoubleArray(h1.size) { h1[it].h }; val l = DoubleArray(h1.size) { h1[it].l }
        val c = DoubleArray(h1.size) { h1[it].c }
        val closeT = LongArray(h1.size) { h1[it].t + 3600L }
        val times = LongArray(h1.size) { h1[it].t }
        val end = closeT.count { it <= asOf }
        val sup = ArrayList<Pair<Zone, Level>>(); val res = ArrayList<Pair<Zone, Level>>()
        for (z in zones) {
            val pad = 0.5 * ZONE_TOL_ATR * atrNow * 0.5
            val start = closeT.count { it < z.firstKnown }
            val f = bandFeatures(h, l, c, aH1, z.low - pad, z.high + pad, start, end, times)
            // strength: percentile of the zone's score among the model's reference scores (levels.compute_levels)
            var strength: Int? = null; var label = "UNRATED"; var holdP: Double? = null
            if (model != null) {
                val sc = model.score(f.x(z.pivots, z.tfs.size))
                val ref = model.reference
                if (ref.size >= 50) {
                    val pct = ref.count { it <= sc }.toDouble() / ref.size * 100  // numpy: mean of booleans, then x100
                    if (model.validated) strength = pyRound(pct).toInt()
                    label = if (pct >= 67) "STRONG" else if (pct >= 34) "MEDIUM" else "WEAK"
                }
                if (model.validated && model.probCalibrated && model.hasModel) holdP = round(1.0 / (1.0 + exp(-sc)), 3)
            }
            val lv = Level(px(z.center), px(z.low), px(z.high), f.tests, z.tfs, f.roleFlip,
                f.lastBreakIdx >= 0 && end - f.lastBreakIdx <= 48,
                if (atrNow > 0) round2((z.center - price) / atrNow) else 0.0,
                if (f.lastTestIdx >= 0) h1[f.lastTestIdx].t else null, strength, label, holdP)
            if (z.high < price) sup += z to lv else if (z.low > price) res += z to lv
        }
        return Levels(sup.sortedBy { price - it.first.center }.take(n).map { it.second },
            res.sortedBy { it.first.center - price }.take(n).map { it.second },
            if (atrNow >= 0.1) round(atrNow, 3) else round(atrNow, 7))
    }

    // ------------------------------------------------------------------ outlook.py: WEEK / MONTH cards (daily bars)
    data class DayLevel(val price: Double, val zoneLow: Double, val zoneHigh: Double, val tests: Int, val distanceAtr: Double)
    data class Card(val horizon: String, val tilt: Int, val trend: Trend, val supports: List<DayLevel>,
                    val resistances: List<DayLevel>)

    const val MIN_DAILY_BARS = 300

    private fun smaLast(c: DoubleArray, n: Int, i: Int = c.size - 1): Double =
        if (i + 1 < n) Double.NaN else npSum(c, i - n + 1, n) / n

    private fun rsiLast(c: DoubleArray, n: Int = 14): Double {
        val up = DoubleArray(c.size) { if (it == 0) Double.NaN else maxOf(c[it] - c[it - 1], 0.0) }
        val dn = DoubleArray(c.size) { if (it == 0) Double.NaN else maxOf(c[it - 1] - c[it], 0.0) }
        val u = ewm(up, 1.0 / n, n).last(); val d = ewm(dn, 1.0 / n, n).last()
        if (d == 0.0 || d.isNaN()) return Double.NaN
        return 100 - 100 / (1 + u / d)
    }

    private fun momLast(c: DoubleArray, k: Int): Double = if (c.size <= k) Double.NaN else ln(c.last()) - ln(c[c.size - 1 - k])

    private fun atr20Last(d: List<Bar>): Double {
        if (d.size < 20) return Double.NaN
        val tr = DoubleArray(d.size) { i ->
            val hl = d[i].h - d[i].l
            if (i == 0) hl else maxOf(hl, abs(d[i].h - d[i - 1].c), abs(d[i].l - d[i - 1].c))
        }
        return npSum(tr, d.size - 20, 20) / 20
    }

    /** outlook.rule_signals, last day only (+1 / -1 / 0). */
    fun tilt(d: List<Bar>, horizon: String): Int {
        val c = DoubleArray(d.size) { d[it].c }
        val close = c.last(); val sma200 = smaLast(c, 200); val mom126 = momLast(c, 126)
        if (sma200.isNaN() || mom126.isNaN()) return 0
        return if (horizon == "WEEK") {
            val sma20 = smaLast(c, 20); val rsi = rsiLast(c)
            val up = close > sma200 && mom126 > 0; val dn = close < sma200 && mom126 < 0
            val dip = close < sma20 && rsi < 45; val pop = close > sma20 && rsi > 55
            if (up && dip) 1 else if (dn && pop) -1 else 0
        } else {
            fun sg(x: Double) = if (x.isNaN()) Double.NaN else kotlin.math.sign(x)
            val votes = sg(momLast(c, 63)) + sg(mom126) + sg(momLast(c, 252))
            if (votes == 3.0 && close > sma200) 1 else if (votes == -3.0 && close < sma200) -1 else 0
        }
    }

    /** outlook.daily_trend_block. */
    fun dailyTrend(d: List<Bar>, horizon: String): Trend {
        val c = DoubleArray(d.size) { d[it].c }
        val close = c.last()
        val checks = linkedMapOf("SMA20" to (close > smaLast(c, 20)), "SMA50" to (close > smaLast(c, 50)),
            "SMA200" to (close > smaLast(c, 200)), "MOM3M" to (momLast(c, 63) > 0), "MOM6M" to (momLast(c, 126) > 0),
            "MOM12M" to (momLast(c, 252) > 0))
        val names = if (horizon == "WEEK") listOf("SMA20", "SMA50", "SMA200") else listOf("SMA200", "MOM3M", "MOM6M", "MOM12M")
        val ups = names.count { checks.getValue(it) }
        val n = names.size
        val dir = if (ups == n) "UP" else if (ups == 0) "DOWN" else "SIDEWAYS"
        val agreement = round(maxOf(ups, n - ups).toDouble() / n, 2)
        val strength = pyRound(if (dir != "SIDEWAYS") 100 * agreement else 50 * agreement).toInt()
        return Trend(dir, strength, agreement, names.associateWith { if (checks.getValue(it)) "UP" else "DOWN" })
    }

    /** outlook.daily_levels (all zones, sorted nearest first; the caller keeps n). */
    fun dailyLevels(daily: List<Bar>, price: Double, window: Int, lookback: Int): Pair<List<DayLevel>, List<DayLevel>> {
        val d = daily.takeLast(lookback)
        val a20 = atr20Last(d)
        val atr = if (a20.isFinite()) a20 else d.map { it.h - it.l }.average()
        val h = DoubleArray(d.size) { d[it].h }; val l = DoubleArray(d.size) { d[it].l }
        val piv = ArrayList<Pair<Double, Int>>()
        for (i in window until d.size - window) {
            var mx = Double.NEGATIVE_INFINITY; var mn = Double.POSITIVE_INFINITY
            for (j in i - window..i + window) { mx = max(mx, h[j]); mn = min(mn, l[j]) }
            if (h[i] == mx) piv += h[i] to i
            if (l[i] == mn) piv += l[i] to i
        }
        piv.sortWith(compareBy<Pair<Double, Int>> { it.first }.thenBy { it.second })
        val tol = 0.5 * atr
        val zones = ArrayList<ArrayList<Pair<Double, Int>>>()
        for (p in piv) {
            if (zones.isNotEmpty() && p.first - zones.last().last().first <= tol) zones.last() += p else zones += arrayListOf(p)
        }
        val s = ArrayList<DayLevel>(); val r = ArrayList<DayLevel>()
        for (z in zones) {
            val lo = z.minOf { it.first }; val hi = z.maxOf { it.first }
            val center = npSum(DoubleArray(z.size) { z[it].first }) / z.size
            val bLo = lo - 0.15 * atr; val bHi = hi + 0.15 * atr
            var tests = 0; var lastT = -10
            for (j in d.indices) {
                if (!(l[j] <= bHi && h[j] >= bLo)) continue
                if (j - lastT >= 4) tests++
                lastT = j
            }
            val lv = DayLevel(px(center), px(bLo), px(bHi), tests, if (atr > 0) round((center - price) / atr, 2) else 0.0)
            if (bHi < price) s += lv else if (bLo > price) r += lv
        }
        return s.sortedBy { price - it.price } to r.sortedBy { it.price - price }
    }

    /** outlook.horizon_levels: WEEK = nearest of recent (90 d) and yearly swings, MONTH = major swings. */
    fun horizonLevels(daily: List<Bar>, price: Double, hz: String): Pair<List<DayLevel>, List<DayLevel>> {
        if (hz == "MONTH") return dailyLevels(daily, price, 10, 500).let { it.first.take(3) to it.second.take(3) }
        val a = dailyLevels(daily, price, 2, 90).let { it.first.take(3) to it.second.take(3) }
        val b = dailyLevels(daily, price, 5, 250).let { it.first.take(3) to it.second.take(3) }
        fun merge(x: List<DayLevel>, y: List<DayLevel>): List<DayLevel> {
            val keep = ArrayList<DayLevel>()
            for (z in (x + y).sortedBy { abs(it.price - price) }) if (keep.all { abs(z.price - it.price) > 0.005 * price }) keep += z
            return keep.take(3)
        }
        return merge(a.first, b.first) to merge(a.second, b.second)
    }

    /** WEEK and MONTH cards from closed daily bars (open time + 1 day <= asOf); null when there is too little data. */
    fun cards(daily: List<Bar>, asOf: Long): List<Card>? {
        val d = daily.filter { it.t + 86_400L <= asOf }
        if (d.size < MIN_DAILY_BARS) return null
        val price = d.last().c
        return listOf("WEEK", "MONTH").map { hz ->
            val (s, r) = horizonLevels(d, price, hz)
            Card(hz, tilt(d, hz), dailyTrend(d, hz), s, r)
        }
    }

    // ------------------------------------------------------------------ regime.py: descriptive volatility regime
    private fun median(v: DoubleArray): Double {
        if (v.isEmpty()) return Double.NaN
        val s = v.sortedArray(); val n = s.size
        return if (n % 2 == 1) s[n / 2] else (s[n / 2 - 1] + s[n / 2]) / 2
    }

    private fun std(x: DoubleArray, from: Int, n: Int): Double {  // ddof = 1
        var m = 0.0; for (i in from until from + n) m += x[i]; m /= n
        var v = 0.0; for (i in from until from + n) v += (x[i] - m) * (x[i] - m)
        return kotlin.math.sqrt(v / (n - 1))
    }

    /** regime.volatility_regime(classify(M15 features), last ret_z): STRONG_TREND | RANGE | HIGH_VOL | EXCEPTIONAL. */
    fun volRegime(b: List<Bar>): String? {
        val n = b.size
        if (n < 120) return null
        val c = DoubleArray(n) { b[it].c }
        val lr = DoubleArray(n) { if (it == 0) Double.NaN else ln(c[it]) - ln(c[it - 1]) }
        // rv16: rolling std of log returns over 16 bars
        val rv = DoubleArray(n) { i -> if (i < 16) Double.NaN else std(lr, i - 15, 16) }
        val hist = rv.filter { !it.isNaN() }.takeLast(500)
        val last = rv[n - 1]
        val pct = if (hist.size > 50 && !last.isNaN()) hist.count { it <= last }.toDouble() / hist.size else Double.NaN
        val vol = when { pct.isNaN() -> "NORMAL"; pct >= 0.97 -> "EXTREME"; pct >= 0.80 -> "HIGH"; pct <= 0.20 -> "LOW"; else -> "NORMAL" }
        val er = efficiencyRatio(c, 20)[n - 1]
        // vr4: variance ratio over 96 bars
        val rq = DoubleArray(n) { if (it < 4) Double.NaN else ln(c[it]) - ln(c[it - 4]) }
        fun varLast(x: DoubleArray): Double { val s = std(x, n - 96, 96); return s * s }
        val v1 = varLast(lr); val vq = varLast(rq)
        val vr = if (v1 == 0.0 || n < 101) Double.NaN else vq / (4 * v1)
        val a = atr(b); val e50 = ema(c, 50)
        val slope = (e50[n - 1] - e50[n - 6]) / a[n - 1]
        val strongTrend = er >= 0.30 && vr >= 1.0 && abs(slope) >= 0.15  // RANGE and TRANSITION both read RANGE below
        // ret_z: robust z of the last log return over 200 bars (rolling median / MAD, min 100 values)
        fun rollMed(x: DoubleArray, i: Int): Double {
            val w = (maxOf(0, i - 199)..i).map { x[it] }.filter { !it.isNaN() }
            return if (w.size >= 100) median(w.toDoubleArray()) else Double.NaN
        }
        val med = rollMed(lr, n - 1)
        val dev = DoubleArray(n) { Double.NaN }
        for (i in maxOf(0, n - 200) until n) { val m = rollMed(lr, i); if (!m.isNaN() && !lr[i].isNaN()) dev[i] = abs(lr[i] - m) }
        val mad = rollMed(dev, n - 1)
        val z = if (mad.isNaN() || mad == 0.0 || med.isNaN()) 0.0 else (lr[n - 1] - med) / (1.4826 * mad)
        return when {
            vol == "EXTREME" || abs(z) > 6 -> "EXCEPTIONAL"
            vol == "HIGH" -> "HIGH_VOL"
            strongTrend -> "STRONG_TREND"
            else -> "RANGE"
        }
    }

    // ------------------------------------------------------------------ price_range.live: 80 % interval of the close
    data class RangeOut(val horizon: String, val bars: Int, val issuedAt: Long, val closeAtIssue: Double,
                        val low: Double, val high: Double)

    /** params = one horizon of models/range_models.json; h1 = closed hourly bars. Null without enough data. */
    fun rangeLive(horizon: String, kind: String, bars: Int, cols: List<String>, beta: DoubleArray, q10: Double,
                  q90: Double, h1: List<Bar>): RangeOut? {
        val win = if (kind == "crypto") intArrayOf(4, 24, 168, 672) else intArrayOf(4, 23, 115, 460)
        val n = h1.size
        if (n < win[3] + 5) return null
        val c = DoubleArray(n) { h1[it].c }
        val r2 = DoubleArray(n) { if (it == 0) Double.NaN else (ln(c[it]) - ln(c[it - 1])).let { d -> d * d } }
        fun rv(w: Int): Double {
            var sum = 0.0; var cnt = 0
            for (i in n - w until n) if (!r2[i].isNaN()) { sum += r2[i]; cnt++ }
            return if (cnt < maxOf(2, w / 2)) Double.NaN else ln(sum * 1e4 * bars / w + 1e-6)
        }
        val t = h1[n - 1].t + 3600
        val z = java.time.Instant.ofEpochSecond(t).atZone(java.time.ZoneOffset.UTC)
        val hr = z.hour.toDouble()
        val f = mapOf("rv4" to rv(win[0]), "rvd" to rv(win[1]), "rvw" to rv(win[2]), "rvm" to rv(win[3]),
            "hs" to kotlin.math.sin(2 * Math.PI * hr / 24), "hc" to kotlin.math.cos(2 * Math.PI * hr / 24),
            "wk" to if (z.dayOfWeek.value >= 6) 1.0 else 0.0)
        val x = DoubleArray(cols.size + 1) { if (it == 0) 1.0 else f[cols[it - 1]] ?: Double.NaN }
        if (x.any { !it.isFinite() }) return null
        var dot = 0.0; for (i in x.indices) dot += x[i] * beta[i]
        val sc = exp(dot / 2)
        val close = c[n - 1]
        return RangeOut(horizon, bars, t, close, close * exp(q10 * sc / 100), close * exp(q90 * sc / 100))
    }

    /** Share of the last 4 closed hours' volume bought at the market (crypto_engine.py). */
    fun buyPressure4h(h1: List<Bar>): Double? {
        val last = h1.takeLast(4)
        val v = last.sumOf { it.v }
        // tbv < 0: the bar came from a source without taker-buy volume (OKX fallback): no buyers figure
        return if (last.size == 4 && v > 0 && last.all { it.tbv >= 0 }) round(last.sumOf { it.tbv } / v, 4) else null
    }

    // ------------------------------------------------------------------ rounding as Python's round()
    /** Python rounds half to even on the binary value; BigDecimal of the exact double reproduces it. */
    fun round(x: Double, d: Int): Double =
        if (!x.isFinite()) x else java.math.BigDecimal(x).setScale(d, java.math.RoundingMode.HALF_EVEN).toDouble()
    private fun round2(x: Double) = round(x, 2)
    private fun pyRound(x: Double): Long = java.math.BigDecimal(x).setScale(0, java.math.RoundingMode.HALF_EVEN).toLong()
    /** goldquant/px.py */
    fun px(x: Double): Double = abs(x).let { round(x, if (it >= 10) 2 else if (it >= 1) 4 else 6) }
}
