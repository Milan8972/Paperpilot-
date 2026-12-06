package com.example.paperpilot.domain.model

import java.io.File

enum class SignatureCreationMethod(val label: String) {
    UPLOAD("Upload"),
    DRAW("Draw"),
    TYPE("Type"),
    SAVED("Saved")
}

enum class TypedSignatureStyle(val label: String) {
    CLASSIC_SCRIPT("Classic Script"),
    EXECUTIVE_ITALIC("Executive Italic"),
    FORMAL_SERIF("Formal Serif"),
    MODERN_SANS("Modern Clean"),
    MONO_STAMP("Mono Stamp")
}

enum class SignaturePositionPreset(val label: String) {
    BOTTOM_RIGHT("Bottom-Right"),
    BOTTOM_LEFT("Bottom-Left"),
    TOP_RIGHT("Top-Right"),
    TOP_LEFT("Top-Left"),
    CUSTOM("Custom")
}

enum class BulkSignPageTarget(val label: String) {
    ALL_PAGES("All Pages"),
    FIRST_PAGE("First Page"),
    LAST_PAGE("Last Page"),
    CUSTOM_PAGES("Specific Pages")
}

data class DrawnStroke(
    val points: List<Pair<Float, Float>>,
    val colorArgb: Int,
    val strokeWidthDp: Float
)

data class SignatureEditConfig(
    val removeLightBackground: Boolean = false,
    val backgroundThreshold: Int = 225,
    val cropLeft: Float = 0f,
    val cropTop: Float = 0f,
    val cropRight: Float = 0f,
    val cropBottom: Float = 0f,
    val scaleFactor: Float = 1.0f,
    val recolorInkArgb: Int? = null
)

data class SignaturePlacementConfig(
    val preset: SignaturePositionPreset = SignaturePositionPreset.BOTTOM_RIGHT,
    val xFraction: Float = 0.67f,
    val yFractionFromTop: Float = 0.84f,
    val widthFraction: Float = 0.27f,
    val heightFraction: Float = 0.095f,
    val rotationDeg: Float = 0f,
    val opacity: Float = 1.0f,
    val pageTarget: BulkSignPageTarget = BulkSignPageTarget.LAST_PAGE,
    val customPagesSpec: String = "1",
    val lockAspectRatio: Boolean = true
) {
    fun resolvedOriginFractions(): Pair<Float, Float> {
        val margin = 0.055f
        val safeW = widthFraction.coerceIn(0.06f, 0.85f)
        val safeH = heightFraction.coerceIn(0.03f, 0.55f)
        return when (preset) {
            SignaturePositionPreset.BOTTOM_RIGHT ->
                (1f - safeW - margin).coerceAtLeast(0.02f) to (1f - safeH - margin).coerceAtLeast(0.02f)
            SignaturePositionPreset.BOTTOM_LEFT ->
                margin to (1f - safeH - margin).coerceAtLeast(0.02f)
            SignaturePositionPreset.TOP_RIGHT ->
                (1f - safeW - margin).coerceAtLeast(0.02f) to margin
            SignaturePositionPreset.TOP_LEFT ->
                margin to margin
            SignaturePositionPreset.CUSTOM ->
                xFraction.coerceIn(0f, (1f - safeW).coerceAtLeast(0f)) to
                    yFractionFromTop.coerceIn(0f, (1f - safeH).coerceAtLeast(0f))
        }
    }
}

data class SavedSignatureItem(
    val id: String,
    val name: String,
    val filePath: String,
    val createdAt: Long,
    val width: Int,
    val height: Int
)

data class BulkSignPdfItem(
    val filePath: String,
    val displayName: String,
    val fileSizeBytes: Long,
    val pageCount: Int,
    val isEncrypted: Boolean = false,
    val validationError: String? = null,
    val customPlacement: SignaturePlacementConfig? = null
) {
    val isValidForSigning: Boolean
        get() = !isEncrypted && validationError == null && pageCount > 0
}

enum class BulkSignFileStatus(val label: String) {
    PENDING("Pending"),
    PROCESSING("Processing"),
    SUCCESS("Signed"),
    FAILED("Failed")
}

data class BulkSignItemResult(
    val sourcePath: String,
    val sourceName: String,
    val status: BulkSignFileStatus,
    val message: String,
    val outputFile: File? = null,
    val pagesSigned: List<Int> = emptyList(),
    val usedCustomPlacement: Boolean = false
)

data class PdfSignatureBox(
    val xPt: Float,
    val yBottomPt: Float,
    val widthPt: Float,
    val heightPt: Float
)
