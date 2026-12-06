package com.example.paperpilot.ui.screens.bulksign

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.NavigateBefore
import androidx.compose.material.icons.automirrored.filled.NavigateNext
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.paperpilot.domain.model.BulkSignPageTarget
import com.example.paperpilot.domain.model.BulkSignPdfItem
import com.example.paperpilot.domain.model.SignatureEditConfig
import com.example.paperpilot.domain.model.SignaturePlacementConfig
import com.example.paperpilot.domain.model.SignaturePositionPreset
import com.example.ui.theme.PaperIndigo
import com.example.ui.theme.StatusEmerald
import kotlin.math.roundToInt

/**
 * Screen 3: Signature Editor (Crop, Background Removal, Ink Recolor, Resize, Save to Library)
 */
@Composable
fun BulkSignEditSignatureStep(
    activeSignature: Bitmap?,
    signatureName: String,
    editConfig: SignatureEditConfig,
    onUpdateEditConfig: (SignatureEditConfig) -> Unit,
    onAutoTrim: () -> Unit,
    onSaveToLibrary: (String) -> Unit
) {
    var saveName by remember(signatureName) { mutableStateOf(signatureName) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .testTag("bulk_sign_step_3"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "3. Signature Editor & Transparency",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )

        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Live Transparent PNG Preview", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    if (activeSignature != null) {
                        Text(
                            "${activeSignature.width} × ${activeSignature.height} px",
                            style = MaterialTheme.typography.labelSmall,
                            color = StatusEmerald
                        )
                    }
                }
                TransparencyCheckerboardPreview(
                    bitmap = activeSignature,
                    emptyHint = "Create or upload a signature in Step 2 first",
                    modifier = Modifier.fillMaxWidth().height(160.dp)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = onAutoTrim,
                        enabled = activeSignature != null,
                        modifier = Modifier.weight(1f).testTag("sig_edit_autotrim")
                    ) {
                        Icon(Icons.Filled.Crop, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("Auto-Trim")
                    }
                    OutlinedButton(
                        onClick = { onUpdateEditConfig(SignatureEditConfig()) },
                        enabled = activeSignature != null,
                        modifier = Modifier.weight(1f).testTag("sig_edit_reset")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("Reset Edits")
                    }
                }
            }
        }

        // Background Removal & Recolor
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Remove White / Paper Background", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Turns light paper pixels transparent for crisp overlay on PDFs",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = editConfig.removeLightBackground,
                        onCheckedChange = { onUpdateEditConfig(editConfig.copy(removeLightBackground = it)) },
                        modifier = Modifier.testTag("sig_edit_remove_bg_switch")
                    )
                }

                if (editConfig.removeLightBackground) {
                    LabeledSliderRow(
                        label = "Paper Cutoff Sensitivity (${editConfig.backgroundThreshold})",
                        value = editConfig.backgroundThreshold.toFloat(),
                        range = 140f..250f,
                        onValueChange = { onUpdateEditConfig(editConfig.copy(backgroundThreshold = it.roundToInt())) }
                    )
                }

                Text("Ink Color Override", style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = editConfig.recolorInkArgb == null,
                            onClick = { onUpdateEditConfig(editConfig.copy(recolorInkArgb = null)) },
                            label = { Text("Original") }
                        )
                    }
                    items(SignatureInkSwatches) { (name, color) ->
                        val argb = color.toArgb()
                        FilterChip(
                            selected = editConfig.recolorInkArgb == argb,
                            onClick = { onUpdateEditConfig(editConfig.copy(recolorInkArgb = argb)) },
                            label = { Text(name) }
                        )
                    }
                }
            }
        }

        // Crop & Resize Controls
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Filled.AutoFixHigh, contentDescription = null, tint = PaperIndigo, modifier = Modifier.size(18.dp))
                    Text("Crop & Resize", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                }
                LabeledSliderRow(
                    label = "Crop Left (${(editConfig.cropLeft * 100).roundToInt()}%)",
                    value = editConfig.cropLeft,
                    range = 0f..0.40f,
                    onValueChange = { onUpdateEditConfig(editConfig.copy(cropLeft = it)) }
                )
                LabeledSliderRow(
                    label = "Crop Right (${(editConfig.cropRight * 100).roundToInt()}%)",
                    value = editConfig.cropRight,
                    range = 0f..0.40f,
                    onValueChange = { onUpdateEditConfig(editConfig.copy(cropRight = it)) }
                )
                LabeledSliderRow(
                    label = "Crop Top (${(editConfig.cropTop * 100).roundToInt()}%)",
                    value = editConfig.cropTop,
                    range = 0f..0.40f,
                    onValueChange = { onUpdateEditConfig(editConfig.copy(cropTop = it)) }
                )
                LabeledSliderRow(
                    label = "Crop Bottom (${(editConfig.cropBottom * 100).roundToInt()}%)",
                    value = editConfig.cropBottom,
                    range = 0f..0.40f,
                    onValueChange = { onUpdateEditConfig(editConfig.copy(cropBottom = it)) }
                )
                LabeledSliderRow(
                    label = "Output Scale (${(editConfig.scaleFactor * 100).roundToInt()}%)",
                    value = editConfig.scaleFactor,
                    range = 0.4f..1.5f,
                    onValueChange = { onUpdateEditConfig(editConfig.copy(scaleFactor = it)) }
                )
            }
        }

        // Save to Reusable Signature Library
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Save to Local Signature Library", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = saveName,
                        onValueChange = { saveName = it },
                        label = { Text("Signature Label") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("sig_save_name_input")
                    )
                    Button(
                        onClick = { onSaveToLibrary(saveName) },
                        enabled = activeSignature != null,
                        modifier = Modifier.testTag("sig_save_library_button")
                    ) {
                        Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(4.dp))
                        Text("Save")
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

/**
 * Screen 4: PDF Preview & Interactive Drag-and-Drop Signature Placement
 */
@Composable
fun BulkSignPreviewPlacementStep(
    selectedPdfs: List<BulkSignPdfItem>,
    activePreviewItem: BulkSignPdfItem?,
    previewPageIndex: Int,
    previewBitmap: Bitmap?,
    isRenderingPreview: Boolean,
    previewError: String?,
    activeSignature: Bitmap?,
    globalPlacement: SignaturePlacementConfig,
    onSelectPreviewDoc: (String) -> Unit,
    onGoToPage: (Int) -> Unit,
    onUpdateGlobalPlacement: (SignaturePlacementConfig) -> Unit,
    onSetPerDocPlacement: (String, SignaturePlacementConfig?) -> Unit
) {
    val hasCustomOverride = activePreviewItem?.customPlacement != null
    val effectivePlacement = activePreviewItem?.customPlacement ?: globalPlacement

    fun emitPlacement(updated: SignaturePlacementConfig) {
        if (hasCustomOverride && activePreviewItem != null) {
            onSetPerDocPlacement(activePreviewItem.filePath, updated)
        } else {
            onUpdateGlobalPlacement(updated)
        }
    }

    val latestPlacement by rememberUpdatedState(effectivePlacement)
    val latestEmit by rememberUpdatedState<(SignaturePlacementConfig) -> Unit>({ emitPlacement(it) })

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .testTag("bulk_sign_step_4"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "4. PDF Preview & Signature Placement",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )

        // Document Selector Strip
        if (selectedPdfs.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(selectedPdfs, key = { it.filePath }) { item ->
                    FilterChip(
                        selected = item.filePath == activePreviewItem?.filePath,
                        onClick = { onSelectPreviewDoc(item.filePath) },
                        label = {
                            Text(
                                text = item.displayName + if (item.customPlacement != null) " ★" else "",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                }
            }
        }

        // Interactive PDF Preview Canvas with Drag-and-Drop Overlay
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Drag signature directly on page",
                        style = MaterialTheme.typography.labelLarge,
                        color = PaperIndigo,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (activePreviewItem != null && activePreviewItem.pageCount > 0) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { onGoToPage(previewPageIndex - 1) },
                                enabled = previewPageIndex > 0
                            ) {
                                Icon(Icons.AutoMirrored.Filled.NavigateBefore, contentDescription = "Previous page")
                            }
                            Text(
                                text = "Page ${previewPageIndex + 1} / ${activePreviewItem.pageCount}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            IconButton(
                                onClick = { onGoToPage(previewPageIndex + 1) },
                                enabled = previewPageIndex < activePreviewItem.pageCount - 1
                            ) {
                                Icon(Icons.AutoMirrored.Filled.NavigateNext, contentDescription = "Next page")
                            }
                        }
                    }
                }

                val pageAspect = remember(previewBitmap) {
                    if (previewBitmap != null && previewBitmap.height > 0) {
                        (previewBitmap.width.toFloat() / previewBitmap.height.toFloat()).coerceIn(0.55f, 1.5f)
                    } else 0.772f
                }

                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(pageAspect)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.White)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
                        .testTag("bulk_preview_canvas")
                ) {
                    val density = LocalDensity.current
                    val containerWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
                    val containerHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)

                    when {
                        isRenderingPreview -> {
                            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                        }
                        previewBitmap != null && !previewBitmap.isRecycled -> {
                            Image(
                                bitmap = previewBitmap.asImageBitmap(),
                                contentDescription = "PDF Page Preview",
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
                                    text = previewError ?: "Select a valid PDF in Step 1 to preview.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFF4B5563)
                                )
                            }
                        }
                    }

                    // Live Draggable Signature Overlay
                    if (activeSignature != null && !activeSignature.isRecycled) {
                        val (originXFrac, originYTopFrac) = effectivePlacement.resolvedOriginFractions()
                        val sigW = maxWidth * effectivePlacement.widthFraction.coerceIn(0.06f, 0.85f)
                        val sigH = maxHeight * effectivePlacement.heightFraction.coerceIn(0.03f, 0.55f)
                        val offsetXPx = (originXFrac * containerWidthPx).roundToInt()
                        val offsetYPx = (originYTopFrac * containerHeightPx).roundToInt()

                        Box(
                            modifier = Modifier
                                .offset { IntOffset(offsetXPx, offsetYPx) }
                                .size(width = sigW, height = sigH)
                                .rotate(effectivePlacement.rotationDeg)
                                .alpha(effectivePlacement.opacity.coerceIn(0.1f, 1f))
                                .border(1.5.dp, PaperIndigo, RoundedCornerShape(4.dp))
                                .background(PaperIndigo.copy(alpha = 0.06f), RoundedCornerShape(4.dp))
                                .testTag("bulk_draggable_signature")
                                .pointerInput(containerWidthPx, containerHeightPx) {
                                    detectDragGestures { change, dragAmount ->
                                        change.consume()
                                        val cur = latestPlacement
                                        val (curX, curY) = cur.resolvedOriginFractions()
                                        val dxFrac = dragAmount.x / containerWidthPx
                                        val dyFrac = dragAmount.y / containerHeightPx
                                        val nextX = (curX + dxFrac).coerceIn(0f, (1f - cur.widthFraction).coerceAtLeast(0f))
                                        val nextY = (curY + dyFrac).coerceIn(0f, (1f - cur.heightFraction).coerceAtLeast(0f))
                                        latestEmit(
                                            cur.copy(
                                                preset = SignaturePositionPreset.CUSTOM,
                                                xFraction = nextX,
                                                yFractionFromTop = nextY
                                            )
                                        )
                                    }
                                }
                        ) {
                            Image(
                                bitmap = activeSignature.asImageBitmap(),
                                contentDescription = "Draggable signature overlay",
                                contentScale = ContentScale.FillBounds,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }
        }

        // Per-Document Override Toggle
        if (activePreviewItem != null) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Custom Placement for This PDF Only", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text(
                            if (hasCustomOverride) "Override active for ${activePreviewItem.displayName}"
                            else "Reusable shared placement applies to all selected PDFs",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = hasCustomOverride,
                        onCheckedChange = { enabled ->
                            onSetPerDocPlacement(
                                activePreviewItem.filePath,
                                if (enabled) globalPlacement else null
                            )
                        },
                        modifier = Modifier.testTag("bulk_per_doc_override_switch")
                    )
                }
            }
        }

        // Position Presets + Dimensions + Rotation + Opacity
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Position Preset", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(SignaturePositionPreset.entries) { preset ->
                        FilterChip(
                            selected = effectivePlacement.preset == preset,
                            onClick = { emitPlacement(effectivePlacement.copy(preset = preset)) },
                            label = { Text(preset.label) },
                            modifier = Modifier.testTag("preset_${preset.name.lowercase()}")
                        )
                    }
                }

                LabeledSliderRow(
                    label = "Width (${(effectivePlacement.widthFraction * 100).roundToInt()}% of page)",
                    value = effectivePlacement.widthFraction,
                    range = 0.08f..0.75f,
                    onValueChange = { newW ->
                        val nextH = if (effectivePlacement.lockAspectRatio && effectivePlacement.widthFraction > 0.01f) {
                            (effectivePlacement.heightFraction * (newW / effectivePlacement.widthFraction)).coerceIn(0.03f, 0.50f)
                        } else effectivePlacement.heightFraction
                        emitPlacement(effectivePlacement.copy(widthFraction = newW, heightFraction = nextH))
                    }
                )
                LabeledSliderRow(
                    label = "Height (${(effectivePlacement.heightFraction * 100).roundToInt()}% of page)",
                    value = effectivePlacement.heightFraction,
                    range = 0.03f..0.45f,
                    onValueChange = { newH ->
                        emitPlacement(effectivePlacement.copy(heightFraction = newH, lockAspectRatio = false))
                    }
                )
                LabeledSliderRow(
                    label = "Rotation (${effectivePlacement.rotationDeg.roundToInt()}°)",
                    value = effectivePlacement.rotationDeg,
                    range = -180f..180f,
                    onValueChange = { emitPlacement(effectivePlacement.copy(rotationDeg = it)) }
                )
                LabeledSliderRow(
                    label = "Opacity (${(effectivePlacement.opacity * 100).roundToInt()}%)",
                    value = effectivePlacement.opacity,
                    range = 0.15f..1.0f,
                    onValueChange = { emitPlacement(effectivePlacement.copy(opacity = it)) }
                )
            }
        }

        // Page Target Selection
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Pages to Sign", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(BulkSignPageTarget.entries) { target ->
                        FilterChip(
                            selected = effectivePlacement.pageTarget == target,
                            onClick = { emitPlacement(effectivePlacement.copy(pageTarget = target)) },
                            label = { Text(target.label) },
                            modifier = Modifier.testTag("page_target_${target.name.lowercase()}")
                        )
                    }
                }
                if (effectivePlacement.pageTarget == BulkSignPageTarget.CUSTOM_PAGES) {
                    OutlinedTextField(
                        value = effectivePlacement.customPagesSpec,
                        onValueChange = { emitPlacement(effectivePlacement.copy(customPagesSpec = it)) },
                        label = { Text("Page numbers or ranges (e.g., 1, 3-5)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("bulk_custom_pages_input")
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
internal fun LabeledSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
