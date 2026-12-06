package com.example.paperpilot.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DashboardCustomize
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.ViewModule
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.paperpilot.data.local.LocalDocumentEntity
import com.example.paperpilot.data.local.ProcessingJobEntity
import com.example.paperpilot.domain.model.PdfToolId
import com.example.paperpilot.engine.PdfEngineCore
import com.example.ui.theme.PaperAccent
import com.example.ui.theme.PaperIndigo
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusCrimson
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.ThemeMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class HomeHeroShortcut(
    val label: String,
    val icon: ImageVector,
    val containerColor: Color,
    val iconTint: Color,
    val toolId: PdfToolId
)

private data class HomeGridTool(
    val label: String,
    val icon: ImageVector,
    val badgeBg: Color,
    val iconTint: Color,
    val toolId: PdfToolId
)

@Composable
fun HomeDashboardScreen(
    documents: List<LocalDocumentEntity>,
    starredDocuments: List<LocalDocumentEntity>,
    history: List<ProcessingJobEntity>,
    themeMode: ThemeMode,
    isOnline: Boolean,
    onCycleTheme: () -> Unit,
    onOpenPickerPdf: () -> Unit,
    onImportAnyDocument: () -> Unit,
    onOpenDocument: (String) -> Unit,
    onToggleStar: (LocalDocumentEntity) -> Unit,
    onRenameDocument: (LocalDocumentEntity, String) -> Unit,
    onDeleteDocument: (LocalDocumentEntity) -> Unit,
    onShareDocument: (String) -> Unit,
    onLaunchTool: (PdfToolId) -> Unit,
    onOpenAllTools: () -> Unit,
    onOpenSettings: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedShelf by remember { mutableIntStateOf(0) } // 0: Recent, 1: Starred, 2: History
    var renameTarget by remember { mutableStateOf<LocalDocumentEntity?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<LocalDocumentEntity?>(null) }

    val filteredDocs = remember(documents, starredDocuments, selectedShelf, searchQuery) {
        val base = if (selectedShelf == 1) starredDocuments else documents
        val q = searchQuery.trim()
        if (q.isEmpty()) base else base.filter { it.displayName.contains(q, ignoreCase = true) }
    }

    val matchingTools = remember(searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) emptyList()
        else PdfToolId.entries.filter {
            it.title.contains(q, ignoreCase = true) ||
                it.subtitle.contains(q, ignoreCase = true) ||
                it.category.title.contains(q, ignoreCase = true)
        }
    }

    val heroShortcuts = remember {
        listOf(
            HomeHeroShortcut("Edit PDF", Icons.Filled.Edit, Color(0xFFFCE7F3), Color(0xFFDB2777), PdfToolId.PDF_EDITOR),
            HomeHeroShortcut("Scan", Icons.Filled.DocumentScanner, Color(0xFFE0F2FE), Color(0xFF0284C7), PdfToolId.SCAN_TO_PDF),
            HomeHeroShortcut("Convert", Icons.Filled.SwapHoriz, Color(0xFFDCFCE7), Color(0xFF16A34A), PdfToolId.CONVERT_PDF),
            HomeHeroShortcut("AI Chat", Icons.Filled.AutoAwesome, Color(0xFFEDE9FE), Color(0xFF6D28D9), PdfToolId.AI_ASSISTANT)
        )
    }

    // 3x3 All PDF Tools grid (100% free, strictly zero signature tools)
    val coreGridTools = remember {
        listOf(
            HomeGridTool("Merge", Icons.Filled.MergeType, Color(0xFFEDE9FE), Color(0xFF5146C7), PdfToolId.MERGE_PDF),
            HomeGridTool("Split", Icons.AutoMirrored.Filled.CallSplit, Color(0xFFFCE7F3), Color(0xFFBE185D), PdfToolId.SPLIT_PDF),
            HomeGridTool("Compress", Icons.Filled.Compress, Color(0xFFFEF3C7), Color(0xFFD97706), PdfToolId.COMPRESS_PDF),
            HomeGridTool("PDF to Word", Icons.Filled.Description, Color(0xFFDBEAFE), Color(0xFF2563EB), PdfToolId.CONVERT_PDF),
            HomeGridTool("PDF to JPG", Icons.Filled.Image, Color(0xFFDCFCE7), Color(0xFF15803D), PdfToolId.CONVERT_PDF),
            HomeGridTool("Forms", Icons.Filled.FactCheck, Color(0xFFF3E8FF), Color(0xFF7C3AED), PdfToolId.CREATE_FORM),
            HomeGridTool("OCR", Icons.Filled.TextFields, Color(0xFFE0F2FE), Color(0xFF0369A1), PdfToolId.OCR_PDF),
            HomeGridTool("Protect", Icons.Filled.Lock, Color(0xFFFEE2E2), Color(0xFFDC2626), PdfToolId.PROTECT_PDF),
            HomeGridTool("Organize", Icons.Filled.ViewModule, Color(0xFFE0E7FF), Color(0xFF4338CA), PdfToolId.ORGANIZE_PAGES)
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("home_dashboard_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Clean PaperPilot Brand Header (matches supplied Android Home Reference)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.ic_paperpilot_official),
                        contentDescription = "PaperPilot Official Logo",
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                    )
                    Column {
                        Text(
                            text = "PaperPilot",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "One Workspace. Every PDF Tool.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onCycleTheme,
                        modifier = Modifier.testTag("theme_toggle_button")
                    ) {
                        Icon(
                            imageVector = if (themeMode == ThemeMode.DARK) Icons.Filled.LightMode else Icons.Filled.DarkMode,
                            contentDescription = "Toggle Theme"
                        )
                    }
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.testTag("settings_button")
                    ) {
                        Icon(Icons.Filled.Settings, contentDescription = "Settings")
                    }
                }
            }
        }

        // Offline indicator banner when disconnected
        if (!isOnline) {
            item {
                Surface(
                    color = StatusAmber.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, StatusAmber.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.CloudOff, contentDescription = "Offline Mode", tint = StatusAmber, modifier = Modifier.size(18.dp))
                        Text(
                            "Offline Mode — All ${PdfToolId.entries.size - 1} local PDF tools work without internet. Optional Online AI is paused.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }

        // 2. Pill Search Bar ("Search tools, files, or ask AI...")
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search tools, files, or ask AI…") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search", tint = MaterialTheme.colorScheme.onSurfaceVariant) },
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    focusedBorderColor = PaperIndigo,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                ),
                modifier = Modifier.fillMaxWidth().testTag("dashboard_search_input")
            )
            if (searchQuery.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(matchingTools, key = { it.name }) { tool ->
                        FilterChip(
                            selected = false,
                            onClick = { onLaunchTool(tool) },
                            label = { Text(tool.title) },
                            modifier = Modifier.testTag("search_tool_${tool.name.lowercase()}")
                        )
                    }
                    item {
                        FilterChip(
                            selected = false,
                            onClick = { onLaunchTool(PdfToolId.AI_ASSISTANT) },
                            label = { Text("Ask AI Assistant") },
                            leadingIcon = { Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        )
                    }
                }
            }
        }

        // 3. Four Pastel Hero Tiles (Edit PDF | Scan | Convert | AI Chat)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                heroShortcuts.forEach { item ->
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = item.containerColor),
                        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onLaunchTool(item.toolId) }
                            .testTag("hero_tile_${item.toolId.name.lowercase()}")
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 14.dp, horizontal = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(11.dp))
                                    .background(Color.White.copy(alpha = 0.85f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = item.icon,
                                    contentDescription = item.label,
                                    tint = item.iconTint,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                            Text(
                                text = item.label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF17113F),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Quick File & Utility Chips (Open PDF, Import Office, Templates, Batch)
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    QuickActionPill("Open PDF", Icons.Filled.FileOpen, PaperIndigo, "quick_open_pdf", onOpenPickerPdf)
                }
                item {
                    QuickActionPill("Bulk Sign", Icons.Filled.Draw, Color(0xFFBE185D), "quick_bulk_sign") {
                        onLaunchTool(PdfToolId.BULK_SIGN_PDF)
                    }
                }
                item {
                    QuickActionPill("Import File", Icons.Filled.UploadFile, Color(0xFF0284C7), "quick_import_doc", onImportAnyDocument)
                }
                item {
                    QuickActionPill("Forms", Icons.Filled.FactCheck, Color(0xFF7C3AED), "quick_forms") {
                        onLaunchTool(PdfToolId.CREATE_FORM)
                    }
                }
                item {
                    QuickActionPill("Local Files", Icons.Filled.FolderOpen, Color(0xFF059669), "quick_local_files") {
                        onLaunchTool(PdfToolId.LOCAL_FILES)
                    }
                }
                item {
                    QuickActionPill("Templates", Icons.Filled.DashboardCustomize, Color(0xFFDB2777), "quick_templates") {
                        onLaunchTool(PdfToolId.PDF_TEMPLATES)
                    }
                }
                item {
                    QuickActionPill("Batch", Icons.Filled.Layers, PaperAccent, "quick_batch") {
                        onLaunchTool(PdfToolId.BATCH_PROCESS)
                    }
                }
            }
        }

        // 4. All PDF Tools 3x3 Grid + View All >
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "All PDF Tools",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    TextButton(
                        onClick = onOpenAllTools,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                        modifier = Modifier.testTag("see_all_tools_button")
                    ) {
                        Text("View All", color = PaperIndigo, fontWeight = FontWeight.SemiBold)
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            contentDescription = null,
                            tint = PaperIndigo,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                coreGridTools.chunked(3).forEach { rowTools ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowTools.forEach { tool ->
                            Card(
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { onLaunchTool(tool.toolId) }
                                    .testTag("home_tool_${tool.label.lowercase().replace(" ", "_")}")
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 12.dp, horizontal = 6.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(tool.badgeBg),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = tool.icon,
                                            contentDescription = tool.label,
                                            tint = tool.iconTint,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    Text(
                                        text = tool.label,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Medium,
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 5. Recent Files Header + Shelf Chips
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Recent Files",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "100% Free · Local Storage",
                        style = MaterialTheme.typography.labelSmall,
                        color = StatusEmerald,
                        modifier = Modifier.clickable { onLaunchTool(PdfToolId.LOCAL_FILES) }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = selectedShelf == 0,
                        onClick = { selectedShelf = 0 },
                        label = { Text("Recent (${documents.size})") },
                        modifier = Modifier.testTag("shelf_recent")
                    )
                    FilterChip(
                        selected = selectedShelf == 1,
                        onClick = { selectedShelf = 1 },
                        label = { Text("Starred (${starredDocuments.size})") },
                        leadingIcon = { Icon(Icons.Filled.Star, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("shelf_starred")
                    )
                    FilterChip(
                        selected = selectedShelf == 2,
                        onClick = { selectedShelf = 2 },
                        label = { Text("History (${history.size})") },
                        leadingIcon = { Icon(Icons.Filled.History, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("shelf_history")
                    )
                }
            }
        }

        // 6. Shelf Items
        if (selectedShelf == 2) {
            if (history.isEmpty()) {
                item {
                    EmptyCardMessage("No Processing History Yet", "Every merge, split, compress, OCR, and redaction job is logged locally here.")
                }
            } else {
                items(history, key = { it.id }) { job ->
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(job.operationName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = if (job.succeeded) "Verified" else "Attention",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (job.succeeded) StatusEmerald else MaterialTheme.colorScheme.error
                                )
                            }
                            Text(job.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (job.outputPath != null) {
                                TextButton(
                                    onClick = { onOpenDocument(job.outputPath) },
                                    contentPadding = PaddingValues(0.dp)
                                ) { Text("Open Result PDF") }
                            }
                        }
                    }
                }
            }
        } else {
            if (filteredDocs.isEmpty()) {
                item {
                    Card(
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp).fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.img_empty_library_1796459688634),
                                contentDescription = "Empty Document Shelf",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.height(120.dp).fillMaxWidth(0.7f).clip(RoundedCornerShape(14.dp))
                            )
                            Text("No Matching Documents", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Open any PDF from your device storage using the Android system picker.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Button(onClick = onOpenPickerPdf) { Text("Open PDF Document") }
                        }
                    }
                }
            } else {
                items(filteredDocs, key = { it.filePath }) { doc ->
                    DocumentRowCard(
                        doc = doc,
                        onOpen = { onOpenDocument(doc.filePath) },
                        onToggleStar = { onToggleStar(doc) },
                        onRenameClick = {
                            renameTarget = doc
                            renameText = doc.displayName.removeSuffix(".pdf")
                        },
                        onShare = { onShareDocument(doc.filePath) },
                        onDelete = { deleteTarget = doc }
                    )
                }
            }
        }
    }

    if (renameTarget != null) {
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename Document") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    label = { Text("New file name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Cancel") } },
            confirmButton = {
                Button(onClick = {
                    renameTarget?.let { onRenameDocument(it, renameText) }
                    renameTarget = null
                }) { Text("Rename") }
            }
        )
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete Local PDF?") },
            text = { Text("Remove '${target.displayName}' from PaperPilot local storage? This cannot be undone.") },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } },
            confirmButton = {
                Button(onClick = {
                    onDeleteDocument(target)
                    deleteTarget = null
                }) { Text("Delete") }
            }
        )
    }
}

@Composable
private fun QuickActionPill(
    title: String,
    icon: ImageVector,
    accent: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.clickable(onClick = onClick).testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = title, tint = accent, modifier = Modifier.size(16.dp))
            Text(title, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun DocumentRowCard(
    doc: LocalDocumentEntity,
    onOpen: () -> Unit,
    onToggleStar: () -> Unit,
    onRenameClick: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val dateStr = remember(doc.lastOpenedAt) {
        SimpleDateFormat("MMM d, HH:mm", Locale.US).format(Date(doc.lastOpenedAt))
    }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .testTag("doc_card_${doc.displayName}")
    ) {
        Row(
            modifier = Modifier.padding(12.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Signature red PDF file badge matching reference
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(11.dp))
                    .background(if (doc.encrypted) PaperIndigo.copy(alpha = 0.14f) else StatusCrimson.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (doc.encrypted) Icons.Filled.Lock else Icons.Filled.PictureAsPdf,
                    contentDescription = "PDF file",
                    tint = if (doc.encrypted) PaperIndigo else StatusCrimson,
                    modifier = Modifier.size(24.dp)
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = doc.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${doc.pageCount} pg · ${PdfEngineCore.formatBytes(doc.fileSizeBytes)} · $dateStr",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onToggleStar) {
                Icon(
                    imageVector = if (doc.starred) Icons.Filled.Star else Icons.Filled.StarBorder,
                    contentDescription = if (doc.starred) "Remove star" else "Star document",
                    tint = if (doc.starred) Color(0xFFF59E0B) else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "Document options")
                }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                    DropdownMenuItem(
                        text = { Text("Rename") },
                        leadingIcon = { Icon(Icons.Filled.DriveFileRenameOutline, null) },
                        onClick = { menuExpanded = false; onRenameClick() }
                    )
                    DropdownMenuItem(
                        text = { Text("Share / Export") },
                        leadingIcon = { Icon(Icons.Filled.Share, null) },
                        onClick = { menuExpanded = false; onShare() }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete Local Copy") },
                        leadingIcon = { Icon(Icons.Filled.DeleteOutline, null, tint = MaterialTheme.colorScheme.error) },
                        onClick = { menuExpanded = false; onDelete() }
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyCardMessage(title: String, body: String) {
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
