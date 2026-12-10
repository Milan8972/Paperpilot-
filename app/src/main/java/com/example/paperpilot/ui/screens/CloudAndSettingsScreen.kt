package com.example.paperpilot.ui.screens

import android.os.StatFs
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.paperpilot.data.local.LocalDocumentEntity
import com.example.paperpilot.data.local.UserPreferences
import com.example.paperpilot.domain.model.ReaderViewMode
import com.example.paperpilot.engine.PdfEngineCore
import com.example.ui.theme.PaperIndigo
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.ThemeMode

/**
 * Settings Screen (accessed via Profile icon — NOT a bottom navigation tab).
 * Controls Appearance Theme, Default Reader Mode, Language, Save Location,
 * Scanner/OCR/Compression Preferences, Storage & Cache, Cloud Connector Status, Privacy, and About.
 */
@Composable
fun CloudAndSettingsScreen(
    localDocuments: List<LocalDocumentEntity>,
    preferences: UserPreferences,
    isOnline: Boolean,
    onBack: (() -> Unit)? = null,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetReaderMode: (ReaderViewMode) -> Unit,
    onSetAppLanguage: (String) -> Unit,
    onSetDefaultSaveLocation: (String) -> Unit,
    onSetScanQuality: (String) -> Unit = {},
    onSetOcrLanguage: (String) -> Unit = {},
    onSetCompressionQuality: (String) -> Unit = {},
    onClearTempCache: () -> Unit,
    onOpenConfiguration: () -> Unit = {}
) {
    val context = LocalContext.current
    val workspaceBytes = remember(localDocuments) {
        localDocuments.sumOf { it.fileSizeBytes.coerceAtLeast(0L) }
    }
    val availableBytes = remember(localDocuments) {
        val usable = context.filesDir.usableSpace
        if (usable > 0L) usable else runCatching { StatFs(context.filesDir.absolutePath).availableBytes }.getOrDefault(0L)
    }

    val supportedLanguages = remember { listOf("English", "Español", "Français", "Deutsch", "Português") }
    val saveLocations = remember { listOf("App Local Workspace", "Device Downloads (Export)", "Ask Each Time") }
    val scanQualities = remember { listOf("High", "Balanced", "Compact") }
    val compressionDefaults = remember { listOf("High Quality", "Balanced", "Small File") }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("settings_section_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (onBack != null) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("settings_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("Settings", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        "Appearance, PDF defaults, storage, privacy & about",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // 1. Theme & Default Viewer
        item {
            SettingsCard("Appearance & Viewer") {
                Text("Theme", style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        FilterChip(
                            selected = preferences.themeMode == mode,
                            onClick = { onSetThemeMode(mode) },
                            label = { Text(mode.name.lowercase().replaceFirstChar { it.uppercase() }) },
                            modifier = Modifier.testTag("theme_${mode.name.lowercase()}")
                        )
                    }
                }
                HorizontalDivider()
                Text("Default PDF Viewer Layout", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ReaderViewMode.entries) { mode ->
                        FilterChip(
                            selected = preferences.defaultReaderMode == mode,
                            onClick = { onSetReaderMode(mode) },
                            label = { Text(mode.label) }
                        )
                    }
                }
            }
        }

        // 2. Language & Save Location
        item {
            SettingsCard("Language & Storage Path", testTag = "language_settings_card") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Filled.Language, contentDescription = null, tint = PaperIndigo, modifier = Modifier.size(18.dp))
                    Text("App & Default Language", style = MaterialTheme.typography.labelLarge)
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(supportedLanguages) { lang ->
                        FilterChip(
                            selected = preferences.appLanguage == lang,
                            onClick = { onSetAppLanguage(lang) },
                            label = { Text(lang) }
                        )
                    }
                }
                HorizontalDivider()
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Filled.FolderOpen, contentDescription = null, tint = PaperIndigo, modifier = Modifier.size(18.dp))
                    Text("Default Save Location", style = MaterialTheme.typography.labelLarge)
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(saveLocations) { loc ->
                        FilterChip(
                            selected = preferences.defaultSaveLocation == loc,
                            onClick = { onSetDefaultSaveLocation(loc) },
                            label = { Text(loc) }
                        )
                    }
                }
            }
        }

        // 3. Scanner, OCR & Compression Preferences
        item {
            SettingsCard("Scanner, OCR & Compression") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Filled.DocumentScanner, contentDescription = null, tint = PaperIndigo, modifier = Modifier.size(18.dp))
                    Text("Scanner Capture Quality", style = MaterialTheme.typography.labelLarge)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    scanQualities.forEach { q ->
                        FilterChip(
                            selected = preferences.defaultScanQuality == q,
                            onClick = { onSetScanQuality(q) },
                            label = { Text(q) }
                        )
                    }
                }
                HorizontalDivider()
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Filled.TextFields, contentDescription = null, tint = PaperIndigo, modifier = Modifier.size(18.dp))
                    Text("Default OCR Language", style = MaterialTheme.typography.labelLarge)
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(supportedLanguages) { lang ->
                        FilterChip(
                            selected = preferences.defaultOcrLanguage == lang,
                            onClick = { onSetOcrLanguage(lang) },
                            label = { Text(lang) }
                        )
                    }
                }
                HorizontalDivider()
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Filled.Compress, contentDescription = null, tint = PaperIndigo, modifier = Modifier.size(18.dp))
                    Text("Default Compression Preset", style = MaterialTheme.typography.labelLarge)
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(compressionDefaults) { preset ->
                        FilterChip(
                            selected = preferences.defaultCompressionQuality == preset,
                            onClick = { onSetCompressionQuality(preset) },
                            label = { Text(preset) }
                        )
                    }
                }
            }
        }

        // 4. Storage & Clear Cache
        item {
            SettingsCard("Storage & Cache", testTag = "local_storage_settings_card") {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text("Local Workspace", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                "${localDocuments.size} PDF(s) • ${PdfEngineCore.formatBytes(workspaceBytes)}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Free Space", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                PdfEngineCore.formatBytes(availableBytes),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = StatusEmerald
                            )
                        }
                    }
                }
                OutlinedButton(
                    onClick = onClearTempCache,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().testTag("clear_temp_cache_button")
                ) {
                    Icon(Icons.Filled.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Clear Temporary Cache")
                }
            }
        }

        // 5. Cloud Storage Status (Honest)
        item {
            SettingsCard("Cloud Storage Connectors") {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Filled.CloudQueue, contentDescription = null, tint = PaperIndigo, modifier = Modifier.size(18.dp))
                    Text("Google Drive, Dropbox & Gmail", style = MaterialTheme.typography.labelLarge)
                }
                Text(
                    "Open files directly from Google Drive, Dropbox, or Gmail via Android's built-in Storage Access Framework (Files → Browse More Files). Direct background cloud API sync requires OAuth credentials configured for each provider.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = onOpenConfiguration,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().testTag("settings_open_config_dashboard_button")
                ) {
                    Icon(Icons.Filled.VerifiedUser, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Configuration & Credentials Status")
                }
            }
        }

        // 6. Privacy, Terms & About
        item {
            Card(
                modifier = Modifier.fillMaxWidth().testTag("local_privacy_guarantee_card"),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.VerifiedUser, contentDescription = null, tint = StatusEmerald)
                        Text("Privacy Policy & Terms", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        "• 100% Free PaperPilot Suite: Zero subscriptions, zero paywalls, zero ads.\n" +
                            "• Local-First Privacy: PDF editing, scanning, OCR, redaction, encryption, and bulk signing run on-device.\n" +
                            "• Optional Online AI (${if (isOnline) "Online" else "Offline"}): Powered by Firebase AI Logic with explicit per-document consent.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    HorizontalDivider()
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.Info, contentDescription = null, tint = PaperIndigo, modifier = Modifier.size(18.dp))
                        Text("About PaperPilot • v1.0.0", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    }
                    Text(
                        "Engine: Apache-2.0 PDFBox-Android, Android PdfRenderer, CameraX, ML Kit OCR, Room, DataStore & Firebase Auth / AI Logic.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    testTag: String? = null,
    content: @Composable () -> Unit
) {
    Card(
        modifier = if (testTag != null) Modifier.fillMaxWidth().testTag(testTag) else Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            content()
        }
    }
}
