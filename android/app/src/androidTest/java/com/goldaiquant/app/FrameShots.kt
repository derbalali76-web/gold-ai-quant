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
        val d = kotlinx.coroutines.runBlocking { LocalDecision.fetch(asset) }.decision; val c = LanguageStore.wrap(app, lang)
        rule.setContent { CompositionLocalProvider(androidx.activity.compose.LocalActivityResultRegistryOwner provides rule.activity, LocalContext provides c,
            LocalLayoutDirection provides if (lang.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) { GoldTheme { Box(Modifier.fillMaxSize().safeDrawingPadding()) {
            GoldContent(UiState(decision = d, asset = asset, receivedAt = Instant.now(), live = d.quote?.let { mapOf(asset to LiveTick(it, System.currentTimeMillis())) }.orEmpty()), lang, {}, {}, { _, _ -> }, {}, {}, {}) } } } }
        rule.mainClock.autoAdvance = false; rule.mainClock.advanceTimeBy(3000); shot("home_${asset}_$lang") }
    @Test fun btc() = home(Lang.AR, "BTC")
    @Test fun eth() = home(Lang.AR, "ETH")
    @Test fun btcEn() = home(Lang.EN, "BTC")
    @Test fun btcFr() = home(Lang.FR, "BTC")
    private fun note(lang: Lang) {
        sh("pm grant ${app.packageName} android.permission.POST_NOTIFICATIONS"); LanguageStore.save(app, lang)
        LocalDecision.load(app.getSharedPreferences("gold_ai_quant", 0), app)
        app.getSharedPreferences("schools", 0).edit().clear().commit()
        for (w in listOf("MACD", "EMA")) IndicatorAlerts.add(app, AlertRules.Alert(w.length.toLong(), w, "BTC", "H1"))
        IndicatorAlerts.run(app)
        val back = IndicatorAlerts.load(app).map { it.copy(last = -it.now, now = -it.now, bar = it.bar - 3600) }
        app.getSharedPreferences("schools", 0).edit().putString("ia_list", AlertRules.write(back)).commit()
        val t0 = System.currentTimeMillis(); IndicatorAlerts.run(app); android.util.Log.i("AQ", "judged in ${System.currentTimeMillis() - t0} ms")
        check(IndicatorAlerts.log(app).isNotEmpty()); val n = IndicatorAlerts.log(app).size; IndicatorAlerts.run(app); check(IndicatorAlerts.log(app).size == n)
        sh("cmd statusbar expand-notifications"); shot("note_$lang"); sh("cmd statusbar collapse"); println("ms") }
    @Test fun noteAr() { note(Lang.AR) }
}
