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
        rule.activityRule.scenario.onActivity { act -> androidx.core.view.WindowCompat.setDecorFitsSystemWindows(act.window, false); androidx.core.view.WindowCompat.getInsetsController(act.window, act.window.decorView).apply { systemBarsBehavior = androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE; hide(androidx.core.view.WindowInsetsCompat.Type.systemBars()) } }
        rule.setContent { CompositionLocalProvider(androidx.activity.compose.LocalActivityResultRegistryOwner provides rule.activity, LocalContext provides c, LocalLayoutDirection provides if (lang.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) { GoldTheme { SchoolsScreen(asset, entitled) {} } } }
        return c }
    private fun tap(t: String) { rule.onNodeWithTag(t).performClick(); rule.waitForIdle() }
    private fun list(t: String) { rule.onNodeWithTag(t).performScrollTo().performClick(); rule.waitForIdle() }
    private fun chart() { rule.waitUntilAtLeastOneExists(hasTestTag("sch_chart"), 40_000); Thread.sleep(3000) }
    private fun sh(c: String) = inst.uiAutomation.executeShellCommand(c).use { String(android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes()) }
    private fun past() { try { rule.waitUntil(60_000) { rule.onAllNodes(hasText("100", substring = true)).fetchSemanticsNodes().isNotEmpty() } } catch (_: Throwable) { }; Thread.sleep(1500) }
    @Test fun arabic() { start(Lang.AR, true); chart(); shot("schools_list"); tap("tab_2"); Thread.sleep(3000); shot("st_trend")
        for (g in listOf("BREAKOUT", "REVERSAL", "PRICE")) { tap("st_g_$g"); shot("st_$g") }
        tap("st_g_TREND"); tap("st_PULLBACK"); past(); shot("pullback")
        // the first complete and the first incomplete one of every group, whatever the market does now
        val b = LocalDecision.schoolBars("BTC", "H1"); val x = Strategies.Lines(b, "H1"); val o = Strategies.Id.entries.map { Strategies.read(it, b, "BTC", "H1", x) }
        for (g in Strategies.Group.entries) for (w in listOf(true, false)) o.firstOrNull { it.id.group == g && it.id != Strategies.Id.PULLBACK && (it.plan != null) == w }?.let { tap("menu"); tap("st_g_" + g.name); tap("st_" + it.id.name); past(); shot(g.name.take(3) + "_" + it.id.name) }
        tap("menu"); tap("st_g_TREND"); tap("st_HEIKIN"); frame(Lang.AR, "يوم"); past(); shot("heikin_d1"); tap("menu"); tap("st_g_BREAKOUT"); tap("st_LONDON"); Thread.sleep(2000); shot("london_d1") }
    private fun frame(l: Lang, t: String) { rule.onNode(androidx.compose.ui.test.hasText(t)).performScrollTo().performClick(); Thread.sleep(6000); rule.mainClock.advanceTimeBy(800) }
    @Test fun french() { start(Lang.FR, true); chart(); tap("tab_2"); Thread.sleep(2500); shot("fr_list"); tap("st_g_REVERSAL"); tap("st_SUPPORT"); past(); shot("fr_support") }
    @Test fun spanish() { start(Lang.ES, true); chart(); tap("tab_2"); tap("st_g_PRICE"); Thread.sleep(2500); shot("es_list"); tap("st_RETEST"); past(); shot("es_retest") }
    @Test fun locked() { start(Lang.AR, false); chart(); tap("tab_2"); Thread.sleep(2000); shot("locked") }
}
