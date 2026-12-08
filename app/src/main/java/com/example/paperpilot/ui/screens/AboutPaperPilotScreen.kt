package com.example.paperpilot.ui.screens

import android.content.Context
import android.os.Build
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.BuildConfig

private val AcrobatBlueLink = Color(0xFF1473E6)

data class InstalledAppVersionInfo(
    val appName: String,
    val versionName: String,
    val versionCode: Long,
    val buildType: String,
    val packageName: String
)

data class OpenSourceLibraryNotice(
    val name: String,
    val license: String,
    val purpose: String
)

object PaperPilotLegalCatalog {
    fun readInstalledVersion(context: Context): InstalledAppVersionInfo {
        val pkgInfo = runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
        val versionName = pkgInfo?.versionName?.takeIf { it.isNotBlank() } ?: BuildConfig.VERSION_NAME
        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkgInfo?.longVersionCode ?: BuildConfig.VERSION_CODE.toLong()
        } else {
            @Suppress("DEPRECATION")
            pkgInfo?.versionCode?.toLong() ?: BuildConfig.VERSION_CODE.toLong()
        }
        return InstalledAppVersionInfo(
            appName = "Mr PaperPilot",
            versionName = versionName,
            versionCode = versionCode,
            buildType = if (BuildConfig.DEBUG) "Debug Build" else "Production Release",
            packageName = context.packageName
        )
    }

    val openSourceLibraries: List<OpenSourceLibraryNotice> = listOf(
        OpenSourceLibraryNotice("PDFBox-Android (TomRoush)", "Apache License 2.0", "On-device PDF creation, text editing, merging, splitting, redaction, encryption, and AcroForm manipulation."),
        OpenSourceLibraryNotice("Android Jetpack Compose & Material 3", "Apache License 2.0", "Declarative Android UI toolkit, Material 3 components, and adaptive layouts."),
        OpenSourceLibraryNotice("AndroidX Room & DataStore", "Apache License 2.0", "Local SQLite document indexing and persistent key-value preferences storage."),
        OpenSourceLibraryNotice("AndroidX CameraX", "Apache License 2.0", "Camera capture pipeline for the multi-page Document Scanner."),
        OpenSourceLibraryNotice("AndroidX Credentials & Google Identity", "Apache License 2.0", "Secure Google Sign-In via Jetpack Credential Manager."),
        OpenSourceLibraryNotice("Google ML Kit Text Recognition", "Google APIs Terms of Service", "On-device OCR text recognition for scanned documents and images."),
        OpenSourceLibraryNotice("OkHttp (Square)", "Apache License 2.0", "HTTPS networking for OAuth cloud APIs."),
        OpenSourceLibraryNotice("Coil Compose", "Apache License 2.0", "Asynchronous image decoding and thumbnails for Photo Picker and avatars."),
        OpenSourceLibraryNotice("Firebase Auth, Firestore & AI Logic SDKs", "Apache License 2.0", "User authentication, encrypted cloud workspace sync, support ticketing, and optional Gemini AI assistance."),
        OpenSourceLibraryNotice("Google Mobile Ads (AdMob) & UMP SDK", "Google APIs Terms of Service", "Non-intrusive ad services and GDPR/CPRA privacy consent that keep all Mr PaperPilot PDF tools 100% free."),
        OpenSourceLibraryNotice("Kotlin Coroutines", "Apache License 2.0", "Structured asynchronous concurrency on Android.")
    )

    const val TERMS_OF_USE_TEXT =
        "Mr PaperPilot Terms of Use (Effective 2026)\n\n" +
            "1. License & Scope\n" +
            "Mr PaperPilot grants you a personal, non-exclusive, revocable license to use the Mr PaperPilot PDF Suite free of charge on Android devices you own or control.\n\n" +
            "2. Local Processing & User Content\n" +
            "You retain 100% ownership of all PDF files, images, annotations, and scans created or opened in Mr PaperPilot. Core PDF operations run locally on your device.\n\n" +
            "3. Free Access & Advertising\n" +
            "All Mr PaperPilot PDF tools are provided 100% free with zero paid subscriptions. The app is supported by Google AdMob advertising with privacy consent controls.\n\n" +
            "4. Optional Cloud & Generative AI Services\n" +
            "Cloud connectors (Google Drive, OneDrive, Dropbox, Gmail) operate strictly via user-authorized OAuth 2.0 scopes. Generative AI features require explicit opt-in and can be disabled anytime in Preferences."

    const val PRIVACY_POLICY_TEXT =
        "Mr PaperPilot Privacy Policy (Effective 2026)\n\n" +
            "1. On-Device First Architecture\n" +
            "PDF viewing, editing, merging, splitting, compression, redaction, password protection, scanning, and ML Kit OCR run directly on your Android device.\n\n" +
            "2. What Data Is Stored\n" +
            "• Local workspace metadata (file names, bookmarks, preferences) stays in app-private Room and DataStore storage.\n" +
            "• Cloud OAuth tokens are encrypted using Android Keystore AES-256-GCM. Mr PaperPilot never collects or stores cloud passwords.\n" +
            "• If you sign in with Google, your Firebase Auth profile and any Support Tickets or Feature Requests you submit are stored securely in Firestore isolated to your account.\n\n" +
            "3. Advertising & Consent\n" +
            "Google AdMob displays non-intrusive ads so every PDF tool remains 100% free. You can manage ad privacy consent anytime via the User Messaging Platform (UMP) options in Profile.\n\n" +
            "4. Optional Generative AI Processing\n" +
            "When 'Enable generative AI features' is turned ON and you explicitly approve a document, extracted text excerpts are processed via Firebase AI Logic (Gemini) solely to fulfill your request. Turning AI OFF blocks all external AI transmissions.\n\n" +
            "5. Diagnostics & Controls\n" +
            "You can turn off usage analytics, control crash reporting, clear temporary caches, revoke cloud tokens, or exercise 'Do Not Sell or Share My Personal Information' at any time."

    const val COPYRIGHT_STATEMENT =
        "Copyright © 2026 Mr PaperPilot PDF Suite Developers. All rights reserved. Mr PaperPilot and the red geometric M logo are original trademarks of Mr PaperPilot. All other third-party names and trademarks are the property of their respective owners."
}

private enum class LegalModalType(val title: String) {
    TERMS("Terms of Use"),
    PRIVACY("Privacy Policy"),
    DO_NOT_SELL("Do Not Sell or Share My Personal Information"),
    THIRD_PARTY("Third-Party Notices"),
    OPEN_SOURCE("Open-Source Licenses")
}

/**
 * MODULE 2: About PaperPilot screen inspired by the uploaded reference layout.
 * Displays live installed APK version/build info, working Legal & Privacy controls,
 * real Third-Party Notices & Open-Source Licenses, and original PaperPilot copyright footer.
 */
@Composable
fun AboutPaperPilotScreen(
    doNotSellPersonalInfo: Boolean,
    onSetDoNotSellPersonalInfo: (Boolean) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val versionInfo = remember(context) { PaperPilotLegalCatalog.readInstalledVersion(context) }
    var activeModal by remember { mutableStateOf<LegalModalType?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("about_paperpilot_screen")
    ) {
        // Clean Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 6.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("about_back_button")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Text(
                text = "About Mr PaperPilot",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 6.dp)
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            // ABOUT SECTION
            item {
                AboutSectionHeader("About")
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(horizontal = 18.dp, vertical = 14.dp)
                        .testTag("about_version_section"),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "${versionInfo.appName} — Version ${versionInfo.versionName}.${versionInfo.versionCode}",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "Build ${versionInfo.versionCode} • ${versionInfo.buildType} • Package ${versionInfo.packageName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }

            // LEGAL SECTION
            item {
                Spacer(Modifier.height(12.dp))
                AboutSectionHeader("Legal")
                LegalLinkRow(
                    title = "Terms of Use",
                    testTag = "legal_terms_row",
                    onClick = { activeModal = LegalModalType.TERMS }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                LegalLinkRow(
                    title = "Privacy Policy",
                    testTag = "legal_privacy_row",
                    onClick = { activeModal = LegalModalType.PRIVACY }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                LegalLinkRow(
                    title = "Do Not Sell or Share My Personal Information",
                    subtitle = if (doNotSellPersonalInfo) "Opt-out active (enabled)" else "Manage data sharing preference",
                    testTag = "legal_do_not_sell_row",
                    onClick = { activeModal = LegalModalType.DO_NOT_SELL }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                LegalLinkRow(
                    title = "Third-Party Notices",
                    testTag = "legal_third_party_row",
                    onClick = { activeModal = LegalModalType.THIRD_PARTY }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                LegalLinkRow(
                    title = "Open-Source Licenses",
                    subtitle = "${PaperPilotLegalCatalog.openSourceLibraries.size} included libraries",
                    testTag = "legal_open_source_row",
                    onClick = { activeModal = LegalModalType.OPEN_SOURCE }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }

            // FOOTER
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 22.dp)
                        .testTag("about_copyright_footer"),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = PaperPilotLegalCatalog.COPYRIGHT_STATEMENT,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Developed by PaperPilot Engineering • Installed Version ${versionInfo.versionName} (Build ${versionInfo.versionCode})",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    activeModal?.let { modal ->
        AlertDialog(
            onDismissRequest = { activeModal = null },
            title = { Text(modal.title, fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    when (modal) {
                        LegalModalType.TERMS -> {
                            Text(PaperPilotLegalCatalog.TERMS_OF_USE_TEXT, style = MaterialTheme.typography.bodySmall)
                        }
                        LegalModalType.PRIVACY -> {
                            Text(PaperPilotLegalCatalog.PRIVACY_POLICY_TEXT, style = MaterialTheme.typography.bodySmall)
                        }
                        LegalModalType.DO_NOT_SELL -> {
                            Text(
                                "PaperPilot does not sell your personal data or PDF documents to third-party data brokers. " +
                                    "You can enable this preference below to ensure optional analytics and personalization signals stay strictly disabled.",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    "Opt out of data sharing",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Switch(
                                    checked = doNotSellPersonalInfo,
                                    onCheckedChange = onSetDoNotSellPersonalInfo,
                                    modifier = Modifier.testTag("do_not_sell_switch")
                                )
                            }
                        }
                        LegalModalType.THIRD_PARTY,
                        LegalModalType.OPEN_SOURCE -> {
                            PaperPilotLegalCatalog.openSourceLibraries.forEach { lib ->
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(lib.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Text(lib.license, style = MaterialTheme.typography.labelSmall, color = AcrobatBlueLink)
                                    Text(lib.purpose, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { activeModal = null }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun AboutSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 10.dp)
    )
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun LegalLinkRow(
    title: String,
    subtitle: String? = null,
    testTag: String,
    onClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 16.dp)
            .testTag(testTag),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = AcrobatBlueLink,
            fontWeight = FontWeight.Medium
        )
        if (!subtitle.isNullOrBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
