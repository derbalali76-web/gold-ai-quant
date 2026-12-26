package com.goldaiquant.app

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.goldaiquant.app.ui.GoldTheme
import com.goldaiquant.app.ui.SchoolsScreen
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class IndicatorShots {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private var k = 0
    private fun shot(name: String) { rule.mainClock.advanceTimeBy(400); rule.waitForIdle(); Thread.sleep(900)
        inst.uiAutomation.executeShellCommand("screencap -p /data/local/tmp/sc_%02d_%s.png".format(k++, name)).use { android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes() } }
    @Suppress("DEPRECATION")
    private fun start(lang: Lang, entitled: Boolean, asset: String = "BTC"): android.content.Context {
        val c = LanguageStore.wrap(inst.targetContext, lang); inst.targetContext.getSharedPreferences("schools", 0).edit().clear().commit()
        LocalDecision.load(inst.targetContext.getSharedPreferences("gold_ai_quant", 0), inst.targetContext)
        rule.activityRule.scenario.onActivity { it.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }; Thread.sleep(3000)
        rule.activityRule.scenario.onActivity { it.resources.updateConfiguration(c.resources.configuration, it.resources.displayMetrics) }
        rule.setContent { CompositionLocalProvider(LocalContext provides c, LocalLayoutDirection provides if (lang.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) { GoldTheme { SchoolsScreen(asset, entitled) {} } } }
        return c }
    private fun pick(vararg ids: String) { for (i in ids) rule.onNodeWithTag("ind_$i").performScrollTo().performClick() }
    private fun go() { rule.onNodeWithTag("ind_go").performClick(); rule.waitUntilAtLeastOneExists(hasTestTag("sch_chart"), 40_000); Thread.sleep(2500) }
    @Test fun arabic() {
        val c = start(Lang.AR, true); shot("schools_tab"); rule.onNodeWithTag("tab_1").performClick(); pick("SUPERTREND", "STOCH", "ADX"); shot("picked"); pick("MACD"); shot("full"); go(); shot("five")
        rule.onNodeWithTag("sch_chart").performTouchInput { click(Offset(width * 0.5f, height * 0.72f)) }; rule.mainClock.advanceTimeBy(800); shot("why_strip")
        rule.onNodeWithTag("row_SUPERTREND").performScrollTo().performClick(); shot("why_row")
        rule.onNode(hasText("⚙ " + c.getString(R.string.sch_edit))).performScrollTo().performClick(); shot("numbers"); rule.onNode(hasText(c.getString(R.string.sch_done))).performScrollTo().performClick()
        rule.onNodeWithTag("ind_back").performClick(); pick("EMA", "SUPERTREND", "RSI", "STOCH", "ADX", "MACD", "BOLLINGER", "CCI", "ATR", "SAR"); go(); shot("strips")
        rule.onNodeWithTag("ind_back").performClick(); pick("MACD", "BOLLINGER", "CCI", "ATR", "ICHIMOKU", "VWAP"); go(); shot("overlays")
    }
    @Test fun frenchFree() { start(Lang.FR, false); rule.onNodeWithTag("tab_1").performClick(); shot("fr_pick"); go(); shot("fr_free") }
    @Test fun goldHasNoVwap() { start(Lang.PT, true, "XAU"); rule.onNodeWithTag("tab_1").performClick(); shot("pt_gold") }
}
