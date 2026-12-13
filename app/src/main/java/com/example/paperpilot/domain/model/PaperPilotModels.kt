package com.example.paperpilot.domain.model

import java.io.File

/**
 * Clearly indicates whether each tool executes 100% locally on device
 * or uses an explicitly consented optional Online AI service.
 * All 19 tools are completely free with zero subscriptions, paywalls, or locks.
 */
enum class ExecutionLocality(val label: String) {
    LOCAL("Local"),
    ONLINE_OPTIONAL("Online AI")
}

enum class ToolCategory(val title: String) {
    VIEW_EDIT("Read & Edit"),
    ORGANIZE("Organize & Design"),
    CONVERT_SCAN("Convert, Scan & OCR"),
    FORMS_SECURITY("Forms & Security"),
    AI_FILES_BATCH("AI, Files & Batch")
}

enum class PdfToolId(
    val title: String,
    val subtitle: String,
    val moduleNumber: Int,
    val category: ToolCategory,
    val locality: ExecutionLocality
) {
    PDF_READER("PDF Reader", "Render, zoom, fit width/page, search, bookmarks & print", 1, ToolCategory.VIEW_EDIT, ExecutionLocality.LOCAL),
    PDF_EDITOR("PDF Editor", "Add/edit text, fonts, images, links, undo/redo & export", 2, ToolCategory.VIEW_EDIT, ExecutionLocality.LOCAL),
    ANNOTATE_PDF("Annotate PDF", "Highlight, underline, ink pen, notes, shapes & arrows", 3, ToolCategory.VIEW_EDIT, ExecutionLocality.LOCAL),
    ORGANIZE_PAGES("Organize Pages", "Reorder, rotate, delete, extract, insert & duplicate pages", 4, ToolCategory.ORGANIZE, ExecutionLocality.LOCAL),
    MERGE_PDF("Merge PDF", "Combine multiple PDFs in custom order safely", 5, ToolCategory.ORGANIZE, ExecutionLocality.LOCAL),
    SPLIT_PDF("Split PDF", "Split by page ranges, equal groups, or individual pages", 6, ToolCategory.ORGANIZE, ExecutionLocality.LOCAL),
    COMPRESS_PDF("Compress PDF", "High quality, balanced, or small file optimization", 7, ToolCategory.ORGANIZE, ExecutionLocality.LOCAL),
    CONVERT_PDF("Convert PDF", "PDF ↔ DOCX, XLSX, PPTX, JPG, PNG, Text & HTML", 8, ToolCategory.CONVERT_SCAN, ExecutionLocality.LOCAL),
    SCAN_TO_PDF("Scan to PDF", "Camera scanner, auto/manual crop, filters & multi-page PDF", 9, ToolCategory.CONVERT_SCAN, ExecutionLocality.LOCAL),
    OCR_PDF("OCR", "Recognize text from scans/images & create searchable PDFs", 10, ToolCategory.CONVERT_SCAN, ExecutionLocality.LOCAL),
    CREATE_FORM("Create Fillable Forms", "Add text, multiline, checkbox, radio, dropdown & date fields", 11, ToolCategory.FORMS_SECURITY, ExecutionLocality.LOCAL),
    PROTECT_PDF("Protect PDF", "AES-128 password encryption, permissions & unlock", 12, ToolCategory.FORMS_SECURITY, ExecutionLocality.LOCAL),
    REDACT_PDF("Redact PDF", "Permanent content stream removal with verification audit", 13, ToolCategory.FORMS_SECURITY, ExecutionLocality.LOCAL),
    WATERMARK_DESIGN("Watermark & Page Number", "Text/image watermarks, headers, footers & numbering", 14, ToolCategory.ORGANIZE, ExecutionLocality.LOCAL),
    COMPARE_PDF("Compare PDF", "Detect page, text & visual differences with summary report", 15, ToolCategory.VIEW_EDIT, ExecutionLocality.LOCAL),
    AI_ASSISTANT("AI PDF Assistant", "Summarize, ask questions, explain & extract key info", 16, ToolCategory.AI_FILES_BATCH, ExecutionLocality.ONLINE_OPTIONAL),
    LOCAL_FILES("Local File Manager", "Browse local PDFs, folders, sort, favorites & history", 17, ToolCategory.AI_FILES_BATCH, ExecutionLocality.LOCAL),
    BATCH_PROCESS("Batch Processing", "Batch merge, compress, convert, watermark & rotate", 18, ToolCategory.AI_FILES_BATCH, ExecutionLocality.LOCAL),
    PDF_TEMPLATES("PDF Templates", "Letters, invoices, reports, applications, checklists & blank", 19, ToolCategory.AI_FILES_BATCH, ExecutionLocality.LOCAL),
    BULK_SIGN_PDF("Bulk Sign PDF", "Upload, draw or type signatures & batch sign multiple PDFs", 20, ToolCategory.FORMS_SECURITY, ExecutionLocality.LOCAL)
}

enum class ReaderViewMode(val label: String) {
    SINGLE_PAGE("Single Page"),
    CONTINUOUS("Continuous"),
    TWO_PAGE("Two-Page")
}

enum class WorkspaceMode(val label: String) {
    READ("Read"),
    EDIT("Edit"),
    ANNOTATE("Annotate"),
    FORMS("Fillable Forms"),
    REDACT("Redact"),
    DESIGN("Watermark & Numbers")
}

enum class CompressionPreset(val label: String, val jpegQuality: Int, val maxImageDim: Int) {
    STANDARD("Balanced", 76, 1500),
    HIGH("Small File", 48, 1050),
    CUSTOM("High Quality / Custom", 88, 1800)
}

enum class ScanMode(val label: String, val description: String) {
    DOCUMENT("Document", "Full-page A4 scan with auto framing"),
    ID_CARD("ID Card", "Front & back placed cleanly on one page"),
    BOOK("Book Mode", "Dual-page spread split into two pages"),
    BUSINESS_CARD("Business Card", "Compact contact card scan + OCR ready")
}

enum class ScanColorFilter(val label: String) {
    ORIGINAL("Color"),
    ENHANCED("Enhanced"),
    GRAYSCALE("Grayscale"),
    MONOCHROME("B&W Crisp")
}

enum class AnnotationTool(val label: String) {
    HIGHLIGHT("Highlight"),
    UNDERLINE("Underline"),
    STRIKETHROUGH("Strikethrough"),
    STICKY_NOTE("Sticky Note"),
    FREEHAND("Pen / Freehand"),
    PENCIL("Pencil"),
    RECTANGLE("Rectangle"),
    CIRCLE("Circle"),
    ARROW("Arrow"),
    LINE("Line"),
    STAMP_APPROVED("Approved Stamp"),
    STAMP_CONFIDENTIAL("Confidential Stamp"),
    TEXT_BOX("Text Comment")
}

/**
 * Tool 11 — Create Fillable Forms (strictly zero signature fields).
 */
enum class FormFieldType(val label: String) {
    TEXT("Text Field"),
    MULTILINE_TEXT("Multiline Field"),
    CHECKBOX("Checkbox"),
    RADIO("Radio Buttons"),
    DROPDOWN("Dropdown List"),
    DATE("Date Field")
}

enum class ConversionTarget(val label: String, val extension: String, val mimeType: String) {
    TO_DOCX("PDF to Word (.docx)", "docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
    TO_XLSX("PDF to Excel (.xlsx)", "xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"),
    TO_PPTX("PDF to PowerPoint (.pptx)", "pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation"),
    TO_JPG("PDF to JPG Images", "jpg", "image/jpeg"),
    TO_PNG("PDF to PNG Images", "png", "image/png"),
    TO_PDFA("PDF to PDF/A-1b", "pdf", "application/pdf"),
    IMAGES_TO_PDF("Images to PDF", "pdf", "application/pdf"),
    TEXT_TO_PDF("Text to PDF", "pdf", "application/pdf"),
    HTML_TO_PDF("HTML to PDF", "pdf", "application/pdf"),
    OFFICE_TO_PDF("Office (DOCX/XLSX/PPTX) to PDF", "pdf", "application/pdf")
}

enum class AiWorkspaceAction(val label: String, val description: String) {
    CHAT("Ask PDF", "Ask grounded questions with page citations"),
    SUMMARY("Summarize", "Executive overview with key takeaways"),
    EXTRACT_POINTS("Extract Info", "Extract key facts, dates, names & entities"),
    EXPLAIN("Explain Text", "Break down dense legal or technical sections"),
    TRANSLATE("Translate", "Translate document sections accurately"),
    NOTES("Structured Summary", "Structured outline with headings & bullets"),
    FLASHCARDS("Study Cards", "Q&A revision cards with page references"),
    QUIZ("Practice Quiz", "Multiple-choice quiz with answer key"),
    MIND_MAP("Topic Outline", "Hierarchical concept tree"),
    PRESENTATION("Slide Outline", "Slide-by-slide presentation outline")
}

enum class BatchOperation(val label: String) {
    MERGE("Merge Selected PDFs"),
    COMPRESS("Compress Multiple PDFs"),
    CONVERT_DOCX("Convert Multiple PDFs to Word (.docx)"),
    WATERMARK("Apply Watermark in Batch"),
    ROTATE_90("Rotate Selected PDFs 90° Clockwise"),
    PAGE_NUMBERS("Add Page Numbers in Batch"),
    RENAME_PREFIX("Rename Files with Prefix"),
    CONVERT_PNG("Export First Pages as PNG"),
    OCR_EXTRACT("Batch OCR Text Extraction")
}

data class DocumentProperties(
    val fileName: String,
    val filePath: String,
    val fileSizeBytes: Long,
    val pageCount: Int,
    val title: String,
    val author: String,
    val subject: String,
    val creator: String,
    val producer: String,
    val isEncrypted: Boolean,
    val isPdfA: Boolean,
    val sha256Short: String,
    val bookmarks: List<PdfBookmarkItem>,
    val linksCount: Int,
    val attachments: List<String>
)

data class PdfBookmarkItem(
    val title: String,
    val pageIndex: Int
)

data class SearchMatch(
    val pageIndex: Int,
    val snippet: String,
    val matchCount: Int
)

data class ProcessingOutcome(
    val success: Boolean,
    val operationName: String,
    val outputFile: File? = null,
    val extraOutputFiles: List<File> = emptyList(),
    val inputBytes: Long = 0L,
    val outputBytes: Long = 0L,
    val message: String,
    val limitations: List<String> = emptyList(),
    val verified: Boolean = false
)

data class RedactionAuditReport(
    val targetTerms: List<String>,
    val pagesProcessed: Int,
    val remainingOccurrences: Int,
    val metadataScrubbed: Boolean,
    val verifiedClean: Boolean,
    val outputFile: File
)

data class PdfComparisonReport(
    val leftName: String,
    val rightName: String,
    val leftPageCount: Int,
    val rightPageCount: Int,
    val addedLines: List<String>,
    val removedLines: List<String>,
    val pageVisualDiffPercent: Map<Int, Float>,
    val reportPdf: File? = null
)

data class OcrPageResult(
    val pageIndex: Int,
    val recognizedText: String,
    val blockCount: Int,
    val estimatedConfidence: Float,
    val detectedTables: List<List<String>>
)

data class OcrDocumentResult(
    val pages: List<OcrPageResult>,
    val averageConfidence: Float,
    val searchablePdf: File?,
    val languageLabel: String,
    val exportedTextFile: File? = null
)

data class FormFieldValue(
    val fullyQualifiedName: String,
    val fieldType: String,
    val value: String,
    val options: List<String> = emptyList(),
    val readOnly: Boolean = false
)

data class PdfTemplateSpec(
    val id: String,
    val title: String,
    val category: String,
    val description: String,
    val defaultHeading: String,
    val defaultBody: String,
    val includeInteractiveFields: Boolean,
    val templateGroup: String = "Business"
)

data class BatchItemReport(
    val fileName: String,
    val success: Boolean,
    val detail: String,
    val outputFile: File? = null,
    val sourcePath: String? = null
)

data class IntegrityReport(
    val validHeader: Boolean,
    val pageCount: Int,
    val isEncrypted: Boolean,
    val issuesFound: List<String>,
    val repairedFile: File? = null
)
