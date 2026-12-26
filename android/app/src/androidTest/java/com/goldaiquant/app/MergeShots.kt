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
class MergeShots {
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
        start(Lang.AR, true); chart(); tap("tab_1"); shot("list"); list("ind_all"); Thread.sleep(3500); shot("all"); list("igrp_TREND"); shot("open")
        for (x in listOf("SUPERTREND", "HMA", "SAR")) list("mrow_$x"); shot("drawn"); list("mrow_SMA"); shot("full"); rule.onNodeWithTag("sch_chart").performTouchInput { click(androidx.compose.ui.geometry.Offset(width * .263f, height * .852f)) }; rule.mainClock.advanceTimeBy(800); shot("why"); list("mrow_SAR"); list("igrp_VOLUME"); list("mrow_VPVR"); shot("vpvr")
        tap("menu"); shot("menu_all"); list("ind_mine"); shot("mine"); for (x in listOf("EMA", "MACD", "MFI", "CVD", "OBV", "ADX", "HMA")) list("imine_$x"); shot("mine7"); tap("mine_save"); Thread.sleep(2500); shot("mixed")
        tap("menu"); list("ind_RSI"); shot("back_to_ind"); tap("tab_0"); tap("sch_mine"); shot("school_mine"); list("mine_FIB"); list("mine_GANN"); tap("mine_save"); Thread.sleep(2000); shot("school_mix"); tap("menu"); tap("sch_all"); Thread.sleep(3500); shot("school_all") }
    @Test fun portuguese() { start(Lang.PT, true); chart(); tap("tab_1"); list("ind_all"); Thread.sleep(3500); list("igrp_MOMENTUM"); shot("pt_all") }
    @Test fun frenchFree() { start(Lang.FR, false); chart(); tap("tab_1"); shot("fr_locked") }
}
