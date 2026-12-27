package com.goldaiquant.app

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Draws a school's chart on any canvas: the landscape screen and the shared picture use the same hand (2026-12-26). */
object SchoolPainter {
    /** The visible window: bars [first] until [first]+[count], prices [lo]..[hi]; [d] = pixels per dp. */
    class Geo(val w: Float, val h: Float, val d: Float, val first: Int, val count: Int, val n: Int, val lo: Double, val hi: Double, val share: Float) {
        val axis = 58 * d; val foot = 16 * d
        val pw = w - axis; val ph = (h - foot) * share
        val step = pw / (count + 5)
        fun x(i: Int) = (i - first + 0.5f) * step
        fun y(p: Double) = (4 * d + (hi - p) / (hi - lo) * (ph - 8 * d)).toFloat()
        val oTop = ph + 6 * d; val oH = h - foot - oTop
        /** Strip [k] of [m]: its top and its height. */
        fun pTop(k: Int, m: Int) = ph + 6 * d + k * ((h - foot - ph) / m)
        fun pH(m: Int) = (h - foot - ph) / m - 8 * d
    }
    fun geo(b: Schools.Bars, draws: List<Schools.Draw>, first: Int, count: Int, w: Float, h: Float, d: Float, osc: Boolean, live: Double?, panels: Int = 0): Geo {
        val a = first.coerceIn(0, b.n - 1); val z = min(b.n - 1, a + count - 1)
        var lo = Double.MAX_VALUE; var hi = -Double.MAX_VALUE
        for (i in a..z) { lo = min(lo, b.l[i]); hi = max(hi, b.h[i]) }
        val s = max(hi - lo, abs(hi) * 1e-6); val l0 = lo; val h0 = hi
        fun take(p: Double) { if (p > l0 - s * 0.22 && p < h0 + s * 0.22) { lo = min(lo, p); hi = max(hi, p) } }
        live?.let { if (z == b.n - 1) take(it) }
        for (q in draws) when (q) { is Schools.Band -> if (q.must) { lo = min(lo, q.lo); hi = max(hi, q.hi) } else { take(q.lo); take(q.hi) }; is Schools.Seg -> if (q.extend && q.p0 == q.p1) take(q.p0)
            is Schools.Candles -> for (i in a..z) { lo = min(lo, q.l[i]); hi = max(hi, q.h[i]) }; else -> {} }
        val pad = (hi - lo) * 0.04
        return Geo(w, h, d, a, count, b.n, lo - pad, hi + pad, if (osc) 0.72f else 1f - min(0.52f, panels * 0.18f))
    }

    val UP = Color.rgb(46, 204, 113); val DOWN = Color.rgb(255, 92, 97)
    private fun tone(t: Schools.Tone) = when (t) { Schools.Tone.UP -> UP; Schools.Tone.DOWN -> DOWN; Schools.Tone.GOLD -> Color.rgb(245, 197, 66)
        Schools.Tone.BLUE -> Color.rgb(63, 167, 255); Schools.Tone.VIOLET -> Color.rgb(181, 140, 255); Schools.Tone.GREY -> Color.rgb(170, 172, 182) }

    fun draw(c: Canvas, g: Geo, b: Schools.Bars, draws: List<Schools.Draw>, osc: Schools.Osc?, live: Double?, picked: Schools.Draw?,
             face: Typeface?, daily: Boolean, panels: List<Indicators.Panel> = emptyList(), ask: String? = null) {
        val d = g.d; val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val a = g.first; val z = min(b.n - 1, g.first + g.count - 1); val right = g.pw
        fun fill(col: Int, al: Int) { p.style = Paint.Style.FILL; p.pathEffect = null; p.color = col; p.alpha = al }
        fun line(col: Int, al: Int, sw: Float, dash: Boolean = false) { p.style = Paint.Style.STROKE; p.color = col; p.alpha = al; p.strokeWidth = sw * d
            p.pathEffect = if (dash) DashPathEffect(floatArrayOf(5 * d, 4 * d), 0f) else null }
        val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face; textSize = 10 * d }
        val taken = ArrayList<RectF>()
        /** Text only where nothing is written yet; false = no room. */
        fun text(s: String, x: Float, y: Float, col: Int, align: Paint.Align, size: Float = 10f, back: Boolean = true): Boolean {
            if (s.isEmpty()) return false
            t.textSize = size * d; t.textAlign = align; val tw = t.measureText(s)
            val l = when (align) { Paint.Align.LEFT -> x; Paint.Align.RIGHT -> x - tw; else -> x - tw / 2 }
            val r = RectF(l - 2 * d, y - size * d, l + tw + 2 * d, y + 3 * d)
            if (taken.any { it.left < r.right && r.left < it.right && it.top < r.bottom && r.top < it.bottom }) return false
            taken += r
            if (back) { fill(Color.rgb(11, 12, 16), 170); c.drawRoundRect(r, 3 * d, 3 * d, p) }
            t.color = col; c.drawText(s, x, y, t); return true
        }
        fun tag(v: Double, col: Int, solid: Boolean) {
            val y = g.y(v); if (y < 6 * d || y > g.ph - 4 * d) return
            val r = RectF(right + 2 * d, y - 7 * d, g.w - 1 * d, y + 7 * d)
            if (taken.any { it.left < r.right && r.left < it.right && it.top < r.bottom && r.top < it.bottom }) return
            taken += r; fill(col, if (solid) 255 else 60); c.drawRoundRect(r, 4 * d, 4 * d, p)
            val s = Assets.fmt(v); t.textAlign = Paint.Align.CENTER; t.textSize = 10 * d
            while (t.measureText(s) > r.right - r.left - 4 * d && t.textSize > 6 * d) t.textSize *= 0.94f
            t.color = if (solid) Color.BLACK else Color.WHITE; c.drawText(s, (r.left + r.right) / 2, y + 3.6f * d, t)
        }
        fill(Color.rgb(11, 12, 16), 255); c.drawRect(0f, 0f, g.w, g.h, p)
        live?.let { tag(it, Color.WHITE, true) }

        // grid
        val grid = 5; for (k in 1 until grid) { val y = 4 * d + (g.ph - 8 * d) * k / grid; line(Color.WHITE, 16, 1f); c.drawLine(0f, y, right, y, p) }
        val fmt = java.time.format.DateTimeFormatter.ofPattern(if (daily) "dd/MM/yy" else "dd/MM HH:mm", java.util.Locale.US)
            .withZone(if (daily) java.time.ZoneOffset.UTC else java.time.ZoneId.systemDefault())
        for (k in 0..3) { val i = a + (z - a) * (2 * k + 1) / 8; text(fmt.format(java.time.Instant.ofEpochSecond(b.t[i])), g.x(i), g.h - 4 * d, Color.rgb(140, 142, 152), Paint.Align.CENTER, 9f, false) }

        c.save(); c.clipRect(0f, 0f, right, g.ph)
        // under the candles: heat, clouds, bands
        for (q in draws) {
            val al = if (picked != null && picked !== q) 0.45f else 1f
            when (q) {
                is Schools.Heat -> for (j in q.w.indices) { val r = q.w[j]; val y1 = g.y(q.lo + q.step * (j + 1)); val y0 = g.y(q.lo + q.step * j)
                    val m = min(1.0, r * 1.3); val e = max(0.0, r - 0.35) / 0.65
                    fill(Color.rgb((30 + 225 * m).toInt(), (20 + 190 * e).toInt(), (90 * (1 - r)).toInt()), ((0.06 + 0.60 * Math.pow(r, 1.6)) * 255 * al).toInt().coerceIn(0, 255))
                    c.drawRect(max(0f, g.x(q.from)), y1, right, y0 + 0.5f, p) }
                is Schools.Cloud -> for (i in a until z) { if (q.a[i].isNaN() || q.b[i].isNaN()) continue
                    val pa = Path().apply { moveTo(g.x(i), g.y(q.a[i])); lineTo(g.x(i + 1), g.y(q.a[i + 1])); lineTo(g.x(i + 1), g.y(q.b[i + 1])); lineTo(g.x(i), g.y(q.b[i])); close() }
                    fill(if (q.a[i] >= q.b[i]) UP else DOWN, (55 * al).toInt()); c.drawPath(pa, p) }
                is Schools.Band -> { val x0 = max(0f, g.x(q.from) - g.step / 2); val col = tone(q.tone); var y1 = g.y(q.hi); var y0 = g.y(q.lo)
                    if (y0 - y1 < 3 * d) { val m = (y0 + y1) / 2; y0 = m + 1.5f * d; y1 = m - 1.5f * d }
                    fill(col, ((if (q === picked) 105 else 52) * al).toInt()); c.drawRect(x0, y1, right, y0, p)
                    line(col, (190 * al).toInt(), 1f, q.dashed); c.drawRect(x0, y1, right, y0, p) }
                else -> {}
            }
        }
        // the candles a drawing was read from
        picked?.bars?.forEach { i -> if (i in a..z) { fill(Color.WHITE, 46); c.drawRect(g.x(i) - g.step / 2, 0f, g.x(i) + g.step / 2, g.ph, p) } }
        // the volume at each price, from the right edge (up to a quarter of the chart)
        for (q in draws) if (q is Schools.Profile) { val m = q.p.w[q.p.poc]; val al = if (picked != null && picked !== q) 0.45f else 1f
            for (j in q.p.w.indices) { val y1 = g.y(q.p.lo + q.p.step * (j + 1)); val y0 = g.y(q.p.lo + q.p.step * j)
                fill(if (j == q.p.poc) Color.rgb(245, 197, 66) else if (j in q.p.x..q.p.y) Color.rgb(63, 167, 255) else Color.rgb(125, 127, 138), ((if (j == q.p.poc) 190 else 95) * al).toInt())
                c.drawRect(right - (right * 0.24f * q.p.w[j] / m).toFloat(), y1 + 0.4f * d, right, max(y1 + 1f, y0 - 0.4f * d), p) } }
        // moments in time
        for (q in draws) if (q is Schools.Time && q.i >= a && g.x(q.i) < right) { val x = g.x(q.i); line(tone(q.tone), if (q.i > z) 255 else 120, if (q.i > z || q === picked) 2f else 1.2f, true); c.drawLine(x, 0f, x, g.ph, p) }
        val bw = max(1f, g.step * 0.68f); val ha = draws.firstOrNull { it is Schools.Candles } as? Schools.Candles
        val co = ha?.o ?: b.o; val ch = ha?.h ?: b.h; val cl = ha?.l ?: b.l; val cc = ha?.c ?: b.c
        for (i in a..z) { val up = cc[i] >= co[i]; val col = if (up) UP else Color.rgb(229, 72, 77); val x = g.x(i)
            line(col, 255, 1f); c.drawLine(x, g.y(ch[i]), x, g.y(cl[i]), p)
            fill(col, 255); val y0 = g.y(max(co[i], cc[i])); val y1 = g.y(min(co[i], cc[i])); c.drawRect(x - bw / 2, y0, x + bw / 2, max(y1, y0 + 1f), p) }
        // the running candle, hollow: from the last close to the live price (the schools read closed candles only)
        if (live != null && z == b.n - 1 && ha == null) { val y0 = g.y(b.c[z]); val y1 = g.y(live); val x = g.x(b.n); line(if (live >= b.c[z]) UP else Color.rgb(229, 72, 77), 255, 1.2f)
            c.drawRect(x - bw / 2, min(y0, y1), x + bw / 2, max(max(y0, y1), min(y0, y1) + 1f), p) }
        // over the candles: curves, lines, marks
        for (q in draws) {
            val al = if (picked != null && picked !== q) 0.4f else 1f; val col = tone(q.tone); val sw = if (q === picked) 3f else 1.7f
            when (q) {
                is Schools.Curve -> { line(col, (235 * al).toInt(), sw); val pa = Path(); var on = false
                    for (i in a..z) { val v = q.y[i]; if (v.isNaN()) { on = false; continue }; if (on) pa.lineTo(g.x(i), g.y(v)) else pa.moveTo(g.x(i), g.y(v)); on = true }
                    c.drawPath(pa, p) }
                is Schools.Seg -> { line(col, (240 * al).toInt(), sw, q.dashed); val x0 = g.x(q.i0); val x1 = g.x(q.i1); val k = if (x1 == x0) 0f else (g.y(q.p1) - g.y(q.p0)) / (x1 - x0)
                    if (q.extend) c.drawLine(x0, g.y(q.p0), right, g.y(q.p0) + k * (right - x0), p) else c.drawLine(x0, g.y(q.p0), x1, g.y(q.p1), p) }
                is Schools.Points -> for (i in a..z) if (!q.y[i].isNaN()) { fill(if (q.side[i] > 0) UP else DOWN, (255 * al).toInt()); c.drawCircle(g.x(i), g.y(q.y[i]), (if (q === picked) 2.3f else 1.6f) * d, p) }
                is Schools.Dot -> if (q.i in a..z) { val y = if (q.above) g.y(b.h[q.i]) - 7 * d else g.y(b.l[q.i]) + 7 * d; fill(col, (255 * al).toInt()); val r = (if (q === picked) 5.5f else 4f) * d; val s = if (q.above) 1 else -1
                    if (q.tone == Schools.Tone.GREY) c.drawCircle(g.x(q.i), y, r * 0.8f, p)
                    else c.drawPath(Path().apply { moveTo(g.x(q.i) - r, y - s * r * 0.7f); lineTo(g.x(q.i) + r, y - s * r * 0.7f); lineTo(g.x(q.i), y + s * r * 0.8f); close() }, p) }
                else -> {}
            }
        }
        live?.let { line(Color.WHITE, 170, 1f, true); c.drawLine(0f, g.y(it), right, g.y(it), p) }
        c.restore()

        // names and prices of the drawings, each only where there is room
        for (q in draws) { val col = tone(q.tone)
            when (q) {
                is Schools.Band -> { if (q.hi > g.lo && q.lo < g.hi) { val y = (g.y(q.lo) + g.y(q.hi)) / 2; if (y in 0f..g.ph) text(q.label, right - 4 * d, y + 3.5f * d, col, Paint.Align.RIGHT) ; tag(q.hi, col, false); tag(q.lo, col, false) } }
                is Schools.Seg -> if (q.extend) { val x0 = g.x(q.i0); val x1 = g.x(q.i1); val k = if (x1 == x0) 0f else (g.y(q.p1) - g.y(q.p0)) / (x1 - x0); val y = g.y(q.p0) + k * (right - x0)
                        if (y in 0f..g.ph) { text(q.label, right - 4 * d, y - 3 * d, col, Paint.Align.RIGHT); if (q.p0 == q.p1) tag(q.p0, col, false) } }
                    else if (q.label.isNotEmpty()) { val mid = q.label.length > 1; val i = if (mid) (q.i0 + q.i1) / 2 else q.i1; val y = g.y(q.p1)
                        if (i in a..z) { val down = !mid && q.p1 < q.p0; text(q.label, g.x(i), if (down) y + 13 * d else y - 5 * d, col, Paint.Align.CENTER, 11f) }
                        if (q.start.isNotEmpty() && q.i0 in a..z) text(q.start, g.x(q.i0), if (q.p0 < q.p1) g.y(q.p0) + 13 * d else g.y(q.p0) - 5 * d, col, Paint.Align.CENTER, 11f) }
                is Schools.Curve -> if (!q.y[z].isNaN()) tag(q.y[z], col, false)
                is Schools.Dot -> if (q.label.length > 1 && q.i in a..z) text(q.label, g.x(q.i), if (q.above) g.y(b.h[q.i]) - 15 * d else g.y(b.l[q.i]) + 23 * d, col, Paint.Align.CENTER, 10f)
                is Schools.Time -> if (q.i in a..z && q.label.isNotEmpty()) text(q.label, g.x(q.i), 12 * d, col, Paint.Align.CENTER)
                is Schools.Points -> if (!q.y[z].isNaN()) tag(q.y[z], if (q.side[z] > 0) UP else DOWN, false)
                else -> {}
            }
        }
        var lx = 6 * d
        for (q in draws) if (q is Schools.Curve && q.label.isNotEmpty()) { t.textSize = 10 * d; val tw = t.measureText(q.label); if (text(q.label, lx, 13 * d, tone(q.tone), Paint.Align.LEFT)) lx += tw + 10 * d }
        for (k in 0..grid) tagFree(g.lo + (g.hi - g.lo) * k / grid, g, taken, c, t, d)

        // the indicators' own strips
        for ((k, q) in panels.withIndex()) {
            val top = g.pTop(k, panels.size); val ht = g.pH(panels.size); val (l0, h0) = range(q, a, z); fun y(v: Double) = (top + ht * (1 - (v - l0) / (h0 - l0))).toFloat()
            line(Color.WHITE, 45, 1f); c.drawLine(0f, top - 3 * d, g.w, top - 3 * d, p)
            c.save(); c.clipRect(0f, top, right, top + ht)
            for (v in q.guides + if (q.zero) listOf(0.0) else emptyList()) { line(Color.WHITE, 70, 1f, true); c.drawLine(0f, y(v), right, y(v), p) }
            q.hist?.let { h -> for (i in a..z) if (!h[i].isNaN()) { val y0 = y(0.0); val y1 = y(h[i]); fill(if (h[i] > 0) UP else DOWN, 110); c.drawRect(g.x(i) - bw / 2, min(y0, y1), g.x(i) + bw / 2, max(y0, y1), p) } }
            for (l in q.lines) { line(tone(l.tone), 245, if (l === picked) 2.8f else 1.5f); val pa = Path(); var on = false
                for (i in a..z) { val v = l.y[i]; if (v.isNaN()) { on = false; continue }; if (on) pa.lineTo(g.x(i), y(v)) else pa.moveTo(g.x(i), y(v)); on = true }
                c.drawPath(pa, p) }
            c.restore()
            t.textAlign = Paint.Align.CENTER; t.textSize = 8.5f * d; t.color = Color.rgb(170, 172, 182)
            for (v in q.guides) c.drawText(v.toInt().toString(), right + g.axis / 2, y(v) + 3 * d, t)
            var x = 6 * d
            if (q.name.isNotEmpty()) { t.textSize = 9 * d; text(q.name, x, top + 9 * d, tone(Schools.Tone.GOLD), Paint.Align.LEFT, 9f) }
            for (l in q.lines) if (l.label.isNotEmpty()) { t.textSize = 9 * d; val tw = t.measureText(l.label); text(l.label, x, top + 9 * d, tone(l.tone), Paint.Align.LEFT, 9f); x += tw + 9 * d }
        }
        // RSI and the MACD histogram
        if (osc != null) {
            val top = g.oTop; val oh = g.oH; fun y(v: Double) = top + oh * (1 - (v / 100).toFloat())
            line(Color.WHITE, 40, 1f); c.drawLine(0f, top - 3 * d, g.w, top - 3 * d, p)
            c.save(); c.clipRect(0f, top, right, top + oh)
            var m = 0.0; for (i in a..z) if (!osc.hist[i].isNaN()) m = max(m, abs(osc.hist[i]))
            if (m > 0) for (i in a..z) { val v = osc.hist[i]; if (v.isNaN()) continue; val y0 = y(50.0); val yy = y0 - (v / m).toFloat() * oh * 0.42f
                fill(if (v > 0) UP else DOWN, 95); c.drawRect(g.x(i) - bw / 2, min(y0, yy), g.x(i) + bw / 2, max(y0, yy), p) }
            for (v in listOf(30.0, 50.0, 70.0)) { line(Color.WHITE, if (v == 50.0) 40 else 75, 1f, true); c.drawLine(0f, y(v), right, y(v), p) }
            line(Color.rgb(245, 197, 66), 255, 1.6f); val pa = Path(); var on = false
            for (i in a..z) { val v = osc.rsi[i]; if (v.isNaN()) { on = false; continue }; if (on) pa.lineTo(g.x(i), y(v)) else pa.moveTo(g.x(i), y(v)); on = true }
            c.drawPath(pa, p); c.restore()
            t.textAlign = Paint.Align.CENTER; t.textSize = 9 * d; t.color = Color.rgb(170, 172, 182)
            for (v in listOf(30.0, 70.0)) c.drawText(v.toInt().toString(), right + g.axis / 2, y(v) + 3 * d, t)
            text("RSI · MACD", 6 * d, top + 10 * d, Color.rgb(245, 197, 66), Paint.Align.LEFT, 9f)
        }
        if (ask != null) drawMarks(c, g, b, draws, panels, picked, ask, face)
    }
    /** Where each drawing shows its small question mark (one per explanation), apart from each other and from the names. */
    private fun marks(g: Geo, b: Schools.Bars, draws: List<Schools.Draw>, panels: List<Indicators.Panel>): List<Triple<Schools.Draw, Float, Float>> {
        val d = g.d; val out = ArrayList<Triple<Schools.Draw, Float, Float>>(); val z = min(b.n - 1, g.first + g.count - 1)
        fun put(q: Schools.Draw, at: List<Pair<Float, Float>>, top: Float, bottom: Float) {
            if (out.any { it.first.why === q.why }) return
            at.firstOrNull { (x, y) -> x >= 9 * d && x <= g.pw - 44 * d && y >= top && y <= bottom && out.none { hypot(it.second - x, it.third - y) < 18 * d } }?.let { out += Triple(q, it.first, it.second) }
        }
        fun bar(x: Float) = (x / g.step - 0.5f + g.first).let { Math.round(it) }.coerceIn(g.first, z)
        // only the last mark of a row of candle patterns, or the chart would be full of them
        val last = draws.lastOrNull { it is Schools.Dot }; val named = draws.any { it is Schools.Dot && it.label.length > 1 }
        for (q in draws) { val at: List<Pair<Float, Float>> = when (q) {
                is Schools.Dot -> if (q !== last || q.i !in g.first..z) emptyList() else { val far = if (named) 36 * d else 22 * d; val y = if (q.above) g.y(b.h[q.i]) - far else g.y(b.l[q.i]) + far; listOf(g.x(q.i) to y, g.x(q.i) - 16 * d to y) }
                is Schools.Band -> { val x = max(0f, g.x(q.from)) + 12 * d; (0..8).map { x + it * 20 * d to (g.y(q.lo) + g.y(q.hi)) / 2 } }
                is Schools.Seg -> { val x0 = g.x(q.i0); val x1 = g.x(q.i1); val k = if (x1 == x0) 0f else (g.y(q.p1) - g.y(q.p0)) / (x1 - x0)
                    if (q.extend) { val x = max(0f, x0) + 12 * d; (0..9).map { x + it * 20 * d }.map { it to g.y(q.p0) + k * (it - x0) } } else listOf(0.5f, 0.35f, 0.65f).map { x0 + (x1 - x0) * it }.map { it to g.y(q.p0) + k * (it - x0) } }
                is Schools.Curve -> listOf(0.10f, 0.22f, 0.34f, 0.46f, 0.58f, 0.70f, 0.82f).map { bar(it * g.pw) }.filter { !q.y[it].isNaN() }.map { g.x(it) to g.y(q.y[it]) }
                is Schools.Points -> listOf(0.16f, 0.28f, 0.52f, 0.76f).map { bar(it * g.pw) }.filter { !q.y[it].isNaN() }.map { g.x(it) to g.y(q.y[it]) }
                is Schools.Cloud -> listOf(0.88f, 0.76f, 0.64f, 0.4f).map { bar(it * g.pw) }.filter { !q.a[it].isNaN() }.map { g.x(it) to (g.y(q.a[it]) + g.y(q.b[it])) / 2 }
                is Schools.Heat, is Schools.Candles -> listOf(12 * d to 14 * d)
                is Schools.Time -> if (g.x(q.i) in 0f..g.pw - 44 * d) listOf(g.x(q.i) to g.ph - 14 * d) else emptyList()
                is Schools.Profile -> listOf(g.pw - 50 * d to g.y(q.p.pc) - 16 * d, g.pw - 50 * d to g.y(q.p.pc) + 16 * d) }
            put(q, at, if (q is Schools.Heat || q is Schools.Candles) 0f else if (draws.any { it is Schools.Curve && it.label.isNotEmpty() }) 24 * d else 7 * d, g.ph - 8 * d) }
        for ((k, q) in panels.withIndex()) { val t = g.pTop(k, panels.size); val h = g.pH(panels.size); val (l0, h0) = range(q, g.first, z)
            q.own?.let { put(it, listOf(0.3f * g.pw to t + 8 * d), t, t + h) }
            for (l in q.lines) put(l, listOf(0.30f, 0.42f, 0.54f, 0.66f, 0.78f).map { bar(it * g.pw) }.filter { !l.y[it].isNaN() }
                .map { g.x(it) to (t + h * (1 - (l.y[it] - l0) / (h0 - l0))).toFloat().coerceIn(t + 6 * d, max(t + 6 * d, t + h - 6 * d)) }, t, t + h) }
        return out
    }

    private fun tagFree(v: Double, g: Geo, taken: MutableList<RectF>, c: Canvas, t: Paint, d: Float) {
        val y = g.y(v); if (y < 6 * d || y > g.ph - 4 * d) return; val r = RectF(g.pw + 2 * d, y - 7 * d, g.w, y + 7 * d)
        if (taken.any { it.left < r.right && r.left < it.right && it.top < r.bottom && r.top < it.bottom }) return
        taken += r; t.textAlign = Paint.Align.CENTER; t.textSize = 9.5f * d; val s = Assets.fmt(v)
        while (t.measureText(s) > r.right - r.left - 4 * d && t.textSize > 6 * d) t.textSize *= 0.94f
        t.color = Color.rgb(125, 127, 138); c.drawText(s, (r.left + r.right) / 2, y + 3.4f * d, t)
    }

    private fun drawMarks(c: Canvas, g: Geo, b: Schools.Bars, draws: List<Schools.Draw>, panels: List<Indicators.Panel>, picked: Schools.Draw?, ask: String, face: Typeface?) {
        val d = g.d; val p = Paint(Paint.ANTI_ALIAS_FLAG)
        for ((q, x, y) in marks(g, b, draws, panels)) { val on = picked != null && picked.why === q.why
            p.style = Paint.Style.FILL; p.color = if (on) Color.rgb(245, 197, 66) else Color.rgb(20, 18, 12); p.alpha = if (on) 255 else 225; c.drawCircle(x, y, 6.5f * d, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = 1.1f * d; p.color = Color.rgb(245, 197, 66); p.alpha = 255; c.drawCircle(x, y, 6.5f * d, p)
            p.style = Paint.Style.FILL; p.typeface = face; p.textSize = 9.5f * d; p.textAlign = Paint.Align.CENTER; p.color = if (on) Color.BLACK else Color.rgb(245, 197, 66); c.drawText(ask, x, y + 3.4f * d, p) }
    }

    /** The visible range of a strip. */
    private fun range(q: Indicators.Panel, a: Int, z: Int): Pair<Double, Double> {
        if (q.lo != null && q.hi != null) return q.lo to q.hi
        var lo = Double.MAX_VALUE; var hi = -Double.MAX_VALUE
        for (x in q.lines.map { it.y } + listOfNotNull(q.hist)) for (i in a..z) if (!x[i].isNaN()) { lo = min(lo, x[i]); hi = max(hi, x[i]) }
        for (v in q.guides) { lo = min(lo, v); hi = max(hi, v) }
        if (lo > hi) return 0.0 to 1.0
        if (q.zero) { val m = max(abs(lo), abs(hi)); lo = -m; hi = m }
        val s = max((hi - lo) * 0.08, 1e-12); return lo - s to hi + s
    }

    /** The drawing under the finger: marks and lines first, then the smallest band, then what fills the background. */
    fun hit(g: Geo, b: Schools.Bars, draws: List<Schools.Draw>, x: Float, y: Float, panels: List<Indicators.Panel> = emptyList()): Schools.Draw? {
        if (x > g.pw + g.axis) return null
        val d = g.d
        marks(g, b, draws, panels).map { it.first to hypot(it.second - x, it.third - y) }.filter { it.second < 14 * d }.minByOrNull { it.second }?.let { return it.first }
        val i = (x / g.step - 0.5f + g.first).let { Math.round(it) }.coerceIn(0, b.n - 1)
        if (y > g.ph) { val k = panels.indices.firstOrNull { y >= g.pTop(it, panels.size) - 6 * d && y <= g.pTop(it, panels.size) + g.pH(panels.size) } ?: return null
            val q = panels[k]; val a = g.first; val z = min(b.n - 1, g.first + g.count - 1); val (l0, h0) = range(q, a, z); val v = h0 - (y - g.pTop(k, panels.size)) / g.pH(panels.size) * (h0 - l0)
            if (q.lines.isEmpty()) return q.own
            return q.lines.minByOrNull { l -> l.y[i].let { if (it.isNaN()) 1e18 else abs(it - v) } } }
        fun dist(q: Schools.Draw): Float = when (q) {
            is Schools.Points -> if (q.y[i].isNaN()) 1e9f else abs(g.y(q.y[i]) - y)
            is Schools.Dot -> hypot(g.x(q.i) - x, (if (q.above) g.y(b.h[q.i]) - 7 * d else g.y(b.l[q.i]) + 7 * d) - y) - 8 * d
            is Schools.Curve -> if (q.y[i].isNaN()) 1e9f else abs(g.y(q.y[i]) - y)
            is Schools.Seg -> { val x0 = g.x(q.i0); val y0 = g.y(q.p0); val x1 = g.x(q.i1); val y1 = g.y(q.p1); val ex = if (q.extend) g.pw else x1
                val ey = if (q.extend && x1 != x0) y0 + (y1 - y0) / (x1 - x0) * (ex - x0) else y1; val l = (ex - x0) * (ex - x0) + (ey - y0) * (ey - y0)
                val k = if (l == 0f) 0f else (((x - x0) * (ex - x0) + (y - y0) * (ey - y0)) / l).coerceIn(0f, 1f); hypot(x0 + k * (ex - x0) - x, y0 + k * (ey - y0) - y) }
            else -> 1e9f }
        draws.map { it to dist(it) }.filter { it.second < 13 * d }.minByOrNull { it.second }?.let { return it.first }
        draws.filterIsInstance<Schools.Band>().filter { x >= g.x(it.from) - 10 * d && y <= g.y(it.lo) + 6 * d && y >= g.y(it.hi) - 6 * d }
            .minByOrNull { it.hi - it.lo }?.let { return it }
        draws.firstOrNull { it is Schools.Time && abs(g.x(it.i) - x) < 12 * d }?.let { return it }
        draws.firstOrNull { it is Schools.Profile && x > g.pw * 0.76f && x <= g.pw && y >= g.y(it.p.lo + it.p.step * it.p.w.size) && y <= g.y(it.p.lo) }?.let { return it }
        return draws.firstOrNull { it is Schools.Heat || it is Schools.Candles || it is Schools.Cloud && !it.a[i].isNaN() && y <= g.y(min(it.a[i], it.b[i])) + 4 * d && y >= g.y(max(it.a[i], it.b[i])) - 4 * d }
    }
}
