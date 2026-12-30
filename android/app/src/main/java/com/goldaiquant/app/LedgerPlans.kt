package com.goldaiquant.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI

/**
 * The plan the public record holds right now (owner 2026-12-08: «اريد ان يسجل كل فرصة شراء او بيع»): the app shows
 * exactly the recorded HOURS plan, so what it says is what is recorded. studies/current_plans.json, written by the
 * ledger at every run (about three an hour). Kept in memory; a missing or old file leaves the phone's own plan.
 */
object LedgerPlans {
    private const val URL = "https://raw.githubusercontent.com/derbalali76-web/ai-quant-ledger/main/studies/current_plans.json"
    data class Plan(val seq: Int, val at: Long, val kind: SimpleAdvice.Kind, val price: Double?, val buyAt: Double?,
                    val sellAt: Double?, val invalid: Double?, val expires: Long, val finished: String?,
                    val rule: String? = null, val market: String? = null, val upLevel: Double? = null, val buy2At: Double? = null,
                    val tested: Double? = null, val side: String? = null, val forecast: String? = null,
                    val level: Double? = null, val other: Double? = null, val reach: Double? = null, val bounce: Double? = null,
                    val strength: String? = null, val local: Boolean = false, val edge: String? = null,
                    val grade: String? = null, val gradePct: Int? = null,
                    // owner 2026-12-23 (mockup «نعم»): the level's whole zone, display only; level = its first-touch edge
                    val zoneLow: Double? = null, val zoneHigh: Double? = null,
                    // owner 2026-12-29: a buy level that stays (see [keep]) — since when, and whether the record waits there too
                    val keptSince: Long? = null, val keptRecorded: Boolean = true) {
        /** beginner-ideas-1.1 (owner 2026-12-09 «تناغم»): one forecast per asset, the same level for cash and holder. */
        val view: Boolean get() = rule == "VIEW-1.1"
        val trend: Boolean get() = rule == "TREND-0.9"
        /** beginner-ideas-1.0 (owner 2026-12-09): an hours opportunity — «شراء ثم بيع» at a strong support, «بيع ثم شراء»
         *  at a strong resistance — with its tested success rate; the user decides. */
        val signal: Boolean get() = rule == "SIGNAL-1.0"
        val opportunity: Boolean get() = signal && (kind == SimpleAdvice.Kind.WAIT_DIP || kind == SimpleAdvice.Kind.SELL_REBUY)
    }

    @Volatile private var plans: Map<String, Plan> = emptyMap()
    /** owner 2026-12-29 («التطبيق يلاحق السعر»): gold and SOL — the buy level once said, written by ledger/kept.py. */
    data class Kept(val plan: Plan, val touched: Boolean)
    @Volatile private var kept: Map<String, Kept> = emptyMap()
    /** owner 2026-12-30: the hours buy and sell zone, the same for everybody (ledger/kept.py zones()). */
    data class ZoneSide(val level: Double, val far: Double?, val at: Long, val touched: Boolean, val recorded: Boolean, val strength: String?)
    data class ZonePair(val buy: ZoneSide?, val sell: ZoneSide?, val broken: Broken? = null)
    /** The last zone the price went through (zones-1.1). */
    data class Broken(val buy: Boolean, val level: Double, val far: Double?, val at: Long)
    @Volatile private var zones: Map<String, ZonePair> = emptyMap()
    /** Null when the file is old or has none for this asset: the plan itself is read then. */
    fun zones(asset: String, nowMs: Long = System.currentTimeMillis()): ZonePair? = if (nowMs - fileAt > 90 * 60_000L || paused(asset)) null else zones[asset]
    fun parseZones(body: String): Map<String, ZonePair> = try {
        val o = JSONObject(body).optJSONObject("zones")
        fun one(x: JSONObject?) = x?.let { ZoneSide(it.getDouble("level"), if (it.isNull("far")) null else it.getDouble("far"),
            java.time.Instant.parse(it.getString("at")).toEpochMilli(), it.optBoolean("touched"), it.optBoolean("recorded"),
            it.optString("strength").ifBlank { null }?.takeIf { s -> s != "null" }) }
        o?.keys()?.asSequence()?.associateWith { a -> o.getJSONObject(a).let { ZonePair(one(it.optJSONObject("buy")), one(it.optJSONObject("sell")),
            it.optJSONObject("broken")?.let { b -> Broken(b.getString("side") == "buy", b.getDouble("level"), if (b.isNull("far")) null else b.getDouble("far"),
                java.time.Instant.parse(b.getString("at")).toEpochMilli()) }) } }.orEmpty()
    } catch (e: Exception) { emptyMap() }
    @Volatile private var fileAt: Long = 0L
    @Volatile private var fetchedAt: Long = 0L
    /** 2026-12-10: assets whose server analysis is blocked right now (data-quality gate): no forecast, and the app
     *  says why instead of «لا يوجد مستوى قريب». */
    @Volatile private var pausedSet: Set<String> = emptySet()
    fun paused(asset: String): Boolean = asset in pausedSet
    fun parsePaused(body: String): Set<String> = try {
        JSONObject(body).optJSONObject("paused")?.keys()?.asSequence()?.toSet().orEmpty()
    } catch (e: Exception) { emptySet() }

    fun parseKept(body: String): Map<String, Kept> = try {
        val o = JSONObject(body).optJSONObject("kept")
        o?.keys()?.asSequence()?.associateWith { a ->
            val x = o.getJSONObject(a)
            fun d(k: String) = if (x.has(k) && !x.isNull(k)) x.getDouble(k) else null
            val lv = x.getDouble("level"); val at = java.time.Instant.parse(x.getString("at")).toEpochMilli()
            Kept(Plan(x.getInt("seq"), at, SimpleAdvice.Kind.WAIT_DIP, d("price"), lv, if (a == "XAU") lv + 15.0 else lv * 1.0065,
                d("invalid"), Long.MAX_VALUE, null, "VIEW-1.1", side = "BUY", forecast = "DOWN", level = lv, other = d("other"),
                reach = d("reach"), bounce = d("bounce"), strength = x.optString("strength").ifBlank { null }?.takeIf { it != "null" },
                zoneLow = d("zone_low"), zoneHigh = d("zone_high"), keptSince = at, keptRecorded = x.optBoolean("recorded")),
                x.optBoolean("touched"))
        }.orEmpty()
    } catch (e: Exception) { emptyMap() }

    /** The buy level once said does not run away when the price comes near it: [p] is the plan of now, [k] the level that stays.
     *  It takes the place of a LOWER buy level, and of any plan once the price is in its zone. Never of a nearer level, of a
     *  rising forecast while the price is still over it, or when the price is through the zone or at the level above. */
    fun keep(p: Plan?, k: Kept?, price: Double?, gold: Boolean, hold: Boolean = false): Plan? {
        val q = k?.plan ?: return p; val lv = q.level ?: return p
        if (p == null || !p.view) return p
        val tol = (if (gold) 15.0 else lv * 0.0065) * 0.1
        if (price != null && (price < (q.zoneLow ?: lv) - tol || (q.other != null && price >= q.other))) return p
        val inZone = price != null && price <= lv + tol
        val lower = p.forecast == "DOWN" && p.level != null && p.level < lv - 1e-6 * lv
        val same = p.forecast == "DOWN" && p.level != null && kotlin.math.abs(p.level - lv) <= 1e-6 * lv
        if (k.touched && price != null && !inZone) return p      // the visit is over
        // the holder buys back at the same level — his sale stays the recorded one (owner 2026-12-29 «تعارض في الخطة واضح»)
        if (hold) return if (lower) p.copy(level = lv, buyAt = lv, zoneLow = q.zoneLow, zoneHigh = q.zoneHigh, strength = q.strength,
            reach = q.reach, bounce = q.bounce, keptSince = q.keptSince) else p
        return if (inZone || lower) q.copy(expires = p.expires, market = p.market, upLevel = p.upLevel)
            else if (same) p.copy(keptSince = q.keptSince) else p
    }

    fun parse(body: String): Pair<Long, Map<String, Plan>>? = try {
        val o = JSONObject(body)
        val at = java.time.Instant.parse(o.getString("at")).toEpochMilli()
        val out = mutableMapOf<String, Plan>()
        val ps = o.optJSONObject("plans")
        ps?.keys()?.forEach { a ->
            val m = ps.getJSONObject(a)
            m.keys().forEach { mode ->
                val x = m.getJSONObject(mode)
                val kind = try { SimpleAdvice.Kind.valueOf(x.getString("kind")) } catch (e: Exception) { null }
                if (kind != null) {
                    fun d(k: String) = if (x.has(k) && !x.isNull(k)) x.getDouble(k) else null
                    out["$a|$mode"] = Plan(x.getInt("seq"), java.time.Instant.parse(x.getString("at")).toEpochMilli(), kind,
                        d("price"), d("buy_at"), d("sell_at"), d("invalid"),
                        java.time.Instant.parse(x.getString("expires")).toEpochMilli(),
                        x.optString("finished").ifBlank { null }?.takeIf { it != "null" },
                        x.optString("rule").ifBlank { null }?.takeIf { it != "null" },
                        x.optString("market").ifBlank { null }?.takeIf { it != "null" }, d("up_level"), d("buy2_at"),
                        d("tested"), x.optString("side").ifBlank { null }?.takeIf { it != "null" },
                        x.optString("forecast").ifBlank { null }?.takeIf { it != "null" }, d("level"), d("other"), d("reach"), d("bounce"),
                        x.optString("strength").ifBlank { null }?.takeIf { it != "null" },
                        edge = x.optString("edge").ifBlank { null }?.takeIf { it != "null" },
                        grade = x.optString("grade").ifBlank { null }?.takeIf { it != "null" },
                        gradePct = if (x.has("grade_pct") && !x.isNull("grade_pct")) x.getInt("grade_pct") else null,
                        zoneLow = d("zone_low"), zoneHigh = d("zone_high"))
                }
            }
        }
        at to out
    } catch (e: Exception) { null }

    /** Refresh at most once a minute (raw GitHub files are cached for a few minutes anyway). */
    suspend fun refresh(force: Boolean = false) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        if (!force && now - fetchedAt < 60_000) return@withContext
        fetchedAt = now
        try {
            val c = (URI(URL).toURL().openConnection() as HttpURLConnection).apply {
                connectTimeout = 8_000; readTimeout = 15_000; useCaches = false
            }
            try {
                if (c.responseCode == 200) {
                    val body = c.inputStream.bufferedReader().use { it.readText() }
                    parse(body)?.let { (at, p) -> fileAt = at; plans = p; pausedSet = parsePaused(body); kept = parseKept(body); zones = parseZones(body) }
                }
            } finally { c.disconnect() }
        } catch (e: Exception) { }
    }

    /** The recorded plan for this asset and side, if the file is recent (≤ 90 min) and the plan is still running. */
    fun current(asset: String, hold: Boolean, nowMs: Long = System.currentTimeMillis(), price: Double? = null,
                horizon: String = "HOURS", allowLocal: Boolean = true): Plan? {
        val rec = recorded(asset, hold, nowMs, price, horizon).let {
            if (horizon != "HOURS" || nowMs - fileAt > 90 * 60_000L) it else keep(it, kept[asset], price, asset == "XAU", hold) }
        // 2026-12-10 (owner «نعم»): the record paused for this asset, old or missing → the same rule on the phone
        // a recorded view with no level (e.g. written while the server had no price) is not trusted over the phone's
        // own levels: when the phone finds a level with the same rule, that one is shown (marked «غير مسجَّل»)
        val emptyView = rec != null && rec.view && rec.level == null
        // owner 2026-12-11 («قبل دقائق صاعد الى 3810 والان هابط الى 3580»): WEEK / MONTH are decided once a day — a
        // decision recorded today stands even while the record is paused (the phone never re-decides them intraday)
        if (horizon != "HOURS" && rec != null && !emptyView &&
            java.time.Instant.ofEpochMilli(rec.at).atZone(java.time.ZoneOffset.UTC).toLocalDate() ==
            java.time.Instant.ofEpochMilli(nowMs).atZone(java.time.ZoneOffset.UTC).toLocalDate()) return rec
        if (!allowLocal || (rec != null && !emptyView && !paused(asset) && nowMs - fileAt <= 90 * 60_000L)) return rec
        val mk = plans[if (horizon == "HOURS") "$asset|cash" else "$asset|$horizon|cash"]?.market
        val loc = LocalView.plan(asset, hold, horizon, nowMs, price, mk)
        return if (emptyView && !paused(asset) && loc?.level == null) rec else loc ?: rec
    }

    private fun recorded(asset: String, hold: Boolean, nowMs: Long, price: Double?, horizon: String): Plan? {
        if (nowMs - fileAt > 90 * 60_000L) return null
        val mode = if (hold) "holder" else "cash"
        // 1.1: WEEK / MONTH forecasts are kept as «WEEK|cash», «MONTH|holder», … and are only shown as forecasts
        val p = plans[if (horizon == "HOURS") "$asset|$mode" else "$asset|$horizon|$mode"] ?: return null
        if (horizon != "HOURS" && !p.view) return null
        if (p.expires <= nowMs || (p.finished != null && !p.trend && !p.view)) return null
        // the live price already ended it: the next run records the next one (a few minutes)
        if (price != null && !p.trend && !p.signal && !p.view && ended(p, price)) return null
        return p
    }

    /** Every running opportunity in the public record (all assets), newest first — «كل الفرص». */
    fun opportunities(nowMs: Long = System.currentTimeMillis()): List<Pair<String, Plan>> {
        if (nowMs - fileAt > 90 * 60_000L) return emptyList()
        return plans.filter { (_, p) -> p.opportunity && p.expires > nowMs && p.finished == null }
            .map { (k, p) -> k.substringBefore('|') to p }.sortedByDescending { it.second.at }
    }

    fun ended(p: Plan, price: Double): Boolean = when (p.kind) {
        SimpleAdvice.Kind.BUY_NOW -> (p.sellAt != null && price >= p.sellAt) || (p.invalid != null && price <= p.invalid)
        SimpleAdvice.Kind.HOLD_SELL_ABOVE -> (p.sellAt != null && price >= p.sellAt) || (p.invalid != null && price <= p.invalid)
        SimpleAdvice.Kind.SELL_REBUY -> p.buyAt != null && price <= p.buyAt
        else -> false
    }
}
