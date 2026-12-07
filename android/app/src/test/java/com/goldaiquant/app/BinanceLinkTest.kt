package com.goldaiquant.app

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Binance read-only link (2026-12-07). */
class BinanceLinkTest {
    @Test fun signatureLikeBinanceDocs() {
        val q = "symbol=LTCBTC&side=BUY&type=LIMIT&timeInForce=GTC&quantity=1&price=0.1&recvWindow=5000&timestamp=1499827319559"
        assertEquals("c8db56825ae71d6d79447849e617115f4a920fa2acdcab2b053c4b2838bd6b71",
            BinanceLink.sign("NhqPtmdSJYdKjVHjA7PZj4Mge3R5YNiP1e3UZjInClVN65XAbvqqM6A7H5fATj0j", q))
    }

    @Test fun onlyReadOnlyKeysAreAccepted() {
        assertTrue(BinanceLink.readOnly(JSONObject("""{"enableReading":true,"enableSpotAndMarginTrading":false,"enableWithdrawals":false}""")))
        assertFalse(BinanceLink.readOnly(JSONObject("""{"enableReading":true,"enableSpotAndMarginTrading":true}""")))
        assertFalse(BinanceLink.readOnly(JSONObject("""{"enableReading":true,"enableWithdrawals":true}""")))
        assertFalse(BinanceLink.readOnly(JSONObject("""{"enableReading":false}""")))
    }

    private fun t(buy: Boolean, qty: Double, quote: Double, fee: Double = 0.0, feeAsset: String = "BNB") =
        JSONObject().put("isBuyer", buy).put("qty", qty.toString()).put("quoteQty", quote.toString())
            .put("commission", fee.toString()).put("commissionAsset", feeAsset)

    @Test fun averageCostOfWhatIsStillHeld() {
        val tr = JSONArray().put(t(true, 1.0, 100.0)).put(t(true, 1.0, 120.0)).put(t(false, 1.0, 130.0)).put(t(true, 2.0, 180.0))
        // (100 + 120) / 2 = 110 a coin; sell 1 keeps 1 at 110; buy 2 at 90 -> (110 + 180) / 3
        val h = BinanceLink.holding("SOL", 3.0, tr)
        assertEquals(290.0 / 3, h.avgCost!!, 1e-9); assertTrue(h.complete)
    }

    @Test fun feesAndIncompleteHistory() {
        val tr = JSONArray().put(t(true, 1.0, 100.0, 0.001, "SOL")).put(t(true, 1.0, 100.0, 0.1, "USDT"))
        val h = BinanceLink.holding("SOL", 1.999, tr)
        assertEquals(200.1 / 1.999, h.avgCost!!, 1e-9); assertTrue(h.complete)
        assertFalse(BinanceLink.holding("SOL", 5.0, tr).complete)  // older coins not in the last 1000 trades
    }
}
