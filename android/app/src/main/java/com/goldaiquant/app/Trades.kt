package com.goldaiquant.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI

/** «صفقاتنا» (owner 2026-12-04): every «اشترِ ثم بِع» / «بِع ثم اشترِ» idea the app showed, as a trade with its
 *  duration, from the public ledger (studies/our_trades.json, built by ledger/trades.py). Read-only. */
object Trades {
    const val URL = "https://raw.githubusercontent.com/derbalali76-web/ai-quant-ledger/main/studies/our_trades.json"

    data class Row(val asset: String, val sellFirst: Boolean, val entry: Double, val entryAt: String, val exit: Double,
                   val exitAt: String, val why: String, val pct: Double, val minutes: Int)
    data class Sum(val n: Int, val wins: Int, val sumPct: Double, val avgPct: Double, val avgMinutes: Int)
    data class Stats(val total: Sum, val byAsset: Map<String, Sum>, val rows: List<Row>, val since: String?)

    private fun sum(o: JSONObject?): Sum = Sum(o?.optInt("n") ?: 0, o?.optInt("wins") ?: 0, o?.optDouble("sum_pct", 0.0) ?: 0.0,
        o?.optDouble("avg_pct", 0.0) ?: 0.0, o?.optInt("avg_minutes") ?: 0)

    fun parse(text: String): Stats? = try {
        val o = JSONObject(text)
        val ba = o.optJSONObject("by_asset")
        val by = listOf("XAU", "BTC", "ETH", "SOL").mapNotNull { a -> ba?.optJSONObject(a)?.let { a to sum(it) } }.toMap()
        val t = o.optJSONArray("trades")
        val rows = (0 until (t?.length() ?: 0)).map { i ->
            val x = t!!.getJSONObject(i)
            Row(x.optString("asset"), x.optString("side") == "SELL_FIRST", x.optDouble("entry"), x.optString("entry_at"),
                x.optDouble("exit"), x.optString("exit_at"), x.optString("exit_why"), x.optDouble("result_pct"), x.optInt("minutes"))
        }
        Stats(sum(o.optJSONObject("total")), by, rows, o.optString("since").ifBlank { null }?.takeIf { it != "null" })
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

    /** "3h 20m" style duration, with the unit letters from the strings. */
    fun dur(minutes: Int, h: String, m: String): String =
        if (minutes >= 60) "${minutes / 60}$h ${minutes % 60}$m" else "$minutes$m"
}
