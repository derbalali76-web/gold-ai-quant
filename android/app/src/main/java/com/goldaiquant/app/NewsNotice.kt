package com.goldaiquant.app

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.google.firebase.messaging.FirebaseMessaging

/** Writes the news notices. Three ways lead here (owner 2026-12-31: «التنبيهات لا تعمل والهاتف مغلق»): the 15-min check, the server's
 *  «news» wake, and the phone's own alarm, which works while the phone sleeps and needs no server. Each notice goes out once. */
object NewsNotice {
    private const val CHANNEL = "signals"
    private val LOCK = Any()

    fun run(app: Context, prefs: SharedPreferences, quotes: Map<String, Double> = emptyMap()) = synchronized(LOCK) {
        if (!prefs.getBoolean("news_notify", true)) return@synchronized
        val ctx = LanguageStore.wrap(app, LanguageStore.resolve(app))
        val now = System.currentTimeMillis() / 1000
        val q = quotes.toMutableMap()
        // 2026-12-23: notifications not allowed → nothing is marked «sent» (it was marked, then dropped for good)
        if (!ready(app, ctx)) { NewsAlerts.refresh(prefs); next(app, prefs); return@synchronized }
        // a price that failed from the server comes from the last 1-minute bar (crypto) / cached bar (gold); only near a release
        if (NewsAlerts.near(prefs, now)) for (a in SignalWorker.alertAssets(prefs)) if (a !in q) LocalDecision.alertBars(a, now - 3 * 3600, now).lastOrNull()?.let { q[a] = it.c }
        val notes = NewsAlerts.run(ctx, prefs, q) { a, t -> LocalDecision.alertBars(a, t - 3600, now).lastOrNull { it.t < t }?.c }
        next(app, prefs)
        if (notes.isEmpty()) return@synchronized
        val open = PendingIntent.getActivity(app, 11, Intent(app, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE)
        for (n in notes) {
            val b = NotificationCompat.Builder(app, CHANNEL).setSmallIcon(R.drawable.ic_stat_aiquant).setColor(0xFFE8BE4A.toInt())
                .setSubText(ctx.getString(R.string.nw_sub)).setContentTitle(n.title).setContentText(n.text.lineSequence().first())
                .setStyle(NotificationCompat.BigTextStyle().bigText(n.text)).setContentIntent(open).setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH).setCategory(NotificationCompat.CATEGORY_REMINDER).private(app).build()
            try { NotificationManagerCompat.from(app).notify(n.id, b) } catch (e: SecurityException) { }
        }
    }

    /** From a wake: the calendar and the notices now, in the few seconds Android gives. */
    fun wake(app: Context) {
        if (!Account.entitled(app)) return
        val p = app.getSharedPreferences("gold_ai_quant", Context.MODE_PRIVATE)
        LocalDecision.load(p, app); run(app, p)
    }

    private fun next(app: Context, p: SharedPreferences) {
        NewsAlerts.nextWake(p)?.let { SignalWorker.wakeAt(app, it); alarm(app, it) }
    }

    private fun pending(app: Context) = PendingIntent.getBroadcast(app, 12, Intent(app, NewsReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** Fires while the phone sleeps (no permission needed; Android may shift it by some minutes). */
    fun alarm(app: Context, atSec: Long) = try {
        app.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atSec * 1000, pending(app))
    } catch (e: Exception) { }

    private fun ready(app: Context, ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(app, android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        app.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, ctx.getString(R.string.notif_channel), NotificationManager.IMPORTANCE_HIGH))
        return true
    }
}

class NewsReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val app = c.applicationContext; val r = goAsync()
        kotlin.concurrent.thread {
            val t = kotlin.concurrent.thread { try { NewsNotice.wake(app) } catch (e: Exception) { } }
            try { t.join(9_000) } finally { r.finish() }
        }
    }
}

/** The phone joins its wake topics at Firebase; the free server forgets its list of phones at every restart, Firebase does not. */
object Topics {
    val ALL = listOf("aq-news", "aq-w15", "aq-w15g", "aq-w60", "aq-w60g")

    /** [notify]: the signal alerts are on; [follow]: their assets; [inds]: assets with indicator alerts only. */
    fun wanted(news: Boolean, notify: Boolean, follow: Set<String>, inds: Set<String>): Set<String> {
        val a = if (notify) follow + inds else inds
        val check = if (a.isEmpty()) null else (if (notify) "aq-w15" else "aq-w60") + (if (a == setOf("XAU")) "g" else "")
        return setOfNotNull(if (news) "aq-news" else null, check)
    }

    /** Off the main thread. Asks Firebase only for what changed, and again once a week or for a new token. */
    fun sync(app: Context, renew: Boolean = false) {
        val p = app.getSharedPreferences("gold_ai_quant", Context.MODE_PRIVATE)
        val want = wanted(p.getBoolean("news_notify", true), p.getBoolean("notify", false), SignalWorker.alertAssets(p) + PriceAlerts.load(p).map { it.asset }, IndicatorAlerts.assets(app))
        val old = p.getLong("topics_at", 0L).let { renew || System.currentTimeMillis() - it > 7 * 86_400_000L }
        val have = if (old) emptySet() else p.getStringSet("topics", null).orEmpty()
        if (!old && have == want) return
        val m = FirebaseMessaging.getInstance(); val w = { t: com.google.android.gms.tasks.Task<Void> -> com.google.android.gms.tasks.Tasks.await(t, 15, java.util.concurrent.TimeUnit.SECONDS) }
        for (t in want - have) w(m.subscribeToTopic(t))
        for (t in (if (old) ALL.toSet() else have) - want) w(m.unsubscribeFromTopic(t))
        p.edit().putStringSet("topics", want).putLong("topics_at", System.currentTimeMillis()).apply()
    }

    /** The server's own wake list is not needed once a check topic is joined. */
    fun joined(p: SharedPreferences) = p.getStringSet("topics", null).orEmpty().any { it != "aq-news" }
}
