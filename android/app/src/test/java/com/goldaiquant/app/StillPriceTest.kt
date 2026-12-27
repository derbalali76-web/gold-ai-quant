package com.goldaiquant.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class StillPriceTest {
    private val now = Instant.parse("2026-12-27T10:48:00Z")

    /** Made-up gold that does not move at all for the last [still] hours. */
    private fun decision(still: Long): Decision {
        val stop = now.epochSecond - still * 3600; val r = java.util.Random(7)
        fun walk(step: Long, n: Int, size: Double): List<LocalEngine.Bar> { val end = now.epochSecond / step * step; var c = 3600.0
            return List(n) { k -> val t = end - (n - k) * step; val o = c
                if (t >= stop) LocalEngine.Bar(t, o, o, o, o) else { c += size * r.nextGaussian() - (c - 3600) * 0.01; LocalEngine.Bar(t, o, maxOf(o, c) + size * 0.5, minOf(o, c) - size * 0.5, c) } } }
        val f = mapOf("M15" to walk(900, 900, 4.0), "M30" to walk(1800, 900, 5.5), "H1" to walk(3600, 900, 8.0), "H4" to walk(14400, 500, 16.0))
        return DecisionParser.parse(LocalDecision.build("XAU", f, walk(86400, 500, 38.0), null, now, gold = true, marketClosed = true).toString()) }

    /** A weekend, a long holiday, and a whole week without one cent of movement. */
    @Test fun aPriceThatStandsStillIsStillAnalysed() { for (h in listOf(0L, 5L, 37L, 72L, 168L)) { val d = decision(h); assertTrue("$h h", d.levels != null); assertTrue("$h h", d.quote!!.isFinite()) } }

    @Test fun noMoveIsNoTrend() { val flat = List(300) { LocalEngine.Bar(it * 3600L, 3640.0, 3640.0, 3640.0, 3640.0) }; assertEquals(0.0, LocalEngine.tfScore(flat), 0.0) }
}
