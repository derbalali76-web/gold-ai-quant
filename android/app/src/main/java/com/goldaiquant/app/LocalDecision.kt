package com.goldaiquant.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.time.Instant

/**
 * The crypto analysis built entirely on the phone (owner 2026-12-04): the bars come straight from Binance's public
 * market-data host to this phone, [LocalEngine] computes the levels, the trend, the buyers and the WEEK / MONTH cards,
 * and the result is written in the server's own decision format, so every screen, widget and notification reads it
 * unchanged. What the server adds on top (daily scenarios, plans, checklist, data-health table) is not computed here.
 * Our server never sees these prices. Gold is not done here yet (it needs the user's own data key).
 */
object LocalDecision {
    const val HOST = "https://data-api.binance.vision/api/v3"
    const val PROVIDER = "binance-public (phone)"
    const val OKX_PROVIDER = "okx-public (phone)"
    const val OKX = "https://www.okx.com/api/v5/market"
    const val GOLD_PROVIDER = "twelvedata (phone, your key)"
    const val MODEL = "on-phone-1"
    const val KEY = "on_phone_engine"

    /** Settings switch «الحساب على الهاتف»: ON by default since 2026-12-06 (owner); a user who turned it off keeps it
     *  off. Gold without the user's own Twelve Data key, and any failure, still go to the server. */
    @Volatile var enabled = true
    @Volatile var dir: java.io.File? = null
    fun load(p: android.content.SharedPreferences, ctx: android.content.Context? = null) {
        enabled = p.getBoolean(KEY, true)
        tdKey = p.getString(TD_KEY, null)
        if (ctx != null) dir = java.io.File(ctx.cacheDir, "bars").apply { mkdirs() }
    }

    // ---------------------------------------------------------------- bar cache: only new bars are downloaded
    private val mem = java.util.concurrent.ConcurrentHashMap<String, List<LocalEngine.Bar>>()
    private const val KEEP = 1000

    private fun readCache(key: String): List<LocalEngine.Bar> = mem[key] ?: try {
        dir?.let { java.io.File(it, "$key.csv") }?.takeIf { it.exists() }?.readLines()?.mapNotNull { line ->
            val v = line.split(','); if (v.size != 7) null
            else LocalEngine.Bar(v[0].toLong(), v[1].toDouble(), v[2].toDouble(), v[3].toDouble(), v[4].toDouble(), v[5].toDouble(), v[6].toDouble())
        }.orEmpty()
    } catch (e: Exception) { emptyList() }

    private fun writeCache(key: String, b: List<LocalEngine.Bar>) {
        mem[key] = b
        try {
            dir?.let { java.io.File(it, "$key.csv").writeText(b.joinToString("\n") { x -> "${x.t},${x.o},${x.h},${x.l},${x.c},${x.v},${x.tbv}" }) }
        } catch (e: Exception) { }
    }

    /** Merge newly fetched bars into the cached ones (a newer copy of the same open time wins); keep the last 1000. */
    fun merge(old: List<LocalEngine.Bar>, new: List<LocalEngine.Bar>): List<LocalEngine.Bar> {
        val m = java.util.TreeMap<Long, LocalEngine.Bar>()
        old.forEach { m[it.t] = it }; new.forEach { m[it.t] = it }
        return m.values.toList().takeLast(KEEP)
    }

    /** Closed bars: the cached ones plus only what is new since the last cached bar (1000 on the first run).
     *  2026-12-06: where Binance cannot be reached (blocked country, outage) the same bars come from OKX's public
     *  market data (same USDT spot pairs, no key); Binance is tried again after [RETRY_S]. */
    /** owner 2026-12-14 («تعذر الاتصال… التفاصيل: market» on a weak 4G): a failed download keeps the bars already on the
     *  phone while they are recent (a few bars behind at most) — the live price still moves; a bad key still says so. */
    private fun usable(old: List<LocalEngine.Bar>, step: Long, ns: Long, e: ApiException): Boolean =
        e.kind != ErrorKind.BAD_GOLD_KEY && old.isNotEmpty() && ns - old.last().t <= maxOf(6 * 3600L, 4 * step)

    private fun bars(sym: String, interval: String, step: Long, ns: Long): List<LocalEngine.Bar> {
        val key = "${sym}_$interval"
        val old = readCache(key)
        val last = old.lastOrNull()?.t
        val fresh = last != null && ns - last < step * (KEEP - 10)
        val got = try { viaFallback { useOkx ->
            if (useOkx) okxBars(sym, interval, step, ns, if (fresh) last!! + step else null)
            else parseKlines(get(if (fresh) "$HOST/klines?symbol=$sym&interval=$interval&startTime=${(last!! + step) * 1000}&limit=1000"
                                 else "$HOST/klines?symbol=$sym&interval=$interval&limit=1000"), step, ns)
        } } catch (e: ApiException) { if (usable(old, step, ns, e)) return old else throw e }
        val all = if (fresh) merge(old, got) else got
        if (all.isNotEmpty() && all != old) writeCache(key, all)
        return all
    }

    // ---------------------------------------------------------------- second source: OKX public market data
    const val RETRY_S = 3600L
    @Volatile var binanceDownUntil = 0L
    /** Which source gave the last coin data (shown as the decision's provider). */
    @Volatile var lastSource = PROVIDER

    /** Run [f] on Binance, or on OKX when Binance failed within the last hour or fails now. */
    fun <T> viaFallback(nowSec: Long = System.currentTimeMillis() / 1000, f: (useOkx: Boolean) -> T): T {
        if (nowSec >= binanceDownUntil) {
            try { return f(false).also { lastSource = PROVIDER } } catch (e: ApiException) { binanceDownUntil = nowSec + RETRY_S }
        }
        return f(true).also { lastSource = OKX_PROVIDER }
    }

    private val OKX_BAR = mapOf("15m" to "15m", "30m" to "30m", "1h" to "1H", "4h" to "4H", "1d" to "1Dutc", "1w" to "1Wutc", "1m" to "1m")
    fun okxInst(sym: String) = sym.removeSuffix("USDT") + "-USDT"

    /** OKX candles JSON ({"code":"0","data":[[ts,o,h,l,c,vol,...,confirm]]}, newest first) -> closed bars, oldest
     *  first. OKX gives no taker-buy volume: tbv = -1 marks it, so the buyers filter is off on these bars. */
    fun parseOkx(body: String, stepSec: Long, nowSec: Long): List<LocalEngine.Bar> {
        val o = JSONObject(body)
        if (o.optString("code") != "0") throw ApiException(ErrorKind.SERVER_ERROR, "okx " + o.optString("code"))
        val a = o.getJSONArray("data")
        val out = ArrayList<LocalEngine.Bar>(a.length())
        for (i in 0 until a.length()) {
            val r = a.getJSONArray(i)
            val t = r.getString(0).toLong() / 1000
            if (t + stepSec > nowSec || (r.length() > 8 && r.getString(8) == "0" && stepSec > 0)) continue
            out += LocalEngine.Bar(t, r.getString(1).toDouble(), r.getString(2).toDouble(), r.getString(3).toDouble(),
                r.getString(4).toDouble(), r.getString(5).toDouble(), -1.0)
        }
        return out.sortedBy { it.t }
    }

    /** Up to [KEEP] closed bars from OKX (300 per call, then older pages of 100), or only those from [from]. */
    private fun okxBars(sym: String, interval: String, step: Long, ns: Long, from: Long?): List<LocalEngine.Bar> {
        val base = "instId=${okxInst(sym)}&bar=${OKX_BAR.getValue(interval)}"
        val out = java.util.TreeMap<Long, LocalEngine.Bar>()
        parseOkx(get("$OKX/candles?$base&limit=300"), step, ns).forEach { out[it.t] = it }
        var calls = 0
        while (out.isNotEmpty() && calls < 8 && out.size < KEEP && (from == null || out.firstKey() > from)) {
            val page = parseOkx(get("$OKX/history-candles?$base&limit=100&after=${out.firstKey() * 1000}"), step, ns)
            if (page.isEmpty()) break
            page.forEach { out[it.t] = it }; calls++
        }
        return out.values.filter { from == null || it.t >= from }.takeLast(KEEP)
    }

    /** Gold, live. 2026-12-20 (owner, before the store: no unofficial feed): Binance's XAUUSDT perpetual, corrected by the
     *  spot−futures gap measured on the SAME 15-minute candle — the latest Twelve Data spot close (the bars the levels
     *  come from) against the perpetual's close of that candle. The gap is kept until a newer spot candle arrives. */
    @Volatile private var basis: Double? = null
    @Volatile private var basisBar = 0L

    private fun perp(): Double? = try {
        JSONObject(get("https://fapi.binance.com/fapi/v1/ticker/price?symbol=XAUUSDT", 8_000)).getString("price").toDouble()
            .takeIf { it > 0 }
    } catch (e: Exception) { null }

    /** The perpetual's close of the 15-minute candle that opened at [t] (seconds). */
    private fun perpClose(t: Long): Double? = try {
        val a = org.json.JSONArray(get("https://fapi.binance.com/fapi/v1/klines?symbol=XAUUSDT&interval=15m&startTime=${t * 1000}&limit=1", 8_000))
        a.getJSONArray(0).takeIf { it.getLong(0) == t * 1000 }?.getString(4)?.toDouble()?.takeIf { it > 0 }
    } catch (e: Exception) { null }

    fun goldLive(): Double? {
        val f = perp() ?: return null
        val b = readCache("XAU_15min").lastOrNull()
        if (b != null && b.t != basisBar && System.currentTimeMillis() / 1000 - (b.t + 900) < 6 * 3600) {
            perpClose(b.t)?.let { pc -> (b.c - pc).takeIf { kotlin.math.abs(it / b.c) < 0.02 }?.let { basis = it; basisBar = b.t } }
        }
        return f + (basis ?: 0.0)
    }

    /** Last traded price: Binance, else OKX. */
    fun livePrice(sym: String): Double? = try {
        viaFallback { okx ->
            if (okx) JSONObject(get("$OKX/ticker?instId=${okxInst(sym)}", 8_000)).getJSONArray("data").getJSONObject(0).getString("last").toDouble()
            else JSONObject(get("$HOST/ticker/price?symbol=$sym", 8_000)).getString("price").toDouble()
        }
    } catch (e: Exception) { null }

    /** Strength models and range models, published by the daily / weekly job (numbers only, no prices). */
    private const val MODELS = "https://raw.githubusercontent.com/derbalali76-web/gold-ai-quant/main/models/"
    private val modelCache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, JSONObject>>()
    private fun model(name: String, ns: Long): JSONObject? = modelAt(MODELS, name, ns)
    private fun modelAt(base: String, name: String, ns: Long): JSONObject? {
        modelCache[name]?.let { (t, o) -> if (ns - t < 6 * 3600) return o }
        val o = try { JSONObject(get(base + name, 10_000)) } catch (e: Exception) {
            try { dir?.let { java.io.File(it, name) }?.takeIf { it.exists() }?.readText()?.let(::JSONObject) } catch (x: Exception) { null }
        } ?: return modelCache[name]?.second
        modelCache[name] = ns to o
        try { dir?.let { java.io.File(it, name).writeText(o.toString()) } } catch (e: Exception) { }
        return o
    }

    fun strengthModel(o: JSONObject?): LocalEngine.StrengthModel? {
        if (o == null) return null
        fun arr(k: String) = o.optJSONArray(k)?.let { a -> DoubleArray(a.length()) { a.getDouble(it) } }
        val h = o.optJSONObject("heuristic") ?: return null
        val feats = o.optJSONArray("features") ?: return null
        val hw = DoubleArray(feats.length()) { h.getDouble(feats.getString(it)) }
        val tu = o.optString("trained_until").takeIf { it.isNotBlank() && it != "null" }?.let {
            try { java.time.OffsetDateTime.parse(it).toEpochSecond() } catch (e: Exception) { null } }
        return LocalEngine.StrengthModel(o.optBoolean("validated"), o.optBoolean("prob_calibrated"),
            arr("reference") ?: DoubleArray(0), hw, arr("mean"), arr("scale"), arr("coef"),
            if (o.has("intercept") && !o.isNull("intercept")) o.getDouble("intercept") else null, tu)
    }

    /** The asset's strength model when it is recent enough (the server reuses a model for up to a day). */
    private fun strengthFor(asset: String, ns: Long): LocalEngine.StrengthModel? =
        strengthModel(model("level_models.json", ns)?.optJSONObject("assets")?.optJSONObject(asset))
            ?.takeIf { it.trainedUntil != null && ns - it.trainedUntil in 0..(2 * 86_400L) }

    /** 4 h / 1 day price ranges on the phone (price_range.live), qualified horizons only, as the server's /range. */
    suspend fun range(asset: String): RangeInfo? = withContext(Dispatchers.IO) {
        val sym = Assets.symbol(asset) ?: return@withContext null
        val ns = Instant.now().epochSecond
        val m = model("range_models.json", ns)?.optJSONObject("assets")?.optJSONObject(asset) ?: return@withContext null
        val h1 = try { bars(sym, "1h", 3600, ns) } catch (e: Exception) { return@withContext null }
        val out = linkedMapOf<String, RangeH>()
        for (hz in listOf("4h", "24h")) {
            val e = m.optJSONObject(hz) ?: continue
            if (!e.optBoolean("qualified")) continue
            val r = rangeOf(e.getJSONObject("params"), h1) ?: continue
            out[hz] = withEvent(RangeH(hz, r.low, r.high, r.closeAtIssue, iso(r.issuedAt), null, null), r.issuedAt, ns)
        }
        val disp = listOf("24h", "4h").firstOrNull { it in out }
        RangeInfo(asset, out.isNotEmpty(), disp, out)
    }

    /** A 4 h range with a high-impact event inside its window carries that event (the app then withholds it). */
    private fun withEvent(r: RangeH, issued: Long, ns: Long): RangeH {
        if (r.horizon != "4h") return r
        val e = try { calendar(ns).events.firstOrNull { it.importance >= 3 && it.t > issued && it.t <= issued + 4 * 3600 } } catch (x: Exception) { null }
        return if (e == null) r else r.copy(eventName = e.name, eventTime = iso(e.t))
    }

    fun rangeOf(p: JSONObject, h1: List<LocalEngine.Bar>): LocalEngine.RangeOut? {
        val cols = p.getJSONArray("cols").let { a -> (0 until a.length()).map { a.getString(it) } }
        val beta = p.getJSONArray("beta").let { a -> DoubleArray(a.length()) { a.getDouble(it) } }
        return LocalEngine.rangeLive(p.getString("horizon"), p.getString("kind"), p.getInt("bars"), cols, beta,
            p.getDouble("q10"), p.getDouble("q90"), h1)
    }

    /** Closed bars only (open time + bar length <= now), oldest first. */
    fun parseKlines(body: String, stepSec: Long, nowSec: Long): List<LocalEngine.Bar> {
        val a = JSONArray(body)
        val out = ArrayList<LocalEngine.Bar>(a.length())
        for (i in 0 until a.length()) {
            val r = a.getJSONArray(i)
            val t = r.getLong(0) / 1000
            if (t + stepSec > nowSec) continue
            out += LocalEngine.Bar(t, r.getString(1).toDouble(), r.getString(2).toDouble(), r.getString(3).toDouble(),
                r.getString(4).toDouble(), r.getString(5).toDouble(), r.getString(9).toDouble())
        }
        return out.sortedBy { it.t }
    }

    private fun get(url: String, timeoutMs: Int = 15_000): String {
        val conn = (URI(url).toURL().openConnection() as HttpURLConnection).apply {
            connectTimeout = timeoutMs; readTimeout = timeoutMs; setRequestProperty("Accept", "application/json")
        }
        try {
            if (conn.responseCode == 429) throw ApiException(ErrorKind.RATE_LIMITED, "429")
            if (conn.responseCode != 200) throw ApiException(ErrorKind.SERVER_ERROR, "market ${conn.responseCode}")
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (e: ApiException) { throw e } catch (e: Exception) {
            throw ApiException(ErrorKind.NO_CONNECTION, "market")
        } finally { conn.disconnect() }
    }

    private val INTERVALS = linkedMapOf("M15" to ("15m" to 900L), "M30" to ("30m" to 1800L), "H1" to ("1h" to 3600L),
        "H4" to ("4h" to 14_400L))

    /** Fetch everything on the phone and build the decision; throws ApiException when Binance can't be reached. */
    suspend fun fetch(asset: String): Fetched = withContext(Dispatchers.IO) {
        val sym = Assets.symbol(asset) ?: throw ApiException(ErrorKind.INVALID_RESPONSE, "not a coin")
        val now = Instant.now()
        val ns = now.epochSecond
        val (frames, daily, live) = coroutineScope {
            val f = INTERVALS.mapValues { (_, v) -> async { bars(sym, v.first, v.second, ns) } }
            val d = async { bars(sym, "1d", 86_400L, ns) }
            val p = async { livePrice(sym) }
            Triple(f.mapValues { it.value.await() }, d.await(), p.await())
        }
        val hist = model("scenario_history.json", ns)?.optJSONObject("assets")?.optJSONObject(asset)
        val raw = build(asset, frames, daily, live, now, strengthFor(asset, ns), hist, cal = calendar(ns)).toString()
        try { Fetched(raw, DecisionParser.parse(raw)) } catch (e: ParseException) {
            throw ApiException(ErrorKind.INVALID_RESPONSE, "on-phone: " + e.message)
        }
    }

    // ---------------------------------------------------------------- checklist.py and plans.py
    data class Chk(val code: String, val ok: Boolean?, val args: List<String> = emptyList(), val state: String? = null,
                   val updatedAt: String? = null)
    data class Lv(val name: String, val price: Double, val distanceAtr: Double)

    /** checklist.build for the phone: no economic calendar here yet, so «news» is unknown (never «no news»). */
    fun checklist(horizon: String, volRegime: String?, direction: String?, agreement: Double?, strength: Int?,
                  levels: List<Lv>, quote: Double?, cal: Cal? = null, ns: Long = 0, marketClosed: Boolean = false): List<Chk> {
        val out = arrayListOf(Chk("session", !marketClosed))
        val st = cal?.state(ns) ?: "NOT_CONFIGURED"
        val upd = cal?.updatedAt?.let { iso(it) }
        out += if (cal != null && cal.connected(ns)) {
            val ev = cal.embargo(ns)
            Chk("news", ev.isEmpty(), if (ev.isEmpty()) emptyList() else listOf(ev[0].name.take(40)), st, upd)
        } else Chk("news", null, state = st, updatedAt = upd)  // unknown is NOT «no news»
        if (horizon == "HOURS") {
            out += Chk("volatility", volRegime?.let { it !in setOf("HIGH_VOL", "EXCEPTIONAL") })
            out += Chk("trend", direction?.let { it in setOf("UP", "DOWN") && (agreement ?: 0.0) >= 0.67 })
        } else out += Chk("trend", direction?.let { it in setOf("UP", "DOWN") && (strength ?: 0) >= 50 })
        if (quote != null && levels.isNotEmpty()) {
            var n = levels[0]
            for (l in levels) if (kotlin.math.abs(l.price - quote) < kotlin.math.abs(n.price - quote)) n = l
            out += Chk("level", kotlin.math.abs(n.distanceAtr) <= 0.5,
                listOf(n.name, String.format(java.util.Locale.US, "%.2f", kotlin.math.abs(n.price - quote))))
        } else out += Chk("level", null)
        out += Chk("model", false)  // no model is validated for the coins (va.crypto_unq)
        return out
    }

    private fun checksJson(l: List<Chk>) = JSONArray(l.map { c ->
        JSONObject().put("code", c.code).put("ok", c.ok ?: JSONObject.NULL).put("args", JSONArray(c.args))
            .put("state", c.state ?: JSONObject.NULL).put("updated_at", c.updatedAt ?: JSONObject.NULL)
    })

    /** plans.py: the coins are never BUY / SELL and carry no watch price, so every horizon's plan is WAIT. */
    private fun waitPlan(method: String?) = JSONObject().put("setup", "WAIT").put("recommendation", false)
        .put("invalidation_refs", JSONArray()).put("method", method ?: JSONObject.NULL)

    // ---------------------------------------------------------------- economic calendar (official US sources)
    data class CalEvent(val t: Long, val name: String, val importance: Int)
    class Cal(val events: List<CalEvent>, val updatedAt: Long?) {
        /** context.calendar_status: fresh (<= 8 days) with a future event = connected (CONNECTED / NO_EVENTS). */
        fun state(ns: Long): String = when {
            updatedAt == null && events.isEmpty() -> "NOT_CONFIGURED"
            updatedAt != null && ns - updatedAt <= 8 * 86_400L && events.any { it.t > ns } ->
                if (events.any { it.importance >= 3 && it.t > ns && it.t <= ns + 24 * 3600 }) "CONNECTED" else "NO_EVENTS"
            else -> "STALE"
        }
        fun connected(ns: Long) = state(ns) in setOf("CONNECTED", "NO_EVENTS")
        /** High-impact events from 60 min before to 45 min after now (context.EMBARGO_*). */
        fun embargo(ns: Long) = events.filter { it.importance >= 3 && (ns - it.t) in -3600L..2700L }
    }

    fun parseCalendars(files: List<JSONObject>): Cal {
        val seen = HashSet<Pair<Long, String>>(); val ev = ArrayList<CalEvent>(); var up: Long? = null
        for (o in files) {
            o.optString("updated_at").takeIf { it.isNotBlank() && it != "null" }?.let {
                try { java.time.OffsetDateTime.parse(it).toEpochSecond() } catch (e: Exception) { null } }
                ?.let { u -> up = maxOf(up ?: u, u) }
            val a = o.optJSONArray("events") ?: continue
            for (i in 0 until a.length()) {
                val e = a.optJSONObject(i) ?: continue
                val t = try { java.time.OffsetDateTime.parse(e.getString("time_utc")).toEpochSecond() } catch (x: Exception) { continue }
                val k = t to e.optString("name")
                if (seen.add(k)) ev += CalEvent(t, e.optString("name"), e.optInt("importance", 1))
            }
        }
        return Cal(ev.sortedBy { it.t }, up)
    }

    private const val CONFIG = "https://raw.githubusercontent.com/derbalali76-web/gold-ai-quant/main/config/"
    fun calendar(ns: Long): Cal = parseCalendars(listOfNotNull(model("calendar_auto.json", ns),
        try { modelAt(CONFIG, "calendar.json", ns) } catch (e: Exception) { null }))

    // ---------------------------------------------------------------- gold: the user's own Twelve Data key
    const val TD = "https://api.twelvedata.com"
    const val TD_KEY = "td_key"
    @Volatile var tdKey: String? = null
    private val TD_INT = mapOf("M15" to ("15min" to 900L), "M30" to ("30min" to 1800L), "H1" to ("1h" to 3600L),
        "H4" to ("4h" to 14_400L), "D1" to ("1day" to 86_400L), "W1" to ("1week" to 604_800L))

    /** Twelve Data time_series JSON (newest first, UTC) -> closed bars, oldest first; throws with the API's message. */
    fun parseTd(body: String, stepSec: Long, nowSec: Long): List<LocalEngine.Bar> {
        val o = JSONObject(body)
        if (o.optString("status") == "error") throw ApiException(
            if (o.optInt("code") == 429 && o.optString("message").contains("minute", true)) ErrorKind.RATE_LIMITED
            else if (o.optInt("code") == 401 || o.optInt("code") == 403 || o.optInt("code") == 429) ErrorKind.BAD_GOLD_KEY
            else ErrorKind.SERVER_ERROR,
            "twelvedata: " + o.optString("message").take(120))
        val a = o.optJSONArray("values") ?: return emptyList()
        val out = ArrayList<LocalEngine.Bar>(a.length())
        for (i in 0 until a.length()) {
            val v = a.getJSONObject(i)
            val dt = v.getString("datetime")
            val t = if (dt.length <= 10) java.time.LocalDate.parse(dt).atStartOfDay(java.time.ZoneOffset.UTC).toEpochSecond()
                    else java.time.LocalDateTime.parse(dt.replace(' ', 'T')).toEpochSecond(java.time.ZoneOffset.UTC)
            if (t + stepSec > nowSec) continue
            out += LocalEngine.Bar(t, v.getString("open").toDouble(), v.getString("high").toDouble(),
                v.getString("low").toDouble(), v.getString("close").toDouble())
        }
        return out.sortedBy { it.t }
    }

    /** Gold bars, calling Twelve Data only when a new bar has closed since the cached one (credits: 800 / day). */
    private fun goldBars(key: String, tf: String, ns: Long): List<LocalEngine.Bar> {
        val (iv, step) = TD_INT.getValue(tf)
        val ck = "XAU_$iv"
        val old = readCache(ck)
        val last = old.lastOrNull()?.t
        if (last != null && ns < last + 2 * step) return old  // no new closed bar yet: no call
        val fresh = last != null && ns - last < step * (KEEP - 10)
        val size = if (fresh) (((ns - last!!) / step) + 3).coerceIn(2, 5000) else KEEP.toLong()
        val got = try { parseTd(get("$TD/time_series?symbol=XAU/USD&interval=$iv&outputsize=$size&timezone=UTC&apikey=" +
            java.net.URLEncoder.encode(key, "UTF-8"), 25_000), step, ns) }
            catch (e: ApiException) { if (usable(old, step, ns, e)) return old else throw e }
        val all = if (fresh) merge(old, got) else got
        if (all.isNotEmpty() && all != old) writeCache(ck, all)
        return all
    }

    // ---------------------------------------------------------------- «مدارس التحليل» (owner 2026-12-26)
    private val SC_STEP = mapOf("M15" to ("15m" to 900L), "H1" to ("1h" to 3600L), "H4" to ("4h" to 14_400L), "D1" to ("1d" to 86_400L), "W1" to ("1w" to 604_800L))
    private fun schoolBars(asset: String, b: List<LocalEngine.Bar>, tf: String): Schools.Bars {
        val vol = asset != "XAU"   // spot gold has no central volume
        val all = Schools.Bars(LongArray(b.size) { b[it].t }, DoubleArray(b.size) { b[it].o }, DoubleArray(b.size) { b[it].h },
            DoubleArray(b.size) { b[it].l }, DoubleArray(b.size) { b[it].c }, if (vol) DoubleArray(b.size) { b[it].v } else null,
            // the takers' share: only where the source gives it (OKX does not)
            if (vol && b.isNotEmpty() && b.all { it.tbv >= 0 && it.tbv <= it.v * 1.0001 }) DoubleArray(b.size) { b[it].tbv } else null)
        // no week is a closed market: the small early weeks of a coin must not be taken for one
        return if (tf == "W1") all else Schools.open(all)
    }
    /** Closed bars for the schools (up to [KEEP]); throws [ApiException]. Gold uses the user's own key. Blocking. */
    fun schoolBars(asset: String, tf: String): Schools.Bars {
        val ns = System.currentTimeMillis() / 1000
        val sym = Assets.symbol(asset) ?: return schoolBars(asset, goldBars(tdKey?.takeIf { it.isNotBlank() }
            ?: throw ApiException(ErrorKind.BAD_GOLD_KEY, "no key"), tf, ns), tf)
        val (iv, step) = SC_STEP.getValue(tf)
        return schoolBars(asset, bars(sym, iv, step, ns), tf)
    }
    private val deep = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, Schools.Bars>>()
    /** Up to 5000 past bars for «اختبر هذه المدرسة», kept in memory for six hours; the usual bars when more can't be had. Blocking. */
    fun schoolPast(asset: String, tf: String): Schools.Bars {
        val ns = System.currentTimeMillis() / 1000; val k = "$asset/$tf"
        deep[k]?.let { (t, b) -> if (ns - t < 6 * 3600) return b }
        val sym = Assets.symbol(asset)
        val got: List<LocalEngine.Bar> = try {
            if (sym == null) { val (iv, step) = TD_INT.getValue(tf)
                parseTd(get("$TD/time_series?symbol=XAU/USD&interval=$iv&outputsize=5000&timezone=UTC&apikey=" +
                    java.net.URLEncoder.encode(tdKey.orEmpty(), "UTF-8"), 40_000), step, ns)
            } else { val (iv, step) = SC_STEP.getValue(tf); val m = java.util.TreeMap<Long, LocalEngine.Bar>()
                for (page in 0 until 5) {
                    val end = if (m.isEmpty()) "" else "&endTime=${m.firstKey() * 1000 - 1}"
                    val q = parseKlines(get("$HOST/klines?symbol=$sym&interval=$iv&limit=1000$end"), step, ns)
                    q.forEach { m[it.t] = it }; if (q.size < 900) break
                }
                m.values.toList() }
        } catch (e: ApiException) { emptyList() }
        val b = if (got.size < 500) return schoolBars(asset, tf) else schoolBars(asset, got, tf)
        deep[k] = ns to b
        return b
    }

    /** Recent short bars for price alerts (2026-12-06): crypto 1-minute bars from [since] (the current minute
     *  included, one public call), gold the cached Twelve Data bars (no extra credit). Empty when unavailable. */
    fun alertBars(asset: String, since: Long, ns: Long): List<LocalEngine.Bar> = try {
        val from = maxOf(since, ns - 900 * 60)
        if (asset == "XAU") listOf("M15", "H1").map { readCache("XAU_" + TD_INT.getValue(it).first) }
            .firstOrNull { it.isNotEmpty() }.orEmpty().filter { it.t >= from }
        else Assets.symbol(asset)?.let { sym ->
            viaFallback { okx ->
                if (okx) parseOkx(get("$OKX/candles?instId=${okxInst(sym)}&bar=1m&limit=300", 8_000), 0L, Long.MAX_VALUE).filter { it.t >= from }
                else parseKlines(get("$HOST/klines?symbol=$sym&interval=1m&startTime=${from * 1000}&limit=1000", 8_000), 0L, Long.MAX_VALUE)
            }
        }.orEmpty()
    } catch (e: Exception) { emptyList() }

    /** Touch probabilities computed here (2026-12-07): gold with the user's key, coins when the phone engine is on,
     *  from the cached hourly bars and models/touch_models.json. null = not possible here (no bars / model / key). */
    fun touchInfo(asset: String, prices: List<Double>, now: Double?): TouchInfo? {
        val gold = asset == "XAU"
        if (gold && tdKey.isNullOrBlank()) return null
        if (!gold && !enabled) return null
        val key = if (gold) "XAU_" + TD_INT.getValue("H1").first else (Assets.symbol(asset) ?: return null) + "_1h"
        val h1 = readCache(key)
        if (h1.size < 300) return null
        val ns = System.currentTimeMillis() / 1000
        val px = now ?: h1.last().c
        return TouchModel.info(model("touch_models.json", ns), asset, h1, px, prices)
    }

    /** beginner-ideas-0.7 inputs: the asset's 24 h touch model, its scenario-history entry and its cached hourly bars. */
    fun chanceInputs(asset: String): Triple<JSONObject?, JSONObject?, List<LocalEngine.Bar>> {
        val ns = System.currentTimeMillis() / 1000
        val touch = model("touch_models.json", ns)?.optJSONObject("assets")?.optJSONObject(asset)?.optJSONObject("24")
        val hist = model("scenario_history.json", ns)?.optJSONObject("assets")?.optJSONObject(asset)
        val key = if (asset == "XAU") "XAU_" + TD_INT.getValue("H1").first else (Assets.symbol(asset) ?: "") + "_1h"
        val h1 = if (asset == "XAU" && tdKey.isNullOrBlank()) emptyList() else readCache(key)
        return Triple(touch, hist, h1)
    }

    /** OD_PREREG inputs (2026-12-07): the asset's week / month table and its cached daily bars; null when missing. */
    fun daysInputs(asset: String, horizon: String): Pair<JSONObject, List<LocalEngine.Bar>>? {
        val ns = System.currentTimeMillis() / 1000
        val t = model("scenario_history.json", ns)?.optJSONObject("assets")?.optJSONObject(asset)
            ?.optJSONObject("horizons")?.optJSONObject(horizon) ?: return null
        val key = if (asset == "XAU") "XAU_" + TD_INT.getValue("D1").first else (Assets.symbol(asset) ?: return null) + "_1d"
        val d1 = readCache(key)
        return if (d1.size < 15) null else t to d1
    }

    /** Gold bars for the chart from this phone's cache (filled with the user's own key); no call, no server. */
    fun goldCandles(tf: String, limit: Int): Candles? {
        if (tdKey.isNullOrBlank()) return null
        val iv = TD_INT[tf] ?: return null
        val b = readCache("XAU_" + iv.first).takeLast(limit)
        if (b.size < 2) return null
        return Candles(tf, b.map { it.t * 1000 }, b.map { it.o }, b.map { it.h }, b.map { it.l }, b.map { it.c })
    }

    /** The closed candles already on the phone, for PlanGate: no call. */
    fun cached(asset: String, tf: String): List<LocalEngine.Bar> = when {
        asset != "XAU" -> Assets.symbol(asset)?.let { s -> INTERVALS[tf]?.let { readCache("${s}_${it.first}") } }.orEmpty()
        tdKey.isNullOrBlank() -> emptyList()
        else -> TD_INT[tf]?.let { readCache("XAU_" + it.first) }.orEmpty()
    }

    fun gateSig(asset: String, nowMs: Long = System.currentTimeMillis()): PlanGate.Sig? =
        PlanGate.sig(cached(asset, "H1"), cached(asset, "M15"), nowMs, asset == "XAU" && goldClosed(nowMs / 1000))

    /** The same in the background, where nothing refreshed the candles yet: download the missing ones first. */
    suspend fun gateSigFresh(asset: String): PlanGate.Sig? = gateSig(asset) ?: withContext(Dispatchers.IO) {
        val ns = System.currentTimeMillis() / 1000
        try {
            if (asset == "XAU") tdKey?.takeIf { it.isNotBlank() }?.let { k -> goldLock.withLock { goldBars(k, "M15", ns); goldBars(k, "H1", ns) } }
            else Assets.symbol(asset)?.let { s -> for (tf in listOf("M15", "H1")) INTERVALS.getValue(tf).let { bars(s, it.first, it.second, ns) } }
        } catch (e: ApiException) { }
        gateSig(asset)
    }

    /** One cheap call that proves the key works (no credit when it fails). */
    suspend fun checkKey(key: String): Result<Double> = withContext(Dispatchers.IO) {
        try {
            val o = JSONObject(get("$TD/price?symbol=XAU/USD&apikey=" + java.net.URLEncoder.encode(key.trim(), "UTF-8"), 10_000))
            if (o.optString("status") == "error") Result.failure(Exception(o.optString("message").take(160)))
            else Result.success(o.getString("price").toDouble())
        } catch (e: Exception) { Result.failure(e) }
    }

    /** Gold session (features.session_of): closed from Friday 21:00 to Sunday 22:00 UTC, and on exchange holidays
     *  (owner 2026-12-24, GoldHours). */
    fun goldClosed(ns: Long): Boolean = GoldHours.closed(ns)

    /** One gold fetch at a time (screen, widget and background checks share the 8 calls / minute); a per-minute
     *  refusal from Twelve Data is waited out once (owner 2026-12-22: a new install hit «market 429»). */
    private val goldLock = kotlinx.coroutines.sync.Mutex()

    suspend fun fetchGold(): Fetched = goldLock.withLock {
        try { fetchGoldOnce() } catch (e: ApiException) {
            if (e.kind != ErrorKind.RATE_LIMITED) throw e
            kotlinx.coroutines.delay(62_000)
            fetchGoldOnce()
        }
    }

    private suspend fun fetchGoldOnce(): Fetched = withContext(Dispatchers.IO) {
        val key = tdKey?.takeIf { it.isNotBlank() } ?: throw ApiException(ErrorKind.NEEDS_GOLD_KEY, "no Twelve Data key")
        val now = Instant.now(); val ns = now.epochSecond
        val frames = linkedMapOf<String, List<LocalEngine.Bar>>()
        for (tf in listOf("M15", "M30", "H1", "H4")) frames[tf] = goldBars(key, tf, ns)  // sequential: 8 calls / minute
        val daily = goldBars(key, "D1", ns)
        val closed = goldClosed(ns)
        val live = if (closed) null else try {
            JSONObject(get("$TD/price?symbol=XAU/USD&apikey=" + java.net.URLEncoder.encode(key, "UTF-8"), 8_000)).optString("price").toDoubleOrNull()
        } catch (e: Exception) { null }
        val hist = model("scenario_history.json", ns)?.optJSONObject("assets")?.optJSONObject("XAU")
        val raw = build("XAU", frames, daily, live, now, strengthFor("XAU", ns), hist, gold = true, marketClosed = closed,
            cal = calendar(ns)).toString()
        try { Fetched(raw, DecisionParser.parse(raw)) } catch (e: ParseException) {
            throw ApiException(ErrorKind.INVALID_RESPONSE, "on-phone gold: " + e.message)
        }
    }

    /** Gold price ranges from the cached hourly bars (no extra Twelve Data call). */
    suspend fun goldRange(): RangeInfo? = withContext(Dispatchers.IO) {
        val ns = Instant.now().epochSecond
        val m = model("range_models.json", ns)?.optJSONObject("assets")?.optJSONObject("XAU") ?: return@withContext null
        val h1 = readCache("XAU_1h").takeIf { it.isNotEmpty() } ?: return@withContext null
        val out = linkedMapOf<String, RangeH>()
        for (hz in listOf("4h", "24h")) {
            val e = m.optJSONObject(hz) ?: continue
            if (!e.optBoolean("qualified")) continue
            val r = rangeOf(e.getJSONObject("params"), h1) ?: continue
            out[hz] = withEvent(RangeH(hz, r.low, r.high, r.closeAtIssue, iso(r.issuedAt), null, null), r.issuedAt, ns)
        }
        RangeInfo("XAU", out.isNotEmpty(), listOf("24h", "4h").firstOrNull { it in out }, out)
    }

    // ---------------------------------------------------------------- brief.py: today's bias and two scenarios
    private val K_GRID = (1..32).map { LocalEngine.round(0.25 * it, 2) }
    private val FT_GRID = (1..12).map { LocalEngine.round(0.5 * it, 1) }

    /** brief.build + events + attach_history / attach_first_touch / attach_outcome3, as JSON (null = no brief). */
    fun brief(dateIso: String, bias: String, quote: Double, sup0: List<Lv>, res0: List<Lv>, source: String,
              h1: List<LocalEngine.Bar>, allLevels: List<Lv>, atr: Double?, table: JSONObject?): JSONObject? {
        val sup = sup0.filter { it.price < quote }.sortedByDescending { it.price }
        val res = res0.filter { it.price > quote }.sortedBy { it.price }
        val sc = ArrayList<JSONObject>()
        fun scen(kind: String, t: Lv, nx: Lv?, inv: Double?) = JSONObject().put("kind", kind).put("trigger", t.price)
            .put("trigger_level", t.name).put("target", nx?.price ?: JSONObject.NULL).put("target_level", nx?.name ?: JSONObject.NULL)
            .put("invalidation", inv ?: JSONObject.NULL).put("hist_rate", JSONObject.NULL).put("hist_n", JSONObject.NULL)
            .put("hist_days", JSONObject.NULL)
        if (res.isNotEmpty()) sc += scen("BULL", res[0], res.getOrNull(1), sup.firstOrNull()?.price)
        if (sup.isNotEmpty()) sc += scen("BEAR", sup[0], sup.getOrNull(1), res.firstOrNull()?.price)
        if (bias == "DOWN") sc.reverse()
        if (sc.isEmpty()) return null
        // events: levels the last closed hour closed across
        val ev = JSONArray()
        if (h1.size >= 2) {
            val cp = h1[h1.size - 2].c; val cl = h1.last().c
            val lv = allLevels.sortedBy { it.price }
            for ((i, l) in lv.withIndex()) {
                val (kind, nx) = when {
                    cp <= l.price && l.price < cl -> "BULL" to lv.getOrNull(i + 1)
                    cp >= l.price && l.price > cl -> "BEAR" to lv.getOrNull(i - 1)
                    else -> continue
                }
                ev.put(JSONObject().put("kind", kind).put("level", l.price).put("level_name", l.name)
                    .put("target", nx?.price ?: JSONObject.NULL).put("target_name", nx?.name ?: JSONObject.NULL)
                    .put("hour_utc", iso(h1.last().t)))
            }
        }
        val b = JSONObject().put("date", dateIso).put("bias", bias).put("price", LocalEngine.px(quote))
            .put("scenarios", JSONArray(sc)).put("events", ev).put("source", source)
        if (table != null && atr != null && atr > 0) {
            for (x in sc) {  // attach_history
                if (x.isNull("target")) continue
                val k = kotlin.math.abs(x.getDouble("target") - x.getDouble("trigger")) / atr
                val kk = K_GRID.minByOrNull { kotlin.math.abs(it - k) }!!
                if (kotlin.math.abs(kk - k) > 0.25) continue
                val cell = table.optJSONObject(x.getString("kind"))?.optJSONArray(kk.toString()) ?: continue
                if (!cell.isNull(0)) x.put("hist_rate", cell.getDouble(0)).put("hist_n", cell.getInt(1))
                    .put("hist_days", if (table.has("days")) table.get("days") else JSONObject.NULL)
            }
            val s1 = sc.firstOrNull { it.getString("kind") == "BEAR" }?.getDouble("trigger")
            val r1 = sc.firstOrNull { it.getString("kind") == "BULL" }?.getDouble("trigger")
            if (s1 != null && r1 != null && s1 < quote && quote < r1) {
                val a = (quote - s1) / atr; val bb = (r1 - quote) / atr
                val ga = FT_GRID.minByOrNull { kotlin.math.abs(it - a) }!!; val gb = FT_GRID.minByOrNull { kotlin.math.abs(it - bb) }!!
                if (kotlin.math.abs(ga - a) <= 0.25 && kotlin.math.abs(gb - bb) <= 0.25) {
                    val key = "$ga|$gb"
                    table.optJSONObject("first_touch")?.let { ft ->
                        val c = ft.optJSONObject("cells")?.optJSONArray(key)
                        if (c != null && c.optBoolean(4)) b.put("first_touch", JSONObject().put("down_first", c.getDouble(0))
                            .put("up_first", LocalEngine.round(1 - c.getDouble(0), 3)).put("n", c.getInt(1))
                            .put("days", ft.optInt("days", 0)).put("window_hours", ft.optInt("window_hours", 48))
                            .put("down_level", LocalEngine.px(s1)).put("up_level", LocalEngine.px(r1)))
                    }
                    table.optJSONObject("outcome3")?.let { oc ->
                        val c = oc.optJSONObject("cells")?.optJSONArray(key)
                        if (c != null && c.optBoolean(8)) {
                            val p = listOf("DOWN" to c.getDouble(0), "UP" to c.getDouble(1), "NONE" to c.getDouble(2))
                            val top = p.sortedByDescending { it.second }
                            val likely = if (top[0].second - top[1].second >= 0.05) top[0].first else null
                            b.put("outcome3", JSONObject().put("p_down", c.getDouble(0)).put("p_up", c.getDouble(1))
                                .put("p_none", c.getDouble(2)).put("likely", likely ?: JSONObject.NULL).put("n", c.getInt(3))
                                .put("window_hours", oc.optInt("window_hours", 24).takeIf { it != 0 } ?: 24)
                                .put("down_level", LocalEngine.px(s1)).put("up_level", LocalEngine.px(r1))
                                .put("version", oc.optString("version").ifBlank { "outcome3-0.1.0" }))
                        }
                    }
                }
            }
        }
        return b
    }

    // ---------------------------------------------------------------- the decision, in the server's format
    private fun ref(code: String, vararg args: Any): JSONObject = JSONObject().put("code", code)
        .put("args", JSONArray().apply { args.forEach { put(it) } }).put("text_ar", code)

    /** The app shows every text from its own translated resources through the *_ref codes; the *_ar fields of the
     *  server format are only a fallback, so the phone writes language-free codes there (no hard-coded Arabic). */
    private fun dirAr(d: String) = d

    private fun iso(sec: Long) = Instant.ofEpochSecond(sec).toString()

    private fun trendJson(t: LocalEngine.Trend): JSONObject {
        val code = JSONObject(); val ar = JSONObject()
        t.perTf.forEach { (k, v) -> code.put(k, v); ar.put(k, dirAr(v)) }
        return JSONObject().put("direction", t.direction).put("strength", t.strength ?: JSONObject.NULL)
            .put("label_ar", dirAr(t.direction)).put("agreement", t.agreement).put("per_timeframe", ar)
            .put("per_timeframe_code", code)
    }

    private fun levelJson(name: String, l: LocalEngine.Level) = JSONObject().put("name", name).put("price", l.price)
        .put("zone_low", l.zoneLow).put("zone_high", l.zoneHigh).put("strength", l.strength ?: JSONObject.NULL)
        .put("strength_label_ar", l.label).put("tests", l.tests).put("timeframes", JSONArray(l.timeframes))
        .put("role_flip", l.roleFlip).put("broken_recently", l.brokenRecently).put("distance_atr", l.distanceAtr)
        .put("last_test_utc", l.lastTest?.let { iso(it) } ?: JSONObject.NULL).put("hold_probability", l.holdP ?: JSONObject.NULL)

    private fun dayLevelJson(name: String, l: LocalEngine.DayLevel) = JSONObject().put("name", name).put("price", l.price)
        .put("zone_low", l.zoneLow).put("zone_high", l.zoneHigh).put("strength", JSONObject.NULL)
        .put("strength_label_ar", if (l.tests >= 5) "STRONG" else if (l.tests >= 3) "MEDIUM" else "WEAK")
        .put("tests", l.tests).put("timeframes", JSONArray(listOf("D1"))).put("role_flip", false)
        .put("broken_recently", false).put("distance_atr", l.distanceAtr).put("hold_probability", JSONObject.NULL)

    private fun levelsJson(s: JSONArray, r: JSONArray, atr: Double?, v: String = "va.crypto_unq") = JSONObject()
        .put("supports", s).put("resistances", r)
        .put("validated", false).put("validation_ar", v).put("atr_h1", atr ?: JSONObject.NULL)

    fun build(asset: String, frames: Map<String, List<LocalEngine.Bar>>, daily: List<LocalEngine.Bar>, live: Double?,
              now: Instant, strength: LocalEngine.StrengthModel? = null, history: JSONObject? = null,
              gold: Boolean = false, marketClosed: Boolean = false, cal: Cal? = null): JSONObject {
        val ns = now.epochSecond
        val m15 = frames["M15"].orEmpty()
        val price = live ?: m15.lastOrNull()?.c ?: throw ApiException(ErrorKind.INVALID_RESPONSE, "no bars")
        val lv = LocalEngine.levels(frames, ns, price, model = strength) ?: throw ApiException(ErrorKind.INVALID_RESPONSE, "no hourly bars")
        val vreg = LocalEngine.volRegime(frames["M15"].orEmpty())
        val tr = LocalEngine.trend(frames, if (gold) vreg else "RANGE")  // the gold engine damps by its own regime
        val vcode = if (gold) "va.phone_lite" else "va.crypto_unq"
        val unq = ref(vcode)
        val levels = levelsJson(JSONArray(lv.supports.mapIndexed { i, l -> levelJson("S${i + 1}", l) }),
            JSONArray(lv.resistances.mapIndexed { i, l -> levelJson("R${i + 1}", l) }), lv.atrH1, vcode)
        val trend = trendJson(tr)
        val tilt = if (tr.direction == "UP") 1 else if (tr.direction == "DOWN") -1 else 0
        val outlooks = JSONArray().put(JSONObject().put("horizon", "HOURS").put("label_ar", "HOURS").put("action", "WAIT")
            .put("tilt", tilt).put("stance_ar", "st.wait").put("reason_ar", vcode).put("validated", false)
            .put("validation_ar", vcode).put("stance_ref", ref("st.wait")).put("reason_ref", unq)
            .put("validation_ref", unq).put("levels", levels).put("trend", trend).put("plan", waitPlan(null))
            .put("checklist", checksJson(checklist("HOURS", vreg, tr.direction, tr.agreement, tr.strength,
                lv.supports.mapIndexed { i, l -> Lv("S${i + 1}", l.price, l.distanceAtr) } +
                    lv.resistances.mapIndexed { i, l -> Lv("R${i + 1}", l.price, l.distanceAtr) }, LocalEngine.px(price), cal, ns, marketClosed))))
        for (c in LocalEngine.cards(daily, ns).orEmpty()) {
            val st = if (c.tilt > 0) "st.wait_lean_buy" else if (c.tilt < 0) "st.wait_lean_sell" else "st.wait"
            outlooks.put(JSONObject().put("horizon", c.horizon).put("label_ar", c.horizon)
                .put("action", "WAIT").put("tilt", c.tilt).put("stance_ar", st).put("reason_ar", vcode)
                .put("validated", false).put("validation_ar", vcode).put("stance_ref", ref(st))
                .put("reason_ref", unq).put("validation_ref", unq)
                .put("horizon_days", if (c.horizon == "WEEK") 5 else 21)
                .put("levels", levelsJson(JSONArray(c.supports.mapIndexed { i, l -> dayLevelJson("S${i + 1}", l) }),
                    JSONArray(c.resistances.mapIndexed { i, l -> dayLevelJson("R${i + 1}", l) }), null, vcode))
                .put("trend", trendJson(c.trend)).put("plan", waitPlan("RULE"))
                .put("checklist", checksJson(checklist(c.horizon, vreg, c.trend.direction, c.trend.agreement, c.trend.strength,
                    c.supports.mapIndexed { i, l -> Lv("S${i + 1}", l.price, l.distanceAtr) } +
                        c.resistances.mapIndexed { i, l -> Lv("R${i + 1}", l.price, l.distanceAtr) }, LocalEngine.px(price), cal, ns, marketClosed))))
        }
        val q = LocalEngine.px(price)
        val hl = lv.supports.mapIndexed { i, l -> Lv("S${i + 1}", l.price, l.distanceAtr) } +
            lv.resistances.mapIndexed { i, l -> Lv("R${i + 1}", l.price, l.distanceAtr) }
        val wk = LocalEngine.cards(daily, ns)?.firstOrNull { it.horizon == "WEEK" }
        val (bs, br, src) = if (hl.isNotEmpty()) Triple(hl.filter { it.name.startsWith("S") }, hl.filter { it.name.startsWith("R") }, "H1_LEVELS")
            else Triple(wk?.supports.orEmpty().mapIndexed { i, l -> Lv("S${i + 1}", l.price, l.distanceAtr) },
                wk?.resistances.orEmpty().mapIndexed { i, l -> Lv("R${i + 1}", l.price, l.distanceAtr) }, "DAILY_LEVELS")
        val dailyBrief = if (bs.isEmpty() && br.isEmpty()) null else brief(now.atZone(java.time.ZoneOffset.UTC).toLocalDate().toString(),
            tr.direction, q, bs, br, src, frames["H1"].orEmpty(), hl, lv.atrH1, history)
        val lastClose = (frames["M15"]?.lastOrNull()?.let { it.t + 900 }) ?: ns
        val prevDay = daily.lastOrNull()?.c
        return JSONObject()
            .put("schema_version", "1.0").put("decision_id", "local-$asset-$ns").put("mode", "LIVE").put("action", "WAIT")
            .put("instrument", Assets.pair(asset)).put("spot_or_proxy", "SPOT").put("provider", if (gold) GOLD_PROVIDER else lastSource)
            .put("quote", LocalEngine.px(price)).put("quote_timestamp_utc", now.toString())
            .put("analyzed_at_utc", now.toString()).put("model_version", MODEL)
            .put("probability_method", "none").put("calibration_sample_count", 0)
            .put("data_freshness", JSONObject().put("quote_age_seconds", (ns - lastClose).coerceAtLeast(0).toDouble())
                .put("max_allowed_seconds", 1800.0).put("is_fresh", marketClosed || ns - lastClose <= 1800)
                .put("bars_available", JSONObject().apply { frames.forEach { (k, v) -> put(k, v.size) } }))
            .put("data_quality", "GOOD").put("snapshot_hash", "local")
            .put("market_trend", trend).put("levels", levels).put("outlooks", outlooks)
            .put("vol_regime", vreg ?: JSONObject.NULL)
            .put("daily_brief", dailyBrief ?: JSONObject.NULL)
            .put("buy_pressure_4h", LocalEngine.buyPressure4h(frames["H1"].orEmpty()) ?: JSONObject.NULL)
            .put("quote_change", prevDay?.let { LocalEngine.px(price - it) } ?: JSONObject.NULL)
            .put("quote_change_pct", prevDay?.let { LocalEngine.round(100 * (price / it - 1), 2) } ?: JSONObject.NULL)
            .put("reason_short_ar", vcode).put("warning_ar", vcode)
            .put("reason_short_ref", unq).put("warning_ref", unq)
            .put("market_closed", marketClosed)
            .put("sources", JSONArray().put(JSONObject().put("source", if (gold) GOLD_PROVIDER else lastSource).put("state", "OK")
                .put("last_update_utc", iso(lastClose))))
    }
}
