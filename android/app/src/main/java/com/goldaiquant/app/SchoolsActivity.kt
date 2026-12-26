package com.goldaiquant.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.goldaiquant.app.ui.GoldTheme
import com.goldaiquant.app.ui.SchoolsScreen

/** «مدارس التحليل»: its own landscape screen (owner 2026-12-26), opened from the home screen or the chart page. */
class SchoolsActivity : ComponentActivity() {
    private lateinit var lang: Lang
    override fun attachBaseContext(newBase: Context) {
        lang = LanguageStore.resolve(newBase)
        super.attachBaseContext(LanguageStore.wrap(newBase, lang))
    }
    override fun onResume() { super.onResume(); LanguageStore.applyToApp(this); Protection.secure(this) }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Protection.secure(this)
        // the system restarted the app straight here: the account and the bars are not loaded, the main screen does that
        if (LocalDecision.dir == null || !Account.signedIn()) { startActivity(Intent(this, MainActivity::class.java)); finish(); return }
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars()); systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE }
        val asset = intent.getStringExtra(ASSET)?.takeIf { it in Assets.ALL } ?: "XAU"
        if (savedInstanceState == null) intent.getStringExtra(WHAT)?.takeIf { AlertRules.known(it) }?.let { w ->   // from a notice: what it was about
            intent.getStringExtra(FRAME)?.takeIf { it in SchoolStore.FRAMES }?.let { SchoolStore.setFrame(this, it) }
            val id = AlertRules.indicator(w)
            if (id != null) { val l = SchoolStore.indicators(this); if (id !in l) SchoolStore.setIndicators(this, listOf(id) + l.take(Indicators.MAX - 1)) }
            SchoolStore.setLast(this, if (id != null) "IND" else if (w == AlertRules.MINE) w else AlertRules.ALL) }
        setContent {
            GoldTheme {
                CompositionLocalProvider(LocalLayoutDirection provides if (lang.rtl) LayoutDirection.Rtl else LayoutDirection.Ltr,
                    LocalWatermark provides remember { InstallCode.get(this) }) {
                    SchoolsScreen(asset) { finish() }
                }
            }
        }
    }
    companion object {
        private const val ASSET = "asset"
        private const val WHAT = "what"
        private const val FRAME = "frame"
        fun intent(ctx: Context, asset: String, what: String, frame: String): Intent = Intent(ctx, SchoolsActivity::class.java).putExtra(ASSET, asset).putExtra(WHAT, what).putExtra(FRAME, frame)
        fun open(ctx: Context, asset: String) = ctx.startActivity(Intent(ctx, SchoolsActivity::class.java).putExtra(ASSET, asset))
    }
}
