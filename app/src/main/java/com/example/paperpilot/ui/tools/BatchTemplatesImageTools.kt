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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PhotoLibrary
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
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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

/** Tool 19: Batch Processing — Exact Reference Tool #19 checklist (Convert to Word, Compress, Watermark, Rename, etc.) */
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
    var operation by remember { mutableStateOf(BatchOperation.CONVERT_DOCX) }
    var paramText by remember { mutableStateOf("CONFIDENTIAL") }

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

        Button(
            onClick = { onRunBatch(selectedPaths.toList(), operation, paramText) },
            enabled = selectedPaths.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().testTag("execute_batch_button"),
            shape = RoundedCornerShape(14.dp)
        ) { Text("Run Batch on ${selectedPaths.size} File(s)") }

        if (workspace.lastBatchReports.isNotEmpty()) {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Batch Results", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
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

/** Tool 20: PDF Templates — Exact Reference Tool #20 with Business | Education | Personal category tabs + document preview cards */
@Composable
fun TemplatesTool(
    onCreateFromTemplate: (PdfTemplateSpec, String, String, String) -> Unit
) {
    val templates = TemplateAndBatchEngine.builtInTemplates
    val groups = listOf("Business", "Education", "Personal")
    var selectedGroup by remember { mutableStateOf("Business") }
    val visibleTemplates = remember(selectedGroup) { templates.filter { it.templateGroup == selectedGroup } }
    var selected by remember(selectedGroup) { mutableStateOf(visibleTemplates.firstOrNull() ?: templates.first()) }
    var heading by remember(selected.id) { mutableStateOf(selected.defaultHeading) }
    var body by remember(selected.id) { mutableStateOf(selected.defaultBody) }
    var fileName by remember(selected.id) { mutableStateOf(selected.title.replace(" ", "_")) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Category Tabs matching Reference Tool #20
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            groups.forEach { grp ->
                FilterChip(
                    selected = selectedGroup == grp,
                    onClick = { selectedGroup = grp },
                    label = { Text(grp) },
                    modifier = Modifier.testTag("template_tab_${grp.lowercase()}")
                )
            }
        }

        // Visual Template Preview Cards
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
                                    .height(54.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (isSel) PaperIndigo.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceContainerLow),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Filled.Description, contentDescription = null, tint = PaperIndigo, modifier = Modifier.size(28.dp))
                            }
                            Text(tpl.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                if (tpl.includeInteractiveFields) "Fillable AcroForm" else tpl.category,
                                style = MaterialTheme.typography.labelSmall,
                                color = PaperIndigo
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

/** Local Image Tools Utility */
@Composable
fun ImageUtilityTool(
    onProcessImage: (Uri, String, Int, Int?, Boolean) -> Unit
) {
    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    var targetFormat by remember { mutableStateOf("PNG") }
    var quality by remember { mutableIntStateOf(85) }
    var resizeWidth by remember { mutableStateOf("") }
    var removeWhiteBg by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) selectedUri = uri
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedButton(
            onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
            modifier = Modifier.fillMaxWidth().testTag("pick_image_tool_button")
        ) {
            Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(if (selectedUri == null) "Select Image via Android Photo Picker" else "Change Selected Image")
        }
        selectedUri?.let {
            Text("Selected: ${it.lastPathSegment ?: it}", style = MaterialTheme.typography.bodySmall, color = StatusEmerald)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("PNG", "JPG", "WEBP").forEach { fmt ->
                FilterChip(selected = targetFormat == fmt, onClick = { targetFormat = fmt }, label = { Text(fmt) })
            }
        }
        Text("Compression Quality: $quality%", style = MaterialTheme.typography.labelMedium)
        Slider(value = quality.toFloat(), onValueChange = { quality = it.toInt() }, valueRange = 25f..100f)
        OutlinedTextField(
            value = resizeWidth,
            onValueChange = { resizeWidth = it.filter(Char::isDigit) },
            label = { Text("Optional Resize Max Width (px)") },
            placeholder = { Text("e.g. 1200") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Remove Bright Background (Alpha PNG)", style = MaterialTheme.typography.bodyMedium)
                Text("Makes near-white scanned paper/signature backgrounds transparent.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = removeWhiteBg, onCheckedChange = { removeWhiteBg = it })
        }
        Button(
            onClick = {
                selectedUri?.let { uri ->
                    onProcessImage(uri, if (removeWhiteBg) "PNG" else targetFormat, quality, resizeWidth.toIntOrNull(), removeWhiteBg)
                }
            },
            enabled = selectedUri != null,
            modifier = Modifier.fillMaxWidth().testTag("execute_image_tool_button"),
            shape = RoundedCornerShape(14.dp)
        ) { Text("Process & Save Image") }
    }
}
