package com.goldaiquant.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TradesTest {
    @Test fun parses() {
        val s = Trades.parse("""{"since":"2026-11-30T07:00:00Z","total":{"n":2,"wins":1,"sum_pct":0.5,"avg_pct":0.25,"avg_minutes":150},
          "by_asset":{"SOL":{"n":2,"wins":1,"sum_pct":0.5,"avg_pct":0.25,"avg_minutes":150}},
          "trades":[{"asset":"SOL","side":"SELL_FIRST","entry":70.2,"entry_at":"2026-12-01T06:00:00Z","exit":69.1,
                     "exit_at":"2026-12-01T11:00:00Z","exit_why":"TARGET","result_pct":1.4,"minutes":300}]}""")!!
        assertEquals(2, s.total.n)
        assertEquals(true, s.rows.single().sellFirst)
        assertEquals(300, s.rows.single().minutes)
        assertEquals(setOf("SOL"), s.byAsset.keys)
    }
    @Test fun duration() { assertEquals("5س 20د", Trades.dur(320, "س", "د")); assertEquals("45د", Trades.dur(45, "س", "د")) }
    @Test fun bad() { assertNull(Trades.parse("nope")) }
}
