package com.example.paperpilot.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.FitScreen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.SaveAs
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.paperpilot.data.local.BookmarkEntity
import com.example.paperpilot.domain.model.AnnotationTool
import com.example.paperpilot.domain.model.FormFieldType
import com.example.paperpilot.domain.model.ReaderViewMode
import com.example.paperpilot.domain.model.WorkspaceMode
import com.example.paperpilot.engine.PdfEditorAndAnnotator
import com.example.paperpilot.engine.PdfEngineCore
import com.example.paperpilot.ui.viewmodel.WorkspaceUiState
import com.example.ui.theme.PaperIndigo
import com.example.ui.theme.StatusEmerald
import java.io.File

@Composable
fun PdfWorkspaceScreen(
    state: WorkspaceUiState,
    bookmarks: List<BookmarkEntity>,
    initialMode: WorkspaceMode,
    isExpandedScreen: Boolean,
    onBack: () -> Unit = {},
    onOpenPickerPdf: () -> Unit,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onGoToPage: (Int) -> Unit,
    onZoomChange: (Float) -> Unit,
    onViewModeChange: (ReaderViewMode) -> Unit,
    onToggleDarkReading: () -> Unit,
    onToggleReadAloud: () -> Unit,
    onSearch: (String) -> Unit,
    onAddBookmark: (String) -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onExportPdf: (String) -> Unit,
    onSharePdf: (String) -> Unit,
    onPrintPdf: (String) -> Unit,
    onAddText: (String, PdfEditorAndAnnotator.FontChoice, Float, Boolean, Boolean, Boolean, Float, Float, String) -> Unit,
    onFindReplace: (String, String) -> Unit,
    onInsertImage: (Uri, Float, Float, Float, Float) -> Unit,
    onApplyAnnotation: (AnnotationTool, String, Float, Float) -> Unit,
    onAddFormField: (String, FormFieldType, Float, Float, Boolean, String, List<String>) -> Unit,
    onFillFormFields: (Map<String, String>) -> Unit,
    onRunRedaction: (String, String, Boolean) -> Unit,
    onApplyPageDesign: (String, Float, Float, Boolean, String, Int, String, String, Boolean, Boolean) -> Unit
) {
    var activeMode by remember(initialMode) { mutableStateOf(initialMode) }
    var tapXFraction by remember { mutableFloatStateOf(0.14f) }
    var tapYFraction by remember { mutableFloatStateOf(0.26f) }

    val activeFile = state.activeDocPath?.let { File(it) }

    if (activeFile == null || !activeFile.exists()) {
        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("No Open Document", style = MaterialTheme.typography.headlineSmall)
                Text(
                    "Open any PDF from your device or workspace to launch the multi-tab PaperPilot Editor.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onBack, modifier = Modifier.testTag("workspace_empty_back")) {
                        Text("Back")
                    }
                    Button(onClick = onOpenPickerPdf, modifier = Modifier.testTag("workspace_open_pdf")) {
                        Text("Open PDF")
                    }
                }
            }
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize().testTag("pdf_workspace_screen")) {
        // 1. Multi-Document Tab Bar
        LazyRow(
            modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow).padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(state.openTabPaths, key = { it }) { path ->
                val selected = path == state.activeDocPath
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.clickable { onSelectTab(path) }
                ) {
                    Row(
                        modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = File(path).name.take(22),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        IconButton(onClick = { onCloseTab(path) }, modifier = Modifier.size(22.dp)) {
                            Icon(Icons.Filled.Close, contentDescription = "Close tab", modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }
            item {
                TextButton(onClick = onOpenPickerPdf, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)) {
                    Text("+ Open")
                }
            }
        }

        // 2. Top Studio Controls (Undo/Redo, Page Nav, Zoom, Dark Reading, TTS, Export/Share)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("workspace_back_button")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            IconButton(onClick = onUndo, enabled = state.canUndo, modifier = Modifier.testTag("undo_button")) {
                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo")
            }
            IconButton(onClick = onRedo, enabled = state.canRedo, modifier = Modifier.testTag("redo_button")) {
                Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = "Redo")
            }
            IconButton(onClick = { onGoToPage(state.currentPageIndex - 1) }, enabled = state.currentPageIndex > 0) {
                Icon(Icons.AutoMirrored.Filled.NavigateBefore, contentDescription = "Previous page")
            }
            Text(
                text = "${state.currentPageIndex + 1} / ${state.totalPages.coerceAtLeast(1)}",
                style = MaterialTheme.typography.labelLarge
            )
            IconButton(onClick = { onGoToPage(state.currentPageIndex + 1) }, enabled = state.currentPageIndex + 1 < state.totalPages) {
                Icon(Icons.AutoMirrored.Filled.NavigateNext, contentDescription = "Next page")
            }
            IconButton(onClick = { onZoomChange(state.zoomScale - 0.2f) }) {
                Icon(Icons.Filled.ZoomOut, contentDescription = "Zoom out")
            }
            Text("${(state.zoomScale * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
            IconButton(onClick = { onZoomChange(state.zoomScale + 0.2f) }) {
                Icon(Icons.Filled.ZoomIn, contentDescription = "Zoom in")
            }
            IconButton(
                onClick = { onZoomChange(if (state.zoomScale > 0.9f) 0.8f else 1.0f) },
                modifier = Modifier.testTag("fit_page_width_button")
            ) {
                Icon(Icons.Filled.FitScreen, contentDescription = "Toggle Fit Page / Fit Width")
            }
            IconButton(onClick = onToggleDarkReading, modifier = Modifier.testTag("dark_reading_button")) {
                Icon(
                    Icons.Filled.Contrast,
                    contentDescription = "Dark Reading Mode",
                    tint = if (state.darkReadingMode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                )
            }
            IconButton(onClick = onToggleReadAloud, modifier = Modifier.testTag("read_aloud_button")) {
                Icon(
                    imageVector = if (state.isReadingAloud) Icons.Filled.StopCircle else Icons.Filled.RecordVoiceOver,
                    contentDescription = "Read Aloud",
                    tint = if (state.isReadingAloud) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                )
            }
            IconButton(onClick = { onPrintPdf(activeFile.absolutePath) }, modifier = Modifier.testTag("print_pdf_button")) {
                Icon(Icons.Filled.Print, contentDescription = "Print PDF")
            }
            IconButton(onClick = { onExportPdf(activeFile.absolutePath) }) {
                Icon(Icons.Filled.SaveAs, contentDescription = "Save As / Export")
            }
            IconButton(onClick = { onSharePdf(activeFile.absolutePath) }) {
                Icon(Icons.Filled.Share, contentDescription = "Share PDF")
            }
        }

        // 3. Mode Switcher Strip
        LazyRow(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(WorkspaceMode.entries) { mode ->
                FilterChip(
                    selected = activeMode == mode,
                    onClick = { activeMode = mode },
                    label = { Text(mode.label) },
                    modifier = Modifier.testTag("workspace_mode_${mode.name.lowercase()}")
                )
            }
        }

        HorizontalDivider()

        // 4. Adaptive Body: Side-by-Side Inspector on Tablets, Stacked Canvas + Panel on Phones
        if (isExpandedScreen) {
            Row(modifier = Modifier.fillMaxSize()) {
                DocumentCanvasPane(
                    state = state,
                    tapX = tapXFraction,
                    tapY = tapYFraction,
                    showPlacementCrosshair = activeMode in listOf(WorkspaceMode.EDIT, WorkspaceMode.ANNOTATE, WorkspaceMode.FORMS),
                    onTapNormalized = { x, y -> tapXFraction = x; tapYFraction = y },
                    modifier = Modifier.weight(1.35f).fillMaxHeight()
                )
                HorizontalDivider(modifier = Modifier.width(1.dp).fillMaxHeight())
                WorkspaceInspectorPanel(
                    mode = activeMode,
                    state = state,
                    bookmarks = bookmarks,
                    activePath = activeFile.absolutePath,
                    tapX = tapXFraction,
                    tapY = tapYFraction,
                    onViewModeChange = onViewModeChange,
                    onSearch = onSearch,
                    onGoToPage = onGoToPage,
                    onAddBookmark = onAddBookmark,
                    onDeleteBookmark = onDeleteBookmark,
                    onAddText = onAddText,
                    onFindReplace = onFindReplace,
                    onInsertImage = onInsertImage,
                    onApplyAnnotation = onApplyAnnotation,
                    onAddFormField = onAddFormField,
                    onFillFormFields = onFillFormFields,
                    onRunRedaction = onRunRedaction,
                    onApplyPageDesign = onApplyPageDesign,
                    modifier = Modifier.weight(1f).fillMaxHeight()
                )
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                DocumentCanvasPane(
                    state = state,
                    tapX = tapXFraction,
                    tapY = tapYFraction,
                    showPlacementCrosshair = activeMode in listOf(WorkspaceMode.EDIT, WorkspaceMode.ANNOTATE, WorkspaceMode.FORMS),
                    onTapNormalized = { x, y -> tapXFraction = x; tapYFraction = y },
                    modifier = Modifier.fillMaxWidth().weight(1.05f)
                )
                HorizontalDivider()
                WorkspaceInspectorPanel(
                    mode = activeMode,
                    state = state,
                    bookmarks = bookmarks,
                    activePath = activeFile.absolutePath,
                    tapX = tapXFraction,
                    tapY = tapYFraction,
                    onViewModeChange = onViewModeChange,
                    onSearch = onSearch,
                    onGoToPage = onGoToPage,
                    onAddBookmark = onAddBookmark,
                    onDeleteBookmark = onDeleteBookmark,
                    onAddText = onAddText,
                    onFindReplace = onFindReplace,
                    onInsertImage = onInsertImage,
                    onApplyAnnotation = onApplyAnnotation,
                    onAddFormField = onAddFormField,
                    onFillFormFields = onFillFormFields,
                    onRunRedaction = onRunRedaction,
                    onApplyPageDesign = onApplyPageDesign,
                    modifier = Modifier.fillMaxWidth().weight(0.95f)
                )
            }
        }
    }
}

@Composable
private fun DocumentCanvasPane(
    state: WorkspaceUiState,
    tapX: Float,
    tapY: Float,
    showPlacementCrosshair: Boolean,
    onTapNormalized: (Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(12.dp),
        contentAlignment = Alignment.Center
    ) {
        when {
            state.isRenderingPage && state.renderedPage == null -> {
                CircularProgressIndicator()
            }
            state.pageRenderError != null -> {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Text(
                        text = state.pageRenderError,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }
            state.renderedPage != null -> {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.verticalScroll(rememberScrollState())
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp))
                            .graphicsLayer(scaleX = state.zoomScale.coerceIn(0.75f, 2.2f), scaleY = state.zoomScale.coerceIn(0.75f, 2.2f))
                            .pointerInput(Unit) {
                                detectTapGestures { offset ->
                                    if (size.width > 0 && size.height > 0) {
                                        onTapNormalized(
                                            (offset.x / size.width).coerceIn(0.05f, 0.90f),
                                            (offset.y / size.height).coerceIn(0.05f, 0.92f)
                                        )
                                    }
                                }
                            }
                    ) {
                        Image(
                            bitmap = state.renderedPage.asImageBitmap(),
                            contentDescription = "PDF Page ${state.currentPageIndex + 1}",
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier.fillMaxWidth(if (state.secondSpreadPage != null) 0.48f else 0.96f)
                        )
                        if (showPlacementCrosshair) {
                            Surface(
                                color = PaperIndigo.copy(alpha = 0.86f),
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                            ) {
                                Text(
                                    text = "Target: (${(tapX * 100).toInt()}%, ${(tapY * 100).toInt()}%) · Tap page to move",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }

                    if (state.secondSpreadPage != null) {
                        Image(
                            bitmap = state.secondSpreadPage.asImageBitmap(),
                            contentDescription = "PDF Spread Page ${state.currentPageIndex + 2}",
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier
                                .fillMaxWidth(0.48f)
                                .clip(RoundedCornerShape(6.dp))
                                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(6.dp))
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkspaceInspectorPanel(
    mode: WorkspaceMode,
    state: WorkspaceUiState,
    bookmarks: List<BookmarkEntity>,
    activePath: String,
    tapX: Float,
    tapY: Float,
    onViewModeChange: (ReaderViewMode) -> Unit,
    onSearch: (String) -> Unit,
    onGoToPage: (Int) -> Unit,
    onAddBookmark: (String) -> Unit,
    onDeleteBookmark: (Long) -> Unit,
    onAddText: (String, PdfEditorAndAnnotator.FontChoice, Float, Boolean, Boolean, Boolean, Float, Float, String) -> Unit,
    onFindReplace: (String, String) -> Unit,
    onInsertImage: (Uri, Float, Float, Float, Float) -> Unit,
    onApplyAnnotation: (AnnotationTool, String, Float, Float) -> Unit,
    onAddFormField: (String, FormFieldType, Float, Float, Boolean, String, List<String>) -> Unit,
    onFillFormFields: (Map<String, String>) -> Unit,
    onRunRedaction: (String, String, Boolean) -> Unit,
    onApplyPageDesign: (String, Float, Float, Boolean, String, Int, String, String, Boolean, Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .background(MaterialTheme.colorScheme.surface)
            .verticalScroll(rememberScrollState())
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        when (mode) {
            WorkspaceMode.READ -> {
                Text("Reader Tools & Properties", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ReaderViewMode.entries.forEach { vm ->
                        FilterChip(selected = state.viewMode == vm, onClick = { onViewModeChange(vm) }, label = { Text(vm.label) })
                    }
                }

                // Search inside PDF
                var q by remember { mutableStateOf(state.searchQuery) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = q,
                        onValueChange = { q = it },
                        label = { Text("Find text in PDF") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(onClick = { onSearch(q) }, modifier = Modifier.testTag("workspace_search_go")) {
                        Icon(Icons.Filled.Search, contentDescription = "Search")
                    }
                }
                if (state.searchMatches.isNotEmpty()) {
                    state.searchMatches.forEach { match ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth().clickable { onGoToPage(match.pageIndex) }
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text("Page ${match.pageIndex + 1} (${match.matchCount} match)", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                Text(match.snippet, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                            }
                        }
                    }
                }

                // Bookmarks
                var bmLabel by remember { mutableStateOf("") }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = bmLabel,
                        onValueChange = { bmLabel = it },
                        label = { Text("Bookmark label (Page ${state.currentPageIndex + 1})") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { onAddBookmark(bmLabel); bmLabel = "" }) {
                        Icon(Icons.Filled.BookmarkAdd, contentDescription = "Add Bookmark", tint = MaterialTheme.colorScheme.primary)
                    }
                }
                bookmarks.forEach { bm ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { onGoToPage(bm.pageIndex) }.padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("${bm.label} (p.${bm.pageIndex + 1})", style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = { onDeleteBookmark(bm.id) }) { Text("Remove") }
                    }
                }

                // Document Properties
                state.documentProperties?.let { props ->
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Filled.Info, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                                Text("Document Properties", style = MaterialTheme.typography.titleSmall)
                            }
                            Text("Title: ${props.title}", style = MaterialTheme.typography.bodySmall)
                            Text("Author: ${props.author} · Pages: ${props.pageCount}", style = MaterialTheme.typography.bodySmall)
                            Text("Size: ${PdfEngineCore.formatBytes(props.fileSizeBytes)} · Links: ${props.linksCount} · Attachments: ${props.attachments.size}", style = MaterialTheme.typography.bodySmall)
                            Text("SHA-256: ${props.sha256Short} · PDF/A: ${if (props.isPdfA) "Yes" else "No"}", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }

            WorkspaceMode.EDIT -> {
                var newText by remember { mutableStateOf("") }
                var fontChoice by remember { mutableStateOf(PdfEditorAndAnnotator.FontChoice.HELVETICA) }
                var fontSize by remember { mutableFloatStateOf(14f) }
                var bold by remember { mutableStateOf(false) }
                var italic by remember { mutableStateOf(false) }
                var underline by remember { mutableStateOf(false) }
                var linkUrl by remember { mutableStateOf("") }
                var findStr by remember { mutableStateOf("") }
                var replaceStr by remember { mutableStateOf("") }
                var imgWidthFrac by remember { mutableFloatStateOf(0.35f) }
                var imgRotation by remember { mutableFloatStateOf(0f) }

                val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
                    if (uri != null) onInsertImage(uri, tapX, tapY, imgWidthFrac, imgRotation)
                }

                Text("Add Formatted Text & Hyperlink", style = MaterialTheme.typography.titleMedium)
                OutlinedTextField(
                    value = newText,
                    onValueChange = { newText = it },
                    label = { Text("Text to write into PDF stream") },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PdfEditorAndAnnotator.FontChoice.entries.forEach { fc ->
                        FilterChip(selected = fontChoice == fc, onClick = { fontChoice = fc }, label = { Text(fc.label.substringBefore(" ")) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = bold, onClick = { bold = !bold }, label = { Text("Bold") })
                    FilterChip(selected = italic, onClick = { italic = !italic }, label = { Text("Italic") })
                    FilterChip(selected = underline, onClick = { underline = !underline }, label = { Text("Underline") })
                }
                Text("Font Size: ${fontSize.toInt()} pt", style = MaterialTheme.typography.labelMedium)
                Slider(value = fontSize, onValueChange = { fontSize = it }, valueRange = 8f..36f)
                OutlinedTextField(
                    value = linkUrl,
                    onValueChange = { linkUrl = it },
                    label = { Text("Optional Hyperlink URL (https://...)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = { onAddText(newText, fontChoice, fontSize, bold, italic, underline, tapX, tapY, linkUrl); newText = "" },
                    enabled = newText.isNotBlank(),
                    modifier = Modifier.fillMaxWidth().testTag("commit_text_edit_button")
                ) { Text("Commit Text to Page ${state.currentPageIndex + 1}") }

                HorizontalDivider()
                Text("Find & Replace Existing Stream Text", style = MaterialTheme.typography.titleSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = findStr, onValueChange = { findStr = it }, label = { Text("Find") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = replaceStr, onValueChange = { replaceStr = it }, label = { Text("Replace") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                OutlinedButton(
                    onClick = { onFindReplace(findStr, replaceStr) },
                    enabled = findStr.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Replace in PDF Stream") }

                HorizontalDivider()
                Text("Insert Image (Width ${(imgWidthFrac * 100).toInt()}% · Rot ${imgRotation.toInt()}°)", style = MaterialTheme.typography.titleSmall)
                Slider(value = imgWidthFrac, onValueChange = { imgWidthFrac = it }, valueRange = 0.15f..0.85f)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { imgRotation = (imgRotation + 90f) % 360f }) { Text("Rotate +90°") }
                    Button(
                        onClick = { imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        modifier = Modifier.weight(1f)
                    ) { Text("Pick & Embed Image") }
                }
            }

            WorkspaceMode.ANNOTATE -> {
                var selectedTool by remember { mutableStateOf(AnnotationTool.HIGHLIGHT) }
                var noteText by remember { mutableStateOf("") }
                Text("Annotate PDF (Tool 03)", style = MaterialTheme.typography.titleMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(AnnotationTool.entries) { t ->
                        FilterChip(selected = selectedTool == t, onClick = { selectedTool = t }, label = { Text(t.label) })
                    }
                }
                if (selectedTool in listOf(AnnotationTool.STICKY_NOTE, AnnotationTool.TEXT_BOX)) {
                    OutlinedTextField(
                        value = noteText,
                        onValueChange = { noteText = it },
                        label = { Text("Annotation comment / callout text") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Button(
                    onClick = { onApplyAnnotation(selectedTool, noteText, tapX, tapY) },
                    modifier = Modifier.fillMaxWidth().testTag("apply_annotation_button")
                ) { Text("Apply ${selectedTool.label} at Tap Target") }
            }

            WorkspaceMode.FORMS -> {
                var formsTab by remember { mutableIntStateOf(0) } // 0: Create Fields, 1: Fill & Save Values
                var fieldName by remember { mutableStateOf("Applicant_Name") }
                var fieldType by remember { mutableStateOf(FormFieldType.TEXT) }
                var isRequired by remember { mutableStateOf(false) }
                var defaultVal by remember { mutableStateOf("") }
                var optionsCsv by remember { mutableStateOf("Option A, Option B, Option C") }

                val fieldMap = remember(state.formFields) {
                    mutableStateMapOf<String, String>().apply {
                        state.formFields.forEach { put(it.fullyQualifiedName, it.value) }
                    }
                }

                Text("Create & Fill AcroForms (Tool 11)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = formsTab == 0,
                        onClick = { formsTab = 0 },
                        label = { Text("Create Fields") },
                        modifier = Modifier.testTag("forms_create_tab")
                    )
                    FilterChip(
                        selected = formsTab == 1,
                        onClick = { formsTab = 1 },
                        label = { Text("Fill & Save (${state.formFields.size})") },
                        modifier = Modifier.testTag("forms_fill_tab")
                    )
                }

                if (formsTab == 0) {
                    OutlinedTextField(
                        value = fieldName,
                        onValueChange = { fieldName = it },
                        label = { Text("Field Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(FormFieldType.entries) { ft ->
                            FilterChip(selected = fieldType == ft, onClick = { fieldType = ft }, label = { Text(ft.label) })
                        }
                    }
                    OutlinedTextField(
                        value = defaultVal,
                        onValueChange = { defaultVal = it },
                        label = { Text("Default Value (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (fieldType == FormFieldType.DROPDOWN || fieldType == FormFieldType.RADIO) {
                        OutlinedTextField(
                            value = optionsCsv,
                            onValueChange = { optionsCsv = it },
                            label = { Text("Options (comma-separated)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = isRequired, onCheckedChange = { isRequired = it })
                        Text("Mark field as required (*)", style = MaterialTheme.typography.bodySmall)
                    }
                    Button(
                        onClick = {
                            val opts = optionsCsv.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                            onAddFormField(fieldName, fieldType, tapX, tapY, isRequired, defaultVal, opts)
                        },
                        modifier = Modifier.fillMaxWidth().testTag("add_form_field_button")
                    ) { Text("Insert ${fieldType.label} on Page ${state.currentPageIndex + 1}") }
                } else {
                    if (state.formFields.isEmpty()) {
                        Text(
                            "No AcroForm fields detected on this PDF yet. Switch to Create Fields to add Text, Multiline, Checkbox, Radio, Dropdown, or Date fields.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        state.formFields.forEach { field ->
                            if (field.fieldType.equals("Checkbox", true)) {
                                val checked = (fieldMap[field.fullyQualifiedName] ?: "").let {
                                    it.equals("true", true) || it.equals("yes", true) || it.equals("on", true)
                                }
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                                    Checkbox(
                                        checked = checked,
                                        onCheckedChange = { fieldMap[field.fullyQualifiedName] = if (it) "Yes" else "Off" }
                                    )
                                    Text("${field.fullyQualifiedName} (Checkbox)", style = MaterialTheme.typography.bodyMedium)
                                }
                            } else if (field.options.isNotEmpty()) {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("${field.fullyQualifiedName} (${field.fieldType})", style = MaterialTheme.typography.labelLarge)
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        items(field.options) { opt ->
                                            FilterChip(
                                                selected = fieldMap[field.fullyQualifiedName] == opt,
                                                onClick = { fieldMap[field.fullyQualifiedName] = opt },
                                                label = { Text(opt) }
                                            )
                                        }
                                    }
                                }
                            } else {
                                OutlinedTextField(
                                    value = fieldMap[field.fullyQualifiedName] ?: "",
                                    onValueChange = { fieldMap[field.fullyQualifiedName] = it },
                                    label = { Text("${field.fullyQualifiedName} (${field.fieldType})") },
                                    singleLine = !field.fieldType.equals("Multiline", true),
                                    minLines = if (field.fieldType.equals("Multiline", true)) 3 else 1,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                        Button(
                            onClick = { onFillFormFields(fieldMap.toMap()) },
                            modifier = Modifier.fillMaxWidth().testTag("save_form_values_button")
                        ) { Text("Save Filled Form PDF") }
                    }
                }
            }

            WorkspaceMode.REDACT -> {
                var termsInput by remember { mutableStateOf("CONFIDENTIAL-ACCOUNT-9941") }
                var scrubMetadata by remember { mutableStateOf(true) }
                val markedTerms = remember(termsInput) {
                    termsInput.split(",", "\n").map { it.trim() }.filter { it.isNotEmpty() }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Mark for Redaction (Tool 13)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Surface(color = Color.Black, shape = RoundedCornerShape(8.dp)) {
                        Text(
                            "${markedTerms.size} Marked",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
                Text(
                    "Marks sensitive values and permanently removes underlying content streams, scrubs metadata, and verifies zero matches remain.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = termsInput,
                    onValueChange = { termsInput = it },
                    label = { Text("Sensitive terms to permanently remove (comma-separated)") },
                    modifier = Modifier.fillMaxWidth().testTag("redaction_terms_input")
                )
                if (markedTerms.isNotEmpty()) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Redaction Preview (Will Be Permanently Stripped)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            markedTerms.take(4).forEach { term ->
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Surface(color = Color.Black, shape = RoundedCornerShape(4.dp)) {
                                        Text("████████████", style = MaterialTheme.typography.labelSmall, color = Color.Black, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
                                    }
                                    Text(term, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = scrubMetadata, onCheckedChange = { scrubMetadata = it })
                    Text("Scrub Author, Creator, Producer & XMP metadata", style = MaterialTheme.typography.bodySmall)
                }
                Button(
                    onClick = { onRunRedaction(activePath, termsInput, scrubMetadata) },
                    enabled = markedTerms.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth().testTag("apply_redaction_button")
                ) { Text("Apply Permanent Redaction & Verify") }

                state.lastRedactionAudit?.let { audit ->
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (audit.verifiedClean) StatusEmerald.copy(alpha = 0.14f) else MaterialTheme.colorScheme.errorContainer
                        )
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Filled.VerifiedUser, null, tint = if (audit.verifiedClean) StatusEmerald else MaterialTheme.colorScheme.error)
                                Text(
                                    if (audit.verifiedClean) "Verified Permanently Redacted" else "Verification Warning",
                                    style = MaterialTheme.typography.titleSmall
                                )
                            }
                            Text("Remaining occurrences detected: ${audit.remainingOccurrences}", style = MaterialTheme.typography.bodySmall)
                            Text("Pages audited: ${audit.pagesProcessed} · Metadata scrubbed: ${audit.metadataScrubbed}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            WorkspaceMode.DESIGN -> {
                var designTab by remember { mutableStateOf(0) } // 0: Watermark, 1: Page Number & Headers
                var wmText by remember { mutableStateOf("CONFIDENTIAL") }
                var wmOpacity by remember { mutableFloatStateOf(0.35f) }
                var wmSize by remember { mutableFloatStateOf(42f) }
                var addPageNums by remember { mutableStateOf(true) }
                var batesPrefix by remember { mutableStateOf("PP-") }
                var header by remember { mutableStateOf("") }
                var footer by remember { mutableStateOf("") }
                var border by remember { mutableStateOf(false) }
                var tintBg by remember { mutableStateOf(false) }

                Text("Watermark & Page Number (Tool 14)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = designTab == 0, onClick = { designTab = 0 }, label = { Text("Watermark") })
                    FilterChip(selected = designTab == 1, onClick = { designTab = 1 }, label = { Text("Page Number & Headers") })
                }

                if (designTab == 0) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1.3f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = wmText,
                                onValueChange = { wmText = it },
                                label = { Text("Watermark Text") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text("Opacity: ${(wmOpacity * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
                            Slider(value = wmOpacity, onValueChange = { wmOpacity = it }, valueRange = 0.08f..0.75f)
                            Text("Font Size: ${wmSize.toInt()} pt", style = MaterialTheme.typography.labelMedium)
                            Slider(value = wmSize, onValueChange = { wmSize = it }, valueRange = 18f..72f)
                        }
                        // Live diagonal watermark preview card matching Reference Tool #15
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color.White,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.weight(0.75f).height(148.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                Text(
                                    text = wmText.ifBlank { "PREVIEW" },
                                    color = Color(0xFFDC4C5B).copy(alpha = wmOpacity),
                                    fontWeight = FontWeight.ExtraBold,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    modifier = Modifier.graphicsLayer(rotationZ = -35f)
                                )
                            }
                        }
                    }
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = batesPrefix, onValueChange = { batesPrefix = it }, label = { Text("Bates Prefix") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = header, onValueChange = { header = it }, label = { Text("Header") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                    OutlinedTextField(value = footer, onValueChange = { footer = it }, label = { Text("Footer Text") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = addPageNums, onClick = { addPageNums = !addPageNums }, label = { Text("Page #") })
                        FilterChip(selected = border, onClick = { border = !border }, label = { Text("Border") })
                        FilterChip(selected = tintBg, onClick = { tintBg = !tintBg }, label = { Text("Paper Tint") })
                    }
                }
                Button(
                    onClick = { onApplyPageDesign(wmText, wmOpacity, wmSize, addPageNums, batesPrefix, 1, header, footer, border, tintBg) },
                    modifier = Modifier.fillMaxWidth().testTag("apply_page_design_button")
                ) { Text("Apply Page Design to Document") }
            }
        }
    }
}
