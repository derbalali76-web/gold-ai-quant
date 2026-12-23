package com.goldaiquant.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.goldaiquant.app.MarketBrief
import com.goldaiquant.app.R
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** owner 2026-12-21 (mockup «نعم»): the report behind «ماذا يقول السوق؟» — it always opens with why the market is
 *  where it is now (a sharp move, or a quiet market), then the news, the app's levels, what usually follows, the two
 *  positions, and the sources. */
@Composable
internal fun MarketSheet(asset: String, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var note by remember(asset) { mutableStateOf<MarketBrief.Note?>(null) }
    var done by remember(asset) { mutableStateOf(false) }
    LaunchedEffect(asset) {
        note = MarketBrief.fetch(ctx, asset); done = true
        // 2026-12-23 (owner «حاولت عدة مرات»): the first note takes up to a minute — ask again by itself, no reopening
        var tries = 0
        while (note == null && MarketBrief.status == "WAIT" && tries < 12) {
            kotlinx.coroutines.delay(10_000); tries++
            note = MarketBrief.fetch(ctx, asset)
        }
    }
    DialogFrame(stringResource(R.string.mk_title) + " · " + stringResource(com.goldaiquant.app.Assets.nameRes(asset)), onClose) {
        Column(Modifier.fillMaxWidth().heightIn(max = 560.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val n = note
            if (n == null) {
                Text(stringResource(if (done) R.string.mk_none else R.string.mk_loading), color = TextDim, fontSize = 13.sp)
                if (done) {
                    val st = MarketBrief.status
                    val why = when {
                        st == "NO_KEY" -> stringResource(R.string.mk_no_key)
                        st == "WAIT" -> stringResource(R.string.mk_wait)
                        st == "OFFLINE" -> stringResource(R.string.mk_offline)
                        st != null && st.startsWith("ERROR:") -> stringResource(R.string.mk_err, st.removePrefix("ERROR:"))
                        else -> null
                    }
                    why?.let { Text(it, color = Color(0xFFF0C75E), fontSize = 12.sp, lineHeight = 18.sp) }
                }
                return@Column
            }
            val (bg, edge, fg) = when (n.state) {
                "MOVE_UP" -> Triple(Color(0xFF0F2416), Color(0xFF2E6B42), Color(0xFF7EE2A0))
                "MOVE_DOWN" -> Triple(Color(0xFF2A1010), Color(0xFF7A3030), Color(0xFFF08080))
                else -> Triple(Color(0xFF1D1A12), Color(0xFF6B5A22), Color(0xFFF0C75E))
            }
            val rb = RoundedCornerShape(10.dp)
            Column(Modifier.fillMaxWidth().background(bg, rb).border(1.dp, edge, rb).padding(9.dp)) {
                Text((if (n.state.startsWith("MOVE")) "⚡ " else "") + n.whyTitle, color = fg, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text(n.why, color = TextMain, fontSize = 13.sp, lineHeight = 20.sp)
            }
            @Composable
            fun head(id: Int) = Text(stringResource(id), color = Gold, fontSize = 13.5.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 4.dp))
            @Composable
            fun bullets(l: List<String>) = l.forEach { Text("• $it", color = TextMain, fontSize = 13.sp, lineHeight = 20.sp) }
            if (n.drivers.isNotEmpty()) { head(R.string.mk_drivers); bullets(n.drivers) }
            if (n.technical.isNotEmpty()) { head(R.string.mk_tech); bullets(n.technical) }
            if (n.expect.isNotBlank()) { head(R.string.mk_expect); Text(n.expect, color = TextMain, fontSize = 13.sp, lineHeight = 20.sp) }
            head(R.string.mk_means)
            if (n.cash.isNotBlank()) Text(stringResource(R.string.mk_cash) + " " + n.cash, color = TextMain, fontSize = 13.sp, lineHeight = 20.sp)
            if (n.holder.isNotBlank()) Text(stringResource(R.string.mk_holder) + " " + n.holder, color = TextMain, fontSize = 13.sp, lineHeight = 20.sp)
            if (n.sources.isNotEmpty()) {
                head(R.string.mk_sources)
                val uri = LocalUriHandler.current
                n.sources.forEach { s ->
                    Text(s.title + " ↗", color = Color(0xFF8AB4F8), fontSize = 12.5.sp,
                        modifier = Modifier.clickable(role = Role.Button) { try { uri.openUri(s.url) } catch (e: Exception) { } }.padding(vertical = 2.dp))
                }
            }
            Text(stringResource(R.string.mk_foot, n.at.atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm"))),
                color = Color(0xFF888888), fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
        }
    }
}
