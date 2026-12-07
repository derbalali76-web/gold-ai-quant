package com.goldaiquant.app

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

/** beginner-ideas-0.7: same cases as backend/tests/test_v55_tested_chances.py. */
class TestedChancesTest {
    private val hist = JSONObject("""{"outcome3":{"cells":{
        "1.0|1.5":[0.3,0.5,0.2,900,0.3,0.5,0.2,180,true],
        "2.0|1.5":[0.2,0.6,0.2,900,0.2,0.6,0.2,180,false]}}}""")
    private val sup = SimpleAdvice.Sup(99.5, 99.0, 100.0, true)
    private val idea = SimpleAdvice.Idea(SimpleAdvice.Kind.WAIT_DIP, 100.0, 101.5, 99.0, null, null, sup, 0.8, 0.6, 0.3)

    @Test fun usableCellReplacesBounce() {
        val o = TestedChances.apply(idea, 103.0, 1.0, null, hist, emptyList())
        assertEquals(0.5, o.pBounce!!, 0.0); assertEquals(0.3, o.pBreak!!, 0.0); assertEquals(0.8, o.pReach!!, 0.0)
    }

    @Test fun unusableCellKeepsTheOldNumbers() {
        val o = TestedChances.apply(idea.copy(invalid = 98.0), 103.0, 1.0, null, hist, emptyList())
        assertEquals(0.6, o.pBounce!!, 0.0); assertEquals(0.3, o.pBreak!!, 0.0)
    }

    @Test fun gridReading() {
        val t = hist.getJSONObject("outcome3")
        assertEquals(0.5, DaysOutcome.cell(t, 1.2, 1.4)!![1], 0.0)
        assertEquals(null, DaysOutcome.cell(t, 1.3, 1.5))
    }
}
