package com.goldaiquant.app

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.time.Instant

/** owner 2026-12-21 (mockup «نعم»): «ماذا يقول السوق؟» — the server's AI market note (news + the app's numbers). */
object MarketBrief {
    data class Source(val title: String, val url: String)
    data class Note(val id: String, val at: Instant, val state: String, val movePct: Double?, val whyTitle: String,
                    val why: String, val drivers: List<String>, val technical: List<String>, val expect: String,
                    val cash: String, val holder: String, val sources: List<Source>)

    /** why there is no note (for the sheet): NO_KEY, ERROR:<text>, WAIT (first note being written) or OFFLINE */
    @Volatile var status: String? = null

    // 2026-12-21 (owner: a French market alert in the Arabic app): the CHOSEN language, not the context's — the
    // background worker passed the plain application context, which follows the phone's language
    fun lang(ctx: Context): String = when (LanguageStore.resolve(ctx).tag.substringBefore('-')) {
        "ar" -> "ar"; "fr" -> "fr"; "es" -> "es"; "pt" -> "pt"; else -> "en"
    }

    private fun server(ctx: Context): String = (ctx.getSharedPreferences("gold_ai_quant", Context.MODE_PRIVATE)
        .getString("server_url", null) ?: "https://gold-ai-quant.onrender.com").trimEnd('/')

    fun parse(body: String?, lang: String): Note? = try {
        val b = JSONObject(body ?: "").optJSONObject("brief")
        val t = b?.optJSONObject("text")?.let { it.optJSONObject(lang) ?: it.optJSONObject("en") }
        if (b == null || t == null) null else {
            fun list(k: String) = t.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() } }.orEmpty()
            val src = b.optJSONArray("sources")?.let { a -> (0 until a.length()).mapNotNull { i ->
                a.optJSONObject(i)?.let { o -> Source(o.optString("title"), o.optString("url")).takeIf { it.url.startsWith("https://") } } } }.orEmpty()
            Note(b.optString("id"), Instant.parse(b.optString("at").replace("+00:00", "Z")), b.optString("state", "NORMAL"),
                b.optDouble("move_pct").takeIf { !b.isNull("move_pct") && it.isFinite() }, t.optString("why_title"),
                t.optString("why"), list("drivers"), list("technical"), t.optString("expect"), t.optString("cash"),
                t.optString("holder"), src)
        }
    } catch (e: Exception) { null }

    suspend fun fetch(ctx: Context, asset: String): Note? = withContext(Dispatchers.IO) {
        val p = ctx.getSharedPreferences("gold_ai_quant", Context.MODE_PRIVATE)
        val key = "mk_brief_$asset"
        val body = try {
            // 2026-12-24: the note is for entitled accounts — the server checks the sign-in and this phone
            val idt = try { Account.idToken() } catch (_: Exception) { null }
            val c = (java.net.URI(server(ctx) + "/market/brief?asset=" + asset).toURL().openConnection() as java.net.HttpURLConnection)
                .apply {
                    connectTimeout = 15_000; readTimeout = 60_000
                    idt?.let { setRequestProperty("Authorization", "Bearer $it") }
                    setRequestProperty("X-AQ-Device", Account.androidId(ctx))
                }
            c.inputStream.bufferedReader().use { it.readText() }.also { body ->
                if (parse(body, "en") != null) p.edit().putString(key, body).apply()
                status = try {
                    val o = JSONObject(body)
                    when {
                        !o.optBoolean("enabled") -> "NO_KEY"
                        !o.isNull("error") && o.optString("error").isNotBlank() -> "ERROR:" + o.optString("error")
                        else -> "WAIT"
                    }
                } catch (e: Exception) { null }
            }
        } catch (e: Exception) { status = "OFFLINE"; null }
        parse(body, lang(ctx)) ?: parse(p.getString(key, null), lang(ctx))   // the last good note when offline
    }
}
