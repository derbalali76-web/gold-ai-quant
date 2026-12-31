package com.goldaiquant.app.ui

import com.goldaiquant.app.Coord.Act as CAct
import com.goldaiquant.app.Coord.Trend as CTrend
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.goldaiquant.app.Assets
import com.goldaiquant.app.LedgerPlans
import com.goldaiquant.app.LocalDecision
import com.goldaiquant.app.Portfolio
import com.goldaiquant.app.R
import com.goldaiquant.app.SimpleAdvice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The hours opportunities (owner 2026-12-09, beginner-ideas-1.0): «🟢 شراء ثم بيع» at a strong support,
 * «🔴 بيع ثم شراء» at a strong resistance — three numbers, the possible profit and loss, the chance the price reaches the
 * level within 24 h (touch model), how often it bounced from such a level in the test (نجحت X من كل 100), the daily
 * market, and «القرار لك». Every opportunity is in the public record before its result.
 */
private val OppGreen = Color(0xFF2ECC71)
private val OppRed = Color(0xFFFF6B6B)
private val Card2 = Color(0xFF161618)

private fun f(v: Double?) = v?.let { ltr(Assets.fmt(it, group = true)) } ?: "—"
private fun hm(ms: Long) = java.time.format.DateTimeFormatter.ofPattern("HH:mm").withZone(java.time.ZoneId.systemDefault())
    .format(java.time.Instant.ofEpochMilli(ms))

/** The 24 h chance that the price reaches [level] (touch model on the phone); null when the model is not ready. */
@Composable
internal fun reachChance(asset: String, level: Double?, price: Double?): Double? {
    val v by produceState<Double?>(null, asset, level, price?.let { Math.round(it * 100) }) {
        value = if (level == null) null else withContext(Dispatchers.IO) {
            try {
                LocalDecision.touchInfo(asset, listOf(level), price)?.horizons?.get("24")?.results?.firstOrNull()?.probability
            } catch (e: Exception) { null }
        }
    }
    return v
}

private fun pct(x: Double?) = x?.let { ltr("${Math.round(it * 100)}%") } ?: "—"

/** profit and loss of the opportunity, in USD per ounce for gold and in % otherwise */
@Composable
private fun profitLoss(asset: String, pl: LedgerPlans.Plan): String {
    val buy = pl.kind == SimpleAdvice.Kind.WAIT_DIP
    val e = (if (buy) pl.buyAt else pl.sellAt) ?: return ""
    val win = (if (buy) pl.sellAt else pl.buyAt)?.let { kotlin.math.abs(it - e) } ?: return ""
    val loss = pl.invalid?.let { kotlin.math.abs(it - e) } ?: return ""
    return if (asset == "XAU") stringResource(R.string.sg_pl_gold, ltr("+$" + Math.round(win)), ltr("−$" + Math.round(loss)))
    else stringResource(R.string.sg_pl_pct, ltr("+" + String.format(java.util.Locale.US, "%.2f", win / e * 100) + "%"),
        ltr("−" + String.format(java.util.Locale.US, "%.2f", loss / e * 100) + "%"))
}

@Composable
private fun NumBox(label: String, value: String, col: Color, m: Modifier) {
    Column(m.background(Color(0xFF0F0F11), RoundedCornerShape(12.dp)).padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = TextDim, fontSize = 12.sp, textAlign = TextAlign.Center)
        Text(value, color = col, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
private fun RateBar(rate: Double) {
    Box(Modifier.fillMaxWidth().height(8.dp).background(Color(0xFF3B1A17), RoundedCornerShape(4.dp))) {
        Box(Modifier.fillMaxWidth(rate.toFloat().coerceIn(0f, 1f)).height(8.dp).background(OppGreen, RoundedCornerShape(4.dp))
            .align(Alignment.CenterStart))
    }
}

@Composable
private fun Chip(text: String, col: Color) {
    Text(text, color = col, fontSize = 12.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.background(col.copy(alpha = 0.15f), RoundedCornerShape(8.dp)).padding(horizontal = 9.dp, vertical = 3.dp))
}

/** One opportunity, as on «ماذا أفعل؟» (with the reach chance) and on «فرص الساعات» (with the asset name). */
@Composable
internal fun OppCard(asset: String, pl: LedgerPlans.Plan, price: Double?, showAsset: Boolean, reach: Double?) {
    val buy = pl.kind == SimpleAdvice.Kind.WAIT_DIP
    val col = if (buy) OppGreen else OppRed
    val box = RoundedCornerShape(18.dp)
    Column(Modifier.fillMaxWidth().background(Card2, box).border(1.5.dp, col.copy(alpha = 0.7f), box).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val t = stringResource(if (buy) R.string.sg_buy_sell else R.string.sg_sell_buy) +
                (if (showAsset) " · " + stringResource(Assets.nameRes(asset)) else "")
            Text((if (buy) "🟢 " else "🔴 ") + t, color = col, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.weight(1f))
            Chip(stringResource(R.string.sg_new_at, ltr(hm(pl.at))), OppGreen)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (buy) {
                NumBox(stringResource(R.string.sg_buy_at), f(pl.buyAt), Color.White, Modifier.weight(1f))
                NumBox(stringResource(R.string.sg_sell_at), f(pl.sellAt), OppGreen, Modifier.weight(1f))
                NumBox(stringResource(R.string.sg_cancel_below), f(pl.invalid), OppRed, Modifier.weight(1f))
            } else {
                NumBox(stringResource(R.string.sg_sell_at), f(pl.sellAt), Color.White, Modifier.weight(1f))
                NumBox(stringResource(R.string.sg_rebuy_at), f(pl.buyAt), OppGreen, Modifier.weight(1f))
                NumBox(stringResource(R.string.sg_cancel_above), f(pl.invalid), OppRed, Modifier.weight(1f))
            }
        }
        Text((if (!buy) stringResource(R.string.sg_for_holder, stringResource(Assets.nameRes(asset))) + " · " else "") +
            profitLoss(asset, pl), color = TextDim, fontSize = 13.sp)
        if (reach != null) Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.sg_reach, f(if (buy) pl.buyAt else pl.sellAt)), color = TextDim, fontSize = 14.sp,
                modifier = Modifier.weight(1f))
            Text(pct(reach), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
        pl.tested?.let { t ->
            val n = Math.round(t).toInt()
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.sg_bounce), color = TextDim, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Text(ltr("$n%"), color = if (n >= 50) OppGreen else OppRed, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
            RateBar(t / 100.0)
            Text(stringResource(R.string.sg_tested, n), color = TextDim, fontSize = 12.sp)
        }
        pl.market?.let { m ->
            val with = (m == "UP") == buy
            Chip(stringResource(if (with) R.string.sg_with_market else R.string.sg_against_market), if (with) OppGreen else WaitGold)
        }
        Text(stringResource(R.string.sg_recorded), color = TextDim, fontSize = 12.sp)
    }
}

/** «ماذا أفعل؟» with the opportunities: the one of the selected side, or «لا فرصة الآن» with both levels. */
@Composable
internal fun SignalCard(pl: LedgerPlans.Plan, asset: String, hold: Boolean, price: Double?, onAll: () -> Unit) {
    val level = if (pl.kind == SimpleAdvice.Kind.WAIT_DIP) pl.buyAt else if (pl.kind == SimpleAdvice.Kind.SELL_REBUY) pl.sellAt else null
    val reach = reachChance(asset, level, price)
    // shown when it is an opportunity and the price is likely (≥ 50 %) to reach its level within 24 h
    if (pl.opportunity && (reach == null || reach >= 0.5)) {
        OppCard(asset, pl, price, showAsset = false, reach = reach)
    } else {
        val now = System.currentTimeMillis()
        val cash = LedgerPlans.current(asset, false, now, price)?.takeIf { it.signal && it.kind == SimpleAdvice.Kind.WAIT_DIP }
        val hld = LedgerPlans.current(asset, true, now, price)?.takeIf { it.signal && it.kind == SimpleAdvice.Kind.SELL_REBUY }
        val rb = reachChance(asset, cash?.buyAt, price)
        val rs = reachChance(asset, hld?.sellAt, price)
        val box = RoundedCornerShape(18.dp)
        Column(Modifier.fillMaxWidth().background(Card2, box).border(1.dp, CardEdge, box).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.sg_none), color = Color(0xFFDDDDDD), fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            Text(stringResource(R.string.sg_none_why), color = TextMain, fontSize = 14.sp, lineHeight = 21.sp)
            if (cash != null) LevelLine("🟢 " + stringResource(R.string.sg_buy_if_down), f(cash.buyAt), rb, cash.tested)
            if (hld != null) LevelLine("🔴 " + stringResource(R.string.sg_sell_if_up), f(hld.sellAt), rs, hld.tested)
            if (cash == null && hld == null) Text(stringResource(R.string.sg_no_levels), color = TextDim, fontSize = 13.sp)
            Text(stringResource(R.string.sg_notify_note), color = TextDim, fontSize = 12.sp)
        }
    }
    AllButton(onAll)
}

@Composable
private fun LevelLine(label: String, value: String, reach: Double?, tested: Double?) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = TextMain, fontSize = 14.sp, modifier = Modifier.weight(1f))
            Text(value, color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        }
        Text(stringResource(R.string.sg_reach_bounce, pct(reach), tested?.let { ltr("${Math.round(it)}%") } ?: "—"),
            color = TextDim, fontSize = 12.sp)
    }
}

@Composable
private fun AllButton(onAll: () -> Unit) {
    val n = remember { LedgerPlans.opportunities().size }
    Text(stringResource(R.string.sg_all_btn, n), color = Gold, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold,
        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().border(1.5.dp, Gold, RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onAll).padding(vertical = 12.dp))
}

/** «فرص الساعات»: the week's summary and every opportunity of every asset — new, active, won, failed. */
@Composable
internal fun AllSignalsPage(onClose: () -> Unit) {
    var st by remember { mutableStateOf<Portfolio.Stats?>(null) }
    var loading by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { LedgerPlans.refresh(); st = Portfolio.load(); loading = false }
    FullPage(stringResource(R.string.sg_page_title), onClose) {
        val weekAgo = java.time.Instant.now().minus(java.time.Duration.ofDays(7))
        fun ts(s: String?) = try { s?.let { java.time.Instant.parse(it) } } catch (e: Exception) { null }
        val opps = (st?.assets ?: emptyList()).flatMap { r -> r.opps?.list.orEmpty().map { (it.asset ?: r.asset) to it } }
            .filter { (_, o) -> ts(o.at)?.isAfter(weekAgo) == true }.sortedByDescending { it.second.at }
        val fresh = LedgerPlans.opportunities()
        val won = opps.count { it.second.why == "TARGET" }
        val failed = opps.count { it.second.why == "STOP" }
        val open = opps.count { it.second.why == null }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Stat("${opps.size + fresh.size}", stringResource(R.string.sg_week), Color.White, Modifier.weight(1f))
            Stat("$won", stringResource(R.string.sg_won), OppGreen, Modifier.weight(1f))
            Stat("$failed", stringResource(R.string.sg_failed), OppRed, Modifier.weight(1f))
            Stat("${open + fresh.size}", stringResource(R.string.sg_open), WaitGold, Modifier.weight(1f))
        }
        if (loading) Text(stringResource(R.string.sg_loading), color = TextDim, fontSize = 13.sp)
        fresh.forEach { (a, p) -> OppCard(a, p, null, showAsset = true, reach = null) }
        opps.forEach { (a, o) -> DoneCard(a, o) }
        if (!loading && fresh.isEmpty() && opps.isEmpty())
            Text(stringResource(R.string.sg_empty), color = TextDim, fontSize = 14.sp, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp))
        Text(stringResource(R.string.sg_footer), color = TextDim, fontSize = 12.sp, lineHeight = 18.sp, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun Stat(v: String, label: String, col: Color, m: Modifier) {
    Column(m.background(Card2, RoundedCornerShape(14.dp)).padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(v, color = col, fontSize = 22.sp, fontWeight = FontWeight.Black)
        Text(label, color = TextDim, fontSize = 12.sp, textAlign = TextAlign.Center)
    }
}

/** An opportunity whose level was reached: active (waiting for its result), won or failed. */
@Composable
private fun DoneCard(asset: String, o: Portfolio.Opp) {
    val sell = o.side == "SELL_REBUY"
    val box = RoundedCornerShape(16.dp)
    fun t(s: String?) = try {
        s?.let { java.time.format.DateTimeFormatter.ofPattern("dd/MM HH:mm").withZone(java.time.ZoneId.systemDefault())
            .format(java.time.Instant.parse(it)) }
    } catch (e: Exception) { null } ?: "—"
    Column(Modifier.fillMaxWidth().background(Card2, box).border(1.dp, CardEdge, box).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text((if (sell) "🔴 " else "🟢 ") + stringResource(if (sell) R.string.sg_sell_buy else R.string.sg_buy_sell) + " · " +
                stringResource(Assets.nameRes(asset)), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.weight(1f))
            when (o.why) {
                "TARGET" -> Chip(stringResource(R.string.sg_won_chip), OppGreen)
                "STOP" -> Chip(stringResource(R.string.sg_failed_chip), OppRed)
                else -> Chip(stringResource(R.string.sg_active_chip), WaitGold)
            }
        }
        Text(stringResource(if (sell) R.string.sg_line_sell else R.string.sg_line_buy, f(o.entry), ltr(t(o.at)),
            f(o.target), f(o.stop)), color = TextDim, fontSize = 13.sp, lineHeight = 19.sp)
        if (o.why != null) {
            val p = (if (sell) (o.entry - (o.exit ?: o.entry)) else ((o.exit ?: o.entry) - o.entry)) / o.entry * 100
            Text(stringResource(if (o.why == "TARGET") R.string.sg_ended_won else R.string.sg_ended_failed, ltr(t(o.exitAt)),
                ltr((if (p >= 0) "+" else "−") + String.format(java.util.Locale.US, "%.2f", kotlin.math.abs(p)) + "%")),
                color = if (o.why == "TARGET") OppGreen else OppRed, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/**
 * «ماذا أفعل؟» 1.1 (owner 2026-12-09: «اريدها بسيطة جدا» + «تناغم بين املك اصل واملك سيولة»): one forecast per asset —
 * a word, one big number, the reach and bounce chances, «القرار لك». Cash and holder show the same level.
 */
private typealias GateV = com.goldaiquant.app.PlanGate.V

private val sigs = mutableStateMapOf<String, com.goldaiquant.app.PlanGate.Sig?>()

/** The closed candles already on the phone, read again every 20 s: one value for every screen — and for every phone. */
@Composable
internal fun rememberSig(asset: String?, horizon: String): com.goldaiquant.app.PlanGate.Sig? {
    LaunchedEffect(asset, horizon) {
        if (asset == null) return@LaunchedEffect
        while (true) {
            sigs[asset] = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                try { com.goldaiquant.app.LocalDecision.gateSig(asset) } catch (e: Exception) { null } }
            kotlinx.coroutines.delay(20_000)
        }
    }
    return sigs[asset]
}

internal fun ceilingOf(asset: String, price: Double?) =
    com.goldaiquant.app.Coord.plan(asset, false, System.currentTimeMillis(), price)?.ceiling

internal fun verdictOf(pl: LedgerPlans.Plan, asset: String, hold: Boolean, horizon: String, price: Double?, eventNow: Boolean,
                       sig: com.goldaiquant.app.PlanGate.Sig?): com.goldaiquant.app.PlanGate.V? {
    return com.goldaiquant.app.PlanGate.of(pl, asset, hold, horizon, price, eventNow, sig,
        if (horizon == "HOURS" && !hold) ceilingOf(asset, price) else null)
}

/** The home screen's verdict: the same plan, price, news pause and noise as the card. Hours only; null without a forecast. */
@Composable
internal fun homeVerdict(asset: String, hold: Boolean, price: Double?, horizon: String): com.goldaiquant.app.PlanGate.V? {
    val sig = rememberSig(asset, horizon)
    val now = System.currentTimeMillis()
    val pl = LedgerPlans.current(asset, hold, now, price, horizon)?.takeIf { it.view } ?: return null
    // the week and month tabs keep their forecast strip; only a forecast the price has left says «انتظر» there (owner 2026-12-29)
    if (horizon != "HOURS") return verdictOf(pl, asset, hold, horizon, price, false, sig)?.takeIf { it == com.goldaiquant.app.PlanGate.V.DRIFT }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val ev = remember(now / 60_000L) { com.goldaiquant.app.SimpleAdvice.eventSoon(com.goldaiquant.app.IdeaCtx.calendar(
        ctx.getSharedPreferences("gold_ai_quant", android.content.Context.MODE_PRIVATE))) != null }
    return verdictOf(pl, asset, hold, horizon, price, ev, sig)
}

/** «15$» for gold, «0.65%» for a coin under 1000, else dollars. */
private fun gapText(asset: String, horizon: String, price: Double): String {
    val g = com.goldaiquant.app.ZoneMap.gap(asset == "XAU", horizon, price, com.goldaiquant.app.LocalView.decision(asset)?.levels?.atrH1) ?: 0.0
    return ltr(if (whole(asset, price)) String.format(java.util.Locale.US, "%,.0f$", g) else String.format(java.util.Locale.US, "%.2f%%", g / price * 100))
}

internal fun tooNearOf(asset: String, horizon: String, price: Double?, edge: String?): com.goldaiquant.app.ZoneMap.TooNear? {
    val d = com.goldaiquant.app.LocalView.decision(asset) ?: return null
    val m = zoneMapOf(d, price ?: return null, asset) ?: return null
    val gap = com.goldaiquant.app.ZoneMap.gap(asset == "XAU", horizon, price, d.levels?.atrH1) ?: return null
    return com.goldaiquant.app.ZoneMap.tooNear(m, horizon, price, gap, edge)
}

@Composable
private fun tooNearText(t: com.goldaiquant.app.ZoneMap.TooNear, asset: String, horizon: String, price: Double): String {
    if (!t.near) return stringResource(R.string.vw_near_wait_sub)
    val zm = com.goldaiquant.app.ZoneMap
    val w = whole(asset, price)
    fun n(v: Double) = ltr(if (w) Assets.fmt(v, group = true).substringBefore('.') else v.p2())
    fun usd(v: Double) = ltr(if (w) (if (v < 1) "<1$" else String.format(java.util.Locale.US, "%,.0f$", v)) else
        String.format(java.util.Locale.US, "%.2f%%", v / price * 100))
    val gap = usd(zm.gap(asset == "XAU", horizon, price, com.goldaiquant.app.LocalView.decision(asset)?.levels?.atrH1) ?: 0.0)
    return when {
        t.res != null && t.sup != null -> stringResource(R.string.vw_near_both_sub, n(t.res.low), n(t.sup.high), gap)
        t.res != null -> stringResource(R.string.vw_near_high_sub, n(t.res.low), usd(zm.above(t.res, price)), gap)
        else -> stringResource(R.string.vw_near_low_sub, n(t.sup!!.high), usd(zm.below(t.sup, price)), gap)
    }
}

@Composable
internal fun ViewCard(plan: LedgerPlans.Plan, asset: String, hold: Boolean, price: Double?,
                      event: com.goldaiquant.app.CalEvent? = null, eventNow: Boolean = false, trend: String? = null,
                      horizon: String = "HOURS", showTrend: Boolean = true) {
    // owner 2026-12-28: one verdict for the strip, the scenarios and this card
    val sig = rememberSig(asset, horizon)
    val pl = com.goldaiquant.app.PlanGate.fresh(plan, horizon, price, sig)   // no percentage the price has left behind
    val lv = pl.level
    val v = verdictOf(plan, asset, hold, horizon, price, eventNow, sig)
    // owner 2026-12-11 (mockup «نعم»): the frame's trend is shown above the card, so the nearest level is never read as a
    // claim about the direction — and a forecast against the trend says so
    if (showTrend && trend != null && lv != null && pl.forecast != null) {
        val tUp = trend == "UP"; val tDn = trend == "DOWN"
        val agree = (tUp && pl.forecast == "UP") || (tDn && pl.forecast == "DOWN")
        val tb = RoundedCornerShape(12.dp)
        val tc = if (tUp) OppGreen else if (tDn) OppRed else WaitGold
        Row(Modifier.fillMaxWidth().background(tc.copy(alpha = 0.12f), tb).border(1.dp, tc.copy(alpha = 0.7f), tb)
            .padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.vw_trend_label) + (if (agree) " · " + stringResource(R.string.vw_trend_agree) else ""),
                color = TextMain, fontSize = 13.sp, modifier = Modifier.weight(1f))
            Text(stringResource(if (tUp) R.string.vw_trend_up else if (tDn) R.string.vw_trend_down else R.string.vw_trend_side),
                color = tc, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
        }
    }
    val against = lv != null && ((trend == "DOWN" && pl.forecast == "UP") || (trend == "UP" && pl.forecast == "DOWN"))
    val box = RoundedCornerShape(18.dp)
    // owner 2026-12-10 «الخبر انتهى والتطبيق لا يزال يعرض خبر مهم»: after the release the card says it is out
    val hmF = java.time.format.DateTimeFormatter.ofPattern("HH:mm").withZone(java.time.ZoneId.systemDefault())
    // 2026-12-15: a clock that ticks, so a card left open across the release turns to «صدر»
    val nowT by androidx.compose.runtime.produceState(java.time.Instant.now()) {
        while (true) { kotlinx.coroutines.delay(20_000); value = java.time.Instant.now() } }
    val past = event != null && !event.time.isAfter(nowT)
    val calm = event?.let { ltr(hmF.format(it.time.plusSeconds(3600))) } ?: ""
    if (event != null) {
        // owner 2026-12-15: tomorrow's 14:30 read as today's — a day that is not today says «غداً»
        val evDay = event.time.atZone(java.time.ZoneId.systemDefault()).toLocalDate()
        val t = if (evDay != java.time.LocalDate.now()) stringResource(R.string.vw_tomorrow_at, hmF.format(event.time)) else hmF.format(event.time)
        val eb = RoundedCornerShape(14.dp)
        Column(Modifier.fillMaxWidth().background(Color(0xFF2A230F), eb).border(1.dp, WaitGold, eb).padding(horizontal = 12.dp, vertical = 9.dp)) {
            Text(stringResource(if (past) R.string.vw_event_past else R.string.vw_event, ltr(t)), color = WaitGold, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
            val local = (com.goldaiquant.app.NewsAlerts.kindOf(event.name).takeIf { it != com.goldaiquant.app.NewsAlerts.Kind.OTHER }
                ?: if (event.name.contains("CPI")) com.goldaiquant.app.NewsAlerts.Kind.CPI else null)?.let { stringResource(it.nameRes) }
            Text(local ?: ltr(event.name), color = Color.White, fontSize = 13.sp)
            Text(if (past) stringResource(R.string.vw_event_sub_past, calm) else stringResource(R.string.vw_event_sub), color = TextDim, fontSize = 12.5.sp, lineHeight = 18.sp)
        }
    }
    Column(Modifier.fillMaxWidth().background(Card2, box).border(1.dp, CardEdge, box).padding(vertical = 10.dp, horizontal = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (lv == null || pl.forecast == null) {
            if (!pl.local && com.goldaiquant.app.LedgerPlans.paused(asset)) {
                Text(stringResource(R.string.vw_paused), color = WaitGold, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center)
                Text(stringResource(R.string.vw_paused_sub), color = TextDim, fontSize = 13.sp, textAlign = TextAlign.Center,
                    lineHeight = 19.sp)
                return@Column
            }
            val tn = tooNearOf(asset, horizon, price, pl.edge)
            if (tn != null) {   // owner 2026-12-28 («نعم»): the level is there, only nearer than the rule allows
                Text(stringResource(if (!tn.near) R.string.vw_near_wait else if (tn.res != null && tn.sup != null) R.string.vw_near_both
                    else if (tn.res != null) R.string.vw_near_high else R.string.vw_near_low), color = WaitGold,
                    fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, lineHeight = 26.sp)
                Text(tooNearText(tn, asset, horizon, price!!), color = TextMain,
                    fontSize = 13.5.sp, textAlign = TextAlign.Center, lineHeight = 20.sp)
                return@Column
            }
            if (pl.edge != null) {   // 2026-12-11: no support under the price (lows) / no resistance over it (highs)
                Text(stringResource(if (pl.edge == "LOW") R.string.vw_edge_low else R.string.vw_edge_high), color = WaitGold,
                    fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, lineHeight = 26.sp)
                Text(stringResource(if (pl.edge == "LOW") R.string.vw_edge_low_sub else R.string.vw_edge_high_sub), color = TextMain,
                    fontSize = 13.5.sp, textAlign = TextAlign.Center, lineHeight = 20.sp)
                return@Column
            }
            Text(stringResource(R.string.vw_none), color = Color(0xFFDDDDDD), fontSize = 20.sp, fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center)
            Text(stringResource(R.string.vw_none_sub), color = TextDim, fontSize = 13.sp, textAlign = TextAlign.Center)
            return@Column
        }
        // grades-0.1 (owner mockup «نعم», simple words, a percentage, no «why»)
        // owner 2026-12-20 (mockup «نعم»): the cash buy-at-support card shows ONE figure («نسبة النجاح») — no grade box
        if (pl.grade != null && pl.gradePct != null && !(!hold && pl.forecast == "DOWN")) {
            val a = pl.grade == "A"
            val gc = if (a) Color(0xFF4ADE80) else Color(0xFFB06060)
            val gs = RoundedCornerShape(14.dp)
            Column(Modifier.fillMaxWidth().padding(bottom = 6.dp).background(if (a) Color(0xFF0F2416) else Color(0xFF1E1A1A), gs)
                .border(2.dp, gc, gs).padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(if (a) R.string.vw_grade_a else R.string.vw_grade_c), color = if (a) Color(0xFF7EE2A0) else Color(0xFFF0A8A8),
                    fontSize = 19.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
                // owner 2026-12-29 («نعم»): what the figure measures — not «success», which reads as a sure profit
                Text(pl.other?.let { stringResource(R.string.vw_chance_first, f(lv), f(it), ltr("${pl.gradePct}%")) }
                    ?: stringResource(if (a) R.string.vw_grade_pct else R.string.vw_grade_pct_c, pl.gradePct),
                    color = Color(0xFFEEEEEE), fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, lineHeight = 22.sp)
            }
        }
        val down = pl.forecast == "DOWN"
        // owner 2026-12-14 (research/exits, «نعم»): quick hours buys only where the test stayed positive (gold, ETH),
        // and none in an asset while one of «صفقاتنا» there is losing 0.65 % or more
        if (v == GateV.WATCH) {
            Text(stringResource(R.string.ex_watch), color = WaitGold, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            Text(stringResource(if (down) R.string.ex_fc_down else R.string.ex_fc_up, f(lv)), color = TextMain, fontSize = 14.sp)
            Text(stringResource(R.string.ex_watch_sub), color = TextDim, fontSize = 13.sp, textAlign = TextAlign.Center, lineHeight = 20.sp)
            return@Column
        }
        // owner 2026-12-15: no pause while a trade is losing — a trader splits his capital across several trades
        // owner 2026-12-09: the live price already reached the level, passed the other one, or is too near the level
        // (HOURS gap 15 USD gold / 0.65 %; WEEK / MONTH half of their range) — the recorded forecast is old: say so
        val ot = pl.other
        // 2026-12-10 (owner «يحدث التوقع لماذا»): the price AT the level is the moment the card is about, not an old
        // forecast — say so; only a price past the OTHER level makes the forecast old
        // owner 2026-12-15 («السعر في 3700 وهي تقول عند مستوى الشراء 3687»): «at the level» = touching it (a tenth of the
        // step: gold 1.5 USD, else 0.065 %), not the whole 15 USD band
        // owner 2026-12-16 («تناقض؟» at 3651 under a 3659.52 buy level): «at» is a touch on either side; well past the level
        // it is «broken» — the forecast reached it, the price did not turn there: say so with the next live level
        if (v == GateV.BROKEN && price != null) {
            val lvls = com.goldaiquant.app.LocalView.decision(asset)?.levels
            val next = if (down) lvls?.supports?.map { it.price }?.filter { it < price }?.maxOrNull()
                       else lvls?.resistances?.map { it.price }?.filter { it > price }?.minOrNull()
            Text(stringResource(if (down) R.string.vw_broken_down else R.string.vw_broken_up, f(lv)), color = WaitGold,
                fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
            Text(if (next != null) stringResource(if (down) R.string.vw_broken_down_sub else R.string.vw_broken_up_sub, f(next))
                 else stringResource(R.string.vw_broken_none), color = TextMain, fontSize = 14.sp, textAlign = TextAlign.Center, lineHeight = 21.sp)
            Text(stringResource(R.string.vw_decide), color = TextDim, fontSize = 12.5.sp, modifier = Modifier.padding(top = 6.dp))
            return@Column
        }
        // owner 2026-12-20 (mockup «نعم», «هذه لخبطة»): the cash buyer at the level (touching it, or the forecast recorded as
        // reached) — the forecast came true, a warning when the month forecast still falls, ONE success figure, the exits
        if (v == GateV.HIT) {
            Text(stringResource(R.string.vw_hit_frame, horizonName(horizon)), color = WaitGold, fontSize = 12.sp, textAlign = TextAlign.Center)
            Text(stringResource(if (pl.keptSince != null) R.string.kp_in else R.string.vw_at_buy), color = if (pl.keptSince != null) OppGreen else WaitGold, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
            LevelZone(pl, lv, OppGreen, 30, hold, down)
            KeptLine(pl, asset, price, true)
            if (horizon != "MONTH") BigDownWarning(asset, hold, price)
            NumRow(com.goldaiquant.app.TradeDuration.of(pl.strength).d1, listOf(
                stringResource(R.string.vw_c_sell) to Pair(ltr(Assets.fmtLike(sellTarget(asset, lv), lv)), Color(0xFF9FD8B0)),
                stringResource(R.string.vw_c_exit) to Pair(ltr(Assets.fmtLike(lv * 0.95, lv)), Color(0xFFF5B5B5))), trade = true)
            Text(stringResource(R.string.vw_trade_at), color = TextDim, fontSize = 11.5.sp, textAlign = TextAlign.Center)
            Text(stringResource(if (asset == "XAU") R.string.vw_foot48_gold else R.string.vw_foot48), color = TextDim, fontSize = 11.5.sp,
                textAlign = TextAlign.Center)
            return@Column
        }
        if (v == GateV.AT) {
            val (t, sub) = when {
                !hold && down -> stringResource(R.string.vw_at_buy) to stringResource(R.string.vw_at_buy_sub)
                !hold -> stringResource(R.string.vw_at_target) to stringResource(R.string.vw_at_target_sub)
                down -> stringResource(R.string.vw_at_support) to stringResource(R.string.vw_at_support_sub)
                else -> stringResource(R.string.vw_at_sell) to stringResource(R.string.vw_at_sell_sub)
            }
            Text(t, color = WaitGold, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
            LevelZone(pl, lv, if (down) OppGreen else OppRed, 36, hold, down)
            strengthText(pl.strength)?.let { Text(it, color = WaitGold, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold) }
            Text(sub, color = TextMain, fontSize = 14.sp, textAlign = TextAlign.Center, lineHeight = 21.sp)
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chance(stringResource(R.string.vw_bounce), pl.bounce?.let { "${Math.round(it)}%" } ?: "—", OppGreen)
            }
            if (!hold && down) DurationBox(pl.strength)
            Text(stringResource(R.string.vw_decide), color = TextDim, fontSize = 12.5.sp, modifier = Modifier.padding(top = 6.dp))
            return@Column
        }
        // owner 2026-12-29 (mockup «نعم»): so near the support a sale has no room left — keep. The buyer's card below says «انتظر».
        if (v == GateV.NEAR && hold && price != null) {
            Text(stringResource(R.string.nr_hold), color = WaitGold, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center,
                lineHeight = 26.sp)
            Text(stringResource(R.string.nr_hold_sub, leftText(asset, price, lv)), color = TextMain, fontSize = 14.sp, textAlign = TextAlign.Center, lineHeight = 21.sp)
            LevelZone(pl, lv, OppGreen, 30, true, true)
            pl.other?.let { Text(stringResource(R.string.vw_weak_up_cancel, f(it)), color = Color(0xFF9FD8B0), fontSize = 13.sp,
                textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp)) }
            Text(stringResource(R.string.vw_decide), color = TextDim, fontSize = 12.5.sp, modifier = Modifier.padding(top = 6.dp))
            return@Column
        }
        if (v == GateV.STALE) {
            Text(stringResource(R.string.vw_updating), color = WaitGold, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center)
            // 2026-12-11: WEEK / MONTH are decided once a day at the daily close (as tested)
            val nextClose = java.time.format.DateTimeFormatter.ofPattern("HH:mm").withZone(java.time.ZoneId.systemDefault())
                .format(java.time.LocalDate.now(java.time.ZoneOffset.UTC).plusDays(1).atStartOfDay(java.time.ZoneOffset.UTC))
            Text(if (horizon == "HOURS") stringResource(R.string.vw_updating_sub) else stringResource(R.string.vw_updating_day, ltr(nextClose)),
                color = TextDim, fontSize = 13.sp, textAlign = TextAlign.Center)
            return@Column
        }
        // a major event 2 h before → 1 h after: no «اشترِ الآن» / «بِع الآن» (as SimpleAdvice.withEvent)
        if (v == GateV.EVENT) {
            Text(if (past) stringResource(R.string.vw_event_wait_past, calm) else stringResource(R.string.vw_event_wait),
                color = WaitGold, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
            Text(if (past) stringResource(if (hold) R.string.vw_event_after_hold else R.string.vw_event_after_cash, calm)
                else stringResource(if (hold) R.string.sa_l_event_hold else R.string.sa_l_event_cash), color = TextMain, fontSize = 14.sp,
                textAlign = TextAlign.Center, lineHeight = 21.sp)
            // owner 2026-12-16 («توقع قوي لكن أسفله انتظر؟»): the forecast still stands — the wait is only the news
            Text(stringResource(if (down) R.string.ex_fc_down else R.string.ex_fc_up, f(lv)), color = if (down) OppRed else OppGreen,
                fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp))
            Text(stringResource(R.string.vw_event_fc_stands), color = TextDim, fontSize = 12.5.sp, textAlign = TextAlign.Center)
            return@Column
        }
        // owner 2026-12-23 / 24: against the ~2-day frame and not confirmed, or in the middle of the two levels → wait
        // (the rules are in PlanGate)
        if ((v == GateV.AGAINST || v == GateV.MID) && ot != null) {
            val nz = sig?.noise?.higher
            Text(stringResource(if (v == GateV.MID) R.string.vw_mid_title else R.string.vw_nz_title), color = WaitGold, fontSize = 22.sp,
                fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
            Text(stringResource(if (v == GateV.MID) R.string.vw_mid_sub else if (nz == "UP") R.string.vw_nz_sub_up else R.string.vw_nz_sub_dn),
                color = TextMain, fontSize = 14.sp, textAlign = TextAlign.Center, lineHeight = 21.sp)
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chance(stringResource(R.string.vw_mid_buy), f(minOf(lv, ot)), OppGreen)
                Chance(stringResource(R.string.vw_mid_sell), f(maxOf(lv, ot)), OppRed)
            }
            KeptLine(pl, asset, price, false)
            // owner 2026-12-28 («نعم»): the home map shows nearer zones than these two prices — say why
            if (pl.keptSince == null && price != null && tooNearOf(asset, horizon, price, null) != null) Text(stringResource(R.string.vw_far_note,
                gapText(asset, horizon, price)), color = TextDim, fontSize = 12.sp, textAlign = TextAlign.Center, lineHeight = 17.sp,
                modifier = Modifier.padding(top = 4.dp))
            Text(stringResource(R.string.vw_decide), color = TextDim, fontSize = 12.5.sp, modifier = Modifier.padding(top = 6.dp))
            return@Column
        }
        // owner 2026-12-29 (SOL week: «79 %» of 60.40 still shown at 58.86): the price left the forecast's moment — wait, no figure
        if (v == GateV.DRIFT && ot != null) {
            Text(stringResource(R.string.dr_title), color = WaitGold, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center, lineHeight = 27.sp)
            if (pl.price != null && price != null && kotlin.math.abs(price - lv) > kotlin.math.abs(pl.price - lv)) Text(stringResource(R.string.dr_sub, f(pl.price), f(price)), color = TextMain,
                fontSize = 14.sp, textAlign = TextAlign.Center, lineHeight = 21.sp)
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chance(stringResource(R.string.dr_target), f(lv), if (down) OppRed else OppGreen)
                Chance(stringResource(R.string.dr_cancel), f(ot), if (down) OppGreen else OppRed)
            }
            Text(stringResource(R.string.vw_decide), color = TextDim, fontSize = 12.5.sp, modifier = Modifier.padding(top = 6.dp))
            return@Column
        }
        // owner 2026-12-23 («قال بع في 3580 فبعت ثم صعد»): a WEAK falling forecast never tells a holder «بِع الآن» —
        // it flipped within the hour that day. Hold and watch; the support zone is shown as information only.
        if (v == GateV.WEAK_HOLD) {
            Text(stringResource(R.string.vw_weak_hold), color = WaitGold, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center)
            Text(stringResource(R.string.vw_weak_hold_sub), color = TextMain, fontSize = 14.sp, textAlign = TextAlign.Center,
                lineHeight = 21.sp)
            Text(stringResource(R.string.vw_weak_support), color = TextDim, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
            LevelZone(pl, lv, OppGreen, 26, hold, down)
            ot?.let { Text(stringResource(R.string.vw_weak_up_cancel, f(it)), color = Color(0xFF9FD8B0), fontSize = 13.sp,
                textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp)) }
            Text(stringResource(R.string.vw_decide), color = TextDim, fontSize = 12.5.sp, modifier = Modifier.padding(top = 6.dp))
            return@Column
        }
        // owner 2026-12-23 («اضف الاصلاح لمن يملك سيولة ايضا»): a WEAK rising forecast never tells a cash holder
        // «اشترِ الآن» — wait; the zones are shown as information only (the public record is unchanged)
        if (v == GateV.WEAK_CASH) {
            Text(stringResource(R.string.vw_weak_wait), color = WaitGold, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center)
            Text(stringResource(R.string.vw_weak_wait_sub), color = TextMain, fontSize = 14.sp, textAlign = TextAlign.Center,
                lineHeight = 21.sp)
            ot?.let {
                Text(stringResource(R.string.vw_weak_buy_zone), color = TextDim, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
                Text(f(it), color = OppGreen, fontSize = 24.sp, fontWeight = FontWeight.Black)
            }
            Text(stringResource(R.string.vw_weak_up_to, f(lv)), color = Color(0xFF9FD8B0), fontSize = 13.sp,
                textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
            Text(stringResource(R.string.vw_decide), color = TextDim, fontSize = 12.5.sp, modifier = Modifier.padding(top = 6.dp))
            return@Column
        }
        // audit 2026-12-10: «اشترِ الآن» with no support under the price (lows) is not offered — wait
        if (v == GateV.CEILING) {   // the strip's guard since 2026-12-11, now on the card too: never «buy» just under a resistance
            Text(stringResource(R.string.vw_wait), color = WaitGold, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
            ceilingOf(asset, price)?.let { Text(stringResource(R.string.co_ceiling, f(it)), color = TextMain, fontSize = 14.sp,
                textAlign = TextAlign.Center, lineHeight = 21.sp) }
            Text(stringResource(R.string.vw_decide), color = TextDim, fontSize = 12.5.sp, modifier = Modifier.padding(top = 6.dp))
            return@Column
        }
        if (v == GateV.NO_SUPPORT) {
            Text(stringResource(R.string.vw_wait), color = WaitGold, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
            Text(stringResource(R.string.vw_no_support), color = TextMain, fontSize = 14.sp, textAlign = TextAlign.Center, lineHeight = 21.sp)
            Text(stringResource(R.string.vw_up_to) + " " + f(lv), color = TextDim, fontSize = 13.sp)
            Text(stringResource(R.string.vw_decide), color = TextDim, fontSize = 12.5.sp, modifier = Modifier.padding(top = 6.dp))
            return@Column
        }
        // owner 2026-12-11 (mockup «نعم»): against the trend = a temporary move inside it — a three-step plan with both odds
        if (against && ot != null && price != null) {
            val pc = { x: Double -> ltr((if (x >= price) "+" else "−") + String.format(java.util.Locale.US, "%.1f",
                kotlin.math.abs(x / price - 1) * 100) + "%") }
            Text(stringResource(if (down) R.string.at_title_down else R.string.at_title_up), color = WaitGold, fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
            if (!hold && !down) Text(stringResource(R.string.at_risky), color = TextDim, fontSize = 12.5.sp)
            val steps = when {
                !down && !hold -> listOf(stringResource(R.string.at_buy_now, f(price)), stringResource(R.string.at_sell_at, f(lv), pc(lv)),
                    stringResource(R.string.at_then_rebuy, f(ot)))
                !down -> listOf(stringResource(R.string.at_hold_now), stringResource(R.string.at_sell_at, f(lv), pc(lv)),
                    stringResource(R.string.at_rebuy_at, f(ot)))
                hold -> listOf(stringResource(R.string.at_sell_now, f(price)), stringResource(R.string.at_rebuy_at2, f(lv), pc(lv)),
                    stringResource(R.string.at_then_hold, f(ot)))
                else -> listOf(stringResource(R.string.at_wait_now), stringResource(R.string.at_buy_at, f(lv), pc(lv)),
                    stringResource(R.string.at_then_hold, f(ot)))
            }
            steps.forEachIndexed { k, t ->
                Text("${k + 1}   $t", color = TextMain, fontSize = 14.sp, lineHeight = 20.sp, modifier = Modifier.fillMaxWidth()
                    .background(Color(0xFF0B0B0D), RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 8.dp))
            }
            gradeReach(pl)?.let { r ->
                val first = Math.round(r * 100).toInt()
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
                    Chance(stringResource(if (down) R.string.at_first_down else R.string.at_first_up), "$first%", OppGreen)
                    Chance(stringResource(if (down) R.string.at_first_other_up else R.string.at_first_other_down), "${100 - first}%", OppRed)
                }
            }
            val rb = RoundedCornerShape(10.dp)
            Text(if (!hold && !down) stringResource(R.string.at_risk_buy, f(ot), pc(ot))
                 else stringResource(if (down) R.string.vw_risk_up else R.string.vw_risk_down, f(ot), pc(ot)),
                color = Color(0xFFF5B5B5), fontSize = 12.5.sp, lineHeight = 18.sp, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp).background(Color(0xFF2A1616), rb)
                    .border(1.dp, Color(0xFF7A3030), rb).padding(horizontal = 9.dp, vertical = 7.dp))
            Text(stringResource(R.string.vw_decide), color = TextDim, fontSize = 12.5.sp, modifier = Modifier.padding(top = 6.dp))
            return@Column
        }
        val (title, col) = when {
            !hold && down && v == GateV.NEAR && price != null -> stringResource(R.string.nr_wait, f(lv), leftText(asset, price, lv)) to WaitGold
            !hold && down -> stringResource(R.string.vw_wait_below) to WaitGold   // owner 2026-12-24: not «لا منطقة واضحة» over a zone
            !hold && against -> stringResource(R.string.vw_against_buy) to WaitGold   // 2026-12-11: buying against the trend
            !hold -> stringResource(R.string.vw_buy_now) to OppGreen
            down -> stringResource(R.string.vw_down) to OppRed
            else -> stringResource(R.string.vw_keep) to OppGreen
        }
        Text(title, color = col, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center, lineHeight = 22.sp)
        if (!hold && against && !down) ot?.let { Text(stringResource(R.string.vw_calm_buy, f(it)), color = TextDim, fontSize = 13.sp) }
        val pctTo = { x: Double -> price?.let { p -> ltr((if (x >= p) "+" else "−") +
            String.format(java.util.Locale.US, "%.1f", kotlin.math.abs(x / p - 1) * 100) + "%") } }
        if (against) {
            Text(stringResource(R.string.vw_but_nearest), color = TextDim, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
            pctTo(lv)?.let { Text(stringResource(if (down) R.string.vw_sup_below else R.string.vw_res_above, it),
                color = if (down) OppRed else OppGreen, fontSize = 12.5.sp) }
        }
        val sub = when {
            !hold && down -> stringResource(R.string.vw_buy_at)
            !hold -> stringResource(R.string.vw_up_to)
            down -> null
            else -> stringResource(R.string.vw_sell_at)
        }
        sub?.let { Text(it, color = TextMain, fontSize = 14.sp) }
        LevelZone(pl, lv, if (hold && down) OppRed else OppGreen, 30, hold, down)
        KeptLine(pl, asset, price, false)
        // owner 2026-12-21 (screenshot): a weak forecast says «الأفضل الانتظار» — no «فالآن أفضل» under it
        if (hold && down && pl.grade != "C") Text(stringResource(R.string.vw_sell_now_better), color = TextMain, fontSize = 14.sp, textAlign = TextAlign.Center)
        // owner 2026-12-20 (mockup «نعم», no scrolling): one row — «نسبة النجاح» and the prices that matter for this choice
        val phone = if (pl.reach == null) reachChance(asset, lv, price) else null
        // owner 2026-12-21 (screenshot «في الاعلى 51 وفي الاسفل 47»): where the grade box shows a success figure, the row
        // below shows THE SAME figure — one number per card
        val boxPct = pl.gradePct?.takeIf { pl.grade != null && !(!hold && down) }
        val reach = boxPct?.let { it / 100.0 } ?: gradeReach(pl) ?: phone
        val d1 = com.goldaiquant.app.TradeDuration.of(pl.strength).d1
        val fmtP = { v: Double -> ltr(Assets.fmtLike(v, lv)) }
        when {
            !hold && down -> NumRow(reach?.let { Math.round(it * d1).toInt() }, listOf(
                stringResource(R.string.vw_c_sell) to Pair(fmtP(sellTarget(asset, lv)), Color(0xFF9FD8B0)),
                stringResource(R.string.vw_c_exit) to Pair(fmtP(lv * 0.95), Color(0xFFF5B5B5))), trade = true)
            !hold -> NumRow(reach?.let { Math.round(it * 100).toInt() }, listOfNotNull(price?.let {
                stringResource(R.string.vw_c_exit) to Pair(ltr(Assets.fmtLike(it * 0.95, it)), Color(0xFFF5B5B5)) }))
            down -> NumRow(reach?.let { Math.round(it * 100).toInt() }, listOf(
                stringResource(R.string.vw_c_rebuy) to Pair(fmtP(lv), Color(0xFF9FD8B0))))
            else -> NumRow(reach?.let { Math.round(it * 100).toInt() }, listOf(
                stringResource(R.string.vw_c_sell) to Pair(fmtP(lv), Color(0xFF9FD8B0))))
        }
        if (!hold && down && reach != null) Text(stringResource(R.string.vw_trade_how), color = TextDim, fontSize = 11.5.sp,
            textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
        // 2026-12-11 (owner mockup): the level that ends the forecast, and how far it is
        ot?.let { o -> pctTo(o)?.let { pc ->
            val rb = RoundedCornerShape(10.dp)
            Text(stringResource(if (down) R.string.vw_risk_up else R.string.vw_risk_down, f(o), pc), color = Color(0xFFF5B5B5),
                fontSize = 12.sp, lineHeight = 17.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                    .background(Color(0xFF2A1616), rb).border(1.dp, Color(0xFF7A3030), rb).padding(horizontal = 8.dp, vertical = 5.dp))
        } }
        if (against) Text(stringResource(R.string.vw_not_dir), color = TextDim, fontSize = 11.5.sp, textAlign = TextAlign.Center,
            lineHeight = 17.sp, modifier = Modifier.padding(top = 4.dp))
        Text(stringResource(if (!hold) (if (asset == "XAU") R.string.vw_foot48_gold else R.string.vw_foot48) else R.string.vw_decide),
            color = TextDim, fontSize = 11.5.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
    }
}

/** owner 2026-12-23 (mockup «نعم»): the level as a ZONE «low – high»; under it the one price «صفقاتنا» records — the first
 *  touch (top of a buy zone, bottom of a sell zone), which is the plan's level. A plan without its zone: the level alone. */
@Composable
internal fun LevelZone(pl: LedgerPlans.Plan, lv: Double, color: Color, size: Int, hold: Boolean, down: Boolean) {
    val lo = pl.zoneLow; val hi = pl.zoneHigh
    if (lo == null || hi == null || hi <= lo) {
        Text(f(lv), color = color, fontSize = size.sp, fontWeight = FontWeight.Black)
        return
    }
    Text(ltr(Assets.fmtLike(lo, lv) + " – " + Assets.fmtLike(hi, lv)), color = color, fontSize = (size - 6).sp,
        fontWeight = FontWeight.Black, maxLines = 1)
    val rec = !hold && down      // the cash buy is the one «صفقاتنا» records
    Text(stringResource(if (rec && !pl.keptRecorded) R.string.kp_first else if (rec) R.string.vw_zone_buy_at else R.string.vw_zone_sell_at, ltr(Assets.fmtLike(lv, lv))),
        color = TextDim, fontSize = 12.sp, textAlign = TextAlign.Center)
}

/** owner 2026-12-29 (mockup «نعم»): the buy level that stays — since when, how far the price is, and «not recorded» when the
 *  frozen public record waits lower. */
@Composable
private fun KeptLine(pl: LedgerPlans.Plan, asset: String, price: Double?, inZone: Boolean) {
    val since = pl.keptSince ?: return; val lv = pl.level ?: return
    val z = java.time.ZoneId.systemDefault(); val t = java.time.Instant.ofEpochMilli(since).atZone(z)
    val hm = java.time.format.DateTimeFormatter.ofPattern(if (t.toLocalDate() == java.time.LocalDate.now(z)) "HH:mm" else "dd/MM HH:mm")
    val left = price?.let { it - lv }?.takeIf { !inZone && it > 0 }?.let {
        ltr(if (asset == "XAU") String.format(java.util.Locale.US, "%.0f$", maxOf(1.0, it)) else String.format(java.util.Locale.US, "%.2f%%", it / price * 100)) }
    val s = RoundedCornerShape(10.dp)
    Column(Modifier.fillMaxWidth().padding(top = 6.dp).background(WaitGold.copy(alpha = 0.10f), s).border(1.dp, WaitGold.copy(alpha = 0.5f), s)
        .padding(horizontal = 10.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("🔒 " + stringResource(R.string.kp_since, ltr(hm.format(t))) + (left?.let { " · " + stringResource(R.string.kp_left, it) } ?: ""),
            color = WaitGold, fontSize = 13.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        if (!pl.keptRecorded) Text(stringResource(R.string.kp_unrec), color = TextDim, fontSize = 12.sp, textAlign = TextAlign.Center)
    }
}

/** our-trades-0.4: where the hours buy failed — «اشترِ الآن» at the support under the price (the forecast's other level),
 *  «اشترِ عند S» at the next support under S. Null when there is none. */
internal fun exitLevel(asset: String, down: Boolean, lv: Double, other: Double?): Double? =
    if (!down) other
    else com.goldaiquant.app.LocalView.decision(asset)?.levels?.supports?.map { it.price }?.filter { it < lv * (1 - 1e-6) }?.maxOrNull()

/** 24 open-market hours from [from]: gold skips its weekend (Fri 22:00 – Sun 22:00 UTC). */
internal fun deadline(asset: String, from: java.time.Instant): java.time.Instant {
    if (asset != "XAU") return from.plusSeconds(48 * 3600)
    var t = from; var left = 48 * 60L
    while (left > 0) {
        val z = t.atZone(java.time.ZoneOffset.UTC)
        val closed = (z.dayOfWeek == java.time.DayOfWeek.FRIDAY && z.hour >= 22) || z.dayOfWeek == java.time.DayOfWeek.SATURDAY ||
            (z.dayOfWeek == java.time.DayOfWeek.SUNDAY && z.hour < 22)
        if (!closed) left -= 1
        t = t.plusSeconds(60)
    }
    return t
}

/** owner 2026-12-16 (mockup «نعم»): the exits with their numbers — sell at the target, out at −3 %, or at the deadline. */
@Composable
internal fun ExitPlanBox(asset: String, entry: Double, buyNow: Boolean) {
    val rb = RoundedCornerShape(10.dp)
    val tgt = if (asset == "XAU") entry + 15.0 else entry * 1.0065
    val stop = entry * 0.95
    val fmt = { v: Double -> ltr(Assets.fmtLike(v, entry)) }
    Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f).background(Color(0xFF13241A), rb).border(1.dp, Color(0xFF2E6B42), rb).padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(R.string.ep_target), color = Color(0xFF9FD8B0), fontSize = 12.sp)
            Text(fmt(tgt), color = Color(0xFF6FE09A), fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
            Text(ltr(if (asset == "XAU") "+15$" else "+0.65%"), color = Color(0xFF9FD8B0), fontSize = 11.sp)
        }
        Column(Modifier.weight(1f).background(Color(0xFF2A1616), rb).border(1.dp, Color(0xFF7A3030), rb).padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(R.string.ex_exit_at), color = Color(0xFFF5B5B5), fontSize = 12.sp)
            Text(fmt(stop), color = Color(0xFFFF8A8A), fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
            Text(ltr("−5%"), color = Color(0xFFF5B5B5), fontSize = 11.sp)
        }
    }
    Column(Modifier.fillMaxWidth().padding(top = 8.dp).background(Color(0xFF1B1B1B), rb).padding(9.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        val dl = if (buyNow) java.time.format.DateTimeFormatter.ofPattern("EEEE HH:mm", com.goldaiquant.app.LanguageStore.locale(androidx.compose.ui.platform.LocalContext.current))
            .withZone(java.time.ZoneId.systemDefault()).format(deadline(asset, java.time.Instant.now())) else null
        Text(if (dl != null) stringResource(R.string.ep_until, dl) else stringResource(R.string.ep_within), color = WaitGold,
            fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
        Text(stringResource(if (asset == "XAU") R.string.ep_sub_gold else R.string.ep_sub), color = TextDim, fontSize = 12.sp,
            textAlign = TextAlign.Center)
    }
    Text(stringResource(R.string.ep_first), color = TextDim, fontSize = 11.5.sp, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
}

@Composable
internal fun TimeExitBox(asset: String) {
    val rb = RoundedCornerShape(10.dp)
    Column(Modifier.fillMaxWidth().padding(top = 8.dp).background(Color(0xFF2A1616), rb).border(1.dp, Color(0xFF7A3030), rb)
        .padding(horizontal = 10.dp, vertical = 7.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(if (asset == "XAU") R.string.ex_time_gold else R.string.ex_time), color = Color(0xFFFF8A8A),
            fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
        Text(stringResource(R.string.ex_time_sub), color = TextDim, fontSize = 11.5.sp, textAlign = TextAlign.Center, lineHeight = 16.sp)
    }
}

@Composable
internal fun ExitBox(asset: String, x: Double, entry: Double?) {
    val rb = RoundedCornerShape(10.dp)
    val pc = entry?.let { ltr("−" + String.format(java.util.Locale.US, "%.1f", kotlin.math.abs(1 - x / it) * 100) + "%") }
    Column(Modifier.fillMaxWidth().padding(top = 8.dp).background(Color(0xFF2A1616), rb).border(1.dp, Color(0xFF7A3030), rb)
        .padding(horizontal = 10.dp, vertical = 7.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(R.string.ex_exit_at), color = Color(0xFFF5B5B5), fontSize = 12.5.sp)
        Text(ltr(Assets.fmtLike(x, x)) + (pc?.let { "  ($it)" } ?: ""), color = Color(0xFFFF8A8A), fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
        Text(stringResource(R.string.ex_exit_sub), color = TextDim, fontSize = 11.5.sp, textAlign = TextAlign.Center, lineHeight = 16.sp)
    }
}

/** owner 2026-12-14 («نسبة التوقع 79% لكن في الأسفل يصل إليه 50%»): with «★ توقع قوي» the card shows ONE figure for
 *  «it reaches the nearer level first» — the tested grade share (A: the other level ≥ 2× farther), not the overall table. */
internal fun gradeReach(pl: com.goldaiquant.app.LedgerPlans.Plan): Double? =
    if (pl.grade == "A" && pl.gradePct != null) pl.gradePct.toDouble() / 100.0 else pl.reach

internal fun sellTarget(asset: String, entry: Double): Double = if (asset == "XAU") entry + 15.0 else entry * 1.0065

@Composable
internal fun SuccessBox(pct: Int, sub: String) {
    val box = RoundedCornerShape(14.dp)
    Column(Modifier.fillMaxWidth().padding(top = 10.dp).background(Color(0xFF13241A), box).border(1.dp, Color(0xFF2E6B42), box)
        .padding(horizontal = 10.dp, vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(R.string.vw_success, pct), color = OppGreen, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
        Text(sub, color = TextDim, fontSize = 12.sp, textAlign = TextAlign.Center)
    }
}

/** owner 2026-12-20 (mockup «نعم»): a buy at a support while the MONTH forecast still falls is against the bigger trend. */
@Composable
internal fun BigDownWarning(asset: String, hold: Boolean, price: Double?) {
    val m = com.goldaiquant.app.LedgerPlans.current(asset, hold, System.currentTimeMillis(), price, "MONTH")
        ?.takeIf { it.view && it.forecast == "DOWN" && it.level != null && it.finished != "TARGET" } ?: return
    if (price != null && m.level!! >= price) return
    val rb = RoundedCornerShape(10.dp)
    Text(stringResource(R.string.vw_big_down_one, ltr(Assets.fmtLike(m.level!!, m.level!!))), color = Color(0xFFFFB0B0), fontSize = 12.sp,
        lineHeight = 17.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
            .background(Color(0xFF2A1414), rb).border(1.dp, Color(0xFFB3413F), rb).padding(horizontal = 8.dp, vertical = 6.dp))
}

/** owner 2026-12-20 (mockup «نعم»): «نسبة النجاح» first, then the prices — one row, no scrolling. */
@Composable
internal fun NumRow(success: Int?, cells: List<Pair<String, Pair<String, Color>>>, trade: Boolean = false) {
    val rb = RoundedCornerShape(10.dp)
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        success?.let {
            Column(Modifier.weight(1f).background(Color(0xFF13241A), rb).border(1.dp, Color(0xFF2E6B42), rb).padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                // owner 2026-12-24 (mockup «نعم»): the cash buyer's figure is the TRADE's success, not the forecast's strength
                Text(stringResource(if (trade) R.string.vw_c_trade else R.string.vw_c_success), color = TextDim, fontSize = 11.sp, maxLines = 1)
                Text(ltr("$it%"), color = OppGreen, fontSize = 17.sp, fontWeight = FontWeight.Black)
            }
        }
        cells.forEach { (l, vc) ->
            Column(Modifier.weight(1f).background(Color(0xFF0B0B0D), rb).padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text(l, color = TextDim, fontSize = 11.sp, maxLines = 1)
                Text(vc.first, color = vc.second, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
            }
        }
    }
}

/** «⏱ متى تنجح الصفقة؟» — the tested share of buys at a support that reached the profit within 6 h … 30 d. */
@Composable
internal fun DurationBox(strength: String?) {
    val r = com.goldaiquant.app.TradeDuration.of(strength)
    val box = RoundedCornerShape(14.dp)
    // owner 2026-12-16: under the 24 h rule only the day counts — «الصفقة ناجحة بنسبة X%» (reached the target within a day)
    Text(stringResource(R.string.td_day_only, r.d1), color = OppGreen, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold,
        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 10.dp).background(Color(0xFF13241A), box)
            .border(1.dp, Color(0xFF2E6B42), box).padding(horizontal = 10.dp, vertical = 10.dp))
}

@Composable
private fun Chance(label: String, v: String, col: Color) {
    Column(Modifier.background(Color(0xFF0F0F11), RoundedCornerShape(12.dp)).padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = TextDim, fontSize = 12.sp)
        Text(ltr(v), color = col, fontSize = 20.sp, fontWeight = FontWeight.Black)
    }
}


/** owner 2026-12-11 (mockup «نعم»): the coordinated plan — the general trend's kind of trade, one action, buy / sell
 *  prices, the odds of the HOURS forecast it rests on, and where it changes. */
@Composable
internal fun CoordCard(cp: com.goldaiquant.app.Coord.Plan, asset: String, hold: Boolean, eventNow: Boolean) {
    val tb = RoundedCornerShape(12.dp)
    val tc = when (cp.trend) { CTrend.UP -> OppGreen; CTrend.DOWN -> OppRed; CTrend.MIXED -> WaitGold }
    val tText = stringResource(when (cp.trend) { CTrend.UP -> R.string.co_trend_up; CTrend.DOWN -> R.string.co_trend_down; CTrend.MIXED -> R.string.co_trend_mixed }) +
        " — " + stringResource(if (cp.short) R.string.co_short else R.string.co_with)
    Text(tText, color = TextMain, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()
        .background(tc.copy(alpha = 0.12f), tb).border(1.dp, tc.copy(alpha = 0.7f), tb).padding(horizontal = 10.dp, vertical = 7.dp))
    if (eventNow && (cp.act == CAct.BUY_NOW || cp.act == CAct.SELL_NOW))
        Text(stringResource(R.string.co_event), color = WaitGold, fontSize = 13.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
    val box = RoundedCornerShape(16.dp)
    Column(Modifier.fillMaxWidth().padding(top = 8.dp).background(Color(0xFF16161A), box).border(1.dp, Color(0xFF333333), box)
        .padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val (title, col) = when (cp.act) {
            CAct.BUY_AT -> stringResource(R.string.co_buy_at, f(cp.buy)) to WaitGold
            CAct.BUY_NOW -> stringResource(if (cp.short) R.string.co_buy_now_short else R.string.co_buy_now) to OppGreen
            CAct.HOLD -> stringResource(R.string.co_hold) to OppGreen
            CAct.SELL_NOW -> stringResource(R.string.co_sell_now) to OppRed
            CAct.NONE -> stringResource(R.string.co_none) to Color(0xFFDDDDDD)
        }
        Text(title, color = col, fontSize = 23.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, lineHeight = 28.sp)
        val sub = when (cp.act) {
            CAct.BUY_AT -> stringResource(if (cp.short) R.string.co_sub_short else R.string.co_sub_dip)
            CAct.BUY_NOW -> if (cp.short) stringResource(R.string.co_sub_short) else null
            CAct.HOLD -> if (cp.dipFirst) stringResource(R.string.co_sub_hold_dip, f(cp.buy)) else null
            CAct.SELL_NOW -> stringResource(R.string.co_sub_rebuy, f(cp.buy))
            CAct.NONE -> stringResource(R.string.co_sub_none)
        }
        sub?.let { Text(it, color = TextDim, fontSize = 13.sp, textAlign = TextAlign.Center) }
        if (cp.act != CAct.NONE) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val cells = buildList {
                if (cp.buy != null && cp.act != CAct.HOLD && cp.act != CAct.SELL_NOW) add(Triple(stringResource(R.string.co_cell_buy), f(cp.buy), null))
                if (cp.act == CAct.SELL_NOW && cp.buy != null) add(Triple(stringResource(R.string.co_cell_rebuy), f(cp.buy), null))
                cp.sell?.let { add(Triple(stringResource(R.string.co_cell_sell), f(it),
                    if (cp.sellIsWeek) stringResource(R.string.co_week_target) else if (cp.act == CAct.BUY_AT || cp.act == CAct.HOLD && cp.dipFirst)
                        (if (asset == "XAU") "+15$" else "+0.65%") else null)) }
            }
            cells.forEach { (l, v, n) ->
                Column(Modifier.weight(1f).background(Color(0xFF0B0B0D), RoundedCornerShape(12.dp)).padding(9.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(l, color = TextDim, fontSize = 12.sp)
                    Text(v, color = if (l == stringResource(R.string.co_cell_buy)) OppGreen else Color.White, fontSize = 21.sp, fontWeight = FontWeight.Black)
                    n?.let { Text(ltr(it), color = Color(0xFF888888), fontSize = 11.sp) }
                }
            }
        }
        // owner 2026-12-21 («نسبة نجاح الصفقة… الأصول الأخرى»): one «نسبة النجاح» here too — at a dip = it reaches the buy
        // level × it then rises to the target; otherwise it reaches the target
        val success = cp.reach?.let { r -> if (cp.dipFirst) cp.bounce?.let { b -> Math.round(r * b).toInt() } else Math.round(r * 100).toInt() }
        success?.let { NumRow(it, emptyList()) }
        cp.invalid?.let { iv ->
            val rb = RoundedCornerShape(10.dp)
            Text(stringResource(if (cp.act == CAct.SELL_NOW) R.string.co_risk_up else R.string.co_risk_down, f(iv)), color = Color(0xFFF5B5B5),
                fontSize = 12.5.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                    .background(Color(0xFF2A1616), rb).border(1.dp, Color(0xFF7A3030), rb).padding(horizontal = 9.dp, vertical = 7.dp))
        }
        Text(stringResource(R.string.vw_decide), color = TextDim, fontSize = 12.5.sp)
    }
}


/** owner 2026-12-11 (mockup «نعم»): the three frames under the coordinated plan, one line each; a tap opens its card. */
@Composable
internal fun FramesRows(asset: String, hold: Boolean, price: Double?, onOpen: (String) -> Unit) {
    Text(stringResource(R.string.co_frames), color = Color(0xFFBBBBBB), fontSize = 13.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 10.dp))
    val now = System.currentTimeMillis()
    listOf("HOURS" to Color(0xFFF2C94C), "WEEK" to Color(0xFF5DADE2), "MONTH" to Color(0xFFBB8FCE)).forEach { (fr, c) ->
        val pl = com.goldaiquant.app.LedgerPlans.current(asset, hold, now, price, fr)
        val shape = RoundedCornerShape(12.dp)
        Row(Modifier.fillMaxWidth().padding(top = 6.dp).background(c.copy(alpha = 0.10f), shape).border(1.dp, c.copy(alpha = 0.5f), shape)
            .clickable(role = Role.Button) { onOpen(fr) }.padding(horizontal = 12.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("⏱ " + stringResource(when (fr) { "WEEK" -> R.string.co_fr_week; "MONTH" -> R.string.co_fr_month; else -> R.string.co_fr_hours }),
                color = c, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            val lv = pl?.level; val fc = pl?.forecast
            Text(if (lv == null || fc == null) stringResource(R.string.co_fr_none)
                 else (if (fc == "UP") "⬆ " + stringResource(R.string.co_toward) else "⬇ " + stringResource(R.string.co_down_to)) + " " + f(lv),
                color = if (fc == "UP") OppGreen else if (fc == "DOWN") OppRed else TextDim, fontSize = 13.5.sp, fontWeight = FontWeight.Bold)
            Text("  ›", color = Color(0xFF888888), fontSize = 14.sp)
        }
    }
}


/** owner 2026-12-11 (restore mockup «نعم»): one line under the chosen frame — the kind of trade and its target with
 *  the other frames, so the frames never read as a contradiction. */
@Composable
internal fun CoordLine(cp: com.goldaiquant.app.Coord.Plan, asset: String) {
    val kind = stringResource(when (cp.trend) { CTrend.UP -> R.string.co_trend_up; CTrend.DOWN -> R.string.co_trend_down; CTrend.MIXED -> R.string.co_trend_mixed })
    val act = when (cp.act) {
        CAct.BUY_AT -> stringResource(if (cp.short) R.string.cl_buy_at_short else R.string.cl_buy_at, f(cp.buy), f(cp.sell))
        CAct.BUY_NOW -> stringResource(if (cp.short) R.string.cl_buy_now_short else R.string.cl_buy_now, f(cp.sell))
        CAct.HOLD -> stringResource(R.string.cl_hold, f(cp.sell))
        CAct.SELL_NOW -> stringResource(R.string.cl_sell_now, f(cp.buy))
        CAct.NONE -> stringResource(R.string.cl_none)
    }
    val shape = RoundedCornerShape(12.dp)
    Text("🧭 " + stringResource(R.string.cl_with_frames) + " " + kind + " — " + act, color = TextMain, fontSize = 13.sp, lineHeight = 19.sp,
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).background(Color(0xFF101A24), shape).border(1.dp, Color(0xFF5DADE2), shape)
            .padding(horizontal = 10.dp, vertical = 8.dp))
}

/** owner 2026-12-20 (mockup «نعم»): the other frames as one small line of links under the card. */
@Composable
internal fun FrameLinks(shown: String, onOpen: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
        listOf("HOURS" to R.string.co_fr_hours, "WEEK" to R.string.co_fr_week, "MONTH" to R.string.co_fr_month).filter { it.first != shown }
            .forEachIndexed { k, (fr, r) ->
                if (k > 0) Text(" · ", color = TextDim, fontSize = 13.sp)
                Text(stringResource(r), color = Color(0xFFBBBBBB), fontSize = 13.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable(role = Role.Button) { onOpen(fr) }.padding(vertical = 6.dp, horizontal = 2.dp))
            }
        Text(" ›", color = TextDim, fontSize = 13.sp)
    }
}

/** The two other frames, short; a tap opens that frame's card. */
@Composable
internal fun OtherFrames(asset: String, hold: Boolean, price: Double?, shown: String, onOpen: (String) -> Unit) {
    Text(stringResource(R.string.cl_other_frames), color = Color(0xFFBBBBBB), fontSize = 12.5.sp, modifier = Modifier.padding(top = 8.dp))
    val now = System.currentTimeMillis()
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
        listOf("HOURS" to Color(0xFFF2C94C), "WEEK" to Color(0xFF5DADE2), "MONTH" to Color(0xFFBB8FCE)).filter { it.first != shown }.forEach { (fr, c) ->
            val pl = com.goldaiquant.app.LedgerPlans.current(asset, hold, now, price, fr)
            val shape = RoundedCornerShape(10.dp)
            Column(Modifier.weight(1f).background(c.copy(alpha = 0.10f), shape).border(1.dp, c.copy(alpha = 0.5f), shape)
                .clickable(role = Role.Button) { onOpen(fr) }.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(when (fr) { "WEEK" -> R.string.co_fr_week; "MONTH" -> R.string.co_fr_month; else -> R.string.co_fr_hours }),
                    color = c, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                val lv = pl?.level; val fcst = pl?.forecast
                Text(if (lv == null || fcst == null) stringResource(R.string.co_fr_none) else (if (fcst == "UP") "⬆ " else "⬇ ") + f(lv),
                    color = if (fcst == "UP") OppGreen else if (fcst == "DOWN") OppRed else TextDim, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}


/** owner 2026-12-11 (mockup «نعم»): the bigger frame's forecast with the smaller frame's opposite move as the better
 *  entry (UP: wait for the dip and buy there) or exit (DOWN, holder: wait for the bounce and sell there). Both odds
 *  shown, each from its own tested forecast; their chaining is not tested, so no single number for the whole. */
@Composable
internal fun BetterEntryCard(plan: com.goldaiquant.app.LedgerPlans.Plan, smaller: com.goldaiquant.app.LedgerPlans.Plan, asset: String,
                             hold: Boolean, price: Double, trend: String?) {
    // the figures only while the price is where they were tested (owner 2026-12-29); the smaller frame may be the hours
    val pl = com.goldaiquant.app.PlanGate.fresh(plan, "WEEK", price); val small = com.goldaiquant.app.PlanGate.fresh(smaller, "HOURS", price)
    val up = pl.forecast == "UP"
    val lv = pl.level!!; val e = small.level!!
    val tb = RoundedCornerShape(12.dp)
    val tc = if (trend == "UP") OppGreen else if (trend == "DOWN") OppRed else WaitGold
    Row(Modifier.fillMaxWidth().background(tc.copy(alpha = 0.12f), tb).border(1.dp, tc.copy(alpha = 0.7f), tb)
        .padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.vw_trend_label), color = TextMain, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text(stringResource(if (trend == "UP") R.string.vw_trend_up else if (trend == "DOWN") R.string.vw_trend_down else R.string.vw_trend_side),
            color = tc, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
    }
    val pc = { x: Double, from: Double -> ltr((if (x >= from) "+" else "−") + String.format(java.util.Locale.US, "%.1f",
        kotlin.math.abs(x / from - 1) * 100) + "%") }
    val box = RoundedCornerShape(16.dp)
    Column(Modifier.fillMaxWidth().padding(top = 8.dp).background(Color(0xFF16161A), box).border(1.dp, Color(0xFF333333), box)
        .padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val (title, col, sub) = when {
            up && !hold -> Triple(stringResource(R.string.be_wait_buy), WaitGold, stringResource(R.string.be_wait_buy_sub))
            up -> Triple(stringResource(R.string.vw_keep), OppGreen, stringResource(R.string.be_hold_dip, f(e)))
            else -> Triple(stringResource(R.string.be_wait_sell), WaitGold, stringResource(R.string.be_wait_sell_sub))
        }
        Text(title, color = col, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
        Text(sub, color = TextDim, fontSize = 12.5.sp, textAlign = TextAlign.Center)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val cells = when {
                up && !hold -> listOf(Triple(stringResource(R.string.co_cell_buy), f(e), pc(e, price)),
                    Triple(stringResource(R.string.be_up_toward), f(lv), pc(lv, e) + " " + stringResource(R.string.be_from_buy)))
                up -> listOf(Triple(stringResource(R.string.co_cell_sell), f(lv), pc(lv, price)))
                else -> listOf(Triple(stringResource(R.string.co_cell_sell), f(e), pc(e, price)),
                    Triple(stringResource(R.string.be_down_to), f(lv), pc(lv, e)))
            }
            cells.forEach { (l, v, n) ->
                Column(Modifier.weight(1f).background(Color(0xFF0B0B0D), RoundedCornerShape(12.dp)).padding(9.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(l, color = TextDim, fontSize = 12.sp)
                    Text(v, color = if (l == stringResource(R.string.co_cell_buy)) OppGreen else Color.White, fontSize = 21.sp, fontWeight = FontWeight.Black)
                    Text(n, color = Color(0xFF888888), fontSize = 11.sp)
                }
            }
        }
        strengthText(pl.strength)?.let { Text(it, color = WaitGold, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
        // owner 2026-12-21 («اتفقنا انه يعطي نسبة مئوية لنجاح الصفقة»): one «نسبة النجاح», as on the frame's own card — a buy
        // at the smaller frame's dip = it reaches it × it rises to the target; keep / sell = it reaches the level first
        val sr = gradeReach(small)
        val success = when {
            up && !hold -> sr?.let { Math.round(it * com.goldaiquant.app.TradeDuration.of(small.strength).d1).toInt() }
            up -> gradeReach(pl)?.let { Math.round(it * 100).toInt() }
            else -> sr?.let { Math.round(it * 100).toInt() }
        }
        success?.let { NumRow(it, emptyList(), trade = up && !hold) }
        pl.other?.let { o ->
            val rb = RoundedCornerShape(10.dp)
            Text(stringResource(if (up) R.string.vw_risk_down else R.string.vw_risk_up, f(o), pc(o, price)), color = Color(0xFFF5B5B5),
                fontSize = 12.5.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                    .background(Color(0xFF2A1616), rb).border(1.dp, Color(0xFF7A3030), rb).padding(horizontal = 9.dp, vertical = 7.dp))
        }
        Text(stringResource(R.string.vw_decide), color = TextDim, fontSize = 12.5.sp)
    }
}

/** The grid bot's real-move measure (grid-pilot engine TREND_Z): the move of the last 3 closes against the mean hourly
 *  move × √3. Null with too few bars. */
internal fun realMoveZ(c: List<Double>): Double? {
    if (c.size < 8) return null
    val w = c.takeLast(25)
    val noise = (1 until w.size).map { kotlin.math.abs(w[it] / w[it - 1] - 1) }.average()
    if (noise <= 0) return null
    val mv = c.last() / c[c.size - 4] - 1
    return mv / (noise * kotlin.math.sqrt(3.0))
}
