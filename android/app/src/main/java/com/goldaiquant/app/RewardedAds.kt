package com.goldaiquant.app

import android.app.Activity
import android.provider.Settings
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.RequestConfiguration
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.android.gms.ads.rewarded.ServerSideVerificationOptions
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** owner 2026-12-25 (mockup «نعم»): the one ad of the app — chosen by a user whose chart readings are used up, never
 *  shown by itself. Nothing of the ads library starts before that tap. Google tells our server that the ad was
 *  finished; this class never gives the reading itself. */
object RewardedAds {
    private const val UNIT = "ca-app-pub-2543802268630336/7919108067"

    enum class End { EARNED, CLOSED, NONE }

    private var started = false

    /** The consent question where the law asks for one (Europe, UK, …), then whether ads may be requested. */
    private suspend fun consent(act: Activity): Boolean {
        val info = UserMessagingPlatform.getConsentInformation(act)
        withTimeoutOrNull(12_000) {
            suspendCancellableCoroutine { c ->
                info.requestConsentInfoUpdate(act, ConsentRequestParameters.Builder().build(),
                    { if (c.isActive) c.resume(Unit) }, { if (c.isActive) c.resume(Unit) })
            }
        }
        suspendCancellableCoroutine { c ->
            UserMessagingPlatform.loadAndShowConsentFormIfRequired(act) { if (c.isActive) c.resume(Unit) }
        }
        return info.canRequestAds()
    }

    /** True where the user must be able to change the consent given. */
    fun choicesNeeded(act: Activity): Boolean = UserMessagingPlatform.getConsentInformation(act)
        .privacyOptionsRequirementStatus == ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED

    fun choices(act: Activity) = UserMessagingPlatform.showPrivacyOptionsForm(act) {}

    private fun start(act: Activity) {
        if (started) return
        started = true
        val conf = RequestConfiguration.Builder().setMaxAdContentRating(RequestConfiguration.MAX_AD_CONTENT_RATING_PG)
        // builds that do not come from Google Play are ours: test ads only, so our own taps are never counted
        if (!BuildConfig.FROM_PLAY) conf.setTestDeviceIds(listOf(testId(act)))
        MobileAds.setRequestConfiguration(conf.build())
        MobileAds.initialize(act.applicationContext)
    }

    private fun testId(act: Activity): String {
        @Suppress("HardwareIds")
        val id = Settings.Secure.getString(act.contentResolver, Settings.Secure.ANDROID_ID).orEmpty()
        return java.security.MessageDigest.getInstance("MD5").digest(id.toByteArray())
            .joinToString("") { "%02X".format(java.util.Locale.US, it) }
    }

    /** Loads and shows one ad. [ticket] comes from our server and returns to it through Google's signed call. */
    suspend fun watch(act: Activity, ticket: String): End = withContext(Dispatchers.Main) {
        if (!consent(act)) return@withContext End.NONE
        start(act)
        val ad = withTimeoutOrNull(30_000) {
            suspendCancellableCoroutine<RewardedAd?> { c ->
                RewardedAd.load(act, UNIT, AdRequest.Builder().build(), object : RewardedAdLoadCallback() {
                    override fun onAdLoaded(ad: RewardedAd) { if (c.isActive) c.resume(ad) }
                    override fun onAdFailedToLoad(e: LoadAdError) { if (c.isActive) c.resume(null) }
                })
            }
        }
        if (ad == null || act.isFinishing || act.isDestroyed) return@withContext End.NONE
        ad.setServerSideVerificationOptions(ServerSideVerificationOptions.Builder().setCustomData(ticket).build())
        suspendCancellableCoroutine { c ->
            var earned = false
            ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                override fun onAdDismissedFullScreenContent() { if (c.isActive) c.resume(if (earned) End.EARNED else End.CLOSED) }
                override fun onAdFailedToShowFullScreenContent(e: AdError) { if (c.isActive) c.resume(End.NONE) }
            }
            ad.show(act) { earned = true }
        }
    }
}
