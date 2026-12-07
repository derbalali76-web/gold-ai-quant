package com.goldaiquant.app

import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.max

/**
 * The tested week / month table (OD_PREREG, outcome3-days-0.1.0, backend/goldquant/brief.py; owner 2026-12-07):
 * on the WEEK / MONTH card, with the price `a` ATR(14, D1) above the nearest support and `b` ATR below the nearest
 * resistance, how often was the support reached first, the resistance first, or neither — within 7 / 30 days
 * (gold 5 / 22 trading days). Same reading rule as attach_outcome3: nearest grid point within 0.25 ATR, a usable
 * cell only, «most likely» only with a lead of >= 5 points. Tables: models/scenario_history.json «horizons».
 */
object DaysOutcome {
    val GRID = (1..12).map { it * 0.5 }
    const val LEAD = 0.05

    /** attach_outcome3 for one table. null = no usable evidence for these distances. */
    fun read(table: JSONObject?, price: Double, down: Double, up: Double, atr: Double): Outcome3? {
        if (table == null || !(atr > 0) || !(down < price && price < up)) return null
        val a = (price - down) / atr
        val b = (up - price) / atr
        val ga = GRID.minByOrNull { abs(it - a) }!!
        val gb = GRID.minByOrNull { abs(it - b) }!!
        if (abs(ga - a) > 0.25 || abs(gb - b) > 0.25) return null
        val c = table.optJSONObject("cells")?.optJSONArray("$ga|$gb") ?: return null
        if (c.length() < 9 || !c.optBoolean(8)) return null
        val p = listOf("DOWN" to c.getDouble(0), "UP" to c.getDouble(1), "NONE" to c.getDouble(2))
        val top = p.sortedByDescending { it.second }
        val likely = if (top[0].second - top[1].second >= LEAD - 1e-12) top[0].first else null
        return Outcome3(c.getDouble(0), c.getDouble(1), c.getDouble(2), likely, table.optInt("window_hours", 0), down, up)
    }

    /** The usable cell nearest to (a, b) within 0.25 ATR: [p_down, p_up, p_none], else null (ledger/chances.py). */
    fun cell(table: JSONObject?, a: Double, b: Double): DoubleArray? {
        if (table == null || !(a > 0 && b > 0)) return null
        val ga = GRID.minByOrNull { abs(it - a) }!!
        val gb = GRID.minByOrNull { abs(it - b) }!!
        if (abs(ga - a) > 0.25 || abs(gb - b) > 0.25) return null
        val c = table.optJSONObject("cells")?.optJSONArray("$ga|$gb") ?: return null
        if (c.length() < 9 || !c.optBoolean(8)) return null
        return doubleArrayOf(c.getDouble(0), c.getDouble(1), c.getDouble(2))
    }

    /** ATR(14) of the last closed daily bars (the same true range as the tables). */
    fun atr14(d1: List<LocalEngine.Bar>): Double? {
        if (d1.size < 15) return null
        val tr = (d1.size - 14 until d1.size).map { i ->
            val pc = d1[i - 1].c
            max(d1[i].h - d1[i].l, max(abs(d1[i].h - pc), abs(d1[i].l - pc)))
        }
        return tr.sum() / 14
    }

    /** Live: the asset's table for [horizon] and its daily bars cached on this phone. */
    fun get(asset: String?, horizon: String, price: Double?, down: Double, up: Double): Outcome3? {
        if (asset == null || price == null || (horizon != "WEEK" && horizon != "MONTH")) return null
        return try {
            val (table, d1) = LocalDecision.daysInputs(asset, horizon) ?: return null
            read(table, price, down, up, atr14(d1) ?: return null)
        } catch (e: Exception) { null }
    }
}
