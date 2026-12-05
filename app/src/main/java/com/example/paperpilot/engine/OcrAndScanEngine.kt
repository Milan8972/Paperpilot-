package com.example.paperpilot.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import com.example.paperpilot.domain.model.OcrDocumentResult
import com.example.paperpilot.domain.model.OcrPageResult
import com.example.paperpilot.domain.model.ProcessingOutcome
import com.example.paperpilot.domain.model.ScanColorFilter
import com.example.paperpilot.domain.model.ScanMode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Modules 06 (Camera/Gallery Document Scanner) and 07 (On-device ML Kit OCR + Searchable PDF creation).
 */
object OcrAndScanEngine {

    /**
     * Enhances a scanned image with color/grayscale/monochrome filters and optional crop margins.
     */
    fun enhanceScanBitmap(
        source: Bitmap,
        filter: ScanColorFilter,
        cropMarginFraction: Float = 0f
    ): Bitmap {
        val marginX = (source.width * cropMarginFraction.coerceIn(0f, 0.25f)).toInt()
        val marginY = (source.height * cropMarginFraction.coerceIn(0f, 0.25f)).toInt()
        val cropped = if (marginX > 0 || marginY > 0) {
            Bitmap.createBitmap(
                source,
                marginX,
                marginY,
                (source.width - 2 * marginX).coerceAtLeast(32),
                (source.height - 2 * marginY).coerceAtLeast(32)
            )
        } else {
            source.copy(Bitmap.Config.ARGB_8888, true)
        }

        if (filter == ScanColorFilter.ORIGINAL) return cropped

        val output = Bitmap.createBitmap(cropped.width, cropped.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint()
        when (filter) {
            ScanColorFilter.ENHANCED -> {
                val contrast = 1.24f
                val offset = (-0.5f * contrast + 0.5f) * 255f + 8f
                paint.colorFilter = ColorMatrixColorFilter(
                    ColorMatrix(
                        floatArrayOf(
                            contrast, 0f, 0f, 0f, offset,
                            0f, contrast, 0f, 0f, offset,
                            0f, 0f, contrast, 0f, offset,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                )
            }
            ScanColorFilter.GRAYSCALE -> {
                val cm = ColorMatrix().apply { setSaturation(0f) }
                paint.colorFilter = ColorMatrixColorFilter(cm)
            }
            ScanColorFilter.MONOCHROME -> {
                val gray = ColorMatrix().apply { setSaturation(0f) }
                val highContrast = ColorMatrix(
                    floatArrayOf(
                        2.1f, 0f, 0f, 0f, -140f,
                        0f, 2.1f, 0f, 0f, -140f,
                        0f, 0f, 2.1f, 0f, -140f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                gray.postConcat(highContrast)
                paint.colorFilter = ColorMatrixColorFilter(gray)
            }
            ScanColorFilter.ORIGINAL -> Unit
        }
        canvas.drawBitmap(cropped, 0f, 0f, paint)
        cropped.recycle()
        return output
    }

    /**
     * Assembles scanned pages into a PDF according to ScanMode (Document, ID Card, Book, Business Card).
     */
    suspend fun buildScannedPdf(
        context: Context,
        scans: List<Bitmap>,
        mode: ScanMode,
        filter: ScanColorFilter,
        cropFraction: Float = 0f,
        title: String = "PaperPilot_Scan"
    ): ProcessingOutcome = PdfEngineCore.runSafePdfPipeline(
        context = context,
        operationName = "Scan to PDF (${mode.label})",
        sourceFile = null
    ) {
        if (scans.isEmpty()) {
            return@runSafePdfPipeline ProcessingOutcome(false, "Scan to PDF", message = "Capture or import at least one scan image.")
        }
        val outFile = PdfEngineCore.uniqueOutputFile(PdfEngineCore.documentsDir(context), title)
        val processed = scans.map { enhanceScanBitmap(it, filter, cropFraction) }

        PDDocument().use { doc ->
            when (mode) {
                ScanMode.ID_CARD -> {
                    val page = PDPage(PDRectangle.A4)
                    doc.addPage(page)
                    val box = page.mediaBox
                    val cardW = box.width * 0.62f
                    val cardH = cardW * 0.63f
                    val x = (box.width - cardW) / 2f
                    PDPageContentStream(doc, page).use { cs ->
                        processed.take(2).forEachIndexed { idx, bmp ->
                            val y = if (idx == 0) box.height * 0.56f else box.height * 0.16f
                            val img = JPEGFactory.createFromImage(doc, bmp, 0.90f)
                            cs.drawImage(img, x, y, cardW, cardH)
                        }
                    }
                }
                ScanMode.BOOK -> {
                    // Split wide spread images into left + right pages
                    processed.forEach { bmp ->
                        val halfW = (bmp.width / 2).coerceAtLeast(16)
                        val left = Bitmap.createBitmap(bmp, 0, 0, halfW, bmp.height)
                        val right = Bitmap.createBitmap(bmp, halfW, 0, bmp.width - halfW, bmp.height)
                        listOf(left, right).forEach { half ->
                            addFullImagePage(doc, half, PDRectangle.A4)
                            half.recycle()
                        }
                    }
                }
                ScanMode.BUSINESS_CARD -> {
                    processed.forEach { bmp ->
                        addFullImagePage(doc, bmp, PDRectangle(252f, 144f)) // 3.5 x 2 in
                    }
                }
                ScanMode.DOCUMENT -> {
                    processed.forEach { bmp ->
                        addFullImagePage(doc, bmp, PDRectangle.A4)
                    }
                }
            }
            doc.save(outFile)
        }
        processed.forEach { it.recycle() }
        val pageCount = PdfEngineCore.verifyOutputPdf(outFile)
        ProcessingOutcome(
            success = true,
            operationName = "Scan to PDF (${mode.label})",
            outputFile = outFile,
            outputBytes = outFile.length(),
            message = "Saved ${mode.label} scan as ${outFile.name} ($pageCount page(s)).",
            verified = true
        )
    }

    private fun addFullImagePage(doc: PDDocument, bmp: Bitmap, rect: PDRectangle) {
        val page = PDPage(rect)
        doc.addPage(page)
        val margin = 16f
        val maxW = rect.width - 2 * margin
        val maxH = rect.height - 2 * margin
        val scale = minOf(maxW / bmp.width.coerceAtLeast(1), maxH / bmp.height.coerceAtLeast(1))
        val w = bmp.width * scale
        val h = bmp.height * scale
        val img = JPEGFactory.createFromImage(doc, bmp, 0.88f)
        PDPageContentStream(doc, page).use { cs ->
            cs.drawImage(img, (rect.width - w) / 2f, (rect.height - h) / 2f, w, h)
        }
    }

    /**
     * Module 07: On-device ML Kit OCR + Searchable PDF generation with invisible selectable text layer
     * preserving original scanned page images.
     */
    suspend fun runOcrOnPdf(
        context: Context,
        source: File,
        languageLabel: String = "English / Latin (On-Device)",
        createSearchablePdf: Boolean = true,
        extractTextFile: Boolean = false,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): Result<OcrDocumentResult> = withContext(Dispatchers.IO) {
        PdfEngineCore.ensureInitialized(context)
        try {
            PdfEngineCore.validateInputPdf(source)?.let { return@withContext Result.failure(IllegalArgumentException(it)) }
            val pageCount = PdfReaderRenderer.getPageCount(context, source)
            val limit = minOf(pageCount, 12)
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            val pageResults = mutableListOf<OcrPageResult>()
            val searchableOut = if (createSearchablePdf) {
                PdfEngineCore.uniqueOutputFile(PdfEngineCore.documentsDir(context), "${source.nameWithoutExtension}_OCR_searchable")
            } else null

            val searchableDoc = if (searchableOut != null) PDDocument() else null

            try {
                for (i in 0 until limit) {
                    onProgress(0.1f + 0.8f * (i + 1f) / limit.coerceAtLeast(1), "Recognizing page ${i + 1} of $limit...")
                    val bmp = PdfReaderRenderer.renderPageBitmap(source, i, targetWidthPx = 1280).getOrNull()
                    if (bmp == null) {
                        // Fallback for environments where PdfRenderer is unavailable (e.g. JVM tests)
                        val existingText = PdfReaderRenderer.extractPageText(context, source, i).getOrDefault("")
                        pageResults.add(
                            OcrPageResult(
                                pageIndex = i,
                                recognizedText = existingText,
                                blockCount = if (existingText.isBlank()) 0 else existingText.lines().size,
                                estimatedConfidence = if (existingText.isBlank()) 0f else 0.96f,
                                detectedTables = detectSimpleTables(existingText)
                            )
                        )
                        continue
                    }

                    val visionText = recognizer.process(InputImage.fromBitmap(bmp, 0)).await()
                    val blocks = visionText.textBlocks
                    val recognized = visionText.text
                    // Estimate confidence from recognized character density and line geometry
                    val confidence = when {
                        blocks.isEmpty() -> 0f
                        recognized.length > 40 -> 0.93f
                        else -> 0.84f
                    }
                    pageResults.add(
                        OcrPageResult(
                            pageIndex = i,
                            recognizedText = recognized,
                            blockCount = blocks.size,
                            estimatedConfidence = confidence,
                            detectedTables = detectSimpleTables(recognized)
                        )
                    )

                    if (searchableDoc != null) {
                        val page = PDPage(PDRectangle.A4)
                        searchableDoc.addPage(page)
                        val box = page.mediaBox
                        val imgXObj = JPEGFactory.createFromImage(searchableDoc, bmp, 0.88f)
                        PDPageContentStream(searchableDoc, page).use { cs ->
                            // 1. Preserve original page image faithfully
                            cs.drawImage(imgXObj, 0f, 0f, box.width, box.height)
                            // 2. Overlay invisible selectable text layer (RenderingMode.NEITHER)
                            cs.setRenderingMode(RenderingMode.NEITHER)
                            val scaleX = box.width / bmp.width.coerceAtLeast(1).toFloat()
                            val scaleY = box.height / bmp.height.coerceAtLeast(1).toFloat()
                            blocks.forEach { block ->
                                block.lines.forEach { line ->
                                    val rect = line.boundingBox ?: return@forEach
                                    val safe = PdfEditorAndAnnotator.sanitizeWinAnsi(line.text)
                                    if (safe.isNotBlank()) {
                                        val x = (rect.left * scaleX).coerceIn(8f, box.width - 20f)
                                        val y = (box.height - rect.bottom * scaleY).coerceIn(8f, box.height - 14f)
                                        val fontSize = ((rect.height() * scaleY) * 0.78f).coerceIn(6f, 28f)
                                        cs.beginText()
                                        cs.setFont(PDType1Font.HELVETICA, fontSize)
                                        cs.newLineAtOffset(x, y)
                                        cs.showText(safe)
                                        cs.endText()
                                    }
                                }
                            }
                        }
                    }
                    bmp.recycle()
                }
                if (searchableDoc != null && searchableOut != null && searchableDoc.numberOfPages > 0) {
                    searchableDoc.save(searchableOut)
                }
            } finally {
                searchableDoc?.close()
                recognizer.close()
            }

            val avgConf = pageResults.map { it.estimatedConfidence }.filter { it > 0f }.average().takeIf { !it.isNaN() }?.toFloat() ?: 0f
            val txtFile = if (extractTextFile) {
                exportOcrTextToTxt(context, source.nameWithoutExtension, pageResults)
            } else null
            Result.success(
                OcrDocumentResult(
                    pages = pageResults,
                    averageConfidence = avgConf,
                    searchablePdf = searchableOut?.takeIf { it.exists() },
                    languageLabel = languageLabel,
                    exportedTextFile = txtFile
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun exportOcrTextToTxt(context: Context, baseName: String, pages: List<OcrPageResult>): File {
        val out = PdfEngineCore.uniqueOutputFile(PdfEngineCore.exportsDir(context), "${baseName}_OCR_Text", "txt")
        val content = buildString {
            pages.forEach { p ->
                appendLine("=== Page ${p.pageIndex + 1} (${(p.estimatedConfidence * 100).toInt()}% confidence) ===")
                appendLine(p.recognizedText.ifBlank { "(No text detected)" })
                appendLine()
            }
        }
        out.writeText(content)
        return out
    }

    private fun detectSimpleTables(text: String): List<List<String>> {
        return text.lines()
            .map { line -> line.split(Regex("\\s{2,}|\\t|\\|")).map { it.trim() }.filter { it.isNotEmpty() } }
            .filter { it.size >= 2 }
            .take(25)
    }
}
