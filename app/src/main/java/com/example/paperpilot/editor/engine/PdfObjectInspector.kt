package com.example.paperpilot.editor.engine

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import com.example.paperpilot.editor.model.EditableImageObject
import com.example.paperpilot.editor.model.EditableTextBlock
import com.example.paperpilot.editor.model.EditorTextAlignment
import com.example.paperpilot.editor.model.ImageOrigin
import com.example.paperpilot.editor.model.PageInspectionResult
import com.example.paperpilot.editor.model.TextBlockOrigin
import com.example.paperpilot.engine.PdfEditorAndAnnotator
import com.example.paperpilot.engine.PdfEngineCore
import com.tom_roush.pdfbox.contentstream.PDFStreamEngine
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.contentstream.operator.color.SetNonStrokingColor
import com.tom_roush.pdfbox.contentstream.operator.color.SetNonStrokingColorN
import com.tom_roush.pdfbox.contentstream.operator.color.SetNonStrokingColorSpace
import com.tom_roush.pdfbox.contentstream.operator.color.SetNonStrokingDeviceCMYKColor
import com.tom_roush.pdfbox.contentstream.operator.color.SetNonStrokingDeviceGrayColor
import com.tom_roush.pdfbox.contentstream.operator.color.SetNonStrokingDeviceRGBColor
import com.tom_roush.pdfbox.contentstream.operator.state.Concatenate
import com.tom_roush.pdfbox.contentstream.operator.state.Restore
import com.tom_roush.pdfbox.contentstream.operator.state.Save
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.IdentityHashMap
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Inspects a real PDF page using PDFBox-Android to extract:
 * 1. Native selectable text blocks with exact geometry, font family, size, bold/italic.
 * 2. Independent embedded image XObjects with exact CTM-transformed bounding boxes & COSNames.
 * 3. Scanned-page detection (low native text + large covering image).
 *
 * Handles rotated pages (0/90/180/270), non-zero CropBox origins, subset/unusual fonts,
 * scanned pages, and encrypted documents without crashing.
 */
object PdfObjectInspector {

    private const val TAG = "PdfObjectInspector"

    suspend fun inspectPage(
        context: Context,
        file: File,
        pageIndex: Int,
        password: String = ""
    ): Result<PageInspectionResult> = withContext(Dispatchers.IO) {
        PdfEngineCore.ensureInitialized(context)
        if (!file.exists() || !file.canRead() || file.length() == 0L) {
            return@withContext Result.failure(IllegalStateException("PDF file is missing or unreadable."))
        }
        Log.d(TAG, "inspectPage start: file=${file.name}, pageIndex=$pageIndex, sizeBytes=${file.length()}")
        try {
            PDDocument.load(file, password).use { doc ->
                if (doc.numberOfPages == 0) {
                    Log.w(TAG, "inspectPage: PDF ${file.name} has 0 pages")
                    return@withContext Result.failure(IllegalStateException("PDF contains 0 pages."))
                }
                val safeIndex = pageIndex.coerceIn(0, doc.numberOfPages - 1)
                val page = doc.getPage(safeIndex)
                val box = page.cropBox ?: page.mediaBox ?: PDRectangle.A4
                val rawW = box.width.takeIf { it.isFinite() && it > 1f } ?: PDRectangle.A4.width
                val rawH = box.height.takeIf { it.isFinite() && it > 1f } ?: PDRectangle.A4.height
                val rotation = normalizeRotation(page.rotation)
                val visualW = (if (rotation == 90 || rotation == 270) rawH else rawW).coerceAtLeast(36f)
                val visualH = (if (rotation == 90 || rotation == 270) rawW else rawH).coerceAtLeast(36f)

                val textBlocks = extractTextBlocks(
                    doc = doc,
                    page = page,
                    pageIndex = safeIndex,
                    box = box,
                    rotation = rotation,
                    visualW = visualW,
                    visualH = visualH
                )
                val images = extractImageObjects(
                    context = context,
                    page = page,
                    pageIndex = safeIndex,
                    llx = box.lowerLeftX.takeIf { it.isFinite() } ?: 0f,
                    lly = box.lowerLeftY.takeIf { it.isFinite() } ?: 0f,
                    rawW = rawW,
                    rawH = rawH,
                    rotation = rotation,
                    visualW = visualW,
                    visualH = visualH
                )
                val linksCount = try {
                    page.annotations.count { it is PDAnnotationLink }
                } catch (e: Exception) {
                    Log.w(TAG, "Unable to inspect annotations on page $safeIndex: ${e.message}")
                    0
                }
                val nativeCharCount = textBlocks.sumOf { it.text.replace(" ", "").length }
                val hasLargeImage = images.any { it.width * it.height >= 0.30f }
                val isScanned = nativeCharCount < 12 && hasLargeImage

                Log.d(
                    TAG,
                    "inspectPage complete: file=${file.name}, page=$safeIndex, rot=$rotation, " +
                        "visual=${visualW}x${visualH}, textBlocks=${textBlocks.size}, images=${images.size}, " +
                        "chars=$nativeCharCount, isScanned=$isScanned"
                )
                Result.success(
                    PageInspectionResult(
                        pageIndex = safeIndex,
                        pageWidthPt = visualW,
                        pageHeightPt = visualH,
                        textBlocks = textBlocks,
                        imageObjects = images,
                        isScannedPage = isScanned,
                        nativeCharCount = nativeCharCount,
                        linksCount = linksCount
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: InvalidPasswordException) {
            Log.w(TAG, "Encrypted PDF requires password for inspection: ${file.name}")
            Result.failure(IllegalStateException("This PDF is password-protected. Unlock it before editing text.", e))
        } catch (e: Exception) {
            Log.e(TAG, "Failed to inspect PDF page $pageIndex of ${file.name}", e)
            Result.failure(e)
        } catch (e: OutOfMemoryError) {
            Log.e(TAG, "Out of memory while inspecting PDF page $pageIndex of ${file.name}", e)
            Result.failure(IllegalStateException("This PDF page is too large to inspect on device memory.", e))
        }
    }

    internal fun normalizeRotation(rotation: Int): Int {
        val mod = ((rotation % 360) + 360) % 360
        return when (mod) {
            90, 180, 270 -> mod
            else -> 0
        }
    }

    /**
     * Converts an unrotated PDF user-space point (relative to cropBox origin: ux in [0..rawW], uy in [0..rawH] bottom-up)
     * into visual normalized top-left coordinates (nx in [0..1], ny in [0..1]) matching Android PdfRenderer.
     */
    internal fun pdfPointToVisualNorm(
        ux: Float,
        uy: Float,
        rawW: Float,
        rawH: Float,
        rotation: Int
    ): Pair<Float, Float> {
        val safeW = rawW.coerceAtLeast(1f)
        val safeH = rawH.coerceAtLeast(1f)
        val rx = (ux / safeW).takeIf { it.isFinite() } ?: 0f
        val ry = (uy / safeH).takeIf { it.isFinite() } ?: 0f
        // Base (rotation 0): top-left is (0, 1) in PDF bottom-up -> nx = rx, ny = 1 - ry
        return when (normalizeRotation(rotation)) {
            90 -> Pair(ry, rx)
            180 -> Pair(1f - rx, ry)
            270 -> Pair(1f - ry, 1f - rx)
            else -> Pair(rx, 1f - ry)
        }
    }

    private data class RawTextSpan(
        val text: String,
        val minX: Float,
        val minY: Float,
        val maxX: Float,
        val maxY: Float,
        val fontSizePt: Float,
        val fontName: String,
        val colorArgb: Int = 0xFF111827.toInt()
    )

    private fun extractTextBlocks(
        doc: PDDocument,
        page: PDPage,
        pageIndex: Int,
        box: PDRectangle,
        rotation: Int,
        visualW: Float,
        visualH: Float
    ): List<EditableTextBlock> {
        val spans = mutableListOf<RawTextSpan>()
        val colorByPosition = IdentityHashMap<TextPosition, Int>()
        val mediaBox = page.mediaBox ?: box
        val cropOffsetX = ((box.lowerLeftX - mediaBox.lowerLeftX).takeIf { it.isFinite() } ?: 0f)
        val cropOffsetYTop = ((mediaBox.upperRightY - box.upperRightY).takeIf { it.isFinite() } ?: 0f)
        val rawW = box.width.takeIf { it.isFinite() && it > 1f } ?: visualW
        val rawH = box.height.takeIf { it.isFinite() && it > 1f } ?: visualH

        val stripper = object : PDFTextStripper() {
            init {
                addOperator(SetNonStrokingColorSpace())
                addOperator(SetNonStrokingColor())
                addOperator(SetNonStrokingColorN())
                addOperator(SetNonStrokingDeviceGrayColor())
                addOperator(SetNonStrokingDeviceRGBColor())
                addOperator(SetNonStrokingDeviceCMYKColor())
            }

            override fun processTextPosition(text: TextPosition?) {
                if (text != null) {
                    val rgb = runCatching { graphicsState?.nonStrokingColor?.toRGB() }.getOrNull()
                    if (rgb != null) {
                        colorByPosition[text] = (0xFF shl 24) or (rgb and 0x00FFFFFF)
                    }
                }
                super.processTextPosition(text)
            }

            override fun writeString(text: String?, textPositions: MutableList<TextPosition>?) {
                val safeText = text?.trim().orEmpty()
                if (safeText.isEmpty() || textPositions.isNullOrEmpty()) return
                var minX = Float.MAX_VALUE
                var maxX = -Float.MAX_VALUE
                var minY = Float.MAX_VALUE
                var maxY = -Float.MAX_VALUE
                var fontSizeSum = 0f
                var validCount = 0
                var firstFont = ""
                var firstColorArgb: Int? = null

                val maxH = visualH.coerceAtLeast(4f)
                for (tp in textPositions) {
                    if (tp == null) continue
                    try {
                        val rawX0 = tp.xDirAdj
                        val rawBaselineY = tp.yDirAdj
                        if (!rawX0.isFinite() || !rawBaselineY.isFinite()) continue

                        // Adjust for non-zero cropBox origin on unrotated pages when TextPosition reports mediaBox-relative coords
                        val x0 = if (rotation == 0 && cropOffsetX != 0f && rawX0 >= box.lowerLeftX - 4f && rawX0 <= box.upperRightX + 4f) {
                            rawX0 - box.lowerLeftX
                        } else if (rotation == 0 && box.lowerLeftX != 0f && mediaBox.lowerLeftX == box.lowerLeftX && rawX0 >= box.lowerLeftX - 4f) {
                            rawX0 - box.lowerLeftX
                        } else {
                            rawX0
                        }
                        val baselineY = if (rotation == 0 && cropOffsetYTop > 0f && rawBaselineY >= cropOffsetYTop) {
                            rawBaselineY - cropOffsetYTop
                        } else {
                            rawBaselineY
                        }

                        val w = tp.widthDirAdj.takeIf { it.isFinite() && it > 0f }?.coerceAtLeast(1f) ?: 4f
                        val ptSize = tp.fontSizeInPt.takeIf { it.isFinite() && it > 1f }
                            ?: tp.fontSize.takeIf { it.isFinite() && it > 1f }
                            ?: 12f
                        val safeFontPt = ptSize.coerceIn(6f, 72f)
                        val h = tp.heightDir.takeIf { it.isFinite() && it > 0.5f }
                            ?.coerceIn(4f, maxH)
                            ?: safeFontPt.coerceAtMost(maxH)

                        val topY = (baselineY - h).coerceIn(0f, visualH)
                        val botY = (baselineY + h * 0.22f).coerceIn(topY + 1f, visualH.coerceAtLeast(topY + 1f))
                        val clampedX0 = x0.coerceIn(0f, visualW)
                        val clampedX1 = (clampedX0 + w).coerceIn(clampedX0 + 1f, visualW.coerceAtLeast(clampedX0 + 1f))

                        minX = min(minX, clampedX0)
                        maxX = max(maxX, clampedX1)
                        minY = min(minY, topY)
                        maxY = max(maxY, botY)
                        fontSizeSum += safeFontPt
                        validCount++

                        if (firstFont.isEmpty()) {
                            firstFont = try {
                                tp.font?.name.orEmpty()
                            } catch (e: Exception) {
                                Log.w(TAG, "Unusual font metadata on page $pageIndex: ${e.message}")
                                ""
                            }
                        }
                        if (firstColorArgb == null) {
                            firstColorArgb = colorByPosition[tp]
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "Skipping malformed TextPosition on page $pageIndex: ${e.message}")
                    }
                }
                if (validCount > 0 && minX.isFinite() && maxX.isFinite() && minY.isFinite() && maxY.isFinite() &&
                    minX < maxX && minY < maxY
                ) {
                    val avgPt = (fontSizeSum / validCount).takeIf { it.isFinite() }?.coerceIn(7f, 64f) ?: 12f
                    spans.add(
                        RawTextSpan(
                            text = safeText,
                            minX = minX,
                            minY = minY,
                            maxX = maxX,
                            maxY = maxY,
                            fontSizePt = avgPt,
                            fontName = firstFont,
                            colorArgb = firstColorArgb ?: 0xFF111827.toInt()
                        )
                    )
                }
            }
        }
        stripper.sortByPosition = true
        stripper.startPage = pageIndex + 1
        stripper.endPage = pageIndex + 1
        try {
            stripper.getText(doc)
        } catch (e: Exception) {
            Log.w(TAG, "PDFTextStripper encountered malformed text stream on page $pageIndex: ${e.message}")
            if (spans.isEmpty()) return emptyList()
        }

        if (spans.isEmpty()) return emptyList()

        // Group adjacent lines with similar left margin, font size, and close vertical gap into clean editable blocks
        val sorted = spans.sortedWith(compareBy<RawTextSpan> { it.minY }.thenBy { it.minX })
        val merged = mutableListOf<MutableList<RawTextSpan>>()
        for (span in sorted) {
            val prevGroup = merged.lastOrNull()
            val prev = prevGroup?.lastOrNull()
            val sameLine = prev != null && abs(span.minY - prev.minY) <= max(span.fontSizePt, prev.fontSizePt) * 0.55f &&
                span.minX >= prev.maxX - 8f && (span.minX - prev.maxX) <= visualW * 0.08f
            val nextParagraphLine = prev != null &&
                abs(span.fontSizePt - prev.fontSizePt) <= 2.2f &&
                abs(span.minX - prevGroup.first().minX) <= visualW * 0.06f &&
                (span.minY - prev.maxY) in -4f..(span.fontSizePt * 1.15f)

            if (prevGroup != null && (sameLine || nextParagraphLine)) {
                prevGroup.add(span)
            } else {
                merged.add(mutableListOf(span))
            }
        }

        return merged.mapIndexedNotNull { idx, group ->
            val lines = mutableListOf<String>()
            var currentLine = StringBuilder()
            var lastY = group.first().minY
            var lastSize = group.first().fontSizePt
            group.forEachIndexed { sIdx, sp ->
                if (sIdx == 0) {
                    currentLine.append(sp.text)
                } else if (abs(sp.minY - lastY) <= max(sp.fontSizePt, lastSize) * 0.55f) {
                    currentLine.append(' ').append(sp.text)
                } else {
                    lines.add(currentLine.toString().trim())
                    currentLine = StringBuilder(sp.text)
                    lastY = sp.minY
                    lastSize = sp.fontSizePt
                }
            }
            if (currentLine.isNotEmpty()) lines.add(currentLine.toString().trim())

            val combinedText = lines.joinToString("\n").trim()
            if (combinedText.isEmpty()) return@mapIndexedNotNull null

            val minX = group.minOf { it.minX }
            val maxX = group.maxOf { it.maxX }
            val minY = group.minOf { it.minY }
            val maxY = group.maxOf { it.maxY }
            val avgFontSize = group.map { it.fontSizePt }.average().toFloat()
                .takeIf { it.isFinite() }?.coerceIn(8f, 56f) ?: 12f
            val fName = stripSubsetPrefix(group.first().fontName)
            val fontChoice = detectFontChoice(fName)
            val isBold = fName.contains("Bold", ignoreCase = true) ||
                fName.contains("Black", ignoreCase = true) ||
                fName.contains("Heavy", ignoreCase = true)
            val isItalic = fName.contains("Italic", ignoreCase = true) ||
                fName.contains("Oblique", ignoreCase = true)

            val nx = (minX / visualW).takeIf { it.isFinite() }?.coerceIn(0.01f, 0.94f) ?: 0.05f
            val ny = (minY / visualH).takeIf { it.isFinite() }?.coerceIn(0.01f, 0.95f) ?: 0.05f
            val maxAvailW = (1f - nx).coerceAtLeast(0.08f)
            val maxAvailH = (1f - ny).coerceAtLeast(0.025f)
            val nw = ((maxX - minX) / visualW).takeIf { it.isFinite() }?.coerceIn(0.08f, maxAvailW) ?: 0.25f
            val nh = ((maxY - minY) / visualH).takeIf { it.isFinite() }?.coerceIn(0.025f, maxAvailH) ?: 0.04f

            val centerNorm = nx + nw / 2f
            val rightMarginNorm = 1f - (nx + nw)
            val inferredAlignment = when {
                abs(centerNorm - 0.5f) <= 0.045f && nx >= 0.12f && rightMarginNorm >= 0.12f -> EditorTextAlignment.CENTER
                nx >= 0.45f && rightMarginNorm <= 0.14f -> EditorTextAlignment.RIGHT
                else -> EditorTextAlignment.LEFT
            }

            EditableTextBlock(
                id = "native_p${pageIndex}_t$idx",
                pageIndex = pageIndex,
                originalText = combinedText,
                text = combinedText,
                origin = TextBlockOrigin.NATIVE_PDF,
                x = nx,
                y = ny,
                width = nw,
                height = nh,
                fontChoice = fontChoice,
                fontSize = avgFontSize,
                colorArgb = group.first().colorArgb,
                bold = isBold,
                italic = isItalic,
                alignment = inferredAlignment
            )
        }
    }

    private fun extractImageObjects(
        context: Context,
        page: PDPage,
        pageIndex: Int,
        llx: Float,
        lly: Float,
        rawW: Float,
        rawH: Float,
        rotation: Int,
        visualW: Float,
        visualH: Float
    ): List<EditableImageObject> {
        val results = mutableListOf<EditableImageObject>()
        val cacheDir = File(PdfEngineCore.tempWorkDir(context), "editor_img_cache").apply { mkdirs() }
        var counter = 0

        val engine = object : PDFStreamEngine() {
            init {
                addOperator(Concatenate())
                addOperator(Save())
                addOperator(Restore())
            }

            override fun processOperator(operator: Operator, operands: MutableList<COSBase>) {
                if (operator.name == "Do" && operands.isNotEmpty() && operands[0] is COSName) {
                    val cosName = operands[0] as COSName
                    val xobj = try {
                        resources?.getXObject(cosName)
                    } catch (e: Exception) {
                        Log.w(TAG, "Skipping unreadable XObject ${cosName.name} on page $pageIndex: ${e.message}")
                        null
                    }
                    if (xobj is PDImageXObject) {
                        val ctm = graphicsState.currentTransformationMatrix
                        // Unit square [0,0]..[1,1] transformed through CTM gives exact image bounds in PDF space
                        val corners = listOf(
                            ctm.translateX to ctm.translateY,
                            (ctm.translateX + ctm.scaleX) to (ctm.translateY + ctm.shearY),
                            (ctm.translateX + ctm.shearX) to (ctm.translateY + ctm.scaleY),
                            (ctm.translateX + ctm.scaleX + ctm.shearX) to (ctm.translateY + ctm.shearY + ctm.scaleY)
                        )
                        if (corners.any { !it.first.isFinite() || !it.second.isFinite() }) {
                            return
                        }
                        val visualCorners = corners.map { (cx, cy) ->
                            pdfPointToVisualNorm(cx - llx, cy - lly, rawW, rawH, rotation)
                        }
                        val minNx = visualCorners.minOf { it.first }
                        val maxNx = visualCorners.maxOf { it.first }
                        val minNy = visualCorners.minOf { it.second }
                        val maxNy = visualCorners.maxOf { it.second }

                        val normX = minNx.coerceIn(0f, 0.96f)
                        val normY = minNy.coerceIn(0f, 0.96f)
                        val normW = (maxNx - minNx).coerceIn(0.03f, (1f - normX).coerceAtLeast(0.03f))
                        val normH = (maxNy - minNy).coerceIn(0.03f, (1f - normY).coerceAtLeast(0.03f))

                        val aspect = ((normW * visualW) / (normH * visualH).coerceAtLeast(1f))
                            .takeIf { it.isFinite() }?.coerceIn(0.15f, 8f) ?: 1f
                        val safeCosFileName = cosName.name.replace(Regex("[^A-Za-z0-9_.-]"), "_").ifBlank { "img" }
                        val cachedPath = try {
                            val bmp = xobj.image
                            if (bmp != null) {
                                try {
                                    val out = File(cacheDir, "p${pageIndex}_${safeCosFileName}_${counter}.png")
                                    FileOutputStream(out).use { fos ->
                                        bmp.compress(Bitmap.CompressFormat.PNG, 95, fos)
                                    }
                                    out.absolutePath
                                } finally {
                                    bmp.recycle()
                                }
                            } else null
                        } catch (e: Exception) {
                            Log.w(TAG, "Unable to decode embedded image ${cosName.name}: ${e.message}")
                            null
                        } catch (e: OutOfMemoryError) {
                            Log.w(TAG, "OOM decoding embedded image ${cosName.name}; using metadata box only")
                            null
                        }

                        results.add(
                            EditableImageObject(
                                id = "native_p${pageIndex}_img_${cosName.name}_$counter",
                                pageIndex = pageIndex,
                                xObjectName = cosName.name,
                                origin = ImageOrigin.NATIVE_PDF,
                                x = normX,
                                y = normY,
                                width = normW,
                                height = normH,
                                aspectRatio = aspect,
                                replacementImagePath = cachedPath
                            )
                        )
                        counter++
                    } else if (xobj is PDFormXObject) {
                        try {
                            showForm(xobj)
                        } catch (e: Exception) {
                            Log.w(TAG, "Unable to traverse nested form XObject ${cosName.name}: ${e.message}")
                        }
                    }
                    return
                }
                super.processOperator(operator, operands)
            }
        }

        try {
            engine.processPage(page)
        } catch (e: Exception) {
            Log.w(TAG, "Image stream inspection stopped early on page $pageIndex: ${e.message}")
        }
        return results
    }

    private fun stripSubsetPrefix(fontName: String): String {
        val plusIdx = fontName.indexOf('+')
        return if (plusIdx in 1..8) fontName.substring(plusIdx + 1) else fontName
    }

    private fun detectFontChoice(fontName: String): PdfEditorAndAnnotator.FontChoice = when {
        fontName.contains("Courier", ignoreCase = true) ||
            fontName.contains("Mono", ignoreCase = true) ||
            fontName.contains("Consolas", ignoreCase = true) ->
            PdfEditorAndAnnotator.FontChoice.COURIER
        fontName.contains("Times", ignoreCase = true) ||
            fontName.contains("Serif", ignoreCase = true) ||
            fontName.contains("Georgia", ignoreCase = true) ||
            fontName.contains("Garamond", ignoreCase = true) ||
            fontName.contains("Cardo", ignoreCase = true) ->
            PdfEditorAndAnnotator.FontChoice.TIMES
        else -> PdfEditorAndAnnotator.FontChoice.HELVETICA
    }
}
