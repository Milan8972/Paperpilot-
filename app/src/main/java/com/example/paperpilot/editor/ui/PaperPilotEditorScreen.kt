package com.example.paperpilot.editor.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.util.Log
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.focusable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.paperpilot.data.local.BookmarkEntity
import com.example.paperpilot.domain.model.AnnotationTool
import com.example.paperpilot.domain.model.FormFieldType
import com.example.paperpilot.domain.model.FormFieldValue
import com.example.paperpilot.domain.model.WorkspaceMode
import com.example.paperpilot.editor.engine.SignatureImageStore
import com.example.paperpilot.editor.model.EditorTab
import com.example.paperpilot.editor.model.EditorToolMode
import com.example.paperpilot.editor.viewmodel.PdfEditorViewModel
import com.example.paperpilot.engine.LiquidModeDocument
import com.example.paperpilot.engine.LiquidModeReflowEngine
import com.example.ui.theme.PaperIndigo
import java.io.File

private const val EDITOR_SCREEN_TAG = "PaperPilotEditorScreen"

private enum class ViewerChromeMode {
    FULLSCREEN_READ,
    FILL_AND_SIGN,
    STUDIO_EDITOR
}

/**
 * Full-Screen Adobe Acrobat-inspired PaperPilot PDF Viewer & Studio Editor:
 * - Default READ mode: Clean edge-to-edge full-screen PDF canvas with minimal top bar
 *   (Back, Read Aloud, AI, Search, Share, ⋮), optional dismissible Generative Summary banner,
 *   and 7-item Bottom Quick Toolbar (Edit PDF | Comment | Highlight | Draw | Fill & Sign | Export PDF | More tools).
 * - More Tools opens a scrollable ModalBottomSheet that restores 100% full-screen height on dismiss.
 * - Fill & Sign mode delivers Acrobat's signature/initials + symbol stamping dock.
 * - Studio Editor mode exposes the full 8-tab direct text/image editing & annotation ribbon.
 */
@Composable
fun PaperPilotEditorScreen(
    activeDocPath: String?,
    openTabPaths: List<String>,
    initialPageIndex: Int,
    initialMode: WorkspaceMode,
    formFields: List<FormFieldValue>,
    bookmarks: List<BookmarkEntity> = emptyList(),
    isStarred: Boolean = false,
    isReadingAloud: Boolean = false,
    savedSignatureText: String = "",
    savedInitialsText: String = "",
    authorName: String = "",
    screenBrightnessLock: Boolean = false,
    autoLiquidMode: Boolean = false,
    liquidModeWifiOnly: Boolean = true,
    snippetSharingEnabled: Boolean = true,
    formAutoSuggestionsEnabled: Boolean = true,
    savedFormSuggestions: Set<String> = emptySet(),
    generativeAiEnabled: Boolean = true,
    onRecordFormSuggestions: (Collection<String>) -> Unit = {},
    onShareCopiedSnippet: (String) -> Unit = {},
    onBack: () -> Unit,
    onOpenPickerPdf: () -> Unit,
    onSelectDocTab: (String) -> Unit,
    onCloseDocTab: (String) -> Unit,
    onSavedFileReady: (File, Boolean) -> Unit,
    onExportPdfSaf: (String) -> Unit,
    onSharePdf: (String) -> Unit,
    onPrintPdf: (String) -> Unit,
    onToggleStarActiveDoc: () -> Unit = {},
    onToggleReadAloud: () -> Unit = {},
    onAddBookmark: (String) -> Unit = {},
    onDeleteBookmark: (Long) -> Unit = {},
    onSaveSignatureDefaults: (signature: String, initials: String) -> Unit = { _, _ -> },
    onConvertActivePdf: (String, String) -> Unit,
    onOpenOrganizePages: () -> Unit,
    onApplyPageDesign: (watermark: String, pageNumbers: Boolean, header: String, footer: String) -> Unit,
    onApplyBulkPageNumbers: (com.example.paperpilot.engine.PageNumberConfig) -> Unit = {},
    onApplyWatermarkDesignFull: ((String, Float, Float, String, Int, String, String, Boolean, Boolean) -> Unit)? = null,
    onProtectPdf: (path: String, userPass: String, ownerPass: String, allowPrint: Boolean, allowCopy: Boolean, allowModify: Boolean, strong256: Boolean) -> Unit,
    onUnlockPdf: (path: String, password: String) -> Unit,
    onRedactPdf: (path: String, terms: List<String>, scrubMetadata: Boolean) -> Unit,
    onScrubMetadata: (path: String) -> Unit,
    onAddFormField: (name: String, type: FormFieldType, x: Float, y: Float, required: Boolean, defaultVal: String, options: List<String>) -> Unit,
    onFillFormFields: (Map<String, String>) -> Unit,
    onLaunchToolAction: (String) -> Unit,
    editorViewModel: PdfEditorViewModel = viewModel()
) {
    val context = LocalContext.current
    val state by editorViewModel.uiState.collectAsStateWithLifecycle()

    // Screen brightness lock preference: lock window brightness while reading, restore cleanly on exit
    DisposableEffect(screenBrightnessLock, context) {
        val window = (context as? Activity)?.window
        val previousBrightness = window?.attributes?.screenBrightness
        if (screenBrightnessLock && window != null) {
            val attrs = window.attributes
            attrs.screenBrightness = 0.75f
            window.attributes = attrs
        }
        onDispose {
            if (screenBrightnessLock && window != null) {
                val attrs = window.attributes
                attrs.screenBrightness = previousBrightness ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                window.attributes = attrs
            }
        }
    }

    val mappedInitialTab = remember(initialMode) {
        when (initialMode) {
            WorkspaceMode.READ -> EditorTab.HOME
            WorkspaceMode.EDIT -> EditorTab.EDIT
            WorkspaceMode.ANNOTATE -> EditorTab.COMMENT
            WorkspaceMode.FORMS -> EditorTab.FORM
            WorkspaceMode.REDACT -> EditorTab.PROTECT
            WorkspaceMode.DESIGN -> EditorTab.PAGE
        }
    }

    var chromeMode by remember(initialMode) {
        mutableStateOf(
            if (initialMode == WorkspaceMode.READ) ViewerChromeMode.FULLSCREEN_READ
            else ViewerChromeMode.STUDIO_EDITOR
        )
    }

    var isLiquidModeActive by remember(activeDocPath) { mutableStateOf(false) }
    var isLoadingLiquidMode by remember(activeDocPath) { mutableStateOf(false) }
    var liquidModeDoc by remember(activeDocPath) { mutableStateOf<LiquidModeDocument?>(null) }
    var liquidFontScale by remember { mutableFloatStateOf(1.0f) }
    var savedSignatureStoreVersion by remember { mutableIntStateOf(0) }
    val savedSignatureImageFile = remember(savedSignatureStoreVersion) {
        SignatureImageStore.getReusableSignatureFile(context, isInitials = false)
    }
    val savedInitialsImageFile = remember(savedSignatureStoreVersion) {
        SignatureImageStore.getReusableSignatureFile(context, isInitials = true)
    }

    LaunchedEffect(activeDocPath, initialPageIndex, mappedInitialTab) {
        if (activeDocPath != null) {
            val targetTab = if (chromeMode == ViewerChromeMode.STUDIO_EDITOR) {
                EditorTab.EDIT
            } else {
                mappedInitialTab
            }
            editorViewModel.loadDocument(
                filePath = activeDocPath,
                pageIndex = initialPageIndex,
                initialTab = targetTab
            )
            if (initialMode == WorkspaceMode.EDIT || chromeMode == ViewerChromeMode.STUDIO_EDITOR) {
                editorViewModel.setToolMode(EditorToolMode.EDIT_ALL)
            }
        }
    }

    // Automatically open Liquid Mode if enabled in Preferences (honoring Wi-Fi only setting)
    LaunchedEffect(activeDocPath, autoLiquidMode, liquidModeWifiOnly, initialMode) {
        if (activeDocPath != null && initialMode == WorkspaceMode.READ &&
            LiquidModeReflowEngine.shouldAutoOpenLiquidMode(
                autoEnabled = autoLiquidMode,
                wifiOnly = liquidModeWifiOnly,
                isOnWifi = LiquidModeReflowEngine.isConnectedToWifi(context)
            )
        ) {
            isLiquidModeActive = true
            isLoadingLiquidMode = true
            liquidModeDoc = LiquidModeReflowEngine.buildLiquidDocument(context, File(activeDocPath))
            isLoadingLiquidMode = false
        }
    }

    LaunchedEffect(isLiquidModeActive, activeDocPath) {
        if (isLiquidModeActive && activeDocPath != null && liquidModeDoc == null) {
            isLoadingLiquidMode = true
            liquidModeDoc = LiquidModeReflowEngine.buildLiquidDocument(context, File(activeDocPath))
            isLoadingLiquidMode = false
        }
    }

    // Modal sheets & dialog states
    var showAiSummaryBanner by remember(generativeAiEnabled) { mutableStateOf(generativeAiEnabled) }
    var showMoreToolsSheet by remember { mutableStateOf(false) }
    var showOverflowSheet by remember { mutableStateOf(false) }
    var showBookmarksSheet by remember { mutableStateOf(false) }
    var signatureDialogIsInitials by remember { mutableStateOf<Boolean?>(null) }

    var editingTextBlockId by remember(activeDocPath, state.currentPageIndex) { mutableStateOf<String?>(null) }
    var showFindReplaceDialog by remember { mutableStateOf(false) }
    var showSaveAsDialog by remember { mutableStateOf(false) }
    var showProtectDialog by remember { mutableStateOf(false) }
    var showUnlockDialog by remember { mutableStateOf(false) }
    var showRedactDialog by remember { mutableStateOf(false) }
    var showPageDesignDialog by remember { mutableStateOf(false) }
    var autoOpenedDesignForMode by remember(activeDocPath, initialMode) { mutableStateOf(false) }
    LaunchedEffect(initialMode, state.totalPages, activeDocPath) {
        if (initialMode == WorkspaceMode.DESIGN && state.totalPages > 0 && !autoOpenedDesignForMode) {
            autoOpenedDesignForMode = true
            showPageDesignDialog = true
        }
    }
    var showAddFormFieldDialog by remember { mutableStateOf(false) }
    var showFillFormDialog by remember { mutableStateOf(false) }
    var showUnsavedExitDialog by remember { mutableStateOf(false) }
    var showCropImageDialog by remember { mutableStateOf(false) }
    var pendingNotePlacement by remember { mutableStateOf<Triple<AnnotationTool, Float, Float>?>(null) }

    var photoPickerIsReplacing by remember { mutableStateOf(false) }
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            if (photoPickerIsReplacing) editorViewModel.replaceSelectedImageFromUri(uri)
            else editorViewModel.insertImageFromUri(uri)
        }
    }

    val replacePagePdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            editorViewModel.quickReplaceCurrentPageWithUri(uri) { out ->
                onSavedFileReady(out, false)
            }
        }
    }

    fun requestExit() {
        when {
            state.inlineEditingTextId != null -> editorViewModel.finishInlineTextEditing()
            chromeMode == ViewerChromeMode.FILL_AND_SIGN -> chromeMode = ViewerChromeMode.FULLSCREEN_READ
            state.hasUnsavedChanges -> showUnsavedExitDialog = true
            else -> onBack()
        }
    }

    BackHandler(enabled = true) { requestExit() }

    val anyDialogOpen = editingTextBlockId != null ||
        showFindReplaceDialog ||
        showSaveAsDialog ||
        showProtectDialog ||
        showUnlockDialog ||
        showRedactDialog ||
        showPageDesignDialog ||
        showAddFormFieldDialog ||
        showFillFormDialog ||
        showUnsavedExitDialog ||
        showCropImageDialog ||
        pendingNotePlacement != null ||
        signatureDialogIsInitials != null

    val isInlineTyping = state.inlineEditingTextId != null

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(if (chromeMode == ViewerChromeMode.STUDIO_EDITOR) EditorDarkChromeBg else MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .focusable()
            .onPreviewKeyEvent { keyEvent ->
                if (anyDialogOpen || keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val mod = keyEvent.isCtrlPressed || keyEvent.isMetaPressed
                when {
                    mod && keyEvent.key == Key.Z && keyEvent.isShiftPressed -> {
                        editorViewModel.redo()
                        true
                    }
                    mod && keyEvent.key == Key.Z -> {
                        editorViewModel.undo()
                        true
                    }
                    mod && keyEvent.key == Key.Y -> {
                        editorViewModel.redo()
                        true
                    }
                    keyEvent.key == Key.Escape -> {
                        editorViewModel.clearSelection()
                        true
                    }
                    // When actively typing inside inline BasicTextField, let standard text editing keys pass to the field
                    isInlineTyping -> false
                    mod && keyEvent.key == Key.C -> editorViewModel.copySelectedObject()
                    mod && keyEvent.key == Key.X -> editorViewModel.cutSelectedObject()
                    mod && keyEvent.key == Key.V -> editorViewModel.pasteClipboardObject()
                    mod && keyEvent.key == Key.A -> {
                        editorViewModel.selectAllTextOnPage()
                        true
                    }
                    keyEvent.key == Key.Delete || keyEvent.key == Key.Backspace -> {
                        if (state.selectedTextBlock != null || state.selectedTextIds.isNotEmpty() || state.selectedImageObject != null || state.selectedAnnotation != null) {
                            editorViewModel.deleteSelectedObject()
                            true
                        } else false
                    }
                    keyEvent.key == Key.Enter || keyEvent.key == Key.NumPadEnter -> {
                        val targetId = state.selectedTextBlock?.id
                        if (targetId != null) {
                            editorViewModel.startInlineTextEditing(targetId)
                            true
                        } else false
                    }
                    else -> false
                }
            }
            .testTag("paperpilot_editor_root")
    ) {
        when (chromeMode) {
            ViewerChromeMode.FULLSCREEN_READ -> {
                // Minimalist Acrobat Top Viewer Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = { requestExit() }, modifier = Modifier.testTag("viewer_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                    IconButton(onClick = onToggleReadAloud, modifier = Modifier.testTag("viewer_read_aloud_button")) {
                        Icon(
                            imageVector = if (isReadingAloud) Icons.Filled.StopCircle else Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = if (isReadingAloud) "Stop reading aloud" else "Read aloud",
                            tint = if (isReadingAloud) PaperIndigo else MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = state.activeFilePath?.let { File(it).name } ?: "PDF Viewer",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(horizontal = 4.dp)
                    )
                    IconButton(
                        onClick = { isLiquidModeActive = !isLiquidModeActive },
                        modifier = Modifier.testTag("viewer_liquid_mode_button")
                    ) {
                        Icon(
                            Icons.Filled.WaterDrop,
                            contentDescription = if (isLiquidModeActive) "Exit Liquid Mode" else "Open Liquid Mode",
                            tint = if (isLiquidModeActive) PaperIndigo else MaterialTheme.colorScheme.onSurface
                        )
                    }
                    if (generativeAiEnabled) {
                        IconButton(onClick = { onLaunchToolAction("ASK_AI") }, modifier = Modifier.testTag("viewer_ai_button")) {
                            Icon(Icons.Filled.AutoAwesome, contentDescription = "Ask AI Assistant", tint = PaperIndigo)
                        }
                    }
                    IconButton(onClick = { showFindReplaceDialog = true }, modifier = Modifier.testTag("viewer_search_button")) {
                        Icon(Icons.Filled.Search, contentDescription = "Find in PDF")
                    }
                    IconButton(onClick = { state.activeFilePath?.let(onSharePdf) }, modifier = Modifier.testTag("viewer_share_button")) {
                        Icon(Icons.Filled.Share, contentDescription = "Share PDF")
                    }
                    IconButton(onClick = { showOverflowSheet = true }, modifier = Modifier.testTag("viewer_overflow_button")) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "More options")
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Optional Compact Dismissible "Generative summary" Strip (hidden when Generative AI disabled)
                if (generativeAiEnabled && showAiSummaryBanner && state.activeFilePath != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = PaperIndigo, modifier = Modifier.size(18.dp))
                            Text(
                                text = "Generative summary",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.testTag("viewer_ai_summary_continue")
                            ) {
                                TextButton(
                                    onClick = { onLaunchToolAction("ASK_AI") },
                                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 2.dp)
                                ) {
                                    Text("Continue", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                }
                            }
                            IconButton(onClick = { showAiSummaryBanner = false }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Filled.Close, contentDescription = "Dismiss summary strip", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }

            ViewerChromeMode.FILL_AND_SIGN -> {
                // Clean Fill & Sign Top Bar (Blue Checkmark, Undo, Save, Share, Overflow)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            if (state.hasUnsavedChanges) {
                                editorViewModel.saveDocument(overwriteCurrent = true) { res, overwritten ->
                                    if (res.success && res.outputFile != null) onSavedFileReady(res.outputFile, overwritten)
                                }
                            }
                            chromeMode = ViewerChromeMode.FULLSCREEN_READ
                        },
                        modifier = Modifier.testTag("fill_sign_done_button")
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = "Done Fill & Sign", tint = PaperIndigo)
                    }
                    Text(
                        text = "Fill & Sign",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { editorViewModel.undo() }, enabled = state.canUndo) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Undo")
                    }
                    IconButton(
                        onClick = {
                            editorViewModel.saveDocument(overwriteCurrent = true) { res, overwritten ->
                                if (res.success && res.outputFile != null) onSavedFileReady(res.outputFile, overwritten)
                            }
                        },
                        modifier = Modifier.testTag("fill_sign_save_button")
                    ) {
                        Icon(Icons.Filled.Save, contentDescription = "Save Signed PDF", tint = if (state.hasUnsavedChanges) PaperIndigo else MaterialTheme.colorScheme.onSurface)
                    }
                    IconButton(onClick = { state.activeFilePath?.let(onSharePdf) }) {
                        Icon(Icons.Filled.Share, contentDescription = "Share")
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }

            ViewerChromeMode.STUDIO_EDITOR -> {
                PdfEditorTopChrome(
                    editorState = state,
                    openTabPaths = openTabPaths,
                    onBack = {
                        when {
                            state.inlineEditingTextId != null -> editorViewModel.finishInlineTextEditing()
                            initialMode == WorkspaceMode.READ -> chromeMode = ViewerChromeMode.FULLSCREEN_READ
                            else -> requestExit()
                        }
                    },
                    onOpenPickerPdf = onOpenPickerPdf,
                    onSelectDocTab = onSelectDocTab,
                    onCloseDocTab = onCloseDocTab,
                    onSelectEditorTab = { editorViewModel.selectTab(it) },
                    onSetToolMode = { editorViewModel.setToolMode(it) },
                    onToggleEditAll = { editorViewModel.toggleEditAll() },
                    onUndo = { editorViewModel.undo() },
                    onRedo = { editorViewModel.redo() },
                    onZoomOut = { editorViewModel.zoomOut() },
                    onZoomIn = { editorViewModel.zoomIn() },
                    onSave = {
                        editorViewModel.saveDocument(overwriteCurrent = true) { res, overwritten ->
                            if (res.success && res.outputFile != null) onSavedFileReady(res.outputFile, overwritten)
                        }
                    },
                    onOpenSaveAs = { showSaveAsDialog = true },
                    onShare = { state.activeFilePath?.let(onSharePdf) },
                    onPrint = { state.activeFilePath?.let(onPrintPdf) },
                    onOpenFindReplace = { showFindReplaceDialog = true },
                    onPickInsertImage = {
                        photoPickerIsReplacing = false
                        photoPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    onPasteObject = { editorViewModel.pasteClipboardObject() },
                    onOpenSignatureTool = { signatureDialogIsInitials = false },
                    onRunOcrCurrentPage = {
                        editorViewModel.runInlineOcrOnCurrentPage { searchablePdf ->
                            onSavedFileReady(searchablePdf, false)
                        }
                    },
                    onSetAnnotationColor = { editorViewModel.setAnnotationColor(it) },
                    onSetAnnotationStroke = { editorViewModel.setAnnotationStrokeWidth(it) },
                    onConvertAction = { fmt -> state.activeFilePath?.let { onConvertActivePdf(it, fmt) } },
                    onQuickRotatePage = { deg -> editorViewModel.quickRotateCurrentPage(deg) { out -> onSavedFileReady(out, false) } },
                    onQuickInsertBlankPage = { editorViewModel.quickInsertBlankPageAfterCurrent { out -> onSavedFileReady(out, false) } },
                    onQuickDuplicatePage = { editorViewModel.quickDuplicateCurrentPage { out -> onSavedFileReady(out, false) } },
                    onQuickMovePageEarlier = { editorViewModel.quickMoveCurrentPage(-1) { out -> onSavedFileReady(out, false) } },
                    onQuickMovePageLater = { editorViewModel.quickMoveCurrentPage(1) { out -> onSavedFileReady(out, false) } },
                    onQuickReplacePage = { replacePagePdfLauncher.launch(arrayOf("application/pdf")) },
                    onQuickDeletePage = { editorViewModel.quickDeleteCurrentPage { out -> onSavedFileReady(out, false) } },
                    onQuickExtractPage = { editorViewModel.quickExtractCurrentPage { out -> onSavedFileReady(out, false) } },
                    onQuickCropMargins = { editorViewModel.quickCropMargins(8f) { out -> onSavedFileReady(out, false) } },
                    onOpenOrganizePages = onOpenOrganizePages,
                    onOpenPageDesignDialog = { showPageDesignDialog = true },
                    onOpenProtectDialog = { showProtectDialog = true },
                    onOpenUnlockDialog = { showUnlockDialog = true },
                    onOpenRedactDialog = { showRedactDialog = true },
                    onScrubMetadata = { state.activeFilePath?.let(onScrubMetadata) },
                    onOpenAddFormFieldDialog = { showAddFormFieldDialog = true },
                    onOpenFillFormDialog = { showFillFormDialog = true },
                    onLaunchToolAction = onLaunchToolAction,
                    compactForInlineEditing = isInlineTyping
                )
            }
        }

        if (state.isSaving || state.isRunningOcr) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        if (state.isScannedPage && state.activeFilePath != null && chromeMode == ViewerChromeMode.STUDIO_EDITOR) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp),
                shape = RoundedCornerShape(10.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.DocumentScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Scanned page detected. Run OCR to edit text.", style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                    TextButton(
                        onClick = { editorViewModel.runInlineOcrOnCurrentPage { onSavedFileReady(it, false) } },
                        enabled = !state.isRunningOcr,
                        modifier = Modifier.testTag("scanned_page_run_ocr_button")
                    ) { Text("Run OCR", fontWeight = FontWeight.Bold) }
                }
            }
        }

        state.inlineStatusMessage?.let { msg ->
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 2.dp),
                shape = RoundedCornerShape(10.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(msg, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                    IconButton(onClick = { editorViewModel.clearStatusMessage() }, modifier = Modifier.size(28.dp)) {
                        Icon(Icons.Filled.Close, contentDescription = "Dismiss", modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        // Full-Height Document Canvas (maximizes PDF reading & editing space)
        if (state.activeFilePath == null) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(24.dp)
                ) {
                    Icon(Icons.Filled.FolderOpen, contentDescription = null, tint = PaperIndigo, modifier = Modifier.size(52.dp))
                    Text("Select a PDF to view or edit", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Button(onClick = onOpenPickerPdf, modifier = Modifier.testTag("editor_empty_open_pdf")) {
                        Text("Select PDF Document")
                    }
                }
            }
        } else if (chromeMode == ViewerChromeMode.FULLSCREEN_READ && isLiquidModeActive) {
            // Non-destructive Liquid Mode mobile reflow view (never modifies the original PDF)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.background)
                    .testTag("liquid_mode_reader_view")
            ) {
                Surface(
                    color = PaperIndigo.copy(alpha = 0.08f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.WaterDrop, contentDescription = null, tint = PaperIndigo, modifier = Modifier.size(18.dp))
                        Text(
                            "Liquid Mode (Non-destructive)",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = PaperIndigo,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { liquidFontScale = (liquidFontScale - 0.1f).coerceAtLeast(0.8f) },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Filled.Remove, contentDescription = "Smaller text", modifier = Modifier.size(18.dp))
                        }
                        IconButton(
                            onClick = { liquidFontScale = (liquidFontScale + 0.1f).coerceAtMost(1.7f) },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = "Larger text", modifier = Modifier.size(18.dp))
                        }
                        TextButton(
                            onClick = { isLiquidModeActive = false },
                            modifier = Modifier.testTag("exit_liquid_mode_button")
                        ) {
                            Text("PDF View", fontWeight = FontWeight.Bold)
                        }
                    }
                }
                HorizontalDivider()
                when {
                    isLoadingLiquidMode -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator()
                                Text("Reflowing document text for mobile reading…", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    liquidModeDoc != null && !liquidModeDoc!!.isCompatible -> {
                        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                            Card(
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                            ) {
                                Column(
                                    modifier = Modifier.padding(20.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text("Liquid Mode Not Compatible", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Text(
                                        liquidModeDoc!!.incompatibilityReason
                                            ?: "This document cannot be reflowed. Your original PDF is unchanged.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Button(onClick = { isLiquidModeActive = false }) {
                                        Text("Return to Normal PDF View")
                                    }
                                }
                            }
                        }
                    }
                    liquidModeDoc != null -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            items(liquidModeDoc!!.sections, key = { it.pageNumber }) { section ->
                                Card(
                                    shape = RoundedCornerShape(14.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                "Page ${section.pageNumber}",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = PaperIndigo,
                                                fontWeight = FontWeight.Bold
                                            )
                                            IconButton(
                                                onClick = {
                                                    val snippet = section.paragraphs.joinToString("\n\n").take(1500)
                                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                    clipboard?.setPrimaryClip(ClipData.newPlainText("PaperPilot Snippet", snippet))
                                                    if (snippetSharingEnabled) {
                                                        onShareCopiedSnippet(snippet)
                                                    }
                                                },
                                                modifier = Modifier.size(32.dp).testTag("liquid_copy_snippet_${section.pageNumber}")
                                            ) {
                                                Icon(
                                                    Icons.Filled.ContentCopy,
                                                    contentDescription = "Copy page text snippet",
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                        section.paragraphs.forEach { para ->
                                            Text(
                                                text = para,
                                                style = MaterialTheme.typography.bodyLarge.copy(
                                                    fontSize = (16f * liquidFontScale).sp,
                                                    lineHeight = (24f * liquidFontScale).sp
                                                ),
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            PdfEditorCanvasWorkspace(
                state = state,
                onSelectAt = { nx, ny -> editorViewModel.selectObjectAt(nx, ny) },
                onSelectText = { id -> editorViewModel.selectTextBlock(id) },
                onSelectImage = { id -> editorViewModel.selectImageObject(id) },
                onAddTextAt = { nx, ny ->
                    val created = editorViewModel.addNewTextBlock(nx, ny, "New text")
                    Log.d(EDITOR_SCREEN_TAG, "onAddTextAt: created block id=${created.id}, starting inline edit")
                    editorViewModel.startInlineTextEditing(created.id)
                },
                onRequestEditSelectedText = {
                    val targetId = state.selectedTextBlock?.id
                    if (targetId != null) {
                        Log.d(EDITOR_SCREEN_TAG, "onRequestEditSelectedText: opening edit dialog for id=$targetId")
                        editorViewModel.finishInlineTextEditing()
                        editingTextBlockId = targetId
                    } else {
                        Log.w(EDITOR_SCREEN_TAG, "onRequestEditSelectedText: ignored because selectedTextBlock is null")
                    }
                },
                onUpdateTextStyle = { font, size, color, bold, italic, underline, align ->
                    editorViewModel.updateSelectedTextStyle(
                        fontChoice = font,
                        fontSize = size,
                        colorArgb = color,
                        bold = bold,
                        italic = italic,
                        underline = underline,
                        alignment = align
                    )
                },
                onUpdateTextExtendedStyle = { strike, hl, bg, op, ls, lh, rot ->
                    editorViewModel.updateSelectedTextStyle(
                        strikethrough = strike,
                        highlightColorArgb = hl,
                        backgroundColorArgb = bg,
                        opacity = op,
                        letterSpacingEm = ls,
                        lineSpacingMultiplier = lh,
                        rotationDeg = rot
                    )
                },
                onRecordUndoCheckpoint = { editorViewModel.recordUndoCheckpoint() },
                onMoveText = { id, x, y -> editorViewModel.moveTextBlock(id, x, y, recordUndo = false) },
                onMoveTextDelta = { id, dx, dy -> editorViewModel.moveTextBlockByDelta(id, dx, dy) },
                onResizeText = { id, w, h -> editorViewModel.resizeTextBlock(id, w, h, recordUndo = false) },
                onResizeTextDelta = { id, dw, dh -> editorViewModel.resizeTextBlockByDelta(id, dw, dh) },
                onRotateTextDelta = { id, deltaDeg -> editorViewModel.rotateTextBlockByDelta(id, deltaDeg) },
                onRotateSelectedText = { deltaDeg -> editorViewModel.rotateSelectedText(deltaDeg) },
                onCopySelectedObject = { editorViewModel.copySelectedObject() },
                onDuplicateSelectedObject = { editorViewModel.duplicateSelectedObject() },
                onQuickAddText = {
                    val created = editorViewModel.addNewTextBlock(0.16f, 0.22f, "New text")
                    editorViewModel.startInlineTextEditing(created.id)
                },
                onDeleteSelectedText = { editorViewModel.deleteSelectedText() },
                onMoveImage = { id, x, y -> editorViewModel.moveImageObject(id, x, y, recordUndo = false) },
                onMoveImageDelta = { id, dx, dy -> editorViewModel.moveImageObjectByDelta(id, dx, dy) },
                onResizeImage = { id, w, h -> editorViewModel.resizeImageObject(id, w, h, recordUndo = false) },
                onResizeImageCorner = { id, corner, dx, dy -> editorViewModel.resizeImageObjectFromCorner(id, corner, dx, dy) },
                onRotateSelectedImage = { editorViewModel.rotateSelectedImage(90f) },
                onRotateSelectedImageBy = { deg -> editorViewModel.rotateSelectedImage(deg) },
                onRotateImageDelta = { id, deg -> editorViewModel.rotateImageByDelta(id, deg) },
                onToggleImageAspectLock = { editorViewModel.toggleSelectedImageAspectLock() },
                onRequestReplaceSelectedImage = {
                    photoPickerIsReplacing = true
                    photoPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                },
                onRequestCropSelectedImage = { showCropImageDialog = true },
                onDeleteSelectedImage = { editorViewModel.deleteSelectedImage() },
                onCommitAnnotation = { tool, x, y, w, h, note, pts ->
                    editorViewModel.addAnnotation(tool, x, y, w, h, note, pts)
                },
                onRequestNoteAnnotation = { tool, x, y -> pendingNotePlacement = Triple(tool, x, y) },
                onEraseAnnotationAt = { nx, ny -> editorViewModel.eraseAnnotationAt(nx, ny) },
                onDeleteSelectedAnnotation = { editorViewModel.deleteSelectedAnnotation() },
                onPrevPage = { editorViewModel.goToPage(state.currentPageIndex - 1) },
                onNextPage = { editorViewModel.goToPage(state.currentPageIndex + 1) },
                onZoomIn = { editorViewModel.zoomIn() },
                onZoomOut = { editorViewModel.zoomOut() },
                onResetZoom = { editorViewModel.resetZoom() },
                onSetZoom = { scale -> editorViewModel.setZoom(scale) },
                onToggleDarkReading = { editorViewModel.toggleDarkReading() },
                onStartInlineEditing = { id -> editorViewModel.startInlineTextEditing(id) },
                onInlineTextChange = { id, updatedText -> editorViewModel.updateInlineTextContent(id, updatedText) },
                onFinishInlineEditing = { editorViewModel.finishInlineTextEditing() },
                modifier = Modifier.weight(1f)
            )
        }

        // Bottom Bars per Mode
        when (chromeMode) {
            ViewerChromeMode.FULLSCREEN_READ -> {
                ViewerBottomQuickToolbar(
                    onEditPdf = {
                        chromeMode = ViewerChromeMode.STUDIO_EDITOR
                        editorViewModel.selectTab(EditorTab.EDIT)
                        editorViewModel.setToolMode(EditorToolMode.EDIT_ALL)
                    },
                    onComment = {
                        chromeMode = ViewerChromeMode.STUDIO_EDITOR
                        editorViewModel.selectTab(EditorTab.COMMENT)
                        editorViewModel.setToolMode(EditorToolMode.STICKY_NOTE)
                    },
                    onHighlight = {
                        chromeMode = ViewerChromeMode.STUDIO_EDITOR
                        editorViewModel.selectTab(EditorTab.COMMENT)
                        editorViewModel.setToolMode(EditorToolMode.HIGHLIGHT)
                    },
                    onDraw = {
                        chromeMode = ViewerChromeMode.STUDIO_EDITOR
                        editorViewModel.selectTab(EditorTab.COMMENT)
                        editorViewModel.setToolMode(EditorToolMode.PEN)
                    },
                    onFillAndSign = {
                        chromeMode = ViewerChromeMode.FILL_AND_SIGN
                        editorViewModel.setToolMode(EditorToolMode.SELECT)
                    },
                    onExportPdf = {
                        chromeMode = ViewerChromeMode.STUDIO_EDITOR
                        editorViewModel.selectTab(EditorTab.CONVERT)
                    },
                    onMoreTools = { showMoreToolsSheet = true }
                )
            }

            ViewerChromeMode.FILL_AND_SIGN -> {
                FillAndSignBottomDock(
                    savedSignature = savedSignatureText,
                    savedInitials = savedInitialsText,
                    savedSignatureImageFile = savedSignatureImageFile,
                    savedInitialsImageFile = savedInitialsImageFile,
                    onOpenSignatureDialog = { isInitials -> signatureDialogIsInitials = isInitials },
                    onStampSavedSignature = { sigText ->
                        val blk = editorViewModel.addNewTextBlock(0.28f, 0.72f, sigText)
                        editorViewModel.selectTextBlock(blk.id)
                        editorViewModel.updateSelectedTextStyle(
                            fontSize = 20f,
                            colorArgb = 0xFF1E3A8A.toInt(),
                            italic = true,
                            bold = true
                        )
                    },
                    onStampSavedSignatureImage = { savedFile, isInitials ->
                        val stampCopy = SignatureImageStore.createStampCopy(context, savedFile, isInitials)
                        editorViewModel.insertSignatureImage(stampCopy, isInitials = isInitials)
                    },
                    onStampSymbol = { label, glyph ->
                        val blk = editorViewModel.addNewTextBlock(0.35f, 0.50f, glyph)
                        editorViewModel.selectTextBlock(blk.id)
                        if (label == "Text") {
                            editingTextBlockId = blk.id
                        }
                    }
                )
            }

            ViewerChromeMode.STUDIO_EDITOR -> Unit
        }
    }

    // --- SHEETS ---
    if (showMoreToolsSheet) {
        ViewerMoreToolsSheet(
            onDismiss = { showMoreToolsSheet = false },
            onAction = { actionId ->
                when (actionId) {
                    "EDIT" -> {
                        chromeMode = ViewerChromeMode.STUDIO_EDITOR
                        editorViewModel.selectTab(EditorTab.EDIT)
                        editorViewModel.setToolMode(EditorToolMode.EDIT_ALL)
                    }
                    "COMMENT" -> {
                        chromeMode = ViewerChromeMode.STUDIO_EDITOR
                        editorViewModel.selectTab(EditorTab.COMMENT)
                    }
                    "FILL_SIGN" -> chromeMode = ViewerChromeMode.FILL_AND_SIGN
                    "ORGANIZE" -> onOpenOrganizePages()
                    "EXPORT" -> {
                        chromeMode = ViewerChromeMode.STUDIO_EDITOR
                        editorViewModel.selectTab(EditorTab.CONVERT)
                    }
                    "PROTECT" -> showProtectDialog = true
                    "REDACT" -> showRedactDialog = true
                    "FORMS" -> {
                        chromeMode = ViewerChromeMode.STUDIO_EDITOR
                        editorViewModel.selectTab(EditorTab.FORM)
                    }
                    "READ_ALOUD" -> onToggleReadAloud()
                    "DARK_READ" -> editorViewModel.toggleDarkReading()
                    else -> onLaunchToolAction(actionId)
                }
            }
        )
    }

    if (showOverflowSheet) {
        ViewerOverflowSheet(
            fileName = state.activeFilePath?.let { File(it).name } ?: "Document.pdf",
            isStarred = isStarred,
            darkReadingMode = state.darkReadingMode,
            bookmarksCount = bookmarks.size,
            onDismiss = { showOverflowSheet = false },
            onPrint = { state.activeFilePath?.let(onPrintPdf) },
            onToggleStar = onToggleStarActiveDoc,
            onToggleDarkReading = { editorViewModel.toggleDarkReading() },
            onOpenPages = onOpenOrganizePages,
            onOpenBookmarks = { showBookmarksSheet = true },
            onAddBookmark = { onAddBookmark("Page ${state.currentPageIndex + 1}") },
            onEditPdf = {
                chromeMode = ViewerChromeMode.STUDIO_EDITOR
                editorViewModel.selectTab(EditorTab.EDIT)
                editorViewModel.setToolMode(EditorToolMode.EDIT_ALL)
            },
            onExportAs = {
                chromeMode = ViewerChromeMode.STUDIO_EDITOR
                editorViewModel.selectTab(EditorTab.CONVERT)
            },
            onCompressPdf = { onLaunchToolAction("COMPRESS") },
            onCombineFiles = { onLaunchToolAction("MERGE") },
            onSetPassword = { showProtectDialog = true },
            onReadAloud = onToggleReadAloud,
            onAskAi = { onLaunchToolAction("ASK_AI") },
            onSaveCopy = { showSaveAsDialog = true }
        )
    }

    if (showBookmarksSheet) {
        ViewerBookmarksSheet(
            bookmarks = bookmarks,
            onDismiss = { showBookmarksSheet = false },
            onSelectPage = { editorViewModel.goToPage(it) },
            onDeleteBookmark = onDeleteBookmark
        )
    }

    signatureDialogIsInitials?.let { isInitials ->
        CreateSignatureOrInitialsDialog(
            isInitials = isInitials,
            initialValue = if (isInitials) savedInitialsText else savedSignatureText,
            onDismiss = { signatureDialogIsInitials = null },
            onSaveAndStamp = { text ->
                if (isInitials) onSaveSignatureDefaults(savedSignatureText, text)
                else onSaveSignatureDefaults(text, savedInitialsText)
                val blk = editorViewModel.addNewTextBlock(0.28f, 0.72f, text)
                editorViewModel.selectTextBlock(blk.id)
                editorViewModel.updateSelectedTextStyle(
                    fontSize = if (isInitials) 18f else 22f,
                    colorArgb = 0xFF1E3A8A.toInt(),
                    italic = true,
                    bold = true
                )
            },
            onSaveAndStampImage = { stampFile, initials ->
                editorViewModel.insertSignatureImage(stampFile, isInitials = initials)
            },
            onSavedSignatureImageChanged = {
                savedSignatureStoreVersion++
            }
        )
    }

    // --- STANDARD EDITOR DIALOGS ---
    val activeEditingTextBlock = editingTextBlockId?.let { targetId ->
        state.currentPageTextBlocks.firstOrNull { it.id == targetId }
    }
    LaunchedEffect(editingTextBlockId, activeEditingTextBlock?.id) {
        if (editingTextBlockId != null && activeEditingTextBlock == null) {
            Log.w(EDITOR_SCREEN_TAG, "Clearing stale editingTextBlockId=$editingTextBlockId because block no longer exists on page ${state.currentPageIndex}")
            editingTextBlockId = null
        }
    }
    activeEditingTextBlock?.let { blk ->
        EditTextBlockDialog(
            block = blk,
            onDismiss = {
                Log.d(EDITOR_SCREEN_TAG, "EditTextBlockDialog closed without saving: id=${blk.id}")
                editingTextBlockId = null
            },
            onConfirm = { newText, newLink ->
                Log.d(EDITOR_SCREEN_TAG, "EditTextBlockDialog applying text update: id=${blk.id}")
                editorViewModel.updateTextBlockContent(blk.id, newText, newLink)
                editingTextBlockId = null
            }
        )
    }

    if (showFindReplaceDialog) {
        FindAndReplaceDialog(
            onDismiss = { showFindReplaceDialog = false },
            onReplace = { find, replace, allPages -> editorViewModel.findAndReplace(find, replace, allPages) }
        )
    }

    pendingNotePlacement?.let { (tool, x, y) ->
        AnnotationNoteDialog(
            title = if (tool == AnnotationTool.STICKY_NOTE) "Add Sticky Note" else "Add Text Comment",
            onDismiss = { pendingNotePlacement = null },
            onConfirm = { note ->
                val stampedNote = if (authorName.isNotBlank()) "${authorName.trim()}: $note" else note
                editorViewModel.addAnnotation(
                    tool = tool,
                    x = x,
                    y = y,
                    width = if (tool == AnnotationTool.STICKY_NOTE) 0.05f else 0.30f,
                    height = if (tool == AnnotationTool.STICKY_NOTE) 0.04f else 0.06f,
                    noteText = stampedNote
                )
            }
        )
    }

    if (showSaveAsDialog) {
        val base = state.activeFilePath?.let { File(it).nameWithoutExtension } ?: "PaperPilot_Document"
        SaveAsPdfDialog(
            defaultBaseName = base,
            onDismiss = { showSaveAsDialog = false },
            onSaveCopyToWorkspace = { customName ->
                editorViewModel.saveDocument(overwriteCurrent = false, customBaseName = customName) { res, _ ->
                    if (res.success && res.outputFile != null) onSavedFileReady(res.outputFile, false)
                }
            },
            onExportToDeviceSaf = { state.activeFilePath?.let(onExportPdfSaf) }
        )
    }

    if (showProtectDialog) {
        ProtectPdfDialog(
            onDismiss = { showProtectDialog = false },
            onEncrypt = { u, o, p, c, m, s256 -> state.activeFilePath?.let { onProtectPdf(it, u, o, p, c, m, s256) } }
        )
    }

    if (showUnlockDialog) {
        UnlockPdfDialog(
            onDismiss = { showUnlockDialog = false },
            onUnlock = { pass -> state.activeFilePath?.let { onUnlockPdf(it, pass) } }
        )
    }

    if (showRedactDialog) {
        RedactPdfDialog(
            onDismiss = { showRedactDialog = false },
            onRedact = { terms, scrub -> state.activeFilePath?.let { onRedactPdf(it, terms, scrub) } }
        )
    }

    if (showPageDesignDialog) {
        PageDesignDialog(
            totalPages = state.totalPages.coerceAtLeast(1),
            initialTab = 0,
            onDismiss = { showPageDesignDialog = false },
            onApplyBulkPageNumbers = { config -> onApplyBulkPageNumbers(config) },
            onApply = { wm, pgNum, hdr, ftr -> onApplyPageDesign(wm, pgNum, hdr, ftr) },
            onApplyWatermarkFull = onApplyWatermarkDesignFull
        )
    }

    if (showAddFormFieldDialog) {
        AddFormFieldDialog(
            onDismiss = { showAddFormFieldDialog = false },
            onAddField = { name, type, req, defVal, opts -> onAddFormField(name, type, 0.14f, 0.30f, req, defVal, opts) }
        )
    }

    if (showFillFormDialog) {
        FillFormFieldsDialog(
            fields = formFields,
            autoSuggestionsEnabled = formAutoSuggestionsEnabled,
            savedSuggestions = savedFormSuggestions,
            onRecordSuggestions = onRecordFormSuggestions,
            onDismiss = { showFillFormDialog = false },
            onSaveFilledValues = { vals -> onFillFormFields(vals) }
        )
    }

    if (showCropImageDialog) {
        state.selectedImageObject?.let { selectedImg ->
            CropImageDialog(
                image = selectedImg,
                onDismiss = { showCropImageDialog = false },
                onApplyCrop = { l, t, r, b ->
                    editorViewModel.cropSelectedImage(l, t, r, b)
                }
            )
        } ?: run {
            showCropImageDialog = false
        }
    }

    if (showUnsavedExitDialog) {
        UnsavedChangesExitDialog(
            onSaveAndExit = {
                showUnsavedExitDialog = false
                editorViewModel.saveDocument(overwriteCurrent = true) { res, overwritten ->
                    if (res.success && res.outputFile != null) onSavedFileReady(res.outputFile, overwritten)
                    onBack()
                }
            },
            onDiscardAndExit = {
                showUnsavedExitDialog = false
                onBack()
            },
            onCancel = { showUnsavedExitDialog = false }
        )
    }
}
