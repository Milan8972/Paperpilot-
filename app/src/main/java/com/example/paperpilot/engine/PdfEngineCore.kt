package com.example.paperpilot.engine

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.paperpilot.domain.model.ProcessingOutcome
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.coroutineContext

/**
 * Core PDF processing harness implementing the 8-step PaperPilot reliability pipeline:
 * 1. Input validation
 * 2. File-size & header format checks
 * 3. Progress reporting
 * 4. Cooperative cancellation
 * 5. Structured error reporting
 * 6. Output PDF validation
 * 7. Non-destructive save/export
 * 8. Guaranteed temporary file cleanup
 */
object PdfEngineCore {
    @Volatile
    private var initialized = false

    const val MAX_PDF_SIZE_BYTES = 150L * 1024L * 1024L // 150 MB guard against malicious zip/stream bombs

    fun ensureInitialized(context: Context) {
        if (!initialized) {
            synchronized(this) {
                if (!initialized) {
                    PDFBoxResourceLoader.init(context.applicationContext)
                    initialized = true
                }
            }
        }
    }

    fun documentsDir(context: Context): File =
        File(context.filesDir, "documents").apply { mkdirs() }

    fun exportsDir(context: Context): File =
        File(context.filesDir, "exports").apply { mkdirs() }

    fun tempWorkDir(context: Context): File =
        File(context.cacheDir, "paperpilot_tmp").apply { mkdirs() }

    fun clearTempFiles(context: Context) {
        runCatching {
            tempWorkDir(context).listFiles()?.forEach { it.deleteRecursively() }
        }
    }

    fun getTempCacheBytes(context: Context): Long {
        val temp = tempWorkDir(context)
        val shared = File(context.cacheDir, "shared")
        return dirSizeBytes(temp) + dirSizeBytes(shared)
    }

    fun clearTempCacheBytes(context: Context): Long {
        val before = getTempCacheBytes(context)
        clearTempFiles(context)
        runCatching {
            File(context.cacheDir, "shared").listFiles()?.forEach { it.deleteRecursively() }
        }
        val after = getTempCacheBytes(context)
        return (before - after).coerceAtLeast(0L)
    }

    private fun dirSizeBytes(dir: File): Long {
        if (!dir.exists()) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    fun uniqueOutputFile(dir: File, baseName: String, extension: String = "pdf"): File {
        val safeBase = baseName
            .substringBeforeLast('.')
            .replace(Regex("[^a-zA-Z0-9_\\- ]"), "_")
            .trim()
            .ifBlank { "PaperPilot_Doc" }
            .take(64)
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        var candidate = File(dir, "${safeBase}_${stamp}.$extension")
        var counter = 1
        while (candidate.exists()) {
            candidate = File(dir, "${safeBase}_${stamp}_$counter.$extension")
            counter++
        }
        return candidate
    }

    fun validatePdfHeader(file: File): Boolean {
        if (!file.exists() || !file.isFile || file.length() < 8L) return false
        return runCatching {
            FileInputStream(file).use { fis ->
                val header = ByteArray(1024)
                val read = fis.read(header)
                if (read <= 0) return false
                val text = String(header, 0, read, Charsets.ISO_8859_1)
                text.contains("%PDF-")
            }
        }.getOrDefault(false)
    }

    fun validateInputPdf(file: File): String? {
        if (!file.exists()) return "Source file does not exist."
        if (!file.isFile || file.length() == 0L) return "Source file is empty."
        if (file.length() > MAX_PDF_SIZE_BYTES) {
            return "File exceeds safe processing limit (${MAX_PDF_SIZE_BYTES / (1024 * 1024)} MB)."
        }
        if (!validatePdfHeader(file)) {
            return "Invalid PDF header. File may be corrupted or not a PDF document."
        }
        return null
    }

    fun verifyOutputPdf(file: File, password: String? = null): Int {
        require(file.exists() && file.length() > 0L) { "Generated PDF output is missing or empty." }
        require(validatePdfHeader(file)) { "Generated output does not contain a valid PDF header." }
        return PDDocument.load(file, password ?: "").use { doc ->
            require(doc.numberOfPages > 0) { "Generated PDF contains zero pages." }
            doc.numberOfPages
        }
    }

    fun sha256Short(file: File): String {
        return runCatching {
            val digest = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { fis ->
                val buf = ByteArray(8192)
                while (true) {
                    val read = fis.read(buf)
                    if (read <= 0) break
                    digest.update(buf, 0, read)
                }
            }
            digest.digest().joinToString("") { "%02x".format(it) }.take(16)
        }.getOrDefault("unavailable")
    }

    suspend fun importUriToWorkspace(
        context: Context,
        uri: Uri,
        fallbackName: String = "Imported_Document.pdf"
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val resolvedName = queryDisplayName(context, uri) ?: fallbackName
            val ext = resolvedName.substringAfterLast('.', "pdf").lowercase(Locale.US)
            val dest = uniqueOutputFile(documentsDir(context), resolvedName, ext)
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dest).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var total = 0L
                    while (true) {
                        coroutineContext.ensureActive()
                        val count = input.read(buffer)
                        if (count <= 0) break
                        total += count
                        if (total > MAX_PDF_SIZE_BYTES) {
                            dest.delete()
                            return@withContext Result.failure(
                                IllegalArgumentException("File exceeds 150 MB safety limit.")
                            )
                        }
                        output.write(buffer, 0, count)
                    }
                }
            } ?: return@withContext Result.failure(IllegalStateException("Unable to read selected document."))

            if (ext == "pdf" && !validatePdfHeader(dest)) {
                dest.delete()
                return@withContext Result.failure(
                    IllegalArgumentException("Selected file is not a valid PDF document.")
                )
            }
            Result.success(dest)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun queryDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }

    suspend fun exportFileToUri(context: Context, source: File, destUri: Uri): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                require(source.exists()) { "Source file no longer exists." }
                context.contentResolver.openOutputStream(destUri)?.use { out ->
                    FileInputStream(source).use { inp -> inp.copyTo(out) }
                } ?: return@withContext Result.failure(IllegalStateException("Could not open destination URI."))
                Result.success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun runSafePdfPipeline(
        context: Context,
        operationName: String,
        sourceFile: File?,
        onProgress: (Float, String) -> Unit = { _, _ -> },
        work: suspend (tempDir: File) -> ProcessingOutcome
    ): ProcessingOutcome = withContext(Dispatchers.IO) {
        ensureInitialized(context)
        val jobTemp = File(tempWorkDir(context), "job_${System.nanoTime()}").apply { mkdirs() }
        try {
            onProgress(0.08f, "Validating input...")
            if (sourceFile != null) {
                val err = validateInputPdf(sourceFile)
                if (err != null) {
                    return@withContext ProcessingOutcome(
                        success = false,
                        operationName = operationName,
                        message = err
                    )
                }
            }
            coroutineContext.ensureActive()
            val result = work(jobTemp)
            onProgress(1f, if (result.success) "Completed" else "Failed")
            result
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ProcessingOutcome(
                success = false,
                operationName = operationName,
                message = e.localizedMessage ?: "Unexpected error during $operationName."
            )
        } finally {
            runCatching { jobTemp.deleteRecursively() }
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        return String.format(Locale.US, "%.2f MB", mb)
    }
}
