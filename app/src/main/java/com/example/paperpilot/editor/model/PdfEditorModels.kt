package com.example.paperpilot.editor.model

import com.example.paperpilot.domain.model.AnnotationTool
import com.example.paperpilot.engine.PdfEditorAndAnnotator
import java.io.File
import java.util.UUID

/**
 * 8 professional top-level editor ribbon tabs matching the PaperPilot Studio design.
 */
enum class EditorTab(val label: String) {
    HOME("Home"),
    COMMENT("Comment"),
    EDIT("Edit"),
    CONVERT("Convert"),
    PAGE("Page"),
    PROTECT("Protect"),
    FORM("Form"),
    TOOLS("Tools")
}

/**
 * Active interaction tool on the PDF canvas.
 */
enum class EditorToolMode(val label: String) {
    SELECT("Select"),
    HAND("Hand"),
    EDIT_ALL("Edit All"),
    ADD_TEXT("Add Text"),
    INSERT_IMAGE("Add Image"),
    HIGHLIGHT("Highlight"),
    UNDERLINE("Underline"),
    STRIKETHROUGH("Strikethrough"),
    PEN("Pen"),
    RECTANGLE("Shape"),
    ARROW("Arrow"),
    TEXT_COMMENT("Text Comment"),
    STICKY_NOTE("Sticky Note"),
    STAMP_APPROVED("Approved Stamp"),
    STAMP_CONFIDENTIAL("Confidential Stamp")
}

enum class TextBlockOrigin(val badge: String) {
    NATIVE_PDF("PDF Text"),
    OCR_DETECTED("OCR Text"),
    USER_ADDED("Added Text")
}

enum class ImageOrigin(val badge: String) {
    NATIVE_PDF("PDF Image"),
    USER_ADDED("Inserted Image"),
    SIGNATURE("Signature")
}

enum class ImageResizeCorner {
    TOP_START,
    TOP_END,
    BOTTOM_START,
    BOTTOM_END
}

enum class EditorTextAlignment(val label: String) {
    LEFT("Left"),
    CENTER("Center"),
    RIGHT("Right")
}

/**
 * Represents a selectable, editable text block on a PDF page.
 * All coordinates are normalized (0f..1f) relative to page width & height (origin top-left).
 */
data class EditableTextBlock(
    val id: String = "txt_${UUID.randomUUID().toString().take(8)}",
    val pageIndex: Int,
    val originalText: String,
    val text: String,
    val origin: TextBlockOrigin,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val origX: Float = x,
    val origY: Float = y,
    val origWidth: Float = width,
    val origHeight: Float = height,
    val fontChoice: PdfEditorAndAnnotator.FontChoice = PdfEditorAndAnnotator.FontChoice.HELVETICA,
    val fontSize: Float = 14f,
    val colorArgb: Int = 0xFF17113F.toInt(),
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val alignment: EditorTextAlignment = EditorTextAlignment.LEFT,
    val hyperlinkUrl: String = "",
    val isModified: Boolean = false,
    val isDeleted: Boolean = false
)

/**
 * Represents an independently selectable image object on a PDF page.
 * Selecting an image never selects underlying text blocks.
 */
data class EditableImageObject(
    val id: String = "img_${UUID.randomUUID().toString().take(8)}",
    val pageIndex: Int,
    val xObjectName: String? = null,
    val origin: ImageOrigin,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val origX: Float = x,
    val origY: Float = y,
    val origWidth: Float = width,
    val origHeight: Float = height,
    val aspectRatio: Float = 1f,
    val lockAspectRatio: Boolean = true,
    val rotationDeg: Float = 0f,
    val replacementImagePath: String? = null,
    val isModified: Boolean = false,
    val isDeleted: Boolean = false
)

/**
 * Represents an interactive annotation drawn or placed on a PDF page.
 */
data class EditableAnnotation(
    val id: String = "ann_${UUID.randomUUID().toString().take(8)}",
    val pageIndex: Int,
    val tool: AnnotationTool,
    val x: Float,
    val y: Float,
    val width: Float,
    val height: Float,
    val colorArgb: Int = 0xFFFACC15.toInt(),
    val strokeWidthPt: Float = 2.5f,
    val noteText: String = "",
    val freehandPoints: List<Pair<Float, Float>> = emptyList()
)

/**
 * Inspection summary of a single PDF page produced by [com.example.paperpilot.editor.engine.PdfObjectInspector].
 */
data class PageInspectionResult(
    val pageIndex: Int,
    val pageWidthPt: Float,
    val pageHeightPt: Float,
    val textBlocks: List<EditableTextBlock>,
    val imageObjects: List<EditableImageObject>,
    val isScannedPage: Boolean,
    val nativeCharCount: Int,
    val linksCount: Int
)

/**
 * Immutable snapshot for multi-step Undo / Redo across the entire editing session.
 */
data class EditorSessionSnapshot(
    val textBlocksByPage: Map<Int, List<EditableTextBlock>>,
    val imagesByPage: Map<Int, List<EditableImageObject>>,
    val annotationsByPage: Map<Int, List<EditableAnnotation>>,
    val selectedTextId: String?,
    val selectedImageId: String?,
    val selectedAnnotationId: String?
)

/**
 * Result of saving edits back into a verified PDF file.
 */
data class EditorSaveResult(
    val success: Boolean,
    val outputFile: File? = null,
    val pagesModified: Int = 0,
    val textEditsApplied: Int = 0,
    val imageEditsApplied: Int = 0,
    val annotationsApplied: Int = 0,
    val message: String
)

/**
 * Preset color palette for text and annotation contextual pickers.
 */
object EditorColorPalette {
    val textColors: List<Pair<String, Int>> = listOf(
        "Deep Navy" to 0xFF17113F.toInt(),
        "Charcoal" to 0xFF1F2937.toInt(),
        "Indigo" to 0xFF5146C7.toInt(),
        "Royal Blue" to 0xFF2563EB.toInt(),
        "Crimson" to 0xFFDC2626.toInt(),
        "Amber" to 0xFFD97706.toInt(),
        "Emerald" to 0xFF16A34A.toInt(),
        "Violet" to 0xFF7C3AED.toInt()
    )

    val annotationColors: List<Pair<String, Int>> = listOf(
        "Sun Yellow" to 0xFFFACC15.toInt(),
        "Coral Red" to 0xFFEF4444.toInt(),
        "Sky Blue" to 0xFF3B82F6.toInt(),
        "Mint Green" to 0xFF22C55E.toInt(),
        "Indigo" to 0xFF5146C7.toInt(),
        "Tangerine" to 0xFFF97316.toInt(),
        "Lavender" to 0xFFA855F7.toInt(),
        "Slate" to 0xFF334155.toInt()
    )
}
