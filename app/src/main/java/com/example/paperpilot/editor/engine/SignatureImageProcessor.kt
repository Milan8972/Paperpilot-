package com.example.paperpilot.editor.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.ui.geometry.Offset
import com.example.paperpilot.engine.PdfEngineCore
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class SignatureImageFormat(val label: String) {
    PNG("PNG"),
    JPG("JPG")
}

data class SignatureImportResult(
    val bitmap: Bitmap,
    val fileName: String,
    val fileSizeBytes: Long,
    val format: SignatureImageFormat,
    val hasNativeTransparency: Boolean,
    val hasWhiteBackground: Boolean
)

/**
 * Pure Android signature image validation, background removal, trimming, cropping,
 * and lossless PNG rendering engine for PaperPilot Fill & Sign.
 */
object SignatureImageProcessor {

    const val MAX_UPLOAD_BYTES: Long = 5L * 1024L * 1024L // 5 MB
    const val MAX_SIGNATURE_EDGE_PX: Int = 2048

    val SUPPORTED_EXTENSIONS: Set<String> = setOf("png", "jpg", "jpeg")
    val SUPPORTED_MIME_TYPES: Set<String> = setOf("image/png", "image/jpeg", "image/jpg")

    /**
     * Validates byte size (<= 5 MB) and image format (PNG, JPG, JPEG) using magic bytes,
     * MIME type, and file extension.
     */
    fun validateFormatAndSize(
        fileName: String?,
        mimeType: String?,
        bytes: ByteArray
    ): Result<SignatureImageFormat> {
        if (bytes.isEmpty()) {
            return Result.failure(IllegalArgumentException("The selected file is empty."))
        }
        if (bytes.size.toLong() > MAX_UPLOAD_BYTES) {
            return Result.failure(
                IllegalArgumentException("Image exceeds the 5 MB size limit. Please choose a smaller file.")
            )
        }

        val detectedByMagic = detectMagicFormat(bytes)
        val normalizedMime = mimeType?.lowercase(Locale.US)?.trim()
        val ext = fileName
            ?.substringAfterLast('.', missingDelimiterValue = "")
            ?.lowercase(Locale.US)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }

        if (detectedByMagic != null) {
            // Confirm MIME type if present does not contradict PNG/JPEG
            if (!normalizedMime.isNullOrBlank() &&
                normalizedMime != "application/octet-stream" &&
                normalizedMime !in SUPPORTED_MIME_TYPES
            ) {
                return Result.failure(
                    IllegalArgumentException("Unsupported format. Please select a PNG, JPG, or JPEG image.")
                )
            }
            return Result.success(detectedByMagic)
        }

        // Reject unsupported magic signatures even if extension was renamed
        if (ext != null && ext !in SUPPORTED_EXTENSIONS) {
            return Result.failure(
                IllegalArgumentException("Unsupported format (.$ext). Please select a PNG, JPG, or JPEG image.")
            )
        }
        return Result.failure(
            IllegalArgumentException("Unsupported or corrupted image. Please select a valid PNG, JPG, or JPEG file.")
        )
    }

    /**
     * Reads, validates, and decodes a signature image from a zero-permission Photo Picker or SAF URI.
     */
    fun loadAndValidateUri(context: Context, uri: Uri): Result<SignatureImportResult> {
        return runCatching {
            val resolver = context.contentResolver
            var displayName = "signature.png"
            var reportedSize = -1L

            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIdx >= 0) {
                            cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { displayName = it }
                        }
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                            reportedSize = cursor.getLong(sizeIdx)
                        }
                    }
                }

            if (reportedSize > MAX_UPLOAD_BYTES) {
                throw IllegalArgumentException(
                    "Image is %.1f MB, which exceeds the 5 MB limit.".format(
                        Locale.US,
                        reportedSize.toDouble() / (1024.0 * 1024.0)
                    )
                )
            }

            val mimeType = resolver.getType(uri)
            val bytes = readBoundedBytes(context, uri, MAX_UPLOAD_BYTES)
                ?: throw IllegalArgumentException("Could not open the selected image.")

            val format = validateFormatAndSize(displayName, mimeType, bytes).getOrThrow()
            val decoded = decodeHighQualityArgbBitmap(bytes)
                ?: throw IllegalArgumentException("Could not decode the selected image.")

            val nativeAlpha = hasNativeTransparency(decoded)
            val whiteBg = !nativeAlpha && detectWhiteBackground(decoded)

            SignatureImportResult(
                bitmap = decoded,
                fileName = displayName,
                fileSizeBytes = bytes.size.toLong(),
                format = format,
                hasNativeTransparency = nativeAlpha,
                hasWhiteBackground = whiteBg
            )
        }
    }

    /**
     * Loads and inspects an existing local signature PNG/JPG file (for saved signature reuse).
     */
    fun loadLocalSignatureFile(file: File): Result<SignatureImportResult> {
        return runCatching {
            if (!file.exists()) {
                throw IllegalArgumentException("Saved signature file does not exist.")
            }
            val bytes = file.readBytes()
            val format = validateFormatAndSize(file.name, null, bytes).getOrThrow()
            val decoded = decodeHighQualityArgbBitmap(bytes)
                ?: throw IllegalArgumentException("Could not decode saved signature image.")
            val nativeAlpha = hasNativeTransparency(decoded)
            val whiteBg = !nativeAlpha && detectWhiteBackground(decoded)
            SignatureImportResult(
                bitmap = decoded,
                fileName = file.name,
                fileSizeBytes = bytes.size.toLong(),
                format = format,
                hasNativeTransparency = nativeAlpha,
                hasWhiteBackground = whiteBg
            )
        }
    }

    /**
     * Detects whether a bitmap already contains meaningful transparent background pixels.
     */
    fun hasNativeTransparency(bitmap: Bitmap): Boolean {
        if (!bitmap.hasAlpha()) return false
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return false

        val stepX = max(1, w / 64)
        val stepY = max(1, h / 64)
        var transparentCount = 0
        var totalSampled = 0
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val alpha = Color.alpha(bitmap.getPixel(x, y))
                if (alpha < 245) transparentCount++
                totalSampled++
                x += stepX
            }
            y += stepY
        }
        return totalSampled > 0 && transparentCount.toFloat() / totalSampled.toFloat() >= 0.03f
    }

    /**
     * Automatically detects whether an opaque signature image sits on a white or near-white background
     * by checking border pixels (where paper/background surrounds the ink).
     */
    fun detectWhiteBackground(bitmap: Bitmap): Boolean {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= 0 || h <= 0) return false

        var borderTotal = 0
        var borderWhite = 0

        fun samplePixel(x: Int, y: Int) {
            val px = bitmap.getPixel(x, y)
            val a = Color.alpha(px)
            if (a < 200) return
            borderTotal++
            val r = Color.red(px)
            val g = Color.green(px)
            val b = Color.blue(px)
            val lum = (0.299f * r + 0.587f * g + 0.114f * b)
            val chroma = max(r, max(g, b)) - min(r, min(g, b))
            if (lum >= 220f && chroma <= 36) {
                borderWhite++
            }
        }

        val stepX = max(1, w / 48)
        val stepY = max(1, h / 48)
        var x = 0
        while (x < w) {
            samplePixel(x, 0)
            samplePixel(x, h - 1)
            if (h > 4) {
                samplePixel(x, 2)
                samplePixel(x, h - 3)
            }
            x += stepX
        }
        var y = 0
        while (y < h) {
            samplePixel(0, y)
            samplePixel(w - 1, y)
            if (w > 4) {
                samplePixel(2, y)
                samplePixel(w - 3, y)
            }
            y += stepY
        }

        return borderTotal > 0 && (borderWhite.toFloat() / borderTotal.toFloat()) >= 0.60f
    }

    /**
     * Cleanly removes white and near-white paper backgrounds while preserving ink detail
     * and existing PNG alpha transparency using smooth anti-aliased edge feathering.
     */
    fun removeWhiteBackground(source: Bitmap, threshold: Int = 228): Bitmap {
        val w = source.width
        val h = source.height
        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        val softStart = (threshold - 42).coerceAtLeast(150).toFloat()
        val softRange = (threshold - softStart).coerceAtLeast(1f)

        for (i in pixels.indices) {
            val px = pixels[i]
            val origAlpha = Color.alpha(px)
            if (origAlpha == 0) continue

            val r = Color.red(px)
            val g = Color.green(px)
            val b = Color.blue(px)
            val lum = 0.299f * r + 0.587f * g + 0.114f * b
            val chroma = max(r, max(g, b)) - min(r, min(g, b))

            if (lum >= threshold && chroma <= 38) {
                pixels[i] = Color.argb(0, r, g, b)
            } else if (lum > softStart && chroma <= 48) {
                val factor = (1f - ((lum - softStart) / softRange)).coerceIn(0f, 1f)
                val newAlpha = (origAlpha * factor).roundToInt().coerceIn(0, 255)
                pixels[i] = Color.argb(newAlpha, r, g, b)
            }
        }

        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply {
            setHasAlpha(true)
            setPixels(pixels, 0, w, 0, 0, w, h)
        }
    }

    /**
     * Auto-trims empty transparent (or optionally near-white) margins around the signature ink.
     */
    fun trimSignatureMargins(
        source: Bitmap,
        treatNearWhiteAsEmpty: Boolean = false,
        paddingPx: Int = 10
    ): Bitmap {
        val w = source.width
        val h = source.height
        if (w <= 2 || h <= 2) return source.copy(Bitmap.Config.ARGB_8888, false)

        val pixels = IntArray(w * h)
        source.getPixels(pixels, 0, w, 0, 0, w, h)

        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1

        for (y in 0 until h) {
            val rowOffset = y * w
            for (x in 0 until w) {
                val px = pixels[rowOffset + x]
                val a = Color.alpha(px)
                if (a <= 16) continue

                if (treatNearWhiteAsEmpty) {
                    val r = Color.red(px)
                    val g = Color.green(px)
                    val b = Color.blue(px)
                    val lum = 0.299f * r + 0.587f * g + 0.114f * b
                    val chroma = max(r, max(g, b)) - min(r, min(g, b))
                    if (lum >= 240f && chroma <= 22) continue
                }

                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
            }
        }

        if (maxX < minX || maxY < minY) {
            // Blank image: return intact copy rather than crashing
            return source.copy(Bitmap.Config.ARGB_8888, false).also { it.setHasAlpha(true) }
        }

        val left = (minX - paddingPx).coerceAtLeast(0)
        val top = (minY - paddingPx).coerceAtLeast(0)
        val right = (maxX + 1 + paddingPx).coerceAtMost(w)
        val bottom = (maxY + 1 + paddingPx).coerceAtMost(h)
        val cropW = (right - left).coerceAtLeast(1)
        val cropH = (bottom - top).coerceAtLeast(1)

        return Bitmap.createBitmap(source, left, top, cropW, cropH).also {
            it.setHasAlpha(true)
        }
    }

    /**
     * Crops a bitmap using normalized [0f..1f] left/top/right/bottom bounds.
     */
    fun cropNormalized(
        source: Bitmap,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float
    ): Bitmap {
        val safeLeft = left.coerceIn(0f, 0.90f)
        val safeTop = top.coerceIn(0f, 0.90f)
        val safeRight = right.coerceIn((safeLeft + 0.08f).coerceAtMost(1f), 1f)
        val safeBottom = bottom.coerceIn((safeTop + 0.08f).coerceAtMost(1f), 1f)

        val x = (safeLeft * source.width).roundToInt().coerceIn(0, (source.width - 1).coerceAtLeast(0))
        val y = (safeTop * source.height).roundToInt().coerceIn(0, (source.height - 1).coerceAtLeast(0))
        val w = ((safeRight - safeLeft) * source.width).roundToInt().coerceIn(1, source.width - x)
        val h = ((safeBottom - safeTop) * source.height).roundToInt().coerceIn(1, source.height - y)

        return Bitmap.createBitmap(source, x, y, w, h).also {
            it.setHasAlpha(true)
        }
    }

    /**
     * Renders drawn finger strokes from the Draw tab into a crisp, high-resolution transparent PNG bitmap.
     */
    fun renderDrawnStrokesToBitmap(
        strokes: List<List<Offset>>,
        canvasWidth: Float,
        canvasHeight: Float,
        strokeColorArgb: Int = 0xFF1E3A8A.toInt()
    ): Bitmap? {
        val validStrokes = strokes.filter { it.size >= 2 }
        if (validStrokes.isEmpty() || canvasWidth <= 1f || canvasHeight <= 1f) return null

        val scale = (960f / canvasWidth).coerceIn(2f, 4f)
        val outW = (canvasWidth * scale).roundToInt().coerceIn(320, 1800)
        val outH = (canvasHeight * scale).roundToInt().coerceIn(140, 900)

        val rawBmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888).apply {
            setHasAlpha(true)
        }
        val canvas = Canvas(rawBmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = strokeColorArgb
            style = Paint.Style.STROKE
            strokeWidth = 6f * scale
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }

        val path = Path()
        for (pts in validStrokes) {
            path.reset()
            path.moveTo(pts.first().x * scale, pts.first().y * scale)
            for (i in 1 until pts.size) {
                path.lineTo(pts[i].x * scale, pts[i].y * scale)
            }
            canvas.drawPath(path, paint)
        }

        val trimmed = trimSignatureMargins(rawBmp, treatNearWhiteAsEmpty = false, paddingPx = 16)
        if (trimmed !== rawBmp) {
            rawBmp.recycle()
        }
        return trimmed
    }

    private fun detectMagicFormat(bytes: ByteArray): SignatureImageFormat? {
        if (bytes.size >= 8 &&
            bytes[0] == 0x89.toByte() &&
            bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() &&
            bytes[3] == 0x47.toByte() &&
            bytes[4] == 0x0D.toByte() &&
            bytes[5] == 0x0A.toByte() &&
            bytes[6] == 0x1A.toByte() &&
            bytes[7] == 0x0A.toByte()
        ) {
            return SignatureImageFormat.PNG
        }
        if (bytes.size >= 3 &&
            bytes[0] == 0xFF.toByte() &&
            bytes[1] == 0xD8.toByte() &&
            bytes[2] == 0xFF.toByte()
        ) {
            return SignatureImageFormat.JPG
        }
        return null
    }

    private fun readBoundedBytes(context: Context, uri: Uri, maxBytes: Long): ByteArray? {
        val stream = context.contentResolver.openInputStream(uri) ?: return null
        return stream.use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            var total = 0L
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                total += read
                if (total > maxBytes) {
                    throw IllegalArgumentException(
                        "Image exceeds the 5 MB maximum upload limit. Please select a smaller image."
                    )
                }
                out.write(buffer, 0, read)
            }
            out.toByteArray()
        }
    }

    private fun decodeHighQualityArgbBitmap(bytes: ByteArray): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, boundsOpts)
        if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) return null

        var sampleSize = 1
        while (
            boundsOpts.outWidth / sampleSize > MAX_SIGNATURE_EDGE_PX ||
            boundsOpts.outHeight / sampleSize > MAX_SIGNATURE_EDGE_PX
        ) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inMutable = false
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts) ?: return null
        return if (decoded.config != Bitmap.Config.ARGB_8888) {
            decoded.copy(Bitmap.Config.ARGB_8888, false).also {
                it.setHasAlpha(true)
                decoded.recycle()
            }
        } else {
            decoded.also { it.setHasAlpha(true) }
        }
    }
}

/**
 * Local persistent store for reusable uploaded/drawn signature and initials PNGs.
 * Keeps reusable files in app-private storage and creates immutable per-stamp copies
 * for PDF editor sessions so replacing or deleting a saved signature never corrupts existing stamps.
 */
object SignatureImageStore {

    private const val DIR_NAME = "paperpilot_signatures"
    private const val FILE_SIGNATURE = "saved_signature.png"
    private const val FILE_INITIALS = "saved_initials.png"

    private fun storeDir(context: Context): File =
        File(context.filesDir, DIR_NAME).apply { mkdirs() }

    private fun targetFile(context: Context, isInitials: Boolean): File =
        File(storeDir(context), if (isInitials) FILE_INITIALS else FILE_SIGNATURE)

    fun getReusableSignatureFile(context: Context, isInitials: Boolean): File? {
        val file = targetFile(context, isInitials)
        return file.takeIf { it.exists() && it.length() > 0L }
    }

    fun saveReusableSignature(context: Context, bitmap: Bitmap, isInitials: Boolean): File {
        val dest = targetFile(context, isInitials)
        val tmp = File(dest.parentFile, "${dest.name}.tmp")
        FileOutputStream(tmp).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
            fos.flush()
        }
        if (dest.exists()) dest.delete()
        if (!tmp.renameTo(dest)) {
            tmp.copyTo(dest, overwrite = true)
            tmp.delete()
        }
        return dest
    }

    fun createStampCopy(context: Context, sourceFile: File, isInitials: Boolean): File {
        val cacheDir = File(PdfEngineCore.tempWorkDir(context), "editor_img_cache").apply { mkdirs() }
        val prefix = if (isInitials) "initials_stamp" else "sig_stamp"
        val copy = File(cacheDir, "${prefix}_${System.nanoTime()}.png")
        sourceFile.copyTo(copy, overwrite = true)
        return copy
    }

    fun deleteReusableSignature(context: Context, isInitials: Boolean): Boolean {
        val file = targetFile(context, isInitials)
        return if (file.exists()) file.delete() else false
    }
}
