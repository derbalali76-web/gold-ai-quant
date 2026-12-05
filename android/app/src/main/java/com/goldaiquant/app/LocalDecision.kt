package com.goldaiquant.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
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
    const val MODEL = "on-phone-1"
    const val KEY = "on_phone_engine"

    /** Settings switch «الحساب على الهاتف» (off by default while it is tried). Read by every [ApiClient]. */
    @Volatile var enabled = false
    fun load(p: android.content.SharedPreferences) { enabled = p.getBoolean(KEY, false) }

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
            if (conn.responseCode != 200) throw ApiException(ErrorKind.SERVER_ERROR, "binance ${conn.responseCode}")
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (e: ApiException) { throw e } catch (e: Exception) {
            throw ApiException(ErrorKind.NO_CONNECTION, "binance")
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
            val f = INTERVALS.mapValues { (_, v) -> async { parseKlines(get("$HOST/klines?symbol=$sym&interval=${v.first}&limit=1000"), v.second, ns) } }
            val d = async { parseKlines(get("$HOST/klines?symbol=$sym&interval=1d&limit=1000"), 86_400L, ns) }
            val p = async { try { JSONObject(get("$HOST/ticker/price?symbol=$sym", 8_000)).getString("price").toDouble() } catch (e: Exception) { null } }
            Triple(f.mapValues { it.value.await() }, d.await(), p.await())
        }
        val raw = build(asset, frames, daily, live, now).toString()
        try { Fetched(raw, DecisionParser.parse(raw)) } catch (e: ParseException) {
            throw ApiException(ErrorKind.INVALID_RESPONSE, "on-phone: " + e.message)
        }
    }

    // ---------------------------------------------------------------- checklist.py and plans.py
    data class Chk(val code: String, val ok: Boolean?, val args: List<String> = emptyList(), val state: String? = null)
    data class Lv(val name: String, val price: Double, val distanceAtr: Double)

    /** checklist.build for the phone: no economic calendar here yet, so «news» is unknown (never «no news»). */
    fun checklist(horizon: String, volRegime: String?, direction: String?, agreement: Double?, strength: Int?,
                  levels: List<Lv>, quote: Double?): List<Chk> {
        val out = arrayListOf(Chk("session", true), Chk("news", null, state = "NOT_CONFIGURED"))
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
            .put("state", c.state ?: JSONObject.NULL).put("updated_at", JSONObject.NULL)
    })

    /** plans.py: the coins are never BUY / SELL and carry no watch price, so every horizon's plan is WAIT. */
    private fun waitPlan(method: String?) = JSONObject().put("setup", "WAIT").put("recommendation", false)
        .put("invalidation_refs", JSONArray()).put("method", method ?: JSONObject.NULL)

    // ---------------------------------------------------------------- the decision, in the server's format
    private fun ref(code: String, vararg args: Any): JSONObject = JSONObject().put("code", code)
        .put("args", JSONArray().apply { args.forEach { put(it) } }).put("text_ar", AR[code] ?: "")

    private val AR = mapOf(
        "va.crypto_unq" to "تحليل فقط: لم يُعتمد أي نموذج لهذه العملة بعد — لا توصيات حتى يجتاز اختبار خارج العينة",
        "st.wait" to "انتظار", "st.wait_lean_buy" to "انتظار (ميل للشراء)", "st.wait_lean_sell" to "انتظار (ميل للبيع)")

    private fun dirAr(d: String) = when (d) { "UP" -> "صاعد"; "DOWN" -> "هابط"; "SIDEWAYS" -> "عرضي"; else -> "غير معروف" }

    private fun iso(sec: Long) = Instant.ofEpochSecond(sec).toString()

    private fun trendJson(t: LocalEngine.Trend): JSONObject {
        val code = JSONObject(); val ar = JSONObject()
        t.perTf.forEach { (k, v) -> code.put(k, v); ar.put(k, dirAr(v)) }
        return JSONObject().put("direction", t.direction).put("strength", t.strength ?: JSONObject.NULL)
            .put("label_ar", dirAr(t.direction)).put("agreement", t.agreement).put("per_timeframe", ar)
            .put("per_timeframe_code", code)
    }

    private fun levelJson(name: String, l: LocalEngine.Level) = JSONObject().put("name", name).put("price", l.price)
        .put("zone_low", l.zoneLow).put("zone_high", l.zoneHigh).put("strength", JSONObject.NULL)
        .put("strength_label_ar", "غير مُقيَّم").put("tests", l.tests).put("timeframes", JSONArray(l.timeframes))
        .put("role_flip", l.roleFlip).put("broken_recently", l.brokenRecently).put("distance_atr", l.distanceAtr)
        .put("last_test_utc", l.lastTest?.let { iso(it) } ?: JSONObject.NULL).put("hold_probability", JSONObject.NULL)

    private fun dayLevelJson(name: String, l: LocalEngine.DayLevel) = JSONObject().put("name", name).put("price", l.price)
        .put("zone_low", l.zoneLow).put("zone_high", l.zoneHigh).put("strength", JSONObject.NULL)
        .put("strength_label_ar", if (l.tests >= 5) "قوي" else if (l.tests >= 3) "متوسط" else "ضعيف")
        .put("tests", l.tests).put("timeframes", JSONArray(listOf("D1"))).put("role_flip", false)
        .put("broken_recently", false).put("distance_atr", l.distanceAtr).put("hold_probability", JSONObject.NULL)

    private fun levelsJson(s: JSONArray, r: JSONArray, atr: Double?) = JSONObject().put("supports", s).put("resistances", r)
        .put("validated", false).put("validation_ar", AR["va.crypto_unq"]).put("atr_h1", atr ?: JSONObject.NULL)

    fun build(asset: String, frames: Map<String, List<LocalEngine.Bar>>, daily: List<LocalEngine.Bar>, live: Double?,
              now: Instant): JSONObject {
        val ns = now.epochSecond
        val m15 = frames["M15"].orEmpty()
        val price = live ?: m15.lastOrNull()?.c ?: throw ApiException(ErrorKind.INVALID_RESPONSE, "no bars")
        val lv = LocalEngine.levels(frames, ns, price) ?: throw ApiException(ErrorKind.INVALID_RESPONSE, "no hourly bars")
        val tr = LocalEngine.trend(frames)
        val vreg = LocalEngine.volRegime(frames["M15"].orEmpty())
        val unq = ref("va.crypto_unq")
        val levels = levelsJson(JSONArray(lv.supports.mapIndexed { i, l -> levelJson("S${i + 1}", l) }),
            JSONArray(lv.resistances.mapIndexed { i, l -> levelJson("R${i + 1}", l) }), lv.atrH1)
        val trend = trendJson(tr)
        val tilt = if (tr.direction == "UP") 1 else if (tr.direction == "DOWN") -1 else 0
        val outlooks = JSONArray().put(JSONObject().put("horizon", "HOURS").put("label_ar", "ساعات").put("action", "WAIT")
            .put("tilt", tilt).put("stance_ar", AR["st.wait"]).put("reason_ar", AR["va.crypto_unq"]).put("validated", false)
            .put("validation_ar", AR["va.crypto_unq"]).put("stance_ref", ref("st.wait")).put("reason_ref", unq)
            .put("validation_ref", unq).put("levels", levels).put("trend", trend).put("plan", waitPlan(null))
            .put("checklist", checksJson(checklist("HOURS", vreg, tr.direction, tr.agreement, tr.strength,
                lv.supports.mapIndexed { i, l -> Lv("S${i + 1}", l.price, l.distanceAtr) } +
                    lv.resistances.mapIndexed { i, l -> Lv("R${i + 1}", l.price, l.distanceAtr) }, LocalEngine.px(price)))))
        for (c in LocalEngine.cards(daily, ns).orEmpty()) {
            val st = if (c.tilt > 0) "st.wait_lean_buy" else if (c.tilt < 0) "st.wait_lean_sell" else "st.wait"
            outlooks.put(JSONObject().put("horizon", c.horizon).put("label_ar", if (c.horizon == "WEEK") "أسبوع" else "شهر")
                .put("action", "WAIT").put("tilt", c.tilt).put("stance_ar", AR[st]).put("reason_ar", AR["va.crypto_unq"])
                .put("validated", false).put("validation_ar", AR["va.crypto_unq"]).put("stance_ref", ref(st))
                .put("reason_ref", unq).put("validation_ref", unq)
                .put("horizon_days", if (c.horizon == "WEEK") 5 else 21)
                .put("levels", levelsJson(JSONArray(c.supports.mapIndexed { i, l -> dayLevelJson("S${i + 1}", l) }),
                    JSONArray(c.resistances.mapIndexed { i, l -> dayLevelJson("R${i + 1}", l) }), null))
                .put("trend", trendJson(c.trend)).put("plan", waitPlan("RULE"))
                .put("checklist", checksJson(checklist(c.horizon, vreg, c.trend.direction, c.trend.agreement, c.trend.strength,
                    c.supports.mapIndexed { i, l -> Lv("S${i + 1}", l.price, l.distanceAtr) } +
                        c.resistances.mapIndexed { i, l -> Lv("R${i + 1}", l.price, l.distanceAtr) }, LocalEngine.px(price)))))
        }
        val lastClose = (frames["M15"]?.lastOrNull()?.let { it.t + 900 }) ?: ns
        val prevDay = daily.lastOrNull()?.c
        return JSONObject()
            .put("schema_version", "1.0").put("decision_id", "local-$asset-$ns").put("mode", "LIVE").put("action", "WAIT")
            .put("instrument", Assets.pair(asset)).put("spot_or_proxy", "SPOT").put("provider", PROVIDER)
            .put("quote", LocalEngine.px(price)).put("quote_timestamp_utc", now.toString())
            .put("analyzed_at_utc", now.toString()).put("model_version", MODEL)
            .put("probability_method", "none").put("calibration_sample_count", 0)
            .put("data_freshness", JSONObject().put("quote_age_seconds", (ns - lastClose).coerceAtLeast(0).toDouble())
                .put("max_allowed_seconds", 1800.0).put("is_fresh", ns - lastClose <= 1800)
                .put("bars_available", JSONObject().apply { frames.forEach { (k, v) -> put(k, v.size) } }))
            .put("data_quality", "GOOD").put("snapshot_hash", "local")
            .put("market_trend", trend).put("levels", levels).put("outlooks", outlooks)
            .put("vol_regime", vreg ?: JSONObject.NULL)
            .put("buy_pressure_4h", LocalEngine.buyPressure4h(frames["H1"].orEmpty()) ?: JSONObject.NULL)
            .put("quote_change", prevDay?.let { LocalEngine.px(price - it) } ?: JSONObject.NULL)
            .put("quote_change_pct", prevDay?.let { LocalEngine.round(100 * (price / it - 1), 2) } ?: JSONObject.NULL)
            .put("reason_short_ar", AR["va.crypto_unq"]).put("warning_ar", AR["va.crypto_unq"])
            .put("reason_short_ref", unq).put("warning_ref", unq)
            .put("market_closed", false)
            .put("sources", JSONArray().put(JSONObject().put("source", PROVIDER).put("state", "OK")
                .put("last_update_utc", iso(lastClose))))
    }
}
