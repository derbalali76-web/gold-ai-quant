package com.goldaiquant.app

import android.content.SharedPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Binance READ-ONLY link (owner 2026-12-07): fills «سعر شرائي» from the user's own spot trades, so nothing is typed.
 * The key stays on this phone (SecretBox, Android Keystore) and is sent only to api.binance.com. A key that can trade or
 * withdraw is refused (GET /sapi/v1/account/apiRestrictions). Cost = average cost of the coins still held, rebuilt
 * from the last 1000 trades of the USDT pair: buys add (price × qty + a USDT fee), sells remove at the average; a fee
 * paid in the coin itself lowers the quantity; a fee paid in BNB is not counted (as in the owner's fee rule).
 */
object BinanceLink {
    const val HOST = "https://api.binance.com"
    private const val K = "bn_key"
    private const val S = "bn_secret"

    enum class Check { OK, NOT_READ_ONLY, BAD_KEY, UNREACHABLE }
    data class Holding(val qty: Double, val avgCost: Double?, val complete: Boolean)

    fun linked(p: SharedPreferences) = p.contains(K) && p.contains(S)
    fun clear(p: SharedPreferences) { p.edit().remove(K).remove(S).apply() }
    private fun creds(p: SharedPreferences): Pair<String, String>? {
        val k = SecretBox.open(p.getString(K, null)) ?: return null
        val s = SecretBox.open(p.getString(S, null)) ?: return null
        return k to s
    }

    fun sign(secret: String, query: String): String {
        val m = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(secret.toByteArray(), "HmacSHA256")) }
        return m.doFinal(query.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    private fun get(path: String, params: String, key: String, secret: String): Pair<Int, String> {
        val q = (if (params.isEmpty()) "" else "$params&") + "recvWindow=10000&timestamp=${System.currentTimeMillis()}"
        val c = (URI("$HOST$path?$q&signature=${sign(secret, q)}").toURL().openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000; readTimeout = 20_000; setRequestProperty("X-MBX-APIKEY", key)
        }
        return try {
            val code = c.responseCode
            code to ((if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: "")
        } finally { c.disconnect() }
    }

    /** Check the key's permissions; save it (encrypted) only when it can read and can neither trade nor withdraw. */
    suspend fun link(p: SharedPreferences, key: String, secret: String): Check = withContext(Dispatchers.IO) {
        val (code, body) = try { get("/sapi/v1/account/apiRestrictions", "", key.trim(), secret.trim()) }
            catch (e: Exception) { return@withContext Check.UNREACHABLE }
        if (code == 401 || code == 400) return@withContext Check.BAD_KEY
        if (code !in 200..299) return@withContext Check.UNREACHABLE
        val r = try { JSONObject(body) } catch (e: Exception) { return@withContext Check.UNREACHABLE }
        val ok = readOnly(r)
        if (ok) p.edit().putString(K, SecretBox.seal(key.trim())).putString(S, SecretBox.seal(secret.trim())).apply()
        if (ok) Check.OK else Check.NOT_READ_ONLY
    }

    fun readOnly(r: JSONObject): Boolean = r.optBoolean("enableReading") &&
        listOf("enableSpotAndMarginTrading", "enableWithdrawals", "enableInternalTransfer", "enableMargin", "enableFutures",
            "permitsUniversalTransfer", "enableVanillaOptions", "enablePortfolioMarginTrading").none { r.optBoolean(it) }

    /** Average cost of what is held now (pure: balance + trades, oldest first). complete = the trades explain the balance. */
    fun holding(base: String, balance: Double, trades: JSONArray): Holding {
        var qty = 0.0; var cost = 0.0
        for (i in 0 until trades.length()) {
            val t = trades.getJSONObject(i)
            val q = t.getString("qty").toDouble(); val quote = t.getString("quoteQty").toDouble()
            val fee = t.optString("commission").toDoubleOrNull() ?: 0.0
            val feeAsset = t.optString("commissionAsset")
            if (t.optBoolean("isBuyer")) {
                qty += q - (if (feeAsset == base) fee else 0.0)
                cost += quote + (if (feeAsset == "USDT") fee else 0.0)
            } else if (qty > 0) {
                val sold = minOf(q, qty)
                cost -= cost * sold / qty
                qty -= sold
            }
        }
        val complete = balance > 0 && qty > 0 && kotlin.math.abs(qty - balance) <= 0.01 * balance
        return Holding(balance, if (qty > 0) cost / qty else null, complete)
    }

    /** The current asset's holding from Binance, or null when not linked / not reachable / not a coin. */
    suspend fun fetch(p: SharedPreferences, asset: String): Holding? = withContext(Dispatchers.IO) {
        val (key, secret) = creds(p) ?: return@withContext null
        val sym = Assets.symbol(asset) ?: return@withContext null
        val base = sym.removeSuffix("USDT")
        try {
            val (c1, acc) = get("/api/v3/account", "omitZeroBalances=true", key, secret)
            if (c1 !in 200..299) return@withContext null
            val bal = JSONObject(acc).optJSONArray("balances")?.let { a ->
                (0 until a.length()).map { a.getJSONObject(it) }.firstOrNull { it.optString("asset") == base }
            }?.let { it.optString("free").toDouble() + it.optString("locked").toDouble() } ?: 0.0
            if (bal <= 0) return@withContext Holding(0.0, null, true)
            val (c2, tr) = get("/api/v3/myTrades", "symbol=$sym&limit=1000", key, secret)
            if (c2 !in 200..299) return@withContext null
            holding(base, bal, JSONArray(tr))
        } catch (e: Exception) { null }
    }
}
