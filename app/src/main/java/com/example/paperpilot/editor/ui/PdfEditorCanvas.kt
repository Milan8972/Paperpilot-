package com.example.paperpilot.editor.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatAlignLeft
import androidx.compose.material.icons.automirrored.filled.FormatAlignRight
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ControlPointDuplicate
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FormatAlignCenter
import androidx.compose.material.icons.filled.FormatAlignJustify
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatColorFill
import androidx.compose.material.icons.filled.FormatColorText
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatLineSpacing
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.Highlight
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Opacity
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.SpaceBar
import androidx.compose.material.icons.filled.StrikethroughS
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.paperpilot.domain.model.AnnotationTool
import com.example.paperpilot.editor.model.EditableAnnotation
import com.example.paperpilot.editor.model.EditableImageObject
import com.example.paperpilot.editor.model.EditableTextBlock
import com.example.paperpilot.editor.model.EditorColorPalette
import com.example.paperpilot.editor.model.EditorTextAlignment
import com.example.paperpilot.editor.model.EditorToolMode
import com.example.paperpilot.editor.model.ImageOrigin
import com.example.paperpilot.editor.model.ImageResizeCorner
import com.example.paperpilot.editor.model.TextBlockOrigin
import com.example.paperpilot.editor.viewmodel.PdfEditorUiState
import com.example.paperpilot.engine.PdfEditorAndAnnotator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private const val CANVAS_TAG = "PdfEditorCanvas"

private val CanvasDarkBackdrop = Color(0xFF1A1B20)
private val FloatingBarDarkSurface = Color(0xFF141519)
private val FloatingBarBorder = Color(0xFF2B2E38)
private val WhiteButtonBg = Color(0xFFFFFFFF)
private val WhiteButtonFg = Color(0xFF16181D)
private val SegmentedDivider = Color(0xFFE2E8F0)
private val SegmentedActiveFill = Color(0xFFDCEBFF)
private val ActiveBlueBg = Color(0xFF1D8CF8)
private val SelectionHandleBlue = Color(0xFF1D8CF8)
private val InlineCursorCoral = Color(0xFFFF6B4A)

private enum class ActiveTextPopover {
    NONE,
    TEXT_COLOR,
    HIGHLIGHT_COLOR,
    BACKGROUND_COLOR,
    OPACITY,
    CHAR_SPACING,
    LINE_SPACING
}

/**
 * Interactive PDF document viewport supporting:
 * - Dark studio canvas framing centered white PDF page sheet with smooth zoom & scroll
 * - Selectable text blocks with blue selection border, corner resize & rotation handles,
 *   and 20-tool contextual white-button formatting bar
 * - Independently selectable image & signature objects with 4-corner resize, rotate, crop & replace
 * - Full annotation tools (Highlight, Underline, Strikethrough, Pen, Pencil, Eraser, Rectangle, Circle, Arrow, Line, Notes, Stamps)
 */
@Composable
fun PdfEditorCanvasWorkspace(
    state: PdfEditorUiState,
    onSelectAt: (Float, Float) -> Unit,
    onSelectText: (String) -> Unit,
    onSelectImage: (String) -> Unit,
    onAddTextAt: (Float, Float) -> Unit,
    onRequestEditSelectedText: () -> Unit,
    onUpdateTextStyle: (
        fontChoice: PdfEditorAndAnnotator.FontChoice?,
        fontSize: Float?,
        colorArgb: Int?,
        bold: Boolean?,
        italic: Boolean?,
        underline: Boolean?,
        alignment: EditorTextAlignment?
    ) -> Unit,
    onUpdateTextExtendedStyle: (
        strikethrough: Boolean?,
        highlightColorArgb: Int?,
        backgroundColorArgb: Int?,
        opacity: Float?,
        letterSpacingEm: Float?,
        lineSpacingMultiplier: Float?,
        rotationDeg: Float?
    ) -> Unit = { _, _, _, _, _, _, _ -> },
    onRecordUndoCheckpoint: () -> Unit,
    onMoveText: (String, Float, Float) -> Unit,
    onMoveTextDelta: ((String, Float, Float) -> Unit)? = null,
    onResizeText: (String, Float, Float) -> Unit,
    onResizeTextDelta: ((String, Float, Float) -> Unit)? = null,
    onRotateTextDelta: (String, Float) -> Unit = { _, _ -> },
    onRotateSelectedText: (Float) -> Unit = {},
    onCopySelectedObject: () -> Unit = {},
    onDuplicateSelectedObject: () -> Unit = {},
    onQuickAddText: () -> Unit = {},
    onDeleteSelectedText: () -> Unit,
    onMoveImage: (String, Float, Float) -> Unit,
    onMoveImageDelta: (String, Float, Float) -> Unit = { _, _, _ -> },
    onResizeImage: (String, Float, Float) -> Unit,
    onResizeImageCorner: (String, ImageResizeCorner, Float, Float) -> Unit = { _, _, _, _ -> },
    onRotateSelectedImage: () -> Unit,
    onRotateSelectedImageBy: (Float) -> Unit = { onRotateSelectedImage() },
    onRotateImageDelta: (String, Float) -> Unit = { _, _ -> },
    onToggleImageAspectLock: () -> Unit,
    onRequestReplaceSelectedImage: () -> Unit,
    onRequestCropSelectedImage: () -> Unit = {},
    onDeleteSelectedImage: () -> Unit,
    onCommitAnnotation: (AnnotationTool, Float, Float, Float, Float, String, List<Pair<Float, Float>>) -> Unit,
    onRequestNoteAnnotation: (AnnotationTool, Float, Float) -> Unit,
    onEraseAnnotationAt: (Float, Float) -> Unit = { _, _ -> },
    onDeleteSelectedAnnotation: () -> Unit,
    onPrevPage: () -> Unit,
    onNextPage: () -> Unit,
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    onResetZoom: () -> Unit,
    onSetZoom: (Float) -> Unit = {},
    onToggleDarkReading: () -> Unit,
    onStartInlineEditing: ((String) -> Unit)? = null,
    onInlineTextChange: ((String, String) -> Unit)? = null,
    onFinishInlineEditing: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    // Hide soft keyboard and clear focus cleanly whenever inline editing exits
    LaunchedEffect(state.inlineEditingTextId) {
        if (state.inlineEditingTextId == null) {
            runCatching {
                focusManager.clearFocus(force = false)
                keyboardController?.hide()
            }
        }
    }

    // Transient drag-to-draw annotation state
    var dragStartNorm by remember { mutableStateOf<Offset?>(null) }
    var dragCurrentNorm by remember { mutableStateOf<Offset?>(null) }
    val liveFreehandPoints = remember { mutableStateListOf<Pair<Float, Float>>() }

    val safePageW = state.pageWidthPt.takeIf { it.isFinite() && it > 1f } ?: 595f
    val safePageH = state.pageHeightPt.takeIf { it.isFinite() && it > 1f } ?: 842f
    val pageAspect = (safePageW / safePageH).coerceIn(0.45f, 1.85f)
    val hasTopFloatingBar = state.selectedTextBlock != null ||
        state.selectedImageObject != null ||
        state.selectedAnnotation != null

    val latestToolMode by rememberUpdatedState(state.toolMode)
    val latestOnSelectAt by rememberUpdatedState(onSelectAt)
    val latestOnAddTextAt by rememberUpdatedState(onAddTextAt)
    val latestOnRequestNoteAnnotation by rememberUpdatedState(onRequestNoteAnnotation)
    val latestOnCommitAnnotation by rememberUpdatedState(onCommitAnnotation)
    val latestOnEraseAnnotationAt by rememberUpdatedState(onEraseAnnotationAt)

    val latestZoomScale by rememberUpdatedState(state.zoomScale)
    val latestOnSetZoom by rememberUpdatedState(onSetZoom)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(CanvasDarkBackdrop)
    ) {
        val viewportWidthDp = maxWidth.value.takeIf { it.isFinite() && it > 0f } ?: 360f
        val isWideViewport = viewportWidthDp >= 720f
        val safeZoom = state.zoomScale.takeIf { it.isFinite() }?.coerceIn(0.6f, 2.8f) ?: 1.0f
        val baseWidthDp = ((viewportWidthDp - 28f).coerceIn(260f, 760f) * safeZoom).dp
        val sheetWidthPx = with(density) { baseWidthDp.toPx() }.takeIf { it.isFinite() && it > 1f } ?: 320f
        val sheetHeightPx = (sheetWidthPx / pageAspect).takeIf { it.isFinite() && it > 1f } ?: 450f

        if (state.pageError != null && (state.renderedPage == null || state.renderedPage.isRecycled)) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = cs.errorContainer,
                    modifier = Modifier.padding(24.dp)
                ) {
                    Text(
                        text = state.pageError,
                        color = cs.onErrorContainer,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(18.dp)
                    )
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    // Smooth two-finger pinch-to-zoom without interfering with single-finger taps, drags, or scroll
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            var pinchZoom = latestZoomScale.takeIf { it.isFinite() } ?: 1.0f
                            while (true) {
                                val event = awaitPointerEvent()
                                val pressedCount = event.changes.count { it.pressed }
                                if (pressedCount == 0) break
                                if (pressedCount >= 2) {
                                    val zoomDelta = event.calculateZoom()
                                    if (zoomDelta.isFinite() && kotlin.math.abs(zoomDelta - 1f) > 0.01f) {
                                        pinchZoom = (pinchZoom * zoomDelta).coerceIn(0.6f, 2.8f)
                                        latestOnSetZoom(pinchZoom)
                                        event.changes.forEach { it.consume() }
                                    }
                                }
                            }
                        }
                    }
                    .verticalScroll(rememberScrollState())
                    .horizontalScroll(rememberScrollState())
                    .padding(
                        start = 14.dp,
                        end = 14.dp,
                        top = if (hasTopFloatingBar) 54.dp else 14.dp,
                        bottom = if (hasTopFloatingBar) 136.dp else 92.dp
                    ),
                contentAlignment = Alignment.TopCenter
            ) {
                // Elevated Centered PDF Page Sheet
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    shadowElevation = 12.dp,
                    color = Color.White,
                    border = BorderStroke(1.dp, Color(0xFF334155)),
                    modifier = Modifier
                        .width(baseWidthDp)
                        .aspectRatio(pageAspect)
                        .testTag("pdf_editor_page_sheet")
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(state.currentPageIndex, sheetWidthPx, sheetHeightPx) {
                                detectTapGestures { offset ->
                                    val nx = (offset.x / sheetWidthPx).takeIf { it.isFinite() }?.coerceIn(0f, 1f)
                                    val ny = (offset.y / sheetHeightPx).takeIf { it.isFinite() }?.coerceIn(0f, 1f)
                                    if (nx == null || ny == null) {
                                        Log.w(CANVAS_TAG, "Ignored non-finite page tap offset=$offset sheet=${sheetWidthPx}x${sheetHeightPx}")
                                        return@detectTapGestures
                                    }
                                    Log.d(CANVAS_TAG, "Page sheet tap: tool=$latestToolMode, page=${state.currentPageIndex}, norm=($nx, $ny)")
                                    when (latestToolMode) {
                                        EditorToolMode.ADD_TEXT -> latestOnAddTextAt(nx, ny)
                                        EditorToolMode.STICKY_NOTE -> latestOnRequestNoteAnnotation(AnnotationTool.STICKY_NOTE, nx, ny)
                                        EditorToolMode.TEXT_COMMENT -> latestOnRequestNoteAnnotation(AnnotationTool.TEXT_BOX, nx, ny)
                                        EditorToolMode.ERASER -> latestOnEraseAnnotationAt(nx, ny)
                                        EditorToolMode.STAMP_APPROVED -> latestOnCommitAnnotation(
                                            AnnotationTool.STAMP_APPROVED, nx, ny, 0.28f, 0.06f, "APPROVED", emptyList()
                                        )
                                        EditorToolMode.STAMP_CONFIDENTIAL -> latestOnCommitAnnotation(
                                            AnnotationTool.STAMP_CONFIDENTIAL, nx, ny, 0.30f, 0.06f, "CONFIDENTIAL", emptyList()
                                        )
                                        EditorToolMode.HAND -> Unit
                                        else -> latestOnSelectAt(nx, ny)
                                    }
                                }
                            }
                            .pointerInput(state.toolMode, state.currentPageIndex, sheetWidthPx, sheetHeightPx) {
                                if (latestToolMode in setOf(
                                        EditorToolMode.PEN,
                                        EditorToolMode.PENCIL,
                                        EditorToolMode.ERASER,
                                        EditorToolMode.HIGHLIGHT,
                                        EditorToolMode.UNDERLINE,
                                        EditorToolMode.STRIKETHROUGH,
                                        EditorToolMode.RECTANGLE,
                                        EditorToolMode.CIRCLE,
                                        EditorToolMode.ARROW,
                                        EditorToolMode.LINE
                                    )
                                ) {
                                    detectDragGestures(
                                        onDragStart = { start ->
                                            val sx = (start.x / sheetWidthPx).takeIf { it.isFinite() }?.coerceIn(0.01f, 0.99f) ?: return@detectDragGestures
                                            val sy = (start.y / sheetHeightPx).takeIf { it.isFinite() }?.coerceIn(0.01f, 0.99f) ?: return@detectDragGestures
                                            if (latestToolMode == EditorToolMode.ERASER) {
                                                latestOnEraseAnnotationAt(sx, sy)
                                                return@detectDragGestures
                                            }
                                            val norm = Offset(sx, sy)
                                            dragStartNorm = norm
                                            dragCurrentNorm = norm
                                            liveFreehandPoints.clear()
                                            liveFreehandPoints.add(norm.x to norm.y)
                                        },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            val cx = (change.position.x / sheetWidthPx).takeIf { it.isFinite() }?.coerceIn(0.01f, 0.99f) ?: return@detectDragGestures
                                            val cy = (change.position.y / sheetHeightPx).takeIf { it.isFinite() }?.coerceIn(0.01f, 0.99f) ?: return@detectDragGestures
                                            if (latestToolMode == EditorToolMode.ERASER) {
                                                latestOnEraseAnnotationAt(cx, cy)
                                                return@detectDragGestures
                                            }
                                            val norm = Offset(cx, cy)
                                            dragCurrentNorm = norm
                                            if (latestToolMode == EditorToolMode.PEN || latestToolMode == EditorToolMode.PENCIL) {
                                                liveFreehandPoints.add(norm.x to norm.y)
                                            }
                                        },
                                        onDragEnd = {
                                            if (latestToolMode == EditorToolMode.ERASER) return@detectDragGestures
                                            val s = dragStartNorm
                                            val e = dragCurrentNorm
                                            if (s != null && e != null) {
                                                val minX = min(s.x, e.x)
                                                val minY = min(s.y, e.y)
                                                val w = max(0.04f, kotlin.math.abs(e.x - s.x))
                                                val h = max(0.022f, kotlin.math.abs(e.y - s.y))
                                                val annTool = when (latestToolMode) {
                                                    EditorToolMode.HIGHLIGHT -> AnnotationTool.HIGHLIGHT
                                                    EditorToolMode.UNDERLINE -> AnnotationTool.UNDERLINE
                                                    EditorToolMode.STRIKETHROUGH -> AnnotationTool.STRIKETHROUGH
                                                    EditorToolMode.PEN -> AnnotationTool.FREEHAND
                                                    EditorToolMode.PENCIL -> AnnotationTool.PENCIL
                                                    EditorToolMode.RECTANGLE -> AnnotationTool.RECTANGLE
                                                    EditorToolMode.CIRCLE -> AnnotationTool.CIRCLE
                                                    EditorToolMode.ARROW -> AnnotationTool.ARROW
                                                    EditorToolMode.LINE -> AnnotationTool.LINE
                                                    else -> AnnotationTool.HIGHLIGHT
                                                }
                                                val pts = when (annTool) {
                                                    AnnotationTool.FREEHAND, AnnotationTool.PENCIL -> liveFreehandPoints.toList()
                                                    AnnotationTool.ARROW, AnnotationTool.LINE -> listOf(s.x to s.y, e.x to e.y)
                                                    else -> emptyList()
                                                }
                                                latestOnCommitAnnotation(
                                                    annTool,
                                                    minX,
                                                    minY,
                                                    w,
                                                    h,
                                                    "",
                                                    pts
                                                )
                                            }
                                            dragStartNorm = null
                                            dragCurrentNorm = null
                                            liveFreehandPoints.clear()
                                        },
                                        onDragCancel = {
                                            dragStartNorm = null
                                            dragCurrentNorm = null
                                            liveFreehandPoints.clear()
                                        }
                                    )
                                }
                            }
                    ) {
                        // 1. Rendered base PDF page bitmap (guarded against recycled bitmap)
                        state.renderedPage?.takeUnless { it.isRecycled }?.let { bmp ->
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "PDF page ${state.currentPageIndex + 1}",
                                contentScale = ContentScale.FillBounds,
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        // 2. Mask original bounding boxes of deleted or modified native text/images cleanly
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            if (size.width <= 1f || size.height <= 1f || !size.width.isFinite() || !size.height.isFinite()) {
                                return@Canvas
                            }
                            val allTexts = state.textBlocksByPage[state.currentPageIndex].orEmpty()
                            allTexts.filter { it.origin != TextBlockOrigin.USER_ADDED && (it.isModified || it.isDeleted) }
                                .forEach { blk ->
                                    val ox = blk.origX.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: return@forEach
                                    val oy = blk.origY.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: return@forEach
                                    val ow = blk.origWidth.takeIf { it.isFinite() && it > 0f }?.coerceIn(0.01f, 1f) ?: return@forEach
                                    val oh = blk.origHeight.takeIf { it.isFinite() && it > 0f }?.coerceIn(0.01f, 1f) ?: return@forEach
                                    drawRect(
                                        color = Color.White,
                                        topLeft = Offset(ox * size.width - 2f, oy * size.height - 2f),
                                        size = Size(ow * size.width + 4f, oh * size.height + 4f)
                                    )
                                }

                            val allImgs = state.imagesByPage[state.currentPageIndex].orEmpty()
                            allImgs.filter { it.isModified || it.isDeleted }
                                .forEach { img ->
                                    if (img.xObjectName != null) {
                                        val ox = img.origX.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: return@forEach
                                        val oy = img.origY.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: return@forEach
                                        val ow = img.origWidth.takeIf { it.isFinite() && it > 0f }?.coerceIn(0.01f, 1f) ?: return@forEach
                                        val oh = img.origHeight.takeIf { it.isFinite() && it > 0f }?.coerceIn(0.01f, 1f) ?: return@forEach
                                        drawRect(
                                            color = Color.White,
                                            topLeft = Offset(ox * size.width, oy * size.height),
                                            size = Size(ow * size.width, oh * size.height)
                                        )
                                    }
                                }

                            // 3. Draw committed session annotations
                            state.currentPageAnnotations.forEach { ann ->
                                drawAnnotationOverlay(ann, isSelected = ann.id == state.selectedAnnotationId)
                            }

                            // 4. Draw live in-progress annotation gesture preview
                            val s = dragStartNorm
                            val e = dragCurrentNorm
                            if (s != null && e != null) {
                                val liveColor = Color(state.annotationColorArgb)
                                val strokePx = (state.annotationStrokeWidthPt * 1.4f).coerceIn(2f, 16f)
                                when (state.toolMode) {
                                    EditorToolMode.HIGHLIGHT -> drawRect(
                                        color = liveColor.copy(alpha = 0.38f),
                                        topLeft = Offset(min(s.x, e.x) * size.width, min(s.y, e.y) * size.height),
                                        size = Size(kotlin.math.abs(e.x - s.x) * size.width, max(16f, kotlin.math.abs(e.y - s.y) * size.height))
                                    )
                                    EditorToolMode.UNDERLINE, EditorToolMode.STRIKETHROUGH -> drawLine(
                                        color = liveColor,
                                        start = Offset(s.x * size.width, e.y * size.height),
                                        end = Offset(e.x * size.width, e.y * size.height),
                                        strokeWidth = strokePx
                                    )
                                    EditorToolMode.RECTANGLE -> drawRect(
                                        color = liveColor,
                                        topLeft = Offset(min(s.x, e.x) * size.width, min(s.y, e.y) * size.height),
                                        size = Size(kotlin.math.abs(e.x - s.x) * size.width, kotlin.math.abs(e.y - s.y) * size.height),
                                        style = Stroke(width = strokePx)
                                    )
                                    EditorToolMode.CIRCLE -> drawOval(
                                        color = liveColor,
                                        topLeft = Offset(min(s.x, e.x) * size.width, min(s.y, e.y) * size.height),
                                        size = Size(
                                            max(18f, kotlin.math.abs(e.x - s.x) * size.width),
                                            max(18f, kotlin.math.abs(e.y - s.y) * size.height)
                                        ),
                                        style = Stroke(width = strokePx)
                                    )
                                    EditorToolMode.LINE -> drawLine(
                                        color = liveColor,
                                        start = Offset(s.x * size.width, s.y * size.height),
                                        end = Offset(e.x * size.width, e.y * size.height),
                                        strokeWidth = strokePx,
                                        cap = StrokeCap.Round
                                    )
                                    EditorToolMode.ARROW -> drawArrowShape(
                                        start = Offset(s.x * size.width, s.y * size.height),
                                        end = Offset(e.x * size.width, e.y * size.height),
                                        color = liveColor,
                                        strokeWidth = strokePx
                                    )
                                    EditorToolMode.PEN, EditorToolMode.PENCIL -> if (liveFreehandPoints.size >= 2) {
                                        val isPencil = state.toolMode == EditorToolMode.PENCIL
                                        val path = Path().apply {
                                            liveFreehandPoints.forEachIndexed { idx, (px, py) ->
                                                if (idx == 0) moveTo(px * size.width, py * size.height)
                                                else lineTo(px * size.width, py * size.height)
                                            }
                                        }
                                        drawPath(
                                            path,
                                            color = if (isPencil) liveColor.copy(alpha = 0.72f) else liveColor,
                                            style = Stroke(
                                                width = if (isPencil) (strokePx * 0.65f).coerceAtLeast(1.5f) else strokePx,
                                                cap = StrokeCap.Round,
                                                join = StrokeJoin.Round
                                            )
                                        )
                                    }
                                    else -> Unit
                                }
                            }
                        }

                        // 5. Render interactive Text Block overlays (blue selection border, circular side handles, direct inline editing)
                        state.currentPageTextBlocks.forEach { blk ->
                            key(blk.id) {
                                val isPrimarySelected = blk.id == state.selectedTextId
                                val isMultiSelected = blk.id in state.selectedTextIds
                                val isSelected = isPrimarySelected || isMultiSelected
                                val isInlineEditing = blk.id == state.inlineEditingTextId && onInlineTextChange != null
                                val showOutline = isSelected || state.editAllActive || blk.isModified
                                if (showOutline) {
                                    InteractiveTextBlockBox(
                                        block = blk,
                                        isSelected = isSelected,
                                        showHandles = isPrimarySelected,
                                        isInlineEditing = isInlineEditing,
                                        sheetWidthPx = sheetWidthPx,
                                        sheetHeightPx = sheetHeightPx,
                                        pageHeightPt = state.pageHeightPt,
                                        onTap = {
                                            if (isPrimarySelected) {
                                                if (onStartInlineEditing != null && !isInlineEditing) {
                                                    Log.d(CANVAS_TAG, "Selected text block tapped -> entering inline edit: id=${blk.id}")
                                                    onStartInlineEditing(blk.id)
                                                } else {
                                                    Log.d(CANVAS_TAG, "Selected text block tapped again -> requesting edit dialog: id=${blk.id}")
                                                    onRequestEditSelectedText()
                                                }
                                            } else {
                                                if (onStartInlineEditing != null) {
                                                    Log.d(CANVAS_TAG, "Unselected text block tapped -> selecting & inline editing: id=${blk.id}")
                                                    onStartInlineEditing(blk.id)
                                                } else {
                                                    Log.d(CANVAS_TAG, "Unselected text block tapped -> selecting: id=${blk.id}")
                                                    onSelectText(blk.id)
                                                }
                                            }
                                        },
                                        onInlineTextChange = { updatedText ->
                                            onInlineTextChange?.invoke(blk.id, updatedText)
                                        },
                                        onFinishInlineEditing = onFinishInlineEditing,
                                        onDragStart = { onRecordUndoCheckpoint() },
                                        onDragMove = { dxPx, dyPx ->
                                            val dxNorm = dxPx / sheetWidthPx
                                            val dyNorm = dyPx / sheetHeightPx
                                            if (dxNorm.isFinite() && dyNorm.isFinite()) {
                                                if (onMoveTextDelta != null) {
                                                    onMoveTextDelta(blk.id, dxNorm, dyNorm)
                                                } else {
                                                    onMoveText(blk.id, blk.x + dxNorm, blk.y + dyNorm)
                                                }
                                            }
                                        },
                                        onResizeDrag = { dwPx, dhPx ->
                                            val dwNorm = dwPx / sheetWidthPx
                                            val dhNorm = dhPx / sheetHeightPx
                                            if (dwNorm.isFinite() && dhNorm.isFinite()) {
                                                if (onResizeTextDelta != null) {
                                                    onResizeTextDelta(blk.id, dwNorm, dhNorm)
                                                } else {
                                                    onResizeText(blk.id, blk.width + dwNorm, blk.height + dhNorm)
                                                }
                                            }
                                        },
                                        onLeftEdgeResizeDrag = { dxPx ->
                                            val dxNorm = dxPx / sheetWidthPx
                                            if (dxNorm.isFinite()) {
                                                val newW = (blk.width - dxNorm).coerceIn(0.10f, 0.96f)
                                                val appliedDx = blk.width - newW
                                                if (onMoveTextDelta != null && onResizeTextDelta != null) {
                                                    onMoveTextDelta(blk.id, appliedDx, 0f)
                                                    onResizeTextDelta(blk.id, -appliedDx, 0f)
                                                } else {
                                                    onMoveText(blk.id, blk.x + appliedDx, blk.y)
                                                    onResizeText(blk.id, newW, blk.height)
                                                }
                                            }
                                        },
                                        onRotateDrag = { deltaDeg ->
                                            if (deltaDeg.isFinite()) {
                                                onRotateTextDelta(blk.id, deltaDeg)
                                            }
                                        }
                                    )
                                }
                            }
                        }

                        // 6. Render independently selectable Image & Signature overlays (4-corner resize + rotate handle)
                        state.currentPageImages.forEach { img ->
                            key(img.id) {
                                val isSelected = img.id == state.selectedImageId
                                val showOverlay = isSelected || state.editAllActive || img.isModified
                                if (showOverlay) {
                                    InteractiveImageObjectBox(
                                        image = img,
                                        isSelected = isSelected,
                                        sheetWidthPx = sheetWidthPx,
                                        sheetHeightPx = sheetHeightPx,
                                        onSelect = { onSelectImage(img.id) },
                                        onDragStart = { onRecordUndoCheckpoint() },
                                        onDragMove = { dxPx, dyPx ->
                                            val dxNorm = dxPx / sheetWidthPx
                                            val dyNorm = dyPx / sheetHeightPx
                                            if (dxNorm.isFinite() && dyNorm.isFinite()) {
                                                onMoveImageDelta(img.id, dxNorm, dyNorm)
                                            }
                                        },
                                        onCornerResizeDrag = { corner, dxPx, dyPx ->
                                            val dxNorm = dxPx / sheetWidthPx
                                            val dyNorm = dyPx / sheetHeightPx
                                            if (dxNorm.isFinite() && dyNorm.isFinite()) {
                                                onResizeImageCorner(img.id, corner, dxNorm, dyNorm)
                                            }
                                        },
                                        onRotateDrag = { deltaDeg ->
                                            if (deltaDeg.isFinite()) {
                                                onRotateImageDelta(img.id, deltaDeg)
                                            }
                                        }
                                    )
                                }
                            }
                        }

                        if (state.isLoadingPage) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.White.copy(alpha = 0.5f)),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator()
                            }
                        }
                    }
                }
            }

            // Bottom-Docked Contextual White-Pill Formatting Bar (sits flush above the keyboard via imePadding)
            AnimatedVisibility(
                visible = hasTopFloatingBar,
                enter = slideInVertically(initialOffsetY = { it / 2 }) + fadeIn(),
                exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .imePadding()
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    state.selectedTextBlock?.let { selText ->
                        FloatingTextFormattingBar(
                            block = selText,
                            isWideViewport = isWideViewport,
                            onEditText = onRequestEditSelectedText,
                            onAddText = onQuickAddText,
                            onFontChange = { onUpdateTextStyle(it, null, null, null, null, null, null) },
                            onFontSizeSet = { sz -> onUpdateTextStyle(null, sz, null, null, null, null, null) },
                            onSizeDelta = { delta -> onUpdateTextStyle(null, selText.fontSize + delta, null, null, null, null, null) },
                            onToggleBold = { onUpdateTextStyle(null, null, null, !selText.bold, null, null, null) },
                            onToggleItalic = { onUpdateTextStyle(null, null, null, null, !selText.italic, null, null) },
                            onToggleUnderline = { onUpdateTextStyle(null, null, null, null, null, !selText.underline, null) },
                            onToggleStrikethrough = { onUpdateTextExtendedStyle(!selText.strikethrough, null, null, null, null, null, null) },
                            onColorChange = { onUpdateTextStyle(null, null, it, null, null, null, null) },
                            onHighlightChange = { onUpdateTextExtendedStyle(null, it, null, null, null, null, null) },
                            onBackgroundChange = { onUpdateTextExtendedStyle(null, null, it, null, null, null, null) },
                            onAlignmentSet = { align -> onUpdateTextStyle(null, null, null, null, null, null, align) },
                            onOpacityChange = { op -> onUpdateTextExtendedStyle(null, null, null, op, null, null, null) },
                            onLetterSpacingChange = { ls -> onUpdateTextExtendedStyle(null, null, null, null, ls, null, null) },
                            onLineSpacingChange = { lh -> onUpdateTextExtendedStyle(null, null, null, null, null, lh, null) },
                            onRotate15 = { onRotateSelectedText(15f) },
                            onCopy = onCopySelectedObject,
                            onDuplicate = onDuplicateSelectedObject,
                            onDelete = onDeleteSelectedText
                        )
                    }

                    state.selectedImageObject?.let { selImg ->
                        Box(modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
                            FloatingImageActionBar(
                                image = selImg,
                                onReplace = onRequestReplaceSelectedImage,
                                onCrop = onRequestCropSelectedImage,
                                onRotateLeft15 = { onRotateSelectedImageBy(-15f) },
                                onRotateRight15 = { onRotateSelectedImageBy(15f) },
                                onRotate90 = onRotateSelectedImage,
                                onDuplicate = onDuplicateSelectedObject,
                                onToggleLock = onToggleImageAspectLock,
                                onDelete = onDeleteSelectedImage
                            )
                        }
                    }

                    state.selectedAnnotation?.let { selAnn ->
                        Box(modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
                            Surface(
                                shape = RoundedCornerShape(24.dp),
                                color = FloatingBarDarkSurface,
                                shadowElevation = 10.dp,
                                border = BorderStroke(1.dp, FloatingBarBorder)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = "${selAnn.tool.label} selected",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Color.White,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Surface(
                                        shape = CircleShape,
                                        color = WhiteButtonBg,
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .clickable(onClick = onDeleteSelectedAnnotation)
                                            .testTag("delete_selected_annotation")
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                Icons.Filled.DeleteOutline,
                                                contentDescription = "Delete annotation",
                                                tint = Color(0xFFDC2626),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Page Navigation & Zoom Capsule — moves cleanly to top-center when bottom contextual toolbar is active
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = FloatingBarDarkSurface.copy(alpha = 0.94f),
            shadowElevation = 8.dp,
            border = BorderStroke(1.dp, FloatingBarBorder),
            modifier = Modifier
                .align(if (hasTopFloatingBar) Alignment.TopCenter else Alignment.BottomCenter)
                .padding(
                    top = if (hasTopFloatingBar) 8.dp else 0.dp,
                    bottom = if (hasTopFloatingBar) 0.dp else 12.dp,
                    start = 12.dp,
                    end = 12.dp
                )
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                IconButton(
                    onClick = onPrevPage,
                    enabled = state.currentPageIndex > 0,
                    modifier = Modifier.size(36.dp).testTag("editor_prev_page")
                ) {
                    Icon(
                        Icons.Filled.ChevronLeft,
                        contentDescription = "Previous page",
                        tint = if (state.currentPageIndex > 0) Color.White else Color(0xFF64748B)
                    )
                }
                Text(
                    text = "${state.currentPageIndex + 1} / ${state.totalPages.coerceAtLeast(1)}",
                    style = MaterialTheme.typography.labelLarge,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                IconButton(
                    onClick = onNextPage,
                    enabled = state.currentPageIndex + 1 < state.totalPages,
                    modifier = Modifier.size(36.dp).testTag("editor_next_page")
                ) {
                    Icon(
                        Icons.Filled.ChevronRight,
                        contentDescription = "Next page",
                        tint = if (state.currentPageIndex + 1 < state.totalPages) Color.White else Color(0xFF64748B)
                    )
                }

                Spacer(Modifier.width(4.dp))
                Box(Modifier.width(1.dp).height(18.dp).background(FloatingBarBorder))
                Spacer(Modifier.width(4.dp))

                IconButton(
                    onClick = onZoomOut,
                    modifier = Modifier.size(36.dp).testTag("editor_zoom_out")
                ) {
                    Icon(Icons.Filled.ZoomOut, contentDescription = "Zoom out", tint = Color.White)
                }
                Text(
                    text = "${(safeZoom * 100f).roundToInt()}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onResetZoom)
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .testTag("editor_zoom_reset")
                )
                IconButton(
                    onClick = onZoomIn,
                    modifier = Modifier.size(36.dp).testTag("editor_zoom_in")
                ) {
                    Icon(Icons.Filled.ZoomIn, contentDescription = "Zoom in", tint = Color.White)
                }

                IconButton(
                    onClick = onToggleDarkReading,
                    modifier = Modifier.size(36.dp).testTag("editor_dark_reading_toggle")
                ) {
                    Icon(
                        Icons.Filled.DarkMode,
                        contentDescription = "Toggle dark reading canvas",
                        tint = if (state.darkReadingMode) Color(0xFF60A5FA) else Color(0xFF94A3B8)
                    )
                }
            }
        }
    }
}

@Composable
private fun InteractiveTextBlockBox(
    block: EditableTextBlock,
    isSelected: Boolean,
    showHandles: Boolean,
    isInlineEditing: Boolean,
    sheetWidthPx: Float,
    sheetHeightPx: Float,
    pageHeightPt: Float,
    onTap: () -> Unit,
    onInlineTextChange: (String) -> Unit,
    onFinishInlineEditing: () -> Unit,
    onDragStart: () -> Unit,
    onDragMove: (Float, Float) -> Unit,
    onResizeDrag: (Float, Float) -> Unit,
    onLeftEdgeResizeDrag: (Float) -> Unit,
    onRotateDrag: (Float) -> Unit
) {
    val density = LocalDensity.current
    val safeX = block.x.takeIf { it.isFinite() }?.coerceIn(0f, 0.99f) ?: 0.05f
    val safeY = block.y.takeIf { it.isFinite() }?.coerceIn(0f, 0.99f) ?: 0.05f
    val safeW = block.width.takeIf { it.isFinite() }?.coerceIn(0.05f, 1f) ?: 0.25f
    val safeH = block.height.takeIf { it.isFinite() }?.coerceIn(0.02f, 1f) ?: 0.04f
    val safeFontSize = block.fontSize.takeIf { it.isFinite() }?.coerceIn(7f, 72f) ?: 12f
    val safePageH = pageHeightPt.takeIf { it.isFinite() && it > 1f }?.coerceAtLeast(400f) ?: 842f
    val safeOpacity = block.opacity.takeIf { it.isFinite() }?.coerceIn(0.15f, 1f) ?: 1f
    val safeLetterSpacingEm = block.letterSpacingEm.takeIf { it.isFinite() }?.coerceIn(-0.08f, 0.5f) ?: 0f
    val safeLineSpacing = block.lineSpacingMultiplier.takeIf { it.isFinite() }?.coerceIn(0.9f, 2.5f) ?: 1.28f
    val safeRot = block.rotationDeg.takeIf { it.isFinite() } ?: 0f

    val safeSheetW = sheetWidthPx.takeIf { it.isFinite() && it > 1f } ?: 320f
    val safeSheetH = sheetHeightPx.takeIf { it.isFinite() && it > 1f } ?: 450f
    val xPx = (safeX * safeSheetW).roundToInt()
    val yPx = (safeY * safeSheetH).roundToInt()
    val widthDp = with(density) { (safeW * safeSheetW).coerceAtLeast(36f).toDp() }
    val heightDp = with(density) { (safeH * safeSheetH).coerceAtLeast(24f).toDp() }
    val selectionBlue = SelectionHandleBlue
    val ocrTeal = Color(0xFF0D9488)
    val borderColor = when {
        isSelected -> selectionBlue
        block.origin == TextBlockOrigin.OCR_DETECTED -> ocrTeal.copy(alpha = 0.65f)
        else -> selectionBlue.copy(alpha = 0.55f)
    }

    val rawScaledSp = (safeFontSize / safePageH) * safeSheetH / density.density.coerceAtLeast(0.5f)
    val scaledSp = (rawScaledSp.takeIf { it.isFinite() } ?: 12f).coerceIn(8f, 36f).sp

    val latestIsSelected by rememberUpdatedState(isSelected)
    val latestIsInlineEditing by rememberUpdatedState(isInlineEditing)
    val latestTap by rememberUpdatedState(onTap)
    val latestDragStart by rememberUpdatedState(onDragStart)
    val latestDragMove by rememberUpdatedState(onDragMove)
    val latestResizeDrag by rememberUpdatedState(onResizeDrag)
    val latestLeftEdgeResizeDrag by rememberUpdatedState(onLeftEdgeResizeDrag)
    val latestRotateDrag by rememberUpdatedState(onRotateDrag)

    val textColor = Color(block.colorArgb)
    val isLightText = textColor.luminance() > 0.72f
    val adaptiveBackdrop = if (isLightText) {
        Color(0xFF1E293B).copy(alpha = 0.88f)
    } else {
        Color.White.copy(alpha = 0.96f)
    }
    val boxBgColor = when {
        block.backgroundColorArgb != 0 -> Color(block.backgroundColorArgb).copy(alpha = safeOpacity)
        isInlineEditing -> adaptiveBackdrop
        block.isModified || block.origin == TextBlockOrigin.USER_ADDED -> adaptiveBackdrop
        isSelected -> selectionBlue.copy(alpha = 0.08f)
        else -> Color.Transparent
    }
    // Capture exact tap location inside the text block so inline cursor opens where the user tapped
    var pendingTapCursorOffset by remember(block.id) { mutableStateOf<Int?>(null) }

    val decorations = buildList {
        if (block.underline) add(TextDecoration.Underline)
        if (block.strikethrough) add(TextDecoration.LineThrough)
    }
    val combinedDecoration = when (decorations.size) {
        0 -> TextDecoration.None
        1 -> decorations.first()
        else -> TextDecoration.combine(decorations)
    }
    val resolvedFontFamily = when (block.fontChoice) {
        PdfEditorAndAnnotator.FontChoice.TIMES -> FontFamily.Serif
        PdfEditorAndAnnotator.FontChoice.COURIER -> FontFamily.Monospace
        PdfEditorAndAnnotator.FontChoice.HELVETICA -> FontFamily.SansSerif
    }
    val resolvedTextAlign = when (block.alignment) {
        EditorTextAlignment.LEFT -> TextAlign.Start
        EditorTextAlignment.CENTER -> TextAlign.Center
        EditorTextAlignment.RIGHT -> TextAlign.End
        EditorTextAlignment.JUSTIFY -> TextAlign.Justify
    }

    // Dashed subtle blue outline when unselected (matching screenshot), crisp solid blue border when selected
    val borderModifier = if (isSelected) {
        Modifier.border(width = 1.6.dp, color = borderColor, shape = RoundedCornerShape(3.dp))
    } else {
        Modifier.drawBehind {
            val strokePx = 1.2.dp.toPx()
            drawRoundRect(
                color = borderColor,
                cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
                style = Stroke(
                    width = strokePx,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f), 0f)
                )
            )
        }
    }

    Box(
        modifier = Modifier
            .offset { IntOffset(xPx, yPx) }
            .width(widthDp)
            .heightIn(min = heightDp)
            .rotate(safeRot)
            .then(borderModifier)
            .background(boxBgColor)
            // Single pointerInput keyed ONLY on block.id so toggling isSelected/inlineEditing never cancels active gestures.
            .pointerInput(block.id) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    if (latestIsInlineEditing) return@awaitEachGesture
                    val pointerId = down.id
                    var totalDrag = Offset.Zero
                    var dragging = false
                    val touchSlop = viewConfiguration.touchSlop

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                        if (!change.pressed) {
                            if (!dragging && !change.isConsumed) {
                                change.consume()
                                val boxW = size.width.toFloat().coerceAtLeast(1f)
                                val boxH = size.height.toFloat().coerceAtLeast(1f)
                                val xRatio = (change.position.x / boxW).takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 1f
                                val yRatio = (change.position.y / boxH).takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
                                pendingTapCursorOffset = estimateCursorIndexFromTap(block.text, xRatio, yRatio)
                                Log.d(CANVAS_TAG, "InteractiveTextBlockBox tap committed: id=${block.id}, wasSelected=$latestIsSelected, cursor=$pendingTapCursorOffset")
                                latestTap()
                            }
                            break
                        }
                        if (change.isConsumed) break
                        val delta = change.position - change.previousPosition
                        if (delta.x.isFinite() && delta.y.isFinite()) {
                            totalDrag += delta
                            if (!dragging && latestIsSelected && totalDrag.getDistance() > touchSlop) {
                                dragging = true
                                Log.d(CANVAS_TAG, "InteractiveTextBlockBox drag started: id=${block.id}")
                                latestDragStart()
                            }
                            if (dragging) {
                                change.consume()
                                if (delta != Offset.Zero) {
                                    latestDragMove(delta.x, delta.y)
                                }
                            }
                        }
                    }
                }
            }
            .testTag("editable_text_block_${block.id}")
    ) {
        if (isInlineEditing) {
            val focusRequester = remember(block.id) { FocusRequester() }
            val keyboardController = LocalSoftwareKeyboardController.current
            val initialCursor = (pendingTapCursorOffset ?: block.text.length).coerceIn(0, block.text.length)
            var fieldValue by remember(block.id) {
                mutableStateOf(
                    TextFieldValue(
                        text = block.text,
                        selection = TextRange(initialCursor)
                    )
                )
            }
            LaunchedEffect(block.text) {
                if (fieldValue.text != block.text) {
                    val clampedCursor = fieldValue.selection.end.coerceIn(0, block.text.length)
                    fieldValue = TextFieldValue(
                        text = block.text,
                        selection = TextRange(clampedCursor)
                    )
                }
            }
            LaunchedEffect(isInlineEditing, block.id) {
                runCatching {
                    focusRequester.requestFocus()
                    keyboardController?.show()
                }
            }

            val inlineTextStyle = TextStyle(
                color = Color(block.colorArgb),
                fontSize = scaledSp,
                fontFamily = resolvedFontFamily,
                fontWeight = if (block.bold) FontWeight.Bold else FontWeight.Normal,
                fontStyle = if (block.italic) FontStyle.Italic else FontStyle.Normal,
                textDecoration = combinedDecoration,
                textAlign = resolvedTextAlign,
                letterSpacing = (safeLetterSpacingEm * scaledSp.value).sp,
                lineHeight = scaledSp * safeLineSpacing,
                background = if (block.highlightColorArgb != 0) {
                    Color(block.highlightColorArgb).copy(alpha = 0.45f)
                } else {
                    Color.Unspecified
                }
            )

            BasicTextField(
                value = fieldValue,
                onValueChange = { updated ->
                    fieldValue = updated
                    onInlineTextChange(updated.text)
                },
                textStyle = inlineTextStyle,
                cursorBrush = SolidColor(InlineCursorCoral),
                singleLine = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = heightDp)
                    .alpha(safeOpacity)
                    .padding(horizontal = 3.dp, vertical = 2.dp)
                    .focusRequester(focusRequester)
                    .onPreviewKeyEvent { keyEvent ->
                        if (keyEvent.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when {
                            (keyEvent.key == Key.Enter || keyEvent.key == Key.NumPadEnter) && !keyEvent.isShiftPressed -> {
                                onFinishInlineEditing()
                                true
                            }
                            keyEvent.key == Key.Escape -> {
                                onFinishInlineEditing()
                                true
                            }
                            else -> false
                        }
                    }
                    .testTag("inline_text_editor_${block.id}")
            )
        } else if (block.isModified || block.origin == TextBlockOrigin.USER_ADDED || block.origin == TextBlockOrigin.OCR_DETECTED) {
            val annotatedText = buildAnnotatedString {
                if (block.highlightColorArgb != 0) {
                    withStyle(SpanStyle(background = Color(block.highlightColorArgb).copy(alpha = 0.48f))) {
                        append(block.text)
                    }
                } else {
                    append(block.text)
                }
            }
            Text(
                text = annotatedText,
                color = Color(block.colorArgb),
                fontSize = scaledSp,
                fontFamily = resolvedFontFamily,
                fontWeight = if (block.bold) FontWeight.Bold else FontWeight.Normal,
                fontStyle = if (block.italic) FontStyle.Italic else FontStyle.Normal,
                textDecoration = combinedDecoration,
                textAlign = resolvedTextAlign,
                letterSpacing = (safeLetterSpacingEm * scaledSp.value).sp,
                lineHeight = scaledSp * safeLineSpacing,
                overflow = TextOverflow.Clip,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = heightDp)
                    .alpha(safeOpacity)
                    .padding(horizontal = 3.dp, vertical = 2.dp)
            )
        }

        // Blue selection handles, move/origin chip, inline Done chip & rotate handle when selected
        if (showHandles) {
            // Top-Left origin + drag-to-move chip (works even during inline editing!)
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = if (block.origin == TextBlockOrigin.OCR_DETECTED) ocrTeal else selectionBlue,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(y = (-20).dp)
                    .pointerInput(block.id) {
                        detectDragGestures(
                            onDragStart = { latestDragStart() },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                latestDragMove(dragAmount.x, dragAmount.y)
                            }
                        )
                    }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Icon(
                        Icons.Filled.OpenWith,
                        contentDescription = "Drag to move text",
                        tint = Color.White,
                        modifier = Modifier.size(10.dp)
                    )
                    Text(
                        text = if (safeRot.roundToInt() != 0) "${block.origin.badge} ${safeRot.roundToInt()}°" else block.origin.badge,
                        color = Color.White,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (block.hyperlinkUrl.isNotBlank()) {
                        Icon(
                            Icons.Filled.Link,
                            contentDescription = "Has hyperlink",
                            tint = Color.White,
                            modifier = Modifier.size(10.dp)
                        )
                    }
                }
            }

            // Compact inline Done button at Top-Right while typing directly on PDF
            if (isInlineEditing) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = selectionBlue,
                    shadowElevation = 4.dp,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(y = (-22).dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onFinishInlineEditing)
                        .testTag("inline_text_done_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            Icons.Filled.Check,
                            contentDescription = "Finish editing text",
                            tint = Color.White,
                            modifier = Modifier.size(11.dp)
                        )
                        Text(
                            text = "Done",
                            color = Color.White,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Prominent solid blue Left-Center & Right-Center circular side handles (matching screenshot)
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .offset(x = (-7).dp)
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(selectionBlue)
                    .pointerInput(block.id) {
                        detectDragGestures(
                            onDragStart = { latestDragStart() },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                latestLeftEdgeResizeDrag(dragAmount.x)
                            }
                        )
                    }
                    .testTag("resize_text_left_handle_${block.id}")
            )
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .offset(x = 7.dp)
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(selectionBlue)
                    .pointerInput(block.id) {
                        detectDragGestures(
                            onDragStart = { latestDragStart() },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                latestResizeDrag(dragAmount.x, 0f)
                            }
                        )
                    }
                    .testTag("resize_text_right_handle_${block.id}")
            )

            // Draggable Bottom-Right corner resize handle
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(6.dp, 6.dp)
                    .size(15.dp)
                    .clip(CircleShape)
                    .background(selectionBlue)
                    .border(2.dp, Color.White, CircleShape)
                    .pointerInput(block.id) {
                        detectDragGestures(
                            onDragStart = { latestDragStart() },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                latestResizeDrag(dragAmount.x, dragAmount.y)
                            }
                        )
                    }
                    .testTag("resize_text_handle_${block.id}")
            )

            // Interactive bottom-center drag handle for text rotation
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .offset(y = 22.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(selectionBlue)
                    .border(2.dp, Color.White, CircleShape)
                    .pointerInput(block.id) {
                        detectDragGestures(
                            onDragStart = { latestDragStart() },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                latestRotateDrag(dragAmount.x * 0.55f)
                            }
                        )
                    }
                    .testTag("rotate_text_handle_${block.id}"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.RotateRight,
                    contentDescription = "Drag to rotate text",
                    tint = Color.White,
                    modifier = Modifier.size(12.dp)
                )
            }
        }
    }
}

@Composable
private fun InteractiveImageObjectBox(
    image: EditableImageObject,
    isSelected: Boolean,
    sheetWidthPx: Float,
    sheetHeightPx: Float,
    onSelect: () -> Unit,
    onDragStart: () -> Unit,
    onDragMove: (Float, Float) -> Unit,
    onCornerResizeDrag: (ImageResizeCorner, Float, Float) -> Unit,
    onRotateDrag: (Float) -> Unit
) {
    val density = LocalDensity.current
    val safeX = image.x.takeIf { it.isFinite() }?.coerceIn(0f, 0.99f) ?: 0.1f
    val safeY = image.y.takeIf { it.isFinite() }?.coerceIn(0f, 0.99f) ?: 0.1f
    val safeW = image.width.takeIf { it.isFinite() }?.coerceIn(0.03f, 1f) ?: 0.25f
    val safeH = image.height.takeIf { it.isFinite() }?.coerceIn(0.03f, 1f) ?: 0.2f
    val safeSheetW = sheetWidthPx.takeIf { it.isFinite() && it > 1f } ?: 320f
    val safeSheetH = sheetHeightPx.takeIf { it.isFinite() && it > 1f } ?: 450f
    val xPx = (safeX * safeSheetW).roundToInt()
    val yPx = (safeY * safeSheetH).roundToInt()
    val widthDp = with(density) { (safeW * safeSheetW).coerceAtLeast(36f).toDp() }
    val heightDp = with(density) { (safeH * safeSheetH).coerceAtLeast(24f).toDp() }
    val imageAccent = if (image.origin == ImageOrigin.SIGNATURE) {
        Color(0xFF2563EB)
    } else {
        Color(0xFFE11D48)
    }

    val latestIsSelected by rememberUpdatedState(isSelected)
    val latestSelect by rememberUpdatedState(onSelect)
    val latestDragStart by rememberUpdatedState(onDragStart)
    val latestDragMove by rememberUpdatedState(onDragMove)
    val latestCornerResize by rememberUpdatedState(onCornerResizeDrag)
    val latestRotateDrag by rememberUpdatedState(onRotateDrag)

    val shouldShowLivePreview = image.isModified || image.xObjectName == null
    val previewBitmap by produceState<Bitmap?>(
        initialValue = null,
        key1 = image.replacementImagePath,
        key2 = shouldShowLivePreview
    ) {
        val path = image.replacementImagePath
        value = if (!shouldShowLivePreview || path.isNullOrBlank()) {
            null
        } else {
            withContext(Dispatchers.IO) {
                decodePreviewBitmapSafely(path, maxDimensionPx = 1024)
            }
        }
    }

    Box(
        modifier = Modifier
            .offset { IntOffset(xPx, yPx) }
            .width(widthDp)
            .height(heightDp)
            .border(
                width = if (isSelected) 2.dp else if (image.origin == ImageOrigin.SIGNATURE) 0.dp else 1.2.dp,
                color = if (isSelected) imageAccent else if (image.origin == ImageOrigin.SIGNATURE) Color.Transparent else imageAccent.copy(alpha = 0.45f),
                shape = RoundedCornerShape(3.dp)
            )
            .pointerInput(image.id) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val pointerId = down.id
                    var totalDrag = Offset.Zero
                    var dragging = false
                    val touchSlop = viewConfiguration.touchSlop

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                        if (!change.pressed) {
                            if (!dragging && !change.isConsumed) {
                                change.consume()
                                latestSelect()
                            }
                            break
                        }
                        if (change.isConsumed) break
                        val delta = change.position - change.previousPosition
                        if (delta.x.isFinite() && delta.y.isFinite()) {
                            totalDrag += delta
                            if (!dragging && latestIsSelected && totalDrag.getDistance() > touchSlop) {
                                dragging = true
                                latestDragStart()
                            }
                            if (dragging) {
                                change.consume()
                                if (delta != Offset.Zero) {
                                    latestDragMove(delta.x, delta.y)
                                }
                            }
                        }
                    }
                }
            }
            .testTag("editable_image_box_${image.id}")
    ) {
        val livePreview = previewBitmap?.takeUnless { it.isRecycled }
        val safeRot = image.rotationDeg.takeIf { it.isFinite() } ?: 0f
        if (shouldShowLivePreview && livePreview != null) {
            Image(
                bitmap = livePreview.asImageBitmap(),
                contentDescription = image.origin.badge,
                contentScale = if (image.lockAspectRatio || image.origin == ImageOrigin.SIGNATURE) {
                    ContentScale.Fit
                } else {
                    ContentScale.FillBounds
                },
                modifier = Modifier
                    .fillMaxSize()
                    .rotate(safeRot)
            )
        }

        if (isSelected) {
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = imageAccent,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(y = (-18).dp)
            ) {
                Text(
                    text = "${image.origin.badge} ${safeRot.roundToInt()}°",
                    color = Color.White,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                )
            }

            CornerResizeHandle(
                accent = imageAccent,
                tag = "resize_image_handle_${image.id}_top_start",
                modifier = Modifier.align(Alignment.TopStart).offset((-9).dp, (-9).dp),
                onDragStart = { latestDragStart() },
                onDrag = { dx, dy -> latestCornerResize(ImageResizeCorner.TOP_START, dx, dy) }
            )
            CornerResizeHandle(
                accent = imageAccent,
                tag = "resize_image_handle_${image.id}_top_end",
                modifier = Modifier.align(Alignment.TopEnd).offset(9.dp, (-9).dp),
                onDragStart = { latestDragStart() },
                onDrag = { dx, dy -> latestCornerResize(ImageResizeCorner.TOP_END, dx, dy) }
            )
            CornerResizeHandle(
                accent = imageAccent,
                tag = "resize_image_handle_${image.id}_bottom_start",
                modifier = Modifier.align(Alignment.BottomStart).offset((-9).dp, 9.dp),
                onDragStart = { latestDragStart() },
                onDrag = { dx, dy -> latestCornerResize(ImageResizeCorner.BOTTOM_START, dx, dy) }
            )
            CornerResizeHandle(
                accent = imageAccent,
                tag = "resize_image_handle_${image.id}",
                modifier = Modifier.align(Alignment.BottomEnd).offset(9.dp, 9.dp),
                onDragStart = { latestDragStart() },
                onDrag = { dx, dy -> latestCornerResize(ImageResizeCorner.BOTTOM_END, dx, dy) }
            )

            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .offset(y = 26.dp)
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(imageAccent)
                    .border(2.dp, Color.White, CircleShape)
                    .pointerInput(image.id) {
                        detectDragGestures(
                            onDragStart = { latestDragStart() },
                            onDrag = { change, dragAmount ->
                                change.consume()
                                latestRotateDrag(dragAmount.x * 0.55f)
                            }
                        )
                    }
                    .testTag("rotate_image_handle_${image.id}"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.RotateRight,
                    contentDescription = "Drag to rotate",
                    tint = Color.White,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
private fun CornerResizeHandle(
    accent: Color,
    tag: String,
    modifier: Modifier,
    onDragStart: () -> Unit,
    onDrag: (Float, Float) -> Unit
) {
    val latestStart by rememberUpdatedState(onDragStart)
    val latestDrag by rememberUpdatedState(onDrag)
    Box(
        modifier = modifier
            .size(20.dp)
            .clip(CircleShape)
            .background(accent)
            .border(2.dp, Color.White, CircleShape)
            .pointerInput(tag) {
                detectDragGestures(
                    onDragStart = { latestStart() },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        latestDrag(dragAmount.x, dragAmount.y)
                    }
                )
            }
            .testTag(tag)
    )
}

@Composable
private fun SelectionHandleDot(modifier: Modifier, color: Color, sizeDp: Int = 9) {
    Box(
        modifier = modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(Color.White)
            .border(1.8.dp, color, CircleShape)
    )
}

/**
 * Contextual 20-Tool PDF Text Editing Toolbar — Screenshot-Inspired Dark Keyboard Dock:
 * Matte dark bar with crisp circular white pills (TT, AA, Color Ring) and segmented white pill groups
 * (B | I | U | S and Align Left | Centre | Right | Justify), plus all 20 formatting tools & object actions.
 * Expandable swatch/slider popovers appear cleanly ABOVE the dock so they never hide under the keyboard.
 */
@Composable
private fun FloatingTextFormattingBar(
    block: EditableTextBlock,
    isWideViewport: Boolean = false,
    onEditText: () -> Unit,
    onAddText: () -> Unit,
    onFontChange: (PdfEditorAndAnnotator.FontChoice) -> Unit,
    onFontSizeSet: (Float) -> Unit,
    onSizeDelta: (Float) -> Unit,
    onToggleBold: () -> Unit,
    onToggleItalic: () -> Unit,
    onToggleUnderline: () -> Unit,
    onToggleStrikethrough: () -> Unit,
    onColorChange: (Int) -> Unit,
    onHighlightChange: (Int) -> Unit,
    onBackgroundChange: (Int) -> Unit,
    onAlignmentSet: (EditorTextAlignment) -> Unit,
    onOpacityChange: (Float) -> Unit,
    onLetterSpacingChange: (Float) -> Unit,
    onLineSpacingChange: (Float) -> Unit,
    onRotate15: () -> Unit,
    onCopy: () -> Unit,
    onDuplicate: () -> Unit,
    onDelete: () -> Unit
) {
    var showFontMenu by remember(block.id) { mutableStateOf(false) }
    var showSizeMenu by remember(block.id) { mutableStateOf(false) }
    var activePopover by remember(block.id) { mutableStateOf(ActiveTextPopover.NONE) }

    fun togglePopover(target: ActiveTextPopover) {
        activePopover = if (activePopover == target) ActiveTextPopover.NONE else target
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Expandable Popover Tray renders ABOVE the bottom dock (never obscured by keyboard)
        when (activePopover) {
            ActiveTextPopover.NONE -> Unit

            ActiveTextPopover.TEXT_COLOR -> SwatchPopoverTray(
                label = "Text Colour",
                swatches = EditorColorPalette.textColors,
                selectedArgb = block.colorArgb,
                tagPrefix = "text_color_",
                onSelect = { argb ->
                    onColorChange(argb)
                    activePopover = ActiveTextPopover.NONE
                }
            )

            ActiveTextPopover.HIGHLIGHT_COLOR -> SwatchPopoverTray(
                label = "Highlight",
                swatches = EditorColorPalette.highlightColors,
                selectedArgb = block.highlightColorArgb,
                tagPrefix = "text_highlight_",
                onSelect = { argb ->
                    onHighlightChange(argb)
                    activePopover = ActiveTextPopover.NONE
                }
            )

            ActiveTextPopover.BACKGROUND_COLOR -> SwatchPopoverTray(
                label = "Background",
                swatches = EditorColorPalette.backgroundColors,
                selectedArgb = block.backgroundColorArgb,
                tagPrefix = "text_bg_",
                onSelect = { argb ->
                    onBackgroundChange(argb)
                    activePopover = ActiveTextPopover.NONE
                }
            )

            ActiveTextPopover.OPACITY -> SliderPopoverTray(
                label = "Opacity",
                valueLabel = "${(block.opacity * 100f).roundToInt()}%",
                value = block.opacity.coerceIn(0.15f, 1f),
                valueRange = 0.15f..1f,
                tag = "format_opacity_slider",
                onValueChange = onOpacityChange
            )

            ActiveTextPopover.CHAR_SPACING -> SliderPopoverTray(
                label = "Char Spacing",
                valueLabel = String.format("%.2fem", block.letterSpacingEm),
                value = block.letterSpacingEm.coerceIn(-0.05f, 0.35f),
                valueRange = -0.05f..0.35f,
                tag = "format_char_spacing_slider",
                onValueChange = onLetterSpacingChange
            )

            ActiveTextPopover.LINE_SPACING -> SliderPopoverTray(
                label = "Line Spacing",
                valueLabel = String.format("%.2fx", block.lineSpacingMultiplier),
                value = block.lineSpacingMultiplier.coerceIn(0.95f, 2.2f),
                valueRange = 0.95f..2.2f,
                tag = "format_line_spacing_slider",
                onValueChange = onLineSpacingChange
            )
        }

        // Responsive Matte Dark Formatting Strip (full-width above keyboard on mobile, centered capsule on desktop/tablet)
        Surface(
            shape = if (isWideViewport) RoundedCornerShape(22.dp) else RoundedCornerShape(0.dp),
            color = FloatingBarDarkSurface,
            shadowElevation = 12.dp,
            border = BorderStroke(0.8.dp, FloatingBarBorder),
            modifier = if (isWideViewport) {
                Modifier
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .widthIn(max = 920.dp)
                    .testTag("floating_text_format_bar")
            } else {
                Modifier
                    .fillMaxWidth()
                    .testTag("floating_text_format_bar")
            }
        ) {
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // 4. Font Size (Circular white "TT" button — exact screenshot anchor) + 6/5 Quick -/+
                Box {
                    Surface(
                        shape = CircleShape,
                        color = WhiteButtonBg,
                        shadowElevation = 2.dp,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .clickable { showSizeMenu = true }
                            .testTag("format_font_size_dropdown")
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = "TT",
                                fontSize = 13.sp,
                                color = WhiteButtonFg,
                                fontWeight = FontWeight.Bold,
                                lineHeight = 13.sp
                            )
                            Text(
                                text = "${block.fontSize.takeIf { it.isFinite() }?.roundToInt() ?: 12}",
                                fontSize = 8.sp,
                                color = Color(0xFF475569),
                                fontWeight = FontWeight.SemiBold,
                                lineHeight = 9.sp
                            )
                        }
                    }
                    DropdownMenu(expanded = showSizeMenu, onDismissRequest = { showSizeMenu = false }) {
                        EditorColorPalette.fontSizePresets.forEach { preset ->
                            DropdownMenuItem(
                                text = { Text("${preset.roundToInt()} pt") },
                                onClick = {
                                    onFontSizeSet(preset)
                                    showSizeMenu = false
                                }
                            )
                        }
                    }
                }

                // Segmented Decrease / Increase Size pill
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = WhiteButtonBg,
                    shadowElevation = 2.dp,
                    modifier = Modifier.height(38.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(width = 34.dp, height = 38.dp)
                                .clickable { onSizeDelta(-2f) }
                                .testTag("format_size_minus"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Remove, contentDescription = "Decrease font size", tint = WhiteButtonFg, modifier = Modifier.size(16.dp))
                        }
                        Box(Modifier.width(1.dp).fillMaxHeight(0.62f).background(SegmentedDivider))
                        Box(
                            modifier = Modifier
                                .size(width = 34.dp, height = 38.dp)
                                .clickable { onSizeDelta(2f) }
                                .testTag("format_size_plus"),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Add, contentDescription = "Increase font size", tint = WhiteButtonFg, modifier = Modifier.size(16.dp))
                        }
                    }
                }

                // 3. Font Family (Circular white "AA" button — matching screenshot)
                Box {
                    Surface(
                        shape = CircleShape,
                        color = WhiteButtonBg,
                        shadowElevation = 2.dp,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .clickable { showFontMenu = true }
                            .testTag("format_font_dropdown")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "AA",
                                fontSize = 14.sp,
                                color = WhiteButtonFg,
                                fontWeight = FontWeight.SemiBold,
                                fontFamily = when (block.fontChoice) {
                                    PdfEditorAndAnnotator.FontChoice.TIMES -> FontFamily.Serif
                                    PdfEditorAndAnnotator.FontChoice.COURIER -> FontFamily.Monospace
                                    PdfEditorAndAnnotator.FontChoice.HELVETICA -> FontFamily.SansSerif
                                }
                            )
                        }
                    }
                    DropdownMenu(expanded = showFontMenu, onDismissRequest = { showFontMenu = false }) {
                        PdfEditorAndAnnotator.FontChoice.entries.forEach { choice ->
                            DropdownMenuItem(
                                text = { Text(choice.label) },
                                onClick = {
                                    onFontChange(choice)
                                    showFontMenu = false
                                }
                            )
                        }
                    }
                }

                // 11. Text Colour (Circular white concentric color ring — matching screenshot)
                Surface(
                    shape = CircleShape,
                    color = if (activePopover == ActiveTextPopover.TEXT_COLOR) SegmentedActiveFill else WhiteButtonBg,
                    shadowElevation = 2.dp,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable { togglePopover(ActiveTextPopover.TEXT_COLOR) }
                        .testTag("format_color_picker")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .border(2.5.dp, Color(block.colorArgb), CircleShape)
                                .padding(4.dp)
                                .clip(CircleShape)
                                .background(Color(block.colorArgb))
                        )
                    }
                }

                // 7. Bold | 8. Italic | 9. Underline | 10. Strikethrough — Segmented White Pill Group
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = WhiteButtonBg,
                    shadowElevation = 2.dp,
                    modifier = Modifier.height(40.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SegmentedToggleCell(
                            icon = Icons.Filled.FormatBold,
                            description = "Bold",
                            active = block.bold,
                            testTag = "format_bold",
                            onClick = onToggleBold
                        )
                        Box(Modifier.width(1.dp).fillMaxHeight(0.65f).background(SegmentedDivider))
                        SegmentedToggleCell(
                            icon = Icons.Filled.FormatItalic,
                            description = "Italic",
                            active = block.italic,
                            testTag = "format_italic",
                            onClick = onToggleItalic
                        )
                        Box(Modifier.width(1.dp).fillMaxHeight(0.65f).background(SegmentedDivider))
                        SegmentedToggleCell(
                            icon = Icons.Filled.FormatUnderlined,
                            description = "Underline",
                            active = block.underline,
                            testTag = "format_underline",
                            onClick = onToggleUnderline
                        )
                        Box(Modifier.width(1.dp).fillMaxHeight(0.65f).background(SegmentedDivider))
                        SegmentedToggleCell(
                            icon = Icons.Filled.StrikethroughS,
                            description = "Strikethrough",
                            active = block.strikethrough,
                            testTag = "format_strikethrough",
                            onClick = onToggleStrikethrough
                        )
                    }
                }

                // 14. Align Left | 15. Align Centre | 16. Align Right | 17. Justify — Segmented White Pill Group (matching screenshot)
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = WhiteButtonBg,
                    shadowElevation = 2.dp,
                    modifier = Modifier.height(40.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        SegmentedToggleCell(
                            icon = Icons.AutoMirrored.Filled.FormatAlignLeft,
                            description = "Align left",
                            active = block.alignment == EditorTextAlignment.LEFT,
                            testTag = "format_align_left",
                            onClick = { onAlignmentSet(EditorTextAlignment.LEFT) }
                        )
                        Box(Modifier.width(1.dp).fillMaxHeight(0.65f).background(SegmentedDivider))
                        SegmentedToggleCell(
                            icon = Icons.Filled.FormatAlignCenter,
                            description = "Align centre",
                            active = block.alignment == EditorTextAlignment.CENTER,
                            testTag = "format_align_center",
                            onClick = { onAlignmentSet(EditorTextAlignment.CENTER) }
                        )
                        Box(Modifier.width(1.dp).fillMaxHeight(0.65f).background(SegmentedDivider))
                        SegmentedToggleCell(
                            icon = Icons.AutoMirrored.Filled.FormatAlignRight,
                            description = "Align right",
                            active = block.alignment == EditorTextAlignment.RIGHT,
                            testTag = "format_align_right",
                            onClick = { onAlignmentSet(EditorTextAlignment.RIGHT) }
                        )
                        Box(Modifier.width(1.dp).fillMaxHeight(0.65f).background(SegmentedDivider))
                        SegmentedToggleCell(
                            icon = Icons.Filled.FormatAlignJustify,
                            description = "Justify",
                            active = block.alignment == EditorTextAlignment.JUSTIFY,
                            testTag = "format_align_justify",
                            onClick = { onAlignmentSet(EditorTextAlignment.JUSTIFY) }
                        )
                    }
                }

                // 12. Text Highlight
                WhiteColorIndicatorButton(
                    icon = Icons.Filled.Highlight,
                    description = "Text highlight",
                    swatchColor = if (block.highlightColorArgb != 0) Color(block.highlightColorArgb) else Color(0xFFCBD5E1),
                    active = activePopover == ActiveTextPopover.HIGHLIGHT_COLOR || block.highlightColorArgb != 0,
                    testTag = "format_highlight_picker",
                    onClick = { togglePopover(ActiveTextPopover.HIGHLIGHT_COLOR) }
                )

                // 13. Text Background Colour
                WhiteColorIndicatorButton(
                    icon = Icons.Filled.FormatColorFill,
                    description = "Text background colour",
                    swatchColor = if (block.backgroundColorArgb != 0) Color(block.backgroundColorArgb) else Color(0xFFCBD5E1),
                    active = activePopover == ActiveTextPopover.BACKGROUND_COLOR || block.backgroundColorArgb != 0,
                    testTag = "format_bg_color_picker",
                    onClick = { togglePopover(ActiveTextPopover.BACKGROUND_COLOR) }
                )

                // 18. Text Opacity
                WhiteCircleIconButton(
                    icon = Icons.Filled.Opacity,
                    description = "Text opacity",
                    active = activePopover == ActiveTextPopover.OPACITY || block.opacity < 0.98f,
                    testTag = "format_opacity_picker",
                    onClick = { togglePopover(ActiveTextPopover.OPACITY) }
                )

                // 19. Character Spacing
                WhiteCircleIconButton(
                    icon = Icons.Filled.SpaceBar,
                    description = "Character spacing",
                    active = activePopover == ActiveTextPopover.CHAR_SPACING || kotlin.math.abs(block.letterSpacingEm) > 0.005f,
                    testTag = "format_char_spacing_picker",
                    onClick = { togglePopover(ActiveTextPopover.CHAR_SPACING) }
                )

                // 20. Line Spacing
                WhiteCircleIconButton(
                    icon = Icons.Filled.FormatLineSpacing,
                    description = "Line spacing",
                    active = activePopover == ActiveTextPopover.LINE_SPACING || kotlin.math.abs(block.lineSpacingMultiplier - 1.28f) > 0.05f,
                    testTag = "format_line_spacing_picker",
                    onClick = { togglePopover(ActiveTextPopover.LINE_SPACING) }
                )

                // 1. Edit Text (Full Dialog + Hyperlink) & 2. Add Text
                WhiteTextPillButton(
                    icon = Icons.Filled.Edit,
                    label = "Edit",
                    active = false,
                    testTag = "format_edit_text_content",
                    onClick = onEditText
                )
                WhiteTextPillButton(
                    icon = Icons.Filled.TextFields,
                    label = "Add",
                    active = false,
                    testTag = "format_add_text",
                    onClick = onAddText
                )

                // Object Actions: Rotate, Copy, Duplicate, Delete
                WhiteCircleIconButton(
                    icon = Icons.AutoMirrored.Filled.RotateRight,
                    description = "Rotate text 15 degrees",
                    active = block.rotationDeg != 0f,
                    testTag = "format_rotate_text",
                    onClick = onRotate15
                )
                WhiteCircleIconButton(
                    icon = Icons.Filled.ContentCopy,
                    description = "Copy text",
                    active = false,
                    testTag = "format_copy_text",
                    onClick = onCopy
                )
                WhiteCircleIconButton(
                    icon = Icons.Filled.ControlPointDuplicate,
                    description = "Duplicate text",
                    active = false,
                    testTag = "format_duplicate_text",
                    onClick = onDuplicate
                )
                WhiteCircleIconButton(
                    icon = Icons.Filled.DeleteOutline,
                    description = "Delete text block",
                    active = false,
                    tintOverride = Color(0xFFDC2626),
                    testTag = "format_delete_text",
                    onClick = onDelete
                )
            }
        }
    }
}

@Composable
private fun SegmentedToggleCell(
    icon: ImageVector,
    description: String,
    active: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(width = 38.dp, height = 40.dp)
            .background(if (active) SegmentedActiveFill else Color.Transparent)
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = if (active) Color(0xFF1D4ED8) else WhiteButtonFg,
            modifier = Modifier.size(19.dp)
        )
    }
}

@Composable
private fun WhiteCircleIconButton(
    icon: ImageVector,
    description: String,
    active: Boolean,
    testTag: String,
    tintOverride: Color? = null,
    onClick: () -> Unit
) {
    Surface(
        shape = CircleShape,
        color = if (active) ActiveBlueBg else WhiteButtonBg,
        shadowElevation = 2.dp,
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = description,
                tint = tintOverride ?: if (active) Color.White else WhiteButtonFg,
                modifier = Modifier.size(19.dp)
            )
        }
    }
}

@Composable
private fun SwatchPopoverTray(
    label: String,
    swatches: List<Pair<String, Int>>,
    selectedArgb: Int,
    tagPrefix: String,
    onSelect: (Int) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = FloatingBarDarkSurface,
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, FloatingBarBorder)
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFCBD5E1),
                fontWeight = FontWeight.SemiBold
            )
            swatches.forEach { (name, argb) ->
                val selected = selectedArgb == argb
                val isNone = argb == 0
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(if (isNone) Color(0xFF334155) else Color(argb))
                        .border(
                            width = if (selected) 2.5.dp else 1.2.dp,
                            color = if (selected) ActiveBlueBg else Color.White.copy(alpha = 0.7f),
                            shape = CircleShape
                        )
                        .clickable { onSelect(argb) }
                        .testTag("$tagPrefix${name.lowercase().replace(" ", "_")}"),
                    contentAlignment = Alignment.Center
                ) {
                    if (isNone) {
                        Text("×", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun SliderPopoverTray(
    label: String,
    valueLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    tag: String,
    onValueChange: (Float) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = FloatingBarDarkSurface,
        shadowElevation = 8.dp,
        border = BorderStroke(1.dp, FloatingBarBorder)
    ) {
        Row(
            modifier = Modifier
                .widthIn(min = 240.dp, max = 320.dp)
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFCBD5E1),
                fontWeight = FontWeight.SemiBold
            )
            Slider(
                value = value,
                onValueChange = onValueChange,
                valueRange = valueRange,
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = ActiveBlueBg,
                    inactiveTrackColor = Color(0xFF475569)
                ),
                modifier = Modifier.weight(1f).testTag(tag)
            )
            Text(
                text = valueLabel,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                fontWeight = FontWeight.Bold
            )
        }
    }
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun WhiteTextPillButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(9.dp),
        color = if (active) ActiveBlueBg else WhiteButtonBg,
        modifier = Modifier
            .height(34.dp)
            .clip(RoundedCornerShape(9.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) Color.White else WhiteButtonFg,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (active) Color.White else WhiteButtonFg,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun WhiteIconButton(
    icon: ImageVector,
    description: String,
    active: Boolean,
    testTag: String,
    tintOverride: Color? = null,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(if (active) ActiveBlueBg else WhiteButtonBg)
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = tintOverride ?: if (active) Color.White else WhiteButtonFg,
            modifier = Modifier.size(18.dp)
        )
    }
}

@Composable
private fun WhiteColorIndicatorButton(
    icon: ImageVector,
    description: String,
    swatchColor: Color,
    active: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(9.dp))
            .background(if (active) ActiveBlueBg else WhiteButtonBg)
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = icon,
                contentDescription = description,
                tint = if (active) Color.White else WhiteButtonFg,
                modifier = Modifier.size(15.dp)
            )
            Box(
                Modifier
                    .width(15.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(swatchColor)
            )
        }
    }
}

@Composable
private fun FloatingImageActionBar(
    image: EditableImageObject,
    onReplace: () -> Unit,
    onCrop: () -> Unit,
    onRotateLeft15: () -> Unit,
    onRotateRight15: () -> Unit,
    onRotate90: () -> Unit,
    onDuplicate: () -> Unit,
    onToggleLock: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = FloatingBarDarkSurface,
        shadowElevation = 10.dp,
        border = BorderStroke(1.dp, FloatingBarBorder),
        modifier = Modifier.testTag("floating_image_action_bar")
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            WhiteTextPillButton(
                icon = Icons.Filled.ImageSearch,
                label = "Replace",
                active = true,
                testTag = "image_replace_button",
                onClick = onReplace
            )
            WhiteTextPillButton(
                icon = Icons.Filled.Crop,
                label = "Crop",
                active = false,
                testTag = "image_crop_button",
                onClick = onCrop
            )
            WhiteIconButton(
                icon = Icons.AutoMirrored.Filled.RotateLeft,
                description = "Rotate left 15 degrees",
                active = false,
                testTag = "image_rotate_left_15",
                onClick = onRotateLeft15
            )
            WhiteIconButton(
                icon = Icons.AutoMirrored.Filled.RotateRight,
                description = "Rotate right 15 degrees",
                active = false,
                testTag = "image_rotate_right_15",
                onClick = onRotateRight15
            )
            Surface(
                shape = RoundedCornerShape(9.dp),
                color = WhiteButtonBg,
                modifier = Modifier
                    .height(34.dp)
                    .clip(RoundedCornerShape(9.dp))
                    .clickable(onClick = onRotate90)
                    .testTag("image_rotate_button")
            ) {
                Box(modifier = Modifier.padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                    Text("90°", style = MaterialTheme.typography.labelSmall, color = WhiteButtonFg, fontWeight = FontWeight.Bold)
                }
            }
            WhiteIconButton(
                icon = Icons.Filled.ControlPointDuplicate,
                description = "Duplicate image",
                active = false,
                testTag = "image_duplicate_button",
                onClick = onDuplicate
            )
            WhiteIconButton(
                icon = if (image.lockAspectRatio) Icons.Filled.Lock else Icons.Filled.LockOpen,
                description = if (image.lockAspectRatio) "Aspect ratio locked" else "Aspect ratio unlocked",
                active = image.lockAspectRatio,
                testTag = "image_aspect_lock_button",
                onClick = onToggleLock
            )
            WhiteIconButton(
                icon = Icons.Filled.DeleteOutline,
                description = "Delete image",
                active = false,
                tintOverride = Color(0xFFDC2626),
                testTag = "image_delete_button",
                onClick = onDelete
            )
        }
    }
}

private fun decodePreviewBitmapSafely(path: String, maxDimensionPx: Int): Bitmap? {
    return try {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, boundsOpts)
        if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) {
            return BitmapFactory.decodeFile(path)
        }
        var sample = 1
        while ((boundsOpts.outWidth / sample) > maxDimensionPx || (boundsOpts.outHeight / sample) > maxDimensionPx) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        BitmapFactory.decodeFile(path, decodeOpts)
    } catch (e: OutOfMemoryError) {
        Log.e(CANVAS_TAG, "OOM decoding image preview at $path", e)
        null
    } catch (e: Exception) {
        Log.w(CANVAS_TAG, "Failed to decode image preview at $path: ${e.message}")
        null
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawAnnotationOverlay(
    ann: EditableAnnotation,
    isSelected: Boolean
) {
    if (size.width <= 1f || size.height <= 1f || !size.width.isFinite() || !size.height.isFinite()) return
    val ax = ann.x.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: return
    val ay = ann.y.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: return
    val aw = ann.width.takeIf { it.isFinite() && it >= 0f }?.coerceIn(0f, 1f) ?: 0.1f
    val ah = ann.height.takeIf { it.isFinite() && it >= 0f }?.coerceIn(0f, 1f) ?: 0.04f
    val color = Color(ann.colorArgb)
    val x = ax * size.width
    val y = ay * size.height
    val w = (aw * size.width).coerceAtLeast(24f)
    val h = (ah * size.height).coerceAtLeast(14f)
    val strokePx = (ann.strokeWidthPt.takeIf { it.isFinite() } ?: 2.5f).let { (it * 1.4f).coerceIn(2f, 16f) }

    when (ann.tool) {
        AnnotationTool.HIGHLIGHT -> drawRect(
            color = color.copy(alpha = 0.36f),
            topLeft = Offset(x, y),
            size = Size(w, h)
        )
        AnnotationTool.UNDERLINE -> drawLine(
            color = color,
            start = Offset(x, y + h),
            end = Offset(x + w, y + h),
            strokeWidth = strokePx
        )
        AnnotationTool.STRIKETHROUGH -> drawLine(
            color = color,
            start = Offset(x, y + h / 2f),
            end = Offset(x + w, y + h / 2f),
            strokeWidth = strokePx
        )
        AnnotationTool.FREEHAND, AnnotationTool.PENCIL -> {
            val isPencil = ann.tool == AnnotationTool.PENCIL
            val validPts = ann.freehandPoints.filter { (px, py) -> px.isFinite() && py.isFinite() }
            if (validPts.size >= 2) {
                val path = Path().apply {
                    validPts.forEachIndexed { idx, (px, py) ->
                        if (idx == 0) moveTo(px.coerceIn(0f, 1f) * size.width, py.coerceIn(0f, 1f) * size.height)
                        else lineTo(px.coerceIn(0f, 1f) * size.width, py.coerceIn(0f, 1f) * size.height)
                    }
                }
                drawPath(
                    path,
                    color = if (isPencil) color.copy(alpha = 0.72f) else color,
                    style = Stroke(
                        width = if (isPencil) (strokePx * 0.65f).coerceAtLeast(1.5f) else strokePx,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
            }
        }
        AnnotationTool.RECTANGLE -> drawRect(
            color = color,
            topLeft = Offset(x, y),
            size = Size(w, h.coerceAtLeast(28f)),
            style = Stroke(width = strokePx)
        )
        AnnotationTool.CIRCLE -> drawOval(
            color = color,
            topLeft = Offset(x, y),
            size = Size(w.coerceAtLeast(24f), h.coerceAtLeast(24f)),
            style = Stroke(width = strokePx)
        )
        AnnotationTool.LINE -> {
            val (start, end) = if (ann.freehandPoints.size >= 2) {
                val p0 = ann.freehandPoints.first()
                val p1 = ann.freehandPoints.last()
                Offset(p0.first.coerceIn(0f, 1f) * size.width, p0.second.coerceIn(0f, 1f) * size.height) to
                    Offset(p1.first.coerceIn(0f, 1f) * size.width, p1.second.coerceIn(0f, 1f) * size.height)
            } else {
                Offset(x, y) to Offset((x + w).coerceAtMost(size.width - 8f), (y + h).coerceAtMost(size.height - 8f))
            }
            drawLine(color = color, start = start, end = end, strokeWidth = strokePx, cap = StrokeCap.Round)
        }
        AnnotationTool.ARROW -> {
            val (start, end) = if (ann.freehandPoints.size >= 2) {
                val p0 = ann.freehandPoints.first()
                val p1 = ann.freehandPoints.last()
                Offset(p0.first.coerceIn(0f, 1f) * size.width, p0.second.coerceIn(0f, 1f) * size.height) to
                    Offset(p1.first.coerceIn(0f, 1f) * size.width, p1.second.coerceIn(0f, 1f) * size.height)
            } else {
                Offset(x, y) to Offset(
                    (x + w).coerceAtMost((size.width - 8f).coerceAtLeast(x)),
                    (y + h).coerceAtMost((size.height - 8f).coerceAtLeast(y))
                )
            }
            drawArrowShape(start = start, end = end, color = color, strokeWidth = strokePx)
        }
        AnnotationTool.STICKY_NOTE -> {
            drawRect(color = color, topLeft = Offset(x, y), size = Size(26f, 26f))
            drawRect(color = Color(0xFF78350F), topLeft = Offset(x, y), size = Size(26f, 26f), style = Stroke(2f))
        }
        AnnotationTool.TEXT_BOX -> {
            drawRect(color = Color(0xFFF8FAFC), topLeft = Offset(x, y), size = Size(w.coerceAtLeast(110f), h.coerceAtLeast(28f)))
            drawRect(color = color, topLeft = Offset(x, y), size = Size(w.coerceAtLeast(110f), h.coerceAtLeast(28f)), style = Stroke(2f))
        }
        AnnotationTool.STAMP_APPROVED -> {
            drawRect(color = Color(0xFF16A34A), topLeft = Offset(x, y), size = Size(w.coerceAtLeast(110f), 32f), style = Stroke(3f))
        }
        AnnotationTool.STAMP_CONFIDENTIAL -> {
            drawRect(color = Color(0xFFDC2626), topLeft = Offset(x, y), size = Size(w.coerceAtLeast(126f), 32f), style = Stroke(3f))
        }
    }

    if (isSelected) {
        drawRect(
            color = Color(0xFF2563EB),
            topLeft = Offset(x - 3f, y - 3f),
            size = Size(w + 6f, h + 6f),
            style = Stroke(width = 2f)
        )
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawArrowShape(
    start: Offset,
    end: Offset,
    color: Color,
    strokeWidth: Float
) {
    if (!start.x.isFinite() || !start.y.isFinite() || !end.x.isFinite() || !end.y.isFinite()) return
    drawLine(color = color, start = start, end = end, strokeWidth = strokeWidth, cap = StrokeCap.Round)
    val angle = atan2((end.y - start.y).toDouble(), (end.x - start.x).toDouble())
    if (!angle.isFinite()) return
    val head = 14f + strokeWidth * 1.4f
    val left = Offset(end.x - (head * cos(angle - 0.48)).toFloat(), end.y - (head * sin(angle - 0.48)).toFloat())
    val right = Offset(end.x - (head * cos(angle + 0.48)).toFloat(), end.y - (head * sin(angle + 0.48)).toFloat())
    drawLine(color = color, start = end, end = left, strokeWidth = strokeWidth, cap = StrokeCap.Round)
    drawLine(color = color, start = end, end = right, strokeWidth = strokeWidth, cap = StrokeCap.Round)
}

internal fun estimateCursorIndexFromTap(text: String, xRatio: Float, yRatio: Float): Int {
    if (text.isEmpty()) return 0
    val safeX = xRatio.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 1f
    val safeY = yRatio.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
    val lines = text.split('\n')
    val targetLineIdx = (safeY * lines.size).toInt().coerceIn(0, lines.lastIndex)
    var charOffset = 0
    for (i in 0 until targetLineIdx) {
        charOffset += lines[i].length + 1
    }
    val lineText = lines[targetLineIdx]
    val inLinePos = (safeX * lineText.length).roundToInt().coerceIn(0, lineText.length)
    return (charOffset + inLinePos).coerceIn(0, text.length)
}

