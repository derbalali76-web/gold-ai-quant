package com.goldaiquant.app

import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

/**
 * Noise filter (owner 2026-12-24 «طبق كل ما ذكرته لدقة افضل»): is the hourly market choppy, and has the direction
 * really changed? Display only — the public record is not touched.
 *  1. Choppiness Index (14): > 61 choppy.
 *  2. ADX (14): < 20 no trend.
 *  3. Efficiency Ratio (14): < 0.30 the price walks in place.
 *     → «range» when at least two of the three say so.
 *  4. Higher frame: a ~2-day trend from the H1 closes (EMA 48 and its slope).
 *  5 + 6. Confirmation: two hourly CLOSES beyond the last swing (the low / high of the 12 bars before them).
 *  + the grid bot's real move: the last 3 hours ≥ 2 × the usual hourly noise × √3.
 */
object Noise {
    data class R(val chop: Double?, val adx: Double?, val er: Double?, val range: Boolean, val higher: String?,
                 val confirmedUp: Boolean, val confirmedDown: Boolean, val z: Double?)

    fun eval(c: Candles): R? {
        val n = c.c.size
        if (n < 30) return null
        val h = c.h; val l = c.l; val cl = c.c
        val p = 14
        // 1. Choppiness
        val tr = (1 until n).map { i -> max(h[i] - l[i], max(abs(h[i] - cl[i - 1]), abs(l[i] - cl[i - 1]))) }
        val trS = tr.takeLast(p).sum()
        val span = h.takeLast(p).max() - l.takeLast(p).min()
        val chop = if (span > 0 && trS > 0) 100 * log10(trS / span) / log10(p.toDouble()) else null
        // 2. ADX (Wilder)
        val pdm = (1 until n).map { i -> val u = h[i] - h[i - 1]; val d = l[i - 1] - l[i]; if (u > d && u > 0) u else 0.0 }
        val mdm = (1 until n).map { i -> val u = h[i] - h[i - 1]; val d = l[i - 1] - l[i]; if (d > u && d > 0) d else 0.0 }
        var atr = tr.take(p).sum(); var sp = pdm.take(p).sum(); var sm = mdm.take(p).sum()
        val dx = mutableListOf<Double>()
        for (i in p until tr.size) {
            atr = atr - atr / p + tr[i]; sp = sp - sp / p + pdm[i]; sm = sm - sm / p + mdm[i]
            val pdi = if (atr > 0) 100 * sp / atr else 0.0; val mdi = if (atr > 0) 100 * sm / atr else 0.0
            dx += if (pdi + mdi > 0) 100 * abs(pdi - mdi) / (pdi + mdi) else 0.0
        }
        val adx = if (dx.size >= p) { var a = dx.take(p).average(); for (i in p until dx.size) a = (a * (p - 1) + dx[i]) / p; a } else null
        // 3. Efficiency Ratio
        val w = cl.takeLast(p + 1)
        val path = (1 until w.size).sumOf { abs(w[it] - w[it - 1]) }
        val er = if (path > 0) abs(w.last() - w.first()) / path else null
        val votes = listOf(chop?.let { it > 61 } == true, adx?.let { it < 20 } == true, er?.let { it < 0.30 } == true).count { it }
        // 4. higher frame: EMA 48 of the H1 closes and its slope over 6 hours
        val k = 2.0 / 49
        var e = cl.take(48).average(); val ema = mutableListOf<Double>()
        for (i in 48 until n) { e = cl[i] * k + e * (1 - k); ema += e }
        val higher = if (ema.size >= 7) {
            val up = cl.last() > ema.last() && ema.last() > ema[ema.size - 7]
            val dn = cl.last() < ema.last() && ema.last() < ema[ema.size - 7]
            if (up) "UP" else if (dn) "DOWN" else null
        } else null
        // 5 + 6. two closes beyond the last swing
        val prev = (n - 14 until n - 2)
        val swingLo = prev.minOf { l[it] }; val swingHi = prev.maxOf { h[it] }
        val cUp = cl[n - 1] > swingHi && cl[n - 2] > swingHi
        val cDn = cl[n - 1] < swingLo && cl[n - 2] < swingLo
        // the grid bot's real move
        val ww = cl.takeLast(25)
        val noise = (1 until ww.size).map { abs(ww[it] / ww[it - 1] - 1) }.average()
        val z = if (noise > 0) (cl.last() / cl[n - 4] - 1) / (noise * sqrt(3.0)) else null
        return R(chop, adx, er, votes >= 2, higher, cUp, cDn, z)
    }
}
