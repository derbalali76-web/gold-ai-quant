package com.goldaiquant.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.goldaiquant.app.ui.GoldContent
import com.goldaiquant.app.ui.GoldTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

@RunWith(AndroidJUnit4::class)
class FrameShots {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val app get() = inst.targetContext
    private fun sh(c: String) = inst.uiAutomation.executeShellCommand(c).use { String(android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes()) }
    private fun shot(n: String) { Thread.sleep(5000); sh("screencap -p /data/local/tmp/sc_$n.png") }
    private fun home(lang: Lang, asset: String) {
        val p = app.getSharedPreferences("gold_ai_quant", 0); LocalDecision.load(p, app)
        p.edit().putString("mk_brief_$asset", """{"brief":{"id":"x","at":"2026-12-27T07:06:00Z","state":"NORMAL","text":{"en":{"why_title":"t","why":"w"}}}}""").commit()
        val d = if (asset == "XAU") sunday() else kotlinx.coroutines.runBlocking { LocalDecision.fetch(asset) }.decision; val c = LanguageStore.wrap(app, lang)
        rule.setContent { CompositionLocalProvider(androidx.activity.compose.LocalActivityResultRegistryOwner provides rule.activity, LocalContext provides c,
            LocalLayoutDirection provides if (lang.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) { GoldTheme { Box(Modifier.fillMaxSize().safeDrawingPadding()) {
            GoldContent(UiState(decision = d, asset = asset, receivedAt = Instant.now(), live = d.quote?.let { mapOf(asset to LiveTick(it, System.currentTimeMillis())) }.orEmpty()), lang, {}, {}, { _, _ -> }, {}, {}, {}) } } } }
        rule.mainClock.autoAdvance = false; rule.mainClock.advanceTimeBy(3000); shot("home_${asset}_$lang") }
    /** Made-up gold prices that stand still from Friday 22:00 UTC, read on Sunday 10:48 UTC as on the owner's phone. */
    private fun sunday(): Decision { val now = Instant.parse("2026-12-27T10:48:00Z"); val stop = Instant.parse("2026-12-25T22:00:00Z").epochSecond; val r = java.util.Random(7)
        fun walk(step: Long, n: Int, size: Double): List<LocalEngine.Bar> { val end = now.epochSecond / step * step; val t = LongArray(n) { end - (n - it) * step }; val c = DoubleArray(n + 1); c[0] = 3560.0
            for (k in 0 until n) c[k + 1] = if (t[k] >= stop) c[k] + 0.02 * r.nextGaussian() else c[k] + size * r.nextGaussian() - (c[k] - 3600) * 0.01
            val off = 3639.8 - c[n]; return List(n) { k -> val flat = t[k] >= stop; val w = if (flat) 0.05 else size * (0.4 + r.nextDouble() * 0.5); LocalEngine.Bar(t[k], c[k] + off, maxOf(c[k], c[k + 1]) + off + w, minOf(c[k], c[k + 1]) + off - w, c[k + 1] + off) } }
        val f = mapOf("M15" to walk(900, 900, 4.0), "M30" to walk(1800, 900, 5.5), "H1" to walk(3600, 900, 8.0), "H4" to walk(14400, 500, 16.0))
        val d = DecisionParser.parse(LocalDecision.build("XAU", f, walk(86400, 500, 38.0), null, now, gold = true, marketClosed = true).toString())
        val lv = d.levels!!; android.util.Log.i("AQ", "atr ${lv.atrH1}"); check(lv.atrH1!! < 3.0) { "atr ${lv.atrH1}" }; return d }
    @Test fun gold() = home(Lang.AR, "XAU")
    @Test fun btc() = home(Lang.AR, "BTC")
}
