package com.goldaiquant.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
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
import com.goldaiquant.app.OurTrades
import com.goldaiquant.app.R

/** «صفقاتنا» (owner 2026-12-09, mockup s2): one asset at a time — counts, the net line, «✓ رابحة» / «⏳ معلقة». */
private val Up = Color(0xFF2ECC71)
private val Dn = Color(0xFFFF6B6B)
private val Card3 = Color(0xFF161618)

private fun px(v: Double) = ltr(Assets.fmt(v, group = true))
private fun at(iso: String) = try {
    java.time.format.DateTimeFormatter.ofPattern("dd/MM HH:mm").withZone(java.time.ZoneId.systemDefault())
        .format(java.time.Instant.parse(iso))
} catch (e: Exception) { iso.take(16) }

@Composable
internal fun strengthText(s: String?): String? = when (s) {
    "STRONG" -> "●●● " + stringResource(R.string.ot_strong)
    "MEDIUM" -> "●●○ " + stringResource(R.string.ot_medium)
    "WEAK" -> "●○○ " + stringResource(R.string.ot_weak)
    else -> null
}

@Composable
private fun head(opened: String, kind: String?): String =
    "📅 " + ltr(at(opened).substringBefore(' ')) + when (kind) {
        "BUY_NOW" -> " · " + stringResource(R.string.ot_kind_now)
        null -> ""
        else -> " · " + stringResource(R.string.ot_kind_dip)
    }

/** «سجلنا» (owner 2026-12-26): the two pages of our record behind one door. */
@Composable
internal fun OursTabs(calls: Boolean, onTrades: () -> Unit, onCalls: () -> Unit) {
    Row(Modifier.fillMaxWidth().background(Color(0xFF16161B), RoundedCornerShape(14.dp)).padding(4.dp)) {
        listOf(Triple(R.string.ot_title, !calls, onTrades), Triple(R.string.rec_title, calls, onCalls)).forEach { (t, on, go) ->
            Text(stringResource(t), color = if (on) Color(0xFF111111) else TextDim, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f).background(if (on) H2Gold else Color.Transparent, RoundedCornerShape(10.dp))
                    .clickable(role = Role.Tab) { if (!on) go() }.padding(vertical = 8.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OurTradesPage(startAsset: String, livePx: (String) -> Double? = { null }, onCalls: () -> Unit = {}, onClose: () -> Unit) {
    // owner 2026-12-23 («سعر الصفقات لا يتبع السعر اللحظي»): an open trade shows the live price, not the last hourly close
    var tick by remember { mutableStateOf(0L) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(5_000); tick = System.currentTimeMillis() } }
    var st by remember { mutableStateOf<OurTrades.Stats?>(null) }
    var loading by remember { mutableStateOf(true) }
    var side by remember { mutableStateOf(0) }   // 0 = شراء ثم بيع, 1 = بيع ثم إعادة شراء (owner 2026-12-11)
    LaunchedEffect(side) { loading = true; st = null; st = OurTrades.load(if (side == 0) OurTrades.URL else OurTrades.SELLS_URL); loading = false }
    var asset by remember { mutableStateOf(startAsset) }
    var tab by remember { mutableStateOf(0) }
    var period by remember { mutableStateOf(0) }   // owner 2026-12-23 (mockup «نعم»): 0 all, 1 today, 2 this week, 3 this month
    var pick by remember { mutableStateOf(false) }
    val name = stringResource(Assets.nameRes(asset))
    FullPage(stringResource(R.string.sch_ours), onClose) {
        OursTabs(calls = false, onTrades = {}, onCalls = onCalls)
        Row(Modifier.fillMaxWidth().background(Color(0xFF16140E), RoundedCornerShape(14.dp)).padding(4.dp)) {
            listOf(stringResource(R.string.os_side_buy) to stringResource(R.string.sa_cash),
                   stringResource(R.string.os_side_sell) to stringResource(R.string.sa_hold)).forEachIndexed { k, (l, sub) ->
                val on = side == k
                Column(Modifier.weight(1f).background(if (on) H2Gold else Color.Transparent, RoundedCornerShape(10.dp))
                    .clickable(role = Role.Tab) { side = k; tab = 0 }.padding(vertical = 7.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(l, color = if (on) Color(0xFF111111) else TextDim, fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold)
                    Text(sub, color = if (on) Color(0xFF333333) else Color(0xFF888888), fontSize = 11.sp)
                }
            }
        }
        val s = st
        if (s == null) {
            Text(stringResource(if (loading) R.string.pf_loading else if (side == 1) R.string.os_not_yet else R.string.pf_error),
                color = TextDim, fontSize = 14.sp, modifier = Modifier.padding(vertical = 24.dp))
            return@FullPage
        }
        // owner 2026-12-10 (mockup): one asset — a button opens the list; the buy price and the duration stand out
        val cnt = { a: String -> s.byAsset[a] }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(name + " · " + asset + "  ▾", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.background(Color(0xFF1A1608), RoundedCornerShape(22.dp))
                    .border(1.5.dp, H2Gold, RoundedCornerShape(22.dp)).clickable(role = Role.Button) { pick = true }
                    .padding(horizontal = 18.dp, vertical = 7.dp))
            Text(stringResource(R.string.ot_pick_hint), color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp))
        }
        if (pick) androidx.compose.ui.window.Dialog(onDismissRequest = { pick = false }) {
            val ds = RoundedCornerShape(20.dp)
            Column(Modifier.fillMaxWidth().background(Color(0xFF0D0D0D), ds).border(1.dp, H2Gold, ds).padding(14.dp)) {
                Text(stringResource(R.string.ot_pick_title), color = H2Gold, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(bottom = 6.dp))
                Assets.ALL.forEach { a ->
                    val on = a == asset
                    val c = cnt(a)
                    Row(Modifier.fillMaxWidth().background(if (on) Color(0xFF1A1608) else Color.Transparent, RoundedCornerShape(10.dp))
                        .border(if (on) 1.dp else 0.dp, if (on) H2Gold else Color.Transparent, RoundedCornerShape(10.dp))
                        .clickable(role = Role.RadioButton) { asset = a; tab = 0; pick = false }
                        .padding(horizontal = 8.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text((if (on) "✓ " else "") + stringResource(Assets.nameRes(a)) + " · " + a, color = if (on) H2Gold else Color.White,
                            fontSize = 15.sp, fontWeight = if (on) FontWeight.ExtraBold else FontWeight.Normal, modifier = Modifier.weight(1f))
                        Text(stringResource(R.string.ot_count, c?.wins ?: 0, c?.open ?: 0), color = TextDim, fontSize = 12.5.sp)
                    }
                }
            }
        }
        Text(stringResource(R.string.ot_sub) + " " + stringResource(R.string.ot_hourly), color = TextDim, fontSize = 12.5.sp)
        // the period filter: a trade belongs to the day / week / month it was OPENED in (the phone's time zone)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(R.string.ot_p_all, R.string.ot_p_today, R.string.ot_p_week, R.string.ot_p_month).forEachIndexed { k, r ->
                val on = period == k
                Text(stringResource(r), color = if (on) Color(0xFF111111) else TextDim, fontSize = 12.5.sp,
                    fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, maxLines = 1,
                    modifier = Modifier.weight(1f).background(if (on) H2Gold else Color.Transparent, RoundedCornerShape(10.dp))
                        .border(1.dp, if (on) H2Gold else Color(0xFF6B5A22), RoundedCornerShape(10.dp))
                        .clickable(role = Role.Tab) { period = k }.padding(vertical = 7.dp))
            }
        }
        val zone = java.time.ZoneId.systemDefault()
        val today = java.time.LocalDate.now(zone)
        val from: java.time.Instant? = when (period) {
            1 -> today.atStartOfDay(zone).toInstant()
            2 -> today.with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY)).atStartOfDay(zone).toInstant()
            3 -> today.withDayOfMonth(1).atStartOfDay(zone).toInstant()
            else -> null
        }
        val inP = { opened: String -> from == null || (try { !java.time.Instant.parse(opened).isBefore(from) } catch (e: Exception) { false }) }
        val wins = s.wins.filter { it.asset == asset && inP(it.opened) }
        val open = s.open.filter { it.asset == asset && inP(it.opened) }
        val stops = s.stops.filter { it.asset == asset && inP(it.opened) }
        val smAll = s.byAsset[asset] ?: OurTrades.Sum(0, 0, 0, null, 0.0, 0.0, 0.0)
        val sm = if (from == null) smAll else OurTrades.Sum(wins.size + stops.size + open.size, wins.size, open.size, null,
            wins.sumOf { it.pct } + stops.sumOf { it.pct }, 0.0, 0.0, stops.size)
        // owner 2026-12-20: counts only — a circle of won / lost / open, no percentages on this page
        Donut(sm.wins, sm.stopped, sm.open)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box4("${sm.wins}", stringResource(R.string.ot_won), Up, Modifier.weight(1f))
            Box4("${sm.stopped}", stringResource(R.string.ot_lost), Dn, Modifier.weight(1f))
            Box4("${sm.open}", stringResource(R.string.ot_open), WaitGold, Modifier.weight(1f))
        }
        if (from != null && sm.n > 0) {
            val nowPct = open.sumOf { o -> (livePx(o.asset) ?: o.now)?.let { p -> (if (side == 1) o.entry / p - 1 else p / o.entry - 1) * 100 } ?: (o.nowPct ?: 0.0) }
            val pc = { v: Double -> ltr((if (v >= 0) "+" else "−") + String.format(java.util.Locale.US, "%.2f", kotlin.math.abs(v)) + "%") }
            val rb = RoundedCornerShape(12.dp)
            Column(Modifier.fillMaxWidth().background(Color(0xFF14240F), rb).border(1.dp, Color(0xFF2E6B42), rb).padding(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.ot_p_net), color = TextDim, fontSize = 12.sp)
                Text(pc(sm.realized), color = if (sm.realized >= 0) Up else Dn, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                if (open.isNotEmpty()) Text(stringResource(R.string.ot_p_open, open.size, pc(nowPct)), color = TextDim, fontSize = 11.5.sp)
            }
        }
        if (sm.n > 0) Text(stringResource(R.string.ot_net_warn), color = TextDim, fontSize = 12.sp,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth().background(Color(0xFF16140E), RoundedCornerShape(14.dp)).padding(4.dp)) {
            (listOf(stringResource(R.string.ot_tab_won, wins.size), stringResource(R.string.ot_tab_open, open.size)) +
                listOf(stringResource(R.string.ot_tab_stop, stops.size))).forEachIndexed { k, l ->
                val on = tab == k
                Text(l, color = if (on) Color(0xFF111111) else TextDim, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold,
                    textAlign = TextAlign.Center, modifier = Modifier.weight(1f)
                        .background(if (on) H2Gold else Color.Transparent, RoundedCornerShape(10.dp))
                        .clickable(role = Role.Tab) { tab = k }.padding(vertical = 9.dp))
            }
        }
        val box = RoundedCornerShape(14.dp)
        if (tab == 0) {
            if (wins.isEmpty()) Empty(stringResource(R.string.ot_none_won))
            wins.forEach { w ->
                val hrs = hoursBetween(w.opened, w.closed)
                TradeCard(Color(0xFF111A13), Color(0xFF2E6B42), px(w.entry), stringResource(R.string.ot_won), Up,
                    stringResource(if (side == 1) R.string.os_bought_back else R.string.ot_sold_at), px(w.exit), stringResource(R.string.ot_dur), dur(hrs),
                    stringResource(if (side == 1) R.string.os_when else R.string.ot_when, ltr(at(w.opened)), ltr(at(w.closed))) +
                        (if (w.waited) " · " + stringResource(if (side == 1) R.string.os_waited else R.string.ot_waited) else "") +
                        (strengthText(w.strength)?.let { " · $it" } ?: ""), null, if (side == 1) stringResource(R.string.os_sold_at) else null,
                    head(w.opened, if (side == 1) null else w.kind))
            }
        } else if (tab == 2) {
            if (stops.isEmpty()) Empty(stringResource(R.string.ot_none_stop))
            stops.forEach { w ->
                TradeCard(Color(0xFF1E1212), Color(0xFF7A3030), px(w.entry), stringResource(R.string.ot_lost), Dn, stringResource(if (side == 1) R.string.os_bought_back else R.string.ot_exited_at), px(w.exit),
                    stringResource(R.string.ot_dur), dur(hoursBetween(w.opened, w.closed)),
                    stringResource(if (side == 1) R.string.os_when else R.string.ot_when, ltr(at(w.opened)), ltr(at(w.closed))), null,
                    if (side == 1) stringResource(R.string.os_sold_at) else null, head(w.opened, if (side == 1) null else w.kind))
            }
        } else {
            if (open.isEmpty()) Empty(stringResource(R.string.ot_none_open))
            open.forEach { o ->
                val seen = tick   // read so the card refreshes every 5 s
                val nowPx = livePx(o.asset) ?: o.now
                val hrs = hoursBetween(o.opened, java.time.Instant.ofEpochMilli(maxOf(seen, System.currentTimeMillis())).toString()).takeIf { it > 0 } ?: (o.days * 24)
                val extra = if (o.sellIf != null) stringResource(R.string.ot_trailing, px(o.target), px(o.sellIf))
                    else com.goldaiquant.app.TradeDuration.doneBy(o.strength, hrs)?.let { stringResource(R.string.td_open_compare, it) }
                TradeCard(Color(0xFF1D170A), Color(0xFF6B5A22), px(o.entry), stringResource(R.string.ot_open),
                    WaitGold, stringResource(if (side == 1) R.string.os_now_rebuy else R.string.ot_now_target),
                    (nowPx?.let { px(it) } ?: "—") + " · " + px(o.target), stringResource(R.string.ot_since), dur(hrs),
                    stringResource(if (side == 1) R.string.os_sold_when else R.string.ot_bought_at, ltr(at(o.opened))) +
                        (strengthText(o.strength)?.let { " · $it" } ?: ""), if (side == 1) null else extra,
                    if (side == 1) stringResource(R.string.os_sold_at) else null, head(o.opened, if (side == 1) null else o.kind))
            }
        }
        Text(stringResource(if (side == 1) R.string.os_rules else R.string.ot_rules), color = TextDim, fontSize = 12.sp, lineHeight = 18.sp, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth())
    }
}

private fun hoursBetween(a: String, b: String): Double = try {
    (java.time.Instant.parse(b).epochSecond - java.time.Instant.parse(a).epochSecond) / 3600.0
} catch (e: Exception) { 0.0 }

@Composable
private fun dur(h: Double): String {
    val r = androidx.compose.ui.platform.LocalContext.current.resources
    return if (h >= 48) r.getQuantityString(R.plurals.ot_days_n, (h / 24).toInt(), (h / 24).toInt())
           else { val n = Math.round(h).toInt().coerceAtLeast(1); r.getQuantityString(R.plurals.ot_hours_n, n, n) }
}

@Composable
private fun TradeCard(bg: Color, edge: Color, buy: String, pct: String, pctColor: Color, l1: String, v1: String, l2: String,
                      v2: String, foot: String, extra: String?, top: String? = null, head: String? = null) {
    val box = RoundedCornerShape(14.dp)
    Column(Modifier.fillMaxWidth().background(bg, box).border(1.dp, edge, box).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // owner 2026-12-13: the date on top of every card (and which «اشترِ» it was)
        head?.let { Text(it, color = H2Gold, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold) }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(top ?: stringResource(R.string.ot_buy_price), color = TextDim, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Text(pct, color = pctColor, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold)
        }
        Text(buy, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Black)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(l1 to v1, l2 to v2).forEach { (l, v) ->
                Column(Modifier.weight(1f).background(Color(0xFF0B0B0D), RoundedCornerShape(10.dp)).padding(horizontal = 8.dp, vertical = 6.dp)) {
                    Text(l, color = TextDim, fontSize = 11.5.sp)
                    Text(v, color = Color.White, fontSize = 14.5.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
        }
        Text(foot, color = TextDim, fontSize = 11.5.sp, lineHeight = 17.sp)
        extra?.let { Text(it, color = TextDim, fontSize = 12.sp, lineHeight = 18.sp) }
    }
}

@Composable
private fun Donut(won: Int, lost: Int, open: Int) {
    val total = won + lost + open
    Box(Modifier.fillMaxWidth().padding(vertical = 6.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(180.dp)) {
            val w = 22.dp.toPx()
            val st = Stroke(width = w)
            val inset = w / 2
            val arcSize = androidx.compose.ui.geometry.Size(size.width - w, size.height - w)
            val tl = androidx.compose.ui.geometry.Offset(inset, inset)
            drawArc(Color(0xFF26231F), 0f, 360f, false, tl, arcSize, style = st)
            if (total > 0) {
                var start = -90f
                listOf(won to Up, lost to Dn, open to WaitGold).forEach { (n, c) ->
                    val sweep = 360f * n / total
                    if (sweep > 0f) drawArc(c, start, sweep, false, tl, arcSize, style = st)
                    start += sweep
                }
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(ltr("$total"), color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Black)
            Text(stringResource(R.string.ot_total), color = TextDim, fontSize = 13.sp)
        }
    }
}

@Composable
private fun Box4(v: String, l: String, c: Color, m: Modifier) {
    Column(m.background(Card3, RoundedCornerShape(12.dp)).padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(v, color = c, fontSize = 19.sp, fontWeight = FontWeight.Black)
        Text(l, color = TextDim, fontSize = 11.5.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun Empty(t: String) {
    Text(t, color = TextDim, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp))
}
