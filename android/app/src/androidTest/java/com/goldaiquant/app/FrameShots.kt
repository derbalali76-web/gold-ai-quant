package com.goldaiquant.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.goldaiquant.app.ui.GoldContent
import com.goldaiquant.app.ui.GoldTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

@RunWith(AndroidJUnit4::class)
class FrameShots {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val inst get() = InstrumentationRegistry.getInstrumentation()
    private val app get() = inst.targetContext
    private fun sh(c: String) = inst.uiAutomation.executeShellCommand(c).use { String(android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes()) }
    private fun shot(n: String) { Thread.sleep(5000); sh("screencap -p /data/local/tmp/sc_$n.png") }
    private fun set(f: String, v: Any?) { LedgerPlans::class.java.getDeclaredField(f).apply { isAccessible = true }.set(LedgerPlans, v) }
    companion object { @org.junit.BeforeClass @JvmStatic fun arabic() { val i = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
        i.uiAutomation.executeShellCommand("cmd locale set-app-locales ${i.targetContext.packageName} --user 0 --locales ar").close(); Thread.sleep(1500) } }
    private fun go(a: String, where: Double?, n: String, hz: String = "HOURS", card: Boolean = true, notice: Boolean = false, br: Boolean? = null) {
        val p = app.getSharedPreferences("gold_ai_quant", 0); LanguageStore.save(app, Lang.AR); app.resources; LocalDecision.load(p, app)
        p.edit().putString("server_url", "https://gold-ai-quant.onrender.com").putString("horizon", "HOURS").commit()
        kotlinx.coroutines.runBlocking { LedgerPlans.refresh(true) }
        val d = kotlinx.coroutines.runBlocking { LocalDecision.fetch(a) }.decision; val c = LanguageStore.wrap(app, Lang.AR); var px = d.quote!!; val now = System.currentTimeMillis()
        LocalView.put(a, d)
        if (n.startsWith("4")) NowZones.frame(a, "WEEK", px, now).sell?.let { px = it.lo + (it.hi - it.lo) * 0.1 }
        if (where != null) { val w = px * 0.02; val lo = px - w * where      // a range of 2 % with the price at [where]
            set("zones", mapOf(a to LedgerPlans.ZonePair(LedgerPlans.ZoneSide(lo, lo * 0.9975, now, where <= 0, true, "STRONG"), LedgerPlans.ZoneSide(lo + w, (lo + w) * 1.0025, now, where >= 1, false, null), br?.let { b -> if (b) LedgerPlans.Broken(true, px * 1.006, px * 1.0025, now) else LedgerPlans.Broken(false, px * 0.994, px * 0.9975, now) }))); set("fileAt", now); set("fetchedAt", now) }
        for (h in NowZones.FRAMES) NowZones.frame(a, h, px, now).let { f -> android.util.Log.i("NOTE", "$n $h px=$px buy=${f.buy} sell=${f.sell} ${NowZones.state(f, a, px)}") }
        if (notice) { sh("pm grant ${app.packageName} android.permission.POST_NOTIFICATIONS"); val nm = app.getSystemService(android.app.NotificationManager::class.java); nm.cancelAll()
            p.edit().remove("nz_last_${a}_HOURS_B").remove("nz_last_${a}_HOURS_S").commit()
            val wk = androidx.work.testing.TestListenableWorkerBuilder<SignalWorker>(app).build()
            val m = SignalWorker::class.java.declaredMethods.first { it.name == "checkZones" }.apply { isAccessible = true }
            repeat(2) { m.invoke(wk, p, a, px); Thread.sleep(1200) }
            val x = nm.activeNotifications; x.forEach { android.util.Log.i("NOTE", "$n >> " + it.notification.extras.getString("android.title") + " || " + it.notification.extras.getCharSequence("android.bigText").toString().replace("\n", " // ")) }
            check(x.size == if (where!! <= 0 || where >= 1) 1 else 0) { "$n ${x.size} notices" }; return }
        rule.setContent { CompositionLocalProvider(androidx.activity.compose.LocalActivityResultRegistryOwner provides rule.activity, LocalContext provides c, LocalLayoutDirection provides LayoutDirection.Rtl) { GoldTheme { Box(Modifier.fillMaxSize().safeDrawingPadding()) {
            GoldContent(UiState(decision = d, asset = a, receivedAt = Instant.now(), selectedHorizon = hz, live = mapOf(a to LiveTick(px, now))), Lang.AR, {}, {}, { _, _ -> }, {}, {}, {}) } } } }
        rule.mainClock.autoAdvance = false; rule.mainClock.advanceTimeBy(3000); shot("k_${n}_home")
        if (!card) return
        rule.onNode(androidx.compose.ui.test.hasClickAction() and (androidx.compose.ui.test.hasText(c.getString(R.string.h2_ask), substring = true)
            or androidx.compose.ui.test.hasAnyDescendant(androidx.compose.ui.test.hasText(c.getString(R.string.h2_ask), substring = true)))).performClickSafe()
        rule.mainClock.advanceTimeBy(2000); shot("k_${n}_cardA")
        rule.onAllNodes(androidx.compose.ui.test.hasClickAction() and androidx.compose.ui.test.hasText("⌄", substring = true)).fetchSemanticsNodes().filter { q -> c.getString(R.string.nz_rest) in q.config.toString() || c.getString(R.string.nz_rest2) in q.config.toString() }.firstOrNull()?.config?.get(androidx.compose.ui.semantics.SemanticsActions.OnClick)?.action?.let { a -> inst.runOnMainSync { a() } }
        repeat(12) { rule.mainClock.advanceTimeBy(1000); Thread.sleep(700) }; shot("k_${n}_card") }
    @Test fun a1() = go("ETH", 0.6, "1broke_s", br = false)
    @Test fun a2() = go("ETH", 0.4, "2broke_b", br = true)
    @Test fun a3() = go("ETH", null, "3real")
    @Test fun a4() = go("SOL", null, "4unsure", "WEEK")
    @Test fun n1() = go("ETH", 0.4, "n_mid", notice = true)
    @Test fun n2() = go("ETH", -0.03, "n_buy", notice = true)
    @Test fun n3() = go("ETH", 1.04, "n_sell", notice = true)
    private fun androidx.compose.ui.test.SemanticsNodeInteraction.performClickSafe() { fetchSemanticsNode().config[androidx.compose.ui.semantics.SemanticsActions.OnClick].action!!.let { a -> inst.runOnMainSync { a() } } }
}
