package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.example.paperpilot.ads.AdMobConfig
import com.example.paperpilot.ads.PaperPilotAdManager
import com.example.paperpilot.domain.model.AnnotationTool
import com.example.paperpilot.domain.model.BatchOperation
import com.example.paperpilot.domain.model.CompressionPreset
import com.example.paperpilot.domain.model.FormFieldType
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
import java.util.zip.ZipFile

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PaperPilotEngineRobolectricTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        PdfEngineCore.ensureInitialized(context)
        // Clean documents & exports dirs before each test for deterministic isolation
        PdfEngineCore.documentsDir(context).listFiles()?.forEach { it.delete() }
        PdfEngineCore.exportsDir(context).listFiles()?.forEach { it.delete() }
    }

    @Test
    fun seedDocuments_createsValidMultiPagePdfAndExtractsText() = runTest {
        val seeded = TemplateAndBatchEngine.seedInitialWorkspaceDocumentsIfEmpty(context)
        assertTrue("Expected seeded workspace documents", seeded.size >= 2)
        val guide = seeded.first { it.name.contains("Workspace_Guide") }
        assertEquals(2, PdfReaderRenderer.getPageCount(context, guide))

        val extracted = PdfReaderRenderer.extractAllTextWithPageMarkers(context, guide).getOrThrow()
        assertTrue(extracted.contains("PaperPilot"))
        assertTrue(extracted.contains("CONFIDENTIAL-ACCOUNT-9941"))
        assertTrue(extracted.contains("[Page 1]"))
        assertTrue(extracted.contains("[Page 2]"))
    }

    @Test
    fun editAnnotateAndFindReplace_updatesPdfNonDestructively() = runTest {
        val src = ConversionAndImageEngine.textOrHtmlToPdf(
            context,
            "EditSource",
            "Hello OriginalToken world in PaperPilot.",
            isHtml = false
        ).outputFile!!
        val originalSize = src.length()

        val added = PdfEditorAndAnnotator.addFormattedText(
            context = context,
            source = src,
            pageIndex = 0,
            text = "Added Bold Annotation Line",
            xFraction = 0.1f,
            yFractionFromTop = 0.4f,
            fontSize = 14f,
            fontChoice = PdfEditorAndAnnotator.FontChoice.HELVETICA,
            bold = true,
            italic = false,
            underline = true,
            hyperlinkUrl = "https://paperpilot.app"
        )
        assertTrue(added.success)
        assertNotNull(added.outputFile)
        assertEquals("Original file must remain untouched", originalSize, src.length())

        val replaced = PdfEditorAndAnnotator.findAndReplaceStreamText(
            context,
            added.outputFile!!,
            "OriginalToken",
            "UpdatedToken"
        )
        assertTrue(replaced.success)
        val textAfter = PdfReaderRenderer.extractAllTextWithPageMarkers(context, replaced.outputFile!!).getOrThrow()
        assertTrue(textAfter.contains("UpdatedToken"))
        assertFalse(textAfter.contains("OriginalToken"))

        val annotated = PdfEditorAndAnnotator.applyAnnotation(
            context,
            replaced.outputFile!!,
            0,
            AnnotationTool.STAMP_APPROVED,
            "Reviewed by QA",
            0.2f,
            0.6f
        )
        assertTrue(annotated.success)
        assertTrue(annotated.verified)
    }

    @Test
    fun mergeSplitAndOrganizePages_handlesMultiPageOperations() = runTest {
        val docA = ConversionAndImageEngine.textOrHtmlToPdf(context, "DocA", "Alpha Page Content", false).outputFile!!
        val docB = ConversionAndImageEngine.textOrHtmlToPdf(context, "DocB", "Beta Page Content", false).outputFile!!

        val merged = PdfPageManager.mergePdfs(context, listOf(docA, docB), "CombinedAB")
        assertTrue(merged.success)
        assertEquals(2, PdfReaderRenderer.getPageCount(context, merged.outputFile!!))

        val splitRange = PdfPageManager.splitByRange(context, merged.outputFile!!, 2, 2)
        assertTrue(splitRange.success)
        assertEquals(1, PdfReaderRenderer.getPageCount(context, splitRange.outputFile!!))
        val splitText = PdfReaderRenderer.extractAllTextWithPageMarkers(context, splitRange.outputFile!!).getOrThrow()
        assertTrue(splitText.contains("Beta"))

        val organized = PdfPageManager.organizePages(
            context,
            merged.outputFile!!,
            listOf(1, 0),
            mapOf(1 to 90),
            0.05f,
            1
        )
        assertTrue(organized.success)
        assertEquals(3, PdfReaderRenderer.getPageCount(context, organized.outputFile!!))
    }

    @Test
    fun permanentRedaction_stripsSensitiveTokensAndVerifiesZeroRemaining() = runTest {
        val src = ConversionAndImageEngine.textOrHtmlToPdf(
            context,
            "SensitiveDoc",
            "Client Name: Jane Doe\nAccount Number: SECRET-SSN-5521\nStatus: Active",
            isHtml = false
        ).outputFile!!

        val audit = PdfSecurityAndFormsEngine.redactPermanently(
            context = context,
            source = src,
            sensitiveTerms = listOf("SECRET-SSN-5521", "Jane Doe"),
            scrubMetadata = true
        ).getOrThrow()

        assertTrue("Redaction audit must verify zero remaining occurrences", audit.verifiedClean)
        assertEquals(0, audit.remainingOccurrences)
        assertTrue(audit.metadataScrubbed)

        val extractedAfter = PdfReaderRenderer.extractAllTextWithPageMarkers(context, audit.outputFile).getOrThrow()
        assertFalse(extractedAfter.contains("SECRET-SSN-5521"))
        assertFalse(extractedAfter.contains("Jane Doe"))
    }

    @Test
    fun protectAndUnlockPdf_encryptsWithAes128AndRestoresWithPassword() = runTest {
        val src = ConversionAndImageEngine.textOrHtmlToPdf(
            context,
            "ConfidentialPlan",
            "Top secret architecture roadmap",
            isHtml = false
        ).outputFile!!

        val protectedOut = PdfSecurityAndFormsEngine.protectPdf(
            context = context,
            source = src,
            userPassword = "PilotUser2026!",
            ownerPassword = "PilotOwner2026!",
            allowPrint = true,
            allowCopy = false,
            allowModify = false,
            scrubMetadata = true
        )
        assertTrue(protectedOut.success)
        assertNotNull(protectedOut.outputFile)

        // Wrong password should fail cleanly
        val wrongUnlock = PdfSecurityAndFormsEngine.unlockPdf(context, protectedOut.outputFile!!, "WrongPass")
        assertFalse(wrongUnlock.success)

        // Correct password succeeds and preserves content
        val unlocked = PdfSecurityAndFormsEngine.unlockPdf(context, protectedOut.outputFile!!, "PilotUser2026!")
        assertTrue(unlocked.success)
        val unlockedText = PdfReaderRenderer.extractAllTextWithPageMarkers(context, unlocked.outputFile!!).getOrThrow()
        assertTrue(unlockedText.contains("roadmap"))
    }

    @Test
    fun formsAndSignature_createsInteractiveFieldsAndFillsWithAudit() = runTest {
        val tpl = TemplateAndBatchEngine.builtInTemplates.first { it.includeInteractiveFields }
        val generated = TemplateAndBatchEngine.generateFromTemplate(
            context = context,
            template = tpl,
            customHeading = tpl.defaultHeading,
            customBody = tpl.defaultBody,
            fileName = "InteractiveFormTest"
        )
        assertTrue(generated.success)
        val fields = PdfSecurityAndFormsEngine.readFormFields(context, generated.outputFile!!).getOrThrow()
        assertTrue("Expected interactive AcroForm fields", fields.size >= 3)

        val sigBmp = Bitmap.createBitmap(200, 60, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.TRANSPARENT)
            setPixel(10, 30, Color.BLUE)
        }
        val signed = PdfSecurityAndFormsEngine.fillFormAndSign(
            context = context,
            source = generated.outputFile!!,
            fieldValues = mapOf("Full_Name" to "Alex Rivera", "Effective_Date" to "2026-12-05"),
            signatureBitmap = sigBmp,
            signerName = "Alex Rivera",
            initials = "AR",
            includeDate = true,
            signPageIndex = 0
        )
        sigBmp.recycle()
        assertTrue(signed.success)
        assertTrue(signed.verified)
    }

    @Test
    fun conversions_ooxmlDocxXlsxPptxAndPdfA_produceValidPackages() = runTest {
        val src = ConversionAndImageEngine.textOrHtmlToPdf(
            context,
            "QuarterlyReport",
            "Revenue: 120000\nExpenses: 45000\nNet: 75000",
            isHtml = false
        ).outputFile!!

        val docx = ConversionAndImageEngine.pdfToDocx(context, src)
        assertTrue(docx.success)
        ZipFile(docx.outputFile!!).use { zf ->
            assertNotNull(zf.getEntry("word/document.xml"))
            assertNotNull(zf.getEntry("[Content_Types].xml"))
        }

        val xlsx = ConversionAndImageEngine.pdfToXlsx(context, src)
        assertTrue(xlsx.success)
        ZipFile(xlsx.outputFile!!).use { zf ->
            assertNotNull(zf.getEntry("xl/worksheets/sheet1.xml"))
        }

        val pptx = ConversionAndImageEngine.pdfToPptx(context, src)
        assertTrue(pptx.success)
        ZipFile(pptx.outputFile!!).use { zf ->
            assertNotNull(zf.getEntry("ppt/slides/slide1.xml"))
        }

        // Round-trip DOCX back to PDF
        val roundTripPdf = ConversionAndImageEngine.officeToPdf(context, docx.outputFile!!)
        assertTrue(roundTripPdf.success)
        val roundText = PdfReaderRenderer.extractAllTextWithPageMarkers(context, roundTripPdf.outputFile!!).getOrThrow()
        assertTrue(roundText.contains("Revenue"))

        val pdfA = ConversionAndImageEngine.pdfToPdfA(context, src)
        assertTrue(pdfA.success)
        val props = PdfReaderRenderer.inspectProperties(context, pdfA.outputFile!!).getOrThrow()
        assertTrue(props.isPdfA)
    }

    @Test
    fun compareCompressRepairAndBatch_handleValidAndMalformedInputsSafely() = runTest {
        val v1 = ConversionAndImageEngine.textOrHtmlToPdf(context, "SpecV1", "Clause One\nBudget: 10000", false).outputFile!!
        val v2 = ConversionAndImageEngine.textOrHtmlToPdf(context, "SpecV2", "Clause One\nBudget: 15000\nClause Two Added", false).outputFile!!

        val cmp = PdfCompressRepairCompareEngine.comparePdfs(context, v1, v2, generateReportPdf = true).getOrThrow()
        assertTrue(cmp.addedLines.any { it.contains("15000") || it.contains("Clause Two") })
        assertTrue(cmp.removedLines.any { it.contains("10000") })
        assertNotNull(cmp.reportPdf)

        val compressed = PdfCompressRepairCompareEngine.compressPdf(context, v1, CompressionPreset.STANDARD)
        assertTrue(compressed.success)

        // Malformed file must fail gracefully without crashing
        val corruptFile = File(PdfEngineCore.documentsDir(context), "corrupt_test.pdf").apply {
            writeText("NOT_A_VALID_PDF_HEADER_DATA")
        }
        val integrity = PdfCompressRepairCompareEngine.validateAndRepairPdf(context, corruptFile, attemptRepair = true).getOrThrow()
        assertFalse(integrity.validHeader)
        assertTrue(integrity.issuesFound.isNotEmpty())

        // Batch error isolation: valid doc succeeds even when corrupt doc is in the same queue
        val batchResults = TemplateAndBatchEngine.runBatchOperation(
            context = context,
            files = listOf(v1, corruptFile),
            operation = BatchOperation.WATERMARK,
            watermarkText = "QA-VERIFIED"
        )
        assertEquals(2, batchResults.size)
        assertTrue("Valid document in batch must succeed", batchResults[0].success)
        assertFalse("Malformed document in batch must fail cleanly", batchResults[1].success)
    }

    @Test
    fun equalSectionSplit_allLocalTemplates_batchPageNumbers_andImageWatermark() = runTest {
        assertEquals("Expected all 8 local templates across Business, Education & Personal", 8, TemplateAndBatchEngine.builtInTemplates.size)
        val groups = TemplateAndBatchEngine.builtInTemplates.map { it.templateGroup }.toSet()
        assertTrue(groups.containsAll(listOf("Business", "Education", "Personal")))
        val generatedFiles = mutableListOf<File>()
        TemplateAndBatchEngine.builtInTemplates.forEach { tpl ->
            val out = TemplateAndBatchEngine.generateFromTemplate(
                context,
                tpl,
                tpl.defaultHeading,
                tpl.defaultBody,
                "Tpl_${tpl.id}"
            )
            assertTrue("Template ${tpl.title} should generate cleanly", out.success)
            generatedFiles.add(out.outputFile!!)
        }

        // Merge 4 templates into a 4-page PDF and split into 2 equal sections
        val merged4 = PdfPageManager.mergePdfs(context, generatedFiles.take(4), "FourPageMerged")
        assertTrue(merged4.success)
        assertEquals(4, PdfReaderRenderer.getPageCount(context, merged4.outputFile!!))

        val sections = PdfPageManager.splitIntoEqualSections(context, merged4.outputFile!!, 2)
        assertTrue(sections.success)
        assertEquals(2, sections.extraOutputFiles.size)
        assertEquals(2, PdfReaderRenderer.getPageCount(context, sections.extraOutputFiles[0]))
        assertEquals(2, PdfReaderRenderer.getPageCount(context, sections.extraOutputFiles[1]))

        // Batch page numbers
        val numbered = TemplateAndBatchEngine.runBatchOperation(
            context,
            sections.extraOutputFiles,
            BatchOperation.PAGE_NUMBERS
        )
        assertEquals(2, numbered.size)
        assertTrue(numbered.all { it.success })

        // Image watermark + rotation angle
        val logoBmp = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.MAGENTA) }
        val designed = PdfEditorAndAnnotator.applyPageDesign(
            context = context,
            source = sections.extraOutputFiles[0],
            watermarkText = "PAPERPILOT",
            watermarkOpacity = 0.25f,
            watermarkAngleDeg = 35f,
            watermarkImage = logoBmp,
            addPageNumbers = true,
            batesPrefix = "PP-"
        )
        logoBmp.recycle()
        assertTrue(designed.success)
        assertTrue(designed.verified)
    }

    @Test
    fun offlineDocumentAnalyzer_extractsSummaryKeywordsAndAnswersWithoutInternet() = runTest {
        val doc = ConversionAndImageEngine.textOrHtmlToPdf(
            context,
            "OfflinePolicyDoc",
            "1. EXECUTIVE SUMMARY\nPaperPilot runs offline-first document processing locally on Android and Windows.\n- Quarterly Budget Allocation: $48,500 approved.\n- Permanent redaction removes sensitive content streams cleanly.",
            isHtml = false
        ).outputFile!!

        val report = LocalDocumentAnalyzer.analyzeOffline(context, doc, "budget redaction").getOrThrow()
        assertTrue(report.wordCount > 15)
        assertTrue(report.extractiveSummary.isNotEmpty())
        assertTrue(report.topKeywords.isNotEmpty())
        assertNotNull(report.queryAnswer)
        assertTrue(report.queryAnswer!!.contains("48,500") || report.queryAnswer!!.contains("redaction"))
    }

    @Test
    fun adMobConfigAndFrequencyPolicy_enforcesTestIdsZeroRestrictedSurfacesAndCaps() {
        assertTrue("Development builds must default to official Google test IDs", AdMobConfig.IS_TEST_MODE)
        assertTrue(AdMobConfig.appId.startsWith("ca-app-pub-3940256099942544~"))
        assertFalse(AdMobConfig.isPlacementAllowed("PDF_CANVAS"))
        assertFalse(AdMobConfig.isPlacementAllowed("SCANNER"))
        assertFalse(AdMobConfig.isPlacementAllowed("SIGNING"))
        assertFalse(AdMobConfig.isPlacementAllowed("SECURITY_REDACTION"))
        assertTrue(AdMobConfig.isPlacementAllowed("HOME_DASHBOARD"))
        assertTrue(AdMobConfig.isPlacementAllowed("FILES_LIST"))

        // Interstitial frequency cap & offline / security guards
        assertFalse(PaperPilotAdManager.shouldShowInterstitial(1, 500_000L, 0L, isOnline = true, isSecuritySensitive = false))
        assertTrue(PaperPilotAdManager.shouldShowInterstitial(3, 500_000L, 0L, isOnline = true, isSecuritySensitive = false))
        assertFalse(PaperPilotAdManager.shouldShowInterstitial(3, 500_000L, 0L, isOnline = false, isSecuritySensitive = false))
        assertFalse(PaperPilotAdManager.shouldShowInterstitial(3, 500_000L, 0L, isOnline = true, isSecuritySensitive = true))
        assertFalse(PaperPilotAdManager.shouldShowInterstitial(6, 550_000L, 500_000L, isOnline = true, isSecuritySensitive = false))
    }

    @Test
    fun splitByFileSize_batchConvertDocx_batchRename_andOcrTxtExport_verifyOutputs() = runTest {
        val p1 = ConversionAndImageEngine.textOrHtmlToPdf(context, "PartOne", "First page financial summary data " + "A".repeat(400), false).outputFile!!
        val p2 = ConversionAndImageEngine.textOrHtmlToPdf(context, "PartTwo", "Second page operational audit data " + "B".repeat(400), false).outputFile!!
        val merged = PdfPageManager.mergePdfs(context, listOf(p1, p2), "MultiPageSizeSplit").outputFile!!

        // Tool 6: Split by file size
        val sizeSplit = PdfPageManager.splitByMaxFileSize(context, merged, maxSizeKb = 16)
        assertTrue(sizeSplit.success)
        assertTrue(sizeSplit.verified)
        assertTrue("Expected at least 1 split output PDF", sizeSplit.extraOutputFiles.isNotEmpty())

        // Tool 19: Batch Convert to Word (.docx)
        val docxBatch = TemplateAndBatchEngine.runBatchOperation(
            context = context,
            files = listOf(p1, p2),
            operation = BatchOperation.CONVERT_DOCX
        )
        assertEquals(2, docxBatch.size)
        assertTrue(docxBatch.all { it.success && it.outputFile?.extension == "docx" })

        // Tool 19: Batch Rename with Prefix
        val renameBatch = TemplateAndBatchEngine.runBatchOperation(
            context = context,
            files = listOf(p1, p2),
            operation = BatchOperation.RENAME_PREFIX,
            watermarkText = "Q4Final"
        )
        assertEquals(2, renameBatch.size)
        assertTrue(renameBatch.all { it.success && it.outputFile?.name?.startsWith("Q4Final_") == true })

        // Tool 10: OCR TXT file export
        val ocrPages = listOf(
            com.example.paperpilot.domain.model.OcrPageResult(
                pageIndex = 0,
                recognizedText = "Scanned Invoice Total: $4,200",
                blockCount = 2,
                estimatedConfidence = 0.94f,
                detectedTables = emptyList()
            )
        )
        val txtFile = OcrAndScanEngine.exportOcrTextToTxt(context, "ScannedInvoice", ocrPages)
        assertTrue(txtFile.exists())
        assertEquals("txt", txtFile.extension)
        assertTrue(txtFile.readText().contains("Scanned Invoice Total: $4,200"))
    }

    @Test
    fun guestModeCompleteToolChecklist_htmlToPdfAndMetadataScrub_verifyAll22ToolIds() = runTest {
        val allTools = com.example.paperpilot.domain.model.PdfToolId.entries
        assertEquals("Expected all 23 PdfToolId modules covering 20 core + extra tools", 23, allTools.size)
        val required = listOf(
            com.example.paperpilot.domain.model.PdfToolId.PDF_READER,
            com.example.paperpilot.domain.model.PdfToolId.PDF_EDITOR,
            com.example.paperpilot.domain.model.PdfToolId.ANNOTATE_PDF,
            com.example.paperpilot.domain.model.PdfToolId.ORGANIZE_PAGES,
            com.example.paperpilot.domain.model.PdfToolId.MERGE_PDF,
            com.example.paperpilot.domain.model.PdfToolId.SPLIT_PDF,
            com.example.paperpilot.domain.model.PdfToolId.COMPRESS_PDF,
            com.example.paperpilot.domain.model.PdfToolId.CONVERT_PDF,
            com.example.paperpilot.domain.model.PdfToolId.SCAN_TO_PDF,
            com.example.paperpilot.domain.model.PdfToolId.OCR_PDF,
            com.example.paperpilot.domain.model.PdfToolId.FILL_AND_SIGN,
            com.example.paperpilot.domain.model.PdfToolId.BULK_SIGN,
            com.example.paperpilot.domain.model.PdfToolId.CREATE_FORM,
            com.example.paperpilot.domain.model.PdfToolId.PROTECT_PDF,
            com.example.paperpilot.domain.model.PdfToolId.REDACT_PDF,
            com.example.paperpilot.domain.model.PdfToolId.WATERMARK_DESIGN,
            com.example.paperpilot.domain.model.PdfToolId.COMPARE_PDF,
            com.example.paperpilot.domain.model.PdfToolId.AI_ASSISTANT,
            com.example.paperpilot.domain.model.PdfToolId.CLOUD_COLLAB,
            com.example.paperpilot.domain.model.PdfToolId.BATCH_PROCESS,
            com.example.paperpilot.domain.model.PdfToolId.PDF_TEMPLATES,
            com.example.paperpilot.domain.model.PdfToolId.IMAGE_TOOLS,
            com.example.paperpilot.domain.model.PdfToolId.LOCAL_FILES
        )
        assertTrue(allTools.containsAll(required))

        // Additional tool: HTML to PDF in Guest Mode (zero sign-in required)
        val htmlPdf = ConversionAndImageEngine.textOrHtmlToPdf(
            context = context,
            title = "GuestHtmlBrief",
            rawContent = "<h1>PaperPilot Guest Brief</h1><p>Online-enabled and cloud-ready with zero mandatory login.</p>",
            isHtml = true
        )
        assertTrue(htmlPdf.success)
        assertNotNull(htmlPdf.outputFile)

        // Additional tool: Metadata Scrubbing
        val scrubbed = PdfSecurityAndFormsEngine.scrubMetadataOnly(context, htmlPdf.outputFile!!)
        assertTrue(scrubbed.success)
        assertTrue(scrubbed.verified)
        val props = PdfReaderRenderer.inspectProperties(context, scrubbed.outputFile!!).getOrThrow()
        assertEquals("Unspecified", props.author)
        assertEquals("None", props.subject)
    }
}
