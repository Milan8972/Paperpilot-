package com.example.paperpilot.ui.screens

import android.os.StatFs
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
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Storage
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.paperpilot.data.local.LocalDocumentEntity
import com.example.paperpilot.data.local.ProcessingJobEntity
import com.example.paperpilot.engine.PdfEngineCore
import com.example.paperpilot.ui.components.SectionHeaderRow
import com.example.ui.theme.PaperIndigo
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusEmerald
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Tool 17 — Local File Manager:
 * Manages 100% local device PDFs, local folders, sort (Date / Name / Size),
 * copy/move/rename/delete, document info, storage overview, recent, starred & history.
 */
@Composable
fun FilesScreen(
    documents: List<LocalDocumentEntity>,
    starredDocuments: List<LocalDocumentEntity>,
    history: List<ProcessingJobEntity>,
    localFolders: List<String>,
    onOpenPickerPdf: () -> Unit,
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

    var filterTab by remember { mutableIntStateOf(0) } // 0: All/Recent, 1: Starred, 2: History
    var sortMode by remember { mutableIntStateOf(0) } // 0: Date, 1: Name, 2: Size
    var selectedFolder by remember { mutableStateOf<String?>(null) } // null = All folders
    var query by remember { mutableStateOf("") }
    var renameDoc by remember { mutableStateOf<LocalDocumentEntity?>(null) }
    var renameInput by remember { mutableStateOf("") }
    var deleteConfirmDoc by remember { mutableStateOf<LocalDocumentEntity?>(null) }
    var moveDoc by remember { mutableStateOf<LocalDocumentEntity?>(null) }
    var infoDoc by remember { mutableStateOf<LocalDocumentEntity?>(null) }
    var showNewFolderDialog by remember { mutableStateOf(false) }
    var newFolderInput by remember { mutableStateOf("") }

    val workspaceBytes = remember(documents) {
        documents.sumOf { it.fileSizeBytes.coerceAtLeast(0L) }
    }
    val availableBytes = remember(documents) {
        val usable = context.filesDir.usableSpace
        if (usable > 0L) usable else runCatching { StatFs(context.filesDir.absolutePath).availableBytes }.getOrDefault(0L)
    }

    val filtered = remember(documents, starredDocuments, filterTab, sortMode, selectedFolder, query) {
        val base = if (filterTab == 1) starredDocuments else documents
        val folderFiltered = if (selectedFolder == null) {
            base
        } else {
            val folderPrefix = File(docsRoot, selectedFolder!!).absolutePath + File.separator
            base.filter { it.filePath.startsWith(folderPrefix) }
        }
        val q = query.trim()
        val queried = if (q.isEmpty()) folderFiltered else folderFiltered.filter { it.displayName.contains(q, ignoreCase = true) }
        when (sortMode) {
            1 -> queried.sortedBy { it.displayName.lowercase() }
            2 -> queried.sortedByDescending { it.fileSizeBytes }
            else -> queried.sortedByDescending { it.lastOpenedAt }
        }
    }

    if (infoDoc != null) {
        val doc = infoDoc!!
        val openedStr = remember(doc.lastOpenedAt) {
            SimpleDateFormat("MMM d, yyyy · HH:mm", Locale.US).format(Date(doc.lastOpenedAt))
        }
        AlertDialog(
            onDismissRequest = { infoDoc = null },
            title = { Text("Document Information") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Name: ${doc.displayName}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    Text("Pages: ${doc.pageCount} · Last Read Page: ${doc.lastPageIndex + 1}", style = MaterialTheme.typography.bodySmall)
                    Text("Size: ${PdfEngineCore.formatBytes(doc.fileSizeBytes)}", style = MaterialTheme.typography.bodySmall)
                    Text("Encrypted: ${if (doc.encrypted) "Yes (Password Protected)" else "No"}", style = MaterialTheme.typography.bodySmall)
                    Text("OCR Processed: ${if (doc.ocrProcessed) "Yes" else "No"}", style = MaterialTheme.typography.bodySmall)
                    Text("Last Opened: $openedStr", style = MaterialTheme.typography.bodySmall)
                    Text("Local Path: ${doc.filePath}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = { TextButton(onClick = { infoDoc = null }) { Text("Close") } }
        )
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

    if (deleteConfirmDoc != null) {
        AlertDialog(
            onDismissRequest = { deleteConfirmDoc = null },
            title = { Text("Delete Local Copy?") },
            text = {
                Text("Remove '${deleteConfirmDoc?.displayName}' from PaperPilot's local workspace? Original external files remain untouched.")
            },
            dismissButton = { TextButton(onClick = { deleteConfirmDoc = null }) { Text("Cancel") } },
            confirmButton = {
                Button(onClick = {
                    deleteConfirmDoc?.let { onDeleteDocument(it) }
                    deleteConfirmDoc = null
                }) { Text("Delete") }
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
                    label = { Text("Folder name (e.g. Contracts, Invoices)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("new_folder_name_input")
                )
            },
            dismissButton = { TextButton(onClick = { showNewFolderDialog = false }) { Text("Cancel") } },
            confirmButton = {
                Button(
                    onClick = {
                        onCreateFolder(newFolderInput)
                        newFolderInput = ""
                        showNewFolderDialog = false
                    },
                    enabled = newFolderInput.isNotBlank()
                ) { Text("Create") }
            }
        )
    }

    if (moveDoc != null) {
        AlertDialog(
            onDismissRequest = { moveDoc = null },
            title = { Text("Move to Local Folder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            moveDoc?.let { onMoveDocumentToFolder(it, null) }
                            moveDoc = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Workspace Root") }
                    localFolders.forEach { folder ->
                        OutlinedButton(
                            onClick = {
                                moveDoc?.let { onMoveDocumentToFolder(it, folder) }
                                moveDoc = null
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(folder) }
                    }
                    if (localFolders.isEmpty()) {
                        Text(
                            "Create a local folder first using the New Folder button.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = { TextButton(onClick = { moveDoc = null }) { Text("Close") } }
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("files_tab_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            SectionHeaderRow(
                title = "Local File Manager",
                subtitle = "100% On-Device Storage • Sort, folders, duplicate, rename, info & export"
            )
        }

        // Local Device Storage Summary & Local Folders Strip
        item {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth().testTag("local_storage_overview_card")
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.Storage, contentDescription = null, tint = PaperIndigo, modifier = Modifier.size(20.dp))
                            Column {
                                Text("Device Storage", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                                Text(
                                    "${documents.size} local PDF(s) • ${PdfEngineCore.formatBytes(workspaceBytes)} used • ${PdfEngineCore.formatBytes(availableBytes)} free",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        TextButton(
                            onClick = { showNewFolderDialog = true },
                            modifier = Modifier.testTag("create_local_folder_button")
                        ) {
                            Icon(Icons.Filled.CreateNewFolder, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("New Folder")
                        }
                    }

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = selectedFolder == null,
                                onClick = { selectedFolder = null },
                                label = { Text("All Folders") },
                                leadingIcon = { Icon(Icons.Filled.Folder, contentDescription = null, modifier = Modifier.size(15.dp)) }
                            )
                        }
                        items(localFolders, key = { it }) { folder ->
                            FilterChip(
                                selected = selectedFolder == folder,
                                onClick = { selectedFolder = if (selectedFolder == folder) null else folder },
                                label = { Text(folder) },
                                leadingIcon = { Icon(Icons.Filled.Folder, contentDescription = null, modifier = Modifier.size(15.dp)) }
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
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                if (filterTab != 2) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = sortMode == 0,
                                onClick = { sortMode = 0 },
                                label = { Text("Sort: Date") },
                                modifier = Modifier.testTag("sort_by_date")
                            )
                        }
                        item {
                            FilterChip(
                                selected = sortMode == 1,
                                onClick = { sortMode = 1 },
                                label = { Text("Sort: Name") },
                                modifier = Modifier.testTag("sort_by_name")
                            )
                        }
                        item {
                            FilterChip(
                                selected = sortMode == 2,
                                onClick = { sortMode = 2 },
                                label = { Text("Sort: Size") },
                                modifier = Modifier.testTag("sort_by_size")
                            )
                        }
                    }
                }
            }
        }

        if (filterTab == 2) {
            if (history.isEmpty()) {
                item {
                    Text(
                        "No local processing jobs recorded yet.",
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
                            contentDescription = "Empty local library",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.height(120.dp)
                        )
                        Text("No matching local PDFs", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            "Tap Open PDF or Import File to browse documents from your device storage.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(filtered, key = { it.filePath }) { doc ->
                var menuOpen by remember { mutableStateOf(false) }
                val parentLabel = remember(doc.filePath, docsRoot) {
                    val parent = File(doc.filePath).parentFile?.absolutePath ?: ""
                    if (parent == docsRoot || !parent.startsWith(docsRoot)) null
                    else parent.removePrefix(docsRoot).trimStart(File.separatorChar)
                }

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
                            Text(
                                doc.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                buildString {
                                    append("${doc.pageCount} page(s) • ${PdfEngineCore.formatBytes(doc.fileSizeBytes)}")
                                    if (parentLabel != null) append(" • $parentLabel")
                                    if (doc.ocrProcessed) append(" • OCR")
                                },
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
                                    text = { Text("Document Info") },
                                    leadingIcon = { Icon(Icons.Filled.Info, contentDescription = null) },
                                    onClick = { menuOpen = false; infoDoc = doc }
                                )
                                DropdownMenuItem(
                                    text = { Text("Share / Export") },
                                    leadingIcon = { Icon(Icons.Filled.Share, contentDescription = null) },
                                    onClick = { menuOpen = false; onShareDocument(doc.filePath) }
                                )
                                DropdownMenuItem(
                                    text = { Text("Duplicate Copy") },
                                    leadingIcon = { Icon(Icons.Filled.ContentCopy, contentDescription = null) },
                                    onClick = { menuOpen = false; onCopyDocument(doc) }
                                )
                                DropdownMenuItem(
                                    text = { Text("Move to Folder") },
                                    leadingIcon = { Icon(Icons.Filled.DriveFileMove, contentDescription = null) },
                                    onClick = { menuOpen = false; moveDoc = doc }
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
                                    onClick = { menuOpen = false; deleteConfirmDoc = doc }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
