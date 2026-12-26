package com.goldaiquant.app.ui

import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.launch
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.AccountCircle
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.goldaiquant.app.Lang
import com.goldaiquant.app.R
import com.goldaiquant.app.UiState

internal const val PRIVACY_URL = "https://derbalali76-web.github.io/ai-quant-ledger/privacy.html"
private val PanelBg = Brush.verticalGradient(listOf(Color(0xFF17140D), Color(0xFF0B0A08)))
private val RowBg = Color(0xFF0E0D0B)

/** Settings (owner 2026-12-08, from his own picture): notifications · preferences · about, advanced folded away.
 *  Removed from the user's view: server address, secret token, live / demo mode, the phone-engine switch, «what's new». */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun SettingsScreen(s: UiState, lang: Lang, onLanguage: (Lang) -> Unit, onNotify: (Boolean) -> Unit,
                            onAlertAsset: (String) -> Unit, onHow: () -> Unit, onTdKey: (String?) -> Unit,
                            onClose: () -> Unit) {
    var page by remember { mutableStateOf("main") }  // main | lang | advanced
    val askPermission = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { granted -> onNotify(granted) }
    val ctx = LocalContext.current
    Dialog(onDismissRequest = { if (page == "main") onClose() else page = "main" },
        properties = DialogProperties(usePlatformDefaultWidth = false, securePolicy = SecureDialog.securePolicy)) {
        Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF1A1508), Color(0xFF070605))))
            .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            // header: back (left), logo (centre)
            Box(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.app_name), color = H2Gold, fontFamily = Cairo, fontWeight = FontWeight.Black,
                    fontSize = 20.sp, modifier = Modifier.align(Alignment.Center))
                Icon(Icons.AutoMirrored.Filled.ArrowForward, stringResource(R.string.cancel), tint = Color.White,
                    modifier = Modifier.align(Alignment.CenterEnd).size(28.dp)
                        .clickable(role = Role.Button) { if (page == "main") onClose() else page = "main" })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(if (page == "advanced") Icons.Outlined.Settings else Icons.Outlined.Settings, null, tint = H2Gold,
                    modifier = Modifier.size(34.dp))
                Spacer(Modifier.width(10.dp))
                Text(stringResource(when (page) { "advanced" -> R.string.st_advanced; "lang" -> R.string.st_language; else -> R.string.set_title }),
                    color = Color.White, fontFamily = Cairo, fontWeight = FontWeight.Black, fontSize = 28.sp)
            }
            when (page) {
                "lang" -> Section(Icons.Outlined.Language, stringResource(R.string.st_language)) {
                    Lang.entries.forEach { l ->
                        RowItem(null, l.nativeName, null, trailing = {
                            if (l == lang) Icon(Icons.Filled.Check, null, tint = H2Gold)
                        }) { if (l != lang) { onClose(); onLanguage(l) } }
                    }
                }
                "advanced" -> {
                    Section(Icons.Outlined.Key, stringResource(R.string.st_data_source)) {
                        Box(Modifier.padding(12.dp)) { TdKeySection(onTdKey) }
                    }
                    Section(Icons.Outlined.BugReport, stringResource(R.string.st_crash_title)) {
                        var on by remember { mutableStateOf(com.goldaiquant.app.CrashReports.enabled(ctx)) }
                        RowItem(null, stringResource(R.string.set_crash), stringResource(R.string.set_crash_note),
                            trailing = { GoldSwitch(on) { v -> on = v; com.goldaiquant.app.CrashReports.set(ctx, v) } })
                    }
                }
                else -> {
                    // owner 2026-12-20: the account — state, manage the subscription in Google Play, sign out, delete
                    Section(Icons.Outlined.AccountCircle, stringResource(R.string.acc_section)) {
                        val accSt by com.goldaiquant.app.Account.status.collectAsState()
                        val scope = androidx.compose.runtime.rememberCoroutineScope()
                        var askDelete by remember { mutableStateOf(false) }
                        val stateTxt = when (accSt?.state) {
                            "trial" -> freeText(accSt) ?: stringResource(R.string.acc_state_trial, accSt?.trialDaysLeft ?: 0)
                            "subscribed" -> if (accSt?.plan == "lifetime") stringResource(R.string.acc_state_free)
                                else stringResource(R.string.acc_state_sub, accSt?.subExpires?.take(10) ?: "")
                            else -> stringResource(R.string.acc_state_expired)
                        }
                        RowItem(null, com.goldaiquant.app.Account.email() ?: "—", stateTxt)
                        ReferralCard()
                        RowItem(null, stringResource(R.string.acc_manage), null) {
                            try { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,
                                android.net.Uri.parse("https://play.google.com/store/account/subscriptions?package=com.goldaiquant.app"))) } catch (_: Exception) {}
                        }
                        RowItem(null, stringResource(R.string.acc_signout), null) {
                            com.goldaiquant.app.Account.signOut(ctx); (ctx as? android.app.Activity)?.recreate()
                        }
                        RowItem(null, stringResource(R.string.acc_delete), if (askDelete) stringResource(R.string.acc_delete_confirm) else null) {
                            if (!askDelete) askDelete = true
                            else scope.launch { if (com.goldaiquant.app.Account.deleteAccount(ctx)) (ctx as? android.app.Activity)?.recreate() }
                        }
                    }
                    Section(Icons.Outlined.Notifications, stringResource(R.string.st_notifications)) {
                        RowItem(null, stringResource(R.string.st_notify_title), stringResource(R.string.st_notify_sub), trailing = {
                            GoldSwitch(s.notify) { on ->
                                if (on && android.os.Build.VERSION.SDK_INT >= 33) askPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                                else onNotify(on)
                            }
                        })
                        Divider()
                        // owner 2026-12-21 (mockup «نعم»): the morning summary — on by default, its time can change
                        run {
                            val mp = ctx.getSharedPreferences("gold_ai_quant", android.content.Context.MODE_PRIVATE)
                            var mOn by remember { mutableStateOf(mp.getBoolean(com.goldaiquant.app.MorningBrief.ON, true)) }
                            var mAt by remember { mutableStateOf(mp.getInt(com.goldaiquant.app.MorningBrief.AT, 480)) }
                            val hm = "\u2066%02d:%02d\u2069".format(mAt / 60, mAt % 60)
                            RowItem(null, stringResource(R.string.mb_title), stringResource(R.string.mb_sub, hm), trailing = {
                                GoldSwitch(mOn) { v -> mOn = v; mp.edit().putBoolean(com.goldaiquant.app.MorningBrief.ON, v).apply()
                                    if (v && android.os.Build.VERSION.SDK_INT >= 33) askPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS) }
                            }) {
                                android.app.TimePickerDialog(ctx, { _, h, m -> mAt = h * 60 + m
                                    mp.edit().putInt(com.goldaiquant.app.MorningBrief.AT, mAt).remove(com.goldaiquant.app.MorningBrief.SENT).apply()
                                }, mAt / 60, mAt % 60, true).show()
                            }
                        }
                        Divider()
                        Row(Modifier.padding(start = 14.dp, end = 14.dp, top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Layers, null, tint = H2Gold, modifier = Modifier.size(24.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.st_assets), color = Color.White, fontFamily = Cairo, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        }
                        androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            s.watched.forEach { a ->
                                val on = a in s.alertAssets
                                Row(Modifier.background(if (on) H2Gold else Color.Transparent, RoundedCornerShape(14.dp))
                                    .border(1.5.dp, if (on) H2Gold else Color(0xFF8A7330), RoundedCornerShape(14.dp))
                                    .clickable(role = Role.Checkbox) { onAlertAsset(a) }.padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically) {
                                    Text(a, color = if (on) Color.Black else Color.White, fontWeight = FontWeight.Black, fontSize = 15.sp)
                                    Spacer(Modifier.width(6.dp))
                                    Icon(if (on) Icons.Filled.Check else Icons.Outlined.CheckBoxOutlineBlank, null,
                                        tint = if (on) Color.Black else Color(0xFFAAAAAA), modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                    Section(Icons.Outlined.Tune, stringResource(R.string.st_prefs)) {
                        RowItem(Icons.Outlined.Language, stringResource(R.string.st_language), null, trailing = {
                            Text(lang.nativeName, color = Color.White, fontFamily = Cairo, fontSize = 15.sp)
                            Chevron()
                        }) { page = "lang" }
                    }
                    Section(Icons.Outlined.Info, stringResource(R.string.st_about)) {
                        RowItem(Icons.Outlined.BarChart, stringResource(R.string.st_how), stringResource(R.string.st_how_sub),
                            trailing = { Chevron() }, circle = true) { onHow() }
                        Divider()
                        RowItem(Icons.Outlined.Shield, stringResource(R.string.st_privacy), stringResource(R.string.st_privacy_sub),
                            trailing = { Chevron() }, circle = true) {
                            try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PRIVACY_URL))) } catch (e: Exception) { }
                        }
                        Divider()
                        RowItem(Icons.Outlined.Settings, stringResource(R.string.st_advanced), stringResource(R.string.st_advanced_sub),
                            trailing = { Chevron() }, circle = true) { page = "advanced" }
                    }
                }
            }
            // owner 2026-12-21: the build number, readable, so an update can be checked
            Text("\u2066AI QUANT  v" + com.goldaiquant.app.BuildConfig.VERSION_NAME + "  ·  build " +
                com.goldaiquant.app.BuildConfig.VERSION_CODE + "\u2069", color = Color(0xFFE8D9A8), fontSize = 16.sp,
                fontWeight = FontWeight.Bold, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 12.dp, bottom = 40.dp))
        }
    }
}

@Composable
private fun Section(icon: ImageVector, title: String, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Column(Modifier.fillMaxWidth().background(PanelBg, shape).border(1.2.dp, Color(0xFF8A7330), shape)) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = H2Gold, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(10.dp))
            Text(title, color = Color.White, fontFamily = Cairo, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 2.dp).padding(bottom = 2.dp)
            .background(RowBg, RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp, topStart = 14.dp, topEnd = 14.dp))) {
            content()
        }
    }
}

@Composable
private fun RowItem(icon: ImageVector?, title: String, sub: String?, circle: Boolean = false,
                    trailing: @Composable () -> Unit = {}, onClick: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).let { if (onClick != null) it.clickable(onClick = onClick) else it }
        .padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            if (circle) Box(Modifier.size(44.dp).background(Color(0xFF2A2310), CircleShape), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = H2Gold, modifier = Modifier.size(26.dp))
            } else Icon(icon, null, tint = Color(0xFFDDDDDD), modifier = Modifier.size(26.dp))
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White, fontFamily = Cairo, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            sub?.let { Text(it, color = Color(0xFFA3A3A8), fontFamily = Cairo, fontSize = 12.sp) }
        }
        Row(verticalAlignment = Alignment.CenterVertically) { trailing() }
    }
}

@Composable
private fun Divider() = Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(1.dp).background(Color(0xFF2E2A20)))

@Composable
private fun Chevron() = Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = Color(0xFFDDDDDD), modifier = Modifier.size(26.dp))

@Composable
private fun GoldSwitch(on: Boolean, onChange: (Boolean) -> Unit) = Switch(checked = on, onCheckedChange = onChange,
    colors = SwitchDefaults.colors(checkedTrackColor = H2Gold, checkedThumbColor = Color.White,
        uncheckedTrackColor = Color(0xFF3A352A), uncheckedThumbColor = Color(0xFF888888)))

/** A full-screen page in the settings' style: title + ✕, dark gold background, scrolls. */
@Composable
internal fun FullPage(title: String, onClose: () -> Unit, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, securePolicy = SecureDialog.securePolicy)) {
        Column(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF1A1508), Color(0xFF070605))))
            .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, color = H2Gold, fontFamily = Cairo, fontWeight = FontWeight.Black, fontSize = 20.sp,
                    lineHeight = 26.sp, modifier = Modifier.weight(1f))
                Text("✕", color = Color(0xFFBBBBBB), fontSize = 22.sp,
                    modifier = Modifier.clickable(role = Role.Button, onClick = onClose).padding(6.dp))
            }
            content()
        }
    }
}

private val FlUp = Color(0xFF3FE08A)
private val FlDown = Color(0xFFFF7B80)

/** «ماذا لو اتبعت تطبيقنا في …؟» (owner 2026-12-08): one asset at a time, written for a beginner — one sentence with the
 *  money, then every trade as «bought / sold» with a plain reason, the open trade if any, and the rules folded away. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun FollowDialog(startAsset: String, onClose: () -> Unit) {
    var st by remember { mutableStateOf<com.goldaiquant.app.Portfolio.Stats?>(null) }
    var loading by remember { mutableStateOf(true) }
    androidx.compose.runtime.LaunchedEffect(Unit) { st = com.goldaiquant.app.Portfolio.load(); loading = false }
    val s = st
    var asset by remember { mutableStateOf(startAsset) }
    val row = s?.assets?.firstOrNull { it.asset == asset } ?: s?.assets?.firstOrNull()
    val shown = row?.asset ?: asset
    val name = stringResource(com.goldaiquant.app.Assets.nameRes(shown))
    val loc = com.goldaiquant.app.LanguageStore.locale(androidx.compose.ui.platform.LocalContext.current)
    FullPage(stringResource(R.string.fl_title, name), onClose) {
        if (s == null || row == null) {
            Text(stringResource(if (loading) R.string.pf_loading else R.string.pf_error), color = TextDim, fontSize = 14.sp,
                modifier = Modifier.padding(vertical = 24.dp))
            return@FullPage
        }
        androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            s.assets.forEach { a ->
                val on = a.asset == shown
                Text(a.asset, color = if (on) Color.Black else Color.White, fontWeight = FontWeight.Black, fontSize = 14.sp,
                    modifier = Modifier.background(if (on) H2Gold else Color.Transparent, RoundedCornerShape(14.dp))
                        .border(1.5.dp, if (on) H2Gold else Color(0xFF8A7330), RoundedCornerShape(14.dp))
                        .clickable(role = Role.Tab) { asset = a.asset }.padding(horizontal = 14.dp, vertical = 7.dp))
            }
        }
        val sinceTxt = row.since?.let { v ->
            try { java.time.LocalDate.parse(v).format(java.time.format.DateTimeFormatter.ofPattern("d MMMM", loc)) } catch (e: Exception) { v }
        } ?: "—"
        val money = { v: Double -> "$" + String.format(java.util.Locale.US, "%,.0f", v) }
        var tab by remember { mutableStateOf(0) }   // 0 = «حساب 1000$», 1 = «كل الفرص»
        Row(Modifier.fillMaxWidth().background(Color(0xFF16140E), RoundedCornerShape(14.dp)).padding(4.dp)) {
            listOf(R.string.fl_tab_account, R.string.fl_tab_opps).forEachIndexed { k, l ->
                val on = tab == k
                Text(stringResource(l), color = if (on) Color(0xFF111111) else TextDim, fontFamily = Cairo, fontSize = 14.sp,
                    fontWeight = FontWeight.ExtraBold, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.weight(1f).background(if (on) H2Gold else Color.Transparent, RoundedCornerShape(10.dp))
                        .clickable(role = Role.Tab) { tab = k }.padding(vertical = 9.dp))
            }
        }
        if (tab == 1) { OppsCard(row, name, sinceTxt); return@FullPage }
        val shape = RoundedCornerShape(22.dp)
        Column(Modifier.fillMaxWidth().background(PanelBg, shape).border(1.5.dp, Color(0xFFC9A43A), shape).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(coinIcon(shown)), null, Modifier.size(34.dp))
                Spacer(Modifier.width(10.dp))
                Text(name, color = Color.White, fontFamily = Cairo, fontWeight = FontWeight.Black, fontSize = 18.sp,
                    modifier = Modifier.weight(1f))
                Column(horizontalAlignment = Alignment.End) {
                    Text(ltr("$" + String.format(java.util.Locale.US, "%,.2f", row.equity)), color = Color.White,
                        fontWeight = FontWeight.Black, fontSize = 22.sp)
                    Text(ltr(com.goldaiquant.app.ShareCard.pct(row.returnPct)),
                        color = if (row.returnPct > 0) FlUp else if (row.returnPct < 0) FlDown else TextDim,
                        fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                }
            }
            // the one sentence a beginner reads
            Text(stringResource(R.string.fl_headline, name, sinceTxt, ltr(money(row.equity))), color = Color.White, fontFamily = Cairo,
                fontSize = 15.sp, lineHeight = 24.sp, modifier = Modifier.fillMaxWidth().background(Color(0xFF1A1508), RoundedCornerShape(14.dp))
                    .border(1.dp, Color(0xFF6B5A22), RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 10.dp))
            row.marketUp?.let { upNow ->
                Text((if (upNow) "✓ " else "✕ ") + stringResource(if (upNow) R.string.tm_market_up else R.string.fl_market_down),
                    color = if (upNow) FlUp else FlDown, fontFamily = Cairo, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
            }
            if (row.trades > 0) Text(stringResource(R.string.fl_count, row.trades, row.wins, row.trades - row.wins), color = TextDim,
                fontFamily = Cairo, fontSize = 12.sp)
            if (row.openEntry != null) {
                val days = remember(row.openedAt) {
                    try { java.time.Duration.between(java.time.Instant.parse(row.openedAt!!), java.time.Instant.now()).toHours() } catch (e: Exception) { 0L }
                }
                TradeBox {
                    Text("⏳ " + (if (days >= 24) stringResource(R.string.fl_open_days, (days / 24).toInt())
                                 else stringResource(R.string.fl_open_hours, days.toInt().coerceAtLeast(1))),
                        color = H2Gold, fontFamily = Cairo, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    TradeLine(stringResource(R.string.fl_in), row.openedAt, row.openEntry)
                    // 0.3: no stop loss — the target, then the rising floor
                    Text(if (row.openFloor != null)
                            stringResource(R.string.fl_open_floor, ltr(com.goldaiquant.app.Assets.fmt(row.openFloor, group = true)))
                        else stringResource(R.string.fl_open_target,
                            ltr(row.openTarget?.let { com.goldaiquant.app.Assets.fmt(it, group = true) } ?: "—")),
                        color = if (row.openFloor != null) FlUp else TextDim, fontFamily = Cairo, fontSize = 12.sp)
                }
            }
            if (row.history.isEmpty() && row.openEntry == null)
                Column(Modifier.fillMaxWidth().padding(vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("⏳", fontSize = 30.sp)
                    Text(stringResource(R.string.fl_started, sinceTxt), color = Color.White, fontFamily = Cairo,
                        fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                    Text(stringResource(R.string.fl_wait, name), color = TextDim, fontFamily = Cairo, fontSize = 13.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            var all by remember(shown) { mutableStateOf(false) }
            (if (all) row.history else row.history.take(10)).forEach { h -> HistBox(h) }
            if (!all && row.history.size > 10)
                Text(stringResource(R.string.fl_all, row.history.size), color = H2Gold, fontFamily = Cairo, fontWeight = FontWeight.Bold,
                    fontSize = 14.sp, modifier = Modifier.fillMaxWidth().clickable(role = Role.Button) { all = true }
                        .padding(vertical = 8.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        var how by remember { mutableStateOf(false) }
        val hs = RoundedCornerShape(18.dp)
        Column(Modifier.fillMaxWidth().background(PanelBg, hs).border(1.2.dp, Color(0xFF8A7330), hs)
            .clickable(role = Role.Button) { how = !how }.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.fl_how), color = Color.White, fontFamily = Cairo, fontWeight = FontWeight.Bold,
                    fontSize = 15.sp, modifier = Modifier.weight(1f))
                Text(if (how) "˄" else "˅", color = TextDim, fontSize = 16.sp)
            }
            if (how) Text(stringResource(R.string.fl_how_body), color = TextDim, fontFamily = Cairo, fontSize = 13.sp,
                lineHeight = 22.sp, modifier = Modifier.padding(top = 6.dp))
        }
        val ctx = LocalContext.current
        if (row.trades > 0) Text("↗ " + stringResource(R.string.share_button), color = Color.Black, fontFamily = Cairo, fontSize = 16.sp,
            fontWeight = FontWeight.Black, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.fillMaxWidth().background(H2Gold, RoundedCornerShape(16.dp))
                .clickable { com.goldaiquant.app.ShareCard.share(ctx, com.goldaiquant.app.Portfolio.one(s, row, name)) }
                .padding(vertical = 11.dp))
        Text(stringResource(R.string.pf_disclaimer), color = Color(0xFFF0B45A), fontFamily = Cairo, fontSize = 11.sp)
    }
}

private fun coinIcon(a: String) = when (a) {
    "BTC" -> R.drawable.coin_btc; "ETH" -> R.drawable.coin_eth; "SOL" -> R.drawable.coin_sol; "XRP" -> R.drawable.coin_xrp
    "BNB" -> R.drawable.coin_bnb; "DOGE" -> R.drawable.coin_doge; else -> R.drawable.coin_xau
}

@Composable
private fun TradeBox(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().background(Color(0xFF13110C), RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp), content = content)

@Composable
private fun TradeLine(label: String, iso: String?, price: Double?) {
    val locale = com.goldaiquant.app.LanguageStore.locale(androidx.compose.ui.platform.LocalContext.current)
    val time = remember(iso, locale) {
        try {
            java.time.format.DateTimeFormatter.ofPattern("d MMM · HH:mm", locale)
                .format(java.time.Instant.parse(iso!!).atZone(java.time.ZoneId.systemDefault()))
        } catch (e: Exception) { "—" }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = TextDim, fontFamily = Cairo, fontSize = 13.sp, modifier = Modifier.width(54.dp))
        Text(time, color = Color.White, fontFamily = Cairo, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text(ltr(price?.let { com.goldaiquant.app.Assets.fmt(it, group = true) } ?: "—"), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    }
}

@Composable
private fun HistBox(h: com.goldaiquant.app.Portfolio.Hist) = TradeBox {
    if (h.buys.size > 1) h.buys.forEachIndexed { k, (at, px) -> TradeLine(stringResource(R.string.fl_part, k + 1), at, px) }
    else TradeLine(stringResource(R.string.fl_in), h.opened, h.buys.firstOrNull()?.second ?: h.entry)
    TradeLine(stringResource(R.string.fl_out), h.closed, h.exit)
    Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
        val (label, col) = when {
            h.why == "TURN" -> R.string.fl_turn to FlDown
            h.why == "TRAIL" && h.pnlUsd > 0 -> R.string.fl_trail to FlUp
            h.why == "STOP" -> R.string.fl_stop to FlDown
            h.why == "TARGET" || h.pnlUsd > 0 -> R.string.fl_win to FlUp
            else -> R.string.fl_flat to H2Gold
        }
        Text(stringResource(label), color = col, fontFamily = Cairo, fontWeight = FontWeight.Bold, fontSize = 12.sp,
            modifier = Modifier.background(col.copy(alpha = 0.15f), RoundedCornerShape(8.dp)).padding(horizontal = 9.dp, vertical = 2.dp))
        Spacer(Modifier.weight(1f))
        Text(ltr((if (h.pnlUsd >= 0) "+" else "−") + String.format(java.util.Locale.US, "%.2f", kotlin.math.abs(h.pnlUsd)) + "$"),
            color = if (h.pnlUsd >= 0) FlUp else FlDown, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    }
}

/** «كل الفرص» with its success rate = targets ÷ finished opportunities (the open ones are not counted yet). */
@Composable
private fun OppsCard(row: com.goldaiquant.app.Portfolio.AssetRow, name: String, sinceTxt: String) {
    val o = row.opps
    val shape = RoundedCornerShape(22.dp)
    Column(Modifier.fillMaxWidth().background(PanelBg, shape).border(1.5.dp, Color(0xFFC9A43A), shape).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (o == null || o.n == 0) {
            Column(Modifier.fillMaxWidth().padding(vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("🎯", fontSize = 30.sp)
                Text(stringResource(R.string.fl_started, sinceTxt), color = Color.White, fontFamily = Cairo,
                    fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                Text(stringResource(R.string.op_wait, name), color = TextDim, fontFamily = Cairo, fontSize = 13.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
            return@Column
        }
        val done = o.target + o.stop
        Row(Modifier.fillMaxWidth().background(Color(0xFF1A1508), RoundedCornerShape(14.dp))
            .border(1.dp, Color(0xFF6B5A22), RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.op_rate), color = TextDim, fontFamily = Cairo, fontSize = 12.sp)
                Text(if (o.rate != null) ltr("${Math.round(o.rate * 100)}%") else "—",
                    color = if ((o.rate ?: 0.0) >= 0.5) FlUp else FlDown, fontWeight = FontWeight.Black, fontSize = 34.sp)
                Text(if (done > 0) stringResource(R.string.op_rate_of, o.target, done) else stringResource(R.string.op_none_done),
                    color = TextDim, fontFamily = Cairo, fontSize = 11.5.sp)
            }
            if (o.rate != null) androidx.compose.foundation.Canvas(Modifier.size(80.dp)) {
                val sw = 18f
                val r = androidx.compose.ui.geometry.Size(size.width - sw, size.height - sw)
                val tl = androidx.compose.ui.geometry.Offset(sw / 2, sw / 2)
                drawArc(Color(0xFF3B1A17), 0f, 360f, false, tl, r, style = androidx.compose.ui.graphics.drawscope.Stroke(sw))
                drawArc(FlUp, -90f, (360f * o.rate).toFloat(), false, tl, r,
                    style = androidx.compose.ui.graphics.drawscope.Stroke(sw, cap = androidx.compose.ui.graphics.StrokeCap.Round))
            }
        }
        Text(stringResource(R.string.op_head, sinceTxt, name, o.n, o.target, o.stop, o.open), color = Color.White, fontFamily = Cairo,
            fontSize = 15.sp, lineHeight = 24.sp, modifier = Modifier.fillMaxWidth().background(Color(0xFF1A1508), RoundedCornerShape(14.dp))
                .border(1.dp, Color(0xFF6B5A22), RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 10.dp))
        Text(stringResource(R.string.op_note), color = TextDim, fontFamily = Cairo, fontSize = 12.sp, lineHeight = 18.sp)
        var all by remember(row.asset) { mutableStateOf(false) }
        (if (all) o.list else o.list.take(10)).forEach { x ->
            TradeBox {
                val sellSide = x.side == "SELL_REBUY" || x.side == "HOLD_SELL_ABOVE"
                if (x.side == "SELL_REBUY") {
                    Text(stringResource(R.string.op_sell_rebuy), color = FlDown, fontFamily = Cairo, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                    TradeLine(stringResource(R.string.op_sell), x.at, x.entry)
                    TradeLine(stringResource(R.string.op_rebuy), if (x.why == "TARGET") x.exitAt else null, x.target)
                } else if (x.side == "HOLD_SELL_ABOVE") {
                    Text(stringResource(R.string.op_sell_above), color = FlUp, fontFamily = Cairo, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp)
                    TradeLine(stringResource(R.string.op_since), x.at, null)
                    TradeLine(stringResource(R.string.op_sell), if (x.why == "TARGET") x.exitAt else null, x.target)
                } else {
                    TradeLine(stringResource(R.string.op_buy), x.at, x.entry)
                    if (x.why != null) TradeLine(stringResource(R.string.op_sell), x.exitAt, x.exit)
                }
                Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    val (lbl, col) = when (x.why) {
                        "TARGET" -> stringResource(R.string.op_hit) to FlUp
                        "STOP" -> stringResource(if (x.side == "SELL_REBUY") R.string.op_rose else R.string.op_fell) to FlDown
                        else -> stringResource(if (sellSide && x.side == "SELL_REBUY") R.string.op_open_rebuy else R.string.op_open,
                            ltr(com.goldaiquant.app.Assets.fmt(x.target, group = true))) to H2Gold
                    }
                    Text(lbl, color = col, fontFamily = Cairo, fontWeight = FontWeight.Bold, fontSize = 12.sp,
                        modifier = Modifier.background(col.copy(alpha = 0.15f), RoundedCornerShape(8.dp)).padding(horizontal = 9.dp, vertical = 2.dp))
                    Spacer(Modifier.weight(1f))
                    val tc = if (x.taken) Color(0xFF8AB8FF) else Color(0xFFC9B98A)
                    Text(if (x.holder) stringResource(R.string.op_holder, name) else stringResource(if (x.taken) R.string.op_taken else R.string.op_missed), color = tc, fontFamily = Cairo,
                        fontWeight = FontWeight.Bold, fontSize = 11.5.sp,
                        modifier = Modifier.background(if (x.taken) Color(0xFF20304A) else Color(0xFF2A2620), RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp, vertical = 2.dp))
                }
            }
        }
        if (!all && o.list.size > 10)
            Text(stringResource(R.string.fl_all, o.list.size), color = H2Gold, fontFamily = Cairo, fontWeight = FontWeight.Bold,
                fontSize = 14.sp, modifier = Modifier.fillMaxWidth().clickable(role = Role.Button) { all = true }
                    .padding(vertical = 8.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}
