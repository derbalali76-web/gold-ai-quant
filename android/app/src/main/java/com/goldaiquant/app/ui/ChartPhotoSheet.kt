package com.goldaiquant.app.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.goldaiquant.app.Assets
import com.goldaiquant.app.ChartPhoto
import com.goldaiquant.app.ChartShare
import com.goldaiquant.app.R
import com.goldaiquant.app.RewardedAds
import com.goldaiquant.app.ZoneMap
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The small button under the chart in the price card (owner 2026-12-25: no extra row on a full screen). */
@Composable
internal fun ChartPhotoChip(onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Row(Modifier.clip(shape).background(Color(0xFF1D1A12)).border(1.dp, H2Gold, shape)
        .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.PhotoCamera, null, tint = H2Gold, modifier = Modifier.size(17.dp))
        Spacer(Modifier.width(5.dp))
        FitText(stringResource(R.string.cp_btn), Color.White, 12.sp, fontWeight = FontWeight.Bold)
    }
}

/** «حلّل صورة شارت»: send a picture, get a reading (trend, zones, what it means). */
@Composable
internal fun ChartPhotoSheet(asset: String, price: Double?, ours: ZoneMap.Map?, onPlans: () -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var quota by remember { mutableStateOf<ChartPhoto.Quota?>(null) }
    var pic by remember { mutableStateOf<Bitmap?>(null) }
    var busy by remember { mutableStateOf(false) }
    var ans by remember { mutableStateOf<ChartPhoto.Answer?>(null) }
    var shot by rememberSaveable { mutableStateOf<String?>(null) }
    var adBusy by remember { mutableStateOf(false) }
    var adSaid by remember { mutableStateOf<Int?>(null) }
    val act = remember(ctx) { ctx.findActivity() }
    LaunchedEffect(Unit) { quota = ChartPhoto.quota(ctx) ?: quota }

    // owner 2026-12-25 (mockup «نعم»): 1 reading for a finished ad; our server gives it after Google's own call
    val watchAd: () -> Unit = {
        if (!adBusy && act != null) {
            adBusy = true; adSaid = null
            scope.launch {
                try {
                    val t = ChartPhoto.adTicket(ctx)
                    when (if (t == null) RewardedAds.End.NONE else RewardedAds.watch(act, t)) {
                        RewardedAds.End.NONE -> adSaid = R.string.cp_ad_none
                        RewardedAds.End.CLOSED -> adSaid = R.string.cp_ad_closed
                        RewardedAds.End.EARNED -> {
                            for (i in 1..8) {
                                delay(1500)
                                ChartPhoto.quota(ctx)?.let { quota = it }
                                if (quota?.any == true) break
                            }
                            if (quota?.any == true) { if (ans?.reading == null) ans = null } else adSaid = R.string.cp_ad_late
                        }
                    }
                } finally { adBusy = false }
            }
        }
    }

    val take: (Uri) -> Unit = { uri ->
        if (!busy) {
            busy = true; ans = null
            scope.launch {
                val b = ChartPhoto.load(ctx, uri)
                pic = b
                val a = if (b == null) ChartPhoto.Answer(null, "UNCLEAR", null, null) else ChartPhoto.read(ctx, b)
                a.quota?.let { quota = it }
                ans = a; busy = false
            }
        }
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { u -> if (u != null) take(u) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) shot?.let { take(Uri.parse(it)) }
    }
    val openPick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    val openCamera = {
        try {
            val f = java.io.File(ctx.cacheDir, "share").apply { mkdirs() }.let { java.io.File(it, "chart_photo.jpg") }
            val u = FileProvider.getUriForFile(ctx, ctx.packageName + ".share", f)
            shot = u.toString()
            camera.launch(u)
        } catch (_: Exception) { ans = ChartPhoto.Answer(null, "NO_CAMERA", null, null) }
    }

    DialogFrame(stringResource(R.string.cp_title), onClose) {
        val r = ans?.reading
        pic?.let {
            Image(it.asImageBitmap(), null, contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxWidth().heightIn(max = 230.dp).clip(RoundedCornerShape(10.dp)).background(Color.Black))
        }
        if (busy) {
            Row(Modifier.fillMaxWidth().padding(vertical = 14.dp), horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(color = Gold, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.cp_wait), color = TextMain, fontSize = 13.sp)
            }
            return@DialogFrame
        }
        val code = com.goldaiquant.app.Account.status.value?.refCode
        if (r != null) {
            Reading(r, asset, price, ours)
            // owner 2026-12-25 (mockup «نعم»): the reading as a picture with the user's code — 5 readings for both
            Wide(stringResource(R.string.cp_share), true) { ChartShare.share(ctx, r, code) }
            Text(stringResource(R.string.cp_share_sub), color = TextDim, fontSize = 11.sp, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth())
        }
        else {
            val why = ans?.why
            if (why != null) {
                Text(stringResource(photoWhy(why)), color = WaitGold, fontSize = 13.sp, lineHeight = 20.sp)
            } else Text(stringResource(R.string.cp_hint), color = TextMain, fontSize = 13.sp, lineHeight = 20.sp)
        }
        val out = quota?.any == false
        if (!out) {
            Wide(stringResource(if (r != null) R.string.cp_again else R.string.cp_pick), r == null, openPick)
            Wide(stringResource(R.string.cp_camera), false, openCamera)
        }
        else if ((quota?.limit ?: 30) < 30) {
            Text(stringResource(R.string.cp_out), color = GoldLight, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
            Option(stringResource(R.string.cp_o_invite), stringResource(R.string.cp_o_invite_sub), stringResource(R.string.cp_o_invite_n), true) {
                ChartShare.share(ctx, r, code) }
            if ((quota?.ads ?: 0) > 0 && act != null)
                Option(stringResource(R.string.cp_o_ad), stringResource(if (adBusy) R.string.cp_ad_wait else R.string.cp_o_ad_sub),
                    stringResource(R.string.cp_o_ad_n), false, watchAd)
            adSaid?.let { Text(stringResource(it), color = WaitGold, fontSize = 12.sp, lineHeight = 18.sp) }
            Option(stringResource(R.string.acc_subscribe), stringResource(R.string.cp_o_sub_sub), stringResource(R.string.cp_o_sub_n), false, onPlans)
            Text(stringResource(R.string.cp_o_tomorrow), color = TextDim, fontSize = 12.sp, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp))
            if (act != null && RewardedAds.choicesNeeded(act))
                Text(stringResource(R.string.cp_ad_choices), color = GoldLight, fontSize = 12.sp, textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().clickable(role = Role.Button) { RewardedAds.choices(act) }.padding(vertical = 8.dp))
        }
        quota?.let { (left, limit, bonus) ->
            Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                Text(stringResource(R.string.cp_left), color = TextDim, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Text(stringResource(R.string.cp_left_n, left, limit), color = GoldLight, fontSize = 12.sp)
            }
            if (bonus > 0) Row(Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.cp_bonus), color = TextDim, fontSize = 12.sp, modifier = Modifier.weight(1f))
                Text(ltr("+$bonus"), color = GoldLight, fontSize = 12.sp)
            }
        }
        Text(stringResource(if (r != null) R.string.cp_foot else R.string.cp_privacy), color = Color(0xFF888888), fontSize = 11.sp,
            lineHeight = 16.sp, modifier = Modifier.padding(top = 4.dp))
        // owner 2026-12-26: the sentence on where the photo goes left this sheet; the policy says it in full, one tap away
        if (r == null) Text(stringResource(R.string.st_privacy), color = GoldLight, fontSize = 11.sp,
            modifier = Modifier.clickable(role = Role.Button) {
                try { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(PRIVACY_URL))) } catch (_: Exception) {}
            }.padding(vertical = 6.dp))
    }
}

private fun photoWhy(why: String): Int = when (why) {
    "NOT_CHART" -> R.string.cp_e_not; "UNCLEAR" -> R.string.cp_e_unclear
    "LIMIT" -> R.string.cp_e_limit; "TRIES" -> R.string.cp_e_tries; "BUSY" -> R.string.cp_e_busy
    "OFFLINE" -> R.string.cp_e_offline; "SIGN_IN" -> R.string.cp_e_sign; "PHONE" -> R.string.cp_e_phone
    "OFF" -> R.string.cp_e_off; "NO_CAMERA" -> R.string.cp_e_camera
    else -> R.string.cp_e_failed
}

@Composable
private fun Wide(text: String, main: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Text(text, color = if (main) Color(0xFF14100A) else GoldLight, fontSize = 14.sp, fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 4.dp).clip(shape)
            .background(if (main) Gold else Color.Transparent).border(1.dp, Gold, shape)
            .clickable(role = Role.Button, onClick = onClick).padding(vertical = 11.dp))
}

@Composable
private fun Option(title: String, sub: String, gain: String, first: Boolean, onClick: () -> Unit) {
    val s = RoundedCornerShape(12.dp)
    Row(Modifier.fillMaxWidth().padding(top = 4.dp).clip(s).background(if (first) Color(0xFF2A230F) else Color.Transparent)
        .border(if (first) 2.dp else 1.dp, if (first) Gold else CardEdge, s).clickable(role = Role.Button, onClick = onClick).padding(11.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text(sub, color = TextDim, fontSize = 12.sp, lineHeight = 16.sp)
        }
        Spacer(Modifier.width(8.dp))
        Text(gain, color = GoldLight, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Line(k: String, v: String, c: Color = TextMain) = Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
    Text(k, color = TextDim, fontSize = 13.sp, modifier = Modifier.weight(1f))
    Text(v, color = c, fontSize = 14.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.End)
}

@Composable
private fun Reading(r: ChartPhoto.Reading, asset: String, price: Double?, ours: ZoneMap.Map?) {
    fun z(l: List<ChartPhoto.Zone>) = l.joinToString("\n") {
        ltr(if (it.low == it.high) Assets.fmt(it.low) else Assets.fmt(it.low) + " – " + Assets.fmt(it.high)) }
    val name = listOfNotNull(r.asset?.let { stringResource(Assets.nameRes(it)) }, r.frame?.let { ltr(it) }).joinToString(" · ")
    if (name.isNotEmpty()) Text(name, color = GoldLight, fontSize = 13.sp)
    Line(stringResource(R.string.cp_trend), stringResource(when (r.trend) {
        "UP" -> R.string.h2_up; "DOWN" -> R.string.h2_down; else -> R.string.h2_side }))
    val none = stringResource(R.string.cp_none)
    Line(stringResource(R.string.h2_res), z(r.resistances).ifEmpty { none }, if (r.resistances.isEmpty()) TextDim else Color(0xFFFF9B9E))
    Line(stringResource(R.string.h2_sup), z(r.supports).ifEmpty { none }, if (r.supports.isEmpty()) TextDim else Color(0xFF7BE8A8))
    Line(stringResource(R.string.cp_clarity), stringResource(if (r.clarity == "good") R.string.cp_good else R.string.cp_fair))
    if (r.meaning.isNotBlank()) {
        Text(stringResource(R.string.cp_meaning), color = Gold, fontSize = 13.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp))
        Text(r.meaning, color = TextMain, fontSize = 13.sp, lineHeight = 20.sp)
    }
    val said = when (val c = ChartPhoto.compare(r, asset, price, ours)) {
        null -> null
        is ChartPhoto.Compare.Other -> stringResource(R.string.cp_c_other, stringResource(Assets.nameRes(c.asset)))
        ChartPhoto.Compare.OldPicture -> stringResource(R.string.cp_c_old)
        is ChartPhoto.Compare.Zones -> listOfNotNull(
            c.support?.let { stringResource(if (it == ChartPhoto.Match.NEAR) R.string.cp_c_sup_near else R.string.cp_c_sup_far) },
            c.resistance?.let { stringResource(if (it == ChartPhoto.Match.NEAR) R.string.cp_c_res_near else R.string.cp_c_res_far) })
            .joinToString("\n")
    }
    if (said != null) {
        val s = RoundedCornerShape(10.dp)
        Column(Modifier.fillMaxWidth().padding(top = 4.dp).background(Color(0xFF1D1A12), s).border(1.dp, CardEdge, s).padding(9.dp)) {
            Text(stringResource(R.string.cp_compare), color = GoldLight, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(said, color = TextMain, fontSize = 13.sp, lineHeight = 20.sp)
        }
    }
}
