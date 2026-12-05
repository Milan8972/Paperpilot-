package com.example.paperpilot.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import com.example.paperpilot.domain.model.CompressionPreset
import com.example.paperpilot.domain.model.IntegrityReport
import com.example.paperpilot.domain.model.PdfComparisonReport
import com.example.paperpilot.domain.model.ProcessingOutcome
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs

/**
 * Modules 05 (Compression & Repair) and 12 (PDF Comparison & Change Reports).
 */
object PdfCompressRepairCompareEngine {

    suspend fun compressPdf(
        context: Context,
        source: File,
        preset: CompressionPreset = CompressionPreset.STANDARD,
        customQuality: Int = preset.jpegQuality,
        targetSizeKb: Int? = null,
        stripMetadata: Boolean = true,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): ProcessingOutcome = PdfEngineCore.runSafePdfPipeline(
        context = context,
        operationName = "Compress PDF",
        sourceFile = source,
        onProgress = onProgress
    ) { tempDir ->
        val initialBytes = source.length()
        val outFile = PdfEngineCore.uniqueOutputFile(
            PdfEngineCore.documentsDir(context),
            "${source.nameWithoutExtension}_compressed"
        )

        val qualityLevels = if (targetSizeKb != null && targetSizeKb > 0) {
            listOf(customQuality, 55, 38, 25).distinct()
        } else {
            listOf(customQuality.coerceIn(20, 95))
        }

        var bestFile: File? = null
        var imagesReencoded = 0

        for ((attemptIdx, q) in qualityLevels.withIndex()) {
            val candidate = File(tempDir, "compress_attempt_$attemptIdx.pdf")
            val scaleLimit = when {
                q <= 40 -> 960
                q <= 65 -> 1300
                else -> preset.maxImageDim
            }
            onProgress(0.2f + 0.6f * (attemptIdx + 1f) / qualityLevels.size, "Optimizing streams (quality $q%)...")

            PDDocument.load(source).use { doc ->
                if (stripMetadata) {
                    doc.documentCatalog.metadata = null
                }
                for (page in doc.pages) {
                    val resources = page.resources ?: continue
                    val xObjNames = resources.xObjectNames?.toList().orEmpty()
                    for (name: COSName in xObjNames) {
                        val xObj = runCatching { resources.getXObject(name) }.getOrNull()
                        if (xObj is PDImageXObject) {
                            val bmp = runCatching { xObj.image }.getOrNull() ?: continue
                            val resized = downscaleIfNeeded(bmp, scaleLimit)
                            val compressedXObj = JPEGFactory.createFromImage(doc, resized, q / 100f)
                            resources.put(name, compressedXObj)
                            imagesReencoded++
                            if (resized !== bmp) resized.recycle()
                            bmp.recycle()
                        }
                    }
                }
                doc.save(candidate)
            }

            if (bestFile == null || candidate.length() < bestFile.length()) {
                bestFile = candidate
            }
            if (targetSizeKb != null && candidate.length() <= targetSizeKb * 1024L) {
                break
            }
        }

        val finalCandidate = bestFile ?: source
        finalCandidate.copyTo(outFile, overwrite = true)
        PdfEngineCore.verifyOutputPdf(outFile)

        val savedPct = if (initialBytes > 0) {
            (((initialBytes - outFile.length()).toDouble() / initialBytes) * 100.0)
        } else 0.0

        val notes = mutableListOf<String>()
        if (imagesReencoded == 0) {
            notes.add("Document contains mostly vector/text streams with few embedded raster images; further size reduction is limited without rasterizing text.")
        }
        if (targetSizeKb != null && outFile.length() > targetSizeKb * 1024L) {
            notes.add("Smallest lossless-text size achieved was ${PdfEngineCore.formatBytes(outFile.length())} (target: ${targetSizeKb} KB).")
        }

        ProcessingOutcome(
            success = true,
            operationName = "Compress PDF",
            outputFile = outFile,
            inputBytes = initialBytes,
            outputBytes = outFile.length(),
            message = "Compressed ${source.name}: ${PdfEngineCore.formatBytes(initialBytes)} -> ${PdfEngineCore.formatBytes(outFile.length())} (${String.format("%.1f", savedPct)}% delta, $imagesReencoded images optimized).",
            limitations = notes,
            verified = true
        )
    }

    suspend fun validateAndRepairPdf(
        context: Context,
        source: File,
        attemptRepair: Boolean = true
    ): Result<IntegrityReport> = withContext(Dispatchers.IO) {
        PdfEngineCore.ensureInitialized(context)
        val issues = mutableListOf<String>()
        val validHeader = PdfEngineCore.validatePdfHeader(source)
        if (!validHeader) {
            issues.add("Missing or malformed %PDF- header signature.")
        }
        if (source.length() == 0L) {
            issues.add("File is 0 bytes.")
            return@withContext Result.success(IntegrityReport(false, 0, false, issues, null))
        }

        return@withContext try {
            var pageCount = 0
            var encrypted = false
            var repaired: File? = null

            PDDocument.load(source).use { doc ->
                pageCount = doc.numberOfPages
                encrypted = doc.isEncrypted
                if (pageCount == 0) issues.add("Document contains zero pages.")
                if (attemptRepair && pageCount > 0 && !encrypted) {
                    val out = PdfEngineCore.uniqueOutputFile(
                        PdfEngineCore.documentsDir(context),
                        "${source.nameWithoutExtension}_repaired"
                    )
                    PDDocument().use { rebuilt ->
                        for (i in 0 until doc.numberOfPages) {
                            runCatching { rebuilt.importPage(doc.getPage(i)) }
                                .onFailure { issues.add("Page ${i + 1} could not be recovered: ${it.message}") }
                        }
                        if (rebuilt.numberOfPages > 0) {
                            rebuilt.save(out)
                            repaired = out
                        }
                    }
                }
            }
            Result.success(
                IntegrityReport(
                    validHeader = validHeader,
                    pageCount = pageCount,
                    isEncrypted = encrypted,
                    issuesFound = issues,
                    repairedFile = repaired
                )
            )
        } catch (e: Exception) {
            issues.add("Parser failure: ${e.localizedMessage ?: "Malformed cross-reference table or stream"}")
            Result.success(IntegrityReport(validHeader, 0, false, issues, null))
        }
    }

    /**
     * Module 12: Compare two PDFs (text line diff + pixel visual diff + exportable Change Report PDF).
     */
    suspend fun comparePdfs(
        context: Context,
        leftFile: File,
        rightFile: File,
        generateReportPdf: Boolean = true
    ): Result<PdfComparisonReport> = withContext(Dispatchers.IO) {
        PdfEngineCore.ensureInitialized(context)
        try {
            PdfEngineCore.validateInputPdf(leftFile)?.let { return@withContext Result.failure(IllegalArgumentException("Left PDF: $it")) }
            PdfEngineCore.validateInputPdf(rightFile)?.let { return@withContext Result.failure(IllegalArgumentException("Right PDF: $it")) }

            var leftPages = 0
            var rightPages = 0
            val leftLines = PDDocument.load(leftFile).use { doc ->
                leftPages = doc.numberOfPages
                PDFTextStripper().getText(doc).lines().map { it.trim() }.filter { it.isNotEmpty() }
            }
            val rightLines = PDDocument.load(rightFile).use { doc ->
                rightPages = doc.numberOfPages
                PDFTextStripper().getText(doc).lines().map { it.trim() }.filter { it.isNotEmpty() }
            }

            val leftSet = leftLines.toSet()
            val rightSet = rightLines.toSet()
            val added = rightLines.filter { it !in leftSet }.distinct().take(120)
            val removed = leftLines.filter { it !in rightSet }.distinct().take(120)

            val visualDiffs = mutableMapOf<Int, Float>()
            val overlapPages = minOf(leftPages, rightPages, 6)
            for (p in 0 until overlapPages) {
                val bmpA = PdfReaderRenderer.renderPageBitmap(leftFile, p, 360).getOrNull()
                val bmpB = PdfReaderRenderer.renderPageBitmap(rightFile, p, 360).getOrNull()
                if (bmpA != null && bmpB != null) {
                    visualDiffs[p] = computeBitmapDiffPercent(bmpA, bmpB)
                }
                bmpA?.recycle()
                bmpB?.recycle()
            }

            val reportFile = if (generateReportPdf) {
                buildChangeReportPdf(context, leftFile.name, rightFile.name, leftPages, rightPages, added, removed, visualDiffs)
            } else null

            Result.success(
                PdfComparisonReport(
                    leftName = leftFile.name,
                    rightName = rightFile.name,
                    leftPageCount = leftPages,
                    rightPageCount = rightPages,
                    addedLines = added,
                    removedLines = removed,
                    pageVisualDiffPercent = visualDiffs,
                    reportPdf = reportFile
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun computeBitmapDiffPercent(a: Bitmap, b: Bitmap): Float {
        val w = minOf(a.width, b.width)
        val h = minOf(a.height, b.height)
        if (w <= 0 || h <= 0) return 0f
        var diffPixels = 0
        var sampled = 0
        val step = 4
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val c1 = a.getPixel(x, y)
                val c2 = b.getPixel(x, y)
                val delta = abs(Color.red(c1) - Color.red(c2)) +
                    abs(Color.green(c1) - Color.green(c2)) +
                    abs(Color.blue(c1) - Color.blue(c2))
                if (delta > 36) diffPixels++
                sampled++
                x += step
            }
            y += step
        }
        return if (sampled == 0) 0f else (diffPixels * 100f) / sampled
    }

    private fun buildChangeReportPdf(
        context: Context,
        leftName: String,
        rightName: String,
        leftPages: Int,
        rightPages: Int,
        added: List<String>,
        removed: List<String>,
        visualDiffs: Map<Int, Float>
    ): File {
        val out = PdfEngineCore.uniqueOutputFile(PdfEngineCore.documentsDir(context), "PaperPilot_Comparison_Report")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                var y = page.mediaBox.height - 48f
                fun drawLine(text: String, bold: Boolean = false, size: Float = 10f, r: Int = 23, g: Int = 17, b: Int = 63) {
                    if (y < 42f) return
                    cs.setNonStrokingColor(r, g, b)
                    cs.beginText()
                    cs.setFont(if (bold) PDType1Font.HELVETICA_BOLD else PDType1Font.HELVETICA, size)
                    cs.newLineAtOffset(40f, y)
                    cs.showText(PdfEditorAndAnnotator.sanitizeWinAnsi(text).take(92))
                    cs.endText()
                    y -= size * 1.45f
                }

                drawLine("PaperPilot — PDF Comparison Change Report", bold = true, size = 16f, r = 81, g = 70, b = 199)
                drawLine("Baseline (Left): $leftName ($leftPages pages)")
                drawLine("Revision (Right): $rightName ($rightPages pages)")
                drawLine("Summary: +${added.size} added lines | -${removed.size} removed lines", bold = true)
                y -= 6f

                if (visualDiffs.isNotEmpty()) {
                    drawLine("Visual Page Difference:", bold = true, size = 11f)
                    visualDiffs.forEach { (idx, pct) ->
                        drawLine("  Page ${idx + 1}: ${String.format("%.2f", pct)}% visual pixels changed")
                    }
                    y -= 6f
                }

                drawLine("Added Text Lines:", bold = true, size = 11f, r = 22, g = 163, b = 74)
                if (added.isEmpty()) drawLine("  (None)")
                added.take(18).forEach { drawLine("  + $it", r = 22, g = 128, b = 61) }
                y -= 6f

                drawLine("Removed Text Lines:", bold = true, size = 11f, r = 220, g = 38, b = 38)
                if (removed.isEmpty()) drawLine("  (None)")
                removed.take(18).forEach { drawLine("  - $it", r = 185, g = 28, b = 28) }
            }
            doc.save(out)
        }
        return out
    }

    private fun downscaleIfNeeded(bmp: Bitmap, maxDim: Int): Bitmap {
        val largest = maxOf(bmp.width, bmp.height)
        if (largest <= maxDim) return bmp
        val ratio = maxDim.toFloat() / largest.toFloat()
        return Bitmap.createScaledBitmap(
            bmp,
            (bmp.width * ratio).toInt().coerceAtLeast(1),
            (bmp.height * ratio).toInt().coerceAtLeast(1),
            true
        )
    }
}
