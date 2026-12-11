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
                    val sellIsWeek: Boolean, val invalid: Double?, val reach: Double?, val bounce: Double?, val dipFirst: Boolean)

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
        return if (hf == "DOWN") {
            val entry = hl
            val longT = weekTarget?.takeIf { up && it > entry }
            val sell = longT ?: nearTarget(asset, entry)
            if (!hold) Plan(Act.BUY_AT, longT == null, trend, entry, sell, longT != null,
                h.invalid, h.reach, h.bounce, true)
            else if (up) Plan(Act.HOLD, false, trend, entry, sell, longT != null, h.invalid, h.reach, h.bounce, true)
            else Plan(Act.SELL_NOW, true, trend, entry, null, false, h.other, h.reach, h.bounce, true)
        } else {
            val longT = weekTarget?.takeIf { up && it > hl }
            val sell = longT ?: hl
            Plan(if (hold) Act.HOLD else Act.BUY_NOW, longT == null, trend, if (hold) null else price ?: h.price, sell,
                longT != null, h.other, h.reach, null, false)
        }
    }
}
