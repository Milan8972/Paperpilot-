package com.example.paperpilot.engine

import android.content.Context
import com.example.paperpilot.domain.model.ProcessingOutcome
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import java.io.File

/**
 * Module 03: Page Management — Merge, Split, Extract, Delete, Insert, Duplicate,
 * Reorder, Rotate, Crop, Replace, and Reverse Page Order.
 */
object PdfPageManager {

    suspend fun mergePdfs(
        context: Context,
        files: List<File>,
        outputBaseName: String = "Merged_PaperPilot",
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): ProcessingOutcome = PdfEngineCore.runSafePdfPipeline(
        context = context,
        operationName = "Merge PDF",
        sourceFile = null,
        onProgress = onProgress
    ) { tempDir ->
        if (files.size < 2) {
            return@runSafePdfPipeline ProcessingOutcome(
                success = false,
                operationName = "Merge PDF",
                message = "Select at least 2 PDF files to merge."
            )
        }
        var totalInBytes = 0L
        files.forEachIndexed { index, file ->
            val err = PdfEngineCore.validateInputPdf(file)
            if (err != null) {
                return@runSafePdfPipeline ProcessingOutcome(
                    success = false,
                    operationName = "Merge PDF",
                    message = "File '${file.name}': $err"
                )
            }
            totalInBytes += file.length()
            onProgress(0.15f + 0.35f * (index + 1f) / files.size, "Validated ${file.name}")
        }

        val outFile = PdfEngineCore.uniqueOutputFile(PdfEngineCore.documentsDir(context), outputBaseName)
        val merger = PDFMergerUtility()
        files.forEach { merger.addSource(it) }
        merger.destinationFileName = outFile.absolutePath
        onProgress(0.65f, "Merging ${files.size} documents...")
        val memSetting = MemoryUsageSetting.setupMixed(24L * 1024L * 1024L).setTempDir(tempDir)
        merger.mergeDocuments(memSetting)

        onProgress(0.9f, "Verifying merged PDF...")
        val pages = PdfEngineCore.verifyOutputPdf(outFile)
        ProcessingOutcome(
            success = true,
            operationName = "Merge PDF",
            outputFile = outFile,
            inputBytes = totalInBytes,
            outputBytes = outFile.length(),
            message = "Merged ${files.size} PDFs into ${outFile.name} ($pages pages).",
            verified = true
        )
    }

    suspend fun splitByRange(
        context: Context,
        source: File,
        startPageOneBased: Int,
        endPageOneBased: Int,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): ProcessingOutcome = PdfEngineCore.runSafePdfPipeline(
        context = context,
        operationName = "Split PDF",
        sourceFile = source,
        onProgress = onProgress
    ) {
        PDDocument.load(source).use { doc ->
            val total = doc.numberOfPages
            val start = startPageOneBased.coerceIn(1, total)
            val end = endPageOneBased.coerceIn(start, total)
            onProgress(0.45f, "Extracting pages $start–$end of $total...")

            val outFile = PdfEngineCore.uniqueOutputFile(
                PdfEngineCore.documentsDir(context),
                "${source.nameWithoutExtension}_p${start}_to_${end}"
            )
            PDDocument().use { target ->
                for (p in (start - 1) until end) {
                    target.importPage(doc.getPage(p))
                }
                target.save(outFile)
            }
            val verifiedPages = PdfEngineCore.verifyOutputPdf(outFile)
            ProcessingOutcome(
                success = true,
                operationName = "Split PDF",
                outputFile = outFile,
                inputBytes = source.length(),
                outputBytes = outFile.length(),
                message = "Extracted pages $start–$end ($verifiedPages pages) into ${outFile.name}.",
                verified = true
            )
        }
    }

    suspend fun splitIntoIndividualPages(
        context: Context,
        source: File,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): ProcessingOutcome = PdfEngineCore.runSafePdfPipeline(
        context = context,
        operationName = "Split Individual Pages",
        sourceFile = source,
        onProgress = onProgress
    ) {
        val outputs = mutableListOf<File>()
        PDDocument.load(source).use { doc ->
            val total = doc.numberOfPages
            for (i in 0 until total) {
                onProgress(0.15f + 0.75f * (i + 1f) / total, "Saving page ${i + 1} of $total...")
                val out = PdfEngineCore.uniqueOutputFile(
                    PdfEngineCore.documentsDir(context),
                    "${source.nameWithoutExtension}_page_${i + 1}"
                )
                PDDocument().use { single ->
                    single.importPage(doc.getPage(i))
                    single.save(out)
                }
                PdfEngineCore.verifyOutputPdf(out)
                outputs.add(out)
            }
        }
        ProcessingOutcome(
            success = true,
            operationName = "Split Individual Pages",
            outputFile = outputs.firstOrNull(),
            extraOutputFiles = outputs,
            inputBytes = source.length(),
            outputBytes = outputs.sumOf { it.length() },
            message = "Split '${source.name}' into ${outputs.size} single-page PDFs.",
            verified = true
        )
    }

    suspend fun splitIntoEqualSections(
        context: Context,
        source: File,
        sectionCount: Int,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): ProcessingOutcome = PdfEngineCore.runSafePdfPipeline(
        context = context,
        operationName = "Split into Equal Sections",
        sourceFile = source,
        onProgress = onProgress
    ) {
        val outputs = mutableListOf<File>()
        PDDocument.load(source).use { doc ->
            val total = doc.numberOfPages
            val parts = sectionCount.coerceIn(2, total.coerceAtLeast(2))
            val pagesPerPart = ((total + parts - 1) / parts).coerceAtLeast(1)
            var partIndex = 1
            var cursor = 0
            while (cursor < total) {
                val end = (cursor + pagesPerPart).coerceAtMost(total)
                onProgress(0.15f + 0.75f * (end.toFloat() / total), "Creating section $partIndex...")
                val out = PdfEngineCore.uniqueOutputFile(
                    PdfEngineCore.documentsDir(context),
                    "${source.nameWithoutExtension}_part_${partIndex}"
                )
                PDDocument().use { sectionDoc ->
                    for (p in cursor until end) {
                        sectionDoc.importPage(doc.getPage(p))
                    }
                    sectionDoc.save(out)
                }
                PdfEngineCore.verifyOutputPdf(out)
                outputs.add(out)
                cursor = end
                partIndex++
            }
        }
        ProcessingOutcome(
            success = true,
            operationName = "Split into Equal Sections",
            outputFile = outputs.firstOrNull(),
            extraOutputFiles = outputs,
            inputBytes = source.length(),
            outputBytes = outputs.sumOf { it.length() },
            message = "Split '${source.name}' into ${outputs.size} equal section PDF(s).",
            verified = true
        )
    }

    /**
     * Splits a multi-page PDF into chunks where each output PDF stays within [maxSizeKb]
     * (each single page is guaranteed to be emitted in at least one chunk even if larger).
     */
    suspend fun splitByMaxFileSize(
        context: Context,
        source: File,
        maxSizeKb: Int,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): ProcessingOutcome = PdfEngineCore.runSafePdfPipeline(
        context = context,
        operationName = "Split by File Size",
        sourceFile = source,
        onProgress = onProgress
    ) {
        val maxBytes = maxSizeKb.coerceAtLeast(16) * 1024L
        val outputs = mutableListOf<File>()
        PDDocument.load(source).use { doc ->
            val total = doc.numberOfPages
            var chunkPages = mutableListOf<Int>()
            var partIndex = 1

            fun flushChunk(indices: List<Int>) {
                if (indices.isEmpty()) return
                val out = PdfEngineCore.uniqueOutputFile(
                    PdfEngineCore.documentsDir(context),
                    "${source.nameWithoutExtension}_size_part_${partIndex}"
                )
                PDDocument().use { chunkDoc ->
                    indices.forEach { p -> chunkDoc.importPage(doc.getPage(p)) }
                    chunkDoc.save(out)
                }
                PdfEngineCore.verifyOutputPdf(out)
                outputs.add(out)
                partIndex++
            }

            val probeFile = File(PdfEngineCore.tempWorkDir(context), "size_probe_${System.currentTimeMillis()}.pdf")
            try {
                for (i in 0 until total) {
                    onProgress(0.15f + 0.75f * (i + 1f) / total.coerceAtLeast(1), "Measuring page ${i + 1} of $total...")
                    val candidate = chunkPages + i
                    PDDocument().use { probeDoc ->
                        candidate.forEach { p -> probeDoc.importPage(doc.getPage(p)) }
                        probeDoc.save(probeFile)
                    }
                    if (probeFile.length() > maxBytes && chunkPages.isNotEmpty()) {
                        flushChunk(chunkPages)
                        chunkPages = mutableListOf(i)
                    } else {
                        chunkPages.add(i)
                    }
                }
                flushChunk(chunkPages)
            } finally {
                probeFile.delete()
            }
        }
        ProcessingOutcome(
            success = true,
            operationName = "Split by File Size",
            outputFile = outputs.firstOrNull(),
            extraOutputFiles = outputs,
            inputBytes = source.length(),
            outputBytes = outputs.sumOf { it.length() },
            message = "Split '${source.name}' into ${outputs.size} file(s) targeting <= ${maxSizeKb} KB each.",
            verified = true
        )
    }

    suspend fun organizePages(
        context: Context,
        source: File,
        pageOrderZeroBased: List<Int>,
        rotationsByOutputIndex: Map<Int, Int> = emptyMap(),
        cropMarginPercent: Float = 0f,
        insertBlankAfterIndex: Int? = null,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): ProcessingOutcome = PdfEngineCore.runSafePdfPipeline(
        context = context,
        operationName = "Organize Pages",
        sourceFile = source,
        onProgress = onProgress
    ) {
        if (pageOrderZeroBased.isEmpty()) {
            return@runSafePdfPipeline ProcessingOutcome(
                success = false,
                operationName = "Organize Pages",
                message = "A PDF must retain at least one page."
            )
        }
        val outFile = PdfEngineCore.uniqueOutputFile(
            PdfEngineCore.documentsDir(context),
            "${source.nameWithoutExtension}_organized"
        )
        PDDocument.load(source).use { src ->
            PDDocument().use { dst ->
                pageOrderZeroBased.forEachIndexed { outIdx, srcIdx ->
                    onProgress(0.2f + 0.65f * (outIdx + 1f) / pageOrderZeroBased.size, "Writing page ${outIdx + 1}...")
                    if (srcIdx in 0 until src.numberOfPages) {
                        val imported = dst.importPage(src.getPage(srcIdx))
                        val extraRot = rotationsByOutputIndex[outIdx] ?: 0
                        if (extraRot != 0) {
                            imported.rotation = (imported.rotation + extraRot) % 360
                        }
                        if (cropMarginPercent > 0f && cropMarginPercent < 35f) {
                            val box = imported.cropBox ?: imported.mediaBox
                            val dx = box.width * (cropMarginPercent / 100f)
                            val dy = box.height * (cropMarginPercent / 100f)
                            imported.cropBox = PDRectangle(
                                box.lowerLeftX + dx,
                                box.lowerLeftY + dy,
                                (box.width - 2 * dx).coerceAtLeast(72f),
                                (box.height - 2 * dy).coerceAtLeast(72f)
                            )
                        }
                        if (insertBlankAfterIndex == outIdx) {
                            dst.addPage(PDPage(PDRectangle.A4))
                        }
                    }
                }
                dst.save(outFile)
            }
        }
        val verifiedCount = PdfEngineCore.verifyOutputPdf(outFile)
        ProcessingOutcome(
            success = true,
            operationName = "Organize Pages",
            outputFile = outFile,
            inputBytes = source.length(),
            outputBytes = outFile.length(),
            message = "Saved organized document (${outFile.name}, $verifiedCount pages). Original file preserved.",
            verified = true
        )
    }

    suspend fun reversePageOrder(context: Context, source: File): ProcessingOutcome {
        val count = PdfReaderRenderer.getPageCount(context, source)
        val reversed = (count - 1 downTo 0).toList()
        return organizePages(context, source, reversed)
    }

    suspend fun replacePageWithPdf(
        context: Context,
        targetSource: File,
        pageIndexToReplace: Int,
        replacementPdf: File
    ): ProcessingOutcome = PdfEngineCore.runSafePdfPipeline(
        context = context,
        operationName = "Replace Page",
        sourceFile = targetSource
    ) {
        val err = PdfEngineCore.validateInputPdf(replacementPdf)
        if (err != null) {
            return@runSafePdfPipeline ProcessingOutcome(false, "Replace Page", message = "Replacement file: $err")
        }
        val outFile = PdfEngineCore.uniqueOutputFile(
            PdfEngineCore.documentsDir(context),
            "${targetSource.nameWithoutExtension}_replaced"
        )
        PDDocument.load(targetSource).use { mainDoc ->
            PDDocument.load(replacementPdf).use { repDoc ->
                PDDocument().use { dst ->
                    for (i in 0 until mainDoc.numberOfPages) {
                        if (i == pageIndexToReplace) {
                            dst.importPage(repDoc.getPage(0))
                        } else {
                            dst.importPage(mainDoc.getPage(i))
                        }
                    }
                    dst.save(outFile)
                }
            }
        }
        val pages = PdfEngineCore.verifyOutputPdf(outFile)
        ProcessingOutcome(
            success = true,
            operationName = "Replace Page",
            outputFile = outFile,
            inputBytes = targetSource.length(),
            outputBytes = outFile.length(),
            message = "Replaced page ${pageIndexToReplace + 1} ($pages pages total).",
            verified = true
        )
    }
}
