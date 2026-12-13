package com.example.paperpilot.ui.tools

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.TextSnippet
import androidx.compose.material.icons.filled.Transform
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.paperpilot.data.local.LocalDocumentEntity
import com.example.paperpilot.domain.model.ProcessingOutcome
import com.example.paperpilot.engine.PdfEngineCore
import com.example.ui.theme.PaperIndigo
import com.example.ui.theme.StatusCrimson
import com.example.ui.theme.StatusEmerald
import java.io.File

/**
 * Simplified 4-Step Convert Tools UI:
 * 1. Upload File (from Android storage or local workspace)
 * 2. Select Output Format (filtered strictly to formats supported for the uploaded file)
 * 3. OK / Convert (single prominent action with live progress)
 * 4. Finished (output filename, format, Open File / Share / Save + error handling)
 * Plus a collapsible secondary/advanced Text & HTML to PDF panel.
 */
@Composable
fun ConvertPdfTool(
    documents: List<LocalDocumentEntity>,
    defaultPath: String?,
    onImportExternal: () -> Unit = {},
    onConvertPdf: (String, String) -> Unit = { _, _ -> },
    onConvertTextOrHtml: (String, String, Boolean) -> Unit,
    onConvertImagesToPdf: (List<Uri>, String) -> Unit = { _, _ -> },
    isConverting: Boolean = false,
    conversionProgress: Float = 0f,
    conversionProgressLabel: String = "",
    conversionOutcome: ProcessingOutcome? = null,
    conversionOutputFormat: String? = null,
    initialSelectedFile: ConvertSelectedFile? = null,
    onConvertSelectedFile: ((ConvertSelectedFile, ConvertOutputFormat) -> Unit)? = null,
    onClearConversionResult: () -> Unit = {},
    onOpenOutputFile: (String) -> Unit = {},
    onShareOutputFile: (String) -> Unit = {},
    onSaveOutputFile: (String) -> Unit = {}
) {
    val context = LocalContext.current

    val initialSelection = remember(initialSelectedFile, defaultPath, documents) {
        if (initialSelectedFile != null) {
            initialSelectedFile
        } else if (!defaultPath.isNullOrBlank()) {
            val doc = documents.firstOrNull { it.filePath == defaultPath }
            if (doc != null) {
                ConvertSelectedFile(
                    displayName = doc.displayName,
                    extension = ConvertFormatResolver.normalizeExtension(doc.displayName.ifBlank { "pdf" }),
                    sizeBytes = doc.fileSizeBytes,
                    localPath = doc.filePath
                )
            } else {
                val f = File(defaultPath)
                if (f.exists()) ConvertFormatResolver.fromLocalFile(f) else null
            }
        } else {
            null
        }
    }

    var selectedFile by remember { mutableStateOf(initialSelection) }
    var selectedFormat by remember { mutableStateOf<ConvertOutputFormat?>(null) }

    // Advanced / secondary Text & HTML to PDF state
    var showAdvancedTextHtml by remember { mutableStateOf(false) }
    var docTitle by remember { mutableStateOf("PaperPilot_Converted") }
    var textOrHtmlContent by remember {
        mutableStateOf("<h1>Project Milestone</h1><p>Generated locally with PaperPilot HTML/Text to PDF converter.</p>")
    }
    var isHtmlMode by remember { mutableStateOf(true) }

    val availableFormats = remember(selectedFile?.extension) {
        selectedFile?.let { ConvertFormatResolver.supportedOutputsFor(it.extension) }.orEmpty()
    }

    // Keep selectedFormat valid whenever the uploaded file changes
    LaunchedEffect(availableFormats) {
        if (selectedFormat != null && selectedFormat !in availableFormats) {
            selectedFormat = null
        }
        if (selectedFormat == null && availableFormats.size == 1) {
            selectedFormat = availableFormats.first()
        }
    }

    val openAnyFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            onClearConversionResult()
            selectedFile = ConvertFormatResolver.fromContentUri(context, uri)
            selectedFormat = null
        }
    }

    val currentStep = when {
        conversionOutcome != null && conversionOutcome.success -> 4
        isConverting -> 3
        selectedFile != null && selectedFormat != null -> 3
        selectedFile != null -> 2
        else -> 1
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Compact 4-step progress strip
        ConvertStepProgressStrip(currentStep = currentStep)

        // STEP 4: FINISHED / ERROR CARD (shown prominently when conversion completes)
        if (conversionOutcome != null) {
            ConvertFinishedCard(
                outcome = conversionOutcome,
                outputFormatLabel = conversionOutputFormat
                    ?: conversionOutcome.outputFile?.extension?.uppercase()
                    ?: selectedFormat?.label
                    ?: "FILE",
                onOpenFile = { path -> onOpenOutputFile(path) },
                onShareFile = { path -> onShareOutputFile(path) },
                onSaveFile = { path -> onSaveOutputFile(path) },
                onConvertAnother = {
                    onClearConversionResult()
                    selectedFile = null
                    selectedFormat = null
                },
                onDismissError = { onClearConversionResult() }
            )
        }

        // STEP 1: UPLOAD FILE
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StepNumberBadge(number = 1, completed = selectedFile != null)
                    Text(
                        text = "Upload File",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (selectedFile == null) {
                    // Large inviting Upload File CTA
                    Button(
                        onClick = {
                            openAnyFileLauncher.launch(ConvertFormatResolver.supportedInputMimeTypes)
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp)
                            .testTag("convert_upload_file_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.UploadFile,
                            contentDescription = "Upload file from storage",
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = "Upload File",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text(
                        text = "Supports PDF, DOCX, XLSX, PPTX, JPG, JPEG, PNG, TXT & HTML",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    if (documents.isNotEmpty()) {
                        Text(
                            text = "Or select from your PDFs",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(documents.take(8), key = { it.filePath }) { doc ->
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        onClearConversionResult()
                                        selectedFile = ConvertSelectedFile(
                                            displayName = doc.displayName,
                                            extension = ConvertFormatResolver.normalizeExtension(doc.displayName.ifBlank { "pdf" }),
                                            sizeBytes = doc.fileSizeBytes,
                                            localPath = doc.filePath
                                        )
                                        selectedFormat = null
                                    },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Filled.PictureAsPdf,
                                            contentDescription = null,
                                            tint = StatusCrimson,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = doc.displayName,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    modifier = Modifier.testTag("convert_quick_doc_${doc.displayName}")
                                )
                            }
                        }
                    }
                } else {
                    val file = selectedFile!!
                    // Selected File Metadata Card + Change / Remove controls
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("convert_selected_file_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                val (typeIcon, typeTint, typeBg) = fileTypeVisuals(file.extension)
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(typeBg)
                                ) {
                                    Icon(
                                        imageVector = typeIcon,
                                        contentDescription = file.fileTypeLabel,
                                        tint = typeTint,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = file.displayName,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.testTag("convert_selected_file_name")
                                    )
                                    val sizeLabel = if (file.sizeBytes > 0L) {
                                        PdfEngineCore.formatBytes(file.sizeBytes)
                                    } else {
                                        "Ready to convert"
                                    }
                                    Text(
                                        text = "${file.fileTypeLabel} · $sizeLabel",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.testTag("convert_selected_file_meta")
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        openAnyFileLauncher.launch(ConvertFormatResolver.supportedInputMimeTypes)
                                    },
                                    enabled = !isConverting,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("convert_change_file_button")
                                ) {
                                    Icon(Icons.Filled.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Change File")
                                }
                                OutlinedButton(
                                    onClick = {
                                        onClearConversionResult()
                                        selectedFile = null
                                        selectedFormat = null
                                    },
                                    enabled = !isConverting,
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = MaterialTheme.colorScheme.error
                                    ),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("convert_remove_file_button")
                                ) {
                                    Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Remove")
                                }
                            }
                        }
                    }
                }
            }
        }

        // STEP 2: SELECT OUTPUT FORMAT (only shows supported formats for the uploaded file)
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StepNumberBadge(number = 2, completed = selectedFormat != null)
                    Text(
                        text = "Select Output Format",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                when {
                    selectedFile == null -> {
                        Text(
                            text = "Upload a file in Step 1 to see its supported output formats.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("convert_step2_empty_hint")
                        )
                    }
                    availableFormats.isEmpty() -> {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("convert_unsupported_format_banner")
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Filled.ErrorOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Text(
                                    text = "Format '.${selectedFile!!.extension.ifBlank { "unknown" }}' is not supported. Choose a PDF, DOCX, XLSX, PPTX, JPG, PNG, TXT, or HTML file.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                    else -> {
                        Text(
                            text = "Available formats for ${selectedFile!!.fileTypeLabel}:",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val rows = availableFormats.chunked(2)
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            rows.forEach { pair ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    pair.forEach { fmt ->
                                        val isSelected = selectedFormat == fmt
                                        ConvertFormatOptionCard(
                                            format = fmt,
                                            selected = isSelected,
                                            onClick = {
                                                if (!isConverting) {
                                                    selectedFormat = fmt
                                                }
                                            },
                                            modifier = Modifier
                                                .weight(1f)
                                                .testTag("convert_to_${fmt.key.lowercase()}")
                                        )
                                    }
                                    if (pair.size == 1) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // STEP 3: OK / CONVERT
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StepNumberBadge(number = 3, completed = conversionOutcome?.success == true)
                    Text(
                        text = "Convert File",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }

                if (isConverting) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("convert_progress_card")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = conversionProgressLabel.ifBlank { "Converting file..." },
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = "${(conversionProgress.coerceIn(0f, 1f) * 100).toInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = PaperIndigo,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        LinearProgressIndicator(
                            progress = { conversionProgress.coerceIn(0.05f, 1f) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                val canConvert = selectedFile != null &&
                    selectedFormat != null &&
                    availableFormats.contains(selectedFormat) &&
                    !isConverting

                Button(
                    onClick = {
                        val file = selectedFile ?: return@Button
                        val target = selectedFormat ?: return@Button
                        if (onConvertSelectedFile != null) {
                            onConvertSelectedFile(file, target)
                        } else if (file.localPath != null && file.extension == "pdf") {
                            onConvertPdf(file.localPath, target.key)
                        } else if (file.contentUri != null && target == ConvertOutputFormat.PDF &&
                            file.extension in setOf("jpg", "jpeg", "png", "webp", "bmp")
                        ) {
                            onConvertImagesToPdf(listOf(file.contentUri), file.displayName.substringBeforeLast('.'))
                        } else {
                            onImportExternal()
                        }
                    },
                    enabled = canConvert,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("execute_convert_button")
                ) {
                    Icon(Icons.Filled.Transform, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = when {
                            isConverting -> "Converting..."
                            selectedFormat != null -> "OK / Convert to ${selectedFormat!!.label}"
                            else -> "OK / Convert"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // SECONDARY / ADVANCED TOOL: TEXT / HTML TO PDF (collapsed by default)
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showAdvancedTextHtml = !showAdvancedTextHtml }
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                        .testTag("convert_advanced_text_html_toggle"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Code,
                            contentDescription = "Text or HTML to PDF",
                            tint = PaperIndigo
                        )
                        Column {
                            Text(
                                text = "Text / HTML to PDF",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Advanced: paste plain text or HTML markup",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Icon(
                        imageVector = if (showAdvancedTextHtml) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                        contentDescription = if (showAdvancedTextHtml) "Collapse Text/HTML tool" else "Expand Text/HTML tool"
                    )
                }

                AnimatedVisibility(visible = showAdvancedTextHtml) {
                    Column(
                        modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = isHtmlMode,
                                onClick = { isHtmlMode = true },
                                label = { Text("HTML Markup") }
                            )
                            FilterChip(
                                selected = !isHtmlMode,
                                onClick = { isHtmlMode = false },
                                label = { Text("Plain Text") }
                            )
                        }
                        OutlinedTextField(
                            value = docTitle,
                            onValueChange = { docTitle = it },
                            label = { Text("Document Title") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = textOrHtmlContent,
                            onValueChange = { textOrHtmlContent = it },
                            label = { Text(if (isHtmlMode) "HTML Source" else "Plain Text") },
                            minLines = 3,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = { onConvertTextOrHtml(docTitle, textOrHtmlContent, isHtmlMode) },
                            enabled = textOrHtmlContent.isNotBlank() && !isConverting,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("convert_text_html_button")
                        ) {
                            Text(if (isHtmlMode) "Generate PDF from HTML" else "Generate PDF from Text")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConvertStepProgressStrip(currentStep: Int) {
    val steps = listOf(1 to "Upload", 2 to "Format", 3 to "Convert", 4 to "Done")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("convert_step_strip"),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        steps.forEach { (stepNum, label) ->
            val isReached = currentStep >= stepNum
            val isCurrent = currentStep == stepNum
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = when {
                    isCurrent -> PaperIndigo
                    isReached -> PaperIndigo.copy(alpha = 0.14f)
                    else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                },
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "$stepNum. $label",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                        color = when {
                            isCurrent -> Color.White
                            isReached -> PaperIndigo
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun StepNumberBadge(number: Int, completed: Boolean) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(26.dp)
            .clip(CircleShape)
            .background(if (completed) StatusEmerald else PaperIndigo)
    ) {
        if (completed) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = "Step $number complete",
                tint = Color.White,
                modifier = Modifier.size(16.dp)
            )
        } else {
            Text(
                text = "$number",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        }
    }
}

@Composable
private fun ConvertFormatOptionCard(
    format: ConvertOutputFormat,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val (icon, tint, bg) = formatVisuals(format)
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) tint.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) tint else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(bg)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = format.label,
                    tint = tint,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = format.label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Text(
                    text = format.subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = "Selected",
                    tint = tint,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun ConvertFinishedCard(
    outcome: ProcessingOutcome,
    outputFormatLabel: String,
    onOpenFile: (String) -> Unit,
    onShareFile: (String) -> Unit,
    onSaveFile: (String) -> Unit,
    onConvertAnother: () -> Unit,
    onDismissError: () -> Unit
) {
    if (outcome.success) {
        val outFile = outcome.outputFile
        val outPath = outFile?.absolutePath
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = StatusEmerald.copy(alpha = 0.11f)),
            border = BorderStroke(1.5.dp, StatusEmerald.copy(alpha = 0.55f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("convert_finished_card")
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = "Conversion succeeded",
                        tint = StatusEmerald,
                        modifier = Modifier.size(28.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Conversion Finished",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = outcome.message.ifBlank { "Your file is ready." },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = StatusEmerald
                    ) {
                        Text(
                            text = outputFormatLabel,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            modifier = Modifier
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                                .testTag("convert_output_format_badge")
                        )
                    }
                }

                if (outFile != null) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = outFile.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.testTag("convert_output_filename")
                            )
                            Text(
                                text = "$outputFormatLabel · ${PdfEngineCore.formatBytes(outcome.outputBytes.coerceAtLeast(outFile.length()))}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                if (outPath != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onOpenFile(outPath) },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("convert_open_file_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Open File", maxLines = 1)
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onShareFile(outPath) },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("convert_share_file_button")
                        ) {
                            Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Share")
                        }
                        OutlinedButton(
                            onClick = { onSaveFile(outPath) },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("convert_save_file_button")
                        ) {
                            Icon(Icons.Filled.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Save")
                        }
                    }
                }

                TextButton(
                    onClick = onConvertAnother,
                    modifier = Modifier
                        .align(Alignment.End)
                        .testTag("convert_another_button")
                ) {
                    Text("Convert Another File")
                }
            }
        }
    } else {
        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("convert_error_card")
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.ErrorOutline,
                        contentDescription = "Conversion failed",
                        tint = MaterialTheme.colorScheme.onErrorContainer
                    )
                    Text(
                        text = "Conversion Failed",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
                Text(
                    text = outcome.message.ifBlank { "Unable to convert this file. Please check the file and try again." },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
                TextButton(
                    onClick = onDismissError,
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text("Dismiss", color = MaterialTheme.colorScheme.onErrorContainer)
                }
            }
        }
    }
}

private fun formatVisuals(format: ConvertOutputFormat): Triple<ImageVector, Color, Color> = when (format) {
    ConvertOutputFormat.DOCX -> Triple(Icons.Filled.Description, Color(0xFF2563EB), Color(0xFFDBEAFE))
    ConvertOutputFormat.XLSX -> Triple(Icons.Filled.TableChart, Color(0xFF15803D), Color(0xFFDCFCE7))
    ConvertOutputFormat.PPTX -> Triple(Icons.Filled.Slideshow, Color(0xFFEA580C), Color(0xFFFFEDD5))
    ConvertOutputFormat.PDF -> Triple(Icons.Filled.PictureAsPdf, Color(0xFFDC2626), Color(0xFFFEE2E2))
    ConvertOutputFormat.JPG -> Triple(Icons.Filled.Image, Color(0xFF7C3AED), Color(0xFFEDE9FE))
    ConvertOutputFormat.PNG -> Triple(Icons.Filled.Image, Color(0xFF0891B2), Color(0xFFCFFAFE))
    ConvertOutputFormat.TXT -> Triple(Icons.Filled.TextSnippet, Color(0xFF475569), Color(0xFFE2E8F0))
    ConvertOutputFormat.PDF_A -> Triple(Icons.Filled.Archive, Color(0xFF4F46E5), Color(0xFFE0E7FF))
}

private fun fileTypeVisuals(extension: String): Triple<ImageVector, Color, Color> = when (ConvertFormatResolver.normalizeExtension(extension)) {
    "pdf" -> Triple(Icons.Filled.PictureAsPdf, Color(0xFFDC2626), Color(0xFFFEE2E2))
    "docx" -> Triple(Icons.Filled.Description, Color(0xFF2563EB), Color(0xFFDBEAFE))
    "xlsx" -> Triple(Icons.Filled.TableChart, Color(0xFF15803D), Color(0xFFDCFCE7))
    "pptx" -> Triple(Icons.Filled.Slideshow, Color(0xFFEA580C), Color(0xFFFFEDD5))
    "jpg", "jpeg", "png", "webp", "bmp" -> Triple(Icons.Filled.Image, Color(0xFF7C3AED), Color(0xFFEDE9FE))
    "txt", "html", "htm" -> Triple(Icons.Filled.TextSnippet, Color(0xFF475569), Color(0xFFE2E8F0))
    else -> Triple(Icons.Filled.UploadFile, PaperIndigo, Color(0xFFE0E7FF))
}
