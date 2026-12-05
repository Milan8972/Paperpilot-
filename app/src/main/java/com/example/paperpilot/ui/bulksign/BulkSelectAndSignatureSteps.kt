package com.example.paperpilot.ui.bulksign

import android.content.ClipDescription
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.mimeTypes
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.paperpilot.data.local.LocalDocumentEntity
import com.example.paperpilot.domain.model.BulkPdfItem
import com.example.paperpilot.domain.model.SavedSignatureRecord
import com.example.paperpilot.domain.model.SignatureCreationMethod
import com.example.paperpilot.domain.model.SignatureEditParams
import com.example.paperpilot.domain.model.TypedSignatureFont
import com.example.paperpilot.engine.PdfEngineCore
import com.example.paperpilot.ui.viewmodel.BulkSignatureUiState
import com.example.ui.theme.PaperAccent
import com.example.ui.theme.PaperDeepNavy
import com.example.ui.theme.PaperIndigo
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusCrimson
import com.example.ui.theme.StatusEmerald
import java.io.File
import kotlin.math.roundToInt

/**
 * Screen 1: Bulk PDF Selection
 * Supports multi-select SAF file picker, PaperPilot library picker, drag-and-drop dropzone,
 * file size & page count metadata, individual removal, and Clear All.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BulkPdfSelectionStep(
    state: BulkSignatureUiState,
    workspaceDocuments: List<LocalDocumentEntity>,
    onPickMultiplePdfs: () -> Unit,
    onDroppedPdfUris: (List<Uri>) -> Unit,
    onAddLibraryPaths: (List<String>) -> Unit,
    onRemovePdf: (String) -> Unit,
    onClearAll: () -> Unit
) {
    var showLibraryDialog by remember { mutableStateOf(false) }
    var isDragHovering by remember { mutableStateOf(false) }

    val dropTarget = remember(onDroppedPdfUris) {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) {
                isDragHovering = true
            }

            override fun onExited(event: DragAndDropEvent) {
                isDragHovering = false
            }

            override fun onEnded(event: DragAndDropEvent) {
                isDragHovering = false
            }

            override fun onDrop(event: DragAndDropEvent): Boolean {
                isDragHovering = false
                val clipData = event.toAndroidDragEvent().clipData ?: return false
                val uris = buildList {
                    for (i in 0 until clipData.itemCount) {
                        clipData.getItemAt(i)?.uri?.let { add(it) }
                    }
                }
                if (uris.isNotEmpty()) {
                    onDroppedPdfUris(uris)
                    return true
                }
                return false
            }
        }
    }

    if (showLibraryDialog) {
        WorkspacePdfMultiPickerDialog(
            documents = workspaceDocuments,
            alreadySelectedPaths = state.selectedPdfs.map { it.filePath }.toSet(),
            onDismiss = { showLibraryDialog = false },
            onConfirm = { paths ->
                showLibraryDialog = false
                onAddLibraryPaths(paths)
            }
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("bulk_step_select_pdfs"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Multi-Select & Drag-and-Drop Dropzone Card
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (isDragHovering) PaperIndigo.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surface
                ),
                border = BorderStroke(
                    width = if (isDragHovering) 2.dp else 1.dp,
                    color = if (isDragHovering) PaperIndigo else MaterialTheme.colorScheme.outlineVariant
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .dragAndDropTarget(
                        shouldStartDragAndDrop = { event ->
                            event.mimeTypes().any { it == "application/pdf" || it == ClipDescription.MIMETYPE_TEXT_URILIST || it.startsWith("application/") }
                        },
                        target = dropTarget
                    )
                    .testTag("bulk_pdf_dropzone")
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(PaperIndigo.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.UploadFile, contentDescription = "Select PDFs", tint = PaperIndigo, modifier = Modifier.size(28.dp))
                    }
                    Text(
                        text = if (isDragHovering) "Drop PDF Files Here" else "Select Multiple PDF Documents",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Choose multiple PDFs at once via Android file picker, add from your PaperPilot library, or drag & drop on split-screen/tablets. Original files are never modified.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onPickMultiplePdfs,
                            modifier = Modifier.weight(1f).testTag("bulk_pick_pdfs_button")
                        ) {
                            Icon(Icons.Filled.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Select PDFs")
                        }
                        OutlinedButton(
                            onClick = { showLibraryDialog = true },
                            enabled = workspaceDocuments.isNotEmpty(),
                            modifier = Modifier.weight(1f).testTag("bulk_add_library_button")
                        ) {
                            Icon(Icons.Filled.FolderCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("From Library")
                        }
                    }
                    if (state.isImportingFiles) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text("Inspecting selected PDFs…", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }

        // Selected Queue Summary Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Selected PDFs (${state.selectedPdfs.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    if (state.selectedPdfs.isNotEmpty()) {
                        val totalBytes = state.selectedPdfs.sumOf { it.fileSizeBytes }
                        val totalPages = state.selectedPdfs.sumOf { it.pageCount }
                        Text(
                            text = "${state.validPdfCount} ready • $totalPages total pages • ${PdfEngineCore.formatBytes(totalBytes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (state.selectedPdfs.isNotEmpty()) {
                    TextButton(
                        onClick = onClearAll,
                        modifier = Modifier.testTag("bulk_clear_all_button")
                    ) {
                        Text("Clear All", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }

        if (state.selectedPdfs.isEmpty()) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text(
                        text = "No PDFs queued yet. Tap 'Select PDFs' or 'From Library' to build your bulk signing batch.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(16.dp)
                    )
                }
            }
        } else {
            items(state.selectedPdfs, key = { it.id }) { item ->
                BulkPdfQueueCard(item = item, onRemove = { onRemovePdf(item.id) })
            }
        }
    }
}

@Composable
private fun BulkPdfQueueCard(
    item: BulkPdfItem,
    onRemove: () -> Unit
) {
    val hasError = item.validationError != null
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            1.dp,
            if (hasError) MaterialTheme.colorScheme.error.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier.fillMaxWidth().testTag("bulk_pdf_card_${item.displayName}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (hasError) StatusAmber.copy(alpha = 0.16f) else StatusCrimson.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = when {
                        item.isEncrypted -> Icons.Filled.Lock
                        hasError -> Icons.Filled.ErrorOutline
                        else -> Icons.Filled.PictureAsPdf
                    },
                    contentDescription = null,
                    tint = if (hasError) StatusAmber else StatusCrimson,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = item.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (hasError) {
                    Text(
                        text = item.validationError!!,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                } else {
                    Text(
                        text = "${item.pageCount} page(s) • ${PdfEngineCore.formatBytes(item.fileSizeBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            IconButton(
                onClick = onRemove,
                modifier = Modifier.testTag("remove_pdf_${item.displayName}")
            ) {
                Icon(Icons.Filled.Close, contentDescription = "Remove ${item.displayName}")
            }
        }
    }
}

@Composable
private fun WorkspacePdfMultiPickerDialog(
    documents: List<LocalDocumentEntity>,
    alreadySelectedPaths: Set<String>,
    onDismiss: () -> Unit,
    onConfirm: (List<String>) -> Unit
) {
    var chosen by remember { mutableStateOf(alreadySelectedPaths) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add PDFs from Library") },
        text = {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().height(280.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(documents, key = { it.filePath }) { doc ->
                    val checked = doc.filePath in chosen
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                chosen = if (checked) chosen - doc.filePath else chosen + doc.filePath
                            }
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = checked, onCheckedChange = {
                            chosen = if (checked) chosen - doc.filePath else chosen + doc.filePath
                        })
                        Column(modifier = Modifier.weight(1f)) {
                            Text(doc.displayName, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${doc.pageCount} pg • ${PdfEngineCore.formatBytes(doc.fileSizeBytes)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            Button(
                onClick = { onConfirm((chosen - alreadySelectedPaths).toList()) },
                enabled = (chosen - alreadySelectedPaths).isNotEmpty(),
                modifier = Modifier.testTag("confirm_library_picker_button")
            ) {
                Text("Add Selected (${(chosen - alreadySelectedPaths).size})")
            }
        }
    )
}

/**
 * Screen 2: Signature Upload & Creation
 * Four signature methods: Upload PNG/JPG/JPEG, Draw on touchscreen, Type with fonts, Saved Library.
 */
@Composable
fun SignatureCreationStep(
    state: BulkSignatureUiState,
    onSelectMethod: (SignatureCreationMethod) -> Unit,
    onPickSignatureImage: () -> Unit,
    onDrawnSignatureCaptured: (Bitmap) -> Unit,
    onTypedSignatureChanged: (String, TypedSignatureFont, Int) -> Unit,
    onSelectSavedSignature: (SavedSignatureRecord) -> Unit,
    onDeleteSavedSignature: (String) -> Unit,
    onSaveCurrentToLibrary: () -> Unit
) {
    val inkSwatches = remember {
        listOf(
            "Navy" to AndroidColor.rgb(23, 17, 63),
            "Black" to AndroidColor.rgb(18, 18, 22),
            "Royal Blue" to AndroidColor.rgb(29, 78, 216),
            "Indigo" to AndroidColor.rgb(81, 70, 199),
            "Crimson" to AndroidColor.rgb(185, 28, 28)
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("bulk_step_create_signature"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(SignatureCreationMethod.entries) { method ->
                    FilterChip(
                        selected = state.activeCreationMethod == method,
                        onClick = { onSelectMethod(method) },
                        leadingIcon = {
                            val icon = when (method) {
                                SignatureCreationMethod.UPLOAD_IMAGE -> Icons.Filled.Image
                                SignatureCreationMethod.DRAW -> Icons.Filled.Draw
                                SignatureCreationMethod.TYPE -> Icons.Filled.TextFields
                                SignatureCreationMethod.SAVED_LIBRARY -> Icons.Filled.BookmarkAdd
                            }
                            Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = {
                            val suffix = if (method == SignatureCreationMethod.SAVED_LIBRARY && state.savedSignatures.isNotEmpty()) {
                                " (${state.savedSignatures.size})"
                            } else ""
                            Text(method.label + suffix)
                        },
                        modifier = Modifier.testTag("sig_method_${method.name.lowercase()}")
                    )
                }
            }
        }

        item {
            when (state.activeCreationMethod) {
                SignatureCreationMethod.UPLOAD_IMAGE -> {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(Icons.Filled.Image, contentDescription = null, tint = PaperIndigo, modifier = Modifier.size(36.dp))
                            Text("Upload Handwritten Signature", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(
                                "Supports transparent PNG, JPG, and JPEG images via Android Photo Picker (zero broad storage permissions). You can crop, resize, and remove white backgrounds on the next step.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(
                                onClick = onPickSignatureImage,
                                modifier = Modifier.fillMaxWidth().testTag("upload_signature_image_button")
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Choose PNG / JPG Signature")
                            }
                        }
                    }
                }

                SignatureCreationMethod.DRAW -> {
                    BulkSignatureDrawPad(
                        inkSwatches = inkSwatches,
                        onCaptureBitmap = onDrawnSignatureCaptured
                    )
                }

                SignatureCreationMethod.TYPE -> {
                    BulkTypedSignatureCard(
                        typedText = state.typedText,
                        selectedFont = state.typedFont,
                        selectedColorArgb = state.editParams.inkColorArgb,
                        inkSwatches = inkSwatches,
                        onChanged = onTypedSignatureChanged
                    )
                }

                SignatureCreationMethod.SAVED_LIBRARY -> {
                    SavedSignatureLibrarySection(
                        savedSignatures = state.savedSignatures,
                        onSelect = onSelectSavedSignature,
                        onDelete = onDeleteSavedSignature
                    )
                }
            }
        }

        // Live Current Signature Preview Card
        state.editedSignatureBitmap?.let { previewBmp ->
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, StatusEmerald.copy(alpha = 0.5f)),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth().testTag("active_signature_preview_card")
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = StatusEmerald, modifier = Modifier.size(18.dp))
                                Text("Active Signature Ready", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            }
                            TextButton(
                                onClick = onSaveCurrentToLibrary,
                                modifier = Modifier.testTag("save_signature_library_button")
                            ) {
                                Icon(Icons.Filled.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Save for Reuse")
                            }
                        }
                        CheckerboardSignaturePreview(
                            bitmap = previewBmp,
                            modifier = Modifier.fillMaxWidth().height(110.dp)
                        )
                        Text(
                            text = "${state.signatureLabel} • ${previewBmp.width} × ${previewBmp.height} px • Transparent PNG",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BulkSignatureDrawPad(
    inkSwatches: List<Pair<String, Int>>,
    onCaptureBitmap: (Bitmap) -> Unit
) {
    var strokes by remember { mutableStateOf<List<Pair<List<Offset>, Pair<Int, Float>>>>(emptyList()) }
    var activeStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var selectedColor by remember { mutableIntStateOf(inkSwatches.first().second) }
    var strokeWidth by remember { mutableFloatStateOf(6f) }
    var canvasW by remember { mutableFloatStateOf(720f) }
    var canvasH by remember { mutableFloatStateOf(260f) }

    Card(
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Touch Signature Canvas", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Row {
                    IconButton(
                        onClick = { if (strokes.isNotEmpty()) strokes = strokes.dropLast(1) },
                        enabled = strokes.isNotEmpty()
                    ) {
                        Icon(Icons.Filled.Undo, contentDescription = "Undo stroke")
                    }
                    TextButton(
                        onClick = {
                            strokes = emptyList()
                            activeStroke = emptyList()
                        }
                    ) { Text("Clear") }
                }
            }

            // Ink Color Swatches
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Ink:", style = MaterialTheme.typography.labelMedium)
                inkSwatches.forEach { (name, argb) ->
                    val selected = selectedColor == argb
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color(argb))
                            .border(
                                width = if (selected) 3.dp else 1.dp,
                                color = if (selected) PaperAccent else Color.LightGray,
                                shape = CircleShape
                            )
                            .clickable { selectedColor = argb }
                            .testTag("ink_swatch_${name.lowercase().replace(" ", "_")}")
                    )
                }
            }

            // Stroke Thickness Slider
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Pen: ${strokeWidth.roundToInt()}px", style = MaterialTheme.typography.labelSmall)
                Slider(
                    value = strokeWidth,
                    onValueChange = { strokeWidth = it },
                    valueRange = 2.5f..14f,
                    modifier = Modifier.weight(1f)
                )
            }

            // Drawing Canvas
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(170.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("bulk_draw_canvas")
                        .pointerInput(selectedColor, strokeWidth) {
                            detectDragGestures(
                                onDragStart = { offset -> activeStroke = listOf(offset) },
                                onDrag = { change, _ ->
                                    change.consume()
                                    activeStroke = activeStroke + change.position
                                },
                                onDragEnd = {
                                    if (activeStroke.size >= 2) {
                                        strokes = strokes + (activeStroke to (selectedColor to strokeWidth))
                                    }
                                    activeStroke = emptyList()
                                }
                            )
                        }
                ) {
                    canvasW = size.width
                    canvasH = size.height
                    drawLine(
                        color = Color(0xFFD9DEEC),
                        start = Offset(24f, size.height - 32f),
                        end = Offset(size.width - 24f, size.height - 32f),
                        strokeWidth = 2f
                    )
                    strokes.forEach { (pts, style) ->
                        if (pts.size >= 2) {
                            val path = Path().apply {
                                moveTo(pts[0].x, pts[0].y)
                                for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
                            }
                            drawPath(
                                path = path,
                                color = Color(style.first),
                                style = Stroke(width = style.second, cap = StrokeCap.Round, join = StrokeJoin.Round)
                            )
                        }
                    }
                    if (activeStroke.size >= 2) {
                        val path = Path().apply {
                            moveTo(activeStroke[0].x, activeStroke[0].y)
                            for (i in 1 until activeStroke.size) lineTo(activeStroke[i].x, activeStroke[i].y)
                        }
                        drawPath(
                            path = path,
                            color = Color(selectedColor),
                            style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }
                }
            }

            Button(
                onClick = {
                    val bmp = Bitmap.createBitmap(
                        canvasW.roundToInt().coerceIn(360, 1200),
                        canvasH.roundToInt().coerceIn(140, 480),
                        Bitmap.Config.ARGB_8888
                    )
                    val c = AndroidCanvas(bmp)
                    c.drawColor(AndroidColor.TRANSPARENT)
                    val scaleX = bmp.width.toFloat() / canvasW.coerceAtLeast(1f)
                    val scaleY = bmp.height.toFloat() / canvasH.coerceAtLeast(1f)
                    strokes.forEach { (pts, style) ->
                        if (pts.size >= 2) {
                            val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                                color = style.first
                                this.style = AndroidPaint.Style.STROKE
                                this.strokeWidth = style.second * ((scaleX + scaleY) / 2f)
                                strokeCap = AndroidPaint.Cap.ROUND
                                strokeJoin = AndroidPaint.Join.ROUND
                            }
                            val p = AndroidPath().apply {
                                moveTo(pts[0].x * scaleX, pts[0].y * scaleY)
                                for (i in 1 until pts.size) lineTo(pts[i].x * scaleX, pts[i].y * scaleY)
                            }
                            c.drawPath(p, paint)
                        }
                    }
                    onCaptureBitmap(bmp)
                },
                enabled = strokes.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().testTag("apply_drawn_signature_button")
            ) {
                Text("Use Drawn Signature")
            }
        }
    }
}

@Composable
private fun BulkTypedSignatureCard(
    typedText: String,
    selectedFont: TypedSignatureFont,
    selectedColorArgb: Int,
    inkSwatches: List<Pair<String, Int>>,
    onChanged: (String, TypedSignatureFont, Int) -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Type Your Signature", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            OutlinedTextField(
                value = typedText,
                onValueChange = { onChanged(it, selectedFont, selectedColorArgb) },
                label = { Text("Full Name or Initials") },
                placeholder = { Text("e.g. Alex Rivera") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("typed_signature_input")
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Ink:", style = MaterialTheme.typography.labelMedium)
                inkSwatches.forEach { (_, argb) ->
                    val selected = selectedColorArgb == argb
                    Box(
                        modifier = Modifier
                            .size(26.dp)
                            .clip(CircleShape)
                            .background(Color(argb))
                            .border(if (selected) 3.dp else 1.dp, if (selected) PaperAccent else Color.LightGray, CircleShape)
                            .clickable { onChanged(typedText, selectedFont, argb) }
                    )
                }
            }
            Text("Choose Signature Style", style = MaterialTheme.typography.labelLarge)
            TypedSignatureFont.entries.forEach { font ->
                val active = font == selectedFont
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (active) PaperIndigo.copy(alpha = 0.10f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    border = BorderStroke(1.dp, if (active) PaperIndigo else MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onChanged(typedText.ifBlank { "Alex Rivera" }, font, selectedColorArgb) }
                        .testTag("typed_font_${font.name.lowercase()}")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = typedText.ifBlank { "Alex Rivera" },
                            color = Color(selectedColorArgb),
                            fontFamily = when (font) {
                                TypedSignatureFont.CLASSIC_CURSIVE, TypedSignatureFont.ELEGANT_SERIF -> FontFamily.Serif
                                TypedSignatureFont.MODERN_SANS -> FontFamily.SansSerif
                                TypedSignatureFont.MONOSPACE_SEAL -> FontFamily.Monospace
                            },
                            fontStyle = if (font == TypedSignatureFont.MONOSPACE_SEAL) FontStyle.Normal else FontStyle.Italic,
                            fontWeight = if (font == TypedSignatureFont.ELEGANT_SERIF || font == TypedSignatureFont.MONOSPACE_SEAL) FontWeight.Bold else FontWeight.Medium,
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(font.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
private fun SavedSignatureLibrarySection(
    savedSignatures: List<SavedSignatureRecord>,
    onSelect: (SavedSignatureRecord) -> Unit,
    onDelete: (String) -> Unit
) {
    if (savedSignatures.isEmpty()) {
        Card(
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("No Saved Signatures Yet", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    "Upload, draw, or type a signature and tap 'Save for Reuse' to store it securely in PaperPilot's private app storage.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            savedSignatures.forEach { rec ->
                Card(
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(rec) }
                        .testTag("saved_sig_${rec.id}")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(width = 96.dp, height = 48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFFF3F4F8))
                                .padding(4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            AsyncImage(
                                model = File(rec.filePath),
                                contentDescription = rec.label,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(rec.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Text(rec.method.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { onDelete(rec.id) }) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete saved signature", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Screen 3: Signature Editor
 * Interactive transparent PNG preview, crop controls, resize scale, white-background removal, and Save to Library.
 */
@Composable
fun SignatureEditorStep(
    state: BulkSignatureUiState,
    onUpdateLabel: (String) -> Unit,
    onUpdateParams: ((SignatureEditParams) -> SignatureEditParams) -> Unit,
    onSaveToLibrary: () -> Unit
) {
    val bmp = state.editedSignatureBitmap ?: state.rawSignatureBitmap
    val params = state.editParams

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("bulk_step_edit_signature"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (bmp == null) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "Go back to Step 2 and upload, draw, type, or pick a saved signature first.",
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
            return@LazyColumn
        }

        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Live Signature Preview", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        Text(
                            "${bmp.width} × ${bmp.height} px",
                            style = MaterialTheme.typography.labelSmall,
                            color = PaperIndigo
                        )
                    }
                    CheckerboardSignaturePreview(
                        bitmap = bmp,
                        modifier = Modifier.fillMaxWidth().height(150.dp)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = state.signatureLabel,
                            onValueChange = onUpdateLabel,
                            label = { Text("Signature Name") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedButton(
                            onClick = onSaveToLibrary,
                            modifier = Modifier.testTag("editor_save_library_button")
                        ) {
                            Icon(Icons.Filled.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Save")
                        }
                    }
                }
            }
        }

        // Background & Trim Controls
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Transparency & Cleanup", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Remove White Background", style = MaterialTheme.typography.bodyMedium)
                            Text("Makes white paper transparent on JPG/JPEG photos", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = params.removeWhiteBackground,
                            onCheckedChange = { enabled -> onUpdateParams { it.copy(removeWhiteBackground = enabled) } },
                            modifier = Modifier.testTag("editor_remove_bg_switch")
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Auto-Trim Empty Borders", style = MaterialTheme.typography.bodyMedium)
                            Text("Tightly frames signature ink for accurate PDF placement", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = params.autoTrimTransparency,
                            onCheckedChange = { enabled -> onUpdateParams { it.copy(autoTrimTransparency = enabled) } }
                        )
                    }
                }
            }
        }

        // Crop & Resize Sliders
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Crop & Resolution", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        TextButton(onClick = { onUpdateParams { SignatureEditParams() } }) {
                            Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Reset")
                        }
                    }

                    EditorSliderRow("Resize Scale", "${params.resizeScalePercent}%", params.resizeScalePercent.toFloat(), 40f..150f) { v ->
                        onUpdateParams { it.copy(resizeScalePercent = v.roundToInt()) }
                    }
                    EditorSliderRow("Crop Left", "${(params.cropLeft * 100).roundToInt()}%", params.cropLeft, 0f..0.45f) { v ->
                        onUpdateParams { it.copy(cropLeft = v.coerceAtMost(it.cropRight - 0.15f)) }
                    }
                    EditorSliderRow("Crop Right", "${(params.cropRight * 100).roundToInt()}%", params.cropRight, 0.55f..1f) { v ->
                        onUpdateParams { it.copy(cropRight = v.coerceAtLeast(it.cropLeft + 0.15f)) }
                    }
                    EditorSliderRow("Crop Top", "${(params.cropTop * 100).roundToInt()}%", params.cropTop, 0f..0.45f) { v ->
                        onUpdateParams { it.copy(cropTop = v.coerceAtMost(it.cropBottom - 0.15f)) }
                    }
                    EditorSliderRow("Crop Bottom", "${(params.cropBottom * 100).roundToInt()}%", params.cropBottom, 0.55f..1f) { v ->
                        onUpdateParams { it.copy(cropBottom = v.coerceAtLeast(it.cropTop + 0.15f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelMedium)
            Text(valueText, style = MaterialTheme.typography.labelSmall, color = PaperIndigo)
        }
        Slider(value = value, onValueChange = onChange, valueRange = range)
    }
}

@Composable
fun CheckerboardSignaturePreview(
    bitmap: Bitmap,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val tile = 18f
            val cols = (size.width / tile).toInt() + 1
            val rows = (size.height / tile).toInt() + 1
            for (r in 0 until rows) {
                for (c in 0 until cols) {
                    val col = if ((r + c) % 2 == 0) Color(0xFFF6F7FB) else Color(0xFFE5E8F2)
                    drawRect(
                        color = col,
                        topLeft = Offset(c * tile, r * tile),
                        size = Size(tile, tile)
                    )
                }
            }
        }
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = "Signature preview",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize().padding(12.dp)
        )
    }
}
