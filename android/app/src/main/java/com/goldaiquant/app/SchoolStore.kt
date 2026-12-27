package com.goldaiquant.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import java.io.File

/** What the trader chose for the schools, kept on the phone: own numbers, «مزيجي», the last asset and frame. */
object SchoolStore {
    private fun p(ctx: Context) = ctx.getSharedPreferences("schools", Context.MODE_PRIVATE)
    fun own(ctx: Context, id: Schools.Id): Map<String, Double> = Schools.PARAMS[id].orEmpty().mapNotNull { q ->
        p(ctx).getString("own_${id.name}_${q.key}", null)?.toDoubleOrNull()?.let { q.key to it } }.toMap()
    fun setOwn(ctx: Context, id: Schools.Id, m: Map<String, Double>) {
        val e = p(ctx).edit()
        for (q in Schools.PARAMS[id].orEmpty()) m[q.key]?.takeIf { it != q.def }?.let { e.putString("own_${id.name}_${q.key}", it.toString()) }
            ?: e.remove("own_${id.name}_${q.key}")
        e.apply()
    }
    fun mine(ctx: Context): List<Schools.Id> = parseMine(p(ctx).getString("mine", null))
    fun parseMine(s: String?): List<Schools.Id> = s.orEmpty().split(',').mapNotNull { n -> Schools.Id.entries.firstOrNull { it.name == n } }.distinct()
    fun setMine(ctx: Context, l: List<Schools.Id>) = p(ctx).edit().putString("mine", l.joinToString(",") { it.name }).apply()
    // «مؤشرات»: the chosen ones (EMA and RSI at first) and their own numbers
    fun indicators(ctx: Context): List<Indicators.Id> = p(ctx).getString("inds", null)?.let { parseInds(it) } ?: listOf(Indicators.Id.EMA, Indicators.Id.RSI)
    fun parseInds(s: String, most: Int = Indicators.MAX): List<Indicators.Id> = s.split(',').mapNotNull { n -> Indicators.Id.entries.firstOrNull { it.name == n } }.distinct().take(most)
    /** The trader's own mix of indicators, any number of them. */
    fun mineInds(ctx: Context): List<Indicators.Id> = parseInds(p(ctx).getString("imine", null).orEmpty(), Int.MAX_VALUE)
    fun setMineInds(ctx: Context, l: List<Indicators.Id>) = p(ctx).edit().putString("imine", l.joinToString(",") { it.name }).apply()
    fun setIndicators(ctx: Context, l: List<Indicators.Id>) = p(ctx).edit().putString("inds", l.joinToString(",") { it.name }).apply()
    fun own(ctx: Context, id: Indicators.Id): Map<String, Double> = Indicators.PARAMS[id].orEmpty().mapNotNull { q ->
        p(ctx).getString("iown_${id.name}_${q.key}", null)?.toDoubleOrNull()?.let { q.key to it } }.toMap()
    fun setOwn(ctx: Context, id: Indicators.Id, m: Map<String, Double>) {
        val e = p(ctx).edit()
        for (q in Indicators.PARAMS[id].orEmpty()) m[q.key]?.takeIf { it != q.def }?.let { e.putString("iown_${id.name}_${q.key}", it.toString()) } ?: e.remove("iown_${id.name}_${q.key}")
        e.apply()
    }
    fun name(ctx: Context, id: Indicators.Id): String = when (id) {
        Indicators.Id.SUPERTREND -> ctx.getString(R.string.sch_i_n_super); Indicators.Id.STOCH -> ctx.getString(R.string.sch_i_n_stoch); Indicators.Id.SAR -> ctx.getString(R.string.sch_i_n_sar)
        Indicators.Id.BOLLINGER -> ctx.getString(R.string.sch_n_bollinger); Indicators.Id.ICHIMOKU -> ctx.getString(R.string.sch_n_ichimoku)
        Indicators.Id.DONCHIAN -> ctx.getString(R.string.sch_i_n_donch); Indicators.Id.KELTNER -> ctx.getString(R.string.sch_i_n_kelt); Indicators.Id.VPVR -> ctx.getString(R.string.sch_i_n_vp)
        Indicators.Id.WILLR -> "Williams %R"; Indicators.Id.STOCHRSI -> "Stoch RSI"; Indicators.Id.AO -> "Awesome"; Indicators.Id.UO -> "Ultimate"; Indicators.Id.AROON -> "Aroon"; Indicators.Id.VORTEX -> "Vortex"; Indicators.Id.AD -> "A/D"; else -> id.name }
    fun family(f: Indicators.Fam) = when (f) { Indicators.Fam.TREND -> R.string.sch_f_trend; Indicators.Fam.MOMENTUM -> R.string.sch_f_momentum; Indicators.Fam.VOLUME -> R.string.sch_f_volume
        Indicators.Fam.STRENGTH -> R.string.sch_i_f_strength; Indicators.Fam.VOLATILITY -> R.string.sch_i_f_volatility }
    /** Its view in one word; ADX and ATR say strength and size instead of a direction. */
    fun word(ctx: Context, o: Indicators.Out): String = ctx.getString(when { !o.ready -> if (o.id.coins) R.string.sch_i_na else R.string.sch_few; o.id == Indicators.Id.ADX -> if (o.state > 0) R.string.sch_i_strong else R.string.sch_i_weak
        o.id == Indicators.Id.ATR -> if (o.state > 0) R.string.sch_i_high else if (o.state < 0) R.string.sch_i_low else R.string.sch_i_usual; else -> view(o.vote) })

    /** «استراتيجيات»: kept as «S_» and its name. */
    const val ST = "S_"
    const val SALL = "S_ALL"
    const val SMINE = "S_MINE"
    fun mineStrats(ctx: Context): List<Strategies.Id> = p(ctx).getString("smine", null).orEmpty().split(",").mapNotNull { k -> Strategies.Id.entries.firstOrNull { it.name == k } }.distinct()
    fun setMineStrats(ctx: Context, l: List<Strategies.Id>) = p(ctx).edit().putString("smine", l.joinToString(",") { it.name }).apply()
    /** How many of the trader's own strategies have to agree. */
    fun need(ctx: Context) = p(ctx).getInt("smine_need", 2)
    fun setNeed(ctx: Context, n: Int) = p(ctx).edit().putInt("smine_need", n).apply()
    fun strategy(o: String?): Strategies.Id? = o?.takeIf { it.startsWith(ST) }?.let { k -> Strategies.Id.entries.firstOrNull { ST + it.name == k } }
    fun name(id: Strategies.Id) = when (id) { Strategies.Id.PULLBACK -> R.string.sch_t_n_pullback; Strategies.Id.GOLDEN -> R.string.sch_t_n_golden; Strategies.Id.EMACROSS -> R.string.sch_t_n_emacross
        Strategies.Id.SUPER -> R.string.sch_t_n_super; Strategies.Id.MACD -> R.string.sch_t_n_macd; Strategies.Id.ICHI -> R.string.sch_t_n_ichi; Strategies.Id.DMI -> R.string.sch_t_n_dmi; Strategies.Id.SAR -> R.string.sch_t_n_sar
        Strategies.Id.ALLIGATOR -> R.string.sch_t_n_alligator; Strategies.Id.HEIKIN -> R.string.sch_t_n_heikin; Strategies.Id.BREAKOUT -> R.string.sch_t_n_breakout; Strategies.Id.TURTLE -> R.string.sch_t_n_turtle
        Strategies.Id.SQUEEZE -> R.string.sch_t_n_squeeze; Strategies.Id.INSIDE -> R.string.sch_t_n_inside; Strategies.Id.NR7 -> R.string.sch_t_n_nr7; Strategies.Id.LONDON -> R.string.sch_t_n_london
        Strategies.Id.SUPPORT -> R.string.sch_t_n_support; Strategies.Id.BOLL -> R.string.sch_t_n_boll; Strategies.Id.RSI30 -> R.string.sch_t_n_rsi30; Strategies.Id.RSI2 -> R.string.sch_t_n_rsi2
        Strategies.Id.STOCH -> R.string.sch_t_n_stoch; Strategies.Id.VWAP -> R.string.sch_t_n_vwap; Strategies.Id.FIB -> R.string.sch_t_n_fib; Strategies.Id.RETEST -> R.string.sch_t_n_retest
        Strategies.Id.ENGULF -> R.string.sch_t_n_engulf; Strategies.Id.PIN -> R.string.sch_t_n_pin; Strategies.Id.DIVERG -> R.string.sch_t_n_diverg; Strategies.Id.DOUBLE -> R.string.sch_t_n_double
        Strategies.Id.FVG -> R.string.sch_t_n_fvg; Strategies.Id.SWEEP -> R.string.sch_t_n_sweep }
    fun group(g: Strategies.Group) = when (g) { Strategies.Group.TREND -> R.string.sch_f_trend; Strategies.Group.BREAKOUT -> R.string.sch_t_g_break; Strategies.Group.REVERSAL -> R.string.sch_t_g_rev; Strategies.Group.PRICE -> R.string.sch_t_g_price }
    fun pastWord(p: Strategies.Past) = when { p.word > 0 -> if (p.slight) R.string.sch_t_r_up1 else R.string.sch_t_r_up; p.word < 0 -> if (p.slight) R.string.sch_t_r_dn1 else R.string.sch_t_r_dn; else -> R.string.sch_t_r_0 }

    /** What was on the chart last: a school, ALL, MINE or IND. */
    fun last(ctx: Context): String? = p(ctx).getString("last", null)?.takeIf { o -> o in listOf("ALL", "MINE", "IND", "IALL", "IMINE", SALL, SMINE) || strategy(o) != null || Schools.Id.entries.any { it.name == o } }
    fun setLast(ctx: Context, o: String) = p(ctx).edit().putString("last", o).apply()
    fun frame(ctx: Context) = p(ctx).getString("frame", null)?.takeIf { it in FRAMES } ?: "H1"
    fun setFrame(ctx: Context, f: String) = p(ctx).edit().putString("frame", f).apply()
    /** owner 2026-12-27 («نعم»): 15 minutes and the week added; no shorter one. */
    val FRAMES = listOf("M15", "H1", "H4", "D1", "W1")
    /** Days and weeks carry dates, the shorter ones hours. */
    fun daily(f: String) = f == "D1" || f == "W1"

    fun name(id: Schools.Id) = when (id) {
        Schools.Id.CLASSIC -> R.string.sch_n_classic; Schools.Id.PATTERNS -> R.string.sch_n_patterns; Schools.Id.CANDLES -> R.string.sch_n_candles
        Schools.Id.FIB -> R.string.sch_n_fib; Schools.Id.MA -> R.string.sch_n_ma; Schools.Id.ICHIMOKU -> R.string.sch_n_ichimoku
        Schools.Id.MOMENTUM -> R.string.sch_n_momentum; Schools.Id.BOLLINGER -> R.string.sch_n_bollinger; Schools.Id.SMC -> R.string.sch_n_smc
        Schools.Id.HEAT -> R.string.sch_n_heat; Schools.Id.PIVOT -> R.string.sch_n_pivot; Schools.Id.HARMONIC -> R.string.sch_n_harmonic
        Schools.Id.ELLIOTT -> R.string.sch_n_elliott; Schools.Id.WYCKOFF -> R.string.sch_n_wyckoff; Schools.Id.GANN -> R.string.sch_n_gann; Schools.Id.CYCLES -> R.string.sch_n_cycles
        Schools.Id.FLOW -> R.string.sch_n_flow; Schools.Id.PITCHFORK -> R.string.sch_n_pitchfork; Schools.Id.CHANNEL -> R.string.sch_n_channel; Schools.Id.HEIKIN -> R.string.sch_n_heikin }
    fun family(f: Schools.Fam) = when (f) { Schools.Fam.TREND -> R.string.sch_f_trend; Schools.Fam.MOMENTUM -> R.string.sch_f_momentum
        Schools.Fam.VOLUME -> R.string.sch_f_volume; Schools.Fam.STRUCTURE -> R.string.sch_f_structure }
    /** The question each group answers. */
    fun question(f: Schools.Fam) = when (f) { Schools.Fam.TREND -> R.string.sch_g_q_trend; Schools.Fam.MOMENTUM -> R.string.sch_g_q_momentum
        Schools.Fam.VOLUME -> R.string.sch_g_q_volume; Schools.Fam.STRUCTURE -> R.string.sch_g_q_structure }
    /** «3 من 4 مجموعات صاعدة»: groups that agree, never a chance of success. */
    fun headline(ctx: Context, m: Schools.Merged) = headline(ctx, m.up, m.down, m.fams.size)
    fun headline(ctx: Context, up: Int, down: Int, of: Int): String = when { up > down -> say(ctx, R.string.sch_g_up, up, of); down > up -> say(ctx, R.string.sch_g_dn, down, of)
        up > 0 -> ctx.getString(R.string.sch_g_mix); else -> ctx.getString(R.string.sch_g_quiet) }
    fun frameName(f: String) = when (f) { "M15" -> R.string.sch_m15; "H1" -> R.string.sch_h1; "H4" -> R.string.sch_h4; "W1" -> R.string.sch_w1; else -> R.string.sch_d1 }
    fun view(v: Int) = when { v > 0 -> R.string.sch_up; v < 0 -> R.string.sch_down; else -> R.string.sch_flat }

    /** Always formatted (even without arguments), so «%%» in a text is one %. */
    fun text(ctx: Context, m: Schools.Msg): String = ctx.getString(m.id, *m.args.map { a -> when (a) {
        is Schools.Msg -> text(ctx, a); is Double -> "\u2066" + Assets.fmt(a, group = true) + "\u2069"; else -> "\u2066$a\u2069" } }.toTypedArray())
    fun say(ctx: Context, id: Int, vararg a: Any): String = text(ctx, Schools.Msg(id, *a))

    /** The two strongest meeting places as bands; [of] schools were asked. */
    fun draws(ctx: Context, m: Schools.Merged): List<Schools.Draw> = listOfNotNull(m.support?.let { it to Schools.Tone.UP }, m.resistance?.let { it to Schools.Tone.DOWN })
        .map { (z, t) -> Schools.Band(0, z.lo, z.hi, t, "${z.schools.size}/${m.results.size}", Schools.Msg(R.string.sch_seen_by, z.schools.joinToString(" · ") { ctx.getString(name(it)) })) }

    /** The chart with its summary as a picture (screenshots are blocked in the app); no balance, no order. */
    fun share(ctx: Context, asset: String, frame: String, title: String, lines: List<Pair<String, Int>>, b: Schools.Bars, draws: List<Schools.Draw>,
              osc: Schools.Osc?, live: Double?, first: Int, count: Int, panels: List<Indicators.Panel> = emptyList()) {
        val w = 1600; val h = 1000; val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val c = Canvas(bmp); c.drawColor(Color.rgb(7, 7, 10))
        val face = try { ResourcesCompat.getFont(ctx, R.font.cairo_bold) } catch (_: Exception) { null } ?: Typeface.DEFAULT_BOLD
        fun text(s: String, y: Float, size: Float, col: Int) { val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; color = col; textAlign = Paint.Align.CENTER; typeface = face }
            while (p.measureText(s) > w - 60 && p.textSize > 14f) p.textSize *= 0.95f; c.drawText(s, w / 2f, y, p) }
        text("AI QUANT  ·  " + ctx.getString(Assets.nameRes(asset)) + "  ·  " + ctx.getString(frameName(frame)) + "  ·  " + title, 58f, 40f, Color.rgb(245, 197, 66))
        val g = SchoolPainter.geo(b, draws, first, count, w - 40f, 700f, 2.2f, osc != null, live, panels.size)
        c.save(); c.translate(20f, 82f); SchoolPainter.draw(c, g, b, draws, osc, live, null, face, daily(frame), panels); c.restore()
        var y = 830f; for ((s, col) in lines.take(3)) { text(s, y, 32f, col); y += 48f }
        text(ctx.getString(R.string.sch_foot), 978f, 24f, Color.rgb(163, 163, 168))
        val send = Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_TEXT, "AI QUANT\nhttps://play.google.com/store/apps/details?id=com.goldaiquant.app")
        try {
            val f = File(File(ctx.cacheDir, "share").apply { mkdirs() }, "ai_quant_school.png")
            f.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            send.setType("image/png").putExtra(Intent.EXTRA_STREAM, FileProvider.getUriForFile(ctx, ctx.packageName + ".share", f)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            ctx.startActivity(Intent.createChooser(send, null))
        } catch (_: Exception) { }
    }
}
