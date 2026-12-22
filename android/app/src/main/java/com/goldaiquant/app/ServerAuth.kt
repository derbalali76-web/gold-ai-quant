package com.goldaiquant.app

import android.os.Looper
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import java.net.HttpURLConnection
import java.util.concurrent.TimeUnit

/**
 * owner 2026-12-22: the server accepts the user's Google sign-in instead of a shared secret.
 * Every request to our server carries the Firebase ID token (Authorization: Bearer …);
 * the old shared token is still sent when one was saved, so nothing breaks during the switch.
 */
object ServerAuth {
    /** The signed-in user's Firebase ID token, or null. Never blocks the main thread. */
    fun idToken(): String? = try {
        val u = FirebaseAuth.getInstance().currentUser
        when {
            u == null -> null
            Looper.myLooper() == Looper.getMainLooper() -> null
            else -> Tasks.await(u.getIdToken(false), 10, TimeUnit.SECONDS)?.token
        }
    } catch (_: Throwable) { null }

    fun apply(conn: HttpURLConnection, shared: String?) {
        if (!shared.isNullOrBlank()) conn.setRequestProperty("X-Goldquant-Token", shared.trim())
        idToken()?.let { conn.setRequestProperty("Authorization", "Bearer $it") }
    }
}
