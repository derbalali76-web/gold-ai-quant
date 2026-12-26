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
class SideShots {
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
    private fun tap(t: String) { rule.onNodeWithTag(t).performClick(); rule.waitForIdle() }
    private fun list(t: String) { rule.onNodeWithTag(t).performScrollTo().performClick(); rule.waitForIdle() }
    private fun chart() { rule.waitUntilAtLeastOneExists(hasTestTag("sch_chart"), 40_000); Thread.sleep(3000) }
    @Test fun arabic() {
        val c = start(Lang.AR, true); chart(); shot("first"); list("sch_FIB"); shot("fib"); tap("menu"); list("sch_SMC"); shot("smc")
        tap("menu"); shot("menu"); tap("tab_1"); shot("inds"); list("ind_SUPERTREND"); list("ind_STOCH"); list("ind_ADX"); shot("inds5"); list("ind_MACD"); shot("full")
        for (y in 4..14) { rule.onNodeWithTag("sch_chart").performTouchInput { click(Offset(width * 0.27f, height * y / 20f)) }; rule.mainClock.advanceTimeBy(800); rule.waitForIdle()
            if (rule.onAllNodes(hasText(c.getString(R.string.sch_why), substring = true)).fetchSemanticsNodes().isNotEmpty()) break }
        shot("why"); tap("menu"); tap("ind_go"); shot("read"); tap("menu"); tap("tab_0"); shot("back_to_school"); tap("sch_mine"); shot("mine"); list("mine_FIB"); list("mine_SMC"); list("mine_CLASSIC"); tap("mine_save"); shot("mixed"); Thread.sleep(2000); shot("mixed2")
        tap("menu"); tap("sch_all"); shot("all"); Thread.sleep(3000); shot("all2"); tap("menu"); tap("tab_1"); rule.onNode(hasText(c.getString(R.string.sch_i_clear))).performClick(); shot("cleared") }
    @Test fun frenchFree() { start(Lang.FR, false); chart(); shot("fr_first"); tap("tab_1"); shot("fr_ind") }
}
