package com.goldaiquant.app

import android.content.SharedPreferences

/**
 * Every asset the app can follow, in one place (owner 2026-12-04: «أضف XRP وBNB وDOGE، واجعل المستخدم يختار ما يتابعه
 * فقط، مع نافذة إضافة أصل»). [ALL] is what exists; [watched] is the user's own list, the only one the main screen,
 * the widgets, the background workers and the notifications go through. The first launch keeps the four assets the
 * app has always had, so nobody's screen changes by itself.
 */
object Assets {
    val ALL = listOf("XAU", "BTC", "ETH", "SOL", "XRP", "BNB", "DOGE")
    val CRYPTO = ALL.filter { it != "XAU" }.toSet()
    val DEFAULT = listOf("XAU", "BTC", "ETH", "SOL")
    private const val KEY = "watch_list"

    fun symbol(a: String): String? = if (a in CRYPTO) a + "USDT" else null
    fun pair(a: String) = if (a == "XAU") "XAU/USD" else "$a/USD"
    fun nameRes(a: String): Int = when (a) {
        "BTC" -> R.string.asset_btc; "ETH" -> R.string.asset_eth; "SOL" -> R.string.asset_sol
        "XRP" -> R.string.asset_xrp; "BNB" -> R.string.asset_bnb; "DOGE" -> R.string.asset_doge
        else -> R.string.asset_gold
    }
    fun shortNameRes(a: String): Int = when (a) {
        "BTC" -> R.string.ia_name_btc; "ETH" -> R.string.ia_name_eth; "SOL" -> R.string.ia_name_sol
        "XRP" -> R.string.ia_name_xrp; "BNB" -> R.string.ia_name_bnb; "DOGE" -> R.string.ia_name_doge
        else -> R.string.ia_name_xau
    }
    fun coin(a: String): Int = when (a) {
        "BTC" -> R.drawable.coin_btc; "ETH" -> R.drawable.coin_eth; "SOL" -> R.drawable.coin_sol
        "XRP" -> R.drawable.coin_xrp; "BNB" -> R.drawable.coin_bnb; "DOGE" -> R.drawable.coin_doge
        else -> R.drawable.coin_xau
    }
    fun art(a: String): Int = when (a) {
        "BTC" -> R.drawable.wa_btc; "ETH" -> R.drawable.wa_eth; "SOL" -> R.drawable.wa_sol
        "XRP" -> R.drawable.wa_xrp; "BNB" -> R.drawable.wa_bnb; "DOGE" -> R.drawable.wa_doge
        else -> R.drawable.wa_xau
    }

    /** The user's list, in their order; unknown codes dropped; never empty. */
    fun parse(raw: String?): List<String> {
        if (raw == null) return DEFAULT
        val l = raw.split(',').map { it.trim() }.filter { it in ALL }.distinct()
        return l.ifEmpty { DEFAULT }
    }
    fun watched(p: SharedPreferences): List<String> = parse(p.getString(KEY, null))
    fun available(p: SharedPreferences): List<String> = watched(p).let { w -> ALL.filter { it !in w } }

    fun add(list: List<String>, a: String): List<String> = if (a !in ALL || a in list) list else list + a
    /** The last asset can't be removed: the screen always shows one. */
    fun remove(list: List<String>, a: String): List<String> = if (list.size <= 1) list else list - a

    fun save(p: SharedPreferences, list: List<String>) = p.edit().putString(KEY, list.joinToString(",")).apply()
    fun add(p: SharedPreferences, a: String) = save(p, add(watched(p), a))
    fun remove(p: SharedPreferences, a: String) = save(p, remove(watched(p), a))

    /** Price text that stays meaningful for cheap coins: 2 decimals from 10 $ up (gold, BTC, ETH, SOL, BNB unchanged),
     *  4 for XRP-like prices, 5 under 1 $ (DOGE), otherwise a support and the price would print the same number. */
    fun decimals(v: Double): Int = kotlin.math.abs(v).let { if (it >= 10) 2 else if (it >= 1) 4 else 5 }
    fun fmt(v: Double, group: Boolean = false): String =
        String.format(java.util.Locale.US, "%" + (if (group) "," else "") + "." + decimals(v) + "f", v)

    /** A change (or a gap) printed with the decimals of the price it belongs to: +2.04 for gold, not +2.0380. */
    fun fmtLike(v: Double, ref: Double): String = String.format(java.util.Locale.US, "%." + decimals(ref) + "f", v)

    /** Search in the add-asset window: code, pair or the localized name, case- and diacritics-insensitive enough. */
    fun matches(a: String, name: String, q: String): Boolean {
        val s = q.trim().lowercase()
        return s.isEmpty() || a.lowercase().contains(s) || pair(a).lowercase().contains(s) || name.lowercase().contains(s)
    }
}
