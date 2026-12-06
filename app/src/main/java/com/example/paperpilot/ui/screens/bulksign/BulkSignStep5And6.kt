package com.example.paperpilot.ui.screens.bulksign

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.paperpilot.domain.model.BulkSignFileStatus
import com.example.paperpilot.domain.model.BulkSignItemResult
import com.example.paperpilot.domain.model.BulkSignPdfItem
import com.example.paperpilot.domain.model.SignaturePlacementConfig
import com.example.paperpilot.engine.PdfEngineCore
import com.example.ui.theme.PaperIndigo
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusCrimson
import com.example.ui.theme.StatusEmerald
import java.io.File
import kotlin.math.roundToInt

/**
 * Screen 5: Bulk Processing Dashboard (Progress, Per-File Status, Cancel & Retry Failed)
 */
@Composable
fun BulkSignProcessingStep(
    selectedPdfs: List<BulkSignPdfItem>,
    activeSignature: Bitmap?,
    globalPlacement: SignaturePlacementConfig,
    isRunning: Boolean,
    progress: Float,
    statusLabel: String,
    results: List<BulkSignItemResult>,
    onStartSigning: () -> Unit,
    onCancelSigning: () -> Unit,
    onRetryFailed: () -> Unit,
    onViewCompleted: () -> Unit
) {
    val succeededCount = results.count { it.status == BulkSignFileStatus.SUCCESS }
    val failedCount = results.count { it.status == BulkSignFileStatus.FAILED }
    val customCount = selectedPdfs.count { it.customPlacement != null }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .testTag("bulk_sign_step_5"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "5. Bulk Signature Processing",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )

        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TransparencyCheckerboardPreview(
                        bitmap = activeSignature,
                        emptyHint = "No Sig",
                        modifier = Modifier.size(width = 92.dp, height = 50.dp)
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "${selectedPdfs.size} PDF Document(s) Queued",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Position: ${globalPlacement.preset.label} · Target: ${globalPlacement.pageTarget.label}" +
                                if (customCount > 0) " · $customCount custom override(s)" else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (isRunning || results.isNotEmpty()) {
                    LinearProgressIndicator(
                        progress = { progress.coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = statusLabel.ifBlank { "Ready to sign" },
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "${(progress * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = PaperIndigo
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (isRunning) {
                        OutlinedButton(
                            onClick = onCancelSigning,
                            modifier = Modifier.fillMaxWidth().testTag("bulk_cancel_signing_button")
                        ) {
                            Icon(Icons.Filled.Cancel, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("Cancel Batch Safely")
                        }
                    } else {
                        Button(
                            onClick = onStartSigning,
                            enabled = selectedPdfs.isNotEmpty() && activeSignature != null,
                            modifier = Modifier.weight(1f).testTag("bulk_start_signing_button")
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(6.dp))
                            Text(if (results.isEmpty()) "Sign All PDFs" else "Run Again")
                        }
                        if (failedCount > 0) {
                            OutlinedButton(
                                onClick = onRetryFailed,
                                modifier = Modifier.weight(1f).testTag("bulk_retry_failed_button")
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(4.dp))
                                Text("Retry Failed ($failedCount)")
                            }
                        }
                    }
                }

                if (!isRunning && succeededCount > 0) {
                    Button(
                        onClick = onViewCompleted,
                        modifier = Modifier.fillMaxWidth().testTag("bulk_go_completed_button")
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("View & Download $succeededCount Signed PDF(s)")
                    }
                }
            }
        }

        // Per-file status list
        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 16.dp)
        ) {
            if (results.isEmpty()) {
                items(selectedPdfs, key = { it.filePath }) { pdf ->
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Filled.HourglassTop, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(pdf.displayName, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    pdf.validationError ?: "Ready · ${pdf.pageCount} page(s) · ${PdfEngineCore.formatBytes(pdf.fileSizeBytes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (pdf.validationError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            } else {
                items(results, key = { it.sourcePath }) { res ->
                    val statusColor = when (res.status) {
                        BulkSignFileStatus.SUCCESS -> StatusEmerald
                        BulkSignFileStatus.FAILED -> StatusCrimson
                        BulkSignFileStatus.PROCESSING -> PaperIndigo
                        BulkSignFileStatus.PENDING -> StatusAmber
                    }
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, statusColor.copy(alpha = 0.5f))
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            when (res.status) {
                                BulkSignFileStatus.PROCESSING ->
                                    CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                                BulkSignFileStatus.SUCCESS ->
                                    Icon(Icons.Filled.CheckCircle, contentDescription = "Signed", tint = StatusEmerald)
                                BulkSignFileStatus.FAILED ->
                                    Icon(Icons.Filled.ErrorOutline, contentDescription = "Failed", tint = StatusCrimson)
                                BulkSignFileStatus.PENDING ->
                                    Icon(Icons.Filled.HourglassTop, contentDescription = "Pending", tint = StatusAmber)
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = res.sourceName,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Surface(color = statusColor.copy(alpha = 0.14f), shape = RoundedCornerShape(6.dp)) {
                                        Text(
                                            text = res.status.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = statusColor,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                                Text(
                                    text = res.message,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Screen 6: Completed Documents & Download (Individual PDF Save/Open/Share + Download All ZIP)
 */
@Composable
fun BulkSignCompletedStep(
    succeededResults: List<BulkSignItemResult>,
    failedCount: Int,
    exportedZipFile: File?,
    isExportingZip: Boolean,
    onExportAllZipToDevice: () -> Unit,
    onShareZipArchive: () -> Unit,
    onOpenSignedPdf: (String) -> Unit,
    onSaveIndividualPdf: (File) -> Unit,
    onShareFile: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .testTag("bulk_sign_step_6"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "6. Completed Signed Documents",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )

        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, StatusEmerald.copy(alpha = 0.6f))
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Filled.VerifiedUser, contentDescription = null, tint = StatusEmerald)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${succeededResults.size} Signed PDF(s) Ready",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Saved as new copies in PaperPilot. Original source PDFs were untouched." +
                                if (failedCount > 0) " ($failedCount file(s) failed in Step 5.)" else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Button(
                        onClick = onExportAllZipToDevice,
                        enabled = succeededResults.isNotEmpty() && !isExportingZip,
                        modifier = Modifier.weight(1f).testTag("bulk_export_zip_button")
                    ) {
                        Icon(Icons.Filled.FolderZip, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text(if (isExportingZip) "Packing ZIP…" else "Download All (ZIP)")
                    }
                    OutlinedButton(
                        onClick = onShareZipArchive,
                        enabled = succeededResults.isNotEmpty() && !isExportingZip,
                        modifier = Modifier.weight(1f).testTag("bulk_share_zip_button")
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("Share ZIP")
                    }
                }
                if (exportedZipFile != null && exportedZipFile.exists()) {
                    Text(
                        text = "Last ZIP bundle: ${exportedZipFile.name} (${PdfEngineCore.formatBytes(exportedZipFile.length())})",
                        style = MaterialTheme.typography.labelSmall,
                        color = StatusEmerald
                    )
                }
            }
        }

        if (succeededResults.isEmpty()) {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Run bulk signature processing in Step 5 to generate signed PDFs for download.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(18.dp)
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                items(succeededResults, key = { it.outputFile?.absolutePath ?: it.sourcePath }) { res ->
                    val outFile = res.outputFile ?: return@items
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = outFile.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${PdfEngineCore.formatBytes(outFile.length())} · Pages signed: ${res.pagesSigned.joinToString(", ")}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = StatusEmerald)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { onOpenSignedPdf(outFile.absolutePath) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.size(4.dp))
                                    Text("Open")
                                }
                                OutlinedButton(
                                    onClick = { onSaveIndividualPdf(outFile) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.size(4.dp))
                                    Text("Save As")
                                }
                                OutlinedButton(
                                    onClick = { onShareFile(outFile.absolutePath) },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.size(4.dp))
                                    Text("Share")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
