package com.example.paperpilot.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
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
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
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
import kotlinx.coroutines.launch
import java.io.File

/**
 * Tool 9: Scan to PDF — Matches the supplied PaperPilot Mobile & 20-Tool Scanner Reference:
 * Dark CameraX viewfinder with corner-node document overlay quad, Document/ID Card/Book/Batch
 * mode pills, Auto Crop switch, circular shutter + gallery controls, and post-scan filter strip.
 */
@Composable
fun ScannerScreen(
    onBack: () -> Unit,
    onSaveScansAsPdf: (List<Bitmap>, ScanMode, ScanColorFilter, Float, String) -> Unit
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
    var colorFilter by remember { mutableStateOf(ScanColorFilter.ENHANCED) }
    var cropMargin by remember { mutableFloatStateOf(0.05f) }
    var scanTitle by remember { mutableStateOf("PaperPilot_Scan") }
    var cameraError by remember { mutableStateOf<String?>(null) }
    val capturedScans = remember { mutableStateListOf<Bitmap>() }
    val imageCapture = remember { ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build() }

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
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .testTag("scanner_screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Header
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Column(modifier = Modifier.weight(1f)) {
                Text("Scan to PDF", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("CameraX viewfinder · Auto crop · Multi-page batch capture", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        // Mode Pills: Document | ID Card | Book | Business Card + Batch toggle
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            itemsIndexed(ScanMode.entries) { _, mode ->
                FilterChip(
                    selected = scanMode == mode,
                    onClick = { scanMode = mode },
                    label = { Text(mode.label) }
                )
            }
            item {
                FilterChip(
                    selected = batchScanEnabled,
                    onClick = { batchScanEnabled = !batchScanEnabled },
                    label = { Text(if (batchScanEnabled) "Batch: ON" else "Single") }
                )
            }
        }

        // Dark Viewfinder with Purple Corner-Node Quad Overlay (Reference Tool #9)
        Card(
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth().height(280.dp)
        ) {
            Box(modifier = Modifier.fillMaxSize().background(Color(0xFF10131C)), contentAlignment = Alignment.Center) {
                if (hasCameraPermission && cameraError == null) {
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
                                    provider.unbindAll()
                                    provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, imageCapture)
                                }.onFailure { err ->
                                    cameraError = err.localizedMessage ?: "Camera unavailable on this device/emulator."
                                }
                            }, ContextCompat.getMainExecutor(ctx))
                            previewView
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Text(
                            text = cameraError ?: "Camera permission is requested only on demand. Enable live CameraX scanning or import document photos from Gallery.",
                            color = Color.White,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        if (!hasCameraPermission) {
                            Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                                Text("Enable Camera Scanner")
                            }
                        }
                    }
                }

                // Purple corner-handle document quad guide matching Reference Tool #9
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val insetX = size.width * (0.10f + if (autoCropEnabled) cropMargin * 0.6f else 0f)
                    val insetY = size.height * (0.10f + if (autoCropEnabled) cropMargin * 0.6f else 0f)
                    val tl = Offset(insetX, insetY)
                    val tr = Offset(size.width - insetX, insetY)
                    val br = Offset(size.width - insetX, size.height - insetY)
                    val bl = Offset(insetX, size.height - insetY)
                    val borderColor = if (autoCropEnabled) PaperAccent else Color.White.copy(alpha = 0.5f)
                    drawLine(borderColor, tl, tr, strokeWidth = 5f)
                    drawLine(borderColor, tr, br, strokeWidth = 5f)
                    drawLine(borderColor, br, bl, strokeWidth = 5f)
                    drawLine(borderColor, bl, tl, strokeWidth = 5f)
                    listOf(tl, tr, br, bl).forEach { corner ->
                        drawCircle(Color.White, radius = 12f, center = corner)
                        drawCircle(PaperIndigo, radius = 12f, center = corner, style = Stroke(width = 4f))
                    }
                }

                // Bottom Camera Dock: Gallery | Large Shutter | Auto-Enhance badge
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.45f))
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
                    // Circular camera shutter button
                    Box(
                        modifier = Modifier
                            .size(56.dp)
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
                            Text("Auto", style = MaterialTheme.typography.labelSmall, color = Color.White)
                        }
                    }
                }
            }
        }

        // Auto Crop row + Margin slider
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Auto Crop & Edge Framing", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(scanMode.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = autoCropEnabled, onCheckedChange = { autoCropEnabled = it })
        }

        if (autoCropEnabled) {
            Text("Edge Trim Margin: ${(cropMargin * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
            Slider(value = cropMargin, onValueChange = { cropMargin = it }, valueRange = 0f..0.22f)
        }

        // Filter bar (Color | Enhanced | Grayscale | B&W Crisp)
        Text("Scan Enhancement Filter", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(ScanColorFilter.entries) { _, f ->
                FilterChip(selected = colorFilter == f, onClick = { colorFilter = f }, label = { Text(f.label) })
            }
        }

        // Multi-page Captured Queue Filmstrip
        if (capturedScans.isNotEmpty()) {
            Text("Captured Queue (${capturedScans.size} page(s))", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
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
                                Icon(Icons.Filled.Close, contentDescription = "Remove scan", tint = Color.White, modifier = Modifier.size(14.dp))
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
                                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Move scan left", modifier = Modifier.size(18.dp))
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
                                Icon(Icons.Filled.RotateRight, contentDescription = "Rotate scan 90°", modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
        }

        OutlinedTextField(
            value = scanTitle,
            onValueChange = { scanTitle = it },
            label = { Text("Output Scan PDF Name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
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
            modifier = Modifier.fillMaxWidth().height(50.dp).testTag("save_scan_pdf_button"),
            shape = RoundedCornerShape(14.dp)
        ) {
            Icon(Icons.Filled.PictureAsPdf, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Save ${scanMode.label} PDF (${capturedScans.size} page(s))")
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
