package com.goldaiquant.app

/**
 * What else is drawn at a zone (owner 2026-12-30, mockup «نعم»): the schools, indicators and strategies whose own line, level or
 * zone lies inside it on the frame's candles. A list of what is there, never a chance of success: many of these tools are made
 * from the same prices, so four of them are not four independent proofs — and no text says they predict the market.
 */
object ZoneTools {
    /** The candles each frame is read on. */
    fun candles(horizon: String) = when (horizon) { "WEEK" -> "H4"; "MONTH" -> "D1"; else -> "H1" }

    /** Either the tool's own name on the chart («EMA 200») or the school / strategy. */
    sealed class Tool { data class Named(val name: String) : Tool(); data class School(val id: Schools.Id) : Tool(); data class Ind(val id: Indicators.Id) : Tool()
        data class Strat(val id: Strategies.Id) : Tool() }

    // counted once each: EMA / Ichimoku / Bollinger as schools; oscillators, candles, cycles … have no price to stand at
    private val SCHOOLS = listOf(Schools.Id.CLASSIC, Schools.Id.FIB, Schools.Id.MA, Schools.Id.SMC, Schools.Id.PIVOT, Schools.Id.HEAT, Schools.Id.ICHIMOKU,
        Schools.Id.BOLLINGER, Schools.Id.CHANNEL, Schools.Id.PITCHFORK, Schools.Id.GANN, Schools.Id.HARMONIC, Schools.Id.PATTERNS)
    private val INDS = listOf(Indicators.Id.VWAP, Indicators.Id.SUPERTREND, Indicators.Id.SAR, Indicators.Id.DONCHIAN, Indicators.Id.KELTNER)

    /** The prices a drawing stands at now. */
    private fun now(d: Schools.Draw, z: Int): List<ClosedFloatingPointRange<Double>> = when (d) {
        is Schools.Band -> listOf(d.lo..d.hi)
        is Schools.Curve -> d.y.getOrNull(z)?.takeIf { it.isFinite() }?.let { listOf(it..it) }.orEmpty()
        is Schools.Points -> d.y.getOrNull(z)?.takeIf { it.isFinite() }?.let { listOf(it..it) }.orEmpty()
        is Schools.Seg -> if (!d.extend || d.i1 == d.i0) emptyList() else (d.p0 + (d.p1 - d.p0) / (d.i1 - d.i0) * (z - d.i0)).let { listOf(it..it) }
        else -> emptyList()
    }

    fun at(b: Schools.Bars, asset: String, frame: String, lo: Double, hi: Double, buy: Boolean): List<Tool> {
        if (b.n < Schools.MIN_BARS) return emptyList()
        val z = b.n - 1; val out = LinkedHashSet<Tool>()
        fun meets(r: ClosedFloatingPointRange<Double>) = r.start <= hi && r.endInclusive >= lo
        for (id in SCHOOLS) { val r = try { Schools.read(id, b, frame) } catch (e: Exception) { continue }
            if (!r.seen) continue
            if (id == Schools.Id.MA) r.draws.filter { d -> d.label.isNotBlank() && now(d, z).any(::meets) }.forEach { out += Tool.Named(it.label) }
            else if (r.levels.any { meets(it.lo..it.hi) } || (r.levels.isEmpty() && r.draws.any { d -> now(d, z).any(::meets) })) out += Tool.School(id) }
        for (id in INDS) { val o = try { Indicators.read(id, b, frame) } catch (e: Exception) { continue }
            if (o.ready && o.draws.any { d -> now(d, z).any(::meets) }) out += Tool.Ind(id) }
        // a strategy's entry zone: they are all rules for buying
        if (buy && b.n >= Strategies.MIN_BARS) { val x = Strategies.Lines(b, frame)
            for (id in Strategies.Id.entries) { val o = try { Strategies.read(id, b, asset, frame, x, false) } catch (e: Exception) { continue }
                if (o.state == Strategies.State.READY && o.zone?.let { meets(it.first..it.second) } == true) out += Tool.Strat(id) } }
        return out.toList()
    }

    fun name(ctx: android.content.Context, t: Tool): String = when (t) { is Tool.Named -> t.name; is Tool.School -> ctx.getString(SchoolStore.name(t.id))
        is Tool.Ind -> SchoolStore.name(ctx, t.id); is Tool.Strat -> ctx.getString(SchoolStore.name(t.id)) }
}
