package com.example.paperpilot.domain.model

import java.io.File

enum class SubscriptionTier(val label: String, val summary: String) {
    FREE("Free", "Reader, basic annotations, merge/split, compression, scanning & local files"),
    PREMIUM("Premium", "Advanced editor, batch tools, conversions, OCR, forms, security & cloud collab"),
    AI_ADDON("AI Add-on", "Chat with PDF, summaries, translation, flashcards, quizzes, mind maps & slides")
}

enum class ToolCategory(val title: String) {
    VIEW_EDIT("Read & Edit"),
    ORGANIZE("Organize & Design"),
    CONVERT_SCAN("Convert, Scan & OCR"),
    FORMS_SECURITY("Forms, Sign & Security"),
    AI_COLLAB("AI, Cloud, Batch & Image")
}

enum class PdfToolId(
    val title: String,
    val subtitle: String,
    val moduleNumber: Int,
    val category: ToolCategory,
    val tier: SubscriptionTier
) {
    PDF_READER("PDF Reader", "View, zoom, search, bookmarks & Read Aloud", 1, ToolCategory.VIEW_EDIT, SubscriptionTier.FREE),
    PDF_EDITOR("PDF Editor", "Add/edit text, images, links, headers & backgrounds", 2, ToolCategory.VIEW_EDIT, SubscriptionTier.PREMIUM),
    ANNOTATE_PDF("Annotate PDF", "Highlights, sticky notes, freehand ink, shapes & stamps", 8, ToolCategory.VIEW_EDIT, SubscriptionTier.FREE),
    ORGANIZE_PAGES("Organize Pages", "Reorder, rotate, crop, duplicate, reverse & delete", 3, ToolCategory.ORGANIZE, SubscriptionTier.PREMIUM),
    MERGE_PDF("Merge PDF", "Combine multiple PDFs in custom order", 3, ToolCategory.ORGANIZE, SubscriptionTier.FREE),
    SPLIT_PDF("Split PDF", "Split by page range or extract individual pages", 3, ToolCategory.ORGANIZE, SubscriptionTier.FREE),
    COMPRESS_PDF("Compress & Repair", "Standard/high/target size compression & PDF repair", 5, ToolCategory.ORGANIZE, SubscriptionTier.FREE),
    CONVERT_PDF("Convert PDF", "PDF ↔ Office (DOCX/XLSX/PPTX), Images, HTML, Text & PDF/A", 4, ToolCategory.CONVERT_SCAN, SubscriptionTier.PREMIUM),
    SCAN_TO_PDF("Scan to PDF", "CameraX document, ID card, book & business card scanner", 6, ToolCategory.CONVERT_SCAN, SubscriptionTier.FREE),
    OCR_PDF("OCR Recognition", "Searchable PDF text layer, extraction & confidence", 7, ToolCategory.CONVERT_SCAN, SubscriptionTier.PREMIUM),
    FILL_AND_SIGN("Fill & Sign", "Fill forms, draw/insert signatures, initials & dates", 9, ToolCategory.FORMS_SECURITY, SubscriptionTier.FREE),
    BULK_SIGN("Bulk Sign PDF", "Sign multiple PDFs with upload, draw, type, preview & ZIP", 9, ToolCategory.FORMS_SECURITY, SubscriptionTier.FREE),
    CREATE_FORM("Create Form", "Build fillable text, checkbox, radio, dropdown & sign fields", 9, ToolCategory.FORMS_SECURITY, SubscriptionTier.PREMIUM),
    PROTECT_PDF("Protect PDF", "AES encryption, passwords, permissions & metadata scrub", 10, ToolCategory.FORMS_SECURITY, SubscriptionTier.PREMIUM),
    REDACT_PDF("Redact PDF", "Permanent content removal with automated verification", 10, ToolCategory.FORMS_SECURITY, SubscriptionTier.PREMIUM),
    WATERMARK_DESIGN("Page Design", "Watermarks, page & Bates numbering, backgrounds & borders", 11, ToolCategory.ORGANIZE, SubscriptionTier.PREMIUM),
    COMPARE_PDF("Compare PDFs", "Side-by-side text & visual diff with Change Report", 12, ToolCategory.VIEW_EDIT, SubscriptionTier.PREMIUM),
    AI_ASSISTANT("AI Workspace", "Chat with PDF, summarize, translate, quiz, mind map & slides", 13, ToolCategory.AI_COLLAB, SubscriptionTier.AI_ADDON),
    LOCAL_FILES("File Manager", "Local files, SAF cloud providers, recents & favorites", 14, ToolCategory.AI_COLLAB, SubscriptionTier.FREE),
    BATCH_PROCESS("Batch Process", "Batch merge, convert, compress, watermark & OCR", 15, ToolCategory.AI_COLLAB, SubscriptionTier.PREMIUM),
    PDF_TEMPLATES("PDF Templates", "Editable letters, agreements, forms & business templates", 15, ToolCategory.AI_COLLAB, SubscriptionTier.FREE),
    IMAGE_TOOLS("Image Tools", "Compress, resize, convert & remove image backgrounds", 15, ToolCategory.AI_COLLAB, SubscriptionTier.PREMIUM),
    CLOUD_COLLAB("Cloud & Review", "Opt-in shared links, comments, reviews & bulk e-sign", 14, ToolCategory.AI_COLLAB, SubscriptionTier.PREMIUM)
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
    FILL_SIGN("Fill & Sign"),
    FORMS("Create Form"),
    REDACT("Redact"),
    DESIGN("Page Design")
}

enum class CompressionPreset(val label: String, val jpegQuality: Int, val maxImageDim: Int) {
    STANDARD("Standard", 78, 1600),
    HIGH("High Compression", 50, 1100),
    CUSTOM("Custom", 65, 1400)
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
    FREEHAND("Freehand"),
    RECTANGLE("Rectangle"),
    ARROW("Arrow"),
    STAMP_APPROVED("Approved Stamp"),
    STAMP_CONFIDENTIAL("Confidential Stamp"),
    TEXT_BOX("Text Box")
}

enum class FormFieldType(val label: String) {
    TEXT("Text Field"),
    CHECKBOX("Checkbox"),
    RADIO("Radio Group"),
    DROPDOWN("Dropdown"),
    SIGNATURE("Signature Field"),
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
    CHAT("Chat with PDF", "Ask grounded questions with page citations"),
    SUMMARY("Summarize", "Executive overview with key takeaways"),
    EXTRACT_POINTS("Key Points", "Extract action items, dates & entities"),
    EXPLAIN("Explain Simply", "Break down dense legal or technical sections"),
    TRANSLATE("Translate", "Translate document sections accurately"),
    NOTES("Study Notes", "Structured outline with headings & bullets"),
    FLASHCARDS("Flashcards", "Q&A revision cards with page references"),
    QUIZ("Practice Quiz", "Multiple-choice quiz with answer key"),
    MIND_MAP("Mind Map", "Hierarchical concept tree"),
    PRESENTATION("Slide Deck", "Slide-by-slide presentation outline")
}

enum class BatchOperation(val label: String) {
    CONVERT_DOCX("Convert to Word (.docx)"),
    COMPRESS("Compress All PDFs"),
    WATERMARK("Apply Watermark to All"),
    RENAME_PREFIX("Rename Files with Prefix"),
    PAGE_NUMBERS("Add Page Numbers to All"),
    MERGE("Merge All into One PDF"),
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
    val outputFile: File? = null
)

data class IntegrityReport(
    val validHeader: Boolean,
    val pageCount: Int,
    val isEncrypted: Boolean,
    val issuesFound: List<String>,
    val repairedFile: File? = null
)
