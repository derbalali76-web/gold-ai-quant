package com.goldaiquant.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChartPhotoTest {
    private val body = """{"ok":true,"clarity":"good","asset":"XAU","frame":null,"trend":"SIDE","price":3612,
        "supports":[{"low":3598,"high":3604}],"resistances":[{"low":3630,"high":3636},{"low":5,"high":1}],"meaning":"m","left":2,"limit":3}"""

    @Test fun parsesAReading() {
        val a = ChartPhoto.parse(200, body)
        val r = a.reading!!
        assertEquals(2, a.left); assertEquals("XAU", r.asset); assertNull(r.frame)
        assertEquals(1, r.resistances.size); assertEquals(3598.0, r.supports[0].low, 0.0)
    }

    @Test fun invitationReadingsCountAfterTheDay() {
        val q = ChartPhoto.parse(200, """{"ok":false,"why":"LIMIT","left":0,"limit":1,"bonus":5}""").quota!!
        assertTrue(q.any); assertEquals(5, q.bonus)
        assertTrue(!ChartPhoto.Quota(0, 1, 0).any)
    }

    @Test fun saysWhyThereIsNoReading() {
        assertEquals("LIMIT", ChartPhoto.parse(200, """{"ok":false,"why":"LIMIT","left":0,"limit":3}""").why)
        assertEquals("SIGN_IN", ChartPhoto.parse(401, "").why)
        assertEquals("PHONE", ChartPhoto.parse(403, "{}").why)
        assertEquals("OFF", ChartPhoto.parse(404, "{}").why)
        assertEquals("FAILED", ChartPhoto.parse(502, "<html>").why)
    }

    private val ours = ZoneMap.Map(listOf(ZoneMap.Zone(3660.0, 3664.0, false, listOf("HOURS"), 1)), null,
        listOf(ZoneMap.Zone(3600.0, 3606.0, true, listOf("HOURS"), 1)))

    @Test fun comparesOnlyWhatIsComparable() {
        val r = ChartPhoto.parse(200, body).reading!!
        assertEquals(ChartPhoto.Compare.Zones(ChartPhoto.Match.NEAR, ChartPhoto.Match.FAR), ChartPhoto.compare(r, "XAU", 3611.0, ours))
        assertEquals(ChartPhoto.Compare.Other("XAU"), ChartPhoto.compare(r, "BTC", 88000.0, ours))
        assertTrue(ChartPhoto.compare(r, "XAU", 3900.0, ours) is ChartPhoto.Compare.OldPicture)
        assertNull(ChartPhoto.compare(r.copy(asset = null), "BTC", 88000.0, ours))
        assertNull(ChartPhoto.compare(r, "XAU", null, ours))
    }
}
