package com.example.paperpilot.ui.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.paperpilot.data.local.LocalDocumentEntity
import com.example.paperpilot.data.local.PaperPilotDatabase
import com.example.paperpilot.data.local.ProcessingJobEntity
import com.example.paperpilot.domain.model.BulkPdfItem
import com.example.paperpilot.domain.model.BulkSignItemStatus
import com.example.paperpilot.domain.model.BulkSignJobItem
import com.example.paperpilot.domain.model.BulkSignStep
import com.example.paperpilot.domain.model.SavedSignatureRecord
import com.example.paperpilot.domain.model.SignatureCreationMethod
import com.example.paperpilot.domain.model.SignatureEditParams
import com.example.paperpilot.domain.model.SignaturePageScope
import com.example.paperpilot.domain.model.SignaturePlacementConfig
import com.example.paperpilot.domain.model.SignaturePositionPreset
import com.example.paperpilot.domain.model.TypedSignatureFont
import com.example.paperpilot.engine.BulkSignatureEngine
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
    val currentStep: BulkSignStep = BulkSignStep.SELECT_PDFS,
    val selectedPdfs: List<BulkPdfItem> = emptyList(),
    val isImportingFiles: Boolean = false,
    val activeCreationMethod: SignatureCreationMethod = SignatureCreationMethod.UPLOAD_IMAGE,
    val rawSignatureBitmap: Bitmap? = null,
    val editedSignatureBitmap: Bitmap? = null,
    val signatureLabel: String = "My Signature",
    val editParams: SignatureEditParams = SignatureEditParams(),
    val typedText: String = "",
    val typedFont: TypedSignatureFont = TypedSignatureFont.CLASSIC_CURSIVE,
    val savedSignatures: List<SavedSignatureRecord> = emptyList(),
    val globalPlacement: SignaturePlacementConfig = SignaturePlacementConfig(),
    val previewPdfId: String? = null,
    val previewPageIndex: Int = 0,
    val previewPageBitmap: Bitmap? = null,
    val isRenderingPreview: Boolean = false,
    val previewRenderError: String? = null,
    val jobs: List<BulkSignJobItem> = emptyList(),
    val isProcessingBatch: Boolean = false,
    val overallProgress: Float = 0f,
    val processingStatusText: String = "",
    val exportedZipPath: String? = null,
    val isBuildingZip: Boolean = false,
    val snackbarMessage: String? = null
) {
    val validPdfCount: Int get() = selectedPdfs.count { it.validationError == null }
    val succeededJobs: List<BulkSignJobItem> get() = jobs.filter { it.status == BulkSignItemStatus.SUCCESS && it.outputFilePath != null }
    val failedJobs: List<BulkSignJobItem> get() = jobs.filter { it.status == BulkSignItemStatus.FAILED }

    fun activePreviewPdf(): BulkPdfItem? =
        selectedPdfs.firstOrNull { it.id == previewPdfId }
            ?: selectedPdfs.firstOrNull { it.validationError == null }
            ?: selectedPdfs.firstOrNull()

    fun effectivePlacementFor(pdf: BulkPdfItem?): SignaturePlacementConfig {
        if (pdf == null || globalPlacement.reusablePositionForAll) return globalPlacement
        return pdf.customPlacementOverride ?: globalPlacement
    }
}

class BulkSignatureViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val db = PaperPilotDatabase.getInstance(appContext)
    private val docDao = db.documentDao()
    private val historyDao = db.historyDao()

    private val _uiState = MutableStateFlow(BulkSignatureUiState())
    val uiState: StateFlow<BulkSignatureUiState> = _uiState.asStateFlow()

    private var batchJob: Job? = null
    private var previewJob: Job? = null
    private var editJob: Job? = null

    init {
        PdfEngineCore.ensureInitialized(appContext)
        refreshSavedSignatures()
    }

    fun dismissMessage() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun goToStep(step: BulkSignStep) {
        val st = _uiState.value
        if (step == BulkSignStep.PREVIEW_AND_PLACE && st.previewPageBitmap == null) {
            val target = st.activePreviewPdf()
            if (target != null) renderPreviewFor(target, 0)
        }
        _uiState.update { it.copy(currentStep = step) }
    }

    fun goBackStep(): Boolean {
        val current = _uiState.value.currentStep
        if (current == BulkSignStep.SELECT_PDFS) return false
        if (current == BulkSignStep.PROCESSING && _uiState.value.isProcessingBatch) {
            cancelBulkSigning()
        }
        val prev = BulkSignStep.entries.firstOrNull { it.index == current.index - 1 } ?: BulkSignStep.SELECT_PDFS
        _uiState.update { it.copy(currentStep = prev) }
        return true
    }

    // --- Step 1: Bulk PDF Selection ---

    fun addPdfUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isImportingFiles = true) }
            val added = mutableListOf<BulkPdfItem>()
            var skippedErrors = 0
            for (uri in uris) {
                val importRes = PdfEngineCore.importUriToWorkspace(appContext, uri)
                if (importRes.isSuccess) {
                    val file = importRes.getOrThrow()
                    val inspected = BulkSignatureEngine.inspectPdfForBulkSign(appContext, file)
                    added.add(inspected)
                    if (inspected.validationError == null) {
                        indexDocumentInRoom(file, inspected.pageCount, inspected.isEncrypted)
                    }
                } else {
                    skippedErrors++
                    val displayName = PdfEngineCore.queryDisplayName(appContext, uri) ?: "Selected file"
                    added.add(
                        BulkPdfItem(
                            id = "err_${System.nanoTime()}",
                            filePath = "",
                            displayName = displayName,
                            fileSizeBytes = 0L,
                            pageCount = 0,
                            validationError = importRes.exceptionOrNull()?.localizedMessage ?: "Unsupported or invalid PDF file."
                        )
                    )
                }
            }
            _uiState.update { st ->
                val existingPaths = st.selectedPdfs.map { it.filePath }.filter { it.isNotBlank() }.toSet()
                val merged = st.selectedPdfs + added.filter { it.filePath.isBlank() || it.filePath !in existingPaths }
                val previewId = st.previewPdfId ?: merged.firstOrNull { it.validationError == null }?.id
                st.copy(
                    selectedPdfs = merged,
                    previewPdfId = previewId,
                    isImportingFiles = false,
                    snackbarMessage = if (skippedErrors > 0) {
                        "Added ${added.size} file(s); $skippedErrors file(s) need attention."
                    } else {
                        "Added ${added.size} PDF file(s) for bulk signing."
                    }
                )
            }
        }
    }

    fun addLocalPdfPaths(paths: List<String>) {
        if (paths.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isImportingFiles = true) }
            val existingPaths = _uiState.value.selectedPdfs.map { it.filePath }.toSet()
            val newItems = mutableListOf<BulkPdfItem>()
            for (path in paths) {
                if (path in existingPaths) continue
                val file = File(path)
                val inspected = BulkSignatureEngine.inspectPdfForBulkSign(appContext, file)
                newItems.add(inspected)
            }
            _uiState.update { st ->
                val merged = st.selectedPdfs + newItems
                val previewId = st.previewPdfId ?: merged.firstOrNull { it.validationError == null }?.id
                st.copy(
                    selectedPdfs = merged,
                    previewPdfId = previewId,
                    isImportingFiles = false,
                    snackbarMessage = if (newItems.isNotEmpty()) "Added ${newItems.size} PDF(s) from PaperPilot library." else null
                )
            }
        }
    }

    fun removePdf(id: String) {
        _uiState.update { st ->
            val remaining = st.selectedPdfs.filterNot { it.id == id }
            val newPreviewId = if (st.previewPdfId == id) remaining.firstOrNull { it.validationError == null }?.id else st.previewPdfId
            st.copy(selectedPdfs = remaining, previewPdfId = newPreviewId)
        }
    }

    fun clearAllPdfs() {
        _uiState.update {
            it.copy(
                selectedPdfs = emptyList(),
                previewPdfId = null,
                previewPageBitmap = null,
                jobs = emptyList(),
                exportedZipPath = null
            )
        }
    }

    // --- Step 2 & 3: Signature Creation, Editing & Library ---

    fun setCreationMethod(method: SignatureCreationMethod) {
        _uiState.update { it.copy(activeCreationMethod = method) }
    }

    fun uploadSignatureImageUri(uri: Uri) {
        viewModelScope.launch {
            val res = BulkSignatureEngine.loadSignatureBitmapFromUri(appContext, uri)
            if (res.isSuccess) {
                val bmp = res.getOrThrow()
                val label = PdfEngineCore.queryDisplayName(appContext, uri)?.substringBeforeLast('.') ?: "Uploaded Signature"
                applyNewRawSignature(
                    raw = bmp,
                    label = label,
                    method = SignatureCreationMethod.UPLOAD_IMAGE,
                    autoRemoveWhite = label.endsWith(".jpg", true) || label.endsWith(".jpeg", true)
                )
            } else {
                _uiState.update {
                    it.copy(snackbarMessage = res.exceptionOrNull()?.localizedMessage ?: "Could not load signature image.")
                }
            }
        }
    }

    fun setDrawnSignature(bitmap: Bitmap, label: String = "Handwritten Signature") {
        applyNewRawSignature(
            raw = bitmap,
            label = label,
            method = SignatureCreationMethod.DRAW,
            autoRemoveWhite = false
        )
    }

    fun updateTypedSignature(text: String, font: TypedSignatureFont, colorArgb: Int = _uiState.value.editParams.inkColorArgb) {
        _uiState.update {
            it.copy(
                typedText = text,
                typedFont = font,
                editParams = it.editParams.copy(inkColorArgb = colorArgb)
            )
        }
        if (text.isNotBlank()) {
            val rendered = BulkSignatureEngine.renderTypedSignatureBitmap(text, font, colorArgb)
            applyNewRawSignature(
                raw = rendered,
                label = text.trim().take(28),
                method = SignatureCreationMethod.TYPE,
                autoRemoveWhite = false
            )
        }
    }

    fun selectSavedSignature(record: SavedSignatureRecord) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) {
                BulkSignatureEngine.decodeSignatureBitmapFromFile(File(record.filePath))
            }
            if (res.isSuccess) {
                applyNewRawSignature(
                    raw = res.getOrThrow(),
                    label = record.label,
                    method = SignatureCreationMethod.SAVED_LIBRARY,
                    autoRemoveWhite = false
                )
                _uiState.update { it.copy(snackbarMessage = "Loaded saved signature '${record.label}'.") }
            } else {
                _uiState.update { it.copy(snackbarMessage = "Saved signature file could not be read.") }
            }
        }
    }

    fun saveCurrentSignatureToLibrary(customLabel: String? = null) {
        val st = _uiState.value
        val bmp = st.editedSignatureBitmap ?: st.rawSignatureBitmap ?: return
        viewModelScope.launch {
            val res = BulkSignatureEngine.saveSignatureToLibrary(
                context = appContext,
                bitmap = bmp,
                label = customLabel?.ifBlank { st.signatureLabel } ?: st.signatureLabel,
                method = st.activeCreationMethod
            )
            if (res.isSuccess) {
                refreshSavedSignatures()
                _uiState.update { it.copy(snackbarMessage = "Saved signature to PaperPilot library for reuse.") }
            } else {
                _uiState.update { it.copy(snackbarMessage = "Could not save signature locally.") }
            }
        }
    }

    fun deleteSavedSignature(id: String) {
        viewModelScope.launch {
            val remaining = BulkSignatureEngine.deleteSavedSignature(appContext, id)
            _uiState.update { it.copy(savedSignatures = remaining, snackbarMessage = "Removed saved signature.") }
        }
    }

    private fun refreshSavedSignatures() {
        viewModelScope.launch {
            val saved = BulkSignatureEngine.loadSavedSignatures(appContext)
            _uiState.update { it.copy(savedSignatures = saved) }
        }
    }

    private fun applyNewRawSignature(
        raw: Bitmap,
        label: String,
        method: SignatureCreationMethod,
        autoRemoveWhite: Boolean
    ) {
        val resetParams = SignatureEditParams(
            removeWhiteBackground = autoRemoveWhite,
            inkColorArgb = _uiState.value.editParams.inkColorArgb
        )
        _uiState.update {
            it.copy(
                activeCreationMethod = method,
                rawSignatureBitmap = raw,
                signatureLabel = label,
                editParams = resetParams
            )
        }
        recomputeEditedSignature(raw, resetParams)
    }

    fun updateEditParams(transform: (SignatureEditParams) -> SignatureEditParams) {
        val st = _uiState.value
        val updated = transform(st.editParams)
        _uiState.update { it.copy(editParams = updated) }
        st.rawSignatureBitmap?.let { raw -> recomputeEditedSignature(raw, updated) }
    }

    fun updateSignatureLabel(label: String) {
        _uiState.update { it.copy(signatureLabel = label) }
    }

    private fun recomputeEditedSignature(raw: Bitmap, params: SignatureEditParams) {
        editJob?.cancel()
        editJob = viewModelScope.launch(Dispatchers.Default) {
            val processed = BulkSignatureEngine.processEditedSignatureBitmap(raw, params)
            _uiState.update { it.copy(editedSignatureBitmap = processed) }
        }
    }

    // --- Step 4: PDF Preview & Placement ---

    fun selectPreviewPdf(pdfId: String) {
        val pdf = _uiState.value.selectedPdfs.firstOrNull { it.id == pdfId } ?: return
        _uiState.update { it.copy(previewPdfId = pdfId, previewPageIndex = 0) }
        renderPreviewFor(pdf, 0)
    }

    fun setPreviewPage(pageIndex: Int) {
        val pdf = _uiState.value.activePreviewPdf() ?: return
        val safePage = pageIndex.coerceIn(0, (pdf.pageCount - 1).coerceAtLeast(0))
        _uiState.update { it.copy(previewPageIndex = safePage) }
        renderPreviewFor(pdf, safePage)
    }

    private fun renderPreviewFor(pdf: BulkPdfItem, pageIndex: Int) {
        if (pdf.validationError != null || pdf.filePath.isBlank()) {
            _uiState.update {
                it.copy(
                    previewPageBitmap = null,
                    isRenderingPreview = false,
                    previewRenderError = pdf.validationError ?: "File unavailable for preview."
                )
            }
            return
        }
        previewJob?.cancel()
        previewJob = viewModelScope.launch {
            _uiState.update { it.copy(isRenderingPreview = true, previewRenderError = null) }
            val rendered = PdfReaderRenderer.renderPageBitmap(
                file = File(pdf.filePath),
                pageIndex = pageIndex,
                targetWidthPx = 900,
                darkReadingMode = false
            )
            if (rendered.isSuccess) {
                _uiState.update {
                    it.copy(
                        previewPageBitmap = rendered.getOrThrow(),
                        isRenderingPreview = false,
                        previewRenderError = null
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        previewPageBitmap = null,
                        isRenderingPreview = false,
                        previewRenderError = rendered.exceptionOrNull()?.localizedMessage ?: "Preview unavailable."
                    )
                }
            }
        }
    }

    fun updateActivePlacement(transform: (SignaturePlacementConfig) -> SignaturePlacementConfig) {
        _uiState.update { st ->
            if (st.globalPlacement.reusablePositionForAll) {
                st.copy(globalPlacement = transform(st.globalPlacement))
            } else {
                val active = st.activePreviewPdf() ?: return@update st
                val current = active.customPlacementOverride ?: st.globalPlacement
                val updated = transform(current)
                st.copy(
                    selectedPdfs = st.selectedPdfs.map { item ->
                        if (item.id == active.id) item.copy(customPlacementOverride = updated) else item
                    }
                )
            }
        }
    }

    fun setReusablePositionForAll(reusable: Boolean) {
        _uiState.update { st ->
            st.copy(globalPlacement = st.globalPlacement.copy(reusablePositionForAll = reusable))
        }
    }

    fun applyPositionPreset(preset: SignaturePositionPreset) {
        updateActivePlacement { cfg ->
            if (preset == SignaturePositionPreset.CUSTOM) {
                cfg.copy(preset = preset)
            } else {
                cfg.copy(
                    preset = preset,
                    xFraction = preset.defaultX,
                    yFractionFromTop = preset.defaultYFromTop
                )
            }
        }
    }

    fun moveSignatureByDelta(dxFraction: Float, dyFraction: Float) {
        updateActivePlacement { cfg ->
            cfg.copy(
                preset = SignaturePositionPreset.CUSTOM,
                xFraction = (cfg.xFraction + dxFraction).coerceIn(0.01f, (1f - cfg.widthFraction).coerceAtLeast(0.05f)),
                yFractionFromTop = (cfg.yFractionFromTop + dyFraction).coerceIn(0.01f, 0.90f)
            )
        }
    }

    fun setPageScope(scope: SignaturePageScope) {
        updateActivePlacement { it.copy(pageScope = scope) }
    }

    fun setSpecificPagesExpression(expr: String) {
        updateActivePlacement { it.copy(specificPagesExpression = expr) }
    }

    // --- Step 5: Bulk Processing Dashboard ---

    fun startBulkSigning() {
        val st = _uiState.value
        val sigBmp = st.editedSignatureBitmap ?: st.rawSignatureBitmap
        if (sigBmp == null) {
            _uiState.update { it.copy(snackbarMessage = "Create or upload a signature first.") }
            return
        }
        if (st.selectedPdfs.isEmpty()) {
            _uiState.update { it.copy(snackbarMessage = "Select at least one PDF document.") }
            return
        }

        val initialJobs = st.selectedPdfs.map { pdf ->
            BulkSignJobItem(source = pdf, status = BulkSignItemStatus.PENDING)
        }
        _uiState.update {
            it.copy(
                currentStep = BulkSignStep.PROCESSING,
                jobs = initialJobs,
                isProcessingBatch = true,
                overallProgress = 0f,
                processingStatusText = "Preparing ${initialJobs.size} PDF document(s)...",
                exportedZipPath = null
            )
        }
        runJobList(initialJobs, sigBmp)
    }

    fun retryFailedFiles() {
        val st = _uiState.value
        val sigBmp = st.editedSignatureBitmap ?: st.rawSignatureBitmap ?: return
        val failedIds = st.failedJobs.map { it.source.id }.toSet()
        if (failedIds.isEmpty()) return

        val refreshedJobs = st.jobs.map { job ->
            if (job.source.id in failedIds) {
                job.copy(status = BulkSignItemStatus.PENDING, errorMessage = null)
            } else job
        }
        _uiState.update {
            it.copy(
                currentStep = BulkSignStep.PROCESSING,
                jobs = refreshedJobs,
                isProcessingBatch = true,
                overallProgress = 0f,
                processingStatusText = "Retrying ${failedIds.size} failed file(s)...",
                exportedZipPath = null
            )
        }
        runJobList(refreshedJobs, sigBmp, onlyPending = true)
    }

    fun cancelBulkSigning() {
        batchJob?.cancel()
        _uiState.update {
            it.copy(
                isProcessingBatch = false,
                processingStatusText = "Batch signing cancelled safely. Completed files are preserved."
            )
        }
        BulkSignatureEngine.cleanupTemporarySignatureFiles(appContext)
    }

    private fun runJobList(
        initialJobs: List<BulkSignJobItem>,
        sigBmp: Bitmap,
        onlyPending: Boolean = false
    ) {
        batchJob?.cancel()
        batchJob = viewModelScope.launch {
            val totalToRun = if (onlyPending) {
                initialJobs.count { it.status == BulkSignItemStatus.PENDING }.coerceAtLeast(1)
            } else {
                initialJobs.size.coerceAtLeast(1)
            }
            var processedCount = 0
            val mutableJobs = initialJobs.toMutableList()

            try {
                for (index in mutableJobs.indices) {
                    val current = mutableJobs[index]
                    if (onlyPending && current.status != BulkSignItemStatus.PENDING) continue

                    mutableJobs[index] = current.copy(status = BulkSignItemStatus.PROCESSING, errorMessage = null)
                    _uiState.update {
                        it.copy(
                            jobs = mutableJobs.toList(),
                            processingStatusText = "Signing ${processedCount + 1} of $totalToRun: ${current.source.displayName}"
                        )
                    }

                    val placement = _uiState.value.effectivePlacementFor(current.source)
                    val result = if (current.source.validationError != null) {
                        // Re-inspect in case user unlocked/replaced file, otherwise report clear error
                        val recheck = if (current.source.filePath.isNotBlank()) {
                            BulkSignatureEngine.inspectPdfForBulkSign(appContext, File(current.source.filePath))
                        } else current.source
                        if (recheck.validationError != null) {
                            BulkSignatureEngine.SingleSignResult(false, errorMessage = recheck.validationError)
                        } else {
                            BulkSignatureEngine.applySignatureToSinglePdf(
                                context = appContext,
                                sourceFile = File(recheck.filePath),
                                signatureBitmap = sigBmp,
                                placement = placement
                            )
                        }
                    } else {
                        BulkSignatureEngine.applySignatureToSinglePdf(
                            context = appContext,
                            sourceFile = File(current.source.filePath),
                            signatureBitmap = sigBmp,
                            placement = placement
                        )
                    }

                    if (result.success && result.outputFile != null) {
                        val outFile = result.outputFile
                        mutableJobs[index] = current.copy(
                            status = BulkSignItemStatus.SUCCESS,
                            outputFilePath = outFile.absolutePath,
                            outputSizeBytes = outFile.length(),
                            signedPagesCount = result.signedPagesCount,
                            errorMessage = null
                        )
                        val outPages = PdfReaderRenderer.getPageCount(appContext, outFile)
                        indexDocumentInRoom(outFile, outPages, false)
                    } else {
                        mutableJobs[index] = current.copy(
                            status = BulkSignItemStatus.FAILED,
                            errorMessage = result.errorMessage ?: "Failed to sign PDF."
                        )
                    }

                    processedCount++
                    _uiState.update {
                        it.copy(
                            jobs = mutableJobs.toList(),
                            overallProgress = processedCount.toFloat() / totalToRun.toFloat()
                        )
                    }
                }

                val okCount = mutableJobs.count { it.status == BulkSignItemStatus.SUCCESS }
                val failCount = mutableJobs.count { it.status == BulkSignItemStatus.FAILED }
                recordHistory(
                    summary = "Bulk signed $okCount/${mutableJobs.size} PDF(s)" + if (failCount > 0) " ($failCount failed)" else "",
                    succeeded = okCount > 0,
                    outputPath = mutableJobs.firstOrNull { it.outputFilePath != null }?.outputFilePath
                )

                _uiState.update {
                    it.copy(
                        jobs = mutableJobs.toList(),
                        isProcessingBatch = false,
                        overallProgress = 1f,
                        processingStatusText = "Completed: $okCount signed" + if (failCount > 0) ", $failCount failed." else ".",
                        currentStep = if (failCount == 0 && okCount > 0) BulkSignStep.COMPLETED else BulkSignStep.PROCESSING
                    )
                }
            } catch (_: CancellationException) {
                _uiState.update { it.copy(isProcessingBatch = false) }
            } finally {
                // Delete temporary signature staging files as soon as batch finishes
                BulkSignatureEngine.cleanupTemporarySignatureFiles(appContext)
            }
        }
    }

    // --- Step 6: ZIP & Individual Downloads ---

    fun prepareZipArchive(onReady: (File) -> Unit = {}) {
        val signedFiles = _uiState.value.succeededJobs.mapNotNull { it.outputFilePath?.let(::File) }
        if (signedFiles.isEmpty()) {
            _uiState.update { it.copy(snackbarMessage = "No signed PDFs available to export.") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isBuildingZip = true) }
            val res = BulkSignatureEngine.exportSignedPdfsToZip(appContext, signedFiles)
            if (res.isSuccess) {
                val zipFile = res.getOrThrow()
                _uiState.update {
                    it.copy(
                        isBuildingZip = false,
                        exportedZipPath = zipFile.absolutePath,
                        snackbarMessage = "ZIP ready (${PdfEngineCore.formatBytes(zipFile.length())}) with ${signedFiles.size} signed PDFs."
                    )
                }
                onReady(zipFile)
            } else {
                _uiState.update {
                    it.copy(
                        isBuildingZip = false,
                        snackbarMessage = res.exceptionOrNull()?.localizedMessage ?: "Failed to create ZIP archive."
                    )
                }
            }
        }
    }

    fun exportFileToUserUri(sourcePath: String, destUri: Uri, label: String) {
        viewModelScope.launch {
            val res = PdfEngineCore.exportFileToUri(appContext, File(sourcePath), destUri)
            _uiState.update {
                it.copy(
                    snackbarMessage = if (res.isSuccess) {
                        "Downloaded $label successfully."
                    } else {
                        res.exceptionOrNull()?.localizedMessage ?: "Export failed."
                    }
                )
            }
        }
    }

    private suspend fun indexDocumentInRoom(file: File, pageCount: Int, encrypted: Boolean) {
        runCatching {
            docDao.upsertDocument(
                LocalDocumentEntity(
                    filePath = file.absolutePath,
                    displayName = file.name,
                    fileSizeBytes = file.length(),
                    pageCount = pageCount.coerceAtLeast(1),
                    lastOpenedAt = System.currentTimeMillis(),
                    starred = false,
                    encrypted = encrypted,
                    ocrProcessed = false,
                    folderTag = "Signed"
                )
            )
        }
    }

    private suspend fun recordHistory(summary: String, succeeded: Boolean, outputPath: String?) {
        runCatching {
            historyDao.insertJob(
                ProcessingJobEntity(
                    operationName = "Bulk Sign PDF",
                    sourceName = "${_uiState.value.selectedPdfs.size} PDF(s)",
                    outputPath = outputPath,
                    succeeded = succeeded,
                    summary = summary,
                    createdAt = System.currentTimeMillis()
                )
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        batchJob?.cancel()
        previewJob?.cancel()
        editJob?.cancel()
        BulkSignatureEngine.cleanupTemporarySignatureFiles(appContext)
    }
}
