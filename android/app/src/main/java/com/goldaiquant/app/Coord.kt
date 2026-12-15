package com.goldaiquant.app

/**
 * One plan from the three frames (owner 2026-12-11 «نعم»): the HOURS forecast gives the opportunity and its timing,
 * MONTH (with WEEK) gives the trade's kind. With the general trend: a normal trade to the WEEK target. Against it, or
 * when MONTH is missing / differs from WEEK: a SHORT trade — the near target (+0.65 %, gold +15 $; the bounce «صفقاتنا»
 * records) or the HOURS target, then out. Every number comes from a recorded forecast; the combination itself is a
 * presentation rule, not a tested one.
 */
object Coord {
    enum class Trend { UP, DOWN, MIXED }
    enum class Act { BUY_AT, BUY_NOW, HOLD, SELL_NOW, NONE }

    data class Plan(val act: Act, val short: Boolean, val trend: Trend, val buy: Double?, val sell: Double?,
                    val sellIsWeek: Boolean, val invalid: Double?, val reach: Double?, val bounce: Double?, val dipFirst: Boolean,
                    val ceiling: Double? = null, val stale: Boolean = false)

    fun nearTarget(asset: String, entry: Double) = if (asset == "XAU") entry + 15.0 else entry * 1.0065

    fun trendOf(w: LedgerPlans.Plan?, m: LedgerPlans.Plan?): Trend {
        val mf = m?.forecast; val wf = w?.forecast
        return if (mf != null && mf == wf) (if (mf == "UP") Trend.UP else Trend.DOWN) else Trend.MIXED
    }

    fun plan(asset: String, hold: Boolean, nowMs: Long = System.currentTimeMillis(), price: Double? = null): Plan? {
        val h = LedgerPlans.current(asset, hold, nowMs, price, "HOURS")
        val w = LedgerPlans.current(asset, hold, nowMs, price, "WEEK")
        val m = LedgerPlans.current(asset, hold, nowMs, price, "MONTH")
        val trend = trendOf(w, m)
        val up = trend == Trend.UP
        val hl = h?.level; val hf = h?.forecast
        if (h == null || hl == null || hf == null) return Plan(Act.NONE, false, trend, null, null, false, null, null, null, false)
        val weekTarget = w?.takeIf { it.forecast == "UP" }?.level
        val none = Plan(Act.NONE, false, trend, null, null, false, null, null, null, false)
        val p: Double = price ?: h.price ?: return none
        val gap = if (asset == "XAU") 15.0 else p * 0.0065
        // owner 2026-12-11 «اريد ان يبقى الشريط لكن لا يخطئ»: the live price is checked before any «now»
        // 1) the price passed the other level → the hours forecast is out of date: no plan until it is updated
        val o = h.other
        if (o != null && ((hf == "UP" && p <= o) || (hf == "DOWN" && p >= o))) return none.copy(stale = true)
        // 2) a resistance just over the price (the levels the home screen shows) → never «buy now» under the ceiling
        val ceil = LocalView.decision(asset)?.levels?.resistances?.map { it.price }?.filter { it >= p && it - p < gap }?.minOrNull()
        return if (hf == "DOWN") {
            val entry = hl
            val longT = weekTarget?.takeIf { up && it > entry }
            val sell = longT ?: nearTarget(asset, entry)
            val atLevel = p <= entry + gap * 0.1           // the price is already at the buy level (touching, 2026-12-15)
            if (!hold) Plan(if (atLevel && ceil == null) Act.BUY_NOW else Act.BUY_AT, longT == null, trend, entry, sell, longT != null,
                h.invalid, h.reach, h.bounce, true, ceil)
            else if (up) Plan(Act.HOLD, false, trend, entry, sell, longT != null, h.invalid, h.reach, h.bounce, true)
            else Plan(Act.SELL_NOW, true, trend, entry, null, false, h.other, h.reach, h.bounce, true)
        } else {
            val longT = weekTarget?.takeIf { up && it > hl }
            val sell = longT ?: hl
            if (!hold && (ceil != null || sell - p < gap)) return none.copy(ceiling = ceil ?: sell)   // too near the top
            if (hold && p >= sell - gap * 0.1) return Plan(Act.SELL_NOW, false, trend, null, null, false, null, h.reach, null, false)
            Plan(if (hold) Act.HOLD else Act.BUY_NOW, longT == null, trend, if (hold) null else p, sell,
                longT != null, h.other, h.reach, null, false)
        }
    }
}
