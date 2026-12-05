package com.example.paperpilot.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.net.Uri
import android.os.StatFs
import com.example.paperpilot.domain.model.BulkPdfItem
import com.example.paperpilot.domain.model.SavedSignatureRecord
import com.example.paperpilot.domain.model.SignatureCreationMethod
import com.example.paperpilot.domain.model.SignatureEditParams
import com.example.paperpilot.domain.model.SignaturePageScope
import com.example.paperpilot.domain.model.SignaturePlacementConfig
import com.example.paperpilot.domain.model.TypedSignatureFont
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.util.Matrix
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Local, memory-safe Bulk PDF Signature & Signature Library engine.
 *
 * Security & Privacy Guarantees:
 * - Processes every PDF locally using PDFBox with temp-file memory backing (prevents OOM on large batches).
 * - Never overwrites original PDF files; always writes uniquely named signed copies.
 * - Preserves original PDF page dimensions, quality, and PNG alpha transparency.
 * - Explicitly labels outputs as visual image-based signatures (never claims PKI cryptographic verification).
 * - Deletes temporary staging signature files upon completion or cleanup.
 */
object BulkSignatureEngine {

    private const val SIGNATURE_INDEX_FILE = "saved_signatures_index.json"
    private const val MIN_REQUIRED_FREE_BYTES = 5L * 1024L * 1024L // 5 MB safety buffer
    private const val MAX_SIGNATURE_DIMENSION_PX = 1400

    fun signatureTempDir(context: Context): File =
        File(context.cacheDir, "paperpilot_sig_tmp").apply { mkdirs() }

    fun signedBatchDir(context: Context): File =
        File(PdfEngineCore.documentsDir(context), "signed_bulk").apply { mkdirs() }

    fun cleanupTemporarySignatureFiles(context: Context) {
        runCatching {
            signatureTempDir(context).listFiles()?.forEach { it.deleteRecursively() }
        }
    }

    /**
     * Checks available device storage before writing large batches.
     */
    fun hasSufficientStorage(context: Context, estimatedBytesNeeded: Long): Boolean {
        return runCatching {
            val usable = context.filesDir.usableSpace
            val available = if (usable > 0L) {
                usable
            } else {
                StatFs(context.filesDir.absolutePath).availableBytes
            }
            if (available <= 0L) true else available > (estimatedBytesNeeded + MIN_REQUIRED_FREE_BYTES)
        }.getOrDefault(true)
    }

    /**
     * Inspects a local PDF file safely without crashing on encrypted, corrupted, or non-PDF files.
     */
    suspend fun inspectPdfForBulkSign(context: Context, file: File): BulkPdfItem = withContext(Dispatchers.IO) {
        PdfEngineCore.ensureInitialized(context)
        val id = UUID.randomUUID().toString()
        val baseError = PdfEngineCore.validateInputPdf(file)
        if (baseError != null) {
            return@withContext BulkPdfItem(
                id = id,
                filePath = file.absolutePath,
                displayName = file.name,
                fileSizeBytes = file.length(),
                pageCount = 0,
                isEncrypted = false,
                validationError = baseError
            )
        }

        try {
            PDDocument.load(file, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                val encrypted = doc.isEncrypted
                val pages = doc.numberOfPages
                BulkPdfItem(
                    id = id,
                    filePath = file.absolutePath,
                    displayName = file.name,
                    fileSizeBytes = file.length(),
                    pageCount = pages,
                    isEncrypted = encrypted,
                    validationError = when {
                        pages <= 0 -> "PDF contains zero pages."
                        encrypted -> "PDF is password-protected. Unlock it in Protect PDF before bulk signing."
                        else -> null
                    }
                )
            }
        } catch (_: InvalidPasswordException) {
            BulkPdfItem(
                id = id,
                filePath = file.absolutePath,
                displayName = file.name,
                fileSizeBytes = file.length(),
                pageCount = 0,
                isEncrypted = true,
                validationError = "PDF is encrypted and requires a password. Unlock it first in Protect PDF."
            )
        } catch (e: Exception) {
            BulkPdfItem(
                id = id,
                filePath = file.absolutePath,
                displayName = file.name,
                fileSizeBytes = file.length(),
                pageCount = 0,
                isEncrypted = false,
                validationError = "Corrupted or unsupported PDF: ${e.localizedMessage ?: "unable to parse structure."}"
            )
        }
    }

    /**
     * Loads a user-selected PNG/JPG/JPEG signature from a content URI with safe downsampling
     * and full ARGB_8888 transparency preservation.
     */
    suspend fun loadSignatureBitmapFromUri(context: Context, uri: Uri): Result<Bitmap> = withContext(Dispatchers.IO) {
        try {
            val tempCopy = File(signatureTempDir(context), "upload_${System.nanoTime()}.img")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempCopy).use { out -> input.copyTo(out) }
            } ?: return@withContext Result.failure(IllegalStateException("Could not read selected signature image."))

            val result = decodeSignatureBitmapFromFile(tempCopy)
            runCatching { tempCopy.delete() }
            result
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun decodeSignatureBitmapFromFile(file: File): Result<Bitmap> {
        return try {
            require(file.exists() && file.length() > 0L) { "Signature image file is empty." }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return Result.failure(IllegalArgumentException("Unsupported or corrupted image file. Use PNG, JPG, or JPEG."))
            }

            var sampleSize = 1
            while (max(bounds.outWidth / sampleSize, bounds.outHeight / sampleSize) > MAX_SIGNATURE_DIMENSION_PX) {
                sampleSize *= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeFile(file.absolutePath, opts)
                ?: return Result.failure(IllegalArgumentException("Failed to decode signature bitmap."))
            val argb = if (decoded.config == Bitmap.Config.ARGB_8888) {
                decoded
            } else {
                decoded.copy(Bitmap.Config.ARGB_8888, false).also { decoded.recycle() }
            }
            Result.success(argb)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Renders a crisp typed signature bitmap with transparent background using one of 4 professional font styles.
     */
    fun renderTypedSignatureBitmap(
        text: String,
        font: TypedSignatureFont,
        colorArgb: Int = Color.rgb(23, 17, 63)
    ): Bitmap {
        val clean = text.trim().ifBlank { "Signature" }
        val typeface = when (font) {
            TypedSignatureFont.CLASSIC_CURSIVE -> Typeface.create(Typeface.SERIF, Typeface.ITALIC)
            TypedSignatureFont.ELEGANT_SERIF -> Typeface.create(Typeface.SERIF, Typeface.BOLD_ITALIC)
            TypedSignatureFont.MODERN_SANS -> Typeface.create(Typeface.SANS_SERIF, Typeface.ITALIC)
            TypedSignatureFont.MONOSPACE_SEAL -> Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            this.typeface = typeface
            textSize = 112f
            color = colorArgb
            textSkewX = if (font == TypedSignatureFont.CLASSIC_CURSIVE) -0.26f else 0f
        }
        val bounds = Rect()
        paint.getTextBounds(clean, 0, clean.length, bounds)
        val padX = 44
        val padY = 36
        val width = (paint.measureText(clean).roundToInt() + padX * 2).coerceIn(240, 1400)
        val height = (bounds.height() + padY * 2).coerceIn(120, 420)

        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.TRANSPARENT)
        val baseline = padY - bounds.top.toFloat()
        canvas.drawText(clean, padX.toFloat(), baseline, paint)

        // Subtle flourish underline for Classic Script
        if (font == TypedSignatureFont.CLASSIC_CURSIVE) {
            val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = colorArgb
                strokeWidth = 3.5f
                alpha = 180
                strokeCap = Paint.Cap.ROUND
            }
            val underlineY = (baseline + 14f).coerceAtMost(height - 10f)
            canvas.drawLine(padX.toFloat(), underlineY, width - padX.toFloat(), underlineY - 4f, linePaint)
        }
        return bmp
    }

    /**
     * Applies non-destructive crop, optional white-paper background removal (for JPG handwritten photos),
     * auto transparent-margin trim, and resizing. Returns a fresh ARGB_8888 Bitmap.
     */
    fun processEditedSignatureBitmap(
        raw: Bitmap,
        params: SignatureEditParams
    ): Bitmap {
        val left = (params.cropLeft.coerceIn(0f, 0.9f) * raw.width).roundToInt().coerceIn(0, raw.width - 1)
        val top = (params.cropTop.coerceIn(0f, 0.9f) * raw.height).roundToInt().coerceIn(0, raw.height - 1)
        val right = (params.cropRight.coerceIn(params.cropLeft + 0.08f, 1f) * raw.width).roundToInt().coerceIn(left + 1, raw.width)
        val bottom = (params.cropBottom.coerceIn(params.cropTop + 0.08f, 1f) * raw.height).roundToInt().coerceIn(top + 1, raw.height)

        var working = Bitmap.createBitmap(raw, left, top, right - left, bottom - top)
        if (working.config != Bitmap.Config.ARGB_8888) {
            val copy = working.copy(Bitmap.Config.ARGB_8888, true)
            if (working !== raw) working.recycle()
            working = copy
        } else if (working === raw) {
            working = raw.copy(Bitmap.Config.ARGB_8888, true)
        }

        if (params.removeWhiteBackground) {
            val w = working.width
            val h = working.height
            val pixels = IntArray(w * h)
            working.getPixels(pixels, 0, w, 0, 0, w, h)
            for (i in pixels.indices) {
                val px = pixels[i]
                val a = Color.alpha(px)
                if (a == 0) continue
                val r = Color.red(px)
                val g = Color.green(px)
                val b = Color.blue(px)
                val luma = (0.299f * r + 0.587f * g + 0.114f * b)
                if (luma > 224f) {
                    pixels[i] = Color.TRANSPARENT
                } else if (luma > 185f) {
                    val softAlpha = ((224f - luma) / 39f * a).roundToInt().coerceIn(0, 255)
                    pixels[i] = Color.argb(softAlpha, r, g, b)
                }
            }
            val cleaned = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
                setHasAlpha(true)
            }
            cleaned.setPixels(pixels, 0, w, 0, 0, w, h)
            working.recycle()
            working = cleaned
        }

        if (params.autoTrimTransparency) {
            val trimmed = trimTransparentBounds(working)
            if (trimmed !== working) {
                working.recycle()
                working = trimmed
            }
        }

        val scale = (params.resizeScalePercent.coerceIn(30, 150)) / 100f
        if (scale != 1.0f || max(working.width, working.height) > MAX_SIGNATURE_DIMENSION_PX) {
            val baseRatio = min(1f, MAX_SIGNATURE_DIMENSION_PX.toFloat() / max(working.width, working.height).coerceAtLeast(1))
            val finalScale = scale * baseRatio
            val targetW = (working.width * finalScale).roundToInt().coerceIn(32, MAX_SIGNATURE_DIMENSION_PX)
            val targetH = (working.height * finalScale).roundToInt().coerceIn(16, MAX_SIGNATURE_DIMENSION_PX)
            val scaled = Bitmap.createScaledBitmap(working, targetW, targetH, true)
            if (scaled !== working) {
                working.recycle()
                working = scaled
            }
        }
        return working
    }

    private fun trimTransparentBounds(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        val pixels = IntArray(w * h)
        src.getPixels(pixels, 0, w, 0, 0, w, h)
        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1
        for (y in 0 until h) {
            val rowOffset = y * w
            for (x in 0 until w) {
                if (Color.alpha(pixels[rowOffset + x]) > 10) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (maxX < minX || maxY < minY) return src
        val pad = 4
        val cl = (minX - pad).coerceAtLeast(0)
        val ct = (minY - pad).coerceAtLeast(0)
        val cr = (maxX + pad + 1).coerceAtMost(w)
        val cb = (maxY + pad + 1).coerceAtMost(h)
        if (cl == 0 && ct == 0 && cr == w && cb == h) return src
        return Bitmap.createBitmap(src, cl, ct, cr - cl, cb - ct)
    }

    // --- Saved Signature Library (Private App Storage) ---

    suspend fun saveSignatureToLibrary(
        context: Context,
        bitmap: Bitmap,
        label: String,
        method: SignatureCreationMethod
    ): Result<SavedSignatureRecord> = withContext(Dispatchers.IO) {
        try {
            val dir = PdfEngineCore.signaturesDir(context)
            val id = "sig_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
            val outFile = File(dir, "$id.png")
            FileOutputStream(outFile).use { fos ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
            }
            val record = SavedSignatureRecord(
                id = id,
                label = label.trim().ifBlank { "Signature ${SimpleDateFormat("MMM d HH:mm", Locale.US).format(Date())}" },
                filePath = outFile.absolutePath,
                method = method,
                createdAt = System.currentTimeMillis()
            )
            val current = loadSavedSignaturesSync(context).toMutableList()
            current.add(0, record)
            writeSignatureIndex(context, current)
            Result.success(record)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun loadSavedSignatures(context: Context): List<SavedSignatureRecord> = withContext(Dispatchers.IO) {
        loadSavedSignaturesSync(context)
    }

    private fun loadSavedSignaturesSync(context: Context): List<SavedSignatureRecord> {
        val indexFile = File(PdfEngineCore.signaturesDir(context), SIGNATURE_INDEX_FILE)
        if (!indexFile.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(indexFile.readText())
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val path = obj.getString("filePath")
                    if (File(path).exists()) {
                        add(
                            SavedSignatureRecord(
                                id = obj.getString("id"),
                                label = obj.getString("label"),
                                filePath = path,
                                method = SignatureCreationMethod.entries.firstOrNull {
                                    it.name == obj.optString("method")
                                } ?: SignatureCreationMethod.SAVED_LIBRARY,
                                createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                            )
                        )
                    }
                }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun deleteSavedSignature(context: Context, id: String): List<SavedSignatureRecord> = withContext(Dispatchers.IO) {
        val list = loadSavedSignaturesSync(context)
        val removed = list.firstOrNull { it.id == id }
        if (removed != null) {
            runCatching { File(removed.filePath).delete() }
        }
        val remaining = list.filterNot { it.id == id }
        writeSignatureIndex(context, remaining)
        remaining
    }

    private fun writeSignatureIndex(context: Context, records: List<SavedSignatureRecord>) {
        val arr = JSONArray()
        records.forEach { rec ->
            arr.put(
                JSONObject().apply {
                    put("id", rec.id)
                    put("label", rec.label)
                    put("filePath", rec.filePath)
                    put("method", rec.method.name)
                    put("createdAt", rec.createdAt)
                }
            )
        }
        File(PdfEngineCore.signaturesDir(context), SIGNATURE_INDEX_FILE).writeText(arr.toString())
    }

    // --- Page Range Resolution ---

    /**
     * Parses page scope & expressions like "1, 3-5, last" into sorted 0-based page indices.
     */
    fun resolveTargetPageIndices(
        totalPages: Int,
        scope: SignaturePageScope,
        specificPagesExpression: String
    ): List<Int> {
        if (totalPages <= 0) return emptyList()
        return when (scope) {
            SignaturePageScope.FIRST_PAGE -> listOf(0)
            SignaturePageScope.LAST_PAGE -> listOf(totalPages - 1)
            SignaturePageScope.ALL_PAGES -> (0 until totalPages).toList()
            SignaturePageScope.SPECIFIC_PAGES -> {
                val result = linkedSetOf<Int>()
                specificPagesExpression.split(",", ";").forEach { rawToken ->
                    val token = rawToken.trim().lowercase(Locale.US)
                    if (token.isEmpty()) return@forEach
                    when {
                        token == "last" -> result.add(totalPages - 1)
                        token == "first" -> result.add(0)
                        token.contains("-") -> {
                            val parts = token.split("-")
                            if (parts.size == 2) {
                                val start = parts[0].trim().toIntOrNull()
                                val end = if (parts[1].trim() == "last") totalPages else parts[1].trim().toIntOrNull()
                                if (start != null && end != null) {
                                    val lo = min(start, end).coerceIn(1, totalPages)
                                    val hi = max(start, end).coerceIn(1, totalPages)
                                    for (p in lo..hi) result.add(p - 1)
                                }
                            }
                        }
                        else -> {
                            token.toIntOrNull()?.let { p ->
                                if (p in 1..totalPages) result.add(p - 1)
                            }
                        }
                    }
                }
                if (result.isEmpty()) listOf(0) else result.sorted()
            }
        }
    }

    // --- Single & Bulk PDF Signature Application ---

    data class SingleSignResult(
        val success: Boolean,
        val outputFile: File? = null,
        val signedPagesCount: Int = 0,
        val errorMessage: String? = null
    )

    /**
     * Applies a visual image-based signature to selected pages of a PDF while:
     * - Keeping the original file 100% untouched.
     * - Using temp-file-backed PDFBox memory to avoid OOM on large documents.
     * - Preserving PNG transparency, rotation, exact dimensions, and opacity.
     * - Verifying the generated PDF opens cleanly before reporting success.
     */
    suspend fun applySignatureToSinglePdf(
        context: Context,
        sourceFile: File,
        signatureBitmap: Bitmap,
        placement: SignaturePlacementConfig
    ): SingleSignResult = withContext(Dispatchers.IO) {
        PdfEngineCore.ensureInitialized(context)
        val validationErr = PdfEngineCore.validateInputPdf(sourceFile)
        if (validationErr != null) {
            return@withContext SingleSignResult(false, errorMessage = validationErr)
        }
        if (!hasSufficientStorage(context, sourceFile.length() + 512 * 1024L)) {
            return@withContext SingleSignResult(
                false,
                errorMessage = "Insufficient device storage to safely save a signed copy of ${sourceFile.name}."
            )
        }

        val outFile = PdfEngineCore.uniqueOutputFile(
            signedBatchDir(context),
            "${sourceFile.nameWithoutExtension}_signed",
            "pdf"
        )
        val timestamp = SimpleDateFormat("yyyy-MM-dd HH:mm 'UTC'", Locale.US).format(Date())

        try {
            coroutineContext.ensureActive()
            var signedCount = 0
            PDDocument.load(sourceFile, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                if (doc.isEncrypted) {
                    return@withContext SingleSignResult(
                        false,
                        errorMessage = "PDF is encrypted. Unlock it in Protect PDF before signing."
                    )
                }
                val targetPages = resolveTargetPageIndices(
                    totalPages = doc.numberOfPages,
                    scope = placement.pageScope,
                    specificPagesExpression = placement.specificPagesExpression
                )
                if (targetPages.isEmpty()) {
                    return@withContext SingleSignResult(false, errorMessage = "No valid pages selected.")
                }

                // Reuse ONE embedded lossless XObject image across all signed pages of this document
                // to keep file size lean and preserve full PNG alpha transparency.
                val sigXObject = LosslessFactory.createFromImage(doc, signatureBitmap)
                val aspectRatio = signatureBitmap.height.toFloat() / signatureBitmap.width.coerceAtLeast(1).toFloat()

                val alphaState = PDExtendedGraphicsState().apply {
                    val alpha = placement.opacity.coerceIn(0.1f, 1.0f)
                    nonStrokingAlphaConstant = alpha
                    strokingAlphaConstant = alpha
                }

                for (pageIndex in targetPages) {
                    coroutineContext.ensureActive()
                    val page = doc.getPage(pageIndex)
                    val box = page.cropBox ?: page.mediaBox
                    val pageW = box.width
                    val pageH = box.height

                    val sigW = (pageW * placement.widthFraction.coerceIn(0.06f, 0.85f))
                    val sigH = (sigW * aspectRatio * placement.heightScale.coerceIn(0.4f, 2.2f))
                        .coerceIn(12f, pageH * 0.75f)

                    val xLeft = box.lowerLeftX + (pageW * placement.xFraction.coerceIn(0f, 0.96f))
                        .coerceIn(0f, (pageW - sigW).coerceAtLeast(0f))
                    val yTopDistance = (pageH * placement.yFractionFromTop.coerceIn(0f, 0.96f))
                        .coerceIn(0f, (pageH - sigH).coerceAtLeast(0f))
                    val yBottom = box.upperRightY - yTopDistance - sigH

                    PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                        cs.saveGraphicsState()
                        cs.setGraphicsStateParameters(alphaState)

                        val cx = xLeft + sigW / 2f
                        val cy = yBottom + sigH / 2f
                        val rad = Math.toRadians(-placement.rotationDegrees.toDouble())
                        // Translate to center, rotate, translate back
                        cs.transform(Matrix.getTranslateInstance(cx, cy))
                        if (placement.rotationDegrees != 0f) {
                            cs.transform(Matrix.getRotateInstance(rad, 0f, 0f))
                        }
                        cs.drawImage(sigXObject, -sigW / 2f, -sigH / 2f, sigW, sigH)
                        cs.restoreGraphicsState()
                    }
                    signedCount++
                }

                // Honest non-cryptographic visual signature metadata (never claims PKI digital verification)
                doc.documentInformation.setCustomMetadataValue("PaperPilotSignatureType", "Visual Image Signature (Non-Cryptographic)")
                doc.documentInformation.setCustomMetadataValue("PaperPilotBulkSignedAt", timestamp)
                doc.save(outFile)
            }

            PdfEngineCore.verifyOutputPdf(outFile)
            SingleSignResult(
                success = true,
                outputFile = outFile,
                signedPagesCount = signedCount
            )
        } catch (e: CancellationException) {
            runCatching { outFile.delete() }
            throw e
        } catch (_: InvalidPasswordException) {
            runCatching { outFile.delete() }
            SingleSignResult(false, errorMessage = "PDF is encrypted and requires a password to open.")
        } catch (e: Exception) {
            runCatching { outFile.delete() }
            SingleSignResult(
                false,
                errorMessage = e.localizedMessage ?: "Failed to apply signature to ${sourceFile.name}."
            )
        }
    }

    /**
     * Packages all successfully signed PDFs into a single ZIP archive using buffered streaming.
     */
    suspend fun exportSignedPdfsToZip(
        context: Context,
        signedFiles: List<File>,
        zipBaseName: String = "PaperPilot_Signed_Batch"
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val validFiles = signedFiles.filter { it.exists() && it.length() > 0L }
            require(validFiles.isNotEmpty()) { "No signed PDF files available to package into ZIP." }
            val totalInputBytes = validFiles.sumOf { it.length() }
            if (!hasSufficientStorage(context, totalInputBytes)) {
                return@withContext Result.failure(IllegalStateException("Insufficient storage space to build ZIP export."))
            }

            val zipFile = PdfEngineCore.uniqueOutputFile(PdfEngineCore.exportsDir(context), zipBaseName, "zip")
            val usedNames = mutableSetOf<String>()

            ZipOutputStream(BufferedOutputStream(FileOutputStream(zipFile))).use { zos ->
                val buffer = ByteArray(16 * 1024)
                for (pdf in validFiles) {
                    coroutineContext.ensureActive()
                    var entryName = pdf.name
                    var suffix = 1
                    while (!usedNames.add(entryName)) {
                        entryName = "${pdf.nameWithoutExtension}_$suffix.${pdf.extension}"
                        suffix++
                    }
                    zos.putNextEntry(ZipEntry(entryName))
                    BufferedInputStream(FileInputStream(pdf)).use { bis ->
                        while (true) {
                            val read = bis.read(buffer)
                            if (read <= 0) break
                            zos.write(buffer, 0, read)
                        }
                    }
                    zos.closeEntry()
                }
            }
            require(zipFile.exists() && zipFile.length() > 0L) { "Generated ZIP archive is empty." }
            Result.success(zipFile)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
