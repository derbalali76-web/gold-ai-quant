package com.goldaiquant.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.goldaiquant.app.Decision
import com.goldaiquant.app.LocalDecision
import com.goldaiquant.app.NowZones
import com.goldaiquant.app.NowZones.S
import com.goldaiquant.app.R
import com.goldaiquant.app.ZoneMap
import com.goldaiquant.app.ZoneTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val Green = Color(0xFF3CE07A)
private val Red = Color(0xFFFF6B70)

/** «ماذا أفعل الآن؟» in one line — the strip of the home screen and the head of the card say the same (owner 2026-12-30). */
@Composable
internal fun nowText(s: S, f: NowZones.Frame): String = stringResource(when (s) {
    S.BUY -> R.string.nz_buy; S.SELL -> R.string.nz_sell; S.UNDER -> R.string.nz_under; S.OVER -> R.string.nz_over
    S.EVENT -> R.string.wb_event; S.NONE -> R.string.nz_none
    S.WAIT -> if (f.buy != null && f.sell != null) R.string.nz_wait else R.string.nz_wait_one })

private fun tone(s: S) = when (s) { S.BUY -> Green; S.SELL -> Red; else -> H2Gold }

/** A big release within the pause: read again when the calendar changes. */
@Composable
internal fun eventNow(): Boolean {
    val ctx = LocalContext.current; val now = System.currentTimeMillis()
    return remember(now / 60_000L) { com.goldaiquant.app.SimpleAdvice.eventSoon(com.goldaiquant.app.IdeaCtx.calendar(
        ctx.getSharedPreferences("gold_ai_quant", android.content.Context.MODE_PRIVATE))) != null }
}

@Composable
internal fun NowBar(f: NowZones.Frame, asset: String, price: Double?, onClick: () -> Unit) {
    val s = NowZones.state(f, asset, price, eventNow()); val c = tone(s); val shape = RoundedCornerShape(12.dp)
    Row(Modifier.fillMaxWidth().clip(shape).background(c.copy(alpha = 0.10f)).border(1.dp, c.copy(alpha = 0.6f), shape)
        .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.nz_now) + " ", color = Color(0xFFBBBBBB), fontFamily = Cairo, fontSize = 13.sp)
        FitText(nowText(s, f), c, 14.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
    }
}

/** The home map with this frame's two zones as the nearest ones. */
internal fun nowMap(d: Decision, px: Double?, asset: String, f: NowZones.Frame): ZoneMap.Map? {
    val m = zoneMapOf(d, px, asset) ?: return null
    return NowZones.map(m, f, asset, px ?: return m)
}

internal fun sideText(s: NowZones.Side, asset: String): String = zonePlain(ZoneMap.Zone(s.lo, s.hi, null, emptyList(), 1), asset)
private fun distText(asset: String, d: Double, price: Double) = ltr(if (asset == "XAU") String.format(java.util.Locale.US, "%.0f$", maxOf(1.0, d))
    else String.format(java.util.Locale.US, "%.2f%%", d / price * 100))

/** The card: one answer, then the buy and the sell zone of every frame, and what else is drawn at them. */
@Composable
internal fun WhatNowDialog(d: Decision, asset: String, price: Double?, onClose: () -> Unit) {
    val now = System.currentTimeMillis()
    val frames = NowZones.FRAMES.map { NowZones.frame(asset, it, price, now) }
    val s = NowZones.state(frames[0], asset, price, eventNow())
    DialogFrame(stringResource(R.string.h2_ask), onClose) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(com.goldaiquant.app.Assets.nameRes(asset)), color = TextDim, fontSize = 14.sp, modifier = Modifier.weight(1f))
            price?.let { Text(ltr(it.p2()), color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.ExtraBold) }
        }
        val c = tone(s); val shape = RoundedCornerShape(12.dp)
        Text(nowText(s, frames[0]), color = c, fontSize = 18.sp, lineHeight = 25.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().background(c.copy(alpha = 0.12f), shape).border(1.dp, c.copy(alpha = 0.6f), shape).padding(horizontal = 10.dp, vertical = 9.dp))
        // buying at a support while the month still falls is against the bigger trend (owner 2026-12-20)
        if (s == S.BUY) BigDownWarning(asset, false, price)
        // closed at first, so the three frames are seen without scrolling (owner 2026-12-27: «لم انتبه ان القائمة يمكن النزول»)
        frames.forEach { FrameZones(it, asset, price) }
        Text(stringResource(R.string.vw_decide), color = TextDim, fontSize = 12.sp, textAlign = TextAlign.Center, lineHeight = 17.sp,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
    }
}

@Composable
private fun FrameZones(f: NowZones.Frame, asset: String, price: Double?) {
    var more by remember(asset, f.horizon) { mutableStateOf(false) }
    val box = RoundedCornerShape(14.dp)
    Column(Modifier.fillMaxWidth().padding(top = 4.dp).background(Color(0xFF17171B), box).border(1.dp, CardEdge, box).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(horizonName(f.horizon), color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
            val s = NowZones.state(f, asset, price)
            val near = if (price == null) null else NowZones.nearest(f, price)
            val side = when (s) { S.BUY, S.SELL -> stringResource(R.string.nz_here); S.UNDER -> stringResource(R.string.nz_under_s); S.OVER -> stringResource(R.string.nz_over_s)
                else -> near?.let { (b, x) -> stringResource(if (b) R.string.nz_near_b else R.string.nz_near_s, distText(asset, x, price!!)) } }
            side?.let { Text(it, color = if (s == S.BUY || s == S.SELL) tone(s) else TextDim, fontSize = 12.5.sp, maxLines = 1, softWrap = false) }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ZoneBox(f.buy, true, asset, Modifier.weight(1f)); ZoneBox(f.sell, false, asset, Modifier.weight(1f))
        }
        // the record's own exit: 5 % under the buy (owner's rule), hours only
        if (f.horizon == "HOURS") f.buy?.let { Text(stringResource(R.string.nz_exit, ltr(com.goldaiquant.app.Assets.fmtLike(it.level * 0.95, it.level)), ltr("−5%")),
            color = Color(0xFFF5B5B5), fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth()) }
        if (f.buy == null && f.sell == null) return@Column
        if (!more) Text(stringResource(R.string.nz_more) + "  ⌄", color = H2Gold, fontSize = 13.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { more = true }.padding(vertical = 3.dp))
        else ToolsAt(f, asset)
    }
}

@Composable
private fun ZoneBox(s: NowZones.Side?, buy: Boolean, asset: String, modifier: Modifier) {
    val c = if (buy) Green else Red; val shape = RoundedCornerShape(10.dp)
    Column(modifier.background(c.copy(alpha = if (s == null) 0.04f else 0.10f), shape).border(1.dp, c.copy(alpha = if (s == null) 0.25f else 0.7f), shape)
        .padding(horizontal = 4.dp, vertical = 5.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(if (buy) R.string.nz_b else R.string.nz_s), color = c, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
        FitText(s?.let { ltr(sideText(it, asset)) } ?: stringResource(R.string.nz_no_side), if (s == null) TextDim else Color.White, if (s == null) 13.sp else 18.sp,
            fontWeight = FontWeight.ExtraBold, minSize = 9.sp)
    }
}

private class Found(val buy: List<ZoneTools.Tool>, val sell: List<ZoneTools.Tool>)

@Composable
private fun ToolsAt(f: NowZones.Frame, asset: String) {
    val got by produceState<Result<Found>?>(null, asset, f.horizon, f.buy?.level, f.sell?.level) {
        value = withContext(Dispatchers.IO) { runCatching {
            val tf = ZoneTools.candles(f.horizon); val b = LocalDecision.schoolBars(asset, tf)
            Found(f.buy?.let { ZoneTools.at(b, asset, tf, it.lo, it.hi, true) }.orEmpty(), f.sell?.let { ZoneTools.at(b, asset, tf, it.lo, it.hi, false) }.orEmpty()) } }
    }
    val r = got
    if (r == null) { Text("…", color = TextDim, fontSize = 14.sp); return }
    val x = r.getOrNull() ?: run { Text(stringResource(R.string.nz_tools_fail), color = TextDim, fontSize = 12.5.sp); return }
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        if (f.buy != null) Chips(R.string.nz_at_b, x.buy, Green)
        if (f.sell != null) Chips(R.string.nz_at_s, x.sell, Red)
        Text(stringResource(R.string.nz_not_rate), color = TextDim, fontSize = 11.5.sp, lineHeight = 16.sp)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Chips(title: Int, tools: List<ZoneTools.Tool>, c: Color) {
    val ctx = LocalContext.current; var all by remember(tools) { mutableStateOf(false) }
    Text(stringResource(title) + (if (tools.isEmpty()) "" else " " + ltr("(${tools.size})")), color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    if (tools.isEmpty()) { Text(stringResource(R.string.nz_tools_none), color = TextDim, fontSize = 12.5.sp); return }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        val shape = RoundedCornerShape(8.dp)
        for (t in if (all) tools else tools.take(6)) Text(ZoneTools.name(ctx, t), color = TextMain, fontSize = 12.sp, maxLines = 1,
            modifier = Modifier.background(Color(0xFF0B0B0D), shape).border(1.dp, c.copy(alpha = 0.35f), shape).padding(horizontal = 9.dp, vertical = 3.dp))
        if (!all && tools.size > 6) Box(Modifier.clip(shape).clickable(role = Role.Button) { all = true }.padding(horizontal = 9.dp, vertical = 3.dp)) {
            Text(ltr("+${tools.size - 6}"), color = H2Gold, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
    }
}
