package com.example.paperpilot.editor.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Approval
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.BorderColor
import androidx.compose.material.icons.filled.BrandingWatermark
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.CallMerge
import androidx.compose.material.icons.filled.CallSplit
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Comment
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.FindReplace
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.Gesture
import androidx.compose.material.icons.filled.GppBad
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Highlight
import androidx.compose.material.icons.filled.HorizontalRule
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Rectangle
import androidx.compose.material.icons.filled.RotateLeft
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SaveAs
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.StickyNote2
import androidx.compose.material.icons.filled.StrikethroughS
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.paperpilot.editor.model.EditorColorPalette
import com.example.paperpilot.editor.model.EditorTab
import com.example.paperpilot.editor.model.EditorToolMode
import com.example.paperpilot.editor.viewmodel.PdfEditorUiState
import java.io.File

internal val EditorDarkChromeBg = Color(0xFF121318)
internal val EditorDarkSurface = Color(0xFF1A1C23)
internal val EditorDarkPill = Color(0xFF242731)
internal val EditorDarkBorder = Color(0xFF2E3240)
internal val EditorStudioBlue = Color(0xFF1D8CF8)
internal val EditorStudioBlueSoft = Color(0xFF38BDF8)
internal val EditorDarkTextPrimary = Color(0xFFF8FAFC)
internal val EditorDarkTextMuted = Color(0xFF94A3B8)

/**
 * Dark studio top chrome for the PaperPilot PDF Editor:
 * Row 1: Back, Document Tabs, Undo, Redo, Zoom Out, Zoom In, Save, Save As.
 * Row 2: 8-tab navigation ribbon (Home | Comment | Edit | Convert | Page | Protect | Form | Tools).
 * Row 3: Elevated dark studio pill contextual toolbar matching the selected tab.
 */
@Composable
fun PdfEditorTopChrome(
    editorState: PdfEditorUiState,
    openTabPaths: List<String>,
    onBack: () -> Unit,
    onOpenPickerPdf: () -> Unit,
    onSelectDocTab: (String) -> Unit,
    onCloseDocTab: (String) -> Unit,
    onSelectEditorTab: (EditorTab) -> Unit,
    onSetToolMode: (EditorToolMode) -> Unit,
    onToggleEditAll: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onZoomOut: () -> Unit = {},
    onZoomIn: () -> Unit = {},
    onSave: () -> Unit,
    onOpenSaveAs: () -> Unit,
    onShare: () -> Unit,
    onPrint: () -> Unit,
    onOpenFindReplace: () -> Unit,
    onPickInsertImage: () -> Unit,
    onPasteObject: () -> Unit = {},
    onOpenSignatureTool: () -> Unit = {},
    onRunOcrCurrentPage: () -> Unit,
    onSetAnnotationColor: (Int) -> Unit,
    onSetAnnotationStroke: (Float) -> Unit,
    onConvertAction: (String) -> Unit,
    onQuickRotatePage: (Int) -> Unit,
    onQuickInsertBlankPage: () -> Unit,
    onQuickDuplicatePage: () -> Unit = {},
    onQuickMovePageEarlier: () -> Unit = {},
    onQuickMovePageLater: () -> Unit = {},
    onQuickReplacePage: () -> Unit = {},
    onQuickDeletePage: () -> Unit,
    onQuickExtractPage: () -> Unit,
    onQuickCropMargins: () -> Unit,
    onOpenOrganizePages: () -> Unit,
    onOpenPageDesignDialog: () -> Unit,
    onOpenProtectDialog: () -> Unit,
    onOpenUnlockDialog: () -> Unit,
    onOpenRedactDialog: () -> Unit,
    onScrubMetadata: () -> Unit,
    onOpenAddFormFieldDialog: () -> Unit,
    onOpenFillFormDialog: () -> Unit,
    onLaunchToolAction: (String) -> Unit,
    compactForInlineEditing: Boolean = false
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(EditorDarkChromeBg)
    ) {
        // Row 1: Editing Navigation Toolbar (Back | Doc Tabs | Undo | Redo | Zoom Out | Zoom In | Save | Save As)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.size(40.dp).testTag("editor_back_button")
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = EditorDarkTextPrimary
                )
            }

            // Multi-document tab strip
            Row(
                modifier = Modifier
                    .weight(1f)
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                openTabPaths.forEach { path ->
                    val active = path == editorState.activeFilePath
                    val name = File(path).name
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (active) EditorDarkPill else EditorDarkSurface,
                        border = BorderStroke(1.dp, if (active) EditorStudioBlueSoft else EditorDarkBorder),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSelectDocTab(path) }
                            .testTag("editor_doc_tab_${File(path).nameWithoutExtension}")
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 8.dp, end = 4.dp, top = 5.dp, bottom = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                Icons.Filled.PictureAsPdf,
                                contentDescription = null,
                                tint = if (active) EditorStudioBlueSoft else EditorDarkTextMuted,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = name,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (active) EditorDarkTextPrimary else EditorDarkTextMuted,
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.width(84.dp)
                            )
                            if (active && editorState.hasUnsavedChanges) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF38BDF8))
                                )
                            }
                            if (openTabPaths.size > 1) {
                                Icon(
                                    Icons.Filled.Close,
                                    contentDescription = "Close tab $name",
                                    tint = EditorDarkTextMuted,
                                    modifier = Modifier
                                        .size(16.dp)
                                        .clickable { onCloseDocTab(path) }
                                )
                            }
                        }
                    }
                }
                IconButton(
                    onClick = onOpenPickerPdf,
                    modifier = Modifier.size(34.dp).testTag("editor_open_pdf_button")
                ) {
                    Icon(
                        Icons.Filled.Add,
                        contentDescription = "Open another PDF",
                        tint = EditorDarkTextPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            IconButton(
                onClick = onUndo,
                enabled = editorState.canUndo,
                modifier = Modifier.size(36.dp).testTag("editor_undo_button")
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Undo,
                    contentDescription = "Undo",
                    tint = if (editorState.canUndo) EditorDarkTextPrimary else EditorDarkTextMuted.copy(alpha = 0.4f),
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(
                onClick = onRedo,
                enabled = editorState.canRedo,
                modifier = Modifier.size(36.dp).testTag("editor_redo_button")
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Redo,
                    contentDescription = "Redo",
                    tint = if (editorState.canRedo) EditorDarkTextPrimary else EditorDarkTextMuted.copy(alpha = 0.4f),
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(
                onClick = onZoomOut,
                modifier = Modifier.size(36.dp).testTag("editor_top_zoom_out")
            ) {
                Icon(
                    Icons.Filled.ZoomOut,
                    contentDescription = "Zoom out",
                    tint = EditorDarkTextPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(
                onClick = onZoomIn,
                modifier = Modifier.size(36.dp).testTag("editor_top_zoom_in")
            ) {
                Icon(
                    Icons.Filled.ZoomIn,
                    contentDescription = "Zoom in",
                    tint = EditorDarkTextPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(
                onClick = onSave,
                enabled = editorState.activeFilePath != null && !editorState.isSaving,
                modifier = Modifier.size(36.dp).testTag("editor_save_button")
            ) {
                Box {
                    Icon(
                        Icons.Filled.Save,
                        contentDescription = "Save PDF",
                        tint = if (editorState.hasUnsavedChanges) Color(0xFF60A5FA) else EditorDarkTextPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                    if (editorState.hasUnsavedChanges) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .align(Alignment.TopEnd)
                                .clip(CircleShape)
                                .background(Color(0xFFEF4444))
                        )
                    }
                }
            }
            IconButton(
                onClick = onOpenSaveAs,
                enabled = editorState.activeFilePath != null && !editorState.isSaving,
                modifier = Modifier.size(36.dp).testTag("editor_save_as_button")
            ) {
                Icon(
                    Icons.Filled.SaveAs,
                    contentDescription = "Save As",
                    tint = EditorDarkTextPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        // Row 2 & Row 3 smoothly collapse while typing inline so the centered PDF page gets maximum space above keyboard
        AnimatedVisibility(
            visible = !compactForInlineEditing,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
        // Row 2: 8-tab professional ribbon (Home | Comment | Edit | Convert | Page | Protect | Form | Tools)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            EditorTab.entries.forEach { tab ->
                val selected = editorState.activeTab == tab
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (selected) EditorDarkPill else Color.Transparent,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSelectEditorTab(tab) }
                        .testTag("editor_tab_${tab.name.lowercase()}")
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) EditorDarkTextPrimary else EditorDarkTextMuted
                        )
                        if (selected) {
                            Spacer(Modifier.height(2.dp))
                            Box(
                                modifier = Modifier
                                    .width(22.dp)
                                    .height(2.5.dp)
                                    .clip(CircleShape)
                                    .background(EditorStudioBlueSoft)
                            )
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = EditorDarkBorder.copy(alpha = 0.7f))

        // Row 3: Elevated dark studio pill contextual toolbar
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = EditorDarkSurface,
            shadowElevation = 4.dp,
            border = BorderStroke(1.dp, EditorDarkBorder),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 7.dp)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    when (editorState.activeTab) {
                        EditorTab.HOME -> {
                            ToolbarPillButton(
                                icon = Icons.Filled.TouchApp,
                                label = "Select",
                                active = editorState.toolMode == EditorToolMode.SELECT,
                                testTag = "tool_select",
                                onClick = { onSetToolMode(EditorToolMode.SELECT) }
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.PanTool,
                                label = "Hand",
                                active = editorState.toolMode == EditorToolMode.HAND,
                                testTag = "tool_hand",
                                onClick = { onSetToolMode(EditorToolMode.HAND) }
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.FindReplace,
                                label = "Find & Replace",
                                testTag = "tool_find_replace",
                                onClick = onOpenFindReplace
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.FolderOpen,
                                label = "Open PDF",
                                testTag = "tool_open_pdf",
                                onClick = onOpenPickerPdf
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.Share,
                                label = "Share",
                                testTag = "tool_share",
                                onClick = onShare
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.Print,
                                label = "Print",
                                testTag = "tool_print",
                                onClick = onPrint
                            )
                        }

                        EditorTab.COMMENT -> {
                            ToolbarPillButton(
                                icon = Icons.Filled.Highlight,
                                label = "Highlight",
                                active = editorState.toolMode == EditorToolMode.HIGHLIGHT,
                                testTag = "tool_highlight",
                                onClick = { onSetToolMode(EditorToolMode.HIGHLIGHT) }
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.FormatUnderlined,
                                label = "Underline",
                                active = editorState.toolMode == EditorToolMode.UNDERLINE,
                                testTag = "tool_underline",
                                onClick = { onSetToolMode(EditorToolMode.UNDERLINE) }
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.StrikethroughS,
                                label = "Strike",
                                active = editorState.toolMode == EditorToolMode.STRIKETHROUGH,
                                testTag = "tool_strikethrough",
                                onClick = { onSetToolMode(EditorToolMode.STRIKETHROUGH) }
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.Draw,
                                label = "Pen",
                                active = editorState.toolMode == EditorToolMode.PEN,
                                testTag = "tool_pen",
                                onClick = { onSetToolMode(EditorToolMode.PEN) }
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.Brush,
                                label = "Pencil",
                                active = editorState.toolMode == EditorToolMode.PENCIL,
                                testTag = "tool_pencil",
                                onClick = { onSetToolMode(EditorToolMode.PENCIL) }
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.CleaningServices,
                                label = "Eraser",
                                active = editorState.toolMode == EditorToolMode.ERASER,
                                testTag = "tool_eraser",
                                onClick = { onSetToolMode(EditorToolMode.ERASER) }
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.Rectangle,
                                label = "Rectangle",
                                active = editorState.toolMode == EditorToolMode.RECTANGLE,
                                testTag = "tool_rectangle",
                                onClick = { onSetToolMode(EditorToolMode.RECTANGLE) }
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.RadioButtonUnchecked,
                                label = "Circle",
                                active = editorState.toolMode == EditorToolMode.CIRCLE,
                                testTag = "tool_circle",
                                onClick = { onSetToolMode(EditorToolMode.CIRCLE) }
                            )
                            ToolbarPillButton(
                                icon = Icons.AutoMirrored.Filled.ArrowForward,
                                label = "Arrow",
                                active = editorState.toolMode == EditorToolMode.ARROW,
                                testTag = "tool_arrow",
                                onClick = { onSetToolMode(EditorToolMode.ARROW) }
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.HorizontalRule,
                                label = "Line",
                                active = editorState.toolMode == EditorToolMode.LINE,
                                testTag = "tool_line",
                                onClick = { onSetToolMode(EditorToolMode.LINE) }
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.Comment,
                                label = "Text Box",
                                active = editorState.toolMode == EditorToolMode.TEXT_COMMENT,
                                testTag = "tool_text_comment",
                                onClick = { onSetToolMode(EditorToolMode.TEXT_COMMENT) }
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.StickyNote2,
                                label = "Sticky Note",
                                active = editorState.toolMode == EditorToolMode.STICKY_NOTE,
                                testTag = "tool_sticky_note",
                                onClick = { onSetToolMode(EditorToolMode.STICKY_NOTE) }
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.Gesture,
                                label = "Signature",
                                active = editorState.toolMode == EditorToolMode.SIGNATURE,
                                testTag = "tool_signature",
                                onClick = onOpenSignatureTool
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.Verified,
                                label = "Approved",
                                active = editorState.toolMode == EditorToolMode.STAMP_APPROVED,
                                testTag = "tool_stamp_approved",
                                onClick = { onSetToolMode(EditorToolMode.STAMP_APPROVED) }
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.Approval,
                                label = "Confidential",
                                active = editorState.toolMode == EditorToolMode.STAMP_CONFIDENTIAL,
                                testTag = "tool_stamp_confidential",
                                onClick = { onSetToolMode(EditorToolMode.STAMP_CONFIDENTIAL) }
                            )
                        }

                        EditorTab.EDIT -> {
                            PrimaryEditAllPill(
                                active = editorState.editAllActive,
                                onClick = onToggleEditAll
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.TextFields,
                                label = "Add Text",
                                active = editorState.toolMode == EditorToolMode.ADD_TEXT,
                                testTag = "tool_add_text",
                                onClick = { onSetToolMode(EditorToolMode.ADD_TEXT) }
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.AddPhotoAlternate,
                                label = "Add Image",
                                active = editorState.toolMode == EditorToolMode.INSERT_IMAGE,
                                testTag = "tool_add_image",
                                onClick = onPickInsertImage
                            )
                            if (editorState.hasClipboardObject) {
                                ToolbarPillButton(
                                    icon = Icons.Filled.ContentPaste,
                                    label = "Paste",
                                    testTag = "tool_paste_object",
                                    onClick = onPasteObject
                                )
                            }
                            ToolbarPillButton(
                                icon = Icons.Filled.Gesture,
                                label = "Signature",
                                testTag = "tool_edit_signature",
                                onClick = onOpenSignatureTool
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.DocumentScanner,
                                label = "OCR",
                                testTag = "tool_ocr_inline",
                                onClick = onRunOcrCurrentPage
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.FindReplace,
                                label = "Replace",
                                testTag = "tool_edit_find_replace",
                                onClick = onOpenFindReplace
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.Highlight,
                                label = "Highlight",
                                active = editorState.toolMode == EditorToolMode.HIGHLIGHT,
                                testTag = "tool_quick_highlight",
                                onClick = { onSetToolMode(EditorToolMode.HIGHLIGHT) }
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.CallMerge,
                                label = "Merge PDFs",
                                testTag = "tool_quick_merge",
                                onClick = { onLaunchToolAction("MERGE") }
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.Compress,
                                label = "Compress",
                                testTag = "tool_quick_compress",
                                onClick = { onLaunchToolAction("COMPRESS") }
                            )
                        }

                        EditorTab.CONVERT -> {
                            ToolbarPillButton(
                                icon = Icons.Filled.Description,
                                label = "To Word (.docx)",
                                testTag = "convert_to_docx",
                                onClick = { onConvertAction("DOCX") }
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.TableChart,
                                label = "To Excel (.xlsx)",
                                testTag = "convert_to_xlsx",
                                onClick = { onConvertAction("XLSX") }
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.GridView,
                                label = "To PPTX",
                                testTag = "convert_to_pptx",
                                onClick = { onConvertAction("PPTX") }
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.Image,
                                label = "To PNG",
                                testTag = "convert_to_png",
                                onClick = { onConvertAction("PNG") }
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.Image,
                                label = "To JPG",
                                testTag = "convert_to_jpg",
                                onClick = { onConvertAction("JPG") }
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.EditNote,
                                label = "To TXT",
                                testTag = "convert_to_txt",
                                onClick = { onConvertAction("TXT") }
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.PictureAsPdf,
                                label = "To PDF/A",
                                testTag = "convert_to_pdfa",
                                onClick = { onConvertAction("PDF/A") }
                            )
                        }

                        EditorTab.PAGE -> {
                            ToolbarPillButton(
                                icon = Icons.Filled.NoteAdd,
                                label = "Insert Blank",
                                testTag = "page_insert_blank",
                                onClick = onQuickInsertBlankPage
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.ContentCopy,
                                label = "Duplicate",
                                testTag = "page_duplicate",
                                onClick = onQuickDuplicatePage
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.RotateRight,
                                label = "Rotate 90°",
                                testTag = "page_rotate_cw",
                                onClick = { onQuickRotatePage(90) }
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.RotateLeft,
                                label = "Rotate -90°",
                                testTag = "page_rotate_ccw",
                                onClick = { onQuickRotatePage(270) }
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.SwapVert,
                                label = "Move Earlier",
                                testTag = "page_move_earlier",
                                onClick = onQuickMovePageEarlier
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.SwapHoriz,
                                label = "Move Later",
                                testTag = "page_move_later",
                                onClick = onQuickMovePageLater
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.ContentCut,
                                label = "Extract Page",
                                testTag = "page_extract",
                                onClick = onQuickExtractPage
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.FindReplace,
                                label = "Replace Page",
                                testTag = "page_replace",
                                onClick = onQuickReplacePage
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.DeleteOutline,
                                label = "Delete Page",
                                testTag = "page_delete",
                                onClick = onQuickDeletePage
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.Crop,
                                label = "Crop 8%",
                                testTag = "page_crop",
                                onClick = onQuickCropMargins
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.GridView,
                                label = "Reorder All",
                                testTag = "page_organize_all",
                                onClick = onOpenOrganizePages
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.BrandingWatermark,
                                label = "Watermark & #",
                                testTag = "page_watermark_design",
                                onClick = onOpenPageDesignDialog
                            )
                        }

                        EditorTab.PROTECT -> {
                            ToolbarPillButton(
                                icon = Icons.Filled.Lock,
                                label = "Encrypt PDF",
                                testTag = "protect_encrypt",
                                onClick = onOpenProtectDialog
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.LockOpen,
                                label = "Unlock PDF",
                                testTag = "protect_unlock",
                                onClick = onOpenUnlockDialog
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.GppBad,
                                label = "Redact Text",
                                testTag = "protect_redact",
                                onClick = onOpenRedactDialog
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.CleaningServices,
                                label = "Scrub Metadata",
                                testTag = "protect_scrub",
                                onClick = onScrubMetadata
                            )
                        }

                        EditorTab.FORM -> {
                            ToolbarPillButton(
                                icon = Icons.Filled.CheckBox,
                                label = "Add Form Field",
                                testTag = "form_add_field",
                                onClick = onOpenAddFormFieldDialog
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.BorderColor,
                                label = "Fill Fields",
                                testTag = "form_fill_fields",
                                onClick = onOpenFillFormDialog
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.Draw,
                                label = "Bulk Sign",
                                testTag = "form_bulk_sign",
                                onClick = { onLaunchToolAction("BULK_SIGN") }
                            )
                        }

                        EditorTab.TOOLS -> {
                            ToolbarPillButton(
                                icon = Icons.Filled.CallMerge,
                                label = "Merge PDFs",
                                testTag = "tools_merge",
                                onClick = { onLaunchToolAction("MERGE") }
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.CallSplit,
                                label = "Split PDF",
                                testTag = "tools_split",
                                onClick = { onLaunchToolAction("SPLIT") }
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.Compress,
                                label = "Compress",
                                testTag = "tools_compress",
                                onClick = { onLaunchToolAction("COMPRESS") }
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.DocumentScanner,
                                label = "Full OCR",
                                testTag = "tools_ocr",
                                onClick = { onLaunchToolAction("OCR") }
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.Compare,
                                label = "Compare PDFs",
                                testTag = "tools_compare",
                                onClick = { onLaunchToolAction("COMPARE") }
                            )
                            ToolbarPillButton(
                                icon = Icons.Filled.AutoFixHigh,
                                label = "Repair PDF",
                                testTag = "tools_repair",
                                onClick = { onLaunchToolAction("REPAIR") }
                            )
                        }
                    }
                }

                // Contextual sub-bar for Comment tab: color swatches + stroke width presets
                if (editorState.activeTab == EditorTab.COMMENT) {
                    HorizontalDivider(color = EditorDarkBorder.copy(alpha = 0.6f))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Color",
                            style = MaterialTheme.typography.labelSmall,
                            color = EditorDarkTextMuted
                        )
                        EditorColorPalette.annotationColors.forEach { (name, argb) ->
                            val selected = editorState.annotationColorArgb == argb
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(Color(argb))
                                    .border(
                                        width = if (selected) 2.5.dp else 1.dp,
                                        color = if (selected) Color.White else EditorDarkBorder,
                                        shape = CircleShape
                                    )
                                    .clickable { onSetAnnotationColor(argb) }
                                    .testTag("ann_color_${name.lowercase().replace(" ", "_")}")
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Stroke",
                            style = MaterialTheme.typography.labelSmall,
                            color = EditorDarkTextMuted
                        )
                        listOf(1.5f to "Thin", 2.5f to "Med", 5.0f to "Bold").forEach { (pt, lbl) ->
                            val selected = kotlin.math.abs(editorState.annotationStrokeWidthPt - pt) < 0.4f
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = if (selected) EditorStudioBlue else EditorDarkPill,
                                border = BorderStroke(1.dp, if (selected) EditorStudioBlueSoft else EditorDarkBorder),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable { onSetAnnotationStroke(pt) }
                                    .testTag("ann_stroke_${lbl.lowercase()}")
                            ) {
                                Text(
                                    text = lbl,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
            }
        }
        HorizontalDivider(color = EditorDarkBorder.copy(alpha = 0.6f))
    }
}

@Composable
private fun PrimaryEditAllPill(
    active: Boolean,
    onClick: () -> Unit
) {
    val brush = if (active) {
        Brush.horizontalGradient(listOf(EditorStudioBlue, Color(0xFF4F46E5)))
    } else {
        Brush.horizontalGradient(listOf(EditorDarkPill, EditorDarkPill))
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(brush)
            .border(
                width = 1.dp,
                color = if (active) EditorStudioBlueSoft else EditorDarkBorder,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .testTag("tool_edit_all")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                Icons.Filled.Edit,
                contentDescription = "Edit All",
                tint = Color.White,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = "Edit All",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        }
    }
}

@Composable
private fun ToolbarPillButton(
    icon: ImageVector,
    label: String,
    active: Boolean = false,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (active) EditorStudioBlue else EditorDarkPill,
        border = BorderStroke(1.dp, if (active) EditorStudioBlueSoft else EditorDarkBorder),
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(PaddingValues(horizontal = 10.dp, vertical = 8.dp)),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = Color.White,
                modifier = Modifier.size(17.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                color = Color.White,
                maxLines = 1
            )
        }
    }
}
