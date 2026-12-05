package com.example.paperpilot.ads

import android.app.Activity
import android.content.Context
import android.util.Log
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdLoader
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdOptions
import com.google.android.gms.ads.nativead.NativeAdView
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Central AdMob configuration module for PaperPilot Android ONLY (never used on Windows).
 * All ad unit IDs, test/production mode toggles, placement rules, and frequency caps
 * live strictly in this single module.
 */
object AdMobConfig {
    /** Keep true during development/testing using official Google test unit IDs. */
    const val IS_TEST_MODE: Boolean = true

    // Official Google AdMob test IDs (safe for development & QA)
    private const val TEST_APP_ID = "ca-app-pub-3940256099942544~3347511713"
    private const val TEST_HOME_BANNER_ID = "ca-app-pub-3940256099942544/9214589741"
    private const val TEST_TOOLS_NATIVE_ID = "ca-app-pub-3940256099942544/2247696110"
    private const val TEST_FILES_BANNER_ID = "ca-app-pub-3940256099942544/9214589741"
    private const val TEST_INTERSTITIAL_ID = "ca-app-pub-3940256099942544/1033173712"
    private const val TEST_REWARDED_ID = "ca-app-pub-3940256099942544/5224354917"

    // Production ID placeholders (configure before release signing)
    private const val PROD_APP_ID = "ca-app-pub-XXXXXXXXXXXXXXXX~YYYYYYYYYY"
    private const val PROD_HOME_BANNER_ID = "ca-app-pub-XXXXXXXXXXXXXXXX/1111111111"
    private const val PROD_TOOLS_NATIVE_ID = "ca-app-pub-XXXXXXXXXXXXXXXX/2222222222"
    private const val PROD_FILES_BANNER_ID = "ca-app-pub-XXXXXXXXXXXXXXXX/3333333333"
    private const val PROD_INTERSTITIAL_ID = "ca-app-pub-XXXXXXXXXXXXXXXX/4444444444"
    private const val PROD_REWARDED_ID = "ca-app-pub-XXXXXXXXXXXXXXXX/5555555555"

    val appId: String get() = if (IS_TEST_MODE) TEST_APP_ID else PROD_APP_ID
    val homeBannerUnitId: String get() = if (IS_TEST_MODE) TEST_HOME_BANNER_ID else PROD_HOME_BANNER_ID
    val toolsNativeUnitId: String get() = if (IS_TEST_MODE) TEST_TOOLS_NATIVE_ID else PROD_TOOLS_NATIVE_ID
    val filesBannerUnitId: String get() = if (IS_TEST_MODE) TEST_FILES_BANNER_ID else PROD_FILES_BANNER_ID
    val interstitialUnitId: String get() = if (IS_TEST_MODE) TEST_INTERSTITIAL_ID else PROD_INTERSTITIAL_ID
    val rewardedUnitId: String get() = if (IS_TEST_MODE) TEST_REWARDED_ID else PROD_REWARDED_ID

    // Natural-break interstitial frequency caps
    const val MIN_INTERSTITIAL_INTERVAL_MS: Long = 180_000L // At least 3 minutes between interstitials
    const val OPERATIONS_BETWEEN_INTERSTITIALS: Int = 3

    // Strict zero-ad protected surfaces
    val restrictedSurfaces: Set<String> = setOf(
        "PDF_CANVAS",
        "PDF_EDITOR",
        "SCANNER",
        "OCR",
        "CONVERSION",
        "COMPRESSION",
        "SAVING",
        "SIGNING",
        "SECURITY_REDACTION"
    )

    fun isPlacementAllowed(surfaceName: String): Boolean =
        surfaceName.uppercase() !in restrictedSurfaces
}

/**
 * Coordinates Google UMP Consent, MobileAds SDK initialization, and frequency-capped
 * interstitial / rewarded ad loading with complete offline safety.
 */
object PaperPilotAdManager {
    private const val TAG = "PaperPilotAdMob"
    private val sdkInitialized = AtomicBoolean(false)

    @Volatile
    var canRequestAds: Boolean = false
        private set

    @Volatile
    var consentStatusLabel: String = "Consent pending (offline-safe)"
        private set

    private var interstitialAd: InterstitialAd? = null
    private var rewardedAd: RewardedAd? = null
    private var lastInterstitialShownAtMs: Long = 0L
    private var completedOperationCounter: Int = 0

    fun initializeWithUmpConsent(activity: Activity, isOnline: Boolean) {
        if (!isOnline) {
            consentStatusLabel = "Offline Mode — Ads paused"
            return
        }
        try {
            val params = ConsentRequestParameters.Builder()
                .setTagForUnderAgeOfConsent(false)
                .build()
            val consentInfo = UserMessagingPlatform.getConsentInformation(activity)
            consentInfo.requestConsentInfoUpdate(
                activity,
                params,
                {
                    UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { formError ->
                        if (formError != null) {
                            Log.w(TAG, "UMP form error: ${formError.message}")
                        }
                        canRequestAds = consentInfo.canRequestAds()
                        consentStatusLabel = if (canRequestAds) {
                            "UMP Consent active (${if (AdMobConfig.IS_TEST_MODE) "Test Mode" else "Production"})"
                        } else {
                            "Ads disabled per user privacy choice"
                        }
                        if (canRequestAds) {
                            initializeMobileAdsSdk(activity.applicationContext)
                        }
                    }
                },
                { requestError ->
                    Log.w(TAG, "UMP update failed (non-blocking): ${requestError.message}")
                    // In test mode when UMP is not configured for the test App ID, allow test ads non-blockingly
                    if (AdMobConfig.IS_TEST_MODE) {
                        canRequestAds = true
                        consentStatusLabel = "Test Mode (Official Google Test Ads)"
                        initializeMobileAdsSdk(activity.applicationContext)
                    }
                }
            )
            if (consentInfo.canRequestAds()) {
                canRequestAds = true
                initializeMobileAdsSdk(activity.applicationContext)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "AdMob/UMP init skipped safely: ${t.message}")
        }
    }

    fun openPrivacyOptionsForm(activity: Activity, onDismissed: (String) -> Unit) {
        try {
            UserMessagingPlatform.showPrivacyOptionsForm(activity) { formError ->
                if (formError != null) {
                    onDismissed("Privacy options unavailable offline or in test mode.")
                } else {
                    onDismissed("Privacy preferences updated.")
                }
            }
        } catch (t: Throwable) {
            onDismissed("Privacy options form not required for this region.")
        }
    }

    private fun initializeMobileAdsSdk(appContext: Context) {
        if (!sdkInitialized.compareAndSet(false, true)) return
        try {
            MobileAds.initialize(appContext) {
                preloadInterstitial(appContext)
                preloadRewarded(appContext)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "MobileAds.initialize failed safely: ${t.message}")
        }
    }

    fun preloadInterstitial(context: Context) {
        if (!canRequestAds) return
        try {
            InterstitialAd.load(
                context,
                AdMobConfig.interstitialUnitId,
                AdRequest.Builder().build(),
                object : InterstitialAdLoadCallback() {
                    override fun onAdLoaded(ad: InterstitialAd) {
                        interstitialAd = ad
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        interstitialAd = null
                        Log.d(TAG, "Interstitial failed to load (non-blocking): ${error.message}")
                    }
                }
            )
        } catch (_: Throwable) {
            interstitialAd = null
        }
    }

    /**
     * Checks frequency cap rules cleanly (unit-testable).
     */
    fun shouldShowInterstitial(
        completedOps: Int,
        nowMs: Long,
        lastShownMs: Long,
        isOnline: Boolean,
        isSecuritySensitive: Boolean
    ): Boolean {
        if (!isOnline || isSecuritySensitive) return false
        if (completedOps <= 0 || completedOps % AdMobConfig.OPERATIONS_BETWEEN_INTERSTITIALS != 0) return false
        if (lastShownMs > 0L && (nowMs - lastShownMs) < AdMobConfig.MIN_INTERSTITIAL_INTERVAL_MS) return false
        return true
    }

    /**
     * Shows an interstitial ONLY at natural post-operation breaks after non-security tasks.
     * Never blocks user workflows when unavailable or offline.
     */
    fun maybeShowInterstitialAfterCompletion(
        activity: Activity?,
        isOnline: Boolean,
        isSecuritySensitive: Boolean
    ) {
        completedOperationCounter += 1
        val now = System.currentTimeMillis()
        if (!canRequestAds || activity == null) return
        if (!shouldShowInterstitial(completedOperationCounter, now, lastInterstitialShownAtMs, isOnline, isSecuritySensitive)) {
            return
        }
        val ad = interstitialAd ?: run {
            preloadInterstitial(activity.applicationContext)
            return
        }
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                interstitialAd = null
                preloadInterstitial(activity.applicationContext)
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                interstitialAd = null
            }
        }
        lastInterstitialShownAtMs = now
        ad.show(activity)
    }

    fun preloadRewarded(context: Context) {
        if (!canRequestAds) return
        try {
            RewardedAd.load(
                context,
                AdMobConfig.rewardedUnitId,
                AdRequest.Builder().build(),
                object : RewardedAdLoadCallback() {
                    override fun onAdLoaded(ad: RewardedAd) {
                        rewardedAd = ad
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        rewardedAd = null
                    }
                }
            )
        } catch (_: Throwable) {
            rewardedAd = null
        }
    }

    fun showRewardedBonusAd(
        activity: Activity?,
        isOnline: Boolean,
        onRewardEarned: () -> Unit,
        onUnavailable: (String) -> Unit
    ) {
        if (!isOnline || !canRequestAds || activity == null) {
            onUnavailable("Rewarded bonus ads require an active internet connection.")
            return
        }
        val ad = rewardedAd
        if (ad == null) {
            preloadRewarded(activity.applicationContext)
            onUnavailable("Bonus ad is preparing. Please try again in a moment.")
            return
        }
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                rewardedAd = null
                preloadRewarded(activity.applicationContext)
            }

            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                rewardedAd = null
                onUnavailable("Ad unavailable right now.")
            }
        }
        ad.show(activity) {
            onRewardEarned()
        }
    }
}

/**
 * Policy-compliant Adaptive Banner container for Home and Files screens only.
 * Hidden automatically when offline or if the ad fails to load.
 */
@Composable
fun PaperPilotAdaptiveBanner(
    adUnitId: String,
    isOnline: Boolean,
    surfaceTag: String,
    modifier: Modifier = Modifier
) {
    if (!isOnline || !PaperPilotAdManager.canRequestAds || !AdMobConfig.isPlacementAllowed(surfaceTag)) {
        return
    }
    var adLoaded by remember(adUnitId) { mutableStateOf(false) }
    var adFailed by remember(adUnitId) { mutableStateOf(false) }

    if (adFailed) return

    val context = LocalContext.current
    val adView = remember(adUnitId) {
        AdView(context).apply {
            this.adUnitId = adUnitId
            val widthDp = (context.resources.displayMetrics.widthPixels / context.resources.displayMetrics.density).toInt().coerceAtLeast(320)
            setAdSize(AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(context, widthDp))
            adListener = object : AdListener() {
                override fun onAdLoaded() {
                    adLoaded = true
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    adFailed = true
                }
            }
            loadAd(AdRequest.Builder().build())
        }
    }

    DisposableEffect(adView) {
        onDispose { adView.destroy() }
    }

    Surface(
        modifier = modifier.fillMaxWidth().testTag("ad_banner_${surfaceTag.lowercase()}"),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Sponsored · Ad",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!adLoaded) {
                    Text(
                        text = "Loading…",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            AndroidView(
                factory = { adView },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/**
 * Policy-compliant Native Ad card placed strictly between tool sections in All Tools.
 * Clearly labelled "Sponsored · Ad", never disguised as a PaperPilot tool button, and hidden when offline.
 */
@Composable
fun PaperPilotNativeAdCard(
    adUnitId: String,
    isOnline: Boolean,
    modifier: Modifier = Modifier
) {
    if (!isOnline || !PaperPilotAdManager.canRequestAds) return

    val context = LocalContext.current
    var loadedNativeAd by remember(adUnitId) { mutableStateOf<NativeAd?>(null) }

    DisposableEffect(adUnitId, isOnline) {
        val loader = AdLoader.Builder(context, adUnitId)
            .forNativeAd { nativeAd ->
                loadedNativeAd?.destroy()
                loadedNativeAd = nativeAd
            }
            .withAdListener(object : AdListener() {
                override fun onAdFailedToLoad(error: LoadAdError) {
                    loadedNativeAd = null
                }
            })
            .withNativeAdOptions(NativeAdOptions.Builder().build())
            .build()
        runCatching { loader.loadAd(AdRequest.Builder().build()) }

        onDispose {
            loadedNativeAd?.destroy()
            loadedNativeAd = null
        }
    }

    val nativeAd = loadedNativeAd ?: return

    Card(
        modifier = modifier.fillMaxWidth().testTag("tools_native_ad_card"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(6.dp)
            ) {
                Text(
                    text = "Sponsored · Ad",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
            AndroidView(
                modifier = Modifier.fillMaxWidth(),
                factory = { ctx ->
                    NativeAdView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        )
                        val container = LinearLayout(ctx).apply {
                            orientation = LinearLayout.VERTICAL
                            setPadding(8, 6, 8, 6)
                        }
                        val headline = TextView(ctx).apply {
                            textSize = 15f
                            setTypeface(typeface, android.graphics.Typeface.BOLD)
                        }
                        val body = TextView(ctx).apply {
                            textSize = 13f
                            setPadding(0, 4, 0, 8)
                        }
                        val cta = Button(ctx)
                        container.addView(headline)
                        container.addView(body)
                        container.addView(cta)
                        addView(container)
                        headlineView = headline
                        bodyView = body
                        callToActionView = cta
                    }
                },
                update = { adView ->
                    (adView.headlineView as? TextView)?.text = nativeAd.headline.orEmpty()
                    (adView.bodyView as? TextView)?.text = nativeAd.body.orEmpty()
                    (adView.callToActionView as? Button)?.text = nativeAd.callToAction ?: "Learn More"
                    adView.setNativeAd(nativeAd)
                }
            )
        }
    }
}
