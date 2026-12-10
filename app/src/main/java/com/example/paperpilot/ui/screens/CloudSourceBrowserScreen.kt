package com.example.paperpilot.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.paperpilot.cloud.CloudFileItem
import com.example.paperpilot.cloud.CloudProviderConnectionStatus
import com.example.paperpilot.cloud.CloudProviderId
import com.example.paperpilot.data.local.LocalDocumentEntity
import com.example.paperpilot.engine.PdfEngineCore
import com.example.paperpilot.ui.viewmodel.CloudTransferState
import com.example.ui.theme.PaperIndigo
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusCrimson
import com.example.ui.theme.StatusEmerald

/**
 * Unified cloud storage & Gmail attachment browser supporting:
 * - Google Drive (OAuth 2.0 PKCE, browse/folders, search, upload, download, preview, create folder, rename, delete, revoke)
 * - Dropbox (OAuth 2.0 PKCE, browse/folders, global search, upload, download, preview, create folder, rename, delete, revoke)
 * - Android System Picker (SAF fallback available at all times without OAuth)
 * - PDFs from Emails / Gmail (least-privilege read-only attachment search, preview, download & open)
 * - PaperPilot Cloud Storage (Firestore synced documents + local cloud cache)
 */
@Composable
fun CloudSourceBrowserScreen(
    provider: CloudProviderId,
    connectionStatus: CloudProviderConnectionStatus,
    items: List<CloudFileItem>,
    localDocuments: List<LocalDocumentEntity>,
    isLoading: Boolean,
    errorMessage: String?,
    successMessage: String? = null,
    transferState: CloudTransferState? = null,
    onBack: () -> Unit,
    onSwitchProvider: (CloudProviderId) -> Unit = {},
    onConnectOAuth: (CloudProviderId) -> Unit,
    onDisconnectRevoke: (CloudProviderId) -> Unit,
    onRefreshFiles: (CloudProviderId, query: String, folderId: String) -> Unit,
    onDownloadAndOpen: (CloudFileItem) -> Unit,
    onDownloadMultiple: (List<CloudFileItem>) -> Unit = {},
    onUploadLocalPdf: (CloudProviderId, LocalDocumentEntity, targetFolderId: String) -> Unit,
    onCreateFolder: (CloudProviderId, folderName: String, parentFolderId: String) -> Unit = { _, _, _ -> },
    onRenameItem: (CloudProviderId, CloudFileItem, newName: String, currentFolderId: String) -> Unit = { _, _, _, _ -> },
    onDeleteItems: (CloudProviderId, List<CloudFileItem>, currentFolderId: String) -> Unit = { _, _, _ -> },
    onBrowseViaSystemPicker: () -> Unit,
    onOpenConfigDiagnostics: () -> Unit = {},
    onDismissFeedback: () -> Unit = {},
    onOpenSignIn: () -> Unit
) {
    val folderStack = remember(provider) { mutableStateListOf<Pair<String, String>>() }
    var searchQuery by remember(provider) { mutableStateOf("") }
    var showUploadPicker by remember { mutableStateOf(false) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var previewItem by remember { mutableStateOf<CloudFileItem?>(null) }
    var renameTarget by remember { mutableStateOf<CloudFileItem?>(null) }
    var deleteTargets by remember { mutableStateOf<List<CloudFileItem>>(emptyList()) }
    var selectionMode by remember(provider) { mutableStateOf(false) }
    val selectedIds = remember(provider) { mutableStateListOf<String>() }

    val currentFolderId = folderStack.lastOrNull()?.first.orEmpty()
    val currentFolderLabel = folderStack.lastOrNull()?.second
        ?: if (provider == CloudProviderId.DROPBOX) "/PaperPilot" else "My Drive"
    val supportsFullManagement = provider == CloudProviderId.GOOGLE_DRIVE || provider == CloudProviderId.DROPBOX
    val showUnifiedSwitcher = provider == CloudProviderId.GOOGLE_DRIVE || provider == CloudProviderId.DROPBOX

    BackHandler {
        when {
            selectionMode -> {
                selectionMode = false
                selectedIds.clear()
            }
            folderStack.isNotEmpty() -> {
                folderStack.removeAt(folderStack.lastIndex)
                onRefreshFiles(provider, searchQuery, folderStack.lastOrNull()?.first.orEmpty())
            }
            else -> onBack()
        }
    }

    LaunchedEffect(provider, connectionStatus.isConnected) {
        selectionMode = false
        selectedIds.clear()
        if (connectionStatus.isConnected || provider == CloudProviderId.PAPERPILOT_CLOUD) {
            onRefreshFiles(provider, "", "")
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("cloud_browser_${provider.oauthCallbackPath}"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header bar
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = {
                        if (folderStack.isNotEmpty()) {
                            folderStack.removeAt(folderStack.lastIndex)
                            onRefreshFiles(provider, searchQuery, folderStack.lastOrNull()?.first.orEmpty())
                        } else {
                            onBack()
                        }
                    },
                    modifier = Modifier.testTag("cloud_browser_back")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = folderStack.lastOrNull()?.second ?: provider.displayName,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val accountSubtitle = buildString {
                        if (connectionStatus.accountName.isNotBlank()) {
                            append(connectionStatus.accountName)
                            if (connectionStatus.accountEmail.isNotBlank()) append(" • ")
                        }
                        append(connectionStatus.accountEmail.ifBlank { connectionStatus.statusDetail })
                    }
                    Text(
                        text = accountSubtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (supportsFullManagement && connectionStatus.isConnected && items.isNotEmpty()) {
                    IconButton(
                        onClick = {
                            selectionMode = !selectionMode
                            if (!selectionMode) selectedIds.clear()
                        },
                        modifier = Modifier.testTag("cloud_toggle_selection")
                    ) {
                        Icon(
                            imageVector = if (selectionMode) Icons.Filled.Close else Icons.Filled.SelectAll,
                            contentDescription = if (selectionMode) "Exit selection" else "Select files"
                        )
                    }
                }
                if (connectionStatus.isConnected || provider == CloudProviderId.PAPERPILOT_CLOUD) {
                    IconButton(
                        onClick = { onRefreshFiles(provider, searchQuery, currentFolderId) },
                        enabled = !isLoading,
                        modifier = Modifier.testTag("cloud_browser_refresh")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Refresh")
                    }
                }
            }
        }

        // Unified Cloud Storage Provider Switcher (Google Drive | Dropbox | System Picker)
        if (showUnifiedSwitcher) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().testTag("cloud_unified_provider_bar"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = provider == CloudProviderId.GOOGLE_DRIVE,
                        onClick = {
                            if (provider != CloudProviderId.GOOGLE_DRIVE) {
                                onSwitchProvider(CloudProviderId.GOOGLE_DRIVE)
                            }
                        },
                        label = { Text("Google Drive") },
                        leadingIcon = { Icon(Icons.Filled.CloudQueue, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("cloud_switch_google_drive")
                    )
                    FilterChip(
                        selected = provider == CloudProviderId.DROPBOX,
                        onClick = {
                            if (provider != CloudProviderId.DROPBOX) {
                                onSwitchProvider(CloudProviderId.DROPBOX)
                            }
                        },
                        label = { Text("Dropbox") },
                        leadingIcon = { Icon(Icons.Filled.Cloud, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("cloud_switch_dropbox")
                    )
                    FilterChip(
                        selected = false,
                        onClick = onBrowseViaSystemPicker,
                        label = { Text("Picker") },
                        leadingIcon = { Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("cloud_switch_system_picker")
                    )
                }
            }
        }

        // Connection, Account Info & Actions Card
        item {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (connectionStatus.isConnected) Icons.Filled.Security else Icons.Filled.CloudOff,
                            contentDescription = null,
                            tint = if (connectionStatus.isConnected) StatusEmerald else PaperIndigo,
                            modifier = Modifier.size(20.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = when {
                                    provider == CloudProviderId.GMAIL_ATTACHMENTS && connectionStatus.isConnected ->
                                        "Connected via read-only Gmail OAuth"
                                    connectionStatus.isConnected ->
                                        "Connected to ${provider.displayName} (OAuth 2.0 PKCE)"
                                    connectionStatus.isExpiredOrRevoked ->
                                        "Session expired — reconnect required"
                                    !connectionStatus.isOAuthConfigured && provider != CloudProviderId.PAPERPILOT_CLOUD ->
                                        "${provider.displayName} OAuth setup required"
                                    else ->
                                        "Ready to connect ${provider.displayName}"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (connectionStatus.isConnected &&
                                (connectionStatus.accountName.isNotBlank() || connectionStatus.accountEmail.isNotBlank())
                            ) {
                                Text(
                                    text = listOf(connectionStatus.accountName, connectionStatus.accountEmail)
                                        .filter { it.isNotBlank() }
                                        .joinToString(" • "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = when {
                                connectionStatus.isConnected -> StatusEmerald.copy(alpha = 0.14f)
                                connectionStatus.isExpiredOrRevoked -> StatusCrimson.copy(alpha = 0.14f)
                                !connectionStatus.isOAuthConfigured -> StatusAmber.copy(alpha = 0.16f)
                                else -> PaperIndigo.copy(alpha = 0.12f)
                            }
                        ) {
                            Text(
                                text = when {
                                    connectionStatus.isConnected -> "Connected"
                                    connectionStatus.isExpiredOrRevoked -> "Expired"
                                    !connectionStatus.isOAuthConfigured -> "Needs Secret"
                                    else -> "Not Linked"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = when {
                                    connectionStatus.isConnected -> StatusEmerald
                                    connectionStatus.isExpiredOrRevoked -> StatusCrimson
                                    !connectionStatus.isOAuthConfigured -> StatusAmber
                                    else -> PaperIndigo
                                },
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    if (provider == CloudProviderId.GMAIL_ATTACHMENTS) {
                        Text(
                            "PaperPilot requests only read-only Gmail access to find PDF attachments. We never ask for or store your Gmail password.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else if (!connectionStatus.isOAuthConfigured && provider != CloudProviderId.PAPERPILOT_CLOUD) {
                        val secretKey = if (provider == CloudProviderId.DROPBOX) "DROPBOX_APP_KEY" else "GOOGLE_DRIVE_CLIENT_ID"
                        Text(
                            text = "Add $secretKey in the AI Studio Secrets panel (or GitHub Actions Secrets) to enable direct OAuth 2.0 PKCE sign-in. You can still browse ${provider.displayName} immediately using Android System Picker below.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // Primary connect / disconnect / picker action row
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (provider == CloudProviderId.PAPERPILOT_CLOUD && !connectionStatus.isConnected) {
                            Button(
                                onClick = onOpenSignIn,
                                modifier = Modifier.weight(1f).testTag("cloud_sign_in_button")
                            ) {
                                Text("Sign In with Google")
                            }
                        } else if (!connectionStatus.isConnected && provider != CloudProviderId.PAPERPILOT_CLOUD) {
                            Button(
                                onClick = { onConnectOAuth(provider) },
                                enabled = !isLoading,
                                modifier = Modifier.weight(1f).testTag("cloud_connect_oauth_button")
                            ) {
                                Text(
                                    when {
                                        connectionStatus.isExpiredOrRevoked -> "Reconnect"
                                        provider == CloudProviderId.DROPBOX -> "Connect Dropbox"
                                        provider == CloudProviderId.GOOGLE_DRIVE -> "Connect Drive"
                                        else -> "Connect OAuth"
                                    }
                                )
                            }
                        } else if (connectionStatus.isConnected && provider != CloudProviderId.PAPERPILOT_CLOUD) {
                            if (supportsFullManagement) {
                                Button(
                                    onClick = { showUploadPicker = true },
                                    enabled = !isLoading && transferState == null,
                                    modifier = Modifier.weight(1f).testTag("cloud_upload_pdf_button")
                                ) {
                                    Icon(Icons.Filled.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Upload PDF")
                                }
                            }
                            OutlinedButton(
                                onClick = { onDisconnectRevoke(provider) },
                                enabled = !isLoading,
                                modifier = Modifier.weight(1f).testTag("cloud_revoke_button")
                            ) {
                                Icon(Icons.Filled.LinkOff, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Disconnect", color = StatusCrimson)
                            }
                        }

                        if (provider != CloudProviderId.PAPERPILOT_CLOUD) {
                            OutlinedButton(
                                onClick = onBrowseViaSystemPicker,
                                modifier = Modifier.weight(1f).testTag("cloud_system_picker_fallback")
                            ) {
                                Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("System Picker")
                            }
                        }
                    }

                    // Secondary management toolbar when connected (New Folder) or Setup link when unconfigured
                    if (connectionStatus.isConnected && supportsFullManagement) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { showCreateFolderDialog = true },
                                enabled = !isLoading,
                                modifier = Modifier.weight(1f).testTag("cloud_create_folder_button")
                            ) {
                                Icon(Icons.Filled.CreateNewFolder, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("New Folder")
                            }
                        }
                    } else if (!connectionStatus.isOAuthConfigured && provider != CloudProviderId.PAPERPILOT_CLOUD) {
                        TextButton(
                            onClick = onOpenConfigDiagnostics,
                            modifier = Modifier.align(Alignment.End).testTag("cloud_open_config_diagnostics")
                        ) {
                            Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("View OAuth & Secrets Checklist")
                        }
                    }
                }
            }
        }

        // Live Upload / Download Progress Card
        if (transferState != null) {
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = PaperIndigo.copy(alpha = 0.08f),
                    border = BorderStroke(1.dp, PaperIndigo.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth().testTag("cloud_transfer_progress_card")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = if (transferState.isUpload) Icons.Filled.CloudUpload else Icons.Filled.CloudDownload,
                                    contentDescription = null,
                                    tint = PaperIndigo,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = transferState.label,
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = "${(transferState.progress * 100).toInt().coerceIn(0, 100)}%",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = PaperIndigo
                            )
                        }
                        LinearProgressIndicator(
                            progress = { transferState.progress.coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        // Inline Success Banner
        if (!successMessage.isNullOrBlank()) {
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = StatusEmerald.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, StatusEmerald.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth().testTag("cloud_success_banner")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = StatusEmerald, modifier = Modifier.size(18.dp))
                        Text(
                            text = successMessage,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = onDismissFeedback, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Filled.Close, contentDescription = "Dismiss", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }

        // Inline Error Banner
        if (!errorMessage.isNullOrBlank()) {
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = StatusAmber.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, StatusAmber.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth().testTag("cloud_error_banner")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = onDismissFeedback, modifier = Modifier.size(28.dp)) {
                            Icon(Icons.Filled.Close, contentDescription = "Dismiss", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }

        // Folder Breadcrumb Trail
        if (folderStack.isNotEmpty() && connectionStatus.isConnected) {
            item {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().testTag("cloud_breadcrumbs")
                ) {
                    item {
                        TextButton(onClick = {
                            folderStack.clear()
                            onRefreshFiles(provider, searchQuery, "")
                        }) {
                            Text(if (provider == CloudProviderId.DROPBOX) "Dropbox" else "My Drive")
                        }
                    }
                    itemsIndexed(folderStack) { index, (_, name) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("/", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            TextButton(onClick = {
                                while (folderStack.size > index + 1) {
                                    folderStack.removeAt(folderStack.lastIndex)
                                }
                                onRefreshFiles(provider, searchQuery, folderStack.last().first)
                            }) {
                                Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }

        // Multi-Select Batch Action Bar
        if (selectionMode && selectedIds.isNotEmpty()) {
            item {
                val chosenItems = items.filter { it.id in selectedIds }
                val downloadableCount = chosenItems.count { !it.isFolder }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth().testTag("cloud_selection_action_bar")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "${chosenItems.size} selected",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        if (downloadableCount > 0) {
                            OutlinedButton(
                                onClick = {
                                    onDownloadMultiple(chosenItems)
                                    selectionMode = false
                                    selectedIds.clear()
                                },
                                modifier = Modifier.testTag("cloud_batch_download")
                            ) {
                                Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Download")
                            }
                        }
                        OutlinedButton(
                            onClick = { deleteTargets = chosenItems },
                            modifier = Modifier.testTag("cloud_batch_delete")
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = null, tint = StatusCrimson, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Delete", color = StatusCrimson)
                        }
                    }
                }
            }
        }

        // Search Bar when connected or browsing PaperPilot Cloud
        if (connectionStatus.isConnected || provider == CloudProviderId.PAPERPILOT_CLOUD) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = {
                                    searchQuery = ""
                                    onRefreshFiles(provider, "", currentFolderId)
                                }) {
                                    Icon(Icons.Filled.Close, contentDescription = "Clear search")
                                }
                            }
                        },
                        placeholder = {
                            Text(
                                if (provider == CloudProviderId.GMAIL_ATTACHMENTS) "Search email PDF attachments…"
                                else "Search files & folders in ${provider.displayName}…"
                            )
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).testTag("cloud_search_input")
                    )
                    Button(
                        onClick = { onRefreshFiles(provider, searchQuery, currentFolderId) },
                        enabled = !isLoading,
                        modifier = Modifier.testTag("cloud_search_submit")
                    ) {
                        Text("Find")
                    }
                }
            }
        }

        // File List / Loading / Empty states
        if (isLoading) {
            item {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }
        } else if (items.isEmpty() && (connectionStatus.isConnected || provider == CloudProviderId.PAPERPILOT_CLOUD)) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (provider == CloudProviderId.GMAIL_ATTACHMENTS) {
                                "No PDF email attachments found."
                            } else {
                                "No folders or PDF files found here."
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Upload a PDF, create a new folder, try a different search, or use Android System Picker.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(items, key = { it.id }) { item ->
                val isSelected = item.id in selectedIds
                var menuExpanded by remember(item.id) { mutableStateOf(false) }

                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSelected) {
                            PaperIndigo.copy(alpha = 0.08f)
                        } else {
                            MaterialTheme.colorScheme.surface
                        }
                    ),
                    border = BorderStroke(
                        1.dp,
                        if (isSelected) PaperIndigo else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            when {
                                selectionMode -> {
                                    if (isSelected) selectedIds.remove(item.id) else selectedIds.add(item.id)
                                }
                                item.isFolder -> {
                                    folderStack.add(item.id to item.name)
                                    onRefreshFiles(provider, "", item.id)
                                }
                                else -> previewItem = item
                            }
                        }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        if (selectionMode) {
                            Icon(
                                imageVector = if (isSelected) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
                                contentDescription = if (isSelected) "Selected" else "Not selected",
                                tint = if (isSelected) PaperIndigo else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Icon(
                            imageVector = when {
                                item.isFolder -> Icons.Filled.Folder
                                provider == CloudProviderId.GMAIL_ATTACHMENTS -> Icons.Filled.AttachFile
                                else -> Icons.Filled.PictureAsPdf
                            },
                            contentDescription = null,
                            tint = if (item.isFolder) PaperIndigo else StatusCrimson,
                            modifier = Modifier.size(26.dp)
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = item.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (item.senderEmail.isNotBlank()) {
                                Text(
                                    text = "From: ${item.senderEmail}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            val meta = buildList {
                                if (item.isFolder) add("Folder")
                                if (item.sizeBytes > 0L) add(PdfEngineCore.formatBytes(item.sizeBytes))
                                if (item.modifiedLabel.isNotBlank()) add(item.modifiedLabel)
                            }.joinToString(" • ")
                            if (meta.isNotBlank()) {
                                Text(
                                    text = meta,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (!selectionMode && !item.isFolder) {
                            IconButton(onClick = { onDownloadAndOpen(item) }) {
                                Icon(Icons.Filled.CloudDownload, contentDescription = "Download and open PDF", tint = PaperIndigo)
                            }
                        }
                        if (!selectionMode && supportsFullManagement && connectionStatus.isConnected) {
                            Box {
                                IconButton(
                                    onClick = { menuExpanded = true },
                                    modifier = Modifier.testTag("cloud_item_menu_${item.id}")
                                ) {
                                    Icon(Icons.Filled.MoreVert, contentDescription = "More actions")
                                }
                                DropdownMenu(
                                    expanded = menuExpanded,
                                    onDismissRequest = { menuExpanded = false }
                                ) {
                                    if (!item.isFolder) {
                                        DropdownMenuItem(
                                            text = { Text("Preview & Details") },
                                            leadingIcon = { Icon(Icons.Filled.PictureAsPdf, contentDescription = null) },
                                            onClick = {
                                                menuExpanded = false
                                                previewItem = item
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Download & Open") },
                                            leadingIcon = { Icon(Icons.Filled.CloudDownload, contentDescription = null) },
                                            onClick = {
                                                menuExpanded = false
                                                onDownloadAndOpen(item)
                                            }
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text("Rename") },
                                        leadingIcon = { Icon(Icons.Filled.DriveFileRenameOutline, contentDescription = null) },
                                        onClick = {
                                            menuExpanded = false
                                            renameTarget = item
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Delete", color = StatusCrimson) },
                                        leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null, tint = StatusCrimson) },
                                        onClick = {
                                            menuExpanded = false
                                            deleteTargets = listOf(item)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Preview & Details Dialog (Drive, Dropbox, Gmail, PaperPilot Cloud)
    previewItem?.let { target ->
        CloudFilePreviewDialog(
            item = target,
            supportsManagement = supportsFullManagement && connectionStatus.isConnected,
            onDismiss = { previewItem = null },
            onDownloadAndOpen = onDownloadAndOpen,
            onRequestRename = { renameTarget = it },
            onRequestDelete = { deleteTargets = listOf(it) }
        )
    }

    // Upload Local PDF Dialog
    if (showUploadPicker) {
        CloudUploadPickerDialog(
            provider = provider,
            currentFolderLabel = currentFolderLabel,
            localDocuments = localDocuments,
            onDismiss = { showUploadPicker = false },
            onSelectDocument = { doc ->
                showUploadPicker = false
                onUploadLocalPdf(provider, doc, currentFolderId)
            }
        )
    }

    // Create Folder Dialog
    if (showCreateFolderDialog) {
        CloudCreateFolderDialog(
            provider = provider,
            onDismiss = { showCreateFolderDialog = false },
            onCreate = { folderName ->
                showCreateFolderDialog = false
                onCreateFolder(provider, folderName, currentFolderId)
            }
        )
    }

    // Rename Dialog
    renameTarget?.let { target ->
        CloudRenameItemDialog(
            item = target,
            onDismiss = { renameTarget = null },
            onConfirmRename = { newName ->
                renameTarget = null
                onRenameItem(provider, target, newName, currentFolderId)
            }
        )
    }

    // Delete Confirmation Dialog
    if (deleteTargets.isNotEmpty()) {
        CloudDeleteConfirmDialog(
            provider = provider,
            items = deleteTargets,
            onDismiss = { deleteTargets = emptyList() },
            onConfirmDelete = {
                val targets = deleteTargets
                deleteTargets = emptyList()
                selectionMode = false
                selectedIds.clear()
                onDeleteItems(provider, targets, currentFolderId)
            }
        )
    }
}
