package com.goldaiquant.app

import kotlin.math.abs

/**
 * One verdict for the hours forecast (owner 2026-12-28 «الا ترى تناقض»: the strip said «منطقة بيع» while the card said
 * «السعر في المنتصف — انتظر»). The card's own waits of 23–24 December, moved here unchanged, so that the strip, the scenario
 * cards and «ماذا يقول التحليل؟» read the same answer. Display only: forecasts and the public record are not touched.
 */
object PlanGate {
    enum class V { WATCH, BROKEN, HIT, AT, STALE, EVENT, AGAINST, MID, WEAK_HOLD, WEAK_CASH, NO_SUPPORT, CEILING, GO;
        /** nothing to do now: a golden strip, no scenario lit */
        val wait get() = this in setOf(WATCH, STALE, EVENT, AGAINST, MID, WEAK_HOLD, WEAK_CASH, NO_SUPPORT, CEILING) }

    /** The hourly noise and real move of an asset, shared by every screen. */
    data class Sig(val noise: Noise.R?, val moveZ: Double?, val at: Long)

    interface Store { fun get(k: String): String?; fun put(k: String, v: String) }

    fun gap(asset: String, lv: Double) = if (asset == "XAU") 15.0 else lv * 0.0065

    /** Null = no forecast with a level (the screens say so themselves). [ceiling] = Coord's resistance just over a cash buy. */
    fun of(pl: LedgerPlans.Plan, asset: String, hold: Boolean, horizon: String, price: Double?, eventNow: Boolean, sig: Sig?,
           ceiling: Double?, store: Store, nowMs: Long = System.currentTimeMillis()): V? {
        val lv = pl.level ?: return null; val fc = pl.forecast ?: return null
        val down = fc == "DOWN"; val ot = pl.other
        if (horizon == "HOURS" && !hold && asset !in OurTrades.LIVE) return V.WATCH
        val tol = gap(asset, lv) * 0.1
        val at = price != null && abs(price - lv) <= tol
        val broken = price != null && (if (down) price < lv - tol else price > lv + tol)
        val stale = price != null && ot != null && (if (down) price >= ot else price <= ot)
        if (broken && !stale) return V.BROKEN
        if (!hold && down && !stale && (at || pl.finished == "TARGET")) return V.HIT
        if (stale) return V.STALE
        if (at) return V.AT
        if (eventNow && hold == down) return V.EVENT
        if (horizon == "HOURS" && price != null && ot != null) {
            val nz = sig?.noise
            val real = sig?.moveZ?.let { z -> abs(z) >= 2.0 && (z > 0) == !down } == true
            val confirmed = real || (nz != null && (if (down) nz.confirmedDown else nz.confirmedUp))
            if (nz?.higher == (if (down) "UP" else "DOWN") && !confirmed) return V.AGAINST
            if (middle(pl, asset, hold, price, minOf(lv, ot), maxOf(lv, ot), nz?.range == true, store, nowMs) && !confirmed) return V.MID
        }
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
        V.WATCH -> R.string.ex_watch; V.EVENT -> R.string.wb_event; V.AGAINST -> R.string.wb_against; V.MID -> R.string.wb_mid
        V.WEAK_HOLD -> R.string.wb_weak_hold; V.WEAK_CASH -> R.string.wb_weak_cash; V.NO_SUPPORT -> R.string.wb_no_support
        else -> null
    }

    /** The middle of the range: 45–55 % (choppy market 40–60 %). The side changes only when the price is past the edge by a
     *  real margin (10 % of the range or 0.1 % of the price) AND stayed there 15 minutes; coming back cancels it. */
    private fun middle(pl: LedgerPlans.Plan, asset: String, hold: Boolean, price: Double, lo: Double, hi: Double, choppy: Boolean,
                       store: Store, nowMs: Long): Boolean {
        if (hi <= lo) return false
        val pos = (price - lo) / (hi - lo)
        val band = if (choppy) 0.40..0.60 else 0.45..0.55
        val key = "gate_mid_${asset}_${if (hold) "h" else "c"}"
        val id = if (pl.seq >= 0) "${pl.seq}" else "$lo:$hi"            // plans made on the phone all have the number −1
        val s = store.get(key)?.split("|")?.takeIf { it.size == 3 && it[0] == id }
        val was = s?.get(1)?.let { it == "1" }
        val since = s?.get(2)?.toLongOrNull() ?: 0L                        // 0 = no change waiting
        fun save(m: Boolean, t: Long) { if (was != m || since != t) store.put(key, "$id|${if (m) "1" else "0"}|$t") }
        if (was == null) return (pos in band).also { save(it, 0L) }
        val m = maxOf(0.10, price * 0.001 / (hi - lo))
        val want = if (was) pos >= band.start - m && pos <= band.endInclusive + m
                   else pos >= band.start + m && pos <= band.endInclusive - m
        return when {
            want == was -> { save(was, 0L); was }
            since == 0L -> { save(was, nowMs); was }
            nowMs - since >= 15 * 60_000L -> { save(want, 0L); want }
            else -> was
        }
    }
}
