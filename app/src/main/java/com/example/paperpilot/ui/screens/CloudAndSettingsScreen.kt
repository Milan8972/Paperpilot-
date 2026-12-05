package com.example.paperpilot.ui.screens

import android.app.Activity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Comment
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Login
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.paperpilot.ads.AdMobConfig
import com.example.paperpilot.ads.PaperPilotAdManager
import com.example.paperpilot.data.firebase.SharedDocumentRecord
import com.example.paperpilot.data.firebase.onGoogleSignInClicked
import com.example.paperpilot.data.firebase.signOutPaperPilot
import com.example.paperpilot.data.local.LocalDocumentEntity
import com.example.paperpilot.data.local.UserPreferences
import com.example.paperpilot.domain.model.ReaderViewMode
import com.example.paperpilot.ui.components.ExplicitConsentDialog
import com.example.paperpilot.ui.components.SectionHeaderRow
import com.example.paperpilot.ui.viewmodel.CloudCollabViewModel
import com.example.paperpilot.ui.viewmodel.CloudListState
import com.example.ui.theme.PaperIndigo
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.ThemeMode
import com.google.firebase.auth.FirebaseUser

/**
 * Account-Free Settings, Privacy, AdMob Consent, About, and strictly Optional Cloud Sync screen.
 * Defaults to Settings & About (zero mandatory accounts).
 */
@Composable
fun CloudAndSettingsScreen(
    currentUser: FirebaseUser?,
    localDocuments: List<LocalDocumentEntity>,
    preferences: UserPreferences,
    isOnline: Boolean,
    initialTab: Int = 0, // 0: Settings & About, 1: Optional Cloud & Sync
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetReaderMode: (ReaderViewMode) -> Unit,
    onUnlockRewardBonus: () -> Unit,
    onClearTempCache: () -> Unit,
    onOpenCloudDrivePicker: () -> Unit = {}
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var selectedTab by remember(initialTab) { mutableIntStateOf(initialTab) }
    var authError by remember { mutableStateOf<String?>(null) }
    var isSigningIn by remember { mutableStateOf(false) }
    var adStatusMessage by remember { mutableStateOf<String?>(null) }

    Column(modifier = Modifier.fillMaxSize().testTag("cloud_settings_screen")) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                label = { Text("Settings & About") },
                modifier = Modifier.testTag("tab_settings_plan")
            )
            FilterChip(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                label = { Text(if (isOnline) "Optional Cloud Sync" else "Cloud (Offline)") },
                modifier = Modifier.testTag("tab_cloud_collab")
            )
        }
        HorizontalDivider()

        if (selectedTab == 0) {
            SettingsAndAboutSection(
                preferences = preferences,
                isOnline = isOnline,
                adStatusMessage = adStatusMessage,
                onSetThemeMode = onSetThemeMode,
                onSetReaderMode = onSetReaderMode,
                onOpenPrivacyConsent = {
                    if (activity != null && isOnline) {
                        PaperPilotAdManager.openPrivacyOptionsForm(activity) { msg ->
                            adStatusMessage = msg
                        }
                    } else {
                        adStatusMessage = "Privacy consent form requires an active internet connection."
                    }
                },
                onWatchRewardedBonus = {
                    PaperPilotAdManager.showRewardedBonusAd(
                        activity = activity,
                        isOnline = isOnline,
                        onRewardEarned = {
                            onUnlockRewardBonus()
                            adStatusMessage = "Reward earned: bonus template pack unlocked locally."
                        },
                        onUnavailable = { msg -> adStatusMessage = msg }
                    )
                },
                onClearTempCache = onClearTempCache
            )
        } else {
            if (!isOnline) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Surface(
                            color = StatusAmber.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, StatusAmber.copy(alpha = 0.4f))
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(Icons.Filled.CloudOff, contentDescription = null, tint = StatusAmber, modifier = Modifier.size(26.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("Offline Mode — Cloud Sync Paused", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Text(
                                        "Cloud backup and review links are optional online features. All 20 local PDF tools continue working offline without an account.",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        }
                    }
                }
            } else if (currentUser == null) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    item {
                        CloudDrivesOverviewCard(
                            isPaperPilotCloudConnected = false,
                            onBrowseCloudDrive = onOpenCloudDrivePicker
                        )
                    }
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Icon(Icons.Filled.CloudDone, contentDescription = null, tint = StatusEmerald, modifier = Modifier.size(28.dp))
                                    Column {
                                        Text("Guest Access Active — No Login Required", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        Text("Cloud-connected & offline-ready without mandatory PaperPilot signup.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                Text(
                                    "Open and save PDFs with Google Drive, OneDrive, and Dropbox directly via the system picker above. Optionally connect Google below if you also want PaperPilot Cloud shared review links, page comments, or e-signature tracking.",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                if (authError != null) {
                                    Text(authError!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                }
                                OutlinedButton(
                                    onClick = {
                                        authError = null
                                        isSigningIn = true
                                        onGoogleSignInClicked(
                                            context = context,
                                            credentialManager = credentialManager,
                                            onAuthSuccess = { isSigningIn = false },
                                            onAuthError = { msg ->
                                                isSigningIn = false
                                                authError = msg
                                            },
                                            onAuthCancelled = { isSigningIn = false },
                                            scope = scope
                                        )
                                    },
                                    enabled = !isSigningIn,
                                    modifier = Modifier.fillMaxWidth().testTag("google_sign_in_button")
                                ) {
                                    Icon(Icons.Filled.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(8.dp))
                                    Text(if (isSigningIn) "Connecting…" else "Optional: Connect Google Cloud Sync")
                                }
                            }
                        }
                    }
                }
            } else {
                key(currentUser.uid) {
                    val cloudVm: CloudCollabViewModel = viewModel(
                        key = currentUser.uid,
                        factory = CloudCollabViewModel.factory(context)
                    )
                    AuthenticatedCloudWorkspace(
                        user = currentUser,
                        localDocuments = localDocuments,
                        cloudVm = cloudVm,
                        onSignOut = { signOutPaperPilot(credentialManager, scope) }
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsAndAboutSection(
    preferences: UserPreferences,
    isOnline: Boolean,
    adStatusMessage: String?,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetReaderMode: (ReaderViewMode) -> Unit,
    onOpenPrivacyConsent: () -> Unit,
    onWatchRewardedBonus: () -> Unit,
    onClearTempCache: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("settings_section_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Appearance & Reader Preferences", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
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
                    HorizontalDivider()
                    Text("Default PDF Reader Layout", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ReaderViewMode.entries.forEach { mode ->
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

        // AdMob Privacy, Consent & Optional Rewarded Bonus Card (Android only)
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.PrivacyTip, contentDescription = null, tint = PaperIndigo)
                        Text("AdMob Privacy & Consent (Android)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        "Status: ${PaperPilotAdManager.consentStatusLabel}\n" +
                            "Mode: ${if (AdMobConfig.IS_TEST_MODE) "Official Google Test Ad Units" else "Production Ad Units"}\n" +
                            "Zero ads are ever shown inside the PDF Reader/Editor canvas, Scanner, OCR, Conversion, Compression, Signing, or Redaction screens.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (adStatusMessage != null) {
                        Text(adStatusMessage, style = MaterialTheme.typography.bodySmall, color = PaperIndigo)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = onOpenPrivacyConsent,
                            enabled = isOnline,
                            modifier = Modifier.weight(1f).testTag("ump_privacy_button")
                        ) { Text("Ad Privacy Options") }
                        OutlinedButton(
                            onClick = onWatchRewardedBonus,
                            enabled = isOnline && !preferences.rewardTemplatesUnlocked,
                            modifier = Modifier.weight(1f).testTag("rewarded_ad_bonus_button")
                        ) {
                            Icon(Icons.Filled.CardGiftcard, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (preferences.rewardTemplatesUnlocked) "Bonus Unlocked" else "Bonus Reward")
                        }
                    }
                }
            }
        }

        // Storage & Cache Management
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Local Storage & Temporary Files", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "Original files are never overwritten without explicit approval. Clear scratch files safely below.",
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

        // About PaperPilot
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.Info, contentDescription = null, tint = StatusEmerald)
                        Text("About PaperPilot", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    Text(
                        "PaperPilot v1.0.0 — One Workspace. Every PDF Tool.\n" +
                            "• Online-Enabled & Cloud-Connected • Guest Access by Default (No Mandatory Login)\n" +
                            "• Core PDF Engine: Apache-2.0 PDFBox-Android + Android PdfRenderer\n" +
                            "• Scanner & OCR: AndroidX CameraX + On-Device ML Kit\n" +
                            "• Online AI Assistant: Firebase AI Logic (Gemini) with Explicit Consent + Offline Fallback\n" +
                            "• Cloud Drives: Optional Google Drive, OneDrive, Dropbox & PaperPilot Cloud\n" +
                            "• Android Advertising: Official Google Mobile Ads SDK + UMP Consent (Android Only)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun AuthenticatedCloudWorkspace(
    user: FirebaseUser,
    localDocuments: List<LocalDocumentEntity>,
    cloudVm: CloudCollabViewModel,
    onSignOut: () -> Unit
) {
    val sharedDocsState by cloudVm.sharedDocuments.collectAsStateWithLifecycle()
    val commentsState by cloudVm.commentsForSelectedDoc.collectAsStateWithLifecycle()
    val selectedDocId by cloudVm.selectedDocId.collectAsStateWithLifecycle()
    val sigRequestsState by cloudVm.signatureRequests.collectAsStateWithLifecycle()
    val workspacesState by cloudVm.workspaces.collectAsStateWithLifecycle()
    val actionMessage by cloudVm.actionMessage.collectAsStateWithLifecycle()

    var selectedLocalDoc by remember(localDocuments) { mutableStateOf(localDocuments.firstOrNull()) }
    var shareAccessMode by remember { mutableStateOf("LINK_COMMENT") }
    var showShareConsent by remember { mutableStateOf(false) }

    var newCommentText by remember { mutableStateOf("") }
    var newCommentPage by remember { mutableStateOf("1") }

    var sigDocTitle by remember(selectedLocalDoc) { mutableStateOf(selectedLocalDoc?.displayName ?: "Service_Agreement.pdf") }
    var sigRecipients by remember { mutableStateOf("legal@example.com, ops@example.com") }

    var wsName by remember { mutableStateOf("") }
    var wsDesc by remember { mutableStateOf("") }

    if (showShareConsent && selectedLocalDoc != null) {
        ExplicitConsentDialog(
            title = stringResource(R.string.consent_cloud_title),
            body = stringResource(R.string.consent_cloud_body),
            confirmLabel = "Share Review Link",
            onConfirm = {
                val doc = selectedLocalDoc!!
                cloudVm.shareDocument(
                    title = doc.displayName,
                    pageCount = doc.pageCount.toLong().coerceAtLeast(1L),
                    accessMode = shareAccessMode,
                    excerpt = "Local PDF (${doc.pageCount} pages) shared for review."
                )
                showShareConsent = false
            },
            onDismiss = { showShareConsent = false }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("authenticated_cloud_list"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Filled.CloudDone, contentDescription = null, tint = StatusEmerald)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(user.displayName ?: "Cloud Sync Connected", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(user.email ?: user.uid, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    OutlinedButton(onClick = onSignOut, modifier = Modifier.testTag("sign_out_button")) {
                        Icon(Icons.Filled.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Disconnect")
                    }
                }
            }
        }

        if (actionMessage != null) {
            item {
                Surface(color = PaperIndigo.copy(alpha = 0.12f), shape = RoundedCornerShape(10.dp)) {
                    Row(modifier = Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(actionMessage!!, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                        TextButton(onClick = { cloudVm.clearMessage() }) { Text("OK") }
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.Share, contentDescription = null, tint = PaperIndigo)
                        Text("Share Document for Review", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(localDocuments, key = { it.filePath }) { doc ->
                            FilterChip(selected = selectedLocalDoc?.filePath == doc.filePath, onClick = { selectedLocalDoc = doc }, label = { Text(doc.displayName) })
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("PRIVATE", "LINK_VIEW", "LINK_COMMENT").forEach { mode ->
                            FilterChip(selected = shareAccessMode == mode, onClick = { shareAccessMode = mode }, label = { Text(mode.replace("_", " ")) })
                        }
                    }
                    Button(
                        onClick = { showShareConsent = true },
                        enabled = selectedLocalDoc != null,
                        modifier = Modifier.fillMaxWidth().testTag("share_cloud_doc_button")
                    ) { Text("Create Secure Review Link") }
                }
            }
        }

        item { SectionHeaderRow(title = "Shared Review Links & Comments") }
        item {
            when (val st = sharedDocsState) {
                CloudListState.Loading -> CircularProgressIndicator(modifier = Modifier.size(24.dp))
                is CloudListState.Error -> Text(st.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                is CloudListState.Success -> {
                    if (st.items.isEmpty()) {
                        Text("No shared review links yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            st.items.forEach { doc ->
                                val isSelected = selectedDocId == doc.id
                                SharedDocReviewCard(
                                    doc = doc,
                                    isSelected = isSelected,
                                    onSelect = { cloudVm.selectDocumentForComments(if (isSelected) null else doc.id) },
                                    onUpdateStatus = { status -> cloudVm.updateReviewStatus(doc.id, status) }
                                )
                                if (isSelected) {
                                    Card(
                                        modifier = Modifier.fillMaxWidth().padding(start = 12.dp),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                                    ) {
                                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Icon(Icons.Filled.Comment, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Text("Page-Anchored Comments", style = MaterialTheme.typography.labelLarge)
                                            }
                                            when (val cst = commentsState) {
                                                CloudListState.Loading -> Text("Loading comments…", style = MaterialTheme.typography.bodySmall)
                                                is CloudListState.Error -> Text(cst.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                                                is CloudListState.Success -> {
                                                    if (cst.items.isEmpty()) Text("No comments yet.", style = MaterialTheme.typography.bodySmall)
                                                    cst.items.forEach { c ->
                                                        Text("p.${c.pageNumber} • ${c.authorName}: ${c.body}", style = MaterialTheme.typography.bodySmall)
                                                    }
                                                }
                                            }
                                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                OutlinedTextField(value = newCommentPage, onValueChange = { newCommentPage = it.filter(Char::isDigit) }, label = { Text("Pg") }, singleLine = true, modifier = Modifier.width(68.dp))
                                                OutlinedTextField(value = newCommentText, onValueChange = { newCommentText = it }, label = { Text("Add review comment") }, singleLine = true, modifier = Modifier.weight(1f))
                                            }
                                            Button(
                                                onClick = {
                                                    cloudVm.addComment(doc, newCommentPage.toLongOrNull() ?: 1L, newCommentText)
                                                    newCommentText = ""
                                                },
                                                enabled = newCommentText.isNotBlank()
                                            ) { Text("Post Comment") }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.Draw, contentDescription = null, tint = PaperIndigo)
                        Text("E-Signature Requests", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    OutlinedTextField(value = sigDocTitle, onValueChange = { sigDocTitle = it }, label = { Text("Document Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = sigRecipients, onValueChange = { sigRecipients = it }, label = { Text("Recipient Emails") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Button(
                        onClick = { cloudVm.createSignatureRequest(sigDocTitle, sigRecipients) },
                        enabled = sigDocTitle.isNotBlank() && sigRecipients.isNotBlank(),
                        modifier = Modifier.fillMaxWidth().testTag("create_sig_request_button")
                    ) { Text("Send Signature Request") }

                    when (val sst = sigRequestsState) {
                        CloudListState.Loading -> CircularProgressIndicator(modifier = Modifier.size(20.dp))
                        is CloudListState.Error -> Text(sst.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        is CloudListState.Success -> {
                            sst.items.forEach { req ->
                                Surface(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f), shape = RoundedCornerShape(10.dp)) {
                                    Row(modifier = Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(req.documentTitle, style = MaterialTheme.typography.labelLarge)
                                            Text("${req.status} • ${req.signedCount}/${req.totalRecipients} signed", style = MaterialTheme.typography.bodySmall)
                                        }
                                        if (req.signedCount < req.totalRecipients) {
                                            TextButton(onClick = { cloudVm.recordSignatureProgress(req) }) { Text("Log Signed") }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.Groups, contentDescription = null, tint = PaperIndigo)
                        Text("Team Workspaces", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    OutlinedTextField(value = wsName, onValueChange = { wsName = it }, label = { Text("Workspace Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = wsDesc, onValueChange = { wsDesc = it }, label = { Text("Description") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Button(
                        onClick = {
                            cloudVm.createWorkspace(wsName, wsDesc)
                            wsName = ""
                            wsDesc = ""
                        },
                        enabled = wsName.isNotBlank(),
                        modifier = Modifier.fillMaxWidth().testTag("create_workspace_button")
                    ) { Text("Create Team Workspace") }

                    when (val wst = workspacesState) {
                        CloudListState.Loading -> CircularProgressIndicator(modifier = Modifier.size(20.dp))
                        is CloudListState.Error -> Text(wst.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        is CloudListState.Success -> {
                            wst.items.forEach { ws ->
                                Text("• ${ws.name} — ${ws.description.ifBlank { "Shared workspace" }}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SharedDocReviewCard(
    doc: SharedDocumentRecord,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onUpdateStatus: (String) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onSelect),
        border = BorderStroke(1.dp, if (isSelected) PaperIndigo else MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(doc.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                Surface(color = PaperIndigo.copy(alpha = 0.14f), shape = RoundedCornerShape(6.dp)) {
                    Text(doc.reviewStatus, style = MaterialTheme.typography.labelSmall, color = PaperIndigo, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                }
            }
            Text("Link token: ${doc.shareToken} • ${doc.accessMode}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = onSelect) { Text(if (isSelected) "Hide Comments" else "Comments") }
                if (doc.reviewStatus != "IN_REVIEW") TextButton(onClick = { onUpdateStatus("IN_REVIEW") }) { Text("In Review") }
                if (doc.reviewStatus != "APPROVED") TextButton(onClick = { onUpdateStatus("APPROVED") }) { Text("Approve") }
            }
        }
    }
}

/** Tool 18: Cloud Drives provider status rows matching the 20-Tool Reference Sheet (account-free SAF access) */
@Composable
private fun CloudDrivesOverviewCard(
    isPaperPilotCloudConnected: Boolean,
    onBrowseCloudDrive: () -> Unit
) {
    val providers = listOf(
        Triple("Google Drive", "Ready via System Picker", true),
        Triple("OneDrive", "Ready via System Picker", true),
        Triple("Dropbox", "Ready via System Picker", true),
        Triple("PaperPilot Cloud", if (isPaperPilotCloudConnected) "Connected" else "Optional · Local Mode", isPaperPilotCloudConnected)
    )
    Card(
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().testTag("cloud_drives_card")
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Cloud Drives (Tool 18)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                "Open and save PDFs directly from installed cloud drive providers with Android's Storage Access Framework—no PaperPilot login required.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            providers.forEach { (name, status, active) ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().clickable(onClick = onBrowseCloudDrive)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(
                                if (active) Icons.Filled.CloudDone else Icons.Filled.CloudOff,
                                contentDescription = null,
                                tint = if (active) StatusEmerald else PaperIndigo,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        }
                        Surface(
                            color = if (active) StatusEmerald.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                status,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (active) StatusEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }
            OutlinedButton(
                onClick = onBrowseCloudDrive,
                modifier = Modifier.fillMaxWidth().testTag("browse_cloud_drives_button")
            ) { Text("Open PDF from Cloud Drive Picker") }
        }
    }
}

