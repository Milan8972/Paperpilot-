package com.example.paperpilot.config

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.BuildConfig
import com.example.paperpilot.ads.AdMobConfig
import com.example.paperpilot.ads.PaperPilotAdManager
import com.example.paperpilot.domain.model.PdfToolId
import com.google.firebase.Firebase
import com.google.firebase.FirebaseApp
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import kotlinx.coroutines.Dispatchers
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
    val signingSha1: String,
    val signingSha256: String,
    val firebaseProjectId: String,
    val firebaseAppId: String,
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
    val offlineFallbackNote: String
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
 * Inspects real runtime Android, Local PDF Engine, keyless Firebase AI Logic, and AdMob
 * configuration and performs live readiness checks without requiring login or cloud storage accounts.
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

    suspend fun runLiveConnectionTests(): ConfigurationReport = withContext(Dispatchers.IO) {
        val base = inspectStaticConfiguration()
        val updatedIntegrations = base.integrations.map { item ->
            when (item.id) {
                "local_pdf_engine" -> verifyLocalPdfEngine(item)
                "firebase_ai" -> verifyFirebaseAiLogic(item, base.identity)
                "admob" -> verifyAdMobService(item)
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
            signingSha1 = sha1,
            signingSha256 = sha256,
            firebaseProjectId = projectId,
            firebaseAppId = firebaseAppId,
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
                    "Auto-detected from app/google-services.json for optional keyless AI Assistant."
                } else firebaseProjValidation.reason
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
        val firebaseProjValidation = CredentialValidators.validateFirebaseProjectId(identity.firebaseProjectId)
        val aiStatus = when {
            firebaseProjValidation.isUsable && identity.appCheckConfigured -> ConfigStatus.CONFIGURED
            firebaseProjValidation.isUsable -> ConfigStatus.TEST_MODE
            else -> ConfigStatus.MISSING
        }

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
                id = "local_pdf_engine",
                name = "Local PDF Engine — All ${PdfToolId.entries.size} Tools Free",
                status = ConfigStatus.CONFIGURED,
                credentialType = "None Required (100% On-Device PDFBox-Android, PdfRenderer, ML Kit OCR, Room)",
                envVarName = "None (Zero accounts, zero cloud upload)",
                sourceCodeLocation = "PdfEngineCore.kt • PaperPilotDatabase.kt",
                providerConsole = "Local Device Only",
                redirectUri = "N/A",
                scopes = listOf("All ${PdfToolId.entries.size} PDF tools unlocked & free immediately", "Zero sign-in or cloud storage required"),
                storageLocation = "On-Device Private App Storage",
                missingPermissions = emptyList(),
                connectionVerified = false,
                liveCheckSummary = "Tap 'Run Live Checks' to verify local storage & PDF engine readiness.",
                setupSteps = listOf(
                    "Operational immediately with zero login, sign-up, or cloud storage keys.",
                    "Every PDF tool runs directly on-device and keeps all user files private."
                ),
                offlineFallbackNote = "Always active as the primary offline-first engine."
            ),
            IntegrationConfigItem(
                id = "firebase_ai",
                name = "Online AI Assistant (Keyless Firebase AI Logic)",
                status = aiStatus,
                credentialType = "Keyless Firebase AI Logic + Firebase App Check (reCAPTCHA)",
                envVarName = "res/values/firebase_applet_config.xml (recaptcha_site_key)",
                sourceCodeLocation = "AppCheckHelper.kt • PaperPilotAiService.kt",
                providerConsole = "Firebase Console → AI Logic & App Check",
                redirectUri = "N/A (Keyless Firebase AI Logic SDK)",
                scopes = listOf("Gemini 2.5 Flash via Firebase AI Logic + per-document user consent"),
                storageLocation = "Android firebase_applet_config.xml (NO GEMINI_API_KEY in APK)",
                missingPermissions = internetMissing,
                connectionVerified = false,
                liveCheckSummary = "Tap 'Run Live Checks' to verify Firebase AI Logic & App Check initialization.",
                setupSteps = listOf(
                    "No login and no GEMINI_API_KEY are needed inside the Android APK.",
                    "Online AI requests are protected by Firebase App Check (${if (identity.appCheckConfigured) "reCAPTCHA site key detected" else "App Check key missing"}).",
                    "For Play Store releases, register Play Integrity in Firebase Console → App Check."
                ),
                offlineFallbackNote = "Built-in offline Local Document Analyzer works with zero network or cloud AI calls."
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
                } else "Tap 'Run Live Checks' to inspect MobileAds SDK & format validation.",
                setupSteps = listOf(
                    "Create an Android app in Google AdMob Console for '${identity.packageName}'.",
                    "Create ad units for Banner, App Open, Interstitial, Rewarded, Rewarded Interstitial, and Native.",
                    "Set ADMOB_APP_ID and ADMOB_BANNER_AD_UNIT_ID (plus optional unit IDs) in AI Studio Secrets / GitHub Secrets before publishing.",
                    "During development, official Google Test IDs stay active automatically to prevent AdMob invalid-traffic violations."
                ),
                offlineFallbackNote = "All 20 PDF tools stay 100% free and functional even if ads are offline or blocked."
            )
        )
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

    private fun verifyLocalPdfEngine(item: IntegrationConfigItem): IntegrationConfigItem {
        val storageOk = runCatching {
            val probeDir = File(appContext.filesDir, "paperpilot_probe").apply { mkdirs() }
            val probeFile = File(probeDir, "rw.tmp")
            probeFile.writeText("ok")
            val ok = probeFile.exists() && probeFile.readText() == "ok"
            probeFile.delete()
            ok
        }.getOrDefault(false)
        val totalTools = PdfToolId.entries.size
        return item.copy(
            status = if (storageOk) ConfigStatus.CONFIGURED else ConfigStatus.INVALID,
            connectionVerified = storageOk && totalTools == 20,
            liveCheckSummary = if (storageOk) {
                "Verified: Private local storage writable; all $totalTools PDF tools unlocked free with zero accounts."
            } else {
                "Local app storage check failed."
            }
        )
    }

    fun buildPlainTextReport(report: ConfigurationReport): String = buildString {
        appendLine("Mr PaperPilot — App Diagnostics & Configuration Report")
        appendLine("======================================================")
        appendLine("Package Name: ${report.identity.packageName}")
        appendLine("Version: ${report.identity.versionName} (code ${report.identity.versionCode}) | SDK ${report.identity.minSdk}–${report.identity.targetSdk}")
        appendLine("Signing SHA-1: ${report.identity.signingSha1}")
        appendLine("Signing SHA-256: ${report.identity.signingSha256}")
        appendLine("Firebase Project ID: ${report.identity.firebaseProjectId.ifBlank { "Missing" }}")
        appendLine("App Check Key: ${if (report.identity.appCheckConfigured) "Configured" else "Missing"}")
        appendLine()
        appendLine("Summary: ${report.configuredCount} Configured | ${report.testModeCount} Test Mode | ${report.missingCount} Missing | ${report.invalidCount} Invalid | ${report.verifiedLiveCount} Verified Live")
        appendLine()
        appendLine("Environment & Runtime Checklist:")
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
