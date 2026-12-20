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
import androidx.compose.foundation.shape.RoundedCornerShape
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
    when {
        !signed -> SignInScreen { signed = true }
        st == null && !tried -> Box(Modifier.fillMaxSize().background(ABg), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = AGold) }
        st == null -> OfflineScreen { tried = false; signed = Account.signedIn() }
        else -> content()
    }
}

@Composable
private fun SignInScreen(onDone: () -> Unit) {
    val act = LocalContext.current as Activity
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(ABg).padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center) {
        Text("AI QUANT", color = AGold, fontSize = 32.sp, fontWeight = FontWeight.Black)
        Text(stringResource(R.string.acc_tagline), color = Color.White, fontSize = 15.sp, textAlign = TextAlign.Center,
            lineHeight = 24.sp, modifier = Modifier.padding(top = 10.dp))
        val rb = RoundedCornerShape(12.dp)
        Text(stringResource(R.string.acc_trial_free), color = AGreen, fontSize = 16.sp, fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 22.dp)
                .background(Color(0xFF13241A), rb).border(1.dp, Color(0xFF2E6B42), rb).padding(12.dp))
        Row(Modifier.fillMaxWidth().background(Color.White, rb).clickable(enabled = !busy) {
            busy = true; err = false
            scope.launch {
                val ok = try { Account.signIn(act); Account.signedIn() } catch (_: Exception) { false }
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
        if (err) Text(stringResource(R.string.acc_signin_fail), color = Color(0xFFFF8A8A), fontSize = 13.sp,
            modifier = Modifier.padding(top = 10.dp))
        Text(stringResource(R.string.acc_note), color = TextDim, fontSize = 12.sp, textAlign = TextAlign.Center,
            lineHeight = 18.sp, modifier = Modifier.padding(top = 16.dp))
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

/** A thin strip on the home screen while the trial runs. */
@Composable
fun TrialBar(onSubscribe: () -> Unit) {
    val st by Account.status.collectAsState()
    val s = st ?: return
    if (s.state != "trial" || s.trialDaysLeft == null) return
    val rb = RoundedCornerShape(12.dp)
    Row(Modifier.fillMaxWidth().background(Color(0xFF2A230F), rb).border(1.dp, Color(0xFF6B5A22), rb).clickable(onClick = onSubscribe)
        .padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.acc_trial_left, s.trialDaysLeft), color = Color.White, fontSize = 13.sp, modifier = Modifier.weight(1f))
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
    DialogFrame(stringResource(R.string.pw_title), onClose) {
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
        val chosen = when (pick) { "monthly" -> price("monthly", "$9.99"); "quarterly" -> price("quarterly", "$24.99"); else -> price("yearly", "$79.99") }
        Text(stringResource(R.string.pw_buy, ltr(chosen)), color = Color(0xFF2A2006), fontSize = 17.sp, fontWeight = FontWeight.Black,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 12.dp).background(AGold, RoundedCornerShape(14.dp))
                .clickable { unavailable = !Billing.buy(act, pick) }.padding(14.dp))
        if (unavailable) Text(stringResource(R.string.pw_unavailable), color = Color(0xFFFF8A8A), fontSize = 13.sp,
            textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
        Text(stringResource(R.string.pw_terms), color = TextDim, fontSize = 11.sp, textAlign = TextAlign.Center, lineHeight = 17.sp,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
    }
}
