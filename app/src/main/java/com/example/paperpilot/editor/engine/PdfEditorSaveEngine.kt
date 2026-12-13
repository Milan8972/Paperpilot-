package com.example.paperpilot.editor.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Matrix
import com.example.paperpilot.domain.model.AnnotationTool
import com.example.paperpilot.editor.model.EditableAnnotation
import com.example.paperpilot.editor.model.EditableImageObject
import com.example.paperpilot.editor.model.EditableTextBlock
import com.example.paperpilot.editor.model.EditorSaveResult
import com.example.paperpilot.editor.model.EditorTextAlignment
import com.example.paperpilot.editor.model.ImageOrigin
import com.example.paperpilot.editor.model.TextBlockOrigin
import com.example.paperpilot.engine.PdfEditorAndAnnotator
import com.example.paperpilot.engine.PdfEngineCore
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.cos.COSArray
import com.tom_roush.pdfbox.cos.COSName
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Commits real PDF text edits, independent image edits (move/resize/rotate/delete/replace/insert),
 * and annotations into the PDF content stream via PDFBox-Android with atomic temp-file verification.
 *
 * Preserves untouched text, tables, hyperlinks (page annotations), and document metadata.
 */
object PdfEditorSaveEngine {

    private fun resolveFont(
        choice: PdfEditorAndAnnotator.FontChoice,
        bold: Boolean,
        italic: Boolean
    ): PDType1Font = when (choice) {
        PdfEditorAndAnnotator.FontChoice.HELVETICA -> when {
            bold && italic -> PDType1Font.HELVETICA_BOLD_OBLIQUE
            bold -> PDType1Font.HELVETICA_BOLD
            italic -> PDType1Font.HELVETICA_OBLIQUE
            else -> PDType1Font.HELVETICA
        }
        PdfEditorAndAnnotator.FontChoice.TIMES -> when {
            bold && italic -> PDType1Font.TIMES_BOLD_ITALIC
            bold -> PDType1Font.TIMES_BOLD
            italic -> PDType1Font.TIMES_ITALIC
            else -> PDType1Font.TIMES_ROMAN
        }
        PdfEditorAndAnnotator.FontChoice.COURIER -> when {
            bold && italic -> PDType1Font.COURIER_BOLD_OBLIQUE
            bold -> PDType1Font.COURIER_BOLD
            italic -> PDType1Font.COURIER_OBLIQUE
            else -> PDType1Font.COURIER
        }
    }

    /**
     * Applies all modified/added/deleted text blocks, image objects, and annotations
     * across all touched pages and writes to [destinationFile] atomically (via temp file + verification).
     * Never corrupts [sourceFile] if saving or verification fails.
     */
    suspend fun saveEditedDocument(
        context: Context,
        sourceFile: File,
        destinationFile: File,
        textBlocksByPage: Map<Int, List<EditableTextBlock>>,
        imagesByPage: Map<Int, List<EditableImageObject>>,
        annotationsByPage: Map<Int, List<EditableAnnotation>>,
        password: String = ""
    ): EditorSaveResult = withContext(Dispatchers.IO) {
        PdfEngineCore.ensureInitialized(context)
        val validationError = PdfEngineCore.validateInputPdf(sourceFile)
        if (validationError != null) {
            return@withContext EditorSaveResult(success = false, message = validationError)
        }

        val tempDir = File(PdfEngineCore.tempWorkDir(context), "editor_save_${System.nanoTime()}").apply { mkdirs() }
        val tempPdf = File(tempDir, "staged_output.pdf")
        var pagesModified = 0
        var textEditsApplied = 0
        var imageEditsApplied = 0
        var annotationsApplied = 0

        try {
            PDDocument.load(sourceFile, password).use { doc ->
                val touchedPages = (textBlocksByPage.keys + imagesByPage.keys + annotationsByPage.keys)
                    .filter { it in 0 until doc.numberOfPages }
                    .sorted()

                for (pageIndex in touchedPages) {
                    val page = doc.getPage(pageIndex)
                    val box = page.cropBox ?: page.mediaBox ?: PDRectangle.A4
                    val rawW = box.width.takeIf { it.isFinite() && it > 1f } ?: PDRectangle.A4.width
                    val rawH = box.height.takeIf { it.isFinite() && it > 1f } ?: PDRectangle.A4.height
                    val llx = box.lowerLeftX.takeIf { it.isFinite() } ?: 0f
                    val lly = box.lowerLeftY.takeIf { it.isFinite() } ?: 0f
                    val rotation = PdfObjectInspector.normalizeRotation(page.rotation)
                    val visualW = if (rotation == 90 || rotation == 270) rawH else rawW
                    val visualH = if (rotation == 90 || rotation == 270) rawW else rawH
                    val visualBox = PDRectangle(0f, 0f, visualW, visualH)

                    val pageBlocks = textBlocksByPage[pageIndex].orEmpty()
                    val pageImages = imagesByPage[pageIndex].orEmpty()
                    val pageAnnotations = annotationsByPage[pageIndex].orEmpty()

                    val modifiedOrDeletedNativeText = pageBlocks.filter {
                        it.origin == TextBlockOrigin.NATIVE_PDF && (it.isModified || it.isDeleted)
                    }
                    val modifiedOrDeletedNativeImages = pageImages.filter {
                        it.origin == ImageOrigin.NATIVE_PDF && (it.isModified || it.isDeleted)
                    }
                    val blocksToRender = pageBlocks.filter {
                        !it.isDeleted && (it.origin == TextBlockOrigin.USER_ADDED || it.isModified)
                    }
                    val imagesToRender = pageImages.filter {
                        !it.isDeleted && (it.origin != ImageOrigin.NATIVE_PDF || it.isModified)
                    }

                    if (modifiedOrDeletedNativeText.isEmpty() &&
                        modifiedOrDeletedNativeImages.isEmpty() &&
                        blocksToRender.isEmpty() &&
                        imagesToRender.isEmpty() &&
                        pageAnnotations.isEmpty()
                    ) {
                        continue
                    }

                    pagesModified++

                    // 1. Real content-stream surgery: remove edited/deleted native text Tj/TJ tokens
                    //    and edited/deleted native image Do operators so old content is genuinely removed.
                    val textsToStrip = modifiedOrDeletedNativeText
                        .flatMap { it.originalText.lines() }
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .toSet()

                    val xObjectsToRemove = modifiedOrDeletedNativeImages
                        .mapNotNull { it.xObjectName }
                        .toSet()

                    if (textsToStrip.isNotEmpty() || xObjectsToRemove.isNotEmpty()) {
                        try {
                            rewritePageContentStream(doc, page, textsToStrip, xObjectsToRemove)
                        } catch (e: Exception) {
                            android.util.Log.w(
                                "PdfEditorSaveEngine",
                                "Content-stream token surgery skipped on page $pageIndex (${e.message}); falling back to clean overlay mask."
                            )
                        }
                    }

                    // 2. Cleanly clear original bounding boxes for OCR/fallback text edits so zero ghosting appears
                    val coverRects = modifiedOrDeletedNativeText + pageBlocks.filter {
                        it.origin == TextBlockOrigin.OCR_DETECTED && (it.isModified || it.isDeleted)
                    }
                    if (coverRects.isNotEmpty()) {
                        PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                            cs.saveGraphicsState()
                            applyVisualPageTransform(cs, llx, lly, rawW, rawH, rotation)
                            cs.setNonStrokingColor(255, 255, 255)
                            for (blk in coverRects) {
                                val pad = 1.5f
                                val ox = finiteOr(blk.origX, 0.05f).coerceIn(0f, 0.99f)
                                val oy = finiteOr(blk.origY, 0.05f).coerceIn(0f, 0.99f)
                                val ow = finiteOr(blk.origWidth, 0.10f).coerceIn(0.01f, 1f)
                                val oh = finiteOr(blk.origHeight, 0.03f).coerceIn(0.01f, 1f)
                                val rx = (ox * visualW - pad).coerceAtLeast(0f)
                                val rw = (ow * visualW + pad * 2f).coerceAtMost(visualW)
                                val rh = (oh * visualH + pad * 2f).coerceAtMost(visualH)
                                val ry = (visualH * (1f - oy) - rh + pad).coerceAtLeast(0f)
                                cs.addRect(rx, ry, rw, rh)
                                cs.fill()
                            }
                            cs.restoreGraphicsState()
                        }
                    }

                    // 3. Draw moved/resized/rotated/replaced/inserted images & signatures with lossless quality
                    for (imgObj in imagesToRender) {
                        val bmp = loadImageForObject(page, imgObj) ?: continue
                        try {
                            val isLosslessTarget = imgObj.origin == ImageOrigin.SIGNATURE ||
                                bmp.hasAlpha() ||
                                imgObj.replacementImagePath?.endsWith(".png", ignoreCase = true) == true
                            val pdImage = if (isLosslessTarget) {
                                LosslessFactory.createFromImage(doc, bmp)
                            } else {
                                JPEGFactory.createFromImage(doc, bmp, 0.94f)
                            }
                            val minImgW = minOf(12f, visualW)
                            val minImgH = minOf(8f, visualH)
                            val drawW = (finiteOr(imgObj.width, 0.25f) * visualW).coerceIn(minImgW, visualW)
                            val drawH = (finiteOr(imgObj.height, 0.20f) * visualH).coerceIn(minImgH, visualH)
                            val drawX = (finiteOr(imgObj.x, 0.1f) * visualW).coerceIn(0f, (visualW - drawW).coerceAtLeast(0f))
                            val drawY = (visualH * (1f - finiteOr(imgObj.y, 0.1f)) - drawH).coerceIn(0f, (visualH - drawH).coerceAtLeast(0f))

                            PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                                cs.saveGraphicsState()
                                applyVisualPageTransform(cs, llx, lly, rawW, rawH, rotation)
                                val normalizedRot = finiteOr(imgObj.rotationDeg, 0f) % 360f
                                if (normalizedRot != 0f) {
                                    val cx = drawX + drawW / 2f
                                    val cy = drawY + drawH / 2f
                                    val rad = -Math.toRadians(normalizedRot.toDouble())
                                    cs.transform(com.tom_roush.pdfbox.util.Matrix.getTranslateInstance(cx, cy))
                                    cs.transform(com.tom_roush.pdfbox.util.Matrix.getRotateInstance(rad, 0f, 0f))
                                    cs.drawImage(pdImage, -drawW / 2f, -drawH / 2f, drawW, drawH)
                                } else {
                                    cs.drawImage(pdImage, drawX, drawY, drawW, drawH)
                                }
                                cs.restoreGraphicsState()
                            }
                            imageEditsApplied++
                        } finally {
                            bmp.recycle()
                        }
                    }
                    imageEditsApplied += modifiedOrDeletedNativeImages.count { it.isDeleted }

                    // 4. Write all edited / newly added text blocks directly into the PDF content stream
                    if (blocksToRender.isNotEmpty()) {
                        PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                            cs.saveGraphicsState()
                            applyVisualPageTransform(cs, llx, lly, rawW, rawH, rotation)
                            for (blk in blocksToRender) {
                                writeEditableTextBlock(cs, page, visualBox, llx, lly, rawW, rawH, rotation, blk)
                                textEditsApplied++
                            }
                            cs.restoreGraphicsState()
                        }
                    }
                    textEditsApplied += modifiedOrDeletedNativeText.count { it.isDeleted }

                    // 5. Commit all annotations with user-selected color & stroke thickness
                    for (ann in pageAnnotations) {
                        writeAnnotation(doc, page, box, ann)
                        annotationsApplied++
                    }
                }

                // Preserve document metadata cleanly
                doc.save(tempPdf)
            }

            // Verify generated PDF before replacing destination
            PdfEngineCore.verifyOutputPdf(tempPdf, password)

            destinationFile.parentFile?.mkdirs()
            atomicReplaceFile(tempPdf, destinationFile)

            EditorSaveResult(
                success = true,
                outputFile = destinationFile,
                pagesModified = pagesModified,
                textEditsApplied = textEditsApplied,
                imageEditsApplied = imageEditsApplied,
                annotationsApplied = annotationsApplied,
                message = "Saved ${destinationFile.name} ($textEditsApplied text, $imageEditsApplied image, $annotationsApplied annotation updates)."
            )
        } catch (e: com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException) {
            EditorSaveResult(
                success = false,
                message = "This PDF is password-protected. Unlock it from the Protect tab before saving edits."
            )
        } catch (e: Exception) {
            EditorSaveResult(
                success = false,
                message = e.localizedMessage ?: "Failed to save edited PDF safely."
            )
        } finally {
            runCatching { tempDir.deleteRecursively() }
        }
    }

    private fun finiteOr(value: Float, fallback: Float): Float =
        if (value.isFinite()) value else fallback

    private fun applyVisualPageTransform(
        cs: PDPageContentStream,
        llx: Float,
        lly: Float,
        rawW: Float,
        rawH: Float,
        rotation: Int
    ) {
        val m = when (rotation) {
            90 -> com.tom_roush.pdfbox.util.Matrix(0f, 1f, -1f, 0f, llx + rawW, lly)
            180 -> com.tom_roush.pdfbox.util.Matrix(-1f, 0f, 0f, -1f, llx + rawW, lly + rawH)
            270 -> com.tom_roush.pdfbox.util.Matrix(0f, -1f, 1f, 0f, llx, lly + rawH)
            else -> com.tom_roush.pdfbox.util.Matrix(1f, 0f, 0f, 1f, llx, lly)
        }
        cs.transform(m)
    }

    private fun visualRectToPdfRect(
        vx: Float,
        vy: Float,
        vw: Float,
        vh: Float,
        llx: Float,
        lly: Float,
        rawW: Float,
        rawH: Float,
        rotation: Int
    ): PDRectangle {
        fun mapPt(px: Float, py: Float): Pair<Float, Float> = when (rotation) {
            90 -> Pair(llx + rawW - py, lly + px)
            180 -> Pair(llx + rawW - px, lly + rawH - py)
            270 -> Pair(llx + py, lly + rawH - px)
            else -> Pair(llx + px, lly + py)
        }
        val corners = listOf(
            mapPt(vx, vy),
            mapPt(vx + vw, vy),
            mapPt(vx, vy + vh),
            mapPt(vx + vw, vy + vh)
        )
        val minX = corners.minOf { it.first }
        val maxX = corners.maxOf { it.first }
        val minY = corners.minOf { it.second }
        val maxY = corners.maxOf { it.second }
        return PDRectangle(minX, minY, (maxX - minX).coerceAtLeast(1f), (maxY - minY).coerceAtLeast(1f))
    }

    /**
     * Rewrites a page's PDF content stream tokens to genuinely remove edited/deleted text operators
     * (Tj / TJ) and deleted/moved image XObject Do operators.
     */
    private fun rewritePageContentStream(
        doc: PDDocument,
        page: PDPage,
        targetLinesToRemove: Set<String>,
        xObjectsToRemove: Set<String>
    ) {
        val parser = PDFStreamParser(page)
        parser.parse()
        val tokens = parser.tokens ?: return
        val outTokens = ArrayList<Any>(tokens.size)
        var changed = false

        var i = 0
        while (i < tokens.size) {
            val tok = tokens[i]

            // Remove `COSName Do` pair for deleted/moved/replaced native images
            if (xObjectsToRemove.isNotEmpty() &&
                tok is COSName &&
                tok.name in xObjectsToRemove &&
                i + 1 < tokens.size &&
                tokens[i + 1] is Operator &&
                (tokens[i + 1] as Operator).name == "Do"
            ) {
                changed = true
                i += 2
                continue
            }

            // Strip matching text from `COSString Tj`
            if (targetLinesToRemove.isNotEmpty() &&
                tok is COSString &&
                i + 1 < tokens.size &&
                tokens[i + 1] is Operator &&
                (tokens[i + 1] as Operator).name == "Tj"
            ) {
                val str = tok.string?.trim().orEmpty()
                if (str.isNotEmpty() && targetLinesToRemove.any { line ->
                        line.equals(str, ignoreCase = false) ||
                            (str.length >= 3 && line.contains(str)) ||
                            (line.length >= 3 && str.contains(line))
                    }
                ) {
                    changed = true
                    i += 2
                    continue
                }
            }

            // Strip matching text from `COSArray TJ`
            if (targetLinesToRemove.isNotEmpty() &&
                tok is COSArray &&
                i + 1 < tokens.size &&
                tokens[i + 1] is Operator &&
                (tokens[i + 1] as Operator).name == "TJ"
            ) {
                val joined = buildString {
                    for (j in 0 until tok.size()) {
                        val elem = tok.getObject(j)
                        if (elem is COSString) append(elem.string.orEmpty())
                    }
                }.trim()
                if (joined.isNotEmpty() && targetLinesToRemove.any { line ->
                        line.equals(joined, ignoreCase = false) ||
                            (joined.length >= 3 && line.contains(joined)) ||
                            (line.length >= 3 && joined.contains(line))
                    }
                ) {
                    changed = true
                    i += 2
                    continue
                }
            }

            outTokens.add(tok)
            i++
        }

        if (changed) {
            val newStream = PDStream(doc)
            newStream.createOutputStream().use { os ->
                ContentStreamWriter(os).writeTokens(outTokens)
            }
            page.setContents(newStream)
        }
    }

    private fun loadImageForObject(page: PDPage, imgObj: EditableImageObject): Bitmap? {
        imgObj.replacementImagePath?.let { path ->
            val f = File(path)
            if (f.exists()) {
                BitmapFactory.decodeFile(path)?.let { return it }
            }
        }
        val name = imgObj.xObjectName ?: return null
        return runCatching {
            val xobj = page.resources?.getXObject(COSName.getPDFName(name))
            (xobj as? com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject)?.image
        }.getOrNull()
    }

    private fun writeEditableTextBlock(
        cs: PDPageContentStream,
        page: PDPage,
        visualBox: PDRectangle,
        llx: Float,
        lly: Float,
        rawW: Float,
        rawH: Float,
        rotation: Int,
        blk: EditableTextBlock
    ) {
        val font = resolveFont(blk.fontChoice, blk.bold, blk.italic)
        val fontSize = finiteOr(blk.fontSize, 12f).coerceIn(7f, 72f)
        val r = Color.red(blk.colorArgb)
        val g = Color.green(blk.colorArgb)
        val b = Color.blue(blk.colorArgb)

        val safeX = finiteOr(blk.x, 0.05f).coerceIn(0f, 0.98f)
        val safeY = finiteOr(blk.y, 0.05f).coerceIn(0f, 0.98f)
        val safeW = finiteOr(blk.width, 0.25f).coerceIn(0.05f, 1f)

        val blockX = visualBox.lowerLeftX + safeX * visualBox.width
        val blockW = (safeW * visualBox.width).coerceAtLeast(minOf(36f, visualBox.width))
        val topY = visualBox.lowerLeftY + visualBox.height * (1f - safeY)

        val wrappedLines = wrapTextToWidth(blk.text, font, fontSize, blockW)
        val lineLeading = fontSize * 1.28f

        cs.setNonStrokingColor(r, g, b)
        cs.setStrokingColor(r, g, b)

        val minY = visualBox.lowerLeftY + 8f
        val maxY = (visualBox.upperRightY - fontSize).coerceAtLeast(minY)
        val minX = visualBox.lowerLeftX + 4f
        val maxX = (visualBox.upperRightX - 8f).coerceAtLeast(minX)

        var cursorY = (topY - fontSize).coerceIn(minY, maxY)
        for (line in wrappedLines) {
            val safe = PdfEditorAndAnnotator.sanitizeWinAnsi(line)
            val textWidth = runCatching { (font.getStringWidth(safe) / 1000f) * fontSize }.getOrDefault(0f)
            val drawX = when (blk.alignment) {
                EditorTextAlignment.LEFT -> blockX
                EditorTextAlignment.CENTER -> blockX + ((blockW - textWidth) / 2f).coerceAtLeast(0f)
                EditorTextAlignment.RIGHT -> blockX + (blockW - textWidth).coerceAtLeast(0f)
            }.coerceIn(minX, maxX)

            cs.beginText()
            cs.setFont(font, fontSize)
            cs.newLineAtOffset(drawX, cursorY)
            cs.showText(safe)
            cs.endText()

            if (blk.underline && safe.isNotEmpty()) {
                cs.setLineWidth((fontSize * 0.06f).coerceIn(0.7f, 2.2f))
                cs.moveTo(drawX, cursorY - 2f)
                cs.lineTo((drawX + textWidth).coerceAtMost(visualBox.upperRightX - 4f), cursorY - 2f)
                cs.stroke()
            }
            cursorY -= lineLeading
            if (cursorY < visualBox.lowerLeftY + 6f) break
        }

        if (blk.hyperlinkUrl.isNotBlank()) {
            val safeUrl = if (blk.hyperlinkUrl.startsWith("http://") || blk.hyperlinkUrl.startsWith("https://")) {
                blk.hyperlinkUrl
            } else {
                "https://${blk.hyperlinkUrl}"
            }
            val linkH = (wrappedLines.size * lineLeading).coerceAtLeast(fontSize * 1.4f)
            val linkY = (topY - linkH).coerceAtLeast(visualBox.lowerLeftY)
            val link = PDAnnotationLink().apply {
                rectangle = visualRectToPdfRect(blockX, linkY, blockW, linkH, llx, lly, rawW, rawH, rotation)
                action = PDActionURI().apply { uri = safeUrl }
            }
            page.annotations.add(link)
        }
    }

    private fun wrapTextToWidth(
        rawText: String,
        font: PDType1Font,
        fontSize: Float,
        maxWidthPt: Float
    ): List<String> {
        val result = mutableListOf<String>()
        val paragraphs = rawText.split("\n")
        for (para in paragraphs) {
            val safePara = PdfEditorAndAnnotator.sanitizeWinAnsi(para)
            if (safePara.isBlank()) {
                result.add("")
                continue
            }
            val words = safePara.split(" ")
            val current = StringBuilder()
            for (word in words) {
                val candidate = if (current.isEmpty()) word else "$current $word"
                val w = runCatching { (font.getStringWidth(candidate) / 1000f) * fontSize }.getOrDefault(0f)
                if (w <= maxWidthPt || current.isEmpty()) {
                    if (current.isNotEmpty()) current.append(' ')
                    current.append(word)
                } else {
                    result.add(current.toString())
                    current.clear()
                    current.append(word)
                }
            }
            if (current.isNotEmpty()) result.add(current.toString())
        }
        return result
    }

    private fun writeAnnotation(
        doc: PDDocument,
        page: PDPage,
        box: PDRectangle,
        ann: EditableAnnotation
    ) {
        val r = Color.red(ann.colorArgb)
        val g = Color.green(ann.colorArgb)
        val b = Color.blue(ann.colorArgb)
        val x = box.lowerLeftX + ann.x * box.width
        val yTop = box.lowerLeftY + box.height * (1f - ann.y)
        val w = (ann.width * box.width).coerceAtLeast(24f)
        val h = (ann.height * box.height).coerceAtLeast(14f)
        val stroke = ann.strokeWidthPt.coerceIn(0.8f, 12f)

        when (ann.tool) {
            AnnotationTool.HIGHLIGHT -> {
                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                    val gs = PDExtendedGraphicsState().apply { nonStrokingAlphaConstant = 0.36f }
                    cs.setGraphicsStateParameters(gs)
                    cs.setNonStrokingColor(r, g, b)
                    cs.addRect(x, (yTop - h).coerceAtLeast(box.lowerLeftY), w, h)
                    cs.fill()
                }
            }
            AnnotationTool.UNDERLINE -> {
                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                    cs.setStrokingColor(r, g, b)
                    cs.setLineWidth(stroke)
                    val lineY = (yTop - h).coerceAtLeast(box.lowerLeftY + 4f)
                    cs.moveTo(x, lineY)
                    cs.lineTo((x + w).coerceAtMost(box.upperRightX - 4f), lineY)
                    cs.stroke()
                }
            }
            AnnotationTool.STRIKETHROUGH -> {
                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                    cs.setStrokingColor(r, g, b)
                    cs.setLineWidth(stroke)
                    val midY = (yTop - h / 2f).coerceAtLeast(box.lowerLeftY + 4f)
                    cs.moveTo(x, midY)
                    cs.lineTo((x + w).coerceAtMost(box.upperRightX - 4f), midY)
                    cs.stroke()
                }
            }
            AnnotationTool.FREEHAND -> {
                val pts = if (ann.freehandPoints.size >= 2) ann.freehandPoints else listOf(
                    ann.x to ann.y,
                    (ann.x + ann.width).coerceAtMost(0.96f) to (ann.y + ann.height).coerceAtMost(0.96f)
                )
                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                    cs.setStrokingColor(r, g, b)
                    cs.setLineWidth(stroke)
                    pts.forEachIndexed { idx, (nx, ny) ->
                        val px = box.lowerLeftX + nx.coerceIn(0.01f, 0.99f) * box.width
                        val py = box.lowerLeftY + (1f - ny.coerceIn(0.01f, 0.99f)) * box.height
                        if (idx == 0) cs.moveTo(px, py) else cs.lineTo(px, py)
                    }
                    cs.stroke()
                }
            }
            AnnotationTool.RECTANGLE -> {
                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                    cs.setStrokingColor(r, g, b)
                    cs.setLineWidth(stroke)
                    cs.addRect(x, (yTop - h.coerceAtLeast(32f)).coerceAtLeast(box.lowerLeftY), w, h.coerceAtLeast(32f))
                    cs.stroke()
                }
            }
            AnnotationTool.ARROW -> {
                val endX = (x + w).coerceAtMost(box.upperRightX - 12f)
                val endY = (yTop - h).coerceAtLeast(box.lowerLeftY + 12f)
                val dx = endX - x
                val dy = endY - yTop
                val angle = kotlin.math.atan2(dy.toDouble(), dx.toDouble())
                val headLen = (10f + stroke * 1.5f)
                val leftX = endX - (headLen * kotlin.math.cos(angle - 0.45)).toFloat()
                val leftY = endY - (headLen * kotlin.math.sin(angle - 0.45)).toFloat()
                val rightX = endX - (headLen * kotlin.math.cos(angle + 0.45)).toFloat()
                val rightY = endY - (headLen * kotlin.math.sin(angle + 0.45)).toFloat()

                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                    cs.setStrokingColor(r, g, b)
                    cs.setLineWidth(stroke)
                    cs.moveTo(x, yTop)
                    cs.lineTo(endX, endY)
                    cs.moveTo(endX, endY)
                    cs.lineTo(leftX, leftY)
                    cs.moveTo(endX, endY)
                    cs.lineTo(rightX, rightY)
                    cs.stroke()
                }
            }
            AnnotationTool.STICKY_NOTE -> {
                val noteY = (yTop - 24f).coerceAtLeast(box.lowerLeftY + 4f)
                val sticky = PDAnnotationText().apply {
                    rectangle = PDRectangle(x, noteY, 24f, 24f)
                    contents = ann.noteText.ifBlank { "PaperPilot Note" }
                    titlePopup = "PaperPilot Reviewer"
                    name = PDAnnotationText.NAME_COMMENT
                }
                page.annotations.add(sticky)
                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                    cs.setNonStrokingColor(r, g, b)
                    cs.addRect(x, noteY, 22f, 22f)
                    cs.fill()
                    cs.setStrokingColor(80, 60, 10)
                    cs.setLineWidth(1.2f)
                    cs.addRect(x, noteY, 22f, 22f)
                    cs.stroke()
                }
            }
            AnnotationTool.TEXT_BOX -> {
                val comment = PdfEditorAndAnnotator.sanitizeWinAnsi(ann.noteText.ifBlank { "Comment" })
                val boxW = w.coerceAtLeast(150f)
                val boxH = h.coerceAtLeast(36f)
                val boxY = (yTop - boxH).coerceAtLeast(box.lowerLeftY + 4f)
                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                    cs.setNonStrokingColor(248, 250, 252)
                    cs.addRect(x, boxY, boxW, boxH)
                    cs.fill()
                    cs.setStrokingColor(r, g, b)
                    cs.setLineWidth(stroke.coerceAtMost(2.5f))
                    cs.addRect(x, boxY, boxW, boxH)
                    cs.stroke()
                    cs.setNonStrokingColor(23, 17, 63)
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 11f)
                    cs.newLineAtOffset(x + 8f, boxY + boxH - 18f)
                    cs.showText(comment.take(70))
                    cs.endText()
                }
            }
            AnnotationTool.STAMP_APPROVED, AnnotationTool.STAMP_CONFIDENTIAL -> {
                val label = if (ann.tool == AnnotationTool.STAMP_APPROVED) "APPROVED" else "CONFIDENTIAL"
                val (sr, sg, sb) = if (ann.tool == AnnotationTool.STAMP_APPROVED) Triple(22, 163, 74) else Triple(220, 38, 38)
                val stampY = (yTop - 38f).coerceAtLeast(box.lowerLeftY + 4f)
                PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                    cs.setStrokingColor(sr, sg, sb)
                    cs.setNonStrokingColor(sr, sg, sb)
                    cs.setLineWidth(2.4f)
                    cs.addRect(x, stampY, 155f, 38f)
                    cs.stroke()
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA_BOLD, 15f)
                    cs.newLineAtOffset(x + 14f, stampY + 13f)
                    cs.showText(label)
                    cs.endText()
                }
            }
        }
    }

    private fun atomicReplaceFile(sourceTemp: File, destination: File) {
        val parent = destination.parentFile ?: throw IllegalStateException("Invalid destination directory.")
        val siblingTmp = File(parent, ".${destination.name}.tmp_${System.nanoTime()}")
        FileInputStream(sourceTemp).use { inp ->
            FileOutputStream(siblingTmp).use { out ->
                inp.copyTo(out)
                out.fd.sync()
            }
        }
        if (destination.exists()) {
            val backup = File(parent, ".${destination.name}.bak_${System.nanoTime()}")
            if (destination.renameTo(backup)) {
                if (siblingTmp.renameTo(destination)) {
                    backup.delete()
                } else {
                    backup.renameTo(destination)
                    siblingTmp.delete()
                    throw IllegalStateException("Atomic save failed; original file restored intact.")
                }
            } else {
                // Fallback direct stream copy if filesystem rejects rename
                FileInputStream(siblingTmp).use { inp ->
                    FileOutputStream(destination).use { out -> inp.copyTo(out) }
                }
                siblingTmp.delete()
            }
        } else if (!siblingTmp.renameTo(destination)) {
            FileInputStream(siblingTmp).use { inp ->
                FileOutputStream(destination).use { out -> inp.copyTo(out) }
            }
            siblingTmp.delete()
        }
    }
}
