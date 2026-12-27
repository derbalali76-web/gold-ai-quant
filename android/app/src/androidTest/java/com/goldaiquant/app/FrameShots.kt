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
class FrameShots {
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
        rule.setContent { CompositionLocalProvider(androidx.activity.compose.LocalActivityResultRegistryOwner provides rule.activity, LocalContext provides c, LocalLayoutDirection provides if (lang.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) { GoldTheme { SchoolsScreen(asset, entitled) {} } } }
        return c }
    private fun tap(t: String) { rule.onNodeWithTag(t).performClick(); rule.waitForIdle() }
    private fun list(t: String) { rule.onNodeWithTag(t).performScrollTo().performClick(); rule.waitForIdle() }
    private fun chart() { rule.waitUntilAtLeastOneExists(hasTestTag("sch_chart"), 40_000); Thread.sleep(3000) }
    private fun sh(c: String) = inst.uiAutomation.executeShellCommand(c).use { String(android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes()) }
    @Test fun arabic() {
        sh("pm grant ${inst.targetContext.packageName} android.permission.POST_NOTIFICATIONS")
        start(Lang.AR, true); chart(); shot("schools_list"); tap("side_close"); frame(Lang.AR, "15 د"); shot("m15"); frame(Lang.AR, "أسبوع"); shot("w1")
        tap("menu"); tap("tab_1"); shot("ind_list"); tap("more"); shot("ind_more"); tap("side_close"); shot("w1_ind"); frame(Lang.AR, "15 د"); tap("bell"); shot("al_trend")
        tap("al_t_1"); shot("al_momentum"); tap("al_p_MACD"); tap("al_save"); Thread.sleep(5000); shot("al_saved")
        tap("al_t_2"); shot("al_volume"); tap("al_t_3"); tap("al_p_ADX"); tap("al_f_W1"); shot("al_strength"); tap("al_save"); tap("al_t_4"); Thread.sleep(3000); shot("al_merge"); tap("al_last"); shot("al_last")
        check(IndicatorAlerts.load(inst.targetContext).let { l -> l.size == 2 && l.all { it.bar > 0 } }) { IndicatorAlerts.load(inst.targetContext).toString() } }
    private fun frame(l: Lang, t: String) { rule.onNode(androidx.compose.ui.test.hasText(t)).performScrollTo().performClick(); Thread.sleep(6000); rule.mainClock.advanceTimeBy(800) }
    @Test fun french() { start(Lang.FR, true); chart(); tap("tab_1"); tap("side_close"); tap("bell"); tap("al_t_1"); shot("fr_al") }
    @Test fun portuguese() { start(Lang.PT, true); chart(); tap("side_close"); shot("pt_top"); tap("menu"); tap("sch_PIVOT"); frame(Lang.PT, "Semana"); shot("pt_pivot_w1") }
}
