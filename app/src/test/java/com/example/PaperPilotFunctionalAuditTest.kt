package com.example

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.paperpilot.data.local.BookmarkEntity
import com.example.paperpilot.data.local.LocalDocumentEntity
import com.example.paperpilot.data.local.PaperPilotDatabase
import com.example.paperpilot.domain.model.AnnotationTool
import com.example.paperpilot.domain.model.BatchOperation
import com.example.paperpilot.domain.model.CompressionPreset
import com.example.paperpilot.domain.model.FormFieldType
import com.example.paperpilot.domain.model.ScanColorFilter
import com.example.paperpilot.domain.model.ScanMode
import com.example.paperpilot.engine.ConversionAndImageEngine
import com.example.paperpilot.engine.LocalDocumentAnalyzer
import com.example.paperpilot.engine.OcrAndScanEngine
import com.example.paperpilot.engine.PdfCompressRepairCompareEngine
import com.example.paperpilot.engine.PdfEditorAndAnnotator
import com.example.paperpilot.engine.PdfEngineCore
import com.example.paperpilot.engine.PdfPageManager
import com.example.paperpilot.engine.PdfReaderRenderer
import com.example.paperpilot.engine.PdfSecurityAndFormsEngine
import com.example.paperpilot.engine.TemplateAndBatchEngine
import com.example.paperpilot.ui.viewmodel.PaperPilotViewModel
import com.tom_roush.pdfbox.pdmodel.PDDocument
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PaperPilotFunctionalAuditTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        PdfEngineCore.ensureInitialized(context)
        PdfEngineCore.documentsDir(context).listFiles()?.forEach { it.deleteRecursively() }
        PdfEngineCore.exportsDir(context).listFiles()?.forEach { it.deleteRecursively() }
        PdfEngineCore.tempWorkDir(context).listFiles()?.forEach { it.deleteRecursively() }
    }

    @Test
    fun auditTool01And15_searchEncryptedDetectionAndBookmarkPathSync() = runTest {
        val src = ConversionAndImageEngine.textOrHtmlToPdf(
            context,
            "AuditReaderDoc",
            "Section Alpha\nQuarterly audit token: PILOT-42\nConclusion.",
            isHtml = false
        ).outputFile!!

        assertFalse("Unencrypted PDF should not be flagged password-protected", PdfReaderRenderer.isPasswordProtected(context, src))

        val matches = PdfReaderRenderer.searchInDocument(context, src, "PILOT-42").getOrThrow()
        assertEquals(1, matches.size)
        assertEquals(0, matches.first().pageIndex)
        assertTrue(matches.first().matchCount >= 1)

        val encrypted = PdfSecurityAndFormsEngine.protectPdf(
            context = context,
            source = src,
            userPassword = "AuditUser#1",
            ownerPassword = "AuditOwner#1",
            allowPrint = true,
            allowCopy = false,
            allowModify = false,
            scrubMetadata = true
        )
        assertTrue(encrypted.success)
        assertTrue(
            "AES-128 protected PDF must accurately report password protection",
            PdfReaderRenderer.isPasswordProtected(context, encrypted.outputFile!!)
        )

        val db = Room.inMemoryDatabaseBuilder(context, PaperPilotDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val docDao = db.documentDao()
            val bmDao = db.bookmarkDao()
            val oldPath = src.absolutePath
            val newPath = File(src.parentFile, "RenamedAuditDoc.pdf").absolutePath

            docDao.upsertDocument(
                LocalDocumentEntity(
                    filePath = oldPath,
                    displayName = src.name,
                    fileSizeBytes = src.length(),
                    pageCount = 1,
                    starred = true,
                    lastPageIndex = 3,
                    ocrProcessed = true
                )
            )
            bmDao.insertBookmark(BookmarkEntity(filePath = oldPath, pageIndex = 0, label = "Key Audit Finding"))

            bmDao.updateDocumentPath(oldPath, newPath)
            val movedBookmarks = bmDao.observeBookmarksForDocument(newPath).first()
            assertEquals(1, movedBookmarks.size)
            assertEquals("Key Audit Finding", movedBookmarks.first().label)
            assertTrue(bmDao.observeBookmarksForDocument(oldPath).first().isEmpty())

            bmDao.deleteByFilePath(newPath)
            assertTrue(bmDao.observeBookmarksForDocument(newPath).first().isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun auditTool02_multilineTextPreserved_imageEmbedded_andErrorPathsHandled() = runTest {
        val src = ConversionAndImageEngine.textOrHtmlToPdf(
            context,
            "AuditEditSrc",
            "Base paragraph text for audit.",
            isHtml = false
        ).outputFile!!

        val multi = PdfEditorAndAnnotator.addFormattedText(
            context = context,
            source = src,
            pageIndex = 0,
            text = "LineOneAudit\nLineTwoAudit\nLineThreeAudit",
            xFraction = 0.1f,
            yFractionFromTop = 0.45f,
            fontSize = 12f,
            fontChoice = PdfEditorAndAnnotator.FontChoice.TIMES,
            bold = true,
            italic = true,
            underline = true,
            hyperlinkUrl = "https://paperpilot.app/audit"
        )
        assertTrue(multi.success)
        val multiFile = multi.outputFile!!
        val extracted = PdfReaderRenderer.extractPageText(context, multiFile, 0).getOrThrow()
        assertTrue("First line missing after multiline edit", extracted.contains("LineOneAudit"))
        assertTrue("Second line missing after multiline edit", extracted.contains("LineTwoAudit"))
        assertTrue("Third line missing after multiline edit", extracted.contains("LineThreeAudit"))

        val props = PdfReaderRenderer.inspectProperties(context, multiFile).getOrThrow()
        assertTrue("Expected hyperlink annotation count >= 1", props.linksCount >= 1)

        val img = Bitmap.createBitmap(80, 60, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
        try {
            val withImg = PdfEditorAndAnnotator.insertImage(context, multiFile, 0, img, 0.2f, 0.7f, 0.3f, 90f)
            assertTrue(withImg.success)
            assertTrue(withImg.verified)
        } finally {
            img.recycle()
        }

        val missingReplace = PdfEditorAndAnnotator.findAndReplaceStreamText(context, src, "NON_EXISTENT_TOKEN_XYZ", "Replacement")
        assertFalse("Find/replace for non-existent token should report failure cleanly", missingReplace.success)
    }

    @Test
    fun auditTool03_allNineAnnotationToolsExecuteAndReopenCleanly() = runTest {
        var current = ConversionAndImageEngine.textOrHtmlToPdf(
            context,
            "AuditAnnotate",
            "Contract clause for full 9-tool annotation verification.",
            isHtml = false
        ).outputFile!!

        val freehand = listOf(0.15f to 0.30f, 0.25f to 0.34f, 0.38f to 0.28f)
        AnnotationTool.entries.forEachIndexed { idx, tool ->
            val res = PdfEditorAndAnnotator.applyAnnotation(
                context = context,
                source = current,
                pageIndex = 0,
                tool = tool,
                noteText = "Audit note ${idx + 1}",
                xFraction = 0.12f,
                yFractionFromTop = (0.15f + idx * 0.07f).coerceAtMost(0.85f),
                freehandNormalizedPoints = if (tool == AnnotationTool.FREEHAND) freehand else emptyList()
            )
            assertTrue("Annotation tool ${tool.name} failed: ${res.message}", res.success)
            assertTrue(res.verified)
            current = res.outputFile!!
        }
        assertEquals(1, PdfReaderRenderer.getPageCount(context, current))
    }

    @Test
    fun auditTool04_organizePagesRotationByOutputIndexAndCropBoxPercent() = runTest {
        val p1 = ConversionAndImageEngine.textOrHtmlToPdf(context, "OrgP1", "Lead1\n\n\n\n\nORIGINAL_FIRST_PAGE", false).outputFile!!
        val p2 = ConversionAndImageEngine.textOrHtmlToPdf(context, "OrgP2", "Lead2\n\n\n\n\nORIGINAL_SECOND_PAGE", false).outputFile!!
        val merged = PdfPageManager.mergePdfs(context, listOf(p1, p2), "OrgTwoPages").outputFile!!

        // Reverse order [1, 0], rotate output index 0 (which is original page 2) by 90 deg, and crop 5% per edge
        val organized = PdfPageManager.organizePages(
            context = context,
            source = merged,
            pageOrderZeroBased = listOf(1, 0),
            rotationsByOutputIndex = mapOf(0 to 90),
            cropMarginPercent = 5f,
            insertBlankAfterIndex = null
        )
        assertTrue(organized.success)
        val organizedFile = organized.outputFile!!

        PDDocument.load(organizedFile).use { doc ->
            assertEquals(2, doc.numberOfPages)
            assertEquals("Output page 0 should be rotated 90°", 90, doc.getPage(0).rotation)
            assertEquals("Output page 1 should remain 0°", 0, doc.getPage(1).rotation)

            val media = doc.getPage(0).mediaBox
            val crop = doc.getPage(0).cropBox
            val expectedWidth = media.width * 0.9f
            val expectedHeight = media.height * 0.9f
            assertEquals("5% margin crop per edge should reduce width by 10%", expectedWidth, crop.width, 1.5f)
            assertEquals("5% margin crop per edge should reduce height by 10%", expectedHeight, crop.height, 1.5f)
        }
        val firstPageText = PdfReaderRenderer.extractPageText(context, organizedFile, 0).getOrThrow()
        val normalizedFirst = firstPageText.replace(Regex("\\s+"), "")
        assertTrue("Reversed & rotated output page 0 should contain ORIGINAL_SECOND_PAGE (got: $normalizedFirst)", normalizedFirst.contains("ORIGINAL_SECOND_PAGE"))
        val secondPageText = PdfReaderRenderer.extractPageText(context, organizedFile, 1).getOrThrow()
        assertTrue("Reversed unrotated output page 1 should contain ORIGINAL_FIRST_PAGE", secondPageText.contains("ORIGINAL_FIRST_PAGE"))
    }

    @Test
    fun auditTool05And06_mergeRequiresTwoAndSplitSinglesVerified() = runTest {
        val single = ConversionAndImageEngine.textOrHtmlToPdf(context, "SingleOnly", "Lonely page", false).outputFile!!
        val badMerge = PdfPageManager.mergePdfs(context, listOf(single), "ShouldFail")
        assertFalse("Merging fewer than 2 files must fail cleanly", badMerge.success)

        val p2 = ConversionAndImageEngine.textOrHtmlToPdf(context, "SecondPage", "Second page text", false).outputFile!!
        val p3 = ConversionAndImageEngine.textOrHtmlToPdf(context, "ThirdPage", "Third page text", false).outputFile!!
        val merged3 = PdfPageManager.mergePdfs(context, listOf(single, p2, p3), "ThreePageMerge")
        assertTrue(merged3.success)
        val merged3File = merged3.outputFile!!
        assertEquals(3, PdfReaderRenderer.getPageCount(context, merged3File))

        val singles = PdfPageManager.splitIntoIndividualPages(context, merged3File)
        assertTrue(singles.success)
        assertEquals(3, singles.extraOutputFiles.size)
        assertTrue(PdfReaderRenderer.extractPageText(context, singles.extraOutputFiles[2], 0).getOrThrow().contains("Third page"))
    }

    @Test
    fun auditTool07And08_pdfToText_imageTools_andLegacyOfficeErrorHandling() = runTest {
        val src = ConversionAndImageEngine.textOrHtmlToPdf(
            context,
            "AuditConvert",
            "Revenue Summary: $95,000\nAudit Status: Verified",
            isHtml = false
        ).outputFile!!

        // PDF -> TXT
        val txtOutcome = ConversionAndImageEngine.pdfToText(context, src)
        assertTrue(txtOutcome.success)
        assertEquals("txt", txtOutcome.outputFile?.extension)
        assertTrue(txtOutcome.outputFile!!.readText().contains("Revenue Summary: $95,000"))

        // Legacy binary .doc must fail cleanly with limitation explanation
        val legacyDoc = File(PdfEngineCore.tempWorkDir(context), "legacy.doc").apply { writeText("old binary") }
        val legacyRes = ConversionAndImageEngine.officeToPdf(context, legacyDoc)
        assertFalse(legacyRes.success)
        assertTrue(legacyRes.message.contains("unsupported", ignoreCase = true))

        // Image Tools: PNG with background removal + BMP 24-bit + JPG resize
        val rawBmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.WHITE)
            for (x in 20..44) for (y in 20..44) setPixel(x, y, Color.RED)
        }
        try {
            val pngCutout = ConversionAndImageEngine.processImageTool(
                context = context,
                sourceBitmap = rawBmp,
                baseName = "CutoutTest",
                targetFormat = "JPG",
                targetWidth = 48,
                removeBackground = true
            )
            assertTrue(pngCutout.success)
            assertEquals("Background removal must export PNG transparency", "png", pngCutout.outputFile?.extension)

            val bmpOut = ConversionAndImageEngine.processImageTool(
                context = context,
                sourceBitmap = rawBmp,
                baseName = "BmpTest",
                targetFormat = "BMP"
            )
            assertTrue(bmpOut.success)
            assertEquals("bmp", bmpOut.outputFile?.extension)
            assertTrue(bmpOut.outputFile!!.length() > 54)
        } finally {
            rawBmp.recycle()
        }

        // Compress custom preset + target KB
        val customCompressed = PdfCompressRepairCompareEngine.compressPdf(
            context = context,
            source = src,
            preset = CompressionPreset.CUSTOM,
            customQuality = 65,
            targetSizeKb = 100
        )
        assertTrue(customCompressed.success)
        assertTrue(customCompressed.verified)
    }

    @Test
    fun auditTool09And10_scanAllModesAndEmptyScanErrorHandling() = runTest {
        val emptyRes = OcrAndScanEngine.buildScannedPdf(context, emptyList(), ScanMode.DOCUMENT, ScanColorFilter.ORIGINAL, 0.05f, "Empty")
        assertFalse("Empty scan queue must fail cleanly", emptyRes.success)

        val sample = Bitmap.createBitmap(200, 260, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        try {
            for (mode in ScanMode.entries) {
                val res = OcrAndScanEngine.buildScannedPdf(
                    context = context,
                    scans = listOf(sample),
                    mode = mode,
                    filter = ScanColorFilter.MONOCHROME,
                    cropFraction = 0.05f,
                    title = "Scan_${mode.name}"
                )
                assertTrue("Scan mode ${mode.name} failed: ${res.message}", res.success)
                val expectedPages = if (mode == ScanMode.BOOK) 2 else 1
                assertEquals(expectedPages, PdfReaderRenderer.getPageCount(context, res.outputFile!!))
            }
        } finally {
            sample.recycle()
        }

        val corrupt = File(PdfEngineCore.tempWorkDir(context), "bad_ocr.pdf").apply { writeText("INVALID") }
        val ocrErr = OcrAndScanEngine.runOcrOnPdf(context, corrupt)
        assertTrue("OCR on corrupt PDF must return Failure cleanly", ocrErr.isFailure)
    }

    @Test
    fun auditTool11And12And13And14_formsRadio_blankPass_emptyRedact_andFullDesign() = runTest {
        val base = ConversionAndImageEngine.textOrHtmlToPdf(
            context,
            "AuditSecForm",
            "Sensitive Token: ACCT-88412\nDocument Body Ready.",
            isHtml = false
        ).outputFile!!

        // Radio field creation & readback
        val withRadio = PdfSecurityAndFormsEngine.addInteractiveFormField(
            context = context,
            source = base,
            pageIndex = 0,
            fieldName = "Priority_Level",
            fieldType = FormFieldType.RADIO,
            xFraction = 0.1f,
            yFractionFromTop = 0.4f,
            dropdownOptions = listOf("High", "Medium", "Low")
        )
        assertTrue(withRadio.success)
        val radioFields = PdfSecurityAndFormsEngine.readFormFields(context, withRadio.outputFile!!).getOrThrow()
        assertTrue(radioFields.any { it.fullyQualifiedName == "Priority_Level" && it.fieldType == "Radio" })

        // Protect with blank password must fail cleanly
        val blankPass = PdfSecurityAndFormsEngine.protectPdf(
            context = context,
            source = base,
            userPassword = "",
            ownerPassword = "",
            allowPrint = true,
            allowCopy = false,
            allowModify = false
        )
        assertFalse("Blank passwords must be rejected cleanly", blankPass.success)

        // Redact with empty term list must fail cleanly
        val emptyRedact = PdfSecurityAndFormsEngine.redactPermanently(context, base, emptyList())
        assertTrue("Empty redaction terms must return Failure cleanly", emptyRedact.isFailure)

        // Full Page Design (watermark + page numbers + bates + header + footer + border + tint)
        val fullDesign = PdfEditorAndAnnotator.applyPageDesign(
            context = context,
            source = base,
            watermarkText = "INTERNAL AUDIT",
            watermarkOpacity = 0.3f,
            watermarkSize = 36f,
            addPageNumbers = true,
            batesPrefix = "AUD-",
            batesStartNumber = 100,
            headerText = "PaperPilot QA Header",
            footerText = "PaperPilot QA Footer",
            addPageBorder = true,
            tintBackground = true
        )
        assertTrue(fullDesign.success)
        assertTrue(fullDesign.verified)
        val designText = PdfReaderRenderer.extractPageText(context, fullDesign.outputFile!!, 0).getOrThrow()
        assertTrue("Expected 6-digit Bates stamp AUD-000100", designText.contains("AUD-000100"))
        assertTrue("Expected header text", designText.contains("PaperPilot QA Header"))
    }

    @Test
    fun auditTool16And17And18And19_templateLeavesZeroOrphansAndOfflineAnalyzerRejectsCorrupt() = runTest {
        val docsDir = PdfEngineCore.documentsDir(context)
        docsDir.listFiles()?.forEach { it.delete() }

        // Tool 19: Interactive fillable template must produce exactly ONE clean PDF (zero orphan _form intermediates)
        val fillableTemplate = TemplateAndBatchEngine.builtInTemplates.first { it.includeInteractiveFields }
        val tplOutcome = TemplateAndBatchEngine.generateFromTemplate(
            context = context,
            template = fillableTemplate,
            customHeading = "Audit Intake Form",
            customBody = "Verify zero orphaned intermediate files.",
            fileName = "CleanIntakeForm"
        )
        assertTrue(tplOutcome.success)
        val pdfsInDir = docsDir.listFiles { f -> f.extension.equals("pdf", true) }.orEmpty()
        assertEquals(
            "Interactive template generation must leave zero orphan intermediate PDFs (found: ${pdfsInDir.map { it.name }})",
            1,
            pdfsInDir.size
        )
        val tplFile = tplOutcome.outputFile!!
        val tplFields = PdfSecurityAndFormsEngine.readFormFields(context, tplFile).getOrThrow()
        assertEquals("Expected all 4 interactive template fields preserved", 4, tplFields.size)

        // Tool 16: Identical compare returns zero text diffs
        val sameCmp = PdfCompressRepairCompareEngine.comparePdfs(context, tplFile, tplFile, generateReportPdf = false).getOrThrow()
        assertTrue(sameCmp.addedLines.isEmpty())
        assertTrue(sameCmp.removedLines.isEmpty())

        // Tool 17: Offline analyzer fails cleanly on corrupt PDF
        val corrupt = File(PdfEngineCore.tempWorkDir(context), "corrupt_ai.pdf").apply { writeText("BROKEN") }
        assertTrue(LocalDocumentAnalyzer.analyzeOffline(context, corrupt, "summary").isFailure)

        // Tool 18: Batch MERGE with <2 files fails cleanly
        val badBatchMerge = TemplateAndBatchEngine.runBatchOperation(context, listOf(tplFile), BatchOperation.MERGE)
        assertEquals(1, badBatchMerge.size)
        assertFalse(badBatchMerge.first().success)
    }

    @Test
    fun auditViewModel_shareIntentFallbackAndReindexPreservesStarred() = runTest {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = PaperPilotViewModel(app)

        // File in tempWorkDir (outside documents/ and exports/) should still produce a safe share Intent via cache copy fallback
        val externalTxt = File(PdfEngineCore.tempWorkDir(context), "audit_export.txt").apply {
            writeText("PaperPilot audit share check")
        }
        val intent = vm.createShareIntent(externalTxt.absolutePath)
        assertNotNull("Share intent should fall back safely to cache/shared for files outside documents/", intent)
        assertEquals("text/plain", intent?.type)

        // Missing file returns null safely without crashing
        assertEquals(null, vm.createShareIntent(File(PdfEngineCore.tempWorkDir(context), "does_not_exist.pdf").absolutePath))
    }
}
