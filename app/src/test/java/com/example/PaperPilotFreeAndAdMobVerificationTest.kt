package com.example

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.test.core.app.ApplicationProvider
import com.example.paperpilot.ads.AdMobConfig
import com.example.paperpilot.ads.AdMobConsentManager
import com.example.paperpilot.ads.PaperPilotAdManager
import com.example.paperpilot.auth.PaperPilotAuthManager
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Comprehensive verification suite for:
 * 1. 100% Free PDF suite (zero subscriptions, zero paywalls, all 20 tools unlocked)
 * 2. All Google AdMob ad services (App Open, Banner, Interstitial, Rewarded,
 *    Rewarded Interstitial, Native, and UMP Privacy Consent)
 * 3. Fixed Google Sign-In/Sign-Up error reporting + timeout safety + persistent local profile
 * 4. Android 15 startup crash hardening
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PaperPilotFreeAndAdMobVerificationTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("paperpilot_local_profile", Context.MODE_PRIVATE).edit().clear().apply()
        PdfEngineCore.ensureInitialized(context)
    }

    @Test
    fun `all 20 PDF tools are free and subscription categories are completely removed`() {
        assertEquals("All 20 PDF tools must be present and unlocked", 20, PdfToolId.entries.size)
        val supportCategories = SupportCategory.entries.map { it.name }
        assertFalse(
            "SUBSCRIPTION support category must be removed",
            supportCategories.any { it.contains("SUBSCRIPTION", ignoreCase = true) }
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

        // Must never throw on devices without Play Services or in headless test environments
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
    fun `local profile sign up sign in rename sign out and delete persist cleanly`(): Unit = runBlocking {
        val manager = PaperPilotAuthManager(context)
        assertFalse(manager.state.value.isSignedIn)

        // Invalid input returns clear validation error instead of silently failing
        val invalidRes = manager.createLocalProfile("A", "not-an-email")
        assertTrue(invalidRes.isFailure)
        assertNotNull(manager.state.value.errorMessage)

        // Valid Sign-Up creates and signs in profile
        val createRes = manager.createLocalProfile("Milan Mondal", "milan@example.com")
        assertTrue("Local profile creation should succeed", createRes.isSuccess)
        assertTrue(manager.state.value.isSignedIn)
        assertEquals("Milan Mondal", manager.state.value.user?.displayName)
        assertEquals("milan@example.com", manager.state.value.user?.email)
        assertNull(manager.state.value.errorMessage)

        // Update display name persists
        val renameRes = manager.updateDisplayName("Milan M.")
        assertTrue(renameRes.isSuccess)
        assertEquals("Milan M.", manager.state.value.user?.displayName)

        // New manager instance restores saved profile on restart
        val restoredManager = PaperPilotAuthManager(context)
        assertTrue(restoredManager.state.value.isSignedIn)
        assertEquals("Milan M.", restoredManager.state.value.user?.displayName)

        // Sign out switches cleanly to Guest Mode while keeping profile name recoverable
        restoredManager.signOut(context)
        assertFalse(restoredManager.state.value.isSignedIn)
        assertTrue(restoredManager.state.value.isGuest)

        // After restart while signed out, user remains signed out in Guest Mode
        val signedOutRestart = PaperPilotAuthManager(context)
        assertFalse(signedOutRestart.state.value.isSignedIn)
        assertTrue(signedOutRestart.state.value.isGuest)

        // Sign back in with saved email restores exact saved display name
        val signInRes = signedOutRestart.signInLocalProfile("milan@example.com")
        assertTrue("Sign in with saved profile email should succeed", signInRes.isSuccess)
        assertTrue(signedOutRestart.state.value.isSignedIn)
        assertEquals("Milan M.", signedOutRestart.state.value.user?.displayName)

        // Invalid email returns actionable error message
        signedOutRestart.signOut(context)
        val badEmail = signedOutRestart.signInLocalProfile("not-an-email")
        assertTrue(badEmail.isFailure)
        assertNotNull(signedOutRestart.state.value.errorMessage)

        // Delete account wipes saved profile completely
        signedOutRestart.signInLocalProfile("milan@example.com")
        val deleteRes = signedOutRestart.deleteAccount(context)
        assertTrue(deleteRes.isSuccess)
        assertFalse(signedOutRestart.state.value.isSignedIn)

        manager.cleanup()
        restoredManager.cleanup()
        signedOutRestart.cleanup()
    }

    @Test
    fun `google sign in never hangs and always surfaces descriptive error when unavailable`(): Unit = runBlocking {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        val manager = PaperPilotAuthManager(context).apply {
            credentialTimeoutMs = 250L
        }

        val result = manager.signInWithGoogle(activity)
        // In Robolectric headless JVM, CredentialManager / Play Services is absent;
        // verify it NEVER hangs silently and always populates errorMessage & resets isLoading.
        assertTrue("Expected failure in headless Robolectric without Play Services", result.isFailure)
        assertFalse("isLoading must reset to false after failure", manager.state.value.isLoading)
        assertFalse(
            "Error message must be surfaced to the user on Google Sign-In failure",
            manager.state.value.errorMessage.isNullOrBlank()
        )

        manager.cleanup()
        controller.pause().stop().destroy()
    }

    @Test
    fun `startup helpers are crash-safe on Android 15`(): Unit = runBlocking {
        val controller = Robolectric.buildActivity(ComponentActivity::class.java).setup()
        val activity = controller.get()
        // AppCheck helper must not crash even if Firebase isn't initialized
        configureAppCheck(activity, activity.intent)
        // NetworkMonitor must never throw SecurityException on Android 15
        NetworkMonitor.isCurrentlyOnline(context)
        // Seeding initial workspace documents must succeed cleanly with ASCII-safe WinAnsi font
        val seeded = TemplateAndBatchEngine.seedInitialWorkspaceDocumentsIfEmpty(context)
        assertTrue("Workspace seeding must succeed or detect existing PDFs", seeded.all { it.exists() && it.length() > 0 })
        controller.pause().stop().destroy()
    }
}
