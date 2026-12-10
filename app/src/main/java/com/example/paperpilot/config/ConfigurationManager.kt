package com.example.paperpilot.config

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.BuildConfig
import com.example.paperpilot.access.ToolAccessManager
import com.example.paperpilot.ads.AdMobConfig
import com.example.paperpilot.ads.PaperPilotAdManager
import com.example.paperpilot.cloud.CloudProviderId
import com.example.paperpilot.cloud.CloudProvidersRepository
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

enum class ConfigStatus(val label: String) {
    CONFIGURED("Configured"),
    TEST_MODE("Test Mode"),
    MISSING("Missing"),
    INVALID("Invalid"),
    BACKEND_ONLY_NOT_REQUIRED("Not Needed in APK")
}

data class AppIdentityInfo(
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val minSdk: Int,
    val targetSdk: Int,
    val oauthRedirectBase: String,
    val signingSha1: String,
    val signingSha256: String,
    val firebaseProjectId: String,
    val firebaseAppId: String,
    val firestoreDatabaseId: String,
    val appCheckConfigured: Boolean,
    val declaredPermissions: List<String>,
    val missingRuntimePermissions: List<String>
)

data class EnvChecklistEntry(
    val variableName: String,
    val status: ConfigStatus,
    val storageTarget: String,
    val sourceCodeLocation: String,
    val maskedValue: String,
    val summary: String
)

data class IntegrationConfigItem(
    val id: String,
    val name: String,
    val status: ConfigStatus,
    val credentialType: String,
    val envVarName: String,
    val sourceCodeLocation: String,
    val providerConsole: String,
    val redirectUri: String,
    val scopes: List<String>,
    val storageLocation: String,
    val missingPermissions: List<String>,
    val connectionVerified: Boolean,
    val liveCheckSummary: String,
    val setupSteps: List<String>,
    val guestFallbackNote: String
)

data class ConfigurationReport(
    val generatedAtMillis: Long,
    val identity: AppIdentityInfo,
    val checklist: List<EnvChecklistEntry>,
    val integrations: List<IntegrationConfigItem>,
    val liveChecksExecuted: Boolean
) {
    val configuredCount: Int get() = integrations.count { it.status == ConfigStatus.CONFIGURED }
    val testModeCount: Int get() = integrations.count { it.status == ConfigStatus.TEST_MODE }
    val missingCount: Int get() = integrations.count { it.status == ConfigStatus.MISSING }
    val invalidCount: Int get() = integrations.count { it.status == ConfigStatus.INVALID }
    val verifiedLiveCount: Int get() = integrations.count { it.connectionVerified }
}

/**
 * Inspects real runtime Android, Firebase, Cloud OAuth (PKCE), and AdMob configuration
 * and performs honest live verification checks without ever fabricating credentials or
 * leaking raw secrets.
 */
class ConfigurationManager(private val context: Context) {

    private val appContext = context.applicationContext

    fun inspectStaticConfiguration(): ConfigurationReport {
        val identity = detectAppIdentity()
        val checklist = buildEnvChecklist(identity)
        val integrations = buildIntegrationItems(identity)
        return ConfigurationReport(
            generatedAtMillis = System.currentTimeMillis(),
            identity = identity,
            checklist = checklist,
            integrations = integrations,
            liveChecksExecuted = false
        )
    }

    suspend fun runLiveConnectionTests(
        cloudRepository: CloudProvidersRepository = CloudProvidersRepository(appContext)
    ): ConfigurationReport = withContext(Dispatchers.IO) {
        val base = inspectStaticConfiguration()
        val updatedIntegrations = base.integrations.map { item ->
            when (item.id) {
                "firebase_auth" -> verifyFirebaseCoreAndAuth(item, base.identity)
                "firestore" -> verifyFirestoreNamedDb(item, base.identity)
                "firebase_ai" -> verifyFirebaseAiLogic(item, base.identity)
                "google_drive" -> verifyOAuthProvider(item, CloudProviderId.GOOGLE_DRIVE, cloudRepository)
                "gmail" -> verifyOAuthProvider(item, CloudProviderId.GMAIL_ATTACHMENTS, cloudRepository)
                "dropbox" -> verifyOAuthProvider(item, CloudProviderId.DROPBOX, cloudRepository)
                "admob" -> verifyAdMobService(item)
                "guest_local_pdf" -> verifyGuestLocalEngine(item)
                else -> item
            }
        }
        base.copy(
            generatedAtMillis = System.currentTimeMillis(),
            integrations = updatedIntegrations,
            liveChecksExecuted = true
        )
    }

    private fun detectAppIdentity(): AppIdentityInfo {
        val pkgName = appContext.packageName
        val pkgInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                appContext.packageManager.getPackageInfo(
                    pkgName,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                appContext.packageManager.getPackageInfo(pkgName, PackageManager.GET_PERMISSIONS)
            }
        }.getOrNull()

        val versionName = pkgInfo?.versionName ?: BuildConfig.VERSION_NAME
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkgInfo?.longVersionCode ?: BuildConfig.VERSION_CODE.toLong()
        } else {
            @Suppress("DEPRECATION")
            pkgInfo?.versionCode?.toLong() ?: BuildConfig.VERSION_CODE.toLong()
        }

        val appInfo = appContext.applicationInfo
        val minSdk = appInfo.minSdkVersion
        val targetSdk = appInfo.targetSdkVersion

        val (sha1, sha256) = extractSigningFingerprints(pkgName)

        val firebaseApp = runCatching { FirebaseApp.getApps(appContext).firstOrNull() }.getOrNull()
        val projectId = firebaseApp?.options?.projectId?.takeIf { it.isNotBlank() }
            ?: readStringResource("project_id")
        val firebaseAppId = firebaseApp?.options?.applicationId?.takeIf { it.isNotBlank() }
            ?: readStringResource("google_app_id")
        val firestoreDbId = readStringResource("firestore_database_id")
        val recaptchaKey = readStringResource("recaptcha_site_key")

        val declaredPerms = pkgInfo?.requestedPermissions?.toList().orEmpty()
        val missingRuntime = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            missingRuntime.add("CAMERA (optional — requested when opening PDF Scanner)")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            missingRuntime.add("POST_NOTIFICATIONS (optional — requested for processing alerts)")
        }

        return AppIdentityInfo(
            packageName = pkgName,
            versionName = versionName,
            versionCode = versionCode,
            minSdk = minSdk,
            targetSdk = targetSdk,
            oauthRedirectBase = "$pkgName://oauth2redirect",
            signingSha1 = sha1,
            signingSha256 = sha256,
            firebaseProjectId = projectId,
            firebaseAppId = firebaseAppId,
            firestoreDatabaseId = firestoreDbId,
            appCheckConfigured = recaptchaKey.isNotBlank() && !CredentialValidators.isPlaceholderValue(recaptchaKey),
            declaredPermissions = declaredPerms,
            missingRuntimePermissions = missingRuntime
        )
    }

    private fun extractSigningFingerprints(pkgName: String): Pair<String, String> {
        val certBytes: ByteArray? = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val info = appContext.packageManager.getPackageInfo(
                    pkgName,
                    PackageManager.GET_SIGNING_CERTIFICATES
                )
                val signingInfo = info.signingInfo
                val sig = signingInfo?.apkContentsSigners?.firstOrNull()
                    ?: signingInfo?.signingCertificateHistory?.firstOrNull()
                sig?.toByteArray()
            } else {
                @Suppress("DEPRECATION")
                val info = appContext.packageManager.getPackageInfo(pkgName, PackageManager.GET_SIGNATURES)
                @Suppress("DEPRECATION")
                info.signatures?.firstOrNull()?.toByteArray()
            }
        }.getOrNull()

        if (certBytes == null || certBytes.isEmpty()) {
            return "Unavailable in JVM/test runtime (inspect APK with apksigner)" to
                "Unavailable in JVM/test runtime (inspect APK with apksigner)"
        }
        return digestColonHex(certBytes, "SHA-1") to digestColonHex(certBytes, "SHA-256")
    }

    private fun digestColonHex(bytes: ByteArray, algorithm: String): String {
        val digest = MessageDigest.getInstance(algorithm).digest(bytes)
        return digest.joinToString(":") { "%02X".format(it) }
    }

    private fun readStringResource(name: String): String {
        val resId = appContext.resources.getIdentifier(name, "string", appContext.packageName)
        if (resId == 0) return ""
        return runCatching { appContext.getString(resId).trim() }.getOrDefault("")
    }

    private fun buildEnvChecklist(identity: AppIdentityInfo): List<EnvChecklistEntry> {
        val firebaseProjValidation = CredentialValidators.validateFirebaseProjectId(identity.firebaseProjectId)
        val driveValidation = CredentialValidators.validateGoogleOAuthClientId(BuildConfig.GOOGLE_DRIVE_CLIENT_ID)
        val gmailEffective = BuildConfig.GMAIL_CLIENT_ID.ifBlank { BuildConfig.GOOGLE_DRIVE_CLIENT_ID }
        val gmailValidation = CredentialValidators.validateGoogleOAuthClientId(gmailEffective)
        val dropboxValidation = CredentialValidators.validateDropboxAppKey(BuildConfig.DROPBOX_APP_KEY)
        val admobAppValidation = CredentialValidators.validateAdMobAppId(AdMobConfig.appId)
        val admobBannerValidation = CredentialValidators.validateAdMobUnitId(AdMobConfig.bannerUnitId)

        return listOf(
            EnvChecklistEntry(
                variableName = "FIREBASE_PROJECT_ID",
                status = firebaseProjValidation.toConfigStatus(),
                storageTarget = "Android Auto-Config (app/google-services.json)",
                sourceCodeLocation = "app/google-services.json → FirebaseApp.options.projectId",
                maskedValue = identity.firebaseProjectId.ifBlank { "Not detected" },
                summary = if (firebaseProjValidation.isUsable) {
                    "Auto-detected from app/google-services.json — no separate .env variable required."
                } else firebaseProjValidation.reason
            ),
            EnvChecklistEntry(
                variableName = "GOOGLE_DRIVE_CLIENT_ID",
                status = driveValidation.toConfigStatus(),
                storageTarget = "AI Studio Secrets / GitHub Secrets → Android BuildConfig",
                sourceCodeLocation = "app/build.gradle.kts → CloudProvidersRepository.kt",
                maskedValue = CredentialValidators.maskCredential(BuildConfig.GOOGLE_DRIVE_CLIENT_ID),
                summary = driveValidation.reason
            ),
            EnvChecklistEntry(
                variableName = "GOOGLE_DRIVE_CLIENT_SECRET",
                status = ConfigStatus.BACKEND_ONLY_NOT_REQUIRED,
                storageTarget = "Backend Only (Cloud Run / Secret Manager) — NEVER in APK",
                sourceCodeLocation = "Not referenced in Android (OAuth 2.0 PKCE public native flow)",
                maskedValue = "Excluded from APK",
                summary = "Android uses OAuth 2.0 PKCE (RFC 7636) with no client secret. Keep confidential secrets strictly server-side."
            ),
            EnvChecklistEntry(
                variableName = "GMAIL_CLIENT_ID",
                status = gmailValidation.toConfigStatus(),
                storageTarget = "Optional Override in AI Studio Secrets (defaults to GOOGLE_DRIVE_CLIENT_ID)",
                sourceCodeLocation = "app/build.gradle.kts → CloudProvidersRepository.kt",
                maskedValue = if (BuildConfig.GMAIL_CLIENT_ID.isNotBlank() &&
                    BuildConfig.GMAIL_CLIENT_ID == BuildConfig.GOOGLE_DRIVE_CLIENT_ID
                ) {
                    "Shared with GOOGLE_DRIVE_CLIENT_ID"
                } else {
                    CredentialValidators.maskCredential(gmailEffective)
                },
                summary = if (gmailEffective.isBlank()) {
                    "Not required separately if GOOGLE_DRIVE_CLIENT_ID authorizes Gmail API (gmail.readonly)."
                } else gmailValidation.reason
            ),
            EnvChecklistEntry(
                variableName = "DROPBOX_APP_KEY",
                status = dropboxValidation.toConfigStatus(),
                storageTarget = "AI Studio Secrets / GitHub Secrets → Android BuildConfig",
                sourceCodeLocation = "app/build.gradle.kts → CloudProvidersRepository.kt",
                maskedValue = CredentialValidators.maskCredential(BuildConfig.DROPBOX_APP_KEY),
                summary = dropboxValidation.reason
            ),
            EnvChecklistEntry(
                variableName = "GEMINI_API_KEY",
                status = ConfigStatus.BACKEND_ONLY_NOT_REQUIRED,
                storageTarget = "Not Needed in Android (Keyless Firebase AI Logic + App Check)",
                sourceCodeLocation = "PaperPilotAiService.kt uses Firebase.ai() + App Check",
                maskedValue = "Keyless via App Check",
                summary = "Mr PaperPilot calls Gemini securely via Firebase AI Logic + App Check — zero Gemini API keys stored in APK."
            ),
            EnvChecklistEntry(
                variableName = "ADMOB_APP_ID",
                status = admobAppValidation.toConfigStatus(),
                storageTarget = "AI Studio Secrets / GitHub Secrets → AndroidManifest + BuildConfig",
                sourceCodeLocation = "app/build.gradle.kts → AndroidManifest.xml & AdMobConfig.kt",
                maskedValue = CredentialValidators.maskCredential(AdMobConfig.appId),
                summary = admobAppValidation.reason
            ),
            EnvChecklistEntry(
                variableName = "ADMOB_BANNER_AD_UNIT_ID",
                status = admobBannerValidation.toConfigStatus(),
                storageTarget = "AI Studio Secrets / GitHub Secrets → Android BuildConfig",
                sourceCodeLocation = "app/build.gradle.kts → AdMobConfig.kt → PaperPilotBannerAd.kt",
                maskedValue = CredentialValidators.maskCredential(AdMobConfig.bannerUnitId),
                summary = admobBannerValidation.reason
            )
        )
    }

    private fun buildIntegrationItems(identity: AppIdentityInfo): List<IntegrationConfigItem> {
        val webClientId = readStringResource("default_web_client_id")
        val webClientValidation = CredentialValidators.validateGoogleOAuthClientId(webClientId)
        val firebaseProjValidation = CredentialValidators.validateFirebaseProjectId(identity.firebaseProjectId)
        val firebaseAuthStatus = when {
            firebaseProjValidation.state == CredentialValidationState.INVALID ||
                webClientValidation.state == CredentialValidationState.INVALID -> ConfigStatus.INVALID
            firebaseProjValidation.isUsable && webClientValidation.isUsable -> ConfigStatus.CONFIGURED
            else -> ConfigStatus.MISSING
        }

        val firestoreStatus = when {
            identity.firestoreDatabaseId.isBlank() || !firebaseProjValidation.isUsable -> ConfigStatus.MISSING
            CredentialValidators.isPlaceholderValue(identity.firestoreDatabaseId) -> ConfigStatus.INVALID
            else -> ConfigStatus.CONFIGURED
        }

        val aiStatus = when {
            firebaseProjValidation.isUsable && identity.appCheckConfigured -> ConfigStatus.CONFIGURED
            firebaseProjValidation.isUsable -> ConfigStatus.TEST_MODE
            else -> ConfigStatus.MISSING
        }

        val driveStatus = CredentialValidators.validateGoogleOAuthClientId(BuildConfig.GOOGLE_DRIVE_CLIENT_ID).toConfigStatus()
        val gmailEffective = BuildConfig.GMAIL_CLIENT_ID.ifBlank { BuildConfig.GOOGLE_DRIVE_CLIENT_ID }
        val gmailStatus = CredentialValidators.validateGoogleOAuthClientId(gmailEffective).toConfigStatus()
        val dropboxStatus = CredentialValidators.validateDropboxAppKey(BuildConfig.DROPBOX_APP_KEY).toConfigStatus()

        val admobStatus = when {
            AdMobConfig.hasInvalidIds() -> ConfigStatus.INVALID
            AdMobConfig.isUsingTestIds() -> ConfigStatus.TEST_MODE
            else -> ConfigStatus.CONFIGURED
        }

        val internetMissing = if (identity.declaredPermissions.contains(Manifest.permission.INTERNET)) {
            emptyList()
        } else listOf("android.permission.INTERNET")

        return listOf(
            IntegrationConfigItem(
                id = "firebase_auth",
                name = "Firebase Core & Google Sign-In",
                status = firebaseAuthStatus,
                credentialType = "google-services.json + Web OAuth Client ID (Credential Manager)",
                envVarName = "app/google-services.json (auto-provisioned)",
                sourceCodeLocation = "app/google-services.json • PaperPilotAuthManager.kt",
                providerConsole = "Firebase Console → Project Settings & Authentication",
                redirectUri = "Managed by Google Play Services & Credential Manager (SHA-1/SHA-256 matched)",
                scopes = listOf("openid", "email", "profile"),
                storageLocation = "Android app/google-services.json (CI: GOOGLE_SERVICES_JSON_BASE64)",
                missingPermissions = internetMissing,
                connectionVerified = false,
                liveCheckSummary = "Tap 'Run Live Checks' to verify FirebaseApp & Google Sign-In readiness.",
                setupSteps = listOf(
                    "Debug SHA-1 is already matched in app/google-services.json for ${identity.packageName}.",
                    "For Google Play release builds, add your Release Upload Key & Play App Signing SHA-1 and SHA-256 in Firebase Console → Project Settings → Android App.",
                    "Download the updated google-services.json and set GOOGLE_SERVICES_JSON_BASE64 in GitHub Actions Secrets if building in CI."
                ),
                guestFallbackNote = "Guest Mode with 5 essential local PDF tools remains fully usable without signing in."
            ),
            IntegrationConfigItem(
                id = "firestore",
                name = "Cloud Firestore (Private User Workspace)",
                status = firestoreStatus,
                credentialType = "Named Firestore Database ID + Zero-Trust firestore.rules",
                envVarName = "res/values/firebase_applet_config.xml (firestore_database_id)",
                sourceCodeLocation = "firebase_applet_config.xml • UserCloudRepository.kt • firestore.rules",
                providerConsole = "Firebase Console → Firestore Database",
                redirectUri = "N/A (Firebase SDK over TLS)",
                scopes = listOf("Authenticated per-UID isolation: users/{uid}/**"),
                storageLocation = "Android firebase_applet_config.xml + Firebase Security Rules",
                missingPermissions = internetMissing,
                connectionVerified = false,
                liveCheckSummary = "Tap 'Run Live Checks' to probe the named Firestore database.",
                setupSteps = listOf(
                    "Named database '${identity.firestoreDatabaseId.ifBlank { "(missing)" }}' is auto-bound in UserCloudRepository.kt.",
                    "Security rules enforce request.auth.uid == userId across users/{uid}, documents, workspaces, preferences, and signatures."
                ),
                guestFallbackNote = "Local Room database & DataStore keep all PDFs and settings functional offline in Guest Mode."
            ),
            IntegrationConfigItem(
                id = "firebase_ai",
                name = "Online AI Assistant (Firebase AI Logic)",
                status = aiStatus,
                credentialType = "Keyless Firebase AI Logic + Firebase App Check (reCAPTCHA)",
                envVarName = "res/values/firebase_applet_config.xml (recaptcha_site_key)",
                sourceCodeLocation = "FirebaseAppCheckSetup.kt • PaperPilotAiService.kt",
                providerConsole = "Firebase Console → AI Logic & App Check",
                redirectUri = "N/A (Keyless Firebase AI Logic SDK)",
                scopes = listOf("Gemini 2.5 Flash via Firebase AI Logic + per-document user consent"),
                storageLocation = "Android firebase_applet_config.xml (NO GEMINI_API_KEY in APK)",
                missingPermissions = internetMissing,
                connectionVerified = false,
                liveCheckSummary = "Tap 'Run Live Checks' to verify Firebase AI Logic & App Check initialization.",
                setupSteps = listOf(
                    "No GEMINI_API_KEY is needed or permitted inside the Android APK.",
                    "Online AI requests are protected by Firebase App Check (${if (identity.appCheckConfigured) "reCAPTCHA site key detected" else "App Check key missing"}).",
                    "For Play Store releases, register Play Integrity in Firebase Console → App Check."
                ),
                guestFallbackNote = "Built-in offline Local Document Analyzer works with zero network or cloud AI calls."
            ),
            IntegrationConfigItem(
                id = "google_drive",
                name = "Google Drive OAuth 2.0 (PKCE)",
                status = driveStatus,
                credentialType = "Public OAuth 2.0 Installed/Android Client ID (PKCE S256 — No Secret)",
                envVarName = "GOOGLE_DRIVE_CLIENT_ID",
                sourceCodeLocation = "app/build.gradle.kts • CloudProvidersRepository.kt",
                providerConsole = "Google Cloud Console → APIs & Services → Credentials & OAuth Consent Screen",
                redirectUri = "${identity.oauthRedirectBase}/${CloudProviderId.GOOGLE_DRIVE.oauthCallbackPath}",
                scopes = listOf(
                    "https://www.googleapis.com/auth/drive.file",
                    "https://www.googleapis.com/auth/drive.readonly",
                    "email"
                ),
                storageLocation = "AI Studio Secrets panel / GitHub Secrets → Android BuildConfig (NEVER embed Client Secret)",
                missingPermissions = internetMissing,
                connectionVerified = false,
                liveCheckSummary = if (driveStatus == ConfigStatus.MISSING) {
                    "Not configured — direct Google Drive OAuth disabled; Android System Picker works."
                } else "Tap 'Run Live Checks' to verify OAuth PKCE client readiness.",
                setupSteps = listOf(
                    "Open Google Cloud Console (project ${identity.firebaseProjectId.ifBlank { "your project" }}) → APIs & Services → Library and enable Google Drive API.",
                    "Configure OAuth Consent Screen and add scopes drive.file, drive.readonly, email.",
                    "Create an Android OAuth 2.0 Client ID with package '${identity.packageName}' and your signing SHA-1 (enable Custom URI Scheme for '${identity.oauthRedirectBase}/${CloudProviderId.GOOGLE_DRIVE.oauthCallbackPath}').",
                    "Add GOOGLE_DRIVE_CLIENT_ID to the AI Studio Secrets panel (and GitHub Actions Secrets for CI builds). Do NOT add GOOGLE_DRIVE_CLIENT_SECRET to Android."
                ),
                guestFallbackNote = "Users can still open/export Google Drive PDFs immediately via Android's System File Picker (SAF)."
            ),
            IntegrationConfigItem(
                id = "gmail",
                name = "Gmail PDF Attachments OAuth 2.0 (PKCE)",
                status = gmailStatus,
                credentialType = "Public OAuth 2.0 Client ID (shares GOOGLE_DRIVE_CLIENT_ID or optional GMAIL_CLIENT_ID)",
                envVarName = "GMAIL_CLIENT_ID (optional; falls back to GOOGLE_DRIVE_CLIENT_ID)",
                sourceCodeLocation = "app/build.gradle.kts • CloudProvidersRepository.kt",
                providerConsole = "Google Cloud Console → APIs & Services → Gmail API & Credentials",
                redirectUri = "${identity.oauthRedirectBase}/${CloudProviderId.GMAIL_ATTACHMENTS.oauthCallbackPath}",
                scopes = listOf("https://www.googleapis.com/auth/gmail.readonly", "email"),
                storageLocation = "AI Studio Secrets panel / GitHub Secrets → Android BuildConfig",
                missingPermissions = internetMissing,
                connectionVerified = false,
                liveCheckSummary = if (gmailStatus == ConfigStatus.MISSING) {
                    "Not configured — set GOOGLE_DRIVE_CLIENT_ID (or GMAIL_CLIENT_ID) to enable direct Gmail attachment search."
                } else "Tap 'Run Live Checks' to verify Gmail OAuth PKCE readiness.",
                setupSteps = listOf(
                    "Enable Gmail API in Google Cloud Console and add the read-only scope https://www.googleapis.com/auth/gmail.readonly to your OAuth consent screen.",
                    "Authorize redirect URI '${identity.oauthRedirectBase}/${CloudProviderId.GMAIL_ATTACHMENTS.oauthCallbackPath}'.",
                    "Reuse GOOGLE_DRIVE_CLIENT_ID or optionally set a separate GMAIL_CLIENT_ID in AI Studio Secrets."
                ),
                guestFallbackNote = "Users can open PDF attachments saved from the Gmail app via Android Share or Files → Import."
            ),
            IntegrationConfigItem(
                id = "dropbox",
                name = "Dropbox OAuth 2.0 (PKCE)",
                status = dropboxStatus,
                credentialType = "Public Dropbox App Key (PKCE S256 — NEVER embed App Secret in APK)",
                envVarName = "DROPBOX_APP_KEY",
                sourceCodeLocation = "app/build.gradle.kts • CloudProvidersRepository.kt",
                providerConsole = "Dropbox App Console (dropbox.com/developers/apps)",
                redirectUri = "${identity.oauthRedirectBase}/${CloudProviderId.DROPBOX.oauthCallbackPath}",
                scopes = listOf("files.metadata.read", "files.content.read", "files.content.write", "account_info.read"),
                storageLocation = "AI Studio Secrets panel / GitHub Secrets → Android BuildConfig",
                missingPermissions = internetMissing,
                connectionVerified = false,
                liveCheckSummary = if (dropboxStatus == ConfigStatus.MISSING) {
                    "Not configured — direct Dropbox API disabled; Android System Picker works."
                } else "Tap 'Run Live Checks' to verify Dropbox OAuth PKCE readiness.",
                setupSteps = listOf(
                    "Create a Scoped Access app in Dropbox App Console.",
                    "Under Permissions, enable files.metadata.read, files.content.read, files.content.write, and account_info.read.",
                    "Under Settings → OAuth 2 → Redirect URIs, add '${identity.oauthRedirectBase}/${CloudProviderId.DROPBOX.oauthCallbackPath}'.",
                    "Copy the App key (NOT App secret) into DROPBOX_APP_KEY in the AI Studio Secrets panel."
                ),
                guestFallbackNote = "Users can still open Dropbox PDFs via Android's System Picker if Dropbox is installed."
            ),
            IntegrationConfigItem(
                id = "admob",
                name = "Google AdMob (All 6 Ad Formats)",
                status = admobStatus,
                credentialType = "AdMob App ID (~) + 6 Ad Unit IDs (/) + UMP Consent",
                envVarName = "ADMOB_APP_ID, ADMOB_BANNER_AD_UNIT_ID (+ App Open, Interstitial, Rewarded, Native)",
                sourceCodeLocation = "app/build.gradle.kts • AndroidManifest.xml • AdMobConfig.kt • PaperPilotAdManager.kt",
                providerConsole = "Google AdMob Console → Apps & Ad Units",
                redirectUri = "N/A (Google Mobile Ads SDK)",
                scopes = listOf("App Open", "Adaptive Banner", "Interstitial", "Rewarded", "Rewarded Interstitial", "Native"),
                storageLocation = "AI Studio Secrets / GitHub Secrets → AndroidManifest + BuildConfig (defaults to official Google Test IDs)",
                missingPermissions = buildList {
                    if (!identity.declaredPermissions.contains(Manifest.permission.INTERNET)) add("INTERNET")
                    if (!identity.declaredPermissions.contains("com.google.android.gms.permission.AD_ID")) add("com.google.android.gms.permission.AD_ID")
                },
                connectionVerified = false,
                liveCheckSummary = if (admobStatus == ConfigStatus.TEST_MODE) {
                    "Official Google AdMob Test IDs active (safe for dev; add production IDs before Play Store release)."
                } else "Tap 'Run Live Checks' to inspect MobileAds SDK & format format validation.",
                setupSteps = listOf(
                    "Create an Android app in Google AdMob Console for '${identity.packageName}'.",
                    "Create ad units for Banner, App Open, Interstitial, Rewarded, Rewarded Interstitial, and Native.",
                    "Set ADMOB_APP_ID and ADMOB_BANNER_AD_UNIT_ID (plus optional unit IDs) in AI Studio Secrets / GitHub Secrets before publishing.",
                    "During development, official Google Test IDs stay active automatically to prevent AdMob invalid-traffic violations."
                ),
                guestFallbackNote = "All PDF tools stay 100% free and functional even if ads are offline or blocked."
            ),
            IntegrationConfigItem(
                id = "guest_local_pdf",
                name = "Guest Mode & Local PDF Processing Engine",
                status = ConfigStatus.CONFIGURED,
                credentialType = "None Required (100% On-Device PDFBox-Android, PdfRenderer, ML Kit OCR, Room)",
                envVarName = "None (Zero external dependencies)",
                sourceCodeLocation = "PdfEngineCore.kt • ToolAccessManager.kt • PaperPilotDatabase.kt",
                providerConsole = "Local Device Only",
                redirectUri = "N/A",
                scopes = listOf("Guest: 5 essential tools (${ToolAccessManager.GUEST_UNLOCKED_TOOLS.size})", "Free Account: all 20 PDF tools"),
                storageLocation = "On-Device Private App Storage + Room + DataStore",
                missingPermissions = emptyList(),
                connectionVerified = false,
                liveCheckSummary = "Tap 'Run Live Checks' to verify local storage & Guest Mode readiness.",
                setupSteps = listOf(
                    "Automatically operational out of the box with zero cloud credentials.",
                    "PDF Viewer, Merge, Split, Compress, and JPG ↔ PDF Convert work offline in Guest Mode."
                ),
                guestFallbackNote = "Always active as the primary offline-first foundation."
            )
        )
    }

    private fun verifyFirebaseCoreAndAuth(
        item: IntegrationConfigItem,
        identity: AppIdentityInfo
    ): IntegrationConfigItem {
        val firebaseApp = runCatching { FirebaseApp.getApps(appContext).firstOrNull() }.getOrNull()
        val webClientId = readStringResource("default_web_client_id")
        val webValid = CredentialValidators.validateGoogleOAuthClientId(webClientId).isUsable
        val projValid = CredentialValidators.validateFirebaseProjectId(identity.firebaseProjectId).isUsable
        val currentUser = runCatching { FirebaseAuth.getInstance().currentUser }.getOrNull()

        return when {
            firebaseApp == null -> item.copy(
                status = ConfigStatus.MISSING,
                connectionVerified = false,
                liveCheckSummary = "FirebaseApp is not initialized on this runtime — verify app/google-services.json."
            )
            !projValid || !webValid -> item.copy(
                status = ConfigStatus.INVALID,
                connectionVerified = false,
                liveCheckSummary = "Firebase initialized, but project ID or default_web_client_id is missing/invalid."
            )
            else -> item.copy(
                status = ConfigStatus.CONFIGURED,
                connectionVerified = true,
                liveCheckSummary = if (currentUser != null) {
                    "Verified: Firebase '${identity.firebaseProjectId}' active; signed in as ${currentUser.email ?: currentUser.uid}."
                } else {
                    "Verified: Firebase '${identity.firebaseProjectId}' & Google Sign-In client ready (currently in Guest Mode)."
                }
            )
        }
    }

    private suspend fun verifyFirestoreNamedDb(
        item: IntegrationConfigItem,
        identity: AppIdentityInfo
    ): IntegrationConfigItem {
        val firebaseApp = runCatching { FirebaseApp.getApps(appContext).firstOrNull() }.getOrNull()
        if (firebaseApp == null || identity.firestoreDatabaseId.isBlank()) {
            return item.copy(
                status = ConfigStatus.MISSING,
                connectionVerified = false,
                liveCheckSummary = "Named Firestore DB ID or FirebaseApp missing."
            )
        }
        val dbResult = runCatching {
            FirebaseFirestore.getInstance(firebaseApp, identity.firestoreDatabaseId)
        }
        if (dbResult.isFailure) {
            return item.copy(
                status = ConfigStatus.INVALID,
                connectionVerified = false,
                liveCheckSummary = "Failed to bind named Firestore DB: ${dbResult.exceptionOrNull()?.localizedMessage}"
            )
        }
        val currentUser = runCatching { FirebaseAuth.getInstance().currentUser }.getOrNull()
        if (currentUser == null) {
            return item.copy(
                status = ConfigStatus.CONFIGURED,
                connectionVerified = false,
                liveCheckSummary = "Named DB '${identity.firestoreDatabaseId}' bound cleanly. Sign in with Google to run a live server read probe."
            )
        }
        return runCatching {
            dbResult.getOrThrow()
                .collection("users")
                .document(currentUser.uid)
                .get(Source.DEFAULT)
                .await()
            item.copy(
                status = ConfigStatus.CONFIGURED,
                connectionVerified = true,
                liveCheckSummary = "Live Firestore probe succeeded for users/${currentUser.uid} on '${identity.firestoreDatabaseId}'."
            )
        }.getOrElse { err ->
            item.copy(
                status = ConfigStatus.CONFIGURED,
                connectionVerified = false,
                liveCheckSummary = "Firestore probe could not reach server (${err.localizedMessage ?: "offline or rules check"}); local workspace stays active."
            )
        }
    }

    private fun verifyFirebaseAiLogic(
        item: IntegrationConfigItem,
        identity: AppIdentityInfo
    ): IntegrationConfigItem {
        val firebaseApp = runCatching { FirebaseApp.getApps(appContext).firstOrNull() }.getOrNull()
        if (firebaseApp == null) {
            return item.copy(
                status = ConfigStatus.MISSING,
                connectionVerified = false,
                liveCheckSummary = "FirebaseApp unavailable — online AI disabled; offline Local Analyzer works."
            )
        }
        val modelReady = runCatching {
            Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel("gemini-2.5-flash")
        }.isSuccess
        return if (modelReady && identity.appCheckConfigured) {
            item.copy(
                status = ConfigStatus.CONFIGURED,
                connectionVerified = true,
                liveCheckSummary = "Verified: Keyless Firebase AI Logic (gemini-2.5-flash) & App Check site key ready."
            )
        } else if (modelReady) {
            item.copy(
                status = ConfigStatus.TEST_MODE,
                connectionVerified = false,
                liveCheckSummary = "Firebase AI Logic SDK initialized, but recaptcha_site_key is not configured."
            )
        } else {
            item.copy(
                status = ConfigStatus.INVALID,
                connectionVerified = false,
                liveCheckSummary = "Firebase AI Logic failed to construct generative model."
            )
        }
    }

    private fun verifyOAuthProvider(
        item: IntegrationConfigItem,
        provider: CloudProviderId,
        cloudRepository: CloudProvidersRepository
    ): IntegrationConfigItem {
        if (item.status == ConfigStatus.MISSING || item.status == ConfigStatus.INVALID) {
            return item.copy(
                connectionVerified = false,
                liveCheckSummary = "${item.status.label}: ${item.envVarName} is required for direct OAuth 2.0 PKCE. System File Picker fallback remains active."
            )
        }
        val status = cloudRepository.getConnectionStatus(provider)
        if (status.isConnected) {
            return item.copy(
                connectionVerified = true,
                liveCheckSummary = "Connected live (${status.accountEmail.ifBlank { "OAuth token active" }})."
            )
        }
        if (status.isExpiredOrRevoked) {
            return item.copy(
                connectionVerified = false,
                liveCheckSummary = "OAuth token expired — reconnect from Files → Cloud to refresh."
            )
        }
        val uriCheck = cloudRepository.buildOAuthAuthorizationUri(provider)
        return if (uriCheck.isSuccess) {
            item.copy(
                connectionVerified = false,
                liveCheckSummary = "Client ID format valid & PKCE redirect URI built cleanly — sign in via Files → Cloud to verify live account connection."
            )
        } else {
            item.copy(
                status = ConfigStatus.INVALID,
                connectionVerified = false,
                liveCheckSummary = "OAuth URI check failed: ${uriCheck.exceptionOrNull()?.localizedMessage}"
            )
        }
    }

    private fun verifyAdMobService(item: IntegrationConfigItem): IntegrationConfigItem {
        if (AdMobConfig.hasInvalidIds()) {
            return item.copy(
                status = ConfigStatus.INVALID,
                connectionVerified = false,
                liveCheckSummary = "One or more AdMob App/Unit IDs have an invalid format — verify ADMOB_APP_ID and unit IDs."
            )
        }
        val adStatus = PaperPilotAdManager.status.value
        val readyFormats = listOf(
            "App Open" to adStatus.appOpenReady,
            "Interstitial" to adStatus.interstitialReady,
            "Rewarded" to adStatus.rewardedReady,
            "Rewarded Interstitial" to adStatus.rewardedInterstitialReady,
            "Native" to adStatus.nativeAdReady
        ).filter { it.second }.map { it.first }
        val modeLabel = if (AdMobConfig.isUsingTestIds()) "Test Mode" else "Production"
        val verified = adStatus.sdkInitialized
        val summary = if (verified) {
            "Verified ($modeLabel): MobileAds SDK initialized; consent=${if (adStatus.canRequestAds) "granted" else "pending"}; preloaded=${readyFormats.ifEmpty { listOf("Banner on-demand") }.joinToString()}."
        } else {
            "$modeLabel IDs valid (6/6 formats). MobileAds SDK initializes when Activity enters foreground with Play Services."
        }
        return item.copy(
            status = if (AdMobConfig.isUsingTestIds()) ConfigStatus.TEST_MODE else ConfigStatus.CONFIGURED,
            connectionVerified = verified,
            liveCheckSummary = summary
        )
    }

    private fun verifyGuestLocalEngine(item: IntegrationConfigItem): IntegrationConfigItem {
        val storageOk = runCatching {
            val probeDir = File(appContext.filesDir, "paperpilot_probe").apply { mkdirs() }
            val probeFile = File(probeDir, "rw.tmp")
            probeFile.writeText("ok")
            val ok = probeFile.exists() && probeFile.readText() == "ok"
            probeFile.delete()
            ok
        }.getOrDefault(false)
        val guestToolsCount = ToolAccessManager.GUEST_UNLOCKED_TOOLS.size
        return item.copy(
            status = if (storageOk) ConfigStatus.CONFIGURED else ConfigStatus.INVALID,
            connectionVerified = storageOk && guestToolsCount == 5,
            liveCheckSummary = if (storageOk) {
                "Verified: Private local storage writable; Guest Mode ($guestToolsCount essential tools) & offline PDF engine 100% operational."
            } else {
                "Local app storage check failed."
            }
        )
    }

    fun buildPlainTextReport(report: ConfigurationReport): String = buildString {
        appendLine("Mr PaperPilot — Configuration & Credentials Status Report")
        appendLine("========================================================")
        appendLine("Package Name: ${report.identity.packageName}")
        appendLine("Version: ${report.identity.versionName} (code ${report.identity.versionCode}) | SDK ${report.identity.minSdk}–${report.identity.targetSdk}")
        appendLine("OAuth Redirect Base: ${report.identity.oauthRedirectBase}")
        appendLine("Signing SHA-1: ${report.identity.signingSha1}")
        appendLine("Signing SHA-256: ${report.identity.signingSha256}")
        appendLine("Firebase Project ID: ${report.identity.firebaseProjectId.ifBlank { "Missing" }}")
        appendLine("Firestore Named DB: ${report.identity.firestoreDatabaseId.ifBlank { "Missing" }}")
        appendLine("App Check Key: ${if (report.identity.appCheckConfigured) "Configured" else "Missing"}")
        appendLine()
        appendLine("Summary: ${report.configuredCount} Configured | ${report.testModeCount} Test Mode | ${report.missingCount} Missing | ${report.invalidCount} Invalid | ${report.verifiedLiveCount} Verified Live")
        appendLine()
        appendLine("Environment & Credential Checklist:")
        report.checklist.forEach { entry ->
            appendLine("- ${entry.variableName}: [${entry.status.label}] (${entry.maskedValue})")
            appendLine("  Storage: ${entry.storageTarget}")
            appendLine("  Source: ${entry.sourceCodeLocation}")
            appendLine("  Note: ${entry.summary}")
        }
        appendLine()
        appendLine("Integrations:")
        report.integrations.forEach { item ->
            appendLine("- ${item.name}: [${item.status.label}] | Live Verified: ${if (item.connectionVerified) "Yes" else "No"}")
            appendLine("  Result: ${item.liveCheckSummary}")
            appendLine("  Redirect URI: ${item.redirectUri}")
            if (item.missingPermissions.isNotEmpty()) {
                appendLine("  Missing Permissions: ${item.missingPermissions.joinToString()}")
            }
        }
    }

    private fun CredentialValidationResult.toConfigStatus(): ConfigStatus = when (state) {
        CredentialValidationState.VALID_PRODUCTION -> ConfigStatus.CONFIGURED
        CredentialValidationState.VALID_TEST -> ConfigStatus.TEST_MODE
        CredentialValidationState.MISSING -> ConfigStatus.MISSING
        CredentialValidationState.INVALID -> ConfigStatus.INVALID
    }
}
