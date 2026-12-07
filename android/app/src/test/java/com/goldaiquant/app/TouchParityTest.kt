package com.goldaiquant.app

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 2026-12-07: touch probabilities on the phone = touch.live on the server (fixtures: tools/engine_fixtures.py). */
class TouchParityTest {
    private fun load(name: String) = JSONObject(javaClass.classLoader!!.getResource("fixtures/engine_$name.json")!!.readText())
    private fun bars(a: JSONArray) = (0 until a.length()).map { i ->
        val r = a.getJSONArray(i)
        LocalEngine.Bar(r.getLong(0), r.getDouble(1), r.getDouble(2), r.getDouble(3), r.getDouble(4), r.getDouble(5), r.getDouble(6))
    }

    private fun check(name: String) {
        val o = load(name)
        val h1 = bars(o.getJSONObject("bars").getJSONArray("H1"))
        val price = o.getDouble("price")
        val t = o.getJSONObject("touch")
        val prices = t.getJSONArray("prices").let { a -> List(a.length()) { a.getDouble(it) } }
        var n = 0
        for (h in t.getJSONObject("params").keys()) {
            val prm = TouchModel.params(t.getJSONObject("params").getJSONObject(h))!!
            val exp = t.getJSONObject("expect").getJSONArray(h)
            prices.forEachIndexed { i, v ->
                val got = TouchModel.live(prm, h1, v, price)
                if (exp.isNull(i)) { assertNull("$name $h $i", got); return@forEachIndexed }
                val e = exp.getJSONObject(i)
                got!!
                assertEquals("$name $h $i status", e.getString("status"), got.status)
                assertEquals("$name $h $i side", e.getInt("side"), got.side)
                assertEquals("$name $h $i price", e.getDouble("price"), got.price, 1e-6)
                if (e.has("probability")) assertEquals("$name $h $i p", e.getDouble("probability"), got.probability!!, 0.0011)
                if (e.has("usual") && !e.isNull("usual")) assertEquals("$name $h $i usual", e.getDouble("usual"), got.usual!!, 0.0011)
                else assertNull("$name $h $i usual", got.usual)
                n++
            }
        }
        assert(n >= 20) { "$name: too few checked ($n)" }
    }

    @Test fun gold() = check("gold")
    @Test fun sol() = check("sol")
    @Test fun doge() = check("doge")

    @Test fun interpLikeNumpy() {
        val xp = doubleArrayOf(0.0, 1.0, 1.0, 2.0); val fp = doubleArrayOf(0.0, 0.5, 0.7, 1.0)
        assertEquals(0.0, TouchModel.interp(-1.0, xp, fp), 0.0)
        assertEquals(0.25, TouchModel.interp(0.5, xp, fp), 1e-12)
        assertEquals(1.0, TouchModel.interp(3.0, xp, fp), 0.0)
    }
}
