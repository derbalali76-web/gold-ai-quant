package com.goldaiquant.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** owner 2026-12-25 (mockup «نعم»): «حلّل صورة شارت» — the server reads a chart picture (trend, zones, what it means;
 *  never an entry, target or stop). 3 a day in the trial, 1 after it, 30 for subscribers; the server counts. Outside «صفقاتنا» and the record. */
object ChartPhoto {
    data class Zone(val low: Double, val high: Double)
    data class Reading(val asset: String?, val frame: String?, val trend: String, val price: Double?, val clarity: String,
                       val supports: List<Zone>, val resistances: List<Zone>, val meaning: String)
    /** [why]: null with a reading; else NOT_CHART, UNCLEAR, LIMIT, TRIES, BUSY, FAILED, OFFLINE, SIGN_IN, PHONE or OFF */
    data class Answer(val reading: Reading?, val why: String?, val left: Int?, val limit: Int?, val bonus: Int = 0, val ads: Int = 0) {
        val quota: Quota? get() = if (left != null && limit != null) Quota(left, limit, bonus, ads) else null
    }
    /** [left] of the day's [limit], then [bonus] readings won (invitations, ads); [ads]: ads that can still be watched today */
    data class Quota(val left: Int, val limit: Int, val bonus: Int, val ads: Int = 0) { val any: Boolean get() = left > 0 || bonus > 0 }

    private const val MAX_SIDE = 1400

    private fun JSONObject.num(k: String): Double? = optDouble(k).takeIf { !isNull(k) && it.isFinite() }

    fun parse(code: Int, body: String): Answer {
        val o = try { JSONObject(body) } catch (_: Exception) { null }
        when (code) {
            401 -> return Answer(null, "SIGN_IN", null, null)
            403 -> return Answer(null, "PHONE", null, null)
            404, 503 -> return Answer(null, "OFF", null, null)
            422, 413 -> return Answer(null, "UNCLEAR", null, null)
            429 -> return Answer(null, "BUSY", null, null)
        }
        if (code !in 200..299 || o == null) return Answer(null, "FAILED", null, null)
        val left = if (o.has("left")) o.optInt("left") else null
        val limit = if (o.has("limit")) o.optInt("limit") else null
        if (!o.optBoolean("ok")) return Answer(null, o.optString("why").ifBlank { "FAILED" }, left, limit, o.optInt("bonus"), o.optInt("ads"))
        fun zones(k: String) = o.optJSONArray(k)?.let { a -> (0 until a.length()).mapNotNull { i ->
            a.optJSONObject(i)?.let { z ->
                val lo = z.num("low"); val hi = z.num("high")
                if (lo != null && hi != null && lo > 0 && hi >= lo) Zone(lo, hi) else null } } }.orEmpty()
        fun str(k: String) = if (o.isNull(k)) null else o.optString(k).ifBlank { null }
        return Answer(Reading(str("asset"), str("frame"), o.optString("trend", "SIDE"), o.num("price"),
            o.optString("clarity"), zones("supports"), zones("resistances"), o.optString("meaning")), null, left, limit, o.optInt("bonus"), o.optInt("ads"))
    }

    enum class Match { NEAR, FAR }
    sealed interface Compare {
        data class Other(val asset: String) : Compare          // the picture is of another asset the app follows
        data object OldPicture : Compare                       // its price is far from the price now
        data class Zones(val support: Match?, val resistance: Match?) : Compare
    }

    /** The picture's nearest zones beside the app's own for the asset on screen; null = nothing sound to compare. */
    fun compare(r: Reading, asset: String, price: Double?, ours: ZoneMap.Map?): Compare? {
        if (r.asset != null && r.asset != asset) return Compare.Other(r.asset)
        val p = r.price
        if (price == null || price <= 0 || p == null || ours == null) return null
        val off = kotlin.math.abs(p / price - 1)
        if (r.asset == null && off > 0.01) return null         // an unnamed picture: only when the price itself fits
        if (off > 0.02) return Compare.OldPicture
        val tol = price * 0.0025
        fun near(z: Zone?, l: List<ZoneMap.Zone>): Match? {
            if (z == null || l.isEmpty()) return null
            return if (l.take(2).any { z.low - tol <= it.high && z.high + tol >= it.low }) Match.NEAR else Match.FAR
        }
        val s = near(r.supports.firstOrNull(), ours.below); val x = near(r.resistances.firstOrNull(), ours.above)
        return if (s == null && x == null) null else Compare.Zones(s, x)
    }

    /** The picture made small and upright on the phone before it is sent (JPEG, longest side 1400). */
    suspend fun load(ctx: Context, uri: Uri): Bitmap? = withContext(Dispatchers.IO) {
        try {
            if (Build.VERSION.SDK_INT >= 28) ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)) { d, info, _ ->
                d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val m = maxOf(info.size.width, info.size.height)
                if (m > MAX_SIDE) d.setTargetSize(maxOf(1, info.size.width * MAX_SIDE / m), maxOf(1, info.size.height * MAX_SIDE / m))
            } else {
                val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                ctx.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, b) }
                var k = 1
                while (maxOf(b.outWidth, b.outHeight) / (k * 2) >= MAX_SIDE) k *= 2
                ctx.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = k }) }
            }
        } catch (_: Exception) { null } catch (_: OutOfMemoryError) { null }
    }

    private fun server(ctx: Context): String = (ctx.getSharedPreferences("gold_ai_quant", Context.MODE_PRIVATE)
        .getString("server_url", null) ?: "https://gold-ai-quant.onrender.com").trimEnd('/')

    private suspend fun post(ctx: Context, path: String, add: (JSONObject) -> Unit): Pair<Int, String>? = withContext(Dispatchers.IO) {
        val tok = try { Account.idToken() } catch (_: Exception) { null } ?: return@withContext 401 to ""
        val body = JSONObject().put("id_token", tok).put("android_id", Account.androidId(ctx)).also(add)
        try {
            val c = (java.net.URI(server(ctx) + path).toURL().openConnection() as java.net.HttpURLConnection).apply {
                requestMethod = "POST"; doOutput = true; connectTimeout = 30_000; readTimeout = 150_000
                setRequestProperty("Content-Type", "application/json")
            }
            try {
                c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                val code = c.responseCode
                code to ((if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText() ?: "")
            } finally { c.disconnect() }
        } catch (_: Exception) { null }
    }

    /** What is left today, or null when the server did not answer. */
    suspend fun quota(ctx: Context): Quota? {
        val (code, txt) = post(ctx, "/chart/quota") {} ?: return null
        if (code !in 200..299) return null
        return try { JSONObject(txt).let { Quota(it.getInt("left"), it.getInt("limit"), it.optInt("bonus"), it.optInt("ads")) } } catch (_: Exception) { null }
    }

    /** The server's ticket for one rewarded ad, or null when none can be given now. */
    suspend fun adTicket(ctx: Context): String? {
        val (code, txt) = post(ctx, "/chart/ad") {} ?: return null
        if (code !in 200..299) return null
        return try { JSONObject(txt).let { if (it.optBoolean("ok")) it.optString("ticket").ifBlank { null } else null } } catch (_: Exception) { null }
    }

    suspend fun read(ctx: Context, bmp: Bitmap): Answer {
        val img = withContext(Dispatchers.Default) {
            val out = java.io.ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 88, out)
            android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP)
        }
        val (code, txt) = post(ctx, "/chart/read") { it.put("image", img).put("lang", MarketBrief.lang(ctx)) }
            ?: return Answer(null, "OFFLINE", null, null)
        return parse(code, txt)
    }
}
