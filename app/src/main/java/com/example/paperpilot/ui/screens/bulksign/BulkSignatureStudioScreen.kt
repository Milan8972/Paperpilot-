package com.example.paperpilot.ui.screens.bulksign

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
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
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.paperpilot.data.local.LocalDocumentEntity
import com.example.paperpilot.ui.viewmodel.BulkSignatureViewModel
import com.example.ui.theme.PaperIndigo
import com.example.ui.theme.StatusEmerald
import java.io.File

private val BulkSignStepLabels = listOf(
    "1. PDFs",
    "2. Sign",
    "3. Edit",
    "4. Place",
    "5. Process",
    "6. Export"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BulkSignatureStudioScreen(
    workspaceDocuments: List<LocalDocumentEntity>,
    onBack: () -> Unit,
    onOpenSignedPdfInWorkspace: (String) -> Unit,
    onShareFile: (String) -> Unit,
    bulkViewModel: BulkSignatureViewModel = viewModel()
) {
    val state by bulkViewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var pendingSaveFile by remember { mutableStateOf<File?>(null) }

    BackHandler {
        if (state.currentStep > 0 && !state.isBatchRunning) {
            bulkViewModel.setStep(state.currentStep - 1)
        } else {
            onBack()
        }
    }

    LaunchedEffect(state.statusMessage) {
        val msg = state.statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            bulkViewModel.clearStatusMessage()
        }
    }

    // Zero-permission multi-PDF SAF picker
    val pickMultiplePdfsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            bulkViewModel.addPdfUris(uris)
        }
    }

    // Zero-permission Android Photo Picker for handwritten signature images
    val pickSignaturePhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            bulkViewModel.importSignatureFromUri(uri)
        }
    }

    // SAF PNG/JPG/JPEG file picker preserving original transparent PNG files cleanly
    val pickSignatureFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            bulkViewModel.importSignatureFromUri(uri)
        }
    }

    // SAF Save Individual Signed PDF
    val savePdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { destUri ->
        val src = pendingSaveFile
        pendingSaveFile = null
        if (destUri != null && src != null) {
            bulkViewModel.exportFileToSafUri(src, destUri)
        }
    }

    // SAF Save Bundled ZIP Archive
    val saveZipLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { destUri ->
        val src = pendingSaveFile
        pendingSaveFile = null
        if (destUri != null && src != null) {
            bulkViewModel.exportFileToSafUri(src, destUri)
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Bulk PDF Signature", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            "Local-only batch signing · Zero uploads",
                            style = MaterialTheme.typography.labelSmall,
                            color = StatusEmerald
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("bulk_sign_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        bottomBar = {
            Surface(
                tonalElevation = 3.dp,
                modifier = Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars)
            ) {
                Column {
                    HorizontalDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { bulkViewModel.setStep(state.currentStep - 1) },
                            enabled = state.currentStep > 0 && !state.isBatchRunning,
                            modifier = Modifier.testTag("bulk_step_prev_button")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.size(4.dp))
                            Text("Previous")
                        }

                        val canGoNext = when (state.currentStep) {
                            0 -> state.selectedPdfs.isNotEmpty()
                            1 -> state.activeSignature != null
                            2 -> state.activeSignature != null
                            3 -> state.selectedPdfs.isNotEmpty() && state.activeSignature != null
                            4 -> state.succeededResults.isNotEmpty() && !state.isBatchRunning
                            else -> false
                        }

                        if (state.currentStep < 5) {
                            Button(
                                onClick = { bulkViewModel.setStep(state.currentStep + 1) },
                                enabled = canGoNext && !state.isBatchRunning,
                                modifier = Modifier.testTag("bulk_step_next_button")
                            ) {
                                Text("Next")
                                Spacer(Modifier.size(4.dp))
                                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                        } else {
                            Button(
                                onClick = onBack,
                                modifier = Modifier.testTag("bulk_step_done_button")
                            ) {
                                Text("Done")
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .testTag("bulk_signature_studio_screen"),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // 6-step horizontal stepper
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                itemsIndexed(BulkSignStepLabels) { index, label ->
                    FilterChip(
                        selected = state.currentStep == index,
                        enabled = !state.isBatchRunning,
                        onClick = { bulkViewModel.setStep(index) },
                        label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                        modifier = Modifier.testTag("bulk_stepper_tab_$index")
                    )
                }
            }

            // Honest local security & visual-signature disclosure strip
            Surface(
                color = PaperIndigo.copy(alpha = 0.08f),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, PaperIndigo.copy(alpha = 0.24f)),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Filled.Shield, contentDescription = null, tint = PaperIndigo, modifier = Modifier.size(16.dp))
                    Text(
                        text = "100% local processing · Temporary signature files auto-deleted. Applies visual image signatures (not PKI cryptographic certificates).",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (state.currentStep) {
                    0 -> BulkSignSelectPdfsStep(
                        selectedPdfs = state.selectedPdfs,
                        workspaceDocuments = workspaceDocuments,
                        isImporting = state.isImportingPdfs,
                        onPickMultiplePdfs = { pickMultiplePdfsLauncher.launch(arrayOf("application/pdf")) },
                        onAddWorkspaceFiles = { bulkViewModel.addLocalPdfFiles(it) },
                        onMovePdf = { from, to -> bulkViewModel.movePdf(from, to) },
                        onRemovePdf = { bulkViewModel.removePdf(it) },
                        onClearAll = { bulkViewModel.clearAllPdfs() }
                    )

                    1 -> BulkSignCreateSignatureStep(
                        activeSignature = state.activeSignature,
                        savedSignatures = state.savedSignatures,
                        onPickPhotoLibrary = {
                            pickSignaturePhotoLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        onPickImageFile = {
                            pickSignatureFileLauncher.launch(arrayOf("image/png", "image/jpeg"))
                        },
                        onApplyDrawnSignature = { strokes -> bulkViewModel.applyDrawnSignature(strokes) },
                        onApplyTypedSignature = { txt, style, color -> bulkViewModel.applyTypedSignature(txt, style, color) },
                        onSelectSavedSignature = { bulkViewModel.selectSavedSignature(it) },
                        onDeleteSavedSignature = { bulkViewModel.deleteSavedSignature(it) }
                    )

                    2 -> BulkSignEditSignatureStep(
                        activeSignature = state.activeSignature,
                        signatureName = state.signatureName,
                        editConfig = state.editConfig,
                        onUpdateEditConfig = { bulkViewModel.updateEditConfig(it) },
                        onAutoTrim = { bulkViewModel.autoTrimActiveSignature() },
                        onSaveToLibrary = { bulkViewModel.saveEditedSignatureToLibrary(it) }
                    )

                    3 -> BulkSignPreviewPlacementStep(
                        selectedPdfs = state.selectedPdfs,
                        activePreviewItem = state.activePreviewItem,
                        previewPageIndex = state.previewPageIndex,
                        previewBitmap = state.previewBitmap,
                        isRenderingPreview = state.isRenderingPreview,
                        previewError = state.previewError,
                        activeSignature = state.activeSignature,
                        globalPlacement = state.globalPlacement,
                        onSelectPreviewDoc = { bulkViewModel.selectPreviewDocument(it) },
                        onGoToPage = { bulkViewModel.goToPreviewPage(it) },
                        onUpdateGlobalPlacement = { bulkViewModel.updateGlobalPlacement(it) },
                        onSetPerDocPlacement = { path, cfg -> bulkViewModel.setPerDocumentPlacement(path, cfg) }
                    )

                    4 -> BulkSignProcessingStep(
                        selectedPdfs = state.selectedPdfs,
                        activeSignature = state.activeSignature,
                        globalPlacement = state.globalPlacement,
                        isRunning = state.isBatchRunning,
                        progress = state.batchProgress,
                        statusLabel = state.batchStatusLabel,
                        results = state.batchResults,
                        onStartSigning = { bulkViewModel.startBulkSigning() },
                        onCancelSigning = { bulkViewModel.cancelBulkSigning() },
                        onRetryFailed = { bulkViewModel.retryFailedPdfs() },
                        onViewCompleted = { bulkViewModel.setStep(5) }
                    )

                    else -> BulkSignCompletedStep(
                        succeededResults = state.succeededResults,
                        failedCount = state.failedResults.size,
                        exportedZipFile = state.exportedZipFile,
                        isExportingZip = state.isExportingZip,
                        onExportAllZipToDevice = {
                            bulkViewModel.buildZipArchive { zipFile ->
                                pendingSaveFile = zipFile
                                saveZipLauncher.launch(zipFile.name)
                            }
                        },
                        onShareZipArchive = {
                            bulkViewModel.buildZipArchive { zipFile ->
                                onShareFile(zipFile.absolutePath)
                            }
                        },
                        onOpenSignedPdf = onOpenSignedPdfInWorkspace,
                        onSaveIndividualPdf = { file ->
                            pendingSaveFile = file
                            savePdfLauncher.launch(file.name)
                        },
                        onShareFile = onShareFile
                    )
                }
            }
        }
    }
}
