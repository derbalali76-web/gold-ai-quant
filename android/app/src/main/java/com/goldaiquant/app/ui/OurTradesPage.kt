package com.goldaiquant.app.ui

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

private fun pc(v: Double) = ltr((if (v > 0) "+" else if (v < 0) "−" else "") +
    String.format(java.util.Locale.US, "%.2f", kotlin.math.abs(v)) + "%")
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OurTradesPage(startAsset: String, onClose: () -> Unit) {
    var st by remember { mutableStateOf<OurTrades.Stats?>(null) }
    var loading by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { st = OurTrades.load(); loading = false }
    var asset by remember { mutableStateOf(startAsset) }
    var tab by remember { mutableStateOf(0) }
    val name = stringResource(Assets.nameRes(asset))
    FullPage(stringResource(R.string.ot_page, name), onClose) {
        val s = st
        if (s == null) {
            Text(stringResource(if (loading) R.string.pf_loading else R.string.pf_error), color = TextDim, fontSize = 14.sp,
                modifier = Modifier.padding(vertical = 24.dp))
            return@FullPage
        }
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Assets.ALL.forEach { a ->
                val on = a == asset
                Text(a, color = if (on) Color.Black else Color.White, fontWeight = FontWeight.Black, fontSize = 14.sp,
                    modifier = Modifier.background(if (on) H2Gold else Color.Transparent, RoundedCornerShape(14.dp))
                        .border(1.5.dp, if (on) H2Gold else Color(0xFF8A7330), RoundedCornerShape(14.dp))
                        .clickable(role = Role.Tab) { asset = a }.padding(horizontal = 14.dp, vertical = 7.dp))
            }
        }
        Text(stringResource(R.string.ot_sub) + " " + stringResource(R.string.ot_hourly), color = TextDim, fontSize = 12.5.sp)
        val sm = s.byAsset[asset] ?: s.total
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box4("${sm.n}", stringResource(R.string.ot_all), Color.White, Modifier.weight(1f))
            Box4("${sm.wins}", stringResource(R.string.ot_won), Up, Modifier.weight(1f))
            Box4("${sm.open}", stringResource(R.string.ot_open), WaitGold, Modifier.weight(1f))
            Box4(sm.winRate?.let { ltr("${Math.round(it * 100)}%") } ?: "—", stringResource(R.string.ot_rate), Color.White, Modifier.weight(1f))
        }
        if (sm.n > 0) {
            val bad = sm.net < 0
            val box = RoundedCornerShape(14.dp)
            Column(Modifier.fillMaxWidth().background(if (bad) Color(0xFF2A1616) else Color(0xFF16301F), box)
                .border(1.dp, if (bad) Color(0xFFE74C3C) else Up, box).padding(horizontal = 12.dp, vertical = 10.dp)) {
                Text(stringResource(R.string.ot_net_line, pc(sm.realized), pc(sm.openNow)), color = Color.White, fontSize = 14.sp,
                    lineHeight = 22.sp)
                Text(stringResource(R.string.ot_net, pc(sm.net)) + (if (bad && sm.wins > 0) " — " + stringResource(R.string.ot_net_warn) else ""),
                    color = if (bad) Dn else Up, fontSize = 14.5.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 22.sp)
            }
        }
        val wins = s.wins.filter { it.asset == asset }
        val open = s.open.filter { it.asset == asset }
        Row(Modifier.fillMaxWidth().background(Color(0xFF16140E), RoundedCornerShape(14.dp)).padding(4.dp)) {
            listOf(stringResource(R.string.ot_tab_won, wins.size), stringResource(R.string.ot_tab_open, open.size)).forEachIndexed { k, l ->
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
                Column(Modifier.fillMaxWidth().background(Card3, box).padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("✓ " + pc(w.pct), color = Up, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                        strengthText(w.strength)?.let { Text(it, color = TextDim, fontSize = 12.5.sp) }
                    }
                    Text(stringResource(R.string.ot_bought, px(w.entry), ltr(at(w.opened))), color = TextMain, fontSize = 13.5.sp)
                    Text(stringResource(R.string.ot_sold, px(w.exit), ltr(at(w.closed))) +
                        (if (w.waited) " — " + stringResource(R.string.ot_waited) else ""), color = TextMain, fontSize = 13.5.sp, lineHeight = 20.sp)
                }
            }
        } else {
            if (open.isEmpty()) Empty(stringResource(R.string.ot_none_open))
            open.forEach { o ->
                Column(Modifier.fillMaxWidth().background(Card3, box).border(1.dp, Color(0xFF6B5A22), box).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val d = o.days
                        Text("⏳ " + (if (d >= 1) stringResource(R.string.ot_open_days, d.toInt())
                                     else stringResource(R.string.ot_open_hours, (d * 24).toInt().coerceAtLeast(1))),
                            color = WaitGold, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                        o.nowPct?.let { Text(pc(it), color = if (it < 0) Dn else Up, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold) }
                    }
                    Text(stringResource(R.string.ot_bought, px(o.entry), ltr(at(o.opened))), color = TextMain, fontSize = 13.5.sp)
                    if (o.sellIf != null)   // 2026-12-10: the target was reached — it waits while the price rises
                        Text(stringResource(R.string.ot_trailing, px(o.target), px(o.sellIf)), color = Up, fontSize = 13.sp,
                            fontWeight = FontWeight.Bold, lineHeight = 19.sp)
                    else Text(stringResource(R.string.ot_wins_at, px(o.target), o.now?.let { px(it) } ?: "—"), color = TextDim, fontSize = 13.sp)
                    com.goldaiquant.app.TradeDuration.doneBy(o.strength, o.days * 24)?.let { p ->
                        Text(stringResource(R.string.td_open_compare, p), color = TextDim, fontSize = 12.5.sp, lineHeight = 18.sp)
                    }
                    strengthText(o.strength)?.let { Text(it, color = TextDim, fontSize = 12.5.sp) }
                }
            }
        }
        Text(stringResource(R.string.ot_rules), color = TextDim, fontSize = 12.sp, lineHeight = 18.sp, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth())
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
