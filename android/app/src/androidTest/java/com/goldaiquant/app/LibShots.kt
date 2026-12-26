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
class LibShots {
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
        val c = start(Lang.AR, true); chart(); shot("schools"); list("sch_ELLIOTT"); shot("ELLIOTT")
        for (x in listOf("WYCKOFF", "GANN", "CYCLES", "FLOW", "PITCHFORK", "CHANNEL", "HEIKIN")) { tap("menu"); list("sch_$x"); shot(x) }
        tap("menu"); tap("sch_all"); Thread.sleep(4000); shot("all"); list("grp_VOLUME"); shot("all_open")
        tap("menu"); tap("tab_1"); shot("inds"); list("ind_RSI"); list("ind_EMA"); list("ind_VPVR"); list("ind_CVD"); shot("vol"); list("ind_CMF"); list("ind_OBV"); tap("ind_go"); shot("vol_read") }
    @Test fun spanish() { start(Lang.ES, true); chart(); tap("tab_1"); list("ind_AROON"); list("ind_KELTNER"); shot("es_ind"); tap("tab_0"); tap("sch_all"); Thread.sleep(4000); shot("es_all") }
    @Test fun gold() {
        // the user's own key is not here: the same screen on candles without a volume
        val b = LocalDecision.schoolBars("BTC", "H1"); val n = Schools.Bars(b.t, b.o, b.h, b.l, b.c, null).let { it.slice(it.n - 300, it.n) }
        val m = Schools.merge(Schools.Id.entries.map { Schools.read(it, n) }, n, Indicators.Id.entries.map { Indicators.read(it, n) })
        org.junit.Assert.assertEquals(3, m.fams.size); start(Lang.FR, true, "XAU"); shot("fr_gold"); tap("tab_1"); shot("fr_gold_ind") }
}
