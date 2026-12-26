package com.goldaiquant.app

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.goldaiquant.app.ui.GoldContent
import com.goldaiquant.app.ui.GoldTheme
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

@RunWith(AndroidJUnit4::class)
class OursShots {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private var k = 0
    private fun shot(name: String) { rule.waitForIdle(); Thread.sleep(1500); rule.waitForIdle()
        inst.uiAutomation.executeShellCommand("screencap -p /data/local/tmp/sc_%02d_%s.png".format(k++, name)).use { android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes() } }
    @Suppress("DEPRECATION")
    @Test fun home() {
        val c = LanguageStore.wrap(inst.targetContext, Lang.AR); val p = inst.targetContext.getSharedPreferences("gold_ai_quant", 0)
        LocalDecision.load(p, inst.targetContext)
        val d = runBlocking { LocalDecision.fetch("BTC") }; val body = runBlocking { TrustLedger.fetch() }
        val px = LocalDecision.livePrice("BTCUSDT")
        rule.activityRule.scenario.onActivity { it.resources.updateConfiguration(c.resources.configuration, it.resources.displayMetrics) }
        val s = UiState(decision = d.decision, asset = "BTC", receivedAt = Instant.now(), selectedHorizon = "HOURS", briefs = Record.parse(body), rangeRows = Record.rangeRows(body),
            live = px?.let { mapOf("BTC" to LiveTick(it, System.currentTimeMillis())) }.orEmpty())
        rule.setContent { CompositionLocalProvider(LocalContext provides c, LocalLayoutDirection provides LayoutDirection.Rtl) { GoldTheme { GoldContent(s, Lang.AR, {}, {}, { _, _ -> }, {}, {}, {}) } } }
        repeat(12) { Thread.sleep(700); rule.waitForIdle() }; shot("home")
        rule.onAllNodes(hasText(c.getString(R.string.sch_ours))).onFirst().performClick(); Thread.sleep(6000); shot("ours_trades")
        rule.onAllNodes(hasText(c.getString(R.string.rec_title))).onFirst().performClick(); shot("ours_calls")
    }
}
