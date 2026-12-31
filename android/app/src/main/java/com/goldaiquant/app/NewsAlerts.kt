package com.goldaiquant.app

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URI
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * News alerts (owner 2026-12-10, mockup news2): before a major US release — what it is, the consensus and the usual
 * effect on gold and crypto; once it is out — the actual value if the feed has it and what every followed asset did
 * since. Display only: «عادةً» effects are the textbook direction, not a tested probability (phase 2 = tested stats).
 * Feed: the free ForexFactory weekly JSON (USD, impact High), cached in prefs. Checked by SignalWorker (~15 min).
 */
object NewsAlerts {
    private const val FF = "https://nfs.faireconomy.media/ff_calendar_thisweek.json"

    /** sign = the usual effect on gold / crypto of a HIGHER-than-expected value (−1 bad, +1 good); FED compares to the
     *  previous rate (a cut is good). */
    enum class Kind(val nameRes: Int, val sign: Int) {
        FED(R.string.nw_fed, -1), CPI(R.string.nw_cpi, -1), PPI(R.string.nw_ppi, -1), PCE(R.string.nw_pce, -1),
        NFP(R.string.nw_nfp, -1), JOLTS(R.string.nw_jolts, -1), UNEMP(R.string.nw_unemp, 1), CLAIMS(R.string.nw_claims, 1),
        GDP(R.string.nw_gdp, -1), RETAIL(R.string.nw_retail, -1), ISM(R.string.nw_ism, -1),
        // 2026-12-31 (owner: nothing around the Fed minutes): releases without a number, and every other USD High one
        MINUTES(R.string.nw_minutes, 0), TALK(R.string.nw_talk, 0), ADP(R.string.nw_adp, -1), OTHER(R.string.nw_other, 0)
    }

    data class Ev(val time: Instant, val title: String, val kind: Kind, val forecast: String?, val previous: String?,
                  val actual: String?)

    fun kindOf(t: String): Kind = when {
        t.contains("Meeting Minutes", true) -> Kind.MINUTES
        t.contains("ADP", false) -> Kind.ADP
        (t.contains("Fed", false) || t.contains("FOMC", false)) && listOf("Speaks", "Testifies", "Press Conference", "Statement").any { t.contains(it, true) } -> Kind.TALK
        t.contains("Federal Funds Rate", true) -> Kind.FED
        t.contains("CPI", false) -> Kind.CPI
        t.contains("PPI", false) -> Kind.PPI
        t.contains("PCE Price", true) -> Kind.PCE
        t.contains("Non-Farm Employment", true) -> Kind.NFP
        t.contains("JOLTS", true) -> Kind.JOLTS
        t.contains("Unemployment Rate", true) -> Kind.UNEMP
        t.contains("Unemployment Claims", true) -> Kind.CLAIMS
        t.contains("GDP", false) -> Kind.GDP
        t.contains("Retail Sales", true) -> Kind.RETAIL
        t.contains("ISM", false) -> Kind.ISM
        else -> Kind.OTHER
    }

    private fun s(o: org.json.JSONObject, k: String) = o.optString(k).trim().ifBlank { null }?.takeIf { it != "null" }

    fun parse(body: String): List<Ev> = try {
        val a = JSONArray(body)
        (0 until a.length()).mapNotNull { i ->
            val o = a.getJSONObject(i)
            val k = kindOf(o.optString("title"))
            if (o.optString("country") != "USD" || o.optString("impact") != "High") null
            else try {
                Ev(OffsetDateTime.parse(o.getString("date")).toInstant(), o.optString("title"), k, s(o, "forecast"),
                    s(o, "previous"), s(o, "actual"))
            } catch (e: Exception) { null }
        }
    } catch (e: Exception) { emptyList() }

    /** 2026-12-15: the public ledger keeps an hourly copy, used when ForexFactory refuses the phone (rate limit / block). */
    private const val FF_COPY = "https://raw.githubusercontent.com/derbalali76-web/ai-quant-ledger/main/studies/calendar_ff.json"
    private fun fetch(): String? = fetchUrl(FF)?.takeIf { it.trim().startsWith("[") } ?: fetchUrl(FF_COPY)?.takeIf { it.trim().startsWith("[") }

    private fun fetchUrl(u: String): String? = try {
        val c = (URI(u).toURL().openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000; readTimeout = 20_000; setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android) AIQuant/1.0")
        }
        try { if (c.responseCode == 200) c.inputStream.bufferedReader().use { it.readText() } else null } finally { c.disconnect() }
    } catch (e: Exception) { null }

    /** The week's events; refreshed every hour, every 10 min around a release (to catch its actual value). */
    fun events(p: SharedPreferences, now: Instant = Instant.now()): List<Ev> {
        val cached = p.getString("ff_json", null)?.let(::parse).orEmpty()
        val near = cached.any { kotlin.math.abs(it.time.epochSecond - now.epochSecond) < 3 * 3600 }
        // owner 2026-12-15 «تحديث الأخبار متأخر»: in the 40 min after a release whose actual value is not in yet, every 2 min
        val waiting = cached.any { it.actual == null && (now.epochSecond - it.time.epochSecond) in 0..(40 * 60) }
        val age = now.toEpochMilli() - p.getLong("ff_at", 0L)
        if (cached.isEmpty() || age > 60 * 60_000L || (near && age > 10 * 60_000L) || (waiting && age > 2 * 60_000L)) {
            fetch()?.takeIf { parse(it).isNotEmpty() || it.trim().startsWith("[") }?.let {
                p.edit().putString("ff_json", it).putLong("ff_at", now.toEpochMilli()).apply()
                return parse(it)
            }
        }
        return cached
    }

    /** owner 2026-12-15 (calendar «آخر تحديث» a day old: GitHub runs the 2-hourly collect a few times a day): the phone's own
     *  ForexFactory copy (USD, High = ★★★, Medium = ★★) added to the server's calendar, events at a minute the server already
     *  has skipped; «آخر تحديث» = the newer of the two. */
    fun mergeInto(info: CalendarInfo?, p: SharedPreferences): CalendarInfo? {
        val raw = p.getString("ff_json", null) ?: return info
        val at = p.getLong("ff_at", 0L).takeIf { it > 0 }?.let { Instant.ofEpochMilli(it) } ?: return info
        val ff = try {
            val a = JSONArray(raw)
            (0 until a.length()).mapNotNull { i ->
                val o = a.getJSONObject(i)
                val imp = when (o.optString("impact")) { "High" -> 3; "Medium" -> 2; else -> 0 }
                if (o.optString("country") != "USD" || imp == 0) null
                else try { CalEvent(OffsetDateTime.parse(o.getString("date")).toInstant(), "US " + o.optString("title"), imp) }
                     catch (e: Exception) { null }
            }
        } catch (e: Exception) { return info }
        val have = info?.events.orEmpty().map { it.time.epochSecond / 60 }.toSet()
        val ev = (info?.events.orEmpty() + ff.filter { it.time.epochSecond / 60 !in have }).sortedBy { it.time }
        val up = listOfNotNull(info?.updatedAt, at).maxOrNull()
        val st = if (info?.state == null || info.state == "STALE" || info.state == "NOT_CONFIGURED") "CONNECTED" else info.state
        return CalendarInfo(st, up, ev)
    }

    /** Refreshes the phone's copy when old (network: call off the main thread). */
    fun refresh(p: SharedPreferences) { events(p) }

    fun num(v: String?): Double? = v?.replace(",", "")?.replace("%", "")?.replace("<", "")?.trim()?.let { t ->
        val m = when { t.endsWith("K", true) -> 1e3; t.endsWith("M", true) -> 1e6; t.endsWith("B", true) -> 1e9; else -> 1.0 }
        t.trimEnd('K', 'k', 'M', 'm', 'B', 'b').toDoubleOrNull()?.times(m)
    }

    /** One alert per release time and kind (CPI m/m, y/y and core at the same minute = one). */
    internal fun groups(evs: List<Ev>) = evs.groupBy { it.time to it.kind }.map { (_, g) -> g.first() }.filter { e ->
        // no second notice for the text or the talk of a decision, nor for an unnamed release beside a named one
        !(e.kind == Kind.TALK && evs.any { it.kind == Kind.FED && e.time.epochSecond - it.time.epochSecond in 0..(45 * 60) }) &&
            !(e.kind == Kind.OTHER && evs.any { it.time == e.time && it.kind != Kind.OTHER })
    }

    data class Note(val id: Int, val title: String, val text: String)

    /** A release from two hours ahead to three hours ago (then the prices are worth fetching). */
    fun near(p: SharedPreferences, nowSec: Long) = events(p).any { it.time.epochSecond - nowSec in (-3 * 3600L)..(2 * 3600L) }

    /** The next moment worth an extra check: 3, 6, 10, 15, 20, 30 and 40 min after a release whose «what happened» is not
     *  sent yet (owner 2026-12-15: the actual value can reach the calendar some minutes late). */
    private val CHECKS = listOf(3, 6).map { it * 60L }
    // 2026-12-23 (owner: no notice before Core PCE / GDP): the «before» notice had no wake of its own — it waited for
    // the 15-min timer, which a sleeping phone delays for hours. Now two wakes inside its window: 100 and 40 min before.
    private val PRE = listOf(-100, -40).map { it * 60L }
    fun nextWake(p: SharedPreferences, now: Instant = Instant.now()): Long? {
        val evs = groups(p.getString("ff_json", null)?.let(::parse).orEmpty())
        val post = evs.filter { !p.getBoolean("nw_post_${it.time.epochSecond}_${it.kind}", false) }
            .flatMap { e -> CHECKS.map { e.time.epochSecond + it } }
        val pre = evs.filter { !p.getBoolean("nw_pre_${it.time.epochSecond}_${it.kind}", false) }
            .flatMap { e -> PRE.map { e.time.epochSecond + it } }
        return (post + pre).filter { it > now.epochSecond && it - now.epochSecond < 26 * 3600 }.minOrNull()
    }

    /** [priceAt] (asset, epoch sec) = the price just before the release, when the phone slept through it. */
    fun run(ctx: Context, p: SharedPreferences, prices: Map<String, Double>, now: Instant = Instant.now(),
            priceAt: (String, Long) -> Double? = { _, _ -> null }): List<Note> {
        val out = mutableListOf<Note>()
        val zone = ZoneId.systemDefault()
        val hm = DateTimeFormatter.ofPattern("HH:mm").withZone(zone)
        for (e in groups(events(p, now))) {
            val key = "${e.time.epochSecond}_${e.kind}"
            val dt = e.time.epochSecond - now.epochSecond
            val name = if (e.kind == Kind.OTHER) ctx.getString(R.string.nw_other, "\u2066" + e.title + "\u2069") else ctx.getString(e.kind.nameRes)
            if (dt in 0..(75 * 60)) {   // the price just before the release, kept for the «what happened» alert
                val ed = p.edit(); prices.forEach { (a, v) -> ed.putFloat("nw_px_${key}_$a", v.toFloat()) }; ed.apply()
            }
            if (dt in 1..(2 * 3600) && !p.getBoolean("nw_pre_$key", false)) {
                p.edit().putBoolean("nw_pre_$key", true).apply()
                val day = if (e.time.atZone(zone).toLocalDate() == now.atZone(zone).toLocalDate()) ctx.getString(R.string.nw_today) else ""
                val sb = StringBuilder()
                if (e.kind == Kind.FED) {
                    e.forecast?.let { sb.append(ctx.getString(R.string.nw_fed_cons, it, e.previous ?: "—")).append('\n') }
                    sb.append(ctx.getString(R.string.nw_fed_cut)).append('\n').append(ctx.getString(R.string.nw_fed_hike)).append('\n')
                        .append(ctx.getString(R.string.nw_fed_hold))
                } else if (e.kind.sign == 0) {
                    if (e.forecast != null) sb.append(ctx.getString(R.string.nw_cons, "\u2066" + e.forecast + "\u2069", "\u2066" + (e.previous ?: "—") + "\u2069")).append('\n')
                    sb.append(ctx.getString(when (e.kind) { Kind.MINUTES -> R.string.nw_minutes_text; Kind.TALK -> R.string.nw_talk_text; else -> R.string.nw_other_text }))
                } else {
                    // owner 2026-12-10 «لم افهمه غير منظم»: one line per case, with the number in it
                    val f = "\u2066" + (e.forecast ?: "—") + "\u2069"
                    sb.append(ctx.getString(R.string.nw_cons, f, "\u2066" + (e.previous ?: "—") + "\u2069")).append('\n')
                    val bad = e.kind.sign < 0
                    sb.append(ctx.getString(R.string.nw_if_above, f, ctx.getString(if (bad) R.string.nw_case_bad else R.string.nw_case_good))).append('\n')
                    sb.append(ctx.getString(R.string.nw_if_below, f, ctx.getString(if (bad) R.string.nw_case_good else R.string.nw_case_bad))).append('\n')
                    sb.append(ctx.getString(R.string.nw_after))
                }
                sb.append('\n').append(ctx.getString(R.string.nw_crypto_note))   // last line, after the cases
                out += Note(("nwpre$key").hashCode(), ctx.getString(R.string.nw_pre_title, name, day, hm.format(e.time)), sb.toString())
            }
            // 2026-12-15: from 3 min after the release; while the actual value is not in, wait for it up to 40 min
            // 2026-12-15: the free ForexFactory feed carries no actual values at all — waiting for one only delayed the
            // notice to +40 min; it goes out from 3 min after the release with what the price did
            if (-dt in (3 * 60)..(3 * 3600) && !p.getBoolean("nw_post_$key", false)) {
                val before = prices.keys.mapNotNull { a ->
                    (p.getFloat("nw_px_${key}_$a", -1f).takeIf { it > 0 }?.toDouble()
                        ?: try { priceAt(a, e.time.epochSecond) } catch (x: Exception) { null })?.let { a to it } }
                // 2026-12-10: never silent — with no price and no actual value it still says the release is out
                p.edit().putBoolean("nw_post_$key", true).apply()
                val sb = StringBuilder()
                val act = num(e.actual); val fc = num(e.forecast); val pv = num(e.previous)
                if (e.actual != null) {
                    sb.append(ctx.getString(R.string.nw_actual, e.actual, e.forecast ?: "—"))
                    val effect = when {
                        e.kind == Kind.FED && act != null && pv != null ->
                            if (act < pv) R.string.nw_fed_was_cut else if (act > pv) R.string.nw_fed_was_hike else R.string.nw_fed_was_hold
                        e.kind.sign == 0 -> null
                        act != null && fc != null && act != fc ->
                            if ((act > fc) == (e.kind.sign > 0)) R.string.nw_good else R.string.nw_bad
                        act != null && fc != null -> R.string.nw_as_expected
                        else -> null
                    }
                    effect?.let { sb.append(" — ").append(ctx.getString(it)) }
                    sb.append('\n')
                }
                if (before.isEmpty() && e.actual == null) sb.append(ctx.getString(R.string.nw_out)).append('\n')
                if (before.isNotEmpty()) {
                    sb.append(ctx.getString(R.string.nw_since)).append('\n')
                    for ((a, b0) in before) {
                        val now0 = prices[a] ?: continue
                        val pc = (now0 - b0) / b0 * 100
                        val pcs = (if (pc >= 0) "+" else "−") + String.format(java.util.Locale.US, "%.2f", kotlin.math.abs(pc)) + "%"
                        val line = if (a == "XAU") {
                            val d = now0 - b0
                            (if (d >= 0) "+" else "−") + String.format(java.util.Locale.US, "%.2f", kotlin.math.abs(d)) + "$ ($pcs)"
                        } else pcs
                        // owner 2026-12-16: say where it went — up, down or no clear way (gold 0.15 %, coins 0.4 %)
                        val th = if (a == "XAU") 0.15 else 0.4
                        val dir = ctx.getString(when { pc >= th -> R.string.nw_dir_up; pc <= -th -> R.string.nw_dir_down; else -> R.string.nw_dir_flat })
                        sb.append(ctx.getString(Assets.nameRes(a))).append(": ⁦").append(line).append("⁩ ").append(dir).append("\n")
                    }
                }
                sb.append(ctx.getString(R.string.nw_footer))
                out += Note(("nwpost$key").hashCode(), ctx.getString(R.string.nw_post_title, name), sb.toString())
            }
        }
        return out
    }
}
