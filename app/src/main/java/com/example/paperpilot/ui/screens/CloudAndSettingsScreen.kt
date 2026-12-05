package com.example.paperpilot.ui.screens

import android.os.StatFs
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import com.example.paperpilot.ui.components.SectionHeaderRow
import com.example.ui.theme.PaperIndigo
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.ThemeMode

/**
 * Settings Screen (Section 6):
 * 1. Theme & Default Reader Layout
 * 2. Language
 * 3. Default Save Location
 * 4. Storage Information & Temporary Cache Clear
 * 5. Privacy (100% Free, Zero Login, Zero Ads, Zero Signatures, Local-First + Opt-In AI)
 * 6. About PaperPilot
 */
@Composable
fun CloudAndSettingsScreen(
    localDocuments: List<LocalDocumentEntity>,
    preferences: UserPreferences,
    isOnline: Boolean,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetReaderMode: (ReaderViewMode) -> Unit,
    onSetAppLanguage: (String) -> Unit,
    onSetDefaultSaveLocation: (String) -> Unit,
    onClearTempCache: () -> Unit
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
    val saveLocations = remember {
        listOf(
            "App Local Workspace",
            "Device Downloads (Export)",
            "Ask Each Time"
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("settings_section_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            SectionHeaderRow(
                title = "Settings",
                subtitle = "100% Free • Local-First Storage • Optional Online AI with Consent"
            )
        }

        // 1. Theme & Reader Layout
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Theme & Reader Layout", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("Appearance Theme", style = MaterialTheme.typography.labelLarge)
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
                    Text("Default PDF Reader Mode", style = MaterialTheme.typography.labelLarge)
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
        }

        // 2. Language
        item {
            Card(
                modifier = Modifier.fillMaxWidth().testTag("language_settings_card"),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.Language, contentDescription = null, tint = PaperIndigo)
                        Text("Language", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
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
                    Text(
                        "Selected preference: ${preferences.appLanguage} (applies to OCR defaults and document utilities).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // 3. Default Save Location
        item {
            Card(
                modifier = Modifier.fillMaxWidth().testTag("save_location_settings_card"),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.FolderOpen, contentDescription = null, tint = PaperIndigo)
                        Text("Default Save Location", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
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
                    Text(
                        "Workspace path: ${PdfEngineCore.documentsDir(context).absolutePath}\nExports use Android Storage Access Framework (SAF) so you remain in full control of shared storage.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // 4. Storage Information
        item {
            Card(
                modifier = Modifier.fillMaxWidth().testTag("local_storage_settings_card"),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.Storage, contentDescription = null, tint = PaperIndigo)
                        Text("Storage Information", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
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
                                Text("Free Device Space", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(
                                    PdfEngineCore.formatBytes(availableBytes),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = StatusEmerald
                                )
                            }
                        }
                    }
                    Text(
                        "Original files are never overwritten without explicit approval. Temporary processing scratch files can be cleared safely below.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = onClearTempCache,
                        modifier = Modifier.fillMaxWidth().testTag("clear_temp_cache_button")
                    ) {
                        Icon(Icons.Filled.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Clear Temporary Processing Cache")
                    }
                }
            }
        }

        // 5. Privacy & Local-First Security
        item {
            Card(
                modifier = Modifier.fillMaxWidth().testTag("local_privacy_guarantee_card"),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, StatusEmerald.copy(alpha = 0.45f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.VerifiedUser, contentDescription = null, tint = StatusEmerald)
                        Text("Privacy & Security Guarantee", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        "• 100% Free Forever: Zero subscriptions, zero paywalls, zero in-app purchases, zero locked tools, and zero ads.\n" +
                            "• Zero Accounts & Zero Cloud Storage: All PDFs remain strictly on your device.\n" +
                            "• Local AES-128 Encryption & Verified Redaction: Sensitive text is stripped from PDF content streams with zero-match verification.\n" +
                            "• Explicit AI Consent: Online AI Assistant (${if (isOnline) "Online Ready" else "Currently Offline"}) never transmits document text until you approve consent per document.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // 6. About PaperPilot
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.Info, contentDescription = null, tint = PaperIndigo)
                        Text("About PaperPilot", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        "PaperPilot v1.0.0 — One Workspace. Every PDF Tool.\n" +
                            "• Complete Free Native Android PDF Suite (19 Functional PDF Tools)\n" +
                            "• Core PDF Engine: Apache-2.0 PDFBox-Android + Android PdfRenderer\n" +
                            "• Scanner & OCR: AndroidX CameraX + On-Device ML Kit Text Recognition\n" +
                            "• Storage & Preferences: AndroidX Room + DataStore + SAF\n" +
                            "• Optional Online AI: Firebase AI Logic (Gemini) with Explicit Consent + Offline Fallback",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
