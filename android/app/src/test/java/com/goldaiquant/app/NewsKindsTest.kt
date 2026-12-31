package com.goldaiquant.app

import com.goldaiquant.app.NewsAlerts.Kind
import org.junit.Assert.*
import org.junit.Test

/** 2026-12-31: the Fed minutes of 30 December passed without a word because their name was not on the list. */
class NewsKindsTest {
    private fun e(t: String, at: String, impact: String = "High") = """{"title":"$t","country":"USD","date":"$at","impact":"$impact","forecast":"","previous":""}"""
    private fun kinds(vararg s: String) = NewsAlerts.groups(NewsAlerts.parse(s.joinToString(",", "[", "]"))).map { it.kind }
    private val at = "2026-12-30T14:00:00-05:00"

    @Test fun everyHighUsReleaseHasANotice() {
        assertEquals(listOf(Kind.MINUTES), kinds(e("FOMC Meeting Minutes", at))); assertEquals(listOf(Kind.OTHER), kinds(e("CB Consumer Confidence", at)))
        assertEquals(listOf(Kind.TALK), kinds(e("Fed Chair Speaks", at))); assertEquals(listOf(Kind.OTHER), kinds(e("President Speaks", at))); assertEquals(listOf(Kind.ADP), kinds(e("ADP Non-Farm Employment Change", at)))
        assertEquals(listOf(Kind.NFP), kinds(e("Non-Farm Employment Change", at))); assertTrue(kinds(e("Wholesale Inventories", at, "Low")).isEmpty())
    }
    @Test fun aDecisionIsOneNotice() = assertEquals(listOf(Kind.FED),
        kinds(e("Federal Funds Rate", at), e("FOMC Statement", at), e("FOMC Economic Projections", at), e("FOMC Press Conference", "2026-12-30T14:30:00-05:00")))

    @Test fun theTopicsOfAPhone() {
        assertEquals(setOf("aq-news"), Topics.wanted(true, false, setOf("XAU"), emptySet()))
        assertEquals(setOf("aq-news", "aq-w15g"), Topics.wanted(true, true, setOf("XAU"), emptySet()))
        assertEquals(setOf("aq-w15"), Topics.wanted(false, true, setOf("XAU", "BTC"), emptySet()))
        assertEquals(setOf("aq-news", "aq-w60"), Topics.wanted(true, false, emptySet(), setOf("SOL")))
        assertTrue(Topics.wanted(false, false, setOf("XAU"), emptySet()).isEmpty())
    }
}
