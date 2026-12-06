package com.goldaiquant.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 2026-12-06: coin data from OKX when Binance cannot be reached. */
class OkxFallbackTest {
    private val body = """{"code":"0","msg":"","data":[
        ["1765209600000","101","103","100","102","5","500","500","0"],
        ["1765206000000","100","102","99","101","4","400","400","1"],
        ["1765202400000","99","101","98","100","3","300","300","1"]]}"""

    @Test fun parsesClosedBarsOldestFirstWithoutTakerVolume() {
        val b = LocalDecision.parseOkx(body, 3600, 1765213200)
        assertEquals(listOf(1765202400L, 1765206000L), b.map { it.t })  // the open bar (confirm 0) is dropped
        assertEquals(101.0, b[1].h - 1, 0.0)
        assertEquals(4.0, b[1].v, 0.0)
        assertEquals(-1.0, b[1].tbv, 0.0)
        assertEquals("BTC-USDT", LocalDecision.okxInst("BTCUSDT"))
    }

    @Test fun noBuyersFigureOnFallbackBars() {
        val okx = (0 until 4).map { LocalEngine.Bar(it * 3600L, 1.0, 1.0, 1.0, 1.0, 10.0, -1.0) }
        assertNull(LocalEngine.buyPressure4h(okx))
        val bin = okx.map { it.copy(tbv = 4.0) }
        assertEquals(0.4, LocalEngine.buyPressure4h(bin)!!, 1e-12)
    }

    @Test fun binanceFailureSwitchesToOkxForAnHourThenRetries() {
        LocalDecision.binanceDownUntil = 0
        val calls = mutableListOf<Boolean>()
        val r = LocalDecision.viaFallback(1000) { okx -> calls += okx; if (!okx) throw ApiException(ErrorKind.NO_CONNECTION, "x"); "okx" }
        assertEquals("okx", r); assertEquals(listOf(false, true), calls)
        assertEquals(LocalDecision.OKX_PROVIDER, LocalDecision.lastSource)
        calls.clear()
        LocalDecision.viaFallback(1000 + LocalDecision.RETRY_S - 1) { okx -> calls += okx; "x" }
        assertEquals(listOf(true), calls)  // Binance not retried within the hour
        calls.clear()
        LocalDecision.viaFallback(1000 + LocalDecision.RETRY_S) { okx -> calls += okx; "b" }
        assertEquals(listOf(false), calls)
        assertEquals(LocalDecision.PROVIDER, LocalDecision.lastSource)
    }
}
