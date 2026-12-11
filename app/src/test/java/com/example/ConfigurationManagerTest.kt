package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.paperpilot.ads.AdMobConfig
import com.example.paperpilot.config.ConfigStatus
import com.example.paperpilot.config.ConfigurationManager
import com.example.paperpilot.config.CredentialValidationState
import com.example.paperpilot.config.CredentialValidators
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Verifies local-first configuration detection, credential format validation for Firebase AI Logic & AdMob,
 * and complete removal of Google Drive, Dropbox, Gmail, and login/auth cloud integrations.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ConfigurationManagerTest {

    private lateinit var context: Context
    private lateinit var configManager: ConfigurationManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        configManager = ConfigurationManager(context)
    }

    @Test
    fun validators_rejectBlankPlaceholdersAndMalformedCredentials() {
        assertEquals(CredentialValidationState.MISSING, CredentialValidators.validateFirebaseProjectId("").state)
        assertEquals(CredentialValidationState.INVALID, CredentialValidators.validateFirebaseProjectId("remixed-project-id").state)
        assertEquals(CredentialValidationState.VALID_PRODUCTION, CredentialValidators.validateFirebaseProjectId("gen-lang-client-0678944869").state)
    }

    @Test
    fun admobValidators_distinguishTestModeProductionAndInvalidFormats() {
        assertEquals(CredentialValidationState.VALID_TEST, CredentialValidators.validateAdMobAppId(AdMobConfig.TEST_APP_ID).state)
        assertEquals(CredentialValidationState.VALID_TEST, CredentialValidators.validateAdMobUnitId(AdMobConfig.TEST_BANNER_ID).state)
        assertEquals(
            CredentialValidationState.VALID_PRODUCTION,
            CredentialValidators.validateAdMobAppId("ca-app-pub-1234567890123456~1234567890").state
        )
        assertEquals(
            CredentialValidationState.VALID_PRODUCTION,
            CredentialValidators.validateAdMobUnitId("ca-app-pub-1234567890123456/1234567890").state
        )
        assertEquals(CredentialValidationState.INVALID, CredentialValidators.validateAdMobAppId("ca-app-pub-1234567890123456/1234567890").state)
        assertEquals(CredentialValidationState.INVALID, CredentialValidators.validateAdMobUnitId("ca-app-pub-1234567890123456~1234567890").state)
    }

    @Test
    fun maskCredential_neverExposesRawSecret() {
        assertEquals("Not set", CredentialValidators.maskCredential(""))
        val masked = CredentialValidators.maskCredential("ca-app-pub-1234567890123456/1234567890")
        assertTrue(masked.startsWith("ca-app"))
        assertTrue(masked.contains("…"))
        assertFalse(masked.contains("1234567890123456"))
    }

    @Test
    fun inspectStaticConfiguration_verifiesLocalFirstSuiteAndRemovalOfCloudOAuth() {
        val report = configManager.inspectStaticConfiguration()

        assertEquals("com.aistudio.paperpilot.vkmrqx", report.identity.packageName)
        assertTrue(report.identity.appCheckConfigured)

        val checklistByVar = report.checklist.associateBy { it.variableName }
        val hasGoogleServicesProjectId =
            context.resources.getIdentifier("project_id", "string", context.packageName) != 0
        if (hasGoogleServicesProjectId) {
            assertTrue(
                "Bundled google-services.json must supply a valid Firebase project_id",
                CredentialValidators.validateFirebaseProjectId(report.identity.firebaseProjectId).isUsable
            )
            assertEquals(ConfigStatus.CONFIGURED, checklistByVar["FIREBASE_PROJECT_ID"]?.status)
        } else {
            assertEquals(ConfigStatus.MISSING, checklistByVar["FIREBASE_PROJECT_ID"]?.status)
        }
        assertEquals(ConfigStatus.BACKEND_ONLY_NOT_REQUIRED, checklistByVar["GEMINI_API_KEY"]?.status)
        assertNull(checklistByVar["GOOGLE_DRIVE_CLIENT_ID"])
        assertNull(checklistByVar["GMAIL_CLIENT_ID"])
        assertNull(checklistByVar["DROPBOX_APP_KEY"])
        assertNull(checklistByVar["GOOGLE_DRIVE_CLIENT_SECRET"])
        assertNotNull(checklistByVar["ADMOB_APP_ID"])
        assertNotNull(checklistByVar["ADMOB_BANNER_AD_UNIT_ID"])

        val localEngine = report.integrations.first { it.id == "local_pdf_engine" }
        assertEquals(ConfigStatus.CONFIGURED, localEngine.status)
    }

    @Test
    fun runLiveConnectionTests_verifiesLocalPdfEngineAndExcludesCloudProviders() = runBlocking {
        val report = configManager.runLiveConnectionTests()

        assertTrue(report.liveChecksExecuted)

        val localEngine = report.integrations.first { it.id == "local_pdf_engine" }
        assertEquals(ConfigStatus.CONFIGURED, localEngine.status)
        assertTrue(localEngine.connectionVerified)

        listOf("google_drive", "gmail", "dropbox", "onedrive", "firebase_auth", "firestore").forEach { removedId ->
            assertTrue("Removed integration $removedId must not appear", report.integrations.none { it.id == removedId })
        }

        val plainReport = configManager.buildPlainTextReport(report)
        assertTrue(plainReport.contains("com.aistudio.paperpilot.vkmrqx"))
        assertTrue(plainReport.contains("FIREBASE_PROJECT_ID"))
        assertTrue(plainReport.contains("GEMINI_API_KEY"))
        assertTrue(plainReport.contains("ADMOB_BANNER_AD_UNIT_ID"))
    }
}
