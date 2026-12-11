package com.goldaiquant.app

import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * The forecast computed on the phone (owner 2026-12-10 «نعم»: «لكن قلنا ان التطبيق لم يعد يعتمد على الخادم؟»).
 * When the public record has no forecast for an asset — its server analysis is paused, the file is old, or no plan —
 * the phone applies the SAME rule as ledger/ideas.py view_plan (VIEW-1.1) to its own levels: nearest level of any
 * strength beyond the minimum gap, its strength and that strength's tested reach / bounce. It is marked «محسوب على
 * هاتفك — غير مسجَّل» and never enters «صفقاتنا» or «سجل النتائج».
 */
object LocalView {
    private val decisions = ConcurrentHashMap<String, Pair<Long, Decision>>()

    fun decision(asset: String): Decision? = decisions[asset]?.second

    fun put(asset: String, d: Decision) {
        val t = d.analyzedAt.toEpochMilli()
        if ((decisions[asset]?.first ?: 0L) <= t) decisions[asset] = t to d
    }

    private val DAY_K = sqrt(24.0)

    // the ledger's tables (ideas.py HOURS_STRENGTH / DAYS_STRENGTH / DAYS_TESTED), copy them when the ledger's change
    private val HOURS_REACH = mapOf("DOWN" to mapOf("STRONG" to 63.7, "MEDIUM" to 63.5, "WEAK" to 61.4),
        "UP" to mapOf("STRONG" to 62.9, "MEDIUM" to 64.1, "WEAK" to 65.6))
    private val HOURS_BOUNCE = mapOf(
        "DOWN" to mapOf("STRONG" to mapOf("XAU" to 53.2, "BTC" to 51.3, "ETH" to 60.5, "SOL" to 64.0, "*" to 58.2),
            "MEDIUM" to mapOf("XAU" to 42.6, "BTC" to 41.7, "ETH" to 51.9, "SOL" to 45.9, "*" to 46.2),
            "WEAK" to mapOf("XAU" to 31.3, "BTC" to 28.6, "ETH" to 45.1, "SOL" to 45.5, "*" to 37.7)),
        "UP" to mapOf("STRONG" to mapOf("XAU" to 53.2, "BTC" to 55.6, "ETH" to 61.3, "SOL" to 63.8, "*" to 59.5),
            "MEDIUM" to mapOf("XAU" to 45.6, "BTC" to 32.8, "ETH" to 51.2, "SOL" to 54.2, "*" to 45.5),
            "WEAK" to mapOf("XAU" to 23.7, "BTC" to 40.6, "ETH" to 43.3, "SOL" to 42.7, "*" to 36.7)))
    private val DAYS = mapOf(
        "WEEK" to mapOf("DOWN" to mapOf("STRONG" to (53.4 to 52.3), "MEDIUM" to (49.5 to 43.9), "WEAK" to (46.8 to 36.8)),
            "UP" to mapOf("STRONG" to (57.6 to 48.0), "MEDIUM" to (44.0 to 47.8), "WEAK" to (58.7 to 44.7))),
        "MONTH" to mapOf("DOWN" to mapOf("STRONG" to (69.4 to 30.8), "MEDIUM" to (38.3 to 62.7)),
            "UP" to mapOf("STRONG" to (72.1 to 37.8), "WEAK" to (51.8 to 31.6))))
    private val DAYS_TESTED = mapOf("WEEK" to mapOf("DOWN" to (48.1 to 51.4), "UP" to (52.4 to 50.9)),
        "MONTH" to mapOf("DOWN" to (62.2 to 30.1), "UP" to (69.3 to 37.6)))

    fun strength(tests: Int, tfs: Int, days: Boolean): String = when {
        days -> if (tests >= 3) "STRONG" else if (tests == 2) "MEDIUM" else "WEAK"
        tests >= 3 && tfs >= 2 -> "STRONG"
        (tests >= 3 && tfs == 1) || (tests == 2 && tfs >= 2) -> "MEDIUM"
        else -> "WEAK"
    }

    /** view_plan on the phone. [market] = the daily market ("UP"/"DOWN") for a tie; null = UP (as the ledger). */
    // 2026-12-11: the phone decides at the record's cadence — HOURS once per clock hour, WEEK / MONTH once per UTC day
    private val made = ConcurrentHashMap<String, LedgerPlans.Plan?>()

    fun plan(asset: String, hold: Boolean, horizon: String, nowMs: Long = System.currentTimeMillis(),
             price: Double? = null, market: String? = null): LedgerPlans.Plan? {
        val bucket = if (horizon == "HOURS") nowMs / 3_600_000L else nowMs / 86_400_000L
        val key = "$asset|$hold|$horizon|$bucket"
        made[key]?.let { return it }
        val p = plan0(asset, hold, horizon, nowMs, price, market) ?: return null
        if (made.size > 200) made.clear()
        made[key] = p
        return p
    }

    private fun plan0(asset: String, hold: Boolean, horizon: String, nowMs: Long,
             price: Double?, market: String?): LedgerPlans.Plan? {
        val (at, d) = decisions[asset] ?: return null
        if (nowMs - at > 2 * 3600_000L) return null            // an old analysis is not a forecast
        val p = price ?: d.quote ?: return null
        val atrH = d.levels?.atrH1?.takeIf { it > 0 } ?: return null
        val days = horizon != "HOURS"
        val blk = if (days) d.outlooks.firstOrNull { it.horizon == horizon }?.levels else d.levels
        blk ?: return null
        val atr = if (days) atrH * DAY_K else atrH
        val gold = asset == "XAU"
        val gap = if (days) 0.5 * atr else if (gold) 15.0 else p * 0.0065
        val S = blk.supports.filter { it.zoneHigh <= p - gap }.maxByOrNull { it.zoneHigh }
        val R = blk.resistances.filter { it.zoneLow >= p + gap }.minByOrNull { it.zoneLow }
        val kindEmpty = if (hold) SimpleAdvice.Kind.HOLD_SELL_ABOVE else SimpleAdvice.Kind.WAIT
        fun mk(kind: SimpleAdvice.Kind, fc: String?, lv: Double?, other: Double?, buy: Double?, sell: Double?, inv: Double?,
               reach: Double?, bounce: Double?, st: String?, edge: String? = null, gr: String? = null,
               grp: Int? = null) = LedgerPlans.Plan(-1, at, kind, p, buy, sell, inv,
            nowMs + 3600_000L, null, rule = "VIEW-1.1", market = market, tested = bounce,
            side = fc?.let { if (it == "DOWN") "BUY" else "SELL" }, forecast = fc, level = lv, other = other,
            reach = reach, bounce = bounce, strength = st, local = true, edge = edge, grade = gr, gradePct = grp)
        if (S == null && R == null) return mk(kindEmpty, null, null, null, null, null, null, null, null, null)
        // 2026-12-11 (as the ledger): one side only is not a forecast — the price is at its lows / highs here
        if (S == null || R == null) return mk(kindEmpty, null, null, null, null, null, null, null, null, null,
            if (S == null) "LOW" else "HIGH")
        val dS = if (S != null) (p - S.zoneHigh) / atr else 1e9
        val dR = if (R != null) (R.zoneLow - p) / atr else 1e9
        val fc = if (S != null && R != null && abs(dS - dR) < 0.25) (if (market == "DOWN") "DOWN" else "UP")
                 else if (dS < dR) "DOWN" else "UP"
        val z = if (fc == "DOWN") S!! else R!!
        val lv = if (fc == "DOWN") z.zoneHigh else z.zoneLow
        val other = if (fc == "DOWN") R?.zoneLow else S?.zoneHigh
        val st = strength(z.tests, z.timeframes.size, days)
        // grades-0.1 (as ledger/ideas.py grade()): A = the other level ≥ 2× farther; WEEK C = not that and not STRONG
        val (nearD, farD) = if (fc == "DOWN") dS to dR else dR to dS
        val clear = nearD > 0 && farD >= 2 * nearD
        val gr = if (clear) "A" else if (horizon == "WEEK" && st != "STRONG") "C" else null
        val grp = when (gr) { "A" -> mapOf("HOURS" to 71, "WEEK" to 79, "MONTH" to 74)[horizon]; "C" -> 51; else -> null }
        val (reach, bounce) = if (days) {
            val t = DAYS[horizon]?.get(fc)?.get(st) ?: DAYS_TESTED.getValue(horizon).getValue(fc)
            t.first / 100 to t.second
        } else (HOURS_REACH.getValue(fc).getValue(st) / 100) to
            HOURS_BOUNCE.getValue(fc).getValue(st).let { it[asset] ?: it.getValue("*") }
        return if (fc == "DOWN") {
            if (hold) mk(SimpleAdvice.Kind.SELL_REBUY, fc, lv, other, lv, p, other ?: (2 * p - lv), reach, bounce, st,
                gr = gr, grp = grp)
            else mk(SimpleAdvice.Kind.WAIT_DIP, fc, lv, other, lv, if (gold) lv + 15.0 else lv * 1.0065,
                z.zoneLow - 0.5 * atr, reach, bounce, st, gr = gr, grp = grp)
        } else {
            val kind = if (hold) SimpleAdvice.Kind.HOLD_SELL_ABOVE else if (S != null) SimpleAdvice.Kind.BUY_NOW else SimpleAdvice.Kind.WAIT
            mk(kind, fc, lv, other, if (hold || S == null) null else p, lv, other ?: (2 * p - lv), reach, bounce, st,
                gr = gr, grp = grp)
        }
    }
}
