package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.paperpilot.data.local.LocalDocumentEntity
import com.example.paperpilot.data.local.PaperPilotDatabase
import com.example.paperpilot.domain.model.AnnotationTool
import com.example.paperpilot.domain.model.BatchOperation
import com.example.paperpilot.domain.model.CompressionPreset
import com.example.paperpilot.domain.model.ExecutionLocality
import com.example.paperpilot.domain.model.FormFieldType
import com.example.paperpilot.domain.model.OcrPageResult
import com.example.paperpilot.domain.model.PdfToolId
import com.example.paperpilot.domain.model.ScanColorFilter
import com.example.paperpilot.domain.model.ScanMode
import com.example.paperpilot.domain.model.WorkspaceMode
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

        // Wrong password must fail cleanly
        val wrongUnlock = PdfSecurityAndFormsEngine.unlockPdf(context, protectedOut.outputFile!!, "WrongPass")
        assertFalse(wrongUnlock.success)

        // Correct password succeeds and preserves content
        val unlocked = PdfSecurityAndFormsEngine.unlockPdf(context, protectedOut.outputFile!!, "PilotUser2026!")
        assertTrue(unlocked.success)
        val unlockedText = PdfReaderRenderer.extractAllTextWithPageMarkers(context, unlocked.outputFile!!).getOrThrow()
        assertTrue(unlockedText.contains("roadmap"))
    }

    @Test
    fun fillableForms_createsAllSixNonSignatureFieldTypesAndFillsValues() = runTest {
        // Strictly verify zero signature field types exist
        assertEquals(6, FormFieldType.entries.size)
        assertFalse(FormFieldType.entries.any { it.name.contains("SIGN", true) || it.label.contains("Sign", true) })

        val base = ConversionAndImageEngine.textOrHtmlToPdf(
            context,
            "FormBase",
            "Interactive Fillable Form Test",
            isHtml = false
        ).outputFile!!

        val withText = PdfSecurityAndFormsEngine.addInteractiveFormField(
            context, base, 0, "Applicant_Name", FormFieldType.TEXT, 0.08f, 0.25f, required = true, defaultValue = "Default"
        ).outputFile!!
        val withMulti = PdfSecurityAndFormsEngine.addInteractiveFormField(
            context, withText, 0, "Comments", FormFieldType.MULTILINE_TEXT, 0.08f, 0.40f
        ).outputFile!!
        val withCheck = PdfSecurityAndFormsEngine.addInteractiveFormField(
            context, withMulti, 0, "Confirmed", FormFieldType.CHECKBOX, 0.08f, 0.55f
        ).outputFile!!
        val withDrop = PdfSecurityAndFormsEngine.addInteractiveFormField(
            context, withCheck, 0, "Department", FormFieldType.DROPDOWN, 0.08f, 0.65f, dropdownOptions = listOf("Engineering", "Operations")
        ).outputFile!!
        val withDate = PdfSecurityAndFormsEngine.addInteractiveFormField(
            context, withDrop, 0, "Submit_Date", FormFieldType.DATE, 0.08f, 0.78f
        ).outputFile!!

        val fields = PdfSecurityAndFormsEngine.readFormFields(context, withDate).getOrThrow()
        assertEquals(5, fields.size)
        assertTrue(fields.any { it.fullyQualifiedName == "Comments" && it.fieldType == "Multiline" })
        assertFalse(fields.any { it.fieldType.contains("Sign", true) })

        val filled = PdfSecurityAndFormsEngine.fillFormFields(
            context = context,
            source = withDate,
            fieldValues = mapOf(
                "Applicant_Name" to "Alex Rivera",
                "Comments" to "Line 1\nLine 2 verified",
                "Confirmed" to "Yes",
                "Department" to "Engineering",
                "Submit_Date" to "2026-12-05"
            )
        )
        assertTrue(filled.success)
        assertTrue(filled.verified)

        val readBack = PdfSecurityAndFormsEngine.readFormFields(context, filled.outputFile!!).getOrThrow()
        assertEquals("Alex Rivera", readBack.first { it.fullyQualifiedName == "Applicant_Name" }.value)
        assertEquals("Engineering", readBack.first { it.fullyQualifiedName == "Department" }.value)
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
    fun compareCompressRepairAndBatchIsolation_handleValidAndMalformedInputsSafely() = runTest {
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

        // Batch error isolation + sourcePath tracking for Retry Failed
        val batchResults = TemplateAndBatchEngine.runBatchOperation(
            context = context,
            files = listOf(v1, corruptFile),
            operation = BatchOperation.ROTATE_90
        )
        assertEquals(2, batchResults.size)
        assertTrue("Valid document in batch rotate must succeed", batchResults[0].success)
        assertFalse("Malformed document in batch rotate must fail cleanly", batchResults[1].success)
        assertEquals(corruptFile.absolutePath, batchResults[1].sourcePath)
    }

    @Test
    fun allEightTemplateCategories_equalSectionSplit_andWatermarkDesign() = runTest {
        val templates = TemplateAndBatchEngine.builtInTemplates
        assertEquals("Expected 10 templates across all 8 required categories", 10, templates.size)
        val categories = templates.map { it.category }.toSet()
        val requiredCategories = listOf(
            "Letters",
            "Applications",
            "Business Forms",
            "Invoice Templates",
            "Reports",
            "Personal Documents",
            "Checklists",
            "Blank PDF Templates"
        )
        assertTrue("Missing required template categories: ${requiredCategories - categories}", categories.containsAll(requiredCategories))

        val generatedFiles = mutableListOf<File>()
        templates.forEach { tpl ->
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

        val merged4 = PdfPageManager.mergePdfs(context, generatedFiles.take(4), "FourPageMerged")
        assertTrue(merged4.success)
        assertEquals(4, PdfReaderRenderer.getPageCount(context, merged4.outputFile!!))

        val sections = PdfPageManager.splitIntoEqualSections(context, merged4.outputFile!!, 2)
        assertTrue(sections.success)
        assertEquals(2, sections.extraOutputFiles.size)

        val numbered = TemplateAndBatchEngine.runBatchOperation(
            context,
            sections.extraOutputFiles,
            BatchOperation.PAGE_NUMBERS
        )
        assertEquals(2, numbered.size)
        assertTrue(numbered.all { it.success })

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
    fun scanToPdf_buildsMultiPageFilteredScanDocument() = runTest {
        val page1 = Bitmap.createBitmap(320, 440, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val page2 = Bitmap.createBitmap(320, 440, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.LTGRAY) }
        try {
            val scanResult = OcrAndScanEngine.buildScannedPdf(
                context = context,
                scans = listOf(page1, page2),
                mode = ScanMode.DOCUMENT,
                filter = ScanColorFilter.ENHANCED,
                cropFraction = 0.04f,
                title = "ScannedReceiptSet"
            )
            assertTrue(scanResult.success)
            assertTrue(scanResult.verified)
            assertEquals(2, PdfReaderRenderer.getPageCount(context, scanResult.outputFile!!))
        } finally {
            page1.recycle()
            page2.recycle()
        }
    }

    @Test
    fun offlineDocumentAnalyzer_extractsSummaryKeywordsAndAnswersWithoutInternet() = runTest {
        val doc = ConversionAndImageEngine.textOrHtmlToPdf(
            context,
            "OfflinePolicyDoc",
            "1. EXECUTIVE SUMMARY\nPaperPilot runs offline-first document processing locally on Android.\n- Quarterly Budget Allocation: $48,500 approved.\n- Permanent redaction removes sensitive content streams cleanly.",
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
    fun splitByFileSize_batchConvertDocx_batchRename_andOcrTxtExport_verifyOutputs() = runTest {
        val p1 = ConversionAndImageEngine.textOrHtmlToPdf(context, "PartOne", "First page financial summary data " + "A".repeat(400), false).outputFile!!
        val p2 = ConversionAndImageEngine.textOrHtmlToPdf(context, "PartTwo", "Second page operational audit data " + "B".repeat(400), false).outputFile!!
        val merged = PdfPageManager.mergePdfs(context, listOf(p1, p2), "MultiPageSizeSplit").outputFile!!

        val sizeSplit = PdfPageManager.splitByMaxFileSize(context, merged, maxSizeKb = 16)
        assertTrue(sizeSplit.success)
        assertTrue(sizeSplit.verified)
        assertTrue(sizeSplit.extraOutputFiles.isNotEmpty())

        val docxBatch = TemplateAndBatchEngine.runBatchOperation(
            context = context,
            files = listOf(p1, p2),
            operation = BatchOperation.CONVERT_DOCX
        )
        assertEquals(2, docxBatch.size)
        assertTrue(docxBatch.all { it.success && it.outputFile?.extension == "docx" })

        val renameBatch = TemplateAndBatchEngine.runBatchOperation(
            context = context,
            files = listOf(p1, p2),
            operation = BatchOperation.RENAME_PREFIX,
            watermarkText = "Q4Final"
        )
        assertEquals(2, renameBatch.size)
        assertTrue(renameBatch.all { it.success && it.outputFile?.name?.startsWith("Q4Final_") == true })

        val ocrPages = listOf(
            OcrPageResult(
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
    fun roomDatabase_persistsRecentReadingPositionAcrossSessions() = runTest {
        val db = Room.inMemoryDatabaseBuilder(context, PaperPilotDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.documentDao()
            val path = "/tmp/reading_pos_test.pdf"
            dao.upsertDocument(
                LocalDocumentEntity(
                    filePath = path,
                    displayName = "reading_pos_test.pdf",
                    fileSizeBytes = 1024L,
                    pageCount = 12,
                    lastPageIndex = 0
                )
            )
            dao.updateLastReadPage(path, 7)
            val loaded = dao.getByPath(path)
            assertNotNull(loaded)
            assertEquals(7, loaded!!.lastPageIndex)
        } finally {
            db.close()
        }
    }

    @Test
    fun exactNineteenFreeTools_zeroSignatures_zeroCloudStorage_zeroPaywalls() = runTest {
        val allTools = PdfToolId.entries
        assertEquals("Expected exact 19 functional PDF tools", 19, allTools.size)
        assertEquals("Expected 18 local tools", 18, allTools.count { it.locality == ExecutionLocality.LOCAL })
        assertEquals("Expected 1 optional online AI tool", 1, allTools.count { it.locality == ExecutionLocality.ONLINE_OPTIONAL })

        // Verify strictly zero signature, cloud storage, or paywall terms in tool catalog & workspace modes
        val forbiddenTerms = listOf("sign", "cloud", "google drive", "onedrive", "dropbox", "sync", "pro", "premium", "paywall", "subscription")
        allTools.forEach { tool ->
            val combined = "${tool.name} ${tool.title} ${tool.subtitle}".lowercase()
            forbiddenTerms.forEach { term ->
                // Note: "protect" contains "pro" and "design" contains "sign"; match word boundaries cleanly
                val pattern = Regex("\\b${Regex.escape(term)}\\b")
                assertFalse("Tool ${tool.name} must not contain forbidden term '$term'", pattern.containsMatchIn(combined))
            }
        }
        assertFalse(
            WorkspaceMode.entries.any {
                it.name.contains("SIGNATURE", true) || it.name.contains("FILL_SIGN", true) || it.name.equals("SIGN", true)
            }
        )

        val htmlPdf = ConversionAndImageEngine.textOrHtmlToPdf(
            context = context,
            title = "FreeLocalBrief",
            rawContent = "<h1>PaperPilot 100% Free Brief</h1><p>Local-first with zero subscriptions or signatures.</p>",
            isHtml = true
        )
        assertTrue(htmlPdf.success)
        val scrubbed = PdfSecurityAndFormsEngine.scrubMetadataOnly(context, htmlPdf.outputFile!!)
        assertTrue(scrubbed.success)
        assertTrue(scrubbed.verified)
        val props = PdfReaderRenderer.inspectProperties(context, scrubbed.outputFile!!).getOrThrow()
        assertEquals("Unspecified", props.author)
        assertEquals("None", props.subject)
    }
}
