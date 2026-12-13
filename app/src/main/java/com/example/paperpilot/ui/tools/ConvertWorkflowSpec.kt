package com.example.paperpilot.ui.tools

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import java.io.File

/**
 * Supported conversion output targets backed directly by ConversionAndImageEngine.
 */
enum class ConvertOutputFormat(
    val key: String,
    val label: String,
    val subtitle: String,
    val extension: String,
    val mimeType: String
) {
    DOCX(
        key = "DOCX",
        label = "DOCX",
        subtitle = "Microsoft Word",
        extension = "docx",
        mimeType = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    ),
    XLSX(
        key = "XLSX",
        label = "XLSX",
        subtitle = "Excel Spreadsheet",
        extension = "xlsx",
        mimeType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    ),
    PPTX(
        key = "PPTX",
        label = "PPTX",
        subtitle = "PowerPoint Slides",
        extension = "pptx",
        mimeType = "application/vnd.openxmlformats-officedocument.presentationml.presentation"
    ),
    PDF(
        key = "PDF",
        label = "PDF",
        subtitle = "Portable Document",
        extension = "pdf",
        mimeType = "application/pdf"
    ),
    JPG(
        key = "JPG",
        label = "JPG",
        subtitle = "JPEG Image",
        extension = "jpg",
        mimeType = "image/jpeg"
    ),
    PNG(
        key = "PNG",
        label = "PNG",
        subtitle = "Lossless Image",
        extension = "png",
        mimeType = "image/png"
    ),
    TXT(
        key = "TXT",
        label = "TXT",
        subtitle = "Plain Text",
        extension = "txt",
        mimeType = "text/plain"
    ),
    PDF_A(
        key = "PDF/A",
        label = "PDF/A",
        subtitle = "Archival PDF",
        extension = "pdf",
        mimeType = "application/pdf"
    )
}

/**
 * Represents a file chosen in Step 1 of the Convert workflow (either from Android storage URI or local workspace).
 */
data class ConvertSelectedFile(
    val displayName: String,
    val extension: String,
    val sizeBytes: Long,
    val localPath: String? = null,
    val contentUri: Uri? = null
) {
    val fileTypeLabel: String
        get() = extension.uppercase().ifBlank { "FILE" }
}

/**
 * Deterministic mapping between uploaded file types and valid, engine-supported output formats.
 * Never surfaces unsupported conversion formats.
 */
object ConvertFormatResolver {

    val supportedInputMimeTypes: Array<String> = arrayOf(
        "application/pdf",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "image/jpeg",
        "image/png",
        "image/webp",
        "image/bmp",
        "text/plain",
        "text/html"
    )

    fun normalizeExtension(nameOrExt: String): String {
        val clean = nameOrExt.trim().lowercase()
        if (clean.isEmpty()) return ""
        val afterDot = if ('.' in clean) clean.substringAfterLast('.') else clean
        return afterDot.filter { it.isLetterOrDigit() }
    }

    /**
     * Returns ONLY the output formats supported by ConversionAndImageEngine for [extension].
     */
    fun supportedOutputsFor(extension: String): List<ConvertOutputFormat> {
        return when (normalizeExtension(extension)) {
            "pdf" -> listOf(
                ConvertOutputFormat.DOCX,
                ConvertOutputFormat.XLSX,
                ConvertOutputFormat.PPTX,
                ConvertOutputFormat.JPG,
                ConvertOutputFormat.PNG,
                ConvertOutputFormat.TXT,
                ConvertOutputFormat.PDF_A
            )
            "docx", "xlsx", "pptx" -> listOf(
                ConvertOutputFormat.PDF
            )
            "jpg", "jpeg" -> listOf(
                ConvertOutputFormat.PDF,
                ConvertOutputFormat.PNG
            )
            "png" -> listOf(
                ConvertOutputFormat.PDF,
                ConvertOutputFormat.JPG
            )
            "webp", "bmp" -> listOf(
                ConvertOutputFormat.PDF,
                ConvertOutputFormat.JPG,
                ConvertOutputFormat.PNG
            )
            "txt", "html", "htm" -> listOf(
                ConvertOutputFormat.PDF
            )
            else -> emptyList()
        }
    }

    fun isSupportedInput(extension: String): Boolean = supportedOutputsFor(extension).isNotEmpty()

    fun fromLocalFile(file: File): ConvertSelectedFile = ConvertSelectedFile(
        displayName = file.name,
        extension = normalizeExtension(file.extension.ifBlank { file.name }),
        sizeBytes = if (file.exists()) file.length() else 0L,
        localPath = file.absolutePath,
        contentUri = null
    )

    fun fromContentUri(context: Context, uri: Uri): ConvertSelectedFile {
        var displayName = uri.lastPathSegment?.substringAfterLast('/') ?: "Selected_File"
        var sizeBytes = 0L

        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) {
                        val queriedName = cursor.getString(nameIdx)
                        if (!queriedName.isNullOrBlank()) displayName = queriedName
                    }
                    if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                        sizeBytes = cursor.getLong(sizeIdx).coerceAtLeast(0L)
                    }
                }
            }
        }

        var ext = if ('.' in displayName) normalizeExtension(displayName) else ""
        if (ext.isBlank()) {
            val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty()
            ext = extensionFromMime(mime)
            if (ext.isNotBlank() && !displayName.lowercase().endsWith(".$ext")) {
                displayName = "$displayName.$ext"
            }
        }

        return ConvertSelectedFile(
            displayName = displayName,
            extension = ext,
            sizeBytes = sizeBytes,
            localPath = null,
            contentUri = uri
        )
    }

    fun extensionFromMime(mimeType: String?): String {
        val mime = mimeType?.lowercase()?.trim().orEmpty()
        return when (mime) {
            "application/pdf" -> "pdf"
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document" -> "docx"
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" -> "xlsx"
            "application/vnd.openxmlformats-officedocument.presentationml.presentation" -> "pptx"
            "image/jpeg" -> "jpg"
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/bmp" -> "bmp"
            "text/plain" -> "txt"
            "text/html" -> "html"
            else -> MimeTypeMap.getSingleton().getExtensionFromMimeType(mime).orEmpty().lowercase()
        }
    }

    fun mimeTypeForExtension(extension: String): String = when (normalizeExtension(extension)) {
        "pdf" -> "application/pdf"
        "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "webp" -> "image/webp"
        "bmp" -> "image/bmp"
        "txt" -> "text/plain"
        "html", "htm" -> "text/html"
        "zip" -> "application/zip"
        else -> "*/*"
    }
}
