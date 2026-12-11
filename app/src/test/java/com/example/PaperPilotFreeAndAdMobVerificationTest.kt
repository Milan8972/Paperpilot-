package com.example

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.test.core.app.ApplicationProvider
import com.example.paperpilot.ads.AdMobConfig
import com.example.paperpilot.ads.AdMobConsentManager
import com.example.paperpilot.ads.PaperPilotAdManager
import com.example.paperpilot.data.firebase.SupportCategory
import com.example.paperpilot.data.firebase.configureAppCheck
import com.example.paperpilot.domain.model.PdfToolId
import com.example.paperpilot.engine.PdfEngineCore
import com.example.paperpilot.engine.TemplateAndBatchEngine
import com.example.paperpilot.util.NetworkMonitor
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Comprehensive verification suite for:
 * 1. 100% Free PDF suite (zero login, zero signup, zero subscriptions, all 20 tools unlocked)
 * 2. All Google AdMob ad services (App Open, Banner, Interstitial, Rewarded,
 *    Rewarded Interstitial, Native, and UMP Privacy Consent)
 * 3. Android 15 startup crash hardening
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PaperPilotFreeAndAdMobVerificationTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        PdfEngineCore.ensureInitialized(context)
    }

    @Test
    fun `all 20 PDF tools are free with zero login or cloud categories`() {
        assertEquals("All 20 PDF tools must be present and unlocked", 20, PdfToolId.entries.size)
        val supportCategories = SupportCategory.entries.map { it.name }
        assertFalse(
            "SUBSCRIPTION support category must be removed",
            supportCategories.any { it.contains("SUBSCRIPTION", ignoreCase = true) }
        )
        assertFalse(
            "ACCOUNT support category must be removed",
            supportCategories.any { it.contains("ACCOUNT", ignoreCase = true) }
        )
        assertFalse(
            "CLOUD_SYNC support category must be removed",
            supportCategories.any { it.contains("CLOUD", ignoreCase = true) }
        )
        assertTrue(
            "Tools tab must be present in bottom navigation",
            PaperPilotNavigationSpec.bottomTabs.any { it.route == PaperPilotRoutes.TOOLS && it.label == "Tools" }
        )
    }

    @Test
    fun `google admob config exposes valid identifiers for all 6 ad formats`() {
        assertTrue(AdMobConfig.appId.startsWith("ca-app-pub-"))
        assertTrue(AdMobConfig.appOpenUnitId.startsWith("ca-app-pub-"))
        assertTrue(AdMobConfig.bannerUnitId.startsWith("ca-app-pub-"))
        assertTrue(AdMobConfig.interstitialUnitId.startsWith("ca-app-pub-"))
        assertTrue(AdMobConfig.rewardedUnitId.startsWith("ca-app-pub-"))
        assertTrue(AdMobConfig.rewardedInterstitialUnitId.startsWith("ca-app-pub-"))
        assertTrue(AdMobConfig.nativeUnitId.startsWith("ca-app-pub-"))
        assertEquals("All 6 AdMob formats must be configured", 6, AdMobConfig.allConfiguredUnitIds.size)
        assertTrue(AdMobConfig.INTERSTITIAL_COOLDOWN_MS >= 60_000L)
        assertTrue(AdMobConfig.APP_OPEN_COOLDOWN_MS >= 30_000L)
        assertTrue(AdMobConfig.APP_OPEN_MAX_AGE_MS >= 60_000L)
    }

    @Test
    fun `admob manager and ump consent handle robolectric lifecycle safely without crashing`() {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()

        AdMobConsentManager.gatherConsent(activity) { }
        PaperPilotAdManager.initializeWithConsent(activity)
        PaperPilotAdManager.showAppOpenAdOnForegroundIfReady(activity)
        PaperPilotAdManager.showInterstitialIfEligible(activity)

        var rewardedNotReadyCalled = false
        PaperPilotAdManager.showRewardedAd(
            activity = activity,
            onRewardEarned = { _, _ -> },
            onNotReady = { rewardedNotReadyCalled = true }
        )
        assertTrue(rewardedNotReadyCalled)

        var rewardedInterstitialNotReadyCalled = false
        PaperPilotAdManager.showRewardedInterstitialAd(
            activity = activity,
            onRewardEarned = { _, _ -> },
            onNotReady = { rewardedInterstitialNotReadyCalled = true }
        )
        assertTrue(rewardedInterstitialNotReadyCalled)

        assertNotNull(PaperPilotAdManager.status.value)
        controller.pause().stop().destroy()
    }

    @Test
    fun `startup helpers are crash-safe on Android 15`(): Unit = runBlocking {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        configureAppCheck(activity, activity.intent)
        NetworkMonitor.isCurrentlyOnline(context)
        val seeded = TemplateAndBatchEngine.seedInitialWorkspaceDocumentsIfEmpty(context)
        assertTrue("Workspace seeding must succeed or detect existing PDFs", seeded.all { it.exists() && it.length() > 0 })
        controller.pause().stop().destroy()
    }
}
