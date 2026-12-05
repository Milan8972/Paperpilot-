package com.example.paperpilot.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.example.paperpilot.domain.model.DocumentProperties
import com.example.paperpilot.domain.model.PdfBookmarkItem
import com.example.paperpilot.domain.model.SearchMatch
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionURI
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineItem
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Module 01: PDF Reader rendering, search, bookmarks, properties, dark reading mode, and text extraction.
 */
object PdfReaderRenderer {

    suspend fun renderPageBitmap(
        file: File,
        pageIndex: Int,
        targetWidthPx: Int = 1080,
        darkReadingMode: Boolean = false
    ): Result<Bitmap> = withContext(Dispatchers.IO) {
        try {
            require(file.exists()) { "PDF file not found." }
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (renderer.pageCount == 0) {
                        return@withContext Result.failure(IllegalStateException("Document has 0 pages."))
                    }
                    val safeIndex = pageIndex.coerceIn(0, renderer.pageCount - 1)
                    renderer.openPage(safeIndex).use { page ->
                        val aspect = page.height.toFloat() / page.width.coerceAtLeast(1).toFloat()
                        val width = targetWidthPx.coerceIn(180, 2200)
                        val height = (width * aspect).toInt().coerceIn(220, 3200)
                        val rawBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        val canvas = Canvas(rawBitmap)
                        canvas.drawColor(Color.WHITE)
                        page.render(rawBitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)

                        if (!darkReadingMode) {
                            return@withContext Result.success(rawBitmap)
                        }

                        val inverted = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                        val invCanvas = Canvas(inverted)
                        val paint = Paint().apply {
                            colorFilter = ColorMatrixColorFilter(
                                ColorMatrix(
                                    floatArrayOf(
                                        -0.88f, 0f, 0f, 0f, 236f,
                                        0f, -0.88f, 0f, 0f, 238f,
                                        0f, 0f, -0.85f, 0f, 245f,
                                        0f, 0f, 0f, 1f, 0f
                                    )
                                )
                            )
                        }
                        invCanvas.drawBitmap(rawBitmap, 0f, 0f, paint)
                        rawBitmap.recycle()
                        Result.success(inverted)
                    }
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: SecurityException) {
            Result.failure(IllegalStateException("This PDF is password-protected. Unlock it via Protect/Unlock to render."))
        } catch (t: Throwable) {
            Result.failure(if (t is Exception) t else IllegalStateException("Native PDF renderer unavailable: ${t.message}", t))
        }
    }

    suspend fun getPageCount(context: Context, file: File, password: String = ""): Int =
        withContext(Dispatchers.IO) {
            PdfEngineCore.ensureInitialized(context)
            runCatching {
                PDDocument.load(file, password).use { it.numberOfPages }
            }.getOrElse {
                runCatching {
                    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                        PdfRenderer(pfd).use { it.pageCount }
                    }
                }.getOrDefault(0)
            }
        }

    suspend fun isPasswordProtected(context: Context, file: File): Boolean =
        withContext(Dispatchers.IO) {
            PdfEngineCore.ensureInitialized(context)
            try {
                PDDocument.load(file, "").use { it.isEncrypted }
            } catch (_: com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException) {
                true
            } catch (_: Exception) {
                false
            }
        }

    suspend fun extractPageText(
        context: Context,
        file: File,
        pageIndex: Int,
        password: String = ""
    ): Result<String> = withContext(Dispatchers.IO) {
        PdfEngineCore.ensureInitialized(context)
        try {
            PDDocument.load(file, password).use { doc ->
                if (pageIndex !in 0 until doc.numberOfPages) {
                    return@withContext Result.success("")
                }
                val stripper = PDFTextStripper().apply {
                    startPage = pageIndex + 1
                    endPage = pageIndex + 1
                }
                Result.success(stripper.getText(doc).trim())
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun extractAllTextWithPageMarkers(
        context: Context,
        file: File,
        maxPages: Int = 25,
        password: String = ""
    ): Result<String> = withContext(Dispatchers.IO) {
        PdfEngineCore.ensureInitialized(context)
        try {
            PDDocument.load(file, password).use { doc ->
                val total = doc.numberOfPages
                val limit = minOf(total, maxPages)
                val sb = StringBuilder()
                for (i in 0 until limit) {
                    val stripper = PDFTextStripper().apply {
                        startPage = i + 1
                        endPage = i + 1
                    }
                    val pageText = stripper.getText(doc).trim()
                    sb.append("[Page ${i + 1}]\n")
                    sb.append(pageText.ifBlank { "(No selectable text on this page — scanned image or graphics)" })
                    sb.append("\n\n")
                }
                if (total > limit) {
                    sb.append("... (Truncated after page $limit of $total for concise processing)")
                }
                Result.success(sb.toString())
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun searchInDocument(
        context: Context,
        file: File,
        query: String,
        password: String = ""
    ): Result<List<SearchMatch>> = withContext(Dispatchers.IO) {
        PdfEngineCore.ensureInitialized(context)
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext Result.success(emptyList())
        try {
            val matches = mutableListOf<SearchMatch>()
            PDDocument.load(file, password).use { doc ->
                val lowerQuery = trimmed.lowercase()
                for (i in 0 until doc.numberOfPages) {
                    val stripper = PDFTextStripper().apply {
                        startPage = i + 1
                        endPage = i + 1
                    }
                    val text = stripper.getText(doc)
                    val lower = text.lowercase()
                    var idx = lower.indexOf(lowerQuery)
                    if (idx >= 0) {
                        var count = 0
                        var scan = idx
                        while (scan >= 0) {
                            count++
                            scan = lower.indexOf(lowerQuery, scan + lowerQuery.length)
                        }
                        val start = (idx - 35).coerceAtLeast(0)
                        val end = (idx + trimmed.length + 55).coerceAtMost(text.length)
                        val snippet = text.substring(start, end).replace('\n', ' ').trim()
                        matches.add(SearchMatch(pageIndex = i, snippet = "…$snippet…", matchCount = count))
                    }
                }
            }
            Result.success(matches)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun inspectProperties(
        context: Context,
        file: File,
        password: String = ""
    ): Result<DocumentProperties> = withContext(Dispatchers.IO) {
        PdfEngineCore.ensureInitialized(context)
        try {
            PDDocument.load(file, password).use { doc ->
                val info = doc.documentInformation
                val bookmarks = mutableListOf<PdfBookmarkItem>()
                val outline = doc.documentCatalog.documentOutline
                if (outline != null) {
                    collectOutlineItems(doc, outline.firstChild, bookmarks)
                }

                var linksCount = 0
                for (page in doc.pages) {
                    linksCount += page.annotations.count { annot ->
                        annot is PDAnnotationLink && (annot.action is PDActionURI || annot.destination != null)
                    }
                }

                val attachments = mutableListOf<String>()
                runCatching {
                    val names = doc.documentCatalog.names?.embeddedFiles?.names
                    names?.keys?.let { attachments.addAll(it) }
                }

                val isPdfA = runCatching {
                    val xmp = doc.documentCatalog.metadata?.exportXMPMetadata()
                        ?.bufferedReader(Charsets.UTF_8)
                        ?.use { it.readText() }
                        .orEmpty()
                    xmp.contains("pdfaid:part", ignoreCase = true)
                }.getOrDefault(false)

                Result.success(
                    DocumentProperties(
                        fileName = file.name,
                        filePath = file.absolutePath,
                        fileSizeBytes = file.length(),
                        pageCount = doc.numberOfPages,
                        title = info.title?.takeIf { it.isNotBlank() } ?: file.nameWithoutExtension,
                        author = info.author.orEmpty().ifBlank { "Unspecified" },
                        subject = info.subject.orEmpty().ifBlank { "None" },
                        creator = info.creator.orEmpty().ifBlank { "Unknown" },
                        producer = info.producer.orEmpty().ifBlank { "Unknown" },
                        isEncrypted = doc.isEncrypted,
                        isPdfA = isPdfA,
                        sha256Short = PdfEngineCore.sha256Short(file),
                        bookmarks = bookmarks,
                        linksCount = linksCount,
                        attachments = attachments
                    )
                )
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun collectOutlineItems(
        doc: PDDocument,
        first: PDOutlineItem?,
        out: MutableList<PdfBookmarkItem>
    ) {
        var current = first
        var guard = 0
        while (current != null && guard < 120) {
            guard++
            val pageIndex = runCatching {
                val dest = current.destination
                if (dest is PDPageDestination) dest.retrievePageNumber().coerceAtLeast(0)
                else {
                    val page = current.findDestinationPage(doc)
                    if (page != null) doc.pages.indexOf(page).coerceAtLeast(0) else 0
                }
            }.getOrDefault(0)
            out.add(PdfBookmarkItem(title = current.title ?: "Bookmark", pageIndex = pageIndex))
            if (current.firstChild != null) {
                collectOutlineItems(doc, current.firstChild, out)
            }
            current = current.nextSibling
        }
    }
}
