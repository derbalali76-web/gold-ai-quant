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
                        val openEntry: Double?, val openPrice: Double?, val halfSold: Boolean)
    data class Trade(val asset: String, val entry: Double, val pnlUsd: Double, val pnlPct: Double, val opened: String,
                     val closed: String, val why: String)
    data class Stats(val equity: Double, val start: Double, val returnPct: Double, val trades: Int, val wins: Int,
                     val maxDd: Double, val assets: List<AssetRow>, val recent: List<Trade>, val curve: List<Double>,
                     val since: String?, val lastRun: String?)

    private fun JSONObject.d(k: String): Double? = if (has(k) && !isNull(k)) optDouble(k).takeIf { !it.isNaN() } else null

    fun parse(text: String): Stats? = try {
        val o = JSONObject(text)
        val t = o.getJSONObject("total")
        val a = o.getJSONObject("assets")
        val rows = listOf("XAU", "BTC", "ETH", "SOL").mapNotNull { k ->
            a.optJSONObject(k)?.let { r ->
                val op = r.optJSONObject("open")
                AssetRow(k, r.d("equity") ?: 0.0, r.d("return_pct") ?: 0.0, r.optInt("trades"), r.optInt("wins"),
                    op?.d("entry"), op?.d("price"), op?.optBoolean("half_sold") == true)
            }
        }
        val tr = o.optJSONArray("trades")
        val recent = (0 until (tr?.length() ?: 0)).map { i ->
            val x = tr!!.getJSONObject(i)
            Trade(x.optString("asset"), x.d("entry") ?: 0.0, x.d("pnl_usd") ?: 0.0, x.d("pnl_pct") ?: 0.0,
                x.optString("opened"), x.optString("closed"), x.optString("why"))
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
