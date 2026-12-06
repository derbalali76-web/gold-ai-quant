package com.goldaiquant.app

import android.content.SharedPreferences
import java.util.Locale

/** One-tap price alert the user set on a level or scenario ("Alert me"). Stored on the phone only; fires once. */
data class PriceAlert(val asset: String, val price: Double, val dir: String, val label: String, val at: Long = 0L) {
    val key: String get() = "$asset|$dir|" + String.format(Locale.US, "%.6f", price)
}

object PriceAlerts {
    private const val KEY = "price_alerts"
    private const val MAX = 30

    /** ABOVE when the level is above the current price (resistance / breakout), BELOW otherwise. */
    fun make(asset: String, level: Double, current: Double?, label: String): PriceAlert =
        PriceAlert(asset, level, if (current != null && level > current) "ABOVE" else "BELOW", label,
            System.currentTimeMillis() / 1000)

    fun encode(list: List<PriceAlert>): String =
        list.takeLast(MAX).joinToString("\n") { "${it.asset}|${it.dir}|${it.price}|${it.label.replace("|", "/").replace("\n", " ")}|${it.at}" }

    fun decode(s: String?): List<PriceAlert> = s.orEmpty().lines().mapNotNull { ln ->
        val p = ln.split('|')
        if (p.size < 4) return@mapNotNull null
        val price = p[2].toDoubleOrNull() ?: return@mapNotNull null
        if (p[1] != "ABOVE" && p[1] != "BELOW") return@mapNotNull null
        PriceAlert(p[0], price, p[1], p[3], p.getOrNull(4)?.toLongOrNull() ?: 0L)
    }

    fun load(prefs: SharedPreferences): List<PriceAlert> = decode(prefs.getString(KEY, null))
    fun save(prefs: SharedPreferences, list: List<PriceAlert>) = prefs.edit().putString(KEY, encode(list)).apply()

    fun toggle(list: List<PriceAlert>, a: PriceAlert): List<PriceAlert> =
        if (list.any { it.key == a.key }) list.filterNot { it.key == a.key } else list + a

    fun isOn(list: List<PriceAlert>, asset: String, price: Double): Boolean =
        list.any { it.asset == asset && kotlin.math.abs(it.price - price) < 1e-9 }

    /** Reached: the price is now at or through the level in the alert's direction. */
    fun reached(a: PriceAlert, price: Double): Boolean = if (a.dir == "ABOVE") price >= a.price else price <= a.price

    /** 2026-12-06: like the server did, a short spike between two checks counts too. [bars] are recent short bars
     *  (crypto 1-minute, gold the cached bars); for each alert only bars that START after both the previous check
     *  ([lastCheck], epoch s) and the alert's own creation are used, so a move before the alert existed never fires it. */
    fun hits(alerts: List<PriceAlert>, price: Double, bars: List<LocalEngine.Bar>, lastCheck: Long): List<PriceAlert> =
        alerts.filter { a ->
            val since = maxOf(lastCheck, a.at)
            val after = if (since > 0) bars.filter { it.t >= since } else emptyList()
            val hi = after.maxOfOrNull { it.h }
            val lo = after.minOfOrNull { it.l }
            reached(a, price) || (a.dir == "ABOVE" && hi != null && hi >= a.price) ||
                (a.dir == "BELOW" && lo != null && lo <= a.price)
        }
}
