package com.example.paperpilot.config

import com.example.paperpilot.ads.AdMobConfig

enum class CredentialValidationState {
    VALID_PRODUCTION,
    VALID_TEST,
    MISSING,
    INVALID
}

data class CredentialValidationResult(
    val state: CredentialValidationState,
    val reason: String
) {
    val isUsable: Boolean
        get() = state == CredentialValidationState.VALID_PRODUCTION || state == CredentialValidationState.VALID_TEST
}

/**
 * Pure format validators and credential masking helpers.
 * Rejects blank strings, placeholder tokens, and malformed IDs so integrations never
 * silently treat fake values as configured.
 */
object CredentialValidators {

    private val GOOGLE_OAUTH_CLIENT_ID_REGEX =
        Regex("^\\d{6,20}-[A-Za-z0-9_-]{10,90}\\.apps\\.googleusercontent\\.com$")
    private val DROPBOX_APP_KEY_REGEX = Regex("^[a-z0-9]{10,32}$")
    private val ONEDRIVE_UUID_REGEX =
        Regex("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$")
    private val FIREBASE_PROJECT_ID_REGEX = Regex("^[a-z][a-z0-9-]{4,29}$")

    private val PLACEHOLDER_MARKERS = listOf(
        "your_", "your-", "replace_", "replace-", "todo", "change_me", "changeme",
        "placeholder", "example", "dummy", "fake", "remixed-project-id", "insert_",
        "<", ">", "xxxxxx"
    )

    fun isPlaceholderValue(raw: String): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return false
        val lower = trimmed.lowercase()
        return PLACEHOLDER_MARKERS.any { lower.contains(it) }
    }

    fun validateFirebaseProjectId(raw: String): CredentialValidationResult {
        val value = raw.trim()
        if (value.isEmpty()) {
            return CredentialValidationResult(
                CredentialValidationState.MISSING,
                "Missing Firebase project ID in app/google-services.json."
            )
        }
        if (isPlaceholderValue(value)) {
            return CredentialValidationResult(
                CredentialValidationState.INVALID,
                "Placeholder Firebase project ID detected — provision real Firebase config."
            )
        }
        return if (FIREBASE_PROJECT_ID_REGEX.matches(value)) {
            CredentialValidationResult(
                CredentialValidationState.VALID_PRODUCTION,
                "Valid Firebase project ID detected."
            )
        } else {
            CredentialValidationResult(
                CredentialValidationState.INVALID,
                "Firebase project ID format is invalid (expected lowercase letters, digits, hyphens)."
            )
        }
    }

    fun validateGoogleOAuthClientId(raw: String): CredentialValidationResult {
        val value = raw.trim()
        if (value.isEmpty()) {
            return CredentialValidationResult(
                CredentialValidationState.MISSING,
                "Not configured in AI Studio Secrets or CI environment."
            )
        }
        if (isPlaceholderValue(value)) {
            return CredentialValidationResult(
                CredentialValidationState.INVALID,
                "Placeholder value detected — provide a real Google Cloud OAuth 2.0 Client ID."
            )
        }
        return if (GOOGLE_OAUTH_CLIENT_ID_REGEX.matches(value)) {
            CredentialValidationResult(
                CredentialValidationState.VALID_PRODUCTION,
                "Valid Google OAuth 2.0 Client ID format."
            )
        } else {
            CredentialValidationResult(
                CredentialValidationState.INVALID,
                "Invalid format — expected '<project-number>-<hash>.apps.googleusercontent.com'."
            )
        }
    }

    fun validateDropboxAppKey(raw: String): CredentialValidationResult {
        val value = raw.trim()
        if (value.isEmpty()) {
            return CredentialValidationResult(
                CredentialValidationState.MISSING,
                "Not configured in AI Studio Secrets or CI environment."
            )
        }
        if (isPlaceholderValue(value)) {
            return CredentialValidationResult(
                CredentialValidationState.INVALID,
                "Placeholder value detected — provide a real Dropbox App Key."
            )
        }
        return if (DROPBOX_APP_KEY_REGEX.matches(value)) {
            CredentialValidationResult(
                CredentialValidationState.VALID_PRODUCTION,
                "Valid Dropbox OAuth 2.0 App Key format."
            )
        } else {
            CredentialValidationResult(
                CredentialValidationState.INVALID,
                "Invalid format — Dropbox App Keys are 10–32 lowercase alphanumeric characters."
            )
        }
    }

    fun validateOneDriveClientId(raw: String): CredentialValidationResult {
        val value = raw.trim()
        if (value.isEmpty()) {
            return CredentialValidationResult(
                CredentialValidationState.MISSING,
                "Not configured in AI Studio Secrets or CI environment."
            )
        }
        if (isPlaceholderValue(value)) {
            return CredentialValidationResult(
                CredentialValidationState.INVALID,
                "Placeholder value detected — provide a real Microsoft Entra ID Application (Client) ID."
            )
        }
        return if (ONEDRIVE_UUID_REGEX.matches(value)) {
            CredentialValidationResult(
                CredentialValidationState.VALID_PRODUCTION,
                "Valid Microsoft Entra ID Application (Client) UUID."
            )
        } else {
            CredentialValidationResult(
                CredentialValidationState.INVALID,
                "Invalid format — expected standard UUID (xxxxxxxx-xxxx-xxxx-xxxx-xxxxxxxxxxxx)."
            )
        }
    }

    fun validateAdMobAppId(raw: String): CredentialValidationResult {
        val value = raw.trim()
        if (value.isEmpty()) {
            return CredentialValidationResult(
                CredentialValidationState.MISSING,
                "ADMOB_APP_ID is empty."
            )
        }
        if (isPlaceholderValue(value) || !AdMobConfig.isValidAppId(value)) {
            return CredentialValidationResult(
                CredentialValidationState.INVALID,
                "Invalid format — expected 'ca-app-pub-XXXXXXXXXXXXXXXX~YYYYYYYYYY'."
            )
        }
        return if (AdMobConfig.isTestId(value)) {
            CredentialValidationResult(
                CredentialValidationState.VALID_TEST,
                "Using official Google AdMob Test App ID (safe for development; replace for Play Store release)."
            )
        } else {
            CredentialValidationResult(
                CredentialValidationState.VALID_PRODUCTION,
                "Production AdMob App ID configured."
            )
        }
    }

    fun validateAdMobUnitId(raw: String): CredentialValidationResult {
        val value = raw.trim()
        if (value.isEmpty()) {
            return CredentialValidationResult(
                CredentialValidationState.MISSING,
                "AdMob Ad Unit ID is empty."
            )
        }
        if (isPlaceholderValue(value) || !AdMobConfig.isValidAdUnitId(value)) {
            return CredentialValidationResult(
                CredentialValidationState.INVALID,
                "Invalid format — expected 'ca-app-pub-XXXXXXXXXXXXXXXX/YYYYYYYYYY'."
            )
        }
        return if (AdMobConfig.isTestId(value)) {
            CredentialValidationResult(
                CredentialValidationState.VALID_TEST,
                "Using official Google AdMob Test Ad Unit ID."
            )
        } else {
            CredentialValidationResult(
                CredentialValidationState.VALID_PRODUCTION,
                "Production AdMob Ad Unit ID configured."
            )
        }
    }

    fun maskCredential(raw: String): String {
        val value = raw.trim()
        if (value.isEmpty()) return "Not set"
        if (value.length <= 10) return "•••• (${value.length} chars)"
        val prefix = value.take(6)
        val suffix = value.takeLast(4)
        return "$prefix…$suffix (${value.length} chars)"
    }
}
