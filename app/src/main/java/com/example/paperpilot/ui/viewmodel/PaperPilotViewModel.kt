package com.example.paperpilot.ui.viewmodel

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.speech.tts.TextToSpeech
import android.util.Log
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.paperpilot.access.AuthSessionVerifier
import com.example.paperpilot.access.ToolAccessManager
import com.example.paperpilot.access.ToolAccessState
import com.example.paperpilot.auth.AuthUiState
import com.example.paperpilot.auth.PaperPilotAuthManager
import com.example.paperpilot.cloud.CloudFileItem
import com.example.paperpilot.cloud.CloudProviderConnectionStatus
import com.example.paperpilot.cloud.CloudProviderId
import com.example.paperpilot.cloud.CloudProvidersRepository
import com.example.paperpilot.data.firebase.FeatureCategory
import com.example.paperpilot.data.firebase.FeatureRequestRecord
import com.example.paperpilot.data.firebase.PaperPilotAiService
import com.example.paperpilot.data.firebase.SupportCategory
import com.example.paperpilot.data.firebase.SupportRepository
import com.example.paperpilot.data.firebase.SupportTicketRecord
import com.example.paperpilot.data.firebase.UserCloudRepository
import com.example.paperpilot.data.local.BookmarkEntity
import com.example.paperpilot.data.local.CrashReportMode
import com.example.paperpilot.data.local.LocalDocumentEntity
import com.example.paperpilot.data.local.PaperPilotDatabase
import com.example.paperpilot.data.local.PreferencesRepository
import com.example.paperpilot.data.local.ProcessingJobEntity
import com.example.paperpilot.data.local.StarredFileLocation
import com.example.paperpilot.data.local.UserPreferences
import com.example.paperpilot.domain.model.PdfToolId
import com.example.paperpilot.ui.screens.PdfSpaceCollection
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import com.example.paperpilot.domain.model.AiWorkspaceAction
import com.example.paperpilot.domain.model.AnnotationTool
import com.example.paperpilot.domain.model.BatchItemReport
import com.example.paperpilot.domain.model.BatchOperation
import com.example.paperpilot.domain.model.CompressionPreset
import com.example.paperpilot.domain.model.DocumentProperties
import com.example.paperpilot.domain.model.FormFieldType
import com.example.paperpilot.domain.model.FormFieldValue
import com.example.paperpilot.domain.model.IntegrityReport
import com.example.paperpilot.domain.model.OcrDocumentResult
import com.example.paperpilot.domain.model.PdfComparisonReport
import com.example.paperpilot.domain.model.PdfTemplateSpec
import com.example.paperpilot.domain.model.ProcessingOutcome
import com.example.paperpilot.domain.model.ReaderViewMode
import com.example.paperpilot.domain.model.RedactionAuditReport
import com.example.paperpilot.domain.model.ScanColorFilter
import com.example.paperpilot.domain.model.ScanMode
import com.example.paperpilot.domain.model.SearchMatch
import com.example.paperpilot.engine.ConversionAndImageEngine
import com.example.paperpilot.engine.OcrAndScanEngine
import com.example.paperpilot.engine.PdfCompressRepairCompareEngine
import com.example.paperpilot.engine.PdfEditorAndAnnotator
import com.example.paperpilot.engine.PdfEngineCore
import com.example.paperpilot.engine.PdfPageManager
import com.example.paperpilot.engine.PdfReaderRenderer
import com.example.paperpilot.engine.PdfSecurityAndFormsEngine
import com.example.paperpilot.engine.LocalAnalysisReport
import com.example.paperpilot.engine.LocalDocumentAnalyzer
import com.example.paperpilot.engine.TemplateAndBatchEngine
import com.example.paperpilot.util.NetworkMonitor
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

sealed interface AiUiState {
    data object Idle : AiUiState
    data object Loading : AiUiState
    data class Streaming(val text: String) : AiUiState
    data class Success(val text: String) : AiUiState
    data class Error(val message: String) : AiUiState
}

data class CloudTransferState(
    val label: String,
    val progress: Float,
    val isUpload: Boolean
)

data class WorkspaceUiState(
    val openTabPaths: List<String> = emptyList(),
    val activeDocPath: String? = null,
    val currentPageIndex: Int = 0,
    val totalPages: Int = 0,
    val zoomScale: Float = 1.0f,
    val viewMode: ReaderViewMode = ReaderViewMode.CONTINUOUS,
    val darkReadingMode: Boolean = false,
    val renderedPage: Bitmap? = null,
    val secondSpreadPage: Bitmap? = null,
    val pageRenderError: String? = null,
    val isRenderingPage: Boolean = false,
    val searchQuery: String = "",
    val searchMatches: List<SearchMatch> = emptyList(),
    val documentProperties: DocumentProperties? = null,
    val formFields: List<FormFieldValue> = emptyList(),
    val isReadingAloud: Boolean = false,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val isProcessing: Boolean = false,
    val processingProgress: Float = 0f,
    val processingLabel: String = "",
    val lastOutcome: ProcessingOutcome? = null,
    val lastRedactionAudit: RedactionAuditReport? = null,
    val lastComparison: PdfComparisonReport? = null,
    val lastOcrResult: OcrDocumentResult? = null,
    val lastIntegrityReport: IntegrityReport? = null,
    val lastBatchReports: List<BatchItemReport> = emptyList(),
    val localAnalysis: LocalAnalysisReport? = null,
    val aiConsentApprovedPaths: Set<String> = emptySet(),
    val statusBanner: String? = null
)

class PaperPilotViewModel internal constructor(
    application: Application,
    customAccessVerifier: AuthSessionVerifier?
) : AndroidViewModel(application) {
    constructor(application: Application) : this(application, null)

    private val appContext = application.applicationContext
    private val db = PaperPilotDatabase.getInstance(appContext)
    private val docDao = db.documentDao()
    private val bookmarkDao = db.bookmarkDao()
    private val historyDao = db.historyDao()
    private val prefsRepo = PreferencesRepository(appContext)
    private val aiService = PaperPilotAiService(appContext)
    private val authManager = PaperPilotAuthManager(appContext)
    private val userCloudRepo = UserCloudRepository(appContext)
    val toolAccessManager = if (customAccessVerifier != null) {
        ToolAccessManager(customAccessVerifier)
    } else {
        ToolAccessManager(appContext)
    }
    private val cloudRepo = CloudProvidersRepository(appContext)
    private val supportRepo = SupportRepository(appContext)
    private val spacesPrefs = appContext.getSharedPreferences("paperpilot_pdf_spaces", Context.MODE_PRIVATE)

    val authState: StateFlow<AuthUiState> = authManager.state
    val accessState: StateFlow<ToolAccessState> = toolAccessManager.accessState

    val documents: StateFlow<List<LocalDocumentEntity>> = docDao.observeAllDocuments()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val starredDocuments: StateFlow<List<LocalDocumentEntity>> = docDao.observeStarredDocuments()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val processingHistory: StateFlow<List<ProcessingJobEntity>> = historyDao.observeHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val preferences: StateFlow<UserPreferences> = prefsRepo.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UserPreferences())

    val isOnline: StateFlow<Boolean> = NetworkMonitor.observeOnlineState(appContext)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), NetworkMonitor.isCurrentlyOnline(appContext))

    private val _workspace = MutableStateFlow(WorkspaceUiState())
    val workspace: StateFlow<WorkspaceUiState> = _workspace.asStateFlow()

    private val _localFolders = MutableStateFlow<List<String>>(emptyList())
    val localFolders: StateFlow<List<String>> = _localFolders.asStateFlow()

    private val _aiState = MutableStateFlow<AiUiState>(AiUiState.Idle)
    val aiState: StateFlow<AiUiState> = _aiState.asStateFlow()

    private val _cloudStatuses = MutableStateFlow<Map<CloudProviderId, CloudProviderConnectionStatus>>(emptyMap())
    val cloudStatuses: StateFlow<Map<CloudProviderId, CloudProviderConnectionStatus>> = _cloudStatuses.asStateFlow()

    private val _cloudItems = MutableStateFlow<List<CloudFileItem>>(emptyList())
    val cloudItems: StateFlow<List<CloudFileItem>> = _cloudItems.asStateFlow()

    private val _isCloudLoading = MutableStateFlow(false)
    val isCloudLoading: StateFlow<Boolean> = _isCloudLoading.asStateFlow()

    private val _cloudError = MutableStateFlow<String?>(null)
    val cloudError: StateFlow<String?> = _cloudError.asStateFlow()

    private val _cloudSuccess = MutableStateFlow<String?>(null)
    val cloudSuccess: StateFlow<String?> = _cloudSuccess.asStateFlow()

    private val _cloudTransfer = MutableStateFlow<CloudTransferState?>(null)
    val cloudTransfer: StateFlow<CloudTransferState?> = _cloudTransfer.asStateFlow()

    private val _pdfSpaces = MutableStateFlow<List<PdfSpaceCollection>>(emptyList())
    val pdfSpaces: StateFlow<List<PdfSpaceCollection>> = _pdfSpaces.asStateFlow()

    @Suppress("OPT_IN_USAGE")
    val supportTickets: StateFlow<List<SupportTicketRecord>> = authState
        .flatMapLatest { auth -> supportRepo.observeSupportTickets(auth.user?.uid) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    @Suppress("OPT_IN_USAGE")
    val featureRequests: StateFlow<List<FeatureRequestRecord>> = authState
        .flatMapLatest { auth -> supportRepo.observeFeatureRequests(auth.user?.uid) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    @Suppress("OPT_IN_USAGE")
    val activeBookmarks: StateFlow<List<BookmarkEntity>> = _workspace
        .flatMapLatest { state ->
            val path = state.activeDocPath
            if (path.isNullOrBlank()) flowOf(emptyList()) else bookmarkDao.observeBookmarksForDocument(path)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    // Undo / Redo revision path stacks
    private val undoStack = ArrayDeque<String>()
    private val redoStack = ArrayDeque<String>()
    private var activeJob: Job? = null
    private var renderJob: Job? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false

    init {
        runCatching { PdfEngineCore.ensureInitialized(appContext) }
            .onFailure { Log.w("PaperPilotVM", "PDF engine init deferred", it) }
        initializeTts()
        seedAndIndexLocalWorkspace()
        runCatching { refreshCloudStatuses() }
        runCatching { loadPdfSpaces() }
        viewModelScope.launch {
            authState.collect { auth ->
                toolAccessManager.refreshAccessState()
                runCatching { refreshCloudStatuses() }
                if (auth.isSignedIn && auth.user != null) {
                    launch(Dispatchers.IO) {
                        runCatching { userCloudRepo.syncUserProfileOnLogin(auth.user) }
                        runCatching { userCloudRepo.syncUserSettings(preferences.value) }
                    }
                }
            }
        }
    }

    /**
     * Execution-level access guard enforcing the 2-level model even if navigation or UI is bypassed.
     * Guest Mode: 5 core tools unlocked. Authenticated Mode (live Firebase session): all 20 tools free.
     */
    private fun guardToolExecution(toolId: PdfToolId): Boolean {
        if (toolAccessManager.isToolUnlocked(toolId)) return true
        _workspace.update {
            it.copy(statusBanner = "Sign in free to unlock ${toolId.title} and all 20 PDF tools.")
        }
        return false
    }

    private fun initializeTts() {
        runCatching {
            tts = TextToSpeech(appContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    runCatching { tts?.language = Locale.getDefault() }
                    ttsReady = true
                }
            }
        }.onFailure { err ->
            Log.w("PaperPilotVM", "TTS initialization skipped safely", err)
            tts = null
            ttsReady = false
        }
    }

    private fun seedAndIndexLocalWorkspace() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                PdfEngineCore.ensureInitialized(appContext)
                val seeded = TemplateAndBatchEngine.seedInitialWorkspaceDocumentsIfEmpty(appContext)
                seeded.forEach { file -> indexFileInRoom(file) }
                val root = PdfEngineCore.documentsDir(appContext)
                refreshLocalFolders()
                root.walkTopDown()
                    .filter { it.isFile && it.extension.equals("pdf", true) }
                    .forEach { file -> indexFileInRoom(file) }
                // Open first document into initial tab silently so Workspace is immediately useful
                val first = root.listFiles { f -> f.isFile && f.extension.equals("pdf", true) }
                    ?.sortedByDescending { it.lastModified() }
                    ?.firstOrNull()
                if (first != null && _workspace.value.activeDocPath == null) {
                    openDocument(first.absolutePath)
                }
            }.onFailure { err ->
                Log.w("PaperPilotVM", "Workspace seeding encountered a recoverable error", err)
            }
        }
    }

    fun refreshLocalFolders() {
        val root = PdfEngineCore.documentsDir(appContext)
        val folders = root.listFiles { f -> f.isDirectory }
            ?.map { it.name }
            ?.sorted()
            ?: emptyList()
        _localFolders.value = folders
    }

    suspend fun indexFileInRoom(file: File, ocrProcessed: Boolean = false) {
        if (!file.exists()) return
        val existing = docDao.getByPath(file.absolutePath)
        val encrypted = PdfReaderRenderer.isPasswordProtected(appContext, file)
        val pages = if (encrypted) 0 else PdfReaderRenderer.getPageCount(appContext, file)
        val entity = LocalDocumentEntity(
            filePath = file.absolutePath,
            displayName = file.name,
            fileSizeBytes = file.length(),
            pageCount = if (encrypted) (existing?.pageCount ?: 1) else pages.coerceAtLeast(1),
            starred = existing?.starred ?: false,
            encrypted = encrypted,
            ocrProcessed = ocrProcessed || (existing?.ocrProcessed ?: false),
            lastPageIndex = existing?.lastPageIndex ?: 0,
            lastOpenedAt = existing?.lastOpenedAt ?: System.currentTimeMillis()
        )
        docDao.upsertDocument(entity)
        if (authState.value.isSignedIn) {
            viewModelScope.launch(Dispatchers.IO) {
                runCatching { userCloudRepo.syncDocumentMetadata(entity) }
            }
        }
    }

    // --- PREFERENCES ---

    private fun syncCurrentSettingsIfSignedIn() {
        if (!authState.value.isSignedIn) return
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { userCloudRepo.syncUserSettings(preferences.value) }
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            prefsRepo.setThemeMode(mode)
            syncCurrentSettingsIfSignedIn()
        }
    }

    fun setReaderMode(mode: ReaderViewMode) {
        _workspace.update { it.copy(viewMode = mode) }
        viewModelScope.launch {
            prefsRepo.setDefaultReaderMode(mode)
            syncCurrentSettingsIfSignedIn()
        }
        renderActivePage()
    }

    fun toggleDarkReadingMode() {
        val next = !_workspace.value.darkReadingMode
        _workspace.update { it.copy(darkReadingMode = next) }
        viewModelScope.launch { prefsRepo.setDarkReadingMode(next) }
        renderActivePage()
    }

    fun setAppLanguage(language: String) {
        viewModelScope.launch {
            prefsRepo.setAppLanguage(language)
            syncCurrentSettingsIfSignedIn()
        }
    }

    fun setDefaultSaveLocation(location: String) {
        viewModelScope.launch { prefsRepo.setDefaultSaveLocation(location) }
    }

    fun setScanQuality(quality: String) {
        viewModelScope.launch {
            prefsRepo.setScanQuality(quality)
            syncCurrentSettingsIfSignedIn()
        }
    }

    fun setOcrLanguage(language: String) {
        viewModelScope.launch {
            prefsRepo.setOcrLanguage(language)
            syncCurrentSettingsIfSignedIn()
        }
    }

    fun setCompressionQuality(quality: String) {
        viewModelScope.launch {
            prefsRepo.setCompressionQuality(quality)
            syncCurrentSettingsIfSignedIn()
        }
    }

    fun setSavedSignatureDefaults(signature: String, initials: String) {
        viewModelScope.launch { prefsRepo.setSavedSignature(signature, initials) }
    }

    // --- MODULE 3: COMPLETE PREFERENCES CONTROLS ---

    fun setProcessingNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setProcessingNotificationsEnabled(enabled) }
    }

    fun setCloudUploadNotificationsEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setCloudUploadNotificationsEnabled(enabled) }
    }

    fun setGenerativeAiEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setGenerativeAiEnabled(enabled)
            if (!enabled) {
                _aiState.value = AiUiState.Idle
            }
        }
    }

    fun setStudentExperienceEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setStudentExperienceEnabled(enabled) }
    }

    fun setOpenImagesInEditor(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setOpenImagesInEditor(enabled) }
    }

    fun setPreviewScreenshotsInPaperPilot(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setPreviewScreenshotsInPaperPilot(enabled) }
    }

    fun setSnippetSharingEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setSnippetSharingEnabled(enabled) }
    }

    fun setSendUsageInfo(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setSendUsageInfo(enabled) }
    }

    fun setCrashReportMode(mode: CrashReportMode) {
        viewModelScope.launch { prefsRepo.setCrashReportMode(mode) }
    }

    fun setAutoLiquidMode(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setAutoLiquidMode(enabled) }
    }

    fun setLiquidModeWifiOnly(wifiOnly: Boolean) {
        viewModelScope.launch { prefsRepo.setLiquidModeWifiOnly(wifiOnly) }
    }

    fun setStarredFileLocation(location: StarredFileLocation, customUri: String? = null, customLabel: String? = null) {
        viewModelScope.launch { prefsRepo.setStarredFileLocation(location, customUri, customLabel) }
    }

    fun setFormAutoSuggestionsEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setFormAutoSuggestionsEnabled(enabled) }
    }

    fun recordFormSuggestions(words: Collection<String>) {
        viewModelScope.launch { prefsRepo.recordFormSuggestions(words) }
    }

    fun clearFormSuggestions() {
        viewModelScope.launch {
            prefsRepo.clearFormSuggestions()
            _workspace.update { it.copy(statusBanner = "Saved form auto-suggestions cleared.") }
        }
    }

    fun setAuthorName(name: String) {
        viewModelScope.launch { prefsRepo.setAuthorName(name) }
    }

    fun setScreenBrightnessLock(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setScreenBrightnessLock(enabled) }
    }

    fun setDoNotSellOrSharePersonalInfo(optOut: Boolean) {
        viewModelScope.launch {
            prefsRepo.setDoNotSellOrSharePersonalInfo(optOut)
            _workspace.update {
                it.copy(
                    statusBanner = if (optOut) {
                        "Privacy preference saved: Personal info sharing opted out."
                    } else {
                        "Privacy preference updated."
                    }
                )
            }
        }
    }

    fun setShowHomePromotions(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setShowHomePromotions(enabled) }
    }

    fun clearCloudAndTempCache(): Long {
        val cleared = CloudProvidersRepository.clearCloudAndTempCache(appContext)
        _workspace.update {
            it.copy(
                statusBanner = "Cleared ${PdfEngineCore.formatBytes(cleared)} of cloud & temporary cache. Your PDFs were preserved."
            )
        }
        return cleared
    }

    // --- MODULE 1: CLOUD STORAGE & GMAIL ATTACHMENTS ---

    fun refreshCloudStatuses() {
        _cloudStatuses.value = CloudProviderId.entries.associateWith { cloudRepo.getConnectionStatus(it) }
    }

    fun buildCloudOAuthUri(provider: CloudProviderId): Result<Uri> {
        return cloudRepo.buildOAuthAuthorizationUri(provider)
    }

    fun clearCloudFeedback() {
        _cloudError.value = null
        _cloudSuccess.value = null
    }

    fun handleCloudOAuthRedirect(uri: Uri) {
        viewModelScope.launch {
            _isCloudLoading.value = true
            _cloudError.value = null
            _cloudSuccess.value = null
            cloudRepo.handleOAuthRedirect(uri).fold(
                onSuccess = { provider ->
                    refreshCloudStatuses()
                    _isCloudLoading.value = false
                    val msg = "${provider.displayName} connected securely."
                    _cloudSuccess.value = msg
                    _workspace.update { it.copy(statusBanner = msg) }
                    refreshCloudFiles(provider)
                },
                onFailure = { err ->
                    _isCloudLoading.value = false
                    _cloudError.value = err.localizedMessage ?: "OAuth sign-in failed."
                    _workspace.update { it.copy(statusBanner = _cloudError.value) }
                }
            )
        }
    }

    fun disconnectCloudProvider(provider: CloudProviderId) {
        viewModelScope.launch {
            cloudRepo.disconnectAndRevoke(provider)
            refreshCloudStatuses()
            _cloudItems.value = emptyList()
            _cloudError.value = null
            val msg = "${provider.displayName} disconnected and local tokens revoked."
            _cloudSuccess.value = msg
            _workspace.update { it.copy(statusBanner = msg) }
        }
    }

    fun revokeAllCloudAccounts() {
        viewModelScope.launch {
            CloudProviderId.entries
                .filter { it != CloudProviderId.PAPERPILOT_CLOUD }
                .forEach { cloudRepo.disconnectAndRevoke(it) }
            refreshCloudStatuses()
            _cloudItems.value = emptyList()
            _workspace.update { it.copy(statusBanner = "All connected cloud OAuth accounts have been revoked.") }
        }
    }

    fun refreshCloudFiles(provider: CloudProviderId, query: String = "", folderPathOrId: String = "") {
        viewModelScope.launch {
            _isCloudLoading.value = true
            _cloudError.value = null
            cloudRepo.listFiles(provider, query, folderPathOrId).fold(
                onSuccess = { list ->
                    _cloudItems.value = list
                    _isCloudLoading.value = false
                    refreshCloudStatuses()
                },
                onFailure = { err ->
                    _cloudItems.value = emptyList()
                    _isCloudLoading.value = false
                    _cloudError.value = err.localizedMessage ?: "Unable to load files from ${provider.displayName}."
                    refreshCloudStatuses()
                }
            )
        }
    }

    fun downloadAndOpenCloudFile(item: CloudFileItem, onOpened: (String) -> Unit) {
        viewModelScope.launch {
            _cloudError.value = null
            _cloudSuccess.value = null
            _cloudTransfer.value = CloudTransferState(
                label = "Downloading ${item.name}…",
                progress = 0.05f,
                isUpload = false
            )
            _workspace.update { it.copy(isProcessing = true, processingProgress = 0.05f, processingLabel = "Downloading ${item.name}…") }
            cloudRepo.downloadFileToWorkspace(item) { progress ->
                _cloudTransfer.value = CloudTransferState(
                    label = "Downloading ${item.name}…",
                    progress = progress,
                    isUpload = false
                )
                _workspace.update { it.copy(processingProgress = progress) }
            }.fold(
                onSuccess = { file ->
                    indexFileInRoom(file)
                    openDocument(file.absolutePath)
                    _cloudTransfer.value = null
                    val msg = "Downloaded '${file.name}' from ${item.provider.displayName}."
                    _cloudSuccess.value = msg
                    _workspace.update {
                        it.copy(
                            isProcessing = false,
                            processingProgress = 0f,
                            statusBanner = msg
                        )
                    }
                    onOpened(file.absolutePath)
                },
                onFailure = { err ->
                    _cloudTransfer.value = null
                    val msg = err.localizedMessage ?: "Download failed."
                    _cloudError.value = msg
                    _workspace.update {
                        it.copy(
                            isProcessing = false,
                            processingProgress = 0f,
                            statusBanner = msg
                        )
                    }
                }
            )
        }
    }

    fun downloadMultipleCloudFiles(items: List<CloudFileItem>) {
        val filesOnly = items.filter { !it.isFolder }
        if (filesOnly.isEmpty()) return
        viewModelScope.launch {
            _cloudError.value = null
            _cloudSuccess.value = null
            var downloadedCount = 0
            var lastError: String? = null
            filesOnly.forEachIndexed { idx, item ->
                val baseFraction = idx.toFloat() / filesOnly.size.toFloat()
                val slice = 1f / filesOnly.size.toFloat()
                _cloudTransfer.value = CloudTransferState(
                    label = "Downloading ${idx + 1}/${filesOnly.size}: ${item.name}…",
                    progress = baseFraction.coerceAtLeast(0.05f),
                    isUpload = false
                )
                cloudRepo.downloadFileToWorkspace(item) { p ->
                    _cloudTransfer.value = CloudTransferState(
                        label = "Downloading ${idx + 1}/${filesOnly.size}: ${item.name}…",
                        progress = (baseFraction + p * slice).coerceIn(0f, 1f),
                        isUpload = false
                    )
                }.fold(
                    onSuccess = { file ->
                        indexFileInRoom(file)
                        downloadedCount++
                    },
                    onFailure = { err ->
                        lastError = err.localizedMessage ?: "Download failed for ${item.name}."
                    }
                )
            }
            _cloudTransfer.value = null
            if (downloadedCount > 0) {
                val msg = "Downloaded $downloadedCount PDF(s) to your local workspace."
                _cloudSuccess.value = msg
                _workspace.update { it.copy(statusBanner = msg) }
            }
            if (lastError != null) {
                _cloudError.value = lastError
            }
        }
    }

    fun uploadLocalPdfToCloud(
        provider: CloudProviderId,
        doc: LocalDocumentEntity,
        targetFolderIdOrPath: String = ""
    ) {
        viewModelScope.launch {
            _cloudError.value = null
            _cloudSuccess.value = null
            _cloudTransfer.value = CloudTransferState(
                label = "Uploading ${doc.displayName}…",
                progress = 0.05f,
                isUpload = true
            )
            _workspace.update {
                it.copy(
                    isProcessing = true,
                    processingProgress = 0.05f,
                    processingLabel = "Uploading ${doc.displayName} to ${provider.displayName}…"
                )
            }
            cloudRepo.uploadPdf(
                provider = provider,
                localFile = File(doc.filePath),
                remoteName = doc.displayName,
                targetFolderIdOrPath = targetFolderIdOrPath,
                onProgress = { progress ->
                    _cloudTransfer.value = CloudTransferState(
                        label = "Uploading ${doc.displayName}…",
                        progress = progress,
                        isUpload = true
                    )
                    _workspace.update { it.copy(processingProgress = progress) }
                }
            ).fold(
                onSuccess = { msg ->
                    _cloudTransfer.value = null
                    _cloudSuccess.value = msg
                    _workspace.update { it.copy(isProcessing = false, processingProgress = 0f, statusBanner = msg) }
                    refreshCloudFiles(provider, "", targetFolderIdOrPath)
                },
                onFailure = { err ->
                    _cloudTransfer.value = null
                    val msg = err.localizedMessage ?: "Upload to ${provider.displayName} failed."
                    _cloudError.value = msg
                    _workspace.update {
                        it.copy(
                            isProcessing = false,
                            processingProgress = 0f,
                            statusBanner = msg
                        )
                    }
                }
            )
        }
    }

    fun createCloudFolder(
        provider: CloudProviderId,
        folderName: String,
        parentFolderIdOrPath: String = ""
    ) {
        viewModelScope.launch {
            _isCloudLoading.value = true
            _cloudError.value = null
            _cloudSuccess.value = null
            cloudRepo.createFolder(provider, folderName, parentFolderIdOrPath).fold(
                onSuccess = { msg ->
                    _cloudSuccess.value = msg
                    _workspace.update { it.copy(statusBanner = msg) }
                    refreshCloudFiles(provider, "", parentFolderIdOrPath)
                },
                onFailure = { err ->
                    _isCloudLoading.value = false
                    val msg = err.localizedMessage ?: "Could not create folder."
                    _cloudError.value = msg
                    _workspace.update { it.copy(statusBanner = msg) }
                }
            )
        }
    }

    fun renameCloudItem(
        provider: CloudProviderId,
        item: CloudFileItem,
        newName: String,
        currentFolderIdOrPath: String = ""
    ) {
        viewModelScope.launch {
            _isCloudLoading.value = true
            _cloudError.value = null
            _cloudSuccess.value = null
            cloudRepo.renameItem(provider, item, newName).fold(
                onSuccess = { msg ->
                    _cloudSuccess.value = msg
                    _workspace.update { it.copy(statusBanner = msg) }
                    refreshCloudFiles(provider, "", currentFolderIdOrPath)
                },
                onFailure = { err ->
                    _isCloudLoading.value = false
                    val msg = err.localizedMessage ?: "Rename failed."
                    _cloudError.value = msg
                    _workspace.update { it.copy(statusBanner = msg) }
                }
            )
        }
    }

    fun deleteCloudItems(
        provider: CloudProviderId,
        items: List<CloudFileItem>,
        currentFolderIdOrPath: String = ""
    ) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            _isCloudLoading.value = true
            _cloudError.value = null
            _cloudSuccess.value = null
            var deletedCount = 0
            var lastError: String? = null
            items.forEach { item ->
                cloudRepo.deleteItem(provider, item).fold(
                    onSuccess = { deletedCount++ },
                    onFailure = { err -> lastError = err.localizedMessage ?: "Failed to delete ${item.name}." }
                )
            }
            if (deletedCount > 0) {
                val msg = if (deletedCount == 1) {
                    "Deleted '${items.first().name}' from ${provider.displayName}."
                } else {
                    "Deleted $deletedCount item(s) from ${provider.displayName}."
                }
                _cloudSuccess.value = msg
                _workspace.update { it.copy(statusBanner = msg) }
            }
            if (lastError != null) {
                _cloudError.value = lastError
            }
            refreshCloudFiles(provider, "", currentFolderIdOrPath)
        }
    }

    // --- MODULE 4: HELP & SUPPORT (FIRESTORE) ---

    fun submitSupportTicket(
        subject: String,
        category: SupportCategory,
        description: String,
        includeDiagnostics: Boolean,
        attachmentName: String,
        onResult: (Result<String>) -> Unit
    ) {
        viewModelScope.launch {
            val res = supportRepo.submitSupportTicket(subject, category, description, includeDiagnostics, attachmentName)
            res.onSuccess { id ->
                _workspace.update { it.copy(statusBanner = "Support ticket #$id submitted.") }
            }
            onResult(res)
        }
    }

    fun submitFeatureRequest(
        title: String,
        category: FeatureCategory,
        description: String,
        attachmentName: String,
        onResult: (Result<String>) -> Unit
    ) {
        viewModelScope.launch {
            val res = supportRepo.submitFeatureRequest(title, category, description, attachmentName)
            res.onSuccess { id ->
                _workspace.update { it.copy(statusBanner = "Feature request #$id submitted.") }
            }
            onResult(res)
        }
    }

    // --- MODULE 5: PDF SPACES ---

    private fun loadPdfSpaces() {
        val raw = spacesPrefs.getString("spaces_json", null).orEmpty()
        if (raw.isBlank()) {
            _pdfSpaces.value = emptyList()
            return
        }
        runCatching {
            val arr = JSONArray(raw)
            val parsed = buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val docsArr = obj.optJSONArray("docs") ?: JSONArray()
                    val docPaths = buildList {
                        for (j in 0 until docsArr.length()) add(docsArr.getString(j))
                    }
                    add(
                        PdfSpaceCollection(
                            id = obj.getString("id"),
                            name = obj.getString("name"),
                            description = obj.optString("description", ""),
                            documentPaths = docPaths,
                            createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                        )
                    )
                }
            }
            _pdfSpaces.value = parsed
        }
    }

    private fun persistPdfSpaces(list: List<PdfSpaceCollection>) {
        _pdfSpaces.value = list
        val arr = JSONArray()
        list.forEach { sp ->
            val obj = JSONObject()
                .put("id", sp.id)
                .put("name", sp.name)
                .put("description", sp.description)
                .put("createdAt", sp.createdAt)
                .put("docs", JSONArray(sp.documentPaths))
            arr.put(obj)
        }
        spacesPrefs.edit().putString("spaces_json", arr.toString()).apply()
    }

    fun createPdfSpace(name: String, description: String, docPaths: List<String>) {
        val cleanName = name.trim()
        if (cleanName.isBlank()) return
        val newSpace = PdfSpaceCollection(
            id = "sp_${UUID.randomUUID().toString().replace("-", "").take(10)}",
            name = cleanName,
            description = description.trim(),
            documentPaths = docPaths.distinct()
        )
        persistPdfSpaces(listOf(newSpace) + _pdfSpaces.value)
        _workspace.update { it.copy(statusBanner = "Created PDF Space '${newSpace.name}'.") }
    }

    fun deletePdfSpace(spaceId: String) {
        persistPdfSpaces(_pdfSpaces.value.filterNot { it.id == spaceId })
        _workspace.update { it.copy(statusBanner = "Removed PDF Space. Original PDFs remain in your workspace.") }
    }

    fun addDocumentToSpace(spaceId: String, docPath: String) {
        val updated = _pdfSpaces.value.map { sp ->
            if (sp.id == spaceId) sp.copy(documentPaths = (sp.documentPaths + docPath).distinct()) else sp
        }
        persistPdfSpaces(updated)
    }

    fun removeDocumentFromSpace(spaceId: String, docPath: String) {
        val updated = _pdfSpaces.value.map { sp ->
            if (sp.id == spaceId) sp.copy(documentPaths = sp.documentPaths.filterNot { it == docPath }) else sp
        }
        persistPdfSpaces(updated)
    }

    fun attemptSilentGoogleSignIn(activity: Activity) {
        viewModelScope.launch {
            runCatching { authManager.attemptSilentGoogleSignIn(activity) }
            toolAccessManager.refreshAccessState()
        }
    }

    fun signInWithGoogle(activity: Activity, onSuccess: () -> Unit = {}) {
        viewModelScope.launch {
            authManager.signInWithGoogle(activity)
                .onSuccess {
                    prefsRepo.setGuestMode(false)
                    toolAccessManager.refreshAccessState()
                    _workspace.update {
                        it.copy(statusBanner = "Signed in with Google. All 20 PDF tools unlocked free!")
                    }
                    onSuccess()
                }
                .onFailure { err ->
                    toolAccessManager.refreshAccessState()
                    _workspace.update {
                        it.copy(statusBanner = err.localizedMessage ?: "Google Sign-In failed. Please try again.")
                    }
                }
        }
    }

    fun continueAsGuest() {
        viewModelScope.launch {
            prefsRepo.setGuestMode(true)
            authManager.setGuestModeActive(true)
            toolAccessManager.refreshAccessState()
        }
    }

    fun updateDisplayName(newName: String) {
        viewModelScope.launch {
            authManager.updateDisplayName(newName).onSuccess {
                userCloudRepo.updateDisplayName(newName)
            }
        }
    }

    fun signOut(context: Context) {
        viewModelScope.launch {
            authManager.signOut(context)
            toolAccessManager.refreshAccessState()
            prefsRepo.setGuestMode(true)
            _aiState.value = AiUiState.Idle
            _cloudItems.value = emptyList()
            _cloudError.value = null
            _workspace.update {
                it.copy(
                    aiConsentApprovedPaths = emptySet(),
                    statusBanner = "Signed out. Guest Mode active (5 free tools); your local PDFs remain intact."
                )
            }
        }
    }

    fun deleteAccount(context: Context) {
        viewModelScope.launch {
            authManager.deleteAccount(context).onSuccess {
                toolAccessManager.refreshAccessState()
                prefsRepo.setGuestMode(true)
                _aiState.value = AiUiState.Idle
                _cloudItems.value = emptyList()
                _cloudError.value = null
                _workspace.update {
                    it.copy(
                        aiConsentApprovedPaths = emptySet(),
                        statusBanner = "Account deleted. Guest Mode active; local PDFs were preserved."
                    )
                }
            }
        }
    }

    fun registerAndOpenGeneratedPdf(file: File) {
        viewModelScope.launch {
            indexFileInRoom(file)
            openDocument(file.absolutePath)
            _workspace.update { it.copy(statusBanner = "Saved '${file.name}' to local workspace.") }
        }
    }

    fun showStatusMessage(message: String) {
        _workspace.update { it.copy(statusBanner = message) }
    }

    fun generateAiCreativeDraft(
        prompt: String,
        onDraftReady: (heading: String, subheading: String, body: String) -> Unit
    ) {
        if (!guardToolExecution(PdfToolId.AI_ASSISTANT)) return
        if (!preferences.value.generativeAiEnabled) {
            _workspace.update {
                it.copy(statusBanner = "Generative AI is disabled in Preferences. Opening editable offline template.")
            }
            onDraftReady(
                prompt.uppercase().take(48),
                "Created Offline in PaperPilot Studio",
                "Draft topic: $prompt\n\nCustomize this template directly and export as PDF or PNG."
            )
            return
        }
        viewModelScope.launch {
            _workspace.update { it.copy(isProcessing = true, processingProgress = 0.35f, processingLabel = "Drafting with PaperPilot AI...") }
            runCatching { aiService.generateCreativeDraft(prompt) }.fold(
                onSuccess = { (h, sub, body) ->
                    _workspace.update { it.copy(isProcessing = false, processingProgress = 0f) }
                    onDraftReady(h, sub, body)
                },
                onFailure = { err ->
                    _workspace.update {
                        it.copy(
                            isProcessing = false,
                            processingProgress = 0f,
                            statusBanner = err.localizedMessage ?: "Online AI is unavailable right now. Opening editable template instead."
                        )
                    }
                    onDraftReady(
                        prompt.uppercase().take(48),
                        "Created in PaperPilot Studio",
                        "Draft topic: $prompt\n\nCustomize this template directly and export as PDF or PNG."
                    )
                }
            )
        }
    }

    fun completeOnboarding() {
        viewModelScope.launch { prefsRepo.setOnboardingCompleted() }
    }

    fun clearTempCache() {
        PdfEngineCore.clearTempFiles(appContext)
        _workspace.update { it.copy(statusBanner = "Temporary processing cache cleared securely.") }
    }

    fun dismissBanner() {
        _workspace.update { it.copy(statusBanner = null) }
    }

    fun dismissOutcome() {
        _workspace.update { it.copy(lastOutcome = null) }
    }

    fun cancelActiveOperation() {
        activeJob?.cancel()
        _workspace.update { it.copy(isProcessing = false, processingProgress = 0f, processingLabel = "", statusBanner = "Operation cancelled safely. Original files preserved.") }
    }

    // --- LOCAL FILE MANAGEMENT (MODULE 18) ---

    fun importMultipleExternalUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        if (uris.size == 1) {
            importExternalUri(uris.first(), openImmediately = true)
            return
        }
        viewModelScope.launch {
            _workspace.update { it.copy(isProcessing = true, processingProgress = 0.25f, processingLabel = "Importing ${uris.size} files safely...") }
            var importedCount = 0
            var lastPdfPath: String? = null
            uris.forEachIndexed { idx, uri ->
                _workspace.update {
                    it.copy(
                        processingProgress = (idx + 1f) / uris.size.coerceAtLeast(1),
                        processingLabel = "Importing file ${idx + 1} of ${uris.size}..."
                    )
                }
                PdfEngineCore.importUriToWorkspace(appContext, uri).onSuccess { file ->
                    importedCount++
                    if (file.extension.equals("pdf", true)) {
                        indexFileInRoom(file)
                        lastPdfPath = file.absolutePath
                    } else if (file.extension.lowercase() in setOf("txt", "html", "htm")) {
                        val raw = runCatching { file.readText() }.getOrDefault("")
                        ConversionAndImageEngine.textOrHtmlToPdf(appContext, file.nameWithoutExtension, raw, file.extension.lowercase() != "txt")
                            .outputFile?.let { indexFileInRoom(it); lastPdfPath = it.absolutePath }
                    } else {
                        ConversionAndImageEngine.officeToPdf(appContext, file)
                            .outputFile?.let { indexFileInRoom(it); lastPdfPath = it.absolutePath }
                    }
                }
            }
            _workspace.update {
                it.copy(
                    isProcessing = false,
                    processingProgress = 0f,
                    statusBanner = "Imported $importedCount of ${uris.size} file(s) into PaperPilot."
                )
            }
            lastPdfPath?.let { openDocument(it) }
        }
    }

    fun importExternalUri(uri: Uri, openImmediately: Boolean = true) {
        viewModelScope.launch {
            _workspace.update { it.copy(isProcessing = true, processingProgress = 0.3f, processingLabel = "Importing document safely...") }
            val result = PdfEngineCore.importUriToWorkspace(appContext, uri)
            _workspace.update { it.copy(isProcessing = false, processingProgress = 0f) }
            result.fold(
                onSuccess = { file ->
                    when (file.extension.lowercase()) {
                        "pdf" -> {
                            indexFileInRoom(file)
                            if (openImmediately) openDocument(file.absolutePath)
                            _workspace.update { it.copy(statusBanner = "Imported '${file.name}' into local workspace.") }
                        }
                        "txt", "html", "htm" -> {
                            val raw = runCatching { file.readText() }.getOrDefault("")
                            convertTextOrHtmlToPdf(file.nameWithoutExtension, raw, isHtml = file.extension.lowercase() != "txt")
                        }
                        else -> {
                            convertOfficeFile(file)
                        }
                    }
                },
                onFailure = { err ->
                    _workspace.update { it.copy(statusBanner = err.localizedMessage ?: "Failed to import file.") }
                }
            )
        }
    }

    fun toggleStar(doc: LocalDocumentEntity) {
        viewModelScope.launch { docDao.setStarred(doc.filePath, !doc.starred) }
    }

    fun renameDocument(doc: LocalDocumentEntity, newBaseName: String) {
        viewModelScope.launch {
            val clean = newBaseName.trim().removeSuffix(".pdf").replace(Regex("[^a-zA-Z0-9_\\- ]"), "_")
            if (clean.isEmpty()) return@launch
            val oldFile = File(doc.filePath)
            val newFile = File(oldFile.parentFile, "$clean.pdf")
            if (oldFile.exists() && !newFile.exists() && oldFile.renameTo(newFile)) {
                docDao.renameDocument(doc.filePath, newFile.absolutePath, newFile.name)
                bookmarkDao.updateDocumentPath(doc.filePath, newFile.absolutePath)
                _workspace.update { state ->
                    val updatedTabs = state.openTabPaths.map { if (it == doc.filePath) newFile.absolutePath else it }
                    val active = if (state.activeDocPath == doc.filePath) newFile.absolutePath else state.activeDocPath
                    state.copy(openTabPaths = updatedTabs, activeDocPath = active, statusBanner = "Renamed to ${newFile.name}")
                }
            } else if (newFile.exists()) {
                _workspace.update { it.copy(statusBanner = "A file named '${newFile.name}' already exists.") }
            }
        }
    }

    fun copyDocument(doc: LocalDocumentEntity) {
        viewModelScope.launch {
            val source = File(doc.filePath)
            if (!source.exists()) return@launch
            val parent = source.parentFile ?: PdfEngineCore.documentsDir(appContext)
            val base = source.nameWithoutExtension
            var counter = 1
            var target = File(parent, "${base}_Copy.pdf")
            while (target.exists()) {
                counter++
                target = File(parent, "${base}_Copy_$counter.pdf")
            }
            runCatching {
                source.copyTo(target, overwrite = false)
                indexFileInRoom(target)
                _workspace.update { it.copy(statusBanner = "Copied locally to '${target.name}'") }
            }.onFailure { err ->
                _workspace.update { it.copy(statusBanner = err.localizedMessage ?: "Failed to copy document.") }
            }
        }
    }

    fun createLocalFolder(folderName: String) {
        val clean = folderName.trim().replace(Regex("[^a-zA-Z0-9_\\- ]"), "_")
        if (clean.isEmpty()) return
        val dir = File(PdfEngineCore.documentsDir(appContext), clean)
        if (!dir.exists() && dir.mkdirs()) {
            refreshLocalFolders()
            _workspace.update { it.copy(statusBanner = "Created local folder '$clean'.") }
        } else if (dir.exists()) {
            _workspace.update { it.copy(statusBanner = "Folder '$clean' already exists.") }
        }
    }

    fun moveDocumentToFolder(doc: LocalDocumentEntity, targetFolderName: String?) {
        viewModelScope.launch {
            val source = File(doc.filePath)
            if (!source.exists()) return@launch
            val root = PdfEngineCore.documentsDir(appContext)
            val targetDir = if (targetFolderName.isNullOrBlank()) root else File(root, targetFolderName).apply { mkdirs() }
            val dest = File(targetDir, source.name)
            if (dest.absolutePath == source.absolutePath) return@launch
            if (!dest.exists() && source.renameTo(dest)) {
                docDao.renameDocument(doc.filePath, dest.absolutePath, dest.name)
                bookmarkDao.updateDocumentPath(doc.filePath, dest.absolutePath)
                _workspace.update { state ->
                    val updatedTabs = state.openTabPaths.map { if (it == doc.filePath) dest.absolutePath else it }
                    val active = if (state.activeDocPath == doc.filePath) dest.absolutePath else state.activeDocPath
                    state.copy(
                        openTabPaths = updatedTabs,
                        activeDocPath = active,
                        statusBanner = "Moved '${dest.name}' to ${targetFolderName ?: "Workspace Root"}"
                    )
                }
            } else if (dest.exists()) {
                _workspace.update { it.copy(statusBanner = "A file named '${dest.name}' already exists in that folder.") }
            }
        }
    }

    fun deleteDocument(doc: LocalDocumentEntity) {
        viewModelScope.launch {
            File(doc.filePath).delete()
            docDao.deleteByPath(doc.filePath)
            bookmarkDao.deleteByFilePath(doc.filePath)
            if (authState.value.isSignedIn) {
                launch(Dispatchers.IO) {
                    runCatching { userCloudRepo.deleteDocumentMetadata(doc.filePath) }
                }
            }
            _workspace.update { state ->
                val tabs = state.openTabPaths.filterNot { it == doc.filePath }
                val active = if (state.activeDocPath == doc.filePath) tabs.firstOrNull() else state.activeDocPath
                state.copy(openTabPaths = tabs, activeDocPath = active, statusBanner = "Deleted '${doc.displayName}'")
            }
            renderActivePage()
        }
    }

    fun exportDocumentToUri(sourcePath: String, destUri: Uri) {
        viewModelScope.launch {
            val res = PdfEngineCore.exportFileToUri(appContext, File(sourcePath), destUri)
            _workspace.update {
                it.copy(
                    statusBanner = res.fold(
                        onSuccess = { "Document exported successfully." },
                        onFailure = { e -> e.localizedMessage ?: "Export failed." }
                    )
                )
            }
        }
    }

    fun createShareIntent(filePath: String): Intent? {
        val file = File(filePath)
        if (!file.exists()) return null
        val authority = "${appContext.packageName}.fileprovider"
        val uri = runCatching {
            FileProvider.getUriForFile(appContext, authority, file)
        }.getOrElse {
            val sharedDir = File(appContext.cacheDir, "shared").apply { mkdirs() }
            val copy = File(sharedDir, file.name)
            runCatching { file.copyTo(copy, overwrite = true) }.getOrNull() ?: return null
            runCatching { FileProvider.getUriForFile(appContext, authority, copy) }.getOrNull() ?: return null
        }
        val mime = when (file.extension.lowercase()) {
            "pdf" -> "application/pdf"
            "png" -> "image/png"
            "jpg", "jpeg" -> "image/jpeg"
            "webp" -> "image/webp"
            "bmp" -> "image/bmp"
            "txt" -> "text/plain"
            "zip" -> "application/zip"
            "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
            else -> "*/*"
        }
        return Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun printPdfDocument(hostContext: Context, filePath: String) {
        val file = File(filePath)
        if (!file.exists()) {
            _workspace.update { it.copy(statusBanner = "PDF file not found for printing.") }
            return
        }
        val printManager = hostContext.getSystemService(Context.PRINT_SERVICE) as? PrintManager
        if (printManager == null) {
            _workspace.update { it.copy(statusBanner = "Android Print Service is unavailable on this device.") }
            return
        }
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder(file.name)
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
                    .build()
                callback.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>,
                destination: ParcelFileDescriptor,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback
            ) {
                try {
                    file.inputStream().use { input ->
                        java.io.FileOutputStream(destination.fileDescriptor).use { output ->
                            input.copyTo(output)
                        }
                    }
                    if (cancellationSignal?.isCanceled == true) {
                        callback.onWriteCancelled()
                    } else {
                        callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                    }
                } catch (e: Exception) {
                    callback.onWriteFailed(e.localizedMessage)
                }
            }
        }
        runCatching {
            printManager.print("PaperPilot_${file.nameWithoutExtension}", adapter, null)
        }.onFailure { err ->
            _workspace.update { it.copy(statusBanner = err.localizedMessage ?: "Failed to start print job.") }
        }
    }

    // --- MULTI-TAB READER & WORKSPACE (TOOL 01) ---

    fun openDocument(filePath: String, pushUndoPrevious: Boolean = false, initialPageIndex: Int? = null) {
        val file = File(filePath)
        if (!file.exists()) return
        val current = _workspace.value.activeDocPath
        if (pushUndoPrevious && current != null && current != filePath) {
            undoStack.addLast(current)
            redoStack.clear()
        }
        viewModelScope.launch {
            val savedLastPage = docDao.getByPath(filePath)?.lastPageIndex ?: 0
            docDao.touchLastOpened(filePath)
            val count = PdfReaderRenderer.getPageCount(appContext, file)
            val props = PdfReaderRenderer.inspectProperties(appContext, file).getOrNull()
            val fields = PdfSecurityAndFormsEngine.readFormFields(appContext, file).getOrDefault(emptyList())
            val requestedPage = initialPageIndex ?: savedLastPage
            val safePage = requestedPage.coerceIn(0, (count - 1).coerceAtLeast(0))
            _workspace.update { state ->
                val tabs = if (filePath in state.openTabPaths) state.openTabPaths else (state.openTabPaths + filePath).takeLast(6)
                state.copy(
                    openTabPaths = tabs,
                    activeDocPath = filePath,
                    currentPageIndex = safePage,
                    totalPages = count,
                    searchMatches = emptyList(),
                    documentProperties = props,
                    formFields = fields,
                    canUndo = undoStack.isNotEmpty(),
                    canRedo = redoStack.isNotEmpty(),
                    pageRenderError = null
                )
            }
            renderActivePage()
        }
    }

    fun closeTab(filePath: String) {
        _workspace.update { state ->
            val nextTabs = state.openTabPaths.filterNot { it == filePath }
            val nextActive = if (state.activeDocPath == filePath) nextTabs.lastOrNull() else state.activeDocPath
            state.copy(openTabPaths = nextTabs, activeDocPath = nextActive)
        }
        renderActivePage()
    }

    fun onEditorSavedFile(savedFile: File, overwrittenInPlace: Boolean) {
        viewModelScope.launch {
            indexFileInRoom(savedFile)
            openDocument(savedFile.absolutePath, pushUndoPrevious = !overwrittenInPlace)
            _workspace.update {
                it.copy(
                    statusBanner = if (overwrittenInPlace) {
                        "Saved verified edits to ${savedFile.name}"
                    } else {
                        "Saved copy as ${savedFile.name}"
                    }
                )
            }
        }
    }

    fun undoWorkspaceEdit() {
        val prev = undoStack.removeLastOrNull() ?: return
        _workspace.value.activeDocPath?.let { redoStack.addLast(it) }
        openDocument(prev, pushUndoPrevious = false)
    }

    fun redoWorkspaceEdit() {
        val next = redoStack.removeLastOrNull() ?: return
        _workspace.value.activeDocPath?.let { undoStack.addLast(it) }
        openDocument(next, pushUndoPrevious = false)
    }

    fun goToPage(index: Int) {
        val maxIdx = (_workspace.value.totalPages - 1).coerceAtLeast(0)
        val clamped = index.coerceIn(0, maxIdx)
        val activePath = _workspace.value.activeDocPath
        _workspace.update { it.copy(currentPageIndex = clamped) }
        if (activePath != null) {
            viewModelScope.launch { docDao.updateLastReadPage(activePath, clamped) }
        }
        renderActivePage()
    }

    fun setZoom(scale: Float) {
        _workspace.update { it.copy(zoomScale = scale.coerceIn(0.6f, 3.0f)) }
    }

    fun renderActivePage() {
        renderJob?.cancel()
        val state = _workspace.value
        val path = state.activeDocPath ?: run {
            _workspace.update { it.copy(renderedPage = null, secondSpreadPage = null) }
            return
        }
        renderJob = viewModelScope.launch {
            _workspace.update { it.copy(isRenderingPage = true, pageRenderError = null) }
            val file = File(path)
            val width = (1080 * state.zoomScale.coerceAtMost(1.8f)).toInt()
            val primary = PdfReaderRenderer.renderPageBitmap(file, state.currentPageIndex, width, state.darkReadingMode)
            val secondary = if (state.viewMode == ReaderViewMode.TWO_PAGE && state.currentPageIndex + 1 < state.totalPages) {
                PdfReaderRenderer.renderPageBitmap(file, state.currentPageIndex + 1, width / 2, state.darkReadingMode).getOrNull()
            } else null

            primary.fold(
                onSuccess = { bmp ->
                    _workspace.update {
                        it.copy(isRenderingPage = false, renderedPage = bmp, secondSpreadPage = secondary, pageRenderError = null)
                    }
                },
                onFailure = { err ->
                    _workspace.update {
                        it.copy(isRenderingPage = false, renderedPage = null, secondSpreadPage = null, pageRenderError = err.localizedMessage ?: "Unable to render PDF page.")
                    }
                }
            )
        }
    }

    fun searchActiveDocument(query: String) {
        val path = _workspace.value.activeDocPath ?: return
        _workspace.update { it.copy(searchQuery = query) }
        viewModelScope.launch {
            val matches = PdfReaderRenderer.searchInDocument(appContext, File(path), query).getOrDefault(emptyList())
            _workspace.update { it.copy(searchMatches = matches) }
        }
    }

    fun addBookmark(label: String) {
        val state = _workspace.value
        val path = state.activeDocPath ?: return
        viewModelScope.launch {
            bookmarkDao.insertBookmark(
                BookmarkEntity(
                    filePath = path,
                    pageIndex = state.currentPageIndex,
                    label = label.trim().ifBlank { "Page ${state.currentPageIndex + 1}" }
                )
            )
            _workspace.update { it.copy(statusBanner = "Bookmarked page ${state.currentPageIndex + 1}.") }
        }
    }

    fun deleteBookmark(id: Long) {
        viewModelScope.launch { bookmarkDao.deleteBookmark(id) }
    }

    fun toggleReadAloud() {
        val state = _workspace.value
        if (state.isReadingAloud) {
            tts?.stop()
            _workspace.update { it.copy(isReadingAloud = false) }
            return
        }
        val path = state.activeDocPath ?: return
        viewModelScope.launch {
            val text = PdfReaderRenderer.extractPageText(appContext, File(path), state.currentPageIndex).getOrDefault("")
            if (text.isBlank()) {
                _workspace.update { it.copy(statusBanner = "No selectable text on page ${state.currentPageIndex + 1}. Run OCR first to enable Read Aloud.") }
                return@launch
            }
            if (ttsReady) {
                tts?.speak(text.take(3500), TextToSpeech.QUEUE_FLUSH, null, "paperpilot_tts")
                _workspace.update { it.copy(isReadingAloud = true, statusBanner = "Reading page ${state.currentPageIndex + 1} aloud...") }
            } else {
                _workspace.update { it.copy(statusBanner = "Text-to-Speech engine initializing on this device.") }
            }
        }
    }

    // --- WORKSPACE EDIT, ANNOTATE, FORMS, REDACT & DESIGN ACTIONS ---

    private fun launchPdfWork(
        label: String,
        openResultInWorkspace: Boolean = true,
        pushUndo: Boolean = false,
        block: suspend ((Float, String) -> Unit) -> ProcessingOutcome
    ) {
        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            _workspace.update { it.copy(isProcessing = true, processingProgress = 0.08f, processingLabel = label) }
            val outcome = block { progress, msg ->
                _workspace.update { it.copy(processingProgress = progress, processingLabel = msg) }
            }
            if (outcome.outputFile != null && outcome.outputFile.extension.equals("pdf", true)) {
                indexFileInRoom(outcome.outputFile)
                if (openResultInWorkspace) {
                    openDocument(outcome.outputFile.absolutePath, pushUndoPrevious = pushUndo)
                }
            }
            val sourceDocName = _workspace.value.activeDocPath?.let { File(it).name } ?: "Workspace"
            historyDao.insertJob(
                ProcessingJobEntity(
                    operationName = outcome.operationName,
                    sourceName = sourceDocName,
                    outputPath = outcome.outputFile?.absolutePath,
                    inputBytes = outcome.inputBytes,
                    outputBytes = outcome.outputBytes,
                    succeeded = outcome.success,
                    summary = outcome.message
                )
            )
            if (authState.value.isSignedIn) {
                launch(Dispatchers.IO) {
                    runCatching {
                        userCloudRepo.logToolActivity(
                            toolId = outcome.operationName,
                            documentName = outcome.outputFile?.name ?: sourceDocName,
                            succeeded = outcome.success
                        )
                    }
                }
            }
            _workspace.update { it.copy(isProcessing = false, processingProgress = 0f, lastOutcome = outcome) }
        }
    }

    fun addTextToActivePage(
        text: String,
        fontChoice: PdfEditorAndAnnotator.FontChoice,
        fontSize: Float,
        bold: Boolean,
        italic: Boolean,
        underline: Boolean,
        xFrac: Float,
        yFrac: Float,
        hyperlinkUrl: String
    ) {
        if (!guardToolExecution(PdfToolId.PDF_EDITOR)) return
        val path = _workspace.value.activeDocPath ?: return
        val pageIdx = _workspace.value.currentPageIndex
        launchPdfWork("Writing text into PDF stream...", pushUndo = true) {
            PdfEditorAndAnnotator.addFormattedText(
                context = appContext,
                source = File(path),
                pageIndex = pageIdx,
                text = text,
                xFraction = xFrac,
                yFractionFromTop = yFrac,
                fontSize = fontSize,
                fontChoice = fontChoice,
                bold = bold,
                italic = italic,
                underline = underline,
                hyperlinkUrl = hyperlinkUrl.takeIf { it.isNotBlank() }
            )
        }
    }

    fun findAndReplaceText(find: String, replace: String) {
        if (!guardToolExecution(PdfToolId.PDF_EDITOR)) return
        val path = _workspace.value.activeDocPath ?: return
        launchPdfWork("Updating PDF content streams...", pushUndo = true) {
            PdfEditorAndAnnotator.findAndReplaceStreamText(appContext, File(path), find, replace)
        }
    }

    fun insertImageIntoActivePage(uri: Uri, xFrac: Float, yFrac: Float, widthFrac: Float, rotationDeg: Float) {
        if (!guardToolExecution(PdfToolId.PDF_EDITOR)) return
        val path = _workspace.value.activeDocPath ?: return
        val pageIdx = _workspace.value.currentPageIndex
        launchPdfWork("Embedding image into PDF...", pushUndo = true) {
            val bmp = ConversionAndImageEngine.decodeUriBitmap(appContext, uri).getOrElse {
                return@launchPdfWork ProcessingOutcome(false, "Insert Image", message = it.localizedMessage ?: "Failed to decode image.")
            }
            try {
                PdfEditorAndAnnotator.insertImage(appContext, File(path), pageIdx, bmp, xFrac, yFrac, widthFrac, rotationDeg)
            } finally {
                bmp.recycle()
            }
        }
    }

    fun applyAnnotationToActivePage(
        tool: AnnotationTool,
        noteText: String,
        xFrac: Float,
        yFrac: Float,
        freehandPoints: List<Pair<Float, Float>> = emptyList()
    ) {
        if (!guardToolExecution(PdfToolId.ANNOTATE_PDF)) return
        val path = _workspace.value.activeDocPath ?: return
        val pageIdx = _workspace.value.currentPageIndex
        launchPdfWork("Saving ${tool.label} annotation...", pushUndo = true) {
            PdfEditorAndAnnotator.applyAnnotation(
                context = appContext,
                source = File(path),
                pageIndex = pageIdx,
                tool = tool,
                noteText = noteText,
                xFraction = xFrac,
                yFractionFromTop = yFrac,
                freehandNormalizedPoints = freehandPoints
            )
        }
    }

    fun applyPageDesignToActiveDoc(
        watermarkText: String,
        opacity: Float,
        size: Float,
        addPageNumbers: Boolean,
        batesPrefix: String,
        batesStart: Int,
        header: String,
        footer: String,
        border: Boolean,
        tintBg: Boolean
    ) {
        if (!guardToolExecution(PdfToolId.WATERMARK_DESIGN)) return
        val path = _workspace.value.activeDocPath ?: return
        launchPdfWork("Applying page design...", pushUndo = true) {
            PdfEditorAndAnnotator.applyPageDesign(
                context = appContext,
                source = File(path),
                watermarkText = watermarkText,
                watermarkOpacity = opacity,
                watermarkSize = size,
                addPageNumbers = addPageNumbers,
                batesPrefix = batesPrefix,
                batesStartNumber = batesStart,
                headerText = header,
                footerText = footer,
                addPageBorder = border,
                tintBackground = tintBg
            )
        }
    }

    fun addFormFieldToActivePage(
        name: String,
        type: FormFieldType,
        xFrac: Float,
        yFrac: Float,
        required: Boolean = false,
        defaultValue: String = "",
        dropdownOptions: List<String> = listOf("Option A", "Option B", "Option C")
    ) {
        if (!guardToolExecution(PdfToolId.CREATE_FORM)) return
        val path = _workspace.value.activeDocPath ?: return
        val pageIdx = _workspace.value.currentPageIndex
        launchPdfWork("Adding ${type.label}...", pushUndo = true) {
            PdfSecurityAndFormsEngine.addInteractiveFormField(
                context = appContext,
                source = File(path),
                pageIndex = pageIdx,
                fieldName = name,
                fieldType = type,
                xFraction = xFrac,
                yFractionFromTop = yFrac,
                required = required,
                defaultValue = defaultValue,
                dropdownOptions = dropdownOptions
            )
        }
    }

    fun fillFormFieldsActiveDocument(values: Map<String, String>) {
        if (!guardToolExecution(PdfToolId.CREATE_FORM)) return
        val path = _workspace.value.activeDocPath ?: return
        launchPdfWork("Saving form values...", pushUndo = true) {
            PdfSecurityAndFormsEngine.fillFormFields(
                context = appContext,
                source = File(path),
                fieldValues = values
            )
        }
    }

    fun runPermanentRedaction(sourcePath: String, termsCsv: String, scrubMetadata: Boolean) {
        if (!guardToolExecution(PdfToolId.REDACT_PDF)) return
        val terms = termsCsv.split(",", "\n").map { it.trim() }.filter { it.isNotEmpty() }
        viewModelScope.launch {
            _workspace.update { it.copy(isProcessing = true, processingProgress = 0.25f, processingLabel = "Stripping content streams & verifying redaction...") }
            val result = PdfSecurityAndFormsEngine.redactPermanently(appContext, File(sourcePath), terms, scrubMetadata = scrubMetadata)
            result.fold(
                onSuccess = { audit ->
                    indexFileInRoom(audit.outputFile)
                    openDocument(audit.outputFile.absolutePath, pushUndoPrevious = true)
                    historyDao.insertJob(
                        ProcessingJobEntity(
                            operationName = "Permanent Redaction",
                            sourceName = File(sourcePath).name,
                            outputPath = audit.outputFile.absolutePath,
                            outputBytes = audit.outputFile.length(),
                            succeeded = audit.verifiedClean,
                            summary = if (audit.verifiedClean) "Verified clean: 0 sensitive matches remain." else "${audit.remainingOccurrences} match(es) remained."
                        )
                    )
                    _workspace.update {
                        it.copy(
                            isProcessing = false,
                            lastRedactionAudit = audit,
                            statusBanner = if (audit.verifiedClean) "Verified Permanently Redacted (0 matches remaining)." else "Redaction completed with warnings."
                        )
                    }
                },
                onFailure = { err ->
                    _workspace.update { it.copy(isProcessing = false, statusBanner = err.localizedMessage ?: "Redaction failed.") }
                }
            )
        }
    }

    // --- STANDALONE TOOL WORKFLOWS (MODULES 03, 04, 05, 06, 07, 10, 12, 15, 19, 20) ---

    fun mergeDocuments(paths: List<String>, outputName: String) {
        launchPdfWork("Merging ${paths.size} PDFs...") { progress ->
            PdfPageManager.mergePdfs(appContext, paths.map { File(it) }, outputName, progress)
        }
    }

    fun splitDocumentByRange(path: String, startPage: Int, endPage: Int) {
        launchPdfWork("Splitting PDF pages $startPage–$endPage...") { progress ->
            PdfPageManager.splitByRange(appContext, File(path), startPage, endPage, progress)
        }
    }

    fun splitDocumentIntoSingles(path: String) {
        launchPdfWork("Splitting into individual pages...") { progress ->
            val outcome = PdfPageManager.splitIntoIndividualPages(appContext, File(path), progress)
            outcome.extraOutputFiles.forEach { indexFileInRoom(it) }
            outcome
        }
    }

    fun splitDocumentIntoEqualSections(path: String, sectionCount: Int) {
        launchPdfWork("Splitting into $sectionCount equal sections...") { progress ->
            val outcome = PdfPageManager.splitIntoEqualSections(appContext, File(path), sectionCount, progress)
            outcome.extraOutputFiles.forEach { indexFileInRoom(it) }
            outcome
        }
    }

    fun splitDocumentByFileSize(path: String, maxSizeKb: Int) {
        launchPdfWork("Splitting by max file size (${maxSizeKb} KB)...") { progress ->
            val outcome = PdfPageManager.splitByMaxFileSize(appContext, File(path), maxSizeKb, progress)
            outcome.extraOutputFiles.forEach { indexFileInRoom(it) }
            outcome
        }
    }

    fun applyPageOrganization(
        path: String,
        order: List<Int>,
        rotations: Map<Int, Int>,
        cropPct: Float,
        insertBlankAfter: Int?
    ) {
        if (!guardToolExecution(PdfToolId.ORGANIZE_PAGES)) return
        launchPdfWork("Saving organized pages...", pushUndo = true) { progress ->
            PdfPageManager.organizePages(appContext, File(path), order, rotations, cropPct, insertBlankAfter, progress)
        }
    }

    fun compressDocument(path: String, preset: CompressionPreset, quality: Int, targetKb: Int?) {
        launchPdfWork("Compressing PDF...") { progress ->
            PdfCompressRepairCompareEngine.compressPdf(appContext, File(path), preset, quality, targetKb, onProgress = progress)
        }
    }

    fun repairAndValidateDocument(path: String) {
        if (!guardToolExecution(PdfToolId.COMPRESS_PDF)) return
        viewModelScope.launch {
            _workspace.update { it.copy(isProcessing = true, processingProgress = 0.4f, processingLabel = "Validating PDF integrity...") }
            val res = PdfCompressRepairCompareEngine.validateAndRepairPdf(appContext, File(path), attemptRepair = true)
            res.fold(
                onSuccess = { report ->
                    report.repairedFile?.let { indexFileInRoom(it) }
                    _workspace.update { it.copy(isProcessing = false, lastIntegrityReport = report) }
                },
                onFailure = { err ->
                    _workspace.update { it.copy(isProcessing = false, statusBanner = err.localizedMessage ?: "Validation error.") }
                }
            )
        }
    }

    fun protectDocument(path: String, userPass: String, ownerPass: String, allowPrint: Boolean, allowCopy: Boolean, allowModify: Boolean, scrubMeta: Boolean) {
        if (!guardToolExecution(PdfToolId.PROTECT_PDF)) return
        launchPdfWork("Encrypting PDF (AES-128)...", openResultInWorkspace = false) {
            PdfSecurityAndFormsEngine.protectPdf(appContext, File(path), userPass, ownerPass, allowPrint, allowCopy, allowModify, scrubMeta)
        }
    }

    fun unlockDocument(path: String, password: String) {
        if (!guardToolExecution(PdfToolId.PROTECT_PDF)) return
        launchPdfWork("Unlocking encrypted PDF...") {
            PdfSecurityAndFormsEngine.unlockPdf(appContext, File(path), password)
        }
    }

    fun scrubMetadata(path: String) {
        if (!guardToolExecution(PdfToolId.PROTECT_PDF)) return
        launchPdfWork("Removing sensitive metadata...") {
            PdfSecurityAndFormsEngine.scrubMetadataOnly(appContext, File(path))
        }
    }

    fun convertPdfToOfficeOrFormat(path: String, target: String) {
        launchPdfWork("Converting PDF ($target)...", openResultInWorkspace = target == "PDF/A") { progress ->
            val src = File(path)
            when (target) {
                "DOCX" -> ConversionAndImageEngine.pdfToDocx(appContext, src)
                "XLSX" -> ConversionAndImageEngine.pdfToXlsx(appContext, src)
                "PPTX" -> ConversionAndImageEngine.pdfToPptx(appContext, src)
                "TXT" -> ConversionAndImageEngine.pdfToText(appContext, src)
                "PNG" -> ConversionAndImageEngine.pdfToImages(appContext, src, Bitmap.CompressFormat.PNG, 95, progress)
                "JPG" -> ConversionAndImageEngine.pdfToImages(appContext, src, Bitmap.CompressFormat.JPEG, 88, progress)
                "PDF/A" -> ConversionAndImageEngine.pdfToPdfA(appContext, src)
                else -> ProcessingOutcome(false, "Convert PDF", message = "Unsupported conversion target: $target")
            }
        }
    }

    fun convertOfficeFile(file: File) {
        launchPdfWork("Converting ${file.name} to PDF...") {
            ConversionAndImageEngine.officeToPdf(appContext, file)
        }
    }

    fun convertTextOrHtmlToPdf(title: String, body: String, isHtml: Boolean) {
        launchPdfWork(if (isHtml) "Converting HTML to PDF..." else "Creating PDF from text...") {
            ConversionAndImageEngine.textOrHtmlToPdf(appContext, title, body, isHtml)
        }
    }

    fun convertImageUrisToPdf(uris: List<Uri>, name: String, preserveQuality: Boolean = true) {
        launchPdfWork("Converting ${uris.size} image(s) to PDF...") {
            val bmps = uris.mapNotNull { ConversionAndImageEngine.decodeUriBitmap(appContext, it).getOrNull() }
            try {
                ConversionAndImageEngine.imagesToPdf(appContext, bmps, name, preserveQuality = preserveQuality)
            } finally {
                bmps.forEach { it.recycle() }
            }
        }
    }

    fun saveScannedBitmapsAsPdf(scans: List<Bitmap>, mode: ScanMode, filter: ScanColorFilter, cropFraction: Float, title: String) {
        if (!guardToolExecution(PdfToolId.SCAN_TO_PDF)) return
        launchPdfWork("Assembling ${mode.label} scan PDF...") {
            try {
                OcrAndScanEngine.buildScannedPdf(appContext, scans, mode, filter, cropFraction, title)
            } finally {
                scans.forEach { if (!it.isRecycled) it.recycle() }
            }
        }
    }

    fun runOcr(path: String, languageLabel: String, createSearchable: Boolean, extractTextFile: Boolean = false) {
        if (!guardToolExecution(PdfToolId.OCR_PDF)) return
        viewModelScope.launch {
            _workspace.update { it.copy(isProcessing = true, processingProgress = 0.1f, processingLabel = "Running on-device ML Kit OCR...") }
            val result = OcrAndScanEngine.runOcrOnPdf(appContext, File(path), languageLabel, createSearchable, extractTextFile) { p, m ->
                _workspace.update { it.copy(processingProgress = p, processingLabel = m) }
            }
            result.fold(
                onSuccess = { ocr ->
                    ocr.searchablePdf?.let { indexFileInRoom(it, ocrProcessed = true) }
                    historyDao.insertJob(
                        ProcessingJobEntity(
                            operationName = "OCR Recognition",
                            sourceName = File(path).name,
                            outputPath = ocr.searchablePdf?.absolutePath,
                            succeeded = true,
                            summary = "Recognized ${ocr.pages.size} page(s), avg ${(ocr.averageConfidence * 100).toInt()}% confidence." +
                                (ocr.exportedTextFile?.let { " TXT saved: ${it.name}" } ?: "")
                        )
                    )
                    _workspace.update { it.copy(isProcessing = false, lastOcrResult = ocr) }
                },
                onFailure = { err ->
                    _workspace.update { it.copy(isProcessing = false, statusBanner = err.localizedMessage ?: "OCR failed.") }
                }
            )
        }
    }

    fun compareTwoDocuments(leftPath: String, rightPath: String) {
        if (!guardToolExecution(PdfToolId.COMPARE_PDF)) return
        viewModelScope.launch {
            _workspace.update { it.copy(isProcessing = true, processingProgress = 0.3f, processingLabel = "Comparing text & visual diffs...") }
            val result = PdfCompressRepairCompareEngine.comparePdfs(appContext, File(leftPath), File(rightPath), generateReportPdf = true)
            result.fold(
                onSuccess = { report ->
                    report.reportPdf?.let { indexFileInRoom(it) }
                    _workspace.update { it.copy(isProcessing = false, lastComparison = report) }
                },
                onFailure = { err ->
                    _workspace.update { it.copy(isProcessing = false, statusBanner = err.localizedMessage ?: "Comparison failed.") }
                }
            )
        }
    }

    fun runBatch(paths: List<String>, operation: BatchOperation, watermarkText: String) {
        if (!guardToolExecution(PdfToolId.BATCH_PROCESS)) return
        viewModelScope.launch {
            _workspace.update { it.copy(isProcessing = true, processingProgress = 0.05f, processingLabel = "Starting batch...") }
            val reports = TemplateAndBatchEngine.runBatchOperation(
                context = appContext,
                files = paths.map { File(it) },
                operation = operation,
                watermarkText = watermarkText
            ) { p, msg ->
                _workspace.update { it.copy(processingProgress = p, processingLabel = msg) }
            }
            reports.mapNotNull { it.outputFile }.filter { it.extension.equals("pdf", true) }.forEach { indexFileInRoom(it) }
            _workspace.update { it.copy(isProcessing = false, lastBatchReports = reports) }
        }
    }

    fun createFromTemplate(template: PdfTemplateSpec, heading: String, body: String, fileName: String) {
        if (!guardToolExecution(PdfToolId.PDF_TEMPLATES)) return
        launchPdfWork("Building PDF from template...") {
            TemplateAndBatchEngine.generateFromTemplate(appContext, template, heading, body, fileName)
        }
    }

    fun createBlankPdf(fileName: String = "Blank_Document", onCreated: (String) -> Unit = {}) {
        viewModelScope.launch {
            _workspace.update {
                it.copy(
                    isProcessing = true,
                    processingProgress = 0.45f,
                    processingLabel = "Creating blank A4 PDF..."
                )
            }
            val outcome = TemplateAndBatchEngine.createBlankPdf(appContext, fileName)
            val createdFile = outcome.outputFile
            if (outcome.success && createdFile != null && createdFile.exists()) {
                indexFileInRoom(createdFile)
                openDocument(createdFile.absolutePath)
                _workspace.update {
                    it.copy(
                        isProcessing = false,
                        processingProgress = 1f,
                        statusBanner = outcome.message
                    )
                }
                onCreated(createdFile.absolutePath)
            } else {
                _workspace.update {
                    it.copy(
                        isProcessing = false,
                        statusBanner = outcome.message.ifBlank { "Unable to create blank PDF." }
                    )
                }
            }
        }
    }

    // --- TOOL 16: AI PDF ASSISTANT (EXPLICIT CONSENT + FIREBASE AI LOGIC) ---

    fun grantAiConsentForDocument(path: String) {
        _workspace.update { it.copy(aiConsentApprovedPaths = it.aiConsentApprovedPaths + path) }
    }

    fun runOfflineDocumentAnalysis(docPath: String, question: String = "") {
        if (!guardToolExecution(PdfToolId.AI_ASSISTANT)) return
        viewModelScope.launch {
            _workspace.update { it.copy(isProcessing = true, processingProgress = 0.4f, processingLabel = "Analyzing PDF locally (offline)...") }
            val result = LocalDocumentAnalyzer.analyzeOffline(appContext, File(docPath), question)
            result.fold(
                onSuccess = { report ->
                    _workspace.update { it.copy(isProcessing = false, localAnalysis = report) }
                },
                onFailure = { err ->
                    _workspace.update { it.copy(isProcessing = false, statusBanner = err.localizedMessage ?: "Local analysis failed.") }
                }
            )
        }
    }

    fun runAiWorkspaceAction(
        docPath: String,
        action: AiWorkspaceAction,
        question: String = "",
        targetLanguage: String = "Spanish"
    ) {
        if (!guardToolExecution(PdfToolId.AI_ASSISTANT)) return
        if (!preferences.value.generativeAiEnabled) {
            _aiState.value = AiUiState.Error("Generative AI features are turned off in Preferences. Use Offline Analyzer or re-enable in Preferences.")
            return
        }
        if (docPath !in _workspace.value.aiConsentApprovedPaths) {
            _aiState.value = AiUiState.Error("Explicit user upload consent is required before sending document excerpts to AI Workspace.")
            return
        }
        viewModelScope.launch {
            _aiState.value = AiUiState.Loading
            try {
                val file = File(docPath)
                val extracted = PdfReaderRenderer.extractAllTextWithPageMarkers(appContext, file).getOrThrow()
                val full = aiService.streamDocumentAction(
                    documentName = file.name,
                    extractedDocumentText = extracted,
                    action = action,
                    userQuestion = question,
                    targetLanguage = targetLanguage
                ) { partial ->
                    _aiState.value = AiUiState.Streaming(partial)
                }
                if (full.isNotBlank()) {
                    _aiState.value = AiUiState.Success(full)
                } else {
                    _aiState.value = AiUiState.Error("AI returned an empty response.")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e("PaperPilotAI", "AI request timed out", e)
                _aiState.value = AiUiState.Error("AI request timed out after failover. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("PaperPilotAI", "AI Workspace error", e)
                _aiState.value = AiUiState.Error(e.localizedMessage ?: "AI analysis failed.")
            }
        }
    }

    fun saveAiOutputAsPdf(title: String, aiText: String) {
        convertTextOrHtmlToPdf(title = title.ifBlank { "PaperPilot_AI_Notes" }, body = aiText, isHtml = false)
    }

    override fun onCleared() {
        super.onCleared()
        runCatching { authManager.cleanup() }
        runCatching { toolAccessManager.cleanup() }
        runCatching { tts?.stop() }
        runCatching { tts?.shutdown() }
        runCatching { PdfEngineCore.clearTempFiles(appContext) }
    }
}
