package com.example.paperpilot.ui.screens

import android.os.StatFs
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.paperpilot.auth.PaperPilotUser
import com.example.paperpilot.cloud.CloudFileItem
import com.example.paperpilot.cloud.CloudProviderConnectionStatus
import com.example.paperpilot.cloud.CloudProviderId
import com.example.paperpilot.data.local.LocalDocumentEntity
import com.example.paperpilot.data.local.ProcessingJobEntity
import com.example.paperpilot.engine.PdfEngineCore
import com.example.paperpilot.ui.components.PaperPilotAppTopBar
import com.example.paperpilot.ui.components.PdfThumbnailBox
import com.example.paperpilot.ui.viewmodel.CloudTransferState
import com.example.ui.theme.PaperIndigo
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusCrimson
import com.example.ui.theme.StatusEmerald
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * MODULE 1: Complete PaperPilot Files Screen:
 * Header: PaperPilot logo, Search icon, User profile icon, Files heading.
 * 8 File Sources: On This Device, Photos (with reorder-to-PDF), Google Drive, OneDrive,
 * Dropbox, PDFs from Emails (Gmail), Browse More Files, and PaperPilot Cloud Storage.
 * Bottom-right blue circular + FAB with 6 functional actions:
 * Select PDF, Select Images, Create PDF, Scan Document, Import from Cloud, Import from Device.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FilesScreen(
    documents: List<LocalDocumentEntity>,
    starredDocuments: List<LocalDocumentEntity>,
    history: List<ProcessingJobEntity>,
    localFolders: List<String>,
    user: PaperPilotUser? = null,
    initialInLocalBrowser: Boolean = false,
    cloudStatuses: Map<CloudProviderId, CloudProviderConnectionStatus> = emptyMap(),
    cloudItems: List<CloudFileItem> = emptyList(),
    isCloudLoading: Boolean = false,
    cloudErrorMessage: String? = null,
    cloudSuccessMessage: String? = null,
    cloudTransfer: CloudTransferState? = null,
    onOpenSearch: () -> Unit = {},
    onOpenProfile: () -> Unit = {},
    onOpenPickerPdf: () -> Unit,
    onImportImages: () -> Unit = {},
    onImportAnyDocument: () -> Unit,
    onBrowseExternalStorageSaf: () -> Unit = onOpenPickerPdf,
    onOpenCreatePdf: () -> Unit = {},
    onOpenScanDocument: () -> Unit = {},
    onConnectCloudOAuth: (CloudProviderId) -> Unit = {},
    onDisconnectCloudRevoke: (CloudProviderId) -> Unit = {},
    onRefreshCloudFiles: (CloudProviderId, String, String) -> Unit = { _, _, _ -> },
    onDownloadCloudFile: (CloudFileItem) -> Unit = {},
    onDownloadMultipleCloudFiles: (List<CloudFileItem>) -> Unit = {},
    onUploadLocalPdfToCloud: (CloudProviderId, LocalDocumentEntity, String) -> Unit = { _, _, _ -> },
    onCreateCloudFolder: (CloudProviderId, String, String) -> Unit = { _, _, _ -> },
    onRenameCloudItem: (CloudProviderId, CloudFileItem, String, String) -> Unit = { _, _, _, _ -> },
    onDeleteCloudItems: (CloudProviderId, List<CloudFileItem>, String) -> Unit = { _, _, _ -> },
    onOpenConfigDiagnostics: () -> Unit = {},
    onDismissCloudFeedback: () -> Unit = {},
    onOpenSignIn: () -> Unit = {},
    onOpenDocument: (String) -> Unit,
    onToggleStar: (LocalDocumentEntity) -> Unit,
    onRenameDocument: (LocalDocumentEntity, String) -> Unit,
    onCopyDocument: (LocalDocumentEntity) -> Unit,
    onMoveDocumentToFolder: (LocalDocumentEntity, String?) -> Unit,
    onCreateFolder: (String) -> Unit,
    onDeleteDocument: (LocalDocumentEntity) -> Unit,
    onShareDocument: (String) -> Unit,
    onLogoClick: () -> Unit = {}
) {
    var inLocalBrowser by remember { mutableStateOf(initialInLocalBrowser) }
    var activeCloudProvider by remember { mutableStateOf<CloudProviderId?>(null) }
    var showFabMenuSheet by remember { mutableStateOf(false) }

    if (inLocalBrowser) {
        BackHandler { inLocalBrowser = false }
        OnThisDeviceFileBrowser(
            documents = documents,
            starredDocuments = starredDocuments,
            localFolders = localFolders,
            onBackToSources = { inLocalBrowser = false },
            onOpenPickerPdf = onOpenPickerPdf,
            onBrowseExternalStorageSaf = onBrowseExternalStorageSaf,
            onImportAnyDocument = onImportAnyDocument,
            onOpenDocument = onOpenDocument,
            onToggleStar = onToggleStar,
            onRenameDocument = onRenameDocument,
            onCopyDocument = onCopyDocument,
            onMoveDocumentToFolder = onMoveDocumentToFolder,
            onCreateFolder = onCreateFolder,
            onDeleteDocument = onDeleteDocument,
            onShareDocument = onShareDocument
        )
        return
    }

    activeCloudProvider?.let { provider ->
        val status = cloudStatuses[provider] ?: CloudProviderConnectionStatus(
            provider = provider,
            isOAuthConfigured = false,
            isConnected = false,
            statusDetail = "Tap Connect or use Android System Picker"
        )
        CloudSourceBrowserScreen(
            provider = provider,
            connectionStatus = status,
            items = cloudItems.filter { it.provider == provider },
            localDocuments = documents,
            isLoading = isCloudLoading,
            errorMessage = cloudErrorMessage,
            successMessage = cloudSuccessMessage,
            transferState = cloudTransfer,
            onBack = { activeCloudProvider = null },
            onSwitchProvider = { target -> activeCloudProvider = target },
            onConnectOAuth = onConnectCloudOAuth,
            onDisconnectRevoke = onDisconnectCloudRevoke,
            onRefreshFiles = onRefreshCloudFiles,
            onDownloadAndOpen = onDownloadCloudFile,
            onDownloadMultiple = onDownloadMultipleCloudFiles,
            onUploadLocalPdf = onUploadLocalPdfToCloud,
            onCreateFolder = onCreateCloudFolder,
            onRenameItem = onRenameCloudItem,
            onDeleteItems = onDeleteCloudItems,
            onBrowseViaSystemPicker = onOpenPickerPdf,
            onOpenConfigDiagnostics = onOpenConfigDiagnostics,
            onDismissFeedback = onDismissCloudFeedback,
            onOpenSignIn = onOpenSignIn
        )
        return
    }

    val workspaceBytes = remember(documents) { documents.sumOf { it.fileSizeBytes.coerceAtLeast(0L) } }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("files_tab_screen"),
            contentPadding = PaddingValues(bottom = 92.dp)
        ) {
            item {
                PaperPilotAppTopBar(
                    user = user,
                    onOpenSearch = onOpenSearch,
                    onOpenProfile = onOpenProfile,
                    onLogoClick = onLogoClick
                )
            }

            item {
                Text(
                    text = "Files",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
                )
            }

            // 1. On This Device & 2. Photos
            item {
                FileSourceRow(
                    icon = Icons.Filled.PhoneAndroid,
                    iconTint = Color(0xFF1F2937),
                    title = "On This Device",
                    subtitle = "${documents.size} PDF(s) • ${PdfEngineCore.formatBytes(workspaceBytes)} • SAF & External Storage",
                    trailingIsPlus = false,
                    connected = false,
                    testTag = "source_on_this_device",
                    onClick = { inLocalBrowser = true }
                )
                HorizontalDivider(modifier = Modifier.padding(start = 66.dp), color = MaterialTheme.colorScheme.outlineVariant)

                FileSourceRow(
                    icon = Icons.Filled.PhotoLibrary,
                    iconTint = Color(0xFF0284C7),
                    title = "Photos",
                    subtitle = "Select & reorder gallery images into a high-quality PDF",
                    trailingIsPlus = false,
                    connected = false,
                    testTag = "source_photos",
                    onClick = onImportImages
                )
                HorizontalDivider(modifier = Modifier.padding(start = 66.dp), color = MaterialTheme.colorScheme.outlineVariant)
            }

            // Unified Cloud Storage Quick Selector (Google Drive • Dropbox • Android System Picker)
            item {
                val gdriveStatusQuick = cloudStatuses[CloudProviderId.GOOGLE_DRIVE]
                val dropboxStatusQuick = cloudStatuses[CloudProviderId.DROPBOX]
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 12.dp)
                        .testTag("unified_cloud_storage_hub"),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Cloud Storage",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        UnifiedCloudProviderTile(
                            icon = Icons.Filled.CloudQueue,
                            tint = Color(0xFF16A34A),
                            title = "Google Drive",
                            badge = when {
                                gdriveStatusQuick?.isConnected == true -> "Connected"
                                gdriveStatusQuick?.isOAuthConfigured == true -> "Connect"
                                else -> "Setup"
                            },
                            badgeColor = when {
                                gdriveStatusQuick?.isConnected == true -> StatusEmerald
                                gdriveStatusQuick?.isOAuthConfigured == true -> PaperIndigo
                                else -> StatusAmber
                            },
                            testTag = "hub_provider_google_drive",
                            modifier = Modifier.weight(1f),
                            onClick = { activeCloudProvider = CloudProviderId.GOOGLE_DRIVE }
                        )
                        UnifiedCloudProviderTile(
                            icon = Icons.Filled.Cloud,
                            tint = Color(0xFF0284C7),
                            title = "Dropbox",
                            badge = when {
                                dropboxStatusQuick?.isConnected == true -> "Connected"
                                dropboxStatusQuick?.isOAuthConfigured == true -> "Connect"
                                else -> "Setup"
                            },
                            badgeColor = when {
                                dropboxStatusQuick?.isConnected == true -> StatusEmerald
                                dropboxStatusQuick?.isOAuthConfigured == true -> PaperIndigo
                                else -> StatusAmber
                            },
                            testTag = "hub_provider_dropbox",
                            modifier = Modifier.weight(1f),
                            onClick = { activeCloudProvider = CloudProviderId.DROPBOX }
                        )
                        UnifiedCloudProviderTile(
                            icon = Icons.Filled.FolderOpen,
                            tint = PaperIndigo,
                            title = "System Picker",
                            badge = "Ready",
                            badgeColor = StatusEmerald,
                            testTag = "hub_provider_system_picker",
                            modifier = Modifier.weight(1f),
                            onClick = onOpenPickerPdf
                        )
                    }
                }
            }

            // 3. Google Drive, 4. Dropbox, 5. PDFs from Emails, 6. Browse More Files, 7. PaperPilot Cloud Storage
            item {
                Spacer(Modifier.height(4.dp))

                val gdriveStatus = cloudStatuses[CloudProviderId.GOOGLE_DRIVE]
                FileSourceRow(
                    icon = Icons.Filled.CloudQueue,
                    iconTint = Color(0xFF16A34A),
                    title = "Google Drive",
                    subtitle = gdriveStatus?.statusDetail ?: "Browse, search, download & save PDFs",
                    trailingIsPlus = gdriveStatus?.isConnected != true,
                    connected = gdriveStatus?.isConnected == true,
                    testTag = "source_google_drive",
                    onClick = { activeCloudProvider = CloudProviderId.GOOGLE_DRIVE }
                )
                HorizontalDivider(modifier = Modifier.padding(start = 66.dp), color = MaterialTheme.colorScheme.outlineVariant)

                val dropboxStatus = cloudStatuses[CloudProviderId.DROPBOX]
                FileSourceRow(
                    icon = Icons.Filled.Cloud,
                    iconTint = Color(0xFF0284C7),
                    title = "Dropbox",
                    subtitle = dropboxStatus?.statusDetail ?: "Browse Dropbox folders, download & upload PDFs",
                    trailingIsPlus = dropboxStatus?.isConnected != true,
                    connected = dropboxStatus?.isConnected == true,
                    testTag = "source_dropbox",
                    onClick = { activeCloudProvider = CloudProviderId.DROPBOX }
                )
                HorizontalDivider(modifier = Modifier.padding(start = 66.dp), color = MaterialTheme.colorScheme.outlineVariant)

                val gmailStatus = cloudStatuses[CloudProviderId.GMAIL_ATTACHMENTS]
                FileSourceRow(
                    icon = Icons.Filled.Email,
                    iconTint = Color(0xFFDC2626),
                    title = "PDFs from Emails",
                    subtitle = gmailStatus?.statusDetail ?: "Read-only Gmail PDF attachment finder",
                    trailingIsPlus = gmailStatus?.isConnected != true,
                    connected = gmailStatus?.isConnected == true,
                    testTag = "source_email_pdfs",
                    onClick = { activeCloudProvider = CloudProviderId.GMAIL_ATTACHMENTS }
                )
                HorizontalDivider(modifier = Modifier.padding(start = 66.dp), color = MaterialTheme.colorScheme.outlineVariant)

                FileSourceRow(
                    icon = Icons.Filled.FolderOpen,
                    iconTint = MaterialTheme.colorScheme.onSurface,
                    title = "Browse More Files",
                    subtitle = "Multi-select PDF, DOCX, XLSX, PPTX, JPG, PNG & more",
                    trailingIsPlus = false,
                    connected = false,
                    testTag = "source_browse_more",
                    onClick = onImportAnyDocument
                )
                HorizontalDivider(modifier = Modifier.padding(start = 66.dp), color = MaterialTheme.colorScheme.outlineVariant)

                val ppCloudStatus = cloudStatuses[CloudProviderId.PAPERPILOT_CLOUD]
                FileSourceRow(
                    icon = Icons.Filled.CloudDone,
                    iconTint = PaperIndigo,
                    title = "PaperPilot Cloud Storage",
                    subtitle = ppCloudStatus?.statusDetail ?: "Synced cloud documents & local cloud cache",
                    trailingIsPlus = false,
                    connected = ppCloudStatus?.isConnected == true,
                    testTag = "source_paperpilot_cloud",
                    onClick = { activeCloudProvider = CloudProviderId.PAPERPILOT_CLOUD }
                )
            }

            // Quick local preview strip at bottom of Files screen
            if (documents.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 18.dp, end = 10.dp, top = 18.dp, bottom = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Recent On Device", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        TextButton(onClick = { inLocalBrowser = true }) {
                            Text("Manage All")
                        }
                    }
                }
                items(documents.take(5), key = { it.filePath }) { doc ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenDocument(doc.filePath) }
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        PdfThumbnailBox(filePath = doc.filePath, encrypted = doc.encrypted, width = 38.dp, height = 48.dp)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(doc.displayName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${doc.pageCount} pg • ${PdfEngineCore.formatBytes(doc.fileSizeBytes)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { onToggleStar(doc) }) {
                            Icon(
                                if (doc.starred) Icons.Filled.Star else Icons.Filled.StarBorder,
                                contentDescription = "Star",
                                tint = if (doc.starred) StatusAmber else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // Blue Floating Add Button opening the 6-action menu
        FloatingActionButton(
            onClick = { showFabMenuSheet = true },
            shape = CircleShape,
            containerColor = Color(0xFF1473E6),
            contentColor = Color.White,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(18.dp)
                .size(56.dp)
                .testTag("files_fab_add")
        ) {
            Icon(Icons.Filled.Add, contentDescription = "Add or import files", modifier = Modifier.size(26.dp))
        }
    }

    if (showFabMenuSheet) {
        ModalBottomSheet(
            onDismissRequest = { showFabMenuSheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 8.dp)
                    .padding(bottom = 24.dp)
                    .testTag("files_fab_action_sheet"),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    "Add to PaperPilot",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                FabSheetActionRow(
                    icon = Icons.Filled.PictureAsPdf,
                    iconTint = StatusCrimson,
                    title = "Select PDF",
                    subtitle = "Open a PDF from internal or external storage",
                    testTag = "fab_action_select_pdf",
                    onClick = { showFabMenuSheet = false; onOpenPickerPdf() }
                )
                FabSheetActionRow(
                    icon = Icons.Filled.PhotoLibrary,
                    iconTint = Color(0xFF0284C7),
                    title = "Select Images",
                    subtitle = "Choose photos via Android Photo Picker & reorder into PDF",
                    testTag = "fab_action_select_images",
                    onClick = { showFabMenuSheet = false; onImportImages() }
                )
                FabSheetActionRow(
                    icon = Icons.Filled.NoteAdd,
                    iconTint = PaperIndigo,
                    title = "Create PDF",
                    subtitle = "Design a new PDF from templates or blank page",
                    testTag = "fab_action_create_pdf",
                    onClick = { showFabMenuSheet = false; onOpenCreatePdf() }
                )
                FabSheetActionRow(
                    icon = Icons.Filled.DocumentScanner,
                    iconTint = StatusEmerald,
                    title = "Scan Document",
                    subtitle = "Capture multi-page document scans with camera",
                    testTag = "fab_action_scan_document",
                    onClick = { showFabMenuSheet = false; onOpenScanDocument() }
                )
                FabSheetActionRow(
                    icon = Icons.Filled.CloudQueue,
                    iconTint = Color(0xFF16A34A),
                    title = "Import from Cloud",
                    subtitle = "Browse Google Drive, Dropbox or Gmail",
                    testTag = "fab_action_import_cloud",
                    onClick = {
                        showFabMenuSheet = false
                        activeCloudProvider = CloudProviderId.GOOGLE_DRIVE
                    }
                )
                FabSheetActionRow(
                    icon = Icons.Filled.FolderOpen,
                    iconTint = MaterialTheme.colorScheme.onSurface,
                    title = "Import from Device",
                    subtitle = "Import PDF, Word, Excel, PowerPoint, JPG, PNG & more",
                    testTag = "fab_action_import_device",
                    onClick = { showFabMenuSheet = false; onImportAnyDocument() }
                )
            }
        }
    }
}

@Composable
private fun FabSheetActionRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 4.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = iconTint.copy(alpha = 0.12f),
            modifier = Modifier.size(40.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = title, tint = iconTint, modifier = Modifier.size(20.dp))
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun FileSourceRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    trailingIsPlus: Boolean,
    connected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 14.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Icon(icon, contentDescription = title, tint = iconTint, modifier = Modifier.size(24.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                if (connected) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = StatusEmerald.copy(alpha = 0.14f)
                    ) {
                        Text(
                            "Connected",
                            style = MaterialTheme.typography.labelSmall,
                            color = StatusEmerald,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                        )
                    }
                }
            }
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = if (trailingIsPlus) Icons.Filled.Add else Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
private fun OnThisDeviceFileBrowser(
    documents: List<LocalDocumentEntity>,
    starredDocuments: List<LocalDocumentEntity>,
    localFolders: List<String>,
    onBackToSources: () -> Unit,
    onOpenPickerPdf: () -> Unit,
    onBrowseExternalStorageSaf: () -> Unit,
    onImportAnyDocument: () -> Unit,
    onOpenDocument: (String) -> Unit,
    onToggleStar: (LocalDocumentEntity) -> Unit,
    onRenameDocument: (LocalDocumentEntity, String) -> Unit,
    onCopyDocument: (LocalDocumentEntity) -> Unit,
    onMoveDocumentToFolder: (LocalDocumentEntity, String?) -> Unit,
    onCreateFolder: (String) -> Unit,
    onDeleteDocument: (LocalDocumentEntity) -> Unit,
    onShareDocument: (String) -> Unit
) {
    val context = LocalContext.current
    val docsRoot = remember(context) { PdfEngineCore.documentsDir(context).absolutePath }
    val availableBytes = remember(documents) {
        val usable = context.filesDir.usableSpace
        if (usable > 0L) usable else runCatching { StatFs(context.filesDir.absolutePath).availableBytes }.getOrDefault(0L)
    }

    var filterTab by remember { mutableIntStateOf(0) }
    var sortMode by remember { mutableIntStateOf(0) } // 0: Date, 1: Name, 2: Size
    var selectedFolder by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var multiSelectMode by remember { mutableStateOf(false) }
    val selectedPaths = remember { mutableStateListOf<String>() }

    var renameDoc by remember { mutableStateOf<LocalDocumentEntity?>(null) }
    var renameInput by remember { mutableStateOf("") }
    var deleteConfirmDoc by remember { mutableStateOf<LocalDocumentEntity?>(null) }
    var moveDoc by remember { mutableStateOf<LocalDocumentEntity?>(null) }
    var infoDoc by remember { mutableStateOf<LocalDocumentEntity?>(null) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var newFolderInput by remember { mutableStateOf("") }

    val filtered = remember(documents, starredDocuments, filterTab, sortMode, selectedFolder, query) {
        val base = if (filterTab == 1) starredDocuments else documents
        val folderFiltered = if (selectedFolder == null) base else {
            val prefix = File(docsRoot, selectedFolder!!).absolutePath + File.separator
            base.filter { it.filePath.startsWith(prefix) }
        }
        val q = query.trim()
        val queried = if (q.isEmpty()) folderFiltered else folderFiltered.filter { it.displayName.contains(q, ignoreCase = true) }
        when (sortMode) {
            1 -> queried.sortedBy { it.displayName.lowercase() }
            2 -> queried.sortedByDescending { it.fileSizeBytes }
            else -> queried.sortedByDescending { it.lastOpenedAt }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("local_file_browser"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(onClick = onBackToSources, modifier = Modifier.testTag("local_browser_back")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to file sources")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text("On This Device", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        "${documents.size} PDF(s) • ${PdfEngineCore.formatBytes(availableBytes)} free",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = {
                    multiSelectMode = !multiSelectMode
                    if (!multiSelectMode) selectedPaths.clear()
                }) {
                    Text(if (multiSelectMode) "Done" else "Select")
                }
                IconButton(onClick = { showNewFolderDialog = true }, modifier = Modifier.testTag("create_local_folder_button")) {
                    Icon(Icons.Filled.CreateNewFolder, contentDescription = "New Folder")
                }
            }
        }

        if (multiSelectMode && selectedPaths.isNotEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("${selectedPaths.size} selected", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = {
                                selectedPaths.firstOrNull()?.let(onShareDocument)
                            }) { Text("Share") }
                            TextButton(onClick = {
                                val toDelete = documents.filter { it.filePath in selectedPaths }
                                toDelete.forEach(onDeleteDocument)
                                selectedPaths.clear()
                                multiSelectMode = false
                            }) { Text("Delete", color = StatusCrimson) }
                        }
                    }
                }
            }
        }

        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                placeholder = { Text("Search files on device…") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("files_search_input")
            )
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = selectedFolder == null,
                        onClick = { selectedFolder = null },
                        label = { Text("All Folders") },
                        leadingIcon = { Icon(Icons.Filled.Folder, null, modifier = Modifier.size(16.dp)) }
                    )
                }
                items(localFolders, key = { it }) { folder ->
                    FilterChip(
                        selected = selectedFolder == folder,
                        onClick = { selectedFolder = if (selectedFolder == folder) null else folder },
                        label = { Text(folder) },
                        leadingIcon = { Icon(Icons.Filled.Folder, null, modifier = Modifier.size(16.dp)) }
                    )
                }
            }
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { FilterChip(selected = filterTab == 0, onClick = { filterTab = 0 }, label = { Text("All (${documents.size})") }) }
                item { FilterChip(selected = filterTab == 1, onClick = { filterTab = 1 }, label = { Text("Starred (${starredDocuments.size})") }) }
                item { FilterChip(selected = sortMode == 0, onClick = { sortMode = 0 }, label = { Text("Date") }, modifier = Modifier.testTag("sort_by_date")) }
                item { FilterChip(selected = sortMode == 1, onClick = { sortMode = 1 }, label = { Text("Name") }, modifier = Modifier.testTag("sort_by_name")) }
                item { FilterChip(selected = sortMode == 2, onClick = { sortMode = 2 }, label = { Text("Size") }, modifier = Modifier.testTag("sort_by_size")) }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onOpenPickerPdf, modifier = Modifier.weight(1f).testTag("files_open_pdf_button")) {
                    Text("Browse SAF")
                }
                OutlinedButton(onClick = onBrowseExternalStorageSaf, modifier = Modifier.weight(1f).testTag("files_external_saf_button")) {
                    Icon(Icons.Filled.FolderOpen, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("External")
                }
                OutlinedButton(onClick = onImportAnyDocument, modifier = Modifier.weight(1f).testTag("files_import_button")) {
                    Icon(Icons.Filled.UploadFile, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Import")
                }
            }
        }

        items(filtered, key = { it.filePath }) { doc ->
            var menuOpen by remember { mutableStateOf(false) }
            val checked = doc.filePath in selectedPaths
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        if (multiSelectMode) {
                            if (checked) selectedPaths.remove(doc.filePath) else selectedPaths.add(doc.filePath)
                        } else {
                            onOpenDocument(doc.filePath)
                        }
                    }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (multiSelectMode) {
                    Checkbox(
                        checked = checked,
                        onCheckedChange = {
                            if (it) selectedPaths.add(doc.filePath) else selectedPaths.remove(doc.filePath)
                        }
                    )
                }
                PdfThumbnailBox(filePath = doc.filePath, encrypted = doc.encrypted)
                Column(modifier = Modifier.weight(1f)) {
                    Text(doc.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "${doc.pageCount} pg • ${PdfEngineCore.formatBytes(doc.fileSizeBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = { onToggleStar(doc) }) {
                    Icon(
                        if (doc.starred) Icons.Filled.Star else Icons.Filled.StarBorder,
                        contentDescription = "Star",
                        tint = if (doc.starred) StatusAmber else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Filled.MoreHoriz, contentDescription = "More actions")
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(text = { Text("Details") }, leadingIcon = { Icon(Icons.Filled.Info, null) }, onClick = { menuOpen = false; infoDoc = doc })
                        DropdownMenuItem(text = { Text("Share") }, leadingIcon = { Icon(Icons.Filled.Share, null) }, onClick = { menuOpen = false; onShareDocument(doc.filePath) })
                        DropdownMenuItem(text = { Text("Save a Copy") }, leadingIcon = { Icon(Icons.Filled.ContentCopy, null) }, onClick = { menuOpen = false; onCopyDocument(doc) })
                        DropdownMenuItem(text = { Text("Move") }, leadingIcon = { Icon(Icons.Filled.DriveFileMove, null) }, onClick = { menuOpen = false; moveDoc = doc })
                        DropdownMenuItem(
                            text = { Text("Rename") },
                            leadingIcon = { Icon(Icons.Filled.DriveFileRenameOutline, null) },
                            onClick = { menuOpen = false; renameDoc = doc; renameInput = doc.displayName.removeSuffix(".pdf") }
                        )
                        DropdownMenuItem(
                            text = { Text("Delete", color = StatusCrimson) },
                            leadingIcon = { Icon(Icons.Filled.DeleteOutline, null, tint = StatusCrimson) },
                            onClick = { menuOpen = false; deleteConfirmDoc = doc }
                        )
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
        }
    }

    infoDoc?.let { doc ->
        val dateStr = remember(doc.lastOpenedAt) {
            SimpleDateFormat("MMM d, yyyy • HH:mm", Locale.US).format(Date(doc.lastOpenedAt))
        }
        AlertDialog(
            onDismissRequest = { infoDoc = null },
            title = { Text("File Details") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Name: ${doc.displayName}", fontWeight = FontWeight.SemiBold)
                    Text("Pages: ${doc.pageCount}")
                    Text("Size: ${PdfEngineCore.formatBytes(doc.fileSizeBytes)}")
                    Text("Encrypted: ${if (doc.encrypted) "Yes" else "No"}")
                    Text("Last Opened: $dateStr")
                    Text("Path: ${doc.filePath}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = { TextButton(onClick = { infoDoc = null }) { Text("Close") } }
        )
    }

    if (renameDoc != null) {
        AlertDialog(
            onDismissRequest = { renameDoc = null },
            title = { Text("Rename PDF") },
            text = { OutlinedTextField(value = renameInput, onValueChange = { renameInput = it }, label = { Text("File name") }, singleLine = true) },
            dismissButton = { TextButton(onClick = { renameDoc = null }) { Text("Cancel") } },
            confirmButton = {
                Button(onClick = { renameDoc?.let { onRenameDocument(it, renameInput) }; renameDoc = null }) { Text("Save") }
            }
        )
    }

    if (deleteConfirmDoc != null) {
        AlertDialog(
            onDismissRequest = { deleteConfirmDoc = null },
            title = { Text("Delete PDF?") },
            text = { Text("Remove '${deleteConfirmDoc?.displayName}' from local storage?") },
            dismissButton = { TextButton(onClick = { deleteConfirmDoc = null }) { Text("Cancel") } },
            confirmButton = {
                Button(onClick = { deleteConfirmDoc?.let(onDeleteDocument); deleteConfirmDoc = null }) { Text("Delete") }
            }
        )
    }

    if (showNewFolderDialog) {
        AlertDialog(
            onDismissRequest = { showNewFolderDialog = false },
            title = { Text("Create Local Folder") },
            text = {
                OutlinedTextField(
                    value = newFolderInput,
                    onValueChange = { newFolderInput = it },
                    label = { Text("Folder name") },
                    singleLine = true,
                    modifier = Modifier.testTag("new_folder_name_input")
                )
            },
            dismissButton = { TextButton(onClick = { showNewFolderDialog = false }) { Text("Cancel") } },
            confirmButton = {
                Button(
                    enabled = newFolderInput.isNotBlank(),
                    onClick = { onCreateFolder(newFolderInput); newFolderInput = ""; showNewFolderDialog = false }
                ) { Text("Create") }
            }
        )
    }

    if (moveDoc != null) {
        AlertDialog(
            onDismissRequest = { moveDoc = null },
            title = { Text("Move to Folder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { moveDoc?.let { onMoveDocumentToFolder(it, null) }; moveDoc = null }, modifier = Modifier.fillMaxWidth()) {
                        Text("Workspace Root")
                    }
                    localFolders.forEach { folder ->
                        OutlinedButton(onClick = { moveDoc?.let { onMoveDocumentToFolder(it, folder) }; moveDoc = null }, modifier = Modifier.fillMaxWidth()) {
                            Text(folder)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { moveDoc = null }) { Text("Close") } }
        )
    }
}

@Composable
private fun UnifiedCloudProviderTile(
    icon: ImageVector,
    tint: Color,
    title: String,
    badge: String,
    badgeColor: Color,
    testTag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .background(tint.copy(alpha = 0.12f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Surface(
                shape = RoundedCornerShape(50),
                color = badgeColor.copy(alpha = 0.14f)
            ) {
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = badgeColor,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }
    }
}

