package com.goldaiquant.app

import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.goldaiquant.app.ui.GoldTheme
import com.goldaiquant.app.ui.SchoolsScreen
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Opens «مدارس التحليل» on live public candles, walks through it and keeps a picture of every step (landscape emulator). */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
class SchoolsShots {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private var k = 0
    private fun shot(name: String) { rule.waitForIdle(); Thread.sleep(700)
        inst.uiAutomation.executeShellCommand("screencap -p /data/local/tmp/sc_%02d_%s.png".format(k++, name)).use { android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes() } }
    private fun walk(lang: Lang, entitled: Boolean) {
        val c = LanguageStore.wrap(inst.targetContext, lang)
        LocalDecision.load(inst.targetContext.getSharedPreferences("gold_ai_quant", 0), inst.targetContext)
        rule.activityRule.scenario.onActivity { it.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }; Thread.sleep(3000)
        rule.setContent { CompositionLocalProvider(LocalContext provides c, LocalLayoutDirection provides if (lang.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
            GoldTheme { SchoolsScreen("BTC", entitled) {} } } }
    }
    private fun back(c: android.content.Context) = rule.onNode(hasText("☰ " + c.getString(R.string.sch_title))).performClick()

    @Test fun arabic() {
        val c = LanguageStore.wrap(inst.targetContext, Lang.AR); walk(Lang.AR, true); shot("picker")
        for (id in listOf("all") + Schools.Id.entries.map { it.name }) {
            rule.onNodeWithTag("sch_$id").performScrollTo().performClick()
            rule.waitUntilAtLeastOneExists(hasTestTag("sch_chart"), 40_000); Thread.sleep(2500); shot(id)
            if (id == "CLASSIC") { for (y in 1..18) { rule.onNodeWithTag("sch_chart").performTouchInput { click(Offset(width * 0.72f, height * y / 20f)) }; rule.mainClock.advanceTimeBy(800); rule.waitForIdle()
                    if (rule.onAllNodes(hasText(c.getString(R.string.sch_why), substring = true)).fetchSemanticsNodes().isNotEmpty()) break }
                shot("why")
                rule.onNode(hasText("⚙ " + c.getString(R.string.sch_edit))).performScrollTo().performClick(); shot("numbers"); rule.onNode(hasText(inst.targetContext.getString(R.string.sch_done))).performScrollTo().performClick()
                rule.onNode(hasText("🧪 " + c.getString(R.string.sch_test))).performScrollTo().performClick()
                rule.waitUntilAtLeastOneExists(hasText(inst.targetContext.getString(R.string.sch_test_note)), 60_000); shot("test")
                rule.onNode(androidx.compose.ui.test.hasContentDescription(inst.targetContext.getString(R.string.close))).performClick() }
            back(c)
        }
        rule.onNode(hasText("⭐ " + c.getString(R.string.sch_mine))).performClick(); shot("mine")
    }
    @Test fun frenchLocked() {
        val c = LanguageStore.wrap(inst.targetContext, Lang.FR); walk(Lang.FR, false); shot("fr_picker")
        rule.onNodeWithTag("sch_SMC").performScrollTo().performClick(); shot("fr_locked"); back(c)
        rule.onNodeWithTag("sch_MA").performScrollTo().performClick(); rule.waitUntilAtLeastOneExists(hasTestTag("sch_chart"), 40_000); Thread.sleep(2500); shot("fr_ma")
    }
}
