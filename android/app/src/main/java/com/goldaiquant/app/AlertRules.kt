package com.goldaiquant.app

/**
 * «تنبيهات المؤشرات» (owner 2026-12-26, mockup «ابن كل شيء»): one notice when the reading of an indicator, of a group or of
 * the merge CHANGES SIDE on a closed candle. It says what changed, never buy or sell. Pure rules, no Android here.
 */
object AlertRules {
    /** Alerts a trader may keep, and notifications a day (several changes at one candle are one notification). */
    const val MAX = 10
    const val A_DAY = 5
    const val KEEP_LOG = 30
    const val ALL = "IALL"
    const val MINE = "IMINE"
    /** One group of the merge. */
    val GROUPS = listOf("G_TREND" to Schools.Fam.TREND, "G_MOMENTUM" to Schools.Fam.MOMENTUM, "G_VOLUME" to Schools.Fam.VOLUME)
    fun group(what: String) = GROUPS.firstOrNull { it.first == what }?.second
    fun indicator(what: String) = Indicators.Id.entries.firstOrNull { it.name == what }
    fun known(what: String) = what == ALL || what == MINE || group(what) != null || indicator(what) != null
    /** Needs a traded volume, so not for spot gold. */
    fun coins(what: String) = what == "G_VOLUME" || indicator(what)?.coins == true
    /** The frames an alert may watch. Not 15 minutes: the notice could come after the next candle (owner 2026-12-27). */
    val STEP = mapOf("H1" to 3600L, "H4" to 14_400L, "D1" to 86_400L, "W1" to 604_800L)

    /** [want] 1 up only, -1 down only, 0 both. [last] the last side it stood on (neutral is not a side), [now] its reading
     *  at [bar], the last closed candle judged (0 = none yet), [ext] RSI beyond 70 (1) or 30 (-1), [marks] the numbers it
     *  was read with: other numbers start it again in silence. */
    data class Alert(val id: Long, val what: String, val asset: String, val frame: String, val want: Int = 0, val on: Boolean = true,
                     val last: Int = 0, val now: Int = 0, val ext: Int = 0, val bar: Long = 0, val marks: Int = 0) {
        fun same(o: Alert) = what == o.what && asset == o.asset && frame == o.frame && want == o.want
    }
    /** [side] the new side, [was] the one before (0 = none known); [ext] the notice is about RSI's 70 / 30 line.
     *  [quiet]: the day's notifications were used up, so it is only listed. */
    data class Event(val at: Long, val what: String, val asset: String, val frame: String, val bar: Long, val side: Int, val was: Int,
                     val ext: Boolean, val price: Double, val quiet: Boolean = false)
    class Reading(val side: Int, val ext: Int)

    /** The indicators an alert needs. */
    fun needs(what: String, asset: String, mine: List<Indicators.Id>): List<Indicators.Id> =
        (indicator(what)?.let { listOf(it) } ?: if (what == MINE) mine else group(what)?.let { g -> Indicators.Id.entries.filter { it.fam.group == g } } ?: Indicators.Id.entries.toList())
            .filter { !it.coins || asset != "XAU" }

    /** The same reading as on the screen; null when there is nothing to read. */
    fun read(what: String, asset: String, b: Schools.Bars, frame: String, mine: List<Indicators.Id>, own: (Indicators.Id) -> Map<String, Double>): Reading? {
        val outs = needs(what, asset, mine).map { Indicators.read(it, b, frame, own(it)) }.filter { it.ready }
        if (outs.isEmpty() || what == MINE && mine.size < 2) return null
        if (indicator(what) != null) { val o = outs[0]; val v = if (o.id == Indicators.Id.RSI) o.value?.toDoubleOrNull() else null
            return Reading(if (o.id.fam.votes) o.vote else o.state, if (v == null) 0 else if (v > 70) 1 else if (v < 30) -1 else 0) }
        val m = Indicators.merge(outs); val g = group(what)
        return if (g != null) m.fams[g]?.let { Reading(it, 0) } else if (m.fams.isEmpty()) null else Reading(m.lean, 0)
    }

    /** One closed candle later: the alert as it now stands, and what is new (nothing the first time). */
    fun judge(a: Alert, r: Reading, bar: Long, marks: Int, price: Double, at: Long): Pair<Alert, List<Event>> {
        if (a.bar != 0L && a.marks == marks && bar <= a.bar) return a to emptyList()
        if (a.bar == 0L || a.marks != marks) return a.copy(last = r.side, now = r.side, ext = r.ext, bar = bar, marks = marks) to emptyList()
        val out = ArrayList<Event>()
        fun wanted(s: Int) = a.want == 0 || a.want == s
        // a pause in the middle and back to the same side is no news
        if (r.side != 0 && r.side != a.last && wanted(r.side)) out += Event(at, a.what, a.asset, a.frame, bar, r.side, a.last, false, price)
        // RSI: beyond 70 / 30 once, and again only after it has been back in the middle
        val ext = if (r.ext != 0) r.ext else if (a.ext != 0 && r.side == a.ext) a.ext else 0
        if (r.ext != 0 && r.ext != a.ext && wanted(r.ext)) out += Event(at, a.what, a.asset, a.frame, bar, r.ext, 0, true, price)
        return a.copy(last = if (r.side != 0) r.side else a.last, now = r.side, ext = ext, bar = bar) to out
    }

    /** When the next candle of any active alert closes (UTC seconds), or null. */
    fun nextClose(l: List<Alert>, now: Long): Long? = l.filter { it.on }.mapNotNull { a -> STEP[a.frame]?.let { s ->
        val o = if (a.frame == "W1") 4 * 86_400L else 0L; ((now - o) / s + 1) * s + o } }.minOrNull()   // weeks begin on Monday, the epoch on a Thursday

    /** A candle closed in the last five minutes and is not judged yet (its source is a moment late): worth another look. */
    fun late(l: List<Alert>, now: Long): Boolean = l.any { a -> a.on && a.bar != 0L && STEP[a.frame]?.let { now - (a.bar + 2 * it) in 0L..300L } == true }

    // ---- kept as text on the phone
    fun write(l: List<Alert>) = l.joinToString(";") { with(it) { listOf(id, what, asset, frame, want, if (on) 1 else 0, last, now, ext, bar, marks).joinToString("|") } }
    fun parse(s: String?): List<Alert> = s.orEmpty().split(';').mapNotNull { x -> val f = x.split('|'); if (f.size != 11) null else try {
        Alert(f[0].toLong(), f[1], f[2], f[3], f[4].toInt(), f[5] == "1", f[6].toInt(), f[7].toInt(), f[8].toInt(), f[9].toLong(), f[10].toInt()).takeIf { known(it.what) && it.frame in STEP }
    } catch (_: NumberFormatException) { null } }
    fun writeLog(l: List<Event>) = l.takeLast(KEEP_LOG).joinToString(";") { with(it) { listOf(at, what, asset, frame, bar, side, was, if (ext) 1 else 0, price, if (quiet) 1 else 0).joinToString("|") } }
    fun parseLog(s: String?): List<Event> = s.orEmpty().split(';').mapNotNull { x -> val f = x.split('|'); if (f.size != 10) null else try {
        Event(f[0].toLong(), f[1], f[2], f[3], f[4].toLong(), f[5].toInt(), f[6].toInt(), f[7] == "1", f[8].toDouble(), f[9] == "1").takeIf { known(it.what) && it.frame in STEP }
    } catch (_: NumberFormatException) { null } }
}
