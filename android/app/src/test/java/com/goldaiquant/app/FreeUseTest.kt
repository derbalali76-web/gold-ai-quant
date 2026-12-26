package com.goldaiquant.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class FreeUseTest {
    private fun st(start: String, ends: String, left: Int, launched: Boolean = true) =
        Account.Status("trial", left, ends, null, null, 0, null, trialStart = start, launched = launched)

    @Test fun launchMonthsAndOrdinaryTrial() {
        val a = st("2026-12-24T12:00:00Z", "2027-04-30T23:59:59Z", 29)
        assertTrue(a.launchFree); assertTrue(FreeUse.remind(a)); assertFalse(FreeUse.remind(a.copy(trialDaysLeft = 31)))
        val b = st("2027-05-02T00:00:00Z", "2027-06-01T00:00:00Z", 30)
        assertFalse(b.launchFree); assertFalse(FreeUse.remind(b))
        assertTrue(st("2026-12-24T12:00:00Z", "2027-03-26T00:00:00Z", 90, false).launchFree)
        assertFalse(FreeUse.remind(st("2026-12-24T12:00:00Z", "2027-03-26T00:00:00Z", 20, false)))
    }

    @Test fun theDayIsTheServersDay() {
        assertEquals("April 30", FreeUse.day("2027-04-30T23:59:59Z", Locale.ENGLISH))
        assertEquals("30 avril", FreeUse.day("2027-04-30", Locale.FRENCH))
        assertNull(FreeUse.day("x", Locale.ENGLISH)); assertNull(FreeUse.day(null, Locale.ENGLISH))
    }
}
