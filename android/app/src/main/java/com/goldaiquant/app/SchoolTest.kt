package com.goldaiquant.app

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * «اختبر هذه المدرسة» (owner 2026-12-26): did this school help in the past on THIS asset and frame, compared with chance?
 * Every reading uses only bars that were already closed. A school of levels: when the price came to its nearest level, did it
 * turn back one ATR before going one ATR through — against a place at the same distance on the other side of the price,
 * chosen by nothing (on random walks this comparison is fair: tested). A school of
 * direction: after its view changed, did the price go 1.5 ATR its way first — against all other hours. A difference is
 * announced only when it is far outside luck ([Z]) on at least [MIN] cases; otherwise we say there is none.
 */
object SchoolTest {
    enum class Verdict { FEW, SAME, BETTER, WORSE }
    /** [n] cases, [rate] how often it held, [base] how often chance did (0..1). */
    class Report(val levels: Boolean, val n: Int, val rate: Double, val base: Double, val z: Double, val verdict: Verdict, val from: Long, val to: Long)
    const val MIN = 80
    const val Z = 3.0
    const val WINDOW = 300
    private const val WAIT = 24
    private const val RUN = 48
    private const val STEP = 4

    /** 1 = turned back, 0 = went through, -1 = never touched or not decided in time; [end] = the bar where it was known. */
    private var end = 0
    private fun touch(b: Schools.Bars, i: Int, lo: Double, hi: Double, a: Double, below: Boolean): Int {
        var k = -1
        for (j in i + 1..min(b.n - 1, i + WAIT)) if (if (below) b.l[j] <= hi else b.h[j] >= lo) { k = j; break }
        if (k < 0) { end = min(b.n - 1, i + WAIT); return -1 }   // the whole wait is over: an earlier restart would use the future
        for (j in k..min(b.n - 1, k + RUN)) {
            end = j
            if (if (below) b.l[j] <= lo - a else b.h[j] >= hi + a) return 0
            if (j > k && (if (below) b.h[j] >= hi + a else b.l[j] <= lo - a)) return 1
        }
        return -1
    }
    /** Which way 1.5 ATR came first after bar [i]: 1 up, -1 down, 0 neither in time or both in one bar. */
    private fun run(b: Schools.Bars, i: Int, a: Double): Int {
        val u = b.c[i] + 1.5 * a; val d = b.c[i] - 1.5 * a
        for (j in i + 1..min(b.n - 1, i + RUN)) { end = j; val x = b.h[j] >= u; val y = b.l[j] <= d; if (x && y) return 0; if (x) return 1; if (y) return -1 }
        end = min(b.n - 1, i + RUN); return 0
    }

    @Synchronized
    fun run(id: Schools.Id, b: Schools.Bars, frame: String, own: Map<String, Double>? = null): Report {
        val at = Schools.atr(b)
        fun read(i: Int) = Schools.read(id, b.slice(max(0, i + 1 - WINDOW), i + 1), frame, own)
        fun report(n: Int, r: Double, p: Double, m: Int = Int.MAX_VALUE): Report {
            val q = if (m == Int.MAX_VALUE) p else (r * n + p * m) / max(1, n + m)
            val z = if (n == 0 || m == 0 || q <= 0 || q >= 1) 0.0 else (r - p) / sqrt(q * (1 - q) * (1.0 / n + 1.0 / m))
            return Report(id.levels, n, r, p, z, when { n < MIN -> Verdict.FEW; z >= Z -> Verdict.BETTER; z <= -Z -> Verdict.WORSE; else -> Verdict.SAME },
                b.t.getOrElse(min(WINDOW, b.n - 1)) { 0 }, b.t.lastOrNull() ?: 0)
        }
        if (b.n < WINDOW + 200) return report(0, 0.0, 0.0)
        if (id.levels) {
            class Case(val i: Int, val below: Boolean, val d: Double, val w: Double)
            val all = ArrayList<Case>(); var ok = 0; var n = 0; val free = intArrayOf(0, 0); var i = WINDOW
            while (i < b.n - 2) {
                val a = at[i]; val px = b.c[i]; var lv: List<Schools.Level>? = null
                for (s in 0..1) if (i >= free[s] && a > 0) {
                    if (lv == null) lv = read(i).levels
                    val below = s == 0
                    val q = (if (below) lv.filter { it.hi < px }.maxByOrNull { it.hi } else lv.filter { it.lo > px }.minByOrNull { it.lo }) ?: continue
                    val d = (if (below) px - q.hi else q.lo - px) / a; if (d < 0.25 || d > 4) continue
                    all += Case(i, below, d, (q.hi - q.lo) / a)
                    val r = touch(b, i, q.lo, q.hi, a, below); free[s] = end
                    if (r >= 0) { n++; ok += r }
                }
                i += STEP
            }
            // the same moment, distance and width, mirrored to the other side of the price: a place put there by nothing
            var pn = 0; var pk = 0
            for (c in all) { val a = at[c.i]; val px = b.c[c.i]; val lo = if (c.below) px + c.d * a else px - (c.d + c.w) * a
                val r = touch(b, c.i, lo, lo + c.w * a, a, !c.below); if (r >= 0) { pn++; pk += r } }
            return report(n, if (n == 0) 0.0 else ok.toDouble() / n, if (pn == 0) 0.0 else pk.toDouble() / pn, pn)
        }
        var n = 0; var ok = 0; var ups = 0; var prev = 0; var i = WINDOW; var free = 0; var bu = 0; var bd = 0
        while (i < b.n - 2) {
            val o = run(b, i, at[i]); val e = end; if (o > 0) bu++ else if (o < 0) bd++
            val v = read(i).vote
            if (v != 0 && v != prev && i >= free && o != 0) { n++; if (v == o) ok++; if (v > 0) ups++; free = e }
            prev = v; i += STEP
        }
        if (n == 0 || bu + bd == 0) return report(0, 0.0, 0.0)
        val pu = bu.toDouble() / (bu + bd)
        return report(n, ok.toDouble() / n, (ups * pu + (n - ups) * (1 - pu)) / n)
    }
}
