package com.example.paperpilot.ui.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.paperpilot.data.local.LocalDocumentEntity
import com.example.paperpilot.data.local.PaperPilotDatabase
import com.example.paperpilot.data.local.ProcessingJobEntity
import com.example.paperpilot.domain.model.BulkSignFileStatus
import com.example.paperpilot.domain.model.BulkSignItemResult
import com.example.paperpilot.domain.model.BulkSignPdfItem
import com.example.paperpilot.domain.model.DrawnStroke
import com.example.paperpilot.domain.model.SavedSignatureItem
import com.example.paperpilot.domain.model.SignatureEditConfig
import com.example.paperpilot.domain.model.SignaturePlacementConfig
import com.example.paperpilot.domain.model.TypedSignatureStyle
import com.example.paperpilot.engine.BulkSignatureEngine
import com.example.paperpilot.engine.ConversionAndImageEngine
import com.example.paperpilot.engine.PdfEngineCore
import com.example.paperpilot.engine.PdfReaderRenderer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class BulkSignatureUiState(
    val currentStep: Int = 0, // 0..5 across the 6 studio screens
    val selectedPdfs: List<BulkSignPdfItem> = emptyList(),
    val isImportingPdfs: Boolean = false,
    val rawSignatureBitmap: Bitmap? = null,
    val editedSignatureBitmap: Bitmap? = null,
    val signatureName: String = "My Signature",
    val editConfig: SignatureEditConfig = SignatureEditConfig(),
    val savedSignatures: List<SavedSignatureItem> = emptyList(),
    val globalPlacement: SignaturePlacementConfig = SignaturePlacementConfig(),
    val previewDocPath: String? = null,
    val previewPageIndex: Int = 0,
    val previewBitmap: Bitmap? = null,
    val isRenderingPreview: Boolean = false,
    val previewError: String? = null,
    val isBatchRunning: Boolean = false,
    val batchProgress: Float = 0f,
    val batchStatusLabel: String = "",
    val batchResults: List<BulkSignItemResult> = emptyList(),
    val exportedZipFile: File? = null,
    val isExportingZip: Boolean = false,
    val statusMessage: String? = null
) {
    val activeSignature: Bitmap?
        get() = editedSignatureBitmap ?: rawSignatureBitmap

    val activePreviewItem: BulkSignPdfItem?
        get() = selectedPdfs.firstOrNull { it.filePath == previewDocPath } ?: selectedPdfs.firstOrNull()

    val succeededResults: List<BulkSignItemResult>
        get() = batchResults.filter { it.status == BulkSignFileStatus.SUCCESS && it.outputFile?.exists() == true }

    val failedResults: List<BulkSignItemResult>
        get() = batchResults.filter { it.status == BulkSignFileStatus.FAILED }
}

class BulkSignatureViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val db = PaperPilotDatabase.getInstance(appContext)
    private val docDao = db.documentDao()
    private val historyDao = db.historyDao()

    private val _uiState = MutableStateFlow(BulkSignatureUiState())
    val uiState: StateFlow<BulkSignatureUiState> = _uiState.asStateFlow()

    private var editJob: Job? = null
    private var previewJob: Job? = null
    private var batchJob: Job? = null

    init {
        PdfEngineCore.ensureInitialized(appContext)
        refreshSavedSignatures()
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun setStep(step: Int) {
        val clamped = step.coerceIn(0, 5)
        _uiState.update { it.copy(currentStep = clamped) }
        if (clamped == 3) {
            ensurePreviewLoaded()
        }
    }

    // --- SCREEN 1: BULK PDF SELECTION ---

    fun addPdfUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isImportingPdfs = true) }
            val newlyAdded = mutableListOf<BulkSignPdfItem>()
            var errorCount = 0
            for (uri in uris) {
                val imported = PdfEngineCore.importUriToWorkspace(appContext, uri)
                imported.fold(
                    onSuccess = { file ->
                        val item = BulkSignatureEngine.inspectPdfForBulkSign(appContext, file)
                        newlyAdded.add(item)
                        if (item.isValidForSigning) {
                            indexPdfInRoom(file, item.pageCount, item.isEncrypted)
                        }
                    },
                    onFailure = {
                        errorCount++
                    }
                )
            }
            _uiState.update { state ->
                val existingPaths = state.selectedPdfs.map { it.filePath }.toSet()
                val merged = state.selectedPdfs + newlyAdded.filterNot { it.filePath in existingPaths }
                state.copy(
                    selectedPdfs = merged,
                    isImportingPdfs = false,
                    previewDocPath = state.previewDocPath ?: merged.firstOrNull { it.isValidForSigning }?.filePath ?: merged.firstOrNull()?.filePath,
                    statusMessage = when {
                        errorCount > 0 && newlyAdded.isNotEmpty() ->
                            "Added ${newlyAdded.size} PDF(s); $errorCount file(s) could not be read."
                        errorCount > 0 ->
                            "Could not import $errorCount selected file(s)."
                        newlyAdded.isNotEmpty() ->
                            "Added ${newlyAdded.size} PDF(s) to signing queue."
                        else -> null
                    }
                )
            }
        }
    }

    fun addLocalPdfFiles(files: List<File>) {
        if (files.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isImportingPdfs = true) }
            val existingPaths = _uiState.value.selectedPdfs.map { it.filePath }.toSet()
            val inspected = files
                .distinctBy { it.absolutePath }
                .filterNot { it.absolutePath in existingPaths }
                .map { BulkSignatureEngine.inspectPdfForBulkSign(appContext, it) }

            _uiState.update { state ->
                val merged = state.selectedPdfs + inspected
                state.copy(
                    selectedPdfs = merged,
                    isImportingPdfs = false,
                    previewDocPath = state.previewDocPath ?: merged.firstOrNull { it.isValidForSigning }?.filePath ?: merged.firstOrNull()?.filePath,
                    statusMessage = if (inspected.isNotEmpty()) "Added ${inspected.size} workspace PDF(s)." else "Selected PDF(s) already in queue."
                )
            }
        }
    }

    fun removePdf(filePath: String) {
        _uiState.update { state ->
            val nextList = state.selectedPdfs.filterNot { it.filePath == filePath }
            val nextPreview = if (state.previewDocPath == filePath) {
                nextList.firstOrNull { it.isValidForSigning }?.filePath ?: nextList.firstOrNull()?.filePath
            } else {
                state.previewDocPath
            }
            state.copy(selectedPdfs = nextList, previewDocPath = nextPreview)
        }
        if (_uiState.value.currentStep == 3) ensurePreviewLoaded()
    }

    fun movePdf(fromIndex: Int, toIndex: Int) {
        _uiState.update { state ->
            if (fromIndex !in state.selectedPdfs.indices || toIndex !in state.selectedPdfs.indices) {
                return@update state
            }
            val mutable = state.selectedPdfs.toMutableList()
            val item = mutable.removeAt(fromIndex)
            mutable.add(toIndex, item)
            state.copy(selectedPdfs = mutable)
        }
    }

    fun clearAllPdfs() {
        previewJob?.cancel()
        _uiState.update {
            it.copy(
                selectedPdfs = emptyList(),
                previewDocPath = null,
                previewBitmap = null,
                previewPageIndex = 0,
                batchResults = emptyList(),
                exportedZipFile = null,
                statusMessage = "Cleared PDF signing queue."
            )
        }
    }

    // --- SCREEN 2: SIGNATURE UPLOAD / DRAW / TYPE / SAVED ---

    fun refreshSavedSignatures() {
        viewModelScope.launch {
            val items = BulkSignatureEngine.listSavedSignatures(appContext)
            _uiState.update { it.copy(savedSignatures = items) }
        }
    }

    fun importSignatureFromUri(uri: Uri) {
        viewModelScope.launch {
            val decoded = ConversionAndImageEngine.decodeUriBitmap(appContext, uri)
            decoded.fold(
                onSuccess = { bmp ->
                    val hasTransparency = withContext(Dispatchers.Default) { detectHasTransparency(bmp) }
                    val defaultEdit = SignatureEditConfig(
                        // Auto-remove light background for opaque paper photos (JPG/JPEG), keep transparent PNGs untouched
                        removeLightBackground = !hasTransparency,
                        backgroundThreshold = 225
                    )
                    applyRawSignature(bmp, "Uploaded Signature", defaultEdit)
                    _uiState.update {
                        it.copy(
                            statusMessage = if (hasTransparency) {
                                "Transparent PNG signature loaded."
                            } else {
                                "Signature image loaded — paper background removal enabled in Editor."
                            }
                        )
                    }
                },
                onFailure = { err ->
                    _uiState.update { it.copy(statusMessage = err.localizedMessage ?: "Failed to load signature image (PNG/JPG/JPEG).") }
                }
            )
        }
    }

    fun applyDrawnSignature(strokes: List<DrawnStroke>) {
        viewModelScope.launch {
            val bmp = withContext(Dispatchers.Default) {
                BulkSignatureEngine.renderDrawnSignature(strokes)
            }
            if (bmp == null) {
                _uiState.update { it.copy(statusMessage = "Draw your signature on the canvas first.") }
                return@launch
            }
            applyRawSignature(bmp, "Drawn Signature", SignatureEditConfig())
            _uiState.update { it.copy(statusMessage = "Drawn signature ready.") }
        }
    }

    fun applyTypedSignature(text: String, style: TypedSignatureStyle, inkColorArgb: Int) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            _uiState.update { it.copy(statusMessage = "Enter text to generate a typed signature.") }
            return
        }
        viewModelScope.launch {
            val bmp = withContext(Dispatchers.Default) {
                BulkSignatureEngine.renderTypedSignature(trimmed, style, inkColorArgb)
            }
            if (bmp == null) {
                _uiState.update { it.copy(statusMessage = "Unable to render typed signature.") }
                return@launch
            }
            applyRawSignature(bmp, trimmed.take(28), SignatureEditConfig())
            _uiState.update { it.copy(statusMessage = "Typed signature (${style.label}) ready.") }
        }
    }

    fun selectSavedSignature(item: SavedSignatureItem) {
        viewModelScope.launch {
            BulkSignatureEngine.loadSignatureBitmap(item.filePath).fold(
                onSuccess = { bmp ->
                    applyRawSignature(bmp, item.name, SignatureEditConfig())
                    _uiState.update { it.copy(statusMessage = "Selected saved signature '${item.name}'.") }
                },
                onFailure = { err ->
                    _uiState.update { it.copy(statusMessage = err.localizedMessage ?: "Could not load saved signature.") }
                }
            )
        }
    }

    fun deleteSavedSignature(item: SavedSignatureItem) {
        viewModelScope.launch {
            BulkSignatureEngine.deleteSavedSignature(item)
            refreshSavedSignatures()
            _uiState.update { it.copy(statusMessage = "Deleted saved signature '${item.name}'.") }
        }
    }

    private fun applyRawSignature(bitmap: Bitmap, name: String, editConfig: SignatureEditConfig) {
        editJob?.cancel()
        editJob = viewModelScope.launch {
            val edited = withContext(Dispatchers.Default) {
                BulkSignatureEngine.editSignatureBitmap(bitmap, editConfig)
            }
            // Adjust default placement height fraction to match signature aspect ratio cleanly
            val aspect = edited.height.toFloat() / edited.width.coerceAtLeast(1).toFloat()
            _uiState.update { state ->
                val adjustedHeight = (state.globalPlacement.widthFraction * aspect * (612f / 792f))
                    .coerceIn(0.04f, 0.35f)
                state.copy(
                    rawSignatureBitmap = bitmap,
                    editedSignatureBitmap = edited,
                    signatureName = name,
                    editConfig = editConfig,
                    globalPlacement = state.globalPlacement.copy(heightFraction = adjustedHeight)
                )
            }
        }
    }

    private fun detectHasTransparency(bmp: Bitmap): Boolean {
        if (!bmp.hasAlpha()) return false
        val stepX = (bmp.width / 24).coerceAtLeast(1)
        val stepY = (bmp.height / 24).coerceAtLeast(1)
        for (y in 0 until bmp.height step stepY) {
            for (x in 0 until bmp.width step stepX) {
                if (Color.alpha(bmp.getPixel(x, y)) < 245) return true
            }
        }
        return false
    }

    // --- SCREEN 3: SIGNATURE EDITOR ---

    fun updateEditConfig(config: SignatureEditConfig) {
        val raw = _uiState.value.rawSignatureBitmap ?: return
        _uiState.update { it.copy(editConfig = config) }
        editJob?.cancel()
        editJob = viewModelScope.launch {
            val edited = withContext(Dispatchers.Default) {
                BulkSignatureEngine.editSignatureBitmap(raw, config)
            }
            _uiState.update { it.copy(editedSignatureBitmap = edited) }
        }
    }

    fun autoTrimActiveSignature() {
        val current = _uiState.value.editedSignatureBitmap ?: _uiState.value.rawSignatureBitmap ?: return
        editJob?.cancel()
        editJob = viewModelScope.launch {
            val trimmed = withContext(Dispatchers.Default) {
                BulkSignatureEngine.autoTrimTransparentBounds(current, paddingPx = 14)
            }
            _uiState.update {
                it.copy(
                    rawSignatureBitmap = trimmed,
                    editedSignatureBitmap = trimmed,
                    editConfig = it.editConfig.copy(cropLeft = 0f, cropTop = 0f, cropRight = 0f, cropBottom = 0f),
                    statusMessage = "Auto-trimmed transparent edges."
                )
            }
        }
    }

    fun saveEditedSignatureToLibrary(label: String) {
        val bmp = _uiState.value.activeSignature
        if (bmp == null) {
            _uiState.update { it.copy(statusMessage = "Create or upload a signature before saving.") }
            return
        }
        viewModelScope.launch {
            BulkSignatureEngine.saveSignatureToLibrary(appContext, bmp, label).fold(
                onSuccess = { saved ->
                    refreshSavedSignatures()
                    _uiState.update { it.copy(signatureName = saved.name, statusMessage = "Saved '${saved.name}' to local signature library.") }
                },
                onFailure = { err ->
                    _uiState.update { it.copy(statusMessage = err.localizedMessage ?: "Failed to save signature.") }
                }
            )
        }
    }

    // --- SCREEN 4: PDF PREVIEW & PLACEMENT ---

    fun updateGlobalPlacement(config: SignaturePlacementConfig) {
        _uiState.update { it.copy(globalPlacement = config) }
    }

    fun setPerDocumentPlacement(filePath: String, config: SignaturePlacementConfig?) {
        _uiState.update { state ->
            state.copy(
                selectedPdfs = state.selectedPdfs.map { item ->
                    if (item.filePath == filePath) item.copy(customPlacement = config) else item
                }
            )
        }
    }

    fun selectPreviewDocument(filePath: String, pageIndex: Int = 0) {
        val target = _uiState.value.selectedPdfs.firstOrNull { it.filePath == filePath } ?: return
        val clampedPage = pageIndex.coerceIn(0, (target.pageCount - 1).coerceAtLeast(0))
        _uiState.update { it.copy(previewDocPath = filePath, previewPageIndex = clampedPage) }
        renderPreview(filePath, clampedPage)
    }

    fun goToPreviewPage(pageIndex: Int) {
        val item = _uiState.value.activePreviewItem ?: return
        val clamped = pageIndex.coerceIn(0, (item.pageCount - 1).coerceAtLeast(0))
        _uiState.update { it.copy(previewPageIndex = clamped) }
        renderPreview(item.filePath, clamped)
    }

    private fun ensurePreviewLoaded() {
        val item = _uiState.value.activePreviewItem ?: return
        val clamped = _uiState.value.previewPageIndex.coerceIn(0, (item.pageCount - 1).coerceAtLeast(0))
        _uiState.update { it.copy(previewDocPath = item.filePath, previewPageIndex = clamped) }
        renderPreview(item.filePath, clamped)
    }

    private fun renderPreview(filePath: String, pageIndex: Int) {
        previewJob?.cancel()
        previewJob = viewModelScope.launch {
            _uiState.update { it.copy(isRenderingPreview = true, previewError = null) }
            val result = PdfReaderRenderer.renderPageBitmap(File(filePath), pageIndex, targetWidthPx = 960)
            result.fold(
                onSuccess = { bmp ->
                    _uiState.update { it.copy(isRenderingPreview = false, previewBitmap = bmp, previewError = null) }
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isRenderingPreview = false,
                            previewBitmap = null,
                            previewError = err.localizedMessage ?: "Unable to render PDF page preview."
                        )
                    }
                }
            )
        }
    }

    // --- SCREEN 5: BULK PROCESSING & RETRY ---

    fun startBulkSigning() {
        val state = _uiState.value
        val sig = state.activeSignature
        if (state.selectedPdfs.isEmpty()) {
            _uiState.update { it.copy(statusMessage = "Select at least one PDF document first.") }
            return
        }
        if (sig == null || sig.isRecycled) {
            _uiState.update { it.copy(statusMessage = "Create or upload a signature before processing.") }
            return
        }
        batchJob?.cancel()
        batchJob = viewModelScope.launch {
            val initialResults = state.selectedPdfs.map {
                BulkSignItemResult(
                    sourcePath = it.filePath,
                    sourceName = it.displayName,
                    status = BulkSignFileStatus.PENDING,
                    message = "Queued for signing",
                    usedCustomPlacement = it.customPlacement != null
                )
            }
            _uiState.update {
                it.copy(
                    currentStep = 4,
                    isBatchRunning = true,
                    batchProgress = 0.02f,
                    batchStatusLabel = "Preparing ${state.selectedPdfs.size} PDF(s)…",
                    batchResults = initialResults,
                    exportedZipFile = null
                )
            }
            try {
                val results = BulkSignatureEngine.runBulkSign(
                    context = appContext,
                    items = state.selectedPdfs,
                    signatureBitmap = sig,
                    globalPlacement = state.globalPlacement,
                    onItemUpdate = { idx, itemResult ->
                        _uiState.update { s ->
                            val updated = s.batchResults.toMutableList()
                            if (idx in updated.indices) updated[idx] = itemResult
                            s.copy(batchResults = updated)
                        }
                    },
                    onProgress = { prog, msg ->
                        _uiState.update { s -> s.copy(batchProgress = prog, batchStatusLabel = msg) }
                    }
                )
                indexCompletedOutputs(results)
                val succeeded = results.count { it.status == BulkSignFileStatus.SUCCESS }
                val failed = results.count { it.status == BulkSignFileStatus.FAILED }
                _uiState.update {
                    it.copy(
                        isBatchRunning = false,
                        batchProgress = 1f,
                        batchResults = results,
                        batchStatusLabel = "Finished: $succeeded signed, $failed failed.",
                        currentStep = if (succeeded > 0 && failed == 0) 5 else 4,
                        statusMessage = "Bulk signing complete: $succeeded signed" + if (failed > 0) ", $failed failed." else "."
                    )
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        isBatchRunning = false,
                        batchStatusLabel = "Cancelled safely. Original PDFs remain untouched.",
                        statusMessage = "Bulk signing cancelled."
                    )
                }
            }
        }
    }

    fun retryFailedPdfs() {
        val state = _uiState.value
        val sig = state.activeSignature ?: return
        val failedPaths = state.failedResults.map { it.sourcePath }.toSet()
        if (failedPaths.isEmpty()) return
        val retryItems = state.selectedPdfs.filter { it.filePath in failedPaths }
        if (retryItems.isEmpty()) return

        batchJob?.cancel()
        batchJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isBatchRunning = true,
                    batchProgress = 0.05f,
                    batchStatusLabel = "Retrying ${retryItems.size} failed PDF(s)…"
                )
            }
            try {
                val retried = BulkSignatureEngine.runBulkSign(
                    context = appContext,
                    items = retryItems,
                    signatureBitmap = sig,
                    globalPlacement = state.globalPlacement,
                    onProgress = { prog, msg ->
                        _uiState.update { s -> s.copy(batchProgress = prog, batchStatusLabel = msg) }
                    }
                )
                indexCompletedOutputs(retried)
                val byPath = retried.associateBy { it.sourcePath }
                val merged = _uiState.value.batchResults.map { existing ->
                    byPath[existing.sourcePath] ?: existing
                }
                val succeeded = merged.count { it.status == BulkSignFileStatus.SUCCESS }
                val failed = merged.count { it.status == BulkSignFileStatus.FAILED }
                _uiState.update {
                    it.copy(
                        isBatchRunning = false,
                        batchProgress = 1f,
                        batchResults = merged,
                        batchStatusLabel = "Retry finished: $succeeded signed, $failed failed.",
                        currentStep = if (succeeded > 0 && failed == 0) 5 else 4
                    )
                }
            } catch (_: CancellationException) {
                _uiState.update { it.copy(isBatchRunning = false, batchStatusLabel = "Retry cancelled.") }
            }
        }
    }

    fun cancelBulkSigning() {
        batchJob?.cancel()
    }

    // --- SCREEN 6: DOWNLOAD & ZIP EXPORT ---

    fun buildZipArchive(onZipReady: (File) -> Unit = {}) {
        val files = _uiState.value.succeededResults.mapNotNull { it.outputFile }
        if (files.isEmpty()) {
            _uiState.update { it.copy(statusMessage = "No signed PDFs available to export.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isExportingZip = true) }
            BulkSignatureEngine.exportSignedPdfsAsZip(appContext, files).fold(
                onSuccess = { zipFile ->
                    _uiState.update {
                        it.copy(
                            isExportingZip = false,
                            exportedZipFile = zipFile,
                            statusMessage = "ZIP archive ready (${zipFile.name}, ${PdfEngineCore.formatBytes(zipFile.length())})."
                        )
                    }
                    onZipReady(zipFile)
                },
                onFailure = { err ->
                    _uiState.update {
                        it.copy(
                            isExportingZip = false,
                            statusMessage = err.localizedMessage ?: "Failed to create ZIP archive."
                        )
                    }
                }
            )
        }
    }

    fun exportFileToSafUri(sourceFile: File, destUri: Uri) {
        viewModelScope.launch {
            PdfEngineCore.exportFileToUri(appContext, sourceFile, destUri).fold(
                onSuccess = {
                    _uiState.update { it.copy(statusMessage = "Saved ${sourceFile.name} to chosen location.") }
                },
                onFailure = { err ->
                    _uiState.update { it.copy(statusMessage = err.localizedMessage ?: "Export failed.") }
                }
            )
        }
    }

    private suspend fun indexCompletedOutputs(results: List<BulkSignItemResult>) {
        val succeeded = results.filter { it.status == BulkSignFileStatus.SUCCESS && it.outputFile != null }
        for (res in succeeded) {
            val outFile = res.outputFile ?: continue
            val pages = PdfReaderRenderer.getPageCount(appContext, outFile).coerceAtLeast(1)
            indexPdfInRoom(outFile, pages, encrypted = false)
        }
        historyDao.insertJob(
            ProcessingJobEntity(
                operationName = "Bulk PDF Signature",
                sourceName = "${results.size} document(s)",
                outputPath = succeeded.firstOrNull()?.outputFile?.absolutePath,
                succeeded = succeeded.isNotEmpty(),
                summary = "Signed ${succeeded.size}/${results.size} PDF(s) locally (originals preserved)."
            )
        )
    }

    private suspend fun indexPdfInRoom(file: File, pageCount: Int, encrypted: Boolean) {
        if (!file.exists()) return
        val existing = docDao.getByPath(file.absolutePath)
        docDao.upsertDocument(
            LocalDocumentEntity(
                filePath = file.absolutePath,
                displayName = file.name,
                fileSizeBytes = file.length(),
                pageCount = pageCount.coerceAtLeast(1),
                starred = existing?.starred ?: false,
                encrypted = encrypted,
                ocrProcessed = existing?.ocrProcessed ?: false,
                lastPageIndex = existing?.lastPageIndex ?: 0,
                lastOpenedAt = System.currentTimeMillis()
            )
        )
    }
}
