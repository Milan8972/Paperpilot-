package com.example.paperpilot.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.paperpilot.data.local.LocalDocumentEntity
import com.example.paperpilot.domain.model.PdfToolId
import com.example.paperpilot.engine.PdfEngineCore

enum class ToolSelectionRequirement {
    /** Opens directly without requiring an existing PDF first. */
    DIRECT_LAUNCH,
    /** Requires manual selection of 1 PDF file before launching the tool. */
    SINGLE_PDF,
    /** Requires manual selection of 1+ (or 2+) PDF files before launching the tool. */
    MULTIPLE_PDFS
}

/**
 * Enforces the Universal Manual File Selection Workflow:
 * Never silently reuses a previously opened PDF when launching a different tool.
 */
object ToolFileSelectionPolicy {
    fun requirementFor(tool: PdfToolId): ToolSelectionRequirement = when (tool) {
        PdfToolId.SCAN_TO_PDF,
        PdfToolId.PDF_TEMPLATES,
        PdfToolId.LOCAL_FILES -> ToolSelectionRequirement.DIRECT_LAUNCH

        PdfToolId.MERGE_PDF,
        PdfToolId.COMPARE_PDF,
        PdfToolId.BATCH_PROCESS,
        PdfToolId.BULK_SIGN_PDF -> ToolSelectionRequirement.MULTIPLE_PDFS

        else -> ToolSelectionRequirement.SINGLE_PDF
    }

    fun minimumSelectionCount(tool: PdfToolId): Int = when (tool) {
        PdfToolId.MERGE_PDF, PdfToolId.COMPARE_PDF -> 2
        else -> 1
    }
}

/**
 * Clean ModalBottomSheet that prompts the user to manually pick a PDF (or multiple PDFs)
 * before opening any PDF-dependent tool.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UniversalPdfPickerSheet(
    targetTool: PdfToolId,
    documents: List<LocalDocumentEntity>,
    starredDocuments: List<LocalDocumentEntity>,
    onBrowseSystemFiles: () -> Unit,
    onConfirmSelection: (List<String>) -> Unit,
    onDismiss: () -> Unit
) {
    val requirement = remember(targetTool) { ToolFileSelectionPolicy.requirementFor(targetTool) }
    val multiSelect = requirement == ToolSelectionRequirement.MULTIPLE_PDFS
    val minCount = remember(targetTool) { ToolFileSelectionPolicy.minimumSelectionCount(targetTool) }

    var tab by remember { mutableIntStateOf(0) } // 0: Recent, 1: Starred, 2: All On Device
    var query by remember { mutableStateOf("") }
    val pickedPaths = remember(targetTool) { mutableStateListOf<String>() }

    val list = remember(documents, starredDocuments, tab, query) {
        val base = when (tab) {
            1 -> starredDocuments
            2 -> documents.sortedBy { it.displayName.lowercase() }
            else -> documents.sortedByDescending { it.lastOpenedAt }
        }
        val q = query.trim()
        if (q.isEmpty()) base else base.filter { it.displayName.contains(q, ignoreCase = true) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .testTag("universal_pdf_picker_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (multiSelect) "Select PDF Files" else "Select PDF File",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (multiSelect) {
                            "Choose at least $minCount PDF(s) for ${targetTool.title}"
                        } else {
                            "Choose a PDF to open in ${targetTool.title}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = onDismiss, modifier = Modifier.testTag("picker_cancel_button")) {
                    Text("Cancel")
                }
            }

            OutlinedButton(
                onClick = onBrowseSystemFiles,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("picker_browse_saf_button")
            ) {
                Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Browse Files on Device (SAF)", fontWeight = FontWeight.SemiBold)
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                placeholder = { Text("Filter local PDFs…") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = tab == 0, onClick = { tab = 0 }, label = { Text("Recent") })
                FilterChip(selected = tab == 1, onClick = { tab = 1 }, label = { Text("Starred") })
                FilterChip(selected = tab == 2, onClick = { tab = 2 }, label = { Text("On Device") })
            }

            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                contentPadding = PaddingValues(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (list.isEmpty()) {
                    item {
                        Text(
                            text = "No matching local PDFs found. Tap Browse Files above to pick a PDF from storage.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 16.dp)
                        )
                    }
                } else {
                    items(list, key = { it.filePath }) { doc ->
                        val isPicked = doc.filePath in pickedPaths
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (multiSelect) {
                                        if (isPicked) pickedPaths.remove(doc.filePath) else pickedPaths.add(doc.filePath)
                                    } else {
                                        onConfirmSelection(listOf(doc.filePath))
                                    }
                                }
                                .padding(vertical = 8.dp)
                                .testTag("picker_doc_${doc.displayName}"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            if (multiSelect) {
                                Checkbox(
                                    checked = isPicked,
                                    onCheckedChange = { checked ->
                                        if (checked) pickedPaths.add(doc.filePath) else pickedPaths.remove(doc.filePath)
                                    }
                                )
                            }
                            PdfThumbnailBox(filePath = doc.filePath, encrypted = doc.encrypted, width = 36.dp, height = 46.dp)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(doc.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${doc.pageCount} pg • ${PdfEngineCore.formatBytes(doc.fileSizeBytes)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    }
                }
            }

            if (multiSelect) {
                Button(
                    enabled = pickedPaths.size >= minCount,
                    onClick = { onConfirmSelection(pickedPaths.toList()) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("picker_confirm_multi_button")
                ) {
                    Text("Continue with ${pickedPaths.size} PDF(s)")
                }
            }
        }
    }
}
