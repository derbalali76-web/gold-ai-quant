package com.goldaiquant.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** «مدارس التحليل»: every school reads any market without breaking, looks only back, and the past test is fair to chance. */
class SchoolsTest {
    /** A market made of pure chance ([pull] = 0) or one that keeps going the way it goes. */
    private fun market(n: Int, seed: Long, pull: Double = 0.0): Schools.Bars {
        val r = java.util.Random(seed); var p = 1000.0; var m = 0.0; val q = Array(4) { DoubleArray(n) }
        for (i in 0 until n) { q[0][i] = p; var x = p; var y = p; m = 0.97 * m + 0.24 * r.nextGaussian()
            repeat(20) { p *= Math.exp(0.001 * r.nextGaussian() + 0.001 * pull * m); x = maxOf(x, p); y = minOf(y, p) }
            q[1][i] = x; q[2][i] = y; q[3][i] = p }
        return Schools.Bars(LongArray(n) { 1_700_000_000L / 3600 * 3600 + it * 3600L }, q[0], q[1], q[2], q[3], DoubleArray(n) { 1.0 + it % 7 })
    }

    @Test fun everySchoolReadsAnyMarket() {
        for (s in 1L..6L) { val all = market(900, s)
            for (end in listOf(60, 75, 130, 300, 512, 900)) for (f in SchoolStore.FRAMES) { val b = all.slice(maxOf(0, end - 300), end)
                val rs = Schools.Id.entries.map { Schools.read(it, b, f) }
                for (r in rs) { assertTrue(r.say.isNotEmpty()); assertTrue(r.vote in -1..1); if (!r.seen) assertEquals(0, r.vote)
                    for (d in r.draws) assertTrue(d.bars.all { it in 0 until b.n })
                    for (l in r.levels) assertTrue(l.lo <= l.hi) }
                val m = Schools.merge(rs, b); assertTrue(m.up + m.down <= m.fams.size)
                m.support?.let { assertTrue(it.hi < b.c.last() && it.schools.size >= 2) }; m.resistance?.let { assertTrue(it.lo > b.c.last() && it.schools.size >= 2) } } }
        assertFalse(Schools.read(Schools.Id.CLASSIC, market(20, 1), "H1").seen)
    }

    @Test fun extremeNumbersDoNotBreakASchool() {
        val b = market(300, 9)
        for ((id, ps) in Schools.PARAMS) { Schools.read(id, b, "H1", ps.associate { it.key to it.min }); Schools.read(id, b, "H1", ps.associate { it.key to it.max * 9 })
            assertEquals(ps.first().max, Schools.params(id, mapOf(ps.first().key to 1e9)).getValue(ps.first().key), 0.0) }
    }

    @Test fun groupsHaveOneVoiceEach() {
        val b = market(300, 3); fun r(id: Schools.Id, v: Int) = Schools.Result(id, v, true, emptyList(), null, emptyList(), emptyList())
        val m = Schools.merge(listOf(r(Schools.Id.MA, 1), r(Schools.Id.ICHIMOKU, 1), r(Schools.Id.HEIKIN, 1), r(Schools.Id.FLOW, -1)), b)
        assertEquals(1, m.up); assertEquals(1, m.down); assertEquals(0, m.lean); assertEquals(listOf(R.string.sch_g_vol_up), m.notes.map { it.id })
        assertEquals(0, Schools.groupVote(listOf(1, -1, 0))); assertEquals(1, Schools.groupVote(listOf(1, 1, -1))); assertEquals(0, Schools.groupVote(listOf(1, 0, 0, 0, 0))); assertEquals(0, Schools.groupVote(emptyList()))
    }

    @Test fun elliottKeepsItsThreeRules() {
        assertTrue(MoreSchools.impulse(listOf(0.0, 10.0, 4.0, 22.0, 13.0, 27.0))); assertTrue(MoreSchools.impulse(listOf(0.0, -10.0, -4.0, -22.0, -13.0, -27.0)))
        assertFalse(MoreSchools.impulse(listOf(0.0, 10.0, -1.0, 22.0, 13.0, 27.0)))   // 2 passes the start
        assertFalse(MoreSchools.impulse(listOf(0.0, 10.0, 4.0, 22.0, 9.0, 27.0)))     // 4 enters 1
        assertFalse(MoreSchools.impulse(listOf(0.0, 14.0, 6.0, 18.0, 15.0, 30.0)))    // 3 is the shortest
    }

    @Test fun aRhythmIsFound() {
        val c = DoubleArray(300) { 1000 + 20 * Math.sin(it * 2 * Math.PI / 30) }; val b = Schools.Bars(LongArray(300) { it * 3600L }, c, DoubleArray(300) { c[it] + 1 }, DoubleArray(300) { c[it] - 1 }, c, null)
        assertTrue(MoreSchools.rhythm(b).first in 29..31); assertTrue(Schools.read(Schools.Id.CYCLES, b).seen); assertEquals(0, Schools.read(Schools.Id.CYCLES, b).vote)
    }

    @Test fun twoHighsMakeADoubleTopOnlyAfterTheNeckBreaks() {
        fun path(vararg p: Double): Schools.Bars { val c = ArrayList<Double>(); for (k in 1 until p.size) for (j in 1..12) c += p[k - 1] + (p[k] - p[k - 1]) * j / 12
            val n = c.size; return Schools.Bars(LongArray(n) { it * 3600L }, DoubleArray(n) { if (it == 0) c[0] else c[it - 1] }, DoubleArray(n) { maxOf(c[it], if (it == 0) c[0] else c[it - 1]) + 0.2 },
                DoubleArray(n) { minOf(c[it], if (it == 0) c[0] else c[it - 1]) - 0.2 }, c.toDoubleArray(), null) }
        val a = Schools.read(Schools.Id.PATTERNS, path(100.0, 90.0, 95.0, 110.0, 100.0, 110.0, 103.0), "H1"); assertEquals(R.string.sch_pt_dt, a.say[0].id); assertEquals(0, a.vote)
        val z = Schools.read(Schools.Id.PATTERNS, path(100.0, 90.0, 95.0, 110.0, 100.0, 110.0, 97.0), "H1"); assertEquals(R.string.sch_pt_dt, z.say[0].id); assertEquals(-1, z.vote)
    }

    @Test fun thePastTestIsFairToChanceAndSeesARealEdge() {
        var better = 0; var worse = 0; var sum = 0.0; var k = 0
        for (s in 1L..12L) { val b = market(4000, s); for (id in listOf(Schools.Id.CLASSIC, Schools.Id.FIB, Schools.Id.PIVOT, Schools.Id.MA, Schools.Id.BOLLINGER)) {
            val r = SchoolTest.run(id, b, "H1"); sum += r.z; k++; if (r.verdict == SchoolTest.Verdict.BETTER) better++; if (r.verdict == SchoolTest.Verdict.WORSE) worse++ } }
        assertTrue("better $better worse $worse", better + worse <= 2); assertTrue("mean z ${sum / k}", Math.abs(sum / k) < 0.5)
        val found = (1L..8L).count { SchoolTest.run(Schools.Id.MA, market(5000, it, 0.6), "H1").z > 1.5 }
        assertTrue("found $found", found >= 5)
        assertEquals(SchoolTest.Verdict.FEW, SchoolTest.run(Schools.Id.CLASSIC, market(300, 1), "H1").verdict)
    }

    @Test fun myMixSurvivesUnknownNames() = assertEquals(listOf(Schools.Id.SMC, Schools.Id.FIB), SchoolStore.parseMine("SMC,FIB,SMC,OLD"))
}
