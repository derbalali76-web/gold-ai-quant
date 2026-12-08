package com.goldaiquant.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.core.content.FileProvider
import java.io.File
import java.util.Locale

/**
 * «لو اتبعت التطبيق» (owner 2026-12-07): the public account (ledger paper-portfolio-0.1) as an image to share, with
 * the numbers exactly as published — a loss is shown as a loss. Text + image; the link points to the public record.
 */
object ShareCard {
    fun money(v: Double) = "$" + String.format(Locale.US, "%,.0f", v)
    fun pct(v: Double) = (if (v >= 0) "+" else "−") + String.format(Locale.US, "%.2f%%", kotlin.math.abs(v))

    /** The message that goes with the image (also used alone when no image can be made). */
    fun text(ctx: Context, s: Portfolio.Stats): String = (s.label?.let { "$it · " } ?: "") + ctx.getString(R.string.share_text, s.since ?: "—", money(s.start),
        money(s.equity), pct(s.returnPct), s.trades.toString(), s.wins.toString(), TrustLedger.REPO_URL)

    fun bitmap(ctx: Context, s: Portfolio.Stats): Bitmap {
        val w = 1080; val h = 1080
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawColor(Color.rgb(11, 11, 14))
        val gold = Color.rgb(212, 175, 55); val up = Color.rgb(46, 204, 113); val down = Color.rgb(231, 76, 60)
        fun p(size: Float, color: Int, bold: Boolean = false) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size; this.color = color; textAlign = Paint.Align.CENTER
            typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
        val cx = w / 2f
        c.drawText("AI QUANT", cx, 120f, p(64f, gold, true))
        c.drawText(ctx.getString(R.string.share_title) + (s.label?.let { " · $it" } ?: ""), cx, 200f, p(44f, Color.WHITE, true))
        c.drawText(ctx.getString(R.string.share_since, s.since ?: "—", money(s.start)), cx, 260f, p(34f, Color.LTGRAY))
        c.drawText(money(s.equity), cx, 400f, p(120f, gold, true))
        c.drawText(pct(s.returnPct), cx, 480f, p(64f, if (s.returnPct >= 0) up else down, true))
        if (s.curve.size >= 2) {
            val lo = s.curve.min(); val hi = s.curve.max(); val span = (hi - lo).takeIf { it > 0 } ?: 1.0
            val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = if (s.curve.last() >= s.curve.first()) up else down; strokeWidth = 8f; style = Paint.Style.STROKE
            }
            val x0 = 120f; val x1 = w - 120f; val y0 = 540f; val y1 = 720f
            val dx = (x1 - x0) / (s.curve.size - 1)
            for (i in 1 until s.curve.size) c.drawLine(x0 + (i - 1) * dx, (y1 - (y1 - y0) * ((s.curve[i - 1] - lo) / span)).toFloat(),
                x0 + i * dx, (y1 - (y1 - y0) * ((s.curve[i] - lo) / span)).toFloat(), line)
        }
        c.drawText(ctx.getString(R.string.share_counts, s.trades.toString(), s.wins.toString(), pct(s.maxDd)), cx, 800f,
            p(38f, Color.WHITE))
        c.drawText(ctx.getString(R.string.share_note), cx, 880f, p(30f, Color.LTGRAY))
        c.drawText("github.com/derbalali76-web/ai-quant-ledger", cx, 1000f, p(30f, gold))
        return b
    }

    fun share(ctx: Context, s: Portfolio.Stats) {
        val text = text(ctx, s)
        val send = Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, text)
        try {
            val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
            val f = File(dir, "ai_quant_account.png")
            f.outputStream().use { bitmap(ctx, s).compress(Bitmap.CompressFormat.PNG, 100, it) }
            val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".share", f)
            send.setType("image/png").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (e: Exception) {
            send.setType("text/plain")
        }
        ctx.startActivity(Intent.createChooser(send, ctx.getString(R.string.share_title)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
