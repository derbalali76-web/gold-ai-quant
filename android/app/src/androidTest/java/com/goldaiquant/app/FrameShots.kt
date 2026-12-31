package com.goldaiquant.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FrameShots {
    private val inst = InstrumentationRegistry.getInstrumentation(); private val app = inst.targetContext.applicationContext
    private fun sh(c: String) = android.os.ParcelFileDescriptor.AutoCloseInputStream(inst.uiAutomation.executeShellCommand(c)).bufferedReader().readText()
    private fun shot(n: String) { val b = inst.uiAutomation.takeScreenshot(); java.io.File(app.getExternalFilesDir(null), "$n.png").outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
    private val nm = app.getSystemService(android.app.NotificationManager::class.java)
    private fun log(s: String) = android.util.Log.i("NOTE", s)
    private fun setup(minutes: Long): android.content.SharedPreferences {
        sh("pm grant ${app.packageName} android.permission.POST_NOTIFICATIONS"); nm.cancelAll(); LanguageStore.save(app, Lang.AR)
        val p = app.getSharedPreferences("gold_ai_quant", 0); p.all.keys.filter { it.startsWith("nw_") }.forEach { p.edit().remove(it).commit() }
        val at = java.time.OffsetDateTime.now(java.time.ZoneOffset.UTC).plusMinutes(minutes).withNano(0)
        p.edit().putString("ff_json", """[{"title":"FOMC Meeting Minutes","country":"USD","date":"$at","impact":"High","forecast":"","previous":""}]""")
            .putLong("ff_at", System.currentTimeMillis()).putString("alert_assets", "XAU,BTC").putString("watch", "XAU,BTC").commit()
        return p }
    private fun wait(tag: String, s: Int): Boolean { val t0 = System.currentTimeMillis()
        while (System.currentTimeMillis() - t0 < s * 1000L) { if (nm.activeNotifications.isNotEmpty()) { Thread.sleep(500)
            nm.activeNotifications.forEach { log("$tag after ${(System.currentTimeMillis() - t0) / 1000}s >> " + it.notification.extras.getString("android.title") + " || " + it.notification.extras.getCharSequence("android.bigText").toString().replace("\n", " // ")) }; return true }; Thread.sleep(500) }
        log("$tag nothing in ${s}s"); return false }
    @Test fun a_beforeAsleep() { setup(30); sh("dumpsys battery unplug"); sh("input keyevent 223"); log("idle: " + sh("dumpsys deviceidle force-idle").trim())
        try { NewsNotice.alarm(app, System.currentTimeMillis() / 1000 + 15); val ok = wait("pre-asleep", 150); log("state " + sh("dumpsys deviceidle get deep").trim()); check(ok) }
        finally { sh("dumpsys deviceidle unforce"); sh("dumpsys battery reset"); sh("input keyevent 224"); sh("wm dismiss-keyguard") }
        sh("cmd statusbar expand-notifications"); Thread.sleep(2500); shot("k_news_pre"); sh("cmd statusbar collapse") }
    @Test fun b_after() { val p = setup(-4); NewsNotice.run(app, p, mapOf("XAU" to 3530.0)); check(wait("post", 5)); NewsNotice.run(app, p); check(nm.activeNotifications.size == 1)
        sh("cmd statusbar expand-notifications"); Thread.sleep(2500); shot("k_news_post"); sh("cmd statusbar collapse") }
    @Test fun c_topics() { try { Topics.sync(app, renew = true); log("topics ok " + app.getSharedPreferences("gold_ai_quant", 0).getStringSet("topics", null)) } catch (e: Exception) { log("topics failed: $e") } }
}
