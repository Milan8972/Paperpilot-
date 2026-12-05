package com.example.paperpilot.ui.bulksign

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.paperpilot.data.local.LocalDocumentEntity
import com.example.paperpilot.domain.model.BulkSignStep
import com.example.paperpilot.ui.viewmodel.BulkSignatureViewModel
import com.example.ui.theme.PaperIndigo
import com.example.ui.theme.StatusEmerald

/**
 * Full 6-screen PaperPilot Bulk PDF Signature & Signature Upload module.
 * Zero AdMob ads are ever displayed inside this signing workflow.
 */
@Composable
fun BulkSignatureFlowScreen(
    workspaceDocuments: List<LocalDocumentEntity>,
    onExit: () -> Unit,
    onOpenSignedDocument: (String) -> Unit,
    onShareFile: (String) -> Unit,
    bulkViewModel: BulkSignatureViewModel = viewModel()
) {
    val state by bulkViewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    var pendingSinglePdfExport by remember { mutableStateOf<Pair<String, String>?>(null) }
    var pendingZipPath by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            bulkViewModel.dismissMessage()
        }
    }

    BackHandler {
        if (!bulkViewModel.goBackStep()) {
            onExit()
        }
    }

    // Multi-select PDF picker (Android SAF — no broad storage permissions)
    val multiPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            bulkViewModel.addPdfUris(uris)
        }
    }

    // Zero-permission Android Photo Picker for PNG/JPG/JPEG signature images
    val signatureImagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            bulkViewModel.uploadSignatureImageUri(uri)
        }
    }

    // Individual Signed PDF Download launcher
    val saveSinglePdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { destUri ->
        val pending = pendingSinglePdfExport
        pendingSinglePdfExport = null
        if (destUri != null && pending != null) {
            bulkViewModel.exportFileToUserUri(pending.first, destUri, pending.second)
        }
    }

    // Download All (ZIP) launcher
    val saveZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { destUri ->
        val zipPath = pendingZipPath ?: state.exportedZipPath
        pendingZipPath = null
        if (destUri != null && zipPath != null) {
            bulkViewModel.exportFileToUserUri(zipPath, destUri, "Signed PDFs ZIP")
        }
    }

    val canAdvanceFromCurrent = when (state.currentStep) {
        BulkSignStep.SELECT_PDFS -> state.selectedPdfs.isNotEmpty() && state.validPdfCount > 0
        BulkSignStep.CREATE_SIGNATURE -> (state.editedSignatureBitmap ?: state.rawSignatureBitmap) != null
        BulkSignStep.EDIT_SIGNATURE -> (state.editedSignatureBitmap ?: state.rawSignatureBitmap) != null
        BulkSignStep.PREVIEW_AND_PLACE -> state.selectedPdfs.isNotEmpty() && (state.editedSignatureBitmap ?: state.rawSignatureBitmap) != null
        BulkSignStep.PROCESSING -> !state.isProcessingBatch && state.succeededJobs.isNotEmpty()
        BulkSignStep.COMPLETED -> true
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        modifier = Modifier.fillMaxSize().testTag("bulk_signature_flow_screen"),
        topBar = {
            Column(modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surface)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    IconButton(
                        onClick = { if (!bulkViewModel.goBackStep()) onExit() },
                        modifier = Modifier.testTag("bulk_sign_back_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(PaperIndigo.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Filled.Draw, contentDescription = null, tint = PaperIndigo, modifier = Modifier.size(20.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Bulk PDF Signature", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            state.currentStep.title,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Surface(color = StatusEmerald.copy(alpha = 0.14f), shape = RoundedCornerShape(8.dp)) {
                        Text(
                            text = "Step ${state.currentStep.index + 1}/6",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = StatusEmerald,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                // 6-Step Horizontal Stepper
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(BulkSignStep.entries) { step ->
                        val active = step == state.currentStep
                        val completed = step.index < state.currentStep.index
                        val reachable = when (step) {
                            BulkSignStep.SELECT_PDFS -> !state.isProcessingBatch
                            BulkSignStep.CREATE_SIGNATURE -> state.selectedPdfs.isNotEmpty() && !state.isProcessingBatch
                            BulkSignStep.EDIT_SIGNATURE, BulkSignStep.PREVIEW_AND_PLACE ->
                                state.selectedPdfs.isNotEmpty() && (state.editedSignatureBitmap ?: state.rawSignatureBitmap) != null && !state.isProcessingBatch
                            BulkSignStep.PROCESSING -> state.jobs.isNotEmpty()
                            BulkSignStep.COMPLETED -> state.succeededJobs.isNotEmpty() && !state.isProcessingBatch
                        }
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = when {
                                active -> PaperIndigo
                                completed -> StatusEmerald.copy(alpha = 0.14f)
                                else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                            },
                            border = if (!active && reachable) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
                            modifier = Modifier
                                .clickable(enabled = reachable) { bulkViewModel.goToStep(step) }
                                .testTag("stepper_${step.name.lowercase()}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .background(
                                            when {
                                                active -> Color.White.copy(alpha = 0.25f)
                                                completed -> StatusEmerald
                                                else -> MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                                            }
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (completed) {
                                        Icon(Icons.Filled.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
                                    } else {
                                        Text(
                                            "${step.index + 1}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (active) Color.White else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                                Text(
                                    text = step.shortLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    color = if (active) Color.White else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
                HorizontalDivider()
            }
        },
        bottomBar = {
            if (state.currentStep != BulkSignStep.PROCESSING && state.currentStep != BulkSignStep.COMPLETED) {
                Surface(
                    tonalElevation = 3.dp,
                    shadowElevation = 4.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (state.currentStep != BulkSignStep.SELECT_PDFS) {
                            OutlinedButton(
                                onClick = { bulkViewModel.goBackStep() },
                                modifier = Modifier.weight(0.4f).testTag("bulk_prev_step_button")
                            ) { Text("Back") }
                        }
                        Button(
                            onClick = {
                                when (state.currentStep) {
                                    BulkSignStep.SELECT_PDFS -> bulkViewModel.goToStep(BulkSignStep.CREATE_SIGNATURE)
                                    BulkSignStep.CREATE_SIGNATURE -> bulkViewModel.goToStep(BulkSignStep.EDIT_SIGNATURE)
                                    BulkSignStep.EDIT_SIGNATURE -> bulkViewModel.goToStep(BulkSignStep.PREVIEW_AND_PLACE)
                                    BulkSignStep.PREVIEW_AND_PLACE -> bulkViewModel.startBulkSigning()
                                    else -> Unit
                                }
                            },
                            enabled = canAdvanceFromCurrent,
                            modifier = Modifier.weight(1f).testTag("bulk_next_step_button")
                        ) {
                            val label = when (state.currentStep) {
                                BulkSignStep.SELECT_PDFS -> "Next: Signature (${state.validPdfCount} PDFs)"
                                BulkSignStep.CREATE_SIGNATURE -> "Next: Edit Signature"
                                BulkSignStep.EDIT_SIGNATURE -> "Next: Preview & Place"
                                BulkSignStep.PREVIEW_AND_PLACE -> "Apply Signature to ${state.selectedPdfs.size} PDF(s)"
                                else -> "Continue"
                            }
                            Text(label, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.width(6.dp))
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize().padding(innerPadding)) {
            when (state.currentStep) {
                BulkSignStep.SELECT_PDFS -> BulkPdfSelectionStep(
                    state = state,
                    workspaceDocuments = workspaceDocuments,
                    onPickMultiplePdfs = { multiPdfLauncher.launch(arrayOf("application/pdf")) },
                    onDroppedPdfUris = { bulkViewModel.addPdfUris(it) },
                    onAddLibraryPaths = { bulkViewModel.addLocalPdfPaths(it) },
                    onRemovePdf = { bulkViewModel.removePdf(it) },
                    onClearAll = { bulkViewModel.clearAllPdfs() }
                )

                BulkSignStep.CREATE_SIGNATURE -> SignatureCreationStep(
                    state = state,
                    onSelectMethod = { bulkViewModel.setCreationMethod(it) },
                    onPickSignatureImage = {
                        signatureImagePicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    onDrawnSignatureCaptured = { bulkViewModel.setDrawnSignature(it) },
                    onTypedSignatureChanged = { txt, font, color -> bulkViewModel.updateTypedSignature(txt, font, color) },
                    onSelectSavedSignature = { bulkViewModel.selectSavedSignature(it) },
                    onDeleteSavedSignature = { bulkViewModel.deleteSavedSignature(it) },
                    onSaveCurrentToLibrary = { bulkViewModel.saveCurrentSignatureToLibrary() }
                )

                BulkSignStep.EDIT_SIGNATURE -> SignatureEditorStep(
                    state = state,
                    onUpdateLabel = { bulkViewModel.updateSignatureLabel(it) },
                    onUpdateParams = { bulkViewModel.updateEditParams(it) },
                    onSaveToLibrary = { bulkViewModel.saveCurrentSignatureToLibrary() }
                )

                BulkSignStep.PREVIEW_AND_PLACE -> PdfPreviewPlacementStep(
                    state = state,
                    onSelectPreviewPdf = { bulkViewModel.selectPreviewPdf(it) },
                    onSetPreviewPage = { bulkViewModel.setPreviewPage(it) },
                    onSetReusableForAll = { bulkViewModel.setReusablePositionForAll(it) },
                    onApplyPreset = { bulkViewModel.applyPositionPreset(it) },
                    onMoveByDelta = { dx, dy -> bulkViewModel.moveSignatureByDelta(dx, dy) },
                    onUpdatePlacement = { bulkViewModel.updateActivePlacement(it) },
                    onSetPageScope = { bulkViewModel.setPageScope(it) },
                    onSetSpecificPagesExpr = { bulkViewModel.setSpecificPagesExpression(it) }
                )

                BulkSignStep.PROCESSING -> BulkProcessingDashboardStep(
                    state = state,
                    onCancel = { bulkViewModel.cancelBulkSigning() },
                    onRetryFailed = { bulkViewModel.retryFailedFiles() },
                    onProceedToDownloads = { bulkViewModel.goToStep(BulkSignStep.COMPLETED) }
                )

                BulkSignStep.COMPLETED -> CompletedDownloadsStep(
                    state = state,
                    onDownloadAllZip = {
                        bulkViewModel.prepareZipArchive { zipFile ->
                            pendingZipPath = zipFile.absolutePath
                            saveZipLauncher.launch(zipFile.name)
                        }
                    },
                    onShareZip = {
                        bulkViewModel.prepareZipArchive { zipFile ->
                            onShareFile(zipFile.absolutePath)
                        }
                    },
                    onDownloadSinglePdf = { path, name ->
                        pendingSinglePdfExport = path to name
                        saveSinglePdfLauncher.launch(name)
                    },
                    onShareSinglePdf = onShareFile,
                    onOpenSignedPdf = onOpenSignedDocument,
                    onStartNewBatch = {
                        bulkViewModel.clearAllPdfs()
                        bulkViewModel.goToStep(BulkSignStep.SELECT_PDFS)
                    }
                )
            }
        }
    }
}
