package com.example.paperpilot.editor.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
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
    val selectedImageId: String? = null,
    val selectedAnnotationId: String? = null,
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
            _uiState.update { it.copy(pageError = "PDF file could not be found.", isLoadingPage = false) }
            return
        }

        undoStack.clear()
        redoStack.clear()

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
        pageLoadJob = viewModelScope.launch {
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
            _uiState.update { it.copy(totalPages = count, currentPageIndex = safePage) }
            loadAndInspectPage(file, safePage, forceInspect = true)
        }
    }

    fun selectTab(tab: EditorTab) {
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
        _uiState.update { state ->
            val clearSelection = mode.isAnnotationTool() || mode == EditorToolMode.HAND
            state.copy(
                toolMode = mode,
                editAllActive = mode == EditorToolMode.EDIT_ALL,
                selectedTextId = if (clearSelection) null else state.selectedTextId,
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
                selectedImageId = null,
                selectedAnnotationId = null,
                isLoadingPage = true
            )
        }
        pageLoadJob?.cancel()
        pageLoadJob = viewModelScope.launch {
            loadAndInspectPage(File(path), clamped, forceInspect = clamped !in _uiState.value.inspectedPages)
        }
    }

    fun setZoom(scale: Float) {
        val clamped = scale.coerceIn(0.6f, 2.8f)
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
        pageLoadJob = viewModelScope.launch {
            loadAndInspectPage(File(path), page, forceInspect = false)
        }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(inlineStatusMessage = null) }
    }

    private suspend fun loadAndInspectPage(file: File, pageIndex: Int, forceInspect: Boolean) {
        val dark = _uiState.value.darkReadingMode
        val bmpResult = PdfReaderRenderer.renderPageBitmap(file, pageIndex, targetWidthPx = 1240, darkReadingMode = dark)

        if (forceInspect) {
            val inspection = PdfObjectInspector.inspectPage(appContext, file, pageIndex).getOrNull()
            if (inspection != null) {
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
                        pageWidthPt = inspection.pageWidthPt,
                        pageHeightPt = inspection.pageHeightPt,
                        isScannedPage = inspection.isScannedPage,
                        linksCountOnPage = inspection.linksCount,
                        inspectedPages = state.inspectedPages + pageIndex,
                        textBlocksByPage = updatedTexts,
                        imagesByPage = updatedImages
                    )
                }
            }
        }

        bmpResult.fold(
            onSuccess = { bmp ->
                _uiState.update { it.copy(renderedPage = bmp, isLoadingPage = false, pageError = null) }
            },
            onFailure = { err ->
                _uiState.update {
                    it.copy(
                        isLoadingPage = false,
                        pageError = err.localizedMessage ?: "Unable to render PDF page."
                    )
                }
            }
        )
    }

    // --- INDEPENDENT SELECTION (IMAGE SELECTION NEVER SELECTS UNDERLYING TEXT) ---

    fun selectObjectAt(normX: Float, normY: Float) {
        val state = _uiState.value
        val imgHitSlop = 0.014f
        val textHitSlop = 0.016f

        // 1. Check images FIRST so image clicks never accidentally select underlying PDF text.
        val hitImage = state.currentPageImages.asReversed().firstOrNull { img ->
            normX in (img.x - imgHitSlop)..(img.x + img.width + imgHitSlop) &&
                normY in (img.y - imgHitSlop)..(img.y + img.height + imgHitSlop)
        }
        if (hitImage != null) {
            _uiState.update {
                it.copy(selectedImageId = hitImage.id, selectedTextId = null, selectedAnnotationId = null)
            }
            return
        }

        // 2. Check text blocks
        val hitText = state.currentPageTextBlocks.asReversed().firstOrNull { blk ->
            normX in (blk.x - textHitSlop)..(blk.x + blk.width + textHitSlop) &&
                normY in (blk.y - textHitSlop)..(blk.y + blk.height + textHitSlop)
        }
        if (hitText != null) {
            _uiState.update {
                it.copy(selectedTextId = hitText.id, selectedImageId = null, selectedAnnotationId = null)
            }
            return
        }

        // 3. Check annotations
        val hitAnn = state.currentPageAnnotations.asReversed().firstOrNull { ann ->
            normX in (ann.x - 0.02f)..(ann.x + ann.width.coerceAtLeast(0.05f) + 0.02f) &&
                normY in (ann.y - 0.02f)..(ann.y + ann.height.coerceAtLeast(0.04f) + 0.02f)
        }
        if (hitAnn != null) {
            _uiState.update {
                it.copy(selectedAnnotationId = hitAnn.id, selectedTextId = null, selectedImageId = null)
            }
            return
        }

        clearSelection()
    }

    fun selectTextBlock(id: String) {
        _uiState.update { it.copy(selectedTextId = id, selectedImageId = null, selectedAnnotationId = null) }
    }

    fun selectImageObject(id: String) {
        _uiState.update { it.copy(selectedImageId = id, selectedTextId = null, selectedAnnotationId = null) }
    }

    fun selectAnnotation(id: String) {
        _uiState.update { it.copy(selectedAnnotationId = id, selectedTextId = null, selectedImageId = null) }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedTextId = null, selectedImageId = null, selectedAnnotationId = null) }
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
        _uiState.update {
            it.copy(
                textBlocksByPage = prev.textBlocksByPage,
                imagesByPage = prev.imagesByPage,
                annotationsByPage = prev.annotationsByPage,
                selectedTextId = prev.selectedTextId,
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
        _uiState.update {
            it.copy(
                textBlocksByPage = next.textBlocksByPage,
                imagesByPage = next.imagesByPage,
                annotationsByPage = next.annotationsByPage,
                selectedTextId = next.selectedTextId,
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
        val clampedX = normX.coerceIn(0.04f, 0.72f)
        val clampedY = normY.coerceIn(0.04f, 0.88f)
        val block = EditableTextBlock(
            pageIndex = page,
            originalText = "",
            text = initialText,
            origin = TextBlockOrigin.USER_ADDED,
            x = clampedX,
            y = clampedY,
            width = 0.42f.coerceAtMost(0.96f - clampedX),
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
                selectedImageId = null,
                selectedAnnotationId = null,
                toolMode = if (state.editAllActive) EditorToolMode.EDIT_ALL else EditorToolMode.SELECT,
                hasUnsavedChanges = true,
                inlineStatusMessage = "Added text block. Tap Edit or drag handles to adjust."
            )
        }
        return block
    }

    fun updateSelectedTextContent(newText: String, hyperlinkUrl: String? = null) {
        val target = _uiState.value.selectedTextBlock ?: return
        recordUndoCheckpoint()
        mutateTextBlock(target.id) { blk ->
            val lineCount = newText.lines().size.coerceAtLeast(1)
            val estHeight = (lineCount * (blk.fontSize * 1.45f) / _uiState.value.pageHeightPt.coerceAtLeast(400f))
                .coerceIn(0.03f, 0.55f)
            blk.copy(
                text = newText,
                height = maxOf(blk.height, estHeight),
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
        alignment: EditorTextAlignment? = null
    ) {
        val target = _uiState.value.selectedTextBlock ?: return
        recordUndoCheckpoint()
        mutateTextBlock(target.id) { blk ->
            blk.copy(
                fontChoice = fontChoice ?: blk.fontChoice,
                fontSize = (fontSize ?: blk.fontSize).coerceIn(7f, 64f),
                colorArgb = colorArgb ?: blk.colorArgb,
                bold = bold ?: blk.bold,
                italic = italic ?: blk.italic,
                underline = underline ?: blk.underline,
                alignment = alignment ?: blk.alignment,
                isModified = true
            )
        }
    }

    fun moveTextBlock(id: String, newX: Float, newY: Float, recordUndo: Boolean = false) {
        if (recordUndo) recordUndoCheckpoint()
        mutateTextBlock(id) { blk ->
            val cx = newX.coerceIn(0.01f, (0.99f - blk.width).coerceAtLeast(0.01f))
            val cy = newY.coerceIn(0.01f, (0.99f - blk.height).coerceAtLeast(0.01f))
            blk.copy(x = cx, y = cy, isModified = true)
        }
    }

    fun resizeTextBlock(id: String, newWidth: Float, newHeight: Float, recordUndo: Boolean = false) {
        if (recordUndo) recordUndoCheckpoint()
        mutateTextBlock(id) { blk ->
            val cw = newWidth.coerceIn(0.10f, (0.99f - blk.x).coerceAtLeast(0.10f))
            val ch = newHeight.coerceIn(0.025f, (0.99f - blk.y).coerceAtLeast(0.025f))
            blk.copy(width = cw, height = ch, isModified = true)
        }
    }

    fun deleteSelectedText() {
        val target = _uiState.value.selectedTextBlock ?: return
        recordUndoCheckpoint()
        mutateTextBlock(target.id) { blk -> blk.copy(isDeleted = true, isModified = true) }
        _uiState.update { it.copy(selectedTextId = null, inlineStatusMessage = "Text block deleted.") }
    }

    fun findAndReplace(findQuery: String, replaceQuery: String, allPages: Boolean = false) {
        val query = findQuery.trim()
        if (query.isEmpty()) {
            _uiState.update { it.copy(inlineStatusMessage = "Enter text to find.") }
            return
        }
        val path = _uiState.value.activeFilePath ?: return
        viewModelScope.launch {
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
        viewModelScope.launch {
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
        viewModelScope.launch {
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
        if (recordUndo) recordUndoCheckpoint()
        mutateImageObject(id) { img ->
            val cx = newX.coerceIn(0.01f, (0.99f - img.width).coerceAtLeast(0.01f))
            val cy = newY.coerceIn(0.01f, (0.99f - img.height).coerceAtLeast(0.01f))
            img.copy(x = cx, y = cy, isModified = true)
        }
    }

    fun moveImageObjectByDelta(id: String, deltaX: Float, deltaY: Float) {
        mutateImageObject(id) { img ->
            val cx = (img.x + deltaX).coerceIn(0.01f, (0.99f - img.width).coerceAtLeast(0.01f))
            val cy = (img.y + deltaY).coerceIn(0.01f, (0.99f - img.height).coerceAtLeast(0.01f))
            img.copy(x = cx, y = cy, isModified = true)
        }
    }

    fun resizeImageObject(id: String, requestedWidth: Float, requestedHeight: Float, recordUndo: Boolean = false) {
        if (recordUndo) recordUndoCheckpoint()
        val pageAspect = (_uiState.value.pageWidthPt / _uiState.value.pageHeightPt.coerceAtLeast(1f)).coerceAtLeast(0.4f)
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
        val pageAspect = (_uiState.value.pageWidthPt / _uiState.value.pageHeightPt.coerceAtLeast(1f)).coerceAtLeast(0.4f)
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
        val target = _uiState.value.selectedImageObject ?: return
        if (recordUndo) recordUndoCheckpoint()
        mutateImageObject(target.id) { img ->
            val nextRot = (img.rotationDeg + deltaDeg) % 360f
            img.copy(rotationDeg = if (nextRot < 0f) nextRot + 360f else nextRot, isModified = true)
        }
    }

    fun rotateImageByDelta(id: String, deltaDeg: Float) {
        mutateImageObject(id) { img ->
            val nextRot = (img.rotationDeg + deltaDeg) % 360f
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

    // --- INLINE OCR FOR SCANNED PAGES ---

    fun runInlineOcrOnCurrentPage(onSearchablePdfSaved: ((File) -> Unit)? = null) {
        val state = _uiState.value
        val path = state.activeFilePath ?: return
        val pageIndex = state.currentPageIndex
        viewModelScope.launch {
            _uiState.update { it.copy(isRunningOcr = true, inlineStatusMessage = "Running on-device OCR on page ${pageIndex + 1}...") }
            val resultBlocks = withContext(Dispatchers.IO) {
                val bmp = state.renderedPage ?: PdfReaderRenderer.renderPageBitmap(File(path), pageIndex, targetWidthPx = 1280).getOrNull()
                if (bmp == null) return@withContext emptyList<EditableTextBlock>()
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
                } catch (_: Exception) {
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

        viewModelScope.launch {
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
        val total = state.totalPages.coerceAtLeast(1)
        val pageIdx = state.currentPageIndex
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            val order = (0 until total).toList()
            val outcome = PdfPageManager.organizePages(
                context = appContext,
                source = File(path),
                pageOrderZeroBased = order,
                rotationsByOutputIndex = mapOf(pageIdx to ((deltaDegrees % 360) + 360) % 360)
            )
            _uiState.update { it.copy(isSaving = false, inlineStatusMessage = outcome.message) }
            if (outcome.success && outcome.outputFile != null) {
                loadDocument(outcome.outputFile.absolutePath, pageIndex = pageIdx, forceReload = true)
                onResultFile(outcome.outputFile)
            }
        }
    }

    fun quickInsertBlankPageAfterCurrent(onResultFile: (File) -> Unit) {
        val state = _uiState.value
        val path = state.activeFilePath ?: return
        val total = state.totalPages.coerceAtLeast(1)
        val pageIdx = state.currentPageIndex
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            val outcome = PdfPageManager.organizePages(
                context = appContext,
                source = File(path),
                pageOrderZeroBased = (0 until total).toList(),
                insertBlankAfterIndex = pageIdx
            )
            _uiState.update { it.copy(isSaving = false, inlineStatusMessage = outcome.message) }
            if (outcome.success && outcome.outputFile != null) {
                loadDocument(outcome.outputFile.absolutePath, pageIndex = pageIdx + 1, forceReload = true)
                onResultFile(outcome.outputFile)
            }
        }
    }

    fun quickDeleteCurrentPage(onResultFile: (File) -> Unit) {
        val state = _uiState.value
        val path = state.activeFilePath ?: return
        val total = state.totalPages
        if (total <= 1) {
            _uiState.update { it.copy(inlineStatusMessage = "Cannot delete the only remaining page in a PDF.") }
            return
        }
        val pageIdx = state.currentPageIndex
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            val remaining = (0 until total).filterNot { it == pageIdx }
            val outcome = PdfPageManager.organizePages(appContext, File(path), remaining)
            _uiState.update { it.copy(isSaving = false, inlineStatusMessage = outcome.message) }
            if (outcome.success && outcome.outputFile != null) {
                loadDocument(outcome.outputFile.absolutePath, pageIndex = (pageIdx - 1).coerceAtLeast(0), forceReload = true)
                onResultFile(outcome.outputFile)
            }
        }
    }

    fun quickExtractCurrentPage(onResultFile: (File) -> Unit) {
        val state = _uiState.value
        val path = state.activeFilePath ?: return
        val pageOneBased = state.currentPageIndex + 1
        viewModelScope.launch {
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
        val total = state.totalPages.coerceAtLeast(1)
        val pageIdx = state.currentPageIndex
        viewModelScope.launch {
            _uiState.update { it.copy(isSaving = true) }
            val outcome = PdfPageManager.organizePages(
                context = appContext,
                source = File(path),
                pageOrderZeroBased = (0 until total).toList(),
                cropMarginPercent = marginPercent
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
        EditorToolMode.RECTANGLE,
        EditorToolMode.ARROW,
        EditorToolMode.TEXT_COMMENT,
        EditorToolMode.STICKY_NOTE,
        EditorToolMode.STAMP_APPROVED,
        EditorToolMode.STAMP_CONFIDENTIAL
    )
}
