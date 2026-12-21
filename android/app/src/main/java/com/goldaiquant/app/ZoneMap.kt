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
    /** [inside] (if any) is also in [above] or [below], on the side of its middle. */
    data class Map(val above: List<Zone>, val inside: Zone?, val below: List<Zone>) {
        /** what the price must break upwards / downwards, and the zone after it */
        val upTrigger get() = above.firstOrNull()
        val upNext get() = above.getOrNull(1)
        val downTrigger get() = below.firstOrNull()
        val downNext get() = below.getOrNull(1)
    }

    private val ORDER = listOf("HOURS", "WEEK", "MONTH")

    fun items(levels: kotlin.collections.Map<String, Levels?>): List<Item> = ORDER.flatMap { h ->
        val lv = levels[h] ?: return@flatMap emptyList()
        // 2026-12-21 (owner screenshot «ملخبط جدا»): the level PRICES only — the server's own zone edges can be very wide
        (lv.supports + lv.resistances).filter { it.price.isFinite() && it.price > 0 }.map { l ->
            Item(l.price, l.price, h, l.tests, (l.strength ?: 0) >= 70 || l.tests >= 5)
        }
    }

    /** [unit] = the usual hourly move (ATR H1); without it 0.2 % of the price. Zones never overlap: levels closer than
     *  0.6 of an hourly move join (a zone spans at most 1.2), each zone gets 0.15 of a move around its levels. */
    fun build(items: List<Item>, price: Double, unit: Double?): Map {
        val u = unit?.takeIf { it > 0 } ?: (price * 0.002)
        val hw = u * 0.15
        val tol = u * 0.6
        val maxSpan = u * 1.2
        val pts = items.sortedBy { it.low }
        val groups = mutableListOf<MutableList<Item>>()
        for (i in pts) {
            val g = groups.lastOrNull()
            if (g != null && i.low - g.last().low <= tol && i.low - g.first().low <= maxSpan) g += i else groups += mutableListOf(i)
        }
        val zones = groups.map { g ->
            val lo = g.first().low - hw; val hi = g.last().low + hw
            val frames = ORDER.filter { f -> g.any { it.frame == f } }
            val tests = g.sumOf { it.tests }
            val s = (frames.size + (if (g.any { it.strong }) 1 else 0) + (if (tests >= 8) 1 else 0)).coerceIn(1, 4)
            Zone(lo, hi, if (hi < price) true else if (lo > price) false else null, frames, s)
        }
        // the price inside a zone: it is the obstacle on the side of its middle (under the middle → a resistance above)
        val inside = zones.firstOrNull { it.support == null }
        val above = zones.filter { it.support == false || (it === inside && price < it.mid) }.sortedBy { it.low }
        val below = zones.filter { it.support == true || (it === inside && price >= it.mid) }.sortedByDescending { it.high }
        return Map(above, inside, below)
    }
}
