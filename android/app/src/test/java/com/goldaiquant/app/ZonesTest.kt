package com.goldaiquant.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** push.zone_update now on the phone (2026-12-05: the server only wakes the phone). */
class ZonesTest {
    private val d = DecisionParser.parse(javaClass.classLoader!!.getResource("fixtures/wait_demo.json")!!.readText())

    @Test fun insideSupportZoneGivesNextSupportAndNearestResistance() {
        val lv = d.levels!!
        val s1 = lv.supports.maxByOrNull { it.price }!!
        val inside = d.copy(quote = (s1.zoneLow + s1.zoneHigh) / 2)
        val z = Zones.update(inside)
        if (lv.supports.size < 2 || lv.resistances.isEmpty()) { assertNull(z); return }
        z!!
        assertEquals(true, z.support); assertEquals(s1.name, z.name)
        assertEquals(lv.supports.sortedByDescending { it.price }[1].price, z.next, 0.0)
        assertEquals(lv.resistances.minByOrNull { it.price }!!.price, z.other, 0.0)
    }

    @Test fun outsideAnyZoneIsNull() {
        val lv = d.levels!!
        val gap = lv.supports.maxOf { it.zoneHigh } + 1e-6
        val r1 = lv.resistances.minOf { it.zoneLow }
        if (gap < r1) assertNull(Zones.update(d.copy(quote = (gap + r1) / 2)))
    }
}
