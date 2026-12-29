package com.goldaiquant.app.ui

import androidx.compose.ui.draw.drawWithContent

import androidx.compose.foundation.layout.BoxWithConstraints

import com.goldaiquant.app.Coord.Act as CAct
import com.goldaiquant.app.Coord.Trend as CTrend
import androidx.compose.material.icons.outlined.Newspaper
import com.goldaiquant.app.Assets
import com.goldaiquant.app.IdeaCtx
import com.goldaiquant.app.NewsAlerts
import com.goldaiquant.app.LocalView
import com.goldaiquant.app.LedgerPlans
import com.goldaiquant.app.CostBasis
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.goldaiquant.app.Candles
import com.goldaiquant.app.Decision
import com.goldaiquant.app.HorizonCard
import com.goldaiquant.app.HorizonScenarios
import com.goldaiquant.app.HorizonModel
import com.goldaiquant.app.Level
import com.goldaiquant.app.LiveLevels
import com.goldaiquant.app.PriceAlert
import com.goldaiquant.app.PriceAlerts
import com.goldaiquant.app.R
import com.goldaiquant.app.SimpleAdvice
import com.goldaiquant.app.UiState
import java.util.Locale

/**
 * Home screen v2 (owner design, 2026-11-26): black, glowing gold cards, one screen without scrolling.
 * Same data and rules as before: the green bar says «الأرجح» only for tested evidence; otherwise it is the trend.
 */

val Cairo = FontFamily(
    Font(R.font.cairo_regular, FontWeight.Normal),
    Font(R.font.cairo_semibold, FontWeight.SemiBold),
    Font(R.font.cairo_bold, FontWeight.Bold),
    Font(R.font.cairo_extrabold, FontWeight.ExtraBold),
    Font(R.font.cairo_black, FontWeight.Black),
)

internal val H2Gold = Color(0xFFF5C542)
internal val H2GoldDeep = Color(0xFFC9982B)
internal val H2Green = Color(0xFF2BD46A)
internal val H2Red = Color(0xFFFF3B3B)
private val PillBrush = Brush.verticalGradient(listOf(Color(0xFFFFE58A), Color(0xFFF2C03C), Color(0xFFD99A1E)))
private val ButtonBrush = Brush.verticalGradient(listOf(Color(0xFFFFF0A8), Color(0xFFF7CD4A), Color(0xFFE3A825), Color(0xFFF2C548)))
private val EdgeBrush = Brush.verticalGradient(listOf(Color(0xFFFFD966), Color(0xFFB8862B)))

/** Black card with a gold edge and a soft gold glow. */
@Composable
internal fun GlowCard(modifier: Modifier = Modifier, shape: Shape = RoundedCornerShape(18.dp), glow: Color = H2Gold,
                      edge: Brush = EdgeBrush, bg: Brush = Brush.verticalGradient(listOf(Color(0xFF0B0B0C), Color(0xFF050505))),
                      onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    val base = modifier.shadow(10.dp, shape, ambientColor = glow, spotColor = glow).background(bg, shape).border(1.5.dp, edge, shape)
    val m = if (onClick != null) base.clip(shape).clickable(role = Role.Button, onClick = onClick) else base
    Box(m) { content() }
}

@Composable
private fun Circle(onClick: () -> Unit, cd: String, dot: Boolean = false, content: @Composable () -> Unit) {
    Box(Modifier.size(40.dp).shadow(6.dp, CircleShape, ambientColor = H2Gold, spotColor = H2Gold)
        .background(Color(0xFF0A0A0A), CircleShape).border(2.dp, EdgeBrush, CircleShape).clip(CircleShape)
        .clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = cd },
        contentAlignment = Alignment.Center) {
        content()
        if (dot) Box(Modifier.align(Alignment.TopEnd).padding(5.dp).size(9.dp).background(Color(0xFFFF3030), CircleShape))
    }
}

@Composable
private fun Bars(modifier: Modifier) = Canvas(modifier) {
    val w = size.width / 3.6f
    listOf(0.45f, 0.72f, 1f).forEachIndexed { i, h ->
        drawRoundRect(H2Gold, Offset(i * w * 1.3f, size.height * (1 - h)), Size(w, size.height * h), CornerRadius(2f))
    }
}

@Composable
internal fun H2Header(s: UiState, onSettings: () -> Unit, onCalendar: () -> Unit) {
    val soon = s.calendar?.events?.any { it.importance >= 3 && it.time.isAfter(java.time.Instant.now()) &&
        it.time.isBefore(java.time.Instant.now().plusSeconds(24 * 3600)) } == true
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        // RTL: the first child sits on the right (bell), the last on the left (settings), as in the design
        Circle(onCalendar, stringResource(R.string.cal_title), dot = soon) {
            // 2026-12-08 (owner): the button opens the market news calendar, so a news icon, not a bell
            androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.Outlined.Newspaper, null,
                tint = H2Gold, modifier = Modifier.size(26.dp))
        }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Bars(Modifier.size(width = 24.dp, height = 22.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.app_name), color = H2Gold, fontFamily = Cairo, fontWeight = FontWeight.Black,
                    fontSize = 24.sp, maxLines = 1, style = androidx.compose.ui.text.TextStyle(
                        shadow = androidx.compose.ui.graphics.Shadow(H2Gold.copy(alpha = 0.6f), blurRadius = 18f)))
            }
        }
        Circle(onSettings, stringResource(R.string.cd_settings)) { Text("⚙", color = H2Gold, fontSize = 22.sp) }
    }
}

internal fun coinRes(a: String): Int = Assets.coin(a)

/** «سعر شرائي» row under «أملك أصلاً» (2026-12-06): result now after fees and the sell target, or an invitation. */
@Composable
internal fun H2CostRow(s: UiState, price: Double?, onClick: () -> Unit) {
    val cost = s.costs[s.asset]
    GlowCard(Modifier.fillMaxWidth(), RoundedCornerShape(16.dp), onClick = onClick) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (cost == null) {
                Text(stringResource(R.string.cost_add), color = H2Gold, fontFamily = Cairo, fontWeight = FontWeight.Bold,
                    fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else {
                Text(stringResource(R.string.cost_short, ltr(Assets.fmt(cost))), color = Color.White, fontFamily = Cairo,
                    fontSize = 12.sp, maxLines = 1, modifier = Modifier.weight(1f))
                if (price != null) {
                    val n = CostBasis.netPct(s.asset, cost, price)
                    Text(ltr(pct2(n)), color = if (n >= 0) H2Green else H2Red, fontFamily = Cairo, fontWeight = FontWeight.Bold,
                        fontSize = 12.sp, maxLines = 1)
                    Spacer(Modifier.width(10.dp))
                }
                Text(stringResource(R.string.cost_target_short, ltr(Assets.fmt(CostBasis.target(s.asset, cost)))), color = H2Gold,
                    fontFamily = Cairo, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
            }
        }
    }
}

@Composable
internal fun H2PositionAndAsset(s: UiState, onPosition: (String) -> Unit, onAsset: () -> Unit) {
    val hold = s.position == "HOLD"
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        GlowCard(Modifier.weight(1f), RoundedCornerShape(26.dp)) {
            Row(Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(false to R.string.sa_cash, true to R.string.sa_hold).forEach { (h, label) ->
                    val on = h == hold
                    Row(Modifier.weight(1f).clip(RoundedCornerShape(22.dp))
                        .background(if (on) PillBrush else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent)))
                        .clickable(role = Role.Button) { onPosition(if (h) "HOLD" else "CASH") }.padding(vertical = 7.dp),
                        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                        FitText(stringResource(label), if (on) Color(0xFF1A1203) else Color.White, 13.sp,
                            fontWeight = if (on) FontWeight.ExtraBold else FontWeight.Bold, modifier = Modifier.weight(1f, fill = false))
                        if (h) {
                            Spacer(Modifier.width(4.dp))
                            Image(painterResource(R.drawable.hi_levels), null, Modifier.size(17.dp))
                        }
                    }
                }
            }
        }
        val cd = stringResource(R.string.cd_asset)
        GlowCard(Modifier.widthIn(min = 128.dp).fillMaxHeight(), RoundedCornerShape(26.dp), onClick = onAsset) {
            Row(Modifier.fillMaxHeight().padding(horizontal = 8.dp).semantics { contentDescription = cd },
                verticalAlignment = Alignment.CenterVertically) {
                Text("⌄", color = H2Gold, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(6.dp))
                Text(ltr(assetPair(s.asset).replace("/", " / ")), color = Color.White, fontFamily = Cairo,
                    fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
                Spacer(Modifier.width(6.dp))
                Image(painterResource(coinRes(s.asset)), null, Modifier.size(28.dp))
            }
        }
    }
}

@Composable
private fun CandleChart(c: Candles?, modifier: Modifier) {
    if (c == null || c.size < 3) { Box(modifier); return }
    val n = minOf(32, c.size)
    val o = c.o.takeLast(n); val h = c.h.takeLast(n); val l = c.l.takeLast(n); val cl = c.c.takeLast(n)
    Canvas(modifier) {
        val lo = l.min(); val hi = h.max(); val span = (hi - lo).takeIf { it > 0 } ?: 1.0
        fun y(v: Double) = (size.height * (1 - (v - lo) / span)).toFloat()
        val step = size.width / n
        for (i in 0 until n) {
            val up = cl[i] >= o[i]
            val col = if (up) H2Green else H2Red
            val x = step * i + step / 2
            drawLine(col, Offset(x, y(h[i])), Offset(x, y(l[i])), strokeWidth = 1.2f)
            val top = y(maxOf(o[i], cl[i])); val bot = y(minOf(o[i], cl[i]))
            drawRect(col, Offset(x - step * 0.32f, top), Size(step * 0.64f, maxOf(2f, bot - top)))
        }
    }
}

@Composable
internal fun H2PriceCard(d: Decision?, s: UiState, modifier: Modifier, onPhoto: () -> Unit = {}, onChart: () -> Unit) {
    val tick = s.live[s.asset]?.takeIf { System.currentTimeMillis() - it.at < 120_000 && d?.marketClosed != true }
    // owner 2026-12-21 «يعرض السعر القديم للحظات ثم ياتي بالسعر الجديد»: a saved analysis from an earlier visit keeps
    // its analysis on screen, but its OLD price is not shown as the price now — «…» until a fresh price arrives
    val oldSaved = s.decisionFromCache && tick == null && d?.marketClosed != true &&
        (d?.quoteTime?.let { java.time.Duration.between(it, java.time.Instant.now()).seconds > 180 } ?: true)
    val price = if (oldSaved) null else shownPx(s, d)
    GlowCard(modifier, onClick = onChart) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            // the chart on the right in RTL (first child), the price on the left
            // owner 2026-12-25 (mockup «نعم»): «حلّل صورة شارت» in the free room under the chart — no extra row
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                CandleChart(s.candles["${s.asset}/H1"], Modifier.fillMaxWidth().height(56.dp))
                ChartPhotoChip(onPhoto)
            }
            Spacer(Modifier.width(10.dp))
            Column(horizontalAlignment = Alignment.Start) {
                Text(ltr(price?.p2() ?: if (oldSaved) "…" else "—"), color = Color.White, fontFamily = Cairo, fontWeight = FontWeight.Black,
                    fontSize = 34.sp, lineHeight = 36.sp, maxLines = 1)
                val cc = s.candles["${s.asset}/H1"]
                // owner 2026-12-21 (screenshots: 3620.61 and 3630.66, both «−23.36»): the change is measured from the SHOWN
                // price — the server's change gives the reference (quote − change), the live price moves it
                val base = d?.quote?.let { q -> d.quoteChange?.let { q - it } }
                val ref = base ?: cc?.takeIf { it.size >= 25 }?.c?.let { it[it.size - 25] }
                val ch = if (ref != null && price != null) price - ref else d?.quoteChange
                val pctV = if (ref != null && ch != null && ref > 0 && price != null) 100 * ch / ref else d?.quoteChangePct
                if (ch != null) {
                    val up = ch >= 0
                    val pct = pctV?.let { " (${if (up) "+" else ""}${String.format(Locale.US, "%.2f", it)}%)" } ?: ""
                    Text(ltr("${if (up) "+" else ""}${Assets.fmtLike(ch, price ?: ch)}$pct ${if (up) "▲" else "▼"}"), color = if (up) H2Green else H2Red,
                        fontFamily = Cairo, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, lineHeight = 17.sp, maxLines = 1)
                }
                // owner 2026-12-24 (mockup «نعم»): an exchange holiday says so, with the reopening; a gold price that has
                // not moved for 30 minutes while the market should be open is «paused», not «مباشر»
                val nowS = System.currentTimeMillis() / 1000
                val hol = if (s.asset == "XAU" && d?.marketClosed == true) com.goldaiquant.app.GoldHours.holidayNear(nowS) else null
                val hm = { ms: Long -> ltr(java.time.format.DateTimeFormatter.ofPattern("HH:mm").format(
                    java.time.Instant.ofEpochMilli(ms).atZone(java.time.ZoneId.systemDefault()))) }
                val paused = s.asset == "XAU" && tick != null && System.currentTimeMillis() - tick.since > com.goldaiquant.app.GoldHours.PAUSE_MS
                if (hol != null) {
                    Text(stringResource(R.string.gh_closed_holiday, stringResource(hol)), color = Color(0xFFCFC7B6), fontFamily = Cairo,
                        fontSize = 10.sp, lineHeight = 12.sp, maxLines = 1)
                    com.goldaiquant.app.GoldHours.reopens(nowS)?.let { r ->
                        val z = java.time.Instant.ofEpochSecond(r).atZone(java.time.ZoneId.systemDefault())
                        val day = z.dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.getDefault())
                        Text(stringResource(R.string.gh_reopens, day + " " + hm(r * 1000)), color = Color(0xFFA3A3A8), fontFamily = Cairo,
                            fontSize = 10.sp, lineHeight = 12.sp, maxLines = 1)
                    }
                } else if (paused) Text(stringResource(R.string.gh_paused, hm(tick!!.since)), color = WaitGold, fontFamily = Cairo,
                    fontSize = 10.sp, lineHeight = 12.sp, maxLines = 1)
                else if (tick != null) Text(stringResource(R.string.live_badge), color = H2Green, fontFamily = Cairo, fontSize = 10.sp,
                    lineHeight = 12.sp)
                else (d?.quoteTime ?: s.receivedAt)?.let { t ->
                    Text(stringResource(if (d?.marketClosed == true) R.string.closed_price_at else R.string.updated_at,
                        ltr(java.time.format.DateTimeFormatter.ofPattern("HH:mm").format(t.atZone(java.time.ZoneId.systemDefault())))),
                        color = if (d?.marketClosed == true) WaitGold else Color(0xFFA3A3A8), fontFamily = Cairo, fontSize = 10.sp,
                        lineHeight = 12.sp, maxLines = 1)
                }
            }
        }
    }
}

@Composable
internal fun H2Tabs(current: String, onSelect: (String) -> Unit) {
    GlowCard(Modifier.fillMaxWidth(), RoundedCornerShape(26.dp)) {
        Row(Modifier.padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            com.goldaiquant.app.HorizonModel.ORDER.forEachIndexed { i, h ->
                val on = h == current
                if (i > 0) Box(Modifier.width(1.dp).height(22.dp).background(Color(0xFF5A4A20)))
                Text(horizonName(h), color = if (on) Color(0xFF1A1203) else Color.White, fontFamily = Cairo,
                    fontWeight = if (on) FontWeight.ExtraBold else FontWeight.SemiBold, fontSize = 17.sp, lineHeight = 20.sp,
                    textAlign = TextAlign.Center, maxLines = 1,
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(22.dp))
                        .background(if (on) PillBrush else Brush.linearGradient(listOf(Color.Transparent, Color.Transparent)))
                        .clickable(role = Role.Tab) { onSelect(h) }.padding(vertical = 5.dp))
            }
        }
    }
}

@Composable
internal fun H2AskButton(onClick: () -> Unit) {
    val label = stringResource(R.string.h2_ask)
    val shape = RoundedCornerShape(40.dp)
    Row(Modifier.fillMaxWidth().shadow(18.dp, shape, ambientColor = Color(0xFFFAC83C), spotColor = Color(0xFFFAC83C))
        .background(ButtonBrush, shape).border(2.dp, Color(0xFFFFE58A), shape).clip(shape)
        .clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label }
        .padding(horizontal = 16.dp, vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(ltr("»"), color = Color(0xFF140E00), fontSize = 28.sp, fontWeight = FontWeight.Black)
        FitText(label, Color(0xFF140E00), 25.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f))
        Box(Modifier.width(1.dp).height(38.dp).background(Color(0x40000000)))
        Spacer(Modifier.width(10.dp))
        Image(painterResource(R.drawable.hi_target), null, Modifier.size(48.dp))
    }
}

@Composable
private fun Arrow(up: Boolean, color: Color, modifier: Modifier) = Canvas(modifier) {
    val w = size.width; val h = size.height
    val pts = if (up) listOf(0f to .9f, .3f to .5f, .45f to .68f, .8f to .18f) else listOf(0f to .1f, .3f to .5f, .45f to .32f, .8f to .82f)
    val p = Path().apply { pts.forEachIndexed { i, (x, y) -> if (i == 0) moveTo(x * w, y * h) else lineTo(x * w, y * h) } }
    drawPath(p, color.copy(alpha = 0.35f), style = Stroke(10f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    drawPath(p, color, style = Stroke(5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    val head = Path().apply {
        if (up) { moveTo(w * .62f, h * .1f); lineTo(w, 0f); lineTo(w * .95f, h * .42f) }
        else { moveTo(w * .62f, h * .9f); lineTo(w, h); lineTo(w * .95f, h * .58f) }
        close()
    }
    drawPath(head, color)
}

/** The live levels and the likely side of the selected card (same rules as the scenario card). */
internal data class H2View(val c: HorizonCard, val v: HorizonScenarios.View, val tested: Boolean)

/** The price the price card shows (owner 2026-12-13: «إذا كسر 3733 ينزل إلى 3731» while the card said 3729.84): a live
 *  tick only while fresh and the market open, else the decision's quote — the scenarios use the same one. */
internal fun shownPx(s: UiState, d: Decision?): Double? =
    s.live[s.asset]?.takeIf { System.currentTimeMillis() - it.at < 120_000 && d?.marketClosed != true }?.price ?: d?.quote

internal fun h2View(c0: HorizonCard, s: UiState, d: Decision): H2View {
    val px = shownPx(s, d)
    val c = c0.copy(levels = LiveLevels.reanchor(c0.levels, px))
    val ev = scenariosOf(c, d, s.asset, px)
    val v = looseLikely(ev, c.trend?.direction)
    return H2View(c, v, ev.likely != HorizonScenarios.Likely.NONE)
}

/** One slim line (owner 2026-11-26: keep the price-lean line, but light): «الاتجاه الحالي (ساعات): ⬆ صعود نحو X».
 *  «السيناريو المرجّح» only with tested evidence. */
@Composable
internal fun H2TrendBar(x: H2View, asset: String? = null, price: Double? = null, hold: Boolean = false,
                        v: com.goldaiquant.app.PlanGate.V? = null, onClick: () -> Unit) {
    // owner 2026-12-11 «نعم»: the strip shows the SAME coordinated plan as «ماذا أفعل؟»
    // owner 2026-12-11 «اريد ان يبقى الشريط لكن لا يخطئ»: the plan strip, with the live-price guards of Coord
    // owner 2026-12-21 (option 1 «الشريط يتبع التبويب»): the coordinated plan is the HOURS plan — on the week and month
    // tabs the strip shows THAT tab's forecast, the same one the scenario glow follows (no «بع الآن» over a glowing ⬆)
    // owner 2026-12-28 («الا ترى تناقض»): the card's verdict comes first — while it says wait, so does the strip
    if (v != null && v.wait) {
        val near = if (v == com.goldaiquant.app.PlanGate.V.NEAR && asset != null && price != null) nearText(asset, hold, price) else null
        WaitBar(v, asset?.let { ceilingOf(it, price) }, near, onClick); return }
    val levelDone = v == com.goldaiquant.app.PlanGate.V.BROKEN || v == com.goldaiquant.app.PlanGate.V.AT
    if (x.c.horizon == "HOURS" && !levelDone) asset?.let { com.goldaiquant.app.Coord.plan(it, hold, System.currentTimeMillis(), price) }
        ?.takeIf { it.act != CAct.NONE || it.ceiling != null }?.let { cp ->
            val fall = hold && cp.act == CAct.HOLD && v == com.goldaiquant.app.PlanGate.V.GO &&
                com.goldaiquant.app.LedgerPlans.current(asset, true, System.currentTimeMillis(), price, "HOURS")?.forecast == "DOWN"
            CoordBar(if (fall) cp.copy(act = CAct.SELL_NOW, short = true) else cp, asset, onClick); return }
    // 2026-12-10 (owner: «الاتجاه الحالي هابط لكن ماذا افعل يقول اشتر الان»; research/trend_vs_near: the nearer-level
    // forecast beat the trend on every frame, 57–63 % vs 54–56 %): the strip shows the SAME forecast as «ماذا أفعل؟».
    val pl0 = asset?.let { com.goldaiquant.app.LedgerPlans.current(it, hold, System.currentTimeMillis(), price, x.c.horizon) }
        ?.takeIf { it.view }
    val pl = pl0?.takeIf { it.forecast != null && it.level != null }
    if (pl != null) { ForecastBar(pl, x.c.horizon, price, onClick); return }
    // audit 2026-12-10: the recorded forecast says «no level near» — the strip says the same (not the old scenario)
    if (pl0 != null) { NoForecastBar(x.c.horizon, !pl0.local && asset != null && com.goldaiquant.app.LedgerPlans.paused(asset),
        asset != null && tooNearOf(asset, x.c.horizon, price, pl0.edge)?.near == true, onClick); return }
    val (word, color, up) = when (x.v.likely) {
        HorizonScenarios.Likely.UP -> Triple(R.string.h2_up, H2Green, true)
        HorizonScenarios.Likely.DOWN -> Triple(R.string.h2_down, H2Red, false)
        HorizonScenarios.Likely.BETWEEN -> Triple(R.string.h2_between, H2Gold, null)
        HorizonScenarios.Likely.NONE -> Triple(R.string.h2_side, H2Gold, null)
    }
    val target = when (x.v.likely) {
        HorizonScenarios.Likely.UP -> x.v.up?.trigger; HorizonScenarios.Likely.DOWN -> x.v.down?.trigger; else -> null
    }
    val shape = RoundedCornerShape(14.dp)
    Row(Modifier.fillMaxWidth().clip(shape).background(color.copy(alpha = 0.10f)).border(1.dp, color.copy(alpha = 0.7f), shape)
        .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(if (x.tested) R.string.h2_likely else R.string.h2_trend) + " (" + horizonName(x.c.horizon) + "):",
            color = Color.White, fontFamily = Cairo, fontWeight = FontWeight.Bold, fontSize = 13.sp, lineHeight = 16.sp, maxLines = 1)
        Spacer(Modifier.width(6.dp))
        Text((if (up == true) "⬆ " else if (up == false) "⬇ " else "") + stringResource(word), color = color,
            fontFamily = Cairo, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, lineHeight = 16.sp, maxLines = 1)
        if (target != null) {
            Spacer(Modifier.width(4.dp))
            Text(stringResource(R.string.h2_toward), color = Color.White, fontFamily = Cairo, fontSize = 13.sp, lineHeight = 16.sp)
            Spacer(Modifier.width(4.dp))
            Text(ltr(target.p2()), color = Color.White, fontFamily = Cairo, fontWeight = FontWeight.Black, fontSize = 16.sp,
                lineHeight = 18.sp, maxLines = 1)
        }
        Spacer(Modifier.weight(1f))
        if (!x.tested && up != null) Text(stringResource(R.string.h2_untested), color = Color(0xFF9A9A9A), fontFamily = Cairo,
            fontSize = 10.sp, lineHeight = 12.sp, maxLines = 1)
    }
}

/** So near the support: «احتفظ — السعر قرب الدعم» or «انتظر 3593 — بقي 4$». */
@Composable
private fun nearText(asset: String, hold: Boolean, price: Double): String? {
    if (hold) return stringResource(R.string.nr_hold)
    val lv = com.goldaiquant.app.LedgerPlans.current(asset, false, System.currentTimeMillis(), price, "HOURS")?.level ?: return null
    return stringResource(R.string.nr_wait, ltr(lv.p2()), leftText(asset, price, lv))
}

/** «4$» for gold, «0.31%» for a coin. */
internal fun leftText(asset: String, price: Double, lv: Double) = ltr(
    if (asset == "XAU") String.format(java.util.Locale.US, "%.0f$", maxOf(1.0, price - lv))
    else String.format(java.util.Locale.US, "%.2f%%", (price - lv) / price * 100))

/** «الخطة: انتظر — السعر في المنتصف»: the strip while the card says wait. */
@Composable
private fun WaitBar(v: com.goldaiquant.app.PlanGate.V, ceiling: Double?, near: String?, onClick: () -> Unit) {
    val txt = near ?: com.goldaiquant.app.PlanGate.text(v)?.let { stringResource(it) } ?: when (v) {
        com.goldaiquant.app.PlanGate.V.STALE -> stringResource(R.string.vw_updating)
        else -> ceiling?.let { stringResource(R.string.co_ceiling, ltr(it.p2())) } ?: stringResource(R.string.vw_wait)
    }
    val shape = RoundedCornerShape(12.dp)
    Row(Modifier.fillMaxWidth().clip(shape).background(H2Gold.copy(alpha = 0.10f)).border(1.dp, H2Gold.copy(alpha = 0.6f), shape)
        .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.co_plan) + " ", color = Color(0xFFBBBBBB), fontFamily = Cairo, fontSize = 13.sp)
        FitText(txt, H2Gold, 14.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun NoForecastBar(horizon: String, paused: Boolean, near: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Row(Modifier.fillMaxWidth().clip(shape).background(H2Gold.copy(alpha = 0.10f)).border(1.dp, H2Gold.copy(alpha = 0.7f), shape)
        .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.h2_forecast) + " (" + horizonName(horizon) + "): " +
            stringResource(if (paused) R.string.vw_paused_short else if (near) R.string.vw_near_bar else R.string.vw_none),
            color = Color.White, fontFamily = Cairo, fontWeight = FontWeight.Bold, fontSize = 13.sp, lineHeight = 16.sp, maxLines = 1)
    }
}

@Composable
private fun ForecastHitBar(up: Boolean, level: Double, horizon: String, onClick: () -> Unit) {
    val shape = RoundedCornerShape(14.dp)
    Row(Modifier.fillMaxWidth().clip(shape).background(H2Gold.copy(alpha = 0.10f)).border(1.dp, H2Gold.copy(alpha = 0.7f), shape)
        .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.h2_forecast) + " (" + horizonName(horizon) + "):", color = Color.White, fontFamily = Cairo,
            fontWeight = FontWeight.Bold, fontSize = 13.sp, lineHeight = 16.sp, maxLines = 1)
        Spacer(Modifier.width(6.dp))
        Text(stringResource(if (up) R.string.h2_hit_up else R.string.h2_hit_down), color = H2Gold, fontFamily = Cairo,
            fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, lineHeight = 16.sp, maxLines = 1)
        Spacer(Modifier.width(4.dp))
        Text(ltr(level.p2()), color = Color.White, fontFamily = Cairo, fontWeight = FontWeight.Black, fontSize = 16.sp,
            lineHeight = 18.sp, maxLines = 1)
    }
}

/** The forecast strip: «التوقّع (شهر): ⬆ صعود نحو X · صحّ 63 من 100» — the same level as «ماذا أفعل؟». */
@Composable
private fun ForecastBar(pl: com.goldaiquant.app.LedgerPlans.Plan, horizon: String, price: Double?, onClick: () -> Unit) {
    val up = pl.forecast == "UP"
    // owner 2026-12-20 («التوقع والسعر متناقضان»: «هبوط نحو 3658.15» with the price at 3656): a forecast whose level was
    // reached (recorded TARGET, or the live price at / past it) says so — «✓ تحقّق» — instead of «نحو» an already passed level
    val lv = pl.level!!
    val hit = pl.finished == "TARGET" || (price != null && (if (up) price >= lv else price <= lv))
    if (hit) { ForecastHitBar(up, lv, horizon, onClick); return }
    val color = if (up) H2Green else H2Red
    val acc = when (horizon) { "WEEK" -> 62; "MONTH" -> 63; else -> 57 }   // research/trend_vs_near, all periods
    val shape = RoundedCornerShape(14.dp)
    Row(Modifier.fillMaxWidth().clip(shape).background(color.copy(alpha = 0.10f)).border(1.dp, color.copy(alpha = 0.7f), shape)
        .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.h2_forecast) + " (" + horizonName(horizon) + "):", color = Color.White, fontFamily = Cairo,
            fontWeight = FontWeight.Bold, fontSize = 13.sp, lineHeight = 16.sp, maxLines = 1)
        Spacer(Modifier.width(6.dp))
        Text((if (up) "⬆ " else "⬇ ") + stringResource(if (up) R.string.h2_up else R.string.h2_down), color = color,
            fontFamily = Cairo, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, lineHeight = 16.sp, maxLines = 1)
        Spacer(Modifier.width(4.dp))
        Text(stringResource(R.string.h2_toward), color = Color.White, fontFamily = Cairo, fontSize = 13.sp, lineHeight = 16.sp)
        Spacer(Modifier.width(4.dp))
        Text(ltr(pl.level!!.p2()), color = Color.White, fontFamily = Cairo, fontWeight = FontWeight.Black, fontSize = 16.sp,
            lineHeight = 18.sp, maxLines = 1)
        Spacer(Modifier.weight(1f))
        // grades-0.1 (owner 2026-12-11): «★ قوي 77%» / «ضعيف» in place of the frame's accuracy
        val g = pl.grade
        Text((if (pl.local) "📱 " else "") + when {
                g == "A" && pl.gradePct != null -> stringResource(R.string.h2_grade_a, pl.gradePct)
                g == "C" -> stringResource(R.string.h2_grade_c)
                else -> stringResource(R.string.h2_forecast_acc, acc) },
            color = when (g) { "A" -> Color(0xFF7EE2A0); "C" -> Color(0xFFF0A8A8); else -> Color(0xFF9A9A9A) }, fontFamily = Cairo,
            fontSize = if (g != null) 12.sp else 10.sp, fontWeight = if (g != null) FontWeight.ExtraBold else FontWeight.Normal,
            lineHeight = 14.sp, maxLines = 1)
    }
}

@Composable
internal fun H2ScenarioPair(x: H2View, modifier: Modifier = Modifier, forecast: String? = null,
                            zm: com.goldaiquant.app.ZoneMap.Map? = null, asset: String = "XAU", onOpen: (Boolean) -> Unit = {}) {
    // owner 2026-12-20 («عندما تكون الخطة نزولا … بطاقة الصعود تزداد توهجا … وهذا عكس»): the card that glows is the one the
    // shown forecast points to (the same as the strip and «ماذا أفعل؟»); the separate scenario estimate only without one
    // owner 2026-12-28 («نعم»): «WAIT» = the card says wait → neither card is lit
    val wait = forecast == "WAIT"
    val lk = when (forecast) { "WAIT" -> HorizonScenarios.Likely.NONE; "UP" -> HorizonScenarios.Likely.UP; "DOWN" -> HorizonScenarios.Likely.DOWN
        else -> if (x.tested) x.v.likely else HorizonScenarios.Likely.NONE }
    val badge = stringResource(if (x.tested) R.string.h2_badge_likely else R.string.h2_badge_trend)
    Row(modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // owner 2026-12-21 (mockup «نعم»): the break and the next target as zones [low – high] from «خريطة المناطق»
        // owner 2026-12-21 (mockup «نعم»): the zone without brackets on the card, the next target as one number (its near edge)
        val up = zm?.upTrigger?.let { zonePlain(it, asset) to zm.upNext?.let { n -> edgeText(n.low, asset) } }
        val down = zm?.downTrigger?.let { zonePlain(it, asset) to zm.downNext?.let { n -> edgeText(n.high, asset) } }
        H2Scenario(true, x.v.up, faint = wait || lk == HorizonScenarios.Likely.DOWN,
            null, Modifier.weight(1f).fillMaxHeight(), up) { onOpen(true) }
        H2Scenario(false, x.v.down, faint = wait || lk == HorizonScenarios.Likely.UP,
            null, Modifier.weight(1f).fillMaxHeight(), down) { onOpen(false) }
    }
}

@Composable
private fun H2Scenario(up: Boolean, side: HorizonScenarios.Side?, faint: Boolean, badge: String?, modifier: Modifier,
                       zone: Pair<String, String?>? = null, onClick: () -> Unit) {
    val color = if (up) H2Green else H2Red
    val bg = Brush.linearGradient(listOf(if (up) Color(0xFF06311A) else Color(0xFF3A0709), Color(0xFF050505)))
    GlowCard(modifier.alpha(if (faint) 0.5f else 1f), RoundedCornerShape(16.dp), glow = color,
        edge = Brush.verticalGradient(listOf(color, color.copy(alpha = 0.6f))), bg = bg, onClick = onClick) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(if (up) R.string.h2_sc_up else R.string.h2_sc_down), color = color, fontFamily = Cairo,
                    fontWeight = FontWeight.ExtraBold, fontSize = 13.sp, lineHeight = 15.sp, maxLines = 1, modifier = Modifier.weight(1f))
                if (badge != null) Text(badge, color = Color.White, fontFamily = Cairo, fontWeight = FontWeight.Bold, fontSize = 10.sp,
                    lineHeight = 12.sp, maxLines = 1, modifier = Modifier.background(color.copy(alpha = 0.75f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 6.dp, vertical = 1.dp))
            }
            if (zone != null) {
                Text(stringResource(if (up) R.string.zm_if_up else R.string.zm_if_down), color = Color(0xFFDADADA), fontFamily = Cairo,
                    fontSize = 11.sp, lineHeight = 13.sp, maxLines = 1)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    FitText(ltr(zone.first), Color.White, 18.sp, Modifier.weight(1f), fontWeight = FontWeight.Black, minSize = 10.sp)
                    Arrow(up, color, Modifier.size(width = 26.dp, height = 18.dp))
                }
                Text(zone.second?.let { stringResource(R.string.zm_next, ltr(it)) } ?: stringResource(R.string.zm_next_none),
                    color = Color(0xFFDADADA), fontFamily = Cairo, fontSize = 11.sp, lineHeight = 13.sp, maxLines = 1)
            } else if (side != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // owner 2026-12-21: the big number is the break level; the target goes under it
                    Text(ltr(side.trigger.p2()), color = Color.White, fontFamily = Cairo,
                        fontWeight = FontWeight.Black, fontSize = 24.sp, lineHeight = 27.sp, maxLines = 1, modifier = Modifier.weight(1f))
                    Arrow(up, color, Modifier.size(width = 34.dp, height = 22.dp))
                }
                // owner 2026-12-15: no level far enough past the trigger = no target, said so
                Text(if (side.target != null) stringResource(if (up) R.string.h2_then_up else R.string.h2_then_down, ltr(side.target.p2()))
                    else stringResource(if (up) R.string.h2_then_up_none else R.string.h2_then_down_none),
                    color = Color(0xFFDADADA), fontFamily = Cairo, fontSize = 11.sp, lineHeight = 13.sp, maxLines = 1)
            } else Text("—", color = Color.White, fontSize = 22.sp)
        }
    }
}

private fun strong(l: Level) = (l.strength ?: 0) >= 70 || l.tests >= 5

@Composable
private fun AreaChart(c: Candles?, modifier: Modifier) {
    if (c == null || c.size < 3) { Box(modifier); return }
    val xs = c.c.takeLast(48)
    Canvas(modifier) {
        val lo = xs.min(); val span = (xs.max() - lo).takeIf { it > 0 } ?: 1.0
        val line = Path(); val fill = Path()
        xs.forEachIndexed { i, v ->
            val x = size.width * i / (xs.size - 1)
            val y = (size.height * 0.08f + size.height * 0.88f * (1 - (v - lo) / span)).toFloat()
            if (i == 0) { line.moveTo(x, y); fill.moveTo(x, size.height); fill.lineTo(x, y) } else { line.lineTo(x, y); fill.lineTo(x, y) }
        }
        fill.lineTo(size.width, size.height); fill.close()
        drawPath(fill, Brush.verticalGradient(listOf(H2Gold.copy(alpha = 0.75f), H2Gold.copy(alpha = 0f))))
        drawPath(line, H2Gold.copy(alpha = 0.35f), style = Stroke(8f, join = StrokeJoin.Round))
        drawPath(line, Color(0xFFFFE07A), style = Stroke(3.5f, join = StrokeJoin.Round))
    }
}

@Composable
private fun LevelChip(l: Level, support: Boolean) {
    val (fg, bg) = when {
        support -> Color(0xFF3CE07A) to Color(0xFF0B3A1C)
        strong(l) -> Color(0xFFFF6B70) to Color(0xFF4A0C10)
        else -> Color(0xFFE5E5E5) to Color(0xFF2A2A2A)
    }
    val label = stringResource(when {
        support && strong(l) -> R.string.h2_sup_strong; support -> R.string.h2_sup
        strong(l) -> R.string.h2_res_strong; else -> R.string.h2_res
    })
    Text(label, color = fg, fontFamily = Cairo, fontWeight = FontWeight.ExtraBold, fontSize = 12.sp, lineHeight = 15.sp,
        textAlign = TextAlign.Center, maxLines = 1,
        modifier = Modifier.width(84.dp).background(bg, RoundedCornerShape(20.dp)).padding(vertical = 2.dp))
}

@Composable
internal fun H2LevelsCard(x: H2View, s: UiState, modifier: Modifier, onOpen: () -> Unit) {
    val lv = x.c.levels
    val rows = buildList {
        lv?.resistances?.getOrNull(0)?.let { add(it to false) }
        lv?.supports?.getOrNull(0)?.let { add(it to true) }
    }
    GlowCard(modifier, onClick = onOpen) {
        Row(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp)) {
            Column(Modifier.weight(1f).fillMaxHeight()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(painterResource(R.drawable.hi_levels), null, Modifier.size(28.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.h2_levels), color = Color.White, fontFamily = Cairo, fontWeight = FontWeight.ExtraBold,
                        fontSize = 16.sp, lineHeight = 19.sp, maxLines = 1)
                }
                AreaChart(s.candles["${s.asset}/H1"], Modifier.fillMaxWidth().weight(1f).padding(top = 4.dp))
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceEvenly) {
                rows.forEach { (l, sup) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(ltr(l.price.p2()), color = Color.White, fontFamily = Cairo, fontWeight = FontWeight.ExtraBold,
                            fontSize = 18.sp, lineHeight = 21.sp, maxLines = 1, modifier = Modifier.weight(1f))
                        LevelChip(l, sup)
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF2A2410)))
                }
                if (rows.isEmpty()) Text("—", color = TextDim)
            }
        }
    }
}

@Composable
private fun BottomTile(icon: Int, title: String, sub: String?, subColor: Color, modifier: Modifier, onClick: () -> Unit) {
    Row(modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(icon), null, Modifier.size(28.dp))
        Spacer(Modifier.width(8.dp))
        Column {
            FitText(title, Color.White, 13.sp, fontWeight = FontWeight.ExtraBold, maxLines = 2)
            if (sub != null) FitText(sub, subColor, 11.sp, fontWeight = FontWeight.Bold, minSize = 8.sp)   // 2026-12-27: the time was cut
        }
    }
}

@Composable
internal fun H2Bottom(s: UiState, radarText: String, journalText: String, onRadar: () -> Unit, onRecord: () -> Unit,
                      onJournal: () -> Unit, onFollow: () -> Unit = {}, onBest: () -> Unit = {}, onMarket: () -> Unit = {},
                      marketSub: String? = null, onSchools: () -> Unit = {}) {
    // owner 2026-12-26 (mockup «نعم»): «مدارس التحليل» first with a gold edge; «سجلنا» is one door to our trades and forecasts
    // 2026-12-02 (owner): «سجل النتائج» without a figure; 2026-12-08: «ماذا لو اتبعت التطبيق؟» beside it, same look, no figure
    // 2026-12-11 (owner mockup «نعم»): «أفضل فرصة شراء» above them
    // owner 2026-12-11: «أفضل فرصة شراء» is a third tile, so «أهم المستويات» keeps its room
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        GlowCard(Modifier.weight(1f).fillMaxHeight().border(1.5.dp, H2Gold, RoundedCornerShape(16.dp))) {
            Box(Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
                BottomTile(R.drawable.hi_levels, stringResource(R.string.sch_title), null, H2Gold, Modifier, onSchools)
            }
        }
        // owner 2026-12-21 (mockup «نعم»): «ماذا يقول السوق؟» in the middle, a little wider, gold edge
        GlowCard(Modifier.weight(1.15f).fillMaxHeight().border(1.5.dp, H2Gold, RoundedCornerShape(16.dp))) {
            Box(Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
                BottomTile(R.drawable.hi_market, stringResource(R.string.mk_title), marketSub, Color(0xFF999999), Modifier, onMarket)
            }
        }
        GlowCard(Modifier.weight(1f).fillMaxHeight()) {
            Box(Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
                BottomTile(R.drawable.hi_record, stringResource(R.string.sch_ours), null, H2Gold, Modifier, onFollow)
            }
        }
    }
}

/** All supports and resistances of the selected horizon around the price, with distance, strength and an alert. */
@Composable
internal fun LevelsSheet(x: H2View, s: UiState, price: Double?, onBell: (PriceAlert) -> Unit, onLevel: (Level, Boolean) -> Unit,
                         onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false,
        securePolicy = SecureDialog.securePolicy)) {
        Box(Modifier.fillMaxSize().background(Color(0xA6000000)).clickable(onClick = onClose), contentAlignment = Alignment.BottomCenter) {
            val shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
            Column(Modifier.fillMaxWidth().shadow(16.dp, shape, ambientColor = H2Gold, spotColor = H2Gold)
                .background(Color(0xFF0A0A0A), shape).border(1.5.dp, EdgeBrush, shape).clickable(enabled = false) {}
                .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp)) {
                Box(Modifier.align(Alignment.CenterHorizontally).size(width = 44.dp, height = 4.dp).background(Color(0xFF555555), RoundedCornerShape(4.dp)))
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(painterResource(R.drawable.hi_levels), null, Modifier.size(28.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.h2_levels_title, horizonName(x.c.horizon)), color = H2Gold, fontFamily = Cairo,
                        fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, modifier = Modifier.weight(1f))
                    Text("✕", color = TextDim, fontSize = 20.sp, modifier = Modifier.clickable(role = Role.Button, onClick = onClose).padding(6.dp))
                }
                Text(stringResource(R.string.h2_levels_hint), color = Color(0xFF9A9A9A), fontFamily = Cairo, fontSize = 12.sp)
                val res = x.c.levels?.resistances.orEmpty().sortedByDescending { it.price }
                val sup = x.c.levels?.supports.orEmpty().sortedByDescending { it.price }
                Text(stringResource(R.string.lv_resistances), color = Color(0xFFFF6B70), fontFamily = Cairo, fontWeight = FontWeight.ExtraBold,
                    fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
                res.forEach { LevelRow(it, false, s, price, onBell, onLevel) }
                Text(stringResource(R.string.h2_now, ltr(price?.p2() ?: "—")), color = H2Gold, fontFamily = Cairo, fontSize = 13.sp,
                    fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp))
                Text(stringResource(R.string.lv_supports), color = Color(0xFF3CE07A), fontFamily = Cairo, fontWeight = FontWeight.ExtraBold,
                    fontSize = 14.sp)
                sup.forEach { LevelRow(it, true, s, price, onBell, onLevel) }
                Text(stringResource(R.string.h2_levels_foot), color = TextDim, fontFamily = Cairo, fontSize = 10.sp,
                    modifier = Modifier.padding(top = 8.dp))
            }
        }
    }
}

@Composable
private fun LevelRow(l: Level, support: Boolean, s: UiState, price: Double?, onBell: (PriceAlert) -> Unit,
                     onLevel: (Level, Boolean) -> Unit) {
    val col = if (support) Color(0xFF3CE07A) else Color(0xFFFF6B70)
    val on = PriceAlerts.isOn(s.priceAlerts, s.asset, l.price)
    val name = stringResource(if (support) R.string.lv_support else R.string.lv_resistance)
    Row(Modifier.fillMaxWidth().clickable { onLevel(l, support) }.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(when {
                support && strong(l) -> R.string.h2_sup_strong; support -> R.string.h2_sup
                strong(l) -> R.string.h2_res_strong; else -> R.string.h2_res
            }), color = col, fontFamily = Cairo, fontWeight = FontWeight.Bold, fontSize = 13.sp, lineHeight = 15.sp)
            val n = ((l.strength?.div(20)) ?: minOf(5, l.tests)).coerceIn(0, 5)
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.padding(top = 2.dp)) {
                repeat(5) { i -> Box(Modifier.size(7.dp).background(if (i < n) col else Color(0xFF333333), RoundedCornerShape(2.dp))) }
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(ltr(l.price.p2()), color = Color.White, fontFamily = Cairo, fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, lineHeight = 19.sp)
            if (price != null && price > 0) {
                val d = (l.price - price) / price * 100
                Text(ltr((if (d >= 0) "+" else "−") + String.format(Locale.US, "%.1f%%", kotlin.math.abs(d))), color = Color(0xFF9A9A9A),
                    fontFamily = Cairo, fontSize = 11.sp, lineHeight = 13.sp)
            }
        }
        Spacer(Modifier.width(10.dp))
        Text("🔔 " + stringResource(if (on) R.string.h2_alert_on else R.string.h2_alert), color = if (on) Color.Black else H2Gold,
            fontFamily = Cairo, fontSize = 11.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.clip(RoundedCornerShape(16.dp)).background(if (on) H2Gold else Color.Transparent)
                .border(1.dp, Color(0xFF8A6A22), RoundedCornerShape(16.dp))
                .clickable(role = Role.Button) { onBell(PriceAlerts.make(s.asset, l.price, price, name + " " + l.price.p2())) }
                .padding(horizontal = 8.dp, vertical = 3.dp))
    }
}

/** One-line notice when hours and week lean opposite ways; tap for the full sentence. */
@Composable
internal fun H2Divergence(text: String?, onClick: () -> Unit) {
    if (text == null) return
    Text("⚠  " + stringResource(R.string.h2_frames_differ), color = Color(0xFFF0B45A), fontFamily = Cairo, fontSize = 12.sp,
        lineHeight = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Color(0xFF1D1708))
            .border(1.dp, Color(0xFF6B5A22), RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 4.dp))
}

/** owner 2026-12-10 «نعم» (suggestion 5): one frame on the home screen, chosen once; the chip opens the chooser. */
internal fun frameColor(h: String): Color = when (h) { "WEEK" -> Color(0xFF5DADE2); "MONTH" -> Color(0xFFBB8FCE); else -> Color(0xFFF3C94E) }

@Composable
internal fun H2FrameChip(current: String, onClick: () -> Unit) {
    val c = frameColor(current)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        Text("⏱ " + horizonName(current) + "  ▾", color = Color(0xFF1A1203), fontFamily = Cairo, fontWeight = FontWeight.ExtraBold,
            fontSize = 16.sp, lineHeight = 20.sp, maxLines = 1,
            modifier = Modifier.clip(RoundedCornerShape(22.dp)).background(c).clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 22.dp, vertical = 5.dp))
    }
}

@Composable
internal fun FrameChooser(current: String, first: Boolean, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    var pick by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(current) }
    androidx.compose.ui.window.Dialog(onDismissRequest = { if (!first) onDismiss() }) {
        val shape = RoundedCornerShape(22.dp)
        Column(Modifier.fillMaxWidth().clip(shape).background(Color(0xFF0D0D0D)).border(1.dp, H2Gold, shape).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.fr_title), color = H2Gold, fontFamily = Cairo, fontWeight = FontWeight.ExtraBold,
                fontSize = 20.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            Text(stringResource(R.string.fr_sub), color = Color(0xFFBBBBBB), fontFamily = Cairo, fontSize = 13.sp,
                textAlign = TextAlign.Center, lineHeight = 19.sp, modifier = Modifier.fillMaxWidth())
            listOf(Triple("HOURS", R.string.fr_hours, 57), Triple("WEEK", R.string.fr_week, 62), Triple("MONTH", R.string.fr_month, 63))
                .forEach { (h, sub, acc) ->
                    val on = pick == h; val c = frameColor(h); val bs = RoundedCornerShape(14.dp)
                    Column(Modifier.fillMaxWidth().clip(bs).background(if (on) c.copy(alpha = 0.12f) else Color.Transparent)
                        .border(if (on) 2.dp else 1.dp, if (on) c else c.copy(alpha = 0.45f), bs)
                        .clickable(role = Role.RadioButton) { pick = h; onPick(h) }.padding(horizontal = 12.dp, vertical = 9.dp)) {
                        Text("⏱ " + horizonName(h), color = c, fontFamily = Cairo, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                        Text(stringResource(sub) + " · " + stringResource(R.string.h2_forecast_acc, acc), color = Color(0xFFBBBBBB),
                            fontFamily = Cairo, fontSize = 12.5.sp)
                    }
                }
            // owner 2026-12-10: a tap applies the frame at once — no «متابعة» button
        }
    }
}


/** owner 2026-12-11 (mockup «نعم»): «📍 السوق الآن» — only facts the app already has: the day's move, a major release
 *  today, a level crossed today, an unusual range, Bitcoin for the other coins. Nothing important: «السوق هادئ». */
@Composable
internal fun H2MarketNow(d: Decision, asset: String, price: Double?, prefs: android.content.SharedPreferences) {
    val p = price ?: d.quote ?: return
    val lines = mutableListOf<String>()
    val pct = d.quoteChangePct
    val ch = d.quoteChange
    val f = { v: Double -> ltr(v.p2()) }
    if (pct != null && kotlin.math.abs(pct) >= 0.3)
        lines += stringResource(if (pct < 0) R.string.mn_down else R.string.mn_up, ltr(String.format(Locale.US, "%.1f%%", kotlin.math.abs(pct))))
    val now = java.time.Instant.now()
    IdeaCtx.calendar(prefs)?.events?.filter { it.importance >= 3 && !it.time.isAfter(now) && it.time.isAfter(now.minusSeconds(12 * 3600)) }
        ?.maxByOrNull { it.time }?.let { e ->
            val nm = (NewsAlerts.kindOf(e.name) ?: if (e.name.contains("CPI")) NewsAlerts.Kind.CPI else null)?.let { stringResource(it.nameRes) } ?: e.name
            lines += stringResource(R.string.mn_news, nm)
        }
    val lv = d.levels
    if (ch != null && lv != null) {
        val open = p - ch
        val crossed = if (ch < 0) lv.supports.filter { it.price in p..open }.minByOrNull { it.price }
                      else lv.resistances.filter { it.price in open..p }.maxByOrNull { it.price }
        val s0 = lv.supports.filter { it.price < p }.maxByOrNull { it.price }
        val r0 = lv.resistances.filter { it.price > p }.minByOrNull { it.price }
        if (crossed != null) lines += stringResource(if (ch < 0) R.string.mn_broke_sup else R.string.mn_broke_res, f(crossed.price)) +
            (if (s0 != null && r0 != null) " — " + stringResource(R.string.mn_between, f(s0.price), f(r0.price)) else "")
        lv.atrH1?.let { a -> val x = kotlin.math.abs(ch) / (a * kotlin.math.sqrt(24.0))
            if (x >= 1.5) lines += stringResource(R.string.mn_vol, ltr(String.format(Locale.US, "×%.1f", x))) }
    }
    if (asset != "BTC" && asset != "XAU") LocalView.decision("BTC")?.quoteChangePct?.takeIf { kotlin.math.abs(it) >= 0.5 }?.let {
        lines += stringResource(if (it < 0) R.string.mn_btc_down else R.string.mn_btc_up, ltr(String.format(Locale.US, "%.1f%%", kotlin.math.abs(it))))
    }
    val shape = RoundedCornerShape(12.dp)
    Column(Modifier.fillMaxWidth().background(Color(0xFF14141A), shape).border(1.dp, Color(0xFF3A3A48), shape)
        .padding(horizontal = 10.dp, vertical = 6.dp)) {

        // owner 2026-12-11: one line, so the levels keep their room
        Text("📍 " + (if (lines.isEmpty()) stringResource(R.string.mn_calm) else lines.first()), color = Color(0xFFE6E6E6), fontFamily = Cairo,
            fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** owner 2026-12-11 (mockup «نعم»): «أفضل فرصة شراء» — the recorded forecasts that expect a fall to a support, ranked by
 *  «الفرصة كاملة» = reach × bounce (the price reaches the support first, then bounces from it). */
@Composable
internal fun BestBuyPage(horizon: String, onPick: (String) -> Unit, onClose: () -> Unit) {
    val now = System.currentTimeMillis()
    data class Row4(val a: String, val lv: Double, val px: Double?, val reach: Double, val bounce: Double, val st: String?)
    val rows = Assets.ALL.mapNotNull { a ->
        val pl = LedgerPlans.current(a, false, now, null, horizon) ?: return@mapNotNull null
        val cp = com.goldaiquant.app.Coord.plan(a, false, now)   // 2026-12-11: the same plan as «ماذا أفعل؟»
        if (cp?.act != com.goldaiquant.app.Coord.Act.BUY_AT || pl.forecast != "DOWN" || pl.level == null || pl.reach == null || pl.bounce == null) null
        else Row4(a, pl.level, LocalView.decision(a)?.quote ?: pl.price, pl.reach, pl.bounce, pl.strength)
    }.sortedByDescending { it.reach * it.bounce }
    val rest = Assets.ALL.filter { a -> rows.none { it.a == a } }
    FullPage(stringResource(R.string.bb_title), onClose) {
        Text(stringResource(R.string.bb_sub), color = Color(0xFFAAAAAA), fontFamily = Cairo, fontSize = 12.5.sp, lineHeight = 19.sp,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        Text("⏱ " + horizonName(horizon), color = frameColor(horizon), fontFamily = Cairo, fontWeight = FontWeight.ExtraBold,
            fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        if (rows.isEmpty()) Text(stringResource(R.string.bb_none), color = Color(0xFFDDDDDD), fontFamily = Cairo, fontSize = 15.sp,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp))
        rows.forEachIndexed { k, r ->
            val top = k == 0
            val full = Math.round(r.reach * r.bounce).toInt()
            val shape = RoundedCornerShape(14.dp)
            Column(Modifier.fillMaxWidth().background(if (top) Color(0xFF0F2416) else Color(0xFF16161A), shape)
                .border(if (top) 2.dp else 1.dp, if (top) Color(0xFF4ADE80) else Color(0xFF333333), shape)
                .clickable(role = Role.Button) { onPick(r.a) }.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${k + 1}. " + stringResource(Assets.nameRes(r.a)), color = Color.White, fontFamily = Cairo,
                        fontWeight = FontWeight.ExtraBold, fontSize = 17.sp, modifier = Modifier.weight(1f))
                    Text(stringResource(R.string.bb_full), color = Color(0xFFAAAAAA), fontFamily = Cairo, fontSize = 12.sp)
                    Spacer(Modifier.width(4.dp))
                    Text("$full%", color = if (top) Color(0xFF7EE2A0) else Color.White, fontFamily = Cairo,
                        fontWeight = FontWeight.Black, fontSize = 18.sp)
                }
                val dist = r.px?.let { px -> " (" + ltr(String.format(Locale.US, "%+.1f%%", (r.lv / px - 1) * 100)) + ")" } ?: ""
                Text(stringResource(R.string.bb_buy_at, ltr(Assets.fmt(r.lv, group = true))) + dist, color = Color.White,
                    fontFamily = Cairo, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    listOf(stringResource(R.string.vw_reach) to "${Math.round(r.reach * 100)}%",
                        stringResource(R.string.vw_bounce) to "${Math.round(r.bounce)}%",
                        stringResource(R.string.bb_level) to (when (r.st) { "STRONG" -> stringResource(R.string.ot_strong)
                            "MEDIUM" -> stringResource(R.string.ot_medium); "WEAK" -> stringResource(R.string.ot_weak); else -> "—" })
                    ).forEach { (l, v) ->
                        Column(Modifier.weight(1f).background(Color(0xFF0B0B0D), RoundedCornerShape(8.dp)).padding(5.dp),
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(l, color = Color(0xFFAAAAAA), fontFamily = Cairo, fontSize = 11.sp)
                            Text(v, color = Color.White, fontFamily = Cairo, fontWeight = FontWeight.ExtraBold, fontSize = 13.5.sp)
                        }
                    }
                }
            }
        }
        if (rest.isNotEmpty()) {
            val names = rest.map { stringResource(Assets.nameRes(it)) }.joinToString(" · ")
            Text(stringResource(R.string.bb_rest, names), color = Color(0xFF999999), fontFamily = Cairo, fontSize = 12.5.sp, lineHeight = 19.sp)
        }
        Text(stringResource(R.string.bb_note), color = Color(0xFF888888), fontFamily = Cairo, fontSize = 11.5.sp, lineHeight = 17.sp,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
}


@Composable
private fun CoordBar(cp: com.goldaiquant.app.Coord.Plan, asset: String, onClick: () -> Unit) {
    val f = { v: Double? -> v?.let { ltr(it.p2()) } ?: "—" }
    val quickBuy = cp.short && (cp.act == CAct.BUY_AT || cp.act == CAct.BUY_NOW)   // owner 2026-12-14: as «ماذا أفعل؟»
    val (txt, col) = when {
        quickBuy && asset !in com.goldaiquant.app.OurTrades.LIVE -> stringResource(R.string.ex_watch) to H2Gold
        else -> when (cp.act) {
        CAct.BUY_AT -> stringResource(R.string.co_buy_at, f(cp.buy)) to H2Gold
        CAct.BUY_NOW -> stringResource(if (cp.short) R.string.co_buy_now_short else R.string.co_buy_now) to H2Green
        CAct.HOLD -> stringResource(R.string.co_hold) + (cp.sell?.let { " · " + stringResource(R.string.co_cell_sell) + " " + f(it) } ?: "") to H2Green
        CAct.SELL_NOW -> stringResource(R.string.co_sell_now) to H2Red
        CAct.NONE -> (cp.ceiling?.let { stringResource(R.string.co_ceiling, f(it)) } ?: "") to H2Gold
    } }
    val shape = RoundedCornerShape(12.dp)
    Row(Modifier.fillMaxWidth().clip(shape).background(col.copy(alpha = 0.10f)).border(1.dp, col.copy(alpha = 0.6f), shape)
        .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.co_plan) + " ", color = Color(0xFFBBBBBB), fontFamily = Cairo, fontSize = 13.sp)
        // owner 2026-12-25 (screenshot): a long plan ran into the tag — it shrinks to fit, with a gap before the tag
        FitText(txt, col, 14.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(if (cp.short) R.string.co_short_tag else R.string.co_with_tag), color = Color(0xFF9A9A9A),
            fontFamily = Cairo, fontSize = 11.sp, maxLines = 1)
    }
}


/** owner 2026-12-21: the scenarios with merged zones and, for a missing target, the next bigger frame's levels. */
internal fun scenariosOf(c: HorizonCard, d: Decision, asset: String?, px: Double?): HorizonScenarios.View {
    val bigger = when (c.horizon) { "HOURS" -> "WEEK"; "WEEK" -> "MONTH"; else -> null }
    val wider = bigger?.let { h -> runCatching { HorizonModel.card(d, h).levels }.getOrNull() }
        ?.let { lv -> (lv.supports + lv.resistances).map { it.price } }.orEmpty()
    return HorizonScenarios.of(c, d.brief.takeIf { LiveLevels.briefConsistent(it, px) }, d.isDemo, asset, px,
        wider = wider, atrH1 = d.levels?.atrH1)
}


/** owner 2026-12-21 (mockup «نعم»): the zones of every frame around the price. */
internal fun zoneMapOf(d: Decision, px: Double?, asset: String): com.goldaiquant.app.ZoneMap.Map? {
    px ?: return null
    val lv = listOf("HOURS", "WEEK", "MONTH").associateWith { h ->
        runCatching { LiveLevels.reanchor(HorizonModel.card(d, h).levels, px) }.getOrNull() }
    val items = com.goldaiquant.app.ZoneMap.items(lv)
    return if (items.isEmpty()) null else com.goldaiquant.app.ZoneMap.build(items, px, com.goldaiquant.app.ZoneMap.unit(asset == "XAU", d.levels?.atrH1, px))
}

/** The home map: with the zone of the hours plan that the strip names. */
internal fun homeMap(d: Decision, px: Double?, asset: String, hold: Boolean, horizon: String): com.goldaiquant.app.ZoneMap.Map? {
    val m = zoneMapOf(d, px, asset) ?: return null
    if (horizon != "HOURS" || px == null) return m
    val pl = com.goldaiquant.app.LedgerPlans.current(asset, hold, System.currentTimeMillis(), px, horizon)?.takeIf { it.view && it.finished == null } ?: return m
    val lv = pl.level ?: return m; val down = pl.forecast == "DOWN"
    if (if (down) px < (pl.zoneLow ?: lv) else px > (pl.zoneHigh ?: lv)) return m      // already through it
    return com.goldaiquant.app.ZoneMap.withPlan(m, pl.zoneLow ?: lv, pl.zoneHigh ?: lv, down, pl.strength, px)
}

/** Prices in the thousands (gold, BTC, ETH) are shown in whole dollars: with cents a zone did not fit its box (owner 2026-12-27). */
internal fun whole(asset: String, v: Double) = asset == "XAU" || v >= 1000

/** «[3,627–3,637]» — in whole dollars (low down, high up), cheaper coins like their price. */
internal fun zoneText(z: com.goldaiquant.app.ZoneMap.Zone, asset: String): String {
    val (a, b) = if (whole(asset, z.mid)) Assets.fmt(kotlin.math.floor(z.low), group = true).substringBefore('.') to
        Assets.fmt(kotlin.math.ceil(z.high), group = true).substringBefore('.')
        else Assets.fmtLike(z.low, z.mid) to Assets.fmtLike(z.high, z.mid)
    return "[$a–$b]"
}

internal fun zoneDist(z: com.goldaiquant.app.ZoneMap.Zone, asset: String, px: Double): String {
    val d = if (z.high < px) z.high - px else z.low - px
    return if (asset == "XAU") (if (d >= 0) "+" else "−") + Math.round(kotlin.math.abs(d)) + "$"
    else (if (d >= 0) "+" else "−") + String.format(java.util.Locale.US, "%.1f", kotlin.math.abs(d) / px * 100) + "%"
}

@Composable
internal fun ZoneLadderCard(zm: com.goldaiquant.app.ZoneMap.Map?, asset: String, px: Double?, modifier: Modifier, onOpen: () -> Unit) {
    GlowCard(modifier, onClick = onOpen) {
        BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 10.dp, vertical = 6.dp)) {
            val n = if (maxHeight < 160.dp) 1 else 2
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(painterResource(R.drawable.hi_levels), null, Modifier.size(20.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.zm_title), color = Color.White, fontFamily = Cairo, fontWeight = FontWeight.ExtraBold,
                        fontSize = 14.sp, lineHeight = 16.sp, maxLines = 1)
                }
                if (zm == null || px == null) { Text("—", color = TextDim); return@Column }
                zm.above.take(n).reversed().forEach { ZoneRow(it, false, it === zm.inside, asset, px) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(7.dp).background(H2Gold, androidx.compose.foundation.shape.CircleShape))
                    Box(Modifier.weight(1f).padding(horizontal = 4.dp).height(1.5.dp).background(H2Gold.copy(alpha = 0.6f)))
                    Text(ltr(px.p2()), color = Color.Black, fontFamily = Cairo, fontWeight = FontWeight.Black, fontSize = 11.sp,
                        lineHeight = 13.sp, modifier = Modifier.background(H2Gold, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp))
                }
                zm.below.take(n).forEach { ZoneRow(it, true, it === zm.inside, asset, px) }
            }
        }
    }
}

/** One line: [low–high] · kind · frames … strength bars · distance. */
@Composable
private fun ZoneRow(z: com.goldaiquant.app.ZoneMap.Zone, support: Boolean, inside: Boolean, asset: String, px: Double) {
    val col = if (support) Color(0xFF3CE07A) else Color(0xFFFF6B70)
    val strong = z.strength >= 3
    val kind = stringResource(when {
        !support && strong -> R.string.h2_res_strong; !support -> R.string.h2_res
        strong -> R.string.h2_sup_strong; else -> R.string.h2_sup
    })
    val shape = RoundedCornerShape(8.dp)
    Row(Modifier.fillMaxWidth().background(col.copy(alpha = if (inside) 0.16f else 0.07f), shape)
        .border(1.dp, col.copy(alpha = if (inside) 0.9f else 0.4f), shape).padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Text(ltr(zoneText(z, asset)), color = Color.White, fontFamily = Cairo, fontWeight = FontWeight.Black, fontSize = 14.sp,
            lineHeight = 17.sp, maxLines = 1, softWrap = false)
        Spacer(Modifier.width(6.dp))
        Text(kind + " · " + z.frames.map { horizonName(it) }.joinToString("+"), color = col, fontFamily = Cairo, fontSize = 10.5.sp,
            lineHeight = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(1.5.dp)) {
            (1..4).forEach { k -> Box(Modifier.size(width = 4.dp, height = 10.dp)
                .background(if (k <= z.strength) col else Color(0xFF3A3A3A), RoundedCornerShape(1.dp))) }
        }
        Spacer(Modifier.width(6.dp))
        Text(if (inside) stringResource(R.string.zm_inside) else ltr(zoneDist(z, asset, px)),
            color = if (inside) H2Gold else Color(0xFFBBBBBB), fontFamily = Cairo, fontSize = 11.sp, lineHeight = 13.sp, maxLines = 1,
            softWrap = false)
    }
}


internal fun zonePlain(z: com.goldaiquant.app.ZoneMap.Zone, asset: String) = zoneText(z, asset).removePrefix("[").removeSuffix("]")

internal fun edgeText(v: Double, asset: String): String =
    if (whole(asset, v)) Assets.fmt(Math.round(v).toDouble(), group = true).substringBefore('.') else Assets.fmtLike(v, v)

/** owner 2026-12-21 (mockup «نعم», «لا تزال مزدحمة»): «أين السعر الآن؟» — the nearest resistance and support zones and
 *  the price between them at its real place, with the distance to each. «كل المناطق» opens the full map. */
@Composable
internal fun PriceBetweenCard(zm: com.goldaiquant.app.ZoneMap.Map?, asset: String, px: Double?, modifier: Modifier, onAll: () -> Unit) {
    GlowCard(modifier, onClick = onAll) {
        Column(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.SpaceEvenly) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.zm_where), color = Color.White, fontFamily = Cairo, fontWeight = FontWeight.ExtraBold,
                    fontSize = 15.sp, lineHeight = 18.sp, maxLines = 1, modifier = Modifier.weight(1f))
                Text(stringResource(R.string.zm_all) + " ‹", color = H2Gold, fontFamily = Cairo, fontSize = 12.sp, maxLines = 1)
            }
            val res = zm?.upTrigger; val sup = zm?.downTrigger
            if (zm == null || px == null || (res == null && sup == null)) { Text("—", color = TextDim); return@Column }
            Row(Modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
                ZoneEnd(res, false, asset, Modifier.weight(0.32f).fillMaxHeight())
                BoxWithConstraints(Modifier.weight(0.36f).fillMaxHeight().background(Color(0xFF18181B))) {
                    // RTL: the resistance is on the right — the marker's place from the right edge
                    val hi = res?.low; val lo = sup?.high
                    val f = if (hi != null && lo != null && hi > lo) ((hi - px) / (hi - lo)).coerceIn(0.05, 0.95) else 0.5
                    Box(Modifier.fillMaxHeight().padding(start = maxWidth * f.toFloat()).width(2.dp).background(H2Gold))   // start = right in RTL
                    Text(ltr(px.p2()), color = Color.Black, fontFamily = Cairo, fontWeight = FontWeight.Black, fontSize = 10.sp,
                        lineHeight = 12.sp, maxLines = 1, softWrap = false,
                        // 2026-12-25: the price tag sits on its line (it stood in the middle whatever the price)
                        modifier = Modifier.align(androidx.compose.ui.BiasAlignment((2 * f - 1).toFloat(), -1f))
                            .background(H2Gold, RoundedCornerShape(5.dp)).padding(horizontal = 4.dp))
                }
                ZoneEnd(sup, true, asset, Modifier.weight(0.32f).fillMaxHeight())
            }
            Row(Modifier.fillMaxWidth()) {
                res?.let { Text(stringResource(R.string.zm_to_res, ltr(zoneDistText(it, asset, px))), color = Color(0xFFFF8A8E),
                    fontFamily = Cairo, fontSize = 12.sp, lineHeight = 14.sp, maxLines = 1, modifier = Modifier.weight(1f)) }
                sup?.let { Text(stringResource(R.string.zm_to_sup, ltr(zoneDistText(it, asset, px))), color = Color(0xFF5DE08F),
                    fontFamily = Cairo, fontSize = 12.sp, lineHeight = 14.sp, maxLines = 1) }
            }
        }
    }
}

@Composable
private fun ZoneEnd(z: com.goldaiquant.app.ZoneMap.Zone?, support: Boolean, asset: String, modifier: Modifier) {
    val col = if (support) Color(0xFF3CE07A) else Color(0xFFFF6B70)
    Column(modifier.background(col.copy(alpha = 0.12f), RoundedCornerShape(10.dp)).border(1.dp, col.copy(alpha = 0.8f), RoundedCornerShape(10.dp))
        .padding(horizontal = 2.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text(stringResource(if (support) R.string.h2_sup else R.string.h2_res), color = col, fontFamily = Cairo, fontSize = 10.5.sp,
            lineHeight = 12.sp, maxLines = 1)
        FitText(z?.let { ltr(zonePlain(it, asset)) } ?: "—", Color.White, 12.sp, fontWeight = FontWeight.Black, minSize = 8.sp)
    }
}

internal fun zoneDistText(z: com.goldaiquant.app.ZoneMap.Zone, asset: String, px: Double): String {
    val d = if (z.high < px) z.high - px else z.low - px
    if (z.low <= px && px <= z.high) return "0"
    return if (asset == "XAU") (if (d >= 0) "+" else "−") + Math.round(kotlin.math.abs(d)) + "$"
    else (if (d >= 0) "+" else "−") + String.format(java.util.Locale.US, "%.1f", kotlin.math.abs(d) / px * 100) + "%"
}

/** «كل المناطق»: the full map — every zone near the price, with brackets, frames, strength and distance. */
@Composable
internal fun ZoneMapDialog(zm: com.goldaiquant.app.ZoneMap.Map?, asset: String, px: Double?, onClose: () -> Unit) {
    DialogFrame(stringResource(R.string.zm_title), onClose) {
        if (zm == null || px == null) { Text("—", color = TextDim); return@DialogFrame }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            zm.above.take(5).reversed().forEach { ZoneRow(it, false, it === zm.inside, asset, px) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(7.dp).background(H2Gold, androidx.compose.foundation.shape.CircleShape))
                Box(Modifier.weight(1f).padding(horizontal = 4.dp).height(1.5.dp).background(H2Gold.copy(alpha = 0.6f)))
                Text(ltr(px.p2()), color = Color.Black, fontFamily = Cairo, fontWeight = FontWeight.Black, fontSize = 11.sp,
                    modifier = Modifier.background(H2Gold, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp))
            }
            zm.below.take(5).forEach { ZoneRow(it, true, it === zm.inside, asset, px) }
            Text(stringResource(R.string.zm_hint), color = Color(0xFF8A8A8A), fontFamily = Cairo, fontSize = 11.sp)
        }
    }
}


/** 2026-12-22 (owner screenshot, French: «J'ai des liquidités», «Que faire maintenant ?», «Prévision/s» cut or broken):
 *  text that shrinks until it fits its lines — never cut, never a word broken in the middle. */
@Composable
internal fun FitText(text: String, color: Color, fontSize: androidx.compose.ui.unit.TextUnit, modifier: Modifier = Modifier,
                     fontWeight: FontWeight? = null, textAlign: TextAlign? = null, maxLines: Int = 1,
                     minSize: androidx.compose.ui.unit.TextUnit = 9.sp) {
    var size by remember(text, fontSize) { mutableStateOf(fontSize) }
    var ready by remember(text, fontSize) { mutableStateOf(false) }
    Text(text, color = color, fontFamily = Cairo, fontWeight = fontWeight, fontSize = size, lineHeight = size * 1.18f,
        maxLines = maxLines, softWrap = maxLines > 1, textAlign = textAlign, overflow = TextOverflow.Clip,
        modifier = modifier.drawWithContent { if (ready) drawContent() },
        onTextLayout = { r ->
            val broken = (0 until r.lineCount - 1).any { k ->
                val e = r.getLineEnd(k, visibleEnd = true)
                e in 1 until text.length && text[e - 1].isLetterOrDigit() && text[e].isLetterOrDigit()
            }
            if ((r.hasVisualOverflow || broken) && size > minSize) size = size * 0.92f else ready = true
        })
}
