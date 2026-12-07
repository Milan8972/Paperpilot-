package com.example.paperpilot.editor.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Circle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Comment
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FactCheck
import androidx.compose.material.icons.filled.GppBad
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Highlight
import androidx.compose.material.icons.filled.HorizontalRule
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.SaveAs
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.ViewModule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.paperpilot.data.local.BookmarkEntity
import com.example.ui.theme.PaperIndigo
import com.example.ui.theme.PastelAmberBg
import com.example.ui.theme.PastelBlueBg
import com.example.ui.theme.PastelIndigoBg
import com.example.ui.theme.PastelMintBg
import com.example.ui.theme.PastelPurpleBg
import com.example.ui.theme.PastelRoseBg
import com.example.ui.theme.PastelSkyBg
import com.example.ui.theme.PastelTealBg

/**
 * Acrobat-style 7-item Bottom Quick Toolbar rendered in full-screen Reading mode.
 */
@Composable
fun ViewerBottomQuickToolbar(
    onEditPdf: () -> Unit,
    onComment: () -> Unit,
    onHighlight: () -> Unit,
    onDraw: () -> Unit,
    onFillAndSign: () -> Unit,
    onExportPdf: () -> Unit,
    onMoreTools: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        shadowElevation = 6.dp,
        modifier = Modifier.fillMaxWidth().testTag("viewer_bottom_quick_toolbar")
    ) {
        Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ViewerQuickBarItem(Icons.Filled.Edit, "Edit PDF", "viewer_bar_edit", onEditPdf)
                ViewerQuickBarItem(Icons.Filled.Comment, "Comment", "viewer_bar_comment", onComment)
                ViewerQuickBarItem(Icons.Filled.Highlight, "Highlight", "viewer_bar_highlight", onHighlight)
                ViewerQuickBarItem(Icons.Filled.Draw, "Draw", "viewer_bar_draw", onDraw)
                ViewerQuickBarItem(Icons.Filled.FactCheck, "Fill & Sign", "viewer_bar_fill_sign", onFillAndSign)
                ViewerQuickBarItem(Icons.Filled.IosShare, "Export PDF", "viewer_bar_export", onExportPdf)
                ViewerQuickBarItem(Icons.Filled.MoreHoriz, "More tools", "viewer_bar_more_tools", onMoreTools)
            }
        }
    }
}

@Composable
private fun ViewerQuickBarItem(
    icon: ImageVector,
    label: String,
    testTag: String,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .testTag(testTag)
    ) {
        Icon(icon, contentDescription = label, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(21.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
    }
}

/**
 * Acrobat-style Fill & Sign Bottom Dock (matches uploaded Fill & Sign screenshot):
 * Expandable signature/initials panel ("Add signature +", "Add initials +") +
 * 7-item symbol stamping strip ([A], X, Check, Dot, Box, Line, Pen).
 */
@Composable
fun FillAndSignBottomDock(
    savedSignature: String,
    savedInitials: String,
    onOpenSignatureDialog: (isInitials: Boolean) -> Unit,
    onStampSavedSignature: (String) -> Unit,
    onStampSymbol: (symbolLabel: String, symbolGlyph: String) -> Unit
) {
    var showSignaturePanel by remember { mutableStateOf(true) }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 8.dp,
        shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        modifier = Modifier.fillMaxWidth().testTag("fill_sign_dock")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Grab handle to collapse/expand signature panel cleanly
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showSignaturePanel = !showSignaturePanel }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .width(38.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(MaterialTheme.colorScheme.outline)
                )
            }

            if (showSignaturePanel) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    DashedSignatureCard(
                        label = if (savedSignature.isNotBlank()) "Signature: $savedSignature (Tap to stamp)" else "Add signature",
                        isItalicSignature = savedSignature.isNotBlank(),
                        testTag = "fill_sign_add_signature",
                        onClick = {
                            if (savedSignature.isNotBlank()) onStampSavedSignature(savedSignature)
                            else onOpenSignatureDialog(false)
                        },
                        onEditClick = { onOpenSignatureDialog(false) }
                    )
                    DashedSignatureCard(
                        label = if (savedInitials.isNotBlank()) "Initials: $savedInitials (Tap to stamp)" else "Add initials",
                        isItalicSignature = savedInitials.isNotBlank(),
                        testTag = "fill_sign_add_initials",
                        onClick = {
                            if (savedInitials.isNotBlank()) onStampSavedSignature(savedInitials)
                            else onOpenSignatureDialog(true)
                        },
                        onEditClick = { onOpenSignatureDialog(true) }
                    )
                }
                Spacer(Modifier.height(6.dp))
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Bottom 7-symbol strip matching Acrobat Fill & Sign screenshot
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { onStampSymbol("Text", "Enter text") },
                    modifier = Modifier.testTag("fill_symbol_text")
                ) {
                    Icon(Icons.Filled.TextFields, contentDescription = "Stamp text")
                }
                IconButton(
                    onClick = { onStampSymbol("Cross", "X") },
                    modifier = Modifier.testTag("fill_symbol_cross")
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Stamp cross")
                }
                IconButton(
                    onClick = { onStampSymbol("Checkmark", "✓") },
                    modifier = Modifier.testTag("fill_symbol_check")
                ) {
                    Icon(Icons.Filled.Check, contentDescription = "Stamp checkmark")
                }
                IconButton(
                    onClick = { onStampSymbol("Dot", "•") },
                    modifier = Modifier.testTag("fill_symbol_dot")
                ) {
                    Icon(Icons.Filled.Circle, contentDescription = "Stamp dot", modifier = Modifier.size(12.dp))
                }
                IconButton(
                    onClick = { onStampSymbol("Box", "□") },
                    modifier = Modifier.testTag("fill_symbol_box")
                ) {
                    Icon(Icons.Filled.CheckBoxOutlineBlank, contentDescription = "Stamp box")
                }
                IconButton(
                    onClick = { onStampSymbol("Line", "________") },
                    modifier = Modifier.testTag("fill_symbol_line")
                ) {
                    Icon(Icons.Filled.HorizontalRule, contentDescription = "Stamp line")
                }
                IconButton(
                    onClick = { onOpenSignatureDialog(false) },
                    modifier = Modifier.testTag("fill_symbol_pen")
                ) {
                    Icon(Icons.Filled.Draw, contentDescription = "Create signature", tint = PaperIndigo)
                }
            }
        }
    }
}

@Composable
private fun DashedSignatureCard(
    label: String,
    isItalicSignature: Boolean,
    testTag: String,
    onClick: () -> Unit,
    onEditClick: () -> Unit
) {
    val borderColor = MaterialTheme.colorScheme.outline
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            drawRoundRect(
                color = borderColor,
                style = Stroke(
                    width = 3f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), 0f)
                ),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(24f, 24f)
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .align(Alignment.Center),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                fontStyle = if (isItalicSignature) FontStyle.Italic else FontStyle.Normal,
                fontWeight = if (isItalicSignature) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = onEditClick, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Filled.Add, contentDescription = "Create or edit", modifier = Modifier.size(20.dp))
            }
        }
    }
}

/**
 * Dialog to type or draw a signature / initials for Fill & Sign.
 */
@Composable
fun CreateSignatureOrInitialsDialog(
    isInitials: Boolean,
    initialValue: String,
    onDismiss: () -> Unit,
    onSaveAndStamp: (String) -> Unit
) {
    var mode by remember { mutableIntStateOf(0) } // 0: Type, 1: Draw
    var typedValue by remember { mutableStateOf(initialValue) }
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var currentStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isInitials) "Create Initials" else "Create Signature") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = mode == 0, onClick = { mode = 0 }, label = { Text("Type") })
                    FilterChip(selected = mode == 1, onClick = { mode = 1 }, label = { Text("Draw") })
                }
                if (mode == 0) {
                    OutlinedTextField(
                        value = typedValue,
                        onValueChange = { typedValue = it },
                        label = { Text(if (isInitials) "Initials (e.g. M.P.)" else "Full Signature Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("signature_text_input")
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(140.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.White)
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
                            .pointerInput(Unit) {
                                detectDragGestures(
                                    onDragStart = { pos -> currentStroke = listOf(pos) },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        currentStroke = currentStroke + change.position
                                    },
                                    onDragEnd = {
                                        if (currentStroke.size > 1) strokes.add(currentStroke)
                                        currentStroke = emptyList()
                                    }
                                )
                            }
                    ) {
                        Canvas(modifier = Modifier.matchParentSize()) {
                            (strokes + listOf(currentStroke)).forEach { pts ->
                                if (pts.size > 1) {
                                    val path = Path().apply {
                                        moveTo(pts.first().x, pts.first().y)
                                        pts.drop(1).forEach { lineTo(it.x, it.y) }
                                    }
                                    drawPath(
                                        path = path,
                                        color = Color(0xFF1E3A8A),
                                        style = Stroke(width = 6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                                    )
                                }
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Sign with your finger above", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton(onClick = { strokes.clear() }) { Text("Clear") }
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            Button(
                onClick = {
                    val textToStamp = typedValue.trim().ifBlank {
                        if (isInitials) "PP" else "Signed via PaperPilot"
                    }
                    onSaveAndStamp(textToStamp)
                    onDismiss()
                },
                modifier = Modifier.testTag("signature_confirm_button")
            ) {
                Text("Save & Stamp")
            }
        }
    )
}

private data class MoreToolGridItem(
    val id: String,
    val label: String,
    val group: String,
    val icon: ImageVector,
    val tileBg: Color,
    val iconTint: Color
)

/**
 * Acrobat-style expandable/scrollable "More Tools" ModalBottomSheet over the PDF Viewer.
 * Dismissing restores 100% full-screen document height immediately.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewerMoreToolsSheet(
    onDismiss: () -> Unit,
    onAction: (String) -> Unit
) {
    val tabs = remember { listOf("Quick", "All", "Read", "Edit", "Convert", "AI tools") }
    var selectedTab by remember { mutableStateOf("Quick") }

    val allItems = remember {
        listOf(
            MoreToolGridItem("EDIT", "Edit PDF", "Edit", Icons.Filled.Edit, PastelRoseBg, Color(0xFFE11D48)),
            MoreToolGridItem("COMMENT", "Comment", "Edit", Icons.Filled.Comment, PastelBlueBg, Color(0xFF2563EB)),
            MoreToolGridItem("FILL_SIGN", "Fill & Sign", "Edit", Icons.Filled.Draw, PastelIndigoBg, Color(0xFF4F46E5)),
            MoreToolGridItem("ORGANIZE", "Organize\npages", "Edit", Icons.Filled.ViewModule, PastelMintBg, Color(0xFF059669)),
            MoreToolGridItem("EXPORT", "Export PDF", "Convert", Icons.Filled.IosShare, PastelAmberBg, Color(0xFFD97706)),
            MoreToolGridItem("COMPRESS", "Compress\nPDF", "Convert", Icons.Filled.Compress, PastelSkyBg, Color(0xFF0284C7)),
            MoreToolGridItem("MERGE", "Combine\nfiles", "Edit", Icons.Filled.MergeType, PastelPurpleBg, Color(0xFF7C3AED)),
            MoreToolGridItem("SPLIT", "Split PDF", "Edit", Icons.Filled.GridView, PastelTealBg, Color(0xFF0D9488)),
            MoreToolGridItem("OCR", "Run OCR", "Convert", Icons.Filled.DocumentScanner, PastelSkyBg, Color(0xFF0284C7)),
            MoreToolGridItem("PROTECT", "Protect\nPDF", "Edit", Icons.Filled.Lock, PastelRoseBg, Color(0xFFDC2626)),
            MoreToolGridItem("REDACT", "Redact\nPDF", "Edit", Icons.Filled.GppBad, PastelAmberBg, Color(0xFFB45309)),
            MoreToolGridItem("FORMS", "Fillable\nForms", "Edit", Icons.Filled.FactCheck, PastelIndigoBg, Color(0xFF4338CA)),
            MoreToolGridItem("COMPARE", "Compare\nPDFs", "Read", Icons.Filled.Compare, PastelMintBg, Color(0xFF059669)),
            MoreToolGridItem("READ_ALOUD", "Read\nAloud", "Read", Icons.AutoMirrored.Filled.VolumeUp, PastelBlueBg, Color(0xFF2563EB)),
            MoreToolGridItem("DARK_READ", "Dark\nReading", "Read", Icons.Filled.DarkMode, PastelIndigoBg, Color(0xFF1F2937)),
            MoreToolGridItem("ASK_AI", "Ask AI\nAssistant", "AI tools", Icons.Filled.AutoAwesome, PastelPurpleBg, Color(0xFF7C3AED))
        )
    }

    val visible = remember(selectedTab) {
        when (selectedTab) {
            "Quick" -> allItems.take(8)
            "All" -> allItems
            else -> allItems.filter { it.group == selectedTab }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp)
                .testTag("viewer_more_tools_sheet")
        ) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(tabs) { tab ->
                    val selected = selectedTab == tab
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clickable { selectedTab = tab }
                            .padding(vertical = 6.dp)
                    ) {
                        Text(
                            text = tab,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(4.dp))
                        Box(
                            modifier = Modifier
                                .width(28.dp)
                                .height(2.5.dp)
                                .background(if (selected) MaterialTheme.colorScheme.onSurface else Color.Transparent)
                        )
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp)
            ) {
                items(visible, key = { it.id }) { item ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .clickable {
                                onDismiss()
                                onAction(item.id)
                            }
                            .testTag("more_tool_${item.id.lowercase()}")
                    ) {
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(item.tileBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(item.icon, contentDescription = item.label, tint = item.iconTint, modifier = Modifier.size(22.dp))
                        }
                        Text(
                            text = item.label,
                            style = MaterialTheme.typography.labelSmall,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/**
 * Acrobat-style Overflow (⋮) Bottom Sheet matching the uploaded viewer menu screenshot.
 * Zero crowns, zero paywalls, zero PDF Spaces.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewerOverflowSheet(
    fileName: String,
    isStarred: Boolean,
    darkReadingMode: Boolean,
    bookmarksCount: Int,
    onDismiss: () -> Unit,
    onPrint: () -> Unit,
    onToggleStar: () -> Unit,
    onToggleDarkReading: () -> Unit,
    onOpenPages: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onAddBookmark: () -> Unit,
    onEditPdf: () -> Unit,
    onExportAs: () -> Unit,
    onCompressPdf: () -> Unit,
    onCombineFiles: () -> Unit,
    onSetPassword: () -> Unit,
    onReadAloud: () -> Unit,
    onAskAi: () -> Unit,
    onSaveCopy: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 24.dp)
                .testTag("viewer_overflow_sheet")
        ) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(fileName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("PDF Document", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Row {
                        IconButton(onClick = { onDismiss(); onPrint() }) {
                            Icon(Icons.Filled.Print, contentDescription = "Print")
                        }
                        IconButton(onClick = { onToggleStar() }) {
                            Icon(
                                if (isStarred) Icons.Filled.Star else Icons.Filled.StarBorder,
                                contentDescription = "Star",
                                tint = if (isStarred) Color(0xFFF59E0B) else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }

            item {
                OverflowSheetRow(Icons.Filled.DarkMode, if (darkReadingMode) "Light Reading View" else "Dark Reading View") { onDismiss(); onToggleDarkReading() }
                OverflowSheetRow(Icons.Filled.ViewModule, "Pages & Organize") { onDismiss(); onOpenPages() }
                OverflowSheetRow(Icons.Filled.Bookmarks, "Bookmarks ($bookmarksCount)") { onDismiss(); onOpenBookmarks() }
                OverflowSheetRow(Icons.Filled.BookmarkAdd, "Add bookmark") { onDismiss(); onAddBookmark() }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                OverflowSheetRow(Icons.Filled.Edit, "Edit PDF") { onDismiss(); onEditPdf() }
                OverflowSheetRow(Icons.Filled.IosShare, "Export as…") { onDismiss(); onExportAs() }
                OverflowSheetRow(Icons.Filled.Compress, "Compress PDF") { onDismiss(); onCompressPdf() }
                OverflowSheetRow(Icons.Filled.MergeType, "Combine files") { onDismiss(); onCombineFiles() }
                OverflowSheetRow(Icons.Filled.Lock, "Set password") { onDismiss(); onSetPassword() }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                OverflowSheetRow(Icons.AutoMirrored.Filled.VolumeUp, "Read aloud") { onDismiss(); onReadAloud() }
                OverflowSheetRow(Icons.Filled.AutoAwesome, "Ask AI Assistant") { onDismiss(); onAskAi() }
                OverflowSheetRow(Icons.Filled.SaveAs, "Save a copy") { onDismiss(); onSaveCopy() }
            }
        }
    }
}

@Composable
private fun OverflowSheetRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Icon(icon, contentDescription = label, tint = MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(21.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewerBookmarksSheet(
    bookmarks: List<BookmarkEntity>,
    onDismiss: () -> Unit,
    onSelectPage: (Int) -> Unit,
    onDeleteBookmark: (Long) -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surface) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text("Bookmarks", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(10.dp))
            if (bookmarks.isEmpty()) {
                Text("No bookmarks added for this document yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                bookmarks.forEach { bm ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onDismiss(); onSelectPage(bm.pageIndex) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(bm.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                            Text("Page ${bm.pageIndex + 1}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { onDeleteBookmark(bm.id) }) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete bookmark")
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
    }
}
