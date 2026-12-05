package com.example.paperpilot.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CompareArrows
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.BatchPrediction
import androidx.compose.material.icons.filled.CallSplit
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.ContentPasteSearch
import androidx.compose.material.icons.filled.DashboardCustomize
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.DynamicForm
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Transform
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.paperpilot.domain.model.PdfToolId
import com.example.paperpilot.domain.model.ProcessingOutcome
import com.example.paperpilot.domain.model.SubscriptionTier
import com.example.paperpilot.domain.model.ToolCategory
import com.example.paperpilot.engine.PdfEngineCore
import com.example.ui.theme.PaperAccent
import com.example.ui.theme.PaperDeepNavy
import com.example.ui.theme.PaperIndigo
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.ToolCyan
import com.example.ui.theme.ToolRose
import com.example.ui.theme.ToolTeal
import com.example.ui.theme.ToolViolet

fun toolIconFor(id: PdfToolId): ImageVector = when (id) {
    PdfToolId.PDF_READER -> Icons.AutoMirrored.Filled.MenuBook
    PdfToolId.PDF_EDITOR -> Icons.Filled.Edit
    PdfToolId.ANNOTATE_PDF -> Icons.Filled.EditNote
    PdfToolId.ORGANIZE_PAGES -> Icons.Filled.Layers
    PdfToolId.MERGE_PDF -> Icons.Filled.MergeType
    PdfToolId.SPLIT_PDF -> Icons.Filled.CallSplit
    PdfToolId.COMPRESS_PDF -> Icons.Filled.Compress
    PdfToolId.CONVERT_PDF -> Icons.Filled.Transform
    PdfToolId.SCAN_TO_PDF -> Icons.Filled.DocumentScanner
    PdfToolId.OCR_PDF -> Icons.Filled.ContentPasteSearch
    PdfToolId.FILL_AND_SIGN -> Icons.Filled.Draw
    PdfToolId.BULK_SIGN -> Icons.Filled.Draw
    PdfToolId.CREATE_FORM -> Icons.Filled.DynamicForm
    PdfToolId.PROTECT_PDF -> Icons.Filled.Lock
    PdfToolId.REDACT_PDF -> Icons.Filled.PrivacyTip
    PdfToolId.WATERMARK_DESIGN -> Icons.Filled.AutoFixHigh
    PdfToolId.COMPARE_PDF -> Icons.AutoMirrored.Filled.CompareArrows
    PdfToolId.AI_ASSISTANT -> Icons.Filled.AutoAwesome
    PdfToolId.LOCAL_FILES -> Icons.Filled.FolderOpen
    PdfToolId.BATCH_PROCESS -> Icons.Filled.BatchPrediction
    PdfToolId.PDF_TEMPLATES -> Icons.Filled.DashboardCustomize
    PdfToolId.IMAGE_TOOLS -> Icons.Filled.Image
    PdfToolId.CLOUD_COLLAB -> Icons.Filled.CloudDone
}

fun categoryColorFor(category: ToolCategory): Color = when (category) {
    ToolCategory.VIEW_EDIT -> PaperIndigo
    ToolCategory.ORGANIZE -> ToolCyan
    ToolCategory.CONVERT_SCAN -> ToolTeal
    ToolCategory.FORMS_SECURITY -> ToolRose
    ToolCategory.AI_COLLAB -> ToolViolet
}

@Composable
fun TierBadgeChip(tier: SubscriptionTier, modifier: Modifier = Modifier) {
    val (bg, fg) = when (tier) {
        SubscriptionTier.FREE -> StatusEmerald.copy(alpha = 0.14f) to StatusEmerald
        SubscriptionTier.PREMIUM -> PaperIndigo.copy(alpha = 0.14f) to PaperIndigo
        SubscriptionTier.AI_ADDON -> PaperAccent.copy(alpha = 0.18f) to PaperAccent
    }
    Surface(
        modifier = modifier,
        color = bg,
        shape = RoundedCornerShape(6.dp)
    ) {
        Text(
            text = tier.label,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}

@Composable
fun ProcessingOverlayDialog(
    progress: Float,
    label: String,
    onCancel: () -> Unit
) {
    AlertDialog(
        onDismissRequest = {},
        icon = {
            Icon(
                imageVector = Icons.Filled.Description,
                contentDescription = "Processing PDF",
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = { Text("Processing Document", style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(label.ifBlank { "Executing safe PDF pipeline..." }, style = MaterialTheme.typography.bodyMedium)
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0.05f, 1f) },
                    modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
                )
                Text(
                    "Original file remains untouched until you explicitly save or overwrite.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onCancel, modifier = Modifier.testTag("cancel_processing_button")) {
                Text("Cancel Safely")
            }
        }
    )
}

@Composable
fun OutcomeSummaryDialog(
    outcome: ProcessingOutcome,
    onDismiss: () -> Unit,
    onShareFile: ((String) -> Unit)? = null
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = if (outcome.success) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                contentDescription = if (outcome.success) "Success" else "Error",
                tint = if (outcome.success) StatusEmerald else MaterialTheme.colorScheme.error,
                modifier = Modifier.size(32.dp)
            )
        },
        title = {
            Text(outcome.operationName, style = MaterialTheme.typography.titleLarge)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(outcome.message, style = MaterialTheme.typography.bodyMedium)
                if (outcome.inputBytes > 0L && outcome.outputBytes > 0L) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text("Before", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(PdfEngineCore.formatBytes(outcome.inputBytes), style = MaterialTheme.typography.labelLarge)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("After", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(PdfEngineCore.formatBytes(outcome.outputBytes), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
                if (outcome.verified && outcome.success) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Filled.VerifiedUser, contentDescription = "Verified", tint = StatusEmerald, modifier = Modifier.size(16.dp))
                        Text("Output validated & temporary files cleared", style = MaterialTheme.typography.labelMedium, color = StatusEmerald)
                    }
                }
                if (outcome.limitations.isNotEmpty()) {
                    Surface(
                        color = StatusAmber.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Filled.WarningAmber, contentDescription = "Note", tint = StatusAmber, modifier = Modifier.size(16.dp))
                                Text("Technical Notes", style = MaterialTheme.typography.labelLarge, color = StatusAmber)
                            }
                            outcome.limitations.forEach { note ->
                                Text("• $note", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        },
        dismissButton = {
            if (outcome.success && outcome.outputFile != null && onShareFile != null) {
                OutlinedButton(onClick = { onShareFile(outcome.outputFile.absolutePath) }) {
                    Text("Share / Export")
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss, modifier = Modifier.testTag("outcome_ok_button")) {
                Text("Done")
            }
        }
    )
}

@Composable
fun ExplicitConsentDialog(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(Icons.Filled.Security, contentDescription = "Privacy Consent", tint = PaperIndigo, modifier = Modifier.size(30.dp))
        },
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(body, style = MaterialTheme.typography.bodyMedium)
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        "Local-First Guarantee: No document leaves your device unless you tap '$confirmLabel'.",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Keep Local") }
        },
        confirmButton = {
            Button(onClick = onConfirm, modifier = Modifier.testTag("confirm_consent_button")) {
                Text(confirmLabel)
            }
        }
    )
}

/**
 * Interactive touch signature & freehand pad that exports a transparent ink Bitmap.
 */
@Composable
fun SignaturePadCard(
    modifier: Modifier = Modifier,
    label: String = "Draw Signature (Touch Input)",
    onSignatureReady: (Bitmap?) -> Unit
) {
    var strokes by remember { mutableStateOf<List<List<Offset>>>(emptyList()) }
    var activeStroke by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var canvasWidth by remember { mutableStateOf(600f) }
    var canvasHeight by remember { mutableStateOf(200f) }

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(label, style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = {
                        strokes = emptyList()
                        activeStroke = emptyList()
                        onSignatureReady(null)
                    }) { Text("Clear") }
                    Button(
                        onClick = {
                            if (strokes.isNotEmpty()) {
                                onSignatureReady(renderStrokesToBitmap(strokes, canvasWidth.toInt().coerceAtLeast(300), canvasHeight.toInt().coerceAtLeast(120)))
                            }
                        },
                        enabled = strokes.isNotEmpty(),
                        modifier = Modifier.testTag("capture_signature_button")
                    ) { Text("Use Signature") }
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp))
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp)
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { offset ->
                                    activeStroke = listOf(offset)
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    activeStroke = activeStroke + change.position
                                },
                                onDragEnd = {
                                    if (activeStroke.size >= 2) {
                                        strokes = strokes + listOf(activeStroke)
                                    }
                                    activeStroke = emptyList()
                                }
                            )
                        }
                ) {
                    canvasWidth = size.width
                    canvasHeight = size.height
                    // Baseline signature guide
                    drawLine(
                        color = Color(0xFFD6DAE8),
                        start = Offset(24f, size.height - 28f),
                        end = Offset(size.width - 24f, size.height - 28f),
                        strokeWidth = 2f
                    )
                    (strokes + listOf(activeStroke)).forEach { pts ->
                        if (pts.size >= 2) {
                            val path = Path().apply {
                                moveTo(pts[0].x, pts[0].y)
                                for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
                            }
                            drawPath(
                                path = path,
                                color = PaperDeepNavy,
                                style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun renderStrokesToBitmap(strokes: List<List<Offset>>, width: Int, height: Int): Bitmap {
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bmp)
    canvas.drawColor(AndroidColor.TRANSPARENT)
    val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        color = AndroidColor.rgb(23, 17, 63)
        style = AndroidPaint.Style.STROKE
        strokeWidth = 6f
        strokeCap = AndroidPaint.Cap.ROUND
        strokeJoin = AndroidPaint.Join.ROUND
    }
    strokes.forEach { pts ->
        if (pts.size >= 2) {
            val path = AndroidPath().apply {
                moveTo(pts[0].x, pts[0].y)
                for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
            }
            canvas.drawPath(path, paint)
        }
    }
    return bmp
}

@Composable
fun SectionHeaderRow(title: String, subtitle: String? = null, trailing: @Composable (() -> Unit)? = null) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (subtitle != null) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        trailing?.invoke()
    }
}

@Composable
fun ToolIconBadge(tool: PdfToolId, modifier: Modifier = Modifier) {
    val accent = categoryColorFor(tool.category)
    Box(
        modifier = modifier
            .size(40.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(accent.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = toolIconFor(tool),
            contentDescription = tool.title,
            tint = accent,
            modifier = Modifier.size(22.dp)
        )
    }
}
