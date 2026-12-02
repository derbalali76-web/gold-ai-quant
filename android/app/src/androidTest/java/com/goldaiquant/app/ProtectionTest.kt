package com.goldaiquant.app

import android.os.Build
import android.view.WindowManager
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Runs on the emulator matrix (API 30, 35 = Android 15, 36 = Android 16). */
@RunWith(AndroidJUnit4::class)
class ProtectionTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    /** 2026-12-02: screenshots allowed by default; the switch turns FLAG_SECURE back on. */
    @Test fun screenshotsAllowedByDefaultAndSwitchSecures() {
        rule.activityRule.scenario.onActivity { a ->
            assertTrue("no FLAG_SECURE by default on API ${Build.VERSION.SDK_INT}", !Protection.isSecure(a))
            Protection.setScreenshotsAllowed(a, false)
            Protection.secure(a)
            assertTrue(a.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
            Protection.setScreenshotsAllowed(a, true)
            Protection.secure(a)
            assertTrue(!Protection.isSecure(a))
        }
    }

    @Test fun installCodeIsAnonymousAndStable() {
        val ctx = rule.activity
        val a = InstallCode.get(ctx)
        assertTrue(InstallCode.isValid(a))
        assertTrue(a == InstallCode.get(ctx))
        assertTrue(!a.contains("@") && a.none { it.isWhitespace() })
    }

    @Test fun watermarkIsDrawnOnTheMainScreen() {
        rule.waitForIdle()
        rule.onAllNodesWithTag("watermark", useUnmergedTree = true).fetchSemanticsNodes().let {
            assertTrue("watermark present", it.isNotEmpty())
        }
    }
}
