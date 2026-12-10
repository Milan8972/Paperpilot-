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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import com.example.ui.theme.PaperIndigo
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusCrimson
import com.example.ui.theme.StatusEmerald

/**
 * Full-featured cloud & Gmail PDF attachment browser supporting:
 * - Google Drive (browse, search PDFs, download & open, upload/save a copy, revoke/reconnect)
 * - Dropbox (browse folders/files, download & open, upload)
 * - PDFs from Emails / Gmail (least-privilege read-only attachment search, sender/date/preview, download & open)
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
    onBack: () -> Unit,
    onConnectOAuth: (CloudProviderId) -> Unit,
    onDisconnectRevoke: (CloudProviderId) -> Unit,
    onRefreshFiles: (CloudProviderId, query: String, folderId: String) -> Unit,
    onDownloadAndOpen: (CloudFileItem) -> Unit,
    onUploadLocalPdf: (CloudProviderId, LocalDocumentEntity) -> Unit,
    onBrowseViaSystemPicker: () -> Unit,
    onOpenSignIn: () -> Unit
) {
    val folderStack = remember(provider) { mutableStateListOf<Pair<String, String>>() } // id/path -> name
    var searchQuery by remember(provider) { mutableStateOf("") }
    var showUploadPicker by remember { mutableStateOf(false) }
    var previewEmailItem by remember { mutableStateOf<CloudFileItem?>(null) }

    val currentFolderId = folderStack.lastOrNull()?.first.orEmpty()

    BackHandler {
        if (folderStack.isNotEmpty()) {
            folderStack.removeAt(folderStack.lastIndex)
            onRefreshFiles(provider, searchQuery, folderStack.lastOrNull()?.first.orEmpty())
        } else {
            onBack()
        }
    }

    LaunchedEffect(provider, connectionStatus.isConnected) {
        if (connectionStatus.isConnected || provider == CloudProviderId.PAPERPILOT_CLOUD) {
            onRefreshFiles(provider, "", "")
        }
    }

    val supportsUpload = provider in setOf(
        CloudProviderId.GOOGLE_DRIVE,
        CloudProviderId.DROPBOX
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("cloud_browser_${provider.oauthCallbackPath}"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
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
                    Text(
                        text = connectionStatus.statusDetail,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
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

        // Security & Connection Card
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
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (connectionStatus.isConnected) Icons.Filled.Security else Icons.Filled.CloudOff,
                            contentDescription = null,
                            tint = if (connectionStatus.isConnected) StatusEmerald else PaperIndigo,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = when {
                                provider == CloudProviderId.GMAIL_ATTACHMENTS && connectionStatus.isConnected ->
                                    "Connected via read-only Gmail OAuth (no password stored)"
                                connectionStatus.isConnected ->
                                    "Connected via encrypted OAuth 2.0 (PKCE)"
                                connectionStatus.isExpiredOrRevoked ->
                                    "Authorization expired or revoked — reconnect required"
                                else ->
                                    "Not connected yet"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    if (provider == CloudProviderId.GMAIL_ATTACHMENTS) {
                        Text(
                            "PaperPilot requests only read-only Gmail access to find PDF attachments. We never ask for or store your Gmail password.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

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
                                Text(if (connectionStatus.isExpiredOrRevoked) "Reconnect" else "Connect OAuth")
                            }
                        } else if (connectionStatus.isConnected && provider != CloudProviderId.PAPERPILOT_CLOUD) {
                            if (supportsUpload) {
                                Button(
                                    onClick = { showUploadPicker = true },
                                    enabled = !isLoading,
                                    modifier = Modifier.weight(1f).testTag("cloud_upload_pdf_button")
                                ) {
                                    Icon(Icons.Filled.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Upload PDF")
                                }
                            }
                            OutlinedButton(
                                onClick = { onDisconnectRevoke(provider) },
                                modifier = Modifier.weight(1f).testTag("cloud_revoke_button")
                            ) {
                                Icon(Icons.Filled.LinkOff, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Revoke", color = StatusCrimson)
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
                }
            }
        }

        if (!errorMessage.isNullOrBlank()) {
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = StatusAmber.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, StatusAmber.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp)
                    )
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
                        placeholder = {
                            Text(
                                if (provider == CloudProviderId.GMAIL_ATTACHMENTS) "Search email PDF attachments…"
                                else "Search PDFs in ${provider.displayName}…"
                            )
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).testTag("cloud_search_input")
                    )
                    Button(
                        onClick = { onRefreshFiles(provider, searchQuery, currentFolderId) },
                        modifier = Modifier.testTag("cloud_search_submit")
                    ) {
                        Text("Find")
                    }
                }
            }
        }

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
                                "No PDF files found in this location."
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Pull to refresh, search a different keyword, or use Android System Picker to import files.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(items, key = { it.id }) { item ->
                Card(
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            when {
                                item.isFolder -> {
                                    folderStack.add(item.id to item.name)
                                    onRefreshFiles(provider, "", item.id)
                                }
                                provider == CloudProviderId.GMAIL_ATTACHMENTS -> previewEmailItem = item
                                else -> onDownloadAndOpen(item)
                            }
                        }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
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
                        if (!item.isFolder) {
                            IconButton(onClick = { onDownloadAndOpen(item) }) {
                                Icon(Icons.Filled.CloudDownload, contentDescription = "Download and open PDF", tint = PaperIndigo)
                            }
                        }
                    }
                }
            }
        }
    }

    // Gmail Attachment Preview Dialog
    previewEmailItem?.let { mail ->
        AlertDialog(
            onDismissRequest = { previewEmailItem = null },
            title = { Text(mail.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (mail.senderEmail.isNotBlank()) {
                        Text("Sender: ${mail.senderEmail}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                    }
                    if (mail.emailSubject.isNotBlank()) {
                        Text("Subject: ${mail.emailSubject}", style = MaterialTheme.typography.bodySmall)
                    }
                    if (mail.modifiedLabel.isNotBlank()) {
                        Text("Date: ${mail.modifiedLabel}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (mail.emailSnippet.isNotBlank()) {
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        Text(mail.emailSnippet, style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { previewEmailItem = null }) { Text("Close") }
            },
            confirmButton = {
                Button(onClick = {
                    val target = mail
                    previewEmailItem = null
                    onDownloadAndOpen(target)
                }) {
                    Text("Download & Open PDF")
                }
            }
        )
    }

    // Upload Processed Local PDF Picker Dialog
    if (showUploadPicker) {
        AlertDialog(
            onDismissRequest = { showUploadPicker = false },
            title = { Text("Save a Copy to ${provider.displayName}") },
            text = {
                if (localDocuments.isEmpty()) {
                    Text("No local PDFs available to upload yet.")
                } else {
                    LazyColumn(
                        modifier = Modifier.height(260.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(localDocuments, key = { it.filePath }) { doc ->
                            OutlinedButton(
                                onClick = {
                                    showUploadPicker = false
                                    onUploadLocalPdf(provider, doc)
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(doc.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showUploadPicker = false }) { Text("Cancel") }
            }
        )
    }
}
