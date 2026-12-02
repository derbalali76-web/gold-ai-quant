package com.goldaiquant.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class PortfolioTest {
    private val json = """{"version":"paper-portfolio-0.1","virtual":true,
      "assets":{"XAU":{"equity":1003.5,"return_pct":0.35,"trades":2,"wins":2,"win_rate":1.0,"open":null},
                "SOL":{"equity":990.1,"return_pct":-0.99,"trades":1,"wins":0,"win_rate":0.0,
                       "open":{"entry":71.6,"units":13.9,"target":72.07,"cancel":70.9,"half_sold":true,"opened":"2026-12-02T10:00:00Z","price":71.9}}},
      "total":{"equity":3993.6,"start":4000,"return_pct":-0.16,"trades":3,"wins":2,"win_rate":0.667,"max_drawdown_pct":-0.4},
      "trades":[{"asset":"SOL","entry":72.0,"pnl_usd":-9.9,"pnl_pct":-0.99,"opened":"2026-12-02T01:00:00Z","closed":"2026-12-02T05:00:00Z","why":"STOP"}],
      "curve":[{"day":"2026-12-02","equity":3993.6}],"last_run":"2026-12-02T11:00:00Z"}"""

    @Test fun parses() {
        val s = Portfolio.parse(json)!!
        assertEquals(3993.6, s.equity, 1e-9)
        assertEquals(3, s.trades)
        assertEquals(2, s.assets.size)
        val sol = s.assets.first { it.asset == "SOL" }
        assertEquals(71.6, sol.openEntry!!, 1e-9)
        assertEquals(true, sol.halfSold)
        assertNull(s.assets.first { it.asset == "XAU" }.openEntry)
        assertEquals("STOP", s.recent.single().why)
        assertEquals("2026-12-02", s.since)
        assertNotNull(s.lastRun)
    }

    @Test fun badJsonIsNull() { assertNull(Portfolio.parse("{oops")) }
}
