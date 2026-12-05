package com.example.paperpilot.domain.model

import android.graphics.Color

enum class BulkSignStep(val index: Int, val shortLabel: String, val title: String) {
    SELECT_PDFS(0, "Files", "Bulk PDF Selection"),
    CREATE_SIGNATURE(1, "Sign", "Signature Upload & Creation"),
    EDIT_SIGNATURE(2, "Editor", "Signature Editor"),
    PREVIEW_AND_PLACE(3, "Place", "PDF Preview & Placement"),
    PROCESSING(4, "Process", "Bulk Processing Dashboard"),
    COMPLETED(5, "Export", "Completed Documents & Download")
}

enum class SignatureCreationMethod(val label: String) {
    UPLOAD_IMAGE("Upload Image"),
    DRAW("Draw"),
    TYPE("Type"),
    SAVED_LIBRARY("Saved")
}

enum class TypedSignatureFont(val label: String, val sampleTag: String) {
    CLASSIC_CURSIVE("Classic Script", "Serif Italic"),
    ELEGANT_SERIF("Executive Serif", "Bold Serif"),
    MODERN_SANS("Modern Clean", "Sans Italic"),
    MONOSPACE_SEAL("Formal Mono", "Typewriter")
}

enum class SignaturePositionPreset(
    val label: String,
    val defaultX: Float,
    val defaultYFromTop: Float
) {
    BOTTOM_RIGHT("Bottom-Right", 0.64f, 0.80f),
    BOTTOM_LEFT("Bottom-Left", 0.08f, 0.80f),
    TOP_RIGHT("Top-Right", 0.64f, 0.06f),
    TOP_LEFT("Top-Left", 0.08f, 0.06f),
    CUSTOM("Custom", 0.36f, 0.72f)
}

enum class SignaturePageScope(val label: String) {
    FIRST_PAGE("First Page"),
    LAST_PAGE("Last Page"),
    ALL_PAGES("All Pages"),
    SPECIFIC_PAGES("Specific Pages")
}

data class SavedSignatureRecord(
    val id: String,
    val label: String,
    val filePath: String,
    val method: SignatureCreationMethod,
    val createdAt: Long
)

data class SignatureEditParams(
    val cropLeft: Float = 0f,
    val cropTop: Float = 0f,
    val cropRight: Float = 1f,
    val cropBottom: Float = 1f,
    val resizeScalePercent: Int = 100,
    val removeWhiteBackground: Boolean = false,
    val autoTrimTransparency: Boolean = true,
    val inkColorArgb: Int = Color.rgb(23, 17, 63)
)

data class SignaturePlacementConfig(
    val xFraction: Float = SignaturePositionPreset.BOTTOM_RIGHT.defaultX,
    val yFractionFromTop: Float = SignaturePositionPreset.BOTTOM_RIGHT.defaultYFromTop,
    val widthFraction: Float = 0.28f,
    val heightScale: Float = 1.0f,
    val rotationDegrees: Float = 0f,
    val opacity: Float = 1.0f,
    val preset: SignaturePositionPreset = SignaturePositionPreset.BOTTOM_RIGHT,
    val pageScope: SignaturePageScope = SignaturePageScope.LAST_PAGE,
    val specificPagesExpression: String = "1",
    val reusablePositionForAll: Boolean = true
)

data class BulkPdfItem(
    val id: String,
    val filePath: String,
    val displayName: String,
    val fileSizeBytes: Long,
    val pageCount: Int,
    val isEncrypted: Boolean = false,
    val validationError: String? = null,
    val customPlacementOverride: SignaturePlacementConfig? = null
)

enum class BulkSignItemStatus(val label: String) {
    PENDING("Queued"),
    PROCESSING("Signing…"),
    SUCCESS("Signed"),
    FAILED("Failed")
}

data class BulkSignJobItem(
    val source: BulkPdfItem,
    val status: BulkSignItemStatus = BulkSignItemStatus.PENDING,
    val outputFilePath: String? = null,
    val outputSizeBytes: Long = 0L,
    val signedPagesCount: Int = 0,
    val errorMessage: String? = null
)
