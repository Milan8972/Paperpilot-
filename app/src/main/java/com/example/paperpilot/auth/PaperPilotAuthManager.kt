package com.example.paperpilot.auth

import android.app.Activity
import android.content.Context
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.UserProfileChangeRequest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

data class PaperPilotUser(
    val uid: String,
    val displayName: String,
    val email: String,
    val photoUrl: String? = null,
    val providerId: String = "google.com",
    val isEmailVerified: Boolean = true
)

data class AuthUiState(
    val user: PaperPilotUser? = null,
    val isGuest: Boolean = true,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val infoMessage: String? = null
) {
    /**
     * Strictly true ONLY when backed by a live, verified Firebase Auth session
     * (Google Sign-In or verified Email Sign-In). Local booleans are NEVER trusted.
     */
    val isSignedIn: Boolean
        get() = user != null &&
            user.uid.isNotBlank() &&
            (user.providerId == "google.com" || user.isEmailVerified)
    val isGoogleSignedIn: Boolean get() = isSignedIn && user?.providerId == "google.com"
    val isEmailSignedIn: Boolean get() = isSignedIn && (user?.providerId == "password" || user?.providerId == "emailLink")
}

/**
 * Firebase Authentication manager for Mr PaperPilot:
 * - Real Google Sign-In / Sign-Up via Jetpack Credential Manager + Firebase Auth.
 * - Strictly derives authenticated state from live [FirebaseAuth.getInstance().currentUser].
 * - Never trusts a locally stored boolean to unlock authenticated tools.
 * - Clean Guest Mode fallback (5 free local PDF tools) and NonCancellable logout.
 */
class PaperPilotAuthManager(private val appContext: Context) {

    @Volatile
    private var attachedAuth: FirebaseAuth? = null

    internal var credentialTimeoutMs: Long = DEFAULT_CREDENTIAL_TIMEOUT_MS

    private val _state = MutableStateFlow(AuthUiState())
    val state: StateFlow<AuthUiState> = _state.asStateFlow()

    private val authListener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        syncStateFromFirebaseUser(firebaseAuth.currentUser)
    }

    private val idTokenListener = FirebaseAuth.IdTokenListener { firebaseAuth ->
        syncStateFromFirebaseUser(firebaseAuth.currentUser)
    }

    init {
        val firebaseAuth = resolveFirebaseAuth()
        val initialUser = firebaseAuth?.currentUser?.toPaperPilotUser()
        val verified = initialUser != null && (initialUser.providerId == "google.com" || initialUser.isEmailVerified)
        _state.value = AuthUiState(
            user = if (verified) initialUser else null,
            isGuest = !verified
        )
    }

    private fun syncStateFromFirebaseUser(rawUser: FirebaseUser?) {
        val firebaseUser = rawUser?.toPaperPilotUser()
        val verified = firebaseUser != null && (firebaseUser.providerId == "google.com" || firebaseUser.isEmailVerified)
        _state.update { existing ->
            if (verified) {
                existing.copy(
                    user = firebaseUser,
                    isGuest = false,
                    isLoading = false
                )
            } else {
                existing.copy(
                    user = null,
                    isGuest = true,
                    isLoading = false
                )
            }
        }
    }

    private fun resolveFirebaseAuth(): FirebaseAuth? {
        attachedAuth?.let { return it }
        return synchronized(this) {
            attachedAuth?.let { return@synchronized it }
            runCatching {
                val ctx = appContext.applicationContext
                if (FirebaseApp.getApps(ctx).isEmpty()) {
                    FirebaseApp.initializeApp(ctx)
                }
                if (FirebaseApp.getApps(ctx).isEmpty()) {
                    return@runCatching null
                }
                FirebaseAuth.getInstance().also { instance ->
                    instance.addAuthStateListener(authListener)
                    instance.addIdTokenListener(idTokenListener)
                    attachedAuth = instance
                }
            }.getOrNull()
        }
    }

    fun cleanup() {
        runCatching { attachedAuth?.removeAuthStateListener(authListener) }
        runCatching { attachedAuth?.removeIdTokenListener(idTokenListener) }
        attachedAuth = null
    }

    fun setGuestModeActive(active: Boolean) {
        _state.update {
            it.copy(
                isGuest = active && !it.isSignedIn,
                errorMessage = null,
                infoMessage = if (active && !it.isSignedIn) {
                    "Guest Mode active: 5 essential PDF tools are ready offline. Sign in free to unlock all 20 tools."
                } else {
                    null
                }
            )
        }
    }

    fun clearMessages() {
        _state.update { it.copy(errorMessage = null, infoMessage = null) }
    }

    internal fun resolveWebClientId(): String? {
        return runCatching {
            val resId = appContext.resources.getIdentifier(
                "default_web_client_id",
                "string",
                appContext.packageName
            )
            if (resId == 0) return@runCatching null
            appContext.getString(resId)
                .trim()
                .takeIf { it.isNotBlank() && !it.startsWith("YOUR_") }
        }.getOrNull()
    }

    /**
     * Silent auto sign-in for previously authorized Google accounts.
     * Builds a single-option [GetCredentialRequest] with [GetGoogleIdOption].
     */
    suspend fun attemptSilentGoogleSignIn(activity: Activity) {
        val firebaseAuth = resolveFirebaseAuth() ?: return
        if (firebaseAuth.currentUser != null) return
        val webClientId = resolveWebClientId() ?: return
        runCatching {
            val googleIdOption = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(true)
                .setAutoSelectEnabled(true)
                .setServerClientId(webClientId)
                .build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(googleIdOption)
                .build()
            val result = CredentialManager.create(activity).getCredential(activity, request)
            val credential = result.credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val googleCred = GoogleIdTokenCredential.createFrom(credential.data)
                val firebaseCred = GoogleAuthProvider.getCredential(googleCred.idToken, null)
                val authResult = firebaseAuth.signInWithCredential(firebaseCred).await()
                authResult.user?.toPaperPilotUser()?.let { user ->
                    _state.update { it.copy(user = user, isGuest = false, errorMessage = null) }
                }
            }
        }.onFailure { err ->
            if (err !is NoCredentialException && err !is GetCredentialCancellationException) {
                Log.d(TAG, "Silent sign-in skipped: ${err.localizedMessage}")
            }
        }
    }

    /**
     * Explicit interactive Google Sign-In / Sign-Up triggered by user tap.
     * Uses strictly one option per [GetCredentialRequest] ([GetSignInWithGoogleOption]).
     */
    suspend fun signInWithGoogle(activity: Activity): Result<PaperPilotUser> {
        _state.update { it.copy(isLoading = true, errorMessage = null, infoMessage = null) }

        val firebaseAuth = resolveFirebaseAuth()
        if (firebaseAuth == null) {
            val msg = "Google Sign-In is unavailable in this build because Firebase google-services.json is missing."
            _state.update { it.copy(isLoading = false, errorMessage = msg) }
            return Result.failure(IllegalStateException(msg))
        }

        val webClientId = resolveWebClientId()
        if (webClientId == null) {
            val msg = "Google Sign-In configuration missing: default_web_client_id not found in google-services.json."
            _state.update { it.copy(isLoading = false, errorMessage = msg) }
            return Result.failure(IllegalStateException(msg))
        }

        return try {
            val credentialManager = CredentialManager.create(activity)
            val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = webClientId).build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(signInOption)
                .build()

            val response = withTimeoutOrNull(credentialTimeoutMs) {
                credentialManager.getCredential(activity, request)
            } ?: throw IllegalStateException(
                "Google Sign-In timed out waiting for Google Play Services. Check your internet connection and try again."
            )

            val credential = response.credential
            if (credential is CustomCredential &&
                credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val googleCred = GoogleIdTokenCredential.createFrom(credential.data)
                val firebaseCred = GoogleAuthProvider.getCredential(googleCred.idToken, null)
                val authResult = firebaseAuth.signInWithCredential(firebaseCred).await()
                val signedUser = authResult.user?.toPaperPilotUser()
                    ?: throw IllegalStateException("Google Sign-In completed without a Firebase user.")
                _state.update {
                    it.copy(
                        user = signedUser,
                        isGuest = false,
                        isLoading = false,
                        errorMessage = null,
                        infoMessage = "Signed in as ${signedUser.displayName}. All 20 PDF tools are now unlocked free."
                    )
                }
                Result.success(signedUser)
            } else {
                val msg = "Google returned an unsupported credential type. Please try again."
                _state.update { it.copy(isLoading = false, errorMessage = msg) }
                Result.failure(IllegalStateException(msg))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: GetCredentialCancellationException) {
            Log.w("Auth", "Google Sign-In cancelled or dismissed: ${e.message}", e)
            _state.update {
                it.copy(
                    isLoading = false,
                    errorMessage = null,
                    infoMessage = "Google Sign-In was cancelled."
                )
            }
            Result.failure(e)
        } catch (e: NoCredentialException) {
            val msg = "No Google account found on this device. Add a Google account in Android Settings to sign in."
            _state.update { it.copy(isLoading = false, errorMessage = msg) }
            Result.failure(e)
        } catch (e: GetCredentialException) {
            Log.e("Auth", "Google Sign-In failed (${e.type})", e)
            val detail = e.errorMessage?.toString() ?: e.localizedMessage
            val msg = if (!detail.isNullOrBlank()) {
                "Google Sign-In failed: $detail"
            } else {
                "Google Sign-In could not connect to Google Play Services. Check your network and SHA-1 setup."
            }
            _state.update { it.copy(isLoading = false, errorMessage = msg) }
            Result.failure(e)
        } catch (e: Exception) {
            Log.e("Auth", "Google Sign-In error", e)
            val msg = e.localizedMessage?.takeIf { it.isNotBlank() }
                ?: "Google Sign-In failed. Check internet connectivity and Firebase configuration."
            _state.update { it.copy(isLoading = false, errorMessage = msg) }
            Result.failure(e)
        }
    }

    suspend fun updateDisplayName(newName: String): Result<Unit> {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) {
            val msg = "Name cannot be empty."
            _state.update { it.copy(errorMessage = msg) }
            return Result.failure(IllegalArgumentException(msg))
        }
        val currentUser = resolveFirebaseAuth()?.currentUser
            ?: return Result.failure(IllegalStateException("Sign in with Google to update your profile name."))
        _state.update { it.copy(isLoading = true, errorMessage = null) }
        return try {
            val req = UserProfileChangeRequest.Builder().setDisplayName(trimmed).build()
            currentUser.updateProfile(req).await()
            val refreshed = currentUser.toPaperPilotUser()?.copy(displayName = trimmed)
            _state.update {
                it.copy(user = refreshed ?: it.user, isLoading = false, infoMessage = "Profile name updated.")
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update {
                it.copy(isLoading = false, errorMessage = e.localizedMessage ?: "Profile update failed.")
            }
            Result.failure(e)
        }
    }

    /**
     * Clears Credential Manager state BEFORE signing out of Firebase inside [NonCancellable]
     * so UI teardown cannot interrupt sign-out. Returns cleanly to Guest Mode (5 local tools).
     */
    suspend fun signOut(context: Context) {
        withContext(Dispatchers.IO + NonCancellable) {
            withTimeoutOrNull(1500L) {
                runCatching {
                    CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
                }.onFailure { e ->
                    Log.w("Auth", "Failed to clear credential state: ${e.message}")
                }
            }
            runCatching { resolveFirebaseAuth()?.signOut() }
            _state.update {
                AuthUiState(
                    user = null,
                    isGuest = true,
                    infoMessage = "Signed out. Switched to Guest Mode (5 PDF tools unlocked; local PDFs preserved)."
                )
            }
        }
    }

    suspend fun deleteAccount(context: Context): Result<Unit> {
        val currentUser = resolveFirebaseAuth()?.currentUser
            ?: return Result.failure(IllegalStateException("No signed-in Firebase account to delete."))
        _state.update { it.copy(isLoading = true, errorMessage = null) }
        return try {
            withContext(Dispatchers.IO + NonCancellable) {
                withTimeoutOrNull(1500L) {
                    runCatching {
                        CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
                    }
                }
                currentUser.delete().await()
            }
            _state.update {
                AuthUiState(
                    user = null,
                    isGuest = true,
                    infoMessage = "Account deleted cleanly. Your local PDFs remain safe on this device."
                )
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = e.localizedMessage
                ?: "Account deletion requires a recent sign-in. Sign out and sign in again to continue."
            _state.update { it.copy(isLoading = false, errorMessage = msg) }
            Result.failure(e)
        }
    }

    private fun FirebaseUser.toPaperPilotUser(): PaperPilotUser? {
        if (uid.isBlank() || isAnonymous) return null
        val primaryProvider = providerData
            .firstOrNull { it.providerId != "firebase" && it.providerId.isNotBlank() }
            ?.providerId
            ?: "google.com"
        return PaperPilotUser(
            uid = uid,
            displayName = displayName?.takeIf { it.isNotBlank() }
                ?: email?.substringBefore("@")
                ?: "Mr PaperPilot User",
            email = email.orEmpty(),
            photoUrl = photoUrl?.toString(),
            providerId = primaryProvider,
            isEmailVerified = if (primaryProvider == "google.com") true else isEmailVerified
        )
    }

    companion object {
        private const val TAG = "PaperPilotAuthManager"
        private const val DEFAULT_CREDENTIAL_TIMEOUT_MS = 20_000L
    }
}
