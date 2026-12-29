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
        // 2026-12-27 (owner screenshot «اذا كسر 3639 الهدف التالي 3639؟»): the next zone is one the reader can tell from the broken one
        val upNext get() = upTrigger?.let { t -> above.drop(1).firstOrNull { it.low >= t.high + clear(t.high) } }
        val downTrigger get() = below.firstOrNull()
        val downNext get() = downTrigger?.let { t -> below.drop(1).firstOrNull { it.high <= t.low - clear(t.low) } }
    }

    /** Enough to print as another number (whole dollars from 1000 up, else the decimals of the price). */
    internal fun clear(p: Double) = if (p >= 1000) 1.5 else 1.5 / Math.pow(10.0, Assets.decimals(p).toDouble())

    /** The hourly move the zones are measured with. While gold is closed its flat candles shrink the measure from about 11 $
     *  to under 1 $, and one level became three zones: for gold it is never under 0.2 % of the price. */
    fun unit(gold: Boolean, atrH1: Double?, price: Double): Double? = if (gold) maxOf(atrH1 ?: 0.0, price * 0.002) else atrH1

    private val ORDER = listOf("HOURS", "WEEK", "MONTH")

    fun items(levels: kotlin.collections.Map<String, Levels?>): List<Item> = ORDER.flatMap { h ->
        val lv = levels[h] ?: return@flatMap emptyList()
        // 2026-12-21 (owner screenshot «ملخبط جدا»): the level PRICES only — the server's own zone edges can be very wide
        (lv.supports + lv.resistances).filter { it.price.isFinite() && it.price > 0 }.map { l ->
            Item(l.price, l.price, h, l.tests, (l.strength ?: 0) >= 70 || l.tests >= 5)
        }
    }

    /** Why a frame has no forecast while the map shows its levels (owner 2026-12-28: «لا مقاومة فوق السعر» with a resistance at
     *  3615–3618 on the same screen): a level nearer than the rule's smallest distance is not used. [res] / [sup] = the nearest
     *  zone of THIS frame that is missing from the forecast; [near] = it really is nearer than [gap] at the price of now. */
    data class TooNear(val res: Zone?, val sup: Zone?, val near: Boolean)

    fun above(z: Zone, price: Double) = maxOf(0.0, z.low - price)
    fun below(z: Zone, price: Double) = maxOf(0.0, price - z.high)

    /** The rule's smallest distance (ledger/ideas.py view_plan): 15 $ gold, 0.65 % coins; week / month half a daily move. */
    fun gap(gold: Boolean, horizon: String, price: Double, atrH1: Double?): Double? = when {
        horizon != "HOURS" -> atrH1?.takeIf { it > 0 }?.let { 0.5 * it * Math.sqrt(24.0) }
        gold -> 15.0
        else -> price * 0.0065
    }

    /** [edge] of the plan: HIGH = it found no resistance, LOW = no support, null = neither. Null = really nothing there. */
    fun tooNear(m: Map, horizon: String, price: Double, gap: Double, edge: String?): TooNear? {
        val r = m.above.firstOrNull { horizon in it.frames }; val s = m.below.firstOrNull { horizon in it.frames }
        val rn = r != null && above(r, price) < gap; val sn = s != null && below(s, price) < gap
        return when (edge) {
            "HIGH" -> r?.let { TooNear(it, null, rn) }
            "LOW" -> s?.let { TooNear(null, it, sn) }
            else -> if (rn || sn) TooNear(r.takeIf { rn }, s.takeIf { sn }, true) else null
        }
    }

    /** The zone of the plan is on the map too (owner 2026-12-29: «شراء عند 3593» while the nearest support shown was 3578). Zones it
     *  touches join it; it is the support of a falling forecast and the resistance of a rising one, also with the price inside. */
    fun withPlan(m: Map, low: Double, high: Double, support: Boolean, strength: String?, price: Double): Map {
        val all = (m.above + m.below).distinct()
        val (hit, rest) = all.partition { it.low <= high && it.high >= low }
        val lo = minOf(low, hit.minOfOrNull { it.low } ?: low); val hi = maxOf(high, hit.maxOfOrNull { it.high } ?: high)
        val z = Zone(lo, hi, if (hi < price) true else if (lo > price) false else null, ORDER.filter { f -> f == "HOURS" || hit.any { f in it.frames } },
            maxOf(hit.maxOfOrNull { it.strength } ?: 1, when (strength) { "STRONG" -> 3; "MEDIUM" -> 2; else -> 1 }))
        val zUp = z.support == false || (z.support == null && !support)
        val above = rest.filter { it in m.above } + (if (zUp) listOf(z) else emptyList())
        val below = rest.filter { it in m.below } + (if (zUp) emptyList() else listOf(z))
        return Map(above.sortedBy { it.low }, if (z.support == null) z else m.inside?.takeIf { it in rest }, below.sortedByDescending { it.high })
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
