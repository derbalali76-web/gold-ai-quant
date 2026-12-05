package com.goldaiquant.app

/** push.zone_update (server, until 2026-12-05) on the phone: the price is inside a support / resistance zone of the
 *  hourly levels; what breaks it (the next level on the same side) and what holds it (the nearest on the other). */
object Zones {
    data class Z(val support: Boolean, val name: String, val low: Double, val high: Double, val next: Double, val other: Double)

    fun update(d: Decision): Z? {
        val lv = d.levels ?: return null
        val q = d.quote ?: return null
        val sup = lv.supports.sortedByDescending { it.price }
        val res = lv.resistances.sortedBy { it.price }
        for ((support, own, opp) in listOf(Triple(true, sup, res), Triple(false, res, sup))) {
            for ((i, l) in own.withIndex()) {
                if (l.zoneLow <= q && q <= l.zoneHigh) {
                    val nxt = own.getOrNull(i + 1)?.price
                    val other = opp.firstOrNull { if (support) it.price > q else it.price < q }?.price
                    if (nxt == null || other == null) return null
                    return Z(support, l.name, l.zoneLow, l.zoneHigh, nxt, other)
                }
            }
        }
        return null
    }
}
