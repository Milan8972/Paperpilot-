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
import com.example.R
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
import java.security.MessageDigest

data class PaperPilotUser(
    val uid: String,
    val displayName: String,
    val email: String,
    val photoUrl: String? = null,
    val isGuest: Boolean = false,
    val isLocalAccount: Boolean = false
)

data class AuthUiState(
    val user: PaperPilotUser? = null,
    val isGuest: Boolean = false,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val infoMessage: String? = null
) {
    val isSignedIn: Boolean get() = user != null && !user.isGuest
    val isGoogleSignedIn: Boolean get() = user != null && !user.isGuest && !user.isLocalAccount
}

/**
 * Manages authentication for Mr PaperPilot:
 * 1. Real Google Sign-In / Sign-Up via Jetpack Credential Manager + Firebase Auth.
 * 2. Persistent Local Mr PaperPilot Profile Sign-Up / Sign-In (offline-capable, no cloud passwords).
 * 3. Guest Mode so all 20 PDF tools work 100% free offline.
 *
 * Every failure path updates [state] with an explicit errorMessage so auth buttons never appear unresponsive.
 */
class PaperPilotAuthManager(private val appContext: Context) {

    private val localPrefs = appContext.applicationContext.getSharedPreferences(LOCAL_PROFILE_PREFS, Context.MODE_PRIVATE)

    @Volatile
    private var attachedAuth: FirebaseAuth? = null

    internal var credentialTimeoutMs: Long = DEFAULT_CREDENTIAL_TIMEOUT_MS

    private val _state = MutableStateFlow(AuthUiState())
    val state: StateFlow<AuthUiState> = _state.asStateFlow()

    private val authListener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        val googleUser = firebaseAuth.currentUser?.toPaperPilotUser()
        _state.update { existing ->
            if (googleUser != null) {
                existing.copy(user = googleUser, isGuest = false, isLoading = false)
            } else if (existing.user?.isLocalAccount == true) {
                existing.copy(isLoading = false)
            } else {
                existing.copy(user = loadPersistedLocalProfile(), isLoading = false)
            }
        }
    }

    init {
        val firebaseAuth = resolveFirebaseAuth()
        val initialUser = firebaseAuth?.currentUser?.toPaperPilotUser() ?: loadPersistedLocalProfile()
        _state.value = AuthUiState(
            user = initialUser,
            isGuest = initialUser == null
        )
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
                    attachedAuth = instance
                }
            }.getOrNull()
        }
    }

    fun cleanup() {
        runCatching { attachedAuth?.removeAuthStateListener(authListener) }
    }

    fun setGuestModeActive(active: Boolean) {
        _state.update {
            it.copy(
                isGuest = active && it.user == null,
                errorMessage = null,
                infoMessage = if (active) "Continuing in Guest Mode. All 20 PDF tools are 100% free offline." else null
            )
        }
    }

    fun clearMessages() {
        _state.update { it.copy(errorMessage = null, infoMessage = null) }
    }

    @Suppress("DiscouragedApi")
    internal fun resolveWebClientId(): String? {
        val candidatePackages = listOfNotNull(
            appContext.packageName,
            R::class.java.`package`?.name
        ).distinct()
        for (pkg in candidatePackages) {
            val resId = appContext.resources.getIdentifier("default_web_client_id", "string", pkg)
            if (resId != 0) {
                val value = runCatching { appContext.getString(resId) }
                    .getOrNull()
                    ?.trim()
                    ?.takeIf { it.isNotBlank() && !it.startsWith("YOUR_") }
                if (value != null) return value
            }
        }
        return null
    }

    /**
     * Silent auto sign-in for previously authorized Google accounts.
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
     * Uses Jetpack Credential Manager (GetSignInWithGoogleOption with GetGoogleIdOption fallback)
     * and ALWAYS updates [state] with loading and descriptive error messages on failure.
     */
    suspend fun signInWithGoogle(activity: Activity): Result<PaperPilotUser> {
        _state.update { it.copy(isLoading = true, errorMessage = null, infoMessage = null) }

        val firebaseAuth = resolveFirebaseAuth()
        if (firebaseAuth == null) {
            val msg = "Google Sign-In is unavailable in this APK because Firebase google-services.json was not bundled. Create a Mr PaperPilot profile below or continue offline."
            _state.update { it.copy(isLoading = false, errorMessage = msg) }
            return Result.failure(IllegalStateException(msg))
        }

        val webClientId = resolveWebClientId()
        if (webClientId == null) {
            val msg = "Google Sign-In Web Client ID is missing from this build (google-services.json). Create a Mr PaperPilot profile below or continue offline."
            _state.update { it.copy(isLoading = false, errorMessage = msg) }
            return Result.failure(IllegalStateException(msg))
        }

        return try {
            val credentialManager = CredentialManager.create(activity)
            val credential = requestGoogleCredential(activity, credentialManager, webClientId)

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
                        infoMessage = "Signed in with Google as ${signedUser.displayName}"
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
            _state.update { it.copy(isLoading = false, errorMessage = null, infoMessage = "Google Sign-In was cancelled.") }
            Result.failure(e)
        } catch (e: NoCredentialException) {
            val msg = "No Google account found on this device. Add a Google account in Android Settings or create a Mr PaperPilot profile below."
            _state.update { it.copy(isLoading = false, errorMessage = msg) }
            Result.failure(e)
        } catch (e: GetCredentialException) {
            val detail = e.errorMessage?.toString() ?: e.localizedMessage
            val msg = if (!detail.isNullOrBlank()) {
                "Google Sign-In failed: $detail"
            } else {
                "Google Sign-In could not connect to Google Play Services. Check your internet connection or use a local profile below."
            }
            _state.update { it.copy(isLoading = false, errorMessage = msg) }
            Result.failure(e)
        } catch (e: Exception) {
            val msg = e.localizedMessage?.takeIf { it.isNotBlank() }
                ?: "Google Sign-In failed. Check network connection and SHA-1/google-services.json configuration."
            _state.update { it.copy(isLoading = false, errorMessage = msg) }
            Result.failure(e)
        }
    }

    private suspend fun requestGoogleCredential(
        activity: Activity,
        credentialManager: CredentialManager,
        webClientId: String
    ): androidx.credentials.Credential {
        val primaryOption = GetSignInWithGoogleOption.Builder(webClientId).build()
        val primaryRequest = GetCredentialRequest.Builder()
            .addCredentialOption(primaryOption)
            .build()
        return try {
            val response = withTimeoutOrNull(credentialTimeoutMs) {
                credentialManager.getCredential(activity, primaryRequest)
            } ?: throw IllegalStateException(
                "Google Sign-In timed out waiting for Google Play Services. Check your internet connection or use a local profile below."
            )
            response.credential
        } catch (e: GetCredentialCancellationException) {
            throw e
        } catch (primaryErr: GetCredentialException) {
            Log.w(TAG, "Primary GetSignInWithGoogleOption failed (${primaryErr.type}); trying GetGoogleIdOption fallback.")
            val fallbackOption = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(false)
                .setAutoSelectEnabled(false)
                .setServerClientId(webClientId)
                .build()
            val fallbackRequest = GetCredentialRequest.Builder()
                .addCredentialOption(fallbackOption)
                .build()
            val fallbackResponse = withTimeoutOrNull(credentialTimeoutMs) {
                credentialManager.getCredential(activity, fallbackRequest)
            } ?: throw IllegalStateException(
                "Google Sign-In timed out waiting for Google Play Services. Check your internet connection or use a local profile below."
            )
            fallbackResponse.credential
        }
    }

    /**
     * Local Mr PaperPilot Profile Sign-Up (works immediately online or offline without Firebase email auth).
     */
    fun createLocalProfile(fullName: String, email: String): Result<PaperPilotUser> {
        val cleanName = fullName.trim()
        val cleanEmail = email.trim().lowercase()
        if (cleanName.length < 2) {
            val msg = "Please enter your full name (at least 2 characters)."
            _state.update { it.copy(errorMessage = msg, infoMessage = null) }
            return Result.failure(IllegalArgumentException(msg))
        }
        if (!isValidEmail(cleanEmail)) {
            val msg = "Please enter a valid email address."
            _state.update { it.copy(errorMessage = msg, infoMessage = null) }
            return Result.failure(IllegalArgumentException(msg))
        }
        val uid = "local_${sha256Prefix(cleanEmail)}"
        val profile = PaperPilotUser(
            uid = uid,
            displayName = cleanName,
            email = cleanEmail,
            photoUrl = null,
            isGuest = false,
            isLocalAccount = true
        )
        persistLocalProfile(profile)
        _state.update {
            it.copy(
                user = profile,
                isGuest = false,
                isLoading = false,
                errorMessage = null,
                infoMessage = "Welcome to Mr PaperPilot, ${profile.displayName}!"
            )
        }
        return Result.success(profile)
    }

    /**
     * Local Mr PaperPilot Profile Sign-In (restores existing local profile or activates profile for email).
     */
    fun signInLocalProfile(email: String, displayNameOverride: String = ""): Result<PaperPilotUser> {
        val cleanEmail = email.trim().lowercase()
        if (!isValidEmail(cleanEmail)) {
            val msg = "Please enter a valid email address."
            _state.update { it.copy(errorMessage = msg, infoMessage = null) }
            return Result.failure(IllegalArgumentException(msg))
        }
        val existing = loadSavedLocalProfileRecord()
        val resolvedName = displayNameOverride.trim().ifBlank {
            if (existing != null && existing.email.equals(cleanEmail, ignoreCase = true)) {
                existing.displayName
            } else {
                cleanEmail.substringBefore("@").replaceFirstChar { it.uppercase() }
            }
        }
        val profile = PaperPilotUser(
            uid = "local_${sha256Prefix(cleanEmail)}",
            displayName = resolvedName,
            email = cleanEmail,
            photoUrl = null,
            isGuest = false,
            isLocalAccount = true
        )
        persistLocalProfile(profile)
        _state.update {
            it.copy(
                user = profile,
                isGuest = false,
                isLoading = false,
                errorMessage = null,
                infoMessage = "Signed in as ${profile.displayName}"
            )
        }
        return Result.success(profile)
    }

    suspend fun updateDisplayName(newName: String): Result<Unit> {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) {
            val msg = "Name cannot be empty."
            _state.update { it.copy(errorMessage = msg) }
            return Result.failure(IllegalArgumentException(msg))
        }
        val activeUser = _state.value.user
        if (activeUser?.isLocalAccount == true) {
            val updated = activeUser.copy(displayName = trimmed)
            persistLocalProfile(updated)
            _state.update {
                it.copy(user = updated, isLoading = false, errorMessage = null, infoMessage = "Profile name updated.")
            }
            return Result.success(Unit)
        }

        val currentUser = resolveFirebaseAuth()?.currentUser
            ?: return Result.failure(IllegalStateException("Sign in to update your profile name."))
        _state.update { it.copy(isLoading = true, errorMessage = null) }
        return try {
            val req = UserProfileChangeRequest.Builder().setDisplayName(trimmed).build()
            currentUser.updateProfile(req).await()
            val refreshed = currentUser.toPaperPilotUser().copy(displayName = trimmed)
            _state.update {
                it.copy(user = refreshed, isLoading = false, infoMessage = "Profile updated.")
            }
            Result.success(Unit)
        } catch (e: Exception) {
            _state.update { it.copy(isLoading = false, errorMessage = e.localizedMessage ?: "Profile update failed.") }
            Result.failure(e)
        }
    }

    suspend fun signOut(context: Context) {
        withContext(Dispatchers.IO + NonCancellable) {
            deactivateLocalSession()
            runCatching { resolveFirebaseAuth()?.signOut() }
            withTimeoutOrNull(1500L) {
                runCatching {
                    CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
                }
            }
            _state.update {
                AuthUiState(user = null, isGuest = true, infoMessage = "Signed out. Switched to offline Guest Mode.")
            }
        }
    }

    suspend fun deleteAccount(context: Context): Result<Unit> {
        val activeUser = _state.value.user
        if (activeUser?.isLocalAccount == true) {
            clearPersistedLocalProfile()
            _state.update {
                AuthUiState(user = null, isGuest = true, infoMessage = "Local profile removed. Your PDFs remain safe.")
            }
            return Result.success(Unit)
        }

        val currentUser = resolveFirebaseAuth()?.currentUser
            ?: return Result.failure(IllegalStateException("No signed-in account to delete."))
        _state.update { it.copy(isLoading = true, errorMessage = null) }
        return try {
            withContext(Dispatchers.IO + NonCancellable) {
                currentUser.delete().await()
                withTimeoutOrNull(1500L) {
                    runCatching {
                        CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest())
                    }
                }
            }
            _state.update {
                AuthUiState(user = null, isGuest = true, infoMessage = "Account deleted cleanly.")
            }
            Result.success(Unit)
        } catch (e: Exception) {
            val msg = e.localizedMessage
                ?: "Account deletion requires a recent sign-in. Sign out and sign in again to continue."
            _state.update { it.copy(isLoading = false, errorMessage = msg) }
            Result.failure(e)
        }
    }

    private fun persistLocalProfile(user: PaperPilotUser) {
        localPrefs.edit()
            .putString(KEY_LOCAL_UID, user.uid)
            .putString(KEY_LOCAL_NAME, user.displayName)
            .putString(KEY_LOCAL_EMAIL, user.email)
            .putBoolean(KEY_LOCAL_ACTIVE, true)
            .apply()
    }

    private fun deactivateLocalSession() {
        localPrefs.edit()
            .putBoolean(KEY_LOCAL_ACTIVE, false)
            .apply()
    }

    private fun loadSavedLocalProfileRecord(): PaperPilotUser? {
        val uid = localPrefs.getString(KEY_LOCAL_UID, null)?.takeIf { it.isNotBlank() } ?: return null
        val name = localPrefs.getString(KEY_LOCAL_NAME, null)?.takeIf { it.isNotBlank() } ?: return null
        val email = localPrefs.getString(KEY_LOCAL_EMAIL, null).orEmpty()
        return PaperPilotUser(
            uid = uid,
            displayName = name,
            email = email,
            photoUrl = null,
            isGuest = false,
            isLocalAccount = true
        )
    }

    private fun loadPersistedLocalProfile(): PaperPilotUser? {
        if (!localPrefs.getBoolean(KEY_LOCAL_ACTIVE, false)) return null
        return loadSavedLocalProfileRecord()
    }

    private fun clearPersistedLocalProfile() {
        localPrefs.edit().clear().apply()
    }

    private fun isValidEmail(email: String): Boolean {
        val at = email.indexOf('@')
        val dot = email.lastIndexOf('.')
        return email.length >= 5 && at > 0 && dot > at + 1 && dot < email.length - 1 && !email.contains(' ')
    }

    private fun sha256Prefix(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }

    private fun FirebaseUser.toPaperPilotUser(): PaperPilotUser {
        return PaperPilotUser(
            uid = uid,
            displayName = displayName?.takeIf { it.isNotBlank() }
                ?: email?.substringBefore("@")
                ?: "Mr PaperPilot User",
            email = email.orEmpty(),
            photoUrl = photoUrl?.toString(),
            isGuest = false,
            isLocalAccount = false
        )
    }

    companion object {
        private const val TAG = "PaperPilotAuthManager"
        private const val LOCAL_PROFILE_PREFS = "paperpilot_local_profile"
        private const val KEY_LOCAL_UID = "local_uid"
        private const val KEY_LOCAL_NAME = "local_name"
        private const val KEY_LOCAL_EMAIL = "local_email"
        private const val KEY_LOCAL_ACTIVE = "local_active"
        private const val DEFAULT_CREDENTIAL_TIMEOUT_MS = 20_000L
    }
}
