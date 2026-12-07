package com.goldaiquant.app

import org.json.JSONObject

/**
 * beginner-ideas-0.7 (owner 2026-12-07): the chances shown with «اشترِ عند الدعم» come from tested evidence when it
 * exists (copy of ledger/chances.py): p_reach from the validated 24 h touch model (qualified assets only), p_bounce /
 * p_break from the pre-registered next-day table (outcome3-0.1.0, usable cell) for the trade's own stop / target
 * distances in ATR(H1). Otherwise the 0.5 numbers stay. The support picked and every price stay unchanged.
 */
object TestedChances {
    fun apply(asset: String, idea: SimpleAdvice.Idea, price: Double?, atrH1: Double?): SimpleAdvice.Idea {
        if (idea.support == null || price == null || atrH1 == null || atrH1 <= 0) return idea
        return try {
            val (touch, hist, h1) = LocalDecision.chanceInputs(asset)
            apply(idea, price, atrH1, touch, hist, h1)
        } catch (e: Exception) { idea }
    }

    fun apply(idea: SimpleAdvice.Idea, price: Double, atr: Double, touch24: JSONObject?, hist: JSONObject?,
              h1: List<LocalEngine.Bar>): SimpleAdvice.Idea {
        var reach = idea.pReach
        var bounce = idea.pBounce
        var brk = idea.pBreak
        val entry = if (idea.kind == SimpleAdvice.Kind.BUY_NOW) price else idea.buyAt ?: return idea
        if ((idea.kind == SimpleAdvice.Kind.WAIT_DIP || idea.kind == SimpleAdvice.Kind.WAIT) && entry < price && touch24 != null &&
            touch24.optJSONObject("report")?.optBoolean("qualified") == true) {
            touch24.optJSONObject("model")?.let(TouchModel::params)?.let { prm ->
                TouchModel.live(prm, h1, entry, price)?.takeIf { it.status != "OUT_OF_RANGE" }?.probability?.let { reach = it }
            }
        }
        val tgt = idea.sellAt; val inv = idea.invalid
        if (tgt != null && inv != null && tgt > entry && entry > inv) {
            // the same reading as the scenario card (DaysOutcome.read), on the hours table
            DaysOutcome.cell(hist?.optJSONObject("outcome3"), (entry - inv) / atr, (tgt - entry) / atr)?.let { c ->
                brk = c[0]; bounce = c[1]
            }
        }
        return idea.copy(pReach = reach, pBounce = bounce, pBreak = brk)
    }
}
