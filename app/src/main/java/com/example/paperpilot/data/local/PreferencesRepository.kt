package com.example.paperpilot.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.paperpilot.domain.model.ReaderViewMode
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.paperPilotDataStore: DataStore<Preferences> by preferencesDataStore(name = "paperpilot_prefs")

enum class CrashReportMode(val label: String) {
    ALWAYS("Always"),
    ASK("Ask before sending"),
    NEVER("Never")
}

enum class StarredFileLocation(val label: String) {
    ASK_EVERY_TIME("Ask Every Time"),
    INTERNAL_STORAGE("Internal Storage"),
    USER_SELECTED_FOLDER("User-Selected Folder")
}

object SupportedOcrLanguages {
    val all: List<String> = listOf(
        "English",
        "Spanish",
        "French",
        "German",
        "Italian",
        "Portuguese",
        "Dutch",
        "Polish",
        "Turkish",
        "Hindi (Latin/Devanagari)",
        "Japanese",
        "Chinese",
        "Korean",
        "Arabic"
    )
}

data class UserPreferences(
    // Appearance & Viewer
    val themeMode: ThemeMode = ThemeMode.LIGHT,
    val defaultReaderMode: ReaderViewMode = ReaderViewMode.CONTINUOUS,
    val darkReadingMode: Boolean = false,
    val appLanguage: String = "English",
    val defaultSaveLocation: String = "App Local Workspace",
    val defaultScanQuality: String = "High",
    val defaultOcrLanguage: String = "English",
    val defaultCompressionQuality: String = "Balanced",
    val isGuestMode: Boolean = false,
    val hasCompletedOnboarding: Boolean = true,
    val savedSignatureText: String = "",
    val savedInitialsText: String = "",

    // Module 3: Preferences — Notifications
    val processingNotificationsEnabled: Boolean = true,
    val cloudUploadNotificationsEnabled: Boolean = true,

    // Module 3: Generative AI & Study Experience
    val generativeAiEnabled: Boolean = true,
    val studentExperienceEnabled: Boolean = false,

    // Module 3: Default Image Viewer, Screenshots & Snippet Sharing
    val openImagesInEditor: Boolean = true,
    val previewScreenshotsInPaperPilot: Boolean = true,
    val snippetSharingEnabled: Boolean = true,

    // Module 3: Usage Info & Crash Reports
    val sendUsageInfo: Boolean = true,
    val crashReportMode: CrashReportMode = CrashReportMode.ALWAYS,

    // Module 3: Liquid Mode
    val autoLiquidMode: Boolean = false,
    val liquidModeWifiOnly: Boolean = true,

    // Module 3: Starred File Location
    val starredFileLocation: StarredFileLocation = StarredFileLocation.ASK_EVERY_TIME,
    val starredCustomFolderUri: String = "",
    val starredCustomFolderLabel: String = "",

    // Module 3: Form Auto-Suggestions & Author Name
    val formAutoSuggestionsEnabled: Boolean = true,
    val savedFormSuggestions: Set<String> = emptySet(),
    val authorName: String = "",

    // Module 3: Screen Settings
    val screenBrightnessLock: Boolean = false,

    // Module 2: Privacy Choice (CCPA / Do Not Sell or Share)
    val doNotSellOrSharePersonalInfo: Boolean = false,

    // Home Screen Configurable Promotional Strip
    val showHomePromotions: Boolean = true
)

class PreferencesRepository(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val READER_MODE = stringPreferencesKey("reader_mode")
        val DARK_READING = booleanPreferencesKey("dark_reading")
        val APP_LANGUAGE = stringPreferencesKey("app_language")
        val DEFAULT_SAVE_LOC = stringPreferencesKey("default_save_location")
        val SCAN_QUALITY = stringPreferencesKey("scan_quality")
        val OCR_LANGUAGE = stringPreferencesKey("ocr_language")
        val COMPRESSION_QUALITY = stringPreferencesKey("compression_quality")
        val GUEST_MODE = booleanPreferencesKey("guest_mode")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val SAVED_SIGNATURE_TEXT = stringPreferencesKey("saved_signature_text")
        val SAVED_INITIALS_TEXT = stringPreferencesKey("saved_initials_text")

        val PROCESSING_NOTIFICATIONS = booleanPreferencesKey("processing_notifications_enabled")
        val CLOUD_UPLOAD_NOTIFICATIONS = booleanPreferencesKey("cloud_upload_notifications_enabled")
        val GENERATIVE_AI_ENABLED = booleanPreferencesKey("generative_ai_enabled")
        val STUDENT_EXPERIENCE_ENABLED = booleanPreferencesKey("student_experience_enabled")
        val OPEN_IMAGES_IN_EDITOR = booleanPreferencesKey("open_images_in_editor")
        val PREVIEW_SCREENSHOTS = booleanPreferencesKey("preview_screenshots_in_paperpilot")
        val SNIPPET_SHARING = booleanPreferencesKey("snippet_sharing_enabled")
        val SEND_USAGE_INFO = booleanPreferencesKey("send_usage_info")
        val CRASH_REPORT_MODE = stringPreferencesKey("crash_report_mode")
        val AUTO_LIQUID_MODE = booleanPreferencesKey("auto_liquid_mode")
        val LIQUID_MODE_WIFI_ONLY = booleanPreferencesKey("liquid_mode_wifi_only")
        val STARRED_FILE_LOCATION = stringPreferencesKey("starred_file_location")
        val STARRED_CUSTOM_FOLDER_URI = stringPreferencesKey("starred_custom_folder_uri")
        val STARRED_CUSTOM_FOLDER_LABEL = stringPreferencesKey("starred_custom_folder_label")
        val FORM_AUTO_SUGGESTIONS_ENABLED = booleanPreferencesKey("form_auto_suggestions_enabled")
        val SAVED_FORM_SUGGESTIONS = stringSetPreferencesKey("saved_form_suggestions")
        val AUTHOR_NAME = stringPreferencesKey("author_name")
        val SCREEN_BRIGHTNESS_LOCK = booleanPreferencesKey("screen_brightness_lock")
        val DO_NOT_SELL_PERSONAL_INFO = booleanPreferencesKey("do_not_sell_or_share_personal_info")
        val SHOW_HOME_PROMOTIONS = booleanPreferencesKey("show_home_promotions")
    }

    val preferencesFlow: Flow<UserPreferences> = context.paperPilotDataStore.data.map { prefs ->
        val theme = ThemeMode.entries.firstOrNull { it.name == prefs[Keys.THEME_MODE] } ?: ThemeMode.LIGHT
        val reader = ReaderViewMode.entries.firstOrNull { it.name == prefs[Keys.READER_MODE] } ?: ReaderViewMode.CONTINUOUS
        val crashMode = CrashReportMode.entries.firstOrNull { it.name == prefs[Keys.CRASH_REPORT_MODE] } ?: CrashReportMode.ALWAYS
        val starredLoc = StarredFileLocation.entries.firstOrNull { it.name == prefs[Keys.STARRED_FILE_LOCATION] } ?: StarredFileLocation.ASK_EVERY_TIME

        UserPreferences(
            themeMode = theme,
            defaultReaderMode = reader,
            darkReadingMode = prefs[Keys.DARK_READING] ?: false,
            appLanguage = prefs[Keys.APP_LANGUAGE] ?: "English",
            defaultSaveLocation = prefs[Keys.DEFAULT_SAVE_LOC] ?: "App Local Workspace",
            defaultScanQuality = prefs[Keys.SCAN_QUALITY] ?: "High",
            defaultOcrLanguage = prefs[Keys.OCR_LANGUAGE] ?: "English",
            defaultCompressionQuality = prefs[Keys.COMPRESSION_QUALITY] ?: "Balanced",
            isGuestMode = prefs[Keys.GUEST_MODE] ?: false,
            hasCompletedOnboarding = prefs[Keys.ONBOARDING_DONE] ?: true,
            savedSignatureText = prefs[Keys.SAVED_SIGNATURE_TEXT] ?: "",
            savedInitialsText = prefs[Keys.SAVED_INITIALS_TEXT] ?: "",
            processingNotificationsEnabled = prefs[Keys.PROCESSING_NOTIFICATIONS] ?: true,
            cloudUploadNotificationsEnabled = prefs[Keys.CLOUD_UPLOAD_NOTIFICATIONS] ?: true,
            generativeAiEnabled = prefs[Keys.GENERATIVE_AI_ENABLED] ?: true,
            studentExperienceEnabled = prefs[Keys.STUDENT_EXPERIENCE_ENABLED] ?: false,
            openImagesInEditor = prefs[Keys.OPEN_IMAGES_IN_EDITOR] ?: true,
            previewScreenshotsInPaperPilot = prefs[Keys.PREVIEW_SCREENSHOTS] ?: true,
            snippetSharingEnabled = prefs[Keys.SNIPPET_SHARING] ?: true,
            sendUsageInfo = prefs[Keys.SEND_USAGE_INFO] ?: true,
            crashReportMode = crashMode,
            autoLiquidMode = prefs[Keys.AUTO_LIQUID_MODE] ?: false,
            liquidModeWifiOnly = prefs[Keys.LIQUID_MODE_WIFI_ONLY] ?: true,
            starredFileLocation = starredLoc,
            starredCustomFolderUri = prefs[Keys.STARRED_CUSTOM_FOLDER_URI] ?: "",
            starredCustomFolderLabel = prefs[Keys.STARRED_CUSTOM_FOLDER_LABEL] ?: "",
            formAutoSuggestionsEnabled = prefs[Keys.FORM_AUTO_SUGGESTIONS_ENABLED] ?: true,
            savedFormSuggestions = prefs[Keys.SAVED_FORM_SUGGESTIONS] ?: emptySet(),
            authorName = prefs[Keys.AUTHOR_NAME] ?: "",
            screenBrightnessLock = prefs[Keys.SCREEN_BRIGHTNESS_LOCK] ?: false,
            doNotSellOrSharePersonalInfo = prefs[Keys.DO_NOT_SELL_PERSONAL_INFO] ?: false,
            showHomePromotions = prefs[Keys.SHOW_HOME_PROMOTIONS] ?: true
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.paperPilotDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setDefaultReaderMode(mode: ReaderViewMode) {
        context.paperPilotDataStore.edit { it[Keys.READER_MODE] = mode.name }
    }

    suspend fun setDarkReadingMode(enabled: Boolean) {
        context.paperPilotDataStore.edit { it[Keys.DARK_READING] = enabled }
    }

    suspend fun setAppLanguage(language: String) {
        context.paperPilotDataStore.edit { it[Keys.APP_LANGUAGE] = language }
    }

    suspend fun setDefaultSaveLocation(location: String) {
        context.paperPilotDataStore.edit { it[Keys.DEFAULT_SAVE_LOC] = location }
    }

    suspend fun setScanQuality(quality: String) {
        context.paperPilotDataStore.edit { it[Keys.SCAN_QUALITY] = quality }
    }

    suspend fun setOcrLanguage(language: String) {
        context.paperPilotDataStore.edit { it[Keys.OCR_LANGUAGE] = language }
    }

    suspend fun setCompressionQuality(quality: String) {
        context.paperPilotDataStore.edit { it[Keys.COMPRESSION_QUALITY] = quality }
    }

    suspend fun setGuestMode(enabled: Boolean) {
        context.paperPilotDataStore.edit { it[Keys.GUEST_MODE] = enabled }
    }

    suspend fun setOnboardingCompleted() {
        context.paperPilotDataStore.edit { it[Keys.ONBOARDING_DONE] = true }
    }

    suspend fun setSavedSignature(signature: String, initials: String) {
        context.paperPilotDataStore.edit {
            it[Keys.SAVED_SIGNATURE_TEXT] = signature
            it[Keys.SAVED_INITIALS_TEXT] = initials
        }
    }

    suspend fun setProcessingNotificationsEnabled(enabled: Boolean) {
        context.paperPilotDataStore.edit { it[Keys.PROCESSING_NOTIFICATIONS] = enabled }
    }

    suspend fun setCloudUploadNotificationsEnabled(enabled: Boolean) {
        context.paperPilotDataStore.edit { it[Keys.CLOUD_UPLOAD_NOTIFICATIONS] = enabled }
    }

    suspend fun setGenerativeAiEnabled(enabled: Boolean) {
        context.paperPilotDataStore.edit { it[Keys.GENERATIVE_AI_ENABLED] = enabled }
    }

    suspend fun setStudentExperienceEnabled(enabled: Boolean) {
        context.paperPilotDataStore.edit { it[Keys.STUDENT_EXPERIENCE_ENABLED] = enabled }
    }

    suspend fun setOpenImagesInEditor(enabled: Boolean) {
        context.paperPilotDataStore.edit { it[Keys.OPEN_IMAGES_IN_EDITOR] = enabled }
    }

    suspend fun setPreviewScreenshotsInPaperPilot(enabled: Boolean) {
        context.paperPilotDataStore.edit { it[Keys.PREVIEW_SCREENSHOTS] = enabled }
    }

    suspend fun setSnippetSharingEnabled(enabled: Boolean) {
        context.paperPilotDataStore.edit { it[Keys.SNIPPET_SHARING] = enabled }
    }

    suspend fun setSendUsageInfo(enabled: Boolean) {
        context.paperPilotDataStore.edit { it[Keys.SEND_USAGE_INFO] = enabled }
    }

    suspend fun setCrashReportMode(mode: CrashReportMode) {
        context.paperPilotDataStore.edit { it[Keys.CRASH_REPORT_MODE] = mode.name }
    }

    suspend fun setAutoLiquidMode(enabled: Boolean) {
        context.paperPilotDataStore.edit { it[Keys.AUTO_LIQUID_MODE] = enabled }
    }

    suspend fun setLiquidModeWifiOnly(enabled: Boolean) {
        context.paperPilotDataStore.edit { it[Keys.LIQUID_MODE_WIFI_ONLY] = enabled }
    }

    suspend fun setStarredFileLocation(location: StarredFileLocation, customUri: String? = null, customLabel: String? = null) {
        context.paperPilotDataStore.edit {
            it[Keys.STARRED_FILE_LOCATION] = location.name
            if (customUri != null) it[Keys.STARRED_CUSTOM_FOLDER_URI] = customUri
            if (customLabel != null) it[Keys.STARRED_CUSTOM_FOLDER_LABEL] = customLabel
        }
    }

    suspend fun setFormAutoSuggestionsEnabled(enabled: Boolean) {
        context.paperPilotDataStore.edit { it[Keys.FORM_AUTO_SUGGESTIONS_ENABLED] = enabled }
    }

    suspend fun recordFormSuggestions(values: Collection<String>) {
        val cleaned = values.map { it.trim() }.filter { it.length in 2..80 }
        if (cleaned.isEmpty()) return
        context.paperPilotDataStore.edit { prefs ->
            if (prefs[Keys.FORM_AUTO_SUGGESTIONS_ENABLED] != false) {
                val merged = (prefs[Keys.SAVED_FORM_SUGGESTIONS] ?: emptySet()) + cleaned
                prefs[Keys.SAVED_FORM_SUGGESTIONS] = merged.toList().takeLast(60).toSet()
            }
        }
    }

    suspend fun clearFormSuggestions() {
        context.paperPilotDataStore.edit { it[Keys.SAVED_FORM_SUGGESTIONS] = emptySet() }
    }

    suspend fun setAuthorName(name: String) {
        context.paperPilotDataStore.edit { it[Keys.AUTHOR_NAME] = name.trim().take(80) }
    }

    suspend fun setScreenBrightnessLock(enabled: Boolean) {
        context.paperPilotDataStore.edit { it[Keys.SCREEN_BRIGHTNESS_LOCK] = enabled }
    }

    suspend fun setDoNotSellOrSharePersonalInfo(enabled: Boolean) {
        context.paperPilotDataStore.edit { it[Keys.DO_NOT_SELL_PERSONAL_INFO] = enabled }
    }

    suspend fun setShowHomePromotions(enabled: Boolean) {
        context.paperPilotDataStore.edit { it[Keys.SHOW_HOME_PROMOTIONS] = enabled }
    }
}
