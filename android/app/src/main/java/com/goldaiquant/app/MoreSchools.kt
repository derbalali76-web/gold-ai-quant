package com.goldaiquant.app

import com.goldaiquant.app.Schools.Id
import com.goldaiquant.app.Schools.Level
import com.goldaiquant.app.Schools.Msg
import com.goldaiquant.app.Schools.Result
import com.goldaiquant.app.Schools.Tone
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sqrt

/**
 * Eight more schools (owner 2026-12-26: «أكبر عدد من المدارس المعروفة»), by the same promise as [Schools]: fixed rules on closed
 * bars, «لا يوجد» when nothing fits, never buy or sell. Elliott, Gann and the cycles are read differently by every analyst,
 * so they always say «قراءة محتملة».
 */
internal object MoreSchools {
    private fun lv(y: Double, a: Double) = Level(y - a * 0.08, y + a * 0.08)

    // ---------------------------------------------------------------- Elliott: the three hard rules of an impulse
    /** [q] = points 0..5: 2 stays beyond 0, 3 beyond 1 and not the shortest, 4 does not enter 1, 5 beyond 3. */
    fun impulse(q: List<Double>): Boolean {
        if (q.size < 4) return false; val s = sign(q[1] - q[0]); fun w(i: Int) = s * (q[i] - q[i - 1])
        if (s * (q[2] - q[0]) <= 0 || s * (q[3] - q[1]) <= 0 || w(3) < w(1) * 0.6) return false
        if (q.size > 4 && s * (q[4] - q[1]) <= 0) return false
        if (q.size > 5 && (s * (q[5] - q[3]) <= 0 || w(3) < min(w(1), w(5)))) return false
        return true
    }
    fun elliott(b: Schools.Bars, a: Double): Result {
        class Hit(val z: List<Pair<Int, Double>>, val waves: Int, val span: Double)
        val hits = ArrayList<Hit>()
        for (k in doubleArrayOf(5.0, 3.5, 2.5)) { val z = Schools.zigzag(b, a, k, max(0, b.n - 260))
            for (w in 8 downTo 3) { val q = z.takeLast(w + 1); if (q.size < w + 1 || !impulse(q.take(min(6, w + 1)).map { it.second })) continue
                val s = sign(q[1].second - q[0].second)
                if (w > 5) { val five = q[5].second; if (q.drop(6).any { s * (it.second - five) > 0 || s * (it.second - q[0].second) < 0 }) continue
                    if (w == 8 && s * (q[8].second - q[6].second) > 0) continue }
                hits += Hit(q, w, abs(q.maxOf { it.second } - q.minOf { it.second })); break } }
        val h = hits.maxWithOrNull(compareBy({ min(it.waves, 5) }, { it.span })) ?: return Schools.none(Id.ELLIOTT, R.string.sch_ew_none)
        val q = h.z; val s = sign(q[1].second - q[0].second).toInt(); val names = listOf("1", "2", "3", "4", "5", "A", "B", "C"); val ix = q.map { it.first }
        val drive = Msg(R.string.sch_why_ew); val fix = Msg(R.string.sch_why_ew_abc)
        val d = (1..h.waves).map { j -> Schools.Seg(q[j - 1].first, q[j - 1].second, q[j].first, q[j].second, if (j > 5) Tone.VIOLET else if (s > 0) Tone.UP else Tone.DOWN, names[j - 1], if (j > 5) fix else drive, ix,
            start = if (j == 1) "0" else "") }
        val now = names[h.waves - 1]
        val vote = when (h.waves) { 3 -> s; 6, 8 -> -s; else -> 0 }
        val stop = when (h.waves) { 3 -> 2; 4 -> 1; 5 -> 4; else -> 5 }; val y = q[stop].second; val under = if (h.waves > 5) s < 0 else s > 0
        return Result(Id.ELLIOTT, vote, true, listOf(Msg(if (s > 0) R.string.sch_ew_up else R.string.sch_ew_dn), Msg(R.string.sch_ew_now, now), Msg(when (h.waves) { 3 -> R.string.sch_ew_3; 4 -> R.string.sch_ew_4; 5 -> R.string.sch_ew_5
            else -> R.string.sch_ew_fix }), Msg(R.string.sch_maybe)), Msg(if (under) R.string.sch_cancel_below else R.string.sch_cancel_above, y), d, emptyList())
    }

    // ---------------------------------------------------------------- Wyckoff: a range, its false break, its real break
    fun wyckoff(b: Schools.Bars, a: Double): Result {
        val n = b.n; val none = Schools.none(Id.WYCKOFF, R.string.sch_wy_none)
        for (len in intArrayOf(110, 85, 65, 48, 36)) for (out in intArrayOf(0, 4, 9)) {
            val e = n - 1 - out; val from = e - len + 1; if (from < 45) continue
            // the edges come from the first part, so a later break of them can be seen
            val cut = from + len * 6 / 10; val hi = Schools.hh(b, from, cut); val lo = Schools.ll(b, from, cut); val h = hi - lo
            if (h > a * 0.62 * sqrt(len.toDouble()) || h < a * 2) continue
            val inside = (from..e).count { b.c[it] in lo..hi }; if (inside < len * 0.9) continue
            val touch = a * 0.6; if ((from..e).count { b.h[it] > hi - touch } < 3 || (from..e).count { b.l[it] < lo + touch } < 3) continue
            val before = b.c[from] - b.c[max(0, from - 40)]; val acc = before < 0
            var spring = -1; var thrust = -1
            for (i in cut + 1 until n) { if (b.l[i] < lo - a * 0.1 && (i..min(n - 1, i + 2)).any { b.c[it] > lo }) spring = i; if (b.h[i] > hi + a * 0.1 && (i..min(n - 1, i + 2)).any { b.c[it] < hi }) thrust = i }
            val px = b.c.last(); val d = ArrayList<Schools.Draw>(); val say = arrayListOf(Msg(R.string.sch_wy_range, lo, hi, len))
            d += Schools.Band(from, lo, hi, Tone.GREY, "", Msg(R.string.sch_why_wy), dashed = true)
            var vote = 0; var cancel: Msg? = null
            if (px > hi + a * 0.2) { vote = 1; say += Msg(R.string.sch_wy_out_up); cancel = Msg(R.string.sch_cancel_below, hi) }
            else if (px < lo - a * 0.2) { vote = -1; say += Msg(R.string.sch_wy_out_dn); cancel = Msg(R.string.sch_cancel_above, lo) }
            else {
                if (spring > thrust && n - spring < 25) { val y = Schools.ll(b, spring, n - 1); vote = 1; cancel = Msg(R.string.sch_cancel_below, y); say += Msg(R.string.sch_wy_spring)
                    d += Schools.Dot(spring, false, Tone.UP, "Spring", Msg(R.string.sch_why_spring), listOf(spring)) }
                else if (thrust > spring && n - thrust < 25) { val y = Schools.hh(b, thrust, n - 1); vote = -1; cancel = Msg(R.string.sch_cancel_above, y); say += Msg(R.string.sch_wy_thrust)
                    d += Schools.Dot(thrust, true, Tone.DOWN, "Upthrust", Msg(R.string.sch_why_thrust), listOf(thrust)) }
                else say += Msg(if (acc) R.string.sch_wy_acc else R.string.sch_wy_dis)
            }
            say += Msg(R.string.sch_maybe)
            return Result(Id.WYCKOFF, vote, true, say, cancel, d, listOf(lv(lo, a), lv(hi, a)))
        }
        return none
    }

    // ---------------------------------------------------------------- Gann: the fan from the last large turn
    fun gann(b: Schools.Bars, a: Double, p: Map<String, Double>): Result {
        val z = Schools.zigzag(b, a, 4.0, max(0, b.n - 220)); if (z.size < 2) return Schools.none(Id.GANN, R.string.sch_gn_none)
        val o = z[z.size - 2]; val run = b.n - 1 - o.first; if (run < 5) return Schools.none(Id.GANN, R.string.sch_gn_none)
        val s = if (z.last().second > o.second) 1 else -1; val u = a * p.getValue("u") / 100; fun at(k: Double) = o.second + s * u * k * run
        val px = b.c.last(); val rows = listOf("4×1" to 4.0, "2×1" to 2.0, "1×1" to 1.0, "1×2" to 0.5, "1×4" to 0.25)
        val d = rows.map { (nm, k) -> Schools.Seg(o.first, o.second, b.n - 1, at(k), if (k == 1.0) Tone.GOLD else Tone.BLUE, nm, if (k == 1.0) Msg(R.string.sch_why_g11, u) else Msg(R.string.sch_why_gann, nm), listOf(o.first), extend = true) }
        val vote = if (s * (px - at(1.0)) > 0) s else if (s * (px - at(0.25)) < 0) -s else 0
        return Result(Id.GANN, vote, true, listOf(Msg(if (s > 0) R.string.sch_gn_up else R.string.sch_gn_dn, o.second), Msg(if (vote == s) R.string.sch_gn_strong else if (vote == 0) R.string.sch_gn_slow else R.string.sch_gn_lost, at(1.0)), Msg(R.string.sch_maybe)),
            Msg(if (s > 0) R.string.sch_cancel_below else R.string.sch_cancel_above, o.second), d, rows.map { lv(at(it.second), a) })
    }

    // ---------------------------------------------------------------- cycles: does a rhythm repeat?
    /** The bar count at which the detrended price looks most like itself, and how much (0..1). */
    fun rhythm(b: Schools.Bars): Pair<Int, Double> {
        val n = b.n; val e = Schools.ema(b.c, 40); val from = max(39, n - 240); val x = DoubleArray(n - from) { b.c[it + from] - e[it + from] }; val m = x.average(); for (i in x.indices) x[i] -= m
        val v = x.sumOf { it * it }; if (!(v > 0)) return 0 to 0.0
        val r = DoubleArray(81) { k -> if (k == 0) 1.0 else { var q = 0.0; for (i in k until x.size) q += x[i] * x[i - k]; q / v * x.size / (x.size - k) } }
        // a real rhythm first stops looking like itself, then does again
        var dip = 1; while (dip < 80 && r[dip] > 0) dip++
        var best = 0; for (k in max(12, dip)..79) if (r[k] > r[k - 1] && r[k] >= r[k + 1] && (best == 0 || r[k] > r[best])) best = k
        return if (best == 0) 0 to 0.0 else best to r[best]
    }
    fun cycles(b: Schools.Bars): Result {
        val (p, r) = rhythm(b); if (p == 0 || r < 0.12 || b.n < 160) return Schools.none(Id.CYCLES, R.string.sch_cy_none)
        val n = b.n; val e = Schools.ema(b.c, 40)
        // the phase whose bars were the lowest on average
        val from = max(39, n - 240); val ph = (0 until p).minByOrNull { k -> var s = 0.0; var c = 0; var i = n - 1 - k; while (i >= from) { s += b.c[i] - e[i]; c++; i -= p }; s / c }!!
        val last = n - 1 - ph; val next = last + p; val why = Msg(R.string.sch_why_cycle, p); val d = ArrayList<Schools.Draw>()
        var i = last; while (i >= max(0, n - 260)) { d += Schools.Time(i, "", why); i -= p }
        d += Schools.Time(next, "?", why)
        return Result(Id.CYCLES, 0, true, listOf(Msg(R.string.sch_cy_len, p), Msg(R.string.sch_cy_next, next - (n - 1)), Msg(R.string.sch_cy_note), Msg(R.string.sch_maybe)), null, d, emptyList())
    }

    // ---------------------------------------------------------------- order flow: who hits the market, candle by candle
    fun flow(b: Schools.Bars, p: Map<String, Double>): Result {
        val v = b.v; val tb = b.tb; if (v == null) return Schools.none(Id.FLOW, R.string.sch_fl_gold); if (tb == null) return Schools.none(Id.FLOW, R.string.sch_i_na)
        val n = b.n; val k = p.getValue("n").toInt(); val dl = DoubleArray(n) { 2 * tb[it] - v[it] }; val at = Schools.atr(b); val d = ArrayList<Schools.Draw>()
        val buy = Msg(R.string.sch_why_fl_buy); val sell = Msg(R.string.sch_why_fl_sell); val abs1 = Msg(R.string.sch_why_absorb); var lastAbs = -1
        for (i in max(41, n - 110) until n) { var m = 0.0; for (j in i - 40 until i) m += abs(dl[j]); m /= 40; if (abs(dl[i]) < m * 2.6) continue
            val body = b.c[i] - b.o[i]; val up = dl[i] > 0
            // a wave of buying that does not lift the candle was absorbed by resting sellers, and the other way round
            if (if (up) body < at[i] * 0.1 else body > -at[i] * 0.1) { lastAbs = i; d += Schools.Dot(i, up, Tone.GREY, "", abs1, listOf(i)) }
            else d += Schools.Dot(i, !up, if (up) Tone.UP else Tone.DOWN, "", if (up) buy else sell, listOf(i)) }
        fun share(e: Int): Double { var q = 0.0; var w = 0.0; for (j in e - k + 1..e) { q += dl[j]; w += v[j] }; return if (w > 0) q / w else 0.0 }
        val now = share(n - 1); val past = (max(k, n - 150) until n - 1).map { share(it) }; val m = past.average(); val sd = sqrt(past.sumOf { (it - m) * (it - m) } / past.size)
        val vote = if (now > 0 && now > m + sd) 1 else if (now < 0 && now < m - sd) -1 else 0
        val say = arrayListOf(Msg(if (now >= 0) R.string.sch_fl_buy else R.string.sch_fl_sell, "${Math.round(50 + abs(now) * 50)}%", k), Msg(when (vote) { 1 -> R.string.sch_fl_more_buy; -1 -> R.string.sch_fl_more_sell; else -> R.string.sch_fl_usual }))
        if (lastAbs >= 0) say += Msg(R.string.sch_fl_absorb, n - 1 - lastAbs)
        return Result(Id.FLOW, vote, true, say, null, d.takeLast(14), emptyList(), panel = Indicators.Panel(emptyList(), dl, emptyList(), null, null, true, "Delta", Msg(R.string.sch_why_delta)))
    }

    // ---------------------------------------------------------------- Andrews' pitchfork on the last three turns
    fun pitchfork(b: Schools.Bars, a: Double): Result {
        val z = Schools.zigzag(b, a, 3.0, max(0, b.n - 220)); if (z.size < 4) return Schools.none(Id.PITCHFORK, R.string.sch_pf_none)
        val (o, q, r) = z.dropLast(1).takeLast(3); val mi = (q.first + r.first) / 2.0; val my = (q.second + r.second) / 2; if (mi - o.first < 2) return Schools.none(Id.PITCHFORK, R.string.sch_pf_none)
        val k = (my - o.second) / (mi - o.first); val e = b.n - 1; fun at(i: Int, y: Double) = y + k * (e - i)
        val ix = listOf(o.first, q.first, r.first); val px = b.c.last()
        val top = if (q.second > r.second) q else r; val low = if (q.second > r.second) r else q; val hi = at(top.first, top.second); val lo = at(low.first, low.second); val md = at(o.first, o.second)
        val side = Msg(R.string.sch_why_pf_side)
        val d = listOf(Schools.Seg(o.first, o.second, e, md, Tone.GOLD, "ML", Msg(R.string.sch_why_pf), ix, extend = true), Schools.Seg(top.first, top.second, e, hi, Tone.DOWN, "", side, ix, extend = true), Schools.Seg(low.first, low.second, e, lo, Tone.UP, "", side, ix, extend = true))
        val up = k > a * 0.01; val dn = k < -a * 0.01
        val vote = if (px > hi && !dn) 1 else if (px < lo && !up) -1 else if (up && px > md) 1 else if (dn && px < md) -1 else 0
        val say = listOf(Msg(if (up) R.string.sch_pf_up else if (dn) R.string.sch_pf_dn else R.string.sch_pf_flat), Msg(if (px > hi) R.string.sch_pf_over else if (px < lo) R.string.sch_pf_under else if (px > md) R.string.sch_pf_top else R.string.sch_pf_low, md))
        return Result(Id.PITCHFORK, vote, true, say, when (vote) { 1 -> Msg(R.string.sch_cancel_below, if (px > md) md else lo); -1 -> Msg(R.string.sch_cancel_above, if (px < md) md else hi); else -> null }, d, listOf(lv(hi, a), lv(md, a), lv(lo, a)))
    }

    // ---------------------------------------------------------------- price channel: the straight line that fits best
    fun channel(b: Schools.Bars, a: Double, p: Map<String, Double>): Result {
        val m = min(b.n, p.getValue("n").toInt()); val from = b.n - m; val mx = (m - 1) / 2.0; val my = (from until b.n).sumOf { b.c[it] } / m; var sxy = 0.0; var sxx = 0.0; var syy = 0.0
        for (i in 0 until m) { val y = b.c[from + i] - my; sxy += (i - mx) * y; sxx += (i - mx) * (i - mx); syy += y * y }
        if (!(syy > 0)) return Schools.none(Id.CHANNEL, R.string.sch_few)
        val k = sxy / sxx; val r2 = sxy * sxy / sxx / syy; val sd = sqrt(max(0.0, syy - k * sxy) / m) * p.getValue("k"); val y0 = my - k * mx; val y1 = y0 + k * (m - 1); val e = b.n - 1; val px = b.c.last()
        val edge = Msg(R.string.sch_why_ch_edge); val d = listOf(Schools.Seg(from, y0, e, y1, Tone.GOLD, "", Msg(R.string.sch_why_ch, m), extend = true), Schools.Seg(from, y0 + sd, e, y1 + sd, Tone.DOWN, "", edge, extend = true, dashed = true),
            Schools.Seg(from, y0 - sd, e, y1 - sd, Tone.UP, "", edge, extend = true, dashed = true))
        val clear = r2 > 0.4 && abs(k) * m > a * 2.5; val s = sign(k).toInt(); val broken = if (s > 0) px < y1 - sd else px > y1 + sd; val vote = if (clear && !broken) s else 0
        val say = listOf(Msg(if (!clear) R.string.sch_ch_flat else if (s > 0) R.string.sch_ch_up else R.string.sch_ch_dn, "${Math.round(r2 * 100)}%"), Msg(if (px > y1 + sd) R.string.sch_ch_over else if (px < y1 - sd) R.string.sch_ch_under else R.string.sch_ch_in, y1 - sd, y1 + sd))
        return Result(Id.CHANNEL, vote, true, say, when (vote) { 1 -> Msg(R.string.sch_cancel_below, y1 - sd); -1 -> Msg(R.string.sch_cancel_above, y1 + sd); else -> null }, d, listOf(lv(y1 + sd, a), lv(y1 - sd, a)))
    }

    // ---------------------------------------------------------------- Heikin-Ashi: candles made of averages
    fun heikin(b: Schools.Bars): Result {
        val n = b.n; val c = DoubleArray(n) { (b.o[it] + b.h[it] + b.l[it] + b.c[it]) / 4 }; val o = DoubleArray(n); o[0] = (b.o[0] + b.c[0]) / 2; for (i in 1 until n) o[i] = (o[i - 1] + c[i - 1]) / 2
        val h = DoubleArray(n) { max(b.h[it], max(o[it], c[it])) }; val l = DoubleArray(n) { min(b.l[it], min(o[it], c[it])) }
        val up = c[n - 1] >= o[n - 1]; var run = 0; var i = n - 1; while (i >= 0 && (c[i] >= o[i]) == up) { run++; i-- }
        val body = abs(c[n - 1] - o[n - 1]); val back = if (up) o[n - 1] - l[n - 1] else h[n - 1] - o[n - 1]; val clean = back < body * 0.35
        val vote = if (run >= 3 && clean) (if (up) 1 else -1) else 0
        return Result(Id.HEIKIN, vote, true, listOf(Msg(if (up) R.string.sch_ha_up else R.string.sch_ha_dn, run), Msg(if (vote != 0) R.string.sch_ha_clean else if (run < 3) R.string.sch_ha_new else R.string.sch_ha_wick), Msg(R.string.sch_ha_note)),
            if (vote == 0) null else Msg(R.string.sch_ha_cancel), listOf(Schools.Candles(o, h, l, c, Msg(R.string.sch_why_ha))), emptyList())
    }
}
