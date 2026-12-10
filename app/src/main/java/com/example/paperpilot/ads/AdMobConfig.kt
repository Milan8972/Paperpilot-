package com.example.paperpilot.ads

import com.example.BuildConfig

/**
 * Centralized Google AdMob configuration covering all supported ad formats:
 * - App Open
 * - Adaptive Banner
 * - Interstitial
 * - Rewarded
 * - Rewarded Interstitial
 * - Native
 *
 * Defaults to Google's official AdMob test IDs and accepts production overrides
 * via build-time environment variables (ADMOB_APP_ID, ADMOB_BANNER_AD_UNIT_ID / ADMOB_BANNER_ID, etc.).
 */
object AdMobConfig {
    const val TEST_PUBLISHER_PREFIX = "ca-app-pub-3940256099942544"
    const val TEST_APP_ID = "ca-app-pub-3940256099942544~3347511713"
    const val TEST_APP_OPEN_ID = "ca-app-pub-3940256099942544/9257395921"
    const val TEST_BANNER_ID = "ca-app-pub-3940256099942544/9214589741"
    const val TEST_INTERSTITIAL_ID = "ca-app-pub-3940256099942544/1033173712"
    const val TEST_REWARDED_ID = "ca-app-pub-3940256099942544/5224354917"
    const val TEST_REWARDED_INTERSTITIAL_ID = "ca-app-pub-3940256099942544/5354046379"
    const val TEST_NATIVE_ID = "ca-app-pub-3940256099942544/2247696110"

    private val APP_ID_REGEX = Regex("^ca-app-pub-\\d{16}~\\d{10}$")
    private val AD_UNIT_ID_REGEX = Regex("^ca-app-pub-\\d{16}/\\d{10}$")

    val appId: String get() = BuildConfig.ADMOB_APP_ID.ifBlank { TEST_APP_ID }
    val appOpenUnitId: String get() = BuildConfig.ADMOB_APP_OPEN_ID.ifBlank { TEST_APP_OPEN_ID }
    val bannerUnitId: String get() = BuildConfig.ADMOB_BANNER_ID.ifBlank { TEST_BANNER_ID }
    val interstitialUnitId: String get() = BuildConfig.ADMOB_INTERSTITIAL_ID.ifBlank { TEST_INTERSTITIAL_ID }
    val rewardedUnitId: String get() = BuildConfig.ADMOB_REWARDED_ID.ifBlank { TEST_REWARDED_ID }
    val rewardedInterstitialUnitId: String get() = BuildConfig.ADMOB_REWARDED_INTERSTITIAL_ID.ifBlank { TEST_REWARDED_INTERSTITIAL_ID }
    val nativeUnitId: String get() = BuildConfig.ADMOB_NATIVE_ID.ifBlank { TEST_NATIVE_ID }

    // Non-intrusive frequency capping (Google Play Better Ads compliance)
    const val INTERSTITIAL_COOLDOWN_MS: Long = 180_000L // 3 minutes minimum between interstitials
    const val APP_OPEN_COOLDOWN_MS: Long = 90_000L      // 90 seconds minimum between app open ads
    const val APP_OPEN_MAX_AGE_MS: Long = 4L * 60L * 60L * 1000L // 4 hours per AdMob guidance

    val allConfiguredUnitIds: Map<String, String>
        get() = mapOf(
            "App Open" to appOpenUnitId,
            "Adaptive Banner" to bannerUnitId,
            "Interstitial" to interstitialUnitId,
            "Rewarded" to rewardedUnitId,
            "Rewarded Interstitial" to rewardedInterstitialUnitId,
            "Native" to nativeUnitId
        )

    fun isValidAppId(value: String): Boolean = APP_ID_REGEX.matches(value.trim())

    fun isValidAdUnitId(value: String): Boolean = AD_UNIT_ID_REGEX.matches(value.trim())

    fun isTestId(value: String): Boolean = value.trim().startsWith(TEST_PUBLISHER_PREFIX)

    fun isUsingTestIds(): Boolean =
        isTestId(appId) || allConfiguredUnitIds.values.any { isTestId(it) }

    fun hasInvalidIds(): Boolean =
        !isValidAppId(appId) || allConfiguredUnitIds.values.any { !isValidAdUnitId(it) }
}
