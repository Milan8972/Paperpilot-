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
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.UserProfileChangeRequest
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
    val isGuest: Boolean = false
)

data class AuthUiState(
    val user: PaperPilotUser? = null,
    val isGuest: Boolean = false,
    val isLoading: Boolean = false,
    val errorMessage: String? = null,
    val infoMessage: String? = null
) {
    val isSignedIn: Boolean get() = user != null && !user.isGuest
}

/**
 * Manages Firebase Authentication with real Google Sign-In via Jetpack Credential Manager
 * plus offline Guest Mode so local PDF tools remain accessible without forcing login.
 */
class PaperPilotAuthManager(private val appContext: Context) {

    private val auth: FirebaseAuth? = runCatching { FirebaseAuth.getInstance() }.getOrNull()

    private val _state = MutableStateFlow(
        AuthUiState(user = auth?.currentUser?.toPaperPilotUser())
    )
    val state: StateFlow<AuthUiState> = _state.asStateFlow()

    private val authListener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        val current = firebaseAuth.currentUser?.toPaperPilotUser()
        _state.update { existing ->
            if (current != null) {
                existing.copy(user = current, isGuest = false, isLoading = false)
            } else if (existing.isGuest) {
                existing.copy(user = null, isLoading = false)
            } else {
                existing.copy(user = null, isLoading = false)
            }
        }
    }

    init {
        auth?.addAuthStateListener(authListener)
    }

    fun cleanup() {
        auth?.removeAuthStateListener(authListener)
    }

    fun setGuestModeActive(active: Boolean) {
        _state.update {
            it.copy(
                isGuest = active && it.user == null,
                errorMessage = null,
                infoMessage = if (active) "Continuing in Guest Mode. All local PDF tools work offline." else null
            )
        }
    }

    fun clearMessages() {
        _state.update { it.copy(errorMessage = null, infoMessage = null) }
    }

    @Suppress("DiscouragedApi")
    internal fun resolveWebClientId(): String? {
        // Resolve the Google Services-generated `default_web_client_id` resource by name so
        // builds compile cleanly even in CI environments without a committed google-services.json,
        // while always loading the real Firebase OAuth Web Client ID whenever bundled.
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
        val firebaseAuth = auth ?: return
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
     * Explicit interactive Google Sign-In triggered by user button click.
     */
    suspend fun signInWithGoogle(activity: Activity): Result<PaperPilotUser> {
        val firebaseAuth = auth
            ?: return Result.failure(IllegalStateException("Firebase Auth is not initialized on this device."))
        val webClientId = resolveWebClientId()
            ?: return Result.failure(
                IllegalStateException("Google Sign-In web client ID is missing in google-services.json.")
            )

        _state.update { it.copy(isLoading = true, errorMessage = null, infoMessage = null) }
        return try {
            val signInOption = GetSignInWithGoogleOption.Builder(webClientId).build()
            val request = GetCredentialRequest.Builder()
                .addCredentialOption(signInOption)
                .build()
            val credentialManager = CredentialManager.create(activity)
            val result = credentialManager.getCredential(activity, request)
            val credential = result.credential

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
                        infoMessage = "Signed in as ${signedUser.displayName}"
                    )
                }
                Result.success(signedUser)
            } else {
                val msg = "Unsupported credential type returned by Google Sign-In."
                _state.update { it.copy(isLoading = false, errorMessage = msg) }
                Result.failure(IllegalStateException(msg))
            }
        } catch (e: GetCredentialCancellationException) {
            _state.update { it.copy(isLoading = false, infoMessage = "Sign-in cancelled.") }
            Result.failure(e)
        } catch (e: GetCredentialException) {
            val msg = e.errorMessage?.toString()
                ?: e.localizedMessage
                ?: "Google Sign-In could not complete. Check Play Services or network connection."
            _state.update { it.copy(isLoading = false, errorMessage = msg) }
            Result.failure(e)
        } catch (e: Exception) {
            val msg = e.localizedMessage ?: "Google Sign-In failed."
            _state.update { it.copy(isLoading = false, errorMessage = msg) }
            Result.failure(e)
        }
    }

    suspend fun updateDisplayName(newName: String): Result<Unit> {
        val currentUser = auth?.currentUser
            ?: return Result.failure(IllegalStateException("Sign in with Google to update your profile name."))
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Name cannot be empty."))
        }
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
            runCatching { auth?.signOut() }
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
        val currentUser = auth?.currentUser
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

    private fun FirebaseUser.toPaperPilotUser(): PaperPilotUser {
        return PaperPilotUser(
            uid = uid,
            displayName = displayName?.takeIf { it.isNotBlank() }
                ?: email?.substringBefore("@")
                ?: "PaperPilot User",
            email = email.orEmpty(),
            photoUrl = photoUrl?.toString(),
            isGuest = false
        )
    }

    companion object {
        private const val TAG = "PaperPilotAuthManager"
    }
}
