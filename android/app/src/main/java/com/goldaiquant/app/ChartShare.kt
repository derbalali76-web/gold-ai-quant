package com.goldaiquant.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import java.io.File

/** owner 2026-12-25 (mockup «نعم»): a chart reading as a picture to share, with the user's invitation code. The user's own
 *  chart picture is NOT in it (it may show a balance); no order, no profit figure. */
object ChartShare {
    private fun zone(z: ChartPhoto.Zone) = "\u2066" + (if (z.low == z.high) Assets.fmt(z.low) else Assets.fmt(z.low) + " – " + Assets.fmt(z.high)) + "\u2069"

    fun bitmap(ctx: Context, r: ChartPhoto.Reading, code: String?): Bitmap {
        val w = 1080; val h = 1350
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        c.drawColor(Color.rgb(7, 7, 10))
        val gold = Color.rgb(212, 175, 55); val light = Color.rgb(243, 212, 107); val dim = Color.rgb(163, 163, 168)
        val bold = try { ResourcesCompat.getFont(ctx, R.font.cairo_bold) } catch (_: Exception) { null } ?: Typeface.DEFAULT_BOLD
        val cx = w / 2f
        fun text(s: String, y: Float, size: Float, color: Int) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; this.color = color; textAlign = Paint.Align.CENTER; typeface = bold }
            while (p.measureText(s) > w - 120 && p.textSize > 20f) p.textSize *= 0.94f     // long languages shrink, never cut
            c.drawText(s, cx, y, p)
        }
        fun box(top: Float, bottom: Float, color: Int, alpha: Int) {
            val rect = RectF(70f, top, w - 70f, bottom)
            c.drawRoundRect(rect, 28f, 28f, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; this.alpha = alpha })
            c.drawRoundRect(rect, 28f, 28f, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; style = Paint.Style.STROKE; strokeWidth = 4f })
        }
        val red = Color.rgb(229, 72, 77); val green = Color.rgb(46, 204, 113); val white = Color.rgb(244, 244, 244)
        text("AI QUANT", 130f, 72f, gold)
        text(listOfNotNull(r.asset?.let { ctx.getString(Assets.nameRes(it)) }, r.frame).joinToString(" · ")
            .ifBlank { ctx.getString(R.string.cp_title) }, 215f, 46f, white)
        text(ctx.getString(R.string.cp_trend) + ": " + ctx.getString(when (r.trend) {
            "UP" -> R.string.h2_up; "DOWN" -> R.string.h2_down; else -> R.string.h2_side }), 295f, 44f, light)
        val none = ctx.getString(R.string.cp_none)
        box(350f, 540f, red, 45)
        text(ctx.getString(R.string.h2_res), 420f, 38f, Color.rgb(255, 155, 158))
        text(r.resistances.firstOrNull()?.let { zone(it) } ?: none, 495f, 54f, white)
        r.price?.let {
            c.drawLine(70f, 610f, w - 70f, 610f, Paint().apply { color = gold; strokeWidth = 5f })
            val t = "\u2066" + Assets.fmt(it) + "\u2069"
            c.drawRoundRect(RectF(cx - 150f, 572f, cx + 150f, 648f), 20f, 20f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = gold })
            text(t, 626f, 44f, Color.BLACK)
        }
        box(680f, 870f, green, 45)
        text(ctx.getString(R.string.h2_sup), 750f, 38f, Color.rgb(123, 232, 168))
        text(r.supports.firstOrNull()?.let { zone(it) } ?: none, 825f, 54f, white)
        box(940f, 1200f, gold, 30)
        text(ctx.getString(R.string.cp_card_try), 1015f, 46f, white)
        if (code != null) {
            text(ctx.getString(R.string.cp_card_code), 1080f, 36f, light)
            text("\u2066$code\u2069", 1165f, 66f, gold)
        }
        text(ctx.getString(R.string.cp_foot), 1290f, 30f, dim)
        return b
    }

    /** The chooser with the picture (when there is a reading) and the invitation text. */
    fun share(ctx: Context, r: ChartPhoto.Reading?, code: String?) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,
            if (code != null) ctx.getString(R.string.cp_share_text, code)
            else "AI QUANT\nhttps://play.google.com/store/apps/details?id=com.goldaiquant.app")
        if (r != null) try {
            val f = File(File(ctx.cacheDir, "share").apply { mkdirs() }, "ai_quant_chart.png")
            f.outputStream().use { bitmap(ctx, r, code).compress(Bitmap.CompressFormat.PNG, 100, it) }
            send.setType("image/png").putExtra(Intent.EXTRA_STREAM, FileProvider.getUriForFile(ctx, ctx.packageName + ".share", f))
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: Exception) { }
        try { ctx.startActivity(Intent.createChooser(send, null)) } catch (_: Exception) { }
    }
}
