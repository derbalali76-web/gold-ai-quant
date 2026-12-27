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
    private fun pick(vararg l: String) { for (x in l) list("smine_$x"); tap("mine_save") }
    @Test fun arabic() { start(Lang.AR, true); chart(); tap("tab_2"); frame(Lang.AR, "4 ساعات"); Thread.sleep(3000); shot("list_h4"); tap("st_all"); past(); shot("all_h4")
        tap("menu"); tap("st_mine"); shot("pick"); pick("PULLBACK", "MACD", "BREAKOUT", "SUPPORT", "RETEST"); past(); shot("mine"); tap("need_up"); Thread.sleep(2500); shot("mine_3"); tap("smx_MACD"); Thread.sleep(2500); shot("mine_less")
        tap("menu"); shot("list_mine_open") }
    /** The first asset and frame where the whole mix has an open plan now. */
    @Test fun complete() { LocalDecision.load(inst.targetContext.getSharedPreferences("gold_ai_quant", 0), inst.targetContext); var hit: Pair<String, String>? = null
        for (f in listOf("H4", "D1", "H1", "M15")) for (q in listOf("BTC", "ETH", "SOL", "XRP", "BNB", "DOGE")) if (hit == null) { val b = LocalDecision.schoolBars(q, f); if (b.n >= 230 && Strategies.mix(Strategies.Judged(Strategies.Lines(b, f), q, f), Strategies.Id.entries, 6).plan != null) hit = q to f }
        val (q, f) = hit!!; start(Lang.AR, true, q); chart(); tap("tab_2"); frame(Lang.AR, mapOf("H4" to "4 ساعات", "D1" to "يوم", "H1" to "ساعة", "M15" to "15 د").getValue(f)); tap("st_all"); past(); shot("done_${q}_$f") }
    private fun frame(l: Lang, t: String) { rule.onNode(androidx.compose.ui.test.hasText(t)).performScrollTo().performClick(); Thread.sleep(6000); rule.mainClock.advanceTimeBy(800) }
    @Test fun french() { start(Lang.FR, true); chart(); tap("tab_2"); Thread.sleep(3500); shot("fr_list"); tap("st_all"); past(); shot("fr_all"); tap("menu"); tap("st_mine"); pick("SUPPORT", "RETEST", "GOLDEN"); past(); shot("fr_mine") }
    @Test fun locked() { start(Lang.AR, false); chart(); tap("tab_2"); Thread.sleep(2000); shot("locked") }
}
