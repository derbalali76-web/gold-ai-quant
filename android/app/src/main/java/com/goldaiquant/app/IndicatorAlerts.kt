package com.goldaiquant.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.flow.MutableStateFlow

/** Keeps the trader's indicator alerts on this phone, reads the closed candles HERE (gold with the user's own key, which never
 *  leaves the phone) and writes the notices. The server only wakes the phone, as for every other notice. */
object IndicatorAlerts {
    private const val CHANNEL = "indicators"
    private val LOCK = Any()
    private fun p(ctx: Context) = ctx.getSharedPreferences("schools", Context.MODE_PRIVATE)
    /** Goes up when the list or the log changed, so an open screen reads them again. */
    val version = MutableStateFlow(0)

    fun load(ctx: Context) = AlertRules.parse(p(ctx).getString("ia_list", null))
    fun log(ctx: Context) = AlertRules.parseLog(p(ctx).getString("ia_log", null)).reversed()
    private fun save(ctx: Context, l: List<AlertRules.Alert>) { p(ctx).edit().putString("ia_list", AlertRules.write(l)).apply(); version.value++ }
    private fun day() = java.time.LocalDate.now().toString()
    fun sentToday(ctx: Context): Int = p(ctx).getString("ia_day", null)?.split('|')?.takeIf { it.size == 2 && it[0] == day() }?.get(1)?.toIntOrNull() ?: 0
    /** Assets with an active alert: the server wakes this phone for them even when the other notices are off. */
    fun assets(ctx: Context): Set<String> = load(ctx).filter { it.on }.map { it.asset }.toSet()

    /** False when the list is full or it is there already. */
    fun add(ctx: Context, a: AlertRules.Alert): Boolean = synchronized(LOCK) { val l = load(ctx)
        if (l.size >= AlertRules.MAX || l.any { it.same(a) }) return false
        save(ctx, l + a); true }
    /** On again starts afresh: nothing that happened while it was off is announced. */
    fun set(ctx: Context, id: Long, on: Boolean) = synchronized(LOCK) { save(ctx, load(ctx).map { if (it.id == id) it.copy(on = on, bar = 0, last = 0, ext = 0) else it }) }
    fun remove(ctx: Context, id: Long) = synchronized(LOCK) { save(ctx, load(ctx).filterNot { it.id == id }) }
    /** After any change: the server learns which assets to wake for, and the background check runs. */
    fun changed(ctx: Context) {
        ctx.getSharedPreferences("gold_ai_quant", Context.MODE_PRIVATE).edit().putBoolean("push_dirty", true).apply()
        SignalWorker.schedule(ctx, assets(ctx).isNotEmpty() || ctx.getSharedPreferences("gold_ai_quant", Context.MODE_PRIVATE).let { it.getBoolean("notify", false) || it.getBoolean("te_notify", false) })
        SignalWorker.runNow(ctx)
    }

    private fun marks(ctx: Context, a: AlertRules.Alert, mine: List<Indicators.Id>) =
        AlertRules.needs(a.what, a.asset, mine).joinToString { it.name + SchoolStore.own(ctx, it).toSortedMap() }.hashCode()

    /** Judges every active alert on its last closed candle. Blocking (network); a failed source is tried again next time. */
    fun run(ctx: Context) {
        val mine = SchoolStore.mineInds(ctx); val bars = HashMap<String, Schools.Bars?>()
        for (a in load(ctx)) if (a.on) bars.getOrPut(a.asset + "/" + a.frame) {
            try { LocalDecision.schoolBars(a.asset, a.frame).let { it.slice(maxOf(0, it.n - SchoolTest.WINDOW), it.n) } } catch (_: Exception) { null } }
        val lc = LanguageStore.wrap(ctx, LanguageStore.resolve(ctx))
        val events = ArrayList<AlertRules.Event>()
        synchronized(LOCK) {
            val l = load(ctx)      // again: it may have changed while the candles came
            val next = l.map { a -> val b = bars[a.asset + "/" + a.frame]
                if (!a.on || b == null || b.n == 0) a else AlertRules.read(a.what, a.asset, b, a.frame, mine) { SchoolStore.own(ctx, it) }?.let { r ->
                    val (x, e) = AlertRules.judge(a, r, b.t.last(), marks(ctx, a, mine), b.c.last(), System.currentTimeMillis()); events += e; x } ?: a }
            if (next != l) save(ctx, next)
            if (events.isEmpty()) return
            val n = sentToday(ctx); val quiet = n >= AlertRules.A_DAY || !allowed(ctx)
            p(ctx).edit().putString("ia_log", AlertRules.writeLog(AlertRules.parseLog(p(ctx).getString("ia_log", null)) + events.map { it.copy(quiet = quiet) }))
                .putString("ia_day", day() + "|" + if (quiet) n else n + 1).apply()
            version.value++
            if (quiet) return
        }
        notify(ctx, lc, events)
    }

    /** Notifications are on for the app, and for this kind of them. */
    fun allowed(ctx: Context): Boolean = NotificationManagerCompat.from(ctx).areNotificationsEnabled() &&
        ctx.getSystemService(NotificationManager::class.java).getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE

    // ---------------------------------------------------------------- words
    fun name(ctx: Context, what: String): String = AlertRules.indicator(what)?.let { SchoolStore.name(ctx, it) } ?: when (what) {
        AlertRules.MINE -> ctx.getString(R.string.sch_mine); AlertRules.ALL -> ctx.getString(R.string.sch_merge_s)
        else -> SchoolStore.say(ctx, R.string.sch_a_group, ctx.getString(SchoolStore.family(AlertRules.group(what)!!))) }
    /** ADX and ATR have a word of their own instead of a direction. */
    fun side(ctx: Context, what: String, v: Int): String = ctx.getString(when (AlertRules.indicator(what)) {
        Indicators.Id.ADX -> if (v > 0) R.string.sch_i_strong else R.string.sch_i_weak
        Indicators.Id.ATR -> if (v > 0) R.string.sch_i_high else if (v < 0) R.string.sch_i_low else R.string.sch_i_usual
        else -> SchoolStore.view(v) })
    fun place(ctx: Context, asset: String, frame: String) = ctx.getString(Assets.nameRes(asset)) + " · " + ctx.getString(SchoolStore.frameName(frame))
    /** A line that starts with a Latin name («MACD») is still read from the right in Arabic (owner 2026-12-27). */
    fun rtl(ctx: Context, s: String) = if (ctx.resources.configuration.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL) s.lines().joinToString("\n") { "\u200F" + it } else s
    fun line(ctx: Context, e: AlertRules.Event): String = name(ctx, e.what) + ": " + if (e.ext) ctx.getString(if (e.side > 0) R.string.sch_a_over else R.string.sch_a_under)
        else side(ctx, e.what, e.side) + if (e.was != 0) " " + SchoolStore.say(ctx, R.string.sch_a_was, side(ctx, e.what, e.was).trimEnd(' ', '▲', '▼')) else ""
    /** When the candle closed, on this phone's clock. */
    fun time(e: AlertRules.Event): String { val z = java.time.Instant.ofEpochSecond(e.bar + AlertRules.STEP.getValue(e.frame)).atZone(java.time.ZoneId.systemDefault())
        return "\u2066" + java.time.format.DateTimeFormatter.ofPattern("dd/MM HH:mm", java.util.Locale.US).format(z) + "\u2069" }
    fun foot(ctx: Context, e: AlertRules.Event) = SchoolStore.say(ctx, R.string.sch_a_close, time(e), e.price)

    private fun notify(app: Context, ctx: Context, l: List<AlertRules.Event>) {
        app.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, ctx.getString(R.string.sch_a_title), NotificationManager.IMPORTANCE_HIGH))
        val e = l[0]; val one = l.all { it.asset == e.asset && it.frame == e.frame }
        val title = if (one) place(ctx, e.asset, e.frame) else SchoolStore.say(ctx, R.string.sch_a_many, l.size)
        val body = rtl(ctx, l.joinToString("\n") { (if (one) "" else place(ctx, it.asset, it.frame) + " · ") + line(ctx, it) } + (if (one) "\n" + foot(ctx, e) else "") + "\n" + ctx.getString(R.string.sch_foot))
        val open = PendingIntent.getActivity(app, 31, SchoolsActivity.intent(app, e.asset, e.what, e.frame).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val b = NotificationCompat.Builder(app, CHANNEL).setSmallIcon(R.drawable.ic_stat_aiquant).setColor(0xFFE8BE4A.toInt())
            .setContentTitle(title).setContentText(body.lineSequence().first()).setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(open).setAutoCancel(true).private(app)
        if (one) b.coin(app, e.asset)
        try { NotificationManagerCompat.from(app).notify(("ia" + e.at).hashCode(), b.build()) } catch (_: SecurityException) { }
    }
}
