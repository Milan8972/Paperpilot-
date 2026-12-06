package com.example.paperpilot.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import com.example.paperpilot.domain.model.BulkSignFileStatus
import com.example.paperpilot.domain.model.BulkSignItemResult
import com.example.paperpilot.domain.model.BulkSignPageTarget
import com.example.paperpilot.domain.model.BulkSignPdfItem
import com.example.paperpilot.domain.model.DrawnStroke
import com.example.paperpilot.domain.model.PdfSignatureBox
import com.example.paperpilot.domain.model.SavedSignatureItem
import com.example.paperpilot.domain.model.SignatureEditConfig
import com.example.paperpilot.domain.model.SignaturePlacementConfig
import com.example.paperpilot.domain.model.TypedSignatureStyle
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.util.Matrix
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.coroutines.coroutineContext
import kotlin.math.PI
import kotlin.math.roundToInt

/**
 * Local-only Bulk PDF Signature & Signature Library engine.
 *
 * Security & Privacy Guarantee:
 * - Processes 100% locally on device with zero external uploads.
 * - Preserves original PDF files untouched (writes separate signed copies).
 * - Cleans up temporary signature work files immediately after processing.
 * - Visual image signatures are NOT cryptographically verified PKI/X.509 digital certificates.
 */
object BulkSignatureEngine {

    private const val SIGNATURES_DIR_NAME = "paperpilot_signatures"
    private const val MIN_FREE_SPACE_BUFFER_BYTES = 2L * 1024L * 1024L
    private const val MAX_SIGNATURE_DIM_PX = 1600

    // --- 1. LOCAL SIGNATURE LIBRARY ---

    fun signaturesDir(context: Context): File =
        File(context.filesDir, SIGNATURES_DIR_NAME).apply { if (!exists()) mkdirs() }

    suspend fun listSavedSignatures(context: Context): List<SavedSignatureItem> =
        withContext(Dispatchers.IO) {
            val dir = signaturesDir(context)
            dir.listFiles { f -> f.isFile && f.extension.equals("png", ignoreCase = true) }
                ?.sortedByDescending { it.lastModified() }
                ?.mapNotNull { file ->
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(file.absolutePath, opts)
                    if (opts.outWidth <= 0 || opts.outHeight <= 0) return@mapNotNull null
                    SavedSignatureItem(
                        id = file.name,
                        name = extractDisplayName(file.nameWithoutExtension),
                        filePath = file.absolutePath,
                        createdAt = file.lastModified(),
                        width = opts.outWidth,
                        height = opts.outHeight
                    )
                }
                ?: emptyList()
        }

    suspend fun saveSignatureToLibrary(
        context: Context,
        bitmap: Bitmap,
        name: String
    ): Result<SavedSignatureItem> = withContext(Dispatchers.IO) {
        runCatching {
            require(!bitmap.isRecycled && bitmap.width > 0 && bitmap.height > 0) {
                "Signature image is empty."
            }
            val safeLabel = name.trim()
                .ifBlank { "Signature" }
                .replace(Regex("[^a-zA-Z0-9_ -]"), "")
                .replace(Regex("\\s+"), "_")
                .take(36)
                .ifBlank { "Signature" }
            val stamp = System.currentTimeMillis()
            val outFile = File(signaturesDir(context), "${safeLabel}__${stamp}.png")
            FileOutputStream(outFile).use { fos ->
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)) {
                    "Failed to encode transparent PNG signature."
                }
            }
            SavedSignatureItem(
                id = outFile.name,
                name = extractDisplayName(outFile.nameWithoutExtension),
                filePath = outFile.absolutePath,
                createdAt = outFile.lastModified(),
                width = bitmap.width,
                height = bitmap.height
            )
        }
    }

    suspend fun deleteSavedSignature(item: SavedSignatureItem): Boolean =
        withContext(Dispatchers.IO) {
            runCatching { File(item.filePath).delete() }.getOrDefault(false)
        }

    suspend fun loadSignatureBitmap(filePath: String): Result<Bitmap> =
        withContext(Dispatchers.IO) {
            runCatching {
                val file = File(filePath)
                require(file.exists() && file.length() > 0L) { "Saved signature file not found." }
                val opts = BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                    inMutable = true
                }
                BitmapFactory.decodeFile(file.absolutePath, opts)
                    ?: error("Unable to decode saved signature PNG.")
            }
        }

    private fun extractDisplayName(stem: String): String {
        val clean = stem.substringBefore("__").replace('_', ' ').trim()
        return clean.ifBlank { "Saved Signature" }
    }

    // --- 2. SIGNATURE CREATION (DRAW & TYPE) + TRANSPARENT EDITOR ---

    fun renderDrawnSignature(
        strokes: List<DrawnStroke>,
        canvasWidthPx: Int = 960,
        canvasHeightPx: Int = 380
    ): Bitmap? {
        if (strokes.isEmpty()) return null
        val w = canvasWidthPx.coerceIn(320, MAX_SIGNATURE_DIM_PX)
        val h = canvasHeightPx.coerceIn(160, 900)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.TRANSPARENT)
        val canvas = Canvas(bitmap)
        val densityScale = w / 340f

        var drewAnything = false
        strokes.forEach { stroke ->
            if (stroke.points.isEmpty()) return@forEach
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = stroke.colorArgb
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                strokeWidth = (stroke.strokeWidthDp * densityScale).coerceIn(2f, 28f)
            }
            if (stroke.points.size == 1) {
                val (nx, ny) = stroke.points.first()
                paint.style = Paint.Style.FILL
                canvas.drawCircle(nx * w, ny * h, paint.strokeWidth / 2f, paint)
                drewAnything = true
            } else {
                val path = Path()
                val first = stroke.points.first()
                path.moveTo(first.first * w, first.second * h)
                for (i in 1 until stroke.points.size) {
                    val prev = stroke.points[i - 1]
                    val curr = stroke.points[i]
                    val midX = ((prev.first + curr.first) / 2f) * w
                    val midY = ((prev.second + curr.second) / 2f) * h
                    path.quadTo(prev.first * w, prev.second * h, midX, midY)
                }
                val last = stroke.points.last()
                path.lineTo(last.first * w, last.second * h)
                canvas.drawPath(path, paint)
                drewAnything = true
            }
        }
        if (!drewAnything) {
            bitmap.recycle()
            return null
        }
        val trimmed = autoTrimTransparentBounds(bitmap, paddingPx = 18)
        if (trimmed !== bitmap) bitmap.recycle()
        return trimmed
    }

    fun renderTypedSignature(
        text: String,
        style: TypedSignatureStyle,
        inkColorArgb: Int = Color.rgb(18, 28, 64)
    ): Bitmap? {
        val clean = text.trim()
        if (clean.isEmpty()) return null

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = inkColorArgb
            textSize = 116f
            isSubpixelText = true
            when (style) {
                TypedSignatureStyle.CLASSIC_SCRIPT -> {
                    typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC)
                    textSkewX = -0.32f
                    letterSpacing = 0.03f
                }
                TypedSignatureStyle.EXECUTIVE_ITALIC -> {
                    typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD_ITALIC)
                    textSkewX = -0.22f
                    letterSpacing = 0.02f
                }
                TypedSignatureStyle.FORMAL_SERIF -> {
                    typeface = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
                    letterSpacing = 0.04f
                }
                TypedSignatureStyle.MODERN_SANS -> {
                    typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                    letterSpacing = 0.05f
                }
                TypedSignatureStyle.MONO_STAMP -> {
                    typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                    letterSpacing = 0.06f
                }
            }
        }

        val textWidth = paint.measureText(clean)
        val fm = paint.fontMetrics
        val textHeight = (fm.descent - fm.ascent).coerceAtLeast(64f)
        val horizontalPad = 56
        val verticalPad = 40
        val rawW = (textWidth + horizontalPad * 2).roundToInt().coerceIn(220, MAX_SIGNATURE_DIM_PX)
        val rawH = (textHeight + verticalPad * 2 + 24).roundToInt().coerceIn(120, 620)

        // If very long name, scale textSize down cleanly so nothing clips
        if (textWidth + horizontalPad * 2 > MAX_SIGNATURE_DIM_PX) {
            val scale = (MAX_SIGNATURE_DIM_PX - horizontalPad * 2).toFloat() / textWidth.coerceAtLeast(1f)
            paint.textSize = (paint.textSize * scale).coerceAtLeast(36f)
        }

        val bitmap = Bitmap.createBitmap(rawW, rawH, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.TRANSPARENT)
        val canvas = Canvas(bitmap)
        val baseline = verticalPad - paint.fontMetrics.ascent
        canvas.drawText(clean, horizontalPad.toFloat(), baseline, paint)

        // Add subtle calligraphic flourish underline for Classic Script style
        if (style == TypedSignatureStyle.CLASSIC_SCRIPT) {
            val underlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = inkColorArgb
                this.style = Paint.Style.STROKE
                strokeWidth = 4.2f
                strokeCap = Paint.Cap.ROUND
            }
            val startX = horizontalPad + 8f
            val endX = (horizontalPad + paint.measureText(clean) - 6f).coerceAtLeast(startX + 40f)
            val baseY = baseline + 16f
            val path = Path().apply {
                moveTo(startX, baseY + 6f)
                quadTo((startX + endX) * 0.45f, baseY - 10f, endX, baseY + 2f)
            }
            canvas.drawPath(path, underlinePaint)
        }

        val trimmed = autoTrimTransparentBounds(bitmap, paddingPx = 16)
        if (trimmed !== bitmap) bitmap.recycle()
        return trimmed
    }

    /**
     * Non-destructively applies crop, white/paper background removal (alpha cutout),
     * optional ink tint recoloring, and resizing while preserving PNG transparency.
     */
    fun editSignatureBitmap(
        source: Bitmap,
        config: SignatureEditConfig
    ): Bitmap {
        val srcW = source.width.coerceAtLeast(1)
        val srcH = source.height.coerceAtLeast(1)

        val leftPx = (srcW * config.cropLeft.coerceIn(0f, 0.45f)).roundToInt()
        val topPx = (srcH * config.cropTop.coerceIn(0f, 0.45f)).roundToInt()
        val rightPx = (srcW * (1f - config.cropRight.coerceIn(0f, 0.45f))).roundToInt()
        val bottomPx = (srcH * (1f - config.cropBottom.coerceIn(0f, 0.45f))).roundToInt()

        val cropW = (rightPx - leftPx).coerceAtLeast(8).coerceAtMost(srcW - leftPx)
        val cropH = (bottomPx - topPx).coerceAtLeast(8).coerceAtMost(srcH - topPx)

        val cropped = Bitmap.createBitmap(source, leftPx, topPx, cropW, cropH)
        val working = if (cropped.config == Bitmap.Config.ARGB_8888 && cropped.isMutable) {
            cropped
        } else {
            cropped.copy(Bitmap.Config.ARGB_8888, true).also {
                if (cropped !== source) cropped.recycle()
            }
        }

        if (config.removeLightBackground || config.recolorInkArgb != null) {
            val w = working.width
            val h = working.height
            val pixels = IntArray(w * h)
            working.getPixels(pixels, 0, w, 0, 0, w, h)
            val threshold = config.backgroundThreshold.coerceIn(120, 252)
            val featherSpan = 28
            val recolor = config.recolorInkArgb
            val targetR = if (recolor != null) Color.red(recolor) else 0
            val targetG = if (recolor != null) Color.green(recolor) else 0
            val targetB = if (recolor != null) Color.blue(recolor) else 0

            for (i in pixels.indices) {
                val p = pixels[i]
                var a = Color.alpha(p)
                if (a == 0) continue
                val r = Color.red(p)
                val g = Color.green(p)
                val b = Color.blue(p)

                if (config.removeLightBackground) {
                    val luma = ((299 * r + 587 * g + 114 * b) / 1000)
                    val maxC = maxOf(r, g, b)
                    val minC = minOf(r, g, b)
                    val chroma = maxC - minC
                    // Neutral bright paper pixels become transparent smoothly
                    if (luma >= threshold && chroma < 48) {
                        a = 0
                    } else if (luma >= threshold - featherSpan && chroma < 56) {
                        val factor = (threshold - luma).toFloat() / featherSpan.toFloat()
                        a = (a * factor.coerceIn(0f, 1f)).roundToInt()
                    }
                }

                pixels[i] = if (a == 0) {
                    Color.TRANSPARENT
                } else if (recolor != null) {
                    Color.argb(a, targetR, targetG, targetB)
                } else {
                    Color.argb(a, r, g, b)
                }
            }
            working.setPixels(pixels, 0, w, 0, 0, w, h)
        }

        val scale = config.scaleFactor.coerceIn(0.35f, 1.6f)
        val desiredW = (working.width * scale).roundToInt().coerceAtLeast(16)
        val desiredH = (working.height * scale).roundToInt().coerceAtLeast(16)
        val maxDim = maxOf(desiredW, desiredH)
        val clampScale = if (maxDim > MAX_SIGNATURE_DIM_PX) MAX_SIGNATURE_DIM_PX.toFloat() / maxDim else 1f
        val finalW = (desiredW * clampScale).roundToInt().coerceAtLeast(16)
        val finalH = (desiredH * clampScale).roundToInt().coerceAtLeast(16)

        return if (finalW != working.width || finalH != working.height) {
            val scaled = Bitmap.createScaledBitmap(working, finalW, finalH, true)
            if (scaled !== working) working.recycle()
            scaled
        } else {
            working
        }
    }

    fun autoTrimTransparentBounds(source: Bitmap, paddingPx: Int = 12): Bitmap {
        val w = source.width
        val h = source.height
        if (w <= 2 || h <= 2) return source
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1

        for (y in 0 until h) {
            val rowOffset = y * w
            for (x in 0 until w) {
                val alpha = (pixels[rowOffset + x] ushr 24) and 0xFF
                if (alpha > 10) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (maxX < minX || maxY < minY) return source

        val trimW = maxX - minX + 1
        val trimH = maxY - minY + 1
        val pad = paddingPx.coerceAtLeast(0)
        val out = Bitmap.createBitmap(trimW + pad * 2, trimH + pad * 2, Bitmap.Config.ARGB_8888)
        out.eraseColor(Color.TRANSPARENT)
        val canvas = Canvas(out)
        val cropped = Bitmap.createBitmap(source, minX, minY, trimW, trimH)
        canvas.drawBitmap(cropped, pad.toFloat(), pad.toFloat(), null)
        if (cropped !== source) cropped.recycle()
        return out
    }

    // --- 3. PDF INSPECTION, PAGE SELECTION & COORDINATE CALCULATION ---

    suspend fun inspectPdfForBulkSign(context: Context, file: File): BulkSignPdfItem =
        withContext(Dispatchers.IO) {
            PdfEngineCore.ensureInitialized(context)
            if (!file.exists()) {
                return@withContext BulkSignPdfItem(
                    filePath = file.absolutePath,
                    displayName = file.name,
                    fileSizeBytes = 0L,
                    pageCount = 0,
                    validationError = "File no longer exists."
                )
            }
            if (!file.extension.equals("pdf", ignoreCase = true) && !hasPdfHeader(file)) {
                return@withContext BulkSignPdfItem(
                    filePath = file.absolutePath,
                    displayName = file.name,
                    fileSizeBytes = file.length(),
                    pageCount = 0,
                    validationError = "Unsupported file format (expected PDF)."
                )
            }
            if (file.length() == 0L || !hasPdfHeader(file)) {
                return@withContext BulkSignPdfItem(
                    filePath = file.absolutePath,
                    displayName = file.name,
                    fileSizeBytes = file.length(),
                    pageCount = 0,
                    validationError = "Corrupted or invalid PDF header."
                )
            }
            val encrypted = PdfReaderRenderer.isPasswordProtected(context, file)
            if (encrypted) {
                return@withContext BulkSignPdfItem(
                    filePath = file.absolutePath,
                    displayName = file.name,
                    fileSizeBytes = file.length(),
                    pageCount = 0,
                    isEncrypted = true,
                    validationError = "Password-protected PDF. Unlock it first in Protect/Unlock PDF."
                )
            }
            val pages = PdfReaderRenderer.getPageCount(context, file)
            if (pages <= 0) {
                return@withContext BulkSignPdfItem(
                    filePath = file.absolutePath,
                    displayName = file.name,
                    fileSizeBytes = file.length(),
                    pageCount = 0,
                    validationError = "PDF is unreadable or contains 0 pages."
                )
            }
            BulkSignPdfItem(
                filePath = file.absolutePath,
                displayName = file.name,
                fileSizeBytes = file.length(),
                pageCount = pages,
                isEncrypted = false,
                validationError = null
            )
        }

    private fun hasPdfHeader(file: File): Boolean = runCatching {
        val header = ByteArray(5)
        file.inputStream().use { it.read(header) }
        String(header) == "%PDF-"
    }.getOrDefault(false)

    fun parsePageSelection(spec: String, totalPages: Int): List<Int> {
        if (totalPages <= 0) return emptyList()
        val result = linkedSetOf<Int>()
        val tokens = spec.split(',', ';', ' ').map { it.trim() }.filter { it.isNotEmpty() }
        for (token in tokens) {
            if (token.contains('-')) {
                val parts = token.split('-')
                if (parts.size == 2) {
                    val start = parts[0].trim().toIntOrNull()
                    val end = parts[1].trim().toIntOrNull()
                    if (start != null && end != null) {
                        val lo = minOf(start, end).coerceIn(1, totalPages)
                        val hi = maxOf(start, end).coerceIn(1, totalPages)
                        for (p in lo..hi) result.add(p - 1)
                    }
                }
            } else {
                val p = token.toIntOrNull()
                if (p != null && p in 1..totalPages) {
                    result.add(p - 1)
                }
            }
        }
        return result.sorted()
    }

    fun resolveTargetPages(placement: SignaturePlacementConfig, totalPages: Int): List<Int> {
        if (totalPages <= 0) return emptyList()
        return when (placement.pageTarget) {
            BulkSignPageTarget.ALL_PAGES -> (0 until totalPages).toList()
            BulkSignPageTarget.FIRST_PAGE -> listOf(0)
            BulkSignPageTarget.LAST_PAGE -> listOf(totalPages - 1)
            BulkSignPageTarget.CUSTOM_PAGES -> parsePageSelection(placement.customPagesSpec, totalPages)
        }
    }

    fun computePdfSignatureRect(
        pageWidthPt: Float,
        pageHeightPt: Float,
        placement: SignaturePlacementConfig
    ): PdfSignatureBox {
        val widthPt = (pageWidthPt * placement.widthFraction.coerceIn(0.06f, 0.85f))
            .coerceIn(18f, pageWidthPt * 0.92f)
        val heightPt = (pageHeightPt * placement.heightFraction.coerceIn(0.03f, 0.55f))
            .coerceIn(12f, pageHeightPt * 0.85f)
        val (originXFrac, originYTopFrac) = placement.resolvedOriginFractions()
        val xPt = (pageWidthPt * originXFrac).coerceIn(0f, (pageWidthPt - widthPt).coerceAtLeast(0f))
        val yFromTopPt = (pageHeightPt * originYTopFrac).coerceIn(0f, (pageHeightPt - heightPt).coerceAtLeast(0f))
        val yBottomPt = (pageHeightPt - yFromTopPt - heightPt).coerceAtLeast(0f)
        return PdfSignatureBox(
            xPt = xPt,
            yBottomPt = yBottomPt,
            widthPt = widthPt,
            heightPt = heightPt
        )
    }

    // --- 4. SINGLE & BULK PDF SIGNATURE PROCESSING ---

    suspend fun signSinglePdf(
        context: Context,
        sourceFile: File,
        signaturePngBytes: ByteArray,
        placement: SignaturePlacementConfig,
        outputDir: File = PdfEngineCore.documentsDir(context)
    ): BulkSignItemResult = withContext(Dispatchers.IO) {
        PdfEngineCore.ensureInitialized(context)
        val jobTemp = File(PdfEngineCore.tempWorkDir(context), "sign_job_${System.nanoTime()}").apply { mkdirs() }
        try {
            coroutineContext.ensureActive()
            if (!sourceFile.exists()) {
                return@withContext BulkSignItemResult(
                    sourcePath = sourceFile.absolutePath,
                    sourceName = sourceFile.name,
                    status = BulkSignFileStatus.FAILED,
                    message = "Source PDF file not found."
                )
            }
            if (signaturePngBytes.isEmpty()) {
                return@withContext BulkSignItemResult(
                    sourcePath = sourceFile.absolutePath,
                    sourceName = sourceFile.name,
                    status = BulkSignFileStatus.FAILED,
                    message = "Signature image is empty."
                )
            }
            if (!hasPdfHeader(sourceFile)) {
                return@withContext BulkSignItemResult(
                    sourcePath = sourceFile.absolutePath,
                    sourceName = sourceFile.name,
                    status = BulkSignFileStatus.FAILED,
                    message = "Corrupted or unsupported file (invalid PDF header)."
                )
            }
            if (PdfReaderRenderer.isPasswordProtected(context, sourceFile)) {
                return@withContext BulkSignItemResult(
                    sourcePath = sourceFile.absolutePath,
                    sourceName = sourceFile.name,
                    status = BulkSignFileStatus.FAILED,
                    message = "Encrypted PDF cannot be signed directly. Unlock it via Protect/Unlock PDF first."
                )
            }
            val requiredBytes = sourceFile.length() + signaturePngBytes.size + MIN_FREE_SPACE_BUFFER_BYTES
            if (outputDir.usableSpace < requiredBytes) {
                return@withContext BulkSignItemResult(
                    sourcePath = sourceFile.absolutePath,
                    sourceName = sourceFile.name,
                    status = BulkSignFileStatus.FAILED,
                    message = "Insufficient storage space to write signed PDF copy."
                )
            }

            val memSetting = MemoryUsageSetting.setupMixed(24L * 1024L * 1024L).setTempDir(jobTemp)
            val signedPagesOneBased = mutableListOf<Int>()
            val outFile = PdfEngineCore.uniqueOutputFile(outputDir, "${sourceFile.nameWithoutExtension}_signed")

            PDDocument.load(sourceFile, memSetting).use { doc ->
                val totalPages = doc.numberOfPages
                if (totalPages <= 0) {
                    return@withContext BulkSignItemResult(
                        sourcePath = sourceFile.absolutePath,
                        sourceName = sourceFile.name,
                        status = BulkSignFileStatus.FAILED,
                        message = "PDF contains 0 pages."
                    )
                }
                val targetIndices = resolveTargetPages(placement, totalPages)
                if (targetIndices.isEmpty()) {
                    return@withContext BulkSignItemResult(
                        sourcePath = sourceFile.absolutePath,
                        sourceName = sourceFile.name,
                        status = BulkSignFileStatus.FAILED,
                        message = "No valid target pages matched '${placement.customPagesSpec}' (document has $totalPages page(s))."
                    )
                }

                // Reuse one PDImageXObject across all pages in this PDF for memory safety & small file size
                val pdImage = PDImageXObject.createFromByteArray(doc, signaturePngBytes, "PaperPilotSignature")
                val opacity = placement.opacity.coerceIn(0.1f, 1.0f)
                val rotationRad = (-placement.rotationDeg.toDouble() * PI / 180.0)

                for (pageIndex in targetIndices) {
                    coroutineContext.ensureActive()
                    val page = doc.getPage(pageIndex)
                    val box = page.cropBox ?: page.mediaBox
                    val rect = computePdfSignatureRect(box.width, box.height, placement)
                    val absX = box.lowerLeftX + rect.xPt
                    val absY = box.lowerLeftY + rect.yBottomPt
                    val centerX = absX + rect.widthPt / 2f
                    val centerY = absY + rect.heightPt / 2f

                    PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                        cs.saveGraphicsState()
                        if (opacity < 0.995f) {
                            val gs = PDExtendedGraphicsState().apply {
                                nonStrokingAlphaConstant = opacity
                                strokingAlphaConstant = opacity
                            }
                            cs.setGraphicsStateParameters(gs)
                        }
                        if (kotlin.math.abs(placement.rotationDeg) > 0.1f) {
                            cs.transform(Matrix.getTranslateInstance(centerX, centerY))
                            cs.transform(Matrix.getRotateInstance(rotationRad, 0f, 0f))
                            cs.drawImage(
                                pdImage,
                                -rect.widthPt / 2f,
                                -rect.heightPt / 2f,
                                rect.widthPt,
                                rect.heightPt
                            )
                        } else {
                            cs.drawImage(pdImage, absX, absY, rect.widthPt, rect.heightPt)
                        }
                        cs.restoreGraphicsState()
                    }
                    signedPagesOneBased.add(pageIndex + 1)
                }

                doc.save(outFile)
            }

            PdfEngineCore.verifyOutputPdf(outFile)
            BulkSignItemResult(
                sourcePath = sourceFile.absolutePath,
                sourceName = sourceFile.name,
                status = BulkSignFileStatus.SUCCESS,
                message = "Signed ${signedPagesOneBased.size} page(s) (${signedPagesOneBased.joinToString(", ")}) · Saved as ${outFile.name}",
                outputFile = outFile,
                pagesSigned = signedPagesOneBased
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            BulkSignItemResult(
                sourcePath = sourceFile.absolutePath,
                sourceName = sourceFile.name,
                status = BulkSignFileStatus.FAILED,
                message = e.localizedMessage ?: "Failed to apply signature to ${sourceFile.name}."
            )
        } finally {
            jobTemp.deleteRecursively()
        }
    }

    /**
     * Applies the edited signature across an entire batch of PDFs in background memory-safe streaming mode.
     * Writes temporary encoded signature to tempWorkDir and deletes it automatically in finally.
     */
    suspend fun runBulkSign(
        context: Context,
        items: List<BulkSignPdfItem>,
        signatureBitmap: Bitmap,
        globalPlacement: SignaturePlacementConfig,
        outputDir: File = PdfEngineCore.documentsDir(context),
        onItemUpdate: (Int, BulkSignItemResult) -> Unit = { _, _ -> },
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): List<BulkSignItemResult> = withContext(Dispatchers.IO) {
        PdfEngineCore.ensureInitialized(context)
        if (items.isEmpty()) return@withContext emptyList()

        val tempSigFile = File(PdfEngineCore.tempWorkDir(context), "temp_bulk_sig_${System.nanoTime()}.png")
        try {
            // Encode transparent PNG once into temporary work file, then load bytes
            val sigBytes = ByteArrayOutputStream().use { baos ->
                check(!signatureBitmap.isRecycled && signatureBitmap.compress(Bitmap.CompressFormat.PNG, 100, baos)) {
                    "Unable to encode transparent PNG signature."
                }
                baos.toByteArray()
            }
            tempSigFile.writeBytes(sigBytes)
            val verifiedBytes = tempSigFile.readBytes()

            val results = MutableList(items.size) { idx ->
                BulkSignItemResult(
                    sourcePath = items[idx].filePath,
                    sourceName = items[idx].displayName,
                    status = BulkSignFileStatus.PENDING,
                    message = "Queued for signing",
                    usedCustomPlacement = items[idx].customPlacement != null
                )
            }

            items.forEachIndexed { idx, item ->
                coroutineContext.ensureActive()
                val effectivePlacement = item.customPlacement ?: globalPlacement
                val processingResult = BulkSignItemResult(
                    sourcePath = item.filePath,
                    sourceName = item.displayName,
                    status = BulkSignFileStatus.PROCESSING,
                    message = "Signing ${item.displayName} (${idx + 1}/${items.size})…",
                    usedCustomPlacement = item.customPlacement != null
                )
                results[idx] = processingResult
                onItemUpdate(idx, processingResult)
                onProgress(idx.toFloat() / items.size.toFloat(), "Signing ${item.displayName} (${idx + 1} of ${items.size})…")

                val signed = signSinglePdf(
                    context = context,
                    sourceFile = File(item.filePath),
                    signaturePngBytes = verifiedBytes,
                    placement = effectivePlacement,
                    outputDir = outputDir
                ).copy(usedCustomPlacement = item.customPlacement != null)

                results[idx] = signed
                onItemUpdate(idx, signed)
                onProgress((idx + 1).toFloat() / items.size.toFloat(), "Completed ${idx + 1} of ${items.size}")
            }
            results
        } finally {
            // Security requirement: remove temporary signature file after processing finishes
            runCatching { if (tempSigFile.exists()) tempSigFile.delete() }
        }
    }

    // --- 5. BULK ZIP EXPORT ---

    suspend fun exportSignedPdfsAsZip(
        context: Context,
        signedFiles: List<File>,
        zipBaseName: String = "PaperPilot_Signed_Bundle"
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            val validFiles = signedFiles.filter { it.exists() && it.length() > 0L }
            require(validFiles.isNotEmpty()) { "No signed PDF files available to package into ZIP." }
            val outZip = PdfEngineCore.uniqueOutputFile(PdfEngineCore.exportsDir(context), zipBaseName, "zip")
            val usedNames = mutableSetOf<String>()
            ZipOutputStream(FileOutputStream(outZip)).use { zos ->
                val buffer = ByteArray(16 * 1024)
                validFiles.forEach { pdfFile ->
                    coroutineContext.ensureActive()
                    var entryName = pdfFile.name
                    var suffix = 2
                    while (!usedNames.add(entryName)) {
                        entryName = "${pdfFile.nameWithoutExtension}_$suffix.${pdfFile.extension}"
                        suffix++
                    }
                    zos.putNextEntry(ZipEntry(entryName))
                    FileInputStream(pdfFile).use { fis ->
                        var read = fis.read(buffer)
                        while (read >= 0) {
                            zos.write(buffer, 0, read)
                            read = fis.read(buffer)
                        }
                    }
                    zos.closeEntry()
                }
            }
            check(outZip.exists() && outZip.length() > 0L) { "ZIP export file verification failed." }
            outZip
        }
    }
}
