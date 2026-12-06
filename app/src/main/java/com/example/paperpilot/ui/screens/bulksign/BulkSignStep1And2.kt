package com.example.paperpilot.ui.screens.bulksign

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.paperpilot.data.local.LocalDocumentEntity
import com.example.paperpilot.domain.model.BulkSignPdfItem
import com.example.paperpilot.domain.model.DrawnStroke
import com.example.paperpilot.domain.model.SavedSignatureItem
import com.example.paperpilot.domain.model.SignatureCreationMethod
import com.example.paperpilot.domain.model.TypedSignatureStyle
import com.example.paperpilot.engine.BulkSignatureEngine
import com.example.paperpilot.engine.PdfEngineCore
import com.example.ui.theme.PaperIndigo
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusCrimson
import com.example.ui.theme.StatusEmerald
import java.io.File

internal val SignatureInkSwatches = listOf(
    "Obsidian" to Color(0xFF111827),
    "Navy" to Color(0xFF1E3A8A),
    "Royal Blue" to Color(0xFF2563EB),
    "Crimson" to Color(0xFFB91C1C),
    "Forest" to Color(0xFF065F46)
)

@Composable
internal fun TransparencyCheckerboardPreview(
    bitmap: Bitmap?,
    emptyHint: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cell = 12.dp.toPx()
            val light = Color(0xFFF4F5F7)
            val dark = Color(0xFFE2E5EC)
            var y = 0f
            var row = 0
            while (y < size.height) {
                var x = 0f
                var col = 0
                while (x < size.width) {
                    drawRect(
                        color = if ((row + col) % 2 == 0) light else dark,
                        topLeft = Offset(x, y),
                        size = Size(cell, cell)
                    )
                    x += cell
                    col++
                }
                y += cell
                row++
            }
        }
        if (bitmap != null && !bitmap.isRecycled) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "Signature preview",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp)
            )
        } else {
            Text(
                text = emptyHint,
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFF4B5563)
            )
        }
    }
}

/**
 * Screen 1: Bulk PDF Selection
 */
@Composable
fun BulkSignSelectPdfsStep(
    selectedPdfs: List<BulkSignPdfItem>,
    workspaceDocuments: List<LocalDocumentEntity>,
    isImporting: Boolean,
    onPickMultiplePdfs: () -> Unit,
    onAddWorkspaceFiles: (List<File>) -> Unit,
    onMovePdf: (Int, Int) -> Unit,
    onRemovePdf: (String) -> Unit,
    onClearAll: () -> Unit
) {
    var showWorkspaceDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .testTag("bulk_sign_step_1"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "1. Select PDF Documents for Bulk Signing",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Pick multiple PDF files from device storage or add documents already in your PaperPilot workspace. Originals are never overwritten.",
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
                        Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("Pick PDFs")
                    }
                    OutlinedButton(
                        onClick = { showWorkspaceDialog = true },
                        enabled = workspaceDocuments.isNotEmpty(),
                        modifier = Modifier.weight(1f).testTag("bulk_add_workspace_button")
                    ) {
                        Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("Workspace (${workspaceDocuments.size})")
                    }
                }
                if (isImporting) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val validCount = selectedPdfs.count { it.isValidForSigning }
            Text(
                text = "Selected Queue (${selectedPdfs.size} total · $validCount ready)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            if (selectedPdfs.isNotEmpty()) {
                TextButton(
                    onClick = onClearAll,
                    modifier = Modifier.testTag("bulk_clear_pdfs_button")
                ) {
                    Icon(Icons.Filled.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(4.dp))
                    Text("Clear All")
                }
            }
        }

        if (selectedPdfs.isEmpty()) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Filled.PictureAsPdf,
                        contentDescription = null,
                        tint = PaperIndigo,
                        modifier = Modifier.size(38.dp)
                    )
                    Text("No PDFs Selected Yet", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Tap 'Pick PDFs' to select multiple PDF files at once via Android's secure file picker, or pick from your local workspace.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                itemsIndexed(selectedPdfs, key = { _, item -> item.filePath }) { idx, item ->
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(
                            1.dp,
                            if (item.isValidForSigning) MaterialTheme.colorScheme.outlineVariant else StatusAmber
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("bulk_pdf_item_$idx")
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        when {
                                            item.isEncrypted -> PaperIndigo.copy(alpha = 0.14f)
                                            !item.isValidForSigning -> StatusCrimson.copy(alpha = 0.14f)
                                            else -> StatusCrimson.copy(alpha = 0.12f)
                                        }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = when {
                                        item.isEncrypted -> Icons.Filled.Lock
                                        !item.isValidForSigning -> Icons.Filled.ErrorOutline
                                        else -> Icons.Filled.PictureAsPdf
                                    },
                                    contentDescription = null,
                                    tint = if (item.isEncrypted) PaperIndigo else StatusCrimson,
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
                                Text(
                                    text = "${PdfEngineCore.formatBytes(item.fileSizeBytes)} · ${if (item.pageCount > 0) "${item.pageCount} page(s)" else "Unreadable"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                item.validationError?.let { err ->
                                    Text(
                                        text = err,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { onMovePdf(idx, idx - 1) },
                                    enabled = idx > 0
                                ) {
                                    Icon(Icons.Filled.ArrowUpward, contentDescription = "Move up", modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = { onMovePdf(idx, idx + 1) },
                                    enabled = idx < selectedPdfs.lastIndex
                                ) {
                                    Icon(Icons.Filled.ArrowDownward, contentDescription = "Move down", modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = { onRemovePdf(item.filePath) },
                                    modifier = Modifier.testTag("bulk_remove_pdf_$idx")
                                ) {
                                    Icon(Icons.Filled.Close, contentDescription = "Remove PDF", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showWorkspaceDialog) {
        val chosen = remember { mutableStateListOf<String>() }
        val existingSet = remember(selectedPdfs) { selectedPdfs.map { it.filePath }.toSet() }
        AlertDialog(
            onDismissRequest = { showWorkspaceDialog = false },
            title = { Text("Add from PaperPilot Workspace") },
            text = {
                LazyColumn(
                    modifier = Modifier.height(300.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(workspaceDocuments, key = { it.filePath }) { doc ->
                        val alreadyQueued = doc.filePath in existingSet
                        val checked = alreadyQueued || doc.filePath in chosen
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !alreadyQueued) {
                                    if (doc.filePath in chosen) chosen.remove(doc.filePath)
                                    else chosen.add(doc.filePath)
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                enabled = !alreadyQueued,
                                onCheckedChange = { isChecked ->
                                    if (isChecked) chosen.add(doc.filePath) else chosen.remove(doc.filePath)
                                }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(doc.displayName, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${doc.pageCount} pg · ${PdfEngineCore.formatBytes(doc.fileSizeBytes)}" + if (alreadyQueued) " (Added)" else "",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            dismissButton = { TextButton(onClick = { showWorkspaceDialog = false }) { Text("Cancel") } },
            confirmButton = {
                Button(
                    onClick = {
                        onAddWorkspaceFiles(chosen.map { File(it) })
                        showWorkspaceDialog = false
                    },
                    enabled = chosen.isNotEmpty()
                ) {
                    Text("Add (${chosen.size})")
                }
            }
        )
    }
}

/**
 * Screen 2: Signature Upload & Creation (Upload / Draw / Type / Saved)
 */
@Composable
fun BulkSignCreateSignatureStep(
    activeSignature: Bitmap?,
    savedSignatures: List<SavedSignatureItem>,
    onPickPhotoLibrary: () -> Unit,
    onPickImageFile: () -> Unit,
    onApplyDrawnSignature: (List<DrawnStroke>) -> Unit,
    onApplyTypedSignature: (String, TypedSignatureStyle, Int) -> Unit,
    onSelectSavedSignature: (SavedSignatureItem) -> Unit,
    onDeleteSavedSignature: (SavedSignatureItem) -> Unit
) {
    var selectedMethod by remember { mutableStateOf(SignatureCreationMethod.UPLOAD) }
    var typedName by remember { mutableStateOf("Alex Morgan") }
    var typedStyle by remember { mutableStateOf(TypedSignatureStyle.CLASSIC_SCRIPT) }
    var selectedInkIndex by remember { mutableIntStateOf(1) } // Executive Navy default
    var typedPreviewBitmap by remember { mutableStateOf<Bitmap?>(null) }

    // Draw canvas state
    val drawnStrokes = remember { mutableStateListOf<DrawnStroke>() }
    var activeStrokePoints by remember { mutableStateOf<List<Pair<Float, Float>>>(emptyList()) }
    var drawStrokeWidth by remember { mutableFloatStateOf(4.2f) }

    val selectedInkArgb = SignatureInkSwatches[selectedInkIndex].second.toArgb()

    LaunchedEffect(selectedMethod, typedName, typedStyle, selectedInkArgb) {
        if (selectedMethod == SignatureCreationMethod.TYPE) {
            typedPreviewBitmap = BulkSignatureEngine.renderTypedSignature(typedName, typedStyle, selectedInkArgb)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .testTag("bulk_sign_step_2"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "2. Upload or Create Signature",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )

        // 4 Creation Method Chips
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(SignatureCreationMethod.entries) { method ->
                val icon = when (method) {
                    SignatureCreationMethod.UPLOAD -> Icons.Filled.Image
                    SignatureCreationMethod.DRAW -> Icons.Filled.Draw
                    SignatureCreationMethod.TYPE -> Icons.Filled.Keyboard
                    SignatureCreationMethod.SAVED -> Icons.Filled.Bookmarks
                }
                FilterChip(
                    selected = selectedMethod == method,
                    onClick = { selectedMethod = method },
                    label = {
                        Text(
                            if (method == SignatureCreationMethod.SAVED) "${method.label} (${savedSignatures.size})"
                            else method.label
                        )
                    },
                    leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("sig_method_${method.name.lowercase()}")
                )
            }
        }

        when (selectedMethod) {
            SignatureCreationMethod.UPLOAD -> {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Upload Handwritten Signature (PNG, JPG, JPEG)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Transparent PNG signatures preserve full alpha transparency. Photographed signatures on paper can have their white background removed in the Editor step.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = onPickPhotoLibrary,
                                modifier = Modifier.weight(1f).testTag("sig_upload_photo_picker")
                            ) {
                                Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(6.dp))
                                Text("Photo Picker")
                            }
                            OutlinedButton(
                                onClick = onPickImageFile,
                                modifier = Modifier.weight(1f).testTag("sig_upload_file_picker")
                            ) {
                                Icon(Icons.Filled.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(6.dp))
                                Text("PNG / JPG File")
                            }
                        }
                    }
                }
            }

            SignatureCreationMethod.DRAW -> {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Draw Signature on Canvas", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            Row {
                                IconButton(
                                    onClick = { if (drawnStrokes.isNotEmpty()) drawnStrokes.removeAt(drawnStrokes.lastIndex) },
                                    enabled = drawnStrokes.isNotEmpty(),
                                    modifier = Modifier.testTag("sig_draw_undo")
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo stroke")
                                }
                                IconButton(
                                    onClick = { drawnStrokes.clear(); activeStrokePoints = emptyList() },
                                    enabled = drawnStrokes.isNotEmpty(),
                                    modifier = Modifier.testTag("sig_draw_clear")
                                ) {
                                    Icon(Icons.Filled.DeleteOutline, contentDescription = "Clear drawing")
                                }
                            }
                        }

                        InkColorSwatchRow(selectedInkIndex = selectedInkIndex, onSelect = { selectedInkIndex = it })

                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(Icons.Filled.Brush, contentDescription = null, modifier = Modifier.size(16.dp))
                            Text("Pen ${drawStrokeWidth.toInt()}dp", style = MaterialTheme.typography.labelMedium)
                            Slider(
                                value = drawStrokeWidth,
                                onValueChange = { drawStrokeWidth = it },
                                valueRange = 2f..10f,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        // Touch drawing pad
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(190.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.White)
                                .border(1.5.dp, PaperIndigo.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                                .testTag("sig_draw_canvas")
                                .pointerInput(selectedInkArgb, drawStrokeWidth) {
                                    detectDragGestures(
                                        onDragStart = { offset ->
                                            val nx = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                            val ny = (offset.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                            activeStrokePoints = listOf(nx to ny)
                                        },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            val nx = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                            val ny = (change.position.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                            activeStrokePoints = activeStrokePoints + (nx to ny)
                                        },
                                        onDragEnd = {
                                            if (activeStrokePoints.isNotEmpty()) {
                                                drawnStrokes.add(
                                                    DrawnStroke(
                                                        points = activeStrokePoints,
                                                        colorArgb = selectedInkArgb,
                                                        strokeWidthDp = drawStrokeWidth
                                                    )
                                                )
                                                activeStrokePoints = emptyList()
                                            }
                                        },
                                        onDragCancel = {
                                            activeStrokePoints = emptyList()
                                        }
                                    )
                                }
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                // Subtle signature baseline guide
                                drawLine(
                                    color = Color(0xFFD1D5DB),
                                    start = Offset(24.dp.toPx(), size.height * 0.78f),
                                    end = Offset(size.width - 24.dp.toPx(), size.height * 0.78f),
                                    strokeWidth = 1.dp.toPx()
                                )

                                fun drawStrokePoints(pts: List<Pair<Float, Float>>, colorInt: Int, widthDp: Float) {
                                    if (pts.isEmpty()) return
                                    val c = Color(colorInt)
                                    val sw = widthDp.dp.toPx()
                                    if (pts.size == 1) {
                                        drawCircle(c, radius = sw / 2f, center = Offset(pts[0].first * size.width, pts[0].second * size.height))
                                    } else {
                                        val path = Path().apply {
                                            moveTo(pts[0].first * size.width, pts[0].second * size.height)
                                            for (i in 1 until pts.size) {
                                                lineTo(pts[i].first * size.width, pts[i].second * size.height)
                                            }
                                        }
                                        drawPath(path, color = c, style = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round))
                                    }
                                }

                                drawnStrokes.forEach { s -> drawStrokePoints(s.points, s.colorArgb, s.strokeWidthDp) }
                                if (activeStrokePoints.isNotEmpty()) {
                                    drawStrokePoints(activeStrokePoints, selectedInkArgb, drawStrokeWidth)
                                }
                            }
                            if (drawnStrokes.isEmpty() && activeStrokePoints.isEmpty()) {
                                Text(
                                    text = "Sign here with your finger or stylus",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFF9CA3AF),
                                    modifier = Modifier.align(Alignment.Center)
                                )
                            }
                        }

                        Button(
                            onClick = { onApplyDrawnSignature(drawnStrokes.toList()) },
                            enabled = drawnStrokes.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth().testTag("sig_draw_apply_button")
                        ) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("Use Drawn Signature")
                        }
                    }
                }
            }

            SignatureCreationMethod.TYPE -> {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Type Signature with Font Styles", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        OutlinedTextField(
                            value = typedName,
                            onValueChange = { typedName = it },
                            label = { Text("Full Name or Initials") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("sig_type_input")
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(TypedSignatureStyle.entries) { style ->
                                FilterChip(
                                    selected = typedStyle == style,
                                    onClick = { typedStyle = style },
                                    label = { Text(style.label) }
                                )
                            }
                        }
                        InkColorSwatchRow(selectedInkIndex = selectedInkIndex, onSelect = { selectedInkIndex = it })
                        TransparencyCheckerboardPreview(
                            bitmap = typedPreviewBitmap,
                            emptyHint = "Type your name to preview",
                            modifier = Modifier.fillMaxWidth().height(110.dp)
                        )
                        Button(
                            onClick = { onApplyTypedSignature(typedName, typedStyle, selectedInkArgb) },
                            enabled = typedName.isNotBlank(),
                            modifier = Modifier.fillMaxWidth().testTag("sig_type_apply_button")
                        ) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("Use Typed Signature")
                        }
                    }
                }
            }

            SignatureCreationMethod.SAVED -> {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text("Saved Local Signature Library", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        if (savedSignatures.isEmpty()) {
                            Text(
                                "No saved signatures yet. Upload, draw, or type a signature and tap 'Save to Library' in the Editor step.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            savedSignatures.forEach { item ->
                                val thumb = remember(item.filePath) {
                                    android.graphics.BitmapFactory.decodeFile(item.filePath)
                                }
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        TransparencyCheckerboardPreview(
                                            bitmap = thumb,
                                            emptyHint = "PNG",
                                            modifier = Modifier.size(width = 88.dp, height = 46.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(item.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text("${item.width}×${item.height} px · Transparent PNG", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Button(
                                            onClick = { onSelectSavedSignature(item) },
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                        ) { Text("Use") }
                                        IconButton(onClick = { onDeleteSavedSignature(item) }) {
                                            Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete saved signature", tint = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Active signature summary preview
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(
                1.dp,
                if (activeSignature != null) StatusEmerald.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outlineVariant
            )
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Active Signature Preview", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    if (activeSignature != null) {
                        Text(
                            "${activeSignature.width}×${activeSignature.height} px",
                            style = MaterialTheme.typography.labelSmall,
                            color = StatusEmerald
                        )
                    }
                }
                TransparencyCheckerboardPreview(
                    bitmap = activeSignature,
                    emptyHint = "No active signature yet — upload, draw, type, or pick a saved signature above",
                    modifier = Modifier.fillMaxWidth().height(110.dp)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
internal fun InkColorSwatchRow(
    selectedInkIndex: Int,
    onSelect: (Int) -> Unit
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text("Ink:", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SignatureInkSwatches.forEachIndexed { idx, (label, color) ->
            val selected = idx == selectedInkIndex
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(color)
                    .border(
                        width = if (selected) 3.dp else 1.dp,
                        color = if (selected) PaperIndigo else MaterialTheme.colorScheme.outlineVariant,
                        shape = CircleShape
                    )
                    .clickable { onSelect(idx) }
                    .testTag("ink_swatch_${label.lowercase().replace(" ", "_")}")
            )
        }
    }
}
