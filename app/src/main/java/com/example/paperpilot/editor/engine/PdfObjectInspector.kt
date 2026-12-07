package com.example.paperpilot.editor.engine

import android.content.Context
import android.graphics.Bitmap
import com.example.paperpilot.editor.model.EditableImageObject
import com.example.paperpilot.editor.model.EditableTextBlock
import com.example.paperpilot.editor.model.ImageOrigin
import com.example.paperpilot.editor.model.PageInspectionResult
import com.example.paperpilot.editor.model.TextBlockOrigin
import com.example.paperpilot.engine.PdfEditorAndAnnotator
import com.example.paperpilot.engine.PdfEngineCore
import com.tom_roush.pdfbox.contentstream.PDFStreamEngine
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.contentstream.operator.state.Concatenate
import com.tom_roush.pdfbox.contentstream.operator.state.Restore
import com.tom_roush.pdfbox.contentstream.operator.state.Save
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.graphics.form.PDFormXObject
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Inspects a real PDF page using PDFBox-Android to extract:
 * 1. Native selectable text blocks with exact geometry, font family, size, bold/italic.
 * 2. Independent embedded image XObjects with exact CTM-transformed bounding boxes & COSNames.
 * 3. Scanned-page detection (low native text + large covering image).
 */
object PdfObjectInspector {

    suspend fun inspectPage(
        context: Context,
        file: File,
        pageIndex: Int,
        password: String = ""
    ): Result<PageInspectionResult> = withContext(Dispatchers.IO) {
        PdfEngineCore.ensureInitialized(context)
        try {
            PDDocument.load(file, password).use { doc ->
                if (doc.numberOfPages == 0) {
                    return@withContext Result.failure(IllegalStateException("PDF contains 0 pages."))
                }
                val safeIndex = pageIndex.coerceIn(0, doc.numberOfPages - 1)
                val page = doc.getPage(safeIndex)
                val box = page.cropBox ?: page.mediaBox
                val pageW = box.width.coerceAtLeast(1f)
                val pageH = box.height.coerceAtLeast(1f)

                val textBlocks = extractTextBlocks(doc, safeIndex, pageW, pageH)
                val images = extractImageObjects(context, page, safeIndex, box.lowerLeftX, box.lowerLeftY, pageW, pageH)
                val linksCount = page.annotations.count { it is PDAnnotationLink }
                val nativeCharCount = textBlocks.sumOf { it.text.replace(" ", "").length }
                val hasLargeImage = images.any { it.width * it.height >= 0.30f }
                val isScanned = nativeCharCount < 12 && hasLargeImage

                Result.success(
                    PageInspectionResult(
                        pageIndex = safeIndex,
                        pageWidthPt = pageW,
                        pageHeightPt = pageH,
                        textBlocks = textBlocks,
                        imageObjects = images,
                        isScannedPage = isScanned,
                        nativeCharCount = nativeCharCount,
                        linksCount = linksCount
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private data class RawTextSpan(
        val text: String,
        val minX: Float,
        val minY: Float,
        val maxX: Float,
        val maxY: Float,
        val fontSizePt: Float,
        val fontName: String
    )

    private fun extractTextBlocks(
        doc: PDDocument,
        pageIndex: Int,
        pageW: Float,
        pageH: Float
    ): List<EditableTextBlock> {
        val spans = mutableListOf<RawTextSpan>()
        val stripper = object : PDFTextStripper() {
            override fun writeString(text: String, textPositions: MutableList<TextPosition>) {
                val trimmed = text.trim()
                if (trimmed.isEmpty() || textPositions.isEmpty()) return
                var minX = Float.MAX_VALUE
                var maxX = Float.MIN_VALUE
                var minY = Float.MAX_VALUE
                var maxY = Float.MIN_VALUE
                var fontSizeSum = 0f
                var firstFont = ""

                for (tp in textPositions) {
                    val x0 = tp.xDirAdj
                    val w = tp.widthDirAdj.coerceAtLeast(1f)
                    val h = tp.heightDir.coerceAtLeast(tp.fontSizeInPt.coerceAtLeast(6f))
                    val baselineY = tp.yDirAdj
                    val topY = (baselineY - h).coerceAtLeast(0f)
                    val botY = (baselineY + h * 0.22f).coerceAtMost(pageH)
                    minX = min(minX, x0)
                    maxX = max(maxX, x0 + w)
                    minY = min(minY, topY)
                    maxY = max(maxY, botY)
                    fontSizeSum += tp.fontSizeInPt.takeIf { it > 1f } ?: tp.fontSize.coerceIn(6f, 72f)
                    if (firstFont.isEmpty()) {
                        firstFont = tp.font?.name.orEmpty()
                    }
                }
                if (minX < maxX && minY < maxY) {
                    spans.add(
                        RawTextSpan(
                            text = trimmed,
                            minX = minX,
                            minY = minY,
                            maxX = maxX,
                            maxY = maxY,
                            fontSizePt = (fontSizeSum / textPositions.size).coerceIn(7f, 64f),
                            fontName = firstFont
                        )
                    )
                }
            }
        }
        stripper.sortByPosition = true
        stripper.startPage = pageIndex + 1
        stripper.endPage = pageIndex + 1
        runCatching { stripper.getText(doc) }

        if (spans.isEmpty()) return emptyList()

        // Group adjacent lines with similar left margin, font size, and close vertical gap into clean editable blocks
        val sorted = spans.sortedWith(compareBy<RawTextSpan> { it.minY }.thenBy { it.minX })
        val merged = mutableListOf<MutableList<RawTextSpan>>()
        for (span in sorted) {
            val prevGroup = merged.lastOrNull()
            val prev = prevGroup?.lastOrNull()
            val sameLine = prev != null && abs(span.minY - prev.minY) <= max(span.fontSizePt, prev.fontSizePt) * 0.55f &&
                span.minX >= prev.maxX - 8f && (span.minX - prev.maxX) <= pageW * 0.08f
            val nextParagraphLine = prev != null &&
                abs(span.fontSizePt - prev.fontSizePt) <= 2.2f &&
                abs(span.minX - prevGroup.first().minX) <= pageW * 0.06f &&
                (span.minY - prev.maxY) in -4f..(span.fontSizePt * 1.15f)

            if (prevGroup != null && (sameLine || nextParagraphLine)) {
                prevGroup.add(span)
            } else {
                merged.add(mutableListOf(span))
            }
        }

        return merged.mapIndexed { idx, group ->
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

            val combinedText = lines.joinToString("\n")
            val minX = group.minOf { it.minX }
            val maxX = group.maxOf { it.maxX }
            val minY = group.minOf { it.minY }
            val maxY = group.maxOf { it.maxY }
            val avgFontSize = group.map { it.fontSizePt }.average().toFloat().coerceIn(8f, 56f)
            val fName = group.first().fontName
            val fontChoice = detectFontChoice(fName)
            val isBold = fName.contains("Bold", ignoreCase = true) || fName.contains("Black", ignoreCase = true)
            val isItalic = fName.contains("Italic", ignoreCase = true) || fName.contains("Oblique", ignoreCase = true)

            val nx = (minX / pageW).coerceIn(0.01f, 0.94f)
            val ny = (minY / pageH).coerceIn(0.01f, 0.95f)
            val nw = ((maxX - minX) / pageW).coerceIn(0.08f, (1f - nx).coerceAtLeast(0.08f))
            val nh = ((maxY - minY) / pageH).coerceIn(0.025f, (1f - ny).coerceAtLeast(0.025f))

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
                bold = isBold,
                italic = isItalic
            )
        }
    }

    private fun extractImageObjects(
        context: Context,
        page: PDPage,
        pageIndex: Int,
        llx: Float,
        lly: Float,
        pageW: Float,
        pageH: Float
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
                    val xobj = runCatching { resources?.getXObject(cosName) }.getOrNull()
                    if (xobj is PDImageXObject) {
                        val ctm = graphicsState.currentTransformationMatrix
                        // Unit square [0,0]..[1,1] transformed through CTM gives exact image bounds in PDF space
                        val x0 = ctm.translateX
                        val y0 = ctm.translateY
                        val x1 = x0 + ctm.scaleX
                        val y1 = y0 + ctm.shearY
                        val x2 = x0 + ctm.shearX
                        val y2 = y0 + ctm.scaleY
                        val x3 = x0 + ctm.scaleX + ctm.shearX
                        val y3 = y0 + ctm.shearY + ctm.scaleY

                        val minX = minOf(x0, x1, x2, x3)
                        val maxX = maxOf(x0, x1, x2, x3)
                        val minY = minOf(y0, y1, y2, y3)
                        val maxY = maxOf(y0, y1, y2, y3)

                        val normX = ((minX - llx) / pageW).coerceIn(0f, 0.96f)
                        val normY = (1f - (maxY - lly) / pageH).coerceIn(0f, 0.96f)
                        val normW = ((maxX - minX) / pageW).coerceIn(0.03f, 1f - normX)
                        val normH = ((maxY - minY) / pageH).coerceIn(0.03f, 1f - normY)

                        val aspect = (normW * pageW) / (normH * pageH).coerceAtLeast(1f)
                        val cachedPath = runCatching {
                            val bmp = xobj.image
                            if (bmp != null) {
                                val out = File(cacheDir, "p${pageIndex}_${cosName.name}_${counter}.png")
                                FileOutputStream(out).use { fos ->
                                    bmp.compress(Bitmap.CompressFormat.PNG, 95, fos)
                                }
                                bmp.recycle()
                                out.absolutePath
                            } else null
                        }.getOrNull()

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
                                aspectRatio = aspect.coerceIn(0.15f, 8f),
                                replacementImagePath = cachedPath
                            )
                        )
                        counter++
                    } else if (xobj is PDFormXObject) {
                        runCatching { showForm(xobj) }
                    }
                    return
                }
                super.processOperator(operator, operands)
            }
        }

        runCatching { engine.processPage(page) }
        return results
    }

    private fun detectFontChoice(fontName: String): PdfEditorAndAnnotator.FontChoice = when {
        fontName.contains("Courier", ignoreCase = true) || fontName.contains("Mono", ignoreCase = true) ->
            PdfEditorAndAnnotator.FontChoice.COURIER
        fontName.contains("Times", ignoreCase = true) || fontName.contains("Serif", ignoreCase = true) ||
            fontName.contains("Georgia", ignoreCase = true) || fontName.contains("Cardo", ignoreCase = true) ->
            PdfEditorAndAnnotator.FontChoice.TIMES
        else -> PdfEditorAndAnnotator.FontChoice.HELVETICA
    }
}
