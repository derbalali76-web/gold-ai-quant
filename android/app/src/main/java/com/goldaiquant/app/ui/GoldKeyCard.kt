package com.goldaiquant.app.ui

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.goldaiquant.app.Assets
import com.goldaiquant.app.LocalDecision
import com.goldaiquant.app.R
import kotlinx.coroutines.launch

/** owner 2026-12-21 («نعم», each user with his own key): gold without a key shows this card in place of the analysis —
 *  1) sign up (Google sign-in on their page), 2) open the key page, with a picture of where the copy button is,
 *  3) back in the app the copied key is found on the clipboard, checked and saved by itself. The clipboard is read
 *  only after the user pressed one of the two buttons, and only a key-shaped text is used. The key stays on the phone. */
@Composable
internal fun GoldKeyCard(bad: Boolean, onTdKey: (String?) -> Unit, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var armed by remember { mutableStateOf(false) }
    var tried by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var ok by remember { mutableStateOf<String?>(null) }
    var err by remember { mutableStateOf<String?>(null) }
    var manual by remember { mutableStateOf("") }
    var returned by remember { mutableIntStateOf(0) }
    val okFmt = stringResource(R.string.gk_found); val badFmt = stringResource(R.string.set_td_bad)

    fun check(k: String) {
        if (busy) return
        busy = true; err = null; tried = k
        scope.launch {
            val r = LocalDecision.checkKey(k)
            busy = false
            r.onSuccess { p -> ok = String.format(okFmt, Assets.fmt(p, group = true)); onTdKey(k) }
             .onFailure { e -> err = String.format(badFmt, e.message ?: "") }
        }
    }
    fun fromClipboard(force: Boolean) {
        val t = try {
            (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip
                ?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString()?.trim()
        } catch (e: Exception) { null } ?: return
        if (!KEY_RX.matches(t)) { if (force) manual = t.take(64); return }
        if (force || t != tried) { manual = t; check(t) }
    }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, armed) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME && armed) { returned++; fromClipboard(false) } }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    fun open(url: String) {
        armed = true
        try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (e: Exception) { }
    }

    val shape = RoundedCornerShape(14.dp)
    // 2026-12-26 (a tester's phone: step 3 was cut off below the screen): the card scrolls inside the room it has, goes down to
    // the key box by itself when the user comes back from the key page, and an arrow says there is more below
    val scroll = androidx.compose.foundation.rememberScrollState()
    androidx.compose.runtime.LaunchedEffect(returned) { if (returned > 0) { kotlinx.coroutines.delay(300); scroll.animateScrollTo(scroll.maxValue) } }
    Box(modifier.fillMaxWidth().background(Card, shape).border(1.5.dp, Gold, shape)) {
    Column(Modifier.fillMaxWidth().verticalScroll(scroll).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("🔑 " + stringResource(R.string.gk_title), color = TextMain, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Text(stringResource(if (bad) R.string.err_bad_gold_key else R.string.gk_note), color = TextDim, fontSize = 13.sp, lineHeight = 19.sp)
        Step(1, stringResource(R.string.gk_s1), stringResource(R.string.gk_s1_btn)) { open("https://twelvedata.com/register") }
        Text(stringResource(R.string.gk_s1_hint), color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(start = 34.dp))
        Step(2, stringResource(R.string.gk_s2), stringResource(R.string.gk_s2_btn)) { open("https://twelvedata.com/account/api-keys") }
        KeyPagePicture(Modifier.padding(start = 34.dp))
        Step(3, stringResource(R.string.gk_s3), null) {}
        when {
            ok != null -> Note("✅ " + ok!!, Color(0xFF5DCAA5))
            busy -> Note(stringResource(R.string.set_td_checking), Gold)
            err != null -> Note(err!!, SellRed)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(value = manual, onValueChange = { manual = it.trim().take(64) }, singleLine = true,
                placeholder = { Text(stringResource(R.string.gk_manual), fontSize = 12.sp) }, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(6.dp))
            Text(stringResource(if (manual.length >= 8) R.string.gk_check else R.string.gk_paste), color = Color.Black,
                fontSize = 13.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.background(Gold, RoundedCornerShape(10.dp)).clickable(role = Role.Button) {
                    if (manual.length >= 8) check(manual) else fromClipboard(true)
                }.padding(horizontal = 12.dp, vertical = 10.dp))
        }
        Text("🔒 " + stringResource(R.string.gk_private), color = TextDim, fontSize = 11.sp)
    }
    if (scroll.canScrollForward) Text("⬇", color = Color.Black, fontSize = 15.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp).background(Gold, CircleShape)
            .clickable(role = Role.Button) { scope.launch { scroll.animateScrollTo(scroll.maxValue) } }.padding(horizontal = 11.dp, vertical = 5.dp))
    }
}

private val KEY_RX = Regex("^[A-Za-z0-9]{24,64}$")

@Composable
private fun Step(n: Int, text: String, button: String?, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Box(Modifier.size(24.dp).background(Gold, CircleShape), contentAlignment = Alignment.Center) {
            Text(n.toString(), color = Color.Black, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(10.dp))
        Text(text, color = TextMain, fontSize = 14.sp, modifier = Modifier.weight(1f))
        if (button != null) Text("$button ↗", color = Gold, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.border(1.dp, Gold, RoundedCornerShape(10.dp)).clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 6.dp))
    }
}

@Composable
private fun Note(t: String, c: Color) = Text(t, color = c, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)

/** A drawn, generic picture of their key page (no screenshot of their site): the key row and its copy button. */
@Composable
private fun KeyPagePicture(m: Modifier) {
    Column(m.fillMaxWidth().background(Color(0xFFF4F4F4), RoundedCornerShape(10.dp)).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides LayoutDirection.Ltr) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("twelvedata.com › API keys", color = Color(0xFF555555), fontSize = 11.sp)
                Row(Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(8.dp))
                    .border(1.dp, Color(0xFFDDDDDD), RoundedCornerShape(8.dp)).padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("Secret key   ••••••••••••", color = Color(0xFF333333), fontSize = 12.sp, modifier = Modifier.weight(1f))
                    Text("Reveal", color = Color(0xFF333333), fontSize = 11.sp,
                        modifier = Modifier.border(1.dp, Color(0xFFCCCCCC), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 3.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("⧉", color = Color(0xFF333333), fontSize = 14.sp,
                        modifier = Modifier.border(2.dp, Color(0xFFE24B4A), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 1.dp))
                }
            }
        }
        Text("⬆ " + stringResource(R.string.gk_point), color = Color(0xFFA32D2D), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}
