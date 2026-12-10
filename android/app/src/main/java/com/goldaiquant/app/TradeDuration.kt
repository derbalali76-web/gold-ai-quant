package com.goldaiquant.app

/**
 * How long a buy at a support takes to reach its profit (owner 2026-12-10: «اضافة مدة تنفيذ الصفقة حتى يكون التطبيق
 * صادقا ويعلم المتداول ان ليس بمجرد شراءه يرتد السعر» — as percentages). research/support_strength (XAU BTC ETH SOL,
 * 2024-12 → 2026-12, no stop): share of buys at a support that reached +0.65 % (gold +15 $) within 6 h / 1 d / 3 d /
 * 30 d, the share still open after 30 days and their median loss then.
 */
object TradeDuration {
    data class Row(val h6: Int, val d1: Int, val d3: Int, val d30: Int, val stuck: Int, val stuckLoss: Int)

    private val T = mapOf(
        "STRONG" to Row(58, 77, 86, 94, 6, 22),
        "MEDIUM" to Row(64, 81, 89, 95, 5, 22),
        "WEAK" to Row(67, 83, 90, 96, 4, 19),
    )

    fun of(strength: String?): Row = T[strength] ?: T.getValue("STRONG")

    /** For an open trade: the share of trades like it that had already won by now (null before 6 h). */
    fun doneBy(strength: String?, hoursOpen: Double): Int? {
        val r = of(strength)
        return when {
            hoursOpen >= 720 -> r.d30; hoursOpen >= 72 -> r.d3; hoursOpen >= 24 -> r.d1; hoursOpen >= 6 -> r.h6; else -> null
        }
    }
}
