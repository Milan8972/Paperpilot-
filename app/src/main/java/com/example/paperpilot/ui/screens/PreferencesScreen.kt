package com.example.paperpilot.ui.screens

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import com.example.paperpilot.cloud.CloudProvidersRepository
import com.example.paperpilot.data.local.CrashReportMode
import com.example.paperpilot.data.local.StarredFileLocation
import com.example.paperpilot.data.local.SupportedOcrLanguages
import com.example.paperpilot.data.local.UserPreferences
import com.example.paperpilot.domain.model.ReaderViewMode
import com.example.paperpilot.engine.PdfEngineCore
import com.example.ui.theme.ThemeMode

private val PrefAccentBlue = Color(0xFF1473E6)

/**
 * MODULE 3: Complete Adobe Acrobat-inspired PaperPilot Preferences Screen.
 * Every toggle, selector, and button saves state in DataStore and controls real app behavior:
 * Notifications, Generative AI, Study Experience, Default Image Viewer, Screenshots,
 * Snippet Sharing, Text Recognition Language, Usage Info, Crash Reports, Liquid Mode,
 * Starred File Location, Auto-Suggestions, Author Name, Screen Brightness Lock,
 * Cloud Storage Cache, plus Appearance/Scanner/Compression defaults.
 */
@Composable
fun PreferencesScreen(
    preferences: UserPreferences,
    onBack: () -> Unit,
    onSetProcessingNotifications: (Boolean) -> Unit,
    onSetCloudUploadNotifications: (Boolean) -> Unit,
    onSetGenerativeAiEnabled: (Boolean) -> Unit,
    onSetStudentExperienceEnabled: (Boolean) -> Unit,
    onSetOpenImagesInEditor: (Boolean) -> Unit,
    onSetPreviewScreenshots: (Boolean) -> Unit,
    onSetSnippetSharing: (Boolean) -> Unit,
    onSetOcrLanguage: (String) -> Unit,
    onSetSendUsageInfo: (Boolean) -> Unit,
    onSetCrashReportMode: (CrashReportMode) -> Unit,
    onSetAutoLiquidMode: (Boolean) -> Unit,
    onSetLiquidModeWifiOnly: (Boolean) -> Unit,
    onSetStarredFileLocation: (StarredFileLocation, String?, String?) -> Unit,
    onSetFormAutoSuggestions: (Boolean) -> Unit,
    onClearFormSuggestions: () -> Unit,
    onSetAuthorName: (String) -> Unit,
    onSetScreenBrightnessLock: (Boolean) -> Unit,
    onClearCloudAndTempCache: () -> Long,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetReaderMode: (ReaderViewMode) -> Unit,
    onSetScanQuality: (String) -> Unit,
    onSetCompressionQuality: (String) -> Unit
) {
    val context = LocalContext.current
    val notificationsEnabled = remember(context) {
        runCatching { NotificationManagerCompat.from(context).areNotificationsEnabled() }.getOrDefault(true)
    }
    var cacheBytes by remember { mutableLongStateOf(CloudProvidersRepository.getCloudCacheBytes(context)) }
    val cacheDirPath = remember(context) { CloudProvidersRepository.cloudCacheDir(context).absolutePath }

    var showOcrDialog by remember { mutableStateOf(false) }
    var showUsagePrivacyDialog by remember { mutableStateOf(false) }
    var showCrashDialog by remember { mutableStateOf(false) }
    var showStarredLocationDialog by remember { mutableStateOf(false) }
    var showAuthorDialog by remember { mutableStateOf(false) }
    var authorInput by remember(preferences.authorName) { mutableStateOf(preferences.authorName) }
    var showCacheClearedMessage by remember { mutableStateOf<String?>(null) }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            val label = treeUri.lastPathSegment?.substringAfterLast(':')?.ifBlank { "Selected Folder" } ?: "Selected Folder"
            onSetStarredFileLocation(StarredFileLocation.USER_SELECTED_FOLDER, treeUri.toString(), label)
        }
    }

    fun openAndroidNotificationSettings() {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = android.net.Uri.parse("package:${context.packageName}")
            }
        }
        runCatching { context.startActivity(intent) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("preferences_screen")
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 6.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("preferences_back_button")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Text(
                text = "Preferences",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 6.dp)
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("preferences_list"),
            contentPadding = PaddingValues(bottom = 36.dp)
        ) {
            // A. NOTIFICATIONS
            item {
                PrefSectionHeader("Notifications")
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (notificationsEnabled) {
                            "Push notifications are currently enabled.\nTo disable notifications, tap the link below to go to the app info page where you can tap on \"Notifications\" to edit your settings."
                        } else {
                            "Push notifications are currently disabled in Android Settings.\nTap the link below to enable notifications for PaperPilot."
                        },
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "Open Settings App",
                        style = MaterialTheme.typography.bodyMedium,
                        color = PrefAccentBlue,
                        textDecoration = TextDecoration.Underline,
                        modifier = Modifier
                            .clickable { openAndroidNotificationSettings() }
                            .padding(vertical = 4.dp)
                            .testTag("pref_open_notification_settings")
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                PrefSwitchRow(
                    title = "PDF processing completion notifications",
                    checked = preferences.processingNotificationsEnabled,
                    onCheckedChange = onSetProcessingNotifications,
                    testTag = "pref_processing_notifications_switch"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                PrefSwitchRow(
                    title = "Cloud upload & sync notifications",
                    checked = preferences.cloudUploadNotificationsEnabled,
                    onCheckedChange = onSetCloudUploadNotifications,
                    testTag = "pref_cloud_notifications_switch"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }

            // B. GENERATIVE AI FEATURES & C. STUDY EXPERIENCE
            item {
                PrefSectionHeader("Generative AI features in PaperPilot")
                PrefSwitchRow(
                    title = "Enable generative AI features in PaperPilot",
                    checked = preferences.generativeAiEnabled,
                    onCheckedChange = onSetGenerativeAiEnabled,
                    testTag = "pref_generative_ai_switch"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                PrefDescriptionRow(
                    if (preferences.generativeAiEnabled) {
                        "When turned on, your files will be processed in the cloud via Firebase AI Logic each time you use a generative AI feature (AI PDF Assistant, summaries, Q&A, explanations, and extraction)."
                    } else {
                        "Generative AI is disabled. Documents will NOT be uploaded to external AI services. All offline PDF viewing, editing, and local analysis features continue working normally."
                    }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                PrefSwitchRow(
                    title = "Enable student experience in PaperPilot",
                    subtitle = "When enabled, student-focused features are available to help you study, create study guides, generate summaries, and extract key topics.",
                    checked = preferences.studentExperienceEnabled,
                    onCheckedChange = onSetStudentExperienceEnabled,
                    testTag = "pref_student_experience_switch"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }

            // D. DEFAULT IMAGE VIEWER
            item {
                PrefSectionHeader("Default image viewer")
                PrefSwitchRow(
                    title = "Open images in PaperPilot image editor",
                    checked = preferences.openImagesInEditor,
                    onCheckedChange = onSetOpenImagesInEditor,
                    testTag = "pref_image_editor_switch"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                PrefDescriptionRow(
                    "When this feature is on, image files open in the PaperPilot image editor. Turn it off if you want images to open in the standard PaperPilot viewer instead. You can turn it back on anytime."
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }

            // E. SCREENSHOTS
            item {
                PrefSectionHeader("Screenshots")
                PrefSwitchRow(
                    title = "Preview screenshots with PaperPilot",
                    checked = preferences.previewScreenshotsInPaperPilot,
                    onCheckedChange = onSetPreviewScreenshots,
                    testTag = "pref_screenshots_switch"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                PrefDescriptionRow(
                    "When you take or import a screenshot, it opens in the PaperPilot preview so you can annotate, convert to PDF, or share it. Turn this off to use your device's default screenshot experience."
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }

            // F. SNIPPET SHARING
            item {
                PrefSectionHeader("Snippet sharing")
                PrefSwitchRow(
                    title = "Show sharing options when copying text",
                    checked = preferences.snippetSharingEnabled,
                    onCheckedChange = onSetSnippetSharing,
                    testTag = "pref_snippet_sharing_switch"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                PrefDescriptionRow(
                    "When this is on, copying a text snippet opens the Android share sheet so you can share it right away. Turn it off to copy text normally without being prompted to share."
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }

            // G. TEXT RECOGNITION LANGUAGE
            item {
                PrefSectionHeader("Text recognition language")
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .clickable { showOcrDialog = true }
                        .padding(horizontal = 18.dp, vertical = 16.dp)
                        .testTag("pref_ocr_language_row"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(preferences.defaultOcrLanguage, style = MaterialTheme.typography.bodyLarge)
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Select OCR language", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                PrefDescriptionRow("The text recognition language is used when converting images and scanned documents into editable text.")
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }

            // H. USAGE INFO & I. CRASH REPORTS
            item {
                PrefSectionHeader("Usage info")
                PrefSwitchRow(
                    title = "Send usage info",
                    checked = preferences.sendUsageInfo,
                    onCheckedChange = onSetSendUsageInfo,
                    testTag = "pref_usage_info_switch"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "To personalize your experience and improve product features, PaperPilot collects anonymous feature usage metrics only when enabled. Document contents are never included.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Learn more",
                        style = MaterialTheme.typography.bodySmall,
                        color = PrefAccentBlue,
                        textDecoration = TextDecoration.Underline,
                        modifier = Modifier
                            .clickable { showUsagePrivacyDialog = true }
                            .padding(vertical = 2.dp)
                            .testTag("pref_usage_learn_more")
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .clickable { showCrashDialog = true }
                        .padding(horizontal = 18.dp, vertical = 14.dp)
                        .testTag("pref_crash_reports_row"),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text("Send crash reports", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        preferences.crashReportMode.label,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }

            // J. LIQUID MODE
            item {
                PrefSectionHeader("Liquid Mode")
                PrefSwitchRow(
                    title = "Convert to Liquid Mode automatically",
                    checked = preferences.autoLiquidMode,
                    onCheckedChange = onSetAutoLiquidMode,
                    testTag = "pref_liquid_mode_auto_switch"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                PrefDescriptionRow(
                    "Automatically view compatible PDF documents in reflowable Liquid Mode without modifying the original PDF. You can switch back to normal PDF view anytime."
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .clickable(enabled = preferences.autoLiquidMode) {
                            onSetLiquidModeWifiOnly(!preferences.liquidModeWifiOnly)
                        }
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .testTag("pref_liquid_wifi_only_row"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = preferences.liquidModeWifiOnly,
                        enabled = preferences.autoLiquidMode,
                        onCheckedChange = onSetLiquidModeWifiOnly,
                        modifier = Modifier.testTag("pref_liquid_wifi_only_checkbox")
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "Only when connected to Wi-Fi",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (preferences.autoLiquidMode) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }

            // K. STARRED FILE LOCATION
            item {
                PrefSectionHeader("Starred file location")
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .clickable { showStarredLocationDialog = true }
                        .padding(horizontal = 18.dp, vertical = 16.dp)
                        .testTag("pref_starred_location_row"),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(preferences.starredFileLocation.label, style = MaterialTheme.typography.bodyLarge)
                    if (preferences.starredFileLocation == StarredFileLocation.USER_SELECTED_FOLDER &&
                        preferences.starredCustomFolderLabel.isNotBlank()
                    ) {
                        Text(
                            "Folder: ${preferences.starredCustomFolderLabel}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }

            // L. AUTO-SUGGESTIONS
            item {
                PrefSectionHeader("Auto-suggestions")
                PrefSwitchRow(
                    title = "Suggest previously used words when filling forms.",
                    checked = preferences.formAutoSuggestionsEnabled,
                    onCheckedChange = onSetFormAutoSuggestions,
                    testTag = "pref_form_suggestions_switch"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .clickable { onClearFormSuggestions() }
                        .padding(horizontal = 18.dp, vertical = 16.dp)
                        .testTag("pref_clear_suggestions_button"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Clear suggestions",
                        style = MaterialTheme.typography.bodyLarge,
                        color = PrefAccentBlue,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "${preferences.savedFormSuggestions.size} saved",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }

            // M. AUTHOR NAME
            item {
                PrefSectionHeader("Author name (for commenting)")
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .clickable {
                            authorInput = preferences.authorName
                            showAuthorDialog = true
                        }
                        .padding(horizontal = 18.dp, vertical = 16.dp)
                        .testTag("pref_author_name_row")
                ) {
                    Text(
                        text = preferences.authorName.ifBlank { "Tap to enter your name to identify your comments" },
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (preferences.authorName.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }

            // N. SCREEN SETTING
            item {
                PrefSectionHeader("Screen setting")
                PrefSwitchRow(
                    title = "Screen brightness lock",
                    subtitle = "Maintain current screen brightness while reading PDFs; restores original brightness behavior when turned off.",
                    checked = preferences.screenBrightnessLock,
                    onCheckedChange = onSetScreenBrightnessLock,
                    testTag = "pref_brightness_lock_switch"
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }

            // O. CLOUD STORAGE CACHE
            item {
                PrefSectionHeader("PaperPilot cloud storage Cache Location")
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(horizontal = 18.dp, vertical = 14.dp)
                        .testTag("pref_cloud_cache_section"),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Internal storage (App Cache)", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    Text(
                        text = "Path: $cacheDirPath\nCurrent cache size: ${PdfEngineCore.formatBytes(cacheBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!showCacheClearedMessage.isNullOrBlank()) {
                        Text(showCacheClearedMessage!!, style = MaterialTheme.typography.labelSmall, color = PrefAccentBlue)
                    }
                    OutlinedButton(
                        onClick = {
                            val freed = onClearCloudAndTempCache()
                            cacheBytes = CloudProvidersRepository.getCloudCacheBytes(context)
                            showCacheClearedMessage = "Cleared ${PdfEngineCore.formatBytes(freed)} of temporary cache safely. Original PDFs preserved."
                        },
                        modifier = Modifier.fillMaxWidth().testTag("pref_clear_cache_button")
                    ) {
                        Icon(Icons.Filled.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Clear Temporary Cache")
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }

            // APPEARANCE & PDF DEFAULTS (Preserved from existing PaperPilot Settings)
            item {
                PrefSectionHeader("Appearance & PDF Defaults")
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Theme", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = preferences.themeMode == mode,
                                onClick = { onSetThemeMode(mode) },
                                label = { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }) }
                            )
                        }
                    }
                    Text("Default PDF Layout", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(ReaderViewMode.entries) { mode ->
                            FilterChip(
                                selected = preferences.defaultReaderMode == mode,
                                onClick = { onSetReaderMode(mode) },
                                label = { Text(mode.label) }
                            )
                        }
                    }
                    Text("Scanner Quality & Compression Preset", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("High", "Balanced", "Compact").forEach { q ->
                            FilterChip(
                                selected = preferences.defaultScanQuality == q,
                                onClick = { onSetScanQuality(q) },
                                label = { Text("Scan: $q") }
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("High Quality", "Balanced", "Small File").forEach { c ->
                            FilterChip(
                                selected = preferences.defaultCompressionQuality == c,
                                onClick = { onSetCompressionQuality(c) },
                                label = { Text(c) }
                            )
                        }
                    }
                }
            }
        }
    }

    // OCR Language Selector Dialog
    if (showOcrDialog) {
        AlertDialog(
            onDismissRequest = { showOcrDialog = false },
            title = { Text("Text Recognition Language") },
            text = {
                LazyColumn(modifier = Modifier.height(320.dp)) {
                    items(SupportedOcrLanguages.all) { lang ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSetOcrLanguage(lang)
                                    showOcrDialog = false
                                }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = preferences.defaultOcrLanguage == lang,
                                onClick = {
                                    onSetOcrLanguage(lang)
                                    showOcrDialog = false
                                }
                            )
                            Text(lang, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showOcrDialog = false }) { Text("Close") } }
        )
    }

    // Usage Info Privacy Dialog
    if (showUsagePrivacyDialog) {
        AlertDialog(
            onDismissRequest = { showUsagePrivacyDialog = false },
            title = { Text("Usage Information & Privacy") },
            text = {
                Text(
                    "When 'Send usage info' is enabled, PaperPilot may record anonymous feature interaction counts (such as which PDF tool was opened) and app version information to improve performance.\n\n" +
                        "PaperPilot NEVER collects your PDF filenames, document text, passwords, or private files for analytics. Turning this switch OFF immediately disables optional usage reporting."
                )
            },
            confirmButton = { TextButton(onClick = { showUsagePrivacyDialog = false }) { Text("OK") } }
        )
    }

    // Crash Reports Dialog
    if (showCrashDialog) {
        AlertDialog(
            onDismissRequest = { showCrashDialog = false },
            title = { Text("Crash Reporting") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "Crash reports include stack traces, Android version, and device model to help fix unexpected app crashes. Document contents are excluded.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    CrashReportMode.entries.forEach { mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onSetCrashReportMode(mode)
                                    showCrashDialog = false
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = preferences.crashReportMode == mode,
                                onClick = {
                                    onSetCrashReportMode(mode)
                                    showCrashDialog = false
                                }
                            )
                            Text(mode.label, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showCrashDialog = false }) { Text("Close") } }
        )
    }

    // Starred File Location Dialog
    if (showStarredLocationDialog) {
        AlertDialog(
            onDismissRequest = { showStarredLocationDialog = false },
            title = { Text("Starred File Location") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    StarredFileLocation.entries.forEach { loc ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    showStarredLocationDialog = false
                                    if (loc == StarredFileLocation.USER_SELECTED_FOLDER) {
                                        folderPickerLauncher.launch(null)
                                    } else {
                                        onSetStarredFileLocation(loc, null, null)
                                    }
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = preferences.starredFileLocation == loc,
                                onClick = {
                                    showStarredLocationDialog = false
                                    if (loc == StarredFileLocation.USER_SELECTED_FOLDER) {
                                        folderPickerLauncher.launch(null)
                                    } else {
                                        onSetStarredFileLocation(loc, null, null)
                                    }
                                }
                            )
                            Text(loc.label, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showStarredLocationDialog = false }) { Text("Close") } }
        )
    }

    // Author Name Dialog (Edit & Clear)
    if (showAuthorDialog) {
        AlertDialog(
            onDismissRequest = { showAuthorDialog = false },
            title = { Text("Author Name for Comments") },
            text = {
                OutlinedTextField(
                    value = authorInput,
                    onValueChange = { authorInput = it },
                    label = { Text("Author Name") },
                    placeholder = { Text("e.g., Alex Rivera") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("pref_author_name_input")
                )
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        authorInput = ""
                        onSetAuthorName("")
                        showAuthorDialog = false
                    },
                    modifier = Modifier.testTag("pref_author_clear_button")
                ) {
                    Text("Clear")
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSetAuthorName(authorInput)
                        showAuthorDialog = false
                    },
                    modifier = Modifier.testTag("pref_author_save_button")
                ) {
                    Text("Save")
                }
            }
        )
    }
}

@Composable
private fun PrefSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 8.dp)
    )
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun PrefSwitchRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = PrefAccentBlue
            ),
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun PrefDescriptionRow(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .padding(horizontal = 18.dp, vertical = 12.dp)
    )
}
