package com.goldaiquant.app

import kotlin.math.abs

/**
 * One verdict for the hours forecast (owner 2026-12-28 «الا ترى تناقض»: the strip said «منطقة بيع» while the card said
 * «السعر في المنتصف — انتظر»). The card's own waits of 23–24 December, moved here unchanged, so that the strip, the scenario
 * cards and «ماذا يقول التحليل؟» read the same answer. Display only: forecasts and the public record are not touched.
 */
object PlanGate {
    enum class V { WATCH, BROKEN, HIT, AT, STALE, NEAR, EVENT, AGAINST, MID, DRIFT, WEAK_HOLD, WEAK_CASH, NO_SUPPORT, CEILING, GO;
        /** nothing to do now: a golden strip, no scenario lit */
        val wait get() = this in setOf(WATCH, STALE, NEAR, EVENT, AGAINST, MID, DRIFT, WEAK_HOLD, WEAK_CASH, NO_SUPPORT, CEILING) }

    /** No scenario is lit while the card waits, nor with the price AT the level: the forecast is done there (2026-12-29: a red
     *  «هبوط» over «منطقة شراء»). */
    fun unlit(v: V?) = v != null && (v.wait || v == V.HIT || v == V.AT)

    /** «منطقة بيع الآن» for a holder: only when the card says so — at the support it says the support was reached. */
    fun quietSell(v: V?) = v == V.AT || v == V.BROKEN

    /** owner 2026-12-29 («هل يمكن ان لا تنجح؟», «نعم»): the tested share belongs to the price of the forecast's moment. «Strong» =
     *  the other level at least 2× farther; SOL week 79 % was said at 60.40 and still shown at 58.86, where the other level was
     *  the nearer one. True when the price moved AWAY and that no longer holds (1.8×: no flicker at the edge) — on the week and
     *  month also for any forecast whose level is no longer the nearer one. Hours forecasts without a grade are said again hourly. */
    fun drifted(pl: LedgerPlans.Plan, horizon: String, price: Double?): Boolean {
        val lv = pl.level ?: return false; val ot = pl.other ?: return false; val p0 = pl.price ?: return false
        if (pl.local) return false      // worked out on the phone with the price of now
        if (price == null || price <= minOf(lv, ot) || price >= maxOf(lv, ot)) return false
        val near = abs(price - lv); val far = abs(price - ot)
        if (near <= abs(p0 - lv) * 1.05) return false
        return if (pl.grade == "A") far < 1.8 * near else horizon != "HOURS" && far < 0.9 * near
    }

    /** The plan with its percentages only while they are true. */
    fun fresh(pl: LedgerPlans.Plan, horizon: String, price: Double?, sig: Sig? = null): LedgerPlans.Plan =
        if (drifted(pl, horizon, at(price, sig))) pl.copy(grade = null, gradePct = null, reach = null) else pl

    /** The last closed quarter hour (the same on every phone), else the live price. */
    private fun at(price: Double?, sig: Sig?) = if (price == null) null else sig?.m15?.lastOrNull()?.second ?: price

    /** What every phone knows alike (owner 2026-12-28 «كل هاتف يعطي تقديرا مختلف»): only CLOSED candles, up to the same quarter
     *  hour — no live tick, no memory of what this phone saw before. [m15] = close time (ms) to close. */
    data class Sig(val noise: Noise.R?, val moveZ: Double?, val m15: List<Pair<Long, Double>>, val cut: Long)

    private const val Q = 15 * 60_000L

    /** The last quarter hour that counts: 5 minutes after its close, when every open app has downloaded the candle. */
    fun cut(nowMs: Long): Long = (nowMs - 5 * 60_000L) / Q * Q

    /** Null when the candles on the phone are old — more than one missing, gold is often a moment late (then the live price alone decides). [closed] = the market sleeps. */
    fun sig(h1: List<LocalEngine.Bar>, m15: List<LocalEngine.Bar>, nowMs: Long, closed: Boolean = false): Sig? {
        val cut = cut(nowMs)
        val m = m15.map { (it.t + 900) * 1000 to it.c }.filter { it.first <= cut }.takeLast(200)
        val h = h1.filter { (it.t + 3600) * 1000 <= cut }.takeLast(120)
        if (m.isEmpty() || (!closed && (m.last().first < cut - Q || h.isEmpty() || (h.last().t + 3600) * 1000 < cut - 3600_000L - Q))) return null
        val c = Candles("H1", h.map { it.t * 1000 }, h.map { it.o }, h.map { it.h }, h.map { it.l }, h.map { it.c })
        return (if (h.size >= 2) Noise.eval(c) else null).let { Sig(it, it?.z, m, cut) }
    }

    fun gap(asset: String, lv: Double) = if (asset == "XAU") 15.0 else lv * 0.0065

    /** Null = no forecast with a level (the screens say so themselves). [ceiling] = Coord's resistance just over a cash buy. */
    fun of(pl: LedgerPlans.Plan, asset: String, hold: Boolean, horizon: String, price: Double?, eventNow: Boolean, sig: Sig?,
           ceiling: Double?): V? {
        val lv = pl.level ?: return null; val fc = pl.forecast ?: return null
        val down = fc == "DOWN"; val ot = pl.other
        if (horizon == "HOURS" && !hold && asset !in OurTrades.LIVE) return V.WATCH
        val tol = gap(asset, lv) * 0.1
        val at = price != null && abs(price - lv) <= tol
        val broken = price != null && (if (down) price < lv - tol else price > lv + tol)
        val stale = price != null && ot != null && (if (down) price >= ot else price <= ot)
        // a level that stays: the whole zone is the buy zone, not only the touch of its upper edge (owner 2026-12-29)
        if (!hold && down && !stale && pl.keptSince != null && price != null && price <= lv + tol && price >= (pl.zoneLow ?: lv) - tol) return V.HIT
        if (hold && down && !stale && pl.keptSince != null && price != null && price <= lv + tol && price >= (pl.zoneLow ?: lv) - tol) return V.AT
        if (broken && !stale) return V.BROKEN
        if (!hold && down && !stale && (at || pl.finished == "TARGET")) return V.HIT
        if (stale) return V.STALE
        if (at) return V.AT
        // owner 2026-12-29 («تعارض في الخطة واضح», 3597 over a support at 3593: «بيع» for one, «شراء عند 3593» for the other): nearer
        // than the smallest distance there is nothing to sell for — the holder keeps, the buyer waits, no scenario is lit
        if (horizon == "HOURS" && down && price != null && price - lv < gap(asset, lv)) return V.NEAR
        if (eventNow && hold == down) return V.EVENT
        if (horizon == "HOURS" && price != null && ot != null) {
            val nz = sig?.noise
            val real = sig?.moveZ?.let { z -> abs(z) >= 2.0 && (z > 0) == !down } == true
            val confirmed = real || (nz != null && (if (down) nz.confirmedDown else nz.confirmedUp))
            if (nz?.higher == (if (down) "UP" else "DOWN") && !confirmed) return V.AGAINST
            if (middle(pl, price, minOf(lv, ot), maxOf(lv, ot), nz?.range == true, sig) && !confirmed) return V.MID
        }
        if ((hold || !down) && drifted(pl, horizon, at(price, sig))) return V.DRIFT
        if (hold && down && pl.strength == "WEAK") return V.WEAK_HOLD
        if (!hold && !down && pl.strength == "WEAK") return V.WEAK_CASH
        if (!hold && !down && ot == null) return V.NO_SUPPORT
        if (horizon == "HOURS" && !hold && !down && ceiling != null) return V.CEILING
        return V.GO
    }

    /** What a changed hours plan is worth to the reader. FLIP = the forecast itself turned (not «the zone changed»: owner
     *  2026-12-28, the support 3575 was called «منطقة البيع السابقة»); LATER = it turned while the card says wait — no notice,
     *  asked again at the next check; DRIFT = cents; FIRST = nothing announced yet. [last] = «fc|lo|hi» of the last notice. */
    enum class News { FIRST, DRIFT, MOVED, FLIP, LATER }

    suspend fun news(last: String?, fc: String, lo: Double, hi: Double, lv: Double, verdict: suspend () -> V?): News {
        val l = last?.split('|')?.takeIf { it.size == 3 } ?: return News.FIRST
        val pl = l[1].toDoubleOrNull() ?: return News.FIRST; val ph = l[2].toDoubleOrNull() ?: return News.FIRST
        if (l[0] != fc) return if (verdict() == V.GO) News.FLIP else News.LATER
        val m = maxOf(0.10 * maxOf(hi - lo, ph - pl), 0.001 * lv)
        return if (abs(lo - pl) >= m || abs(hi - ph) >= m) News.MOVED else News.DRIFT
    }

    /** The short sentence of a wait (strip and notices); null when the caller has its own words. */
    fun text(v: V?): Int? = when (v) {
        V.WATCH -> R.string.ex_watch; V.EVENT -> R.string.wb_event; V.AGAINST -> R.string.wb_against; V.MID -> R.string.wb_mid; V.DRIFT -> R.string.wb_drift
        V.WEAK_HOLD -> R.string.wb_weak_hold; V.WEAK_CASH -> R.string.wb_weak_cash; V.NO_SUPPORT -> R.string.wb_no_support
        else -> null
    }

    /** The middle of the range: 45–55 % (choppy market 40–60 %), followed over the closed quarter-hour candles of the last 6 hours:
     *  it enters with a close inside the band and leaves with a close beyond the edge by a real margin (10 % of the range or
     *  0.1 % of the price), so it never follows a tick. Jumping over the band between two candles is entering it too: whatever the
     *  steps, «buy» turns into «sell» only after a wait or a move of about a third of the range. The plan's own recorded price counts
     *  as a point (the same on every phone). It does NOT start again with each hourly plan (owner 2026-12-28: at 3596–3601
     *  «اشتر» became «بع» within minutes — the plan had been recorded again on the other side of the middle). Until that day each
     *  phone kept its own memory of it, and one that first saw the plan outside the band never came back to the middle. */
    private fun middle(pl: LedgerPlans.Plan, price: Double, lo: Double, hi: Double, choppy: Boolean, sig: Sig?): Boolean {
        if (hi <= lo) return false
        val band = if (choppy) 0.40..0.60 else 0.45..0.55
        fun pos(x: Double) = (x - lo) / (hi - lo)
        val from = (sig?.cut ?: 0L) - 6 * 3600_000L
        val rec = pl.price?.takeIf { pl.seq >= 0 }?.let { listOf(pl.at to it) }.orEmpty()
        val path = (sig?.m15.orEmpty() + rec).filter { it.first > from }.sortedBy { it.first }
        if (sig == null || sig.m15.none { it.first > from }) return pos(price) in band
        var mid = false; var last = Double.NaN
        for ((_, c) in path) {
            val p = pos(c); val m = maxOf(0.10, c * 0.001 / (hi - lo))
            val over = (last > band.endInclusive && p < band.start) || (last < band.start && p > band.endInclusive)
            mid = (mid || over || p in band) && p >= band.start - m && p <= band.endInclusive + m
            last = p
        }
        return mid
    }
}
