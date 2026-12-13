package com.example.paperpilot.ui.screens

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.paperpilot.data.local.LocalDocumentEntity
import com.example.paperpilot.domain.model.BatchOperation
import com.example.paperpilot.domain.model.CompressionPreset
import com.example.paperpilot.domain.model.PdfTemplateSpec
import com.example.paperpilot.domain.model.PdfToolId
import com.example.paperpilot.ui.components.LocalityBadgeChip
import com.example.paperpilot.ui.components.ToolIconBadge
import com.example.paperpilot.ui.tools.BatchProcessTool
import com.example.paperpilot.ui.tools.ComparePdfTool
import com.example.paperpilot.ui.tools.CompressRepairTool
import com.example.paperpilot.ui.tools.ConvertOutputFormat
import com.example.paperpilot.ui.tools.ConvertPdfTool
import com.example.paperpilot.ui.tools.ConvertSelectedFile
import com.example.paperpilot.ui.tools.MergePdfTool
import com.example.paperpilot.ui.tools.OcrRecognitionTool
import com.example.paperpilot.ui.tools.OrganizePagesTool
import com.example.paperpilot.ui.tools.ProtectPdfTool
import com.example.paperpilot.ui.tools.SplitPdfTool
import com.example.paperpilot.ui.tools.TemplatesTool
import com.example.paperpilot.ui.viewmodel.WorkspaceUiState

/**
 * Modular Tool Host — Routes standalone PDF tools to their independent screen modules
 * under `com.example.paperpilot.ui.tools.*` without mixing unrelated tool logic.
 */
@Composable
fun ToolsWorkflowScreen(
    toolId: PdfToolId,
    documents: List<LocalDocumentEntity>,
    workspace: WorkspaceUiState,
    onBack: () -> Unit,
    onOpenDocumentInWorkspace: (String) -> Unit,
    onImportExternalDocument: () -> Unit,
    onMergePdfs: (List<String>, String) -> Unit,
    onSplitRange: (String, Int, Int) -> Unit,
    onSplitSingles: (String) -> Unit,
    onSplitEqualSections: (String, Int) -> Unit,
    onSplitByFileSize: (String, Int) -> Unit,
    onOrganizePages: (String, List<Int>, Map<Int, Int>, Float, Int?) -> Unit,
    onCompressPdf: (String, CompressionPreset, Int, Int?) -> Unit,
    onRepairValidatePdf: (String) -> Unit,
    onConvertPdf: (String, String) -> Unit,
    onConvertTextOrHtml: (String, String, Boolean) -> Unit,
    onConvertImagesToPdf: (List<Uri>, String) -> Unit,
    onProtectPdf: (String, String, String, Boolean, Boolean, Boolean, Boolean) -> Unit,
    onUnlockPdf: (String, String) -> Unit,
    onScrubMetadata: (String) -> Unit,
    onComparePdfs: (String, String) -> Unit,
    onRunOcr: (String, String, Boolean, Boolean) -> Unit,
    onRunBatch: (List<String>, BatchOperation, String) -> Unit,
    onCreateFromTemplate: (PdfTemplateSpec, String, String, String) -> Unit,
    onConvertSelectedFile: (ConvertSelectedFile, ConvertOutputFormat) -> Unit = { _, _ -> },
    onClearConversionResult: () -> Unit = {},
    onOpenConvertedFile: (String) -> Unit = onOpenDocumentInWorkspace,
    onShareFile: (String) -> Unit = {},
    onSaveFile: (String) -> Unit = {}
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("tool_workflow_${toolId.name.lowercase()}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("tool_back_button")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            ToolIconBadge(tool = toolId)
            Column(modifier = Modifier.weight(1f)) {
                Text(toolId.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(toolId.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            LocalityBadgeChip(locality = toolId.locality)
        }
        HorizontalDivider()

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                when (toolId) {
                    PdfToolId.ORGANIZE_PAGES -> OrganizePagesTool(documents, workspace.activeDocPath, onOrganizePages)
                    PdfToolId.MERGE_PDF -> MergePdfTool(documents, onMergePdfs)
                    PdfToolId.SPLIT_PDF -> SplitPdfTool(documents, workspace.activeDocPath, onSplitRange, onSplitSingles, onSplitEqualSections, onSplitByFileSize)
                    PdfToolId.COMPRESS_PDF -> CompressRepairTool(documents, workspace, onCompressPdf, onRepairValidatePdf, onOpenDocumentInWorkspace)
                    PdfToolId.CONVERT_PDF -> ConvertPdfTool(
                        documents = documents,
                        defaultPath = workspace.activeDocPath,
                        onImportExternal = onImportExternalDocument,
                        onConvertPdf = onConvertPdf,
                        onConvertTextOrHtml = onConvertTextOrHtml,
                        onConvertImagesToPdf = onConvertImagesToPdf,
                        isConverting = workspace.isConvertingFile,
                        conversionProgress = workspace.conversionProgress,
                        conversionProgressLabel = workspace.conversionProgressLabel,
                        conversionOutcome = workspace.lastConversionOutcome,
                        conversionOutputFormat = workspace.lastConversionFormat,
                        onConvertSelectedFile = onConvertSelectedFile,
                        onClearConversionResult = onClearConversionResult,
                        onOpenOutputFile = onOpenConvertedFile,
                        onShareOutputFile = onShareFile,
                        onSaveOutputFile = onSaveFile
                    )
                    PdfToolId.PROTECT_PDF -> ProtectPdfTool(documents, workspace.activeDocPath, onProtectPdf, onUnlockPdf, onScrubMetadata)
                    PdfToolId.COMPARE_PDF -> ComparePdfTool(documents, workspace, onComparePdfs, onOpenDocumentInWorkspace)
                    PdfToolId.OCR_PDF -> OcrRecognitionTool(documents, workspace, onRunOcr, onOpenDocumentInWorkspace)
                    PdfToolId.BATCH_PROCESS -> BatchProcessTool(documents, workspace, onRunBatch, onOpenDocumentInWorkspace)
                    PdfToolId.PDF_TEMPLATES -> TemplatesTool(onCreateFromTemplate)
                    else -> {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Open this tool inside the PaperPilot PDF Workspace.", style = MaterialTheme.typography.bodyMedium)
                                documents.firstOrNull()?.let { doc ->
                                    Button(onClick = { onOpenDocumentInWorkspace(doc.filePath) }) {
                                        Text("Open ${doc.displayName}")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
