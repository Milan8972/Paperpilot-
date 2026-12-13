package com.example.paperpilot.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.util.Log
import com.example.paperpilot.domain.model.AnnotationTool
import com.example.paperpilot.domain.model.ProcessingOutcome
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSString
import com.tom_roush.pdfbox.pdfparser.PDFStreamParser
import com.tom_roush.pdfbox.pdfwriter.ContentStreamWriter
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionURI
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationText
import com.tom_roush.pdfbox.util.Matrix as PdfMatrix
import java.io.File

/**
 * Modules 02 (PDF Editor), 08 (Annotation), and 11 (Page Design).
 * All edits write directly into PDF content streams and annotation dictionaries via PdfBox.
 */
object PdfEditorAndAnnotator {

    enum class FontChoice(val label: String) {
        HELVETICA("Sans (Helvetica)"),
        TIMES("Serif (Times)"),
        COURIER("Mono (Courier)")
    }

    private fun resolveFont(choice: FontChoice, bold: Boolean, italic: Boolean): PDType1Font =
        when (choice) {
            FontChoice.HELVETICA -> when {
                bold && italic -> PDType1Font.HELVETICA_BOLD_OBLIQUE
                bold -> PDType1Font.HELVETICA_BOLD
                italic -> PDType1Font.HELVETICA_OBLIQUE
                else -> PDType1Font.HELVETICA
            }
            FontChoice.TIMES -> when {
                bold && italic -> PDType1Font.TIMES_BOLD_ITALIC
                bold -> PDType1Font.TIMES_BOLD
                italic -> PDType1Font.TIMES_ITALIC
                else -> PDType1Font.TIMES_ROMAN
            }
            FontChoice.COURIER -> when {
                bold && italic -> PDType1Font.COURIER_BOLD_OBLIQUE
                bold -> PDType1Font.COURIER_BOLD
                italic -> PDType1Font.COURIER_OBLIQUE
                else -> PDType1Font.COURIER
            }
        }

    private const val TAG = "PdfEditorAndAnnotator"

    fun sanitizeWinAnsi(text: String): String {
        val encoding = try {
            com.tom_roush.pdfbox.pdmodel.font.encoding.WinAnsiEncoding.INSTANCE
        } catch (e: Exception) {
            Log.w(TAG, "WinAnsiEncoding unavailable, falling back to printable ASCII: ${e.message}")
            null
        }
        val sb = StringBuilder(text.length)
        for (ch in text) {
            if (Character.isSurrogate(ch)) {
                sb.append(' ')
                continue
            }
            val mapped = when (ch) {
                '\u2018', '\u2019', '\u201A', '\u2032' -> '\''
                '\u201C', '\u201D', '\u201E', '\u2033' -> '"'
                '\u2013', '\u2014', '\u2212' -> '-'
                '\u2026' -> '.'
                '\u2022' -> '*'
                '\u00A0', '\t' -> ' '
                '\r', '\n' -> ' '
                else -> ch
            }
            val code = mapped.code
            val inWinAnsi = if (encoding != null && code in 32..255 && code != 0x00AD) {
                try {
                    encoding.contains(code)
                } catch (e: Exception) {
                    Log.w(TAG, "WinAnsi lookup failed for code=$code: ${e.message}")
                    false
                }
            } else {
                false
            }
            if (inWinAnsi || code in 32..126) {
                sb.append(mapped)
            } else {
                sb.append(' ')
            }
        }
        return sb.toString()
    }

    suspend fun addFormattedText(
        context: Context,
        source: File,
        pageIndex: Int,
        text: String,
        xFraction: Float,
        yFractionFromTop: Float,
        fontSize: Float = 14f,
        fontChoice: FontChoice = FontChoice.HELVETICA,
        bold: Boolean = false,
        italic: Boolean = false,
        underline: Boolean = false,
        colorRgb: Triple<Int, Int, Int> = Triple(23, 17, 63),
        hyperlinkUrl: String? = null
    ): ProcessingOutcome = PdfEngineCore.runSafePdfPipeline(
        context = context,
        operationName = "Add Text to PDF",
        sourceFile = source
    ) {
        val rawTrimmed = text.trim()
        if (rawTrimmed.isEmpty()) {
            return@runSafePdfPipeline ProcessingOutcome(false, "Add Text to PDF", message = "Enter non-empty text.")
        }
        val safeXFrac = xFraction.takeIf { it.isFinite() }?.coerceIn(0.05f, 0.85f) ?: 0.12f
        val safeYFrac = yFractionFromTop.takeIf { it.isFinite() }?.coerceIn(0.06f, 0.92f) ?: 0.16f
        val safeFontSize = fontSize.takeIf { it.isFinite() }?.coerceIn(7f, 64f) ?: 14f
        val lines = rawTrimmed.split("\n").map { sanitizeWinAnsi(it) }
        val clean = lines.joinToString(" ").trim()
        val outFile = PdfEngineCore.uniqueOutputFile(PdfEngineCore.documentsDir(context), "${source.nameWithoutExtension}_edited")
        Log.d(TAG, "addFormattedText: file=${source.name}, page=$pageIndex, lines=${lines.size}, font=$fontChoice, size=$safeFontSize")
        PDDocument.load(source).use { doc ->
            if (doc.numberOfPages == 0) {
                return@runSafePdfPipeline ProcessingOutcome(false, "Add Text to PDF", message = "PDF contains 0 pages.")
            }
            val page = doc.getPage(pageIndex.coerceIn(0, doc.numberOfPages - 1))
            val box = page.cropBox ?: page.mediaBox ?: PDRectangle.A4
            val boxW = box.width.takeIf { it.isFinite() && it > 1f } ?: PDRectangle.A4.width
            val boxH = box.height.takeIf { it.isFinite() && it > 1f } ?: PDRectangle.A4.height
            val llx = box.lowerLeftX.takeIf { it.isFinite() } ?: 0f
            val lly = box.lowerLeftY.takeIf { it.isFinite() } ?: 0f
            val font = resolveFont(fontChoice, bold, italic)
            val x = llx + (boxW * safeXFrac)
            val startY = lly + (boxH * (1f - safeYFrac))

            PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                cs.setNonStrokingColor(colorRgb.first.coerceIn(0, 255), colorRgb.second.coerceIn(0, 255), colorRgb.third.coerceIn(0, 255))
                cs.setStrokingColor(colorRgb.first.coerceIn(0, 255), colorRgb.second.coerceIn(0, 255), colorRgb.third.coerceIn(0, 255))
                var cursorY = startY
                lines.forEach { safeLine ->
                    cs.beginText()
                    cs.setFont(font, safeFontSize)
                    cs.newLineAtOffset(x, cursorY)
                    cs.showText(safeLine)
                    cs.endText()
                    if (underline && safeLine.isNotEmpty()) {
                        val width = (font.getStringWidth(safeLine) / 1000f) * safeFontSize
                        cs.setLineWidth(0.9f)
                        cs.moveTo(x, cursorY - 2f)
                        cs.lineTo(x + width, cursorY - 2f)
                        cs.stroke()
                    }
                    cursorY -= safeFontSize * 1.35f
                }
            }

            if (!hyperlinkUrl.isNullOrBlank()) {
                val safeUrl = if (hyperlinkUrl.startsWith("http://") || hyperlinkUrl.startsWith("https://")) {
                    hyperlinkUrl
                } else {
                    "https://$hyperlinkUrl"
                }
                val link = PDAnnotationLink().apply {
                    rectangle = PDRectangle(x, startY - fontSize, (fontSize * clean.length * 0.55f).coerceIn(60f, 340f), fontSize * 1.6f)
                    action = PDActionURI().apply { uri = safeUrl }
                }
                page.annotations.add(link)
            }

            doc.save(outFile)
        }
        PdfEngineCore.verifyOutputPdf(outFile)
        ProcessingOutcome(
            success = true,
            operationName = "Add Text to PDF",
            outputFile = outFile,
            inputBytes = source.length(),
            outputBytes = outFile.length(),
            message = "Committed formatted text directly into page ${pageIndex + 1} content stream.",
            verified = true
        )
    }

    /**
     * Real content-stream text replacement where standard PDF Tj/TJ text operators match.
     * Transparently reports limitations when subset fonts or scanned images prevent stream editing.
     */
    suspend fun findAndReplaceStreamText(
        context: Context,
        source: File,
        findText: String,
        replaceText: String
    ): ProcessingOutcome = PdfEngineCore.runSafePdfPipeline(
        context = context,
        operationName = "Find & Replace Text",
        sourceFile = source
    ) {
        if (findText.isBlank()) {
            return@runSafePdfPipeline ProcessingOutcome(false, "Find & Replace Text", message = "Search term cannot be empty.")
        }
        val outFile = PdfEngineCore.uniqueOutputFile(PdfEngineCore.documentsDir(context), "${source.nameWithoutExtension}_replaced_text")
        var replacements = 0
        PDDocument.load(source).use { doc ->
            for ((pageIdx, page) in doc.pages.withIndex()) {
                try {
                    val parser = PDFStreamParser(page)
                    parser.parse()
                    val tokens = parser.tokens
                    var modified = false
                    for (i in tokens.indices) {
                        val token = tokens[i]
                        if (token is Operator) {
                            if (token.name == "Tj" && i > 0 && tokens[i - 1] is COSString) {
                                val cosStr = tokens[i - 1] as COSString
                                val str = cosStr.string.orEmpty()
                                if (str.contains(findText, ignoreCase = false)) {
                                    val updated = str.replace(findText, sanitizeWinAnsi(replaceText))
                                    cosStr.setValue(updated.toByteArray(Charsets.ISO_8859_1))
                                    replacements++
                                    modified = true
                                }
                            } else if (token.name == "TJ" && i > 0 && tokens[i - 1] is COSArray) {
                                val arr = tokens[i - 1] as COSArray
                                for (j in 0 until arr.size()) {
                                    val elem = arr.getObject(j)
                                    if (elem is COSString) {
                                        val elemStr = elem.string.orEmpty()
                                        if (elemStr.contains(findText, ignoreCase = false)) {
                                            val updated = elemStr.replace(findText, sanitizeWinAnsi(replaceText))
                                            elem.setValue(updated.toByteArray(Charsets.ISO_8859_1))
                                            replacements++
                                            modified = true
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (modified) {
                        val newStream = PDStream(doc)
                        newStream.createOutputStream().use { out ->
                            ContentStreamWriter(out).writeTokens(tokens)
                        }
                        page.setContents(newStream)
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Skipping stream replacement on page $pageIdx due to parse error: ${e.message}")
                }
            }
            if (replacements > 0) {
                doc.save(outFile)
            }
        }
        if (replacements == 0) {
            return@runSafePdfPipeline ProcessingOutcome(
                success = false,
                operationName = "Find & Replace Text",
                message = "No directly editable PDF text operators matched '$findText'.",
                limitations = listOf(
                    "Scanned pages or PDFs using embedded subset/CID glyph encodings cannot be safely rewritten in-place via Tj/TJ operators.",
                    "Use OCR or Redact + Add Text for scanned or subset-encoded pages."
                )
            )
        }
        PdfEngineCore.verifyOutputPdf(outFile)
        ProcessingOutcome(
            success = true,
            operationName = "Find & Replace Text",
            outputFile = outFile,
            inputBytes = source.length(),
            outputBytes = outFile.length(),
            message = "Replaced $replacements content-stream text occurrence(s) in ${outFile.name}.",
            limitations = listOf("In-place replacement preserves surrounding operators; significantly longer replacement strings may require reflow."),
            verified = true
        )
    }

    suspend fun insertImage(
        context: Context,
        source: File,
        pageIndex: Int,
        bitmap: Bitmap,
        xFraction: Float,
        yFractionFromTop: Float,
        widthFraction: Float = 0.35f,
        rotationDegrees: Float = 0f
    ): ProcessingOutcome = PdfEngineCore.runSafePdfPipeline(
        context = context,
        operationName = "Insert Image",
        sourceFile = source
    ) {
        val outFile = PdfEngineCore.uniqueOutputFile(PdfEngineCore.documentsDir(context), "${source.nameWithoutExtension}_img")
        val finalBitmap = if (rotationDegrees != 0f) {
            val matrix = Matrix().apply { postRotate(rotationDegrees) }
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        } else bitmap

        PDDocument.load(source).use { doc ->
            val page = doc.getPage(pageIndex.coerceIn(0, doc.numberOfPages - 1))
            val box = page.mediaBox
            val pdImage = if (finalBitmap.hasAlpha()) {
                LosslessFactory.createFromImage(doc, finalBitmap)
            } else {
                JPEGFactory.createFromImage(doc, finalBitmap, 0.88f)
            }
            val drawW = (box.width * widthFraction.coerceIn(0.1f, 0.9f))
            val aspect = finalBitmap.height.toFloat() / finalBitmap.width.coerceAtLeast(1).toFloat()
            val drawH = (drawW * aspect).coerceAtMost(box.height * 0.85f)
            val x = (box.width * xFraction.coerceIn(0.02f, 0.9f)).coerceAtMost(box.width - drawW)
            val y = (box.height * (1f - yFractionFromTop.coerceIn(0.05f, 0.9f)) - drawH).coerceAtLeast(16f)

            PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                cs.drawImage(pdImage, x, y, drawW, drawH)
            }
            doc.save(outFile)
        }
        if (finalBitmap !== bitmap) finalBitmap.recycle()
        PdfEngineCore.verifyOutputPdf(outFile)
        ProcessingOutcome(
            success = true,
            operationName = "Insert Image",
            outputFile = outFile,
            inputBytes = source.length(),
            outputBytes = outFile.length(),
            message = "Embedded image into page ${pageIndex + 1} of ${outFile.name}.",
            verified = true
        )
    }

    suspend fun applyAnnotation(
        context: Context,
        source: File,
        pageIndex: Int,
        tool: AnnotationTool,
        noteText: String = "",
        xFraction: Float = 0.12f,
        yFractionFromTop: Float = 0.25f,
        widthFraction: Float = 0.45f,
        heightFraction: Float = 0.05f,
        freehandNormalizedPoints: List<Pair<Float, Float>> = emptyList()
    ): ProcessingOutcome = PdfEngineCore.runSafePdfPipeline(
        context = context,
        operationName = "Annotate (${tool.label})",
        sourceFile = source
    ) {
        val outFile = PdfEngineCore.uniqueOutputFile(PdfEngineCore.documentsDir(context), "${source.nameWithoutExtension}_annotated")
        PDDocument.load(source).use { doc ->
            val page = doc.getPage(pageIndex.coerceIn(0, doc.numberOfPages - 1))
            val box = page.mediaBox
            val x = box.width * xFraction.coerceIn(0.04f, 0.88f)
            val yTop = box.height * (1f - yFractionFromTop.coerceIn(0.06f, 0.92f))
            val w = (box.width * widthFraction.coerceIn(0.08f, 0.84f)).coerceAtMost(box.width - x - 12f)
            val h = (box.height * heightFraction.coerceIn(0.025f, 0.35f))

            when (tool) {
                AnnotationTool.STICKY_NOTE -> {
                    val sticky = PDAnnotationText().apply {
                        rectangle = PDRectangle(x, yTop - 24f, 24f, 24f)
                        contents = noteText.ifBlank { "PaperPilot review note" }
                        titlePopup = "PaperPilot Reviewer"
                        name = PDAnnotationText.NAME_COMMENT
                    }
                    page.annotations.add(sticky)
                    // Visual sticky badge indicator
                    PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                        cs.setNonStrokingColor(254, 240, 138)
                        cs.addRect(x, yTop - 22f, 22f, 22f)
                        cs.fill()
                        cs.setStrokingColor(202, 138, 4)
                        cs.setLineWidth(1.2f)
                        cs.addRect(x, yTop - 22f, 22f, 22f)
                        cs.stroke()
                    }
                }
                AnnotationTool.HIGHLIGHT -> {
                    PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                        val gs = PDExtendedGraphicsState().apply { nonStrokingAlphaConstant = 0.35f }
                        cs.setGraphicsStateParameters(gs)
                        cs.setNonStrokingColor(250, 204, 21)
                        cs.addRect(x, yTop - h, w, h)
                        cs.fill()
                    }
                }
                AnnotationTool.UNDERLINE -> {
                    PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                        cs.setStrokingColor(81, 70, 199)
                        cs.setLineWidth(2f)
                        cs.moveTo(x, yTop - h)
                        cs.lineTo(x + w, yTop - h)
                        cs.stroke()
                    }
                }
                AnnotationTool.STRIKETHROUGH -> {
                    PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                        cs.setStrokingColor(220, 38, 38)
                        cs.setLineWidth(2f)
                        cs.moveTo(x, yTop - h / 2f)
                        cs.lineTo(x + w, yTop - h / 2f)
                        cs.stroke()
                    }
                }
                AnnotationTool.FREEHAND, AnnotationTool.PENCIL -> {
                    val pts = if (freehandNormalizedPoints.size >= 2) freehandNormalizedPoints else listOf(
                        xFraction to yFractionFromTop,
                        (xFraction + 0.15f).coerceAtMost(0.9f) to (yFractionFromTop + 0.03f).coerceAtMost(0.9f),
                        (xFraction + 0.28f).coerceAtMost(0.92f) to (yFractionFromTop - 0.01f).coerceAtLeast(0.05f)
                    )
                    PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                        if (tool == AnnotationTool.PENCIL) {
                            val gs = PDExtendedGraphicsState().apply { strokingAlphaConstant = 0.72f }
                            cs.setGraphicsStateParameters(gs)
                            cs.setStrokingColor(71, 85, 105)
                            cs.setLineWidth(1.4f)
                        } else {
                            cs.setStrokingColor(81, 70, 199)
                            cs.setLineWidth(2.4f)
                        }
                        pts.forEachIndexed { idx, (nx, ny) ->
                            val px = box.width * nx.coerceIn(0.02f, 0.98f)
                            val py = box.height * (1f - ny.coerceIn(0.02f, 0.98f))
                            if (idx == 0) cs.moveTo(px, py) else cs.lineTo(px, py)
                        }
                        cs.stroke()
                    }
                }
                AnnotationTool.RECTANGLE -> {
                    PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                        cs.setStrokingColor(81, 70, 199)
                        cs.setLineWidth(2f)
                        cs.addRect(x, yTop - h.coerceAtLeast(44f), w, h.coerceAtLeast(44f))
                        cs.stroke()
                    }
                }
                AnnotationTool.CIRCLE -> {
                    val ch = h.coerceAtLeast(44f)
                    val cx = x + w / 2f
                    val cy = yTop - ch / 2f
                    val rx = w / 2f
                    val ry = ch / 2f
                    val k = 0.5522848f
                    PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                        cs.setStrokingColor(81, 70, 199)
                        cs.setLineWidth(2f)
                        cs.moveTo(cx + rx, cy)
                        cs.curveTo(cx + rx, cy + k * ry, cx + k * rx, cy + ry, cx, cy + ry)
                        cs.curveTo(cx - k * rx, cy + ry, cx - rx, cy + k * ry, cx - rx, cy)
                        cs.curveTo(cx - rx, cy - k * ry, cx - k * rx, cy - ry, cx, cy - ry)
                        cs.curveTo(cx + k * rx, cy - ry, cx + rx, cy - k * ry, cx + rx, cy)
                        cs.closeAndStroke()
                    }
                }
                AnnotationTool.LINE -> {
                    val endX = (x + w).coerceAtMost(box.width - 24f)
                    val endY = (yTop - h).coerceAtLeast(16f)
                    PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                        cs.setStrokingColor(81, 70, 199)
                        cs.setLineWidth(2f)
                        cs.moveTo(x, yTop)
                        cs.lineTo(endX, endY)
                        cs.stroke()
                    }
                }
                AnnotationTool.ARROW -> {
                    val endX = (x + w).coerceAtMost(box.width - 24f)
                    val endY = yTop - 10f
                    PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                        cs.setStrokingColor(116, 103, 232)
                        cs.setLineWidth(2.2f)
                        cs.moveTo(x, yTop - 36f)
                        cs.lineTo(endX, endY)
                        cs.lineTo(endX - 10f, endY - 4f)
                        cs.moveTo(endX, endY)
                        cs.lineTo(endX - 6f, endY - 12f)
                        cs.stroke()
                    }
                }
                AnnotationTool.STAMP_APPROVED, AnnotationTool.STAMP_CONFIDENTIAL -> {
                    val label = if (tool == AnnotationTool.STAMP_APPROVED) "APPROVED" else "CONFIDENTIAL"
                    val (r, g, b) = if (tool == AnnotationTool.STAMP_APPROVED) Triple(22, 163, 74) else Triple(220, 38, 38)
                    PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                        cs.setStrokingColor(r, g, b)
                        cs.setNonStrokingColor(r, g, b)
                        cs.setLineWidth(2.5f)
                        cs.addRect(x, yTop - 38f, 155f, 38f)
                        cs.stroke()
                        cs.beginText()
                        cs.setFont(PDType1Font.HELVETICA_BOLD, 16f)
                        cs.newLineAtOffset(x + 14f, yTop - 25f)
                        cs.showText(label)
                        cs.endText()
                    }
                }
                AnnotationTool.TEXT_BOX -> {
                    val body = sanitizeWinAnsi(noteText.ifBlank { "Annotation callout" })
                    PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                        cs.setNonStrokingColor(244, 245, 249)
                        cs.addRect(x, yTop - 42f, w.coerceAtLeast(160f), 42f)
                        cs.fill()
                        cs.setStrokingColor(81, 70, 199)
                        cs.setLineWidth(1.2f)
                        cs.addRect(x, yTop - 42f, w.coerceAtLeast(160f), 42f)
                        cs.stroke()
                        cs.setNonStrokingColor(23, 17, 63)
                        cs.beginText()
                        cs.setFont(PDType1Font.HELVETICA, 11f)
                        cs.newLineAtOffset(x + 8f, yTop - 24f)
                        cs.showText(body.take(60))
                        cs.endText()
                    }
                }
            }
            doc.save(outFile)
        }
        PdfEngineCore.verifyOutputPdf(outFile)
        ProcessingOutcome(
            success = true,
            operationName = "Annotate (${tool.label})",
            outputFile = outFile,
            inputBytes = source.length(),
            outputBytes = outFile.length(),
            message = "Applied ${tool.label} on page ${pageIndex + 1}.",
            verified = true
        )
    }

    /**
     * Module 11: Page Design — Text/Image Watermarks, Page Numbering, Bates Numbering,
     * Headers/Footers, Page Backgrounds, and Borders.
     */
    suspend fun applyPageDesign(
        context: Context,
        source: File,
        watermarkText: String = "",
        watermarkOpacity: Float = 0.22f,
        watermarkSize: Float = 44f,
        watermarkAngleDeg: Float = 40f,
        watermarkImage: Bitmap? = null,
        addPageNumbers: Boolean = false,
        batesPrefix: String = "",
        batesStartNumber: Int = 1,
        headerText: String = "",
        footerText: String = "",
        addPageBorder: Boolean = false,
        tintBackground: Boolean = false
    ): ProcessingOutcome = PdfEngineCore.runSafePdfPipeline(
        context = context,
        operationName = "Page Design",
        sourceFile = source
    ) {
        val outFile = PdfEngineCore.uniqueOutputFile(PdfEngineCore.documentsDir(context), "${source.nameWithoutExtension}_designed")
        PDDocument.load(source).use { doc ->
            val total = doc.numberOfPages
            val wmImageXObj = watermarkImage?.let { LosslessFactory.createFromImage(doc, it) }

            for (i in 0 until total) {
                val page: PDPage = doc.getPage(i)
                val box = page.mediaBox

                if (tintBackground) {
                    PDPageContentStream(doc, page, PDPageContentStream.AppendMode.PREPEND, true, true).use { bg ->
                        bg.setNonStrokingColor(246, 247, 252)
                        bg.addRect(0f, 0f, box.width, box.height)
                        bg.fill()
                    }
                }

                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                    if (addPageBorder) {
                        cs.setStrokingColor(81, 70, 199)
                        cs.setLineWidth(1.5f)
                        cs.addRect(20f, 20f, box.width - 40f, box.height - 40f)
                        cs.stroke()
                    }

                    if (headerText.isNotBlank()) {
                        cs.setNonStrokingColor(90, 96, 122)
                        cs.beginText()
                        cs.setFont(PDType1Font.HELVETICA, 9.5f)
                        cs.newLineAtOffset(36f, box.height - 28f)
                        cs.showText(sanitizeWinAnsi(headerText))
                        cs.endText()
                    }

                    if (footerText.isNotBlank()) {
                        cs.setNonStrokingColor(90, 96, 122)
                        cs.beginText()
                        cs.setFont(PDType1Font.HELVETICA, 9.5f)
                        cs.newLineAtOffset(36f, 24f)
                        cs.showText(sanitizeWinAnsi(footerText))
                        cs.endText()
                    }

                    if (addPageNumbers) {
                        val label = "Page ${i + 1} of $total"
                        cs.setNonStrokingColor(81, 70, 199)
                        cs.beginText()
                        cs.setFont(PDType1Font.HELVETICA_BOLD, 10f)
                        cs.newLineAtOffset(box.width / 2f - 32f, 24f)
                        cs.showText(label)
                        cs.endText()
                    }

                    if (batesPrefix.isNotBlank()) {
                        val batesCode = "${sanitizeWinAnsi(batesPrefix)}%06d".format(batesStartNumber + i)
                        cs.setNonStrokingColor(23, 17, 63)
                        cs.beginText()
                        cs.setFont(PDType1Font.COURIER_BOLD, 10f)
                        cs.newLineAtOffset(box.width - 155f, 24f)
                        cs.showText(batesCode)
                        cs.endText()
                    }

                    val gs = PDExtendedGraphicsState().apply {
                        nonStrokingAlphaConstant = watermarkOpacity.coerceIn(0.08f, 0.85f)
                    }
                    if (watermarkText.isNotBlank()) {
                        cs.saveGraphicsState()
                        cs.setGraphicsStateParameters(gs)
                        cs.setNonStrokingColor(81, 70, 199)
                        cs.beginText()
                        cs.setFont(PDType1Font.HELVETICA_BOLD, watermarkSize.coerceIn(16f, 72f))
                        val rad = Math.toRadians(watermarkAngleDeg.toDouble())
                        cs.setTextMatrix(PdfMatrix.getRotateInstance(rad, box.width * 0.22f, box.height * 0.35f))
                        cs.showText(sanitizeWinAnsi(watermarkText))
                        cs.endText()
                        cs.restoreGraphicsState()
                    }

                    if (wmImageXObj != null) {
                        cs.saveGraphicsState()
                        cs.setGraphicsStateParameters(gs)
                        val w = box.width * 0.35f
                        val h = w * (wmImageXObj.height.toFloat() / wmImageXObj.width.coerceAtLeast(1).toFloat())
                        cs.drawImage(wmImageXObj, (box.width - w) / 2f, (box.height - h) / 2f, w, h)
                        cs.restoreGraphicsState()
                    }
                }
            }
            doc.save(outFile)
        }
        PdfEngineCore.verifyOutputPdf(outFile)
        ProcessingOutcome(
            success = true,
            operationName = "Page Design",
            outputFile = outFile,
            inputBytes = source.length(),
            outputBytes = outFile.length(),
            message = "Applied page design elements across ${outFile.name}.",
            verified = true
        )
    }
}
