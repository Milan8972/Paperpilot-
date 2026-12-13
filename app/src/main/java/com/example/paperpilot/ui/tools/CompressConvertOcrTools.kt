package com.example.paperpilot.ui.tools

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.paperpilot.data.local.LocalDocumentEntity
import com.example.paperpilot.domain.model.CompressionPreset
import com.example.paperpilot.engine.PdfEngineCore
import com.example.paperpilot.ui.viewmodel.WorkspaceUiState
import com.example.ui.theme.PaperIndigo
import com.example.ui.theme.StatusCrimson
import com.example.ui.theme.StatusEmerald

/** Tool 7: Compress & Repair PDF — Exact Reference Tool #7 radio cards + size delta + integrity repair */
@Composable
fun CompressRepairTool(
    documents: List<LocalDocumentEntity>,
    workspace: WorkspaceUiState,
    onCompress: (String, CompressionPreset, Int, Int?) -> Unit,
    onRepairValidate: (String) -> Unit,
    onOpenDocument: (String) -> Unit
) {
    var selectedDoc by remember(documents, workspace.activeDocPath) {
        mutableStateOf(documents.firstOrNull { it.filePath == workspace.activeDocPath } ?: documents.firstOrNull())
    }
    var preset by remember { mutableStateOf(CompressionPreset.STANDARD) }
    var customQuality by remember { mutableIntStateOf(78) }
    var targetKbText by remember { mutableStateOf("") }

    val presetRows = remember {
        listOf(
            Triple(CompressionPreset.HIGH, "Small File (High Compression)", "Strong image optimization for sharing & email"),
            Triple(CompressionPreset.STANDARD, "Balanced (Recommended)", "Balanced crisp text & reduced file size"),
            Triple(CompressionPreset.CUSTOM, "High Quality / Custom", "Fine-tune JPEG quality & target KB")
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DocumentSelectorChips("1. Select PDF", documents, selectedDoc?.filePath) { selectedDoc = it }

        if (selectedDoc != null) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                presetRows.forEach { (item, title, sub) ->
                    val selected = preset == item
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) PaperIndigo.copy(alpha = 0.10f) else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.2.dp, if (selected) PaperIndigo else MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                preset = item
                                customQuality = if (item == CompressionPreset.CUSTOM) 88 else item.jpegQuality
                            }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = selected, onClick = {
                                preset = item
                                customQuality = if (item == CompressionPreset.CUSTOM) 88 else item.jpegQuality
                            })
                            Column {
                                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            Text("Image Quality: $customQuality% · Source Size: ${PdfEngineCore.formatBytes(selectedDoc!!.fileSizeBytes)}", style = MaterialTheme.typography.labelMedium)
            Slider(
                value = customQuality.toFloat(),
                onValueChange = { customQuality = it.toInt(); preset = CompressionPreset.CUSTOM },
                valueRange = 25f..92f
            )

            OutlinedTextField(
                value = targetKbText,
                onValueChange = { targetKbText = it.filter(Char::isDigit) },
                label = { Text("Optional Target File Size (KB)") },
                placeholder = { Text("e.g. 250") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = { onCompress(selectedDoc!!.filePath, preset, customQuality, targetKbText.toIntOrNull()) },
                modifier = Modifier.fillMaxWidth().testTag("execute_compress_button"),
                shape = RoundedCornerShape(14.dp)
            ) { Text("Compress PDF") }

            HorizontalDivider()

            Text("PDF Integrity Check & Repair", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            OutlinedButton(
                onClick = { onRepairValidate(selectedDoc!!.filePath) },
                modifier = Modifier.fillMaxWidth().testTag("validate_repair_button")
            ) { Text("Validate Structure & Attempt Repair") }

            workspace.lastIntegrityReport?.let { report ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            if (report.validHeader) "Valid %PDF Header • ${report.pageCount} page(s)" else "Header Anomaly Detected",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        if (report.issuesFound.isEmpty()) {
                            Text("No structural issues found.", style = MaterialTheme.typography.bodySmall, color = StatusEmerald)
                        } else {
                            report.issuesFound.forEach { issue -> Text("• $issue", style = MaterialTheme.typography.bodySmall) }
                        }
                        report.repairedFile?.let { repaired ->
                            TextButton(onClick = { onOpenDocument(repaired.absolutePath) }) {
                                Text("Open Repaired Copy (${repaired.name})")
                            }
                        }
                    }
                }
            }
        }
    }
}


/** Tool 10: OCR Recognition — Exact Reference Tool #10 with Language selector, Make searchable PDF & Extract text (TXT) checkboxes */
@Composable
fun OcrRecognitionTool(
    documents: List<LocalDocumentEntity>,
    workspace: WorkspaceUiState,
    onRunOcr: (String, String, Boolean, Boolean) -> Unit,
    onOpenDocument: (String) -> Unit
) {
    var selectedDoc by remember(documents, workspace.activeDocPath) {
        mutableStateOf(documents.firstOrNull { it.filePath == workspace.activeDocPath } ?: documents.firstOrNull())
    }
    val languages = listOf("English", "Spanish", "French", "German", "Portuguese")
    var selectedLang by remember { mutableStateOf(languages.first()) }
    var createSearchable by remember { mutableStateOf(true) }
    var extractTxt by remember { mutableStateOf(true) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DocumentSelectorChips("1. Select Scanned or Image PDF", documents, selectedDoc?.filePath) { selectedDoc = it }

        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("OCR Language", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(languages) { lang ->
                        FilterChip(selected = selectedLang == lang, onClick = { selectedLang = lang }, label = { Text(lang) })
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clickable { createSearchable = !createSearchable }
                ) {
                    Checkbox(checked = createSearchable, onCheckedChange = { createSearchable = it })
                    Column {
                        Text("Make searchable PDF", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text("Overlays invisible selectable text while preserving original page scans.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().clickable { extractTxt = !extractTxt }
                ) {
                    Checkbox(checked = extractTxt, onCheckedChange = { extractTxt = it })
                    Column {
                        Text("Extract text (TXT)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text("Saves recognized text to a standalone .txt file in PaperPilot exports.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Button(
                    onClick = { selectedDoc?.let { onRunOcr(it.filePath, "$selectedLang (On-Device)", createSearchable, extractTxt) } },
                    enabled = selectedDoc != null,
                    modifier = Modifier.fillMaxWidth().testTag("run_ocr_button"),
                    shape = RoundedCornerShape(14.dp)
                ) { Text("Run OCR") }
            }
        }

        workspace.lastOcrResult?.let { ocr ->
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "OCR Complete • ${ocr.pages.size} page(s) • Avg ${(ocr.averageConfidence * 100).toInt()}% confidence",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = StatusEmerald
                    )
                    ocr.searchablePdf?.let { pdf ->
                        Button(onClick = { onOpenDocument(pdf.absolutePath) }) {
                            Text("Open Searchable PDF (${pdf.name})")
                        }
                    }
                    ocr.exportedTextFile?.let { txt ->
                        Text("TXT exported: ${txt.name} (${PdfEngineCore.formatBytes(txt.length())})", style = MaterialTheme.typography.labelMedium, color = PaperIndigo)
                    }
                    ocr.pages.take(3).forEach { pg ->
                        Text("Page ${pg.pageIndex + 1}: ${pg.recognizedText.take(240).ifBlank { "(No text detected)" }}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
