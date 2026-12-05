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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.paperpilot.data.local.LocalDocumentEntity
import com.example.paperpilot.domain.model.BatchOperation
import com.example.paperpilot.domain.model.PdfTemplateSpec
import com.example.paperpilot.engine.TemplateAndBatchEngine
import com.example.paperpilot.ui.viewmodel.WorkspaceUiState
import com.example.ui.theme.PaperIndigo
import com.example.ui.theme.StatusEmerald

/** Tool 18: Batch Processing — Multi-PDF Merge, Compress, Convert, Watermark, Rotate, Page Numbers, Rename, OCR + Retry Failed */
@Composable
fun BatchProcessTool(
    documents: List<LocalDocumentEntity>,
    workspace: WorkspaceUiState,
    onRunBatch: (List<String>, BatchOperation, String) -> Unit,
    onOpenDocument: (String) -> Unit
) {
    val selectedPaths = remember(documents) {
        mutableStateListOf<String>().apply { addAll(documents.map { it.filePath }) }
    }
    var operation by remember { mutableStateOf(BatchOperation.COMPRESS) }
    var paramText by remember { mutableStateOf("CONFIDENTIAL") }

    val failedRetryPaths = remember(workspace.lastBatchReports) {
        workspace.lastBatchReports.filter { !it.success && !it.sourcePath.isNullOrBlank() }.mapNotNull { it.sourcePath }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Batch Operation", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Surface(color = PaperIndigo.copy(alpha = 0.12f), shape = RoundedCornerShape(10.dp)) {
                Text(
                    "Selected: ${selectedPaths.size} file(s)",
                    style = MaterialTheme.typography.labelMedium,
                    color = PaperIndigo,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }

        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(10.dp)) {
                BatchOperation.entries.forEach { op ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().clickable { operation = op }.padding(vertical = 2.dp)
                    ) {
                        RadioButton(selected = operation == op, onClick = { operation = op })
                        Text(op.label, style = MaterialTheme.typography.bodyMedium, fontWeight = if (operation == op) FontWeight.SemiBold else FontWeight.Normal)
                    }
                }
            }
        }

        if (operation == BatchOperation.WATERMARK || operation == BatchOperation.RENAME_PREFIX) {
            OutlinedTextField(
                value = paramText,
                onValueChange = { paramText = it },
                label = { Text(if (operation == BatchOperation.WATERMARK) "Watermark Text" else "Filename Prefix (e.g. Q4_Final)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }

        Text("Files in Batch Queue", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        documents.forEach { doc ->
            val checked = doc.filePath in selectedPaths
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().clickable {
                    if (checked) selectedPaths.remove(doc.filePath) else selectedPaths.add(doc.filePath)
                }
            ) {
                Checkbox(
                    checked = checked,
                    onCheckedChange = {
                        if (it && !checked) selectedPaths.add(doc.filePath)
                        else if (!it && checked) selectedPaths.remove(doc.filePath)
                    }
                )
                Text(doc.displayName, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Text("${doc.pageCount}p", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        val canRunBatch = if (operation == BatchOperation.MERGE) selectedPaths.size >= 2 else selectedPaths.isNotEmpty()
        Button(
            onClick = { onRunBatch(selectedPaths.toList(), operation, paramText) },
            enabled = canRunBatch,
            modifier = Modifier.fillMaxWidth().testTag("execute_batch_button"),
            shape = RoundedCornerShape(14.dp)
        ) {
            Text(
                if (operation == BatchOperation.MERGE && selectedPaths.size < 2) {
                    "Select at Least 2 PDFs to Merge"
                } else {
                    "Run Batch on ${selectedPaths.size} File(s)"
                }
            )
        }

        if (workspace.lastBatchReports.isNotEmpty()) {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Batch Results (${workspace.lastBatchReports.count { it.success }}/${workspace.lastBatchReports.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        if (failedRetryPaths.isNotEmpty()) {
                            OutlinedButton(
                                onClick = { onRunBatch(failedRetryPaths, operation, paramText) },
                                modifier = Modifier.testTag("retry_failed_batch_button")
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Retry Failed (${failedRetryPaths.size})")
                            }
                        }
                    }
                    workspace.lastBatchReports.forEach { item ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(
                                if (item.success) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                                contentDescription = null,
                                tint = if (item.success) StatusEmerald else MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.fileName, style = MaterialTheme.typography.labelLarge)
                                Text(item.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            if (item.outputFile != null && item.outputFile.extension.equals("pdf", true)) {
                                TextButton(onClick = { onOpenDocument(item.outputFile.absolutePath) }) { Text("Open") }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Tool 19: PDF Templates — All 8 categories (Letters, Applications, Business Forms, Invoices, Reports, Personal, Checklists, Blank) */
@Composable
fun TemplatesTool(
    onCreateFromTemplate: (PdfTemplateSpec, String, String, String) -> Unit
) {
    val templates = TemplateAndBatchEngine.builtInTemplates
    val groups = listOf("All", "Business", "Education", "Personal", "Utility")
    var selectedGroup by remember { mutableStateOf("All") }
    var searchQuery by remember { mutableStateOf("") }

    val visibleTemplates = remember(selectedGroup, searchQuery) {
        val byGroup = if (selectedGroup == "All") templates else templates.filter { it.templateGroup == selectedGroup }
        val q = searchQuery.trim()
        if (q.isEmpty()) byGroup else byGroup.filter {
            it.title.contains(q, true) || it.category.contains(q, true) || it.description.contains(q, true)
        }
    }
    var selected by remember(selectedGroup, searchQuery) { mutableStateOf(visibleTemplates.firstOrNull() ?: templates.first()) }
    var heading by remember(selected.id) { mutableStateOf(selected.defaultHeading) }
    var body by remember(selected.id) { mutableStateOf(selected.defaultBody) }
    var fileName by remember(selected.id) { mutableStateOf(selected.title.replace(" ", "_")) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search letters, invoices, checklists, blank…") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search templates") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().testTag("templates_search_input")
        )

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(groups) { grp ->
                FilterChip(
                    selected = selectedGroup == grp,
                    onClick = { selectedGroup = grp },
                    label = { Text(grp) },
                    modifier = Modifier.testTag("template_tab_${grp.lowercase()}")
                )
            }
        }

        visibleTemplates.chunked(2).forEach { rowItems ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                rowItems.forEach { tpl ->
                    val isSel = selected.id == tpl.id
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(if (isSel) 2.dp else 1.dp, if (isSel) PaperIndigo else MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .weight(1f)
                            .clickable { selected = tpl }
                            .testTag("template_card_${tpl.id}")
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isSel) PaperIndigo.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceContainerLow),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Filled.Description, contentDescription = null, tint = PaperIndigo, modifier = Modifier.size(26.dp))
                            }
                            Text(tpl.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                if (tpl.includeInteractiveFields) "${tpl.category} · Fillable" else tpl.category,
                                style = MaterialTheme.typography.labelSmall,
                                color = PaperIndigo,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (rowItems.size == 1) Spacer(Modifier.weight(1f))
            }
        }

        Text(selected.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

        OutlinedTextField(value = fileName, onValueChange = { fileName = it }, label = { Text("Output PDF Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = heading, onValueChange = { heading = it }, label = { Text("Document Heading") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = body, onValueChange = { body = it }, label = { Text("Editable Template Body") }, minLines = 5, modifier = Modifier.fillMaxWidth())

        Button(
            onClick = { onCreateFromTemplate(selected, heading, body, fileName) },
            modifier = Modifier.fillMaxWidth().testTag("create_template_pdf_button"),
            shape = RoundedCornerShape(14.dp)
        ) { Text("Generate Editable PDF from Template") }
    }
}
