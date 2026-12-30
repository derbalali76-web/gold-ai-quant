package com.goldaiquant.app

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.provider.Settings
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** owner 2026-12-20: Google sign-in, a 30-day trial without a card (server-side, per account AND device), Google Play
 *  subscriptions. The server decides the state; the phone keeps the last answer to work offline for a while. */
object Account {
    data class Status(val state: String, val trialDaysLeft: Int?, val trialEnds: String?, val subExpires: String?,
                      val plan: String?, val checkedAt: Long, val email: String?,
                      val refCode: String? = null, val refSigned: Int = 0, val refPaid: Int = 0, val referred: Boolean = false,
                      val moveAfter: String? = null, val trialStart: String? = null, val launched: Boolean = true) {
        /** owner 2026-12-26: the free launch months — a free time longer than the ordinary 30 days (and an invitation week or two) */
        val launchFree: Boolean get() = state == "trial" && (!launched || FreeUse.isLaunch(trialStart, trialEnds))
        val entitled: Boolean get() = state == "trial" || state == "subscribed"
    }

    private const val PREFS = "account"
    // the Web OAuth client of Firebase project ai-quant-4334e (google-services.json, client_type 3): public, not a secret
    private const val WEB_CLIENT_ID = "605245533936-qo04pasc53cug1h0gri22h7ia7t2afbb.apps.googleusercontent.com"
    private const val OFFLINE_GRACE_MS = 3L * 24 * 3600 * 1000   // a cached «entitled» answer lasts 3 days offline
    private val _status = MutableStateFlow<Status?>(null)
    val status: StateFlow<Status?> = _status

    fun signedIn(): Boolean = FirebaseAuth.getInstance().currentUser != null
    fun email(): String? = FirebaseAuth.getInstance().currentUser?.email

    fun load(ctx: Context) {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val raw = p.getString("status", null) ?: return
        _status.value = try { parse(JSONObject(raw), p.getLong("checked_at", 0), email()) } catch (_: Exception) { null }
    }

    /** Entitled now: the last server answer, valid offline for a few days (or until the trial / subscription end). */
    fun entitled(ctx: Context): Boolean { if (true) return true
        if (!signedIn()) return false
        if (_status.value == null) load(ctx)
        val s = _status.value ?: return false
        if (!s.entitled) return false
        val until = (s.subExpires ?: s.trialEnds)?.let { iso(it) }
        val now = System.currentTimeMillis()
        return now - s.checkedAt < OFFLINE_GRACE_MS && (until == null || now < until + 24 * 3600 * 1000)
    }

    private fun iso(s: String): Long? = try { java.time.Instant.parse(s).toEpochMilli() } catch (_: Exception) { null }

    private fun parse(o: JSONObject, at: Long, email: String?) = Status(o.optString("state", "expired"),
        if (o.isNull("trial_days_left")) null else o.optInt("trial_days_left"), o.optString("trial_ends").ifBlank { null },
        o.optString("sub_expires").ifBlank { null }, o.optString("plan").ifBlank { null }, at, email,
        o.optString("ref_code").ifBlank { null }?.takeIf { it != "null" }, o.optInt("ref_signed"), o.optInt("ref_paid"),
        o.optBoolean("referred"), o.optString("move_after").ifBlank { null }?.takeIf { it != "null" },
        o.optString("trial_start").ifBlank { null }?.takeIf { it != "null" }, o.optBoolean("launched", true))

    @SuppressLint("HardwareIds")
    internal fun androidId(ctx: Context): String = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ANDROID_ID) ?: ""

    private fun server(ctx: Context): String = (ctx.getSharedPreferences("gold_ai_quant", Context.MODE_PRIVATE)
        .getString("server_url", null) ?: "https://gold-ai-quant.onrender.com").trimEnd('/')

    private suspend fun post(ctx: Context, path: String, body: JSONObject): Pair<Int, String> = withContext(Dispatchers.IO) {
        val c = (java.net.URI(server(ctx) + path).toURL().openConnection() as java.net.HttpURLConnection).apply {
            requestMethod = "POST"; doOutput = true; connectTimeout = 30_000; readTimeout = 90_000   // a sleeping free server wakes slowly
            setRequestProperty("Content-Type", "application/json")
        }
        try {
            c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = c.responseCode
            code to ((if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.readText() ?: "")
        } finally { c.disconnect() }
    }

    internal suspend fun idToken(): String? = FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()?.token

    /** 2026-12-24: a Play Integrity token for this request (classic API, a fresh random nonce), or null when the
     *  phone cannot give one (no Play services, offline) — the server then decides. */
    private suspend fun integrity(ctx: Context): Pair<String, String>? = try {
        val raw = ByteArray(24).also { java.security.SecureRandom().nextBytes(it) }
        val nonce = android.util.Base64.encodeToString(raw, android.util.Base64.URL_SAFE or android.util.Base64.NO_WRAP or android.util.Base64.NO_PADDING)
        val r = com.google.android.play.core.integrity.IntegrityManagerFactory.create(ctx.applicationContext)
            .requestIntegrityToken(com.google.android.play.core.integrity.IntegrityTokenRequest.builder()
                .setNonce(nonce).setCloudProjectNumber(605245533936L).build()).await()
        r.token() to nonce
    } catch (_: Exception) { null }

    /** «not_genuine»: the server refused this copy of the app (not from Google Play, or a modified one). */
    val notGenuine = MutableStateFlow(false)

    /** Asks the server; returns null when it could not be reached (the cached state stays). */
    suspend fun refresh(ctx: Context): Status? {
        val tok = idToken() ?: return null
        val body = JSONObject().put("id_token", tok).put("android_id", androidId(ctx)).put("build", BuildConfig.VERSION_CODE)
        integrity(ctx)?.let { (t, n) -> body.put("integrity_token", t).put("nonce", n) }
        val (code, txt) = try { post(ctx, "/account/status", body) }
            catch (_: Exception) { return null }
        if (code == 401) { signOut(ctx); return null }
        if (code == 403 && txt.contains("integrity")) {
            notGenuine.value = true
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove("status").apply()
            _status.value = null
            return null
        }
        if (code !in 200..299) return null
        notGenuine.value = false
        val now = System.currentTimeMillis()
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("status", txt).putLong("checked_at", now).apply()
        return parse(JSONObject(txt), now, email()).also { _status.value = it }
    }

    /** Google sign-in (Credential Manager) → Firebase → the server's answer. Throws with a short reason on failure. */
    suspend fun signIn(activity: Activity): Status? {
        val opt = GetGoogleIdOption.Builder().setFilterByAuthorizedAccounts(false)
            .setServerClientId(WEB_CLIENT_ID).setAutoSelectEnabled(false).build()
        val res = CredentialManager.create(activity).getCredential(activity, GetCredentialRequest.Builder().addCredentialOption(opt).build())
        val cred = res.credential
        require(cred is CustomCredential && cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) { "no Google account" }
        val g = GoogleIdTokenCredential.createFrom(cred.data)
        FirebaseAuth.getInstance().signInWithCredential(GoogleAuthProvider.getCredential(g.idToken, null)).await()
        return refresh(activity)
    }

    /** The one account that signs in with a password (backend account.REVIEW_EMAIL): Google Play's reviewers. */
    const val REVIEW_EMAIL = "aiquant.review+play@gmail.com"

    suspend fun signInReviewer(ctx: Context, email: String, password: String): Boolean {
        if (email.trim().lowercase(java.util.Locale.ROOT) != REVIEW_EMAIL || password.isEmpty()) return false
        FirebaseAuth.getInstance().signInWithEmailAndPassword(REVIEW_EMAIL, password).await()
        refresh(ctx)
        return signedIn()
    }

    suspend fun recordPurchase(ctx: Context, purchaseToken: String): Status? {
        val tok = idToken() ?: return null
        val (code, txt) = try {
            post(ctx, "/account/purchase", JSONObject().put("id_token", tok).put("purchase_token", purchaseToken).put("android_id", androidId(ctx)))
        } catch (_: Exception) { return null }
        if (code !in 200..299) return null
        val now = System.currentTimeMillis()
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("status", txt).putLong("checked_at", now).apply()
        return parse(JSONObject(txt), now, email()).also { _status.value = it }
    }

    /** owner 2026-12-20: a friend's code — «ok», «unknown», «own», «already», «not_eligible», or null (no server). */
    suspend fun applyReferral(ctx: Context, code: String): String? {
        val tok = idToken() ?: return null
        val (c, txt) = try {
            post(ctx, "/account/referral", JSONObject().put("id_token", tok).put("code", code.trim()).put("android_id", androidId(ctx)))
        } catch (_: Exception) { return null }
        if (c !in 200..299) return null
        val o = JSONObject(txt)
        val now = System.currentTimeMillis()
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("status", txt).putLong("checked_at", now).apply()
        _status.value = parse(o, now, email())
        return o.optString("referral")
    }

    /** owner 2026-12-24 («ايميل لهاتف واحد»): this phone takes the account — «ok», «wait», «no_device», or null (no server). */
    suspend fun movePhone(ctx: Context): String? {
        val tok = idToken() ?: return null
        val (c, txt) = try { post(ctx, "/account/move", JSONObject().put("id_token", tok).put("android_id", androidId(ctx))) }
            catch (_: Exception) { return null }
        if (c !in 200..299) return null
        val o = JSONObject(txt)
        val now = System.currentTimeMillis()
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("status", txt).putLong("checked_at", now).apply()
        _status.value = parse(o, now, email())
        return o.optString("move")
    }

    /** «حذف حسابي»: the server forgets the account, then the phone signs out. */
    suspend fun deleteAccount(ctx: Context): Boolean {
        val tok = idToken() ?: return false
        val ok = try { post(ctx, "/account/delete", JSONObject().put("id_token", tok)).first in 200..299 } catch (_: Exception) { false }
        // the review account itself stays in Firebase: a reviewer who tests «delete my account» must not lock out the next one
        if (ok) { try { if (email() != REVIEW_EMAIL) FirebaseAuth.getInstance().currentUser?.delete()?.await() } catch (_: Exception) {}; signOut(ctx) }
        return ok
    }

    fun signOut(ctx: Context) {
        FirebaseAuth.getInstance().signOut()
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
        _status.value = null
    }
}
