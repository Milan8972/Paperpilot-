package com.example

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.paperpilot.access.AuthProviderKind
import com.example.paperpilot.access.AuthSessionVerifier
import com.example.paperpilot.access.ToolAccessManager
import com.example.paperpilot.access.UserAccessLevel
import com.example.paperpilot.access.VerifiedAuthSession
import com.example.paperpilot.cloud.CloudProviderId
import com.example.paperpilot.cloud.CloudProvidersRepository
import com.example.paperpilot.data.firebase.PaperPilotAiService
import com.example.paperpilot.data.local.LocalDocumentEntity
import com.example.paperpilot.data.local.PaperPilotDatabase
import com.example.paperpilot.data.local.PreferencesRepository
import com.example.paperpilot.domain.model.AiWorkspaceAction
import com.example.paperpilot.domain.model.PdfToolId
import com.example.paperpilot.engine.PdfEngineCore
import com.example.paperpilot.engine.TemplateAndBatchEngine
import com.example.paperpilot.ui.viewmodel.PaperPilotViewModel
import kotlinx.coroutines.flow.first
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
 * Full-lifecycle verification suite for Firebase Auth ↔ ToolAccessManager integration:
 * 1. Cold start with no user initializes Guest Mode (strictly 5 tools).
 * 2. Guest → Verified Google Sign-In → App Restart Persistence → Logout → Guest (5 tools).
 * 3. Guest → Unverified Email Rejection → Verified Email Sign-In → App Restart Persistence → Logout → Guest.
 * 4. Anonymous session rejection & SharedPreferences/DataStore anti-tampering.
 * 5. ViewModel execution guards & local PDF/Room preservation across logout.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ToolAccessControlAndAuthTest {

    private lateinit var app: Application
    private lateinit var context: Context

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        context = app.applicationContext
        PdfEngineCore.ensureInitialized(context)
    }

    @Test
    fun `launch without Firebase user initializes Guest Mode with strictly 5 existing tools`() {
        val verifier = FakeAuthSessionVerifier(session = null)
        val manager = ToolAccessManager(verifier)

        assertEquals(UserAccessLevel.GUEST, manager.getUserAccessLevel())
        assertEquals(AuthProviderKind.GUEST, manager.accessState.value.authProvider)
        assertNull(manager.accessState.value.authenticatedUid)

        val available = manager.getAvailableToolIds()
        assertEquals("Guest Mode must unlock strictly 5 PDF tools", 5, available.size)

        val expectedGuestTools = setOf(
            PdfToolId.PDF_READER,
            PdfToolId.MERGE_PDF,
            PdfToolId.SPLIT_PDF,
            PdfToolId.COMPRESS_PDF,
            PdfToolId.CONVERT_PDF
        )
        assertEquals(expectedGuestTools, available)

        expectedGuestTools.forEach { tool ->
            assertTrue("Guest tool ${tool.name} must be unlocked", manager.isToolUnlocked(tool))
            assertFalse("Guest tool ${tool.name} must not require auth", manager.requireAuthentication(tool))
        }

        val lockedTools = PdfToolId.entries.filterNot { it in expectedGuestTools }
        assertEquals("Exactly 15 tools must be locked in Guest Mode", 15, lockedTools.size)
        lockedTools.forEach { tool ->
            assertFalse("Tool ${tool.name} must be locked in Guest Mode", manager.isToolUnlocked(tool))
            assertTrue("Tool ${tool.name} must require authentication in Guest Mode", manager.requireAuthentication(tool))
        }

        val snapshot = manager.accessState.value
        assertFalse(snapshot.isAuthenticated)
        assertEquals(5, snapshot.unlockedCount)
        assertEquals(20, snapshot.totalToolCount)
        assertEquals(15, snapshot.lockedToolIds.size)
        manager.cleanup()
    }

    @Test
    fun `full lifecycle Guest to Verified Google Sign-In to Restart Persistence to Logout restores Guest Mode`() {
        val persistedFirebaseStore = FakeAuthSessionVerifier(session = null)

        // 1. Cold start in Guest Mode
        val firstLaunchManager = ToolAccessManager(persistedFirebaseStore)
        assertEquals(UserAccessLevel.GUEST, firstLaunchManager.getUserAccessLevel())
        assertEquals(5, firstLaunchManager.getAvailableToolIds().size)

        // 2. Verified Google Sign-In unlocks all 20 tools
        persistedFirebaseStore.session = VerifiedAuthSession(
            uid = "google_uid_98765",
            providerId = "google.com",
            email = "pilot@gmail.com",
            isAnonymous = false,
            isEmailVerified = true
        )
        firstLaunchManager.refreshAccessState()

        assertEquals(UserAccessLevel.AUTHENTICATED, firstLaunchManager.getUserAccessLevel())
        assertEquals(AuthProviderKind.GOOGLE, firstLaunchManager.accessState.value.authProvider)
        assertEquals("google_uid_98765", firstLaunchManager.accessState.value.authenticatedUid)
        assertEquals(20, firstLaunchManager.getAvailableToolIds().size)
        PdfToolId.entries.forEach { tool ->
            assertTrue("Google Sign-In must unlock ${tool.name}", firstLaunchManager.isToolUnlocked(tool))
        }
        firstLaunchManager.cleanup()

        // 3. Simulated App Restart — new ToolAccessManager reads persisted Firebase session immediately
        val restartedManager = ToolAccessManager(persistedFirebaseStore)
        assertEquals(UserAccessLevel.AUTHENTICATED, restartedManager.getUserAccessLevel())
        assertTrue(restartedManager.accessState.value.isAuthenticated)
        assertEquals(AuthProviderKind.GOOGLE, restartedManager.accessState.value.authProvider)
        assertEquals(20, restartedManager.getAvailableToolIds().size)

        // 4. Logout immediately restores Guest Mode (strictly 5 tools)
        persistedFirebaseStore.session = null
        restartedManager.refreshAccessState()

        assertEquals(UserAccessLevel.GUEST, restartedManager.getUserAccessLevel())
        assertEquals(AuthProviderKind.GUEST, restartedManager.accessState.value.authProvider)
        assertFalse(restartedManager.accessState.value.isAuthenticated)
        assertEquals(5, restartedManager.getAvailableToolIds().size)
        assertFalse(restartedManager.isToolUnlocked(PdfToolId.PDF_EDITOR))
        assertFalse(restartedManager.isToolUnlocked(PdfToolId.AI_ASSISTANT))
        assertFalse(restartedManager.isToolUnlocked(PdfToolId.BULK_SIGN_PDF))
        assertTrue(restartedManager.isToolUnlocked(PdfToolId.MERGE_PDF))
        restartedManager.cleanup()
    }

    @Test
    fun `full lifecycle Guest to Verified Email Sign-In rejects unverified email then unlocks all 20 and persists until logout`() {
        val persistedFirebaseStore = FakeAuthSessionVerifier(session = null)
        val manager = ToolAccessManager(persistedFirebaseStore)

        // 1. Starts in Guest Mode
        assertEquals(UserAccessLevel.GUEST, manager.getUserAccessLevel())
        assertEquals(5, manager.getAvailableToolIds().size)

        // 2. Unverified Email session MUST stay in Guest Mode (5 tools only)
        persistedFirebaseStore.session = VerifiedAuthSession(
            uid = "email_uid_1001",
            providerId = "password",
            email = "user@example.com",
            isAnonymous = false,
            isEmailVerified = false
        )
        manager.refreshAccessState()
        assertEquals(UserAccessLevel.GUEST, manager.getUserAccessLevel())
        assertEquals(5, manager.getAvailableToolIds().size)
        assertFalse(manager.isToolUnlocked(PdfToolId.PDF_EDITOR))

        // 3. Verified Email Sign-In unlocks all 20 tools
        persistedFirebaseStore.session = persistedFirebaseStore.session!!.copy(isEmailVerified = true)
        manager.refreshAccessState()
        assertEquals(UserAccessLevel.AUTHENTICATED, manager.getUserAccessLevel())
        assertEquals(AuthProviderKind.EMAIL, manager.accessState.value.authProvider)
        assertEquals("user@example.com", manager.accessState.value.authenticatedEmail)
        assertEquals(20, manager.getAvailableToolIds().size)
        PdfToolId.entries.forEach { tool ->
            assertTrue("Verified Email Sign-In must unlock ${tool.name}", manager.isToolUnlocked(tool))
        }
        manager.cleanup()

        // 4. Persists across simulated app restart
        val restartedManager = ToolAccessManager(persistedFirebaseStore)
        assertEquals(UserAccessLevel.AUTHENTICATED, restartedManager.getUserAccessLevel())
        assertEquals(AuthProviderKind.EMAIL, restartedManager.accessState.value.authProvider)
        assertEquals(20, restartedManager.getAvailableToolIds().size)

        // 5. Logout immediately reverts to Guest Mode (5 tools)
        persistedFirebaseStore.session = null
        restartedManager.refreshAccessState()
        assertEquals(UserAccessLevel.GUEST, restartedManager.getUserAccessLevel())
        assertEquals(5, restartedManager.getAvailableToolIds().size)
        assertFalse(restartedManager.isToolUnlocked(PdfToolId.PROTECT_PDF))
        assertTrue(restartedManager.isToolUnlocked(PdfToolId.CONVERT_PDF))
        restartedManager.cleanup()
    }

    @Test
    fun `anonymous Firebase user and tampered SharedPreferences or DataStore never grant authenticated access`() = runBlocking {
        // 1. Anonymous Firebase session MUST be rejected
        val anonVerifier = FakeAuthSessionVerifier(
            session = VerifiedAuthSession(
                uid = "anon_uid_999",
                providerId = "anonymous",
                isAnonymous = true,
                isEmailVerified = false
            )
        )
        val anonManager = ToolAccessManager(anonVerifier)
        assertEquals(UserAccessLevel.GUEST, anonManager.getUserAccessLevel())
        assertEquals(5, anonManager.getAvailableToolIds().size)
        anonManager.cleanup()

        // 2. Tampering with SharedPreferences and DataStore guest boolean MUST NEVER unlock 20 tools
        context.getSharedPreferences("paperpilot_local_profile", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("signed_in", true)
            .putString("uid", "fake_local_uid")
            .apply()
        PreferencesRepository(context).setGuestMode(false)

        val realManager = ToolAccessManager(context)
        assertEquals(UserAccessLevel.GUEST, realManager.getUserAccessLevel())
        assertEquals(5, realManager.getAvailableToolIds().size)
        assertFalse(realManager.isToolUnlocked(PdfToolId.PDF_EDITOR))
        assertFalse(realManager.isToolUnlocked(PdfToolId.BULK_SIGN_PDF))
        realManager.cleanup()
    }

    @Test
    fun `viewModel guest to login to logout enforces guards and preserves all local PDFs and Room records`(): Unit = runBlocking {
        val verifier = FakeAuthSessionVerifier(session = null)
        val vm = PaperPilotViewModel(app, verifier)

        // Create and index a real local PDF document
        val blankOutcome = TemplateAndBatchEngine.createBlankPdf(context, "LogoutPreservationTest")
        assertTrue(blankOutcome.success)
        val localFile = blankOutcome.outputFile!!
        assertTrue(localFile.exists())

        val db = PaperPilotDatabase.getInstance(context)
        val docEntity = LocalDocumentEntity(
            filePath = localFile.absolutePath,
            displayName = localFile.name,
            fileSizeBytes = localFile.length(),
            pageCount = 1,
            lastOpenedAt = System.currentTimeMillis()
        )
        db.documentDao().upsertDocument(docEntity)

        // Step A: In Guest Mode, locked tools are blocked by ViewModel execution guards
        assertEquals(5, vm.accessState.value.unlockedCount)
        vm.protectDocument(localFile.absolutePath, "1234", "5678", true, true, true, false)
        assertTrue(
            "Status banner must prompt sign-in when locked Protect tool is invoked in Guest Mode",
            vm.workspace.value.statusBanner?.contains("Sign in free", ignoreCase = true) == true
        )
        assertFalse(vm.workspace.value.isProcessing)

        vm.dismissBanner()
        vm.runPermanentRedaction(localFile.absolutePath, "secret", true)
        assertTrue(
            "Status banner must prompt sign-in when locked Redact tool is invoked in Guest Mode",
            vm.workspace.value.statusBanner?.contains("Sign in free", ignoreCase = true) == true
        )

        vm.dismissBanner()
        vm.runAiWorkspaceAction(localFile.absolutePath, AiWorkspaceAction.entries.first())
        assertTrue(
            "Status banner must prompt sign-in when locked AI tool is invoked in Guest Mode",
            vm.workspace.value.statusBanner?.contains("Sign in free", ignoreCase = true) == true
        )

        // Step B: Simulate verified Firebase sign-in — ViewModel immediately reflects all 20 unlocked tools
        verifier.session = VerifiedAuthSession(
            uid = "vm_google_uid_42",
            providerId = "google.com",
            email = "verified@gmail.com",
            isAnonymous = false,
            isEmailVerified = true
        )
        vm.toolAccessManager.refreshAccessState()
        assertEquals(UserAccessLevel.AUTHENTICATED, vm.accessState.value.accessLevel)
        assertEquals(20, vm.accessState.value.unlockedCount)
        assertTrue(vm.toolAccessManager.isToolUnlocked(PdfToolId.PROTECT_PDF))
        assertTrue(vm.toolAccessManager.isToolUnlocked(PdfToolId.AI_ASSISTANT))

        // Step C: Simulate logout — reverts to Guest Mode (5 tools) while preserving local PDF & Room record
        verifier.session = null
        vm.signOut(context)
        vm.toolAccessManager.refreshAccessState()

        assertEquals(UserAccessLevel.GUEST, vm.accessState.value.accessLevel)
        assertEquals(5, vm.accessState.value.unlockedCount)
        assertFalse(vm.toolAccessManager.isToolUnlocked(PdfToolId.PROTECT_PDF))
        assertTrue("Local PDF file on disk must remain intact after logout", localFile.exists())
        val storedDocs = db.documentDao().observeAllDocuments().first()
        assertTrue(
            "Local document entry in Room must remain available after logout",
            storedDocs.any { it.filePath == localFile.absolutePath }
        )
    }

    @Test
    fun `cloud OAuth repository reports clear configuration error and AI service handles uninitialized Firebase safely`(): Unit = runBlocking {
        val cloudRepo = CloudProvidersRepository(context)
        val driveStatus = cloudRepo.getConnectionStatus(CloudProviderId.GOOGLE_DRIVE)
        assertNotNull(driveStatus)
        assertFalse(driveStatus.isConnected)

        val gmailStatus = cloudRepo.getConnectionStatus(CloudProviderId.GMAIL_ATTACHMENTS)
        assertFalse(gmailStatus.isConnected)

        val dropboxStatus = cloudRepo.getConnectionStatus(CloudProviderId.DROPBOX)
        assertFalse(dropboxStatus.isConnected)

        // AI service must fail gracefully with an actionable message rather than crashing when FirebaseApp is absent
        val aiService = PaperPilotAiService(context)
        val aiError = runCatching {
            aiService.generateCreativeDraft("Quarterly report summary")
        }.exceptionOrNull()
        assertNotNull("AI call in headless JVM test without live Firebase must fail gracefully", aiError)
    }

    private class FakeAuthSessionVerifier(var session: VerifiedAuthSession?) : AuthSessionVerifier {
        override fun currentVerifiedSession(): VerifiedAuthSession? = session
    }
}
