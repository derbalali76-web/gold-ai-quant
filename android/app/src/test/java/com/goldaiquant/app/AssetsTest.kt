package com.goldaiquant.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Owner 2026-12-04: XRP, BNB, DOGE added; the user follows only the assets on their own list. */
class AssetsTest {
    @Test fun firstLaunchKeepsTheFourOriginalAssets() {
        assertEquals(listOf("XAU", "BTC", "ETH", "SOL"), Assets.parse(null))
        assertEquals(listOf("XAU", "BTC", "ETH", "SOL"), Assets.parse(""))
        assertEquals(listOf("XAU", "BTC", "ETH", "SOL"), Assets.parse("FOO,BAR"))
    }

    @Test fun listKeepsOrderDropsUnknownAndDuplicates() {
        assertEquals(listOf("DOGE", "XAU"), Assets.parse("DOGE, XAU,DOGE,PEPE"))
    }

    @Test fun addAndRemove() {
        val l = listOf("XAU", "SOL")
        assertEquals(listOf("XAU", "SOL", "XRP"), Assets.add(l, "XRP"))
        assertEquals(l, Assets.add(l, "SOL"))           // already there
        assertEquals(l, Assets.add(l, "PEPE"))          // not an asset the app has
        assertEquals(listOf("XAU"), Assets.remove(l, "SOL"))
        assertEquals(listOf("XAU"), Assets.remove(listOf("XAU"), "XAU"))  // the last one stays
    }

    @Test fun newCoinsAreCryptoAndFollowBitcoin() {
        for (a in listOf("XRP", "BNB", "DOGE")) {
            assertTrue(a in Assets.CRYPTO && a in SimpleAdvice.CRYPTO && a in SimpleAdvice.FOLLOWS_BTC)
            assertEquals(a + "USDT", Assets.symbol(a))
        }
        assertFalse("BTC" in SimpleAdvice.FOLLOWS_BTC)
        assertEquals(null, Assets.symbol("XAU"))
    }

    @Test fun cheapCoinsKeepTheirDecimals() {
        assertEquals("3672.46", Assets.fmt(3672.456))
        assertEquals("68.34", Assets.fmt(68.344))
        assertEquals("2.3457", Assets.fmt(2.34567))
        assertEquals("0.18346", Assets.fmt(0.183456))
        assertEquals("3,672.46", Assets.fmt(3672.456, group = true))
    }

    @Test fun searchByCodePairOrName() {
        assertTrue(Assets.matches("DOGE", "دوجكوين", "dog"))
        assertTrue(Assets.matches("DOGE", "دوجكوين", "دوج"))
        assertTrue(Assets.matches("XRP", "XRP", "xrp/usd"))
        assertTrue(Assets.matches("BNB", "BNB", ""))
        assertFalse(Assets.matches("BNB", "BNB", "sol"))
    }

    @Test fun dogeIdeaUsesItsOwnMinimumGap() {
        // 0.65 % of 0.18 = 0.00117: the gap scales with the price, nothing rounds it to zero
        val g = SimpleAdvice.minGap("DOGE", 0.18)
        assertEquals(0.00117, g, 1e-9)
    }
}
