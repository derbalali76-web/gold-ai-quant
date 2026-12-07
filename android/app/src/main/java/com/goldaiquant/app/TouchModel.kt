package com.goldaiquant.app

import org.json.JSONObject
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Touch probabilities on the phone (2026-12-07, owner: gold on the phone as on the server): a port of
 * backend/goldquant/touch.py `origin_features` (last bar only) and `live`, with the same exported models
 * (models/touch_models.json). Parity: LocalEngineParityTest against fixtures from tools/engine_fixtures.py.
 */
object TouchModel {
    class Params(val features: List<String>, val mean: DoubleArray, val scale: DoubleArray, val coef: DoubleArray,
                 val intercept: Double, val isoX: DoubleArray, val isoY: DoubleArray, val lo: Double, val hi: Double,
                 val base: Map<Int, List<Pair<Double, Double>>>)

    fun params(o: JSONObject): Params? = try {
        fun arr(k: String) = o.getJSONArray(k).let { a -> DoubleArray(a.length()) { a.getDouble(it) } }
        val f = o.getJSONArray("features").let { a -> List(a.length()) { a.getString(it) } }
        val dr = arr("dist_range")
        val b = o.optJSONObject("base")
        val base = mutableMapOf<Int, List<Pair<Double, Double>>>()
        b?.keys()?.forEach { sd ->
            val m = b.getJSONObject(sd)
            base[sd.toInt()] = m.keys().asSequence().map { it.toDouble() to m.getDouble(it) }.sortedBy { it.first }.toList()
        }
        Params(f, arr("mean"), arr("scale"), arr("coef"), o.getDouble("intercept"), arr("iso_x"), arr("iso_y"),
            dr[0], dr[1], base)
    } catch (e: Exception) { null }

    /** numpy.interp: linear, clamped to the end values. */
    fun interp(x: Double, xp: DoubleArray, fp: DoubleArray): Double {
        if (xp.isEmpty()) return x
        if (x <= xp[0]) return fp[0]
        if (x >= xp[xp.size - 1]) return fp[fp.size - 1]
        var i = 1
        while (xp[i] < x) i++
        val x0 = xp[i - 1]; val x1 = xp[i]
        if (x1 == x0) return fp[i]
        return fp[i - 1] + (x - x0) * (fp[i] - fp[i - 1]) / (x1 - x0)
    }

    private fun roundTo(x: Double, d: Int): Double = java.math.BigDecimal(x).setScale(d, java.math.RoundingMode.HALF_EVEN).toDouble()

    /** Features of the last closed hourly bar (touch.origin_features(...).iloc[-1]); null when not computable. */
    fun lastFeatures(h1: List<LocalEngine.Bar>): Map<String, Double>? {
        val n = h1.size
        if (n < 15) return null
        val c = DoubleArray(n) { h1[it].c }
        val tr = DoubleArray(n) { i ->
            val pc = if (i == 0) c[0] else c[i - 1]
            max(h1[i].h - h1[i].l, max(abs(h1[i].h - pc), abs(h1[i].l - pc)))
        }
        val atr = DoubleArray(n) { i -> if (i < 13) Double.NaN else (i - 13..i).sumOf { tr[it] } / 14 }
        val a = atr[n - 1]
        val out = HashMap<String, Double>()
        out["atr"] = a
        out["r24"] = if (n > 24) (c[n - 1] - c[n - 25]) / a else Double.NaN
        out["r120"] = if (n > 120) (c[n - 1] - c[n - 121]) / a else Double.NaN
        val r = DoubleArray(n) { i -> if (i == 0) Double.NaN else ln(c[i]) - ln(c[i - 1]) }
        for ((w, k) in listOf(4 to "rv4", 24 to "rv24", 168 to "rv168")) {
            val xs = (max(0, n - w) until n).map { r[it] }.filter { !it.isNaN() }
            out[k] = if (xs.size < w / 2 || xs.size < 2) Double.NaN else {
                val m = xs.average()
                val sd = sqrt(xs.sumOf { (it - m) * (it - m) } / (xs.size - 1))
                ln(sd * c[n - 1] / a + 1e-6)
            }
        }
        val lat = DoubleArray(n) { ln(atr[it] / c[it]) }
        val win = (max(0, n - 720) until n).map { lat[it] }.filter { !it.isNaN() }.sorted()
        out["atrz"] = if (win.size < 240) Double.NaN else {
            val med = if (win.size % 2 == 1) win[win.size / 2] else (win[win.size / 2 - 1] + win[win.size / 2]) / 2
            lat[n - 1] - med
        }
        val close = java.time.Instant.ofEpochSecond(h1[n - 1].t + 3600).atZone(java.time.ZoneOffset.UTC)
        val dow = close.dayOfWeek.value - 1  // Monday = 0, as pandas
        val how = dow * 24 + close.hour
        out["hsin"] = sin(2 * PI * how / 168)
        out["hcos"] = cos(2 * PI * how / 168)
        out["wkend"] = if (dow >= 5) 1.0 else 0.0
        return out
    }

    /** touch.live: P(touch [price] within the horizon) from [nowPrice]. */
    fun live(p: Params, h1: List<LocalEngine.Bar>, price: Double, nowPrice: Double): TouchResult? {
        if (h1.size < 300 || !(nowPrice > 0) || price == nowPrice) return null
        val f = lastFeatures(h1) ?: return null
        val atr = f.getValue("atr")
        if (!atr.isFinite() || atr <= 0) return null
        val side = if (price > nowPrice) 1.0 else -1.0
        val dTrue = abs(price - nowPrice) / atr
        val status = if (dTrue in p.lo..p.hi) "OK" else if (dTrue < p.lo) "AT_LEAST" else "AT_MOST"
        if (dTrue > p.hi * 3) return TouchResult(roundTo(price, 6), side.toInt(), "OUT_OF_RANGE", null, null)
        val d = min(max(dTrue, p.lo), p.hi)
        val row = HashMap<String, Double>()
        row["ld"] = ln(d); row["ld2"] = ln(d) * ln(d); row["side"] = side
        row["s_r24"] = side * f.getValue("r24"); row["s_r120"] = side * f.getValue("r120")
        for (k in listOf("rv4", "rv24", "rv168", "atrz", "hsin", "hcos", "wkend")) row[k] = f.getValue(k)
        val x = p.features.map { row[it] ?: Double.NaN }
        if (x.any { !it.isFinite() }) return null
        var z = p.intercept
        for (i in x.indices) z += (x[i] - p.mean[i]) / p.scale[i] * p.coef[i]
        val prob = interp(1 / (1 + exp(-z)), p.isoX, p.isoY)
        val pts = p.base[side.toInt()]
        val usual = if (pts.isNullOrEmpty() || status != "OK") null else
            roundTo(interp(ln(d), DoubleArray(pts.size) { ln(pts[it].first) }, DoubleArray(pts.size) { pts[it].second }), 3)
        return TouchResult(roundTo(price, 6), side.toInt(), status, roundTo(prob, 3), usual)
    }

    /** The /touch answer computed here: every validated horizon of [asset] in touch_models.json. */
    fun info(models: JSONObject?, asset: String, h1: List<LocalEngine.Bar>, nowPrice: Double?, prices: List<Double>): TouchInfo? {
        val a = models?.optJSONObject("assets")?.optJSONObject(asset) ?: return null
        if (nowPrice == null || h1.size < 300) return null
        val out = linkedMapOf<String, TouchHorizon>()
        for (h in a.keys()) {
            val x = a.getJSONObject(h)
            val rep = x.optJSONObject("report") ?: continue
            if (!rep.optBoolean("qualified")) continue
            val prm = x.optJSONObject("model")?.let(::params) ?: continue
            val res = prices.take(8).mapNotNull { live(prm, h1, it, nowPrice) }
            val hs = if (rep.isNull("holdout_skill")) 0.0 else rep.optDouble("holdout_skill", 0.0)
            out[h] = TouchHorizon(res, hs < 0.005)
        }
        return TouchInfo(asset, out.isNotEmpty(), roundTo(nowPrice, 6), out)
    }
}
