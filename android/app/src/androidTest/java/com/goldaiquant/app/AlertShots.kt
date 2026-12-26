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
class AlertShots {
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
        val c = start(Lang.AR, true); chart(); tap("tab_1"); shot("chart"); tap("bell"); shot("empty")
        for (w in listOf("IALL", "MACD", "SUPERTREND", "G_MOMENTUM", "RSI", "ADX")) { list("al_p_$w"); if (w == "RSI") list("al_f_H4"); if (w == "G_MOMENTUM") list("al_w_1"); if (w == "ADX") list("al_f_D1"); tap("al_save") }
        Thread.sleep(6000); shot("list"); tap("al_save"); shot("same")
        // the side each stood on before, turned round: the next judgement must call
        val p = inst.targetContext.getSharedPreferences("schools", 0)
        val l = AlertRules.parse(p.getString("ia_list", null)); android.util.Log.i("AL", l.toString()); check(l.size == 6 && l.all { it.bar > 0 }) { l.toString() }
        p.edit().putString("ia_list", AlertRules.write(l.map { it.copy(bar = it.bar - 3600, last = -it.now, want = 0) })).commit()
        IndicatorAlerts.run(inst.targetContext); check(IndicatorAlerts.log(inst.targetContext).isNotEmpty()); check(IndicatorAlerts.sentToday(inst.targetContext) == 1)
        shot("log"); sh("cmd statusbar expand-notifications"); Thread.sleep(2500); shot("shade"); sh("cmd statusbar collapse"); Thread.sleep(1500)
        val one = AlertRules.parse(p.getString("ia_list", null)).first { it.what == "MACD" }
        p.edit().putString("ia_list", AlertRules.write(listOf(one.copy(bar = one.bar - 3600, last = -one.now)))).commit(); IndicatorAlerts.run(inst.targetContext)
        sh("cmd statusbar expand-notifications"); Thread.sleep(2500); shot("shade1"); sh("cmd statusbar collapse"); Thread.sleep(1000)
        tap("al_on_MACD"); shot("offone"); tap("al_del_MACD"); check(IndicatorAlerts.load(inst.targetContext).isEmpty()) }
    @Test fun gold() { start(Lang.AR, true, "XAU"); Thread.sleep(2500); tap("tab_1"); tap("bell"); list("al_p_IALL"); tap("al_save"); Thread.sleep(1000); shot("gold") }
    @Test fun french() { start(Lang.FR, true); chart(); tap("tab_1"); tap("bell"); list("al_p_G_TREND"); tap("al_save"); Thread.sleep(3000); shot("fr") }
    @Test fun portugueseLocked() { start(Lang.PT, false); chart(); tap("tab_1"); shot("pt_locked") }
}
