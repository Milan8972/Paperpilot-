package com.example

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.paperpilot.data.firebase.configureAppCheck
import com.example.paperpilot.domain.model.PdfToolId
import com.example.paperpilot.domain.model.WorkspaceMode
import com.example.paperpilot.ui.components.OutcomeSummaryDialog
import com.example.paperpilot.ui.components.ProcessingOverlayDialog
import com.example.paperpilot.ui.screens.AiWorkspaceScreen
import com.example.paperpilot.ui.screens.AllToolsScreen
import com.example.paperpilot.ui.screens.CloudAndSettingsScreen
import com.example.paperpilot.ui.screens.FilesScreen
import com.example.paperpilot.ui.screens.FirstLaunchPrivacyScreen
import com.example.paperpilot.ui.screens.HomeDashboardScreen
import com.example.paperpilot.ui.screens.PaperPilotSplashScreen
import com.example.paperpilot.ui.screens.PdfWorkspaceScreen
import com.example.paperpilot.ui.screens.ScannerScreen
import com.example.paperpilot.ui.screens.ToolsWorkflowScreen
import com.example.paperpilot.ui.screens.bulksign.BulkSignatureStudioScreen
import com.example.paperpilot.ui.viewmodel.PaperPilotViewModel
import com.example.ui.theme.PaperPilotTheme
import com.example.ui.theme.ThemeMode

private const val ROUTE_HOME = "home"
private const val ROUTE_FILES = "files"
private const val ROUTE_TOOLS = "tools"
private const val ROUTE_SCANNER = "scanner"
private const val ROUTE_AI = "ai"
private const val ROUTE_SETTINGS = "settings"
private const val ROUTE_WORKSPACE = "workspace"
private const val ROUTE_BULK_SIGN = "bulk_sign"
private const val ROUTE_TOOL_DETAIL = "tool/{toolName}"

private data class TopNavDestination(
    val route: String,
    val label: String,
    val icon: ImageVector
)

class MainActivity : ComponentActivity() {

    private var incomingPdfUri by mutableStateOf<Uri?>(null)

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // CRITICAL: Configure Firebase App Check BEFORE Compose UI, ViewModels, or Firebase calls.
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        incomingPdfUri = extractIncomingUri(intent)

        setContent {
            val windowSizeClass = calculateWindowSizeClass(this)
            val isExpanded = windowSizeClass.widthSizeClass != WindowWidthSizeClass.Compact
            PaperPilotRootApp(
                isExpandedScreen = isExpanded,
                incomingUri = incomingPdfUri,
                onIncomingUriHandled = { incomingPdfUri = null }
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractIncomingUri(intent)?.let { incomingPdfUri = it }
    }

    private fun extractIncomingUri(intent: Intent?): Uri? {
        if (intent == null) return null
        return when (intent.action) {
            Intent.ACTION_VIEW -> intent.data
            Intent.ACTION_SEND -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
            }
            else -> null
        }
    }
}

@Composable
private fun PaperPilotRootApp(
    isExpandedScreen: Boolean,
    incomingUri: Uri?,
    onIncomingUriHandled: () -> Unit,
    viewModel: PaperPilotViewModel = viewModel()
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val documents by viewModel.documents.collectAsStateWithLifecycle()
    val starredDocs by viewModel.starredDocuments.collectAsStateWithLifecycle()
    val history by viewModel.processingHistory.collectAsStateWithLifecycle()
    val localFolders by viewModel.localFolders.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val workspace by viewModel.workspace.collectAsStateWithLifecycle()
    val bookmarks by viewModel.activeBookmarks.collectAsStateWithLifecycle()
    val aiState by viewModel.aiState.collectAsStateWithLifecycle()

    var showSplash by remember { mutableStateOf(true) }
    var activeWorkspaceMode by remember { mutableStateOf(WorkspaceMode.READ) }
    var pendingExportPath by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(incomingUri) {
        if (incomingUri != null) {
            showSplash = false
            viewModel.importExternalUri(incomingUri, openImmediately = true)
            onIncomingUriHandled()
            navController.navigate(ROUTE_WORKSPACE)
        }
    }

    LaunchedEffect(workspace.statusBanner) {
        val msg = workspace.statusBanner
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.dismissBanner()
        }
    }

    val openPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importExternalUri(uri, openImmediately = true)
            navController.navigate(ROUTE_WORKSPACE)
        }
    }

    val importAnyLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.importExternalUri(uri, openImmediately = true)
        }
    }

    val exportPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { destUri ->
        val src = pendingExportPath
        pendingExportPath = null
        if (destUri != null && src != null) {
            viewModel.exportDocumentToUri(src, destUri)
        }
    }

    fun shareFile(filePath: String) {
        val intent = viewModel.createShareIntent(filePath) ?: return
        context.startActivity(Intent.createChooser(intent, "Share via PaperPilot"))
    }

    fun navigateTopLevel(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun openWorkspaceMode(mode: WorkspaceMode) {
        activeWorkspaceMode = mode
        if (workspace.activeDocPath == null && documents.isNotEmpty()) {
            viewModel.openDocument(documents.first().filePath)
        }
        navController.navigate(ROUTE_WORKSPACE)
    }

    fun launchTool(tool: PdfToolId) {
        when (tool) {
            PdfToolId.PDF_READER -> openWorkspaceMode(WorkspaceMode.READ)
            PdfToolId.PDF_EDITOR -> openWorkspaceMode(WorkspaceMode.EDIT)
            PdfToolId.ANNOTATE_PDF -> openWorkspaceMode(WorkspaceMode.ANNOTATE)
            PdfToolId.CREATE_FORM -> openWorkspaceMode(WorkspaceMode.FORMS)
            PdfToolId.REDACT_PDF -> openWorkspaceMode(WorkspaceMode.REDACT)
            PdfToolId.WATERMARK_DESIGN -> openWorkspaceMode(WorkspaceMode.DESIGN)
            PdfToolId.SCAN_TO_PDF -> navigateTopLevel(ROUTE_SCANNER)
            PdfToolId.AI_ASSISTANT -> navigateTopLevel(ROUTE_AI)
            PdfToolId.LOCAL_FILES -> navigateTopLevel(ROUTE_FILES)
            PdfToolId.BULK_SIGN_PDF -> navController.navigate(ROUTE_BULK_SIGN)
            else -> navController.navigate("tool/${tool.name}")
        }
    }

    // Exact 6 main navigation sections: Home | Files | Tools | Scanner | AI Assistant | Settings
    val topDestinations = remember {
        listOf(
            TopNavDestination(ROUTE_HOME, "Home", Icons.Filled.Home),
            TopNavDestination(ROUTE_FILES, "Files", Icons.Filled.FolderOpen),
            TopNavDestination(ROUTE_TOOLS, "Tools", Icons.Filled.GridView),
            TopNavDestination(ROUTE_SCANNER, "Scan", Icons.Filled.DocumentScanner),
            TopNavDestination(ROUTE_AI, "AI", Icons.Filled.AutoAwesome),
            TopNavDestination(ROUTE_SETTINGS, "Settings", Icons.Filled.Settings)
        )
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val showTopLevelChrome = currentRoute in topDestinations.map { it.route }

    PaperPilotTheme(themeMode = preferences.themeMode) {
        if (showSplash) {
            PaperPilotSplashScreen(onSplashFinished = { showSplash = false })
            return@PaperPilotTheme
        }

        if (!preferences.hasCompletedOnboarding) {
            FirstLaunchPrivacyScreen(onContinueToHome = { viewModel.completeOnboarding() })
            return@PaperPilotTheme
        }

        if (workspace.isProcessing) {
            ProcessingOverlayDialog(
                progress = workspace.processingProgress,
                label = workspace.processingLabel,
                onCancel = { viewModel.cancelActiveOperation() }
            )
        }
        workspace.lastOutcome?.let { outcome ->
            OutcomeSummaryDialog(
                outcome = outcome,
                onDismiss = { viewModel.dismissOutcome() },
                onShareFile = { shareFile(it) }
            )
        }

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = WindowInsets.statusBars,
            bottomBar = {
                if (!isExpandedScreen && showTopLevelChrome) {
                    NavigationBar(windowInsets = WindowInsets.navigationBars) {
                        topDestinations.forEach { dest ->
                            NavigationBarItem(
                                selected = currentRoute == dest.route,
                                onClick = { navigateTopLevel(dest.route) },
                                icon = { Icon(dest.icon, contentDescription = dest.label) },
                                label = {
                                    Text(
                                        text = dest.label,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                modifier = Modifier.testTag("nav_${dest.route}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (isExpandedScreen && showTopLevelChrome) {
                    NavigationRail(modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)) {
                        topDestinations.forEach { dest ->
                            NavigationRailItem(
                                selected = currentRoute == dest.route,
                                onClick = { navigateTopLevel(dest.route) },
                                icon = { Icon(dest.icon, contentDescription = dest.label) },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag("rail_${dest.route}")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    NavHost(
                        navController = navController,
                        startDestination = ROUTE_HOME
                    ) {
                        composable(ROUTE_HOME) {
                            HomeDashboardScreen(
                                documents = documents,
                                starredDocuments = starredDocs,
                                history = history,
                                themeMode = preferences.themeMode,
                                isOnline = isOnline,
                                onCycleTheme = {
                                    val next = when (preferences.themeMode) {
                                        ThemeMode.SYSTEM -> ThemeMode.DARK
                                        ThemeMode.DARK -> ThemeMode.LIGHT
                                        ThemeMode.LIGHT -> ThemeMode.SYSTEM
                                    }
                                    viewModel.setThemeMode(next)
                                },
                                onOpenPickerPdf = { openPdfLauncher.launch(arrayOf("application/pdf")) },
                                onImportAnyDocument = {
                                    importAnyLauncher.launch(
                                        arrayOf(
                                            "application/pdf",
                                            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                                            "text/plain",
                                            "text/html"
                                        )
                                    )
                                },
                                onOpenDocument = { path ->
                                    activeWorkspaceMode = WorkspaceMode.READ
                                    viewModel.openDocument(path)
                                    navController.navigate(ROUTE_WORKSPACE)
                                },
                                onToggleStar = { viewModel.toggleStar(it) },
                                onRenameDocument = { doc, name -> viewModel.renameDocument(doc, name) },
                                onDeleteDocument = { viewModel.deleteDocument(it) },
                                onShareDocument = { shareFile(it) },
                                onLaunchTool = { launchTool(it) },
                                onOpenAllTools = { navigateTopLevel(ROUTE_TOOLS) },
                                onOpenSettings = { navigateTopLevel(ROUTE_SETTINGS) }
                            )
                        }

                        composable(ROUTE_FILES) {
                            FilesScreen(
                                documents = documents,
                                starredDocuments = starredDocs,
                                history = history,
                                localFolders = localFolders,
                                onOpenPickerPdf = { openPdfLauncher.launch(arrayOf("application/pdf")) },
                                onImportAnyDocument = {
                                    importAnyLauncher.launch(
                                        arrayOf(
                                            "application/pdf",
                                            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                                            "text/plain",
                                            "text/html"
                                        )
                                    )
                                },
                                onOpenDocument = { path ->
                                    activeWorkspaceMode = WorkspaceMode.READ
                                    viewModel.openDocument(path)
                                    navController.navigate(ROUTE_WORKSPACE)
                                },
                                onToggleStar = { viewModel.toggleStar(it) },
                                onRenameDocument = { doc, name -> viewModel.renameDocument(doc, name) },
                                onCopyDocument = { viewModel.copyDocument(it) },
                                onMoveDocumentToFolder = { doc, folder -> viewModel.moveDocumentToFolder(doc, folder) },
                                onCreateFolder = { viewModel.createLocalFolder(it) },
                                onDeleteDocument = { viewModel.deleteDocument(it) },
                                onShareDocument = { shareFile(it) }
                            )
                        }

                        composable(ROUTE_TOOLS) {
                            AllToolsScreen(
                                isExpandedScreen = isExpandedScreen,
                                isOnline = isOnline,
                                onSelectTool = { launchTool(it) }
                            )
                        }

                        composable(ROUTE_SCANNER) {
                            ScannerScreen(
                                onBack = { navigateTopLevel(ROUTE_HOME) },
                                onSaveScansAsPdf = { scans, mode, filter, crop, title ->
                                    viewModel.saveScannedBitmapsAsPdf(scans, mode, filter, crop, title)
                                    navController.navigate(ROUTE_WORKSPACE)
                                }
                            )
                        }

                        composable(ROUTE_AI) {
                            AiWorkspaceScreen(
                                documents = documents,
                                workspace = workspace,
                                aiState = aiState,
                                isOnline = isOnline,
                                onBack = { navigateTopLevel(ROUTE_HOME) },
                                onGrantConsent = { viewModel.grantAiConsentForDocument(it) },
                                onRunOfflineAnalysis = { path, q -> viewModel.runOfflineDocumentAnalysis(path, q) },
                                onRunAiAction = { path, action, q, lang -> viewModel.runAiWorkspaceAction(path, action, q, lang) },
                                onSaveOutputAsPdf = { title, text -> viewModel.saveAiOutputAsPdf(title, text) },
                                onOpenPageCitation = { path, pageIdx ->
                                    activeWorkspaceMode = WorkspaceMode.READ
                                    viewModel.openDocument(path, initialPageIndex = pageIdx)
                                    navController.navigate(ROUTE_WORKSPACE)
                                }
                            )
                        }

                        composable(ROUTE_SETTINGS) {
                            CloudAndSettingsScreen(
                                localDocuments = documents,
                                preferences = preferences,
                                isOnline = isOnline,
                                onSetThemeMode = { viewModel.setThemeMode(it) },
                                onSetReaderMode = { viewModel.setReaderMode(it) },
                                onSetAppLanguage = { viewModel.setAppLanguage(it) },
                                onSetDefaultSaveLocation = { viewModel.setDefaultSaveLocation(it) },
                                onClearTempCache = { viewModel.clearTempCache() }
                            )
                        }

                        composable(ROUTE_WORKSPACE) {
                            PdfWorkspaceScreen(
                                state = workspace,
                                bookmarks = bookmarks,
                                initialMode = activeWorkspaceMode,
                                isExpandedScreen = isExpandedScreen,
                                onBack = { navController.popBackStack() },
                                onOpenPickerPdf = { openPdfLauncher.launch(arrayOf("application/pdf")) },
                                onSelectTab = { viewModel.openDocument(it) },
                                onCloseTab = { viewModel.closeTab(it) },
                                onGoToPage = { viewModel.goToPage(it) },
                                onZoomChange = { viewModel.setZoom(it) },
                                onViewModeChange = { viewModel.setReaderMode(it) },
                                onToggleDarkReading = { viewModel.toggleDarkReadingMode() },
                                onToggleReadAloud = { viewModel.toggleReadAloud() },
                                onSearch = { viewModel.searchActiveDocument(it) },
                                onAddBookmark = { viewModel.addBookmark(it) },
                                onDeleteBookmark = { viewModel.deleteBookmark(it) },
                                onUndo = { viewModel.undoWorkspaceEdit() },
                                onRedo = { viewModel.redoWorkspaceEdit() },
                                onExportPdf = { srcPath ->
                                    pendingExportPath = srcPath
                                    exportPdfLauncher.launch(java.io.File(srcPath).name)
                                },
                                onSharePdf = { shareFile(it) },
                                onPrintPdf = { viewModel.printPdfDocument(context, it) },
                                onAddText = { txt, font, size, bold, italic, underline, x, y, link ->
                                    viewModel.addTextToActivePage(txt, font, size, bold, italic, underline, x, y, link)
                                },
                                onFindReplace = { f, r -> viewModel.findAndReplaceText(f, r) },
                                onInsertImage = { uri, x, y, w, rot -> viewModel.insertImageIntoActivePage(uri, x, y, w, rot) },
                                onApplyAnnotation = { tool, note, x, y -> viewModel.applyAnnotationToActivePage(tool, note, x, y) },
                                onAddFormField = { name, type, x, y, req, defVal, opts ->
                                    viewModel.addFormFieldToActivePage(name, type, x, y, req, defVal, opts)
                                },
                                onFillFormFields = { vals ->
                                    viewModel.fillFormFieldsActiveDocument(vals)
                                },
                                onRunRedaction = { path, terms, scrub -> viewModel.runPermanentRedaction(path, terms, scrub) },
                                onApplyPageDesign = { wm, op, sz, pgNum, batesP, batesS, hdr, ftr, border, tint ->
                                    viewModel.applyPageDesignToActiveDoc(wm, op, sz, pgNum, batesP, batesS, hdr, ftr, border, tint)
                                }
                            )
                        }

                        composable(ROUTE_BULK_SIGN) {
                            BulkSignatureStudioScreen(
                                workspaceDocuments = documents,
                                onBack = { navController.popBackStack() },
                                onOpenSignedPdfInWorkspace = { path ->
                                    activeWorkspaceMode = WorkspaceMode.READ
                                    viewModel.openDocument(path)
                                    navController.navigate(ROUTE_WORKSPACE)
                                },
                                onShareFile = { shareFile(it) }
                            )
                        }

                        composable(
                            route = ROUTE_TOOL_DETAIL,
                            arguments = listOf(navArgument("toolName") { type = NavType.StringType })
                        ) { entry ->
                            val raw = entry.arguments?.getString("toolName")
                            val toolId = PdfToolId.entries.firstOrNull { it.name == raw } ?: PdfToolId.MERGE_PDF
                            ToolsWorkflowScreen(
                                toolId = toolId,
                                documents = documents,
                                workspace = workspace,
                                onBack = { navController.popBackStack() },
                                onOpenDocumentInWorkspace = { path ->
                                    activeWorkspaceMode = WorkspaceMode.READ
                                    viewModel.openDocument(path)
                                    navController.navigate(ROUTE_WORKSPACE)
                                },
                                onImportExternalDocument = {
                                    importAnyLauncher.launch(
                                        arrayOf(
                                            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                                            "application/pdf"
                                        )
                                    )
                                },
                                onMergePdfs = { paths, out -> viewModel.mergeDocuments(paths, out) },
                                onSplitRange = { path, s, e -> viewModel.splitDocumentByRange(path, s, e) },
                                onSplitSingles = { path -> viewModel.splitDocumentIntoSingles(path) },
                                onSplitEqualSections = { path, parts -> viewModel.splitDocumentIntoEqualSections(path, parts) },
                                onSplitByFileSize = { path, maxKb -> viewModel.splitDocumentByFileSize(path, maxKb) },
                                onOrganizePages = { path, order, rots, crop, blank ->
                                    viewModel.applyPageOrganization(path, order, rots, crop, blank)
                                },
                                onCompressPdf = { path, preset, qual, kb -> viewModel.compressDocument(path, preset, qual, kb) },
                                onRepairValidatePdf = { path -> viewModel.repairAndValidateDocument(path) },
                                onConvertPdf = { path, fmt -> viewModel.convertPdfToOfficeOrFormat(path, fmt) },
                                onConvertTextOrHtml = { title, body, isHtml -> viewModel.convertTextOrHtmlToPdf(title, body, isHtml) },
                                onConvertImagesToPdf = { uris, name -> viewModel.convertImageUrisToPdf(uris, name) },
                                onProtectPdf = { path, u, o, p, c, m, s -> viewModel.protectDocument(path, u, o, p, c, m, s) },
                                onUnlockPdf = { path, pass -> viewModel.unlockDocument(path, pass) },
                                onScrubMetadata = { path -> viewModel.scrubMetadata(path) },
                                onComparePdfs = { l, r -> viewModel.compareTwoDocuments(l, r) },
                                onRunOcr = { path, lang, searchable, extractTxt -> viewModel.runOcr(path, lang, searchable, extractTxt) },
                                onRunBatch = { paths, op, wm -> viewModel.runBatch(paths, op, wm) },
                                onCreateFromTemplate = { tpl, h, b, name -> viewModel.createFromTemplate(tpl, h, b, name) }
                            )
                        }
                    }
                }
            }
        }
    }
}
