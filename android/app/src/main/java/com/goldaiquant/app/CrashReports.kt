package com.goldaiquant.app

import android.content.Context
import com.google.firebase.crashlytics.FirebaseCrashlytics

/** Anonymous crash reports (owner 2026-12-07): only the crash itself (stack trace, app version, phone model, Android
 *  version) — no account, no token, no prices, no keys, no user id. On by default; Settings can turn it off. */
object CrashReports {
    const val KEY = "crash_reports"
    fun enabled(ctx: Context) = ctx.getSharedPreferences("gold_ai_quant", Context.MODE_PRIVATE).getBoolean(KEY, true)
    fun apply(ctx: Context) = try {
        FirebaseCrashlytics.getInstance().setCrashlyticsCollectionEnabled(enabled(ctx))
    } catch (e: Exception) { }
    fun set(ctx: Context, on: Boolean) {
        ctx.getSharedPreferences("gold_ai_quant", Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply()
        apply(ctx)
    }
}
