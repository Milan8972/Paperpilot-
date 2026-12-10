package com.example.paperpilot.editor.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.paperpilot.editor.engine.SignatureImageProcessor
import com.example.paperpilot.editor.engine.SignatureImageStore
import com.example.paperpilot.editor.engine.SignatureImportResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private val SignatureAccentBlue = Color(0xFF1A73E8)
private val UploadDropzoneLightBg = Color(0xFFF2F7FF)

/**
 * Upgraded Fill & Sign Signature / Initials Creation Dialog with three full-featured tabs:
 * - Type (existing typed signature)
 * - Draw (existing freehand signature canvas, now also exporting crisp transparent PNG)
 * - Upload (Android Photo Picker + SAF File Picker, PNG/JPG/JPEG up to 5 MB, live preview,
 *   auto white-background detection & removal, PNG transparency preservation, Auto-Trim,
 *   Crop, Replace, Remove, and persistent local reuse).
 */
@Composable
fun CreateSignatureOrInitialsDialog(
    isInitials: Boolean,
    initialValue: String,
    initialTab: Int = 0,
    onDismiss: () -> Unit,
    onSaveAndStamp: (String) -> Unit,
    onSaveAndStampImage: (stampFile: File, isInitials: Boolean) -> Unit = { _, _ -> },
    onSavedSignatureImageChanged: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cs = MaterialTheme.colorScheme

    var mode by remember { mutableIntStateOf(initialTab.coerceIn(0, 2)) } // 0: Type, 1: Draw, 2: Upload

    // --- Tab 0: Type state ---
    var typedValue by remember { mutableStateOf(initialValue) }

    // --- Tab 1: Draw state ---
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var currentStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var drawCanvasSize by remember { mutableStateOf(IntSize.Zero) }

    // --- Tab 2: Upload state ---
    var importedResult by remember { mutableStateOf<SignatureImportResult?>(null) }
    var workingBaseBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var processedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var useTransparentBackground by remember { mutableStateOf(true) }
    var showTransparentInfo by remember { mutableStateOf(false) }
    var isProcessingImage by remember { mutableStateOf(false) }
    var uploadError by remember { mutableStateOf<String?>(null) }
    var isTrimmed by remember { mutableStateOf(false) }
    var isCropMode by remember { mutableStateOf(false) }
    var cropLeft by remember { mutableFloatStateOf(0f) }
    var cropTop by remember { mutableFloatStateOf(0f) }
    var cropRight by remember { mutableFloatStateOf(1f) }
    var cropBottom by remember { mutableFloatStateOf(1f) }
    var showReplaceMenu by remember { mutableStateOf(false) }

    // Recompute processed preview whenever source bitmap or transparency toggle changes
    LaunchedEffect(workingBaseBitmap, useTransparentBackground) {
        val base = workingBaseBitmap
        if (base == null) {
            processedBitmap = null
            return@LaunchedEffect
        }
        isProcessingImage = true
        val output = withContext(Dispatchers.Default) {
            if (useTransparentBackground) {
                SignatureImageProcessor.removeWhiteBackground(base)
            } else {
                base.copy(Bitmap.Config.ARGB_8888, false).also { it.setHasAlpha(true) }
            }
        }
        processedBitmap = output
        isProcessingImage = false
    }

    // Load previously saved reusable signature image (if any) when dialog opens
    LaunchedEffect(isInitials) {
        val existing = withContext(Dispatchers.IO) {
            SignatureImageStore.getReusableSignatureFile(context, isInitials)
        }
        if (existing != null) {
            val loaded = withContext(Dispatchers.IO) {
                SignatureImageProcessor.loadLocalSignatureFile(existing)
            }.getOrNull()
            if (loaded != null) {
                importedResult = loaded
                workingBaseBitmap = loaded.bitmap
                useTransparentBackground = loaded.hasNativeTransparency || loaded.hasWhiteBackground
            }
        }
    }

    fun handlePickedUri(uri: Uri?) {
        if (uri == null) return
        uploadError = null
        isCropMode = false
        isTrimmed = false
        cropLeft = 0f
        cropTop = 0f
        cropRight = 1f
        cropBottom = 1f
        isProcessingImage = true

        scope.launch {
            val result = withContext(Dispatchers.IO) {
                SignatureImageProcessor.loadAndValidateUri(context, uri)
            }
            result.onSuccess { imported ->
                importedResult = imported
                workingBaseBitmap = imported.bitmap
                useTransparentBackground = true
                uploadError = null
            }.onFailure { err ->
                uploadError = err.message ?: "Unable to load signature image."
                isProcessingImage = false
            }
        }
    }

    // Zero-permission Android Photo Picker
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri -> handlePickedUri(uri) }

    // Zero-permission SAF File Picker restricted to PNG / JPG / JPEG
    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri -> handlePickedUri(uri) }

    fun launchPhotoPicker() {
        photoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    fun launchFilePicker() {
        filePickerLauncher.launch(arrayOf("image/png", "image/jpeg"))
    }

    val canSaveAndStamp = when (mode) {
        0 -> true
        1 -> true
        2 -> processedBitmap != null && !isProcessingImage
        else -> false
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(26.dp),
            color = cs.surface,
            tonalElevation = 6.dp,
            shadowElevation = 12.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 24.dp)
                .widthIn(max = 460.dp)
                .testTag("create_signature_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 22.dp, vertical = 22.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Header
                Text(
                    text = if (isInitials) "Create Initials" else "Create Signature",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = cs.onSurface
                )

                // 3-Tab Pill Selector: Type | Draw | Upload
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SignatureModeTabPill(
                        label = "Type",
                        selected = mode == 0,
                        icon = null,
                        testTag = "signature_tab_type",
                        onClick = { mode = 0 },
                        modifier = Modifier.weight(1f)
                    )
                    SignatureModeTabPill(
                        label = "Draw",
                        selected = mode == 1,
                        icon = null,
                        testTag = "signature_tab_draw",
                        onClick = { mode = 1 },
                        modifier = Modifier.weight(1f)
                    )
                    SignatureModeTabPill(
                        label = "Upload",
                        selected = mode == 2,
                        icon = Icons.Filled.FileUpload,
                        testTag = "signature_tab_upload",
                        onClick = { mode = 2 },
                        modifier = Modifier.weight(1.2f)
                    )
                }

                // Tab Body
                when (mode) {
                    0 -> {
                        // Existing Type Tab preserved intact
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedTextField(
                                value = typedValue,
                                onValueChange = { typedValue = it },
                                label = { Text(if (isInitials) "Initials (e.g. M.P.)" else "Full Signature Name") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("signature_text_input")
                            )
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = cs.surfaceContainerLowest,
                                border = BorderStroke(1.dp, cs.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(84.dp)
                                        .padding(horizontal = 16.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = typedValue.ifBlank { if (isInitials) "M.P." else "Your Signature" },
                                        style = MaterialTheme.typography.headlineMedium,
                                        fontStyle = FontStyle.Italic,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (typedValue.isBlank()) cs.onSurfaceVariant.copy(alpha = 0.5f) else Color(0xFF1E3A8A),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }

                    1 -> {
                        // Existing Draw Tab preserved intact
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(160.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color.White)
                                    .border(1.dp, cs.outlineVariant, RoundedCornerShape(14.dp))
                                    .onSizeChanged { drawCanvasSize = it }
                                    .pointerInput(Unit) {
                                        detectDragGestures(
                                            onDragStart = { pos -> currentStroke = listOf(pos) },
                                            onDrag = { change, _ ->
                                                change.consume()
                                                currentStroke = currentStroke + change.position
                                            },
                                            onDragEnd = {
                                                if (currentStroke.size > 1) strokes.add(currentStroke)
                                                currentStroke = emptyList()
                                            }
                                        )
                                    }
                                    .testTag("signature_draw_canvas")
                            ) {
                                Canvas(modifier = Modifier.matchParentSize()) {
                                    (strokes + listOf(currentStroke)).forEach { pts ->
                                        if (pts.size > 1) {
                                            val path = Path().apply {
                                                moveTo(pts.first().x, pts.first().y)
                                                pts.drop(1).forEach { lineTo(it.x, it.y) }
                                            }
                                            drawPath(
                                                path = path,
                                                color = Color(0xFF1E3A8A),
                                                style = Stroke(width = 6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                            )
                                        }
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Sign with your finger above",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = cs.onSurfaceVariant
                                )
                                TextButton(
                                    onClick = { strokes.clear() },
                                    modifier = Modifier.testTag("signature_draw_clear")
                                ) {
                                    Text("Clear")
                                }
                            }
                        }
                    }

                    2 -> {
                        // New Upload Tab matching PaperPilot mockup + full editing pipeline
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (processedBitmap == null && !isProcessingImage) {
                                UploadSignatureEmptyDropzone(
                                    isInitials = isInitials,
                                    onChooseFile = { launchFilePicker() },
                                    onOpenPhotoPicker = { launchPhotoPicker() }
                                )
                            } else {
                                // Live Preview Card with checkerboard background
                                SignaturePreviewBox(
                                    bitmap = processedBitmap,
                                    isProcessing = isProcessingImage,
                                    isCropMode = isCropMode,
                                    cropLeft = cropLeft,
                                    cropTop = cropTop,
                                    cropRight = cropRight,
                                    cropBottom = cropBottom
                                )

                                // File info & auto-detection badge
                                importedResult?.let { meta ->
                                    val sizeKb = (meta.fileSizeBytes / 1024L).coerceAtLeast(1L)
                                    val sizeLabel = if (sizeKb >= 1024L) {
                                        String.format(Locale.US, "%.2f MB", meta.fileSizeBytes.toDouble() / (1024.0 * 1024.0))
                                    } else {
                                        "$sizeKb KB"
                                    }
                                    val statusLabel = when {
                                        meta.hasNativeTransparency -> "Transparent PNG preserved"
                                        useTransparentBackground && meta.hasWhiteBackground -> "White background removed"
                                        useTransparentBackground -> "Background cleaned"
                                        else -> "Original background"
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "${meta.format.label} • $sizeLabel",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = cs.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = SignatureAccentBlue.copy(alpha = 0.12f)
                                        ) {
                                            Text(
                                                text = statusLabel,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = SignatureAccentBlue,
                                                fontWeight = FontWeight.Medium,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                            )
                                        }
                                    }
                                }

                                // Crop Controls Panel (when Crop mode is active)
                                AnimatedVisibility(visible = isCropMode) {
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = cs.surfaceContainerLow,
                                        border = BorderStroke(1.dp, cs.outlineVariant),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text(
                                                text = "Adjust Crop Margins",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            CropMarginSliderRow(
                                                label = "Left",
                                                value = cropLeft,
                                                valueRange = 0f..(cropRight - 0.12f).coerceAtLeast(0.01f),
                                                onValueChange = { cropLeft = it }
                                            )
                                            CropMarginSliderRow(
                                                label = "Right",
                                                value = cropRight,
                                                valueRange = (cropLeft + 0.12f).coerceAtMost(0.99f)..1f,
                                                onValueChange = { cropRight = it }
                                            )
                                            CropMarginSliderRow(
                                                label = "Top",
                                                value = cropTop,
                                                valueRange = 0f..(cropBottom - 0.12f).coerceAtLeast(0.01f),
                                                onValueChange = { cropTop = it }
                                            )
                                            CropMarginSliderRow(
                                                label = "Bottom",
                                                value = cropBottom,
                                                valueRange = (cropTop + 0.12f).coerceAtMost(0.99f)..1f,
                                                onValueChange = { cropBottom = it }
                                            )
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.End
                                            ) {
                                                TextButton(
                                                    onClick = {
                                                        cropLeft = 0f
                                                        cropTop = 0f
                                                        cropRight = 1f
                                                        cropBottom = 1f
                                                        importedResult?.bitmap?.let { workingBaseBitmap = it }
                                                        isTrimmed = false
                                                        isCropMode = false
                                                    },
                                                    modifier = Modifier.testTag("signature_crop_reset")
                                                ) {
                                                    Text("Reset")
                                                }
                                                Spacer(Modifier.width(6.dp))
                                                Button(
                                                    onClick = {
                                                        val base = workingBaseBitmap ?: return@Button
                                                        scope.launch {
                                                            isProcessingImage = true
                                                            val cropped = withContext(Dispatchers.Default) {
                                                                SignatureImageProcessor.cropNormalized(
                                                                    base, cropLeft, cropTop, cropRight, cropBottom
                                                                )
                                                            }
                                                            workingBaseBitmap = cropped
                                                            cropLeft = 0f
                                                            cropTop = 0f
                                                            cropRight = 1f
                                                            cropBottom = 1f
                                                            isCropMode = false
                                                        }
                                                    },
                                                    colors = ButtonDefaults.buttonColors(containerColor = SignatureAccentBlue),
                                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                                    modifier = Modifier.testTag("signature_crop_apply")
                                                ) {
                                                    Text("Apply Crop")
                                                }
                                            }
                                        }
                                    }
                                }

                                // Edit / Replace / Remove action controls
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    SignatureToolMiniButton(
                                        icon = Icons.Filled.AutoFixHigh,
                                        label = if (isTrimmed) "Trimmed" else "Trim",
                                        active = isTrimmed,
                                        testTag = "signature_upload_trim",
                                        onClick = {
                                            val current = workingBaseBitmap ?: return@SignatureToolMiniButton
                                            scope.launch {
                                                isProcessingImage = true
                                                val trimmed = withContext(Dispatchers.Default) {
                                                    SignatureImageProcessor.trimSignatureMargins(
                                                        source = current,
                                                        treatNearWhiteAsEmpty = true,
                                                        paddingPx = 10
                                                    )
                                                }
                                                workingBaseBitmap = trimmed
                                                isTrimmed = true
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                    SignatureToolMiniButton(
                                        icon = Icons.Filled.Crop,
                                        label = "Crop",
                                        active = isCropMode,
                                        testTag = "signature_upload_crop",
                                        onClick = { isCropMode = !isCropMode },
                                        modifier = Modifier.weight(1f)
                                    )
                                    Box(modifier = Modifier.weight(1f)) {
                                        SignatureToolMiniButton(
                                            icon = Icons.Filled.Refresh,
                                            label = "Replace",
                                            active = false,
                                            testTag = "signature_upload_replace",
                                            onClick = { showReplaceMenu = true },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        DropdownMenu(
                                            expanded = showReplaceMenu,
                                            onDismissRequest = { showReplaceMenu = false }
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text("Choose from Photos") },
                                                leadingIcon = { Icon(Icons.Filled.PhotoLibrary, contentDescription = null) },
                                                onClick = {
                                                    showReplaceMenu = false
                                                    launchPhotoPicker()
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Choose File (PNG/JPG)") },
                                                leadingIcon = { Icon(Icons.Filled.FolderOpen, contentDescription = null) },
                                                onClick = {
                                                    showReplaceMenu = false
                                                    launchFilePicker()
                                                }
                                            )
                                        }
                                    }
                                    SignatureToolMiniButton(
                                        icon = Icons.Filled.DeleteOutline,
                                        label = "Remove",
                                        active = false,
                                        isDestructive = true,
                                        testTag = "signature_upload_remove",
                                        onClick = {
                                            importedResult = null
                                            workingBaseBitmap = null
                                            processedBitmap = null
                                            isCropMode = false
                                            isTrimmed = false
                                            uploadError = null
                                            scope.launch(Dispatchers.IO) {
                                                SignatureImageStore.deleteReusableSignature(context, isInitials)
                                                withContext(Dispatchers.Main) {
                                                    onSavedSignatureImageChanged()
                                                }
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }

                            // Error message banner (size > 5 MB or unsupported format)
                            AnimatedVisibility(visible = uploadError != null) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = cs.errorContainer,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("signature_upload_error")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.ErrorOutline,
                                            contentDescription = "Upload error",
                                            tint = cs.onErrorContainer,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = uploadError.orEmpty(),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = cs.onErrorContainer
                                        )
                                    }
                                }
                            }

                            // Checkbox row: "Use transparent background (recommended)" + info icon
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { useTransparentBackground = !useTransparentBackground }
                                    .padding(vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = useTransparentBackground,
                                    onCheckedChange = { useTransparentBackground = it },
                                    colors = CheckboxDefaults.colors(
                                        checkedColor = SignatureAccentBlue,
                                        checkmarkColor = Color.White
                                    ),
                                    modifier = Modifier.testTag("signature_transparent_bg_checkbox")
                                )
                                Text(
                                    text = "Use transparent background\n(recommended)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = cs.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { showTransparentInfo = !showTransparentInfo },
                                    modifier = Modifier
                                        .size(48.dp)
                                        .testTag("signature_transparent_info_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Info,
                                        contentDescription = "Transparent background details",
                                        tint = cs.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }

                            AnimatedVisibility(visible = showTransparentInfo) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = cs.surfaceContainerLow,
                                    border = BorderStroke(1.dp, cs.outlineVariant),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "Automatically detects and removes white paper backgrounds while keeping transparent PNG backgrounds intact so your signature blends cleanly onto any PDF page.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = cs.onSurfaceVariant,
                                        modifier = Modifier.padding(12.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Bottom Action Buttons: Cancel | Save & Stamp
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("signature_cancel_button")
                    ) {
                        Text(
                            text = "Cancel",
                            color = SignatureAccentBlue,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Button(
                        enabled = canSaveAndStamp,
                        onClick = {
                            when (mode) {
                                0 -> {
                                    val textToStamp = typedValue.trim().ifBlank {
                                        if (isInitials) "PP" else "Signed via PaperPilot"
                                    }
                                    onSaveAndStamp(textToStamp)
                                    onDismiss()
                                }
                                1 -> {
                                    val drawnBitmap = SignatureImageProcessor.renderDrawnStrokesToBitmap(
                                        strokes = strokes.toList(),
                                        canvasWidth = drawCanvasSize.width.toFloat(),
                                        canvasHeight = drawCanvasSize.height.toFloat()
                                    )
                                    if (drawnBitmap != null) {
                                        scope.launch {
                                            val stampFile = withContext(Dispatchers.IO) {
                                                val saved = SignatureImageStore.saveReusableSignature(
                                                    context, drawnBitmap, isInitials
                                                )
                                                SignatureImageStore.createStampCopy(context, saved, isInitials)
                                            }
                                            drawnBitmap.recycle()
                                            onSavedSignatureImageChanged()
                                            onSaveAndStampImage(stampFile, isInitials)
                                            onDismiss()
                                        }
                                    } else {
                                        val fallback = typedValue.trim().ifBlank {
                                            if (isInitials) "PP" else "Signed via PaperPilot"
                                        }
                                        onSaveAndStamp(fallback)
                                        onDismiss()
                                    }
                                }
                                2 -> {
                                    val finalBmp = processedBitmap ?: return@Button
                                    scope.launch {
                                        isProcessingImage = true
                                        val stampFile = withContext(Dispatchers.IO) {
                                            val saved = SignatureImageStore.saveReusableSignature(
                                                context, finalBmp, isInitials
                                            )
                                            SignatureImageStore.createStampCopy(context, saved, isInitials)
                                        }
                                        isProcessingImage = false
                                        onSavedSignatureImageChanged()
                                        onSaveAndStampImage(stampFile, isInitials)
                                        onDismiss()
                                    }
                                }
                            }
                        },
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SignatureAccentBlue,
                            contentColor = Color.White
                        ),
                        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("signature_confirm_button")
                    ) {
                        Text(
                            text = "Save & Stamp",
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SignatureModeTabPill(
    label: String,
    selected: Boolean,
    icon: ImageVector?,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) SignatureAccentBlue else cs.surfaceContainerLowest,
        border = if (selected) null else BorderStroke(1.dp, cs.outlineVariant),
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) Color.White else cs.onSurface,
                maxLines = 1
            )
            if (icon != null) {
                Spacer(Modifier.width(4.dp))
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (selected) Color.White else cs.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun UploadSignatureEmptyDropzone(
    isInitials: Boolean,
    onChooseFile: () -> Unit,
    onOpenPhotoPicker: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    val dashColor = SignatureAccentBlue.copy(alpha = 0.45f)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(UploadDropzoneLightBg.copy(alpha = if (cs.surface == Color.White) 1f else 0.14f))
            .clickable(onClick = onOpenPhotoPicker)
            .testTag("signature_upload_dropzone")
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            drawRoundRect(
                color = dashColor,
                style = Stroke(
                    width = 3.5f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(16f, 12f), 0f)
                ),
                cornerRadius = CornerRadius(48f, 48f)
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Outlined.Image,
                contentDescription = "Upload signature image",
                tint = SignatureAccentBlue,
                modifier = Modifier.size(44.dp)
            )
            Text(
                text = if (isInitials) "Upload Initials Image" else "Upload Signature Image",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = cs.onSurface,
                textAlign = TextAlign.Center
            )
            Text(
                text = "PNG, JPG, or JPEG (Max 5 MB)",
                style = MaterialTheme.typography.bodySmall,
                color = cs.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(4.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onChooseFile,
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.2.dp, SignatureAccentBlue),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = cs.surface,
                        contentColor = SignatureAccentBlue
                    ),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("signature_choose_file_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.FileUpload,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Choose File", fontWeight = FontWeight.SemiBold)
                }

                OutlinedButton(
                    onClick = onOpenPhotoPicker,
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, cs.outlineVariant),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = cs.surface,
                        contentColor = cs.onSurface
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("signature_photo_picker_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.PhotoLibrary,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Photos", fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
private fun SignaturePreviewBox(
    bitmap: Bitmap?,
    isProcessing: Boolean,
    isCropMode: Boolean,
    cropLeft: Float,
    cropTop: Float,
    cropRight: Float,
    cropBottom: Float
) {
    val cs = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(176.dp)
            .clip(RoundedCornerShape(16.dp))
            .border(1.2.dp, SignatureAccentBlue.copy(alpha = 0.35f), RoundedCornerShape(16.dp))
            .testTag("signature_upload_preview_box"),
        contentAlignment = Alignment.Center
    ) {
        // Subtle checkerboard grid so transparent PNGs and white-background removal are visibly obvious
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cell = 14.dp.toPx()
            val light = Color(0xFFF8FAFC)
            val dark = Color(0xFFE2E8F0)
            var row = 0
            var y = 0f
            while (y < size.height) {
                var col = 0
                var x = 0f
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

        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "Uploaded signature preview",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp)
            )
        }

        if (isCropMode && bitmap != null) {
            Canvas(modifier = Modifier.fillMaxSize().padding(12.dp)) {
                val leftPx = cropLeft * size.width
                val topPx = cropTop * size.height
                val rightPx = cropRight * size.width
                val bottomPx = cropBottom * size.height
                val scrim = Color.Black.copy(alpha = 0.36f)
                // Top / Bottom / Left / Right outside masks
                drawRect(scrim, Offset.Zero, Size(size.width, topPx))
                drawRect(scrim, Offset(0f, bottomPx), Size(size.width, (size.height - bottomPx).coerceAtLeast(0f)))
                drawRect(scrim, Offset(0f, topPx), Size(leftPx, (bottomPx - topPx).coerceAtLeast(0f)))
                drawRect(scrim, Offset(rightPx, topPx), Size((size.width - rightPx).coerceAtLeast(0f), (bottomPx - topPx).coerceAtLeast(0f)))
                drawRect(
                    color = SignatureAccentBlue,
                    topLeft = Offset(leftPx, topPx),
                    size = Size((rightPx - leftPx).coerceAtLeast(1f), (bottomPx - topPx).coerceAtLeast(1f)),
                    style = Stroke(width = 3f)
                )
            }
        }

        if (isProcessing) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(cs.surface.copy(alpha = 0.65f)),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator(
                    color = SignatureAccentBlue,
                    modifier = Modifier.size(30.dp),
                    strokeWidth = 3.dp
                )
            }
        }
    }
}

@Composable
private fun CropMarginSliderRow(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.width(46.dp)
        )
        Slider(
            value = value.coerceIn(valueRange.start, valueRange.endInclusive),
            onValueChange = onValueChange,
            valueRange = valueRange,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun SignatureToolMiniButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isDestructive: Boolean = false
) {
    val cs = MaterialTheme.colorScheme
    val bgColor = when {
        active -> SignatureAccentBlue.copy(alpha = 0.14f)
        isDestructive -> cs.errorContainer.copy(alpha = 0.45f)
        else -> cs.surfaceContainerLow
    }
    val contentColor = when {
        active -> SignatureAccentBlue
        isDestructive -> cs.error
        else -> cs.onSurface
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bgColor,
        border = BorderStroke(
            width = 1.dp,
            color = if (active) SignatureAccentBlue else cs.outlineVariant.copy(alpha = 0.7f)
        ),
        modifier = modifier
            .height(52.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp, vertical = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = label, tint = contentColor, modifier = Modifier.size(18.dp))
            Spacer(Modifier.height(2.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = contentColor,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
