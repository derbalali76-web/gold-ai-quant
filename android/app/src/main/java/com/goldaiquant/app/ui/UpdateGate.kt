package com.goldaiquant.app.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.goldaiquant.app.BuildConfig
import com.goldaiquant.app.R
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.UpdateAvailability
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** owner 2026-12-24 (forced update, «نعم»): the server names the oldest build allowed; an older phone must update
 *  from Google Play first (Play's own full-screen update, or a screen with a button to the store). The last answer is
 *  kept, so the rule also holds offline. No answer at all = no block. */
object MinBuild {
    private const val KEY = "min_build"
    /** owner 2026-12-26: "before" the launch, the last free day, or "" (not known, or over) — for the sign-in screen */
    val free = kotlinx.coroutines.flow.MutableStateFlow("")

    fun cached(ctx: Context): Int = ctx.getSharedPreferences("gold_ai_quant", Context.MODE_PRIVATE).getInt(KEY, 0)

    suspend fun fetch(ctx: Context): Int? = withContext(Dispatchers.IO) {
        val url = (ctx.getSharedPreferences("gold_ai_quant", Context.MODE_PRIVATE).getString("server_url", null)
            ?: "https://gold-ai-quant.onrender.com").trimEnd('/') + "/app/min-build"
        try {
            val c = (java.net.URI(url).toURL().openConnection() as java.net.HttpURLConnection).apply {
                connectTimeout = 20_000; readTimeout = 60_000
            }
            try {
                if (c.responseCode !in 200..299) return@withContext null
                val o = JSONObject(c.inputStream.bufferedReader().readText()); val n = o.optInt("min_build", 0)
                free.value = o.optString("free")
                ctx.getSharedPreferences("gold_ai_quant", Context.MODE_PRIVATE).edit().putInt(KEY, n).apply()
                n
            } finally { c.disconnect() }
        } catch (_: Exception) { null }
    }

    fun needsUpdate(min: Int): Boolean = BuildConfig.VERSION_CODE in 1 until min
}

@Composable
fun UpdateGate(content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    var min by remember { mutableIntStateOf(MinBuild.cached(ctx)) }
    LaunchedEffect(Unit) { MinBuild.fetch(ctx)?.let { min = it } }
    if (!MinBuild.needsUpdate(min)) { content(); return }
    LaunchedEffect(min) {   // Google Play's own full-screen update when the app came from the store
        val act = ctx as? Activity ?: return@LaunchedEffect
        try {
            val m = AppUpdateManagerFactory.create(act)
            val info = m.appUpdateInfo.await()
            if (info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE && info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE))
                m.startUpdateFlowForResult(info, act, AppUpdateOptions.newBuilder(AppUpdateType.IMMEDIATE).build(), 4242)
        } catch (_: Exception) { }
    }
    Column(Modifier.fillMaxSize().background(Color(0xFF141210)).padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center) {
        Text("AI QUANT", color = Color(0xFFE8BE4A), fontSize = 28.sp, fontWeight = FontWeight.Black)
        Text(stringResource(R.string.up_title), color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center, modifier = Modifier.padding(top = 18.dp))
        Text(stringResource(R.string.up_sub), color = Color(0xFFD8D2C6), fontSize = 14.sp, textAlign = TextAlign.Center,
            lineHeight = 22.sp, modifier = Modifier.padding(top = 8.dp))
        Text(stringResource(R.string.up_button), color = Color(0xFF2A2006), fontSize = 15.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 20.dp).background(Color(0xFFE8BE4A), RoundedCornerShape(10.dp)).clickable {
                val pkg = ctx.packageName
                try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pkg"))) }
                catch (_: Exception) { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$pkg"))) }
            }.padding(horizontal = 26.dp, vertical = 11.dp))
    }
}
