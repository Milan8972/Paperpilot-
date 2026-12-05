package com.example.paperpilot.ui.tools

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.RotateLeft
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.paperpilot.data.local.LocalDocumentEntity
import com.example.paperpilot.engine.PdfEngineCore
import com.example.ui.theme.PaperIndigo
import com.example.ui.theme.StatusCrimson

private data class OrganizePageSlot(
    val uid: Int,
    val origPageIdx: Int,
    val rotationDeg: Int = 0
)

/** Tool 4: Organize Pages — Reorder, Rotate, Duplicate, Delete, Insert Blank, Reverse & Crop */
@Composable
fun OrganizePagesTool(
    documents: List<LocalDocumentEntity>,
    defaultPath: String?,
    onOrganize: (String, List<Int>, Map<Int, Int>, Float, Int?) -> Unit
) {
    var selectedDoc by remember(documents, defaultPath) {
        mutableStateOf(documents.firstOrNull { it.filePath == defaultPath } ?: documents.firstOrNull())
    }
    val pageSlots = remember { mutableStateListOf<OrganizePageSlot>() }
    var nextUid by remember { mutableIntStateOf(0) }
    var cropPct by remember { mutableFloatStateOf(0f) }
    var insertBlankAtEnd by remember { mutableStateOf(false) }

    LaunchedEffect(selectedDoc?.filePath, selectedDoc?.pageCount) {
        pageSlots.clear()
        val count = selectedDoc?.pageCount ?: 0
        for (i in 0 until count) {
            pageSlots.add(OrganizePageSlot(uid = nextUid++, origPageIdx = i, rotationDeg = 0))
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DocumentSelectorChips("1. Choose PDF to Organize", documents, selectedDoc?.filePath) { selectedDoc = it }

        if (selectedDoc != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { pageSlots.reverse() },
                    enabled = pageSlots.size > 1,
                    modifier = Modifier.testTag("reverse_pages_button")
                ) {
                    Icon(Icons.Filled.SwapVert, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Reverse Order")
                }
                OutlinedButton(onClick = {
                    val count = selectedDoc?.pageCount ?: 0
                    pageSlots.clear()
                    cropPct = 0f
                    insertBlankAtEnd = false
                    for (i in 0 until count) {
                        pageSlots.add(OrganizePageSlot(uid = nextUid++, origPageIdx = i, rotationDeg = 0))
                    }
                }) { Text("Reset") }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Page Sequence (${pageSlots.size} pages)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    pageSlots.forEachIndexed { listIdx, slot ->
                        val deg = slot.rotationDeg
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "#${listIdx + 1}  (Orig p.${slot.origPageIdx + 1}) ${if (deg != 0) "• ${deg}°" else ""}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = {
                                        if (listIdx > 0) {
                                            val item = pageSlots.removeAt(listIdx)
                                            pageSlots.add(listIdx - 1, item)
                                        }
                                    },
                                    enabled = listIdx > 0
                                ) { Icon(Icons.Filled.ArrowUpward, contentDescription = "Move Up") }
                                IconButton(
                                    onClick = {
                                        if (listIdx < pageSlots.lastIndex) {
                                            val item = pageSlots.removeAt(listIdx)
                                            pageSlots.add(listIdx + 1, item)
                                        }
                                    },
                                    enabled = listIdx < pageSlots.lastIndex
                                ) { Icon(Icons.Filled.ArrowDownward, contentDescription = "Move Down") }
                                IconButton(onClick = {
                                    pageSlots[listIdx] = slot.copy(rotationDeg = (deg + 270) % 360)
                                }) {
                                    Icon(Icons.Filled.RotateLeft, contentDescription = "Rotate 90° Counter-Clockwise")
                                }
                                IconButton(onClick = {
                                    pageSlots[listIdx] = slot.copy(rotationDeg = (deg + 90) % 360)
                                }) {
                                    Icon(Icons.Filled.RotateRight, contentDescription = "Rotate 90° Clockwise")
                                }
                                IconButton(onClick = {
                                    pageSlots.add(listIdx + 1, slot.copy(uid = nextUid++))
                                }) {
                                    Icon(Icons.Filled.ContentCopy, contentDescription = "Duplicate Page")
                                }
                                IconButton(
                                    onClick = { if (pageSlots.size > 1) pageSlots.removeAt(listIdx) },
                                    enabled = pageSlots.size > 1
                                ) { Icon(Icons.Filled.Delete, contentDescription = "Delete Page") }
                            }
                        }
                    }
                }
            }

            Text("Uniform Page Margin Crop: ${(cropPct * 100).toInt()}%", style = MaterialTheme.typography.labelLarge)
            Slider(value = cropPct, onValueChange = { cropPct = it }, valueRange = 0f..0.2f)

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Checkbox(checked = insertBlankAtEnd, onCheckedChange = { insertBlankAtEnd = it })
                Text("Insert blank A4 page at end of document", style = MaterialTheme.typography.bodyMedium)
            }

            Button(
                onClick = {
                    val doc = selectedDoc ?: return@Button
                    val order = pageSlots.map { it.origPageIdx }
                    val rotationsByOutputIndex = pageSlots.mapIndexedNotNull { outIdx, slot ->
                        if (slot.rotationDeg != 0) outIdx to slot.rotationDeg else null
                    }.toMap()
                    onOrganize(doc.filePath, order, rotationsByOutputIndex, cropPct * 100f, if (insertBlankAtEnd) pageSlots.lastIndex else null)
                },
                enabled = pageSlots.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().testTag("apply_organize_pages_button"),
                shape = RoundedCornerShape(14.dp)
            ) { Text("Save Organized PDF") }
        }
    }
}

/** Tool 5: Merge PDF — Ordered multi-file selection with red PDF badges & sequence numbers */
@Composable
fun MergePdfTool(
    documents: List<LocalDocumentEntity>,
    onMerge: (List<String>, String) -> Unit
) {
    val selectedOrder = remember { mutableStateListOf<String>() }
    var outputName by remember { mutableStateOf("PaperPilot_Merged") }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Select 2 or more PDFs in the exact sequence to combine:", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)

        if (documents.size < 2) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "Import or create at least 2 PDF files in your workspace to merge them together.",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        documents.forEach { doc ->
            val idx = selectedOrder.indexOf(doc.filePath)
            val checked = idx >= 0
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.2.dp, if (checked) PaperIndigo else MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        if (checked) selectedOrder.remove(doc.filePath) else selectedOrder.add(doc.filePath)
                    }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Checkbox(
                        checked = checked,
                        onCheckedChange = {
                            if (it && !checked) selectedOrder.add(doc.filePath)
                            else if (!it && checked) selectedOrder.remove(doc.filePath)
                        }
                    )
                    Box(
                        modifier = Modifier.size(36.dp).clip(RoundedCornerShape(8.dp)).background(StatusCrimson.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.PictureAsPdf, contentDescription = null, tint = StatusCrimson, modifier = Modifier.size(20.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(doc.displayName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                        Text("${doc.pageCount} page(s) • ${PdfEngineCore.formatBytes(doc.fileSizeBytes)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (checked) {
                        Surface(color = PaperIndigo.copy(alpha = 0.14f), shape = RoundedCornerShape(8.dp)) {
                            Text("#${idx + 1}", style = MaterialTheme.typography.labelLarge, color = PaperIndigo, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                        }
                    }
                }
            }
        }

        OutlinedTextField(
            value = outputName,
            onValueChange = { outputName = it },
            label = { Text("Merged Output File Name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Button(
            onClick = { onMerge(selectedOrder.toList(), outputName) },
            enabled = selectedOrder.size >= 2,
            modifier = Modifier.fillMaxWidth().testTag("execute_merge_button"),
            shape = RoundedCornerShape(14.dp)
        ) { Text("Merge ${selectedOrder.size} Selected PDFs") }
    }
}

/** Tool 6: Split PDF — Exact Reference Tool #6 radio modes: Split by pages | Equal parts | File size | Single pages */
@Composable
fun SplitPdfTool(
    documents: List<LocalDocumentEntity>,
    defaultPath: String?,
    onSplitRange: (String, Int, Int) -> Unit,
    onSplitSingles: (String) -> Unit,
    onSplitEqualSections: (String, Int) -> Unit,
    onSplitByFileSize: (String, Int) -> Unit
) {
    var selectedDoc by remember(documents, defaultPath) {
        mutableStateOf(documents.firstOrNull { it.filePath == defaultPath } ?: documents.firstOrNull())
    }
    var splitMode by remember { mutableIntStateOf(0) } // 0: Range, 1: Equal parts, 2: By file size, 3: Every page
    var startPage by remember { mutableStateOf("1") }
    var endPage by remember(selectedDoc) { mutableStateOf((selectedDoc?.pageCount ?: 1).toString()) }
    var equalSections by remember { mutableStateOf("2") }
    var maxSizeKb by remember { mutableStateOf("200") }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DocumentSelectorChips("1. Select Source PDF", documents, selectedDoc?.filePath) { selectedDoc = it }

        if (selectedDoc != null) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // Radio 0: Split by pages
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable { splitMode = 0 }
                    ) {
                        RadioButton(selected = splitMode == 0, onClick = { splitMode = 0 })
                        Text("Split by pages (1 to ${selectedDoc!!.pageCount})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    }
                    if (splitMode == 0) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(start = 12.dp)) {
                            OutlinedTextField(
                                value = startPage,
                                onValueChange = { startPage = it.filter(Char::isDigit) },
                                label = { Text("From") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = endPage,
                                onValueChange = { endPage = it.filter(Char::isDigit) },
                                label = { Text("To") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    // Radio 1: Split into equal parts
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable { splitMode = 1 }
                    ) {
                        RadioButton(selected = splitMode == 1, onClick = { splitMode = 1 })
                        Text("Split into equal parts", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    }
                    if (splitMode == 1) {
                        OutlinedTextField(
                            value = equalSections,
                            onValueChange = { equalSections = it.filter(Char::isDigit) },
                            label = { Text("Number of Equal Parts (2+)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(start = 12.dp)
                        )
                    }

                    // Radio 2: Split by file size (KB)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable { splitMode = 2 }
                    ) {
                        RadioButton(selected = splitMode == 2, onClick = { splitMode = 2 })
                        Text("Split by file size", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    }
                    if (splitMode == 2) {
                        OutlinedTextField(
                            value = maxSizeKb,
                            onValueChange = { maxSizeKb = it.filter(Char::isDigit) },
                            label = { Text("Maximum Size Per Part (KB)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(start = 12.dp)
                        )
                    }

                    // Radio 3: Every single page
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable { splitMode = 3 }
                    ) {
                        RadioButton(selected = splitMode == 3, onClick = { splitMode = 3 })
                        Text("Extract every page individually (${selectedDoc!!.pageCount} PDFs)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    }

                    Button(
                        onClick = {
                            val path = selectedDoc!!.filePath
                            when (splitMode) {
                                0 -> onSplitRange(path, startPage.toIntOrNull() ?: 1, endPage.toIntOrNull() ?: selectedDoc!!.pageCount)
                                1 -> onSplitEqualSections(path, (equalSections.toIntOrNull() ?: 2).coerceAtLeast(2))
                                2 -> onSplitByFileSize(path, (maxSizeKb.toIntOrNull() ?: 200).coerceAtLeast(16))
                                else -> onSplitSingles(path)
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("split_range_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) { Text("Split PDF") }
                }
            }
        }
    }
}
