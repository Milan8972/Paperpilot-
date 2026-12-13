package com.example.paperpilot.editor.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatAlignLeft
import androidx.compose.material.icons.automirrored.filled.FormatAlignRight
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FormatAlignCenter
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatColorText
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material.icons.filled.ZoomOut
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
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

/**
 * Interactive PDF document viewport supporting:
 * - Clean paper rendering + live annotations canvas + drag-to-draw gestures
 * - Selectable text blocks with blue handles, live style preview & floating formatting bar
 * - Independently selectable image objects with red/coral corner handles (never selecting text underneath)
 * - Floating bottom page nav + zoom capsule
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
    onRecordUndoCheckpoint: () -> Unit,
    onMoveText: (String, Float, Float) -> Unit,
    onMoveTextDelta: ((String, Float, Float) -> Unit)? = null,
    onResizeText: (String, Float, Float) -> Unit,
    onResizeTextDelta: ((String, Float, Float) -> Unit)? = null,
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
    onDeleteSelectedImage: () -> Unit,
    onCommitAnnotation: (AnnotationTool, Float, Float, Float, Float, String, List<Pair<Float, Float>>) -> Unit,
    onRequestNoteAnnotation: (AnnotationTool, Float, Float) -> Unit,
    onDeleteSelectedAnnotation: () -> Unit,
    onPrevPage: () -> Unit,
    onNextPage: () -> Unit,
    onZoomIn: () -> Unit,
    onZoomOut: () -> Unit,
    onResetZoom: () -> Unit,
    onToggleDarkReading: () -> Unit,
    modifier: Modifier = Modifier
) {
    val cs = MaterialTheme.colorScheme
    val density = LocalDensity.current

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

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(cs.surfaceContainerHigh.copy(alpha = 0.55f))
    ) {
        val viewportWidthDp = maxWidth.value.takeIf { it.isFinite() && it > 0f } ?: 360f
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
                    .verticalScroll(rememberScrollState())
                    .horizontalScroll(rememberScrollState())
                    .padding(
                        start = 14.dp,
                        end = 14.dp,
                        top = if (hasTopFloatingBar) 66.dp else 10.dp,
                        bottom = 92.dp
                    ),
                contentAlignment = Alignment.TopCenter
            ) {
                // Elevated PDF Page Sheet
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    shadowElevation = 8.dp,
                    color = Color.White,
                    border = BorderStroke(1.dp, cs.outlineVariant),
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
                                        EditorToolMode.HIGHLIGHT,
                                        EditorToolMode.UNDERLINE,
                                        EditorToolMode.STRIKETHROUGH,
                                        EditorToolMode.RECTANGLE,
                                        EditorToolMode.ARROW
                                    )
                                ) {
                                    detectDragGestures(
                                        onDragStart = { start ->
                                            val sx = (start.x / sheetWidthPx).takeIf { it.isFinite() }?.coerceIn(0.01f, 0.99f) ?: return@detectDragGestures
                                            val sy = (start.y / sheetHeightPx).takeIf { it.isFinite() }?.coerceIn(0.01f, 0.99f) ?: return@detectDragGestures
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
                                            val norm = Offset(cx, cy)
                                            dragCurrentNorm = norm
                                            if (latestToolMode == EditorToolMode.PEN) {
                                                liveFreehandPoints.add(norm.x to norm.y)
                                            }
                                        },
                                        onDragEnd = {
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
                                                    EditorToolMode.RECTANGLE -> AnnotationTool.RECTANGLE
                                                    EditorToolMode.ARROW -> AnnotationTool.ARROW
                                                    else -> AnnotationTool.HIGHLIGHT
                                                }
                                                val pts = if (annTool == AnnotationTool.FREEHAND) liveFreehandPoints.toList() else emptyList()
                                                latestOnCommitAnnotation(
                                                    annTool,
                                                    if (annTool == AnnotationTool.ARROW) s.x else minX,
                                                    if (annTool == AnnotationTool.ARROW) s.y else minY,
                                                    if (annTool == AnnotationTool.ARROW) (e.x - s.x).coerceAtLeast(0.05f) else w,
                                                    if (annTool == AnnotationTool.ARROW) (e.y - s.y).coerceAtLeast(0.02f) else h,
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
                                        EditorToolMode.ARROW -> drawArrowShape(
                                            start = Offset(s.x * size.width, s.y * size.height),
                                            end = Offset(e.x * size.width, e.y * size.height),
                                            color = liveColor,
                                            strokeWidth = strokePx
                                        )
                                        EditorToolMode.PEN -> if (liveFreehandPoints.size >= 2) {
                                            val path = Path().apply {
                                                liveFreehandPoints.forEachIndexed { idx, (px, py) ->
                                                    if (idx == 0) moveTo(px * size.width, py * size.height)
                                                    else lineTo(px * size.width, py * size.height)
                                                }
                                            }
                                            drawPath(path, color = liveColor, style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round))
                                        }
                                        else -> Unit
                                    }
                                }
                            }

                            // 5. Render interactive Text Block overlays (blue PDNob-style selection box + handles)
                            state.currentPageTextBlocks.forEach { blk ->
                                key(blk.id) {
                                    val isSelected = blk.id == state.selectedTextId
                                    val showOutline = isSelected || state.editAllActive || blk.isModified
                                    if (showOutline) {
                                        InteractiveTextBlockBox(
                                            block = blk,
                                            isSelected = isSelected,
                                            sheetWidthPx = sheetWidthPx,
                                            sheetHeightPx = sheetHeightPx,
                                            pageHeightPt = state.pageHeightPt,
                                            onTap = {
                                                if (isSelected) {
                                                    Log.d(CANVAS_TAG, "Selected text block tapped again -> requesting edit dialog: id=${blk.id}")
                                                    onRequestEditSelectedText()
                                                } else {
                                                    Log.d(CANVAS_TAG, "Unselected text block tapped -> selecting: id=${blk.id}")
                                                    onSelectText(blk.id)
                                                }
                                            },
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
                                            }
                                        )
                                    }
                                }
                            }

                            // 6. Render independently selectable Image & Signature overlays (4-corner resize + rotate handle)
                            //    Placed ABOVE text blocks in Z-order so image/signature selection never selects underlying text!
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

            // Pinned Contextual Floating Bars in bounded viewport coordinates (never nested inside horizontalScroll!)
            if (hasTopFloatingBar) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 8.dp, vertical = 8.dp)
                        .widthIn(max = (viewportWidthDp - 16f).coerceAtLeast(240f).dp),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        state.selectedTextBlock?.let { selText ->
                            FloatingTextFormattingBar(
                                block = selText,
                                onFontChange = { onUpdateTextStyle(it, null, null, null, null, null, null) },
                                onSizeDelta = { delta -> onUpdateTextStyle(null, selText.fontSize + delta, null, null, null, null, null) },
                                onColorChange = { onUpdateTextStyle(null, null, it, null, null, null, null) },
                                onToggleBold = { onUpdateTextStyle(null, null, null, !selText.bold, null, null, null) },
                                onToggleItalic = { onUpdateTextStyle(null, null, null, null, !selText.italic, null, null) },
                                onToggleUnderline = { onUpdateTextStyle(null, null, null, null, null, !selText.underline, null) },
                                onCycleAlignment = {
                                    val next = when (selText.alignment) {
                                        EditorTextAlignment.LEFT -> EditorTextAlignment.CENTER
                                        EditorTextAlignment.CENTER -> EditorTextAlignment.RIGHT
                                        EditorTextAlignment.RIGHT -> EditorTextAlignment.LEFT
                                    }
                                    onUpdateTextStyle(null, null, null, null, null, null, next)
                                },
                                onEditText = onRequestEditSelectedText,
                                onDelete = onDeleteSelectedText
                            )
                        }

                        state.selectedImageObject?.let { selImg ->
                            FloatingImageActionBar(
                                image = selImg,
                                onReplace = onRequestReplaceSelectedImage,
                                onRotateLeft15 = { onRotateSelectedImageBy(-15f) },
                                onRotateRight15 = { onRotateSelectedImageBy(15f) },
                                onRotate90 = onRotateSelectedImage,
                                onToggleLock = onToggleImageAspectLock,
                                onDelete = onDeleteSelectedImage
                            )
                        }

                        state.selectedAnnotation?.let { selAnn ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = cs.surface,
                                shadowElevation = 6.dp,
                                border = BorderStroke(1.dp, cs.outlineVariant)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "${selAnn.tool.label} selected",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    IconButton(
                                        onClick = onDeleteSelectedAnnotation,
                                        modifier = Modifier.size(32.dp).testTag("delete_selected_annotation")
                                    ) {
                                        Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete annotation", tint = cs.error)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom Floating Page Navigation & Zoom Capsule
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = cs.surface.copy(alpha = 0.96f),
            shadowElevation = 6.dp,
            border = BorderStroke(1.dp, cs.outlineVariant),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 12.dp, start = 12.dp, end = 12.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                IconButton(
                    onClick = onPrevPage,
                    enabled = state.currentPageIndex > 0,
                    modifier = Modifier.size(40.dp).testTag("editor_prev_page")
                ) {
                    Icon(Icons.Filled.ChevronLeft, contentDescription = "Previous page")
                }
                Text(
                    text = "${state.currentPageIndex + 1} / ${state.totalPages.coerceAtLeast(1)}",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
                IconButton(
                    onClick = onNextPage,
                    enabled = state.currentPageIndex + 1 < state.totalPages,
                    modifier = Modifier.size(40.dp).testTag("editor_next_page")
                ) {
                    Icon(Icons.Filled.ChevronRight, contentDescription = "Next page")
                }

                Spacer(Modifier.width(4.dp))
                Box(Modifier.width(1.dp).height(20.dp).background(cs.outlineVariant))
                Spacer(Modifier.width(4.dp))

                IconButton(
                    onClick = onZoomOut,
                    modifier = Modifier.size(40.dp).testTag("editor_zoom_out")
                ) {
                    Icon(Icons.Filled.ZoomOut, contentDescription = "Zoom out")
                }
                Text(
                    text = "${(safeZoom * 100f).roundToInt()}%",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onResetZoom)
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .testTag("editor_zoom_reset")
                )
                IconButton(
                    onClick = onZoomIn,
                    modifier = Modifier.size(40.dp).testTag("editor_zoom_in")
                ) {
                    Icon(Icons.Filled.ZoomIn, contentDescription = "Zoom in")
                }

                IconButton(
                    onClick = onToggleDarkReading,
                    modifier = Modifier.size(40.dp).testTag("editor_dark_reading_toggle")
                ) {
                    Icon(
                        Icons.Filled.DarkMode,
                        contentDescription = "Toggle dark reading canvas",
                        tint = if (state.darkReadingMode) cs.primary else cs.onSurfaceVariant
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
    sheetWidthPx: Float,
    sheetHeightPx: Float,
    pageHeightPt: Float,
    onTap: () -> Unit,
    onDragStart: () -> Unit,
    onDragMove: (Float, Float) -> Unit,
    onResizeDrag: (Float, Float) -> Unit
) {
    val density = LocalDensity.current
    val safeX = block.x.takeIf { it.isFinite() }?.coerceIn(0f, 0.99f) ?: 0.05f
    val safeY = block.y.takeIf { it.isFinite() }?.coerceIn(0f, 0.99f) ?: 0.05f
    val safeW = block.width.takeIf { it.isFinite() }?.coerceIn(0.05f, 1f) ?: 0.25f
    val safeH = block.height.takeIf { it.isFinite() }?.coerceIn(0.02f, 1f) ?: 0.04f
    val safeFontSize = block.fontSize.takeIf { it.isFinite() }?.coerceIn(7f, 64f) ?: 12f
    val safePageH = pageHeightPt.takeIf { it.isFinite() && it > 1f }?.coerceAtLeast(400f) ?: 842f

    val safeSheetW = sheetWidthPx.takeIf { it.isFinite() && it > 1f } ?: 320f
    val safeSheetH = sheetHeightPx.takeIf { it.isFinite() && it > 1f } ?: 450f
    val xPx = (safeX * safeSheetW).roundToInt()
    val yPx = (safeY * safeSheetH).roundToInt()
    val widthDp = with(density) { (safeW * safeSheetW).coerceAtLeast(36f).toDp() }
    val heightDp = with(density) { (safeH * safeSheetH).coerceAtLeast(22f).toDp() }
    val selectionBlue = Color(0xFF2563EB)
    val ocrTeal = Color(0xFF0D9488)
    val borderColor = when {
        isSelected -> selectionBlue
        block.origin == TextBlockOrigin.OCR_DETECTED -> ocrTeal.copy(alpha = 0.65f)
        else -> selectionBlue.copy(alpha = 0.35f)
    }

    val rawScaledSp = (safeFontSize / safePageH) * safeSheetH / density.density.coerceAtLeast(0.5f)
    val scaledSp = (rawScaledSp.takeIf { it.isFinite() } ?: 12f).coerceIn(8f, 34f).sp

    val latestIsSelected by rememberUpdatedState(isSelected)
    val latestTap by rememberUpdatedState(onTap)
    val latestDragStart by rememberUpdatedState(onDragStart)
    val latestDragMove by rememberUpdatedState(onDragMove)
    val latestResizeDrag by rememberUpdatedState(onResizeDrag)

    Box(
        modifier = Modifier
            .offset { IntOffset(xPx, yPx) }
            .width(widthDp)
            .height(heightDp)
            .border(
                width = if (isSelected) 1.8.dp else 1.dp,
                color = borderColor,
                shape = RoundedCornerShape(3.dp)
            )
            .background(
                if (block.isModified || block.origin == TextBlockOrigin.USER_ADDED) Color.White.copy(alpha = 0.94f)
                else if (isSelected) selectionBlue.copy(alpha = 0.08f)
                else Color.Transparent
            )
            // Single pointerInput keyed ONLY on block.id so toggling isSelected never cancels/resets active gestures.
            .pointerInput(block.id) {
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
                                Log.d(CANVAS_TAG, "InteractiveTextBlockBox tap committed: id=${block.id}, wasSelected=$latestIsSelected")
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
        if (block.isModified || block.origin == TextBlockOrigin.USER_ADDED || block.origin == TextBlockOrigin.OCR_DETECTED) {
            Text(
                text = block.text,
                color = Color(block.colorArgb),
                fontSize = scaledSp,
                fontFamily = when (block.fontChoice) {
                    PdfEditorAndAnnotator.FontChoice.TIMES -> FontFamily.Serif
                    PdfEditorAndAnnotator.FontChoice.COURIER -> FontFamily.Monospace
                    PdfEditorAndAnnotator.FontChoice.HELVETICA -> FontFamily.SansSerif
                },
                fontWeight = if (block.bold) FontWeight.Bold else FontWeight.Normal,
                fontStyle = if (block.italic) FontStyle.Italic else FontStyle.Normal,
                textDecoration = if (block.underline) TextDecoration.Underline else TextDecoration.None,
                textAlign = when (block.alignment) {
                    EditorTextAlignment.LEFT -> TextAlign.Start
                    EditorTextAlignment.CENTER -> TextAlign.Center
                    EditorTextAlignment.RIGHT -> TextAlign.End
                },
                lineHeight = scaledSp * 1.2f,
                overflow = TextOverflow.Clip,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 2.dp, vertical = 1.dp)
            )
        }

        // Origin badge ("PDF Text" vs "OCR Text") when selected
        if (isSelected) {
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = if (block.origin == TextBlockOrigin.OCR_DETECTED) ocrTeal else selectionBlue,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .offset(y = (-16).dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = block.origin.badge,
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

            // Corner & edge selection handles (PDNob reference style)
            SelectionHandleDot(Modifier.align(Alignment.TopStart).offset((-4).dp, (-4).dp), selectionBlue)
            SelectionHandleDot(Modifier.align(Alignment.TopEnd).offset(4.dp, (-4).dp), selectionBlue)
            SelectionHandleDot(Modifier.align(Alignment.BottomStart).offset((-4).dp, 4.dp), selectionBlue)
            // Draggable Bottom-Right resize handle
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(6.dp, 6.dp)
                    .size(16.dp)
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
        Color(0xFF1A73E8) // Crisp PaperPilot blue handles for signatures
    } else {
        Color(0xFFE11D48) // Crisp crimson handles distinguishing general images from text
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
            // Single pointerInput keyed ONLY on image.id to avoid self-cancellation when selection flips.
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

            // All 4 corner handles are draggable for aspect-ratio-preserving resizing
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

            // Interactive bottom-center drag handle for smooth arbitrary-angle rotation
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
 * Floating Contextual Text Formatting Bar inspired by the PDNob reference screenshot:
 * Font Family | Font Size -/+ | Text Color Swatch Popover | B | I | U | Align | Edit Text | Delete
 */
@Composable
private fun FloatingTextFormattingBar(
    block: EditableTextBlock,
    onFontChange: (PdfEditorAndAnnotator.FontChoice) -> Unit,
    onSizeDelta: (Float) -> Unit,
    onColorChange: (Int) -> Unit,
    onToggleBold: () -> Unit,
    onToggleItalic: () -> Unit,
    onToggleUnderline: () -> Unit,
    onCycleAlignment: () -> Unit,
    onEditText: () -> Unit,
    onDelete: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    var showFontMenu by remember(block.id) { mutableStateOf(false) }
    var showColorRow by remember(block.id) { mutableStateOf(false) }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = cs.surface,
            shadowElevation = 6.dp,
            border = BorderStroke(1.dp, cs.outlineVariant),
            modifier = Modifier.testTag("floating_text_format_bar")
        ) {
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                // Font selector
                Box {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = cs.surfaceContainerLow,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { showFontMenu = true }
                            .testTag("format_font_dropdown")
                    ) {
                        Text(
                            text = block.fontChoice.label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                        )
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

                // Font size stepper
                IconButton(onClick = { onSizeDelta(-2f) }, modifier = Modifier.size(34.dp).testTag("format_size_minus")) {
                    Icon(Icons.Filled.Remove, contentDescription = "Decrease font size", modifier = Modifier.size(16.dp))
                }
                Text(
                    text = "${block.fontSize.takeIf { it.isFinite() }?.roundToInt() ?: 12}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
                IconButton(onClick = { onSizeDelta(2f) }, modifier = Modifier.size(34.dp).testTag("format_size_plus")) {
                    Icon(Icons.Filled.Add, contentDescription = "Increase font size", modifier = Modifier.size(16.dp))
                }

                // Color picker toggle
                IconButton(
                    onClick = { showColorRow = !showColorRow },
                    modifier = Modifier.size(36.dp).testTag("format_color_picker")
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Filled.FormatColorText, contentDescription = "Text color", modifier = Modifier.size(16.dp))
                        Box(Modifier.width(14.dp).height(3.dp).background(Color(block.colorArgb)))
                    }
                }

                FormatToggleIcon(Icons.Filled.FormatBold, "Bold", block.bold, "format_bold", onToggleBold)
                FormatToggleIcon(Icons.Filled.FormatItalic, "Italic", block.italic, "format_italic", onToggleItalic)
                FormatToggleIcon(Icons.Filled.FormatUnderlined, "Underline", block.underline, "format_underline", onToggleUnderline)

                val alignIcon = when (block.alignment) {
                    EditorTextAlignment.LEFT -> Icons.AutoMirrored.Filled.FormatAlignLeft
                    EditorTextAlignment.CENTER -> Icons.Filled.FormatAlignCenter
                    EditorTextAlignment.RIGHT -> Icons.AutoMirrored.Filled.FormatAlignRight
                }
                IconButton(onClick = onCycleAlignment, modifier = Modifier.size(36.dp).testTag("format_align")) {
                    Icon(alignIcon, contentDescription = "Alignment: ${block.alignment.label}", modifier = Modifier.size(18.dp))
                }

                // Edit text content button
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = cs.primaryContainer,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onEditText)
                        .testTag("format_edit_text_content")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(Icons.Filled.Edit, contentDescription = "Edit text", tint = cs.primary, modifier = Modifier.size(14.dp))
                        Text("Edit", style = MaterialTheme.typography.labelMedium, color = cs.primary, fontWeight = FontWeight.SemiBold)
                    }
                }

                IconButton(onClick = onDelete, modifier = Modifier.size(36.dp).testTag("format_delete_text")) {
                    Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete text block", tint = cs.error, modifier = Modifier.size(18.dp))
                }
            }
        }

        // Floating Color Swatch Popover (PDNob reference style)
        if (showColorRow) {
            Spacer(Modifier.height(6.dp))
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = cs.surface,
                shadowElevation = 6.dp,
                border = BorderStroke(1.dp, cs.outlineVariant)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    EditorColorPalette.textColors.forEach { (name, argb) ->
                        val selected = block.colorArgb == argb
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(Color(argb))
                                .border(
                                    width = if (selected) 2.5.dp else 1.dp,
                                    color = if (selected) cs.primary else cs.outlineVariant,
                                    shape = CircleShape
                                )
                                .clickable {
                                    onColorChange(argb)
                                    showColorRow = false
                                }
                                .testTag("text_color_${name.lowercase().replace(" ", "_")}")
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FloatingImageActionBar(
    image: EditableImageObject,
    onReplace: () -> Unit,
    onRotateLeft15: () -> Unit,
    onRotateRight15: () -> Unit,
    onRotate90: () -> Unit,
    onToggleLock: () -> Unit,
    onDelete: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = cs.surface,
        shadowElevation = 6.dp,
        border = BorderStroke(1.dp, cs.outlineVariant),
        modifier = Modifier.testTag("floating_image_action_bar")
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = cs.primaryContainer,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onReplace)
                    .testTag("image_replace_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(Icons.Filled.ImageSearch, contentDescription = "Replace image", tint = cs.primary, modifier = Modifier.size(16.dp))
                    Text("Replace", style = MaterialTheme.typography.labelMedium, color = cs.primary, fontWeight = FontWeight.SemiBold)
                }
            }
            IconButton(onClick = onRotateLeft15, modifier = Modifier.size(36.dp).testTag("image_rotate_left_15")) {
                Icon(Icons.AutoMirrored.Filled.RotateLeft, contentDescription = "Rotate left 15 degrees", modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onRotateRight15, modifier = Modifier.size(36.dp).testTag("image_rotate_right_15")) {
                Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = "Rotate right 15 degrees", modifier = Modifier.size(18.dp))
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = cs.surfaceContainerLow,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onRotate90)
                    .padding(horizontal = 7.dp, vertical = 6.dp)
                    .testTag("image_rotate_button")
            ) {
                Text("90°", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
            }
            IconButton(onClick = onToggleLock, modifier = Modifier.size(36.dp).testTag("image_aspect_lock_button")) {
                Icon(
                    if (image.lockAspectRatio) Icons.Filled.Lock else Icons.Filled.LockOpen,
                    contentDescription = if (image.lockAspectRatio) "Aspect ratio locked" else "Aspect ratio unlocked",
                    tint = if (image.lockAspectRatio) cs.primary else cs.onSurfaceVariant,
                    modifier = Modifier.size(17.dp)
                )
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(36.dp).testTag("image_delete_button")) {
                Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete image", tint = cs.error, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun FormatToggleIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    active: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) cs.primaryContainer else Color.Transparent)
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = if (active) cs.primary else cs.onSurface,
            modifier = Modifier.size(18.dp)
        )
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
        AnnotationTool.FREEHAND -> {
            val validPts = ann.freehandPoints.filter { (px, py) -> px.isFinite() && py.isFinite() }
            if (validPts.size >= 2) {
                val path = Path().apply {
                    validPts.forEachIndexed { idx, (px, py) ->
                        if (idx == 0) moveTo(px.coerceIn(0f, 1f) * size.width, py.coerceIn(0f, 1f) * size.height)
                        else lineTo(px.coerceIn(0f, 1f) * size.width, py.coerceIn(0f, 1f) * size.height)
                    }
                }
                drawPath(path, color = color, style = Stroke(width = strokePx, cap = StrokeCap.Round, join = StrokeJoin.Round))
            }
        }
        AnnotationTool.RECTANGLE -> drawRect(
            color = color,
            topLeft = Offset(x, y),
            size = Size(w, h.coerceAtLeast(28f)),
            style = Stroke(width = strokePx)
        )
        AnnotationTool.ARROW -> drawArrowShape(
            start = Offset(x, y),
            end = Offset((x + w).coerceAtMost((size.width - 8f).coerceAtLeast(x)), (y + h).coerceAtMost((size.height - 8f).coerceAtLeast(y))),
            color = color,
            strokeWidth = strokePx
        )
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
            color = Color(0xFF5146C7),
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
