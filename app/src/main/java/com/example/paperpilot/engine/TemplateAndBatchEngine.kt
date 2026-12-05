package com.example.paperpilot.engine

import android.content.Context
import android.graphics.Bitmap
import com.example.paperpilot.domain.model.BatchItemReport
import com.example.paperpilot.domain.model.BatchOperation
import com.example.paperpilot.domain.model.CompressionPreset
import com.example.paperpilot.domain.model.FormFieldType
import com.example.paperpilot.domain.model.PdfTemplateSpec
import com.example.paperpilot.domain.model.ProcessingOutcome
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Modules 19 (Batch Processing), 20 (PDF Templates), and Starter Sample Document Seeder.
 */
object TemplateAndBatchEngine {

    val builtInTemplates: List<PdfTemplateSpec> = listOf(
        PdfTemplateSpec(
            id = "tpl_report",
            title = "Executive Report",
            category = "Report",
            description = "Structured analytical report with KPI highlights and executive summary.",
            defaultHeading = "QUARTERLY PERFORMANCE REPORT",
            defaultBody = "Prepared By: Strategy & Operations\nPeriod: Q4 2026\n\n1. Executive Summary\nOperational efficiency increased by 28% after migrating document workflows to offline-first local processing.\n\n2. Key Performance Metrics\n- Documents Processed Locally: 14,820\n- Average Compression Savings: 44%\n- Redaction Verification Pass Rate: 100%",
            includeInteractiveFields = false,
            templateGroup = "Business"
        ),
        PdfTemplateSpec(
            id = "tpl_invoice",
            title = "Commercial Invoice",
            category = "Invoice",
            description = "Itemized client invoice with payment terms, tax subtotal, and billing fields.",
            defaultHeading = "INVOICE #PP-2026-0104",
            defaultBody = "Billed To: Horizon Systems Ltd.\nIssue Date: December 5, 2026  |  Due Date: January 4, 2027\n\nLine Items:\n1. Document Infrastructure Consulting (40 hrs) — $6,000.00\n2. Offline Security & Redaction Audit — $2,400.00\nSubtotal: $8,400.00  |  Tax (0%): $0.00  |  Total Due: $8,400.00\n\nPayment Terms: Net 30 via Wire or ACH.",
            includeInteractiveFields = true,
            templateGroup = "Business"
        ),
        PdfTemplateSpec(
            id = "tpl_service_agreement",
            title = "Contract & NDA",
            category = "Contract",
            description = "Commercial confidentiality agreement with interactive signature and date fields.",
            defaultHeading = "MUTUAL NON-DISCLOSURE AGREEMENT",
            defaultBody = "1. Purpose: Both parties wish to explore a commercial software partnership while safeguarding proprietary designs and source materials.\n\n2. Confidentiality: Confidential information shall remain strictly private for three (3) years from the effective date.\n\n3. Ownership & Return: All shared documents remain the sole property of the disclosing party.",
            includeInteractiveFields = true,
            templateGroup = "Business"
        ),
        PdfTemplateSpec(
            id = "tpl_business_letter",
            title = "Business Letter",
            category = "Letter",
            description = "Formal executive correspondence with sender block, subject, and sign-off.",
            defaultHeading = "EXECUTIVE CORRESPONDENCE",
            defaultBody = "Date: December 5, 2026\nTo: Operations Director\nSubject: Q1 Architecture Milestone Approval\n\nDear Operations Team,\n\nWe are pleased to confirm that the PaperPilot local-first document infrastructure has passed all security, reliability, and archival validation checks.\n\nSincerely,\nAlex Rivera\nPrincipal Systems Architect",
            includeInteractiveFields = false,
            templateGroup = "Business"
        ),
        PdfTemplateSpec(
            id = "tpl_project_report",
            title = "Research & Lab Report",
            category = "Education",
            description = "Academic research outline with abstract, methodology, findings, and references.",
            defaultHeading = "ACADEMIC RESEARCH & PROJECT REPORT",
            defaultBody = "Course / Department: Computer Systems Engineering\nAbstract: Evaluation of local-first PDF rendering and on-device OCR pipelines.\n\n1. Methodology\nBenchmark testing across multi-page technical PDFs with automated text-layer verification.\n\n2. Findings\nOn-device processing eliminates upload latency while preserving 100% document confidentiality.",
            includeInteractiveFields = false,
            templateGroup = "Education"
        ),
        PdfTemplateSpec(
            id = "tpl_study_notes",
            title = "Lecture Study Guide",
            category = "Education",
            description = "Clean revision sheet with key definitions, formulas, and self-check questions.",
            defaultHeading = "COURSE STUDY GUIDE & REVISION NOTES",
            defaultBody = "Module: Distributed Systems & Local-First Software\n\nKey Concepts:\n- Atomic non-destructive file pipelines prevent corruption.\n- Content-stream redaction removes underlying data rather than masking.\n\nReview Questions:\n1. Why is output verification critical after PDF mutation?\n2. How does an invisible OCR text layer preserve scanned page fidelity?",
            includeInteractiveFields = false,
            templateGroup = "Education"
        ),
        PdfTemplateSpec(
            id = "tpl_resume",
            title = "Professional Resume",
            category = "Personal",
            description = "Clean ATS-friendly curriculum vitae with experience, skills, and education sections.",
            defaultHeading = "JORDAN TAYLOR — SENIOR SOFTWARE ARCHITECT",
            defaultBody = "Location: Austin, TX  |  Portfolio: paperpilot.app\n\nSUMMARY\nPrincipal cross-platform engineer specializing in Kotlin, Jetpack Compose, C# WinUI 3, and high-reliability document systems.\n\nEXPERIENCE\nLead Systems Engineer (2023–Present)\n- Architected offline-first PDF editing, OCR, and verified redaction pipelines.\n\nSKILLS\nKotlin, C#, .NET 8, Jetpack Compose, WinUI 3, PDFBox, ML Kit, SQLite, Room.",
            includeInteractiveFields = false,
            templateGroup = "Personal"
        ),
        PdfTemplateSpec(
            id = "tpl_client_intake",
            title = "Personal Application Form",
            category = "Personal",
            description = "Fillable application & intake form with text, date, checkbox, and signature fields.",
            defaultHeading = "APPLICATION & INTAKE FORM",
            defaultBody = "Complete the interactive form fields below locally on your device and sign electronically.",
            includeInteractiveFields = true,
            templateGroup = "Personal"
        )
    )

    suspend fun generateFromTemplate(
        context: Context,
        template: PdfTemplateSpec,
        customHeading: String,
        customBody: String,
        fileName: String
    ): ProcessingOutcome = PdfEngineCore.runSafePdfPipeline(
        context = context,
        operationName = "Create from Template",
        sourceFile = null
    ) {
        val baseOut = PdfEngineCore.uniqueOutputFile(
            PdfEngineCore.documentsDir(context),
            fileName.ifBlank { template.title }
        )
        ConversionAndImageEngine.createStructuredTextPdf(
            outFile = baseOut,
            heading = customHeading.ifBlank { template.defaultHeading },
            lines = customBody.ifBlank { template.defaultBody }.lines()
        )
        var finalFile = baseOut
        if (template.includeInteractiveFields) {
            val f1 = PdfSecurityAndFormsEngine.addInteractiveFormField(context, finalFile, 0, "Full_Name", FormFieldType.TEXT, 0.08f, 0.62f)
            f1.outputFile?.let { finalFile = it }
            val f2 = PdfSecurityAndFormsEngine.addInteractiveFormField(context, finalFile, 0, "Effective_Date", FormFieldType.DATE, 0.54f, 0.62f)
            f2.outputFile?.let { finalFile = it }
            val f3 = PdfSecurityAndFormsEngine.addInteractiveFormField(context, finalFile, 0, "Terms_Accepted", FormFieldType.CHECKBOX, 0.08f, 0.72f)
            f3.outputFile?.let { finalFile = it }
            val f4 = PdfSecurityAndFormsEngine.addInteractiveFormField(context, finalFile, 0, "Authorized_Signature", FormFieldType.SIGNATURE, 0.08f, 0.84f)
            f4.outputFile?.let { finalFile = it }
            // Keep clean single output
            if (finalFile != baseOut) baseOut.delete()
        }
        val pages = PdfEngineCore.verifyOutputPdf(finalFile)
        ProcessingOutcome(
            success = true,
            operationName = "Create from Template",
            outputFile = finalFile,
            outputBytes = finalFile.length(),
            message = "Generated '${finalFile.name}' from ${template.title} ($pages page(s)).",
            verified = true
        )
    }

    /**
     * Module 19: Batch Processing across multiple selected PDFs with per-file progress & error isolation.
     */
    suspend fun runBatchOperation(
        context: Context,
        files: List<File>,
        operation: BatchOperation,
        watermarkText: String = "CONFIDENTIAL",
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): List<BatchItemReport> = withContext(Dispatchers.IO) {
        PdfEngineCore.ensureInitialized(context)
        if (files.isEmpty()) return@withContext emptyList()

        if (operation == BatchOperation.MERGE) {
            val outcome = PdfPageManager.mergePdfs(context, files, "Batch_Merged", onProgress)
            return@withContext listOf(
                BatchItemReport(
                    fileName = "${files.size} files -> Batch_Merged",
                    success = outcome.success,
                    detail = outcome.message,
                    outputFile = outcome.outputFile
                )
            )
        }

        val reports = mutableListOf<BatchItemReport>()
        files.forEachIndexed { idx, file ->
            onProgress((idx + 0.2f) / files.size, "Processing ${file.name} (${idx + 1}/${files.size})...")
            val report = when (operation) {
                BatchOperation.CONVERT_DOCX -> {
                    val res = ConversionAndImageEngine.pdfToDocx(context, file)
                    BatchItemReport(file.name, res.success, res.message, res.outputFile)
                }
                BatchOperation.COMPRESS -> {
                    val res = PdfCompressRepairCompareEngine.compressPdf(context, file, CompressionPreset.STANDARD)
                    BatchItemReport(file.name, res.success, res.message, res.outputFile)
                }
                BatchOperation.WATERMARK -> {
                    val res = PdfEditorAndAnnotator.applyPageDesign(context, file, watermarkText = watermarkText.ifBlank { "CONFIDENTIAL" })
                    BatchItemReport(file.name, res.success, res.message, res.outputFile)
                }
                BatchOperation.RENAME_PREFIX -> {
                    val cleanPrefix = watermarkText.trim().ifBlank { "Batch" }.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
                    val out = PdfEngineCore.uniqueOutputFile(
                        PdfEngineCore.documentsDir(context),
                        "${cleanPrefix}_${idx + 1}_${file.nameWithoutExtension}"
                    )
                    file.copyTo(out, overwrite = false)
                    PdfEngineCore.verifyOutputPdf(out)
                    BatchItemReport(file.name, true, "Saved renamed copy as ${out.name}", out)
                }
                BatchOperation.PAGE_NUMBERS -> {
                    val res = PdfEditorAndAnnotator.applyPageDesign(context, file, addPageNumbers = true)
                    BatchItemReport(file.name, res.success, res.message, res.outputFile)
                }
                BatchOperation.CONVERT_PNG -> {
                    val bmp = PdfReaderRenderer.renderPageBitmap(file, 0, 1080).getOrNull()
                    if (bmp != null) {
                        val out = PdfEngineCore.uniqueOutputFile(PdfEngineCore.exportsDir(context), "${file.nameWithoutExtension}_p1", "png")
                        FileOutputStream(out).use { bmp.compress(Bitmap.CompressFormat.PNG, 95, it) }
                        bmp.recycle()
                        BatchItemReport(file.name, true, "Exported page 1 to ${out.name}", out)
                    } else {
                        BatchItemReport(file.name, false, "Could not render PDF page to PNG")
                    }
                }
                BatchOperation.OCR_EXTRACT -> {
                    val ocr = OcrAndScanEngine.runOcrOnPdf(context, file, createSearchablePdf = false, extractTextFile = true)
                    ocr.fold(
                        onSuccess = { docRes ->
                            val chars = docRes.pages.sumOf { it.recognizedText.length }
                            BatchItemReport(file.name, true, "OCR extracted $chars chars (avg ${(docRes.averageConfidence * 100).toInt()}% confidence)", docRes.exportedTextFile)
                        },
                        onFailure = { err ->
                            BatchItemReport(file.name, false, err.localizedMessage ?: "OCR failed")
                        }
                    )
                }
                BatchOperation.MERGE -> BatchItemReport(file.name, true, "Handled above")
            }
            reports.add(report)
        }
        onProgress(1f, "Batch complete (${reports.count { it.success }}/${reports.size} succeeded)")
        reports
    }

    /**
     * Generates clean initial workspace PDFs on first launch if workspace is empty,
     * allowing immediate testing of every PDF engine tool without external files.
     */
    suspend fun seedInitialWorkspaceDocumentsIfEmpty(context: Context): List<File> = withContext(Dispatchers.IO) {
        PdfEngineCore.ensureInitialized(context)
        val docsDir = PdfEngineCore.documentsDir(context)
        val existing = docsDir.listFiles { f -> f.extension.equals("pdf", true) }.orEmpty()
        if (existing.isNotEmpty()) return@withContext existing.toList()

        val created = mutableListOf<File>()
        val guideFile = File(docsDir, "PaperPilot_Workspace_Guide.pdf")
        PDDocument().use { doc ->
            // Page 1
            val p1 = PDPage(PDRectangle.A4)
            doc.addPage(p1)
            PDPageContentStream(doc, p1).use { cs ->
                cs.setNonStrokingColor(23, 17, 63)
                cs.addRect(0f, p1.mediaBox.height - 92f, p1.mediaBox.width, 92f)
                cs.fill()

                cs.setNonStrokingColor(255, 255, 255)
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA_BOLD, 22f)
                cs.newLineAtOffset(42f, p1.mediaBox.height - 48f)
                cs.showText("PaperPilot")
                cs.endText()

                cs.setNonStrokingColor(199, 195, 255)
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 11f)
                cs.newLineAtOffset(42f, p1.mediaBox.height - 70f)
                cs.showText("One Workspace. Every PDF Tool.  |  Local-First Commercial PDF Suite")
                cs.endText()

                val lines = listOf(
                    "1. Architecture Overview",
                    "PaperPilot executes PDF reading, editing, page organization, compression, conversion,",
                    "scanning, OCR, interactive forms, AES encryption, and verified redaction locally on device.",
                    "",
                    "2. Verified Permanent Redaction",
                    "Try redacting the test token: CONFIDENTIAL-ACCOUNT-9941 from this document.",
                    "PaperPilot strips the underlying text stream, scrubs metadata, and verifies zero matches remain.",
                    "",
                    "3. Opt-In AI Workspace & Collaboration",
                    "Use the AI Workspace to summarize this document, generate study flashcards, or ask questions",
                    "with page citations. Nothing is transmitted until you explicitly confirm consent."
                )
                var y = p1.mediaBox.height - 132f
                cs.setNonStrokingColor(24, 28, 42)
                lines.forEach { line ->
                    val isHeading = line.startsWith("1.") || line.startsWith("2.") || line.startsWith("3.")
                    cs.beginText()
                    cs.setFont(if (isHeading) PDType1Font.HELVETICA_BOLD else PDType1Font.HELVETICA, if (isHeading) 12.5f else 10.5f)
                    cs.newLineAtOffset(42f, y)
                    cs.showText(line)
                    cs.endText()
                    y -= if (isHeading) 20f else 16f
                }
            }
            // Page 2
            val p2 = PDPage(PDRectangle.A4)
            doc.addPage(p2)
            PDPageContentStream(doc, p2).use { cs ->
                cs.setNonStrokingColor(81, 70, 199)
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA_BOLD, 16f)
                cs.newLineAtOffset(42f, p2.mediaBox.height - 54f)
                cs.showText("Page 2 — Reliability & Privacy Specification")
                cs.endText()

                val bullets = listOf(
                    "- Original files are preserved non-destructively unless explicitly overwritten.",
                    "- Every workflow validates input headers, reports progress, verifies output, and cleans temp files.",
                    "- Guest Mode enables full offline local PDF productivity with zero mandatory sign-in.",
                    "- Quarterly Review Budget: $48,500 | Release Target: Q1 2027 | Status: Approved."
                )
                var y = p2.mediaBox.height - 94f
                cs.setNonStrokingColor(24, 28, 42)
                bullets.forEach { b ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 10.5f)
                    cs.newLineAtOffset(42f, y)
                    cs.showText(b)
                    cs.endText()
                    y -= 20f
                }
            }
            doc.documentInformation.title = "PaperPilot Workspace Guide"
            doc.documentInformation.author = "PaperPilot Engineering"
            doc.save(guideFile)
        }
        created.add(guideFile)

        val ndaResult = generateFromTemplate(
            context = context,
            template = builtInTemplates[2],
            customHeading = builtInTemplates[2].defaultHeading,
            customBody = builtInTemplates[2].defaultBody,
            fileName = "Sample_Service_Agreement_Fillable"
        )
        ndaResult.outputFile?.let { created.add(it) }
        created
    }
}
