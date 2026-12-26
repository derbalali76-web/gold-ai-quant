package com.goldaiquant.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.res.ResourcesCompat
import com.goldaiquant.app.Account
import com.goldaiquant.app.ApiException
import com.goldaiquant.app.Assets
import com.goldaiquant.app.ErrorKind
import com.goldaiquant.app.Indicators
import com.goldaiquant.app.LocalDecision
import com.goldaiquant.app.LocalWatermark
import com.goldaiquant.app.R
import com.goldaiquant.app.SchoolPainter
import com.goldaiquant.app.SchoolStore
import com.goldaiquant.app.SchoolTest
import com.goldaiquant.app.Schools
import com.goldaiquant.app.watermark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val SUp = Color(0xFF3FE08A)
private val SDn = Color(0xFFFF7B80)
private val SDim = Color(0xFFA3A3A8)
private val SCard = Color(0xFF121216)
private val SEdge = Color(0xFF3A3018)
private fun tone(v: Int) = if (v > 0) SUp else if (v < 0) SDn else SDim
/** Bars shown at first, and bars the schools read (the same number the past test uses). */
private const val SHOWN = 110
private const val READ = SchoolTest.WINDOW
/** «اختبر هذه المدرسة» is built and checked but hidden (owner 2026-12-26): on 2018-2026 candles no school clearly beat
 *  chance. While it is hidden, no text anywhere may say or suggest that a school predicts the market. */
private const val SHOW_TEST = false

/** What is open: a school, everything merged, or the trader's own mix. */
private const val ALL = "ALL"
private const val MINE = "MINE"
private const val IND = "IND"

@Composable
private fun T(s: String, c: Color = Color.White, z: TextUnit = 13.sp, m: Modifier = Modifier, w: FontWeight = FontWeight.Normal, a: TextAlign? = null) =
    Text(s, color = c, fontFamily = Cairo, fontSize = z, lineHeight = z * 1.45f, fontWeight = w, textAlign = a, modifier = m)

@Composable
private fun Chip(s: String, on: Boolean, m: Modifier = Modifier, tab: Boolean = false, onClick: () -> Unit) =
    Text(s, color = if (on) Color(0xFF1A1406) else H2Gold, fontFamily = Cairo, fontWeight = FontWeight.Bold, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 1,
        modifier = m.clip(RoundedCornerShape(16.dp)).background(if (on) H2Gold else Color.Transparent).border(1.dp, Color(0xFF6B5A22), RoundedCornerShape(16.dp))
            .clickable(role = if (tab) Role.Tab else Role.Button, onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp))

@Composable
internal fun SchoolsScreen(startAsset: String, entitledForTest: Boolean? = null, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var asset by rememberSaveable { mutableStateOf(startAsset) }
    var frame by rememberSaveable { mutableStateOf(SchoolStore.frame(ctx)) }
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    var tab by rememberSaveable { mutableStateOf(0) }                // 0 schools, 1 indicators
    var tick by remember { mutableStateOf(0) }                      // own numbers or the mix changed
    val bars = remember { mutableStateMapOf<String, Schools.Bars>() }
    val fail = remember { mutableStateMapOf<String, ErrorKind>() }
    var again by remember { mutableStateOf(0) }
    var pay by remember { mutableStateOf(false) }
    var pickMine by remember { mutableStateOf(false) }
    val acc by Account.status.collectAsState()
    val entitled = entitledForTest ?: remember(acc) { Account.entitled(ctx) }
    // the open frame first, then the other two; every minute the closed candles are looked at again
    LaunchedEffect(asset, frame, again) {
        while (true) {
            for (f in listOf(frame) + (SchoolStore.FRAMES - frame)) { val k = "$asset/$f"
                try { val b = withContext(Dispatchers.IO) { LocalDecision.schoolBars(asset, f) }; if (b.n > 0) { bars[k] = b; fail.remove(k) } else fail[k] = ErrorKind.SERVER_ERROR }
                catch (e: ApiException) { if (k !in bars) fail[k] = e.kind } }
            delay(60_000)
        }
    }
    val live by produceState<Double?>(null, asset) { value = null
        while (true) { withContext(Dispatchers.IO) { Assets.symbol(asset)?.let { LocalDecision.livePrice(it) } ?: if (asset == "XAU") LocalDecision.goldLive() else null }?.let { value = it }; delay(5_000) } }

    if (pay) PaywallDialog { pay = false }
    if (pickMine) MineDialog(SchoolStore.mine(ctx), { pickMine = false }) { SchoolStore.setMine(ctx, it); tick++; pickMine = false; open = MINE }
    BackHandler(enabled = open != null) { open = null }
    Box(Modifier.fillMaxSize().background(Color(0xFF07070A)).watermark(LocalWatermark.current)
        .windowInsetsPadding(WindowInsets.displayCutout).padding(horizontal = 10.dp, vertical = 8.dp).testTag("schools")) {
        val o = open
        if (o == null && tab == 1) IndicatorPicker(asset, entitled, { asset = it }, { tab = it }, onClose, onPay = { pay = true }) { open = IND }
        else if (o == IND) IndicatorView(asset, frame, SchoolStore.indicators(ctx).filter { (entitled || it.free) && (!it.coins || asset != "XAU") }, entitled, bars, fail["$asset/$frame"], live, tick, onAsset = { asset = it },
            onFrame = { frame = it; SchoolStore.setFrame(ctx, it) }, onBack = { open = null }, onRetry = { fail.remove("$asset/$frame"); again++ }, onPay = { pay = true }, onNumbers = { tick++ })
        else if (o == null) Picker(asset, entitled, { asset = it }, { tab = it }, onClose, onMine = { if (SchoolStore.mine(ctx).size >= 2) open = MINE else pickMine = true }) { open = it }
        else {
            val ids = when (o) { ALL -> Schools.Id.entries.toList(); MINE -> SchoolStore.mine(ctx); else -> listOf(Schools.Id.valueOf(o)) }
            val locked = !entitled && (ids.size > 1 || !ids.first().free)
            SchoolView(asset, frame, o, ids, locked, bars, fail["$asset/$frame"], live, tick, onAsset = { asset = it }, onFrame = { frame = it; SchoolStore.setFrame(ctx, it) },
                onBack = { open = null }, onRetry = { fail.remove("$asset/$frame"); again++ }, onPay = { pay = true }, onMine = { pickMine = true }, onNumbers = { tick++ })
        }
    }
}

@Composable
private fun AssetMenu(asset: String, onAsset: (String) -> Unit) {
    val ctx = LocalContext.current
    var menu by remember { mutableStateOf(false) }
    Box {
        Chip(stringResource(Assets.nameRes(asset)) + " ▾", false) { menu = true }
        androidx.compose.material3.DropdownMenu(menu, { menu = false }, modifier = Modifier.background(Color(0xFF16140E))) {
            Assets.watched(ctx.getSharedPreferences("gold_ai_quant", android.content.Context.MODE_PRIVATE)).forEach { a ->
                androidx.compose.material3.DropdownMenuItem({ T(stringResource(Assets.nameRes(a)), if (a == asset) H2Gold else Color.White, w = FontWeight.Bold) }, { menu = false; onAsset(a) }) }
        }
    }
}

/** «التحليل»: the two tabs, the asset and the way out. */
@Composable
private fun AnalysisTop(tab: Int, asset: String, onAsset: (String) -> Unit, onTab: (Int) -> Unit, onClose: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        T(stringResource(R.string.sch_i_title), H2Gold, 18.sp, w = FontWeight.Black)
        Row(Modifier.width(270.dp).background(Color(0xFF16161B), RoundedCornerShape(14.dp)).padding(3.dp)) {
            listOf(R.string.sch_i_tab_s, R.string.sch_i_tab_i).forEachIndexed { k, t -> val on = k == tab
                T(stringResource(t), if (on) Color(0xFF111111) else SDim, 14.sp, Modifier.weight(1f).clip(RoundedCornerShape(11.dp)).background(if (on) H2Gold else Color.Transparent)
                    .clickable(role = Role.Tab) { onTab(k) }.testTag("tab_$k").padding(vertical = 4.dp), FontWeight.Bold, TextAlign.Center) } }
        Spacer(Modifier.weight(1f))
        AssetMenu(asset, onAsset)
        val close = stringResource(R.string.close)
        Text("✕", color = Color(0xFFCCCCCC), fontSize = 20.sp, modifier = Modifier.clickable(role = Role.Button, onClick = onClose)
            .semantics { contentDescription = close }.padding(horizontal = 12.dp, vertical = 8.dp))
    }
}

@Composable
private fun Picker(asset: String, entitled: Boolean, onAsset: (String) -> Unit, onTab: (Int) -> Unit, onClose: () -> Unit, onMine: () -> Unit, onOpen: (String) -> Unit) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        AnalysisTop(0, asset, onAsset, onTab, onClose)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val sh = RoundedCornerShape(14.dp)
                Column(Modifier.weight(1.6f).clip(sh).background(Brush.horizontalGradient(listOf(Color(0xFF5B34A8), Color(0xFF9C7A1E)))).clickable(role = Role.Button) { onOpen(ALL) }
                    .testTag("sch_all").padding(horizontal = 14.dp, vertical = 9.dp)) {
                    T("🧠 " + stringResource(R.string.sch_merge) + if (entitled) "" else "  🔒", z = 15.sp, w = FontWeight.Black)
                    T(stringResource(R.string.sch_fam_note), Color(0xFFE6DEF7), 11.sp)
                }
                Column(Modifier.weight(1f).clip(sh).background(SCard).border(1.dp, H2Gold, sh).clickable(role = Role.Button, onClick = onMine).padding(horizontal = 14.dp, vertical = 9.dp)) {
                    T("⭐ " + stringResource(R.string.sch_mine) + if (entitled) "" else "  🔒", H2Gold, 15.sp, w = FontWeight.Black)
                    T(stringResource(R.string.sch_mine_sub), SDim, 11.sp)
                }
            }
            Schools.Id.entries.chunked(4).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                row.forEach { id -> val sh = RoundedCornerShape(12.dp)
                    Column(Modifier.weight(1f).heightIn(min = 56.dp).clip(sh).background(SCard).border(1.dp, SEdge, sh).clickable(role = Role.Button) { onOpen(id.name) }
                        .testTag("sch_" + id.name).padding(horizontal = 10.dp, vertical = 7.dp)) {
                        FitText(stringResource(SchoolStore.name(id)) + if (entitled || id.free) "" else " 🔒", Color.White, 14.sp, fontWeight = FontWeight.ExtraBold)
                        FitText(stringResource(SchoolStore.desc(id)), SDim, 10.5.sp, maxLines = 2)
                    } }
            } }
        }
        T(stringResource(R.string.sch_foot), SDim, 10.sp, Modifier.fillMaxWidth(), a = TextAlign.Center)
    }
}

/** How much of the chart is shown: pinch, drag, double tap to reset. */
private class ChartView { var count by mutableStateOf(SHOWN.toFloat()); var back by mutableStateOf(0f) }

@Composable
private fun LiveChart(b: Schools.Bars, draws: List<Schools.Draw>, osc: Schools.Osc?, panels: List<Indicators.Panel>, live: Double?, why: Schools.Draw?, daily: Boolean,
                      face: android.graphics.Typeface?, v: ChartView, onWhy: (Schools.Draw?) -> Unit) {
    val n = v.count.toInt().coerceIn(30, b.n); val first = (b.n - n - v.back.toInt()).coerceIn(0, b.n - n)
    var area by remember { mutableStateOf(0f to 0f) }
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    val geo = remember(b, draws, panels, first, n, area, live) { if (area.first <= 0f) null else
        SchoolPainter.geo(b, draws, first, n, area.first, area.second, density, osc != null, live, panels.size) }
    val g by rememberUpdatedState(geo)
    // the chart itself is always left (old) to right (new)
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr) {
        Canvas(Modifier.fillMaxSize().testTag("sch_chart").onSizeChanged { area = it.width.toFloat() to it.height.toFloat() }
            .pointerInput(b, v) { detectTransformGestures { _, pan, zoom, _ -> val s = g?.step ?: return@detectTransformGestures
                v.count = (v.count / zoom).coerceIn(30f, b.n.toFloat()); v.back = (v.back + pan.x / s).coerceIn(0f, (b.n - v.count.toInt()).coerceAtLeast(0).toFloat()) } }
            .pointerInput(b, draws, panels, v) { detectTapGestures(onDoubleTap = { v.count = SHOWN.toFloat(); v.back = 0f }) { p ->
                onWhy(g?.let { SchoolPainter.hit(it, b, draws, p.x, p.y, panels) }) } }) {
            geo?.let { q -> drawIntoCanvas { SchoolPainter.draw(it.nativeCanvas, q, b, draws, osc, live, why, face, daily, panels) } }
        }
    }
}

@Composable
private fun SchoolView(asset: String, frame: String, key: String, ids: List<Schools.Id>, locked: Boolean, bars: Map<String, Schools.Bars>, fail: ErrorKind?, live: Double?, tick: Int,
                       onAsset: (String) -> Unit, onFrame: (String) -> Unit, onBack: () -> Unit, onRetry: () -> Unit, onPay: () -> Unit, onMine: () -> Unit, onNumbers: () -> Unit) {
    val ctx = LocalContext.current
    val single = ids.singleOrNull()?.takeIf { key != MINE && key != ALL }
    val title = stringResource(when { single != null -> SchoolStore.name(single); key == MINE -> R.string.sch_mine; else -> R.string.sch_merge_s })
    // every frame is read by the same rules; the candles of the open one are drawn
    class Read(val b: Schools.Bars, val one: Schools.Result?, val all: Schools.Merged?) { val vote get() = one?.vote ?: all!!.lean }
    fun read(f: String): Read? { val b = bars["$asset/$f"]?.let { it.slice(maxOf(0, it.n - READ), it.n) } ?: return null
        val r = ids.map { Schools.read(it, b, f, SchoolStore.own(ctx, it)) }
        return if (single != null) Read(b, r.first(), null) else Read(b, null, Schools.merge(r, b)) }
    val reads by produceState<Map<String, Read>>(emptyMap(), asset, key, tick, locked, bars["$asset/H1"], bars["$asset/H4"], bars["$asset/D1"]) {
        value = if (locked) emptyMap() else withContext(Dispatchers.Default) { SchoolStore.FRAMES.mapNotNull { f -> read(f)?.let { f to it } }.toMap() } }
    val now = reads[frame]?.takeIf { bars["$asset/$frame"] != null }
    val draws = remember(now) { now?.one?.draws ?: now?.all?.let { SchoolStore.draws(ctx, it) }.orEmpty() }
    var why by remember(now) { mutableStateOf<Schools.Draw?>(null) }
    var numbers by remember { mutableStateOf(false) }
    var test by remember { mutableStateOf(false) }
    val view = remember(asset, frame) { ChartView() }
    if (numbers && single != null) NumbersDialog(single, { numbers = false }) { onNumbers() }
    if (SHOW_TEST && test && single != null) TestDialog(asset, frame, single) { test = false }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("☰ " + stringResource(R.string.sch_title), false, onClick = onBack)
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AssetMenu(asset, onAsset)
                SchoolStore.FRAMES.forEach { f -> Chip(stringResource(SchoolStore.frameName(f)), f == frame, tab = true) { onFrame(f) } }
            }
            if (now != null) Chip(stringResource(R.string.sch_share), false) {
                val n = view.count.toInt().coerceIn(30, now.b.n)
                SchoolStore.share(ctx, asset, frame, title, summary(ctx, now.one, now.all), now.b, draws, now.one?.osc, live, now.b.n - n, n) }
        }
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val face = remember { try { ResourcesCompat.getFont(ctx, R.font.cairo_bold) } catch (_: Exception) { null } }
            Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(14.dp)).background(Color(0xFF0B0C10)), contentAlignment = Alignment.Center) {
                when {
                    locked -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(16.dp)) {
                        T("🔒", z = 30.sp); T(stringResource(if (single != null) R.string.sch_locked else R.string.sch_locked_m), z = 15.sp, w = FontWeight.Bold, a = TextAlign.Center)
                        Chip(stringResource(R.string.sch_plans), true, onClick = onPay) }
                    now == null && fail != null -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(16.dp)) {
                        T(stringResource(if (fail == ErrorKind.BAD_GOLD_KEY) R.string.sch_key else R.string.sch_err), z = 14.sp, a = TextAlign.Center)
                        Chip(stringResource(R.string.sch_retry), true, onClick = onRetry) }
                    now == null -> Column(horizontalAlignment = Alignment.CenterHorizontally) { CircularProgressIndicator(color = H2Gold); T(stringResource(R.string.sch_loading), SDim) }
                    else -> LiveChart(now.b, draws, now.one?.osc, emptyList(), live, why, frame == "D1", face, view) { why = it }
                }
            }
            Column(Modifier.width(270.dp).fillMaxHeight().clip(RoundedCornerShape(14.dp)).background(SCard).border(1.dp, SEdge, RoundedCornerShape(14.dp))
                .verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    T(title, H2Gold, 16.sp, Modifier.weight(1f), FontWeight.Black)
                    if (now != null && (now.one == null || now.one.seen)) T(stringResource(SchoolStore.view(now.vote)), tone(now.vote), 14.sp, w = FontWeight.ExtraBold)
                }
                why?.let { q -> Column(Modifier.fillMaxWidth().background(Color(0xFF2A230E), RoundedCornerShape(10.dp)).border(1.dp, H2Gold, RoundedCornerShape(10.dp)).padding(8.dp)) {
                    T(stringResource(R.string.sch_why) + if (q.label.isEmpty()) "" else "  " + ltr(q.label), H2Gold, 13.sp, w = FontWeight.Bold)
                    T(SchoolStore.text(ctx, q.why), z = 12.5.sp) } }
                if (now != null) {
                    now.one?.let { r -> if (!r.seen) T(stringResource(R.string.sch_nothing), SDim, w = FontWeight.Bold)
                        r.say.forEach { T(SchoolStore.text(ctx, it), z = 12.5.sp) }; r.cancel?.let { T(SchoolStore.text(ctx, it), Color(0xFFFFC878), 12.sp) } }
                    now.all?.let { MergedPanel(it) }
                    // one line that compares the three frames
                    T(SchoolStore.FRAMES.map { f -> stringResource(SchoolStore.frameName(f)) + ": " + (reads[f]?.let { x -> stringResource(if (x.one?.seen == false) R.string.sch_nothing else SchoolStore.view(x.vote)) } ?: "…") }
                        .joinToString("  ·  "), SDim, 11.5.sp)
                    T(stringResource(R.string.sch_closed), SDim, 11.sp)
                    if (why == null && draws.isNotEmpty()) T("👆 " + stringResource(R.string.sch_why_hint), SDim, 11.sp)
                    if (single != null && Schools.PARAMS[single] != null) Chip("⚙ " + stringResource(R.string.sch_edit), false, Modifier.fillMaxWidth()) { numbers = true }
                    if (SHOW_TEST && single != null) Chip("🧪 " + stringResource(R.string.sch_test), false, Modifier.fillMaxWidth()) { test = true }
                }
                if (key == MINE && !locked) Chip("⭐ " + stringResource(R.string.sch_mine_sub), false, Modifier.fillMaxWidth(), onClick = onMine)
                T(stringResource(R.string.sch_foot), SDim, 10.sp)
            }
        }
    }
}

private fun summary(ctx: android.content.Context, one: Schools.Result?, all: Schools.Merged?): List<Pair<String, Int>> {
    val w = android.graphics.Color.WHITE
    if (one != null) return listOf(ctx.getString(if (one.seen) SchoolStore.view(one.vote) else R.string.sch_nothing) to tone(one.vote).toArgb()) + one.say.take(2).map { SchoolStore.text(ctx, it) to w }
    fun z(id: Int, m: Schools.Meet?, c: Color) = m?.let { ctx.getString(id) + ": \u2066" + Assets.fmt(it.lo, true) + " – " + Assets.fmt(it.hi, true) + "\u2069" to c.toArgb() }
    return listOfNotNull(ctx.getString(leanText(all!!.lean)) to H2Gold.toArgb(), z(R.string.sch_meet_res, all.resistance, SDn), z(R.string.sch_meet_sup, all.support, SUp))
}
private fun leanText(v: Int) = when { v > 0 -> R.string.sch_lean_up; v < 0 -> R.string.sch_lean_dn; else -> R.string.sch_lean_0 }

@Composable
private fun MergedPanel(m: Schools.Merged) {
    val ctx = LocalContext.current
    @Composable
    fun place(id: Int, z: Schools.Meet?, c: Color) { val sh = RoundedCornerShape(10.dp)
        Column(Modifier.fillMaxWidth().background(c.copy(alpha = 0.10f), sh).border(1.dp, c.copy(alpha = 0.6f), sh).padding(horizontal = 9.dp, vertical = 5.dp)) {
            T(stringResource(id) + if (z == null) "" else ": " + ltr(Assets.fmt(z.lo, true) + " – " + Assets.fmt(z.hi, true)), c, 12.5.sp, w = FontWeight.Bold)
            T(if (z == null) stringResource(R.string.sch_meet_none) else stringResource(R.string.sch_seen_by, z.schools.map { stringResource(SchoolStore.name(it)) }.joinToString(" · ")), SDim, 11.sp) } }
    T(stringResource(leanText(m.lean)), z = 13.5.sp, w = FontWeight.Bold)
    T(SchoolStore.say(ctx, R.string.sch_sum, m.up, m.down, m.flat), SDim, 11.5.sp)
    place(R.string.sch_meet_res, m.resistance, SDn)
    place(R.string.sch_meet_sup, m.support, SUp)
    for ((f, v) in m.fams) {
        Row { T(stringResource(SchoolStore.family(f)), H2Gold, 12.sp, Modifier.weight(1f), FontWeight.Bold); T(stringResource(SchoolStore.view(v)), tone(v), 12.sp, w = FontWeight.Bold) }
        m.results.filter { it.id.fam == f }.forEach { r -> Row(Modifier.padding(start = 10.dp)) { T(stringResource(SchoolStore.name(r.id)), z = 11.5.sp, m = Modifier.weight(1f))
            T(stringResource(if (r.seen) SchoolStore.view(r.vote) else R.string.sch_nothing), if (r.seen) tone(r.vote) else SDim, 11.sp) } }
    }
    T(stringResource(R.string.sch_fam_note), SDim, 10.5.sp)
}

@Composable
private fun Box2(title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, securePolicy = SecureDialog.securePolicy)) {
        val sh = RoundedCornerShape(18.dp)
        Column(Modifier.widthIn(max = 520.dp).padding(12.dp).background(Color(0xFF0D0D10), sh).border(1.dp, H2Gold, sh).padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) { T(title, H2Gold, 16.sp, Modifier.weight(1f), FontWeight.Black)
                val close = stringResource(R.string.close)
                Text("✕", color = Color(0xFFCCCCCC), fontSize = 18.sp, modifier = Modifier.clickable(role = Role.Button, onClick = onClose).semantics { contentDescription = close }.padding(8.dp)) }
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
        }
    }
}

@Composable
private fun NumberRow(p: Schools.Param, v: Double, onSet: (Double) -> Unit) {
    fun step(k: Int) = Math.round((v + k * p.step) * 100) / 100.0
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        T(SchoolStore.say(LocalContext.current, p.label), m = Modifier.weight(1f))
        Chip("−", false) { onSet(step(-1).coerceAtLeast(p.min)) }
        T(ltr(if (p.step % 1.0 == 0.0) v.toInt().toString() else v.toString()), if (v == p.def) Color.White else H2Gold, 15.sp, Modifier.width(48.dp), FontWeight.Bold, TextAlign.Center)
        Chip("+", false) { onSet(step(1).coerceAtMost(p.max)) }
    }
}

/** «عدّل الأرقام»: the school's numbers with − / +, and one button back to the usual ones. */
@Composable
private fun NumbersDialog(id: Schools.Id, onClose: () -> Unit, onChange: () -> Unit) {
    val ctx = LocalContext.current
    var m by remember { mutableStateOf(Schools.params(id, SchoolStore.own(ctx, id))) }
    fun set(x: Map<String, Double>) { m = x; SchoolStore.setOwn(ctx, id, x); onChange() }
    Box2(stringResource(SchoolStore.name(id)) + " · " + stringResource(R.string.sch_edit), onClose) {
        Schools.PARAMS[id].orEmpty().forEach { p -> NumberRow(p, m.getValue(p.key)) { set(m + (p.key to it)) } }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Chip(stringResource(R.string.sch_reset), false) { set(Schools.params(id)) }; Chip(stringResource(R.string.sch_done), true, onClick = onClose) }
    }
}

@Composable
private fun MineDialog(start: List<Schools.Id>, onClose: () -> Unit, onSave: (List<Schools.Id>) -> Unit) {
    var on by remember { mutableStateOf(start.toSet()) }
    Box2(stringResource(R.string.sch_mine), onClose) {
        Schools.Id.entries.chunked(3).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            row.forEach { id -> val y = id in on; val sh = RoundedCornerShape(12.dp)
                Box(Modifier.weight(1f).clip(sh).background(if (y) H2Gold else Color.Transparent).border(1.dp, Color(0xFF6B5A22), sh)
                    .clickable(role = Role.Checkbox) { on = if (y) on - id else on + id }.padding(horizontal = 8.dp, vertical = 9.dp), contentAlignment = Alignment.Center) {
                    FitText((if (y) "✓ " else "") + stringResource(SchoolStore.name(id)), if (y) Color(0xFF1A1406) else Color.White, 12.sp, fontWeight = FontWeight.Bold) } } } }
        if (on.size < 2) T(stringResource(R.string.sch_mine_min), SDim, 12.sp)
        else Chip(stringResource(R.string.sch_mine_save), true) { onSave(Schools.Id.entries.filter { it in on }) }
    }
}

/** «اختبر هذه المدرسة»: what it did on past candles, beside what chance did. */
@Composable
private fun TestDialog(asset: String, frame: String, id: Schools.Id, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var bad by remember { mutableStateOf(false) }
    val rep by produceState<SchoolTest.Report?>(null) {
        value = try { withContext(Dispatchers.IO) { LocalDecision.schoolPast(asset, frame) }.let { b -> withContext(Dispatchers.Default) { SchoolTest.run(id, b, frame, SchoolStore.own(ctx, id)) } } }
            catch (e: ApiException) { bad = true; null } }
    Box2(stringResource(R.string.sch_test) + " · " + stringResource(SchoolStore.name(id)), onClose) {
        val r = rep
        if (bad) T(stringResource(R.string.sch_err))
        else if (r == null) Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(color = H2Gold); Spacer(Modifier.width(12.dp)); T(stringResource(R.string.sch_test_run)) }
        else {
            T(stringResource(if (r.levels) R.string.sch_test_lv else R.string.sch_test_dir), z = 13.5.sp)
            @Composable
            fun bar(label: String, v: Double, c: Color) = Row(verticalAlignment = Alignment.CenterVertically) {
                T(label, z = 12.5.sp, m = Modifier.width(110.dp))
                Box(Modifier.weight(1f).height(14.dp).background(Color(0xFF22222A), RoundedCornerShape(7.dp))) { Box(Modifier.fillMaxWidth(v.toFloat().coerceIn(0f, 1f)).fillMaxHeight().background(c, RoundedCornerShape(7.dp))) }
                T(ltr("${Math.round(v * 100)}%"), z = 14.sp, m = Modifier.width(54.dp), w = FontWeight.Bold, a = TextAlign.Center) }
            if (r.verdict != SchoolTest.Verdict.FEW) { bar(stringResource(R.string.sch_test_this), r.rate, H2Gold)
                bar(stringResource(if (r.levels) R.string.sch_test_rand else R.string.sch_test_rand_d), r.base, Color(0xFF8A8A94)) }
            T(stringResource(when (r.verdict) { SchoolTest.Verdict.FEW -> R.string.sch_v_few; SchoolTest.Verdict.SAME -> R.string.sch_v_same
                SchoolTest.Verdict.BETTER -> R.string.sch_v_better; SchoolTest.Verdict.WORSE -> R.string.sch_v_worse }),
                when (r.verdict) { SchoolTest.Verdict.BETTER -> SUp; SchoolTest.Verdict.WORSE -> SDn; else -> H2Gold }, 15.sp, w = FontWeight.Bold)
            fun day(t: Long) = java.time.Instant.ofEpochSecond(t).atZone(java.time.ZoneOffset.UTC).format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy", java.util.Locale.US))
            if (r.to > 0) T(SchoolStore.say(ctx, R.string.sch_test_n, r.n, day(r.from), day(r.to)), SDim, 12.sp)
            T(stringResource(R.string.sch_test_note), SDim, 11.5.sp)
        }
    }
}

// ---------------------------------------------------------------- «مؤشرات» (owner 2026-12-26, mockup «ابني بهذا الشكل»)
@Composable
private fun IndicatorPicker(asset: String, entitled: Boolean, onAsset: (String) -> Unit, onTab: (Int) -> Unit, onClose: () -> Unit, onPay: () -> Unit, onGo: () -> Unit) {
    val ctx = LocalContext.current
    var on by remember { mutableStateOf(SchoolStore.indicators(ctx).filter { entitled || it.free }) }
    var full by remember { mutableStateOf(false) }
    fun save(l: List<Indicators.Id>) { on = l; SchoolStore.setIndicators(ctx, l) }
    val use = on.filter { !it.coins || asset != "XAU" }
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        AnalysisTop(1, asset, onAsset, onTab, onClose)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Indicators.Id.entries.chunked(4).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                row.forEach { id -> val y = id in use; val off = id.coins && asset == "XAU"; val lock = !entitled && !id.free; val sh = RoundedCornerShape(12.dp)
                    Row(Modifier.weight(1f).heightIn(min = 56.dp).clip(sh).background(if (y) Color(0xFF211B0B) else SCard).border(if (y) 1.6.dp else 1.dp, if (y) H2Gold else SEdge, sh)
                        .clickable(enabled = !off, role = Role.Checkbox) { when { lock -> onPay(); id in on -> { full = false; save(on - id) }; use.size >= Indicators.MAX -> full = true
                            else -> save(Indicators.Id.entries.filter { it in use || it == id }) } }
                        .testTag("ind_" + id.name).padding(horizontal = 10.dp, vertical = 7.dp)) {
                        Column(Modifier.weight(1f)) {
                            FitText(SchoolStore.name(ctx, id) + if (lock) " 🔒" else "", if (off) SDim else Color.White, 14.sp, fontWeight = FontWeight.ExtraBold)
                            FitText(stringResource(if (off) R.string.sch_i_coins else SchoolStore.desc(id)), SDim, 10.5.sp, maxLines = 2) }
                        if (y) Text("✓", color = Color(0xFF111111), fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Black, modifier = Modifier.background(H2Gold, RoundedCornerShape(9.dp)).padding(horizontal = 5.dp, vertical = 1.dp))
                    } }
            } }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (use.isNotEmpty()) { Text(SchoolStore.say(ctx, R.string.sch_i_go, use.size, Indicators.MAX), color = Color(0xFF1A1406), fontFamily = Cairo, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, maxLines = 1,
                    modifier = Modifier.clip(RoundedCornerShape(18.dp)).background(H2Gold).clickable(role = Role.Button, onClick = onGo).testTag("ind_go").padding(horizontal = 22.dp, vertical = 8.dp))
                Chip(stringResource(R.string.sch_i_clear), false) { full = false; save(emptyList()) } }
            T(if (full) SchoolStore.say(ctx, R.string.sch_i_full, Indicators.MAX) else if (use.isEmpty()) SchoolStore.say(ctx, R.string.sch_i_pick, Indicators.MAX) else if (!entitled) stringResource(R.string.sch_i_paid) else "",
                if (full) Color(0xFFFFC878) else SDim, 11.sp, Modifier.weight(1f), a = TextAlign.End)
        }
    }
}

private fun leanInd(m: Indicators.Sum) = when { m.fams.isEmpty() -> R.string.sch_i_only; m.lean > 0 -> R.string.sch_i_up; m.lean < 0 -> R.string.sch_i_dn; m.up > 0 && m.down > 0 -> R.string.sch_i_mix; else -> R.string.sch_i_mix1 }
private fun strengthInd(m: Indicators.Sum) = when { m.strength > 0 -> R.string.sch_i_t_strong; m.strength < 0 -> R.string.sch_i_t_weak; else -> null }

@Composable
private fun IndicatorView(asset: String, frame: String, ids: List<Indicators.Id>, entitled: Boolean, bars: Map<String, Schools.Bars>, fail: ErrorKind?, live: Double?, tick: Int, onAsset: (String) -> Unit,
                          onFrame: (String) -> Unit, onBack: () -> Unit, onRetry: () -> Unit, onPay: () -> Unit, onNumbers: () -> Unit) {
    val ctx = LocalContext.current
    class Read(val b: Schools.Bars, val l: List<Indicators.Out>) { val sum = Indicators.sum(l); val draws = l.flatMap { it.draws }; val panels = Indicators.panels(l) }
    val reads by produceState<Map<String, Read>>(emptyMap(), asset, ids, tick, bars["$asset/H1"], bars["$asset/H4"], bars["$asset/D1"]) {
        value = withContext(Dispatchers.Default) { SchoolStore.FRAMES.mapNotNull { f -> bars["$asset/$f"]?.let { it.slice(maxOf(0, it.n - READ), it.n) }?.let { b ->
            f to Read(b, ids.map { Indicators.read(it, b, f, SchoolStore.own(ctx, it)) }) } }.toMap() } }
    val now = reads[frame]?.takeIf { bars["$asset/$frame"] != null }
    var why by remember(now) { mutableStateOf<Schools.Draw?>(null) }
    var numbers by remember { mutableStateOf(false) }
    val view = remember(asset, frame) { ChartView() }
    if (numbers) IndicatorNumbers(ids, { numbers = false }, onNumbers)
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("☰ " + stringResource(R.string.sch_i_change), false, Modifier.testTag("ind_back"), onClick = onBack)
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AssetMenu(asset, onAsset)
                SchoolStore.FRAMES.forEach { f -> Chip(stringResource(SchoolStore.frameName(f)), f == frame, tab = true) { onFrame(f) } }
            }
            if (now != null) Chip(stringResource(R.string.sch_share), false) {
                val n = view.count.toInt().coerceIn(30, now.b.n); val w = android.graphics.Color.WHITE
                val head = if (entitled) listOf(listOfNotNull(leanInd(now.sum), strengthInd(now.sum)).joinToString(" ") { ctx.getString(it) } to H2Gold.toArgb()) else emptyList()
                SchoolStore.share(ctx, asset, frame, ctx.getString(R.string.sch_i_tab_i), head + (now.l.map { o -> SchoolStore.name(ctx, o.id) + ": " + SchoolStore.word(ctx, o) }.chunked(3).map { it.joinToString("  ·  ") to w }),
                    now.b, now.draws, null, live, now.b.n - n, n, now.panels) }
        }
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val face = remember { try { ResourcesCompat.getFont(ctx, R.font.cairo_bold) } catch (_: Exception) { null } }
            Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(14.dp)).background(Color(0xFF0B0C10)), contentAlignment = Alignment.Center) {
                when {
                    ids.isEmpty() -> T(SchoolStore.say(ctx, R.string.sch_i_pick, Indicators.MAX), z = 14.sp)
                    now == null && fail != null -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(16.dp)) {
                        T(stringResource(if (fail == ErrorKind.BAD_GOLD_KEY) R.string.sch_key else R.string.sch_err), z = 14.sp, a = TextAlign.Center)
                        Chip(stringResource(R.string.sch_retry), true, onClick = onRetry) }
                    now == null -> Column(horizontalAlignment = Alignment.CenterHorizontally) { CircularProgressIndicator(color = H2Gold); T(stringResource(R.string.sch_loading), SDim) }
                    else -> LiveChart(now.b, now.draws, null, now.panels, live, why, frame == "D1", face, view) { why = it }
                }
            }
            Column(Modifier.width(270.dp).fillMaxHeight().clip(RoundedCornerShape(14.dp)).background(SCard).border(1.dp, SEdge, RoundedCornerShape(14.dp))
                .verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                if (now != null && ids.isNotEmpty()) {
                    if (entitled) T(listOfNotNull(leanInd(now.sum), strengthInd(now.sum)).map { stringResource(it) }.joinToString(" "), z = 13.5.sp, w = FontWeight.Bold)
                    else Chip(stringResource(R.string.sch_i_sum_lock), false, Modifier.fillMaxWidth(), onClick = onPay)
                    why?.let { q -> Column(Modifier.fillMaxWidth().background(Color(0xFF2A230E), RoundedCornerShape(10.dp)).border(1.dp, H2Gold, RoundedCornerShape(10.dp)).padding(8.dp)) {
                        T(stringResource(R.string.sch_why) + if (q.label.isEmpty()) "" else "  " + ltr(q.label), H2Gold, 13.sp, w = FontWeight.Bold)
                        T(SchoolStore.text(ctx, q.why), z = 12.5.sp) } }
                    now.l.groupBy { it.id.fam }.toSortedMap().forEach { (f, l) ->
                        Row(Modifier.padding(top = 4.dp)) { T(stringResource(SchoolStore.family(f)), H2Gold, 12.5.sp, Modifier.weight(1f), FontWeight.Bold)
                            if (f.votes) now.sum.fams[f]?.let { v -> T(stringResource(SchoolStore.view(v)), tone(v), 12.sp, w = FontWeight.Bold) } else T(stringResource(R.string.sch_i_nodir), SDim, 11.sp) }
                        l.forEach { o -> Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { why = o.draws.firstOrNull { it.why === o.how && it.label.isNotEmpty() } ?: o.panel?.lines?.firstOrNull() ?: Schools.Curve(DoubleArray(now.b.n) { Double.NaN }, Schools.Tone.GREY, "", o.how) }
                            .testTag("row_" + o.id.name).padding(start = 9.dp, top = 1.dp, bottom = 1.dp), verticalAlignment = Alignment.CenterVertically) {
                            T((SchoolStore.name(ctx, o.id) + (o.value?.let { ": " + ltr(it) } ?: "")).let { x -> if (SchoolStore.name(ctx, o.id).all { it.code < 128 }) ltr(x) else x }, z = 12.sp, m = Modifier.weight(1f))
                            T(SchoolStore.word(ctx, o), if (o.id.fam.votes) tone(o.vote) else Color(0xFF5AD1D8), 11.5.sp, w = FontWeight.Bold) } }
                    }
                    now.sum.twins.forEach { t -> T(SchoolStore.say(ctx, R.string.sch_i_twins, t.joinToString(" · ") { SchoolStore.name(ctx, it) }), SDim, 11.sp, Modifier.padding(top = 3.dp)) }
                    if (entitled && now.sum.fams.isNotEmpty()) T(SchoolStore.FRAMES.map { f -> stringResource(SchoolStore.frameName(f)) + ": " + (reads[f]?.let { stringResource(SchoolStore.view(it.sum.lean)) } ?: "…") }.joinToString("  ·  "), SDim, 11.5.sp)
                    T("👆 " + stringResource(R.string.sch_i_hint), SDim, 11.sp)
                    T(stringResource(R.string.sch_closed), SDim, 11.sp)
                    if (ids.any { Indicators.PARAMS[it] != null }) Chip("⚙ " + stringResource(R.string.sch_edit), false, Modifier.fillMaxWidth()) { numbers = true }
                }
                T(stringResource(R.string.sch_foot), SDim, 10.sp)
            }
        }
    }
}

@Composable
private fun IndicatorNumbers(ids: List<Indicators.Id>, onClose: () -> Unit, onChange: () -> Unit) {
    val ctx = LocalContext.current
    var k by remember { mutableStateOf(0) }
    Box2(stringResource(R.string.sch_edit), onClose) {
        ids.filter { Indicators.PARAMS[it] != null }.forEach { id -> val m = remember(k) { Indicators.params(id, SchoolStore.own(ctx, id)) }
            T(SchoolStore.name(ctx, id), H2Gold, 14.sp, w = FontWeight.Bold)
            Indicators.PARAMS.getValue(id).forEach { p -> NumberRow(p, m.getValue(p.key)) { SchoolStore.setOwn(ctx, id, m + (p.key to it)); k++; onChange() } } }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Chip(stringResource(R.string.sch_reset), false) { ids.forEach { SchoolStore.setOwn(ctx, it, emptyMap()) }; k++; onChange() }
            Chip(stringResource(R.string.sch_done), true, onClick = onClose) }
    }
}
