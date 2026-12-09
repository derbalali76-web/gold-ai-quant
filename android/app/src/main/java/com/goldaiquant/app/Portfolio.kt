package com.goldaiquant.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI

/**
 * «صفقاتنا» (owner 2026-12-02): the public virtual account — 1000 USD per asset trading the app's own hours ideas
 * (ledger paper-portfolio-0.1). Read-only: the ledger trades, the app shows.
 */
object Portfolio {
    const val URL = "https://raw.githubusercontent.com/derbalali76-web/ai-quant-ledger/main/studies/portfolio_stats.json"

    data class AssetRow(val asset: String, val equity: Double, val returnPct: Double, val trades: Int, val wins: Int,
                        val openEntry: Double?, val openPrice: Double?, val halfSold: Boolean,
                        val since: String? = null, val openedAt: String? = null, val history: List<Hist> = emptyList(),
                        val openTarget: Double? = null, val openStop: Double? = null, val opps: Opps? = null,
                        val openFloor: Double? = null, val openParts: Int = 0, val marketUp: Boolean? = null)
    /** «كل الفرص»: every buy idea since 0.2 began, played alone with the account's rules (taken = the account bought it). */
    data class Opp(val at: String, val entry: Double, val target: Double, val stop: Double, val why: String?, val exit: Double?,
                   val exitAt: String?, val taken: Boolean, val side: String = "BUY", val holder: Boolean = false,
                   val asset: String? = null)
    data class Opps(val n: Int, val target: Int, val stop: Int, val open: Int, val rate: Double?, val list: List<Opp>)
    /** One closed trade of one asset (2026-12-08: every trade since the asset's start, newest first). */
    data class Hist(val opened: String, val closed: String, val entry: Double, val exit: Double?, val halfAt: Double?,
                    val pnlUsd: Double, val pnlPct: Double, val why: String, val buys: List<Pair<String, Double>> = emptyList())
    val ORDER = listOf("XAU", "BTC", "ETH", "SOL", "XRP", "BNB", "DOGE")
    data class Trade(val asset: String, val entry: Double, val pnlUsd: Double, val pnlPct: Double, val opened: String,
                     val closed: String, val why: String)
    data class Stats(val equity: Double, val start: Double, val returnPct: Double, val trades: Int, val wins: Int,
                     val maxDd: Double, val assets: List<AssetRow>, val recent: List<Trade>, val curve: List<Double>,
                     val since: String?, val lastRun: String?, val label: String? = null)

    /** One asset as its own account (for the share card of «ماذا لو اتبعت تطبيقنا في …»). */
    fun one(s: Stats, a: AssetRow, label: String): Stats {
        var eq = 1000.0; var peak = eq; var dd = 0.0
        val curve = mutableListOf(eq)
        a.history.reversed().forEach { h -> eq += h.pnlUsd; curve += eq; peak = maxOf(peak, eq); dd = minOf(dd, eq / peak - 1) }
        return Stats(a.equity, 1000.0, a.returnPct, a.trades, a.wins, dd * 100, listOf(a),
            s.recent.filter { it.asset == a.asset }, curve, a.since, s.lastRun, label)
    }

    private fun JSONObject.d(k: String): Double? = if (has(k) && !isNull(k)) optDouble(k).takeIf { !it.isNaN() } else null

    fun parse(text: String): Stats? = try {
        val o = JSONObject(text)
        val t = o.getJSONObject("total")
        val a = o.getJSONObject("assets")
        val tr = o.optJSONArray("trades")
        val recent = (0 until (tr?.length() ?: 0)).map { i ->
            val x = tr!!.getJSONObject(i)
            Trade(x.optString("asset"), x.d("entry") ?: 0.0, x.d("pnl_usd") ?: 0.0, x.d("pnl_pct") ?: 0.0,
                x.optString("opened"), x.optString("closed"), x.optString("why"))
        }
        val rows = ORDER.mapNotNull { k ->
            a.optJSONObject(k)?.let { r ->
                val op = r.optJSONObject("open")
                val h = r.optJSONArray("history")
                val hist = if (h != null) (0 until h.length()).map { i ->
                    val x = h.getJSONObject(i)
                    val bs = x.optJSONArray("buys")
                    Hist(x.optString("opened"), x.optString("closed"), x.d("entry") ?: 0.0, x.d("exit"), x.d("half_at"),
                        x.d("pnl_usd") ?: 0.0, x.d("pnl_pct") ?: 0.0, x.optString("why"),
                        (0 until (bs?.length() ?: 0)).map { k -> bs!!.getJSONObject(k).let { it.optString("bar") to (it.d("price") ?: 0.0) } })
                } else recent.filter { it.asset == k }.map {   // an older file: the recent trades of this asset
                    Hist(it.opened, it.closed, it.entry, null, null, it.pnlUsd, it.pnlPct, it.why)
                }
                AssetRow(k, r.d("equity") ?: 0.0, r.d("return_pct") ?: 0.0, r.optInt("trades"), r.optInt("wins"),
                    op?.d("entry"), op?.d("price"), op?.optBoolean("half_sold") == true,
                    r.optString("since").ifBlank { null }, op?.optString("opened")?.ifBlank { null }, hist,
                    op?.d("target"), op?.d("cancel"), r.optJSONObject("opps")?.let { q ->
                        val l = q.optJSONArray("list")
                        Opps(q.optInt("n"), q.optInt("target"), q.optInt("stop"), q.optInt("open"), q.d("rate"),
                            (0 until (l?.length() ?: 0)).map { i ->
                                val x = l!!.getJSONObject(i)
                                Opp(x.optString("at"), x.d("entry") ?: 0.0, x.d("target") ?: 0.0, x.d("stop") ?: 0.0,
                                    x.optString("why").ifBlank { null }?.takeIf { it != "null" }, x.d("exit"),
                                    x.optString("exit_at").ifBlank { null }?.takeIf { it != "null" }, x.optBoolean("taken"),
                                    x.optString("side", "BUY").ifBlank { "BUY" }, x.optBoolean("holder"),
                                    x.optString("asset").ifBlank { null } ?: k)
                            })
                    }, op?.d("floor"), op?.optJSONArray("buys")?.length() ?: 0,
                    if (r.has("market") && !r.isNull("market")) r.optBoolean("market") else null)
            }
        }
        val cv = o.optJSONArray("curve")
        val curve = (0 until (cv?.length() ?: 0)).mapNotNull { cv!!.getJSONObject(it).d("equity") }
        Stats(t.d("equity") ?: 0.0, t.d("start") ?: 4000.0, t.d("return_pct") ?: 0.0, t.optInt("trades"), t.optInt("wins"),
            t.d("max_drawdown_pct") ?: 0.0, rows, recent, curve,
            cv?.takeIf { it.length() > 0 }?.getJSONObject(0)?.optString("day"), o.optString("last_run").ifBlank { null })
    } catch (e: Exception) { null }

    suspend fun load(): Stats? = withContext(Dispatchers.IO) {
        try {
            val c = (URI(URL).toURL().openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000; readTimeout = 30_000; useCaches = false
            }
            try { if (c.responseCode == 200) parse(c.inputStream.bufferedReader().use { it.readText() }) else null }
            finally { c.disconnect() }
        } catch (e: Exception) { null }
    }
}
