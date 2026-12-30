package com.goldaiquant.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/** Background check (every 15 min): announces a NEW validated BUY/SELL once. Never trades, never shows numbers it
 *  did not receive from the server. */
class SignalWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        LanguageStore.applyToApp(applicationContext)   // 2026-12-21: the chosen language, not the phone's
        if (!Account.entitled(applicationContext)) return Result.success()   // owner 2026-12-20: notifications are for subscribers
        val r = work()
        // 2026-12-27: the source had not published the closed candle yet (gold is often a moment late): look again soon
        for (k in 1..4) { if (!AlertRules.late(IndicatorAlerts.load(applicationContext), System.currentTimeMillis() / 1000)) break
            kotlinx.coroutines.delay(30_000)
            try { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { IndicatorAlerts.run(applicationContext) } } catch (e: Exception) { } }
        val p = applicationContext.getSharedPreferences("gold_ai_quant", Context.MODE_PRIVATE)
        if (p.getBoolean("push_dirty", false)) {
            p.edit().putBoolean("push_dirty", false).apply()
            try { Push.sync(applicationContext) } catch (e: Exception) { }
        }
        return r
    }

    private suspend fun work(): Result {
        // owner 2026-12-26: «تنبيهات المؤشرات» first (they wait for nothing else), whatever the other switches say
        if (IndicatorAlerts.assets(applicationContext).isNotEmpty()) try {
            LocalDecision.load(applicationContext.getSharedPreferences("gold_ai_quant", Context.MODE_PRIVATE), applicationContext)
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { IndicatorAlerts.run(applicationContext) }
            AlertRules.nextClose(IndicatorAlerts.load(applicationContext), System.currentTimeMillis() / 1000)?.let { wakeAt(applicationContext, it + 20) }
        } catch (e: Exception) { }
        LedgerPlans.refresh(force = true)   // 2026-12-08: alerts follow the recorded plan too
        val prefs = applicationContext.getSharedPreferences("gold_ai_quant", Context.MODE_PRIVATE)
        if (prefs.getBoolean("te_notify", false)) try { checkTrade(prefs) } catch (e: Exception) { }
        // owner 2026-12-21 (mockup «نعم»): «لماذا تحرّك السعر؟» — one notice per sharp move the market note explains
        try { for (a in alertAssets(prefs)) checkMarketMove(prefs, a) } catch (e: Exception) { }
        // owner 2026-12-23 («اشعار اذا تغيرت منطقة الشراء او البيع»): the recorded HOURS plan's zone changed
        LocalDecision.load(prefs, applicationContext)   // the live gold price and candles the card's verdict needs
        try { for (a in alertAssets(prefs)) checkPlanZone(prefs, a) } catch (e: Exception) { }
        // owner 2026-12-21 (mockup «نعم»): the morning summary, whatever the other alert switches say
        try { if (MorningBrief.due(prefs)) sendMorning(prefs) } catch (e: Exception) { }
        // 2026-12-10 (owner «لم يعطي التطبيق اي اشعار ماذا حدث»): news alerts no longer depend on signal alerts
        if (!prefs.getBoolean("notify", false)) {
            // 2026-12-27: a phone with indicator alerts only was forgotten by the server after each of its restarts
            if (IndicatorAlerts.assets(applicationContext).isNotEmpty()) try { Push.sync(applicationContext) } catch (e: Exception) { }
            try { LocalDecision.load(prefs, applicationContext); news(prefs, emptyMap()) } catch (e: Exception) { }; return Result.success() }
        val url = prefs.getString("server_url", null) ?: return Result.success()
        LocalDecision.load(prefs, applicationContext)
        val api = ApiClient(url, prefs.getString("token", "") ?: "")
        try { Push.sync(applicationContext) } catch (e: Exception) { }  // re-registers after a server restart
        // owner 2026-12-05: the server only wakes this phone («افحص الآن»); every notification is computed and written
        // here — price alerts, zones, ideas, signals — whether the wake-up came from the server or the 15-min timer
        val pushOn = false
        val follow = alertAssets(prefs)
        val alerts = if (pushOn) emptyList() else PriceAlerts.load(prefs)
        // bitcoin trend (altcoin filter), calendar (event filter), crowding and the public record: same inputs as the screen
        try { IdeaCtx.refresh(prefs, needBtc = follow.any { it in SimpleAdvice.FOLLOWS_BTC }) } catch (e: Exception) { }
        val quotes = mutableMapOf<String, Double>()
        for (asset in follow + alerts.map { it.asset }.toSet()) {  // followed markets + markets with a "Alert me" alert
            val f = try { api.decision("LIVE", 0, asset) } catch (e: Exception) { continue }
            if (asset in follow) f.decision.quote?.let { quotes[asset] = it }
            if (asset == "BTC") prefs.edit().putString("last_decision_BTC", f.raw).putLong("ctx_btc_at", System.currentTimeMillis()).apply()
            if (asset in follow) check(prefs, asset, f, pushOn)
            if (asset in follow) try { checkIdea(prefs, asset, f) } catch (e: Exception) { }
            if (asset in follow) try { checkZone(prefs, asset, f) } catch (e: Exception) { }
            if (asset in follow) try { LocalView.put(asset, f.decision); checkZones(prefs, asset, f.decision.quote) } catch (e: Exception) { }
            if (!pushOn) checkPriceAlerts(prefs, asset, f)
            try { checkCostNear(prefs, asset, f) } catch (e: Exception) { }
        }
        try { news(prefs, quotes) } catch (e: Exception) { }   // 2026-12-10: news before / after a major release
        try { PriceWidget.refresh(applicationContext) } catch (e: Exception) { }
        return Result.success()
    }

    private fun news(prefs: android.content.SharedPreferences, quotes: Map<String, Double>) {
        if (!prefs.getBoolean("news_notify", true)) return
        val ctx = LanguageStore.wrap(applicationContext, LanguageStore.resolve(applicationContext))
        // a price that failed from the server comes from the last 1-minute bar (crypto) / cached bar (gold)
        val now = System.currentTimeMillis() / 1000
        val q = quotes.toMutableMap()
        for (a in alertAssets(prefs)) if (a !in q) LocalDecision.alertBars(a, now - 3 * 3600, now).lastOrNull()?.let { q[a] = it.c }
        // 2026-12-23: notifications not allowed → nothing is marked «sent» (it was marked, then dropped for good)
        if (!ready(ctx)) { NewsAlerts.refresh(prefs); NewsAlerts.nextWake(prefs)?.let { wakeAt(applicationContext, it) }; return }
        val notes = NewsAlerts.run(ctx, prefs, q) { a, t -> LocalDecision.alertBars(a, t - 3600, now).lastOrNull { it.t < t }?.c }
        NewsAlerts.nextWake(prefs)?.let { wakeAt(applicationContext, it) }
        if (notes.isEmpty()) return
        val open = PendingIntent.getActivity(applicationContext, 11,
            Intent(applicationContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE)
        for (n in notes) {
            val b = NotificationCompat.Builder(applicationContext, CHANNEL).setSmallIcon(R.drawable.ic_stat_aiquant).setColor(0xFFE8BE4A.toInt())
                .setSubText(ctx.getString(R.string.nw_sub)).setContentTitle(n.title).setContentText(n.text.lineSequence().first())
                .setStyle(NotificationCompat.BigTextStyle().bigText(n.text)).setContentIntent(open).setAutoCancel(true)
                .private(applicationContext).build()
            NotificationManagerCompat.from(applicationContext).notify(n.id, b)
        }
    }

    private fun check(prefs: android.content.SharedPreferences, asset: String, f: Fetched, pushOn: Boolean = false) {
        val sfx = if (asset == "XAU") "" else "_$asset"
        val label = if (asset == "XAU") "XAU/USD" else "$asset/USD"
        // 1) a NEW validated recommendation (only ever exists after out-of-sample validation)
        val last = prefs.getString("notified$sfx", "")!!.split(';').filter { it.contains('=') }
            .associate { it.substringBefore('=') to it.substringAfter('=') }
        val (fresh, memory) = SignalWatch.diff(f.decision, last)
        prefs.edit().putString("notified$sfx", memory.entries.joinToString(";") { "${it.key}=${it.value}" })
            .putString(if (asset == "XAU") "last_decision" else "last_decision_$asset", f.raw)
            .putLong("last_received", System.currentTimeMillis()).apply()
        if (fresh.isNotEmpty() && !pushOn) notify(fresh, label)
        val day = java.time.LocalDate.now().toString()
        val b = f.decision.brief
        if (b != null && !f.decision.marketClosed) {
            // 2) scenario triggered: the last closed hour broke a level (once per level and hour)
            val seen = prefs.getString("events$sfx", "")!!.split(';').filter { it.startsWith(day) }.toMutableSet()
            b.events.forEach { e ->
                val key = "$day|${e.hourUtc}|${e.kind}|${e.levelName}"
                seen += key  // owner 2026-11-25: no «scenario triggered» text any more; the idea alerts replace it
            }
            prefs.edit().putString("events$sfx", seen.joinToString(";")).apply()
            // 3) price reached a watch level of today's scenarios (once per level per day)
            val price = f.decision.quote
            val pk = "last_price$sfx"
            val prev = if (prefs.contains(pk)) prefs.getFloat(pk, 0f).toDouble() else null
            if (price != null && prev != null) {
                val done = prefs.getString("level_alerts$sfx", "")!!.split(';').filter { it.startsWith(day) }.toMutableSet()
                b.scenarios.forEach { sc ->
                    val key = "$day|${sc.kind}|${sc.triggerLevel}"
                    if (SignalWatch.crossed(sc, prev, price) && key !in done) { done += key; notifyLevel(sc, label) }
                }
                prefs.edit().putString("level_alerts$sfx", done.joinToString(";")).apply()
            }
            if (price != null) prefs.edit().putFloat(pk, price.toFloat()).apply()
            // 4) once a day, in the morning: today's plan for this asset
            if (java.time.LocalTime.now().hour >= 7 && prefs.getString("brief_day$sfx", "") != day) {
                prefs.edit().putString("brief_day$sfx", day).apply()
                notifyBrief(b, label)
            }
        }
    }

    /** Opportunity idea of the HOURS card for the user's own position (cash / holder) on this asset: sent once,
     *  then one follow-up when it ends (target, failed, expired). See IdeaAlerts. */
    private fun checkIdea(prefs: android.content.SharedPreferences, asset: String, f: Fetched) { synchronized(LOCK) {
        val price = f.decision.quote ?: return
        val hold = false   // owner 2026-12-30: no cash / holder choice any more
        val n = IdeaAlerts.now(f.decision, asset, hold, price, prefs, alert = true) ?: return
        val key = "idea_${asset}_" + if (hold) "H" else "C"
        val ck = "idea_cool_$asset"
        val prev = IdeaAlerts.decode(prefs.getString(key, null))
        val nowMs = System.currentTimeMillis()
        var st = IdeaAlerts.step(prev, prefs.getLong(ck, 0L), n, price, nowMs)
        // 2026-12-04: a new idea must still be there CONFIRM_MS later before it is announced (no flicker alerts)
        val pk = key + "_pend"
        if (st.msg == IdeaAlerts.Msg.NEW && st.idea != null) {
            val (send, pend) = IdeaAlerts.confirm(prefs.getString(pk, null), st.idea!!.kind, nowMs)
            prefs.edit().putString(pk, pend).apply()
            if (!send) st = IdeaAlerts.Step(null, null, prev, prefs.getLong(ck, 0L))
        } else if (st.msg == null && prev?.kind != n.idea.kind) {
            // keep a pending marker only while the same idea is still on screen
            val pend = prefs.getString(pk, null)
            if (pend != null && !pend.startsWith(n.idea.kind.name + "|")) prefs.edit().remove(pk).apply()
        }
        prefs.edit().putString(key, IdeaAlerts.encode(st.state)).putLong(ck, st.coolUntil).apply()
        // automatic test trades (owner 2026-11-27): sell those that reached the target, record a new buy-now
        Journal.closeReached(prefs, asset, price).forEach { t ->
            AutoSell.notify(applicationContext, t); prefs.edit().putBoolean("push_dirty", true).apply()
        }
        if (st.msg == IdeaAlerts.Msg.NEW && st.idea?.kind == SimpleAdvice.Kind.BUY_NOW && !hold &&
            Journal.addAuto(prefs, asset, price) != null) prefs.edit().putBoolean("push_dirty", true).apply()
        val m = st.msg ?: return
        val a = st.idea ?: return
        val ctx = LanguageStore.wrap(applicationContext, LanguageStore.resolve(applicationContext))
        if (!ready(ctx)) return
        val p = { v: Double? -> v?.let { Assets.fmt(it) } ?: "—" }
        val name = ctx.getString(Assets.shortNameRes(asset))
        val title = ctx.getString(if (hold) R.string.ia_t_hold else R.string.ia_t_cash, name)
        val body = when (m) {
            IdeaAlerts.Msg.NEW -> when (a.kind) {
                SimpleAdvice.Kind.BUY_NOW -> ctx.getString(R.string.ia_buy, p(a.price), p(a.sellAt), p(a.stop)) +
                    (n.idea.support?.let { s -> " " + ctx.getString(R.string.ia_sup_now_add,
                        ctx.getString(if (s.strong) R.string.sa_sup_strong else R.string.sa_sup_weak), Widgets.pct(n.idea.pBounce)) } ?: "")
                SimpleAdvice.Kind.WAIT_DIP -> (n.idea.support?.let { s -> ctx.getString(R.string.ia_sup_dip, p(a.buyAt),
                        ctx.getString(if (s.strong) R.string.sa_sup_strong else R.string.sa_sup_weak),
                        Widgets.pct(n.idea.pReach), Widgets.pct(n.idea.pBounce), p(a.sellAt)) }
                    ?: ctx.getString(R.string.ia_dip, p(a.buyAt), p(a.sellAt))) +
                    when (n.idea.note) {
                        SimpleAdvice.Note.BTC_DOWN -> " " + ctx.getString(R.string.sa_note_btc)
                        SimpleAdvice.Note.SELLERS -> " " + ctx.getString(R.string.sa_note_sellers,
                            Math.round((f.decision.buyPressure4h ?: 0.0) * 100).toInt())
                        null -> ""
                    }
                SimpleAdvice.Kind.WAIT -> ctx.getString(R.string.ia_wait, p(a.buyAt))
                SimpleAdvice.Kind.HOLD_SELL_ABOVE -> ctx.getString(R.string.ia_keep, p(a.sellAt), p(a.stop))
                SimpleAdvice.Kind.SELL_REBUY -> ctx.getString(R.string.ia_sell, p(a.price), p(a.buyAt), p(a.stop))
                else -> return
            }
            IdeaAlerts.Msg.UPDATED -> {
                val b = st.before ?: return
                val parts = mutableListOf<String>()
                fun mv(x: Double?, y: Double?) = x != y
                when (a.kind) {
                    SimpleAdvice.Kind.BUY_NOW, SimpleAdvice.Kind.HOLD_SELL_ABOVE ->
                        if (mv(a.sellAt, b.sellAt)) parts += ctx.getString(R.string.ia_upd_target, p(a.sellAt), p(b.sellAt))
                    SimpleAdvice.Kind.WAIT_DIP -> {
                        if (mv(a.buyAt, b.buyAt)) parts += ctx.getString(R.string.ia_upd_buy, p(a.buyAt), p(b.buyAt))
                        if (mv(a.sellAt, b.sellAt)) parts += ctx.getString(R.string.ia_upd_target, p(a.sellAt), p(b.sellAt))
                    }
                    else -> if (mv(a.buyAt, b.buyAt)) parts += ctx.getString(R.string.ia_upd_buy, p(a.buyAt), p(b.buyAt))
                }
                if (mv(a.stop, b.stop) && a.stop != null) parts += ctx.getString(R.string.ia_upd_cancel, p(a.stop), p(b.stop))
                if (parts.isEmpty()) return
                ctx.getString(R.string.ia_upd_head) + "\n" + parts.joinToString("\n")
            }
            IdeaAlerts.Msg.WITHDRAWN -> if (a.kind == SimpleAdvice.Kind.SELL_REBUY)
                ctx.getString(R.string.ia_withdrawn_sell, p(a.buyAt), p(a.stop))
                else ctx.getString(R.string.ia_withdrawn_buy, p(a.sellAt), p(a.stop))
            IdeaAlerts.Msg.TARGET -> if (a.kind == SimpleAdvice.Kind.SELL_REBUY) ctx.getString(R.string.ia_tgt_rebuy, p(a.buyAt))
                else ctx.getString(R.string.ia_tgt, p(a.sellAt))
            IdeaAlerts.Msg.FAILED_STOP -> ctx.getString(R.string.ia_fail_stop, p(a.stop))
            IdeaAlerts.Msg.FAILED_TURN -> ctx.getString(R.string.ia_fail_turn)
            IdeaAlerts.Msg.EXPIRED -> ctx.getString(R.string.ia_expired)
        }
        val text = body + "\n" + ctx.getString(R.string.ia_note)
        val open = PendingIntent.getActivity(applicationContext, 9,
            Intent(applicationContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE)
        val n2 = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_aiquant).setColor(0xFFE8BE4A.toInt()).setContentTitle(title)
            .setContentText(body).setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .coin(applicationContext, asset).setContentIntent(open).setAutoCancel(true).private(applicationContext).build()
        NotificationManagerCompat.from(applicationContext).notify("idea$asset${a.at}$m".hashCode(), n2)
    } }

    /** One-shot "Alert me" alerts: fire once when the price is at/through the level, then removed. */
    private fun checkPriceAlerts(prefs: android.content.SharedPreferences, asset: String, f: Fetched) {
        val price = f.decision.quote ?: return
        if (f.decision.marketClosed) return
        val all = PriceAlerts.load(prefs)
        val mine = all.filter { it.asset == asset }
        if (mine.isEmpty()) return
        val ns = System.currentTimeMillis() / 1000
        val lk = "alert_last_$asset"
        val last = prefs.getLong(lk, 0L)
        val since = mine.minOf { maxOf(last, it.at) }
        val bars = if (since > 0 && mine.any { !PriceAlerts.reached(it, price) }) LocalDecision.alertBars(asset, since, ns) else emptyList()
        prefs.edit().putLong(lk, ns).apply()
        val hit = PriceAlerts.hits(mine, price, bars, last)
        if (hit.isEmpty()) return
        PriceAlerts.save(prefs, all - hit.toSet())
        val ctx = LanguageStore.wrap(applicationContext, LanguageStore.resolve(applicationContext))
        if (!ready(ctx)) return
        val label = if (asset == "XAU") "XAU/USD" else "$asset/USD"
        val p2 = { v: Double -> Assets.fmt(v) }
        val open = PendingIntent.getActivity(applicationContext, 5,
            Intent(applicationContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE)
        hit.forEach { a ->
            val n = NotificationCompat.Builder(applicationContext, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_aiquant).setColor(0xFFE8BE4A.toInt())
                .setContentTitle(ctx.getString(R.string.notif_price_title, label, p2(a.price)))
                .setContentText(ctx.getString(R.string.notif_price_text, a.label, p2(price)))
                .setStyle(NotificationCompat.BigTextStyle().bigText(ctx.getString(R.string.notif_price_text, a.label, p2(price))))
                .coin(applicationContext, asset).setContentIntent(open).setAutoCancel(true).private(applicationContext).build()
            NotificationManagerCompat.from(applicationContext).notify(a.key.hashCode(), n)
        }
    }

    /** A NEW experimental trade in the public ledger: announced once (by its ledger line number). */
    private suspend fun checkTrade(prefs: android.content.SharedPreferences) {
        val body = TrustLedger.fetch(TradeOpp.URL) ?: return
        val st = TradeOpp.parse(body) ?: return
        prefs.edit().putString("te_state", body).apply()
        val o = st.active ?: return
        if (prefs.getInt("te_notified", 0) >= o.seq) return
        prefs.edit().putInt("te_notified", o.seq).apply()
        val ctx = LanguageStore.wrap(applicationContext, LanguageStore.resolve(applicationContext))
        if (!ready(ctx)) return
        val p0 = { v: Double -> String.format(java.util.Locale.US, "%,.0f", v) }
        val text = ctx.getString(R.string.te_notif_text, p0(o.limit), p0(o.target), p0(o.stop))
        val open = PendingIntent.getActivity(applicationContext, 7,
            Intent(applicationContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_aiquant).setColor(0xFFE8BE4A.toInt()).setContentTitle(ctx.getString(R.string.te_notif_title))
            .setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .coin(applicationContext, "BTC").setContentIntent(open).setAutoCancel(true).private(applicationContext).build()
        NotificationManagerCompat.from(applicationContext).notify(("te" + o.seq).hashCode(), n)
    }

    /** 2026-12-09 (owner): a new hours forecast in the public record (one per asset, VIEW-1.1) — once per recorded
     *  forecast, only while it is fresh (≤ 2 h), at most one every 3 h per asset. */
    private fun checkOpportunity(prefs: android.content.SharedPreferences, asset: String, price: Double?) {
        val now = System.currentTimeMillis()
        val hold = false   // owner 2026-12-30: no cash / holder choice any more
        val p = LedgerPlans.current(asset, hold, now, price, allowLocal = false) ?: return   // alerts: recorded only
        if (!p.view || p.level == null || p.forecast == null || p.finished != null || now - p.at > 2 * 3_600_000L) return
        // nothing to tell when the price is already within the minimum gap of the level (15 USD gold / 0.65 %)
        val gap = if (asset == "XAU") 15.0 else p.level * 0.0065
        if (price != null && kotlin.math.abs(price - p.level) < gap) return
        val key = "vw_notified_$asset"
        if (prefs.getInt(key, 0) >= p.seq || now - prefs.getLong(key + "_at", 0L) < 3 * 3_600_000L) return
        prefs.edit().putInt(key, p.seq).putLong(key + "_at", now).apply()
        val ctx = LanguageStore.wrap(applicationContext, LanguageStore.resolve(applicationContext))
        if (!ready(ctx)) return
        val name = ctx.getString(Assets.nameRes(asset))
        val lv = Assets.fmt(p.level, group = true)
        val down = p.forecast == "DOWN"
        val title = ctx.getString(if (down) R.string.vw_n_down else R.string.vw_n_up, name, lv)
        val line = ctx.getString(when {
            !hold && down -> R.string.vw_wait; !hold -> R.string.vw_buy_now; down -> R.string.vw_sell_now_better
            else -> R.string.vw_keep })
        val text = line + " · " + ctx.getString(R.string.vw_n_chances, Math.round((p.reach ?: 0.0) * 100).toInt(),
            Math.round(p.bounce ?: 0.0).toInt())
        val open = PendingIntent.getActivity(applicationContext, 9,
            Intent(applicationContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_aiquant).setColor(0xFFE8BE4A.toInt()).setContentTitle(title)
            .setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .coin(applicationContext, asset).setContentIntent(open).setAutoCancel(true).private(applicationContext).build()
        NotificationManagerCompat.from(applicationContext).notify(("vw$asset" + p.seq).hashCode(), n)
    }

    private suspend fun sendMorning(prefs: android.content.SharedPreferences) {
        val ctx = LanguageStore.wrap(applicationContext, LanguageStore.resolve(applicationContext))
        if (!ready(ctx)) return
        val list = MorningBrief.assets(alertAssets(prefs).ifEmpty { setOf("XAU") })
        if (list.isEmpty()) return
        val now = System.currentTimeMillis()
        val f = { a: String, v: Double -> "\u2066" + Assets.fmt(v, group = true) + "\u2069" }
        val first = list.first()
        val firstPrice = LedgerPlans.current(first, false, now, null, allowLocal = false)?.price
        val lines = mutableListOf<String>()
        try { MarketBrief.fetch(applicationContext, first) } catch (e: Exception) { null }?.let { n ->
            val w = MorningBrief.firstSentence(n.why.ifBlank { n.whyTitle })
            if (w.isNotBlank()) lines += ctx.getString(R.string.mb_market, w)
        }
        for (a in list) {
            val c = LedgerPlans.current(a, false, now, null, allowLocal = false)
            val h = LedgerPlans.current(a, true, now, null, allowLocal = false)
            val gap = { e: Double -> if (a == "XAU") 15.0 else e * 0.0065 }
            val parts = mutableListOf<String>()
            if (c != null && c.view && c.finished == null) when (c.kind) {
                SimpleAdvice.Kind.BUY_NOW -> (c.buyAt ?: c.price)?.let { e -> parts += ctx.getString(R.string.mb_buy_now, f(a, e + gap(e))) }
                SimpleAdvice.Kind.WAIT_DIP -> c.buyAt?.let { parts += ctx.getString(R.string.mb_buy_near, f(a, it)) }
                else -> {}
            }
            if (h != null && h.view && h.finished == null) when (h.kind) {
                SimpleAdvice.Kind.SELL_REBUY -> (h.sellAt ?: h.price)?.let { e -> parts += ctx.getString(R.string.mb_sell_now, f(a, e - gap(e))) }
                SimpleAdvice.Kind.HOLD_SELL_ABOVE -> h.sellAt?.let { parts += ctx.getString(R.string.mb_sell_near, f(a, it)) }
                else -> {}
            }
            val px = (c?.price ?: h?.price)?.let { " " + f(a, it) } ?: ""
            val zone = parts.joinToString(" · ").ifBlank { ctx.getString(R.string.mb_no_zone) }
            lines += ctx.getString(Assets.nameRes(a)) + px + ": " + zone
        }
        val day = try { MorningBrief.yesterday(OurTrades.load(OurTrades.URL), OurTrades.load(OurTrades.SELLS_URL)) } catch (e: Exception) { null }
        if (day != null) lines += ctx.getString(R.string.mb_yesterday, day.wins, day.losses,
            "\u2066" + (if (day.net >= 0) "+" else "") + "%.1f".format(java.util.Locale.US, day.net) + "%\u2069")
        lines += ctx.getString(R.string.mb_foot)
        val title = ctx.getString(R.string.mb_hello, ctx.getString(Assets.nameRes(first)) + (firstPrice?.let { " " + f(first, it) } ?: ""))
        val body = lines.joinToString("\n")
        val open = PendingIntent.getActivity(applicationContext, 14,
            Intent(applicationContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_aiquant).setColor(0xFFE8BE4A.toInt()).setContentTitle(title)
            .setContentText(lines.first()).setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .coin(applicationContext, first).setContentIntent(open).setAutoCancel(true).private(applicationContext).build()
        NotificationManagerCompat.from(applicationContext).notify(7001, n)
        MorningBrief.markSent(prefs)
    }

    /** One notice when the price ENTERS the buy or the sell zone, for everybody (owner 2026-12-30, mockup «نعم»: «يصل إشعار الشراء
     *  وإشعار البيع للجميع، كلٌّ عندما يدخل السعر منطقته»): the hours, and the week or month when that tab is the chosen one. The same
     *  zone is not announced again within 6 hours (hours) or a week. Nothing around a big release, nothing while the price is between
     *  the zones — trades the frozen record opens there stay in the record without a notice. */
    private fun checkZones(prefs: android.content.SharedPreferences, asset: String, price: Double?) {
        price ?: return
        val now = System.currentTimeMillis()
        val event = SimpleAdvice.eventSoon(IdeaCtx.calendar(prefs)) != null
        for (hz in setOf("HOURS", prefs.getString("horizon", "HOURS") ?: "HOURS")) {
            val f = NowZones.frame(asset, hz, price, now, allowLocal = false)
            val st = NowZones.state(f, asset, price, event)
            val buy = st == NowZones.S.BUY
            val z = (if (buy) f.buy else if (st == NowZones.S.SELL) f.sell else null) ?: continue
            val key = "nz_last_${asset}_${hz}_" + if (buy) "B" else "S"
            val last = prefs.getString(key, null)?.split('|')
            if (NowZones.again(last?.getOrNull(0)?.toDoubleOrNull(), last?.getOrNull(1)?.toLongOrNull(), z.level, asset, hz, now)) continue
            val ctx = LanguageStore.wrap(applicationContext, LanguageStore.resolve(applicationContext))
            if (!ready(ctx)) return
            prefs.edit().putString(key, "${z.level}|$now").apply()
            val iso = { t: String -> "\u2066" + t + "\u2069" }
            val zone = iso(Assets.fmt(z.lo, group = true) + " – " + Assets.fmt(z.hi, group = true))
            val frame = if (hz == "HOURS") "" else " · " + ctx.getString(if (hz == "WEEK") R.string.h_week else R.string.h_month)
            val title = ctx.getString(if (buy) R.string.nz_n_buy else R.string.nz_n_sell, ctx.getString(Assets.nameRes(asset))) + frame
            val body = ctx.getString(R.string.nz_n_body, iso(Assets.fmt(price, group = true)), zone) + "\n" +
                ctx.getString(if (hz == "HOURS" && z.recorded) R.string.tr_foot else R.string.kp_foot)
            post(("nz$asset$hz" + (if (buy) "B" else "S")).hashCode(), asset, title, body)
        }
    }

    private fun post(id: Int, asset: String, title: String, body: String) {
        val open = PendingIntent.getActivity(applicationContext, 12,
            Intent(applicationContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(applicationContext, CHANNEL).setSmallIcon(R.drawable.ic_stat_aiquant).setColor(0xFFE8BE4A.toInt())
            .setContentTitle(title).setContentText(body.lineSequence().first()).setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .coin(applicationContext, asset).setContentIntent(open).setAutoCancel(true).private(applicationContext).build()
        NotificationManagerCompat.from(applicationContext).notify(id, n)
    }

    /** owner 2026-12-23 («اشعار اذا تغيرت منطقة الشراء او البيع»): the hours zones moved by a third of the usual distance since the last
     *  notice — both in one notice since 2026-12-30, at most one every 3 hours, none while the price is in a zone (that one is announced). */
    private suspend fun checkPlanZone(prefs: android.content.SharedPreferences, asset: String) {
        val now = System.currentTimeMillis()
        val f = NowZones.frame(asset, "HOURS", null, now, allowLocal = false)
        if (f.buy == null && f.sell == null) return
        val key = "nz_zones_$asset"
        val last = prefs.getString(key, null)?.split('|')
        val mine = "${f.buy?.level ?: ""}|${f.sell?.level ?: ""}|$now"
        if (last == null) { prefs.edit().putString(key, mine).apply(); return }
        if (!NowZones.moved(last.getOrNull(0)?.toDoubleOrNull(), last.getOrNull(1)?.toDoubleOrNull(), f, asset) ||
            now - (last.getOrNull(2)?.toLongOrNull() ?: 0L) < 3 * 3_600_000L) return
        val price = try { MarketClient.livePrice(asset) } catch (e: Exception) { null } ?: return
        if (NowZones.state(f, asset, price) != NowZones.S.WAIT) return
        val ctx = LanguageStore.wrap(applicationContext, LanguageStore.resolve(applicationContext))
        if (!ready(ctx)) return
        prefs.edit().putString(key, mine).apply()
        val z = { s: NowZones.Side? -> s?.let { "\u2066" + Assets.fmt(it.lo, group = true) + " – " + Assets.fmt(it.hi, group = true) + "\u2069" } ?: "—" }
        post(("pz$asset").hashCode(), asset, ctx.getString(R.string.nz_ch_t, ctx.getString(Assets.shortNameRes(asset))),
            ctx.getString(R.string.nz_ch_b, z(f.buy), z(f.sell)))
    }

    private fun ready(ctx: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(applicationContext,
                android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        applicationContext.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL, ctx.getString(R.string.notif_channel), NotificationManager.IMPORTANCE_HIGH))
        return true
    }

    /** push.zone_update, on the phone: the price is inside a support / resistance zone of the hourly levels — what
     *  breaks it and what holds it (watch text). Once per zone per day, at most 4 per asset per day. */
    /** 2026-12-07: «سعر شرائي» set and the price already covered 80 % of the way to the sell target: one notice
     *  per buy price (a new price starts again). The target itself keeps its own price alert. */
    private fun checkCostNear(prefs: android.content.SharedPreferences, asset: String, f: Fetched) {
        val d = f.decision
        if (d.marketClosed) return
        val cost = CostBasis.get(prefs, asset) ?: return
        val px = d.quote ?: return
        val tgt = CostBasis.target(asset, cost)
        if (!CostBasis.near(cost, tgt, px)) return
        val k = "cost_near_$asset"
        if (prefs.getString(k, null) == cost.toString()) return
        prefs.edit().putString(k, cost.toString()).apply()
        val ctx = LanguageStore.wrap(applicationContext, LanguageStore.resolve(applicationContext))
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(applicationContext,
                android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val title = ctx.getString(R.string.notif_cost_near_title, Assets.pair(asset))
        val text = ctx.getString(R.string.notif_cost_near_text, Assets.fmt(px), Assets.fmt(tgt),
            String.format(java.util.Locale.US, "%+.2f%%", CostBasis.netPct(asset, cost, px)))
        applicationContext.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("signals", ctx.getString(R.string.notif_channel), NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(applicationContext, 8,
            Intent(applicationContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(applicationContext, "signals").setSmallIcon(R.drawable.ic_stat_aiquant).setColor(0xFFE8BE4A.toInt())
            .setContentTitle(title).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .coin(applicationContext, asset).setContentIntent(open).setAutoCancel(true).setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(NotificationCompat.Builder(applicationContext, "signals").setSmallIcon(R.drawable.ic_stat_aiquant).setColor(0xFFE8BE4A.toInt())
                .setContentTitle("AI QUANT").setContentText(ctx.getString(R.string.notif_locked)).build())
            .build()
        NotificationManagerCompat.from(applicationContext).notify("costnear$asset".hashCode(), n)
    }

    private fun checkZone(prefs: android.content.SharedPreferences, asset: String, f: Fetched) {
        val d = f.decision
        if (d.marketClosed) return
        val z = Zones.update(d) ?: return
        val day = java.time.LocalDate.now(java.time.ZoneOffset.UTC).toString()
        val k = "zones_$asset"
        val seen = (prefs.getString(k, "") ?: "").split(';').filter { it.startsWith(day) }
        val key = "$day|${z.name}|${z.low}"
        if (key in seen || seen.size >= 4) return
        prefs.edit().putString(k, (seen + key).joinToString(";")).apply()
        val ctx = LanguageStore.wrap(applicationContext, LanguageStore.resolve(applicationContext))
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(applicationContext,
                android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val label = Assets.pair(asset)
        val p2 = { v: Double -> Assets.fmt(v) }
        val title = ctx.getString(R.string.notif_zone_title, label)
        val text = ctx.getString(if (z.support) R.string.notif_zone_sup_text else R.string.notif_zone_res_text,
            p2(z.low) + "–" + p2(z.high), p2(z.next), p2(z.other))
        applicationContext.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("signals", ctx.getString(R.string.notif_channel), NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(applicationContext, 7,
            Intent(applicationContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(applicationContext, "signals").setSmallIcon(R.drawable.ic_stat_aiquant).setColor(0xFFE8BE4A.toInt())
            .setContentTitle(title).setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .coin(applicationContext, asset).setContentIntent(open).setAutoCancel(true).setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(NotificationCompat.Builder(applicationContext, "signals").setSmallIcon(R.drawable.ic_stat_aiquant).setColor(0xFFE8BE4A.toInt())
                .setContentTitle("AI QUANT").setContentText(ctx.getString(R.string.notif_locked)).build())
            .build()
        NotificationManagerCompat.from(applicationContext).notify("zone$asset$key".hashCode(), n)
    }

    private suspend fun checkMarketMove(prefs: android.content.SharedPreferences, asset: String) {
        val n = MarketBrief.fetch(applicationContext, asset) ?: return
        if (!n.state.startsWith("MOVE") || prefs.getString("mk_seen_$asset", null) == n.id) return
        if (java.time.Duration.between(n.at, java.time.Instant.now()).toMinutes() > 120) return
        // owner 2026-12-22 («لا تتكرر»): one notice per move — the same direction on the same asset is the same story
        // for 12 hours (the server may write a fresh note every hour while the move lasts); a reversal is news
        val nowS = System.currentTimeMillis() / 1000
        val lastDir = prefs.getString("mk_dir_$asset", null)
        val lastAt = prefs.getLong("mk_dir_at_$asset", 0L)
        prefs.edit().putString("mk_seen_$asset", n.id).apply()
        if (lastDir == n.state && nowS - lastAt < 12 * 3600) return
        prefs.edit().putString("mk_dir_$asset", n.state).putLong("mk_dir_at_$asset", nowS).apply()
        val ctx = applicationContext
        ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("signals", ctx.getString(R.string.notif_channel), NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(ctx, 8, Intent(ctx, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE)
        val title = (if (n.state == "MOVE_UP") "⬆ " else "⬇ ") + ctx.getString(Assets.nameRes(asset)) +
            (n.movePct?.let { String.format(java.util.Locale.US, " %+.1f%%", it) } ?: "")
        val b = NotificationCompat.Builder(ctx, "signals").setSmallIcon(R.drawable.ic_stat_aiquant).setColor(0xFFE8BE4A.toInt())
            .setContentTitle(title).setContentText(n.why).setStyle(NotificationCompat.BigTextStyle().bigText(n.whyTitle + "\n" + n.why))
            .coin(ctx, asset).setContentIntent(open).setAutoCancel(true).setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(NotificationCompat.Builder(ctx, "signals").setSmallIcon(R.drawable.ic_stat_aiquant).setColor(0xFFE8BE4A.toInt())
                .setContentTitle("AI QUANT").setContentText(ctx.getString(R.string.notif_locked)).build())
            .build()
        NotificationManagerCompat.from(ctx).notify("mk$asset".hashCode(), b)
    }

    private fun notify(signals: List<SignalWatch.Signal>, label: String) {
        val ctx = LanguageStore.wrap(applicationContext, LanguageStore.resolve(applicationContext))
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(applicationContext,
                android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val nm = applicationContext.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, ctx.getString(R.string.notif_channel),
            NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(applicationContext, 0,
            Intent(applicationContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE)
        signals.forEach { sg ->
            val h = ctx.getString(when (sg.horizon) { "WEEK" -> R.string.h_week; "MONTH" -> R.string.h_month; else -> R.string.h_hours })
            val a = ctx.getString(if (sg.action == Action.BUY) R.string.a_buy else R.string.a_sell)
            val n = NotificationCompat.Builder(applicationContext, CHANNEL)
                .setSmallIcon(R.drawable.ic_stat_aiquant).setColor(0xFFE8BE4A.toInt())
                .setContentTitle("$label · " + ctx.getString(R.string.notif_title, a, h))
                .setContentText(ctx.getString(R.string.notif_text))
                .setStyle(NotificationCompat.BigTextStyle().bigText(ctx.getString(R.string.notif_text)))
                .coin(applicationContext, label.substringBefore("/")).setContentIntent(open).setAutoCancel(true).private(applicationContext).build()
            NotificationManagerCompat.from(applicationContext).notify((label + sg.horizon).hashCode(), n)
        }
    }

    private fun notifyLevel(sc: Scenario, label: String) {
        val ctx = LanguageStore.wrap(applicationContext, LanguageStore.resolve(applicationContext))
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(applicationContext,
                android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val nm = applicationContext.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, ctx.getString(R.string.notif_channel),
            NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(applicationContext, 2,
            Intent(applicationContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE)
        val text = ctx.getString(if (sc.kind == "BULL") R.string.notif_level_up else R.string.notif_level_down)
        val n = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_aiquant).setColor(0xFFE8BE4A.toInt())
            .setContentTitle(ctx.getString(Assets.nameRes(label.substringBefore("/"))) + " · " + ctx.getString(R.string.nlevel_title, Assets.fmt(sc.trigger)))
            .setContentText(text).setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .coin(applicationContext, label.substringBefore("/")).setContentIntent(open).setAutoCancel(true).private(applicationContext).build()
        NotificationManagerCompat.from(applicationContext).notify(("lvl" + label + sc.kind + sc.triggerLevel).hashCode(), n)
    }

    private fun notifyBrief(b: Brief, label: String) {
        val ctx = LanguageStore.wrap(applicationContext, LanguageStore.resolve(applicationContext))
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(applicationContext,
                android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        val nm = applicationContext.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, ctx.getString(R.string.notif_channel),
            NotificationManager.IMPORTANCE_HIGH))
        val p2 = { v: Double -> Assets.fmt(v) }
        val lines = mutableListOf(ctx.getString(when (b.bias) { "UP" -> R.string.brief_bias_up; "DOWN" -> R.string.brief_bias_down; else -> R.string.brief_bias_side }))
        b.scenarios.take(2).forEach { sc ->
            lines += when {
                // 2026-12-08: no S1 / R1 codes in notifications (beginners)
                sc.kind == "BULL" && sc.target != null -> ctx.getString(R.string.nsc_bull, p2(sc.trigger), p2(sc.target))
                sc.kind == "BULL" -> ctx.getString(R.string.nsc_bull_open, p2(sc.trigger))
                sc.target != null -> ctx.getString(R.string.nsc_bear, p2(sc.trigger), p2(sc.target))
                else -> ctx.getString(R.string.nsc_bear_open, p2(sc.trigger))
            }
        }
        lines += ctx.getString(R.string.brief_title)
        val open = PendingIntent.getActivity(applicationContext, 1,
            Intent(applicationContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(applicationContext, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_aiquant).setColor(0xFFE8BE4A.toInt())
            .setContentTitle(ctx.getString(Assets.nameRes(label.substringBefore("/"))) + " · " + ctx.getString(R.string.nbrief_title))
            .setContentText(lines.getOrElse(1) { lines[0] })
            .setStyle(NotificationCompat.BigTextStyle().bigText(lines.joinToString("\n")))
            .coin(applicationContext, label.substringBefore("/")).setContentIntent(open).setAutoCancel(true).private(applicationContext).build()
        NotificationManagerCompat.from(applicationContext).notify(BRIEF_ID + label.hashCode() % 1000, n)
    }

    companion object {
        private const val BRIEF_ID = 4711
        private const val CHANNEL = "signals"
        private const val WORK = "signal-watch"
        private val LOCK = Any()

        /** 2026-12-10: one extra check at a set time (the minutes after a major release), so «what happened» does not
         *  wait for the 15-min timer, which Android delays when the phone sleeps. */
        fun wakeAt(ctx: Context, atSec: Long) {
            val d = atSec - System.currentTimeMillis() / 1000
            if (d <= 0) return
            val req = androidx.work.OneTimeWorkRequestBuilder<SignalWorker>().setInitialDelay(d, TimeUnit.SECONDS)
                .setConstraints(androidx.work.Constraints.Builder()
                    .setRequiredNetworkType(androidx.work.NetworkType.CONNECTED).build()).build()
            WorkManager.getInstance(ctx).enqueueUniqueWork("news-$atSec", androidx.work.ExistingWorkPolicy.KEEP, req)
        }

        /** One extra check now (the server asks for it when an hour closes across a level). */
        fun runNow(ctx: Context) {
            val req = androidx.work.OneTimeWorkRequestBuilder<SignalWorker>()
                // at once where Android allows it (from 12 on, without a notice of its own)
                .apply { if (android.os.Build.VERSION.SDK_INT >= 31) setExpedited(androidx.work.OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST) }
                .setConstraints(androidx.work.Constraints.Builder()
                    .setRequiredNetworkType(androidx.work.NetworkType.CONNECTED).build()).build()
            WorkManager.getInstance(ctx).enqueueUniqueWork("signal-now", androidx.work.ExistingWorkPolicy.KEEP, req)
        }

        /** Assets this trader receives alerts for (default: gold only). Stored on the phone only. 2026-12-04: only
         *  assets still on the user's list ([Assets.watched]); removing an asset stops its alerts. */
        fun alertAssets(prefs: android.content.SharedPreferences): Set<String> {
            val w = Assets.watched(prefs).toSet()
            return (prefs.getString("alert_assets", "XAU") ?: "XAU").split(',').map { it.trim() }
                .filter { it in Assets.ALL && it in w }.toSet()
        }

        fun schedule(ctx: Context, on: Boolean) {
            val wm = WorkManager.getInstance(ctx)
            val sp = ctx.getSharedPreferences("gold_ai_quant", Context.MODE_PRIVATE)
            val news = sp.getBoolean("news_notify", true)
            val morning = sp.getBoolean(MorningBrief.ON, true)   // 2026-12-21: the morning summary needs the worker too
            if (!on && !news && !morning && IndicatorAlerts.assets(ctx).isEmpty()) { wm.cancelUniqueWork(WORK); return }
            val req = PeriodicWorkRequestBuilder<SignalWorker>(15, TimeUnit.MINUTES)
                .setConstraints(androidx.work.Constraints.Builder()
                    .setRequiredNetworkType(androidx.work.NetworkType.CONNECTED).build()).build()
            wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, req)
        }
    }
}

/** On a locked screen, show only "AI QUANT — new alert", never the analysis text (the user unlocks to read it). */
/** 2026-12-08: the asset's coin as the notification's picture, so it is clear at a glance which asset it is about. */
internal fun NotificationCompat.Builder.coin(ctx: android.content.Context, asset: String): NotificationCompat.Builder = try {
    setSubText(Assets.pair(asset))  // shown in the header next to «AI QUANT»
        .setLargeIcon(android.graphics.BitmapFactory.decodeResource(ctx.resources, Assets.coin(asset)))
} catch (e: Exception) { this }

internal fun NotificationCompat.Builder.private(ctx: android.content.Context): NotificationCompat.Builder =
    setVisibility(NotificationCompat.VISIBILITY_PRIVATE).setPublicVersion(
        NotificationCompat.Builder(ctx, "signals").setSmallIcon(R.drawable.ic_stat_aiquant).setColor(0xFFE8BE4A.toInt())
            .setContentTitle("AI QUANT").setContentText(ctx.getString(R.string.notif_locked)).build())
