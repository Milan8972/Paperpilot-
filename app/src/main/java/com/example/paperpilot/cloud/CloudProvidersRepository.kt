package com.example.paperpilot.cloud

import android.content.Context
import android.net.Uri
import android.util.Base64
import com.example.BuildConfig
import com.example.R
import com.example.paperpilot.config.CredentialValidators
import com.example.paperpilot.engine.PdfEngineCore
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

data class CloudFileItem(
    val id: String,
    val provider: CloudProviderId,
    val name: String,
    val mimeType: String = "application/pdf",
    val sizeBytes: Long = 0L,
    val modifiedLabel: String = "",
    val isFolder: Boolean = false,
    val parentPathOrId: String = "",
    val downloadUrl: String = "",
    val senderEmail: String = "",
    val emailSubject: String = "",
    val emailSnippet: String = "",
    val messageId: String = "",
    val attachmentId: String = ""
)

data class CloudProviderConnectionStatus(
    val provider: CloudProviderId,
    val isOAuthConfigured: Boolean,
    val isConnected: Boolean,
    val accountEmail: String = "",
    val accountName: String = "",
    val isExpiredOrRevoked: Boolean = false,
    val statusDetail: String = ""
)

class CloudAuthExpiredException(
    val provider: CloudProviderId,
    message: String
) : IllegalStateException(message)

/**
 * Production HTTPS + OAuth 2.0 PKCE connector repository for:
 * - Google Drive API v3 (browse, search PDFs, download, upload, save copy, revoke)
 * - Dropbox API v2 (list folders/files, download, upload, revoke)
 * - Gmail API v1 (least-privilege gmail.readonly PDF attachments: name, sender, date, snippet, download)
 * - PaperPilot Cloud Storage (Firestore synced workspace documents + local cloud cache)
 *
 * Security guarantees:
 * - Uses OAuth 2.0 Authorization Code + PKCE (SHA-256) — NEVER collects cloud passwords.
 * - Encrypts OAuth tokens via Android Keystore AES-256-GCM (SecureCloudTokenStore).
 * - Enforces HTTPS for all API endpoints and safely isolates temporary cloud cache.
 */
class CloudProvidersRepository(
    private val context: Context,
    private val tokenStore: SecureCloudTokenStore = SecureCloudTokenStore(context),
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build(),
    private val clientIdProvider: (CloudProviderId) -> String = ::defaultClientIdFor
) {

    private val redirectBase: String = "${context.packageName}://oauth2redirect"

    fun getConnectionStatus(provider: CloudProviderId): CloudProviderConnectionStatus {
        if (provider == CloudProviderId.PAPERPILOT_CLOUD) {
            val user = runCatching { FirebaseAuth.getInstance().currentUser }.getOrNull()
            return CloudProviderConnectionStatus(
                provider = provider,
                isOAuthConfigured = true,
                isConnected = user != null,
                accountEmail = user?.email.orEmpty(),
                statusDetail = if (user != null) {
                    "Synced with PaperPilot Cloud (${user.email ?: "Signed in"})"
                } else {
                    "Sign in with Google to sync cloud workspaces & shared PDFs"
                }
            )
        }
        val configured = isOAuthClientConfigured(provider)
        val token = tokenStore.getToken(provider)
        val expiredWithoutRefresh = token != null && token.isExpired() && token.refreshToken.isBlank()
        return CloudProviderConnectionStatus(
            provider = provider,
            isOAuthConfigured = configured,
            isConnected = token != null && !expiredWithoutRefresh,
            accountEmail = token?.accountEmail.orEmpty(),
            accountName = token?.accountName.orEmpty(),
            isExpiredOrRevoked = expiredWithoutRefresh,
            statusDetail = when {
                expiredWithoutRefresh -> "Authorization expired — tap Reconnect to refresh access"
                token != null -> {
                    val label = token.accountEmail.ifBlank { token.accountName }
                    "Connected${if (label.isNotBlank()) " ($label)" else ""}"
                }
                configured -> "Tap to sign in securely via OAuth 2.0 (PKCE)"
                else -> "OAuth not configured yet — use System Picker or add credentials in Secrets"
            }
        )
    }

    fun isOAuthClientConfigured(provider: CloudProviderId): Boolean = when (provider) {
        CloudProviderId.GOOGLE_DRIVE ->
            CredentialValidators.validateGoogleOAuthClientId(clientIdFor(provider)).isUsable
        CloudProviderId.GMAIL_ATTACHMENTS ->
            CredentialValidators.validateGoogleOAuthClientId(clientIdFor(provider)).isUsable
        CloudProviderId.DROPBOX ->
            CredentialValidators.validateDropboxAppKey(clientIdFor(provider)).isUsable
        CloudProviderId.PAPERPILOT_CLOUD -> true
    }

    private fun tokenEndpointFor(provider: CloudProviderId): String = when (provider) {
        CloudProviderId.GOOGLE_DRIVE, CloudProviderId.GMAIL_ATTACHMENTS -> "https://oauth2.googleapis.com/token"
        CloudProviderId.DROPBOX -> "https://api.dropboxapi.com/oauth2/token"
        CloudProviderId.PAPERPILOT_CLOUD -> ""
    }

    private fun clientIdFor(provider: CloudProviderId): String = clientIdProvider(provider)

    /**
     * Generates a secure OAuth 2.0 Authorization Code + PKCE (S256) launch URI.
     * Stores the encrypted PKCE state & verifier locally until the redirect returns.
     */
    fun buildOAuthAuthorizationUri(provider: CloudProviderId): Result<Uri> {
        if (!isOAuthClientConfigured(provider)) {
            val envName = when (provider) {
                CloudProviderId.GOOGLE_DRIVE -> "GOOGLE_DRIVE_CLIENT_ID"
                CloudProviderId.GMAIL_ATTACHMENTS -> "GOOGLE_DRIVE_CLIENT_ID (or GMAIL_CLIENT_ID)"
                CloudProviderId.DROPBOX -> "DROPBOX_APP_KEY"
                CloudProviderId.PAPERPILOT_CLOUD -> ""
            }
            return Result.failure(
                IllegalStateException(
                    "${provider.displayName} OAuth requires a valid $envName in the AI Studio Secrets panel (or CI env). " +
                        "You can still open files from ${provider.displayName} right now via Android's System Picker."
                )
            )
        }
        val state = randomUrlSafeString(24)
        val codeVerifier = randomUrlSafeString(48)
        val codeChallenge = sha256Base64Url(codeVerifier)
        tokenStore.savePkceState(provider, state, codeVerifier)
        val redirectUri = "$redirectBase/${provider.oauthCallbackPath}"

        val authUri = when (provider) {
            CloudProviderId.GOOGLE_DRIVE -> Uri.parse("https://accounts.google.com/o/oauth2/v2/auth").buildUpon()
                .appendQueryParameter("client_id", clientIdFor(provider))
                .appendQueryParameter("redirect_uri", redirectUri)
                .appendQueryParameter("response_type", "code")
                .appendQueryParameter("scope", "https://www.googleapis.com/auth/drive.file https://www.googleapis.com/auth/drive.readonly email")
                .appendQueryParameter("code_challenge", codeChallenge)
                .appendQueryParameter("code_challenge_method", "S256")
                .appendQueryParameter("access_type", "offline")
                .appendQueryParameter("prompt", "consent")
                .appendQueryParameter("state", state)
                .build()

            CloudProviderId.GMAIL_ATTACHMENTS -> Uri.parse("https://accounts.google.com/o/oauth2/v2/auth").buildUpon()
                .appendQueryParameter("client_id", clientIdFor(provider))
                .appendQueryParameter("redirect_uri", redirectUri)
                .appendQueryParameter("response_type", "code")
                // Strictly read-only least-privilege scope for finding PDF attachments
                .appendQueryParameter("scope", "https://www.googleapis.com/auth/gmail.readonly email")
                .appendQueryParameter("code_challenge", codeChallenge)
                .appendQueryParameter("code_challenge_method", "S256")
                .appendQueryParameter("access_type", "offline")
                .appendQueryParameter("prompt", "consent")
                .appendQueryParameter("state", state)
                .build()

            CloudProviderId.DROPBOX -> Uri.parse("https://www.dropbox.com/oauth2/authorize").buildUpon()
                .appendQueryParameter("client_id", clientIdFor(provider))
                .appendQueryParameter("redirect_uri", redirectUri)
                .appendQueryParameter("response_type", "code")
                .appendQueryParameter("token_access_type", "offline")
                .appendQueryParameter(
                    "scope",
                    "files.metadata.read files.content.read files.content.write account_info.read"
                )
                .appendQueryParameter("code_challenge", codeChallenge)
                .appendQueryParameter("code_challenge_method", "S256")
                .appendQueryParameter("state", state)
                .build()

            CloudProviderId.PAPERPILOT_CLOUD -> return Result.failure(
                IllegalStateException("PaperPilot Cloud uses your signed-in PaperPilot Google account.")
            )
        }
        return Result.success(authUri)
    }

    /**
     * Handles the OAuth 2.0 PKCE redirect URI returned to MainActivity, validates CSRF state,
     * exchanges the authorization code over HTTPS, fetches connected account email,
     * and stores encrypted tokens in Android Keystore.
     */
    suspend fun handleOAuthRedirect(redirectUri: Uri): Result<CloudProviderId> = withContext(Dispatchers.IO) {
        val pathSeg = redirectUri.lastPathSegment.orEmpty()
        val provider = CloudProviderId.entries.firstOrNull { it.oauthCallbackPath == pathSeg }
            ?: return@withContext Result.failure(IllegalArgumentException("Unknown OAuth provider callback."))

        val error = redirectUri.getQueryParameter("error")
        if (!error.isNullOrBlank()) {
            tokenStore.consumePkceState(provider)
            val description = redirectUri.getQueryParameter("error_description").orEmpty()
            val message = when (error.lowercase()) {
                "access_denied" ->
                    "Permission denied for ${provider.displayName}. You can reconnect anytime or use Android System Picker."
                "invalid_client", "unauthorized_client" ->
                    "${provider.displayName} OAuth client configuration was rejected ($error). Verify Client ID and Redirect URI."
                else -> buildString {
                    append("${provider.displayName} authorization failed ($error)")
                    if (description.isNotBlank()) append(": $description")
                }
            }
            return@withContext Result.failure(IllegalStateException(message))
        }
        val code = redirectUri.getQueryParameter("code").orEmpty()
        val returnedState = redirectUri.getQueryParameter("state").orEmpty()
        val savedPkce = tokenStore.consumePkceState(provider)
            ?: return@withContext Result.failure(IllegalStateException("OAuth session expired. Please try connecting again."))

        if (code.isBlank() || returnedState != savedPkce.first) {
            return@withContext Result.failure(IllegalStateException("OAuth state verification failed."))
        }

        if (provider == CloudProviderId.PAPERPILOT_CLOUD) {
            return@withContext Result.success(provider)
        }

        val callbackUrl = "$redirectBase/${provider.oauthCallbackPath}"
        val tokenEndpoint = tokenEndpointFor(provider)
        val clientId = clientIdFor(provider)

        val form = FormBody.Builder()
            .add("grant_type", "authorization_code")
            .add("code", code)
            .add("redirect_uri", callbackUrl)
            .add("client_id", clientId)
            .add("code_verifier", savedPkce.second)
            .build()

        runCatching {
            val req = Request.Builder().url(tokenEndpoint).post(form).build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val errDetail = runCatching {
                        val errJson = JSONObject(raw)
                        listOf(
                            errJson.optString("error"),
                            errJson.optString("error_description")
                        ).filter { it.isNotBlank() }.joinToString(": ")
                    }.getOrDefault("")
                    val suffix = if (errDetail.isNotBlank()) " — $errDetail" else ""
                    throw IllegalStateException("Token exchange failed (HTTP ${resp.code})$suffix.")
                }
                val json = JSONObject(raw)
                val accessToken = json.optString("access_token", "")
                if (accessToken.isBlank()) throw IllegalStateException("Provider returned empty access token.")
                val refreshToken = json.optString("refresh_token", "")
                val expiresInSec = json.optLong("expires_in", 3600L)
                val scope = json.optString("scope", "")
                val (accountEmail, accountName) = runCatching {
                    fetchAccountProfile(provider, accessToken)
                }.getOrDefault("" to "")
                tokenStore.saveToken(
                    CloudTokenBundle(
                        provider = provider,
                        accessToken = accessToken,
                        refreshToken = refreshToken,
                        expiresAtMillis = System.currentTimeMillis() + expiresInSec * 1000L,
                        accountEmail = accountEmail,
                        accountName = accountName,
                        scope = scope
                    )
                )
                provider
            }
        }
    }

    /**
     * Automatically refreshes an expired OAuth access token using the stored `refresh_token`
     * (PKCE public client — zero embedded client secrets).
     */
    internal fun refreshAccessToken(provider: CloudProviderId, existing: CloudTokenBundle): CloudTokenBundle? {
        if (existing.refreshToken.isBlank()) return null
        val endpoint = tokenEndpointFor(provider)
        val clientId = clientIdFor(provider)
        if (endpoint.isBlank() || clientId.isBlank()) return null

        val form = FormBody.Builder()
            .add("grant_type", "refresh_token")
            .add("refresh_token", existing.refreshToken)
            .add("client_id", clientId)
            .build()
        return runCatching {
            val req = Request.Builder().url(endpoint).post(form).build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val raw = resp.body?.string().orEmpty()
                val json = JSONObject(raw)
                val newAccess = json.optString("access_token", "")
                if (newAccess.isBlank()) return@use null
                val newRefresh = json.optString("refresh_token", "").ifBlank { existing.refreshToken }
                val expiresInSec = json.optLong("expires_in", 3600L)
                val updated = existing.copy(
                    accessToken = newAccess,
                    refreshToken = newRefresh,
                    expiresAtMillis = System.currentTimeMillis() + expiresInSec * 1000L,
                    scope = json.optString("scope", "").ifBlank { existing.scope }
                )
                tokenStore.saveToken(updated)
                updated
            }
        }.getOrNull()
    }

    private fun resolveValidToken(provider: CloudProviderId): CloudTokenBundle {
        val token = tokenStore.getToken(provider)
            ?: throw CloudAuthExpiredException(provider, "Not connected to ${provider.displayName}. Tap Connect to sign in.")
        if (!token.isExpired()) return token
        return refreshAccessToken(provider, token) ?: run {
            tokenStore.clearToken(provider)
            throw CloudAuthExpiredException(provider, "${provider.displayName} session expired. Please reconnect.")
        }
    }

    private fun <T> withValidTokenAndRetry(
        provider: CloudProviderId,
        block: (accessToken: String) -> T
    ): T {
        val current = resolveValidToken(provider)
        return try {
            block(current.accessToken)
        } catch (expired: CloudAuthExpiredException) {
            val refreshed = refreshAccessToken(provider, current)
            if (refreshed != null) {
                block(refreshed.accessToken)
            } else {
                tokenStore.clearToken(provider)
                throw expired
            }
        }
    }

    private fun fetchAccountProfile(provider: CloudProviderId, accessToken: String): Pair<String, String> {
        return when (provider) {
            CloudProviderId.GOOGLE_DRIVE, CloudProviderId.GMAIL_ATTACHMENTS -> {
                val req = Request.Builder()
                    .url("https://www.googleapis.com/oauth2/v2/userinfo")
                    .header("Authorization", "Bearer $accessToken")
                    .get()
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        "" to ""
                    } else {
                        val json = JSONObject(resp.body?.string().orEmpty())
                        json.optString("email", "") to json.optString("name", "")
                    }
                }
            }
            CloudProviderId.DROPBOX -> {
                val req = Request.Builder()
                    .url("https://api.dropboxapi.com/2/users/get_current_account")
                    .header("Authorization", "Bearer $accessToken")
                    .post("null".toRequestBody("application/json".toMediaType()))
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        "" to ""
                    } else {
                        val json = JSONObject(resp.body?.string().orEmpty())
                        val email = json.optString("email", "")
                        val displayName = json.optJSONObject("name")?.optString("display_name", "").orEmpty()
                        email to displayName
                    }
                }
            }
            CloudProviderId.PAPERPILOT_CLOUD -> "" to ""
        }
    }

    /**
     * Revokes token remotely where supported and wipes local encrypted credentials immediately.
     */
    suspend fun disconnectAndRevoke(provider: CloudProviderId): Result<Unit> = withContext(Dispatchers.IO) {
        val existing = tokenStore.getToken(provider)
        tokenStore.clearToken(provider)
        if (existing != null) {
            runCatching {
                when (provider) {
                    CloudProviderId.GOOGLE_DRIVE, CloudProviderId.GMAIL_ATTACHMENTS -> {
                        val body = FormBody.Builder().add("token", existing.accessToken).build()
                        val req = Request.Builder().url("https://oauth2.googleapis.com/revoke").post(body).build()
                        httpClient.newCall(req).execute().close()
                    }
                    CloudProviderId.DROPBOX -> {
                        val req = Request.Builder()
                            .url("https://api.dropboxapi.com/2/auth/token/revoke")
                            .header("Authorization", "Bearer ${existing.accessToken}")
                            .post("".toRequestBody("application/json".toMediaType()))
                            .build()
                        httpClient.newCall(req).execute().close()
                    }
                    CloudProviderId.PAPERPILOT_CLOUD -> Unit
                }
            }
        }
        Result.success(Unit)
    }

    /**
     * Lists cloud files or Gmail PDF attachments using official provider HTTPS REST APIs
     * with automatic OAuth refresh-token renewal.
     */
    suspend fun listFiles(
        provider: CloudProviderId,
        query: String = "",
        folderPathOrId: String = ""
    ): Result<List<CloudFileItem>> = withContext(Dispatchers.IO) {
        if (provider == CloudProviderId.PAPERPILOT_CLOUD) {
            return@withContext listPaperPilotCloudFiles(query)
        }
        try {
            val items = withValidTokenAndRetry(provider) { accessToken ->
                when (provider) {
                    CloudProviderId.GOOGLE_DRIVE -> listGoogleDriveFiles(accessToken, query, folderPathOrId)
                    CloudProviderId.DROPBOX -> listDropboxFiles(accessToken, query, folderPathOrId)
                    CloudProviderId.GMAIL_ATTACHMENTS -> listGmailPdfAttachments(accessToken, query)
                    CloudProviderId.PAPERPILOT_CLOUD -> emptyList()
                }
            }
            Result.success(items)
        } catch (e: CancellationException) {
            throw e
        } catch (e: CloudAuthExpiredException) {
            Result.failure(e)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Downloads a selected cloud file or Gmail PDF attachment into the cloud cache & workspace safely,
     * streaming progress updates (`0f..1f`) to [onProgress].
     */
    suspend fun downloadFileToWorkspace(
        item: CloudFileItem,
        onProgress: (Float) -> Unit = {}
    ): Result<File> = withContext(Dispatchers.IO) {
        if (item.provider == CloudProviderId.PAPERPILOT_CLOUD) {
            val localFile = File(item.downloadUrl)
            return@withContext if (localFile.exists()) {
                onProgress(1f)
                Result.success(localFile)
            } else {
                Result.failure(IllegalStateException("Cached cloud file is not available locally on this device yet."))
            }
        }
        val cacheDir = cloudCacheDir(context)
        val safeName = item.name.replace(Regex("[^a-zA-Z0-9._\\- ]"), "_").ifBlank { "cloud_document.pdf" }
        val finalName = if (safeName.endsWith(".pdf", ignoreCase = true)) safeName else "$safeName.pdf"
        val cachedCopy = File(cacheDir, "${System.currentTimeMillis()}_$finalName")

        try {
            onProgress(0.05f)
            val bytes: ByteArray = withValidTokenAndRetry(item.provider) { accessToken ->
                when (item.provider) {
                    CloudProviderId.GOOGLE_DRIVE -> {
                        val req = Request.Builder()
                            .url("https://www.googleapis.com/drive/v3/files/${URLEncoder.encode(item.id, "UTF-8")}?alt=media")
                            .header("Authorization", "Bearer $accessToken")
                            .get()
                            .build()
                        executeForBytes(item.provider, req, item.sizeBytes, onProgress)
                    }
                    CloudProviderId.DROPBOX -> {
                        val argJson = JSONObject().put("path", item.id).toString()
                        val req = Request.Builder()
                            .url("https://content.dropboxapi.com/2/files/download")
                            .header("Authorization", "Bearer $accessToken")
                            .header("Dropbox-API-Arg", argJson)
                            .post(ByteArray(0).toRequestBody(null))
                            .build()
                        executeForBytes(item.provider, req, item.sizeBytes, onProgress)
                    }
                    CloudProviderId.GMAIL_ATTACHMENTS -> {
                        val url = "https://gmail.googleapis.com/gmail/v1/users/me/messages/${URLEncoder.encode(item.messageId, "UTF-8")}/attachments/${URLEncoder.encode(item.attachmentId, "UTF-8")}"
                        val req = Request.Builder()
                            .url(url)
                            .header("Authorization", "Bearer $accessToken")
                            .get()
                            .build()
                        onProgress(0.35f)
                        val rawJson = executeForString(item.provider, req)
                        val b64 = JSONObject(rawJson).optString("data", "")
                        if (b64.isBlank()) throw IllegalStateException("Gmail returned an empty attachment payload.")
                        onProgress(0.85f)
                        Base64.decode(b64, Base64.URL_SAFE or Base64.NO_WRAP)
                    }
                    CloudProviderId.PAPERPILOT_CLOUD -> ByteArray(0)
                }
            }

            cachedCopy.writeBytes(bytes)
            val workspaceDest = PdfEngineCore.uniqueOutputFile(
                PdfEngineCore.documentsDir(context),
                finalName.removeSuffix(".pdf")
            )
            cachedCopy.copyTo(workspaceDest, overwrite = true)
            onProgress(1f)
            Result.success(workspaceDest)
        } catch (e: CancellationException) {
            throw e
        } catch (e: CloudAuthExpiredException) {
            cachedCopy.delete()
            Result.failure(e)
        } catch (e: Exception) {
            cachedCopy.delete()
            Result.failure(e)
        }
    }

    /**
     * Uploads or saves a copy of a local processed PDF to Google Drive or Dropbox,
     * targeting [targetFolderIdOrPath] when browsing inside a subfolder and streaming progress via [onProgress].
     */
    suspend fun uploadPdf(
        provider: CloudProviderId,
        localFile: File,
        remoteName: String = localFile.name,
        targetFolderIdOrPath: String = "",
        onProgress: (Float) -> Unit = {}
    ): Result<String> = withContext(Dispatchers.IO) {
        if (!localFile.exists()) return@withContext Result.failure(IllegalArgumentException("Source PDF not found."))
        val safeRemote = remoteName.replace(Regex("[^a-zA-Z0-9._\\- ]"), "_")
            .let { if (it.endsWith(".pdf", true)) it else "$it.pdf" }

        try {
            onProgress(0.05f)
            val message = withValidTokenAndRetry(provider) { accessToken ->
                when (provider) {
                    CloudProviderId.GOOGLE_DRIVE -> {
                        val boundary = "paperpilot_boundary_${System.currentTimeMillis()}"
                        val metaJson = JSONObject()
                            .put("name", safeRemote)
                            .put("mimeType", "application/pdf")
                        if (targetFolderIdOrPath.isNotBlank()) {
                            metaJson.put("parents", JSONArray().put(targetFolderIdOrPath))
                        }
                        val meta = metaJson.toString()
                        val pdfBytes = localFile.readBytes()
                        val multipartBytes = buildByteArray {
                            write("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n$meta\r\n".toByteArray())
                            write("--$boundary\r\nContent-Type: application/pdf\r\n\r\n".toByteArray())
                            write(pdfBytes)
                            write("\r\n--$boundary--\r\n".toByteArray())
                        }
                        val progressBody = ProgressByteArrayRequestBody(
                            bytes = multipartBytes,
                            contentType = "multipart/related; boundary=$boundary".toMediaType(),
                            onProgress = { fraction -> onProgress(0.1f + fraction * 0.85f) }
                        )
                        val req = Request.Builder()
                            .url("https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart")
                            .header("Authorization", "Bearer $accessToken")
                            .post(progressBody)
                            .build()
                        executeForString(provider, req)
                        onProgress(1f)
                        "Uploaded '$safeRemote' to Google Drive."
                    }

                    CloudProviderId.DROPBOX -> {
                        val normalizedFolder = targetFolderIdOrPath.trim().trimEnd('/')
                        val destPath = if (normalizedFolder.isBlank()) {
                            "/PaperPilot/$safeRemote"
                        } else {
                            val prefix = if (normalizedFolder.startsWith("/")) normalizedFolder else "/$normalizedFolder"
                            "$prefix/$safeRemote"
                        }
                        val arg = JSONObject()
                            .put("path", destPath)
                            .put("mode", "add")
                            .put("autorename", true)
                            .toString()
                        val progressBody = ProgressByteArrayRequestBody(
                            bytes = localFile.readBytes(),
                            contentType = "application/octet-stream".toMediaType(),
                            onProgress = { fraction -> onProgress(0.1f + fraction * 0.85f) }
                        )
                        val req = Request.Builder()
                            .url("https://content.dropboxapi.com/2/files/upload")
                            .header("Authorization", "Bearer $accessToken")
                            .header("Dropbox-API-Arg", arg)
                            .post(progressBody)
                            .build()
                        executeForString(provider, req)
                        onProgress(1f)
                        "Uploaded '$safeRemote' to Dropbox ($destPath)."
                    }

                    else -> throw IllegalArgumentException("Upload is not applicable to ${provider.displayName}.")
                }
            }
            Result.success(message)
        } catch (e: CancellationException) {
            throw e
        } catch (e: CloudAuthExpiredException) {
            Result.failure(e)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Creates a new folder inside Google Drive or Dropbox.
     */
    suspend fun createFolder(
        provider: CloudProviderId,
        folderName: String,
        parentFolderIdOrPath: String = ""
    ): Result<String> = withContext(Dispatchers.IO) {
        val cleanName = folderName.trim().replace(Regex("[/\\\\:*?\"<>|]"), "_")
        if (cleanName.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Folder name cannot be empty."))
        }
        try {
            val message = withValidTokenAndRetry(provider) { accessToken ->
                when (provider) {
                    CloudProviderId.GOOGLE_DRIVE -> {
                        val meta = JSONObject()
                            .put("name", cleanName)
                            .put("mimeType", "application/vnd.google-apps.folder")
                        if (parentFolderIdOrPath.isNotBlank()) {
                            meta.put("parents", JSONArray().put(parentFolderIdOrPath))
                        }
                        val req = Request.Builder()
                            .url("https://www.googleapis.com/drive/v3/files")
                            .header("Authorization", "Bearer $accessToken")
                            .post(meta.toString().toRequestBody("application/json; charset=UTF-8".toMediaType()))
                            .build()
                        executeForString(provider, req)
                        "Created folder '$cleanName' in Google Drive."
                    }

                    CloudProviderId.DROPBOX -> {
                        val normalizedParent = parentFolderIdOrPath.trim().trimEnd('/')
                        val targetPath = if (normalizedParent.isBlank()) {
                            "/$cleanName"
                        } else {
                            val prefix = if (normalizedParent.startsWith("/")) normalizedParent else "/$normalizedParent"
                            "$prefix/$cleanName"
                        }
                        val payload = JSONObject()
                            .put("path", targetPath)
                            .put("autorename", true)
                            .toString()
                        val req = Request.Builder()
                            .url("https://api.dropboxapi.com/2/files/create_folder_v2")
                            .header("Authorization", "Bearer $accessToken")
                            .post(payload.toRequestBody("application/json; charset=UTF-8".toMediaType()))
                            .build()
                        executeForString(provider, req)
                        "Created folder '$cleanName' in Dropbox."
                    }

                    else -> throw IllegalArgumentException("Folder creation is not supported for ${provider.displayName}.")
                }
            }
            Result.success(message)
        } catch (e: CancellationException) {
            throw e
        } catch (e: CloudAuthExpiredException) {
            Result.failure(e)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Renames a file or folder in Google Drive or Dropbox.
     */
    suspend fun renameItem(
        provider: CloudProviderId,
        item: CloudFileItem,
        newName: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val trimmed = newName.trim().replace(Regex("[/\\\\:*?\"<>|]"), "_")
        if (trimmed.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("New name cannot be empty."))
        }
        val finalName = if (!item.isFolder && item.name.endsWith(".pdf", true) && !trimmed.endsWith(".pdf", true)) {
            "$trimmed.pdf"
        } else {
            trimmed
        }
        try {
            val message = withValidTokenAndRetry(provider) { accessToken ->
                when (provider) {
                    CloudProviderId.GOOGLE_DRIVE -> {
                        val payload = JSONObject().put("name", finalName).toString()
                        val req = Request.Builder()
                            .url("https://www.googleapis.com/drive/v3/files/${URLEncoder.encode(item.id, "UTF-8")}")
                            .header("Authorization", "Bearer $accessToken")
                            .patch(payload.toRequestBody("application/json; charset=UTF-8".toMediaType()))
                            .build()
                        executeForString(provider, req)
                        "Renamed to '$finalName' in Google Drive."
                    }

                    CloudProviderId.DROPBOX -> {
                        val fromPath = item.id
                        val parentDir = fromPath.substringBeforeLast('/', "")
                        val toPath = if (parentDir.isBlank()) "/$finalName" else "$parentDir/$finalName"
                        val payload = JSONObject()
                            .put("from_path", fromPath)
                            .put("to_path", toPath)
                            .put("autorename", true)
                            .toString()
                        val req = Request.Builder()
                            .url("https://api.dropboxapi.com/2/files/move_v2")
                            .header("Authorization", "Bearer $accessToken")
                            .post(payload.toRequestBody("application/json; charset=UTF-8".toMediaType()))
                            .build()
                        executeForString(provider, req)
                        "Renamed to '$finalName' in Dropbox."
                    }

                    else -> throw IllegalArgumentException("Rename is not supported for ${provider.displayName}.")
                }
            }
            Result.success(message)
        } catch (e: CancellationException) {
            throw e
        } catch (e: CloudAuthExpiredException) {
            Result.failure(e)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Permanently deletes a file or folder in Google Drive or Dropbox (UI requires explicit user confirmation).
     */
    suspend fun deleteItem(
        provider: CloudProviderId,
        item: CloudFileItem
    ): Result<String> = withContext(Dispatchers.IO) {
        try {
            val message = withValidTokenAndRetry(provider) { accessToken ->
                when (provider) {
                    CloudProviderId.GOOGLE_DRIVE -> {
                        val req = Request.Builder()
                            .url("https://www.googleapis.com/drive/v3/files/${URLEncoder.encode(item.id, "UTF-8")}")
                            .header("Authorization", "Bearer $accessToken")
                            .delete()
                            .build()
                        executeForString(provider, req)
                        "Deleted '${item.name}' from Google Drive."
                    }

                    CloudProviderId.DROPBOX -> {
                        val payload = JSONObject().put("path", item.id).toString()
                        val req = Request.Builder()
                            .url("https://api.dropboxapi.com/2/files/delete_v2")
                            .header("Authorization", "Bearer $accessToken")
                            .post(payload.toRequestBody("application/json; charset=UTF-8".toMediaType()))
                            .build()
                        executeForString(provider, req)
                        "Deleted '${item.name}' from Dropbox."
                    }

                    else -> throw IllegalArgumentException("Deletion is not supported for ${provider.displayName}.")
                }
            }
            Result.success(message)
        } catch (e: CancellationException) {
            throw e
        } catch (e: CloudAuthExpiredException) {
            Result.failure(e)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun listGoogleDriveFiles(accessToken: String, query: String, folderId: String): List<CloudFileItem> {
        val clauses = mutableListOf("trashed=false")
        if (folderId.isNotBlank()) {
            val safeParent = folderId.replace("'", "")
            clauses += "'$safeParent' in parents"
        } else if (query.isBlank()) {
            clauses += "'root' in parents"
        }
        if (query.isNotBlank()) {
            val safeQ = query.replace("'", "")
            clauses += "name contains '$safeQ' and (mimeType='application/pdf' or mimeType='application/vnd.google-apps.folder')"
        } else {
            clauses += "(mimeType='application/pdf' or mimeType='application/vnd.google-apps.folder')"
        }
        val qParam = URLEncoder.encode(clauses.joinToString(" and "), "UTF-8")
        val fields = URLEncoder.encode("files(id,name,mimeType,size,modifiedTime)", "UTF-8")
        val url = "https://www.googleapis.com/drive/v3/files?q=$qParam&fields=$fields&pageSize=50&orderBy=folder,modifiedTime desc"
        val req = Request.Builder().url(url).header("Authorization", "Bearer $accessToken").get().build()
        val raw = executeForString(CloudProviderId.GOOGLE_DRIVE, req)
        return parseGoogleDriveListJson(raw)
    }

    private fun listDropboxFiles(accessToken: String, query: String, folderPath: String): List<CloudFileItem> {
        if (query.isNotBlank()) {
            val searchResult = runCatching {
                val options = JSONObject().put("max_results", 50)
                if (folderPath.isNotBlank()) options.put("path", folderPath)
                val searchPayload = JSONObject()
                    .put("query", query.trim())
                    .put("options", options)
                    .toString()
                val searchReq = Request.Builder()
                    .url("https://api.dropboxapi.com/2/files/search_v2")
                    .header("Authorization", "Bearer $accessToken")
                    .post(searchPayload.toRequestBody("application/json".toMediaType()))
                    .build()
                parseDropboxSearchJson(executeForString(CloudProviderId.DROPBOX, searchReq))
            }.getOrNull()
            if (searchResult != null) return searchResult
        }

        val payload = JSONObject().put("path", folderPath).put("limit", 50).toString()
        val req = Request.Builder()
            .url("https://api.dropboxapi.com/2/files/list_folder")
            .header("Authorization", "Bearer $accessToken")
            .post(payload.toRequestBody("application/json".toMediaType()))
            .build()
        val raw = executeForString(CloudProviderId.DROPBOX, req)
        val parsed = parseDropboxListJson(raw)
        return if (query.isBlank()) parsed else parsed.filter { it.name.contains(query, ignoreCase = true) }
    }

    private fun listGmailPdfAttachments(accessToken: String, query: String): List<CloudFileItem> {
        val gmailQ = buildString {
            append("has:attachment filename:pdf")
            if (query.isNotBlank()) append(" ").append(query.trim())
        }
        val listUrl = "https://gmail.googleapis.com/gmail/v1/users/me/messages?maxResults=20&q=${URLEncoder.encode(gmailQ, "UTF-8")}"
        val listReq = Request.Builder().url(listUrl).header("Authorization", "Bearer $accessToken").get().build()
        val listJson = JSONObject(executeForString(CloudProviderId.GMAIL_ATTACHMENTS, listReq))
        val messages = listJson.optJSONArray("messages") ?: return emptyList()
        val results = mutableListOf<CloudFileItem>()
        for (i in 0 until messages.length().coerceAtMost(15)) {
            val msgId = messages.optJSONObject(i)?.optString("id").orEmpty()
            if (msgId.isBlank()) continue
            val detailUrl = "https://gmail.googleapis.com/gmail/v1/users/me/messages/$msgId?format=full"
            val detailReq = Request.Builder().url(detailUrl).header("Authorization", "Bearer $accessToken").get().build()
            val detailRaw = executeForString(CloudProviderId.GMAIL_ATTACHMENTS, detailReq)
            results += parseGmailMessageAttachments(detailRaw)
        }
        return results
    }

    private suspend fun listPaperPilotCloudFiles(query: String): Result<List<CloudFileItem>> {
        val results = mutableListOf<CloudFileItem>()
        // 1. Local cloud cache files
        cloudCacheDir(context).listFiles()
            ?.filter { it.isFile && it.extension.equals("pdf", true) }
            ?.sortedByDescending { it.lastModified() }
            ?.forEach { f ->
                if (query.isBlank() || f.name.contains(query, true)) {
                    results += CloudFileItem(
                        id = f.absolutePath,
                        provider = CloudProviderId.PAPERPILOT_CLOUD,
                        name = f.name,
                        sizeBytes = f.length(),
                        modifiedLabel = "Cached locally",
                        downloadUrl = f.absolutePath
                    )
                }
            }
        // 2. Authenticated Firestore /shared_documents metadata
        val uid = runCatching { FirebaseAuth.getInstance().currentUser?.uid }.getOrNull()
        if (!uid.isNullOrBlank()) {
            runCatching {
                val db = FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id))
                val snap = db.collection("shared_documents")
                    .whereArrayContains("memberUids", uid)
                    .get()
                    .await()
                snap.documents.forEach { doc ->
                    val title = doc.getString("title").orEmpty()
                    if (title.isNotBlank() && (query.isBlank() || title.contains(query, true))) {
                        results += CloudFileItem(
                            id = doc.id,
                            provider = CloudProviderId.PAPERPILOT_CLOUD,
                            name = if (title.endsWith(".pdf", true)) title else "$title.pdf",
                            modifiedLabel = "PaperPilot Cloud (${doc.getString("reviewStatus") ?: "OPEN"})",
                            emailSnippet = doc.getString("summaryExcerpt").orEmpty()
                        )
                    }
                }
            }
        }
        return Result.success(results)
    }

    private fun executeForString(provider: CloudProviderId, request: Request): String {
        httpClient.newCall(request).execute().use { resp ->
            if (resp.code == 401 || resp.code == 403) {
                throw CloudAuthExpiredException(
                    provider,
                    "${provider.displayName} access was revoked or expired (HTTP ${resp.code}). Please reconnect."
                )
            }
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("${provider.displayName} request failed (HTTP ${resp.code}).")
            }
            return body
        }
    }

    private fun executeForBytes(
        provider: CloudProviderId,
        request: Request,
        expectedBytes: Long = 0L,
        onProgress: (Float) -> Unit = {}
    ): ByteArray {
        httpClient.newCall(request).execute().use { resp ->
            if (resp.code == 401 || resp.code == 403) {
                throw CloudAuthExpiredException(
                    provider,
                    "${provider.displayName} access was revoked or expired (HTTP ${resp.code}). Please reconnect."
                )
            }
            if (!resp.isSuccessful) {
                throw IllegalStateException("${provider.displayName} download failed (HTTP ${resp.code}).")
            }
            val body = resp.body ?: return ByteArray(0)
            val totalBytes = body.contentLength().takeIf { it > 0L } ?: expectedBytes
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            var downloaded = 0L
            body.byteStream().use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    out.write(buffer, 0, read)
                    downloaded += read
                    if (totalBytes > 0L) {
                        val fraction = (downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                        onProgress(0.1f + fraction * 0.85f)
                    }
                }
            }
            onProgress(0.95f)
            return out.toByteArray()
        }
    }

    private class ProgressByteArrayRequestBody(
        private val bytes: ByteArray,
        private val contentType: MediaType,
        private val onProgress: (Float) -> Unit
    ) : RequestBody() {
        override fun contentType(): MediaType = contentType
        override fun contentLength(): Long = bytes.size.toLong()
        override fun writeTo(sink: BufferedSink) {
            val total = bytes.size.coerceAtLeast(1)
            val chunkSize = 16 * 1024
            var offset = 0
            while (offset < bytes.size) {
                val len = minOf(chunkSize, bytes.size - offset)
                sink.write(bytes, offset, len)
                offset += len
                onProgress((offset.toFloat() / total.toFloat()).coerceIn(0f, 1f))
            }
            sink.flush()
        }
    }

    companion object {
        internal fun defaultClientIdFor(provider: CloudProviderId): String = when (provider) {
            CloudProviderId.GOOGLE_DRIVE -> BuildConfig.GOOGLE_DRIVE_CLIENT_ID
            CloudProviderId.GMAIL_ATTACHMENTS -> BuildConfig.GMAIL_CLIENT_ID.ifBlank { BuildConfig.GOOGLE_DRIVE_CLIENT_ID }
            CloudProviderId.DROPBOX -> BuildConfig.DROPBOX_APP_KEY
            CloudProviderId.PAPERPILOT_CLOUD -> ""
        }

        fun cloudCacheDir(context: Context): File =
            File(context.cacheDir, "paperpilot_cloud_cache").apply { mkdirs() }

        fun getCloudCacheBytes(context: Context): Long {
            val cloudDir = cloudCacheDir(context)
            val tempDir = PdfEngineCore.tempWorkDir(context)
            val sharedCache = File(context.cacheDir, "shared")
            return dirBytes(cloudDir) + dirBytes(tempDir) + dirBytes(sharedCache)
        }

        /**
         * Safely clears ONLY temporary cloud/processing cache files.
         * Never touches user workspace PDFs (`filesDir/paperpilot_documents`) or external files.
         */
        fun clearCloudAndTempCache(context: Context): Long {
            val freed = getCloudCacheBytes(context)
            cloudCacheDir(context).listFiles()?.forEach { it.deleteRecursively() }
            PdfEngineCore.clearTempFiles(context)
            File(context.cacheDir, "shared").listFiles()?.forEach { it.deleteRecursively() }
            return freed
        }

        private fun dirBytes(dir: File): Long {
            if (!dir.exists()) return 0L
            return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        }

        internal fun parseGoogleDriveListJson(rawJson: String): List<CloudFileItem> {
            val files = JSONObject(rawJson).optJSONArray("files") ?: return emptyList()
            val out = mutableListOf<CloudFileItem>()
            for (i in 0 until files.length()) {
                val obj = files.optJSONObject(i) ?: continue
                val mime = obj.optString("mimeType", "")
                val isFolder = mime == "application/vnd.google-apps.folder"
                out += CloudFileItem(
                    id = obj.optString("id"),
                    provider = CloudProviderId.GOOGLE_DRIVE,
                    name = obj.optString("name", "Untitled"),
                    mimeType = mime,
                    sizeBytes = obj.optString("size", "0").toLongOrNull() ?: 0L,
                    modifiedLabel = obj.optString("modifiedTime", "").take(10),
                    isFolder = isFolder
                )
            }
            return out
        }

        internal fun parseDropboxListJson(rawJson: String): List<CloudFileItem> {
            val entries = JSONObject(rawJson).optJSONArray("entries") ?: return emptyList()
            val out = mutableListOf<CloudFileItem>()
            for (i in 0 until entries.length()) {
                val obj = entries.optJSONObject(i) ?: continue
                val tag = obj.optString(".tag", "")
                val isFolder = tag == "folder"
                val name = obj.optString("name", "Untitled")
                if (!isFolder && !name.endsWith(".pdf", true)) continue
                out += CloudFileItem(
                    id = obj.optString("path_lower", obj.optString("id", "")),
                    provider = CloudProviderId.DROPBOX,
                    name = name,
                    sizeBytes = obj.optLong("size", 0L),
                    modifiedLabel = obj.optString("client_modified", "").take(10),
                    isFolder = isFolder
                )
            }
            return out
        }

        internal fun parseDropboxSearchJson(rawJson: String): List<CloudFileItem> {
            val matches = JSONObject(rawJson).optJSONArray("matches") ?: return emptyList()
            val out = mutableListOf<CloudFileItem>()
            for (i in 0 until matches.length()) {
                val metaWrapper = matches.optJSONObject(i)?.optJSONObject("metadata") ?: continue
                val obj = metaWrapper.optJSONObject("metadata") ?: metaWrapper
                val tag = obj.optString(".tag", "")
                val isFolder = tag == "folder"
                val name = obj.optString("name", "Untitled")
                if (!isFolder && !name.endsWith(".pdf", true)) continue
                out += CloudFileItem(
                    id = obj.optString("path_lower", obj.optString("id", "")),
                    provider = CloudProviderId.DROPBOX,
                    name = name,
                    sizeBytes = obj.optLong("size", 0L),
                    modifiedLabel = obj.optString("client_modified", "").take(10),
                    isFolder = isFolder
                )
            }
            return out
        }

        internal fun parseGmailMessageAttachments(rawJson: String): List<CloudFileItem> {
            val root = JSONObject(rawJson)
            val msgId = root.optString("id", "")
            val snippet = root.optString("snippet", "")
            val payload = root.optJSONObject("payload") ?: return emptyList()
            val headers = payload.optJSONArray("headers") ?: JSONArray()
            var sender = ""
            var subject = ""
            var dateStr = ""
            for (i in 0 until headers.length()) {
                val h = headers.optJSONObject(i) ?: continue
                when (h.optString("name").lowercase()) {
                    "from" -> sender = h.optString("value")
                    "subject" -> subject = h.optString("value")
                    "date" -> dateStr = h.optString("value").take(16)
                }
            }
            val found = mutableListOf<CloudFileItem>()
            fun collectParts(partObj: JSONObject) {
                val filename = partObj.optString("filename", "")
                val body = partObj.optJSONObject("body")
                val attId = body?.optString("attachmentId", "").orEmpty()
                val mime = partObj.optString("mimeType", "")
                if (filename.isNotBlank() && attId.isNotBlank() &&
                    (filename.endsWith(".pdf", true) || mime.equals("application/pdf", true))
                ) {
                    found += CloudFileItem(
                        id = "${msgId}_$attId",
                        provider = CloudProviderId.GMAIL_ATTACHMENTS,
                        name = filename,
                        mimeType = "application/pdf",
                        sizeBytes = body?.optLong("size", 0L) ?: 0L,
                        modifiedLabel = dateStr,
                        senderEmail = sender,
                        emailSubject = subject,
                        emailSnippet = snippet,
                        messageId = msgId,
                        attachmentId = attId
                    )
                }
                val subParts = partObj.optJSONArray("parts")
                if (subParts != null) {
                    for (j in 0 until subParts.length()) {
                        subParts.optJSONObject(j)?.let { collectParts(it) }
                    }
                }
            }
            collectParts(payload)
            return found
        }

        private fun randomUrlSafeString(byteCount: Int): String {
            val bytes = ByteArray(byteCount)
            SecureRandom().nextBytes(bytes)
            return Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        }

        private fun sha256Base64Url(input: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.US_ASCII))
            return Base64.encodeToString(digest, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        }

        private inline fun buildByteArray(block: java.io.ByteArrayOutputStream.() -> Unit): ByteArray {
            val out = java.io.ByteArrayOutputStream()
            out.block()
            return out.toByteArray()
        }
    }
}
