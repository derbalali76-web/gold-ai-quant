package com.goldaiquant.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset
import java.time.ZonedDateTime

/** owner 2026-12-24: exchange holidays close gold like the weekend; the reopening is the next open hour. */
class GoldHoursTest {
    private fun s(y: Int, m: Int, d: Int, h: Int, mi: Int = 0) = ZonedDateTime.of(y, m, d, h, mi, 0, 0, ZoneOffset.UTC).toEpochSecond()

    @Test fun christmasIsClosedAndReopensSunday() {
        assertFalse(GoldHours.closed(s(2026, 12, 24, 12)))          // Christmas Eve itself: open (early close is seen live)
        assertTrue(GoldHours.closed(s(2026, 12, 25, 10)))
        assertEquals(R.string.hol_christmas, GoldHours.holiday(s(2026, 12, 25, 10)))
        assertEquals(R.string.hol_christmas, GoldHours.holidayNear(s(2026, 12, 26, 15)))   // the Saturday after
        assertEquals(s(2026, 12, 27, 22), GoldHours.reopens(s(2026, 12, 25, 10)))
    }

    @Test fun ordinaryWeekendHasNoHoliday() {
        assertTrue(GoldHours.closed(s(2027, 1, 9, 12)))
        assertNull(GoldHours.holidayNear(s(2027, 1, 9, 12)))
        assertNull(GoldHours.reopens(s(2027, 1, 11, 12)))
    }

    @Test fun newYearAndGoodFriday2027() {
        assertTrue(GoldHours.closed(s(2027, 1, 1, 5)))
        assertTrue(GoldHours.closed(s(2027, 3, 26, 14)))
    }
}
