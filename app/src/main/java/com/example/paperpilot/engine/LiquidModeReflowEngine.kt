package com.example.paperpilot.engine

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

data class LiquidSection(
    val pageNumber: Int,
    val heading: String?,
    val paragraphs: List<String>
)

data class LiquidModeDocument(
    val sourceFilePath: String,
    val documentName: String,
    val pageCount: Int,
    val isCompatible: Boolean,
    val incompatibilityReason: String? = null,
    val sections: List<LiquidSection> = emptyList()
)

/**
 * Non-destructive Liquid Mode reflow engine.
 * Reads selectable PDF text into an adaptive mobile-friendly reading layout.
 * NEVER overwrites or modifies the source PDF file.
 * Clearly flags image-only/scanned or encrypted PDFs as incompatible.
 */
object LiquidModeReflowEngine {

    fun isConnectedToWifi(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    fun shouldAutoOpenLiquidMode(
        autoEnabled: Boolean,
        wifiOnly: Boolean,
        isOnWifi: Boolean
    ): Boolean {
        if (!autoEnabled) return false
        if (wifiOnly && !isOnWifi) return false
        return true
    }

    suspend fun buildLiquidDocument(
        context: Context,
        pdfFile: File
    ): LiquidModeDocument = withContext(Dispatchers.IO) {
        PdfEngineCore.ensureInitialized(context)
        if (!pdfFile.exists() || !pdfFile.canRead()) {
            return@withContext LiquidModeDocument(
                sourceFilePath = pdfFile.absolutePath,
                documentName = pdfFile.name,
                pageCount = 0,
                isCompatible = false,
                incompatibilityReason = "PDF file could not be read on device."
            )
        }
        if (PdfReaderRenderer.isPasswordProtected(context, pdfFile)) {
            return@withContext LiquidModeDocument(
                sourceFilePath = pdfFile.absolutePath,
                documentName = pdfFile.name,
                pageCount = 0,
                isCompatible = false,
                incompatibilityReason = "Password-protected PDFs are not compatible with Liquid Mode until unlocked."
            )
        }

        runCatching {
            PDDocument.load(pdfFile).use { doc ->
                val pageCount = doc.numberOfPages
                if (pageCount == 0) {
                    return@use LiquidModeDocument(
                        sourceFilePath = pdfFile.absolutePath,
                        documentName = pdfFile.name,
                        pageCount = 0,
                        isCompatible = false,
                        incompatibilityReason = "This PDF contains no pages."
                    )
                }
                val stripper = PDFTextStripper().apply { sortByPosition = true }
                val sections = mutableListOf<LiquidSection>()
                var totalChars = 0

                for (page in 1..pageCount.coerceAtMost(40)) {
                    stripper.startPage = page
                    stripper.endPage = page
                    val raw = stripper.getText(doc).orEmpty()
                    val blocks = raw.split(Regex("\\r?\\n\\s*\\r?\\n"))
                        .map { block -> block.replace(Regex("\\s+"), " ").trim() }
                        .filter { it.isNotEmpty() }

                    totalChars += blocks.sumOf { it.length }
                    if (blocks.isNotEmpty()) {
                        val firstLine = blocks.first()
                        val heading = if (firstLine.length in 3..80 && blocks.size > 1) firstLine else null
                        val body = if (heading != null) blocks.drop(1) else blocks
                        sections += LiquidSection(
                            pageNumber = page,
                            heading = heading,
                            paragraphs = body
                        )
                    }
                }

                if (totalChars < 24 || sections.isEmpty()) {
                    LiquidModeDocument(
                        sourceFilePath = pdfFile.absolutePath,
                        documentName = pdfFile.name,
                        pageCount = pageCount,
                        isCompatible = false,
                        incompatibilityReason = "This PDF appears to be scanned or image-only with insufficient selectable text for Liquid Mode. Run OCR PDF first, or continue in Standard PDF View."
                    )
                } else {
                    LiquidModeDocument(
                        sourceFilePath = pdfFile.absolutePath,
                        documentName = pdfFile.name,
                        pageCount = pageCount,
                        isCompatible = true,
                        sections = sections
                    )
                }
            }
        }.getOrElse { err ->
            LiquidModeDocument(
                sourceFilePath = pdfFile.absolutePath,
                documentName = pdfFile.name,
                pageCount = 0,
                isCompatible = false,
                incompatibilityReason = err.localizedMessage ?: "This PDF layout is not compatible with Liquid Mode."
            )
        }
    }
}
