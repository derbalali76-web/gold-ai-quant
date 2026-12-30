package com.goldaiquant.app

import kotlin.math.abs

/**
 * «ماذا أفعل؟» for everybody (owner 2026-12-30, mockup «نعم»): no «أملك سيولة / أملك أصلاً» — one buy zone and one sell zone in each
 * frame, and one answer: the price is in one of them, or wait. The zones are those of the recorded forecast (its level and its
 * other level; the hours ones held by ledger/kept.py zones()), else the same rule on the phone. Display and notices only: the
 * rule, the forecasts and the public record are not touched.
 */
object NowZones {
    /** [level] = the edge the price meets first. [recorded] = a trade of the public record waits at it too. */
    data class Side(val level: Double, val lo: Double, val hi: Double, val touched: Boolean = false, val recorded: Boolean = false,
                    val strength: String? = null)
    data class Frame(val horizon: String, val buy: Side?, val sell: Side?)
    enum class S { BUY, SELL, WAIT, UNDER, OVER, EVENT, NONE, UNSURE_BUY, UNSURE_SELL }

    val FRAMES = listOf("HOURS", "WEEK", "MONTH")

    fun gap(asset: String, p: Double) = if (asset == "XAU") 15.0 else p * 0.0065
    fun tol(asset: String, horizon: String, p: Double) = if (horizon == "HOURS") gap(asset, p) * 0.1 else p * 0.0005

    /** The zone the price went through in the last six hours, while the price is still on the far side of it (owner 2026-12-30, «نعم»). */
    fun broken(asset: String, price: Double?, nowMs: Long = System.currentTimeMillis(), b: LedgerPlans.Broken? = LedgerPlans.zones(asset, nowMs)?.broken): Pair<Boolean, Side>? {
        if (b == null || price == null || nowMs - b.at > 6 * 3_600_000L || (if (b.buy) price >= b.level else price <= b.level)) return null
        return b.buy to side(asset, "HOURS", b.buy, b.level, b.far, emptyList())
    }

    /** Gold, hours: always one usual distance (15 $) wide — a 2 $ zone was passed in minutes (owner 2026-12-30). Else: the far edge of the zone whose first edge is [level]: what the record says, else the phone's own zone there, else a third
     *  of the usual distance. Never wider than one distance (hours) or 3 %: a server zone can be very wide. */
    internal fun side(asset: String, horizon: String, buy: Boolean, level: Double, far: Double?, levels: List<Level>, touched: Boolean = false,
                      recorded: Boolean = false, strength: String? = null): Side {
        val g = gap(asset, level); val hours = horizon == "HOURS"
        if (hours && asset == "XAU") return if (buy) Side(level, level - g, level, touched, recorded, strength) else Side(level, level, level + g, touched, recorded, strength)
        val own = levels.firstOrNull { abs((if (buy) it.zoneHigh else it.zoneLow) - level) <= level * 0.0006 }?.let { if (buy) it.zoneLow else it.zoneHigh }
        val w = listOfNotNull(far, own).map { if (buy) level - it else it - level }.firstOrNull { it > 0 } ?: (if (hours) g / 3 else level * 0.003)
        val width = w.coerceIn(if (hours) g * 0.25 else level * 0.002, if (hours) g else level * 0.03)
        return if (buy) Side(level, level - width, level, touched, recorded, strength) else Side(level, level, level + width, touched, recorded, strength)
    }

    fun frame(asset: String, horizon: String, price: Double?, nowMs: Long = System.currentTimeMillis(), allowLocal: Boolean = true): Frame {
        val d = LocalView.decision(asset)
        val lv = if (horizon == "HOURS") d?.levels else d?.outlooks?.firstOrNull { it.horizon == horizon }?.levels
        val sup = lv?.supports.orEmpty(); val res = lv?.resistances.orEmpty()
        if (horizon == "HOURS") LedgerPlans.zones(asset, nowMs)?.let { z ->
            return Frame(horizon, z.buy?.let { side(asset, horizon, true, it.level, it.far, sup, it.touched, it.recorded, it.strength) },
                z.sell?.let { side(asset, horizon, false, it.level, it.far, res, it.touched, it.recorded, it.strength) }) }
        val pl = LedgerPlans.current(asset, false, nowMs, price, horizon, allowLocal)?.takeIf { it.view }
        val fc = pl?.forecast; val a = pl?.level
        if (pl != null && fc != null && a != null) {
            val down = fc == "DOWN"
            val main = side(asset, horizon, down, a, if (down) pl.zoneLow else pl.zoneHigh, if (down) sup else res, strength = pl.strength)
            val other = pl.other?.let { side(asset, horizon, !down, it, null, if (down) res else sup) }
            return Frame(horizon, if (down) main else other, if (down) other else main)
        }
        if (!allowLocal || price == null) return Frame(horizon, null, null)
        // no forecast (a level on one side only): the zone that is there
        val far = ZoneMap.gap(asset == "XAU", horizon, price, d?.levels?.atrH1) ?: gap(asset, price)
        val s = sup.filter { it.zoneHigh <= price - far }.maxByOrNull { it.zoneHigh }; val r = res.filter { it.zoneLow >= price + far }.minByOrNull { it.zoneLow }
        return Frame(horizon, s?.let { side(asset, horizon, true, it.zoneHigh, it.zoneLow, sup) }, r?.let { side(asset, horizon, false, it.zoneLow, it.zoneHigh, res) })
    }

    /** One answer. [event] = a big economic release is near or just out: no zone is announced around it (owner 2026-12-10). */
    fun state(f: Frame, asset: String, price: Double?, event: Boolean = false): S {
        if (f.buy == null && f.sell == null || price == null) return S.NONE
        val t = tol(asset, f.horizon, price)
        if (f.buy != null && price < f.buy.lo - t) return S.UNDER
        if (f.sell != null && price > f.sell.hi + t) return S.OVER
        if (event) return S.EVENT
        if (f.buy != null && price <= f.buy.hi + t) return S.BUY
        if (f.sell != null && price >= f.sell.lo - t) return S.SELL
        return S.WAIT
    }

    /** The answer of the chosen frame (owner 2026-12-30, mockup «نعم»): the week and the month say «the price is in the zone» only when
     *  the hours say the same, else «wait, the hours have not confirmed yet» — so two frames never answer the opposite. */
    fun answer(f: Frame, hours: Frame, asset: String, price: Double?, event: Boolean = false): S {
        val s = state(f, asset, price, event)
        if (f.horizon == "HOURS" || s != S.BUY && s != S.SELL || state(hours, asset, price, event) == s) return s
        return if (s == S.BUY) S.UNSURE_BUY else S.UNSURE_SELL
    }

    /** The same zone was announced already: within 6 hours (hours) or a week, less than a distance away. */
    fun again(last: Double?, at: Long?, level: Double, asset: String, horizon: String, now: Long): Boolean = last != null && at != null &&
        (if (horizon == "HOURS") abs(level - last) < gap(asset, last) && now - at < 6 * 3_600_000L else abs(level - last) < last * 0.005 && now - at < 7 * 86_400_000L)

    /** One of the two moved by a third of the usual distance (gold 5 $), appeared or went. */
    fun moved(buy: Double?, sell: Double?, f: Frame, asset: String): Boolean {
        fun one(a: Double?, b: Double?) = if (a == null || b == null) a != b else abs(a - b) >= gap(asset, a) / 3
        return one(buy, f.buy?.level) || one(sell, f.sell?.level) }

    /** The direction of a forecast as one word (true = up); null once its level was reached. */
    fun direction(forecast: String?, level: Double?, price: Double?): Boolean? = when {
        level == null || price == null -> null
        forecast == "DOWN" && level < price -> false
        forecast == "UP" && level > price -> true
        else -> null }

    /** The home map: these two zones are the nearest ones on it, with the same numbers; the map's own zones beyond them. */
    fun map(m: ZoneMap.Map, f: Frame, asset: String, price: Double): ZoneMap.Map {
        fun z(s: Side, support: Boolean): ZoneMap.Zone {
            val hit = (m.above + m.below).filter { it.low <= s.hi && it.high >= s.lo }
            return ZoneMap.Zone(s.lo, s.hi, if (s.hi < price) true else if (s.lo > price) false else null,
                FRAMES.filter { h -> h == f.horizon || hit.any { h in it.frames } }, maxOf(hit.maxOfOrNull { it.strength } ?: 1,
                    when (s.strength) { "STRONG" -> 3; "MEDIUM" -> 2; else -> 1 })) }
        val b = f.buy?.takeIf { price >= it.lo }?.let { z(it, true) }; val s = f.sell?.takeIf { price <= it.hi }?.let { z(it, false) }
        return ZoneMap.Map(if (s == null) m.above else listOf(s) + m.above.filter { it.low > s.high }, listOfNotNull(b, s).firstOrNull { it.support == null }
            ?: m.inside?.takeIf { b == null && s == null }, if (b == null) m.below else listOf(b) + m.below.filter { it.high < b.low })
    }
}
