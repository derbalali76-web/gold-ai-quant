package com.goldaiquant.app

import android.content.SharedPreferences

/**
 * «سعر شرائي» (owner 2026-12-06): the price the trader actually paid for an asset he holds, kept on the phone only.
 * From it the app shows the result now after fees and the sell target of the owner's own rule (+0.65 % on coins,
 * +15 USD on gold), and keeps one price alert at that target.
 * Fees as the owner pays them: coins 0.15 % for buy + sell together, gold 2 USD for buy + sell together.
 */
object CostBasis {
    const val CRYPTO_TARGET_PCT = 0.65
    const val GOLD_TARGET_USD = 15.0
    const val CRYPTO_FEE_PCT = 0.15
    const val GOLD_FEE_USD = 2.0

    private fun k(a: String) = "cost_$a"
    private fun ka(a: String) = "cost_alert_$a"

    /** owner 2026-12-21 («احذف ادخال سعر الشراء لترى هدفك»): the feature is retired — no buy price is read any more, so no
     *  hidden target, notice or alert follows from one saved earlier. */
    @Suppress("UNUSED_PARAMETER")
    fun get(p: SharedPreferences, a: String): Double? = null
    fun all(p: SharedPreferences): Map<String, Double> = Assets.ALL.mapNotNull { a -> get(p, a)?.let { a to it } }.toMap()
    fun set(p: SharedPreferences, a: String, v: Double?) {
        p.edit().apply { if (v != null && v > 0) putString(k(a), v.toString()) else remove(k(a)) }.apply()
    }

    /** Key of the price alert this phone keeps at the target (so a new price replaces it). */
    fun alertKey(p: SharedPreferences, a: String): String? = p.getString(ka(a), null)
    fun setAlertKey(p: SharedPreferences, a: String, key: String?) {
        p.edit().apply { if (key != null) putString(ka(a), key) else remove(ka(a)) }.apply()
    }

    fun target(a: String, cost: Double): Double =
        if (a == "XAU") cost + GOLD_TARGET_USD else cost * (1 + CRYPTO_TARGET_PCT / 100)

    /** Result now in %, after the round-trip fees. */
    fun netPct(a: String, cost: Double, price: Double): Double =
        if (a == "XAU") (price - cost - GOLD_FEE_USD) / cost * 100 else (price / cost - 1) * 100 - CRYPTO_FEE_PCT

    /** 80 % of the way from the buy price to the target, not there yet (the target has its own alert). */
    const val NEAR_SHARE = 0.8
    fun near(cost: Double, target: Double, price: Double): Boolean =
        target > cost && price >= cost + NEAR_SHARE * (target - cost) && price < target

    /** Typed text -> price (comma or point as decimal mark, spaces ignored); null when not a positive number. */
    fun parse(t: String): Double? = t.trim().replace(" ", "").replace("\u00a0", "").replace(',', '.')
        .toDoubleOrNull()?.takeIf { it > 0 && it.isFinite() }
}
