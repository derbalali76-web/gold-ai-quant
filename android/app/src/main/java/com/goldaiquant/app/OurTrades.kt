package com.goldaiquant.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI

/** «صفقاتنا» our-trades-0.1 (owner 2026-12-09): a trade each time the app said «اشترِ عند X» — the won ones with their
 *  profit, the open ones with their loss now and how long they have been open, and the net of all. From the public
 *  ledger (studies/our_trades_v2.json, ledger/ourtrades.py). Read-only. */
object OurTrades {
    /** our-trades-0.4 (owner 2026-12-14, research/exits): quick «اشترِ» in the hours frame only where the test stayed positive. */
    val LIVE = setOf("XAU", "BTC", "ETH", "SOL", "XRP", "BNB", "DOGE")   // 0.5 (owner 2026-12-15): every asset again
    @Volatile var last: Stats? = null
    /** An open trade of [asset] closed at −0.65 % (gold −15 $) or worse: no new «اشترِ» there until it recovers or exits. */
    fun hurt(asset: String): Boolean = last?.open?.any { o ->
        o.asset == asset && o.now != null && (if (asset == "XAU") o.now <= o.entry - 15.0 else o.now <= o.entry * (1 - 0.0065))
    } ?: false

    const val URL = "https://raw.githubusercontent.com/derbalali76-web/ai-quant-ledger/main/studies/our_trades_v2.json"
    /** 2026-12-11: «بيع ثم إعادة شراء» (ledger/oursells.py) — same shape, entry = the sale, exit = the buy-back. */
    const val SELLS_URL = "https://raw.githubusercontent.com/derbalali76-web/ai-quant-ledger/main/studies/our_sells_v1.json"

    data class Sum(val n: Int, val wins: Int, val open: Int, val winRate: Double?, val realized: Double, val openNow: Double,
                   val net: Double, val stopped: Int = 0)
    data class Win(val asset: String, val entry: Double, val opened: String, val exit: Double, val closed: String,
                   val pct: Double, val waited: Boolean, val strength: String?, val kind: String? = null)
    data class Open(val asset: String, val entry: Double, val opened: String, val target: Double, val now: Double?,
                    val nowPct: Double?, val days: Double, val strength: String?,
                    val sellIf: Double? = null, val kind: String? = null)
    data class Stats(val total: Sum, val byAsset: Map<String, Sum>, val wins: List<Win>, val open: List<Open>, val since: String?,
                     val stops: List<Win> = emptyList())

    private fun sum(o: JSONObject?) = Sum(o?.optInt("n") ?: 0, o?.optInt("wins") ?: 0, o?.optInt("open") ?: 0,
        o?.takeIf { it.has("win_rate") && !it.isNull("win_rate") }?.getDouble("win_rate"),
        o?.optDouble("realized_pct", 0.0) ?: 0.0, o?.optDouble("open_now_pct", 0.0) ?: 0.0, o?.optDouble("net_pct", 0.0) ?: 0.0,
        o?.optInt("stopped") ?: 0)

    private fun s(x: JSONObject, k: String) = x.optString(k).ifBlank { null }?.takeIf { it != "null" }

    fun parse(text: String): Stats? = try {
        val o = JSONObject(text)
        val ba = o.optJSONObject("by_asset")
        val w = o.optJSONArray("wins")
        val op = o.optJSONArray("open")
        val sp = o.optJSONArray("stops")
        Stats(sum(o.optJSONObject("total")), Assets.ALL.associateWith { sum(ba?.optJSONObject(it)) },
            (0 until (w?.length() ?: 0)).map { i -> val x = w!!.getJSONObject(i)
                Win(x.optString("asset"), x.optDouble("entry"), x.optString("opened"), x.optDouble("exit"), x.optString("closed"),
                    x.optDouble("pnl_pct"), x.optBoolean("waited"), s(x, "strength"), s(x, "kind")) },
            (0 until (op?.length() ?: 0)).map { i -> val x = op!!.getJSONObject(i)
                Open(x.optString("asset"), x.optDouble("entry"), x.optString("opened"), x.optDouble("target"),
                    if (x.isNull("now")) null else x.optDouble("now"), if (x.isNull("now_pct")) null else x.optDouble("now_pct"),
                    x.optDouble("days"), s(x, "strength"), if (x.isNull("sell_if")) null else x.optDouble("sell_if", Double.NaN).takeIf { !it.isNaN() }, s(x, "kind")) },
            s(o, "since"),
            (0 until (sp?.length() ?: 0)).map { i -> val x = sp!!.getJSONObject(i)
                Win(x.optString("asset"), x.optDouble("entry"), x.optString("opened"), x.optDouble("exit"), x.optString("closed"),
                    x.optDouble("pnl_pct"), false, s(x, "strength"), s(x, "kind")) })
    } catch (e: Exception) { null }

    suspend fun load(url: String = URL): Stats? = withContext(Dispatchers.IO) {
        try {
            val c = (URI(url).toURL().openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000; readTimeout = 30_000; useCaches = false
            }
            try { if (c.responseCode == 200) parse(c.inputStream.bufferedReader().use { it.readText() })?.also { if (url == URL) last = it } else null }
            finally { c.disconnect() }
        } catch (e: Exception) { null }
    }
}
