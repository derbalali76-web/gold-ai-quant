package com.goldaiquant.app.ui

import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.goldaiquant.app.Portfolio
import com.goldaiquant.app.ShareCard
import com.goldaiquant.app.R

private val Up = Color(0xFF3FE08A)
private val Down = Color(0xFFFF7B80)

private fun money(v: Double) = "$" + String.format(java.util.Locale.US, "%,.2f", v)
private fun pct(v: Double) = (if (v > 0) "+" else "") + String.format(java.util.Locale.US, "%.2f", v) + "%"

/** «صفقاتنا»: the public virtual account (ledger paper-portfolio-0.1). */
@Composable
internal fun PortfolioPanel() {
    var st by remember { mutableStateOf<Portfolio.Stats?>(null) }
    var loading by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { st = Portfolio.load(); loading = false }
    val s = st
    if (s == null) {
        Text(stringResource(if (loading) R.string.pf_loading else R.string.pf_error), color = TextDim, fontSize = 13.sp,
            modifier = Modifier.padding(vertical = 20.dp))
        return
    }
    val names = mapOf("XAU" to stringResource(R.string.asset_gold), "BTC" to "BTC", "ETH" to "ETH", "SOL" to "SOL")
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.pf_sub), color = TextDim, fontSize = 13.sp, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth())
        Column(Modifier.fillMaxWidth().background(Color(0xFF0F0E0B), RoundedCornerShape(20.dp))
            .border(1.dp, Color(0xFF6B5A22), RoundedCornerShape(20.dp)).padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            Text(ltr(money(s.equity)), color = WaitGold, fontSize = 32.sp, fontWeight = FontWeight.Black)
            Text(ltr(pct(s.returnPct)), color = if (s.returnPct >= 0) Up else Down, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(stringResource(R.string.pf_from, ltr(money(s.start))) + (s.since?.let { " · " + stringResource(R.string.pf_since, ltr(it)) } ?: ""),
                color = TextDim, fontSize = 12.sp)
            if (s.curve.size >= 2) {
                val lo = s.curve.min(); val hi = s.curve.max(); val span = (hi - lo).takeIf { it > 0 } ?: 1.0
                val c = if (s.curve.last() >= s.curve.first()) Up else Down
                Canvas(Modifier.fillMaxWidth().height(60.dp).padding(top = 8.dp)) {
                    val w = size.width / (s.curve.size - 1)
                    for (i in 1 until s.curve.size) drawLine(c,
                        Offset((i - 1) * w, size.height * (1 - ((s.curve[i - 1] - lo) / span).toFloat())),
                        Offset(i * w, size.height * (1 - ((s.curve[i] - lo) / span).toFloat())), strokeWidth = 4f)
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            @Composable
            fun tile(v: String, l: Int, m: Modifier) = Column(m.background(Color(0xFF16161B), RoundedCornerShape(14.dp)).padding(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text(v, color = TextMain, fontSize = 18.sp, fontWeight = FontWeight.Black)
                Text(stringResource(l), color = TextDim, fontSize = 11.sp, textAlign = TextAlign.Center)
            }
            tile(ltr("${s.trades}"), R.string.pf_trades, Modifier.weight(1f))
            tile(if (s.trades > 0) ltr("${Math.round(100.0 * s.wins / s.trades)}%") else "—", R.string.pf_winrate, Modifier.weight(1f))
            tile(ltr(pct(s.maxDd)), R.string.pf_maxdd, Modifier.weight(1f))
        }
        val ctx = androidx.compose.ui.platform.LocalContext.current
        Text("↗ " + stringResource(R.string.share_button), color = Color.Black, fontSize = 15.sp, fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().background(WaitGold, RoundedCornerShape(14.dp))
                .clickable { ShareCard.share(ctx, s) }.padding(vertical = 10.dp))
        Text(stringResource(R.string.pf_by_asset), color = TextMain, fontSize = 16.sp, fontWeight = FontWeight.Black)
        Column(Modifier.fillMaxWidth().background(Color(0xFF0C0C0F), RoundedCornerShape(18.dp))
            .border(1.dp, Track, RoundedCornerShape(18.dp)).padding(horizontal = 12.dp, vertical = 6.dp)) {
            s.assets.forEachIndexed { i, a ->
                if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF222222)))
                Row(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(names[a.asset] ?: a.asset, color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text(if (a.openEntry != null) stringResource(if (a.halfSold) R.string.pf_open_half else R.string.pf_open,
                                ltr(String.format(java.util.Locale.US, "%,.2f", a.openEntry)))
                             else stringResource(R.string.pf_cash), color = TextDim, fontSize = 12.sp)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(ltr(money(a.equity)), color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                        Text(ltr(pct(a.returnPct)) + " · " + stringResource(R.string.pf_n_trades, ltr("${a.trades}")),
                            color = if (a.returnPct >= 0) Up else Down, fontSize = 12.sp)
                    }
                }
            }
        }
        Text(stringResource(R.string.pf_recent), color = TextMain, fontSize = 16.sp, fontWeight = FontWeight.Black)
        Column(Modifier.fillMaxWidth().background(Color(0xFF0C0C0F), RoundedCornerShape(18.dp))
            .border(1.dp, Track, RoundedCornerShape(18.dp)).padding(horizontal = 12.dp, vertical = 6.dp)) {
            if (s.recent.isEmpty()) Text(stringResource(R.string.pf_none), color = TextDim, fontSize = 13.sp,
                modifier = Modifier.padding(vertical = 12.dp))
            s.recent.take(15).forEachIndexed { i, t ->
                if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF222222)))
                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text((names[t.asset] ?: t.asset) + " · " + stringResource(when (t.why) {
                            "STOP" -> R.string.pf_why_stop; "TRAIL" -> R.string.pf_why_trail; else -> R.string.pf_why_target }),
                            color = TextMain, fontSize = 14.sp)
                        Text(ltr(t.opened.take(16).replace('T', ' ')) + " → " + ltr(t.closed.take(16).replace('T', ' ')),
                            color = TextDim, fontSize = 11.sp)
                    }
                    Text(ltr((if (t.pnlUsd > 0) "+" else "") + String.format(java.util.Locale.US, "%.2f", t.pnlUsd) + "$") + "\n" + ltr(pct(t.pnlPct)),
                        color = if (t.pnlUsd > 0) Up else Down, fontSize = 13.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.End)
                }
            }
        }
        Text(stringResource(R.string.pf_rules), color = TextDim, fontSize = 12.sp, lineHeight = 18.sp)
        Text(stringResource(R.string.pf_disclaimer), color = Color(0xFFF0B45A), fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}
