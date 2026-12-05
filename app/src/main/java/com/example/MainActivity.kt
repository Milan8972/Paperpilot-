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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.paperpilot.ads.PaperPilotAdManager
import com.example.paperpilot.data.firebase.configureAppCheck
import com.example.paperpilot.domain.model.PdfToolId
import com.example.paperpilot.domain.model.WorkspaceMode
import com.example.paperpilot.ui.bulksign.BulkSignatureFlowScreen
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
import com.example.paperpilot.ui.viewmodel.PaperPilotViewModel
import com.example.ui.theme.PaperPilotTheme
import com.example.ui.theme.ThemeMode
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth

private const val ROUTE_HOME = "home"
private const val ROUTE_FILES = "files"
private const val ROUTE_TOOLS = "tools"
private const val ROUTE_SCANNER = "scanner"
private const val ROUTE_SETTINGS = "settings"
private const val ROUTE_WORKSPACE = "workspace"
private const val ROUTE_AI = "ai"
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
    val activity = context as? Activity
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val documents by viewModel.documents.collectAsStateWithLifecycle()
    val starredDocs by viewModel.starredDocuments.collectAsStateWithLifecycle()
    val history by viewModel.processingHistory.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val workspace by viewModel.workspace.collectAsStateWithLifecycle()
    val bookmarks by viewModel.activeBookmarks.collectAsStateWithLifecycle()
    val aiState by viewModel.aiState.collectAsStateWithLifecycle()

    var showSplash by remember { mutableStateOf(true) }
    var activeWorkspaceMode by remember { mutableStateOf(WorkspaceMode.READ) }
    var settingsInitialTab by remember { mutableIntStateOf(0) }
    var pendingExportPath by remember { mutableStateOf<String?>(null) }

    // Non-blocking UMP Consent & MobileAds initialization when online
    LaunchedEffect(isOnline) {
        if (activity != null && isOnline) {
            PaperPilotAdManager.initializeWithUmpConsent(activity, isOnline)
        }
    }

    // Observe optional Firebase Auth state (PaperPilot is completely account-free)
    var currentUser by remember { mutableStateOf(runCatching { Firebase.auth.currentUser }.getOrNull()) }
    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        runCatching { Firebase.auth.addAuthStateListener(listener) }
        onDispose {
            runCatching { Firebase.auth.removeAuthStateListener(listener) }
        }
    }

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

    fun launchTool(tool: PdfToolId) {
        when (tool) {
            PdfToolId.PDF_READER -> {
                activeWorkspaceMode = WorkspaceMode.READ
                navController.navigate(ROUTE_WORKSPACE)
            }
            PdfToolId.PDF_EDITOR -> {
                activeWorkspaceMode = WorkspaceMode.EDIT
                navController.navigate(ROUTE_WORKSPACE)
            }
            PdfToolId.ANNOTATE_PDF -> {
                activeWorkspaceMode = WorkspaceMode.ANNOTATE
                navController.navigate(ROUTE_WORKSPACE)
            }
            PdfToolId.FILL_AND_SIGN -> {
                activeWorkspaceMode = WorkspaceMode.FILL_SIGN
                navController.navigate(ROUTE_WORKSPACE)
            }
            PdfToolId.BULK_SIGN -> navController.navigate(ROUTE_BULK_SIGN)
            PdfToolId.CREATE_FORM -> {
                activeWorkspaceMode = WorkspaceMode.FORMS
                navController.navigate(ROUTE_WORKSPACE)
            }
            PdfToolId.REDACT_PDF -> {
                activeWorkspaceMode = WorkspaceMode.REDACT
                navController.navigate(ROUTE_WORKSPACE)
            }
            PdfToolId.WATERMARK_DESIGN -> {
                activeWorkspaceMode = WorkspaceMode.DESIGN
                navController.navigate(ROUTE_WORKSPACE)
            }
            PdfToolId.SCAN_TO_PDF -> navController.navigate(ROUTE_SCANNER)
            PdfToolId.AI_ASSISTANT -> navController.navigate(ROUTE_AI)
            PdfToolId.CLOUD_COLLAB -> {
                settingsInitialTab = 1
                navController.navigate(ROUTE_SETTINGS)
            }
            PdfToolId.LOCAL_FILES -> navController.navigate(ROUTE_FILES)
            else -> navController.navigate("tool/${tool.name}")
        }
    }

    // Exact 5 Android navigation tabs specified in Part 7: Home | Files | Tools | Scanner | Settings
    val topDestinations = remember {
        listOf(
            TopNavDestination(ROUTE_HOME, "Home", Icons.Filled.Home),
            TopNavDestination(ROUTE_FILES, "Files", Icons.Filled.FolderOpen),
            TopNavDestination(ROUTE_TOOLS, "Tools", Icons.Filled.GridView),
            TopNavDestination(ROUTE_SCANNER, "Scanner", Icons.Filled.DocumentScanner),
            TopNavDestination(ROUTE_SETTINGS, "Settings", Icons.Filled.Settings)
        )
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val showTopLevelChrome = currentRoute in topDestinations.map { it.route }

    fun navigateTopLevel(route: String) {
        if (route == ROUTE_SETTINGS) settingsInitialTab = 0
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    PaperPilotTheme(themeMode = preferences.themeMode) {
        // First Launch Flow: 1. Splash -> 2. Brief Privacy & Local Storage Notice (once) -> 3. Direct Home Dashboard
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
            val isSecuritySensitive = outcome.operationName.contains("Protect", true) ||
                outcome.operationName.contains("Redact", true) ||
                outcome.operationName.contains("Sign", true) ||
                outcome.operationName.contains("Encrypt", true) ||
                outcome.operationName.contains("Unlock", true)
            OutcomeSummaryDialog(
                outcome = outcome,
                onDismiss = {
                    viewModel.dismissOutcome()
                    // Frequency-capped interstitial ONLY at natural post-completion break for non-security ops
                    if (outcome.success) {
                        PaperPilotAdManager.maybeShowInterstitialAfterCompletion(
                            activity = activity,
                            isOnline = isOnline,
                            isSecuritySensitive = isSecuritySensitive
                        )
                    }
                },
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
                                label = { Text(dest.label) },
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
                                activePlan = preferences.activePlanTier,
                                isOnline = isOnline,
                                isSignedIn = currentUser != null,
                                userEmail = currentUser?.email,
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
                                onOpenCloudSettings = { navigateTopLevel(ROUTE_SETTINGS) }
                            )
                        }

                        composable(ROUTE_FILES) {
                            FilesScreen(
                                documents = documents,
                                starredDocuments = starredDocs,
                                history = history,
                                isOnline = isOnline,
                                isSignedIn = currentUser != null,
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
                                onOpenCloudSettings = {
                                    settingsInitialTab = 1
                                    navController.navigate(ROUTE_SETTINGS)
                                }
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

                        composable(ROUTE_SETTINGS) {
                            CloudAndSettingsScreen(
                                currentUser = currentUser,
                                localDocuments = documents,
                                preferences = preferences,
                                isOnline = isOnline,
                                initialTab = settingsInitialTab,
                                onSetThemeMode = { viewModel.setThemeMode(it) },
                                onSetReaderMode = { viewModel.setReaderMode(it) },
                                onUnlockRewardBonus = { viewModel.unlockRewardBonus() },
                                onClearTempCache = { viewModel.clearTempCache() },
                                onOpenCloudDrivePicker = { openPdfLauncher.launch(arrayOf("application/pdf")) }
                            )
                        }

                        composable(ROUTE_WORKSPACE) {
                            PdfWorkspaceScreen(
                                state = workspace,
                                bookmarks = bookmarks,
                                initialMode = activeWorkspaceMode,
                                isExpandedScreen = isExpandedScreen,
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
                                onAddText = { txt, font, size, bold, italic, underline, x, y, link ->
                                    viewModel.addTextToActivePage(txt, font, size, bold, italic, underline, x, y, link)
                                },
                                onFindReplace = { f, r -> viewModel.findAndReplaceText(f, r) },
                                onInsertImage = { uri, x, y, w, rot -> viewModel.insertImageIntoActivePage(uri, x, y, w, rot) },
                                onApplyAnnotation = { tool, note, x, y -> viewModel.applyAnnotationToActivePage(tool, note, x, y) },
                                onAddFormField = { name, type, x, y -> viewModel.addFormFieldToActivePage(name, type, x, y) },
                                onFillAndSign = { vals, sig, signer, initials, incDate ->
                                    viewModel.fillAndSignActiveDocument(vals, sig, signer, initials, incDate)
                                },
                                onRunRedaction = { path, terms, scrub -> viewModel.runPermanentRedaction(path, terms, scrub) },
                                onApplyPageDesign = { wm, op, sz, pgNum, batesP, batesS, hdr, ftr, border, tint ->
                                    viewModel.applyPageDesignToActiveDoc(wm, op, sz, pgNum, batesP, batesS, hdr, ftr, border, tint)
                                }
                            )
                        }

                        composable(ROUTE_AI) {
                            AiWorkspaceScreen(
                                documents = documents,
                                workspace = workspace,
                                aiState = aiState,
                                isOnline = isOnline,
                                onBack = { navController.popBackStack() },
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

                        composable(ROUTE_BULK_SIGN) {
                            BulkSignatureFlowScreen(
                                workspaceDocuments = documents,
                                onExit = { navController.popBackStack() },
                                onOpenSignedDocument = { path ->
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
                                onCreateFromTemplate = { tpl, h, b, name -> viewModel.createFromTemplate(tpl, h, b, name) },
                                onProcessImageTool = { uri, fmt, q, w, rmBg -> viewModel.processImageUtility(uri, fmt, q, w, rmBg) }
                            )
                        }
                    }
                }
            }
        }
    }
}
