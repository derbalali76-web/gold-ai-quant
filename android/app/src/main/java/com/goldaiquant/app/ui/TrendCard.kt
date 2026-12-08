package com.goldaiquant.app.ui

import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.goldaiquant.app.Assets
import com.goldaiquant.app.CostBasis
import com.goldaiquant.app.LedgerPlans
import com.goldaiquant.app.R
import com.goldaiquant.app.SimpleAdvice

/**
 * «ماذا أفعل؟» with the trend method (owner 2026-12-08: «قلل التفاصيل التي تربك المبتدئ»): one title, the daily market
 * in one line, two steps or one number, the rule in one sentence. The plan is the one in the public record.
 *  - cash, market UP:   «اشترِ عند الدعم» — part 1 at buy_at, part 2 only at buy2_at, the first target;
 *  - cash, market DOWN: «لا تشترِ الآن» — the level a daily close must pass;
 *  - holder, market UP: «احتفظ» — with his own price (سعر شرائي): the target, then the rising floor;
 *  - holder, market DOWN: «بِع الآن» — buy again at a strong support once the market is up.
 */
@Composable
internal fun TrendCard(pl: LedgerPlans.Plan, asset: String, hold: Boolean, price: Double?, prefs: SharedPreferences,
                       at: Long?) {
    val up = pl.market == "UP"
    val gold = asset == "XAU"
    fun f(v: Double?) = v?.let { ltr(Assets.fmt(it, group = true)) } ?: "—"
    val box = RoundedCornerShape(18.dp)
    Column(Modifier.fillMaxWidth().background(Color(0xFF161618), box).border(1.dp, Color(0xFF3A3018), box).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val (title, col) = when {
            !hold && up && pl.kind == SimpleAdvice.Kind.WAIT_DIP -> R.string.tm_buy_support to BuyGreen
            !hold && up -> R.string.tm_wait_support to WaitGold
            !hold -> R.string.tm_no_buy to Color(0xFFCCCCCC)
            up -> R.string.tm_keep to Color(0xFF8FC1EA)
            else -> R.string.tm_sell to SellRed
        }
        Text(stringResource(title), color = col, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
        // the daily market, one line
        Text((if (up) "✓ " else "✕ ") + stringResource(if (up) R.string.tm_market_up else R.string.tm_market_down),
            color = if (up) BuyGreen else SellRed, fontSize = 14.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.fillMaxWidth().background(if (up) Color(0xFF16301F) else Color(0xFF341A18), RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 8.dp))
        when {
            !hold && up && pl.kind == SimpleAdvice.Kind.WAIT_DIP -> {
                StepRow(1, stringResource(R.string.tm_part1), f(pl.buyAt), true)
                StepRow(2, stringResource(R.string.tm_part2), f(pl.buy2At), false)
                Line(stringResource(R.string.tm_target), f(pl.sellAt), BuyGreen)
                Text(stringResource(R.string.tm_rule_cash), color = TextDim, fontSize = 13.sp, lineHeight = 19.sp)
            }
            !hold && up -> Text(stringResource(R.string.tm_no_strong), color = TextMain, fontSize = 14.sp, lineHeight = 21.sp)
            !hold -> {
                Line(stringResource(R.string.tm_back_above), f(pl.upLevel), TextMain)
                Text(stringResource(R.string.tm_why_wait), color = TextDim, fontSize = 13.sp, lineHeight = 19.sp)
            }
            up -> {
                val cost = remember(asset) { CostBasis.get(prefs, asset) }
                if (cost == null) {
                    Text(stringResource(R.string.tm_keep_no_cost), color = TextMain, fontSize = 14.sp, lineHeight = 21.sp)
                } else {
                    val tg = if (gold) cost + 15.0 else cost * 1.0065
                    val key = "tm_peak_$asset"
                    val peak = remember(asset, price, cost) {
                        val old = prefs.getFloat(key, 0f).toDouble()
                        val p = if (price != null && price >= tg) maxOf(old, price) else old
                        if (p > old) prefs.edit().putFloat(key, p.toFloat()).apply()
                        if (price != null && price < cost) prefs.edit().remove(key).apply()
                        p
                    }
                    Line(stringResource(R.string.tm_your_price), f(cost), TextMain)
                    if (peak >= tg) {
                        val floor = maxOf(tg, if (gold) peak - 25.0 else peak * 0.985)
                        Line(stringResource(R.string.tm_floor), f(floor), BuyGreen)
                        Text(stringResource(R.string.tm_rule_floor), color = TextDim, fontSize = 13.sp, lineHeight = 19.sp)
                    } else {
                        Line(stringResource(R.string.tm_target), f(tg), BuyGreen)
                        Text(stringResource(R.string.tm_rule_keep), color = TextDim, fontSize = 13.sp, lineHeight = 19.sp)
                    }
                }
            }
            else -> {
                Line(stringResource(R.string.tm_back_above), f(pl.upLevel), TextMain)
                Text(stringResource(R.string.tm_why_sell), color = TextDim, fontSize = 13.sp, lineHeight = 19.sp)
            }
        }
        at?.let { t ->
            val hm = java.time.format.DateTimeFormatter.ofPattern("HH:mm").withZone(java.time.ZoneId.systemDefault())
                .format(java.time.Instant.ofEpochMilli(t))
            Row(Modifier.fillMaxWidth().background(Color(0xFF2A230F), RoundedCornerShape(12.dp)).padding(horizontal = 12.dp, vertical = 7.dp)) {
                Text(stringResource(R.string.sa_plan_at, ltr(hm)), color = Gold, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text(" · " + stringResource(R.string.sa_recorded), color = BuyGreen, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun StepRow(n: Int, label: String, value: String, active: Boolean) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(24.dp).background(if (active) Color(0xFF3B2F12) else Color(0xFF2A2A2E), CircleShape),
            contentAlignment = Alignment.Center) {
            Text("$n", color = if (active) Gold else TextDim, fontSize = 12.sp, fontWeight = FontWeight.Black)
        }
        Text(label, color = TextMain, fontSize = 14.sp, modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
        Text(value, color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Line(label: String, value: String, col: Color) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, color = TextDim, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Text(value, color = col, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}
