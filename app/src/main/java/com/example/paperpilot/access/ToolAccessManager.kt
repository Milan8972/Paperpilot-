package com.example.paperpilot.access

import android.content.Context
import com.example.paperpilot.domain.model.PdfToolId
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Two-tier free access model for Mr PaperPilot (zero subscriptions, zero paywalls):
 * - [GUEST]: Exactly 5 essential local PDF tools unlocked; remaining 15 visible with lock badge.
 * - [AUTHENTICATED]: All 20 PDF tools 100% unlocked free after verified Firebase sign-in
 *   (Google Sign-In or verified Email Sign-In).
 */
enum class UserAccessLevel {
    GUEST,
    AUTHENTICATED
}

enum class AuthProviderKind(val label: String) {
    GUEST("Guest Mode"),
    GOOGLE("Google"),
    EMAIL("Email"),
    FIREBASE_VERIFIED("Firebase")
}

/**
 * Immutable snapshot of the live Firebase Authentication session.
 * Derived strictly from [FirebaseAuth.getInstance().currentUser] — never from SharedPreferences
 * or local booleans.
 */
data class VerifiedAuthSession(
    val uid: String,
    val providerId: String,
    val email: String? = null,
    val isAnonymous: Boolean = false,
    val isEmailVerified: Boolean = true
) {
    val providerKind: AuthProviderKind
        get() = when (providerId) {
            "google.com" -> AuthProviderKind.GOOGLE
            "password", "emailLink" -> AuthProviderKind.EMAIL
            else -> AuthProviderKind.FIREBASE_VERIFIED
        }

    /**
     * Strict verification gate:
     * - Rejects blank UIDs and anonymous Firebase sessions.
     * - Google Sign-In (`google.com`) is verified by Google OAuth ID token.
     * - Email Sign-In (`password` / `emailLink`) requires [isEmailVerified] == true.
     */
    fun grantsFullToolAccess(): Boolean {
        if (uid.isBlank() || isAnonymous) return false
        return when (providerId) {
            "google.com" -> true
            "password", "emailLink" -> isEmailVerified
            else -> isEmailVerified
        }
    }
}

data class ToolAccessState(
    val accessLevel: UserAccessLevel = UserAccessLevel.GUEST,
    val availableToolIds: Set<PdfToolId> = ToolAccessManager.GUEST_UNLOCKED_TOOLS,
    val lockedToolIds: Set<PdfToolId> = ToolAccessManager.LOCKED_IN_GUEST_MODE,
    val authenticatedUid: String? = null,
    val authenticatedEmail: String? = null,
    val authProvider: AuthProviderKind = AuthProviderKind.GUEST
) {
    val isAuthenticated: Boolean get() = accessLevel == UserAccessLevel.AUTHENTICATED
    val unlockedCount: Int get() = availableToolIds.size
    val totalToolCount: Int get() = PdfToolId.entries.size
}

/**
 * Abstraction for resolving live Firebase authentication status.
 * Production code ALWAYS queries live [FirebaseAuth.getInstance().currentUser] and
 * NEVER trusts a locally stored boolean, DataStore flag, or editable preference.
 */
fun interface AuthSessionVerifier {
    fun currentVerifiedSession(): VerifiedAuthSession?
}

/**
 * Centralized permission engine governing Guest (5 tools) vs Authenticated (all 20 tools) access.
 *
 * Security & lifecycle guarantees:
 * - Observes both [FirebaseAuth.AuthStateListener] and [FirebaseAuth.IdTokenListener] from launch.
 * - Persists across app restarts automatically via Firebase Auth's encrypted session persistence.
 * - Rejects anonymous users, unverified email accounts, and any local preference tampering.
 * - Restores Guest Mode (exactly 5 tools) immediately upon Firebase logout while leaving local PDFs untouched.
 */
class ToolAccessManager(
    private val sessionVerifier: AuthSessionVerifier
) {

    @Volatile
    private var attachedAuth: FirebaseAuth? = null

    private val authStateListener = FirebaseAuth.AuthStateListener {
        refreshAccessState()
    }

    private val idTokenListener = FirebaseAuth.IdTokenListener {
        refreshAccessState()
    }

    private val _accessState = MutableStateFlow(computeAccessState())
    val accessState: StateFlow<ToolAccessState> = _accessState.asStateFlow()

    constructor(appContext: Context) : this(
        sessionVerifier = AuthSessionVerifier {
            resolveVerifiedFirebaseSession(appContext.applicationContext)
        }
    ) {
        attachFirebaseListeners(appContext.applicationContext)
        refreshAccessState()
    }

    private fun attachFirebaseListeners(appContext: Context) {
        runCatching {
            if (FirebaseApp.getApps(appContext).isEmpty()) {
                FirebaseApp.initializeApp(appContext)
            }
            if (FirebaseApp.getApps(appContext).isNotEmpty()) {
                val auth = FirebaseAuth.getInstance()
                auth.addAuthStateListener(authStateListener)
                auth.addIdTokenListener(idTokenListener)
                attachedAuth = auth
            }
        }
    }

    fun cleanup() {
        runCatching { attachedAuth?.removeAuthStateListener(authStateListener) }
        runCatching { attachedAuth?.removeIdTokenListener(idTokenListener) }
        attachedAuth = null
    }

    /**
     * Returns [UserAccessLevel.AUTHENTICATED] ONLY when Firebase confirms a live verified session
     * (Google Sign-In or verified Email Sign-In).
     */
    fun getUserAccessLevel(): UserAccessLevel {
        val session = sessionVerifier.currentVerifiedSession()
        return if (session != null && session.grantsFullToolAccess()) {
            UserAccessLevel.AUTHENTICATED
        } else {
            UserAccessLevel.GUEST
        }
    }

    /**
     * Returns the exact set of PDF tools unlocked for the current user:
     * - Guest: exactly 5 tools
     * - Authenticated: all 20 tools (100% free)
     */
    fun getAvailableToolIds(): Set<PdfToolId> {
        return when (getUserAccessLevel()) {
            UserAccessLevel.AUTHENTICATED -> ALL_TOOLS
            UserAccessLevel.GUEST -> GUEST_UNLOCKED_TOOLS
        }
    }

    /**
     * Returns true iff [toolId] is permitted to execute for the current session.
     */
    fun isToolUnlocked(toolId: PdfToolId): Boolean {
        return toolId in getAvailableToolIds()
    }

    /**
     * Returns true iff [toolId] requires verified Firebase authentication before opening/executing.
     */
    fun requireAuthentication(toolId: PdfToolId): Boolean {
        return !isToolUnlocked(toolId)
    }

    /**
     * Re-evaluates live Firebase Auth state and pushes the updated [ToolAccessState] to observers.
     */
    fun refreshAccessState(): ToolAccessState {
        val updated = computeAccessState()
        _accessState.value = updated
        return updated
    }

    private fun computeAccessState(): ToolAccessState {
        val session = sessionVerifier.currentVerifiedSession()
        val verified = session != null && session.grantsFullToolAccess()
        val level = if (verified) UserAccessLevel.AUTHENTICATED else UserAccessLevel.GUEST
        val unlocked = if (verified) ALL_TOOLS else GUEST_UNLOCKED_TOOLS
        val locked = ALL_TOOLS - unlocked
        return ToolAccessState(
            accessLevel = level,
            availableToolIds = unlocked,
            lockedToolIds = locked,
            authenticatedUid = if (verified) session?.uid else null,
            authenticatedEmail = if (verified) session?.email else null,
            authProvider = if (verified) session?.providerKind ?: AuthProviderKind.FIREBASE_VERIFIED else AuthProviderKind.GUEST
        )
    }

    companion object {
        /**
         * Exactly 5 essential local PDF tools unlocked in Guest Mode:
         * 1. PDF Reader (view local & guest-created PDFs)
         * 2. Merge PDF
         * 3. Split PDF
         * 4. Compress PDF
         * 5. Convert PDF (JPG to PDF & PDF to JPG)
         */
        val GUEST_UNLOCKED_TOOLS: Set<PdfToolId> = linkedSetOf(
            PdfToolId.PDF_READER,
            PdfToolId.MERGE_PDF,
            PdfToolId.SPLIT_PDF,
            PdfToolId.COMPRESS_PDF,
            PdfToolId.CONVERT_PDF
        )

        val ALL_TOOLS: Set<PdfToolId> = PdfToolId.entries.toSet()

        val LOCKED_IN_GUEST_MODE: Set<PdfToolId> = ALL_TOOLS - GUEST_UNLOCKED_TOOLS

        fun resolveVerifiedFirebaseSession(appContext: Context): VerifiedAuthSession? {
            return runCatching {
                if (FirebaseApp.getApps(appContext).isEmpty()) {
                    FirebaseApp.initializeApp(appContext)
                }
                if (FirebaseApp.getApps(appContext).isEmpty()) return@runCatching null
                FirebaseAuth.getInstance().currentUser?.toVerifiedSession()
            }.getOrNull()
        }

        internal fun FirebaseUser.toVerifiedSession(): VerifiedAuthSession? {
            if (uid.isBlank() || isAnonymous) return null
            val primaryProvider = providerData
                .firstOrNull { it.providerId != "firebase" && it.providerId.isNotBlank() }
                ?.providerId
                ?: providerId
            return VerifiedAuthSession(
                uid = uid,
                providerId = primaryProvider,
                email = email,
                isAnonymous = isAnonymous,
                isEmailVerified = if (primaryProvider == "google.com") true else isEmailVerified
            )
        }
    }
}
