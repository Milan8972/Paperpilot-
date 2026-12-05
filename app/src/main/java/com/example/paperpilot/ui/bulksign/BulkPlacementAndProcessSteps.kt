package com.example.paperpilot.ui.bulksign

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.paperpilot.domain.model.BulkSignItemStatus
import com.example.paperpilot.domain.model.BulkSignJobItem
import com.example.paperpilot.domain.model.SignaturePageScope
import com.example.paperpilot.domain.model.SignaturePlacementConfig
import com.example.paperpilot.domain.model.SignaturePositionPreset
import com.example.paperpilot.engine.PdfEngineCore
import com.example.paperpilot.ui.viewmodel.BulkSignatureUiState
import com.example.ui.theme.PaperIndigo
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusEmerald
import kotlin.math.roundToInt

/**
 * Screen 4: PDF Preview & Signature Placement
 * Interactive drag-and-drop overlay on real PDF page render, corner presets, width/height/rotation/opacity,
 * page scope (First, Last, All, Specific), and global reusable vs per-PDF individual positioning.
 */
@Composable
fun PdfPreviewPlacementStep(
    state: BulkSignatureUiState,
    onSelectPreviewPdf: (String) -> Unit,
    onSetPreviewPage: (Int) -> Unit,
    onSetReusableForAll: (Boolean) -> Unit,
    onApplyPreset: (SignaturePositionPreset) -> Unit,
    onMoveByDelta: (Float, Float) -> Unit,
    onUpdatePlacement: ((SignaturePlacementConfig) -> SignaturePlacementConfig) -> Unit,
    onSetPageScope: (SignaturePageScope) -> Unit,
    onSetSpecificPagesExpr: (String) -> Unit
) {
    val activePdf = state.activePreviewPdf()
    val placement = state.effectivePlacementFor(activePdf)
    val sigBmp = state.editedSignatureBitmap ?: state.rawSignatureBitmap

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("bulk_step_placement"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Document switcher when multiple PDFs selected
        if (state.selectedPdfs.size > 1) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Preview Document", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(state.selectedPdfs, key = { it.id }) { pdf ->
                            FilterChip(
                                selected = activePdf?.id == pdf.id,
                                onClick = { onSelectPreviewPdf(pdf.id) },
                                label = { Text(pdf.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            )
                        }
                    }
                }
            }
        }

        // Reusable global vs individual per-PDF toggle
        item {
            Card(
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Reusable Position for All PDFs", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            if (state.globalPlacement.reusablePositionForAll) {
                                "One shared placement applies across all ${state.selectedPdfs.size} PDF(s)."
                            } else {
                                "Editing individual placement for ${activePdf?.displayName ?: "active PDF"}."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = state.globalPlacement.reusablePositionForAll,
                        onCheckedChange = onSetReusableForAll,
                        modifier = Modifier.testTag("reusable_position_switch")
                    )
                }
            }
        }

        // Interactive PDF Preview Canvas with Drag-and-Drop Signature Overlay
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Drag Signature to Position",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        if (activePdf != null && activePdf.pageCount > 0) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { onSetPreviewPage(state.previewPageIndex - 1) },
                                    enabled = state.previewPageIndex > 0
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous page")
                                }
                                Text(
                                    text = "${state.previewPageIndex + 1} / ${activePdf.pageCount}",
                                    style = MaterialTheme.typography.labelLarge
                                )
                                IconButton(
                                    onClick = { onSetPreviewPage(state.previewPageIndex + 1) },
                                    enabled = state.previewPageIndex < activePdf.pageCount - 1
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next page")
                                }
                            }
                        }
                    }

                    val pageAspect = state.previewPageBitmap?.let {
                        (it.width.toFloat() / it.height.coerceAtLeast(1).toFloat()).coerceIn(0.55f, 1.5f)
                    } ?: 0.72f

                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(pageAspect)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White)
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
                            .testTag("pdf_placement_preview_stage")
                    ) {
                        val density = LocalDensity.current
                        val stageWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
                        val stageHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)

                        when {
                            state.isRenderingPreview -> {
                                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                            }
                            state.previewPageBitmap != null -> {
                                Image(
                                    bitmap = state.previewPageBitmap.asImageBitmap(),
                                    contentDescription = "PDF page preview",
                                    contentScale = ContentScale.FillBounds,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            else -> {
                                Column(
                                    modifier = Modifier.align(Alignment.Center).padding(16.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = state.previewRenderError ?: "Page layout preview (A4 guide)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color(0xFF5A627A)
                                    )
                                }
                            }
                        }

                        // Draggable Live Signature Overlay
                        if (sigBmp != null) {
                            val sigAspect = sigBmp.height.toFloat() / sigBmp.width.coerceAtLeast(1).toFloat()
                            val overlayW = maxWidth * placement.widthFraction.coerceIn(0.08f, 0.85f)
                            val overlayH = (overlayW * sigAspect * placement.heightScale).coerceIn(24.dp, maxHeight * 0.65f)
                            val offsetXPx = (stageWidthPx * placement.xFraction).roundToInt()
                                .coerceIn(0, (stageWidthPx - with(density) { overlayW.toPx() }).roundToInt().coerceAtLeast(0))
                            val offsetYPx = (stageHeightPx * placement.yFractionFromTop).roundToInt()
                                .coerceIn(0, (stageHeightPx - with(density) { overlayH.toPx() }).roundToInt().coerceAtLeast(0))

                            Box(
                                modifier = Modifier
                                    .offset { IntOffset(offsetXPx, offsetYPx) }
                                    .size(width = overlayW, height = overlayH)
                                    .rotate(placement.rotationDegrees)
                                    .alpha(placement.opacity.coerceIn(0.1f, 1f))
                                    .border(1.5.dp, PaperIndigo, RoundedCornerShape(4.dp))
                                    .background(PaperIndigo.copy(alpha = 0.06f), RoundedCornerShape(4.dp))
                                    .pointerInput(stageWidthPx, stageHeightPx) {
                                        detectDragGestures { change, dragAmount ->
                                            change.consume()
                                            onMoveByDelta(
                                                dragAmount.x / stageWidthPx,
                                                dragAmount.y / stageHeightPx
                                            )
                                        }
                                    }
                                    .testTag("draggable_signature_overlay")
                            ) {
                                Image(
                                    bitmap = sigBmp.asImageBitmap(),
                                    contentDescription = "Placed signature",
                                    contentScale = ContentScale.FillBounds,
                                    modifier = Modifier.fillMaxSize().padding(2.dp)
                                )
                            }
                        }
                    }

                    // Position Presets
                    Text("Quick Position Presets", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(SignaturePositionPreset.entries) { preset ->
                            FilterChip(
                                selected = placement.preset == preset,
                                onClick = { onApplyPreset(preset) },
                                label = { Text(preset.label) },
                                modifier = Modifier.testTag("preset_${preset.name.lowercase()}")
                            )
                        }
                    }
                }
            }
        }

        // Dimensions, Rotation & Opacity Controls
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Size, Rotation & Opacity", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    PlacementSlider("Width", "${(placement.widthFraction * 100).roundToInt()}% of page", placement.widthFraction, 0.08f..0.75f) { v ->
                        onUpdatePlacement { it.copy(widthFraction = v) }
                    }
                    PlacementSlider("Height Ratio", "${(placement.heightScale * 100).roundToInt()}%", placement.heightScale, 0.5f..1.8f) { v ->
                        onUpdatePlacement { it.copy(heightScale = v) }
                    }
                    PlacementSlider("Rotation", "${placement.rotationDegrees.roundToInt()}°", placement.rotationDegrees, -45f..45f) { v ->
                        onUpdatePlacement { it.copy(rotationDegrees = v) }
                    }
                    PlacementSlider("Opacity", "${(placement.opacity * 100).roundToInt()}%", placement.opacity, 0.15f..1.0f) { v ->
                        onUpdatePlacement { it.copy(opacity = v) }
                    }
                }
            }
        }

        // Target Pages Selector
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Pages to Sign", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(SignaturePageScope.entries) { scope ->
                            FilterChip(
                                selected = placement.pageScope == scope,
                                onClick = { onSetPageScope(scope) },
                                label = { Text(scope.label) },
                                modifier = Modifier.testTag("page_scope_${scope.name.lowercase()}")
                            )
                        }
                    }
                    if (placement.pageScope == SignaturePageScope.SPECIFIC_PAGES) {
                        OutlinedTextField(
                            value = placement.specificPagesExpression,
                            onValueChange = onSetSpecificPagesExpr,
                            label = { Text("Page Numbers (e.g. 1, 3-5, last)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("specific_pages_input")
                        )
                    }
                }
            }
        }

        // Honest Visual Signature Security & Privacy Notice
        item {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(Icons.Filled.Info, contentDescription = null, tint = PaperIndigo, modifier = Modifier.size(20.dp))
                    Text(
                        text = "Visual Image Signature: Processed 100% locally on your device. Original PDFs are preserved untouched, and temporary signature files are deleted automatically. Image-based signatures are visual marks and do not claim PKI/X.509 cryptographic verification.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun PlacementSlider(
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

/**
 * Screen 5: Bulk Processing Dashboard
 * Real-time overall progress, per-file status cards, safe cancellation, and Retry Failed Files.
 */
@Composable
fun BulkProcessingDashboardStep(
    state: BulkSignatureUiState,
    onCancel: () -> Unit,
    onRetryFailed: () -> Unit,
    onProceedToDownloads: () -> Unit
) {
    val succeeded = state.succeededJobs.size
    val failed = state.failedJobs.size
    val total = state.jobs.size

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("bulk_step_processing"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (state.isProcessingBatch) "Signing Batch in Progress" else "Batch Run Summary",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "${(state.overallProgress * 100).roundToInt()}%",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = PaperIndigo
                        )
                    }
                    LinearProgressIndicator(
                        progress = { state.overallProgress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(9.dp).clip(RoundedCornerShape(5.dp))
                    )
                    Text(
                        text = state.processingStatusText.ifBlank { "Ready to sign $total document(s)." },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StatusCounterPill("Signed: $succeeded", StatusEmerald)
                        if (failed > 0) StatusCounterPill("Failed: $failed", MaterialTheme.colorScheme.error)
                        StatusCounterPill("Total: $total", PaperIndigo)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (state.isProcessingBatch) {
                            OutlinedButton(
                                onClick = onCancel,
                                modifier = Modifier.fillMaxWidth().testTag("bulk_cancel_button")
                            ) { Text("Cancel Safely") }
                        } else {
                            if (failed > 0) {
                                OutlinedButton(
                                    onClick = onRetryFailed,
                                    modifier = Modifier.weight(1f).testTag("bulk_retry_failed_button")
                                ) {
                                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Retry Failed ($failed)")
                                }
                            }
                            if (succeeded > 0) {
                                Button(
                                    onClick = onProceedToDownloads,
                                    modifier = Modifier.weight(1f).testTag("bulk_go_downloads_button")
                                ) {
                                    Text("View Downloads ($succeeded)")
                                }
                            }
                        }
                    }
                }
            }
        }

        items(state.jobs, key = { it.source.id }) { job ->
            BulkJobStatusCard(job = job)
        }
    }
}

@Composable
private fun StatusCounterPill(label: String, color: Color) {
    Surface(color = color.copy(alpha = 0.14f), shape = RoundedCornerShape(8.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = color,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun BulkJobStatusCard(job: BulkSignJobItem) {
    val (icon, tint) = when (job.status) {
        BulkSignItemStatus.PENDING -> Icons.Filled.HourglassEmpty to MaterialTheme.colorScheme.onSurfaceVariant
        BulkSignItemStatus.PROCESSING -> Icons.Filled.HourglassEmpty to PaperIndigo
        BulkSignItemStatus.SUCCESS -> Icons.Filled.CheckCircle to StatusEmerald
        BulkSignItemStatus.FAILED -> Icons.Filled.ErrorOutline to MaterialTheme.colorScheme.error
    }

    Card(
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().testTag("job_status_${job.source.displayName}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (job.status == BulkSignItemStatus.PROCESSING) {
                CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
            } else {
                Icon(icon, contentDescription = job.status.label, tint = tint, modifier = Modifier.size(22.dp))
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(job.source.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                when (job.status) {
                    BulkSignItemStatus.SUCCESS -> Text(
                        "Signed ${job.signedPagesCount} page(s) • ${PdfEngineCore.formatBytes(job.outputSizeBytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = StatusEmerald
                    )
                    BulkSignItemStatus.FAILED -> Text(
                        job.errorMessage ?: "Processing failed.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                    else -> Text(job.status.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/**
 * Screen 6: Completed Documents & Download
 * Individual signed PDF preview/download/share + Download All as ZIP archive.
 */
@Composable
fun CompletedDownloadsStep(
    state: BulkSignatureUiState,
    onDownloadAllZip: () -> Unit,
    onShareZip: () -> Unit,
    onDownloadSinglePdf: (String, String) -> Unit,
    onShareSinglePdf: (String) -> Unit,
    onOpenSignedPdf: (String) -> Unit,
    onStartNewBatch: () -> Unit
) {
    val completed = state.succeededJobs

    LazyColumn(
        modifier = Modifier.fillMaxSize().testTag("bulk_step_completed"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = StatusEmerald.copy(alpha = 0.10f)),
                border = BorderStroke(1.dp, StatusEmerald.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.VerifiedUser, contentDescription = null, tint = StatusEmerald, modifier = Modifier.size(24.dp))
                        Text(
                            "${completed.size} Signed PDF(s) Ready",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        "All original PDFs remain unchanged. Signed copies preserve original page dimensions and quality, and temporary signature files have been deleted.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onDownloadAllZip,
                            enabled = completed.isNotEmpty() && !state.isBuildingZip,
                            modifier = Modifier.weight(1f).testTag("download_all_zip_button")
                        ) {
                            Icon(Icons.Filled.FolderZip, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (state.isBuildingZip) "Packaging…" else "Download All (ZIP)")
                        }
                        OutlinedButton(
                            onClick = onShareZip,
                            enabled = completed.isNotEmpty() && !state.isBuildingZip,
                            modifier = Modifier.testTag("share_all_zip_button")
                        ) {
                            Icon(Icons.Filled.Archive, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Share ZIP")
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Signed Documents (${completed.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                OutlinedButton(onClick = onStartNewBatch, modifier = Modifier.testTag("start_new_batch_button")) {
                    Text("New Batch")
                }
            }
        }

        items(completed, key = { it.source.id }) { job ->
            val outPath = job.outputFilePath ?: return@items
            val outName = java.io.File(outPath).name
            Card(
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth().testTag("completed_card_$outName")
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = StatusEmerald, modifier = Modifier.size(22.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(outName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                "${job.signedPagesCount} page(s) signed • ${PdfEngineCore.formatBytes(job.outputSizeBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { onOpenSignedPdf(outPath) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Open")
                        }
                        Button(
                            onClick = { onDownloadSinglePdf(outPath, outName) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Save PDF")
                        }
                        IconButton(onClick = { onShareSinglePdf(outPath) }) {
                            Icon(Icons.Filled.Share, contentDescription = "Share $outName")
                        }
                    }
                }
            }
        }

        if (state.failedJobs.isNotEmpty()) {
            item {
                Surface(
                    color = StatusAmber.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, StatusAmber.copy(alpha = 0.4f))
                ) {
                    Text(
                        text = "${state.failedJobs.size} document(s) could not be signed (e.g., encrypted or corrupted). Switch back to Step 5 (Process) to inspect or retry them.",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.fillMaxWidth().padding(12.dp)
                    )
                }
            }
        }
    }
}
