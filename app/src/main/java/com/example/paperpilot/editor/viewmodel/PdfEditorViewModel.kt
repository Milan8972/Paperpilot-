package com.example.paperpilot.editor.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.paperpilot.domain.model.AnnotationTool
import com.example.paperpilot.editor.engine.PdfEditorSaveEngine
import com.example.paperpilot.editor.engine.PdfObjectInspector
import com.example.paperpilot.editor.model.EditableAnnotation
import com.example.paperpilot.editor.model.EditableImageObject
import com.example.paperpilot.editor.model.EditableTextBlock
import com.example.paperpilot.editor.model.EditorColorPalette
import com.example.paperpilot.editor.model.EditorSaveResult
import com.example.paperpilot.editor.model.EditorSessionSnapshot
import com.example.paperpilot.editor.model.EditorTab
import com.example.paperpilot.editor.model.EditorTextAlignment
import com.example.paperpilot.editor.model.EditorToolMode
import com.example.paperpilot.editor.model.ImageOrigin
import com.example.paperpilot.editor.model.TextBlockOrigin
import com.example.paperpilot.engine.ConversionAndImageEngine
import com.example.paperpilot.engine.OcrAndScanEngine
import com.example.paperpilot.engine.PdfEditorAndAnnotator
import com.example.paperpilot.engine.PdfEngineCore
import com.example.paperpilot.engine.PdfPageManager
import com.example.paperpilot.engine.PdfReaderRenderer
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs

data class PdfEditorUiState(
    val activeTab: EditorTab = EditorTab.EDIT,
    val toolMode: EditorToolMode = EditorToolMode.SELECT,
    val editAllActive: Boolean = false,
    val activeFilePath: String? = null,
    val currentPageIndex: Int = 0,
    val totalPages: Int = 0,
    val zoomScale: Float = 1.0f,
    val darkReadingMode: Boolean = false,
    val renderedPage: Bitmap? = null,
    val isLoadingPage: Boolean = false,
    val pageError: String? = null,
    val pageWidthPt: Float = 595f,
    val pageHeightPt: Float = 842f,
    val isScannedPage: Boolean = false,
    val linksCountOnPage: Int = 0,
    val inspectedPages: Set<Int> = emptySet(),
    val textBlocksByPage: Map<Int, List<EditableTextBlock>> = emptyMap(),
    val imagesByPage: Map<Int, List<EditableImageObject>> = emptyMap(),
    val annotationsByPage: Map<Int, List<EditableAnnotation>> = emptyMap(),
    val selectedTextId: String? = null,
    val selectedTextIds: Set<String> = emptySet(),
    val inlineEditingTextId: String? = null,
    val selectedImageId: String? = null,
    val selectedAnnotationId: String? = null,
    val hasClipboardObject: Boolean = false,
    val annotationColorArgb: Int = EditorColorPalette.annotationColors.first().second,
    val annotationStrokeWidthPt: Float = 2.5f,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val hasUnsavedChanges: Boolean = false,
    val isSaving: Boolean = false,
    val isRunningOcr: Boolean = false,
    val inlineStatusMessage: String? = null
) {
    val currentPageTextBlocks: List<EditableTextBlock>
        get() = textBlocksByPage[currentPageIndex].orEmpty().filterNot { it.isDeleted }

    val currentPageImages: List<EditableImageObject>
        get() = imagesByPage[currentPageIndex].orEmpty().filterNot { it.isDeleted }

    val currentPageAnnotations: List<EditableAnnotation>
        get() = annotationsByPage[currentPageIndex].orEmpty()

    val selectedTextBlock: EditableTextBlock?
        get() = currentPageTextBlocks.firstOrNull { it.id == selectedTextId }

    val selectedImageObject: EditableImageObject?
        get() = currentPageImages.firstOrNull { it.id == selectedImageId }

    val selectedAnnotation: EditableAnnotation?
        get() = currentPageAnnotations.firstOrNull { it.id == selectedAnnotationId }
}

/**
 * Dedicated ViewModel for the redesigned PaperPilot PDF Editor.
 * Manages real PDF text/image inspection, independent object selection, multi-step Undo/Redo,
 * inline OCR, Find & Replace, annotations, quick page actions, and safe atomic Save / Save As.
 */
class PdfEditorViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext

    private val _uiState = MutableStateFlow(PdfEditorUiState())
    val uiState: StateFlow<PdfEditorUiState> = _uiState.asStateFlow()

    private val undoStack = ArrayDeque<EditorSessionSnapshot>()
    private val redoStack = ArrayDeque<EditorSessionSnapshot>()
    private val maxUndoDepth = 40
    private var pageLoadJob: Job? = null
    private var clipboardTextBlock: EditableTextBlock? = null
    private var clipboardImageObject: EditableImageObject? = null
    private var inlineEditUndoRecordedForId: String? = null

    private val editorExceptionHandler = CoroutineExceptionHandler { _, throwable ->
        Log.e(TAG, "Unhandled PDF editor coroutine error", throwable)
        _uiState.update {
            it.copy(
                isLoadingPage = false,
                isSaving = false,
                isRunningOcr = false,
                inlineStatusMessage = throwable.localizedMessage ?: "An unexpected PDF error occurred."
            )
        }
    }

    override fun onCleared() {
        pageLoadJob?.cancel()
        super.onCleared()
    }

    private fun safeFinite(value: Float, fallback: Float): Float =
        if (value.isFinite()) value else fallback

    fun loadDocument(
        filePath: String,
        pageIndex: Int = 0,
        initialTab: EditorTab? = null,
        forceReload: Boolean = false
    ) {
        val current = _uiState.value
        if (!forceReload && current.activeFilePath == filePath && current.totalPages > 0) {
            if (initialTab != null) selectTab(initialTab)
            if (pageIndex != current.currentPageIndex) goToPage(pageIndex)
            return
        }
        val file = File(filePath)
        if (!file.exists()) {
            Log.w(TAG, "loadDocument: file does not exist: $filePath")
            _uiState.update { it.copy(pageError = "PDF file could not be found.", isLoadingPage = false) }
            return
        }
        Log.d(TAG, "loadDocument: file=${file.name}, pageIndex=$pageIndex, initialTab=$initialTab, forceReload=$forceReload")

        undoStack.clear()
        redoStack.clear()
        inlineEditUndoRecordedForId = null

        val nextTab = initialTab ?: current.activeTab
        val nextTool = defaultToolForTab(nextTab)
        _uiState.update {
            PdfEditorUiState(
                activeTab = nextTab,
                toolMode = nextTool,
                editAllActive = nextTool == EditorToolMode.EDIT_ALL,
                activeFilePath = filePath,
                currentPageIndex = pageIndex.coerceAtLeast(0),
                isLoadingPage = true,
                darkReadingMode = it.darkReadingMode,
                annotationColorArgb = it.annotationColorArgb,
                annotationStrokeWidthPt = it.annotationStrokeWidthPt
            )
        }

        pageLoadJob?.cancel()
        pageLoadJob = viewModelScope.launch(editorExceptionHandler) {
            try {
                val encrypted = PdfReaderRenderer.isPasswordProtected(appContext, file)
                if (encrypted) {
                    _uiState.update {
                        it.copy(
                            isLoadingPage = false,
                            totalPages = 1,
                            pageError = "This PDF is password-protected. Open the Protect tab to unlock it first."
                        )
                    }
                    return@launch
                }
                val count = PdfReaderRenderer.getPageCount(appContext, file).coerceAtLeast(1)
                val safePage = pageIndex.coerceIn(0, count - 1)
                if (!isActive || _uiState.value.activeFilePath != filePath) return@launch
                _uiState.update { it.copy(totalPages = count, currentPageIndex = safePage) }
                loadAndInspectPage(file, safePage, forceInspect = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load PDF document: $filePath", e)
                _uiState.update {
                    it.copy(
                        isLoadingPage = false,
                        pageError = e.localizedMessage ?: "Unable to open this PDF document."
                    )
                }
            }
        }
    }

    fun selectTab(tab: EditorTab) {
        if (tab != EditorTab.EDIT && tab != EditorTab.HOME && _uiState.value.inlineEditingTextId != null) {
            finishInlineTextEditing()
        }
        val nextTool = when (tab) {
            EditorTab.EDIT -> if (_uiState.value.editAllActive) EditorToolMode.EDIT_ALL else EditorToolMode.SELECT
            EditorTab.COMMENT -> if (_uiState.value.toolMode.isAnnotationTool()) _uiState.value.toolMode else EditorToolMode.HIGHLIGHT
            EditorTab.HOME -> EditorToolMode.SELECT
            else -> EditorToolMode.SELECT
        }
        _uiState.update {
            it.copy(
                activeTab = tab,
                toolMode = nextTool,
                editAllActive = tab == EditorTab.EDIT && nextTool == EditorToolMode.EDIT_ALL
            )
        }
    }

    fun setToolMode(mode: EditorToolMode) {
        val clearSelection = mode.isAnnotationTool() || mode == EditorToolMode.HAND
        if (clearSelection && _uiState.value.inlineEditingTextId != null) {
            finishInlineTextEditing()
        }
        if (clearSelection) {
            inlineEditUndoRecordedForId = null
        }
        _uiState.update { state ->
            state.copy(
                toolMode = mode,
                editAllActive = mode == EditorToolMode.EDIT_ALL,
                selectedTextId = if (clearSelection) null else state.selectedTextId,
                selectedTextIds = if (clearSelection) emptySet() else state.selectedTextIds,
                inlineEditingTextId = if (clearSelection) null else state.inlineEditingTextId,
                selectedImageId = if (clearSelection) null else state.selectedImageId,
                selectedAnnotationId = if (clearSelection) null else state.selectedAnnotationId
            )
        }
    }

    fun toggleEditAll() {
        _uiState.update { state ->
            val next = !state.editAllActive
            state.copy(
                activeTab = EditorTab.EDIT,
                editAllActive = next,
                toolMode = if (next) EditorToolMode.EDIT_ALL else EditorToolMode.SELECT
            )
        }
    }

    fun goToPage(index: Int) {
        val state = _uiState.value
        val path = state.activeFilePath ?: return
        val maxIdx = (state.totalPages - 1).coerceAtLeast(0)
        val clamped = index.coerceIn(0, maxIdx)
        if (clamped == state.currentPageIndex && state.renderedPage != null) return

        _uiState.update {
            it.copy(
                currentPageIndex = clamped,
                selectedTextId = null,
                selectedTextIds = emptySet(),
                inlineEditingTextId = null,
                selectedImageId = null,
                selectedAnnotationId = null,
                isLoadingPage = true
            )
        }
        inlineEditUndoRecordedForId = null
        pageLoadJob?.cancel()
        pageLoadJob = viewModelScope.launch(editorExceptionHandler) {
            loadAndInspectPage(File(path), clamped, forceInspect = clamped !in _uiState.value.inspectedPages)
        }
    }

    fun setZoom(scale: Float) {
        val clamped = safeFinite(scale, 1.0f).coerceIn(0.6f, 2.8f)
        if (abs(clamped - _uiState.value.zoomScale) < 0.02f) return
        _uiState.update { it.copy(zoomScale = clamped) }
    }

    fun zoomIn() = setZoom(_uiState.value.zoomScale + 0.2f)
    fun zoomOut() = setZoom(_uiState.value.zoomScale - 0.2f)
    fun resetZoom() = setZoom(1.0f)

    fun toggleDarkReading() {
        val next = !_uiState.value.darkReadingMode
        _uiState.update { it.copy(darkReadingMode = next) }
        val path = _uiState.value.activeFilePath ?: return
        val page = _uiState.value.currentPageIndex
        pageLoadJob?.cancel()
        pageLoadJob = viewModelScope.launch(editorExceptionHandler) {
            loadAndInspectPage(File(path), page, forceInspect = false)
        }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(inlineStatusMessage = null) }
    }

    private suspend fun loadAndInspectPage(file: File, pageIndex: Int, forceInspect: Boolean) {
        val targetPath = file.absolutePath
        val dark = _uiState.value.darkReadingMode
        val bmpResult = PdfReaderRenderer.renderPageBitmap(file, pageIndex, targetWidthPx = 1240, darkReadingMode = dark)

        val currentAfterRender = _uiState.value
        if (currentAfterRender.activeFilePath != targetPath || currentAfterRender.currentPageIndex != pageIndex) {
            return
        }

        if (forceInspect) {
            val inspectionResult = PdfObjectInspector.inspectPage(appContext, file, pageIndex)
            val currentAfterInspect = _uiState.value
            if (currentAfterInspect.activeFilePath != targetPath || currentAfterInspect.currentPageIndex != pageIndex) {
                return
            }
            inspectionResult.fold(
                onSuccess = { inspection ->
                    _uiState.update { state ->
                        val updatedTexts = state.textBlocksByPage.toMutableMap()
                        if (pageIndex !in updatedTexts) {
                            updatedTexts[pageIndex] = inspection.textBlocks
                        }
                        val updatedImages = state.imagesByPage.toMutableMap()
                        if (pageIndex !in updatedImages) {
                            updatedImages[pageIndex] = inspection.imageObjects
                        }
                        state.copy(
                            pageWidthPt = safeFinite(inspection.pageWidthPt, 595f).coerceAtLeast(1f),
                            pageHeightPt = safeFinite(inspection.pageHeightPt, 842f).coerceAtLeast(1f),
                            isScannedPage = inspection.isScannedPage,
                            linksCountOnPage = inspection.linksCount,
                            inspectedPages = state.inspectedPages + pageIndex,
                            textBlocksByPage = updatedTexts,
                            imagesByPage = updatedImages
                        )
                    }
                },
                onFailure = { err ->
                    Log.w(TAG, "Page inspection failed for page $pageIndex of ${file.name}: ${err.message}", err)
                    _uiState.update { state ->
                        state.copy(
                            inlineStatusMessage = err.localizedMessage
                                ?: "Selectable text could not be extracted on page ${pageIndex + 1}. You can still add new text or run OCR."
                        )
                    }
                }
            )
        }

        bmpResult.fold(
            onSuccess = { bmp ->
                if (!bmp.isRecycled) {
                    _uiState.update { it.copy(renderedPage = bmp, isLoadingPage = false, pageError = null) }
                } else {
                    _uiState.update {
                        it.copy(
                            isLoadingPage = false,
                            pageError = "Rendered page image was released unexpectedly. Tap retry or switch pages."
                        )
                    }
                }
            },
            onFailure = { err ->
                val inspectedNow = pageIndex in _uiState.value.inspectedPages
                if (inspectedNow) {
                    Log.w(TAG, "Native PdfRenderer unavailable for page $pageIndex of ${file.name} (${err.message}); using clean paper sheet with inspected PDF objects")
                    val cur = _uiState.value
                    val aspect = (cur.pageHeightPt / cur.pageWidthPt.coerceAtLeast(1f)).coerceIn(0.5f, 2.2f)
                    val fbW = 600
                    val fbH = (fbW * aspect).toInt().coerceIn(300, 1400)
                    val fallbackBmp = Bitmap.createBitmap(fbW, fbH, Bitmap.Config.ARGB_8888).apply {
                        android.graphics.Canvas(this).drawColor(android.graphics.Color.WHITE)
                    }
                    _uiState.update {
                        it.copy(
                            renderedPage = fallbackBmp,
                            isLoadingPage = false,
                            pageError = null
                        )
                    }
                } else {
                    Log.e(TAG, "Failed to render page $pageIndex of ${file.name}", err)
                    _uiState.update {
                        it.copy(
                            isLoadingPage = false,
                            pageError = err.localizedMessage ?: "Unable to render PDF page."
                        )
                    }
                }
            }
        )
    }

    // --- INDEPENDENT SELECTION (IMAGE SELECTION NEVER SELECTS UNDERLYING TEXT) ---

    fun selectObjectAt(normX: Float, normY: Float) {
        if (!normX.isFinite() || !normY.isFinite()) {
            Log.w(TAG, "selectObjectAt: ignored non-finite coords ($normX, $normY)")
            clearSelection()
            return
        }
        val safeX = normX.coerceIn(0f, 1f)
        val safeY = normY.coerceIn(0f, 1f)
        val state = _uiState.value
        val imgHitSlop = 0.014f
        val textHitSlop = 0.016f
        Log.d(
            TAG,
            "selectObjectAt: page=${state.currentPageIndex}, norm=($safeX, $safeY), " +
                "texts=${state.currentPageTextBlocks.size}, images=${state.currentPageImages.size}, anns=${state.currentPageAnnotations.size}"
        )

        // 1. Check images FIRST so image clicks never accidentally select underlying PDF text.
        val hitImage = state.currentPageImages.asReversed().firstOrNull { img ->
            if (!img.x.isFinite() || !img.y.isFinite() || !img.width.isFinite() || !img.height.isFinite()) {
                return@firstOrNull false
            }
            val w = img.width.coerceAtLeast(0.01f)
            val h = img.height.coerceAtLeast(0.01f)
            safeX in (img.x - imgHitSlop)..(img.x + w + imgHitSlop) &&
                safeY in (img.y - imgHitSlop)..(img.y + h + imgHitSlop)
        }
        if (hitImage != null) {
            Log.d(TAG, "selectObjectAt: hit image id=${hitImage.id}")
            inlineEditUndoRecordedForId = null
            _uiState.update {
                it.copy(
                    selectedImageId = hitImage.id,
                    selectedTextId = null,
                    selectedTextIds = emptySet(),
                    inlineEditingTextId = null,
                    selectedAnnotationId = null
                )
            }
            return
        }

        // 2. Check text blocks
        val hitText = state.currentPageTextBlocks.asReversed().firstOrNull { blk ->
            if (!blk.x.isFinite() || !blk.y.isFinite() || !blk.width.isFinite() || !blk.height.isFinite()) {
                return@firstOrNull false
            }
            val w = blk.width.coerceAtLeast(0.01f)
            val h = blk.height.coerceAtLeast(0.01f)
            safeX in (blk.x - textHitSlop)..(blk.x + w + textHitSlop) &&
                safeY in (blk.y - textHitSlop)..(blk.y + h + textHitSlop)
        }
        if (hitText != null) {
            Log.d(TAG, "selectObjectAt: hit text id=${hitText.id}, origin=${hitText.origin}")
            startInlineTextEditing(hitText.id)
            return
        }

        // 3. Check annotations
        val hitAnn = state.currentPageAnnotations.asReversed().firstOrNull { ann ->
            if (!ann.x.isFinite() || !ann.y.isFinite() || !ann.width.isFinite() || !ann.height.isFinite()) {
                return@firstOrNull false
            }
            safeX in (ann.x - 0.02f)..(ann.x + ann.width.coerceAtLeast(0.05f) + 0.02f) &&
                safeY in (ann.y - 0.02f)..(ann.y + ann.height.coerceAtLeast(0.04f) + 0.02f)
        }
        if (hitAnn != null) {
            Log.d(TAG, "selectObjectAt: hit annotation id=${hitAnn.id}")
            inlineEditUndoRecordedForId = null
            _uiState.update {
                it.copy(
                    selectedAnnotationId = hitAnn.id,
                    selectedTextId = null,
                    selectedTextIds = emptySet(),
                    inlineEditingTextId = null,
                    selectedImageId = null
                )
            }
            return
        }

        Log.d(TAG, "selectObjectAt: no object hit -> clearing selection")
        clearSelection()
    }

    fun selectTextBlock(id: String) {
        val target = _uiState.value.currentPageTextBlocks.firstOrNull { it.id == id }
        if (target == null) {
            Log.w(TAG, "selectTextBlock: block id=$id not found on page ${_uiState.value.currentPageIndex}")
            inlineEditUndoRecordedForId = null
            _uiState.update {
                it.copy(
                    selectedTextId = null,
                    selectedTextIds = emptySet(),
                    inlineEditingTextId = null,
                    inlineStatusMessage = "Selected text block is no longer available on this page."
                )
            }
            return
        }
        Log.d(TAG, "selectTextBlock: selected id=$id, origin=${target.origin}, chars=${target.text.length}")
        val keepInline = if (_uiState.value.inlineEditingTextId == id) id else null
        if (keepInline == null) inlineEditUndoRecordedForId = null
        _uiState.update {
            it.copy(
                selectedTextId = id,
                selectedTextIds = setOf(id),
                inlineEditingTextId = keepInline,
                selectedImageId = null,
                selectedAnnotationId = null
            )
        }
    }

    fun startInlineTextEditing(id: String) {
        val target = _uiState.value.currentPageTextBlocks.firstOrNull { it.id == id }
        if (target == null) {
            Log.w(TAG, "startInlineTextEditing: block id=$id not found on page ${_uiState.value.currentPageIndex}")
            return
        }
        if (_uiState.value.inlineEditingTextId != id) {
            inlineEditUndoRecordedForId = null
        }
        Log.d(TAG, "startInlineTextEditing: activating inline edit id=$id, chars=${target.text.length}")
        _uiState.update {
            it.copy(
                selectedTextId = id,
                selectedTextIds = setOf(id),
                inlineEditingTextId = id,
                selectedImageId = null,
                selectedAnnotationId = null
            )
        }
    }

    fun updateInlineTextContent(blockId: String, newText: String) {
        val target = _uiState.value.currentPageTextBlocks.firstOrNull { it.id == blockId } ?: return
        if (target.text == newText) return
        if (inlineEditUndoRecordedForId != blockId) {
            recordUndoCheckpoint()
            inlineEditUndoRecordedForId = blockId
        }
        mutateTextBlock(blockId) { blk ->
            val estHeight = estimateTextBlockHeightNorm(blk, newText)
            blk.copy(
                text = newText,
                height = maxOf(safeFinite(blk.height, 0.04f), estHeight),
                isModified = true
            )
        }
    }

    private fun estimateTextBlockHeightNorm(blk: EditableTextBlock, text: String): Float {
        val safeFont = safeFinite(blk.fontSize, 12f).coerceIn(7f, 72f)
        val pageW = safeFinite(_uiState.value.pageWidthPt, 595f).coerceAtLeast(300f)
        val pageH = safeFinite(_uiState.value.pageHeightPt, 842f).coerceAtLeast(400f)
        val boxWidthPt = (safeFinite(blk.width, 0.30f).coerceIn(0.08f, 0.96f) * pageW).coerceAtLeast(36f)
        val charWidthPt = (safeFont * (0.56f + safeFinite(blk.letterSpacingEm, 0f).coerceAtLeast(0f))).coerceAtLeast(4f)
        val charsPerLine = (boxWidthPt / charWidthPt).toInt().coerceAtLeast(4)
        val visualLines = text.split('\n').sumOf { line ->
            ((line.length + charsPerLine - 1) / charsPerLine).coerceAtLeast(1)
        }.coerceAtLeast(1)
        val lineMult = safeFinite(blk.lineSpacingMultiplier, 1.28f).coerceIn(0.95f, 2.5f)
        return (visualLines * (safeFont * lineMult * 1.15f) / pageH).coerceIn(0.03f, 0.78f)
    }

    fun finishInlineTextEditing() {
        val activeId = _uiState.value.inlineEditingTextId ?: return
        val blk = _uiState.value.currentPageTextBlocks.firstOrNull { it.id == activeId }
        inlineEditUndoRecordedForId = null
        if (blk != null && blk.text.isBlank()) {
            if (blk.origin == TextBlockOrigin.USER_ADDED) {
                mutateTextBlock(activeId) { it.copy(isDeleted = true, isModified = true) }
                _uiState.update { it.copy(inlineEditingTextId = null, selectedTextId = null, selectedTextIds = emptySet()) }
                return
            } else if (blk.originalText.isNotBlank()) {
                mutateTextBlock(activeId) { it.copy(text = it.originalText) }
            }
        }
        _uiState.update { it.copy(inlineEditingTextId = null) }
    }

    fun selectImageObject(id: String) {
        val exists = _uiState.value.currentPageImages.any { it.id == id }
        if (!exists) {
            Log.w(TAG, "selectImageObject: image id=$id not found on page ${_uiState.value.currentPageIndex}")
            _uiState.update { it.copy(selectedImageId = null) }
            return
        }
        Log.d(TAG, "selectImageObject: selected id=$id")
        inlineEditUndoRecordedForId = null
        _uiState.update {
            it.copy(
                selectedImageId = id,
                selectedTextId = null,
                selectedTextIds = emptySet(),
                inlineEditingTextId = null,
                selectedAnnotationId = null
            )
        }
    }

    fun selectAnnotation(id: String) {
        inlineEditUndoRecordedForId = null
        _uiState.update {
            it.copy(
                selectedAnnotationId = id,
                selectedTextId = null,
                selectedTextIds = emptySet(),
                inlineEditingTextId = null,
                selectedImageId = null
            )
        }
    }

    fun clearSelection() {
        finishInlineTextEditing()
        inlineEditUndoRecordedForId = null
        _uiState.update {
            it.copy(
                selectedTextId = null,
                selectedTextIds = emptySet(),
                inlineEditingTextId = null,
                selectedImageId = null,
                selectedAnnotationId = null
            )
        }
    }

    // --- UNDO / REDO SNAPSHOTS ---

    fun recordUndoCheckpoint() {
        val s = _uiState.value
        undoStack.addLast(
            EditorSessionSnapshot(
                textBlocksByPage = s.textBlocksByPage,
                imagesByPage = s.imagesByPage,
                annotationsByPage = s.annotationsByPage,
                selectedTextId = s.selectedTextId,
                selectedImageId = s.selectedImageId,
                selectedAnnotationId = s.selectedAnnotationId
            )
        )
        while (undoStack.size > maxUndoDepth) {
            undoStack.removeFirst()
        }
        redoStack.clear()
        _uiState.update { it.copy(canUndo = undoStack.isNotEmpty(), canRedo = false) }
    }

    fun undo() {
        val prev = undoStack.removeLastOrNull() ?: return
        val s = _uiState.value
        redoStack.addLast(
            EditorSessionSnapshot(
                textBlocksByPage = s.textBlocksByPage,
                imagesByPage = s.imagesByPage,
                annotationsByPage = s.annotationsByPage,
                selectedTextId = s.selectedTextId,
                selectedImageId = s.selectedImageId,
                selectedAnnotationId = s.selectedAnnotationId
            )
        )
        inlineEditUndoRecordedForId = null
        _uiState.update {
            it.copy(
                textBlocksByPage = prev.textBlocksByPage,
                imagesByPage = prev.imagesByPage,
                annotationsByPage = prev.annotationsByPage,
                selectedTextId = prev.selectedTextId,
                selectedTextIds = prev.selectedTextId?.let(::setOf).orEmpty(),
                inlineEditingTextId = null,
                selectedImageId = prev.selectedImageId,
                selectedAnnotationId = prev.selectedAnnotationId,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
                hasUnsavedChanges = undoStack.isNotEmpty()
            )
        }
    }

    fun redo() {
        val next = redoStack.removeLastOrNull() ?: return
        val s = _uiState.value
        undoStack.addLast(
            EditorSessionSnapshot(
                textBlocksByPage = s.textBlocksByPage,
                imagesByPage = s.imagesByPage,
                annotationsByPage = s.annotationsByPage,
                selectedTextId = s.selectedTextId,
                selectedImageId = s.selectedImageId,
                selectedAnnotationId = s.selectedAnnotationId
            )
        )
        inlineEditUndoRecordedForId = null
        _uiState.update {
            it.copy(
                textBlocksByPage = next.textBlocksByPage,
                imagesByPage = next.imagesByPage,
                annotationsByPage = next.annotationsByPage,
                selectedTextId = next.selectedTextId,
                selectedTextIds = next.selectedTextId?.let(::setOf).orEmpty(),
                inlineEditingTextId = null,
                selectedImageId = next.selectedImageId,
                selectedAnnotationId = next.selectedAnnotationId,
                canUndo = undoStack.isNotEmpty(),
                canRedo = redoStack.isNotEmpty(),
                hasUnsavedChanges = true
            )
        }
    }

    // --- TEXT EDITING ---

    fun addNewTextBlock(
        normX: Float,
        normY: Float,
        initialText: String = "Double-tap to edit text"
    ): EditableTextBlock {
        recordUndoCheckpoint()
        val page = _uiState.value.currentPageIndex
        val clampedX = safeFinite(normX, 0.12f).coerceIn(0.04f, 0.72f)
        val clampedY = safeFinite(normY, 0.16f).coerceIn(0.04f, 0.88f)
        val block = EditableTextBlock(
            pageIndex = page,
            originalText = "",
            text = initialText,
            origin = TextBlockOrigin.USER_ADDED,
            x = clampedX,
            y = clampedY,
            width = 0.42f.coerceAtMost((0.96f - clampedX).coerceAtLeast(0.12f)),
            height = 0.06f,
            fontSize = 15f,
            isModified = true
        )
        _uiState.update { state ->
            val updated = state.textBlocksByPage.toMutableMap()
            updated[page] = updated[page].orEmpty() + block
            state.copy(
                textBlocksByPage = updated,
                selectedTextId = block.id,
                selectedTextIds = setOf(block.id),
                selectedImageId = null,
                selectedAnnotationId = null,
                toolMode = if (state.editAllActive) EditorToolMode.EDIT_ALL else EditorToolMode.SELECT,
                hasUnsavedChanges = true,
                inlineStatusMessage = "Added text block. Type directly or drag handles to adjust."
            )
        }
        return block
    }

    fun updateSelectedTextContent(newText: String, hyperlinkUrl: String? = null) {
        val target = _uiState.value.selectedTextBlock
        if (target == null) {
            Log.w(TAG, "updateSelectedTextContent: no selected text block")
            return
        }
        updateTextBlockContent(target.id, newText, hyperlinkUrl)
    }

    fun updateTextBlockContent(blockId: String, newText: String, hyperlinkUrl: String? = null) {
        val target = _uiState.value.currentPageTextBlocks.firstOrNull { it.id == blockId }
        if (target == null) {
            Log.w(TAG, "updateTextBlockContent: target block id=$blockId not found on page ${_uiState.value.currentPageIndex}")
            return
        }
        val sanitizedText = newText.trimEnd()
        if (sanitizedText.isBlank()) {
            _uiState.update { it.copy(inlineStatusMessage = "Text cannot be empty. Use Delete to remove a text block.") }
            return
        }
        Log.d(TAG, "updateTextBlockContent: id=$blockId, oldChars=${target.text.length}, newChars=${sanitizedText.length}")
        recordUndoCheckpoint()
        mutateTextBlock(target.id) { blk ->
            val estHeight = estimateTextBlockHeightNorm(blk, sanitizedText)
            blk.copy(
                text = sanitizedText,
                height = maxOf(safeFinite(blk.height, 0.04f), estHeight),
                hyperlinkUrl = hyperlinkUrl ?: blk.hyperlinkUrl,
                isModified = true
            )
        }
    }

    fun updateSelectedTextStyle(
        fontChoice: PdfEditorAndAnnotator.FontChoice? = null,
        fontSize: Float? = null,
        colorArgb: Int? = null,
        bold: Boolean? = null,
        italic: Boolean? = null,
        underline: Boolean? = null,
        alignment: EditorTextAlignment? = null,
        strikethrough: Boolean? = null,
        highlightColorArgb: Int? = null,
        backgroundColorArgb: Int? = null,
        opacity: Float? = null,
        letterSpacingEm: Float? = null,
        lineSpacingMultiplier: Float? = null,
        rotationDeg: Float? = null
    ) {
        val target = _uiState.value.selectedTextBlock ?: return
        Log.d(
            TAG,
            "updateSelectedTextStyle: id=${target.id}, font=$fontChoice, size=$fontSize, bold=$bold, italic=$italic, underline=$underline, strike=$strikethrough"
        )
        recordUndoCheckpoint()
        mutateTextBlock(target.id) { blk ->
            val nextSize = safeFinite(fontSize ?: blk.fontSize, 12f).coerceIn(7f, 72f)
            val nextOpacity = safeFinite(opacity ?: blk.opacity, 1f).coerceIn(0.15f, 1f)
            val nextLetterSpacing = safeFinite(letterSpacingEm ?: blk.letterSpacingEm, 0f).coerceIn(-0.08f, 0.5f)
            val nextLineSpacing = safeFinite(lineSpacingMultiplier ?: blk.lineSpacingMultiplier, 1.28f).coerceIn(0.9f, 2.5f)
            val nextRot = safeFinite(rotationDeg ?: blk.rotationDeg, 0f).let { raw ->
                val mod = raw % 360f
                if (mod < 0f) mod + 360f else mod
            }
            blk.copy(
                fontChoice = fontChoice ?: blk.fontChoice,
                fontSize = nextSize,
                colorArgb = colorArgb ?: blk.colorArgb,
                bold = bold ?: blk.bold,
                italic = italic ?: blk.italic,
                underline = underline ?: blk.underline,
                strikethrough = strikethrough ?: blk.strikethrough,
                highlightColorArgb = highlightColorArgb ?: blk.highlightColorArgb,
                backgroundColorArgb = backgroundColorArgb ?: blk.backgroundColorArgb,
                alignment = alignment ?: blk.alignment,
                opacity = nextOpacity,
                letterSpacingEm = nextLetterSpacing,
                lineSpacingMultiplier = nextLineSpacing,
                rotationDeg = nextRot,
                isModified = true
            )
        }
    }

    fun rotateSelectedText(deltaDeg: Float = 15f, recordUndo: Boolean = true) {
        if (!deltaDeg.isFinite()) return
        val target = _uiState.value.selectedTextBlock ?: return
        if (recordUndo) recordUndoCheckpoint()
        mutateTextBlock(target.id) { blk ->
            val next = (safeFinite(blk.rotationDeg, 0f) + deltaDeg) % 360f
            blk.copy(rotationDeg = if (next < 0f) next + 360f else next, isModified = true)
        }
    }

    fun rotateTextBlockByDelta(id: String, deltaDeg: Float) {
        if (!deltaDeg.isFinite()) return
        mutateTextBlock(id) { blk ->
            val next = (safeFinite(blk.rotationDeg, 0f) + deltaDeg) % 360f
            blk.copy(rotationDeg = if (next < 0f) next + 360f else next, isModified = true)
        }
    }

    fun selectAllTextOnPage() {
        val blocks = _uiState.value.currentPageTextBlocks
        if (blocks.isEmpty()) {
            _uiState.update { it.copy(inlineStatusMessage = "No selectable text blocks on this page.") }
            return
        }
        val allIds = blocks.map { it.id }.toSet()
        _uiState.update {
            it.copy(
                selectedTextId = blocks.first().id,
                selectedTextIds = allIds,
                selectedImageId = null,
                selectedAnnotationId = null,
                inlineStatusMessage = "Selected all ${allIds.size} text block(s) on page ${it.currentPageIndex + 1}."
            )
        }
    }

    fun copySelectedObject(): Boolean {
        val state = _uiState.value
        val textBlock = state.selectedTextBlock
        if (textBlock != null) {
            clipboardTextBlock = textBlock
            clipboardImageObject = null
            runCatching {
                val cm = appContext.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                cm?.setPrimaryClip(android.content.ClipData.newPlainText("PaperPilot Text", textBlock.text))
            }
            _uiState.update { it.copy(hasClipboardObject = true, inlineStatusMessage = "Copied text block.") }
            return true
        }
        val imageObj = state.selectedImageObject
        if (imageObj != null) {
            clipboardImageObject = imageObj
            clipboardTextBlock = null
            _uiState.update { it.copy(hasClipboardObject = true, inlineStatusMessage = "Copied image object.") }
            return true
        }
        return false
    }

    fun cutSelectedObject(): Boolean {
        if (!copySelectedObject()) return false
        deleteSelectedObject()
        _uiState.update { it.copy(inlineStatusMessage = "Cut selected object to clipboard.") }
        return true
    }

    fun pasteClipboardObject(): Boolean {
        val page = _uiState.value.currentPageIndex
        clipboardTextBlock?.let { src ->
            recordUndoCheckpoint()
            val newX = (src.x + 0.03f).coerceIn(0.02f, (0.98f - src.width).coerceAtLeast(0.02f))
            val newY = (src.y + 0.03f).coerceIn(0.02f, (0.98f - src.height).coerceAtLeast(0.02f))
            val pasted = src.copy(
                id = "txt_${java.util.UUID.randomUUID().toString().take(8)}",
                pageIndex = page,
                originalText = "",
                origin = TextBlockOrigin.USER_ADDED,
                x = newX,
                y = newY,
                origX = newX,
                origY = newY,
                isModified = true,
                isDeleted = false
            )
            _uiState.update { s ->
                val map = s.textBlocksByPage.toMutableMap()
                map[page] = map[page].orEmpty() + pasted
                s.copy(
                    textBlocksByPage = map,
                    selectedTextId = pasted.id,
                    selectedTextIds = setOf(pasted.id),
                    selectedImageId = null,
                    selectedAnnotationId = null,
                    hasUnsavedChanges = true,
                    inlineStatusMessage = "Pasted text block on page ${page + 1}."
                )
            }
            return true
        }
        clipboardImageObject?.let { src ->
            recordUndoCheckpoint()
            val newX = (src.x + 0.03f).coerceIn(0.02f, (0.98f - src.width).coerceAtLeast(0.02f))
            val newY = (src.y + 0.03f).coerceIn(0.02f, (0.98f - src.height).coerceAtLeast(0.02f))
            val pasted = src.copy(
                id = "img_${java.util.UUID.randomUUID().toString().take(8)}",
                pageIndex = page,
                xObjectName = null,
                origin = if (src.origin == ImageOrigin.SIGNATURE) ImageOrigin.SIGNATURE else ImageOrigin.USER_ADDED,
                x = newX,
                y = newY,
                origX = newX,
                origY = newY,
                isModified = true,
                isDeleted = false
            )
            _uiState.update { s ->
                val map = s.imagesByPage.toMutableMap()
                map[page] = map[page].orEmpty() + pasted
                s.copy(
                    imagesByPage = map,
                    selectedImageId = pasted.id,
                    selectedTextId = null,
                    selectedTextIds = emptySet(),
                    selectedAnnotationId = null,
                    hasUnsavedChanges = true,
                    inlineStatusMessage = "Pasted image on page ${page + 1}."
                )
            }
            return true
        }
        return false
    }

    fun duplicateSelectedObject(): Boolean {
        val state = _uiState.value
        val textBlock = state.selectedTextBlock
        if (textBlock != null) {
            clipboardTextBlock = textBlock
            clipboardImageObject = null
            _uiState.update { it.copy(hasClipboardObject = true) }
            return pasteClipboardObject()
        }
        val imageObj = state.selectedImageObject
        if (imageObj != null) {
            clipboardImageObject = imageObj
            clipboardTextBlock = null
            _uiState.update { it.copy(hasClipboardObject = true) }
            return pasteClipboardObject()
        }
        return false
    }

    fun deleteSelectedObject() {
        val state = _uiState.value
        if (state.selectedTextIds.size > 1) {
            val page = state.currentPageIndex
            val idsToDelete = state.selectedTextIds
            recordUndoCheckpoint()
            _uiState.update { s ->
                val map = s.textBlocksByPage.toMutableMap()
                map[page] = map[page].orEmpty().map { blk ->
                    if (blk.id in idsToDelete) blk.copy(isDeleted = true, isModified = true) else blk
                }
                s.copy(
                    textBlocksByPage = map,
                    selectedTextId = null,
                    selectedTextIds = emptySet(),
                    hasUnsavedChanges = true,
                    inlineStatusMessage = "Deleted ${idsToDelete.size} selected text block(s)."
                )
            }
            return
        }
        when {
            state.selectedTextBlock != null -> deleteSelectedText()
            state.selectedImageObject != null -> deleteSelectedImage()
            state.selectedAnnotation != null -> deleteSelectedAnnotation()
        }
    }

    fun moveTextBlock(id: String, newX: Float, newY: Float, recordUndo: Boolean = false) {
        if (!newX.isFinite() || !newY.isFinite()) return
        if (recordUndo) recordUndoCheckpoint()
        mutateTextBlock(id) { blk ->
            val cx = newX.coerceIn(0.01f, (0.99f - blk.width).coerceAtLeast(0.01f))
            val cy = newY.coerceIn(0.01f, (0.99f - blk.height).coerceAtLeast(0.01f))
            blk.copy(x = cx, y = cy, isModified = true)
        }
    }

    fun moveTextBlockByDelta(id: String, deltaNormX: Float, deltaNormY: Float) {
        if (!deltaNormX.isFinite() || !deltaNormY.isFinite()) return
        mutateTextBlock(id) { blk ->
            val cx = (blk.x + deltaNormX).coerceIn(0.01f, (0.99f - blk.width).coerceAtLeast(0.01f))
            val cy = (blk.y + deltaNormY).coerceIn(0.01f, (0.99f - blk.height).coerceAtLeast(0.01f))
            blk.copy(x = cx, y = cy, isModified = true)
        }
    }

    fun resizeTextBlock(id: String, newWidth: Float, newHeight: Float, recordUndo: Boolean = false) {
        if (!newWidth.isFinite() || !newHeight.isFinite()) return
        if (recordUndo) recordUndoCheckpoint()
        mutateTextBlock(id) { blk ->
            val cw = newWidth.coerceIn(0.10f, (0.99f - blk.x).coerceAtLeast(0.10f))
            val ch = newHeight.coerceIn(0.025f, (0.99f - blk.y).coerceAtLeast(0.025f))
            blk.copy(width = cw, height = ch, isModified = true)
        }
    }

    fun resizeTextBlockByDelta(id: String, deltaNormW: Float, deltaNormH: Float) {
        if (!deltaNormW.isFinite() || !deltaNormH.isFinite()) return
        mutateTextBlock(id) { blk ->
            val cw = (blk.width + deltaNormW).coerceIn(0.10f, (0.99f - blk.x).coerceAtLeast(0.10f))
            val ch = (blk.height + deltaNormH).coerceIn(0.025f, (0.99f - blk.y).coerceAtLeast(0.025f))
            blk.copy(width = cw, height = ch, isModified = true)
        }
    }

    fun deleteSelectedText() {
        val target = _uiState.value.selectedTextBlock ?: return
        Log.d(TAG, "deleteSelectedText: deleting id=${target.id} on page ${_uiState.value.currentPageIndex}")
        recordUndoCheckpoint()
        inlineEditUndoRecordedForId = null
        mutateTextBlock(target.id) { blk -> blk.copy(isDeleted = true, isModified = true) }
        _uiState.update {
            it.copy(
                selectedTextId = null,
                selectedTextIds = emptySet(),
                inlineEditingTextId = null,
                inlineStatusMessage = "Text block deleted."
            )
        }
    }

    fun findAndReplace(findQuery: String, replaceQuery: String, allPages: Boolean = false) {
        val query = findQuery.trim()
        if (query.isEmpty()) {
            _uiState.update { it.copy(inlineStatusMessage = "Enter text to find.") }
            return
        }
        val path = _uiState.value.activeFilePath ?: return
        viewModelScope.launch(editorExceptionHandler) {
            // Ensure pages are inspected before replacing
            val pagesToProcess = if (allPages) (0 until _uiState.value.totalPages).toList() else listOf(_uiState.value.currentPageIndex)
            val file = File(path)
            val missingPages = pagesToProcess.filter { it !in _uiState.value.inspectedPages }
            if (missingPages.isNotEmpty()) {
                val newlyInspectedTexts = mutableMapOf<Int, List<EditableTextBlock>>()
                val newlyInspectedImages = mutableMapOf<Int, List<EditableImageObject>>()
                for (p in missingPages) {
                    val res = PdfObjectInspector.inspectPage(appContext, file, p).getOrNull()
                    if (res != null) {
                        newlyInspectedTexts[p] = res.textBlocks
                        newlyInspectedImages[p] = res.imageObjects
                    }
                }
                _uiState.update { s ->
                    s.copy(
                        inspectedPages = s.inspectedPages + missingPages,
                        textBlocksByPage = s.textBlocksByPage + newlyInspectedTexts,
                        imagesByPage = s.imagesByPage + newlyInspectedImages
                    )
                }
            }

            var replacedBlocks = 0
            val currentMap = _uiState.value.textBlocksByPage
            val updatedMap = currentMap.toMutableMap()
            for (p in pagesToProcess) {
                val list = updatedMap[p].orEmpty()
                val newList = list.map { blk ->
                    if (!blk.isDeleted && blk.text.contains(query, ignoreCase = false)) {
                        replacedBlocks++
                        blk.copy(
                            text = blk.text.replace(query, replaceQuery),
                            isModified = true
                        )
                    } else blk
                }
                updatedMap[p] = newList
            }

            if (replacedBlocks > 0) {
                recordUndoCheckpoint()
                _uiState.update {
                    it.copy(
                        textBlocksByPage = updatedMap,
                        hasUnsavedChanges = true,
                        inlineStatusMessage = "Replaced '$query' in $replacedBlocks text block(s). Save to persist."
                    )
                }
            } else {
                _uiState.update {
                    it.copy(inlineStatusMessage = "No matching text blocks found for '$query'.")
                }
            }
        }
    }

    private fun mutateTextBlock(id: String, transform: (EditableTextBlock) -> EditableTextBlock) {
        val page = _uiState.value.currentPageIndex
        _uiState.update { state ->
            val list = state.textBlocksByPage[page].orEmpty()
            val updated = list.map { if (it.id == id) transform(it) else it }
            val map = state.textBlocksByPage.toMutableMap().apply { put(page, updated) }
            state.copy(textBlocksByPage = map, hasUnsavedChanges = true)
        }
    }

    // --- INDEPENDENT IMAGE EDITING ---

    fun insertImageFromUri(uri: Uri, normX: Float = 0.24f, normY: Float = 0.28f) {
        viewModelScope.launch(editorExceptionHandler) {
            val decoded = ConversionAndImageEngine.decodeUriBitmap(appContext, uri).getOrNull()
            if (decoded == null) {
                _uiState.update { it.copy(inlineStatusMessage = "Could not decode selected image.") }
                return@launch
            }
            val cachedFile = saveBitmapToEditorCache(decoded)
            val aspect = (decoded.width.toFloat() / decoded.height.coerceAtLeast(1)).coerceIn(0.2f, 5f)
            decoded.recycle()
            insertImageFromCachedFile(cachedFile, aspect, normX, normY)
        }
    }

    fun insertImageFromFile(imageFile: File, normX: Float = 0.24f, normY: Float = 0.28f) {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(imageFile.absolutePath, opts)
        val aspect = if (opts.outWidth > 0 && opts.outHeight > 0) {
            (opts.outWidth.toFloat() / opts.outHeight.toFloat()).coerceIn(0.2f, 5f)
        } else 1f
        insertImageFromCachedFile(imageFile, aspect, normX, normY)
    }

    private fun insertImageFromCachedFile(file: File, aspect: Float, normX: Float, normY: Float) {
        recordUndoCheckpoint()
        val s = _uiState.value
        val page = s.currentPageIndex
        val pageAspect = (s.pageWidthPt / s.pageHeightPt.coerceAtLeast(1f)).coerceAtLeast(0.4f)
        val normW = 0.34f
        val normH = (normW * pageAspect / aspect).coerceIn(0.08f, 0.50f)
        val cx = normX.coerceIn(0.04f, (0.96f - normW).coerceAtLeast(0.04f))
        val cy = normY.coerceIn(0.04f, (0.96f - normH).coerceAtLeast(0.04f))

        val imgObj = EditableImageObject(
            pageIndex = page,
            xObjectName = null,
            origin = ImageOrigin.USER_ADDED,
            x = cx,
            y = cy,
            width = normW,
            height = normH,
            aspectRatio = aspect,
            lockAspectRatio = true,
            replacementImagePath = file.absolutePath,
            isModified = true
        )
        _uiState.update { state ->
            val map = state.imagesByPage.toMutableMap()
            map[page] = map[page].orEmpty() + imgObj
            state.copy(
                imagesByPage = map,
                selectedImageId = imgObj.id,
                selectedTextId = null,
                selectedAnnotationId = null,
                toolMode = if (state.editAllActive) EditorToolMode.EDIT_ALL else EditorToolMode.SELECT,
                hasUnsavedChanges = true,
                inlineStatusMessage = "Image inserted. Drag to move or pull corner handles to resize."
            )
        }
    }

    fun replaceSelectedImageFromUri(uri: Uri) {
        val target = _uiState.value.selectedImageObject ?: return
        viewModelScope.launch(editorExceptionHandler) {
            val decoded = ConversionAndImageEngine.decodeUriBitmap(appContext, uri).getOrNull()
            if (decoded == null) {
                _uiState.update { it.copy(inlineStatusMessage = "Could not decode replacement image.") }
                return@launch
            }
            val cached = saveBitmapToEditorCache(decoded)
            val aspect = (decoded.width.toFloat() / decoded.height.coerceAtLeast(1)).coerceIn(0.2f, 5f)
            decoded.recycle()
            replaceImageWithFile(target.id, cached, aspect)
        }
    }

    fun replaceSelectedImageFromFile(imageFile: File) {
        val target = _uiState.value.selectedImageObject ?: return
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(imageFile.absolutePath, opts)
        val aspect = if (opts.outWidth > 0 && opts.outHeight > 0) {
            (opts.outWidth.toFloat() / opts.outHeight.toFloat()).coerceIn(0.2f, 5f)
        } else target.aspectRatio
        replaceImageWithFile(target.id, imageFile, aspect)
    }

    private fun replaceImageWithFile(id: String, file: File, newAspect: Float) {
        recordUndoCheckpoint()
        val pageAspect = (_uiState.value.pageWidthPt / _uiState.value.pageHeightPt.coerceAtLeast(1f)).coerceAtLeast(0.4f)
        mutateImageObject(id) { img ->
            val adjustedH = if (img.lockAspectRatio) {
                (img.width * pageAspect / newAspect).coerceIn(0.05f, (0.98f - img.y).coerceAtLeast(0.05f))
            } else img.height
            img.copy(
                replacementImagePath = file.absolutePath,
                aspectRatio = newAspect,
                height = adjustedH,
                isModified = true
            )
        }
        _uiState.update { it.copy(inlineStatusMessage = "Image replaced cleanly.") }
    }

    /**
     * Stamps a transparent/uploaded signature or initials image onto the current PDF page
     * while preserving exact aspect ratio and full PNG resolution.
     */
    fun insertSignatureImage(
        imageFile: File,
        isInitials: Boolean = false,
        normX: Float = 0.28f,
        normY: Float = 0.68f
    ): EditableImageObject {
        recordUndoCheckpoint()
        val s = _uiState.value
        val page = s.currentPageIndex
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(imageFile.absolutePath, opts)
        val aspect = if (opts.outWidth > 0 && opts.outHeight > 0) {
            (opts.outWidth.toFloat() / opts.outHeight.toFloat()).coerceIn(0.2f, 8f)
        } else 2.6f
        val pageAspect = (s.pageWidthPt / s.pageHeightPt.coerceAtLeast(1f)).coerceAtLeast(0.4f)
        val targetW = if (isInitials) 0.16f else 0.30f
        var normW = targetW
        var normH = (normW * pageAspect / aspect).coerceIn(0.028f, 0.38f)
        // Recompute width if height was clamped so true aspect ratio is preserved
        if (normH == 0.38f) {
            normW = (normH * aspect / pageAspect).coerceIn(0.06f, 0.65f)
        }
        val clampedX = normX.coerceIn(0.03f, (0.97f - normW).coerceAtLeast(0.03f))
        val clampedY = normY.coerceIn(0.03f, (0.97f - normH).coerceAtLeast(0.03f))

        val imgObj = EditableImageObject(
            pageIndex = page,
            xObjectName = null,
            origin = ImageOrigin.SIGNATURE,
            x = clampedX,
            y = clampedY,
            width = normW,
            height = normH,
            aspectRatio = aspect,
            lockAspectRatio = true,
            rotationDeg = 0f,
            replacementImagePath = imageFile.absolutePath,
            isModified = true
        )
        _uiState.update { state ->
            val updated = state.imagesByPage[page].orEmpty() + imgObj
            val map = state.imagesByPage.toMutableMap().apply { put(page, updated) }
            state.copy(
                imagesByPage = map,
                selectedImageId = imgObj.id,
                selectedTextId = null,
                selectedAnnotationId = null,
                toolMode = if (state.editAllActive) EditorToolMode.EDIT_ALL else EditorToolMode.SELECT,
                hasUnsavedChanges = true,
                inlineStatusMessage = if (isInitials) {
                    "Initials stamped on page ${page + 1}. Drag to move, use corners to resize, or rotate."
                } else {
                    "Signature stamped on page ${page + 1}. Drag to move, use corners to resize, or rotate."
                }
            )
        }
        return imgObj
    }

    fun moveImageObject(id: String, newX: Float, newY: Float, recordUndo: Boolean = false) {
        if (!newX.isFinite() || !newY.isFinite()) return
        if (recordUndo) recordUndoCheckpoint()
        mutateImageObject(id) { img ->
            val cx = newX.coerceIn(0.01f, (0.99f - img.width).coerceAtLeast(0.01f))
            val cy = newY.coerceIn(0.01f, (0.99f - img.height).coerceAtLeast(0.01f))
            img.copy(x = cx, y = cy, isModified = true)
        }
    }

    fun moveImageObjectByDelta(id: String, deltaX: Float, deltaY: Float) {
        if (!deltaX.isFinite() || !deltaY.isFinite()) return
        mutateImageObject(id) { img ->
            val cx = (img.x + deltaX).coerceIn(0.01f, (0.99f - img.width).coerceAtLeast(0.01f))
            val cy = (img.y + deltaY).coerceIn(0.01f, (0.99f - img.height).coerceAtLeast(0.01f))
            img.copy(x = cx, y = cy, isModified = true)
        }
    }

    fun resizeImageObject(id: String, requestedWidth: Float, requestedHeight: Float, recordUndo: Boolean = false) {
        if (!requestedWidth.isFinite() || !requestedHeight.isFinite()) return
        if (recordUndo) recordUndoCheckpoint()
        val pageAspect = (safeFinite(_uiState.value.pageWidthPt, 595f) / safeFinite(_uiState.value.pageHeightPt, 842f).coerceAtLeast(1f)).coerceAtLeast(0.4f)
        mutateImageObject(id) { img ->
            val minW = 0.05f
            val minH = if (img.origin == ImageOrigin.SIGNATURE) 0.025f else 0.04f
            val maxW = (0.99f - img.x).coerceAtLeast(minW)
            val maxH = (0.99f - img.y).coerceAtLeast(minH)
            var w = requestedWidth.coerceIn(minW, maxW)
            val h = if (img.lockAspectRatio) {
                val rawH = (w * pageAspect / img.aspectRatio.coerceAtLeast(0.15f))
                if (rawH > maxH) {
                    w = (maxH * img.aspectRatio / pageAspect).coerceIn(minW, maxW)
                    maxH
                } else {
                    rawH.coerceAtLeast(minH)
                }
            } else {
                requestedHeight.coerceIn(minH, maxH)
            }
            img.copy(width = w, height = h, isModified = true)
        }
    }

    /**
     * Resizes an image or signature smoothly from any of its 4 corners while anchoring
     * the opposite corner and preserving aspect ratio when [EditableImageObject.lockAspectRatio] is true.
     */
    fun resizeImageObjectFromCorner(
        id: String,
        corner: com.example.paperpilot.editor.model.ImageResizeCorner,
        deltaX: Float,
        deltaY: Float
    ) {
        if (!deltaX.isFinite() || !deltaY.isFinite()) return
        val pageAspect = (safeFinite(_uiState.value.pageWidthPt, 595f) / safeFinite(_uiState.value.pageHeightPt, 842f).coerceAtLeast(1f)).coerceAtLeast(0.4f)
        mutateImageObject(id) { img ->
            val minW = 0.05f
            val minH = if (img.origin == ImageOrigin.SIGNATURE) 0.025f else 0.04f
            val rightEdge = img.x + img.width
            val bottomEdge = img.y + img.height

            val rawW = when (corner) {
                com.example.paperpilot.editor.model.ImageResizeCorner.TOP_START,
                com.example.paperpilot.editor.model.ImageResizeCorner.BOTTOM_START -> img.width - deltaX
                com.example.paperpilot.editor.model.ImageResizeCorner.TOP_END,
                com.example.paperpilot.editor.model.ImageResizeCorner.BOTTOM_END -> img.width + deltaX
            }
            val rawH = when (corner) {
                com.example.paperpilot.editor.model.ImageResizeCorner.TOP_START,
                com.example.paperpilot.editor.model.ImageResizeCorner.TOP_END -> img.height - deltaY
                com.example.paperpilot.editor.model.ImageResizeCorner.BOTTOM_START,
                com.example.paperpilot.editor.model.ImageResizeCorner.BOTTOM_END -> img.height + deltaY
            }

            val maxAvailW = when (corner) {
                com.example.paperpilot.editor.model.ImageResizeCorner.TOP_START,
                com.example.paperpilot.editor.model.ImageResizeCorner.BOTTOM_START -> (rightEdge - 0.01f).coerceAtLeast(minW)
                else -> (0.99f - img.x).coerceAtLeast(minW)
            }
            val maxAvailH = when (corner) {
                com.example.paperpilot.editor.model.ImageResizeCorner.TOP_START,
                com.example.paperpilot.editor.model.ImageResizeCorner.TOP_END -> (bottomEdge - 0.01f).coerceAtLeast(minH)
                else -> (0.99f - img.y).coerceAtLeast(minH)
            }

            var newW = rawW.coerceIn(minW, maxAvailW)
            var newH = if (img.lockAspectRatio) {
                val aspect = img.aspectRatio.coerceAtLeast(0.15f)
                // Choose dominant drag axis so both horizontal and vertical drags feel natural
                val proposedHFromW = newW * pageAspect / aspect
                val proposedWFromH = rawH.coerceIn(minH, maxAvailH) * aspect / pageAspect
                val chosenW = if (kotlin.math.abs(deltaX) >= kotlin.math.abs(deltaY)) newW else proposedWFromH
                var clampedW = chosenW.coerceIn(minW, maxAvailW)
                var clampedH = clampedW * pageAspect / aspect
                if (clampedH > maxAvailH) {
                    clampedH = maxAvailH
                    clampedW = (clampedH * aspect / pageAspect).coerceIn(minW, maxAvailW)
                } else if (clampedH < minH) {
                    clampedH = minH
                    clampedW = (clampedH * aspect / pageAspect).coerceIn(minW, maxAvailW)
                }
                newW = clampedW
                clampedH
            } else {
                rawH.coerceIn(minH, maxAvailH)
            }

            val newX = when (corner) {
                com.example.paperpilot.editor.model.ImageResizeCorner.TOP_START,
                com.example.paperpilot.editor.model.ImageResizeCorner.BOTTOM_START -> (rightEdge - newW).coerceIn(0.01f, 0.99f - minW)
                else -> img.x
            }
            val newY = when (corner) {
                com.example.paperpilot.editor.model.ImageResizeCorner.TOP_START,
                com.example.paperpilot.editor.model.ImageResizeCorner.TOP_END -> (bottomEdge - newH).coerceIn(0.01f, 0.99f - minH)
                else -> img.y
            }

            img.copy(x = newX, y = newY, width = newW, height = newH, isModified = true)
        }
    }

    fun rotateSelectedImage(deltaDeg: Float = 90f, recordUndo: Boolean = true) {
        if (!deltaDeg.isFinite()) return
        val target = _uiState.value.selectedImageObject ?: return
        if (recordUndo) recordUndoCheckpoint()
        mutateImageObject(target.id) { img ->
            val nextRot = (safeFinite(img.rotationDeg, 0f) + deltaDeg) % 360f
            img.copy(rotationDeg = if (nextRot < 0f) nextRot + 360f else nextRot, isModified = true)
        }
    }

    fun rotateImageByDelta(id: String, deltaDeg: Float) {
        if (!deltaDeg.isFinite()) return
        mutateImageObject(id) { img ->
            val nextRot = (safeFinite(img.rotationDeg, 0f) + deltaDeg) % 360f
            img.copy(rotationDeg = if (nextRot < 0f) nextRot + 360f else nextRot, isModified = true)
        }
    }

    fun toggleSelectedImageAspectLock() {
        val target = _uiState.value.selectedImageObject ?: return
        mutateImageObject(target.id) { img -> img.copy(lockAspectRatio = !img.lockAspectRatio) }
    }

    fun deleteSelectedImage() {
        val target = _uiState.value.selectedImageObject ?: return
        recordUndoCheckpoint()
        mutateImageObject(target.id) { img -> img.copy(isDeleted = true, isModified = true) }
        _uiState.update { it.copy(selectedImageId = null, inlineStatusMessage = "Image removed from page.") }
    }

    /**
     * Crops the currently selected image (inserted or native PDF image) using normalized fractions
     * [leftFrac], [topFrac], [rightFrac], [bottomFrac] in 0f..1f and persists a lossless cropped PNG.
     */
    fun cropSelectedImage(
        leftFrac: Float,
        topFrac: Float,
        rightFrac: Float,
        bottomFrac: Float,
        onComplete: (Boolean) -> Unit = {}
    ) {
        val state = _uiState.value
        val target = state.selectedImageObject ?: run {
            onComplete(false)
            return
        }
        val l = safeFinite(leftFrac, 0f).coerceIn(0f, 0.85f)
        val t = safeFinite(topFrac, 0f).coerceIn(0f, 0.85f)
        val r = safeFinite(rightFrac, 1f).coerceIn(l + 0.10f, 1f)
        val b = safeFinite(bottomFrac, 1f).coerceIn(t + 0.10f, 1f)

        viewModelScope.launch(editorExceptionHandler) {
            val croppedResult = withContext(Dispatchers.IO) {
                val srcBmp: Bitmap? = target.replacementImagePath?.let { p ->
                    if (File(p).exists()) BitmapFactory.decodeFile(p) else null
                } ?: run {
                    val pdfPath = state.activeFilePath ?: return@run null
                    val xObjName = target.xObjectName ?: return@run null
                    PdfEngineCore.ensureInitialized(appContext)
                    runCatching {
                        com.tom_roush.pdfbox.pdmodel.PDDocument.load(File(pdfPath)).use { doc ->
                            if (state.currentPageIndex in 0 until doc.numberOfPages) {
                                val page = doc.getPage(state.currentPageIndex)
                                val xobj = page.resources?.getXObject(
                                    com.tom_roush.pdfbox.cos.COSName.getPDFName(xObjName)
                                )
                                (xobj as? com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject)?.image
                            } else null
                        }
                    }.getOrNull()
                }
                if (srcBmp == null) return@withContext null
                try {
                    val cropX = (l * srcBmp.width).toInt().coerceIn(0, (srcBmp.width - 2).coerceAtLeast(0))
                    val cropY = (t * srcBmp.height).toInt().coerceIn(0, (srcBmp.height - 2).coerceAtLeast(0))
                    val cropW = ((r - l) * srcBmp.width).toInt().coerceIn(2, srcBmp.width - cropX)
                    val cropH = ((b - t) * srcBmp.height).toInt().coerceIn(2, srcBmp.height - cropY)
                    val cropped = Bitmap.createBitmap(srcBmp, cropX, cropY, cropW, cropH)
                    try {
                        val saved = saveBitmapToEditorCache(cropped)
                        val newAspect = (cropW.toFloat() / cropH.coerceAtLeast(1).toFloat()).coerceIn(0.15f, 8f)
                        saved to newAspect
                    } finally {
                        if (cropped !== srcBmp) cropped.recycle()
                    }
                } finally {
                    srcBmp.recycle()
                }
            }

            if (croppedResult == null) {
                _uiState.update { it.copy(inlineStatusMessage = "Unable to decode selected image for cropping.") }
                onComplete(false)
                return@launch
            }

            val (savedFile, newAspect) = croppedResult
            recordUndoCheckpoint()
            val pageAspect = (safeFinite(_uiState.value.pageWidthPt, 595f) / safeFinite(_uiState.value.pageHeightPt, 842f).coerceAtLeast(1f)).coerceAtLeast(0.4f)
            mutateImageObject(target.id) { img ->
                val newW = (img.width * (r - l)).coerceIn(0.05f, (0.98f - img.x).coerceAtLeast(0.05f))
                val newH = if (img.lockAspectRatio) {
                    (newW * pageAspect / newAspect).coerceIn(0.04f, (0.98f - img.y).coerceAtLeast(0.04f))
                } else {
                    (img.height * (b - t)).coerceIn(0.04f, (0.98f - img.y).coerceAtLeast(0.04f))
                }
                img.copy(
                    replacementImagePath = savedFile.absolutePath,
                    aspectRatio = newAspect,
                    width = newW,
                    height = newH,
                    isModified = true
                )
            }
            _uiState.update { it.copy(inlineStatusMessage = "Image cropped cleanly.") }
            onComplete(true)
        }
    }

    private fun mutateImageObject(id: String, transform: (EditableImageObject) -> EditableImageObject) {
        val page = _uiState.value.currentPageIndex
        _uiState.update { state ->
            val list = state.imagesByPage[page].orEmpty()
            val updated = list.map { if (it.id == id) transform(it) else it }
            val map = state.imagesByPage.toMutableMap().apply { put(page, updated) }
            state.copy(imagesByPage = map, hasUnsavedChanges = true)
        }
    }

    private suspend fun saveBitmapToEditorCache(bmp: Bitmap): File = withContext(Dispatchers.IO) {
        val dir = File(PdfEngineCore.tempWorkDir(appContext), "editor_img_cache").apply { mkdirs() }
        val file = File(dir, "img_${System.nanoTime()}.png")
        FileOutputStream(file).use { fos -> bmp.compress(Bitmap.CompressFormat.PNG, 95, fos) }
        file
    }

    // --- ANNOTATIONS ---

    fun setAnnotationColor(colorArgb: Int) {
        _uiState.update { it.copy(annotationColorArgb = colorArgb) }
    }

    fun setAnnotationStrokeWidth(widthPt: Float) {
        _uiState.update { it.copy(annotationStrokeWidthPt = widthPt.coerceIn(1f, 10f)) }
    }

    fun addAnnotation(
        tool: AnnotationTool,
        x: Float,
        y: Float,
        width: Float,
        height: Float,
        noteText: String = "",
        freehandPoints: List<Pair<Float, Float>> = emptyList()
    ): EditableAnnotation {
        recordUndoCheckpoint()
        val s = _uiState.value
        val page = s.currentPageIndex
        val ann = EditableAnnotation(
            pageIndex = page,
            tool = tool,
            x = x.coerceIn(0.01f, 0.96f),
            y = y.coerceIn(0.01f, 0.96f),
            width = width.coerceIn(0.02f, 0.96f),
            height = height.coerceIn(0.015f, 0.96f),
            colorArgb = s.annotationColorArgb,
            strokeWidthPt = s.annotationStrokeWidthPt,
            noteText = noteText,
            freehandPoints = freehandPoints
        )
        _uiState.update { state ->
            val map = state.annotationsByPage.toMutableMap()
            map[page] = map[page].orEmpty() + ann
            state.copy(
                annotationsByPage = map,
                selectedAnnotationId = ann.id,
                selectedTextId = null,
                selectedImageId = null,
                hasUnsavedChanges = true
            )
        }
        return ann
    }

    fun deleteSelectedAnnotation() {
        val targetId = _uiState.value.selectedAnnotationId ?: return
        val page = _uiState.value.currentPageIndex
        recordUndoCheckpoint()
        _uiState.update { state ->
            val map = state.annotationsByPage.toMutableMap()
            map[page] = map[page].orEmpty().filterNot { it.id == targetId }
            state.copy(
                annotationsByPage = map,
                selectedAnnotationId = null,
                hasUnsavedChanges = true,
                inlineStatusMessage = "Annotation removed."
            )
        }
    }

    /**
     * Erases the topmost annotation intersecting or near ([normX], [normY]) on the current page.
     */
    fun eraseAnnotationAt(normX: Float, normY: Float): Boolean {
        if (!normX.isFinite() || !normY.isFinite()) return false
        val state = _uiState.value
        val page = state.currentPageIndex
        val list = state.annotationsByPage[page].orEmpty()
        if (list.isEmpty()) return false
        val pad = 0.042f
        val hit = list.asReversed().firstOrNull { ann ->
            if (ann.freehandPoints.isNotEmpty()) {
                ann.freehandPoints.any { (px, py) ->
                    abs(px - normX) <= pad && abs(py - normY) <= pad
                }
            } else {
                val minX = ann.x - pad
                val maxX = ann.x + ann.width.coerceAtLeast(0.04f) + pad
                val minY = ann.y - pad
                val maxY = ann.y + ann.height.coerceAtLeast(0.03f) + pad
                normX in minX..maxX && normY in minY..maxY
            }
        } ?: return false

        recordUndoCheckpoint()
        _uiState.update { s ->
            val map = s.annotationsByPage.toMutableMap()
            map[page] = map[page].orEmpty().filterNot { it.id == hit.id }
            s.copy(
                annotationsByPage = map,
                selectedAnnotationId = if (s.selectedAnnotationId == hit.id) null else s.selectedAnnotationId,
                hasUnsavedChanges = true,
                inlineStatusMessage = "Erased ${hit.tool.label.lowercase()} annotation."
            )
        }
        return true
    }

    // --- INLINE OCR FOR SCANNED PAGES ---

    fun runInlineOcrOnCurrentPage(onSearchablePdfSaved: ((File) -> Unit)? = null) {
        val state = _uiState.value
        val path = state.activeFilePath ?: return
        val pageIndex = state.currentPageIndex
        viewModelScope.launch(editorExceptionHandler) {
            _uiState.update { it.copy(isRunningOcr = true, inlineStatusMessage = "Running on-device OCR on page ${pageIndex + 1}...") }
            val resultBlocks = withContext(Dispatchers.IO) {
                val liveBmp = state.renderedPage?.takeUnless { it.isRecycled }
                val bmp = liveBmp ?: PdfReaderRenderer.renderPageBitmap(File(path), pageIndex, targetWidthPx = 1280).getOrNull()
                if (bmp == null || bmp.isRecycled) return@withContext emptyList<EditableTextBlock>()
                val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                try {
                    val visionText = recognizer.process(InputImage.fromBitmap(bmp, 0)).await()
                    val bw = bmp.width.coerceAtLeast(1).toFloat()
                    val bh = bmp.height.coerceAtLeast(1).toFloat()
                    visionText.textBlocks.mapIndexedNotNull { idx, block ->
                        val rect = block.boundingBox ?: return@mapIndexedNotNull null
                        val clean = block.text.trim()
                        if (clean.isEmpty()) return@mapIndexedNotNull null
                        val nx = (rect.left / bw).coerceIn(0.01f, 0.94f)
                        val ny = (rect.top / bh).coerceIn(0.01f, 0.94f)
                        val nw = (rect.width() / bw).coerceIn(0.08f, (0.98f - nx).coerceAtLeast(0.08f))
                        val nh = (rect.height() / bh).coerceIn(0.025f, (0.98f - ny).coerceAtLeast(0.025f))
                        val estFontPt = ((nh * state.pageHeightPt) / block.lines.size.coerceAtLeast(1) * 0.72f).coerceIn(9f, 32f)
                        EditableTextBlock(
                            id = "ocr_p${pageIndex}_b$idx",
                            pageIndex = pageIndex,
                            originalText = clean,
                            text = clean,
                            origin = TextBlockOrigin.OCR_DETECTED,
                            x = nx,
                            y = ny,
                            width = nw,
                            height = nh,
                            fontSize = estFontPt
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Inline ML Kit OCR failed on page $pageIndex: ${e.message}", e)
                    emptyList()
                } finally {
                    recognizer.close()
                }
            }

            if (resultBlocks.isNotEmpty()) {
                recordUndoCheckpoint()
                _uiState.update { s ->
                    val map = s.textBlocksByPage.toMutableMap()
                    val existing = map[pageIndex].orEmpty().filterNot { it.origin == TextBlockOrigin.OCR_DETECTED }
                    map[pageIndex] = existing + resultBlocks
                    s.copy(
                        isRunningOcr = false,
                        textBlocksByPage = map,
                        editAllActive = true,
                        toolMode = EditorToolMode.EDIT_ALL,
                        inlineStatusMessage = "OCR detected ${resultBlocks.size} selectable text block(s). Original scan appearance preserved."
                    )
                }
            } else {
                // Also run full searchable OCR pipeline when requested or when bitmap OCR yields 0 blocks
                val ocrRes = OcrAndScanEngine.runOcrOnPdf(appContext, File(path), createSearchablePdf = true)
                _uiState.update { it.copy(isRunningOcr = false) }
                ocrRes.fold(
                    onSuccess = { docRes ->
                        docRes.searchablePdf?.let { searchable ->
                            onSearchablePdfSaved?.invoke(searchable)
                        }
                        val count = docRes.pages.sumOf { it.blockCount }
                        _uiState.update {
                            it.copy(
                                inlineStatusMessage = if (count > 0) {
                                    "Created searchable OCR PDF ($count blocks detected)."
                                } else {
                                    "OCR completed. No clear Latin text detected on this page."
                                }
                            )
                        }
                    },
                    onFailure = { err ->
                        _uiState.update { it.copy(inlineStatusMessage = err.localizedMessage ?: "OCR failed.") }
                    }
                )
            }
        }
    }

    // --- SAFE ATOMIC SAVE & SAVE AS ---

    fun saveDocument(
        overwriteCurrent: Boolean,
        customBaseName: String? = null,
        onSaved: (EditorSaveResult, Boolean) -> Unit = { _, _ -> }
    ) {
        val state = _uiState.value
        val sourcePath = state.activeFilePath ?: return
        val sourceFile = File(sourcePath)
        if (!sourceFile.exists()) {
            _uiState.update { it.copy(inlineStatusMessage = "Source file no longer exists.") }
            return
        }

        Log.d(TAG, "saveDocument: source=${sourceFile.name}, overwrite=$overwriteCurrent, page=${state.currentPageIndex}")
        viewModelScope.launch(editorExceptionHandler) {
            _uiState.update { it.copy(isSaving = true, inlineStatusMessage = "Saving verified PDF...") }
            val destFile = if (overwriteCurrent) {
                sourceFile
            } else {
                val base = customBaseName?.trim()?.removeSuffix(".pdf")
                    ?.takeIf { it.isNotEmpty() }
                    ?: "${sourceFile.nameWithoutExtension}_edited"
                PdfEngineCore.uniqueOutputFile(PdfEngineCore.documentsDir(appContext), base)
            }

            val result = PdfEditorSaveEngine.saveEditedDocument(
                context = appContext,
                sourceFile = sourceFile,
                destinationFile = destFile,
                textBlocksByPage = state.textBlocksByPage,
                imagesByPage = state.imagesByPage,
                annotationsByPage = state.annotationsByPage
            )
            Log.d(TAG, "saveDocument complete: success=${result.success}, file=${result.outputFile?.name}, message=${result.message}")

            _uiState.update { it.copy(isSaving = false, inlineStatusMessage = result.message) }
            if (result.success && result.outputFile != null) {
                val savedFile = result.outputFile
                val savedPage = state.currentPageIndex
                loadDocument(savedFile.absolutePath, pageIndex = savedPage, forceReload = true)
                _uiState.update { it.copy(inlineStatusMessage = result.message) }
                onSaved(result, overwriteCurrent)
            } else {
                onSaved(result, overwriteCurrent)
            }
        }
    }

    // --- INLINE QUICK PAGE OPERATIONS (PAGE TAB) ---

    fun quickRotateCurrentPage(deltaDegrees: Int, onResultFile: (File) -> Unit) {
        val state = _uiState.value
        val path = state.activeFilePath ?: return
        val pageIdx = state.currentPageIndex
        viewModelScope.launch(editorExceptionHandler) {
            _uiState.update { it.copy(isSaving = true) }
            val file = File(path)
            val total = PdfReaderRenderer.getPageCount(appContext, file).coerceAtLeast(1)
            val safeIdx = pageIdx.coerceIn(0, total - 1)
            val order = (0 until total).toList()
            val outcome = PdfPageManager.organizePages(
                context = appContext,
                source = file,
                pageOrderZeroBased = order,
                rotationsByOutputIndex = mapOf(safeIdx to ((deltaDegrees % 360) + 360) % 360)
            )
            _uiState.update { it.copy(isSaving = false, inlineStatusMessage = outcome.message) }
            if (outcome.success && outcome.outputFile != null) {
                loadDocument(outcome.outputFile.absolutePath, pageIndex = safeIdx, forceReload = true)
                onResultFile(outcome.outputFile)
            }
        }
    }

    fun quickInsertBlankPageAfterCurrent(onResultFile: (File) -> Unit) {
        val state = _uiState.value
        val path = state.activeFilePath ?: return
        val pageIdx = state.currentPageIndex
        viewModelScope.launch(editorExceptionHandler) {
            _uiState.update { it.copy(isSaving = true) }
            val file = File(path)
            val total = PdfReaderRenderer.getPageCount(appContext, file).coerceAtLeast(1)
            val safeIdx = pageIdx.coerceIn(0, total - 1)
            val outcome = PdfPageManager.organizePages(
                context = appContext,
                source = file,
                pageOrderZeroBased = (0 until total).toList(),
                insertBlankAfterIndex = safeIdx
            )
            _uiState.update { it.copy(isSaving = false, inlineStatusMessage = outcome.message) }
            if (outcome.success && outcome.outputFile != null) {
                loadDocument(outcome.outputFile.absolutePath, pageIndex = safeIdx + 1, forceReload = true)
                onResultFile(outcome.outputFile)
            }
        }
    }

    fun quickDeleteCurrentPage(onResultFile: (File) -> Unit) {
        val state = _uiState.value
        val path = state.activeFilePath ?: return
        val pageIdx = state.currentPageIndex
        viewModelScope.launch(editorExceptionHandler) {
            _uiState.update { it.copy(isSaving = true) }
            val file = File(path)
            val total = PdfReaderRenderer.getPageCount(appContext, file).coerceAtLeast(1)
            if (total <= 1) {
                _uiState.update { it.copy(isSaving = false, inlineStatusMessage = "Cannot delete the only remaining page in a PDF.") }
                return@launch
            }
            val safeIdx = pageIdx.coerceIn(0, total - 1)
            val remaining = (0 until total).filterNot { it == safeIdx }
            val outcome = PdfPageManager.organizePages(appContext, file, remaining)
            _uiState.update { it.copy(isSaving = false, inlineStatusMessage = outcome.message) }
            if (outcome.success && outcome.outputFile != null) {
                loadDocument(outcome.outputFile.absolutePath, pageIndex = (safeIdx - 1).coerceAtLeast(0), forceReload = true)
                onResultFile(outcome.outputFile)
            }
        }
    }

    fun quickExtractCurrentPage(onResultFile: (File) -> Unit) {
        val state = _uiState.value
        val path = state.activeFilePath ?: return
        val pageOneBased = state.currentPageIndex + 1
        viewModelScope.launch(editorExceptionHandler) {
            _uiState.update { it.copy(isSaving = true) }
            val outcome = PdfPageManager.splitByRange(appContext, File(path), pageOneBased, pageOneBased)
            _uiState.update { it.copy(isSaving = false, inlineStatusMessage = outcome.message) }
            if (outcome.success && outcome.outputFile != null) {
                onResultFile(outcome.outputFile)
            }
        }
    }

    fun quickCropMargins(marginPercent: Float, onResultFile: (File) -> Unit) {
        val state = _uiState.value
        val path = state.activeFilePath ?: return
        val pageIdx = state.currentPageIndex
        viewModelScope.launch(editorExceptionHandler) {
            _uiState.update { it.copy(isSaving = true) }
            val file = File(path)
            val total = PdfReaderRenderer.getPageCount(appContext, file).coerceAtLeast(1)
            val safeIdx = pageIdx.coerceIn(0, total - 1)
            val outcome = PdfPageManager.organizePages(
                context = appContext,
                source = file,
                pageOrderZeroBased = (0 until total).toList(),
                cropMarginPercent = marginPercent
            )
            _uiState.update { it.copy(isSaving = false, inlineStatusMessage = outcome.message) }
            if (outcome.success && outcome.outputFile != null) {
                loadDocument(outcome.outputFile.absolutePath, pageIndex = safeIdx, forceReload = true)
                onResultFile(outcome.outputFile)
            }
        }
    }

    fun quickDuplicateCurrentPage(onResultFile: (File) -> Unit) {
        val state = _uiState.value
        val path = state.activeFilePath ?: return
        val pageIdx = state.currentPageIndex
        viewModelScope.launch(editorExceptionHandler) {
            _uiState.update { it.copy(isSaving = true) }
            val file = File(path)
            val total = PdfReaderRenderer.getPageCount(appContext, file).coerceAtLeast(1)
            val safeIdx = pageIdx.coerceIn(0, total - 1)
            val order = buildList {
                for (i in 0 until total) {
                    add(i)
                    if (i == safeIdx) add(i)
                }
            }
            val outcome = PdfPageManager.organizePages(
                context = appContext,
                source = file,
                pageOrderZeroBased = order
            )
            _uiState.update { it.copy(isSaving = false, inlineStatusMessage = "Duplicated page ${safeIdx + 1} (${order.size} pages total).") }
            if (outcome.success && outcome.outputFile != null) {
                loadDocument(outcome.outputFile.absolutePath, pageIndex = safeIdx + 1, forceReload = true)
                onResultFile(outcome.outputFile)
            }
        }
    }

    fun quickMoveCurrentPage(delta: Int, onResultFile: (File) -> Unit) {
        val state = _uiState.value
        val path = state.activeFilePath ?: return
        val pageIdx = state.currentPageIndex
        viewModelScope.launch(editorExceptionHandler) {
            _uiState.update { it.copy(isSaving = true) }
            val file = File(path)
            val total = PdfReaderRenderer.getPageCount(appContext, file).coerceAtLeast(1)
            if (total <= 1) {
                _uiState.update { it.copy(isSaving = false, inlineStatusMessage = "Document has only 1 page to move.") }
                return@launch
            }
            val safeIdx = pageIdx.coerceIn(0, total - 1)
            val targetIdx = (safeIdx + delta).coerceIn(0, total - 1)
            if (targetIdx == safeIdx) {
                _uiState.update { it.copy(isSaving = false, inlineStatusMessage = "Page is already at that boundary.") }
                return@launch
            }
            val order = (0 until total).toMutableList()
            val moved = order.removeAt(safeIdx)
            order.add(targetIdx, moved)
            val outcome = PdfPageManager.organizePages(
                context = appContext,
                source = file,
                pageOrderZeroBased = order
            )
            _uiState.update { it.copy(isSaving = false, inlineStatusMessage = "Moved page ${safeIdx + 1} to position ${targetIdx + 1}.") }
            if (outcome.success && outcome.outputFile != null) {
                loadDocument(outcome.outputFile.absolutePath, pageIndex = targetIdx, forceReload = true)
                onResultFile(outcome.outputFile)
            }
        }
    }

    fun quickReplaceCurrentPageWithUri(uri: Uri, onResultFile: (File) -> Unit) {
        viewModelScope.launch(editorExceptionHandler) {
            val copied = withContext(Dispatchers.IO) {
                runCatching {
                    val tempDir = File(PdfEngineCore.tempWorkDir(appContext), "replace_page_src").apply { mkdirs() }
                    val out = File(tempDir, "replacement_${System.nanoTime()}.pdf")
                    appContext.contentResolver.openInputStream(uri)?.use { input ->
                        FileOutputStream(out).use { output -> input.copyTo(output) }
                    }
                    out.takeIf { it.exists() && it.length() > 0L }
                }.getOrNull()
            }
            if (copied == null) {
                _uiState.update { it.copy(inlineStatusMessage = "Could not read replacement PDF file.") }
                return@launch
            }
            quickReplaceCurrentPageWithFile(copied, onResultFile)
        }
    }

    fun quickReplaceCurrentPageWithFile(replacementPdf: File, onResultFile: (File) -> Unit) {
        val state = _uiState.value
        val path = state.activeFilePath ?: return
        val pageIdx = state.currentPageIndex
        viewModelScope.launch(editorExceptionHandler) {
            _uiState.update { it.copy(isSaving = true) }
            val outcome = PdfPageManager.replacePageWithPdf(
                context = appContext,
                targetSource = File(path),
                pageIndexToReplace = pageIdx,
                replacementPdf = replacementPdf
            )
            _uiState.update { it.copy(isSaving = false, inlineStatusMessage = outcome.message) }
            if (outcome.success && outcome.outputFile != null) {
                loadDocument(outcome.outputFile.absolutePath, pageIndex = pageIdx, forceReload = true)
                onResultFile(outcome.outputFile)
            }
        }
    }

    private fun defaultToolForTab(tab: EditorTab): EditorToolMode = when (tab) {
        EditorTab.EDIT -> EditorToolMode.EDIT_ALL
        EditorTab.COMMENT -> EditorToolMode.HIGHLIGHT
        else -> EditorToolMode.SELECT
    }

    private fun EditorToolMode.isAnnotationTool(): Boolean = this in setOf(
        EditorToolMode.HIGHLIGHT,
        EditorToolMode.UNDERLINE,
        EditorToolMode.STRIKETHROUGH,
        EditorToolMode.PEN,
        EditorToolMode.PENCIL,
        EditorToolMode.ERASER,
        EditorToolMode.RECTANGLE,
        EditorToolMode.CIRCLE,
        EditorToolMode.ARROW,
        EditorToolMode.LINE,
        EditorToolMode.TEXT_COMMENT,
        EditorToolMode.STICKY_NOTE,
        EditorToolMode.STAMP_APPROVED,
        EditorToolMode.STAMP_CONFIDENTIAL
    )

    companion object {
        private const val TAG = "PdfEditorViewModel"
    }
}
