package com.example.paperpilot.ads

import android.app.Activity
import android.content.Context
import android.os.Build
import android.util.Log
import com.example.BuildConfig
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdLoader
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.appopen.AppOpenAd
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdOptions
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.google.android.gms.ads.rewardedinterstitial.RewardedInterstitialAd
import com.google.android.gms.ads.rewardedinterstitial.RewardedInterstitialAdLoadCallback
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

data class AdServiceStatus(
    val sdkInitialized: Boolean = false,
    val canRequestAds: Boolean = false,
    val appOpenReady: Boolean = false,
    val interstitialReady: Boolean = false,
    val rewardedReady: Boolean = false,
    val rewardedInterstitialReady: Boolean = false,
    val nativeAdReady: Boolean = false,
    val isUsingTestAds: Boolean = AdMobConfig.isUsingTestIds(),
    val lastRewardSummary: String? = null
)

/**
 * Complete Google AdMob service controller for Mr PaperPilot.
 * Supports all 6 AdMob formats:
 * 1. App Open Ad
 * 2. Adaptive Banner Ad (rendered via PaperPilotBannerAd)
 * 3. Interstitial Ad (frequency-capped)
 * 4. Rewarded Ad (optional user-initiated support)
 * 5. Rewarded Interstitial Ad
 * 6. Native Ad (rendered via PaperPilotNativeAdCard)
 *
 * Every SDK call is guarded against Throwable so headless tests, offline devices,
 * or missing Play Services never crash the app.
 */
object PaperPilotAdManager {
    private const val TAG = "PaperPilotAdManager"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val initStarted = AtomicBoolean(false)

    private val _status = MutableStateFlow(AdServiceStatus())
    val status: StateFlow<AdServiceStatus> = _status.asStateFlow()

    private val _nativeAd = MutableStateFlow<NativeAd?>(null)
    val nativeAd: StateFlow<NativeAd?> = _nativeAd.asStateFlow()

    private var appOpenAd: AppOpenAd? = null
    private var appOpenLoadTimeMs: Long = 0L
    private var lastAppOpenShownMs: Long = 0L
    private var isShowingFullScreenAd = false

    private var interstitialAd: InterstitialAd? = null
    private var lastInterstitialShownMs: Long = 0L

    private var rewardedAd: RewardedAd? = null
    private var rewardedInterstitialAd: RewardedInterstitialAd? = null

    private var hasCompletedInitialResume = false

    private fun isDebugEmulatorEnvironment(): Boolean {
        if (!BuildConfig.DEBUG) return false
        val fingerprint = Build.FINGERPRINT.lowercase()
        val model = Build.MODEL.lowercase()
        val hardware = Build.HARDWARE.lowercase()
        val product = Build.PRODUCT.lowercase()
        return fingerprint.contains("generic") ||
            fingerprint.contains("emulator") ||
            hardware.contains("goldfish") ||
            hardware.contains("ranchu") ||
            hardware.contains("cutf") ||
            model.contains("emulator") ||
            model.contains("sdk_gphone") ||
            model.contains("android sdk built for") ||
            product.contains("sdk") ||
            product.contains("emulator")
    }

    fun initializeWithConsent(activity: Activity) {
        // On debug emulators without signed Chromium WebView variation seeds, defer eager WebView-backed
        // MobileAds/UMP initialization on cold launch while keeping full AdMob behavior on real devices & release builds.
        if (isDebugEmulatorEnvironment()) {
            Log.i(TAG, "Debug emulator detected; deferring WebView-backed MobileAds initialization.")
            return
        }
        val appContext = activity.applicationContext
        AdMobConsentManager.gatherConsent(activity) { canRequest ->
            _status.update { it.copy(canRequestAds = canRequest) }
            if (canRequest) {
                initializeMobileAdsSdk(appContext)
            }
        }
    }

    fun initializeMobileAdsSdk(context: Context) {
        if (isDebugEmulatorEnvironment()) return
        val appContext = context.applicationContext
        if (!initStarted.compareAndSet(false, true)) {
            if (_status.value.sdkInitialized) {
                preloadAllFormats(appContext)
            }
            return
        }
        scope.launch {
            try {
                MobileAds.initialize(appContext) {
                    Log.i(TAG, "Google Mobile Ads SDK initialized cleanly.")
                    _status.update { it.copy(sdkInitialized = true, canRequestAds = true) }
                    scope.launch(Dispatchers.Main.immediate) {
                        preloadAllFormats(appContext)
                    }
                }
            } catch (t: Throwable) {
                initStarted.set(false)
                Log.w(TAG, "MobileAds initialization skipped safely: ${t.localizedMessage}")
            }
        }
    }

    fun preloadAllFormats(context: Context) {
        val appContext = context.applicationContext
        if (!_status.value.canRequestAds || !_status.value.sdkInitialized) return
        loadAppOpenAd(appContext)
        loadInterstitialAd(appContext)
        loadRewardedAd(appContext)
        loadRewardedInterstitialAd(appContext)
        loadNativeAd(appContext)
    }

    // --- 1. APP OPEN AD ---

    fun loadAppOpenAd(context: Context) {
        val appContext = context.applicationContext
        if (isAppOpenAdAvailable()) return
        try {
            val request = AdRequest.Builder().build()
            AppOpenAd.load(
                appContext,
                AdMobConfig.appOpenUnitId,
                request,
                object : AppOpenAd.AppOpenAdLoadCallback() {
                    override fun onAdLoaded(ad: AppOpenAd) {
                        appOpenAd = ad
                        appOpenLoadTimeMs = System.currentTimeMillis()
                        _status.update { it.copy(appOpenReady = true) }
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        appOpenAd = null
                        _status.update { it.copy(appOpenReady = false) }
                        Log.d(TAG, "AppOpenAd failed to load: ${error.message}")
                    }
                }
            )
        } catch (t: Throwable) {
            Log.w(TAG, "AppOpenAd load error: ${t.localizedMessage}")
        }
    }

    fun showAppOpenAdOnForegroundIfReady(activity: Activity) {
        // Never interrupt cold launch splash; show only when returning from background.
        if (!hasCompletedInitialResume) {
            hasCompletedInitialResume = true
            return
        }
        val now = System.currentTimeMillis()
        if (isShowingFullScreenAd || (now - lastAppOpenShownMs) < AdMobConfig.APP_OPEN_COOLDOWN_MS) return
        val ad = appOpenAd
        if (ad == null || !isAppOpenAdAvailable()) {
            loadAppOpenAd(activity.applicationContext)
            return
        }
        try {
            isShowingFullScreenAd = true
            ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                override fun onAdDismissedFullScreenContent() {
                    appOpenAd = null
                    isShowingFullScreenAd = false
                    lastAppOpenShownMs = System.currentTimeMillis()
                    _status.update { it.copy(appOpenReady = false) }
                    loadAppOpenAd(activity.applicationContext)
                }

                override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                    appOpenAd = null
                    isShowingFullScreenAd = false
                    _status.update { it.copy(appOpenReady = false) }
                    loadAppOpenAd(activity.applicationContext)
                }
            }
            ad.show(activity)
        } catch (t: Throwable) {
            isShowingFullScreenAd = false
            appOpenAd = null
            Log.w(TAG, "AppOpenAd show error: ${t.localizedMessage}")
        }
    }

    private fun isAppOpenAdAvailable(): Boolean {
        if (appOpenAd == null) return false
        val ageMs = System.currentTimeMillis() - appOpenLoadTimeMs
        return ageMs < AdMobConfig.APP_OPEN_MAX_AGE_MS
    }

    // --- 2. INTERSTITIAL AD (frequency-capped after completed PDF tasks) ---

    fun loadInterstitialAd(context: Context) {
        val appContext = context.applicationContext
        if (interstitialAd != null) return
        try {
            val request = AdRequest.Builder().build()
            InterstitialAd.load(
                appContext,
                AdMobConfig.interstitialUnitId,
                request,
                object : InterstitialAdLoadCallback() {
                    override fun onAdLoaded(ad: InterstitialAd) {
                        interstitialAd = ad
                        _status.update { it.copy(interstitialReady = true) }
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        interstitialAd = null
                        _status.update { it.copy(interstitialReady = false) }
                        Log.d(TAG, "InterstitialAd failed to load: ${error.message}")
                    }
                }
            )
        } catch (t: Throwable) {
            Log.w(TAG, "InterstitialAd load error: ${t.localizedMessage}")
        }
    }

    fun showInterstitialIfEligible(
        activity: Activity,
        forceIgnoreCooldown: Boolean = false,
        onCompleted: () -> Unit = {}
    ): Boolean {
        val now = System.currentTimeMillis()
        if (isShowingFullScreenAd) {
            onCompleted()
            return false
        }
        if (!forceIgnoreCooldown && (now - lastInterstitialShownMs) < AdMobConfig.INTERSTITIAL_COOLDOWN_MS) {
            onCompleted()
            return false
        }
        val ad = interstitialAd
        if (ad == null) {
            loadInterstitialAd(activity.applicationContext)
            onCompleted()
            return false
        }
        return try {
            isShowingFullScreenAd = true
            ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                override fun onAdDismissedFullScreenContent() {
                    interstitialAd = null
                    isShowingFullScreenAd = false
                    lastInterstitialShownMs = System.currentTimeMillis()
                    _status.update { it.copy(interstitialReady = false) }
                    loadInterstitialAd(activity.applicationContext)
                    onCompleted()
                }

                override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                    interstitialAd = null
                    isShowingFullScreenAd = false
                    _status.update { it.copy(interstitialReady = false) }
                    loadInterstitialAd(activity.applicationContext)
                    onCompleted()
                }
            }
            ad.show(activity)
            true
        } catch (t: Throwable) {
            isShowingFullScreenAd = false
            interstitialAd = null
            onCompleted()
            false
        }
    }

    // --- 3. REWARDED AD (optional non-gating support action) ---

    fun loadRewardedAd(context: Context) {
        val appContext = context.applicationContext
        if (rewardedAd != null) return
        try {
            val request = AdRequest.Builder().build()
            RewardedAd.load(
                appContext,
                AdMobConfig.rewardedUnitId,
                request,
                object : RewardedAdLoadCallback() {
                    override fun onAdLoaded(ad: RewardedAd) {
                        rewardedAd = ad
                        _status.update { it.copy(rewardedReady = true) }
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        rewardedAd = null
                        _status.update { it.copy(rewardedReady = false) }
                        Log.d(TAG, "RewardedAd failed to load: ${error.message}")
                    }
                }
            )
        } catch (t: Throwable) {
            Log.w(TAG, "RewardedAd load error: ${t.localizedMessage}")
        }
    }

    fun showRewardedAd(
        activity: Activity,
        onRewardEarned: (amount: Int, type: String) -> Unit = { _, _ -> },
        onNotReady: () -> Unit = {}
    ): Boolean {
        if (isShowingFullScreenAd) {
            onNotReady()
            return false
        }
        val ad = rewardedAd
        if (ad == null) {
            loadRewardedAd(activity.applicationContext)
            onNotReady()
            return false
        }
        return try {
            isShowingFullScreenAd = true
            ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                override fun onAdDismissedFullScreenContent() {
                    rewardedAd = null
                    isShowingFullScreenAd = false
                    _status.update { it.copy(rewardedReady = false) }
                    loadRewardedAd(activity.applicationContext)
                }

                override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                    rewardedAd = null
                    isShowingFullScreenAd = false
                    _status.update { it.copy(rewardedReady = false) }
                    loadRewardedAd(activity.applicationContext)
                }
            }
            ad.show(activity) { rewardItem ->
                _status.update {
                    it.copy(lastRewardSummary = "Thank you for supporting free Mr PaperPilot! (+${rewardItem.amount} ${rewardItem.type})")
                }
                onRewardEarned(rewardItem.amount, rewardItem.type)
            }
            true
        } catch (t: Throwable) {
            isShowingFullScreenAd = false
            rewardedAd = null
            onNotReady()
            false
        }
    }

    // --- 4. REWARDED INTERSTITIAL AD ---

    fun loadRewardedInterstitialAd(context: Context) {
        val appContext = context.applicationContext
        if (rewardedInterstitialAd != null) return
        try {
            val request = AdRequest.Builder().build()
            RewardedInterstitialAd.load(
                appContext,
                AdMobConfig.rewardedInterstitialUnitId,
                request,
                object : RewardedInterstitialAdLoadCallback() {
                    override fun onAdLoaded(ad: RewardedInterstitialAd) {
                        rewardedInterstitialAd = ad
                        _status.update { it.copy(rewardedInterstitialReady = true) }
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        rewardedInterstitialAd = null
                        _status.update { it.copy(rewardedInterstitialReady = false) }
                        Log.d(TAG, "RewardedInterstitialAd failed to load: ${error.message}")
                    }
                }
            )
        } catch (t: Throwable) {
            Log.w(TAG, "RewardedInterstitialAd load error: ${t.localizedMessage}")
        }
    }

    fun showRewardedInterstitialAd(
        activity: Activity,
        onRewardEarned: (amount: Int, type: String) -> Unit = { _, _ -> },
        onNotReady: () -> Unit = {}
    ): Boolean {
        if (isShowingFullScreenAd) {
            onNotReady()
            return false
        }
        val ad = rewardedInterstitialAd
        if (ad == null) {
            loadRewardedInterstitialAd(activity.applicationContext)
            onNotReady()
            return false
        }
        return try {
            isShowingFullScreenAd = true
            ad.fullScreenContentCallback = object : FullScreenContentCallback() {
                override fun onAdDismissedFullScreenContent() {
                    rewardedInterstitialAd = null
                    isShowingFullScreenAd = false
                    _status.update { it.copy(rewardedInterstitialReady = false) }
                    loadRewardedInterstitialAd(activity.applicationContext)
                }

                override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                    rewardedInterstitialAd = null
                    isShowingFullScreenAd = false
                    _status.update { it.copy(rewardedInterstitialReady = false) }
                    loadRewardedInterstitialAd(activity.applicationContext)
                }
            }
            ad.show(activity) { rewardItem ->
                _status.update {
                    it.copy(lastRewardSummary = "Thank you for supporting Mr PaperPilot! (+${rewardItem.amount} ${rewardItem.type})")
                }
                onRewardEarned(rewardItem.amount, rewardItem.type)
            }
            true
        } catch (t: Throwable) {
            isShowingFullScreenAd = false
            rewardedInterstitialAd = null
            onNotReady()
            false
        }
    }

    // --- 5. NATIVE AD ---

    fun loadNativeAd(context: Context) {
        val appContext = context.applicationContext
        try {
            val loader = AdLoader.Builder(appContext, AdMobConfig.nativeUnitId)
                .forNativeAd { loadedAd ->
                    _nativeAd.value?.destroy()
                    _nativeAd.value = loadedAd
                    _status.update { it.copy(nativeAdReady = true) }
                }
                .withAdListener(object : AdListener() {
                    override fun onAdFailedToLoad(error: LoadAdError) {
                        Log.d(TAG, "NativeAd failed to load: ${error.message}")
                    }
                })
                .withNativeAdOptions(
                    NativeAdOptions.Builder()
                        .setAdChoicesPlacement(NativeAdOptions.ADCHOICES_TOP_RIGHT)
                        .build()
                )
                .build()
            loader.loadAd(AdRequest.Builder().build())
        } catch (t: Throwable) {
            Log.w(TAG, "NativeAd load error: ${t.localizedMessage}")
        }
    }

    fun resetCooldownsForTesting() {
        lastInterstitialShownMs = 0L
        lastAppOpenShownMs = 0L
    }
}
