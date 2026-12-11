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
 * Pure format validators and credential masking helpers for Firebase AI Logic and AdMob.
 */
object CredentialValidators {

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
