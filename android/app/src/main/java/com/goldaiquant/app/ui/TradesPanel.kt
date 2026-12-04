package com.goldaiquant.app.ui

import com.goldaiquant.app.Assets
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.goldaiquant.app.R
import com.goldaiquant.app.Trades
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val TUp = Color(0xFF3FE08A)
private val TDown = Color(0xFFFF7B80)
private fun pc(v: Double) = (if (v > 0) "+" else "") + String.format(java.util.Locale.US, "%.2f", v) + "%"
private fun px(v: Double) = if (v >= 1000) String.format(java.util.Locale.US, "%,.0f", v) else Assets.fmt(v, group = true)
private val FMT = DateTimeFormatter.ofPattern("dd/MM HH:mm").withZone(ZoneId.systemDefault())
private fun at(iso: String) = try { FMT.format(Instant.parse(iso.take(19) + "Z")) } catch (e: Exception) { iso.take(16) }

/** «صفقاتنا»: every buy-then-sell / sell-then-buy idea as a trade with its duration (public ledger). */
@Composable
internal fun TradesPanel() {
    var st by remember { mutableStateOf<Trades.Stats?>(null) }
    var loading by remember { mutableStateOf(true) }
    var showAll by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { st = Trades.load(); loading = false }
    val s = st
    if (s == null) {
        Text(stringResource(if (loading) R.string.pf_loading else R.string.pf_error), color = TextDim, fontSize = 13.sp,
            modifier = Modifier.padding(vertical = 20.dp))
        return
    }
    val names = mapOf("XAU" to stringResource(R.string.asset_gold))
    val hS = stringResource(R.string.tr_h); val mS = stringResource(R.string.tr_m)
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.tr_sub), color = TextDim, fontSize = 13.sp, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth())
        val t = s.total
        Column(Modifier.fillMaxWidth().background(Color(0xFF0F0E0B), RoundedCornerShape(20.dp))
            .border(1.dp, Color(0xFF6B5A22), RoundedCornerShape(20.dp)).padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text(ltr(pc(t.sumPct)), color = if (t.sumPct >= 0) TUp else TDown, fontSize = 32.sp, fontWeight = FontWeight.Black)
            Text(stringResource(R.string.tr_sum_lbl), color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            s.since?.let { Text(stringResource(R.string.pf_since, ltr(at(it))), color = TextDim, fontSize = 12.sp) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            @Composable
            fun tile(v: String, l: Int, m: Modifier) = Column(m.background(Color(0xFF16161B), RoundedCornerShape(14.dp)).padding(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text(v, color = TextMain, fontSize = 17.sp, fontWeight = FontWeight.Black, maxLines = 1)
                Text(stringResource(l), color = TextDim, fontSize = 11.sp, textAlign = TextAlign.Center)
            }
            tile(ltr("${t.n}"), R.string.tr_n, Modifier.weight(1f))
            tile(if (t.n > 0) ltr("${Math.round(100.0 * t.wins / t.n)}%") else "—", R.string.pf_winrate, Modifier.weight(1f))
            tile(if (t.n > 0) ltr(Trades.dur(t.avgMinutes, hS, mS)) else "—", R.string.tr_avg_dur, Modifier.weight(1f))
        }
        if (s.byAsset.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            s.byAsset.forEach { (a, x) ->
                Column(Modifier.weight(1f).background(Color(0xFF0C0C0F), RoundedCornerShape(12.dp))
                    .border(1.dp, Track, RoundedCornerShape(12.dp)).padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(names[a] ?: a, color = TextMain, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text(ltr(pc(x.sumPct)), color = if (x.sumPct >= 0) TUp else TDown, fontSize = 13.sp, fontWeight = FontWeight.Black)
                    Text(ltr("${x.wins}/${x.n}"), color = TextDim, fontSize = 11.sp)
                }
            }
        }
        Text(stringResource(R.string.tr_list), color = TextMain, fontSize = 16.sp, fontWeight = FontWeight.Black)
        Column(Modifier.fillMaxWidth().background(Color(0xFF0C0C0F), RoundedCornerShape(18.dp))
            .border(1.dp, Track, RoundedCornerShape(18.dp)).padding(horizontal = 12.dp, vertical = 6.dp)) {
            if (s.rows.isEmpty()) Text(stringResource(R.string.pf_none), color = TextDim, fontSize = 13.sp,
                modifier = Modifier.padding(vertical = 12.dp))
            (if (showAll) s.rows else s.rows.take(10)).forEachIndexed { i, r ->
                if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF222222)))
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text((names[r.asset] ?: r.asset) + " · " + stringResource(if (r.sellFirst) R.string.tr_sell_first else R.string.tr_buy_first),
                            color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Text(ltr(px(r.entry)) + " → " + ltr(px(r.exit)) + " · " + stringResource(when (r.why) {
                            "TARGET" -> R.string.tr_why_target; "STOP" -> R.string.tr_why_stop; else -> R.string.tr_why_end }),
                            color = TextDim, fontSize = 12.sp)
                        Text(ltr(at(r.entryAt)) + " · ⏱ " + ltr(Trades.dur(r.minutes, hS, mS)), color = TextDim, fontSize = 11.sp)
                    }
                    Text(ltr(pc(r.pct)), color = if (r.pct > 0) TUp else TDown, fontSize = 15.sp, fontWeight = FontWeight.Black)
                }
            }
        }
        if (s.rows.size > 10) Text(stringResource(if (showAll) R.string.rec_show_less else R.string.rec_show_all), color = WaitGold,
            fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().clickable { showAll = !showAll }.padding(vertical = 6.dp))
        Text(stringResource(R.string.tr_rules), color = TextDim, fontSize = 12.sp, lineHeight = 18.sp)
        Text(stringResource(R.string.pf_disclaimer), color = Color(0xFFF0B45A), fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}
