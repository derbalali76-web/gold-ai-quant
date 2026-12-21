package com.goldaiquant.app

/** owner 2026-12-21 (mockup «نعم», «خريطة المناطق»): supports and resistances as price ZONES [low – high], merged across
 *  the hours, week and month levels (a week resistance just under an hours one is one zone, the first obstacle), with
 *  their strength (frames + tests) and their distance from the price. No fixed 15 USD filter: the nearest zone is shown
 *  however close; each trader reads the distance. Display only — the rules of «صفقاتنا» do not change. */
object ZoneMap {
    data class Item(val low: Double, val high: Double, val frame: String, val tests: Int, val strong: Boolean)
    /** support = true below the price, false above, null when the price is inside it. strength 1..4. */
    data class Zone(val low: Double, val high: Double, val support: Boolean?, val frames: List<String>, val strength: Int) {
        val mid get() = (low + high) / 2
    }
    data class Map(val above: List<Zone>, val inside: Zone?, val below: List<Zone>) {
        /** what the price must break upwards / downwards, and the zone after it */
        val upTrigger get() = inside ?: above.firstOrNull()
        val upNext get() = if (inside != null) above.firstOrNull() else above.getOrNull(1)
        val downTrigger get() = inside ?: below.firstOrNull()
        val downNext get() = if (inside != null) below.firstOrNull() else below.getOrNull(1)
    }

    private val ORDER = listOf("HOURS", "WEEK", "MONTH")

    fun items(levels: kotlin.collections.Map<String, Levels?>): List<Item> = ORDER.flatMap { h ->
        val lv = levels[h] ?: return@flatMap emptyList()
        (lv.supports + lv.resistances).filter { it.price.isFinite() && it.price > 0 }.map { l ->
            val lo = l.zoneLow.takeIf { it.isFinite() && it > 0 && it <= l.price } ?: l.price
            val hi = l.zoneHigh.takeIf { it.isFinite() && it >= l.price } ?: l.price
            Item(lo, hi, h, l.tests, (l.strength ?: 0) >= 70 || l.tests >= 5)
        }
    }

    /** [unit] = the usual hourly move (ATR H1); without it 0.2 % of the price. */
    fun build(items: List<Item>, price: Double, unit: Double?): Map {
        val u = unit?.takeIf { it > 0 } ?: (price * 0.002)
        val minW = u * 0.25          // a lone level still gets a small zone around it
        val tol = u * 0.75           // levels closer than ¾ of a usual hourly move are one zone
        val maxW = u * 2.0           // but a zone never grows wider than two hourly moves
        val its = items.map { i ->
            if (i.high - i.low >= minW) i else { val m = (i.low + i.high) / 2; i.copy(low = m - minW / 2, high = m + minW / 2) }
        }.sortedBy { it.low }
        val groups = mutableListOf<MutableList<Item>>()
        for (i in its) {
            val g = groups.lastOrNull()
            val gHigh = g?.maxOf { it.high }
            val gLow = g?.minOf { it.low }
            if (g != null && i.low - gHigh!! <= tol && maxOf(gHigh, i.high) - gLow!! <= maxW) g += i else groups += mutableListOf(i)
        }
        val zones = groups.map { g ->
            val lo = g.minOf { it.low }; val hi = g.maxOf { it.high }
            val frames = ORDER.filter { f -> g.any { it.frame == f } }
            val tests = g.sumOf { it.tests }
            val s = (frames.size + (if (g.any { it.strong }) 1 else 0) + (if (tests >= 8) 1 else 0)).coerceIn(1, 4)
            Zone(lo, hi, if (hi < price) true else if (lo > price) false else null, frames, s)
        }
        return Map(zones.filter { it.support == false }.sortedBy { it.low },
            zones.firstOrNull { it.support == null }, zones.filter { it.support == true }.sortedByDescending { it.high })
    }
}
