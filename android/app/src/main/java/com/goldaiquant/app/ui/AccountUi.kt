package com.goldaiquant.app.ui

import android.app.Activity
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.goldaiquant.app.Account
import com.goldaiquant.app.Billing
import com.goldaiquant.app.R
import kotlinx.coroutines.launch

private val AGold = Color(0xFFE8BE4A)
private val AGreen = Color(0xFF5FD38A)
private val ABg = Color(0xFF141210)

/** owner 2026-12-20 (mockups «نعم»): sign in with Google before the app; the app itself once signed in. */
@Composable
fun AccountGate(content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    var signed by remember { mutableStateOf(Account.signedIn()) }
    val st by Account.status.collectAsState()
    var tried by remember { mutableStateOf(false) }
    LaunchedEffect(signed) {
        if (signed) { Account.load(ctx); Billing.start(ctx); Account.refresh(ctx); tried = true }
    }
    val fake by Account.notGenuine.collectAsState()
    when {
        fake -> NotGenuineScreen()
        !signed -> SignInScreen { signed = true }
        st == null && !tried -> Box(Modifier.fillMaxSize().background(ABg), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = AGold) }
        st == null -> OfflineScreen { tried = false; signed = Account.signedIn() }
        st?.state == "other_device" -> OtherPhoneScreen { signed = Account.signedIn() }
        else -> content()
    }
}

@Composable
private fun SignInScreen(onDone: () -> Unit) {
    val act = LocalContext.current as Activity
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf(false) }
    var code by remember { mutableStateOf("") }
    var reviewer by remember { mutableStateOf(false) }
    if (reviewer) { ReviewerScreen(onBack = { reviewer = false }, onDone = onDone); return }
    Column(Modifier.fillMaxSize().background(ABg).verticalScroll(rememberScrollState()).padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center) {
        Text("AI QUANT", color = AGold, fontSize = 32.sp, fontWeight = FontWeight.Black)
        Text(stringResource(R.string.acc_tagline), color = Color.White, fontSize = 15.sp, textAlign = TextAlign.Center,
            lineHeight = 24.sp, modifier = Modifier.padding(top = 10.dp))
        val rb = RoundedCornerShape(12.dp)
        // owner 2026-12-26 (mockup «نعم»): the free launch months; the plain 30 days when the server did not answer
        val free by MinBuild.free.collectAsState()
        val lead = when (free) {
            "" -> null
            "before" -> stringResource(R.string.launch_free_before)
            else -> com.goldaiquant.app.FreeUse.day(free, locale())?.let { stringResource(R.string.launch_free_until, it) }
        }
        Column(Modifier.fillMaxWidth().padding(vertical = 22.dp).background(Color(0xFF13241A), rb)
            .border(1.dp, Color(0xFF2E6B42), rb).padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(lead?.let { "🎁 $it" } ?: stringResource(R.string.acc_trial_free), color = AGreen, fontSize = 16.sp,
                fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            if (lead != null) Text(stringResource(R.string.launch_free_sub), color = Color(0xFFD8D2C6), fontSize = 13.sp,
                textAlign = TextAlign.Center, lineHeight = 20.sp, modifier = Modifier.padding(top = 4.dp))
        }
        Row(Modifier.fillMaxWidth().background(Color.White, rb).clickable(enabled = !busy) {
            busy = true; err = false
            scope.launch {
                val ok = try { Account.signIn(act); Account.signedIn() } catch (_: Exception) { false }
                if (ok && code.isNotBlank()) Account.applyReferral(act, code)
                busy = false
                if (ok) onDone() else err = true
            }
        }.padding(14.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            if (busy) CircularProgressIndicator(color = Color(0xFF4285F4), modifier = Modifier.height(20.dp))
            else {
                Text("G", color = Color(0xFF4285F4), fontSize = 18.sp, fontWeight = FontWeight.Black)
                Spacer(Modifier.padding(horizontal = 6.dp))
                Text(stringResource(R.string.acc_google), color = Color(0xFF1F1F1F), fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
        // owner 2026-12-20 (mockup «نعم»): a friend's code adds a week to the trial
        Text(stringResource(R.string.ref_have_code), color = AGold, fontSize = 13.sp, modifier = Modifier.padding(top = 14.dp))
        androidx.compose.material3.OutlinedTextField(code, { code = it.uppercase().take(8) }, singleLine = true,
            placeholder = { Text("AQ-XXXX", color = TextDim) }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            colors = androidx.compose.material3.OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White,
                unfocusedTextColor = Color.White, focusedBorderColor = AGold, unfocusedBorderColor = Color(0xFF3A3630)))
        if (err) Text(stringResource(R.string.acc_signin_fail), color = Color(0xFFFF8A8A), fontSize = 13.sp,
            modifier = Modifier.padding(top = 10.dp))
        Text(stringResource(R.string.acc_note), color = TextDim, fontSize = 12.sp, textAlign = TextAlign.Center,
            lineHeight = 18.sp, modifier = Modifier.padding(top = 16.dp))
        // owner 2026-12-28 (mockup «نعم»): Google's reviewers cannot confirm a Google account on the owner's phone
        Text(stringResource(R.string.rv_link), color = Color(0xFFB5AD9E), fontSize = 12.5.sp, textDecoration = TextDecoration.Underline,
            modifier = Modifier.padding(top = 18.dp).clickable(enabled = !busy) { reviewer = true }.padding(8.dp))
    }
}

/** «دخول المراجعين»: one e-mail and its password, for the Google Play review team. No sign-up, no reset. */
@Composable
internal fun ReviewerScreen(onBack: () -> Unit, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var mail by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf(false) }
    androidx.activity.compose.BackHandler { if (!busy) onBack() }
    val rb = RoundedCornerShape(12.dp)
    val cols = androidx.compose.material3.OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White,
        focusedBorderColor = AGold, unfocusedBorderColor = Color(0xFF3A3630), focusedLabelColor = AGold, unfocusedLabelColor = TextDim)
    Column(Modifier.fillMaxSize().background(ABg).imePadding().verticalScroll(rememberScrollState()).padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text("AI QUANT", color = AGold, fontSize = 32.sp, fontWeight = FontWeight.Black)
        Text(stringResource(R.string.rv_link), color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 18.dp))
        Text(stringResource(R.string.rv_sub), color = Color(0xFFD8D2C6), fontSize = 13.5.sp, lineHeight = 21.sp,
            textAlign = TextAlign.Center, modifier = Modifier.padding(top = 8.dp, bottom = 10.dp))
        androidx.compose.material3.OutlinedTextField(mail, { mail = it }, singleLine = true, label = { Text(stringResource(R.string.rv_mail)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, autoCorrectEnabled = false), colors = cols,
            modifier = Modifier.fillMaxWidth())
        androidx.compose.material3.OutlinedTextField(pass, { pass = it }, singleLine = true, label = { Text(stringResource(R.string.rv_pass)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
            visualTransformation = PasswordVisualTransformation(), colors = cols, modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
        if (err) Text(stringResource(R.string.rv_bad), color = Color(0xFFFF8A8A), fontSize = 13.sp, textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 10.dp))
        Box(Modifier.fillMaxWidth().padding(top = 18.dp).background(AGold, rb).clickable(enabled = !busy) {
            busy = true; err = false
            scope.launch {
                val ok = try { Account.signInReviewer(ctx, mail, pass) } catch (_: Exception) { false }
                busy = false
                if (ok) onDone() else err = true
            }
        }.padding(13.dp), contentAlignment = Alignment.Center) {
            if (busy) CircularProgressIndicator(color = Color(0xFF2A2006), modifier = Modifier.height(20.dp))
            else Text(stringResource(R.string.rv_go), color = Color(0xFF2A2006), fontSize = 16.sp, fontWeight = FontWeight.Bold)
        }
        Text(stringResource(R.string.rv_back), color = AGold, fontSize = 14.sp,
            modifier = Modifier.padding(top = 14.dp).clickable(enabled = !busy) { onBack() }.padding(8.dp))
    }
}

@Composable
private fun OfflineScreen(onRetry: () -> Unit) {
    Column(Modifier.fillMaxSize().background(ABg).padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center) {
        Text(stringResource(R.string.acc_offline), color = Color.White, fontSize = 15.sp, textAlign = TextAlign.Center, lineHeight = 23.sp)
        Text(stringResource(R.string.acc_retry), color = Color(0xFF2A2006), fontSize = 15.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 16.dp).background(AGold, RoundedCornerShape(10.dp)).clickable(onClick = onRetry)
                .padding(horizontal = 22.dp, vertical = 10.dp))
    }
}

/** owner 2026-12-24 («ايميل لهاتف واحد»): the account is held by another phone — take it here (once every 30 days)
 *  or sign out and use another account. */
@Composable
private fun OtherPhoneScreen(onSignedOut: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val st by Account.status.collectAsState()
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf(false) }
    val wait = st?.moveAfter?.let { try { java.time.Instant.parse(it) } catch (_: Exception) { null } }
    Column(Modifier.fillMaxSize().background(ABg).padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center) {
        Text(stringResource(R.string.ph_title), color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center)
        Text(stringResource(R.string.ph_sub), color = Color(0xFFD8D2C6), fontSize = 14.sp, textAlign = TextAlign.Center,
            lineHeight = 22.sp, modifier = Modifier.padding(top = 10.dp))
        if (wait != null) {
            val day = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd").format(wait.atZone(java.time.ZoneId.systemDefault()))
            Text(stringResource(R.string.ph_wait, day), color = AGold, fontSize = 14.sp, textAlign = TextAlign.Center,
                lineHeight = 22.sp, modifier = Modifier.padding(top = 18.dp))
        } else {
            Text(stringResource(R.string.ph_move), color = Color(0xFF2A2006), fontSize = 15.sp, fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 18.dp).fillMaxWidth().background(AGold, RoundedCornerShape(10.dp))
                    .clickable(enabled = !busy) {
                        busy = true; err = false
                        scope.launch { val r = Account.movePhone(ctx); busy = false; if (r == null || r == "no_device") err = true }
                    }.padding(vertical = 11.dp))
            Text(stringResource(R.string.ph_move_note), color = TextDim, fontSize = 12.sp, textAlign = TextAlign.Center,
                lineHeight = 18.sp, modifier = Modifier.padding(top = 8.dp))
        }
        if (busy) CircularProgressIndicator(color = AGold, modifier = Modifier.padding(top = 12.dp).height(22.dp))
        if (err) Text(stringResource(R.string.acc_offline), color = Color(0xFFFF8A8A), fontSize = 13.sp,
            textAlign = TextAlign.Center, modifier = Modifier.padding(top = 10.dp))
        Text(stringResource(R.string.ph_signout), color = AGold, fontSize = 14.sp,
            modifier = Modifier.padding(top = 22.dp).clickable { Account.signOut(ctx); onSignedOut() }.padding(8.dp))
    }
}

/** 2026-12-24: the server refused this copy (Play Integrity): install the app from Google Play. */
@Composable
private fun NotGenuineScreen() {
    val ctx = LocalContext.current
    Column(Modifier.fillMaxSize().background(ABg).padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center) {
        Text(stringResource(R.string.ng_title), color = Color.White, fontSize = 19.sp, fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center)
        Text(stringResource(R.string.ng_sub), color = Color(0xFFD8D2C6), fontSize = 14.sp, textAlign = TextAlign.Center,
            lineHeight = 22.sp, modifier = Modifier.padding(top = 10.dp))
        Text(stringResource(R.string.up_button), color = Color(0xFF2A2006), fontSize = 15.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 20.dp).background(AGold, RoundedCornerShape(10.dp)).clickable {
                val pkg = ctx.packageName
                try { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("market://details?id=$pkg"))) }
                catch (_: Exception) { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,
                    android.net.Uri.parse("https://play.google.com/store/apps/details?id=$pkg"))) }
            }.padding(horizontal = 26.dp, vertical = 11.dp))
    }
}

@Composable
internal fun locale(): java.util.Locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]

/** «مجاني حتى 30 أبريل» during the free launch months; null for an ordinary 30-day trial (days left, as before). */
@Composable
internal fun freeText(s: Account.Status?): String? = when {
    s == null || !s.launchFree -> null
    !s.launched -> stringResource(R.string.launch_free_before)
    else -> com.goldaiquant.app.FreeUse.day(s.trialEnds, locale())?.let { stringResource(R.string.launch_free_until, it) }
}

/** A thin strip on the home screen while the trial runs. */
@Composable
fun TrialBar(onSubscribe: () -> Unit) {
    val st by Account.status.collectAsState()
    val s = st ?: return
    if (s.state != "trial" || s.trialDaysLeft == null) return
    val rb = RoundedCornerShape(12.dp)
    Row(Modifier.fillMaxWidth().background(Color(0xFF2A230F), rb).border(1.dp, Color(0xFF6B5A22), rb).clickable(onClick = onSubscribe)
        .padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(freeText(s)?.let { "🎁 $it" } ?: stringResource(R.string.acc_trial_left, s.trialDaysLeft), color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Text(stringResource(R.string.acc_subscribe), color = Color(0xFF2A2006), fontSize = 12.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.background(AGold, RoundedCornerShape(8.dp)).padding(horizontal = 10.dp, vertical = 3.dp))
    }
}

/** Over the locked part of the home screen once the trial ended without a subscription. */
@Composable
fun LockOverlay(onSubscribe: () -> Unit) {
    Column(Modifier.fillMaxSize().background(Color(0xE6100F0D)).clickable(onClick = onSubscribe).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text(stringResource(R.string.acc_locked_title), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(stringResource(R.string.acc_locked_sub), color = Color(0xFFD8D2C6), fontSize = 13.sp, textAlign = TextAlign.Center,
            lineHeight = 20.sp, modifier = Modifier.padding(top = 6.dp))
        Text(stringResource(R.string.acc_subscribe_now), color = Color(0xFF2A2006), fontSize = 15.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 12.dp).background(AGold, RoundedCornerShape(10.dp)).padding(horizontal = 24.dp, vertical = 9.dp))
    }
}

/** owner 2026-12-20 (mockup «نعم», 24.99 for 3 months, no founders' price, no local prices): yearly first choice. */
@Composable
fun PaywallDialog(onClose: () -> Unit) {
    val act = LocalContext.current as Activity
    val plans by Billing.plans.collectAsState()
    var pick by remember { mutableStateOf("yearly") }
    var unavailable by remember { mutableStateOf(false) }
    fun price(id: String, usd: String) = plans.firstOrNull { it.id == id }?.price ?: usd
    val acc by Account.status.collectAsState()
    // owner 2026-12-20 (suggestion 6 «نعم»): the record's real result during the user's own trial, good or bad
    val trialRes by androidx.compose.runtime.produceState<Pair<Int, Int>?>(null) {
        val ends = acc?.trialEnds?.let { try { java.time.Instant.parse(it) } catch (_: Exception) { null } } ?: return@produceState
        val start = acc?.trialStart ?: ends.minusSeconds(30L * 86400).toString()
        val st = com.goldaiquant.app.OurTrades.load() ?: return@produceState
        val w = st.wins.count { it.closed >= start }; val l = st.stops.count { it.closed >= start }
        if (w + l > 0) value = w to (w + l)
    }
    DialogFrame(stringResource(R.string.pw_title), onClose) {
        trialRes?.let { (w, n) -> Text(stringResource(R.string.pw_trial_result, w, n), color = Color(0xFFD8D2C6), fontSize = 13.sp,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)) }
        // owner 2026-12-26 (mockup «نعم»): said plainly — no need to subscribe during the free months, and what it adds
        freeText(acc)?.let {
            val gb = RoundedCornerShape(12.dp)
            Column(Modifier.fillMaxWidth().background(Color(0xFF13241A), gb).border(1.dp, Color(0xFF2E6B42), gb).padding(11.dp)) {
                Text(it, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text(stringResource(R.string.launch_free_no_need), color = Color(0xFFD8D2C6), fontSize = 13.sp, lineHeight = 20.sp,
                    modifier = Modifier.padding(top = 3.dp))
            }
        }
        @Composable
        fun PlanRow(id: String, title: String, sub: String, big: String, unit: String, badge: String? = null, strike: String? = null) {
            val on = pick == id
            val rb = RoundedCornerShape(14.dp)
            Column(Modifier.fillMaxWidth().padding(top = if (badge != null) 10.dp else 6.dp)
                .background(if (on) Color(0xFF2A230F) else Color.Transparent, rb)
                .border(if (on) 2.dp else 1.dp, if (on) AGold else Color(0xFF3A3630), rb).clickable { pick = id }.padding(12.dp)) {
                badge?.let { Text(it, color = Color(0xFF2A2006), fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.background(AGold, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 2.dp)) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text((if (on) "✓ " else "") + title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Row {
                            strike?.let { Text(ltr(it) + "  ", color = TextDim, fontSize = 12.sp, textDecoration = TextDecoration.LineThrough) }
                            Text(sub, color = Color(0xFFD8D2C6), fontSize = 12.sp)
                        }
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(ltr(big), color = if (badge != null) AGold else Color.White, fontSize = if (badge != null) 22.sp else 17.sp, fontWeight = FontWeight.Black)
                        Text(unit, color = TextDim, fontSize = 11.sp)
                    }
                }
            }
        }
        val perMonth = stringResource(R.string.pw_per_month)
        PlanRow("monthly", stringResource(R.string.pw_monthly), stringResource(R.string.pw_monthly_sub), price("monthly", "$9.99"), perMonth)
        PlanRow("yearly", stringResource(R.string.pw_yearly), stringResource(R.string.pw_yearly_sub, ltr(price("yearly", "$79.99"))),
            "$6.67", perMonth, badge = stringResource(R.string.pw_best), strike = "$119.88")
        PlanRow("quarterly", stringResource(R.string.pw_quarterly), stringResource(R.string.pw_quarterly_sub, ltr(price("quarterly", "$24.99"))),
            "$8.33", perMonth)
        // owner 2026-12-25 (mockup «نعم»): a weekly plan to try, last in the list; shown only once Google Play sells it
        val weekly = plans.firstOrNull { it.id == "weekly" }
        if (weekly != null) PlanRow("weekly", stringResource(R.string.pw_weekly), stringResource(R.string.pw_weekly_sub),
            weekly.price, stringResource(R.string.pw_per_week))
        val chosen = when (pick) { "weekly" -> weekly?.price ?: "$3.99"; "monthly" -> price("monthly", "$9.99"); "quarterly" -> price("quarterly", "$24.99"); else -> price("yearly", "$79.99") }
        Text(stringResource(R.string.pw_buy, ltr(chosen)), color = Color(0xFF2A2006), fontSize = 17.sp, fontWeight = FontWeight.Black,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 12.dp).background(AGold, RoundedCornerShape(14.dp))
                .clickable { unavailable = !Billing.buy(act, pick) }.padding(14.dp))
        if (unavailable) Text(stringResource(R.string.pw_unavailable), color = Color(0xFFFF8A8A), fontSize = 13.sp,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
        Text(stringResource(R.string.pw_terms), color = TextDim, fontSize = 11.sp, textAlign = TextAlign.Center, lineHeight = 17.sp,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
    }
}


/** owner 2026-12-20 (mockup «نعم»): the account's own code, share, and what it earned. */
@Composable
fun ReferralCard() {
    val ctx = LocalContext.current
    val st by Account.status.collectAsState()
    val code = st?.refCode ?: return
    val rb = RoundedCornerShape(10.dp)
    Column(Modifier.fillMaxWidth().padding(12.dp)) {
        Text(stringResource(R.string.ref_title), color = Color.White, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Text(stringResource(R.string.ref_sub), color = Color(0xFFD8D2C6), fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(top = 4.dp))
        val shareTxt = stringResource(R.string.ref_share_text, code)
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(ltr(code), color = AGold, fontSize = 18.sp, fontWeight = FontWeight.Black, textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f).background(Color(0xFF0B0B0D), rb).padding(10.dp))
            Text(stringResource(R.string.ref_share), color = Color(0xFF2A2006), fontSize = 13.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.background(AGold, rb).clickable {
                    try { ctx.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND)
                        .setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, shareTxt), null)) } catch (_: Exception) {}
                }.padding(horizontal = 14.dp, vertical = 10.dp))
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Column(Modifier.weight(1f).background(Color(0xFF0B0B0D), rb).padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.ref_signed), color = TextDim, fontSize = 11.sp)
                Text("${st?.refSigned ?: 0}", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
            Column(Modifier.weight(1f).background(Color(0xFF13241A), rb).border(1.dp, Color(0xFF2E6B42), rb).padding(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(R.string.ref_weeks), color = TextDim, fontSize = 11.sp)
                Text("${st?.refPaid ?: 0}", color = AGreen, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** owner 2026-12-20 (suggestion 6 «نعم»): the plans screen opens by itself once, when 5 days of the trial are left. */
@Composable
fun TrialReminder(onFreeEnds: () -> Unit, onOpen: () -> Unit) {
    val ctx = LocalContext.current
    val st by Account.status.collectAsState()
    val left = st?.takeIf { it.state == "trial" }?.trialDaysLeft ?: return
    LaunchedEffect(left) {
        val p = ctx.getSharedPreferences("account", android.content.Context.MODE_PRIVATE)
        // owner 2026-12-26: once, a month before the free launch months end — with the date, so a later date is said again
        if (left > 5 && com.goldaiquant.app.FreeUse.remind(st) && p.getString("free_ends_shown", null) != st?.trialEnds) {
            p.edit().putString("free_ends_shown", st?.trialEnds).apply(); onFreeEnds(); return@LaunchedEffect
        }
        if (left <= 5 && !p.getBoolean("day25_shown", false)) { p.edit().putBoolean("day25_shown", true).apply(); onOpen() }
    }
}

/** owner 2026-12-26 (mockup «نعم»): what stays free when the launch months end. */
@Composable
internal fun FreeEndsDialog(onPlans: () -> Unit, onClose: () -> Unit) {
    val st by Account.status.collectAsState()
    val day = com.goldaiquant.app.FreeUse.day(st?.trialEnds, locale()) ?: ""
    DialogFrame(stringResource(R.string.launch_free_ends, day), onClose) {
        Text(stringResource(R.string.launch_free_stays), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        for (r in listOf(R.string.launch_free_s1, R.string.launch_free_s2, R.string.launch_free_s3, R.string.launch_free_s4))
            Text("✓ " + stringResource(r), color = Color(0xFFD8D2C6), fontSize = 14.sp, lineHeight = 22.sp)
        Text(stringResource(R.string.launch_free_rest), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
        val rb = RoundedCornerShape(12.dp)
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.launch_free_ok), color = Color(0xFF2A2006), fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f).background(AGold, rb).clickable(onClick = onClose).padding(11.dp))
            Text(stringResource(R.string.launch_free_plans), color = AGold, fontSize = 15.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f).border(1.dp, AGold, rb).clickable(onClick = onPlans).padding(11.dp))
        }
    }
}
