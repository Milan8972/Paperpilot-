package com.example.paperpilot.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material3.Button
import androidx.compose.material3.Card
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.paperpilot.domain.model.ScanColorFilter
import com.example.paperpilot.domain.model.ScanMode
import com.example.paperpilot.engine.ConversionAndImageEngine
import com.example.paperpilot.engine.PdfEngineCore
import com.example.ui.theme.PaperAccent
import com.example.ui.theme.PaperIndigo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Full-Featured Document Scanner Screen:
 * Dark CameraX viewfinder with Flash toggle, Front/Back Camera switch, Auto/Manual capture mode,
 * corner-node document crop overlay, Gallery import, Rotate, Filter presets, multi-page filmstrip
 * (reorder/rotate/delete), Save as PDF, and Save as PNG Image(s).
 */
@Composable
fun ScannerScreen(
    onBack: () -> Unit,
    onSaveScansAsPdf: (List<Bitmap>, ScanMode, ScanColorFilter, Float, String) -> Unit,
    onSaveScansAsImages: ((File) -> Unit)? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasCameraPermission = granted
    }

    var scanMode by remember { mutableStateOf(ScanMode.DOCUMENT) }
    var batchScanEnabled by remember { mutableStateOf(true) }
    var autoCropEnabled by remember { mutableStateOf(true) }
    var flashEnabled by remember { mutableStateOf(false) }
    var useFrontCamera by remember { mutableStateOf(false) }
    var colorFilter by remember { mutableStateOf(ScanColorFilter.ENHANCED) }
    var cropMargin by remember { mutableFloatStateOf(0.05f) }
    var scanTitle by remember { mutableStateOf("PaperPilot_Scan") }
    var cameraError by remember { mutableStateOf<String?>(null) }
    val capturedScans = remember { mutableStateListOf<Bitmap>() }

    val imageCapture = remember(flashEnabled) {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .setFlashMode(if (flashEnabled) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF)
            .build()
    }

    BackHandler(onBack = onBack)

    fun appendCapturedBitmap(bmp: Bitmap) {
        if (!batchScanEnabled && capturedScans.isNotEmpty()) {
            capturedScans.forEach { if (!it.isRecycled) it.recycle() }
            capturedScans.clear()
        }
        capturedScans.add(bmp)
    }

    val galleryPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(12)) { uris ->
        scope.launch {
            val targets = if (batchScanEnabled) uris else uris.take(1)
            targets.forEach { uri ->
                ConversionAndImageEngine.decodeUriBitmap(context, uri).onSuccess { bmp ->
                    appendCapturedBitmap(bmp)
                }
            }
        }
    }

    fun triggerCapture() {
        val tempFile = File(PdfEngineCore.tempWorkDir(context), "scan_${System.currentTimeMillis()}.jpg")
        val outputOptions = ImageCapture.OutputFileOptions.Builder(tempFile).build()
        imageCapture.takePicture(
            outputOptions,
            ContextCompat.getMainExecutor(context),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    decodeSampledBitmap(tempFile.absolutePath, maxDim = 2048)?.let { appendCapturedBitmap(it) }
                    tempFile.delete()
                }

                override fun onError(exception: ImageCaptureException) {
                    tempFile.delete()
                    cameraError = exception.localizedMessage ?: "Capture failed."
                }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("scanner_screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header with Flash & Camera Switch
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("scanner_back_button")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Scan to PDF", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("Flash · Switch Camera · Auto Crop · Multi-Page", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(
                onClick = { flashEnabled = !flashEnabled },
                modifier = Modifier.testTag("scanner_flash_toggle")
            ) {
                Icon(
                    imageVector = if (flashEnabled) Icons.Filled.FlashOn else Icons.Filled.FlashOff,
                    contentDescription = if (flashEnabled) "Flash on" else "Flash off",
                    tint = if (flashEnabled) PaperIndigo else MaterialTheme.colorScheme.onSurface
                )
            }
            IconButton(
                onClick = {
                    cameraError = null
                    useFrontCamera = !useFrontCamera
                },
                modifier = Modifier.testTag("scanner_camera_switch")
            ) {
                Icon(Icons.Filled.Cameraswitch, contentDescription = "Switch front or back camera")
            }
        }

        // Mode Pills
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            itemsIndexed(ScanMode.entries) { _, mode ->
                FilterChip(selected = scanMode == mode, onClick = { scanMode = mode }, label = { Text(mode.label) })
            }
            item {
                FilterChip(
                    selected = batchScanEnabled,
                    onClick = { batchScanEnabled = !batchScanEnabled },
                    label = { Text(if (batchScanEnabled) "Multi-Page" else "Single Page") }
                )
            }
        }

        // Dark CameraX Viewfinder
        Card(
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth().height(320.dp)
        ) {
            Box(modifier = Modifier.fillMaxSize().background(Color(0xFF0E1117)), contentAlignment = Alignment.Center) {
                if (hasCameraPermission && cameraError == null) {
                    key(useFrontCamera, flashEnabled) {
                        AndroidView(
                            factory = { ctx ->
                                val previewView = PreviewView(ctx)
                                val future = ProcessCameraProvider.getInstance(ctx)
                                future.addListener({
                                    runCatching {
                                        val provider = future.get()
                                        val preview = Preview.Builder().build().also {
                                            it.surfaceProvider = previewView.surfaceProvider
                                        }
                                        val selector = if (useFrontCamera) {
                                            CameraSelector.DEFAULT_FRONT_CAMERA
                                        } else {
                                            CameraSelector.DEFAULT_BACK_CAMERA
                                        }
                                        provider.unbindAll()
                                        provider.bindToLifecycle(lifecycleOwner, selector, preview, imageCapture)
                                    }.onFailure { err ->
                                        cameraError = err.localizedMessage ?: "Camera unavailable on this device."
                                    }
                                }, ContextCompat.getMainExecutor(ctx))
                                previewView
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Text(
                            text = cameraError ?: "Allow camera access to scan live documents, or import photos from your gallery below.",
                            color = Color.White,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        if (!hasCameraPermission) {
                            Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                                Text("Allow Camera")
                            }
                        }
                    }
                }

                // Corner-handle document crop guide
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val insetX = size.width * (0.09f + if (autoCropEnabled) cropMargin * 0.6f else 0f)
                    val insetY = size.height * (0.09f + if (autoCropEnabled) cropMargin * 0.6f else 0f)
                    val tl = Offset(insetX, insetY)
                    val tr = Offset(size.width - insetX, insetY)
                    val br = Offset(size.width - insetX, size.height - insetY)
                    val bl = Offset(insetX, size.height - insetY)
                    val borderColor = if (autoCropEnabled) PaperAccent else Color.White.copy(alpha = 0.5f)
                    drawLine(borderColor, tl, tr, strokeWidth = 4.5f)
                    drawLine(borderColor, tr, br, strokeWidth = 4.5f)
                    drawLine(borderColor, br, bl, strokeWidth = 4.5f)
                    drawLine(borderColor, bl, tl, strokeWidth = 4.5f)
                    listOf(tl, tr, br, bl).forEach { corner ->
                        drawCircle(Color.White, radius = 11f, center = corner)
                        drawCircle(PaperIndigo, radius = 11f, center = corner, style = Stroke(width = 4f))
                    }
                }

                // Bottom Camera Dock
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.52f))
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { galleryPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                        modifier = Modifier.testTag("gallery_import_scan_button")
                    ) {
                        Icon(Icons.Filled.PhotoLibrary, contentDescription = "Import from Gallery", tint = Color.White)
                    }
                    Box(
                        modifier = Modifier
                            .size(58.dp)
                            .clip(CircleShape)
                            .background(if (hasCameraPermission && cameraError == null) Color.White else Color.Gray)
                            .border(3.dp, PaperAccent, CircleShape)
                            .clickable(enabled = hasCameraPermission && cameraError == null) { triggerCapture() }
                            .testTag("capture_scan_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.CameraAlt, contentDescription = "Capture Scan", tint = PaperIndigo, modifier = Modifier.size(26.dp))
                    }
                    Surface(
                        color = if (autoCropEnabled) PaperIndigo else Color.White.copy(alpha = 0.2f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.clickable { autoCropEnabled = !autoCropEnabled }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Filled.AutoFixHigh, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                            Text(if (autoCropEnabled) "Auto" else "Manual", style = MaterialTheme.typography.labelSmall, color = Color.White)
                        }
                    }
                }
            }
        }

        // Crop & Filter Controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Auto Crop & Perspective Trim", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(scanMode.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = autoCropEnabled, onCheckedChange = { autoCropEnabled = it })
        }

        if (autoCropEnabled) {
            Text("Edge Trim Margin: ${(cropMargin * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
            Slider(value = cropMargin, onValueChange = { cropMargin = it }, valueRange = 0f..0.22f)
        }

        Text("Color Filter", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(ScanColorFilter.entries) { _, f ->
                FilterChip(selected = colorFilter == f, onClick = { colorFilter = f }, label = { Text(f.label) })
            }
        }

        // Multi-Page Captured Filmstrip (Reorder / Rotate / Delete)
        if (capturedScans.isNotEmpty()) {
            Text("Scanned Pages (${capturedScans.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                itemsIndexed(capturedScans) { idx, bmp ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(
                            modifier = Modifier
                                .size(width = 92.dp, height = 118.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .border(1.5.dp, PaperIndigo, RoundedCornerShape(12.dp))
                        ) {
                            if (!bmp.isRecycled) {
                                Image(bitmap = bmp.asImageBitmap(), contentDescription = "Scan ${idx + 1}", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            }
                            Surface(
                                color = PaperIndigo,
                                shape = RoundedCornerShape(6.dp),
                                modifier = Modifier.align(Alignment.BottomStart).padding(4.dp)
                            ) {
                                Text("${idx + 1}", style = MaterialTheme.typography.labelSmall, color = Color.White, modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp))
                            }
                            IconButton(
                                onClick = {
                                    val removed = capturedScans.removeAt(idx)
                                    if (!removed.isRecycled) removed.recycle()
                                },
                                modifier = Modifier.align(Alignment.TopEnd).size(24.dp).background(Color.Black.copy(alpha = 0.65f))
                            ) {
                                Icon(Icons.Filled.Close, contentDescription = "Remove page", tint = Color.White, modifier = Modifier.size(14.dp))
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (idx > 0) {
                                IconButton(
                                    onClick = {
                                        val item = capturedScans.removeAt(idx)
                                        capturedScans.add(idx - 1, item)
                                    },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Move left", modifier = Modifier.size(18.dp))
                                }
                            }
                            IconButton(
                                onClick = {
                                    if (!bmp.isRecycled) {
                                        val rotated = rotateBitmap90(bmp)
                                        capturedScans[idx] = rotated
                                        if (rotated !== bmp) bmp.recycle()
                                    }
                                },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(Icons.Filled.RotateRight, contentDescription = "Rotate 90°", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }

        OutlinedTextField(
            value = scanTitle,
            onValueChange = { scanTitle = it },
            label = { Text("Scan File Name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = {
                    val effectiveCrop = if (autoCropEnabled) cropMargin else 0f
                    val safeCopies = capturedScans.mapNotNull { bmp ->
                        if (bmp.isRecycled) null else bmp.copy(Bitmap.Config.ARGB_8888, false)
                    }
                    if (safeCopies.isNotEmpty()) {
                        onSaveScansAsPdf(safeCopies, scanMode, colorFilter, effectiveCrop, scanTitle)
                    }
                },
                enabled = capturedScans.isNotEmpty(),
                modifier = Modifier.weight(1f).height(50.dp).testTag("save_scan_pdf_button"),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Save PDF (${capturedScans.size})")
            }

            if (onSaveScansAsImages != null) {
                OutlinedButton(
                    enabled = capturedScans.isNotEmpty(),
                    onClick = {
                        val first = capturedScans.firstOrNull()?.takeIf { !it.isRecycled } ?: return@OutlinedButton
                        val copy = first.copy(Bitmap.Config.ARGB_8888, false)
                        scope.launch {
                            val outFile = withContext(Dispatchers.IO) {
                                val file = PdfEngineCore.uniqueOutputFile(
                                    PdfEngineCore.exportsDir(context),
                                    scanTitle.ifBlank { "PaperPilot_Scan" },
                                    extension = "png"
                                )
                                FileOutputStream(file).use { copy.compress(Bitmap.CompressFormat.PNG, 95, it) }
                                copy.recycle()
                                file
                            }
                            onSaveScansAsImages(outFile)
                        }
                    },
                    modifier = Modifier.height(50.dp).testTag("save_scan_image_button"),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("PNG")
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            capturedScans.forEach { if (!it.isRecycled) it.recycle() }
            capturedScans.clear()
        }
    }
}

private fun decodeSampledBitmap(filePath: String, maxDim: Int = 2048): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(filePath, bounds)
    var sampleSize = 1
    while (bounds.outWidth / sampleSize > maxDim || bounds.outHeight / sampleSize > maxDim) {
        sampleSize *= 2
    }
    val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
    return BitmapFactory.decodeFile(filePath, opts)
}

private fun rotateBitmap90(source: Bitmap): Bitmap {
    val matrix = Matrix().apply { postRotate(90f) }
    return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
}
