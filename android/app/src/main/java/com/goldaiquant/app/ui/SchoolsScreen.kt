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
import androidx.compose.ui.draw.scale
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
import com.goldaiquant.app.AlertRules
import com.goldaiquant.app.ApiException
import com.goldaiquant.app.Assets
import com.goldaiquant.app.ErrorKind
import com.goldaiquant.app.IndicatorAlerts
import com.goldaiquant.app.Indicators
import com.goldaiquant.app.LocalDecision
import com.goldaiquant.app.LocalWatermark
import com.goldaiquant.app.R
import com.goldaiquant.app.SchoolPainter
import com.goldaiquant.app.SchoolStore
import com.goldaiquant.app.SchoolTest
import com.goldaiquant.app.Schools
import com.goldaiquant.app.Strategies
import com.goldaiquant.app.watermark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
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
/** All the indicators merged, and the trader's own mix of them. */
private const val IALL = "IALL"
private const val IMINE = "IMINE"
/** «استراتيجيات» (owner 2026-12-27). */
private fun ofStrategies(o: String) = SchoolStore.strategy(o) != null || o == SchoolStore.SALL || o == SchoolStore.SMINE
private fun ofIndicators(o: String) = o == IND || o == IALL || o == IMINE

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
    var tick by remember { mutableStateOf(0) }                      // own numbers or the mix changed
    val bars = remember { mutableStateMapOf<String, Schools.Bars>() }
    val fail = remember { mutableStateMapOf<String, ErrorKind>() }
    var again by remember { mutableStateOf(0) }
    var pay by remember { mutableStateOf(false) }
    val acc by Account.status.collectAsState()
    val entitled = entitledForTest ?: remember(acc) { Account.entitled(ctx) }
    // owner 2026-12-26 («نعم»): straight to the chart with what was used last; the list is beside it, never over it
    fun allowed(o: String) = entitled || o == IND || Schools.Id.entries.any { it.name == o && it.free }
    var open by rememberSaveable { mutableStateOf(SchoolStore.last(ctx)?.takeIf { allowed(it) && (it != MINE || SchoolStore.mine(ctx).size >= 2) && (it != IMINE || SchoolStore.mineInds(ctx).size >= 2) && (it != SchoolStore.SMINE || SchoolStore.mineStrats(ctx).size >= 2) } ?: Schools.Id.CLASSIC.name) }
    var school by rememberSaveable { mutableStateOf(if (ofIndicators(open) || ofStrategies(open)) Schools.Id.CLASSIC.name else open) }
    var strat by rememberSaveable { mutableStateOf(if (ofStrategies(open)) open else SchoolStore.ST + Strategies.Id.PULLBACK.name) }
    var side by rememberSaveable { mutableStateOf(if (ofIndicators(open)) LIST_IND else if (ofStrategies(open)) LIST_STRAT else LIST_SCHOOLS) }
    fun show(o: String) { open = o; if (ofStrategies(o)) strat = o else if (!ofIndicators(o)) school = o; SchoolStore.setLast(ctx, o) }
    // the open frame first, then the others; every minute the closed candles are looked at again
    LaunchedEffect(asset, frame, again) {
        while (true) {
            for (f in listOf(frame) + (SchoolStore.FRAMES - frame)) { val k = "$asset/$f"
                try { val b = withContext(Dispatchers.IO) { LocalDecision.schoolBars(asset, f) }; if (b.n > 0) { if (bars[k]?.let { it.n == b.n && it.t.last() == b.t.last() } != true) bars[k] = b; fail.remove(k) } else fail[k] = ErrorKind.SERVER_ERROR }
                catch (e: ApiException) { if (k !in bars) fail[k] = e.kind } }
            delay(60_000)
        }
    }
    val live by produceState<Double?>(null, asset) { value = null
        while (true) { withContext(Dispatchers.IO) { Assets.symbol(asset)?.let { LocalDecision.livePrice(it) } ?: if (asset == "XAU") LocalDecision.goldLive() else null }?.let { value = it }; delay(5_000) } }

    if (pay) PaywallDialog { pay = false }
    var alerts by rememberSaveable { mutableStateOf(false) }          // «تنبيهات المؤشرات» (owner 2026-12-26)
    val bell = { if (entitled) alerts = true else pay = true }
    BackHandler(enabled = alerts) { alerts = false }
    val inds = SchoolStore.indicators(ctx).filter { (entitled || it.free) && (!it.coins || asset != "XAU") }
    // the three lists: what was open last in each comes back with it
    fun turn(k: Int) { side = when (k) { 1 -> LIST_IND; 2 -> LIST_STRAT; else -> LIST_SCHOOLS }; if (k == 1) show(IND) else if (k == 0) show(school) else if (allowed(strat)) show(strat) }
    val list: (@Composable (Modifier) -> Unit)? = when (side) {
        CLOSED -> null
        LIST_STRAT -> { m -> StrategyList(m, asset, frame, bars["$asset/$frame"], strat, entitled, ::turn, { side = CLOSED }) { o -> if (!entitled) pay = true else if (o == SchoolStore.SMINE && SchoolStore.mineStrats(ctx).size < 2) side = LIST_SMINE else { show(o); side = CLOSED } } }
        LIST_SMINE -> { m -> MineList(m, Strategies.Group.entries.map { g -> stringResource(SchoolStore.group(g)) to Strategies.Id.entries.filter { it.group == g } }, SchoolStore.mineStrats(ctx), { stringResource(SchoolStore.name(it)) }, { "smine_" + it.name }, 2,
            stringResource(R.string.sch_t_m_min), { side = LIST_STRAT }) { on -> SchoolStore.setMineStrats(ctx, Strategies.Id.entries.filter { it in on }); tick++; show(SchoolStore.SMINE); side = CLOSED } }
        LIST_MINE -> { m -> MineList(m, ORDER.map { f -> stringResource(SchoolStore.family(f)) to Schools.Id.entries.filter { it.fam == f } }, SchoolStore.mine(ctx), { stringResource(SchoolStore.name(it)) }, { "mine_" + it.name }, 2,
            stringResource(R.string.sch_mine_min), { side = LIST_SCHOOLS }) { on -> SchoolStore.setMine(ctx, Schools.Id.entries.filter { it in on }); tick++; show(MINE); side = CLOSED } }
        LIST_IMINE -> { m -> MineList(m, SECTIONS.map { fs -> section(fs) to Indicators.Id.entries.filter { it.fam in fs } }, SchoolStore.mineInds(ctx), { SchoolStore.name(ctx, it) }, { "imine_" + it.name }, 3,
            stringResource(R.string.sch_i_mine_min), { side = LIST_IND }) { on -> SchoolStore.setMineInds(ctx, Indicators.Id.entries.filter { it in on }); tick++; show(IMINE); side = CLOSED } }
        LIST_IND -> { m -> IndicatorList(m, asset, open, inds, entitled, ::turn, { side = CLOSED }, { pay = true }, onMerge = { o ->
            if (!entitled) pay = true else if (o == IMINE && SchoolStore.mineInds(ctx).size < 2) side = LIST_IMINE else { show(o); side = CLOSED } }) { SchoolStore.setIndicators(ctx, it); tick++; if (open != IND) show(IND) } }
        else -> { m -> SchoolList(m, asset, open, entitled, ::turn, { side = CLOSED }) { o ->
            if (o == MINE && entitled && SchoolStore.mine(ctx).size < 2) side = LIST_MINE else if (!allowed(o)) pay = true else { show(o); side = CLOSED } } } }
    BackHandler(enabled = side == LIST_MINE || side == LIST_IMINE || side == LIST_SMINE) { side = if (side == LIST_MINE) LIST_SCHOOLS else if (side == LIST_SMINE) LIST_STRAT else LIST_IND }
    Box(Modifier.fillMaxSize().background(Color(0xFF07070A)).watermark(LocalWatermark.current)
        .windowInsetsPadding(WindowInsets.displayCutout).padding(horizontal = 10.dp, vertical = 8.dp).testTag("schools")) {
        val shown = if (open == IND || !allowed(open)) IND else open
        val read = (when (shown) { IALL -> Indicators.Id.entries.toList(); IMINE -> SchoolStore.mineInds(ctx); else -> inds }).filter { !it.coins || asset != "XAU" }
        if (alerts && entitled) AlertsPage(asset, frame, if (shown == IND) inds.firstOrNull()?.name ?: Indicators.Id.EMA.name else shown) { alerts = false }
        else if (open == SchoolStore.SALL || open == SchoolStore.SMINE) MixView(asset, frame, open == SchoolStore.SMINE, tick, !entitled, bars["$asset/$frame"], fail["$asset/$frame"], live, list, onAsset = { asset = it }, onFrame = { frame = it; SchoolStore.setFrame(ctx, it) },
            onList = { side = if (side == CLOSED) LIST_STRAT else CLOSED }, onRead = { side = CLOSED }, onClose = onClose, onRetry = { fail.remove("$asset/$frame"); again++ }, onPay = { pay = true }, onMine = { side = LIST_SMINE }, onChange = { tick++ })
        else if (ofStrategies(open)) StrategyView(asset, frame, SchoolStore.strategy(open)!!, !entitled, bars["$asset/$frame"], fail["$asset/$frame"], live, list, onAsset = { asset = it }, onFrame = { frame = it; SchoolStore.setFrame(ctx, it) },
            onList = { side = if (side == CLOSED) LIST_STRAT else CLOSED }, onRead = { side = CLOSED }, onClose = onClose, onRetry = { fail.remove("$asset/$frame"); again++ }, onPay = { pay = true })
        else if (ofIndicators(open)) IndicatorView(asset, frame, shown, read, entitled, bars, fail["$asset/$frame"], live, tick, list, onAsset = { asset = it }, onFrame = { frame = it; SchoolStore.setFrame(ctx, it) },
            onList = { side = if (side == CLOSED) LIST_IND else CLOSED }, onRead = { side = CLOSED }, onClose = onClose, onRetry = { fail.remove("$asset/$frame"); again++ }, onPay = { pay = true }, onMine = { side = LIST_IMINE }, onBell = bell, onNumbers = { tick++ })
        else {
            val ids = when (open) { ALL -> Schools.Id.entries.toList(); MINE -> SchoolStore.mine(ctx); else -> listOf(Schools.Id.valueOf(open)) }
            SchoolView(asset, frame, open, ids, !allowed(open), bars, fail["$asset/$frame"], live, tick, list, onAsset = { asset = it }, onFrame = { frame = it; SchoolStore.setFrame(ctx, it) },
                onList = { side = if (side == CLOSED) LIST_SCHOOLS else CLOSED }, onRead = { side = CLOSED }, onClose = onClose, onRetry = { fail.remove("$asset/$frame"); again++ }, onPay = { pay = true },
                onMine = { side = LIST_MINE }, onNumbers = { tick++ })
        }
    }
}

/** What stands beside the chart: the reading (the list is closed) or one of the lists. */
private const val CLOSED = 0
private const val LIST_SCHOOLS = 1
private const val LIST_IND = 2
private const val LIST_MINE = 3
private const val LIST_IMINE = 4
private const val LIST_STRAT = 5
private const val LIST_SMINE = 6

@Composable
private fun SideBox(m: Modifier, tab: Int, onOther: (Int) -> Unit, onClose: () -> Unit, foot: (@Composable () -> Unit)? = null, whole: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    Column(m.background(SCard).border(1.5.dp, H2Gold, RoundedCornerShape(14.dp)).padding(horizontal = 9.dp, vertical = 8.dp).testTag("side"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).background(Color(0xFF1C1C22), RoundedCornerShape(13.dp)).padding(3.dp)) {
                listOf(R.string.sch_i_tab_s, R.string.sch_i_tab_i, R.string.sch_t_tab).forEachIndexed { k, t -> val on = k == tab
                    FitText(stringResource(t), if (on) Color(0xFF111111) else SDim, 12.5.sp, Modifier.weight(if (k == 2) 1.35f else 1f).clip(RoundedCornerShape(10.dp)).background(if (on) H2Gold else Color.Transparent)
                        .clickable(role = Role.Tab) { if (!on) onOther(k) }.testTag("tab_$k").padding(vertical = 4.dp), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center) } }
            val close = stringResource(R.string.close)
            Text("✕", color = Color(0xFFCCCCCC), fontSize = 17.sp, modifier = Modifier.clickable(role = Role.Button, onClick = onClose).semantics { contentDescription = close }.testTag("side_close")
                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp))
        }
        if (whole) Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp), content = content) else Scrolled(Modifier.weight(1f), 5.dp, content = content)
        foot?.invoke()
    }
}

/** A list that scrolls, with a gold arrow while there is more below (owner 2026-12-27: «يظن أن القائمة الأولى فقط هي ما في التطبيق»). */
@Composable
private fun Scrolled(m: Modifier, gap: androidx.compose.ui.unit.Dp, inner: Modifier = Modifier, scroll: androidx.compose.foundation.ScrollState = rememberScrollState(), content: @Composable ColumnScope.() -> Unit) = Box(m) {
    val scope = androidx.compose.runtime.rememberCoroutineScope(); val more = stringResource(R.string.sch_more)
    Column(Modifier.fillMaxWidth().verticalScroll(scroll).then(inner), verticalArrangement = Arrangement.spacedBy(gap), content = content)
    if (scroll.maxValue != Int.MAX_VALUE && scroll.maxValue - scroll.value > 12) Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(44.dp).background(Brush.verticalGradient(listOf(Color.Transparent, SCard, SCard))))
    if (scroll.maxValue != Int.MAX_VALUE && scroll.maxValue - scroll.value > 12) Text("⬇", color = Color(0xFF1A1406), fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp)
        .clip(RoundedCornerShape(14.dp)).background(H2Gold).clickable(role = Role.Button) { scope.launch { scroll.animateScrollTo(scroll.value + scroll.viewportSize * 3 / 4) } }.semantics { contentDescription = more }
        .testTag("more").padding(horizontal = 14.dp, vertical = 3.dp))
}

/** The order of the groups in every list and in the result. */
private val ORDER_RESULT = listOf(Schools.Fam.TREND, Schools.Fam.MOMENTUM, Schools.Fam.VOLUME, Schools.Fam.STRUCTURE)
private val ORDER = listOf(Schools.Fam.STRUCTURE, Schools.Fam.TREND, Schools.Fam.MOMENTUM, Schools.Fam.VOLUME)      // the best known schools first

@Composable
private fun Head(s: String, note: String = "") = Row(Modifier.fillMaxWidth().padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
    T(s, H2Gold, 12.sp, Modifier.weight(1f), FontWeight.ExtraBold); if (note.isNotEmpty()) T(note, SDim, 10.sp) }

/** One name in a list: gold when it is on the chart. */
@Composable
private fun Item(name: String, on: Boolean, lock: Boolean, m: Modifier, check: Boolean = false, off: Boolean = false, tight: Boolean = false, role: Role = if (check) Role.Checkbox else Role.Button, onClick: () -> Unit) {
    val sh = RoundedCornerShape(10.dp)
    Row(m.heightIn(min = 34.dp).clip(sh).background(if (on) Color(0xFF2A220B) else Color(0xFF1A1A20)).border(if (on) 1.5.dp else 1.dp, if (on) H2Gold else SEdge, sh)
        .clickable(enabled = !off, role = role, onClick = onClick).padding(horizontal = if (tight) 5.dp else 9.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        FitText(name + if (lock) " 🔒" else "", if (on) H2Gold else if (off) Color(0xFF66666E) else Color.White, if (tight) 11.5.sp else 12.5.sp, Modifier.weight(1f), fontWeight = FontWeight.Bold,
            textAlign = if (tight) TextAlign.Center else null, minSize = if (tight) 8.sp else 9.sp)
        if (check && on) T("✓", H2Gold, 12.sp, w = FontWeight.Black)
    }
}

/** «ادمج الكل» and «مزيجي», the same on both lists. */
@Composable
private fun MergeButtons(all: Boolean, mine: Boolean, entitled: Boolean, tag: String, onAll: () -> Unit, extra: String = "", onMine: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        val sh = RoundedCornerShape(10.dp); val lock = if (entitled) "" else " 🔒"
        Box(Modifier.weight(1.4f).heightIn(min = 34.dp).clip(sh).background(Brush.horizontalGradient(listOf(Color(0xFF5B34A8), Color(0xFF9C7A1E)))).border(1.5.dp, if (all) H2Gold else Color.Transparent, sh)
            .clickable(role = Role.Button) { onAll() }.testTag(tag + "_all").padding(horizontal = 6.dp), contentAlignment = Alignment.Center) { FitText("🧠 " + stringResource(R.string.sch_merge_s) + extra + lock, Color.White, 12.5.sp, fontWeight = FontWeight.ExtraBold) }
        Box(Modifier.weight(1f).heightIn(min = 34.dp).clip(sh).background(if (mine) Color(0xFF2A220B) else Color.Transparent).border(1.dp, H2Gold, sh).clickable(role = Role.Button) { onMine() }
            .testTag(tag + "_mine").padding(horizontal = 6.dp), contentAlignment = Alignment.Center) { FitText("⭐ " + stringResource(R.string.sch_mine) + lock, H2Gold, 12.5.sp, fontWeight = FontWeight.ExtraBold) }
    }
}

@Composable
private fun SchoolList(m: Modifier, asset: String, open: String, entitled: Boolean, onOther: (Int) -> Unit, onClose: () -> Unit, onOpen: (String) -> Unit) = SideBox(m, 0, onOther, onClose) {
    MergeButtons(open == ALL, open == MINE, entitled, "sch", { onOpen(ALL) }) { onOpen(MINE) }
    ORDER.forEach { f -> Head(stringResource(SchoolStore.family(f)))
        Schools.Id.entries.filter { it.fam == f }.chunked(2).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            row.forEach { id -> val off = id.coins && asset == "XAU"
                Item(stringResource(SchoolStore.name(id)), open == id.name, !entitled && !id.free, Modifier.weight(1f).testTag("sch_" + id.name), off = off) { onOpen(id.name) } }
            if (row.size < 2) Spacer(Modifier.weight(1f)) } } }
    if (asset == "XAU") T(stringResource(R.string.sch_n_flow) + ": " + stringResource(R.string.sch_i_coins), SDim, 10.5.sp)
}

/** «مزيجي»: the trader ticks schools or indicators, any number; the merge appears when saved. */
@Composable
private fun <X> MineList(m: Modifier, all: List<Pair<String, List<X>>>, start: List<X>, name: @Composable (X) -> String, tag: (X) -> String, cols: Int, few: String, onBack: () -> Unit, onSave: (Set<X>) -> Unit) {
    var on by remember { mutableStateOf(start.toSet()) }
    Column(m.background(SCard).border(1.5.dp, H2Gold, RoundedCornerShape(14.dp)).padding(horizontal = 9.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { T("⭐ " + stringResource(R.string.sch_mine), H2Gold, 15.sp, Modifier.weight(1f), FontWeight.Black)
            val close = stringResource(R.string.close)
            Text("✕", color = Color(0xFFCCCCCC), fontSize = 17.sp, modifier = Modifier.clickable(role = Role.Button, onClick = onBack).semantics { contentDescription = close }.padding(horizontal = 8.dp, vertical = 6.dp)) }
        Scrolled(Modifier.weight(1f), 5.dp) {
            all.forEach { (h, l) -> Head(h)
                l.chunked(cols).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    row.forEach { x -> Item(name(x), x in on, false, Modifier.weight(1f).testTag(tag(x)), check = cols < 3, tight = cols > 2, role = Role.Checkbox) { on = if (x in on) on - x else on + x } }
                    repeat(cols - row.size) { Spacer(Modifier.weight(1f)) } } } } }
        if (on.size < 2) T(few, SDim, 11.5.sp)
        else Text(stringResource(R.string.sch_mine_save), color = Color(0xFF1A1406), fontFamily = Cairo, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(H2Gold).clickable(role = Role.Button) { onSave(on) }.testTag("mine_save").padding(vertical = 5.dp))
    }
}

/** The headings of the indicators. */
private val SECTIONS = listOf(listOf(Indicators.Fam.TREND), listOf(Indicators.Fam.MOMENTUM), listOf(Indicators.Fam.VOLUME), listOf(Indicators.Fam.STRENGTH, Indicators.Fam.VOLATILITY))
@Composable
private fun section(fs: List<Indicators.Fam>) = stringResource(if (fs.size > 1) R.string.sch_i_s_other else SchoolStore.family(fs[0]))

/** Every touch puts an indicator on the chart or takes it away. */
@Composable
private fun IndicatorList(m: Modifier, asset: String, open: String, on: List<Indicators.Id>, entitled: Boolean, onOther: (Int) -> Unit, onRead: () -> Unit, onPay: () -> Unit, onMerge: (String) -> Unit, onSet: (List<Indicators.Id>) -> Unit) {
    val ctx = LocalContext.current
    var full by remember { mutableStateOf(false) }
    SideBox(m, 1, onOther, onRead, foot = {
        if (full) T(SchoolStore.say(ctx, R.string.sch_i_full, Indicators.MAX), Color(0xFFFFC878), 11.sp)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(SchoolStore.say(ctx, R.string.sch_i_read, on.size, Indicators.MAX), color = Color(0xFF1A1406), fontFamily = Cairo, fontWeight = FontWeight.ExtraBold, fontSize = 12.5.sp, maxLines = 1, textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).background(H2Gold).clickable(role = Role.Button, onClick = onRead).testTag("ind_go").padding(vertical = 5.dp))
            Chip(stringResource(R.string.sch_i_clear), false) { full = false; onSet(emptyList()) } }
    }) {
        MergeButtons(open == IALL, open == IMINE, entitled, "ind", { onMerge(IALL) }) { onMerge(IMINE) }
        SECTIONS.forEach { fs ->
            Head(section(fs), if (fs[0] == Indicators.Fam.VOLUME) stringResource(R.string.sch_i_coins) else "")
            Indicators.Id.entries.filter { it.fam in fs }.chunked(3).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { id -> val lock = !entitled && !id.free; val off = id.coins && asset == "XAU"
                    Item(SchoolStore.name(ctx, id), id in on, lock, Modifier.weight(1f).testTag("ind_" + id.name), tight = true, off = off, role = Role.Checkbox) {
                        if (lock) onPay() else if (id in on) { full = false; onSet(on - id) } else if (on.size >= Indicators.MAX) full = true
                        else onSet(Indicators.Id.entries.filter { it in on || it == id }) } }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) } } }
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

/** Out of the screen (the ✕ of the list only closes the list). */
@Composable
private fun Leave(onClose: () -> Unit) { val t = stringResource(R.string.close)
    Chip(if (androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl) "→" else "←", false, Modifier.semantics { contentDescription = t }.testTag("leave"), onClick = onClose) }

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
    val ask = stringResource(R.string.sch_why).trim().takeLast(1)      // «؟» or "?", as the language writes it
    // the chart itself is always left (old) to right (new)
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr) {
        Canvas(Modifier.fillMaxSize().testTag("sch_chart").onSizeChanged { area = it.width.toFloat() to it.height.toFloat() }
            .pointerInput(b, v) { detectTransformGestures { _, pan, zoom, _ -> val s = g?.step ?: return@detectTransformGestures
                v.count = (v.count / zoom).coerceIn(30f, b.n.toFloat()); v.back = (v.back + pan.x / s).coerceIn(0f, (b.n - v.count.toInt()).coerceAtLeast(0).toFloat()) } }
            .pointerInput(b, draws, panels, v) { detectTapGestures(onDoubleTap = { v.count = SHOWN.toFloat(); v.back = 0f }) { p ->
                onWhy(g?.let { SchoolPainter.hit(it, b, draws, p.x, p.y, panels) }) } }) {
            geo?.let { q -> drawIntoCanvas { SchoolPainter.draw(it.nativeCanvas, q, b, draws, osc, live, why, face, daily, panels, ask) } }
        }
    }
}

@Composable
private fun SchoolView(asset: String, frame: String, key: String, ids: List<Schools.Id>, locked: Boolean, bars: Map<String, Schools.Bars>, fail: ErrorKind?, live: Double?, tick: Int, list: (@Composable (Modifier) -> Unit)?,
                       onAsset: (String) -> Unit, onFrame: (String) -> Unit, onList: () -> Unit, onRead: () -> Unit, onClose: () -> Unit, onRetry: () -> Unit, onPay: () -> Unit, onMine: () -> Unit, onNumbers: () -> Unit) {
    val ctx = LocalContext.current
    val single = ids.singleOrNull()?.takeIf { key != MINE && key != ALL }
    val title = stringResource(when { single != null -> SchoolStore.name(single); key == MINE -> R.string.sch_mine; else -> R.string.sch_merge_s })
    // every frame is read by the same rules; the candles of the open one are drawn
    class Read(val b: Schools.Bars, val one: Schools.Result?, val all: Schools.Merged?) { val vote get() = one?.vote ?: all!!.lean }
    fun read(f: String): Read? { val b = bars["$asset/$f"]?.let { it.slice(maxOf(0, it.n - READ), it.n) } ?: return null
        val r = ids.map { Schools.read(it, b, f, SchoolStore.own(ctx, it)) }
        return if (single != null) Read(b, r.first(), null) else Read(b, null, Schools.merge(r, b, if (key == ALL) Indicators.Id.entries.map { Indicators.read(it, b, f, SchoolStore.own(ctx, it)) } else emptyList())) }
    // a reading carries the name of what it was made for: the last school's words never stand under the next one's title
    val want = "$asset/$key/$tick/" + ids.joinToString(",")
    val made by produceState<Pair<String, Map<String, Read>>>("" to emptyMap(), want, locked, SchoolStore.FRAMES.map { bars["$asset/$it"] }) {
        if (locked) { value = want to emptyMap(); return@produceState }
        val out = LinkedHashMap<String, Read>()       // the open frame first, so it is there at once
        for (f in listOf(frame) + (SchoolStore.FRAMES - frame)) { withContext(Dispatchers.Default) { read(f) }?.let { out[f] = it }; value = want to out.toMap() } }
    val reads = if (made.first == want) made.second else emptyMap()
    val now = reads[frame]?.takeIf { bars["$asset/$frame"] != null }
    val draws = remember(now) { now?.one?.draws ?: now?.all?.let { SchoolStore.draws(ctx, it) }.orEmpty() }
    val strips = remember(now) { listOfNotNull(now?.one?.panel) }
    var why by remember(now) { mutableStateOf<Schools.Draw?>(null) }
    var numbers by remember { mutableStateOf(false) }
    var test by remember { mutableStateOf(false) }
    val view = remember(asset, frame) { ChartView() }
    if (numbers && single != null) NumbersDialog(single, { numbers = false }) { onNumbers() }
    if (SHOW_TEST && test && single != null) TestDialog(asset, frame, single) { test = false }

    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("☰ " + stringResource(R.string.sch_b_s), list != null, Modifier.testTag("menu"), onClick = onList)
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AssetMenu(asset, onAsset)
                SchoolStore.FRAMES.forEach { f -> Chip(stringResource(SchoolStore.frameName(f)), f == frame, tab = true) { onFrame(f) } }
            }
            if (now != null) Chip(stringResource(R.string.sch_share), false) {
                val n = view.count.toInt().coerceIn(30, now.b.n)
                SchoolStore.share(ctx, asset, frame, title, summary(ctx, now.one, now.all), now.b, draws, now.one?.osc, live, now.b.n - n, n, strips) }
            Leave(onClose)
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
                    now == null && bars["$asset/$frame"] != null -> { val b = remember(bars["$asset/$frame"]) { bars.getValue("$asset/$frame").let { it.slice(maxOf(0, it.n - READ), it.n) } }
                        LiveChart(b, emptyList(), null, emptyList(), live, null, SchoolStore.daily(frame), face, view) {} }
                    now == null -> Column(horizontalAlignment = Alignment.CenterHorizontally) { CircularProgressIndicator(color = H2Gold); T(stringResource(R.string.sch_loading), SDim) }
                    else -> LiveChart(now.b, draws, now.one?.osc, strips, live, why, SchoolStore.daily(frame), face, view) { why = it; if (it != null) onRead() }
                }
            }
            if (list != null) list(Modifier.width(270.dp).fillMaxHeight().clip(RoundedCornerShape(14.dp)))
            else Scrolled(Modifier.width(270.dp).fillMaxHeight().clip(RoundedCornerShape(14.dp)).background(SCard).border(1.dp, SEdge, RoundedCornerShape(14.dp)), 5.dp,
                Modifier.padding(horizontal = 12.dp, vertical = 9.dp), rememberScrollState()) {
                if (now?.all == null) Row(verticalAlignment = Alignment.CenterVertically) {
                    T(title, H2Gold, 16.sp, Modifier.weight(1f), FontWeight.Black)
                    if (now != null && (now.one == null || now.one.seen)) T(stringResource(SchoolStore.view(now.vote)), tone(now.vote), 14.sp, w = FontWeight.ExtraBold)
                }
                why?.let { q -> Column(Modifier.fillMaxWidth().background(Color(0xFF2A230E), RoundedCornerShape(10.dp)).border(1.dp, H2Gold, RoundedCornerShape(10.dp)).padding(8.dp)) {
                    T(stringResource(R.string.sch_why) + if (q.label.isEmpty()) "" else "  " + ltr(q.label), H2Gold, 13.sp, w = FontWeight.Bold)
                    T(SchoolStore.text(ctx, q.why), z = 12.5.sp) } }
                if (now != null) {
                    now.one?.let { r -> if (!r.seen) T(stringResource(R.string.sch_nothing), SDim, w = FontWeight.Bold)
                        r.say.forEach { T(SchoolStore.text(ctx, it), z = 12.5.sp) }; r.cancel?.let { T(SchoolStore.text(ctx, it), Color(0xFFFFC878), 12.sp) } }
                    now.all?.let { T((if (key == MINE) "⭐ $title" else "🧠 $title · " + stringResource(R.string.sch_g_both)), SDim, 11.sp); MergedPanel(it, now.b.v != null) }
                    // one line that compares the frames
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
    return listOfNotNull(SchoolStore.headline(ctx, all!!) to H2Gold.toArgb(), z(R.string.sch_meet_res, all.resistance, SDn), z(R.string.sch_meet_sup, all.support, SUp))
}

/** The result (owner 2026-12-26, mockup «نعم»): how many groups agree, each group's answer, what disagrees, and the prices. */
@Composable
private fun MergedPanel(m: Schools.Merged, volume: Boolean) {
    val ctx = LocalContext.current
    var open by remember { mutableStateOf<Schools.Fam?>(null) }
    T(SchoolStore.headline(ctx, m), if (m.lean == 0) H2Gold else tone(m.lean), 16.sp, w = FontWeight.Black)
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { m.fams.values.sortedDescending().forEach { v -> Box(Modifier.weight(1f).height(8.dp).background(if (v == 0) Color(0xFF55555E) else tone(v), RoundedCornerShape(4.dp))) } }
    ORDER_RESULT.forEach { f -> val v = m.fams[f] ?: return@forEach
        Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { open = if (open == f) null else f }.testTag("grp_" + f.name)) {
            Row(Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                T(stringResource(SchoolStore.family(f)), z = 13.sp, w = FontWeight.Bold); Spacer(Modifier.width(6.dp))
                T(stringResource(SchoolStore.question(f)), SDim, 10.5.sp, Modifier.weight(1f)); T(stringResource(SchoolStore.view(v)), tone(v), 12.5.sp, w = FontWeight.Bold) }
            if (open == f) m.voices.getValue(f).forEach { x -> Row(Modifier.padding(start = 10.dp)) { T(x.school?.let { stringResource(SchoolStore.name(it)) } ?: SchoolStore.name(ctx, x.ind!!), Color(0xFFD8D8DC), 11.sp, Modifier.weight(1f))
                T(stringResource(SchoolStore.view(x.vote)), tone(x.vote), 11.sp) } }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF26221A))) } }
    val sh = RoundedCornerShape(10.dp)
    if (m.notes.isEmpty()) T(stringResource(R.string.sch_g_ok), SDim, 11.5.sp)
    else Column(Modifier.fillMaxWidth().background(Color(0xFF2A1F0D), sh).border(1.dp, Color(0xFFC98A2B), sh).padding(horizontal = 9.dp, vertical = 5.dp)) { m.notes.forEach { T("⚠ " + SchoolStore.text(ctx, it), Color(0xFFFFC878), 12.sp) } }
    @Composable
    fun place(id: Int, z: Schools.Meet?, c: Color) =
        Column(Modifier.fillMaxWidth().background(c.copy(alpha = 0.10f), sh).border(1.dp, c.copy(alpha = 0.6f), sh).padding(horizontal = 9.dp, vertical = 5.dp)) {
            T(stringResource(id) + if (z == null) "" else ": " + ltr(Assets.fmt(z.lo, true) + " – " + Assets.fmt(z.hi, true)), c, 12.5.sp, w = FontWeight.Bold)
            T(if (z == null) stringResource(R.string.sch_meet_none) else stringResource(R.string.sch_seen_by, z.schools.map { stringResource(SchoolStore.name(it)) }.joinToString(" · ")), SDim, 11.sp) }
    place(R.string.sch_meet_res, m.resistance, SDn)
    place(R.string.sch_meet_sup, m.support, SUp)
    if (!volume) T(stringResource(R.string.sch_g_gold), SDim, 11.sp)
    T("👆 " + stringResource(R.string.sch_g_open), SDim, 10.5.sp)
    T(stringResource(R.string.sch_g_note), SDim, 10.5.sp)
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

// ---------------------------------------------------------------- «استراتيجيات» (owner 2026-12-27, mockup «نعم»)
/** Four groups, each whole on the screen; beside every name how many of its conditions are met now. */
@Composable
private fun StrategyList(m: Modifier, asset: String, frame: String, b: Schools.Bars?, open: String, entitled: Boolean, onOther: (Int) -> Unit, onClose: () -> Unit, onOpen: (String) -> Unit) {
    val ctx = LocalContext.current; val on = SchoolStore.strategy(open); var group by rememberSaveable { mutableStateOf(on?.group ?: Strategies.Group.TREND) }
    val now by produceState<Map<Strategies.Id, Strategies.Out>>(emptyMap(), asset, frame, b) { value = emptyMap()
        if (b != null) value = withContext(Dispatchers.Default) { val x = Strategies.Lines(b, frame); Strategies.Id.entries.associateWith { Strategies.read(it, b, asset, frame, x, draw = false) } } }
    // how many of all completed in the last three candles, said on the button itself
    val near by produceState("", asset, frame, b, entitled) { value = ""
        if (b != null && entitled && b.n >= Strategies.MIN_BARS) value = withContext(Dispatchers.Default) { val j = Strategies.Judged(Strategies.Lines(b, frame), asset, frame, b.n - Strategies.WINDOW)
            " · " + SchoolStore.say(ctx, R.string.sch_t_m_of, java.lang.Long.bitCount(j.near(b.n - 1)), j.ids.size) } }
    SideBox(m, 2, onOther, onClose, foot = { MergeButtons(open == SchoolStore.SALL, open == SchoolStore.SMINE, entitled, "st", { onOpen(SchoolStore.SALL) }, near) { onOpen(SchoolStore.SMINE) } }, whole = true) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { Strategies.Group.entries.forEach { g -> val sel = g == group
            Column(Modifier.weight(1f).clickable(role = Role.Tab) { group = g }.testTag("st_g_" + g.name)) {
                FitText(stringResource(SchoolStore.group(g)), if (sel) H2Gold else SDim, 12.sp, Modifier.fillMaxWidth().padding(vertical = 3.dp), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, minSize = 8.sp)
                Box(Modifier.fillMaxWidth().height(2.dp).background(if (sel) H2Gold else Color(0xFF2A2A30))) } } }
        // the rows take the height there is, so that no name of a group hides under the edge (owner 2026-12-27)
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.weight(1f)) { val key = maxHeight >= 160.dp; val tall = ((maxHeight - (if (key) 18.dp else 0.dp) - 16.dp) / 5).coerceIn(18.dp, 32.dp)
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Strategies.Id.entries.filter { it.group == group }.chunked(2).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            row.forEach { id -> val o = now[id]; val sel = id == on; val off = !id.fits(asset, frame); val sh = RoundedCornerShape(10.dp)
                Row(Modifier.weight(1f).height(tall).clip(sh).background(if (sel) Color(0xFF2A220B) else Color(0xFF1A1A20)).border(if (sel) 1.5.dp else 1.dp, if (sel) H2Gold else SEdge, sh)
                    .clickable(role = Role.Button) { onOpen(SchoolStore.ST + id.name) }.testTag("st_" + id.name).padding(horizontal = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    FitText(stringResource(SchoolStore.name(id)) + if (entitled) "" else " 🔒", if (sel) H2Gold else if (off) Color(0xFF66666E) else Color.White, 12.sp, Modifier.weight(1f), fontWeight = FontWeight.Bold, minSize = 8.sp)
                    if (entitled && o?.ready == true) T(when (o.state) { Strategies.State.READY -> "✓"; Strategies.State.RUNNING -> "●"; else -> ltr("${o.met}/${o.conds.size}") },
                        when (o.state) { Strategies.State.READY -> SUp; Strategies.State.RUNNING -> H2Gold; else -> SDim }, 11.sp, Modifier.padding(start = 4.dp), FontWeight.Black) } }
            if (row.size < 2) Spacer(Modifier.weight(1f)) } }
        if (key) { Spacer(Modifier.weight(1f)); T(stringResource(R.string.sch_t_key), SDim, 9.5.sp, Modifier.fillMaxWidth(), a = TextAlign.Center) } } }
    }
}

@Composable
private fun StrategyView(asset: String, frame: String, id: Strategies.Id, locked: Boolean, b: Schools.Bars?, fail: ErrorKind?, live: Double?, list: (@Composable (Modifier) -> Unit)?, onAsset: (String) -> Unit, onFrame: (String) -> Unit,
                         onList: () -> Unit, onRead: () -> Unit, onClose: () -> Unit, onRetry: () -> Unit, onPay: () -> Unit) {
    val ctx = LocalContext.current; val title = stringResource(SchoolStore.name(id)); val want = "$asset/$frame/$id"; val fits = id.fits(asset, frame)
    class Read(val b: Schools.Bars, val o: Strategies.Out, val strip: Indicators.Panel?)
    val made by produceState<Pair<String, Read>?>(null, want, b, locked) { if (b == null || locked) { value = null; return@produceState }
        value = want to withContext(Dispatchers.Default) { val x = Strategies.Lines(b, frame); val o = Strategies.read(id, b, asset, frame, x); Read(b, o, if (o.ready) Strategies.strip(id, x) else null) } }
    val now = made?.takeIf { it.first == want }?.second
    // the past: read once for each asset, frame and strategy; [Past.n] = -1 when it could not be loaded
    val past by produceState<Pair<String, Strategies.Past?>?>(null, want, locked, b != null) { if (locked || b == null || !fits) return@produceState
        value = want to try { val l = withContext(Dispatchers.IO) { LocalDecision.schoolPast(asset, frame) }; withContext(Dispatchers.Default) { Strategies.past(id, l, asset, frame) } } catch (_: ApiException) { null } }
    val plan = now?.o?.plan
    val draws = remember(now) { now?.o?.draws.orEmpty() + planBands(ctx, plan, now?.o?.zone) }
    val strips = remember(now) { listOfNotNull(now?.strip) }
    var why by remember(now) { mutableStateOf<Schools.Draw?>(null) }
    val scroll = rememberScrollState(); LaunchedEffect(why) { if (why != null) scroll.animateScrollTo(0) }; LaunchedEffect(want) { scroll.scrollTo(0) }
    val view = remember(asset, frame) { ChartView() }
    fun state(o: Strategies.Out) = when (o.state) { Strategies.State.READY -> ctx.getString(R.string.sch_t_ready); Strategies.State.RUNNING -> SchoolStore.say(ctx, R.string.sch_t_ago, o.ago); else -> SchoolStore.say(ctx, R.string.sch_t_met, o.met, o.conds.size) }
    StrategyShell(asset, frame, b, now?.b, fail, live, list, draws, strips, why, { why = it }, view, scroll, onAsset, onFrame, onList, onRead, onClose, onRetry,
        onShare = now?.takeIf { it.o.ready }?.let { r -> { count -> val n = count.coerceIn(30, r.b.n)
            SchoolStore.share(ctx, asset, frame, title, listOfNotNull(state(r.o) to H2Gold.toArgb(), pastLine(ctx, past?.second, frame)?.let { it to android.graphics.Color.WHITE }), r.b, draws, null, live, r.b.n - n, n, strips) } }) {
                Row(verticalAlignment = Alignment.CenterVertically) { FitText(title, H2Gold, 15.sp, Modifier.weight(1f), fontWeight = FontWeight.Black)
                    now?.o?.takeIf { it.ready }?.let { o -> T(if (o.state == Strategies.State.WAIT) ltr("${o.met}/${o.conds.size}") else "✓ " + ltr("${o.conds.size}/${o.conds.size}"), if (o.state == Strategies.State.WAIT) Color.White else SUp, 14.sp, w = FontWeight.Black) } }
                if (locked) Chip("🔒 " + stringResource(R.string.sch_t_b), true, Modifier.fillMaxWidth(), onClick = onPay)
                else if (!fits) T(if (id.coins && asset == "XAU") stringResource(R.string.sch_i_coins) else ctx.getString(R.string.sch_t_frames, id.frames.orEmpty().map { ctx.getString(SchoolStore.frameName(it)) }.joinToString(" · ")), z = 13.sp)
                else if (now != null && !now.o.ready) T(stringResource(R.string.sch_few), z = 13.sp)
                else if (now != null) { val o = now.o
                    why?.let { q -> Column(Modifier.fillMaxWidth().background(Color(0xFF2A230E), RoundedCornerShape(10.dp)).border(1.dp, H2Gold, RoundedCornerShape(10.dp)).padding(8.dp)) {
                        T(stringResource(R.string.sch_why) + if (q.label.isEmpty()) "" else "  " + q.label, H2Gold, 13.sp, w = FontWeight.Bold); T(SchoolStore.text(ctx, q.why), z = 12.5.sp) } }
                    val soft = Modifier.fillMaxWidth().background(Color(0xFF1B1B21), RoundedCornerShape(9.dp)).padding(horizontal = 8.dp, vertical = 3.dp)
                    if (plan != null) { T(state(o), if (o.state == Strategies.State.READY) SUp else H2Gold, 12.5.sp, soft, FontWeight.Bold, TextAlign.Center)
                        PlanRows(plan, o.zone!!, asset, live ?: now.b.c.last()) }
                    else o.conds.forEach { c -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text(if (c.ok) "✓" else "…", color = Color.White, fontSize = 10.sp, lineHeight = 17.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center, modifier = Modifier.width(17.dp).height(17.dp).background(if (c.ok) Color(0xFF1C6B3C) else Color(0xFF4A4A50), RoundedCornerShape(9.dp)))
                        T(IndicatorAlerts.rtl(ctx, SchoolStore.text(ctx, c.say)), if (c.ok) Color.White else H2Gold, 12.sp, Modifier.weight(1f)) } }
                    if (plan == null) T(stringResource(R.string.sch_t_wait), z = 12.sp, m = soft, a = TextAlign.Center)
                    // what the same rule did before, losses included
                    PastCard(past?.takeIf { it.first == want }?.let { it.second to true }, frame)
                    T(stringResource(R.string.sch_t_ratio) + " · " + stringResource(R.string.sch_t_rises), SDim, 10.5.sp)
                    if (plan != null) o.conds.forEach { c -> T("✓ " + SchoolStore.text(ctx, c.say), Color(0xFFD8D8DC), 11.sp) }
                    T(stringResource(R.string.sch_closed), SDim, 10.5.sp)
                }
    }
}

/** The bar on top, the live chart and the box beside it: the same for one strategy and for a mix. */
@Composable
private fun StrategyShell(asset: String, frame: String, b: Schools.Bars?, shown: Schools.Bars?, fail: ErrorKind?, live: Double?, list: (@Composable (Modifier) -> Unit)?, draws: List<Schools.Draw>, strips: List<Indicators.Panel>,
                          why: Schools.Draw?, onWhy: (Schools.Draw?) -> Unit, view: ChartView, scroll: androidx.compose.foundation.ScrollState, onAsset: (String) -> Unit, onFrame: (String) -> Unit, onList: () -> Unit, onRead: () -> Unit,
                          onClose: () -> Unit, onRetry: () -> Unit, onShare: ((Int) -> Unit)?, panel: @Composable ColumnScope.() -> Unit) {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("☰ " + stringResource(R.string.sch_t_b), list != null, Modifier.testTag("menu"), onClick = onList)
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AssetMenu(asset, onAsset)
                SchoolStore.FRAMES.forEach { f -> Chip(stringResource(SchoolStore.frameName(f)), f == frame, tab = true) { onFrame(f) } } }
            if (onShare != null) Chip(stringResource(R.string.sch_share), false) { onShare(view.count.toInt()) }
            Leave(onClose)
        }
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val face = remember { try { ResourcesCompat.getFont(ctx, R.font.cairo_bold) } catch (_: Exception) { null } }
            Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(14.dp)).background(Color(0xFF0B0C10)), contentAlignment = Alignment.Center) {
                when {
                    b == null && fail != null -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(16.dp)) {
                        T(stringResource(if (fail == ErrorKind.BAD_GOLD_KEY) R.string.sch_key else R.string.sch_err), z = 14.sp, a = TextAlign.Center)
                        Chip(stringResource(R.string.sch_retry), true, onClick = onRetry) }
                    b == null -> Column(horizontalAlignment = Alignment.CenterHorizontally) { CircularProgressIndicator(color = H2Gold); T(stringResource(R.string.sch_loading), SDim) }
                    else -> LiveChart(shown ?: b, draws, null, strips, live, why, SchoolStore.daily(frame), face, view) { onWhy(it); if (it != null) onRead() }
                }
            }
            if (list != null) list(Modifier.width(270.dp).fillMaxHeight().clip(RoundedCornerShape(14.dp)))
            else Scrolled(Modifier.width(270.dp).fillMaxHeight().clip(RoundedCornerShape(14.dp)).background(SCard).border(1.dp, SEdge, RoundedCornerShape(14.dp)), 4.dp,
                Modifier.padding(horizontal = 12.dp, vertical = 8.dp), scroll) {
                panel()
                T(stringResource(R.string.sch_foot), SDim, 10.sp)
            }
        }
    }
}

private fun planBands(ctx: android.content.Context, plan: Strategies.Trade?, zone: Pair<Double, Double>?): List<Schools.Draw> { val p = plan ?: return emptyList(); val z = zone ?: return emptyList()
    val up = Schools.Msg(R.string.sch_t_w_target); val dn = Schools.Msg(R.string.sch_t_w_cancel)
    return listOf(Schools.Band(p.bar, p.entry, p.target, Schools.Tone.UP, ctx.getString(R.string.sch_t_target), up, must = true), Schools.Band(p.bar, p.stop, z.first, Schools.Tone.DOWN, "", dn, must = true),
        Schools.Band(p.bar, z.first, z.second, Schools.Tone.GOLD, "", up, must = true)) }

private fun pastLine(ctx: android.content.Context, p: Strategies.Past?, frame: String) = p?.takeIf { it.n >= Strategies.FEW }?.let { SchoolStore.say(ctx, R.string.sch_t_past, it.n, Schools.Msg(SchoolStore.frameName(frame))) + ": " +
    SchoolStore.say(ctx, R.string.sch_t_hit, it.hit) + " · " + SchoolStore.say(ctx, R.string.sch_t_stopped, it.n - it.hit) }

/** Entry zone, target, and where the idea is cancelled. */
@Composable
private fun PlanRows(plan: Strategies.Trade, z: Pair<Double, Double>, asset: String, px: Double) { val risk = plan.entry - plan.stop
    @Composable
    fun row(k: Int, v: String, c: Color) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { T(stringResource(k), z = 12.5.sp, m = Modifier.weight(1f)); T(ltr(v), c, 14.sp, w = FontWeight.Black) }
    row(R.string.sch_t_zone, edgeText(z.first, asset) + " – " + edgeText(z.second, asset), H2Gold); row(R.string.sch_t_target, edgeText(plan.target, asset), SUp); row(R.string.sch_t_cancel, edgeText(plan.stop, asset), SDn)
    if (px > z.second + 0.1 * risk || px < z.first - 0.1 * risk) T(stringResource(R.string.sch_t_far), Color(0xFFFFC878), 11.5.sp) }

/** What the same rule did before, losses included. null: still counting; its Past null: could not be loaded. */
@Composable
private fun PastCard(got: Pair<Strategies.Past?, Boolean>?, frame: String) { val ctx = LocalContext.current
    Column(Modifier.fillMaxWidth().background(Color(0xFF17171C), RoundedCornerShape(10.dp)).padding(horizontal = 9.dp, vertical = 5.dp).testTag("st_past"), verticalArrangement = Arrangement.spacedBy(2.dp)) { val q = got?.first
        if (got == null) T(stringResource(R.string.sch_t_counting), SDim, 11.5.sp) else if (q == null) T(stringResource(R.string.sch_t_nopast), SDim, 11.5.sp)
        else if (q.n < Strategies.FEW) T(SchoolStore.say(ctx, R.string.sch_t_few, q.n), SDim, 11.5.sp)
        else { Row(verticalAlignment = Alignment.CenterVertically) { T(SchoolStore.say(ctx, R.string.sch_t_past, q.n, Schools.Msg(SchoolStore.frameName(frame))), z = 11.5.sp, m = Modifier.weight(1f), w = FontWeight.Bold)
                T(stringResource(SchoolStore.pastWord(q)), if (q.word > 0) SUp else if (q.word < 0) SDn else Color.White, 12.sp, w = FontWeight.Black) }
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(7.dp))) { FitText(SchoolStore.say(ctx, R.string.sch_t_hit, q.hit), Color.White, 11.sp, Modifier.weight(q.hit.coerceIn(q.n * 3 / 10, q.n * 7 / 10).toFloat()).background(Color(0xFF1C6B3C)).padding(vertical = 2.dp), textAlign = TextAlign.Center, minSize = 7.sp)
                FitText(SchoolStore.say(ctx, R.string.sch_t_stopped, q.n - q.hit), Color.White, 11.sp, Modifier.weight((q.n - q.hit).coerceIn(q.n * 3 / 10, q.n * 7 / 10).toFloat()).background(Color(0xFF6B1D20)).padding(vertical = 2.dp), textAlign = TextAlign.Center, minSize = 7.sp) }
            T(SchoolStore.say(ctx, R.string.sch_t_any, q.any), SDim, 10.5.sp); T(stringResource(R.string.sch_t_notyet), SDim, 10.5.sp) } }
}

/** «ادمج الكل» and «مزيجي»: how many strategies completed in the last three candles, and one plan when enough did. */
@Composable
private fun MixView(asset: String, frame: String, mine: Boolean, tick: Int, locked: Boolean, b: Schools.Bars?, fail: ErrorKind?, live: Double?, list: (@Composable (Modifier) -> Unit)?, onAsset: (String) -> Unit, onFrame: (String) -> Unit,
                    onList: () -> Unit, onRead: () -> Unit, onClose: () -> Unit, onRetry: () -> Unit, onPay: () -> Unit, onMine: () -> Unit, onChange: () -> Unit) {
    val ctx = LocalContext.current; val title = stringResource(if (mine) R.string.sch_mine else R.string.sch_merge_s); val place = "$asset/$frame"
    val own = remember(tick) { SchoolStore.mineStrats(ctx) }; val picked = if (mine) own else Strategies.Id.entries.toList(); val fit = picked.filter { it.fits(asset, frame) }
    val need = if (mine) remember(tick) { SchoolStore.need(ctx) }.coerceIn(2, maxOf(2, fit.size)) else Strategies.ALL_NEED; val few = fit.size < 2; val want = "$place/$need/" + fit.joinToString(",")
    // every strategy judged once; another mix is then only counted again
    val judged by produceState<Pair<String, Strategies.Judged?>?>(null, place, b, locked) { value = if (b == null || locked) null else place to (if (b.n < Strategies.MIN_BARS) null else withContext(Dispatchers.Default) { Strategies.Judged(Strategies.Lines(b, frame), asset, frame) }) }
    val long by produceState<Pair<String, Strategies.Judged?>?>(null, place, locked, b != null) { if (locked || b == null) return@produceState
        value = place to try { val l = withContext(Dispatchers.IO) { LocalDecision.schoolPast(asset, frame) }; if (l.n < Strategies.MIN_BARS) null else withContext(Dispatchers.Default) { Strategies.Judged(Strategies.Lines(l, frame), asset, frame) } } catch (_: ApiException) { null } }
    val j = judged?.takeIf { it.first == place }; val now = remember(j, want) { if (few) null else j?.second?.let { Strategies.mix(it, fit, need) } }
    val old = long?.takeIf { it.first == place }
    val past by produceState<Pair<String, Strategies.Past?>?>(null, old, want) { if (old != null && !few) value = want to old.second?.let { q -> withContext(Dispatchers.Default) { Strategies.mixPast(q, fit, need) } } }
    val plan = now?.plan; val drawn = j?.second?.x
    val draws = remember(now) { val y = Schools.Msg(R.string.sch_t_reads); if (now == null || drawn == null) emptyList() else listOf(Schools.Curve(drawn.ema(20), Schools.Tone.GOLD, "EMA 20", y), Schools.Curve(drawn.ema(50), Schools.Tone.BLUE, "EMA 50", y)) + planBands(ctx, plan, now.zone) }
    var why by remember(now) { mutableStateOf<Schools.Draw?>(null) }
    val scroll = rememberScrollState(); LaunchedEffect(why) { if (why != null) scroll.animateScrollTo(0) }; LaunchedEffect(place, mine) { scroll.scrollTo(0) }
    val view = remember(asset, frame) { ChartView() }
    fun count(o: Strategies.Mix) = SchoolStore.say(ctx, R.string.sch_t_m_of, o.done.size, o.ids.size)
    StrategyShell(asset, frame, b, drawn?.b, fail, live, list, draws, emptyList(), why, { why = it }, view, scroll, onAsset, onFrame, onList, onRead, onClose, onRetry,
        onShare = if (now == null || drawn == null) null else { count -> val n = count.coerceIn(30, drawn.b.n)
            SchoolStore.share(ctx, asset, frame, title, listOfNotNull(count(now) to H2Gold.toArgb(), pastLine(ctx, past?.takeIf { it.first == want }?.second, frame)?.let { it to android.graphics.Color.WHITE }), drawn.b, draws, null, live, drawn.b.n - n, n, emptyList()) }) {
        Row(verticalAlignment = Alignment.CenterVertically) { FitText(title, H2Gold, 15.sp, Modifier.weight(1f), fontWeight = FontWeight.Black)
            if (now != null) T(count(now) + if (now.done.size >= need) " ✓" else "", if (now.done.size >= need) SUp else Color.White, 14.sp, w = FontWeight.Black) }
        if (locked) { Chip("🔒 " + stringResource(R.string.sch_t_b), true, Modifier.fillMaxWidth(), onClick = onPay); return@StrategyShell }
        why?.let { q -> Column(Modifier.fillMaxWidth().background(Color(0xFF2A230E), RoundedCornerShape(10.dp)).border(1.dp, H2Gold, RoundedCornerShape(10.dp)).padding(8.dp)) {
            T(stringResource(R.string.sch_why) + if (q.label.isEmpty()) "" else "  " + q.label, H2Gold, 13.sp, w = FontWeight.Bold); T(SchoolStore.text(ctx, q.why), z = 12.5.sp) } }
        val soft = Modifier.fillMaxWidth().background(Color(0xFF1B1B21), RoundedCornerShape(9.dp)).padding(horizontal = 8.dp, vertical = 3.dp)
        @Composable
        fun names() = (own + null).chunked(2).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            row.forEach { id -> val ok = id != null && now?.done?.contains(id) == true; val on = id in fit
                if (id == null) Box(Modifier.weight(1f).height(26.dp).border(1.dp, H2Gold, RoundedCornerShape(13.dp)).clickable(role = Role.Button) { onMine() }.testTag("smine_edit").padding(horizontal = 9.dp), contentAlignment = Alignment.Center) {
                    FitText(stringResource(R.string.sch_t_m_add), Color.White, 11.5.sp, fontWeight = FontWeight.Bold, minSize = 7.sp) } else
                Row(Modifier.weight(1f).height(26.dp).background(if (ok) Color(0xFF17381F) else Color(0xFF2A230E), RoundedCornerShape(13.dp)).border(1.dp, if (ok) SUp else SEdge, RoundedCornerShape(13.dp))
                    .clickable(role = Role.Button) { if (own.size <= 2) onMine() else { SchoolStore.setMineStrats(ctx, own - id); onChange() } }.testTag("smx_" + id.name).padding(horizontal = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    FitText((if (ok) "✓ " else "") + stringResource(SchoolStore.name(id)), if (ok) SUp else if (on) H2Gold else Color(0xFF66666E), 11.5.sp, Modifier.weight(1f), fontWeight = FontWeight.Bold, minSize = 7.sp); T("✕", SDim, 10.sp) } }
            if (row.size < 2) Spacer(Modifier.weight(1f)) } }
        if (mine && own.size <= 6) names()
        if (few) { T(stringResource(R.string.sch_t_m_min), z = 12.5.sp); return@StrategyShell }
        if (mine) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp, Alignment.CenterHorizontally)) {
            @Composable
            fun step(t: String, d: Int) { val ok = need + d in 2..fit.size; Text(t, color = if (ok) H2Gold else Color(0xFF55555C), fontSize = 18.sp, lineHeight = 26.sp, textAlign = TextAlign.Center, modifier = Modifier.width(30.dp).height(28.dp)
                .background(Color(0xFF26262D), RoundedCornerShape(14.dp)).clickable(enabled = ok, role = Role.Button) { SchoolStore.setNeed(ctx, need + d); onChange() }.testTag(if (d > 0) "need_up" else "need_down")) }
            T(stringResource(R.string.sch_t_m_agree), z = 12.5.sp); step("−", -1); T("$need", z = 18.sp, w = FontWeight.Black); step("+", 1); T(SchoolStore.say(ctx, R.string.sch_t_m_from, fit.size), z = 12.5.sp) }
        if (j != null && j.second == null) { T(stringResource(R.string.sch_few), z = 13.sp); return@StrategyShell }
        if (now != null) {
            if (plan != null) { T(if (now.state == Strategies.State.READY) stringResource(R.string.sch_t_ready) else SchoolStore.say(ctx, R.string.sch_t_ago, now.ago), if (now.state == Strategies.State.READY) SUp else H2Gold, 12.5.sp, soft, FontWeight.Bold, TextAlign.Center)
                PlanRows(plan, now.zone!!, asset, live ?: drawn!!.b.c.last())
            }
            else { if (!mine) { T(stringResource(R.string.sch_t_m_sub), SDim, 11.sp)
                    Strategies.Group.entries.forEach { g -> val of = now.ids.count { it.group == g }; val k = now.done.count { it.group == g }
                        if (of > 0) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { FitText(stringResource(SchoolStore.group(g)), Color.White, 12.sp, Modifier.width(74.dp), minSize = 8.sp)
                            Box(Modifier.weight(1f).height(7.dp).clip(RoundedCornerShape(4.dp)).background(Color(0xFF2A2A30))) { Box(Modifier.fillMaxHeight().fillMaxWidth(k.toFloat() / of).background(H2Gold)) }
                            T(ltr("$k/$of"), z = 12.sp, w = FontWeight.Bold) } } }
                T(if (now.done.size >= need) stringResource(R.string.sch_t_m_over) else SchoolStore.say(ctx, R.string.sch_t_m_need, need), z = 12.sp, m = soft, a = TextAlign.Center) }
        }
        PastCard(past?.takeIf { it.first == want }?.let { it.second to true }, frame)
        T(stringResource(R.string.sch_t_ratio) + " · " + stringResource(R.string.sch_t_rises), SDim, 10.5.sp)
        if (!mine && plan != null) T(now!!.done.map { stringResource(SchoolStore.name(it)) }.joinToString(" · "), Color(0xFFD8D8DC), 11.sp)
        if (mine && own.size > 6) names()
        T(stringResource(R.string.sch_closed), SDim, 10.5.sp)
    }
}

// ---------------------------------------------------------------- «مؤشرات» (owner 2026-12-26, mockup «ابني بهذا الشكل»)
private fun leanInd(m: Indicators.Sum) = when { m.fams.isEmpty() -> R.string.sch_i_only; m.lean > 0 -> R.string.sch_i_up; m.lean < 0 -> R.string.sch_i_dn; m.up > 0 && m.down > 0 -> R.string.sch_i_mix; else -> R.string.sch_i_mix1 }
private fun strengthInd(m: Indicators.Sum) = when { m.strength > 0 -> R.string.sch_i_t_strong; m.strength < 0 -> R.string.sch_i_t_weak; else -> null }

@Composable
private fun IndicatorView(asset: String, frame: String, key: String, ids: List<Indicators.Id>, entitled: Boolean, bars: Map<String, Schools.Bars>, fail: ErrorKind?, live: Double?, tick: Int, list: (@Composable (Modifier) -> Unit)?, onAsset: (String) -> Unit,
                          onFrame: (String) -> Unit, onList: () -> Unit, onRead: () -> Unit, onClose: () -> Unit, onRetry: () -> Unit, onPay: () -> Unit, onMine: () -> Unit, onBell: () -> Unit, onNumbers: () -> Unit) {
    val ctx = LocalContext.current; val merging = key != IND
    // a merge reads many indicators and draws the few the trader touches (five at most, or the candles would vanish)
    var picks by rememberSaveable(key, ids.size) { mutableStateOf(listOf(Indicators.Id.EMA, Indicators.Id.RSI).filter { it in ids }.ifEmpty { ids.take(2) }.map { it.name }) }
    val drawn = if (merging) ids.filter { it.name in picks } else ids
    // the name refused because five are drawn already: said under that name, where the finger is
    var full by remember(key) { mutableStateOf<Indicators.Id?>(null) }
    class Read(val b: Schools.Bars, val l: List<Indicators.Out>) { val sum = Indicators.sum(l); val all = Indicators.merge(l); val lean get() = if (merging) all.lean else sum.lean }
    val made by produceState<Pair<String, Map<String, Read>>>("" to emptyMap(), asset, key, ids, tick, SchoolStore.FRAMES.map { bars["$asset/$it"] }) {
        val old = if (value.first == asset + key) value.second else emptyMap(); val out = LinkedHashMap(old)
        for (f in listOf(frame) + (SchoolStore.FRAMES - frame)) { withContext(Dispatchers.Default) { bars["$asset/$f"]?.let { it.slice(maxOf(0, it.n - READ), it.n) }?.let { b ->
            Read(b, ids.map { Indicators.read(it, b, f, SchoolStore.own(ctx, it)) }) } }?.let { out[f] = it }; value = asset + key to out.toMap() } }
    val reads = if (made.first == asset + key) made.second else emptyMap()
    val now = reads[frame]?.takeIf { bars["$asset/$frame"] != null }
    val draws = remember(now, drawn) { now?.l.orEmpty().filter { it.id in drawn }.flatMap { it.draws } }
    val panels = remember(now, drawn) { Indicators.panels(now?.l.orEmpty().filter { it.id in drawn }) }
    var why by remember(now) { mutableStateOf<Schools.Draw?>(null) }
    // the reason is written at the top of the box: bring it into sight
    val scroll = rememberScrollState(); LaunchedEffect(why) { if (why != null) scroll.animateScrollTo(0) }
    var numbers by remember { mutableStateOf(false) }
    val view = remember(asset, frame) { ChartView() }
    if (numbers) IndicatorNumbers(drawn, { numbers = false }, onNumbers)
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Chip("☰ " + stringResource(R.string.sch_b_i), list != null, Modifier.testTag("menu"), onClick = onList)
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AssetMenu(asset, onAsset)
                SchoolStore.FRAMES.forEach { f -> Chip(stringResource(SchoolStore.frameName(f)), f == frame, tab = true) { onFrame(f) } }
            }
            Chip("🔔 " + stringResource(R.string.sch_a_bell) + if (entitled) "" else " 🔒", false, Modifier.testTag("bell"), onClick = onBell)
            if (now != null) Chip(stringResource(R.string.sch_share), false) {
                val n = view.count.toInt().coerceIn(30, now.b.n); val w = android.graphics.Color.WHITE
                val head = if (merging) listOf(SchoolStore.headline(ctx, now.all.up, now.all.down, now.all.fams.size) to H2Gold.toArgb()) else if (entitled) listOf(listOfNotNull(leanInd(now.sum), strengthInd(now.sum)).joinToString(" ") { ctx.getString(it) } to H2Gold.toArgb()) else emptyList()
                SchoolStore.share(ctx, asset, frame, ctx.getString(R.string.sch_i_tab_i), head + (if (merging) now.all.fams.map { (f, v) -> ctx.getString(SchoolStore.family(f)) + ": " + ctx.getString(SchoolStore.view(v)) to w } else now.l.map { o -> SchoolStore.name(ctx, o.id) + ": " + SchoolStore.word(ctx, o) }.chunked(3).map { it.joinToString("  ·  ") to w }),
                    now.b, draws, null, live, now.b.n - n, n, panels) }
            Leave(onClose)
        }
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val face = remember { try { ResourcesCompat.getFont(ctx, R.font.cairo_bold) } catch (_: Exception) { null } }
            Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(14.dp)).background(Color(0xFF0B0C10)), contentAlignment = Alignment.Center) {
                when {
                    now == null && fail != null -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(16.dp)) {
                        T(stringResource(if (fail == ErrorKind.BAD_GOLD_KEY) R.string.sch_key else R.string.sch_err), z = 14.sp, a = TextAlign.Center)
                        Chip(stringResource(R.string.sch_retry), true, onClick = onRetry) }
                    now == null -> Column(horizontalAlignment = Alignment.CenterHorizontally) { CircularProgressIndicator(color = H2Gold); T(stringResource(R.string.sch_loading), SDim) }
                    else -> LiveChart(now.b, draws, null, panels, live, why, SchoolStore.daily(frame), face, view) { why = it; if (it != null) onRead() }
                }
            }
            if (list != null) list(Modifier.width(270.dp).fillMaxHeight().clip(RoundedCornerShape(14.dp)))
            else Scrolled(Modifier.width(270.dp).fillMaxHeight().clip(RoundedCornerShape(14.dp)).background(SCard).border(1.dp, SEdge, RoundedCornerShape(14.dp)), 3.dp,
                Modifier.padding(horizontal = 12.dp, vertical = 9.dp), scroll) {
                if (ids.isEmpty()) T(SchoolStore.say(ctx, R.string.sch_i_pick, Indicators.MAX), z = 13.sp)
                if (now != null && ids.isNotEmpty()) {
                    if (merging) { MergedIndicators(now.all, key == IMINE, drawn, full, asset == "XAU", why) { id ->
                        if (id in drawn) { full = null; picks = picks - id.name; why = null } else if (drawn.size >= Indicators.MAX) full = id
                        else { picks = drawn.map { it.name } + id.name; why = null; full = null } } }
                    else { if (entitled) T(listOfNotNull(leanInd(now.sum), strengthInd(now.sum)).map { stringResource(it) }.joinToString(" "), z = 13.5.sp, w = FontWeight.Bold)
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
                    }
                    if (entitled && now.sum.fams.isNotEmpty()) T(SchoolStore.FRAMES.map { f -> stringResource(SchoolStore.frameName(f)) + ": " + (reads[f]?.let { stringResource(SchoolStore.view(it.lean)) } ?: "…") }.joinToString("  ·  "), SDim, 11.5.sp)
                    if (!merging) T("👆 " + stringResource(R.string.sch_i_hint), SDim, 11.sp)
                    T(stringResource(R.string.sch_closed), SDim, 11.sp)
                    if (key == IMINE) Chip("⭐ " + stringResource(R.string.sch_i_mine_edit), false, Modifier.fillMaxWidth(), onClick = onMine)
                    if (drawn.any { Indicators.PARAMS[it] != null }) Chip("⚙ " + stringResource(R.string.sch_edit), false, Modifier.fillMaxWidth()) { numbers = true }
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

/** The merge of indicators: three groups, how many stand on each side, and every name draws itself when touched. */
@Composable
private fun MergedIndicators(m: Indicators.Merged, mine: Boolean, drawn: List<Indicators.Id>, full: Indicators.Id?, gold: Boolean, why: Schools.Draw?, onTouch: (Indicators.Id) -> Unit) {
    val ctx = LocalContext.current
    var open by remember { mutableStateOf<Schools.Fam?>(null) }
    T((if (mine) "⭐ " else "🧠 ") + stringResource(if (mine) R.string.sch_mine else R.string.sch_merge_s) + " · " + stringResource(R.string.sch_i_alone), SDim, 11.sp)
    if (m.fams.isEmpty()) T(stringResource(R.string.sch_i_only), z = 13.sp)
    else { T(SchoolStore.headline(ctx, m.up, m.down, m.fams.size), if (m.lean == 0) H2Gold else tone(m.lean), 16.sp, w = FontWeight.Black)
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { m.fams.values.sortedDescending().forEach { v -> Box(Modifier.weight(1f).height(8.dp).background(if (v == 0) Color(0xFF55555E) else tone(v), RoundedCornerShape(4.dp))) } } }
    why?.let { q -> Column(Modifier.fillMaxWidth().background(Color(0xFF2A230E), RoundedCornerShape(10.dp)).border(1.dp, H2Gold, RoundedCornerShape(10.dp)).padding(8.dp)) {
        T(stringResource(R.string.sch_why) + if (q.label.isEmpty()) "" else "  " + ltr(q.label), H2Gold, 13.sp, w = FontWeight.Bold); T(SchoolStore.text(ctx, q.why), z = 12.5.sp) } }
    @Composable
    fun name(o: Indicators.Out) { Row(Modifier.fillMaxWidth().clickable(role = Role.Checkbox) { onTouch(o.id) }.testTag("mrow_" + o.id.name).padding(start = 9.dp, top = 3.dp, bottom = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        val on = o.id in drawn; T((if (on) "✓ " else "") + SchoolStore.name(ctx, o.id), if (on) H2Gold else Color(0xFFD8D8DC), 11.5.sp, Modifier.weight(1f), if (on) FontWeight.Bold else FontWeight.Normal)
        T(SchoolStore.word(ctx, o), if (o.id.fam.votes) tone(o.vote) else Color(0xFF5AD1D8), 11.sp) }
        if (full == o.id) T("⚠ " + SchoolStore.say(ctx, R.string.sch_i_full, Indicators.MAX), Color(0xFFFFC878), 11.sp, Modifier.padding(start = 9.dp)) }
    m.voices.forEach { (f, l) -> val v = m.fams.getValue(f)
        Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { open = if (open == f) null else f }.testTag("igrp_" + f.name)) {
            Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) { T(stringResource(SchoolStore.family(f)), z = 13.sp, w = FontWeight.Bold); Spacer(Modifier.width(6.dp))
                T(stringResource(SchoolStore.question(f)), SDim, 10.5.sp, Modifier.weight(1f)); T(stringResource(SchoolStore.view(v)), tone(v), 12.5.sp, w = FontWeight.Bold) }
            T((if (open == f) "▴ " else "▾ ") + SchoolStore.say(ctx, R.string.sch_i_counts, l.count { it.vote > 0 }, l.count { it.vote < 0 }, l.count { it.vote == 0 }), SDim, 10.5.sp) }
        if (open == f) l.forEach { name(it) }
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF26221A))) }
    if (m.info.isNotEmpty()) { Row { T(section(SECTIONS.last()), z = 13.sp, m = Modifier.weight(1f), w = FontWeight.Bold); T(stringResource(R.string.sch_i_nodir), SDim, 10.5.sp) }; m.info.forEach { name(it) } }
    val sh = RoundedCornerShape(10.dp)
    if (m.notes.isNotEmpty()) Column(Modifier.fillMaxWidth().background(Color(0xFF2A1F0D), sh).border(1.dp, Color(0xFFC98A2B), sh).padding(horizontal = 9.dp, vertical = 5.dp)) { m.notes.forEach { T("⚠ " + SchoolStore.text(ctx, it), Color(0xFFFFC878), 12.sp) } }
    else if (m.fams.size > 1) T(stringResource(R.string.sch_g_ok), SDim, 11.5.sp)
    T("👆 " + SchoolStore.say(ctx, R.string.sch_i_tap, drawn.size, Indicators.MAX), SDim, 10.5.sp)
    if (gold) T(stringResource(R.string.sch_g_gold), SDim, 11.sp)
    T(stringResource(R.string.sch_g_note), SDim, 10.5.sp)
}

/** «🔔 تنبيهات المؤشرات» (mockup of 2026-12-26): the alerts, a new one, and the last ones sent, side by side. */
@Composable
private fun AlertsPage(asset0: String, frame0: String, what0: String, onClose: () -> Unit) {
    val ctx = LocalContext.current; val app = ctx.applicationContext
    val v by IndicatorAlerts.version.collectAsState()
    val list = remember(v) { IndicatorAlerts.load(ctx) }; val log = remember(v) { IndicatorAlerts.log(ctx) }
    var beat by remember { mutableStateOf(0) }           // back from the phone's settings: the permission is looked at again
    val life = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.DisposableEffect(life) { val o = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) beat++ }
        life.addObserver(o); onDispose { life.removeObserver(o) } }
    val allowed = remember(beat, v) { IndicatorAlerts.allowed(ctx) }; val sent = remember(beat, v) { IndicatorAlerts.sentToday(ctx) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    fun changed(read: Boolean) { IndicatorAlerts.changed(app); if (read) scope.launch(Dispatchers.IO) { try { IndicatorAlerts.run(app) } catch (_: Exception) { } } }
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { beat++ }
    val mine = remember { SchoolStore.mineInds(ctx) }
    var asset by rememberSaveable { mutableStateOf(asset0) }; var frame by rememberSaveable { mutableStateOf(frame0) }
    var want by rememberSaveable { mutableStateOf(0) }; var what by rememberSaveable { mutableStateOf(what0) }
    var note by remember { mutableStateOf(0) }           // why it was not saved
    if (frame !in AlertRules.STEP) frame = "H1"
    fun can(w: String) = !(asset == "XAU" && AlertRules.coins(w)) && !(w == AlertRules.MINE && mine.size < 2)
    if (!can(what)) what = AlertRules.ALL
    val votes = AlertRules.indicator(what)?.fam?.votes != false
    val made = AlertRules.Alert(0, what, asset, frame, if (votes) want else 0); val saved = list.any { it.same(made) }
    // 1. the groups of names, each whole on the screen: nothing hidden under the fold (mockup of 2026-12-27)
    val tabs = listOf(R.string.sch_f_trend to SECTIONS[0], R.string.sch_f_momentum to SECTIONS[1], R.string.sch_a_t_vol to SECTIONS[2], R.string.sch_a_t_str to SECTIONS[3], R.string.sch_a_t_merge to emptyList())
    var tab by rememberSaveable { mutableStateOf(AlertRules.indicator(what)?.let { x -> SECTIONS.indexOfFirst { x.fam in it } } ?: AlertRules.GROUPS.indexOfFirst { it.first == what }.takeIf { it >= 0 } ?: 4) }
    var last by rememberSaveable { mutableStateOf(false) }          // «تنبيهاتي» or «آخر التنبيهات»
    @Composable
    fun Card(m: Modifier, foot: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) = Column(m.fillMaxHeight().background(SCard, RoundedCornerShape(14.dp)).border(1.dp, SEdge, RoundedCornerShape(14.dp))
        .padding(horizontal = 9.dp, vertical = 7.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { Scrolled(Modifier.weight(1f), 5.dp, content = content); foot?.invoke() }
    @Composable
    fun Pick(w: String, m: Modifier, icon: String = "") = Item(icon + IndicatorAlerts.name(ctx, w), w == what, false, m.testTag("al_p_$w"), off = !can(w), tight = true) { what = w; note = 0 }
    var chip by remember { mutableStateOf(28.dp) }       // the five rows of choices share the height there is
    @Composable
    fun <X> Row3(l: List<X>, on: X, name: @Composable (X) -> String, tag: (X) -> String, set: (X) -> Unit) { val k = if (l.size == 4) 2 else 3
        l.chunked(k).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            row.forEach { x -> val sel = x == on; Box(Modifier.weight(1f).height(chip).clip(RoundedCornerShape(15.dp)).background(if (sel) H2Gold else Color.Transparent).border(1.dp, Color(0xFF6B5A22), RoundedCornerShape(15.dp))
                .clickable(role = Role.RadioButton) { set(x); note = 0 }.testTag(tag(x)).padding(horizontal = 5.dp), contentAlignment = Alignment.Center) { FitText(name(x), if (sel) Color(0xFF1A1406) else H2Gold, 11.5.sp, fontWeight = FontWeight.Bold, minSize = 8.sp) } }
            repeat(k - row.size) { Spacer(Modifier.weight(1f)) } } } }
    Column(Modifier.fillMaxSize().testTag("alerts"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) { T("🔔 " + stringResource(R.string.sch_a_title), H2Gold, 16.sp, Modifier.weight(1f), FontWeight.Black); Leave(onClose) }
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.weight(1f)) { val low = maxHeight < 330.dp      // a short screen: the line that repeats the choices and the rules between them give way
        chip = ((maxHeight - (if (low) 163.dp else 196.dp)) / 5).coerceIn(24.dp, 34.dp)
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Card(Modifier.weight(1.75f)) {
                T("1 · " + stringResource(R.string.sch_a_s1), H2Gold, 13.5.sp, w = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { tabs.forEachIndexed { k, (t, fs) -> val on = k == tab; val n = if (fs.isEmpty()) 2 else Indicators.Id.entries.count { it.fam in fs }
                    val label = stringResource(t)
                    Column(Modifier.weight(label.length + 4f).clickable(role = Role.Tab) { tab = k }.testTag("al_t_$k"), horizontalAlignment = Alignment.CenterHorizontally) {
                        FitText("$label $n", if (on) H2Gold else SDim, 12.sp, Modifier.padding(vertical = 4.dp), fontWeight = FontWeight.Bold, minSize = 8.sp)
                        Box(Modifier.fillMaxWidth().height(2.dp).background(if (on) H2Gold else Color(0xFF33333A))) } } }
                if (tab == 4) { Pick(AlertRules.ALL, Modifier.fillMaxWidth(), "🧠 "); Pick(AlertRules.MINE, Modifier.fillMaxWidth(), "⭐ ")
                    if (mine.size < 2) T(stringResource(R.string.sch_a_mix), SDim, 11.sp) }
                else { AlertRules.GROUPS.getOrNull(tab)?.let { Pick(it.first, Modifier.fillMaxWidth()) }
                    Indicators.Id.entries.filter { it.fam in tabs[tab].second }.chunked(4).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) { row.forEach { Pick(it.name, Modifier.weight(1f)) }; repeat(4 - row.size) { Spacer(Modifier.weight(1f)) } } }
                    if (tab == 2) T(stringResource(R.string.sch_i_coins), SDim, 10.5.sp) }
            }
            Card(Modifier.weight(1.1f), foot = {
                if (note != 0) T(SchoolStore.say(ctx, note, AlertRules.MAX), Color(0xFFFFC878), 11.sp)
                if (!low) T(IndicatorAlerts.name(ctx, what) + " · " + IndicatorAlerts.place(ctx, asset, frame), z = 11.sp, m = Modifier.fillMaxWidth(), w = FontWeight.Bold, a = TextAlign.Center)
                // once kept, the button says so: nobody presses it twice to be sure
                Text(if (saved) "✓ " + stringResource(R.string.sch_a_saved) else stringResource(R.string.sch_a_save), color = if (saved) Color(0xFF7CE0A0) else Color(0xFF1A1406), fontFamily = Cairo, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (saved) Color(0xFF15301F) else H2Gold).clickable(enabled = !saved, role = Role.Button) {
                        if (IndicatorAlerts.add(ctx, made.copy(id = System.currentTimeMillis()))) { note = 0; last = false; changed(true); if (android.os.Build.VERSION.SDK_INT >= 33 && !allowed) ask.launch(android.Manifest.permission.POST_NOTIFICATIONS) }
                        else note = R.string.sch_a_full
                    }.testTag("al_save").padding(vertical = 6.dp)) }) {
                T("2 · " + stringResource(R.string.sch_a_s2), H2Gold, 13.5.sp, w = FontWeight.Bold)
                val coins = remember { Assets.watched(ctx.getSharedPreferences("gold_ai_quant", android.content.Context.MODE_PRIVATE)).let { if (asset0 in it) it else it + asset0 } }
                Row3(coins, asset, { stringResource(Assets.nameRes(it)) }, { "al_a_$it" }) { asset = it }
                if (!low) Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF26221A)))
                Row3(AlertRules.STEP.keys.toList(), frame, { stringResource(SchoolStore.frameName(it)) }, { "al_f_$it" }) { frame = it }
                if (votes) { if (!low) Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFF26221A)))
                    Row3(listOf(0, 1, -1), want, { stringResource(if (it == 0) R.string.sch_a_both else if (it > 0) R.string.sch_a_up else R.string.sch_a_dn) }, { "al_w_$it" }) { want = it } }
            }
            Card(Modifier.weight(1.15f)) {
                Row(Modifier.fillMaxWidth().background(Color(0xFF1C1C22), RoundedCornerShape(13.dp)).padding(3.dp)) { listOf(false, true).forEach { k -> val on = k == last
                    T(stringResource(if (k) R.string.sch_a_last else R.string.sch_a_mine) + if (k || list.isEmpty()) "" else " " + list.size, if (on) Color(0xFF111111) else SDim, 11.sp, Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(if (on) H2Gold else Color.Transparent)
                        .clickable(role = Role.Tab) { last = k }.testTag(if (k) "al_last" else "al_mine").padding(vertical = 3.dp), FontWeight.Bold, TextAlign.Center) } }
                if (!last) {
                T(SchoolStore.say(ctx, R.string.sch_a_rule, sent, AlertRules.A_DAY), SDim, 10.5.sp)
                if (!allowed && list.isNotEmpty()) Column(Modifier.fillMaxWidth().background(Color(0xFF2A1F0D), RoundedCornerShape(10.dp)).border(1.dp, Color(0xFFC98A2B), RoundedCornerShape(10.dp)).padding(8.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    T("⚠ " + stringResource(R.string.sch_a_off), Color(0xFFFFC878), 11.5.sp)
                    Chip(stringResource(R.string.sch_a_allow), true) { try { ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, ctx.packageName)) } catch (_: Exception) { } } }
                if (list.isEmpty()) T(stringResource(R.string.sch_a_none), z = 12.5.sp)
                list.forEach { a -> Row(Modifier.fillMaxWidth().background(Color(0xFF1A1A20), RoundedCornerShape(10.dp)).padding(start = 9.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { T(IndicatorAlerts.name(ctx, a.what), if (a.on) Color.White else SDim, 12.5.sp, w = FontWeight.Bold)
                        T(IndicatorAlerts.place(ctx, a.asset, a.frame) + if (a.want == 0) "" else " · " + stringResource(if (a.want > 0) R.string.sch_a_up else R.string.sch_a_dn), SDim, 10.5.sp)
                        if (a.on) T(if (a.asset == "XAU" && LocalDecision.tdKey.isNullOrBlank()) stringResource(R.string.sch_key) else SchoolStore.say(ctx, R.string.sch_a_now, if (a.bar == 0L) "…" else IndicatorAlerts.side(ctx, a.what, a.now)), if (a.bar == 0L) SDim else tone(a.now), 10.5.sp) }
                    val nm = IndicatorAlerts.name(ctx, a.what); val del = stringResource(R.string.sch_a_del) + " " + nm
                    androidx.compose.material3.Switch(a.on, { IndicatorAlerts.set(ctx, a.id, it); changed(it) }, Modifier.semantics { contentDescription = nm }.testTag("al_on_" + a.what).scale(0.75f),
                        colors = androidx.compose.material3.SwitchDefaults.colors(checkedTrackColor = H2Gold, checkedThumbColor = Color(0xFF1A1406)))
                    Text("✕", color = Color(0xFFCCCCCC), fontSize = 15.sp, modifier = Modifier.clickable(role = Role.Button) { IndicatorAlerts.remove(ctx, a.id); note = 0; changed(false) }.semantics { contentDescription = del }.testTag("al_del_" + a.what).padding(8.dp)) } }
                T(stringResource(R.string.sch_a_when), SDim, 10.5.sp)
                } else {
                if (log.isEmpty()) T(stringResource(R.string.sch_a_nolog), SDim, 12.sp)
                log.forEach { e -> Column(Modifier.fillMaxWidth().background(Color(0xFF1A1A20), RoundedCornerShape(10.dp)).padding(horizontal = 9.dp, vertical = 5.dp)) {
                    T(IndicatorAlerts.rtl(ctx, IndicatorAlerts.line(ctx, e)), if (AlertRules.indicator(e.what)?.fam?.votes == false) Color(0xFF5AD1D8) else tone(e.side), 12.sp, w = FontWeight.Bold)
                    T(IndicatorAlerts.place(ctx, e.asset, e.frame), SDim, 10.5.sp); T(IndicatorAlerts.foot(ctx, e), SDim, 10.5.sp)
                    if (e.quiet) T(stringResource(R.string.sch_a_quiet), SDim, 10.sp) } }
                T(stringResource(R.string.sch_foot), SDim, 10.sp) }
            }
        }
        }
    }
}
