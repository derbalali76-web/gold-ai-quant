package com.goldaiquant.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.goldaiquant.app.Candles
import com.goldaiquant.app.HorizonScenarios
import com.goldaiquant.app.Level
import com.goldaiquant.app.R

private val SUp = Color(0xFF3FBF6E)
private val SDn = Color(0xFFE24B4A)
private val SGold = Color(0xFFE8BE4A)

/** levels-break-0.1 (research/levels_break, pre-registered, 2026-12-20): the measured share of approaches that broke
 *  through and held beyond the level within 12 hours, by asset × side × strength label; only the cells that passed the
 *  out-of-sample check (40 of 42) — the others read «غير مختبرة». */
internal object BreakRates {
    private val T = mapOf(
        "XAU|RES|STRONG" to 46.9,
        "XAU|RES|MEDIUM" to 46.4,
        "XAU|RES|WEAK" to 49.0,
        "XAU|SUP|STRONG" to 44.5,
        "XAU|SUP|MEDIUM" to 45.5,
        "XAU|SUP|WEAK" to 43.1,
        "BTC|RES|STRONG" to 46.9,
        "BTC|RES|MEDIUM" to 45.6,
        "BTC|RES|WEAK" to 45.0,
        "BTC|SUP|STRONG" to 43.4,
        "BTC|SUP|MEDIUM" to 44.7,
        "BTC|SUP|WEAK" to 43.1,
        "ETH|RES|STRONG" to 46.2,
        "ETH|RES|MEDIUM" to 47.0,
        "ETH|RES|WEAK" to 46.3,
        "ETH|SUP|STRONG" to 44.1,
        "ETH|SUP|MEDIUM" to 44.6,
        "SOL|RES|STRONG" to 44.3,
        "SOL|RES|MEDIUM" to 45.1,
        "SOL|RES|WEAK" to 46.5,
        "SOL|SUP|STRONG" to 45.1,
        "SOL|SUP|MEDIUM" to 45.4,
        "SOL|SUP|WEAK" to 43.9,
        "XRP|RES|STRONG" to 44.3,
        "XRP|RES|MEDIUM" to 45.0,
        "XRP|RES|WEAK" to 45.0,
        "XRP|SUP|STRONG" to 46.6,
        "XRP|SUP|MEDIUM" to 45.3,
        "XRP|SUP|WEAK" to 41.6,
        "BNB|RES|STRONG" to 45.7,
        "BNB|RES|MEDIUM" to 45.4,
        "BNB|RES|WEAK" to 46.7,
        "BNB|SUP|STRONG" to 45.8,
        "BNB|SUP|MEDIUM" to 44.8,
        "BNB|SUP|WEAK" to 42.9,
        "DOGE|RES|STRONG" to 42.5,
        "DOGE|RES|MEDIUM" to 43.2,
        "DOGE|SUP|STRONG" to 46.3,
        "DOGE|SUP|MEDIUM" to 44.1,
        "DOGE|SUP|WEAK" to 44.0)
    fun of(asset: String, up: Boolean, label: String): Int? =
        T["$asset|${if (up) "RES" else "SUP"}|$label"]?.let { Math.round(it).toInt() }
}

/** The level's strength label, from the phone engine (STRONG / MEDIUM / WEAK) or the server (its Arabic labels). */
internal fun levelLabel(l: Level): String? = when {
    l.labelAr.contains("STRONG") || l.labelAr.contains("\u0642\u0648\u064a") -> "STRONG"
    l.labelAr.contains("MEDIUM") || l.labelAr.contains("\u0645\u062a\u0648\u0633\u0637") -> "MEDIUM"
    l.labelAr.contains("WEAK") || l.labelAr.contains("\u0636\u0639\u064a\u0641") -> "WEAK"
    else -> null
}

/** owner 2026-12-20 (mockup «نعم»): a tap on a scenario card — the frame's candles with the level to break, the target,
 *  the price and the other side's level; the level's strength and its breakout chance (only when the level model is
 *  validated and calibrated: 1 − its hold probability; otherwise «غير مختبرة» — never an invented figure); one sentence. */
@Composable
internal fun ScenarioSheet(asset: String, up: Boolean, x: H2View, candles: Candles?, price: Double?, onBars: (String) -> Unit, onClose: () -> Unit) {
    val tf = if (x.c.horizon == "HOURS") "H1" else "D1"
    LaunchedEffect(tf) { if (candles == null) onBars(tf) }
    val side = if (up) x.v.up else x.v.down
    val other = if (up) x.v.down else x.v.up
    val col = if (up) SUp else SDn
    DialogFrame(stringResource(if (up) R.string.h2_sc_up else R.string.h2_sc_down) + " · " + horizonName(x.c.horizon), onClose) {
        if (side == null) { Text("—", color = Color.White); return@DialogFrame }
        val levels = x.c.levels
        val lv: Level? = (if (up) levels?.resistances else levels?.supports)?.minByOrNull { kotlin.math.abs(it.price - side.trigger) }
            ?.takeIf { kotlin.math.abs(it.price - side.trigger) <= maxOf(it.zoneHigh - it.zoneLow, side.trigger * 0.002) }
        val n = if (x.c.horizon == "HOURS") 60 else if (x.c.horizon == "WEEK") 30 else 90
        ScenarioChart(candles, n, side.trigger, side.target, price, other?.trigger, up, Modifier.fillMaxWidth().height(200.dp))
        val label = lv?.let { levelLabel(it) }
        val strengthTxt = when (label) {
            "STRONG" -> "●●● " + stringResource(R.string.sc3_strong)
            "MEDIUM" -> "●●○ " + stringResource(R.string.sc3_medium)
            "WEAK" -> "●○○ " + stringResource(R.string.sc3_weak)
            else -> "—"
        }
        val brk = label?.let { BreakRates.of(asset, up, it) }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val rb = RoundedCornerShape(10.dp)
            Column(Modifier.weight(1f).background(Color(0xFF0B0B0D), rb).padding(vertical = 7.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(if (up) R.string.sc3_res_strength else R.string.sc3_sup_strength), color = TextDim, fontSize = 11.sp)
                Text(strengthTxt, color = SGold, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold)
            }
            Column(Modifier.weight(1f).background(col.copy(alpha = 0.12f), rb).border(1.dp, col.copy(alpha = 0.6f), rb).padding(vertical = 7.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(if (up) R.string.sc3_break_up else R.string.sc3_break_down), color = TextDim, fontSize = 11.sp)
                Text(if (brk != null) ltr("$brk%") else stringResource(R.string.sc3_untested), color = col,
                    fontSize = if (brk != null) 18.sp else 13.sp, fontWeight = FontWeight.ExtraBold)
            }
        }
        val close = stringResource(if (x.c.horizon == "HOURS") R.string.sc3_close_hour else R.string.sc3_close_day)
        Text(if (side.target != null) stringResource(if (up) R.string.sc3_text_up else R.string.sc3_text_down, ltr(side.trigger.p2()), close, ltr(side.target.p2()))
             else stringResource(if (up) R.string.sc3_text_up_nt else R.string.sc3_text_down_nt, ltr(side.trigger.p2()), close),
            color = Color.White, fontSize = 14.sp, lineHeight = 22.sp, modifier = Modifier.padding(top = 10.dp))
        Text(stringResource(R.string.vw_decide), color = TextDim, fontSize = 12.sp, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
    }
}

@Composable
private fun ScenarioChart(c: Candles?, n: Int, trigger: Double, target: Double?, price: Double?, other: Double?, up: Boolean, modifier: Modifier) {
    val k = c?.size ?: 0
    val from = maxOf(0, k - n)
    val lo0 = listOfNotNull(trigger, target, price, other) + (if (c != null) c.l.subList(from, k) else emptyList())
    val hi0 = listOfNotNull(trigger, target, price, other) + (if (c != null) c.h.subList(from, k) else emptyList())
    val lo = lo0.min(); val hi = hi0.max(); val span = (hi - lo).takeIf { it > 0 } ?: 1.0
    Canvas(modifier.background(Color(0xFF0E0D0B), RoundedCornerShape(10.dp))) {
        val padT = size.height * 0.06f; val h = size.height * 0.88f; val w = size.width * 0.80f
        fun y(v: Double) = (padT + h * (1 - (v - lo) / span)).toFloat()
        val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
        fun line(v: Double, color: Color, width: Float, dashed: Boolean) =
            drawLine(color, Offset(0f, y(v)), Offset(w, y(v)), strokeWidth = width, pathEffect = if (dashed) dash else null)
        drawRect((if (up) SDn else SUp).copy(alpha = 0.16f), Offset(0f, y(trigger) - 6f), Size(w, 12f))
        line(trigger, if (up) SDn else SUp, 3f, false)
        target?.let { line(it, if (up) SUp else SDn, 2.5f, true) }
        other?.let { line(it, (if (up) SUp else SDn).copy(alpha = 0.55f), 2f, false) }
        price?.let { line(it, SGold, 2f, true) }
        if (c != null && k > from) {
            val m = k - from; val step = w / m
            for (i in 0 until m) {
                val j = from + i; val cx = step * i + step / 2
                val colr = if (c.c[j] >= c.o[j]) SUp else SDn
                drawLine(colr, Offset(cx, y(c.h[j])), Offset(cx, y(c.l[j])), strokeWidth = 2f)
                val top = y(maxOf(c.o[j], c.c[j])); val bot = y(minOf(c.o[j], c.c[j]))
                drawRect(colr, Offset(cx - step * 0.32f, top), Size(step * 0.64f, maxOf(bot - top, 2f)))
            }
        }
        val paint = android.graphics.Paint().apply { textSize = 26f; isAntiAlias = true }
        fun label(v: Double, color: Color) {
            paint.color = android.graphics.Color.argb(255, (color.red * 255).toInt(), (color.green * 255).toInt(), (color.blue * 255).toInt())
            drawContext.canvas.nativeCanvas.drawText(String.format(java.util.Locale.US, "%.2f", v), w + 8f, y(v) + 9f, paint)
        }
        label(trigger, if (up) SDn else SUp); target?.let { label(it, if (up) SUp else SDn) }
        price?.let { label(it, SGold) }; other?.let { label(it, (if (up) SUp else SDn)) }
    }
}
