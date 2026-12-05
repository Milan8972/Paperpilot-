package com.example.paperpilot.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.paperpilot.ads.AdMobConfig
import com.example.paperpilot.ads.PaperPilotAdaptiveBanner
import com.example.paperpilot.data.local.LocalDocumentEntity
import com.example.paperpilot.data.local.ProcessingJobEntity
import com.example.paperpilot.engine.PdfEngineCore
import com.example.paperpilot.ui.components.SectionHeaderRow
import com.example.ui.theme.PaperIndigo
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusEmerald

/**
 * Dedicated Android "Files" tab (Part 7):
 * Manages All Local PDFs, Recent, Starred, Processing History, SAF import (Device / Drive / OneDrive / Dropbox),
 * and an optional clearly-labelled AdMob adaptive banner at the bottom when online.
 */
@Composable
fun FilesScreen(
    documents: List<LocalDocumentEntity>,
    starredDocuments: List<LocalDocumentEntity>,
    history: List<ProcessingJobEntity>,
    isOnline: Boolean,
    isSignedIn: Boolean = false,
    onOpenPickerPdf: () -> Unit,
    onImportAnyDocument: () -> Unit,
    onOpenDocument: (String) -> Unit,
    onToggleStar: (LocalDocumentEntity) -> Unit,
    onRenameDocument: (LocalDocumentEntity, String) -> Unit,
    onDeleteDocument: (LocalDocumentEntity) -> Unit,
    onShareDocument: (String) -> Unit,
    onOpenCloudSettings: () -> Unit = {}
) {
    var filterTab by remember { mutableIntStateOf(0) } // 0: All/Recent, 1: Starred, 2: History
    var query by remember { mutableStateOf("") }
    var renameDoc by remember { mutableStateOf<LocalDocumentEntity?>(null) }
    var renameInput by remember { mutableStateOf("") }

    val filtered = remember(documents, starredDocuments, filterTab, query) {
        val base = if (filterTab == 1) starredDocuments else documents
        val q = query.trim()
        if (q.isEmpty()) base else base.filter { it.displayName.contains(q, ignoreCase = true) }
    }

    if (renameDoc != null) {
        AlertDialog(
            onDismissRequest = { renameDoc = null },
            title = { Text("Rename PDF") },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    label = { Text("File name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            dismissButton = { TextButton(onClick = { renameDoc = null }) { Text("Cancel") } },
            confirmButton = {
                Button(onClick = {
                    renameDoc?.let { onRenameDocument(it, renameInput) }
                    renameDoc = null
                }) { Text("Save") }
            }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("files_tab_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeaderRow(
                title = "Files & Cloud Drives",
                subtitle = "Guest Access by default • Local workspace + Google Drive, OneDrive, Dropbox & PaperPilot Cloud"
            )
        }

        if (!isOnline) {
            item {
                Surface(
                    color = StatusAmber.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, StatusAmber.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.CloudOff, contentDescription = null, tint = StatusAmber, modifier = Modifier.size(18.dp))
                        Text(
                            "Offline Mode — All local PDFs and 20+ core tools remain fully available.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth().testTag("files_cloud_drives_strip")
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Optional Cloud Drives", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        Text(
                            text = if (isSignedIn) "Cloud Sync Connected" else "Guest Access · No Login",
                            style = MaterialTheme.typography.labelSmall,
                            color = StatusEmerald
                        )
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            CloudDriveChip("Google Drive", Color(0xFF16A34A), "cloud_chip_gdrive", onOpenPickerPdf)
                        }
                        item {
                            CloudDriveChip("OneDrive", Color(0xFF0284C7), "cloud_chip_onedrive", onOpenPickerPdf)
                        }
                        item {
                            CloudDriveChip("Dropbox", Color(0xFF2563EB), "cloud_chip_dropbox", onOpenPickerPdf)
                        }
                        item {
                            CloudDriveChip(
                                label = if (isSignedIn) "PaperPilot Cloud ✓" else "PaperPilot Cloud",
                                tint = PaperIndigo,
                                tag = "cloud_chip_paperpilot",
                                onClick = onOpenCloudSettings
                            )
                        }
                    }
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onOpenPickerPdf,
                    modifier = Modifier.weight(1f).testTag("files_open_pdf_button")
                ) {
                    Icon(Icons.Filled.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Open PDF")
                }
                OutlinedButton(
                    onClick = onImportAnyDocument,
                    modifier = Modifier.weight(1f).testTag("files_import_button")
                ) {
                    Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Import File")
                }
            }
        }

        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search files") },
                placeholder = { Text("Search local documents…") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("files_search_input")
            )
        }

        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = filterTab == 0,
                        onClick = { filterTab = 0 },
                        label = { Text("Recent (${documents.size})") }
                    )
                }
                item {
                    FilterChip(
                        selected = filterTab == 1,
                        onClick = { filterTab = 1 },
                        label = { Text("Starred (${starredDocuments.size})") }
                    )
                }
                item {
                    FilterChip(
                        selected = filterTab == 2,
                        onClick = { filterTab = 2 },
                        label = { Text("History (${history.size})") }
                    )
                }
            }
        }

        if (filterTab == 2) {
            if (history.isEmpty()) {
                item {
                    Text(
                        "No processing jobs recorded yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                items(history, key = { it.id }) { job ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                Icons.Filled.History,
                                contentDescription = null,
                                tint = if (job.succeeded) StatusEmerald else MaterialTheme.colorScheme.error
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(job.operationName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(job.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            job.outputPath?.takeIf { it.endsWith(".pdf", true) }?.let { out ->
                                TextButton(onClick = { onOpenDocument(out) }) { Text("Open") }
                            }
                        }
                    }
                }
            }
        } else if (filtered.isEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Image(
                            painter = painterResource(R.drawable.img_empty_library_1796459688634),
                            contentDescription = "Empty library",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.height(120.dp)
                        )
                        Text("No matching PDFs found", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            "Tap Open PDF or Import File to pick documents from local folders or installed cloud providers.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(filtered, key = { it.filePath }) { doc ->
                var menuOpen by remember { mutableStateOf(false) }
                Card(
                    modifier = Modifier.fillMaxWidth().clickable { onOpenDocument(doc.filePath) },
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            if (doc.encrypted) Icons.Filled.Lock else Icons.Filled.Description,
                            contentDescription = null,
                            tint = PaperIndigo,
                            modifier = Modifier.size(28.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(doc.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${doc.pageCount} page(s) • ${PdfEngineCore.formatBytes(doc.fileSizeBytes)}${if (doc.ocrProcessed) " • OCR" else ""}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { onToggleStar(doc) }) {
                            Icon(
                                if (doc.starred) Icons.Filled.Star else Icons.Filled.StarBorder,
                                contentDescription = "Toggle Star",
                                tint = if (doc.starred) StatusAmber else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Filled.MoreVert, contentDescription = "More file actions")
                            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                                DropdownMenuItem(
                                    text = { Text("Share / Export") },
                                    leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
                                    onClick = { menuOpen = false; onShareDocument(doc.filePath) }
                                )
                                DropdownMenuItem(
                                    text = { Text("Rename") },
                                    leadingIcon = { Icon(Icons.Filled.DriveFileRenameOutline, contentDescription = null) },
                                    onClick = {
                                        menuOpen = false
                                        renameDoc = doc
                                        renameInput = doc.displayName.removeSuffix(".pdf")
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Delete Local Copy") },
                                    leadingIcon = { Icon(Icons.Filled.DeleteOutline, contentDescription = null) },
                                    onClick = { menuOpen = false; onDeleteDocument(doc) }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Optional adaptive banner strictly at the bottom of the Files list when online
        item {
            Spacer(Modifier.height(4.dp))
            PaperPilotAdaptiveBanner(
                adUnitId = AdMobConfig.filesBannerUnitId,
                isOnline = isOnline,
                surfaceTag = "FILES_LIST"
            )
        }
    }
}

@Composable
private fun CloudDriveChip(
    label: String,
    tint: Color,
    tag: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = tint.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.28f)),
        modifier = Modifier.clickable(onClick = onClick).testTag(tag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = if (label.contains("✓")) Icons.Filled.CloudDone else Icons.Filled.CloudQueue,
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(16.dp)
            )
            Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
        }
    }
}
