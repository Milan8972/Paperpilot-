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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Verifies automatic configuration detection, strict credential format validation,
 * security boundaries (no client secrets or GEMINI_API_KEY in APK), Guest Mode continuity,
 * and honest live connection verification in ConfigurationManager.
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
        assertEquals(CredentialValidationState.MISSING, CredentialValidators.validateGoogleOAuthClientId("").state)
        assertEquals(CredentialValidationState.INVALID, CredentialValidators.validateGoogleOAuthClientId("YOUR_GOOGLE_CLIENT_ID").state)
        assertEquals(CredentialValidationState.INVALID, CredentialValidators.validateGoogleOAuthClientId("not-a-valid-client-id").state)
        assertEquals(
            CredentialValidationState.VALID_PRODUCTION,
            CredentialValidators.validateGoogleOAuthClientId("864579033310-pp16v44v4idbeu7cmeb5ri50f1h9etl7.apps.googleusercontent.com").state
        )

        assertEquals(CredentialValidationState.MISSING, CredentialValidators.validateDropboxAppKey("").state)
        assertEquals(CredentialValidationState.INVALID, CredentialValidators.validateDropboxAppKey("YOUR_DROPBOX_KEY").state)
        assertEquals(CredentialValidationState.INVALID, CredentialValidators.validateDropboxAppKey("short").state)
        assertEquals(CredentialValidationState.VALID_PRODUCTION, CredentialValidators.validateDropboxAppKey("ab12cd34ef56gh7").state)

        assertEquals(CredentialValidationState.MISSING, CredentialValidators.validateOneDriveClientId("").state)
        assertEquals(CredentialValidationState.INVALID, CredentialValidators.validateOneDriveClientId("TODO-client-id").state)
        assertEquals(
            CredentialValidationState.VALID_PRODUCTION,
            CredentialValidators.validateOneDriveClientId("123e4567-e89b-12d3-a456-426614174000").state
        )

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
        val masked = CredentialValidators.maskCredential("864579033310-pp16v44v4idbeu7cmeb5ri50f1h9etl7.apps.googleusercontent.com")
        assertTrue(masked.startsWith("864579"))
        assertTrue(masked.contains("…"))
        assertFalse(masked.contains("pp16v44v4idbeu7cmeb5ri50f1h9etl7"))
    }

    @Test
    fun inspectStaticConfiguration_detectsIdentityFirebaseAndSecurityBoundaries() {
        val report = configManager.inspectStaticConfiguration()

        assertEquals("com.aistudio.paperpilot.vkmrqx", report.identity.packageName)
        assertEquals("com.aistudio.paperpilot.vkmrqx://oauth2redirect", report.identity.oauthRedirectBase)
        assertTrue(report.identity.firestoreDatabaseId.isNotBlank())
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
        assertEquals(ConfigStatus.BACKEND_ONLY_NOT_REQUIRED, checklistByVar["GOOGLE_DRIVE_CLIENT_SECRET"]?.status)
        assertEquals(ConfigStatus.BACKEND_ONLY_NOT_REQUIRED, checklistByVar["GEMINI_API_KEY"]?.status)
        assertNotNull(checklistByVar["GOOGLE_DRIVE_CLIENT_ID"])
        assertNotNull(checklistByVar["GMAIL_CLIENT_ID"])
        assertNotNull(checklistByVar["DROPBOX_APP_KEY"])
        assertEquals(null, checklistByVar["ONEDRIVE_CLIENT_ID"])
        assertNotNull(checklistByVar["ADMOB_APP_ID"])
        assertNotNull(checklistByVar["ADMOB_BANNER_AD_UNIT_ID"])

        val guestEngine = report.integrations.first { it.id == "guest_local_pdf" }
        assertEquals(ConfigStatus.CONFIGURED, guestEngine.status)
    }

    @Test
    fun runLiveConnectionTests_isHonestAboutMissingOAuthAndVerifiesGuestMode() = runBlocking {
        val report = configManager.runLiveConnectionTests()

        assertTrue(report.liveChecksExecuted)

        val guestEngine = report.integrations.first { it.id == "guest_local_pdf" }
        assertEquals(ConfigStatus.CONFIGURED, guestEngine.status)
        assertTrue(guestEngine.connectionVerified)

        // Any OAuth provider whose client ID is missing MUST NOT falsely claim connectionVerified == true
        listOf("google_drive", "gmail", "dropbox").forEach { id ->
            val integration = report.integrations.first { it.id == id }
            if (integration.status == ConfigStatus.MISSING || integration.status == ConfigStatus.INVALID) {
                assertFalse("Unconfigured provider $id must not report live verified", integration.connectionVerified)
            }
        }
        assertTrue(report.integrations.none { it.id == "onedrive" })

        val plainReport = configManager.buildPlainTextReport(report)
        assertTrue(plainReport.contains("com.aistudio.paperpilot.vkmrqx"))
        assertTrue(plainReport.contains("FIREBASE_PROJECT_ID"))
        assertTrue(plainReport.contains("GOOGLE_DRIVE_CLIENT_SECRET"))
        assertTrue(plainReport.contains("GEMINI_API_KEY"))
        assertTrue(plainReport.contains("ADMOB_BANNER_AD_UNIT_ID"))
    }
}
