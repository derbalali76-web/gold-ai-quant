package com.goldaiquant.app

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

/** The phone computes what the server computes (fixtures: backend/tools/engine_fixtures.py). */
class LocalEngineParityTest {
    private fun load(name: String) = JSONObject(javaClass.classLoader!!.getResource("fixtures/engine_$name.json")!!.readText())

    private fun bars(a: JSONArray) = (0 until a.length()).map { i ->
        val r = a.getJSONArray(i)
        LocalEngine.Bar(r.getLong(0), r.getDouble(1), r.getDouble(2), r.getDouble(3), r.getDouble(4), r.getDouble(5), r.getDouble(6))
    }

    private fun check(name: String) {
        val o = load(name)
        val b = o.getJSONObject("bars")
        val frames = listOf("M15", "M30", "H1", "H4").associateWith { bars(b.getJSONArray(it)) }
        val e = o.getJSONObject("expect")
        val lv = LocalEngine.levels(frames, o.getLong("as_of"), o.getDouble("price"))!!
        assertEquals("$name atr", e.getDouble("atr_h1"), lv.atrH1, 0.0)
        for ((key, got) in listOf("supports" to lv.supports, "resistances" to lv.resistances)) {
            val want = e.getJSONArray(key)
            assertEquals("$name $key count", want.length(), got.size)
            for (i in got.indices) {
                val w = want.getJSONObject(i); val g = got[i]
                val tag = "$name $key[$i]"
                assertEquals("$tag price", w.getDouble("price"), g.price, 0.0)
                assertEquals("$tag low", w.getDouble("zone_low"), g.zoneLow, 0.0)
                assertEquals("$tag high", w.getDouble("zone_high"), g.zoneHigh, 0.0)
                assertEquals("$tag tests", w.getInt("tests"), g.tests)
                assertEquals("$tag tfs", (0 until w.getJSONArray("timeframes").length()).map { w.getJSONArray("timeframes").getString(it) }, g.timeframes)
                assertEquals("$tag flip", w.getBoolean("role_flip"), g.roleFlip)
                assertEquals("$tag broken", w.getBoolean("broken_recently"), g.brokenRecently)
                assertEquals("$tag dist", w.getDouble("distance_atr"), g.distanceAtr, 0.0)
            }
        }
        val t = LocalEngine.trend(frames)
        val wt = e.getJSONObject("trend")
        assertEquals("$name trend", wt.getString("direction"), t.direction)
        assertEquals("$name strength", wt.getInt("strength"), t.strength)
        assertEquals("$name agreement", wt.getDouble("agreement"), t.agreement, 0.0)
        val tf = e.getJSONObject("trend_tf")
        for (k in tf.keys()) assertEquals("$name tf $k", tf.getString(k), t.perTf[k])
        assertEquals("$name buyers", e.getDouble("buy_pressure_4h"), LocalEngine.buyPressure4h(frames.getValue("H1"))!!, 0.0)
        // WEEK / MONTH cards from the daily bars
        val cards = LocalEngine.cards(bars(o.getJSONArray("daily")), o.getLong("as_of"))!!
        val want = o.getJSONArray("cards")
        assertEquals(want.length(), cards.size)
        for (i in cards.indices) {
            val w = want.getJSONObject(i); val c = cards[i]
            val tag = "$name ${c.horizon}"
            assertEquals(tag, w.getString("horizon"), c.horizon)
            assertEquals("$tag tilt", w.getInt("tilt"), c.tilt)
            val wt2 = w.getJSONObject("trend")
            assertEquals("$tag trend", wt2.getString("direction"), c.trend.direction)
            assertEquals("$tag strength", wt2.getInt("strength"), c.trend.strength)
            assertEquals("$tag agreement", wt2.getDouble("agreement"), c.trend.agreement, 0.0)
            val wtf = w.getJSONObject("trend_tf")
            for (k in wtf.keys()) assertEquals("$tag tf $k", wtf.getString(k), c.trend.perTf[k])
            for ((key, got) in listOf("supports" to c.supports, "resistances" to c.resistances)) {
                val ws = w.getJSONArray(key)
                assertEquals("$tag $key count", ws.length(), got.size)
                for (j in got.indices) {
                    val x = ws.getJSONObject(j); val g = got[j]
                    assertEquals("$tag $key[$j] price", x.getDouble("price"), g.price, 0.0)
                    assertEquals("$tag $key[$j] low", x.getDouble("zone_low"), g.zoneLow, 0.0)
                    assertEquals("$tag $key[$j] high", x.getDouble("zone_high"), g.zoneHigh, 0.0)
                    assertEquals("$tag $key[$j] tests", x.getInt("tests"), g.tests)
                    assertEquals("$tag $key[$j] dist", x.getDouble("distance_atr"), g.distanceAtr, 0.0)
                }
            }
        }
    }

    /** The on-phone decision parses with the app's own strict parser and carries the engine's numbers. */
    @Test fun decisionInServerFormat() {
        for (name in listOf("sol", "doge")) {
            val o = load(name)
            val b = o.getJSONObject("bars")
            val frames = listOf("M15", "M30", "H1", "H4").associateWith { bars(b.getJSONArray(it)) }
            val now = java.time.Instant.ofEpochSecond(o.getLong("as_of"))
            val raw = LocalDecision.build(if (name == "sol") "SOL" else "DOGE", frames, bars(o.getJSONArray("daily")),
                o.getDouble("price"), now).toString()
            val d = DecisionParser.parse(raw)
            val e = o.getJSONObject("expect")
            assertEquals(Action.WAIT, d.action)
            assertEquals(e.getJSONArray("supports").length(), d.levels!!.supports.size)
            if (d.levels!!.supports.isNotEmpty())
                assertEquals(e.getJSONArray("supports").getJSONObject(0).getDouble("price"), d.levels!!.supports[0].price, 0.0)
            assertEquals(e.getDouble("atr_h1"), d.levels!!.atrH1!!, 0.0)
            assertEquals(e.getJSONObject("trend").getString("direction"), d.trend!!.direction)
            assertEquals(listOf("HOURS", "WEEK", "MONTH"), d.outlooks.map { it.horizon })
            assertEquals(e.getDouble("buy_pressure_4h"), d.buyPressure4h!!, 0.0)
            assertEquals(if (name == "sol") "SOL/USD" else "DOGE/USD", d.instrument)
        }
    }

    /** Volatility regime and each horizon's entry checklist, as the server computes them. */
    @Test fun regimeAndChecklist() {
        for (name in listOf("sol", "doge", "gold")) {
            val o = load(name)
            val cases = o.getJSONArray("regime_cases")
            for (i in 0 until cases.length()) {
                val c = cases.getJSONObject(i)
                assertEquals("$name regime case $i", c.getString("vol_regime"), LocalEngine.volRegime(bars(c.getJSONArray("bars"))))
            }
            if (name == "gold") continue  // checklist through the coin decision builder
            val b = o.getJSONObject("bars")
            val frames = listOf("M15", "M30", "H1", "H4").associateWith { bars(b.getJSONArray(it)) }
            val d = DecisionParser.parse(LocalDecision.build(if (name == "sol") "SOL" else "DOGE", frames,
                bars(o.getJSONArray("daily")), o.getDouble("price"), java.time.Instant.ofEpochSecond(o.getLong("as_of"))).toString())
            val want = o.getJSONObject("checklist")
            for (out in d.outlooks) {
                val w = want.getJSONArray(out.horizon)
                assertEquals("$name ${out.horizon} checks", w.length(), out.checklist.size)
                for (j in 0 until w.length()) {
                    val x = w.getJSONObject(j); val g = out.checklist[j]
                    val tag = "$name ${out.horizon} ${x.getString("code")}"
                    assertEquals(tag, x.getString("code"), g.code)
                    assertEquals("$tag ok", if (x.isNull("ok")) null else x.getBoolean("ok"), g.ok)
                    assertEquals("$tag args", (0 until x.getJSONArray("args").length()).map { x.getJSONArray("args").getString(it) }, g.args)
                    assertEquals("$tag state", if (x.isNull("state")) null else x.getString("state"), g.state)
                }
                assertEquals("WAIT", out.plan!!.setup)
            }
        }
    }

    /** Level strength with the exported model (both the heuristic path and a validated logistic model). */
    @Test fun strength() {
        for (name in listOf("sol", "doge", "gold")) {
            val o = load(name)
            val b = o.getJSONObject("bars")
            val frames = listOf("M15", "M30", "H1", "H4").associateWith { bars(b.getJSONArray(it)) }
            for (v in listOf("", "_v")) {
                val m = LocalDecision.strengthModel(o.getJSONObject("strength_model$v"))!!
                val lv = LocalEngine.levels(frames, o.getLong("as_of"), o.getDouble("price"), model = m)!!
                val want = o.getJSONObject("strength_levels$v")
                for ((key, got) in listOf("supports" to lv.supports, "resistances" to lv.resistances)) {
                    val w = want.getJSONArray(key)
                    assertEquals("$name$v $key", w.length(), got.size)
                    for (i in got.indices) {
                        val x = w.getJSONObject(i); val tag = "$name$v $key[$i]"
                        assertEquals("$tag price", x.getDouble("price"), got[i].price, 0.0)
                        assertEquals("$tag strength", if (x.isNull("strength")) null else x.getInt("strength"), got[i].strength)
                        assertEquals("$tag label", x.getString("strength_label_ar"), got[i].label)
                        assertEquals("$tag hold", if (x.isNull("hold_probability")) null else x.getDouble("hold_probability"), got[i].holdP)
                    }
                }
            }
        }
    }

    /** 80 % price ranges with the published range-model parameters. */
    @Test fun ranges() {
        for (name in listOf("sol", "doge", "gold")) {
            val o = load(name)
            val h1 = bars(o.getJSONObject("bars").getJSONArray("H1"))
            val rs = o.getJSONArray("ranges")
            for (i in 0 until rs.length()) {
                val r = rs.getJSONObject(i)
                val got = LocalDecision.rangeOf(r.getJSONObject("params"), h1)
                if (r.isNull("expect")) { assertEquals(null, got); continue }
                val w = r.getJSONObject("expect"); val tag = "$name ${w.getString("horizon")}"
                assertEquals("$tag bars", w.getInt("bars"), got!!.bars)
                assertEquals("$tag close", w.getDouble("close_at_issue"), got.closeAtIssue, 0.0)
                assertEquals("$tag low", w.getDouble("low"), got.low, 1e-9 * got.low)
                assertEquals("$tag high", w.getDouble("high"), got.high, 1e-9 * got.high)
                assertEquals("$tag issued", java.time.OffsetDateTime.parse(w.getString("issued_at").replace(" ", "T")).toEpochSecond(), got.issuedAt)
            }
        }
    }

    @Test fun cacheMergeKeepsNewestCopyAndLast1000() {
        val old = (0 until 1000).map { LocalEngine.Bar(it * 60L, 1.0, 1.0, 1.0, 1.0) }
        val new = listOf(LocalEngine.Bar(999 * 60L, 2.0, 2.0, 2.0, 2.0), LocalEngine.Bar(1000 * 60L, 3.0, 3.0, 3.0, 3.0))
        val m = LocalDecision.merge(old, new)
        assertEquals(1000, m.size)
        assertEquals(60L, m.first().t)
        assertEquals(2.0, m[998].c, 0.0); assertEquals(3.0, m.last().c, 0.0)
    }

    @Test fun klinesKeepOnlyClosedBars() {
        val body = "[[1700000000000,\"1.0\",\"2.0\",\"0.5\",\"1.5\",\"10\",0,\"0\",0,\"4\",\"0\",\"0\"]," +
            "[1700003600000,\"1.5\",\"2.5\",\"1.0\",\"2.0\",\"12\",0,\"0\",0,\"6\",\"0\",\"0\"]]"
        val b = LocalDecision.parseKlines(body, 3600, 1700003600 + 1800)
        assertEquals(1, b.size)
        assertEquals(1.5, b[0].c, 0.0); assertEquals(4.0, b[0].tbv, 0.0)
    }

    @Test fun sol() = check("sol")
    @Test fun doge() = check("doge")
    @Test fun gold() = check("gold")
}
