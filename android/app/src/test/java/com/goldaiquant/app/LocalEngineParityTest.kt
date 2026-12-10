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
        val tg = LocalEngine.trend(frames, LocalEngine.volRegime(frames.getValue("M15")))
        val wg = e.getJSONObject("trend_gold")
        assertEquals("$name gold trend", wg.getString("direction"), tg.direction)
        assertEquals("$name gold strength", wg.getInt("strength"), tg.strength)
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
                        val code = mapOf("قوي" to "STRONG", "متوسط" to "MEDIUM", "ضعيف" to "WEAK", "غير مُقيَّم" to "UNRATED")
                        assertEquals("$tag label", code[x.getString("strength_label_ar")], got[i].label)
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

    private fun same(path: String, w: Any?, g: Any?) {
        when {
            w is JSONObject -> {
                val go = g as JSONObject
                val keys = w.keys().asSequence().toSet() + go.keys().asSequence().toSet()
                for (k in keys) same("$path.$k", if (w.has(k)) w.get(k) else JSONObject.NULL, if (go.has(k)) go.get(k) else JSONObject.NULL)
            }
            w is JSONArray -> {
                val ga = g as JSONArray
                assertEquals("$path length", w.length(), ga.length())
                for (i in 0 until w.length()) same("$path[$i]", w.get(i), ga.get(i))
            }
            w is Number && g is Number -> assertEquals(path, w.toDouble(), g.toDouble(), 1e-9 * maxOf(1.0, kotlin.math.abs(w.toDouble())))
            else -> assertEquals(path, w.toString(), g.toString())
        }
    }

    /** Today's scenarios, the hour's level breaks and the three history statistics, as the server builds them. */
    @Test fun dailyBrief() {
        for (name in listOf("sol", "doge", "gold")) {
            val o = load(name)
            val e = o.getJSONObject("expect")
            fun lvs(a: JSONArray, pre: String) = (0 until a.length()).map {
                val z = a.getJSONObject(it); LocalDecision.Lv("$pre${it + 1}", z.getDouble("price"), z.getDouble("distance_atr")) }
            val sup = lvs(e.getJSONArray("supports"), "S"); val res = lvs(e.getJSONArray("resistances"), "R")
            val wk = o.getJSONArray("cards").getJSONObject(0)
            val (bs, br, src) = if (sup.isNotEmpty() || res.isNotEmpty()) Triple(sup, res, "H1_LEVELS")
                else Triple(lvs(wk.getJSONArray("supports"), "S"), lvs(wk.getJSONArray("resistances"), "R"), "DAILY_LEVELS")
            val h1 = bars(o.getJSONObject("bars").getJSONArray("H1"))
            val q = LocalEngine.px(o.getDouble("price"))
            val bias = e.getJSONObject("trend").getString("direction")
            val want = o.getJSONObject("brief")
            for ((k, tab) in listOf("none" to null, "table" to o.getJSONObject("history"), "forced" to o.getJSONObject("history_forced"))) {
                val got = LocalDecision.brief("2026-12-04", bias, q, bs, br, src, h1, sup + res, e.getDouble("atr_h1"), tab)
                val w = want.get(k)
                if (w == JSONObject.NULL) { assertEquals(null, got); continue }
                val wo = JSONObject((w as JSONObject).toString())
                // the server writes every optional field; the phone omits the absent ones
                for (f in listOf("first_touch", "outcome3")) if (wo.isNull(f)) wo.remove(f)
                val wev = wo.getJSONArray("events")
                for (i in 0 until wev.length()) {  // pydantic writes datetimes without a Z suffix
                    val ev = wev.getJSONObject(i)
                    ev.put("hour_utc", java.time.LocalDateTime.parse(ev.getString("hour_utc").removeSuffix("Z").substring(0, 19))
                        .toInstant(java.time.ZoneOffset.UTC).toString())
                }
                same("$name $k", wo, got!!)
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

    @Test fun twelveDataSeriesAndErrors() {
        val body = """{"meta":{"symbol":"XAU/USD"},"values":[
            {"datetime":"2026-12-05 06:15:00","open":"4200.1","high":"4201.0","low":"4199.0","close":"4200.5"},
            {"datetime":"2026-12-05 06:00:00","open":"4199.0","high":"4200.5","low":"4198.0","close":"4200.1"}],"status":"ok"}"""
        val now = java.time.LocalDateTime.parse("2026-12-05T06:20:00").toEpochSecond(java.time.ZoneOffset.UTC)
        val b = LocalDecision.parseTd(body, 900, now)
        assertEquals(1, b.size)  // 06:15 is still open at 06:20
        assertEquals(4200.1, b[0].c, 0.0)
        val d = LocalDecision.parseTd("""{"values":[{"datetime":"2026-12-03","open":"1","high":"2","low":"0.5","close":"1.5"}],"status":"ok"}""", 86_400, now)
        assertEquals(java.time.LocalDate.parse("2026-12-03").atStartOfDay(java.time.ZoneOffset.UTC).toEpochSecond(), d[0].t)
        try { LocalDecision.parseTd("""{"code":401,"message":"bad key","status":"error"}""", 900, now); org.junit.Assert.fail() }
        catch (e: ApiException) { assertEquals(ErrorKind.BAD_GOLD_KEY, e.kind) }
        // gold market hours: Saturday closed, Sunday 22:00 open
        fun t(s: String) = java.time.LocalDateTime.parse(s).toEpochSecond(java.time.ZoneOffset.UTC)
        assertEquals(true, LocalDecision.goldClosed(t("2026-12-05T12:00:00")))   // Saturday
        assertEquals(true, LocalDecision.goldClosed(t("2026-12-04T21:30:00")))   // Friday after 21:00
        assertEquals(false, LocalDecision.goldClosed(t("2026-12-06T22:10:00")))  // Sunday after 22:00
        assertEquals(false, LocalDecision.goldClosed(t("2026-12-07T10:00:00")))  // Monday
    }

    /** context.calendar_status / embargo and checklist «news», on the official calendar files. */
    @Test fun calendarAndNewsCheck() {
        fun t(x: String) = java.time.OffsetDateTime.parse(x).toEpochSecond()
        val auto = JSONObject("""{"updated_at":"2026-12-05T00:53:41Z","events":[
            {"time_utc":"2026-12-10T13:30:00Z","name":"US CPI","importance":3,"source":"bls.gov"},
            {"time_utc":"2026-12-08T13:30:00Z","name":"US Productivity and Costs","importance":1,"source":"bls.gov"},
            {"time_utc":"2026-12-16T19:00:00Z","name":"FOMC rate decision","importance":3,"source":"federalreserve.gov"}]}""")
        val manual = JSONObject("""{"updated_at":"2026-11-12T00:00:00Z","events":[
            {"time_utc":"2026-12-10T13:30:00Z","name":"US CPI","importance":3}]}""")
        val cal = LocalDecision.parseCalendars(listOf(auto, manual))
        assertEquals(3, cal.events.size)                       // the duplicate is merged
        assertEquals(t("2026-12-05T00:53:41Z"), cal.updatedAt)  // the freshest update wins
        assertEquals("NO_EVENTS", cal.state(t("2026-12-06T12:00:00Z")))
        assertEquals("CONNECTED", cal.state(t("2026-12-09T14:00:00Z")))   // CPI within 24 h
        assertEquals("STALE", cal.state(t("2026-12-14T12:00:00Z")))       // older than 8 days
        assertEquals("STALE", LocalDecision.parseCalendars(listOf(manual)).state(t("2026-12-11T12:00:00Z")))  // no future event
        val at = t("2026-12-10T13:00:00Z")                                 // 30 min before CPI
        val ck = LocalDecision.checklist("HOURS", "RANGE", "UP", 1.0, 80, emptyList(), null, cal, at)
        val news = ck.first { it.code == "news" }
        assertEquals(false, news.ok); assertEquals(listOf("US CPI"), news.args); assertEquals("CONNECTED", news.state)
        val calm = LocalDecision.checklist("HOURS", "RANGE", "UP", 1.0, 80, emptyList(), null, cal, t("2026-12-10T14:10:00Z"))
        assertEquals(false, calm.first { it.code == "news" }.ok)  // still within 45 min after
        val later = LocalDecision.checklist("HOURS", "RANGE", "UP", 1.0, 80, emptyList(), null, cal, t("2026-12-10T14:20:00Z"))
        assertEquals(true, later.first { it.code == "news" }.ok)  // 50 min after: clear
        val none = LocalDecision.checklist("HOURS", "RANGE", "UP", 1.0, 80, emptyList(), null, null, at)
        assertEquals(null, none.first { it.code == "news" }.ok)   // unknown is not «no news»
        val closed = LocalDecision.checklist("HOURS", "RANGE", "UP", 1.0, 80, emptyList(), null, cal, at, marketClosed = true)
        assertEquals(false, closed.first { it.code == "session" }.ok)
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
