package com.goldaiquant.app

/**
 * Beginner «ماذا أفعل؟» (owner-approved 2026-11-22): one idea from the selected horizon's trend and where the price
 * sits between that horizon's nearest support and resistance. Spot only: a cash user is never told to sell.
 * Every idea is shown as experimental; nothing here is a guarantee.
 */
object SimpleAdvice {
    enum class Kind {
        BUY_NOW,          // cash · rising · price not high → buy now, target the resistance
        WAIT_DIP,         // cash · rising · price high → wait for a pull-back, buy near the support
        WAIT,             // cash · falling (or sideways and not low) → wait, watch the support
        HOLD_SELL_ABOVE,  // holder · rising (or at support) → keep, sell above the resistance
        SELL_REBUY,       // holder · high in a rise, or falling with room down → sell now, buy back near the support
        CONFLICT,         // tested «most likely» side contradicts the idea: show hold/wait, no trade idea
        EVENT,            // a major economic event is close: no buy-now / sell-now until it has passed
        NONE,             // no levels or no price
    }

    /** Why an idea was changed by a filter (shown to the user). */
    enum class Note { BTC_DOWN, SELLERS }

    data class Idea(val kind: Kind, val buyAt: Double?, val sellAt: Double?, val invalid: Double?, val position: Double?,
                    val note: Note? = null, val support: Sup? = null, val pReach: Double? = null,
                    val pBounce: Double? = null, val pBreak: Double? = null, val farStrong: Sup? = null)

    /** A support zone with its strength (2026-11-29, research support-0.1): STRONG = tested >= 3 times and seen on >= 2
     *  timeframes. */
    data class Sup(val price: Double, val zoneLow: Double, val zoneHigh: Double, val strong: Boolean)

    fun supOf(l: Level): Sup = Sup(l.price, minOf(l.zoneLow, l.price), maxOf(l.zoneHigh, l.price),
        l.tests >= STRONG_TESTS && l.timeframes.size >= STRONG_TFS)

    /**
     * «اشترِ عند الدعم» (owner 2026-11-29: «اشتر عند الدعم ويذكر سعر الدعم مع احتمالية وصول السعر لهذا الدعم واحتمالية
     * ارتداده منه»). Hours horizon only, where both numbers were measured on 2024-12 → 2026-11 history:
     *  - bounce (support-0.1, holdout): from the zone top, +0.65 % (gold +15) before a break of zone − 0.5 ATR, within
     *    12 h: strong 60 % (broke 30 %), weak 46 % (broke 53 %);
     *  - reach (reach-0.1): the low reaches k hourly ranges (ATR H1) lower within 24 h — same in both periods.
     * The support shown is the one with the highest reach × bounce (2026-11-29); a farther strong one is kept as
     * [Idea.farStrong] for display only.
     */
    const val STRONG_TESTS = 3
    const val STRONG_TFS = 2
    const val BOUNCE_STRONG = 0.60
    const val BREAK_STRONG = 0.30
    const val BOUNCE_WEAK = 0.46
    const val BREAK_WEAK = 0.53
    /** At the support: price inside the zone or at most this many hourly ranges above its top. */
    const val AT_ZONE_ATR = 0.25
    const val BREAK_ATR = 0.5
    private val REACH_K = doubleArrayOf(0.0, 0.25, 0.5, 0.75, 1.0, 1.5, 2.0, 2.5, 3.0, 4.0, 5.0, 6.0)
    private val REACH_P = doubleArrayOf(1.0, 0.93, 0.86, 0.80, 0.74, 0.62, 0.52, 0.44, 0.37, 0.25, 0.16, 0.11)

    /** P(the price comes down to a level [k] hourly ranges below within 24 h), linear between measured points. */
    fun reachProb(k: Double): Double {
        if (k <= 0) return 1.0
        for (i in 1 until REACH_K.size) if (k <= REACH_K[i]) {
            val t = (k - REACH_K[i - 1]) / (REACH_K[i] - REACH_K[i - 1])
            return REACH_P[i - 1] + t * (REACH_P[i] - REACH_P[i - 1])
        }
        return REACH_P.last() * REACH_K.last() / k
    }

    /** Owner's own take-profit: +0.65 % on digital assets, +15 USD on gold (what the bounce was measured to). */
    fun ownerTarget(asset: String, buy: Double): Double = if (asset == "XAU") buy + GOLD_MIN_GAP_USD else buy * (1 + CRYPTO_MIN_GAP_PCT)

    /**
     * Cash, hours horizon: buy at the support below with the best reach × bounce.
     * In the zone (or within [AT_ZONE_ATR] ranges above it) and trend not down → BUY_NOW at the price; otherwise
     * WAIT_DIP: buy at the zone top. Falling trend → WAIT (watch that support). BTC / sellers filters as before.
     */
    fun atSupport(trend: String?, p: Double, sups: List<Sup>, asset: String, atr: Double?, btcDown: Boolean,
                  sellers: Boolean, pos: Double?): Idea? {
        val a = atr?.takeIf { it > 0 } ?: return null
        val below = sups.filter { it.zoneLow < p }.sortedByDescending { it.zoneHigh }
        // 2026-11-29 (owner: a far strong support «يفوّت فرصة»): pick the support with the best chance of a winning trade
        // = P(reach) × P(bounce); ties go to the nearer one.
        fun reachOf(x: Sup) = ((p - x.zoneHigh) / a).let { if (it <= AT_ZONE_ATR) 1.0 else reachProb(it) }
        fun win(x: Sup) = reachOf(x) * (if (x.strong) BOUNCE_STRONG else BOUNCE_WEAK)
        val sup = below.maxByOrNull { win(it) } ?: return null
        val farStrong = if (sup.strong) null else below.firstOrNull { it.strong && it.zoneHigh < sup.zoneLow }
        val inv = sup.zoneLow - BREAK_ATR * a
        val bounce = if (sup.strong) BOUNCE_STRONG else BOUNCE_WEAK
        val brk = if (sup.strong) BREAK_STRONG else BREAK_WEAK
        val dist = (p - sup.zoneHigh) / a
        val at = dist <= AT_ZONE_ATR
        val reach = if (at) 1.0 else reachProb(dist)
        fun idea(k: Kind, buy: Double, note: Note? = null) =
            Idea(k, buy, ownerTarget(asset, buy), inv, pos, note, sup, reach, bounce, brk, farStrong)
        return when (trendCodeOf(trend)) {
            "DOWN" -> Idea(Kind.WAIT, sup.zoneHigh, null, inv, pos, null, sup, reach, bounce, brk, farStrong)
            "UP", "SIDEWAYS" -> when {
                !at -> idea(Kind.WAIT_DIP, sup.zoneHigh)
                btcDown -> idea(Kind.WAIT_DIP, sup.zoneHigh, Note.BTC_DOWN)
                sellers -> idea(Kind.WAIT_DIP, sup.zoneHigh, Note.SELLERS)
                else -> idea(Kind.BUY_NOW, p)
            }
            else -> null
        }
    }

    const val HIGH = 0.66
    const val LOW = 0.25

    /**
     * Owner-approved 2026-11-24: a sell-and-rebuy is only shown when the price sits at least this far above the
     * buy-back level. Gold: 15 USD. Digital assets: 0.65 % of the price. Below that the fees and spread eat the gap.
     */
    const val GOLD_MIN_GAP_USD = 15.0
    const val CRYPTO_MIN_GAP_PCT = 0.0065

    /** 2026-11-26 (owner: «نفذ كل ما ذكرته»): the gap also scales with the market's hourly movement (ATR of H1):
     *  never below the owner's floor, but at least [ATR_GAP_K] hourly ranges on a wild day. */
    const val ATR_GAP_K = 1.0
    /** Cancel level when there is no lower support: [ATR_INV_K] hourly ranges below the support (was 1.5 % flat). */
    const val ATR_INV_K = 1.5
    /** Altcoins (ETH, SOL) follow bitcoin: no «buy now» on them while bitcoin's trend on the same horizon is down. */
    val FOLLOWS_BTC = Assets.CRYPTO - "BTC"  // 2026-12-04: XRP, BNB, DOGE too
    /** 2026-11-27 (research entry-0.1): on digital assets, no «buy now» while sellers dominated the last 4 hours
     *  (taker-buy share of the volume < 0.5). On two years of history it halved the loss per trade in both periods. */
    val CRYPTO = Assets.CRYPTO
    const val BUYERS_MIN = 0.5

    /** 2026-12-06 (owner «نعم»): the WEEK and MONTH cards scale their gaps and cancel levels with a DAILY range, not an
     *  hourly one: ATR(H1) × √24 (a typical day's range from the hourly one). HOURS keeps ATR(H1). Same in the ledger. */
    val DAY_K = kotlin.math.sqrt(24.0)
    fun atrFor(horizon: String, atrH1: Double?): Double? = atrH1?.let { if (horizon == "HOURS") it else it * DAY_K }

    fun minGap(asset: String, price: Double, atr: Double? = null): Double =
        maxOf(if (asset == "XAU") GOLD_MIN_GAP_USD else price * CRYPTO_MIN_GAP_PCT, (atr ?: 0.0) * ATR_GAP_K)

    fun decide(trend: String?, price: Double?, supports: List<Double>, resistances: List<Double>, hold: Boolean,
               asset: String = "XAU", atr: Double? = null, btcTrend: String? = null, buyPressure: Double? = null,
               sups: List<Sup>? = null): Idea {
        val p = price ?: return Idea(Kind.NONE, null, null, null, null)
        // 2026-12-03 (owner: SOL at 65.24, alert «بِع قرب 64.82»): when the price has passed every level on one side, a
        // level from the other side of the price is never used as the target or the support; one minimum gap away is.
        // The screen re-anchors levels to the live price, so «every level is below the price» arrives as an empty
        // resistance list: that is still known levels (review 2026-12-03). Only no level at all = no data.
        val known = supports.isNotEmpty() || resistances.isNotEmpty()
        val realS = supports.filter { it < p }.maxOrNull()
        val s = realS ?: if (known) p - minGap(asset, p, atr) else null
        val r = resistances.filter { it > p }.minOrNull() ?: if (known) p + minGap(asset, p, atr) else null
        if (s == null || r == null || r <= s) return Idea(Kind.NONE, null, null, null, null)
        val pos = ((p - s) / (r - s)).coerceIn(0.0, 1.0)
        val high = pos > HIGH
        val low = pos < LOW
        val below = supports.filter { it < s }.maxOrNull() ?: atr?.takeIf { it > 0 }?.let { s - ATR_INV_K * it } ?: s * 0.985
        val btcDown = asset in FOLLOWS_BTC && trendCodeOf(btcTrend) == "DOWN"
        val sellers = asset in CRYPTO && buyPressure != null && buyPressure < BUYERS_MIN
        val dir = trendCodeOf(trend)
        // sell now and buy back at s, only when the gap covers the minimum; otherwise hold and say so
        // review 2026-12-03: the buy-back must be a real support, never a level made up one gap under the price
        fun sellRebuy(): Idea =
            if (realS != null && p - s >= minGap(asset, p, atr)) Idea(Kind.SELL_REBUY, s, p, null, pos)
            else Idea(Kind.HOLD_SELL_ABOVE, null, r, below, pos)
        if (!hold && sups != null) atSupport(trend, p, sups, asset, atr, btcDown, sellers, pos)?.let { return it }
        return if (!hold) when {
            dir == "UP" && !high && btcDown -> Idea(Kind.WAIT_DIP, s, r, below, pos, Note.BTC_DOWN)
            dir == "UP" && !high && sellers -> Idea(Kind.WAIT_DIP, s, r, below, pos, Note.SELLERS)
            dir == "UP" && !high -> Idea(Kind.BUY_NOW, p, r, below, pos)
            dir == "UP" -> Idea(Kind.WAIT_DIP, s, r, below, pos)
            dir == "SIDEWAYS" && low && btcDown -> Idea(Kind.WAIT_DIP, s, r, below, pos, Note.BTC_DOWN)
            dir == "SIDEWAYS" && low && sellers -> Idea(Kind.WAIT_DIP, s, r, below, pos, Note.SELLERS)
            dir == "SIDEWAYS" && low -> Idea(Kind.BUY_NOW, p, r, below, pos)
            else -> Idea(Kind.WAIT, s, null, below, pos)
        } else when {
            dir == "UP" && high -> sellRebuy()
            dir == "UP" -> Idea(Kind.HOLD_SELL_ABOVE, null, r, below, pos)
            low -> Idea(Kind.HOLD_SELL_ABOVE, null, r, below, pos)  // don't sell at the bottom
            dir == "DOWN" -> sellRebuy()
            high -> sellRebuy()                                     // sideways near the top
            else -> Idea(Kind.HOLD_SELL_ABOVE, null, r, below, pos)
        }
    }

    fun trendCodeOf(dir: String?): String? = when (dir) {
        "UP" -> "UP"; "DOWN" -> "DOWN"; "SIDEWAYS", "NEUTRAL" -> "SIDEWAYS"; else -> null
    }

    /**
     * Owner-approved 2026-11-24: when the tested «most likely» side of the same screen contradicts the idea
     * (tested UP vs sell-now, tested DOWN vs buy-now) the idea is withdrawn. [testedUp] = true UP, false DOWN, null none.
     */
    fun resolve(idea: Idea, testedUp: Boolean?): Idea = when {
        testedUp == true && idea.kind == Kind.SELL_REBUY -> Idea(Kind.CONFLICT, null, null, null, idea.position)
        testedUp == false && idea.kind == Kind.BUY_NOW -> Idea(Kind.CONFLICT, null, null, null, idea.position)
        else -> idea
    }

    /** A major event (importance 3) from [EVENT_BEFORE_H] hours before to [EVENT_AFTER_H] after it: buy-now and
     *  sell-now ideas are held (display only; the public ledger cannot see the calendar and does not score this). */
    const val EVENT_BEFORE_H = 2L
    const val EVENT_AFTER_H = 1L

    fun eventSoon(cal: CalendarInfo?, now: java.time.Instant = java.time.Instant.now()): CalEvent? =
        cal?.events?.filter { it.importance >= 3 }?.firstOrNull {
            !now.isBefore(it.time.minusSeconds(EVENT_BEFORE_H * 3600)) && !now.isAfter(it.time.plusSeconds(EVENT_AFTER_H * 3600))
        }

    fun withEvent(idea: Idea, ev: CalEvent?): Idea =
        if (ev != null && (idea.kind == Kind.BUY_NOW || idea.kind == Kind.SELL_REBUY))
            Idea(Kind.EVENT, null, null, null, idea.position) else idea
}
