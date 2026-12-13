package com.example.paperpilot.engine

import android.content.Context
import android.graphics.Color
import com.example.paperpilot.domain.model.ProcessingOutcome
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import java.io.File

enum class PageNumberScope(val label: String) {
    ALL_PAGES("All Pages"),
    CUSTOM_RANGE("Custom Page Range"),
    SELECTED_PAGES("Selected Pages")
}

enum class PageNumberFormat(val label: String, val sample: String) {
    NUMBER_ONLY("1, 2, 3", "1"),
    PAGE_N("Page 1", "Page 1"),
    PAGE_N_OF_TOTAL("Page 1 of N", "Page 1 of 10"),
    N_SLASH_TOTAL("1 / N", "1 / 10"),
    ROMAN_LOWER("i, ii, iii", "i"),
    ROMAN_UPPER("I, II, III", "I")
}

enum class PageNumberPosition(
    val label: String,
    val shortLabel: String,
    val isTop: Boolean,
    val horizontalAlignment: Int // -1 = left, 0 = center, 1 = right
) {
    TOP_LEFT("Top Left", "Top L", true, -1),
    TOP_CENTER("Top Center", "Top C", true, 0),
    TOP_RIGHT("Top Right", "Top R", true, 1),
    BOTTOM_LEFT("Bottom Left", "Bot L", false, -1),
    BOTTOM_CENTER("Bottom Center", "Bot C", false, 0),
    BOTTOM_RIGHT("Bottom Right", "Bot R", false, 1)
}

data class PageNumberConfig(
    val scope: PageNumberScope = PageNumberScope.ALL_PAGES,
    val fromPage: Int = 1,
    val toPage: Int = 1,
    val selectedPages: Set<Int> = emptySet(),
    val startingNumber: Int = 1,
    val format: PageNumberFormat = PageNumberFormat.PAGE_N_OF_TOTAL,
    val prefix: String = "",
    val suffix: String = "",
    val position: PageNumberPosition = PageNumberPosition.BOTTOM_CENTER,
    val fontSizePt: Float = 11f,
    val textColorArgb: Int = Color.rgb(31, 41, 55),
    val marginPt: Float = 28f
)

data class PageRangeValidationResult(
    val isValid: Boolean,
    val targetPages: List<Int> = emptyList(),
    val errorMessage: String? = null
)

/**
 * Batch Page Numbering Engine for PaperPilot.
 * Validates page ranges against actual PDF page count and stamps sequential page numbers
 * across every targeted page in a single pass without modifying existing page content.
 */
object BulkPageNumberEngine {

    /**
     * Parses a user-supplied page selection expression like "1, 3, 5-8" into 1-based page numbers.
     * Returns a pair of (parsedPages, errorMessageOrNull).
     */
    fun parseSelectedPagesExpression(raw: String, totalPages: Int): Pair<Set<Int>, String?> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return emptySet<Int>() to null
        if (totalPages <= 0) return emptySet<Int>() to "Document has no pages."

        val result = linkedSetOf<Int>()
        val tokens = trimmed.split(",", ";", " ").map { it.trim() }.filter { it.isNotEmpty() }
        for (token in tokens) {
            if ("-" in token) {
                val parts = token.split("-")
                if (parts.size != 2) {
                    return emptySet<Int>() to "Invalid page range '$token'. Use formats like 1, 3, 5-8."
                }
                val start = parts[0].trim().toIntOrNull()
                val end = parts[1].trim().toIntOrNull()
                if (start == null || end == null) {
                    return emptySet<Int>() to "Page range '$token' must contain valid numbers."
                }
                if (start < 1 || end < 1) {
                    return emptySet<Int>() to "Page numbers must be at least 1."
                }
                if (start > end) {
                    return emptySet<Int>() to "Range '$token' has From Page ($start) greater than To Page ($end)."
                }
                if (end > totalPages) {
                    return emptySet<Int>() to "Page $end exceeds document page count ($totalPages)."
                }
                for (p in start..end) result.add(p)
            } else {
                val single = token.toIntOrNull()
                    ?: return emptySet<Int>() to "Invalid page number '$token'. Use numbers like 1, 3, 5-8."
                if (single < 1 || single > totalPages) {
                    return emptySet<Int>() to "Page $single is out of bounds (1–$totalPages)."
                }
                result.add(single)
            }
        }
        return result to null
    }

    /**
     * Validates [config] against [totalPages] and resolves the sorted 1-based list of pages to stamp.
     */
    fun validateAndResolvePages(
        config: PageNumberConfig,
        totalPages: Int
    ): PageRangeValidationResult {
        if (totalPages <= 0) {
            return PageRangeValidationResult(
                isValid = false,
                errorMessage = "The active PDF has no pages to number."
            )
        }
        if (config.startingNumber < 0) {
            return PageRangeValidationResult(
                isValid = false,
                errorMessage = "Starting number must be 0 or greater."
            )
        }
        if (config.fontSizePt < 6f || config.fontSizePt > 48f) {
            return PageRangeValidationResult(
                isValid = false,
                errorMessage = "Font size must be between 6 pt and 48 pt."
            )
        }
        if (config.marginPt < 8f || config.marginPt > 144f) {
            return PageRangeValidationResult(
                isValid = false,
                errorMessage = "Margin must be between 8 pt and 144 pt."
            )
        }

        return when (config.scope) {
            PageNumberScope.ALL_PAGES -> PageRangeValidationResult(
                isValid = true,
                targetPages = (1..totalPages).toList()
            )
            PageNumberScope.CUSTOM_RANGE -> {
                when {
                    config.fromPage < 1 -> PageRangeValidationResult(
                        isValid = false,
                        errorMessage = "From Page must be at least 1."
                    )
                    config.toPage < 1 -> PageRangeValidationResult(
                        isValid = false,
                        errorMessage = "To Page must be at least 1."
                    )
                    config.fromPage > totalPages -> PageRangeValidationResult(
                        isValid = false,
                        errorMessage = "From Page (${config.fromPage}) exceeds document page count ($totalPages)."
                    )
                    config.toPage > totalPages -> PageRangeValidationResult(
                        isValid = false,
                        errorMessage = "To Page (${config.toPage}) exceeds document page count ($totalPages)."
                    )
                    config.fromPage > config.toPage -> PageRangeValidationResult(
                        isValid = false,
                        errorMessage = "From Page (${config.fromPage}) cannot be greater than To Page (${config.toPage})."
                    )
                    else -> PageRangeValidationResult(
                        isValid = true,
                        targetPages = (config.fromPage..config.toPage).toList()
                    )
                }
            }
            PageNumberScope.SELECTED_PAGES -> {
                if (config.selectedPages.isEmpty()) {
                    PageRangeValidationResult(
                        isValid = false,
                        errorMessage = "Select at least one page to apply page numbers."
                    )
                } else {
                    val outOfBounds = config.selectedPages.filter { it < 1 || it > totalPages }
                    if (outOfBounds.isNotEmpty()) {
                        PageRangeValidationResult(
                            isValid = false,
                            errorMessage = "Selected page(s) ${outOfBounds.sorted().joinToString(", ")} are outside 1–$totalPages."
                        )
                    } else {
                        PageRangeValidationResult(
                            isValid = true,
                            targetPages = config.selectedPages.sorted()
                        )
                    }
                }
            }
        }
    }

    /**
     * Formats the page number label for the [sequenceIndexZeroBased]-th numbered page.
     */
    fun formatPageLabel(
        config: PageNumberConfig,
        sequenceIndexZeroBased: Int,
        totalTargetPages: Int,
        totalDocumentPages: Int
    ): String {
        val number = config.startingNumber + sequenceIndexZeroBased
        val displayTotal = if (config.scope == PageNumberScope.ALL_PAGES && config.startingNumber == 1) {
            totalDocumentPages.coerceAtLeast(1)
        } else {
            (config.startingNumber + totalTargetPages - 1).coerceAtLeast(number)
        }
        val core = when (config.format) {
            PageNumberFormat.NUMBER_ONLY -> "$number"
            PageNumberFormat.PAGE_N -> "Page $number"
            PageNumberFormat.PAGE_N_OF_TOTAL -> "Page $number of $displayTotal"
            PageNumberFormat.N_SLASH_TOTAL -> "$number / $displayTotal"
            PageNumberFormat.ROMAN_LOWER -> toRoman(number).lowercase()
            PageNumberFormat.ROMAN_UPPER -> toRoman(number)
        }
        return "${config.prefix}$core${config.suffix}"
    }

    fun toRoman(value: Int): String {
        if (value <= 0 || value > 3999) return value.toString()
        val numerals = listOf(
            1000 to "M", 900 to "CM", 500 to "D", 400 to "CD",
            100 to "C", 90 to "XC", 50 to "L", 40 to "XL",
            10 to "X", 9 to "IX", 5 to "V", 4 to "IV", 1 to "I"
        )
        var remaining = value
        val sb = StringBuilder()
        for ((num, sym) in numerals) {
            while (remaining >= num) {
                sb.append(sym)
                remaining -= num
            }
        }
        return sb.toString()
    }

    /**
     * Applies bulk page numbers across every validated page in [source] in a single batch pass,
     * preserving all existing PDF text, graphics, and page content.
     */
    suspend fun applyBulkPageNumbers(
        context: Context,
        source: File,
        config: PageNumberConfig,
        onProgress: (Float, String) -> Unit = { _, _ -> }
    ): ProcessingOutcome = PdfEngineCore.runSafePdfPipeline(
        context = context,
        operationName = "Bulk Page Numbering",
        sourceFile = source
    ) {
        val outFile = PdfEngineCore.uniqueOutputFile(
            PdfEngineCore.documentsDir(context),
            "${source.nameWithoutExtension}_numbered"
        )

        var stampedCount = 0
        var rangeSummary = ""

        PDDocument.load(source).use { doc ->
            val totalDocPages = doc.numberOfPages
            val validation = validateAndResolvePages(config, totalDocPages)
            if (!validation.isValid || validation.targetPages.isEmpty()) {
                return@runSafePdfPipeline ProcessingOutcome(
                    success = false,
                    operationName = "Bulk Page Numbering",
                    inputBytes = source.length(),
                    message = validation.errorMessage ?: "Invalid page numbering range."
                )
            }

            val targets = validation.targetPages
            val font = PDType1Font.HELVETICA_BOLD
            val fontSize = config.fontSizePt.coerceIn(6f, 48f)
            val margin = config.marginPt.coerceIn(8f, 144f)
            val r = Color.red(config.textColorArgb)
            val g = Color.green(config.textColorArgb)
            val b = Color.blue(config.textColorArgb)

            targets.forEachIndexed { seqIndex, pageNum1Based ->
                onProgress(
                    (seqIndex.toFloat() / targets.size.coerceAtLeast(1)).coerceIn(0.05f, 0.92f),
                    "Numbering page $pageNum1Based (${seqIndex + 1}/${targets.size})..."
                )
                val page: PDPage = doc.getPage(pageNum1Based - 1)
                val box = page.cropBox ?: page.mediaBox
                val rawLabel = formatPageLabel(
                    config = config,
                    sequenceIndexZeroBased = seqIndex,
                    totalTargetPages = targets.size,
                    totalDocumentPages = totalDocPages
                )
                val safeLabel = sanitizeWinAnsi(rawLabel)
                val textWidth = runCatching {
                    font.getStringWidth(safeLabel) / 1000f * fontSize
                }.getOrElse { safeLabel.length * fontSize * 0.55f }

                val minX = box.lowerLeftX + 8f
                val maxX = (box.upperRightX - textWidth - 8f).coerceAtLeast(minX)
                val x = when (config.position.horizontalAlignment) {
                    -1 -> (box.lowerLeftX + margin).coerceIn(minX, maxX)
                    0 -> (box.lowerLeftX + (box.width - textWidth) / 2f).coerceIn(minX, maxX)
                    else -> (box.upperRightX - margin - textWidth).coerceIn(minX, maxX)
                }

                val minY = box.lowerLeftY + 8f
                val maxY = (box.upperRightY - fontSize - 8f).coerceAtLeast(minY)
                val y = if (config.position.isTop) {
                    (box.upperRightY - margin - fontSize * 0.8f).coerceIn(minY, maxY)
                } else {
                    (box.lowerLeftY + margin).coerceIn(minY, maxY)
                }

                PDPageContentStream(
                    doc,
                    page,
                    PDPageContentStream.AppendMode.APPEND,
                    true,
                    true
                ).use { cs ->
                    cs.setNonStrokingColor(r, g, b)
                    cs.beginText()
                    cs.setFont(font, fontSize)
                    cs.newLineAtOffset(x, y)
                    cs.showText(safeLabel)
                    cs.endText()
                }
                stampedCount++
            }

            rangeSummary = summarizePageList(targets)
            onProgress(0.95f, "Saving numbered PDF...")
            doc.save(outFile)
        }

        PdfEngineCore.verifyOutputPdf(outFile)
        onProgress(1f, "Completed")
        ProcessingOutcome(
            success = true,
            operationName = "Bulk Page Numbering",
            outputFile = outFile,
            inputBytes = source.length(),
            outputBytes = outFile.length(),
            message = "Applied page numbers to $stampedCount page(s) ($rangeSummary) at ${config.position.label}.",
            verified = true
        )
    }

    private fun summarizePageList(pages: List<Int>): String {
        if (pages.isEmpty()) return "none"
        if (pages.size == 1) return "page ${pages.first()}"
        val sorted = pages.sorted()
        val isContiguous = sorted.last() - sorted.first() + 1 == sorted.size
        return if (isContiguous) {
            "pages ${sorted.first()}–${sorted.last()}"
        } else {
            val preview = sorted.take(5).joinToString(", ")
            if (sorted.size > 5) "pages $preview…" else "pages $preview"
        }
    }

    private fun sanitizeWinAnsi(text: String): String =
        text.replace(Regex("[^\\x20-\\x7E\\xA0-\\xFF]"), " ").trim().ifEmpty { " " }
}
