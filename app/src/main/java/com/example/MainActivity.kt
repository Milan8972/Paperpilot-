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
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.style.TextAlign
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import com.example.paperpilot.ads.PaperPilotBannerAd
import com.example.paperpilot.data.firebase.configureAppCheck
import com.example.paperpilot.domain.model.PdfToolId
import com.example.paperpilot.domain.model.WorkspaceMode
import com.example.paperpilot.editor.ui.PaperPilotEditorScreen
import com.example.paperpilot.ui.components.OutcomeSummaryDialog
import com.example.paperpilot.ui.components.PhotoToPdfComposerDialog
import com.example.paperpilot.ui.components.ProcessingOverlayDialog
import com.example.paperpilot.ui.components.ToolFileSelectionPolicy
import com.example.paperpilot.ui.components.ToolSelectionRequirement
import com.example.paperpilot.ui.components.UniversalPdfPickerSheet
import com.example.paperpilot.ui.screens.AboutPaperPilotScreen
import com.example.paperpilot.ui.screens.AiWorkspaceScreen
import com.example.paperpilot.ui.screens.AllToolsScreen
import com.example.paperpilot.ui.screens.AuthScreen
import com.example.paperpilot.ui.screens.CloudAndSettingsScreen
import com.example.paperpilot.ui.screens.ConfigurationDashboardScreen
import com.example.paperpilot.ui.screens.CreateScreen
import com.example.paperpilot.ui.screens.CreateTemplateCatalog
import com.example.paperpilot.ui.screens.FilesScreen
import com.example.paperpilot.ui.screens.GlobalSearchScreen
import com.example.paperpilot.ui.screens.HelpAndSupportScreen
import com.example.paperpilot.ui.screens.HomeDashboardScreen
import com.example.paperpilot.ui.screens.PaperPilotSplashScreen
import com.example.paperpilot.ui.screens.PreferencesScreen
import com.example.paperpilot.ui.screens.ProfileScreen
import com.example.paperpilot.ui.screens.ScannerScreen
import com.example.paperpilot.ui.screens.StudioTemplatePreset
import com.example.paperpilot.ui.screens.TemplateStudioEditorScreen
import com.example.paperpilot.ui.screens.ToolsWorkflowScreen
import com.example.paperpilot.ui.screens.bulksign.BulkSignatureStudioScreen
import com.example.paperpilot.ui.viewmodel.PaperPilotViewModel
import com.example.ui.theme.PaperIndigo
import com.example.ui.theme.PaperPilotTheme
import com.example.ui.theme.ThemeMode
import java.io.File

object PaperPilotRoutes {
    const val HOME = "home"
    const val CREATE = "create"
    const val FILES = "files"
    const val TOOLS = "tools"
    const val SEARCH = "search"
    const val AUTH = "auth"
    const val PROFILE = "profile"
    const val SETTINGS = "settings"
    const val CONFIGURATION = "configuration"
    const val PREFERENCES = "preferences"
    const val HELP_SUPPORT = "help_support"
    const val ABOUT = "about"
    const val SCANNER = "scanner"
    const val AI = "ai"
    const val WORKSPACE = "workspace"
    const val TEMPLATE_EDITOR = "template_editor"
    const val BULK_SIGN = "bulk_sign"
    const val TOOL_DETAIL = "tool/{toolName}"
}

data class PaperPilotBottomTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

/**
 * Global 3-tab bottom navigation (Home | Files | Tools).
 * Create stays accessible from Home, Files, and Tools while remaining removed from bottom navigation.
 */
object PaperPilotNavigationSpec {
    val bottomTabs: List<PaperPilotBottomTab> = listOf(
        PaperPilotBottomTab(PaperPilotRoutes.HOME, "Home", Icons.Filled.Home, Icons.Outlined.Home),
        PaperPilotBottomTab(PaperPilotRoutes.FILES, "Files", Icons.Filled.Folder, Icons.Outlined.Folder),
        PaperPilotBottomTab(PaperPilotRoutes.TOOLS, "Tools", Icons.Filled.GridView, Icons.Outlined.GridView)
    )
}

class MainActivity : ComponentActivity() {

    private var incomingPdfUri by mutableStateOf<Uri?>(null)
    private var incomingOAuthRedirectUri by mutableStateOf<Uri?>(null)

    @OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Configure Firebase App Check safely (no-op if FirebaseApp is not configured in CI builds).
        runCatching { configureAppCheck(this, intent) }
        // Initialize Google UMP consent + all Google AdMob services on a background thread.
        runCatching { PaperPilotAdManager.initializeWithConsent(this) }
        enableEdgeToEdge()
        routeIncomingIntent(intent)

        setContent {
            val windowSizeClass = calculateWindowSizeClass(this)
            val isExpanded = windowSizeClass.widthSizeClass != WindowWidthSizeClass.Compact
            PaperPilotRootApp(
                isExpandedScreen = isExpanded,
                incomingUri = incomingPdfUri,
                incomingOAuthUri = incomingOAuthRedirectUri,
                onIncomingUriHandled = { incomingPdfUri = null },
                onIncomingOAuthHandled = { incomingOAuthRedirectUri = null }
            )
        }
    }

    override fun onStart() {
        super.onStart()
        runCatching { PaperPilotAdManager.showAppOpenAdOnForegroundIfReady(this) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        routeIncomingIntent(intent)
    }

    private fun routeIncomingIntent(intent: Intent?) {
        val uri = extractIncomingUri(intent) ?: return
        val isOAuthRedirect = uri.scheme == packageName && (
            uri.host == "oauth2redirect" ||
                uri.path?.startsWith("/oauth2redirect") == true
            )
        if (isOAuthRedirect) {
            incomingOAuthRedirectUri = uri
        } else {
            incomingPdfUri = uri
        }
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
    incomingOAuthUri: Uri?,
    onIncomingUriHandled: () -> Unit,
    onIncomingOAuthHandled: () -> Unit,
    viewModel: PaperPilotViewModel = viewModel()
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }

    val documents by viewModel.documents.collectAsStateWithLifecycle()
    val starredDocs by viewModel.starredDocuments.collectAsStateWithLifecycle()
    val history by viewModel.processingHistory.collectAsStateWithLifecycle()
    val localFolders by viewModel.localFolders.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val authState by viewModel.authState.collectAsStateWithLifecycle()
    val accessState by viewModel.accessState.collectAsStateWithLifecycle()
    val isOnline by viewModel.isOnline.collectAsStateWithLifecycle()
    val workspace by viewModel.workspace.collectAsStateWithLifecycle()
    val bookmarks by viewModel.activeBookmarks.collectAsStateWithLifecycle()
    val aiState by viewModel.aiState.collectAsStateWithLifecycle()
    val cloudStatuses by viewModel.cloudStatuses.collectAsStateWithLifecycle()
    val cloudItems by viewModel.cloudItems.collectAsStateWithLifecycle()
    val isCloudLoading by viewModel.isCloudLoading.collectAsStateWithLifecycle()
    val cloudError by viewModel.cloudError.collectAsStateWithLifecycle()
    val cloudSuccess by viewModel.cloudSuccess.collectAsStateWithLifecycle()
    val cloudTransfer by viewModel.cloudTransfer.collectAsStateWithLifecycle()
    val supportTickets by viewModel.supportTickets.collectAsStateWithLifecycle()
    val featureRequests by viewModel.featureRequests.collectAsStateWithLifecycle()

    var showSplash by remember { mutableStateOf(true) }
    var activeWorkspaceMode by remember { mutableStateOf(WorkspaceMode.READ) }
    var pendingExportPath by remember { mutableStateOf<String?>(null) }
    var activeTemplatePreset by remember { mutableStateOf(CreateTemplateCatalog.presets.first()) }
    var pendingToolForFileSelection by remember { mutableStateOf<PdfToolId?>(null) }
    var pendingSafTargetTool by remember { mutableStateOf<PdfToolId?>(null) }
    var filesInitialLocalBrowser by remember { mutableStateOf(false) }
    var pendingPhotoComposerUris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var lockedToolPromptTarget by remember { mutableStateOf<PdfToolId?>(null) }

    // Attempt silent Google Sign-In once at launch
    LaunchedEffect(Unit) {
        activity?.let { viewModel.attemptSilentGoogleSignIn(it) }
    }

    LaunchedEffect(incomingOAuthUri) {
        if (incomingOAuthUri != null) {
            showSplash = false
            viewModel.handleCloudOAuthRedirect(incomingOAuthUri)
            onIncomingOAuthHandled()
        }
    }

    LaunchedEffect(incomingUri) {
        if (incomingUri != null) {
            showSplash = false
            activeWorkspaceMode = WorkspaceMode.READ
            viewModel.importExternalUri(incomingUri, openImmediately = true)
            onIncomingUriHandled()
            navController.navigate(PaperPilotRoutes.WORKSPACE)
        }
    }

    LaunchedEffect(workspace.statusBanner) {
        val msg = workspace.statusBanner
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            viewModel.dismissBanner()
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

    fun executeToolWithSelection(tool: PdfToolId, selectedPaths: List<String>) {
        if (!viewModel.toolAccessManager.isToolUnlocked(tool)) {
            lockedToolPromptTarget = tool
            return
        }
        val firstPath = selectedPaths.firstOrNull()
        if (firstPath != null) {
            viewModel.openDocument(firstPath)
        }
        when (tool) {
            PdfToolId.PDF_READER -> {
                activeWorkspaceMode = WorkspaceMode.READ
                navController.navigate(PaperPilotRoutes.WORKSPACE)
            }
            PdfToolId.PDF_EDITOR -> {
                activeWorkspaceMode = WorkspaceMode.EDIT
                navController.navigate(PaperPilotRoutes.WORKSPACE)
            }
            PdfToolId.ANNOTATE_PDF -> {
                activeWorkspaceMode = WorkspaceMode.ANNOTATE
                navController.navigate(PaperPilotRoutes.WORKSPACE)
            }
            PdfToolId.CREATE_FORM -> {
                activeWorkspaceMode = WorkspaceMode.FORMS
                navController.navigate(PaperPilotRoutes.WORKSPACE)
            }
            PdfToolId.REDACT_PDF -> {
                activeWorkspaceMode = WorkspaceMode.REDACT
                navController.navigate(PaperPilotRoutes.WORKSPACE)
            }
            PdfToolId.WATERMARK_DESIGN -> {
                activeWorkspaceMode = WorkspaceMode.DESIGN
                navController.navigate(PaperPilotRoutes.WORKSPACE)
            }
            PdfToolId.SCAN_TO_PDF -> navController.navigate(PaperPilotRoutes.SCANNER)
            PdfToolId.AI_ASSISTANT -> navController.navigate(PaperPilotRoutes.AI)
            PdfToolId.LOCAL_FILES -> {
                filesInitialLocalBrowser = true
                navigateTopLevel(PaperPilotRoutes.FILES)
            }
            PdfToolId.PDF_TEMPLATES -> navController.navigate(PaperPilotRoutes.CREATE)
            PdfToolId.BULK_SIGN_PDF -> navController.navigate(PaperPilotRoutes.BULK_SIGN)
            else -> navController.navigate("tool/${tool.name}")
        }
    }

    /**
     * Enforces Mr PaperPilot's 2-level free access model before launching any tool:
     * - Guest Mode: 5 core tools unlocked (PDF Viewer, Merge, Split, Compress, Convert/JPG↔PDF)
     * - Authenticated Mode (live Firebase session): all 20 PDF tools unlocked 100% free
     */
    fun launchTool(tool: PdfToolId, skipPickerBecauseAlreadyOpen: Boolean = false) {
        if (!viewModel.toolAccessManager.isToolUnlocked(tool)) {
            lockedToolPromptTarget = tool
            return
        }
        val req = ToolFileSelectionPolicy.requirementFor(tool)
        if (req == ToolSelectionRequirement.DIRECT_LAUNCH || skipPickerBecauseAlreadyOpen) {
            executeToolWithSelection(tool, emptyList())
        } else {
            pendingToolForFileSelection = tool
        }
    }

    val openPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val toolAfterImport = pendingSafTargetTool
        pendingSafTargetTool = null
        if (uri != null) {
            viewModel.importExternalUri(uri, openImmediately = true)
            if (toolAfterImport != null) {
                executeToolWithSelection(toolAfterImport, emptyList())
            } else {
                activeWorkspaceMode = WorkspaceMode.READ
                navController.navigate(PaperPilotRoutes.WORKSPACE)
            }
        }
    }

    val importAnyLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importMultipleExternalUris(uris)
        }
    }

    val importImagesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(20)
    ) { uris ->
        if (uris.isNotEmpty()) {
            pendingPhotoComposerUris = (pendingPhotoComposerUris + uris).distinct()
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

    val bottomTabs = PaperPilotNavigationSpec.bottomTabs
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val showBottomNavigation = currentRoute in bottomTabs.map { it.route }

    PaperPilotTheme(themeMode = preferences.themeMode) {
        if (showSplash) {
            PaperPilotSplashScreen(onSplashFinished = { showSplash = false })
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
                onDismiss = {
                    viewModel.dismissOutcome()
                    if (outcome.success && activity != null) {
                        PaperPilotAdManager.showInterstitialIfEligible(activity)
                    }
                },
                onShareFile = { shareFile(it) }
            )
        }

        // Interactive Photo-to-PDF Composer (reorder photos, preserve quality, name PDF)
        if (pendingPhotoComposerUris.isNotEmpty()) {
            PhotoToPdfComposerDialog(
                initialUris = pendingPhotoComposerUris,
                onAddMorePhotos = {
                    importImagesLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onDismiss = { pendingPhotoComposerUris = emptyList() },
                onCreatePdf = { orderedUris, outputName, preserveQuality ->
                    pendingPhotoComposerUris = emptyList()
                    viewModel.convertImageUrisToPdf(orderedUris, outputName, preserveQuality)
                    val canEdit = viewModel.toolAccessManager.isToolUnlocked(PdfToolId.PDF_EDITOR)
                    activeWorkspaceMode = if (preferences.openImagesInEditor && canEdit) WorkspaceMode.EDIT else WorkspaceMode.READ
                    navController.navigate(PaperPilotRoutes.WORKSPACE)
                }
            )
        }

        // Login-to-Unlock Prompt for Guest Mode when tapping one of the 15 authenticated-only tools
        lockedToolPromptTarget?.let { lockedTool ->
            AlertDialog(
                onDismissRequest = { lockedToolPromptTarget = null },
                icon = {
                    Icon(
                        Icons.Filled.Lock,
                        contentDescription = null,
                        tint = PaperIndigo,
                        modifier = Modifier.size(28.dp)
                    )
                },
                title = {
                    Text(
                        text = "Sign in to unlock ${lockedTool.title}",
                        fontWeight = FontWeight.Bold
                    )
                },
                text = {
                    Text(
                        text = "You are currently in Guest Mode with 5 essential PDF tools unlocked (Viewer, Merge, Split, Compress, Convert). Sign in free with Google to unlock all 20 PDF tools and private cloud sync — zero subscriptions or paywalls."
                    )
                },
                dismissButton = {
                    TextButton(
                        onClick = { lockedToolPromptTarget = null },
                        modifier = Modifier.testTag("locked_tool_dismiss_button")
                    ) {
                        Text("Not Now")
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            lockedToolPromptTarget = null
                            navController.navigate(PaperPilotRoutes.AUTH)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = PaperIndigo),
                        modifier = Modifier.testTag("locked_tool_login_button")
                    ) {
                        Icon(Icons.Filled.AccountCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Login to Unlock")
                    }
                },
                modifier = Modifier.testTag("locked_tool_dialog")
            )
        }

        // Universal Manual File Selection ModalBottomSheet
        pendingToolForFileSelection?.let { targetTool ->
            UniversalPdfPickerSheet(
                targetTool = targetTool,
                documents = documents,
                starredDocuments = starredDocs,
                onBrowseSystemFiles = {
                    pendingSafTargetTool = targetTool
                    pendingToolForFileSelection = null
                    openPdfLauncher.launch(arrayOf("application/pdf"))
                },
                onConfirmSelection = { chosenPaths ->
                    pendingToolForFileSelection = null
                    executeToolWithSelection(targetTool, chosenPaths)
                },
                onDismiss = { pendingToolForFileSelection = null }
            )
        }

        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = WindowInsets.statusBars,
            bottomBar = {
                if (!isExpandedScreen && showBottomNavigation) {
                    Column {
                        PaperPilotBannerAd()
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 0.dp,
                            windowInsets = WindowInsets.navigationBars,
                            modifier = Modifier.testTag("main_bottom_nav_bar")
                        ) {
                            bottomTabs.forEach { tab ->
                                val selected = currentRoute == tab.route
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = {
                                        if (tab.route == PaperPilotRoutes.FILES) filesInitialLocalBrowser = false
                                        navigateTopLevel(tab.route)
                                    },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = tab.label,
                                            fontSize = 11.sp,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = PaperIndigo,
                                        selectedTextColor = PaperIndigo,
                                        indicatorColor = Color.Transparent,
                                        unselectedIconColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.78f),
                                        unselectedTextColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.78f)
                                    ),
                                    modifier = Modifier.testTag("nav_${tab.route}")
                                )
                            }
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
                if (isExpandedScreen && showBottomNavigation) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars)
                    ) {
                        bottomTabs.forEach { tab ->
                            val selected = currentRoute == tab.route
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    if (tab.route == PaperPilotRoutes.FILES) filesInitialLocalBrowser = false
                                    navigateTopLevel(tab.route)
                                },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                        contentDescription = tab.label
                                    )
                                },
                                label = { Text(tab.label) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = PaperIndigo,
                                    selectedTextColor = PaperIndigo,
                                    indicatorColor = PaperIndigo.copy(alpha = 0.12f),
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                ),
                                modifier = Modifier.testTag("rail_${tab.route}")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    NavHost(
                        navController = navController,
                        startDestination = PaperPilotRoutes.HOME
                    ) {
                        // TAB 1: HOME
                        composable(PaperPilotRoutes.HOME) {
                            HomeDashboardScreen(
                                documents = documents,
                                starredDocuments = starredDocs,
                                history = history,
                                localFolders = localFolders,
                                user = authState.user,
                                accessState = accessState,
                                showHomePromotions = preferences.showHomePromotions,
                                themeMode = preferences.themeMode,
                                isOnline = isOnline,
                                onLogoClick = { navigateTopLevel(PaperPilotRoutes.HOME) },
                                onOpenSearch = { navController.navigate(PaperPilotRoutes.SEARCH) },
                                onOpenProfile = { navController.navigate(PaperPilotRoutes.PROFILE) },
                                onOpenAuth = { navController.navigate(PaperPilotRoutes.AUTH) },
                                onSetShowHomePromotions = { viewModel.setShowHomePromotions(it) },
                                onCycleTheme = {
                                    val next = when (preferences.themeMode) {
                                        ThemeMode.SYSTEM -> ThemeMode.DARK
                                        ThemeMode.DARK -> ThemeMode.LIGHT
                                        ThemeMode.LIGHT -> ThemeMode.SYSTEM
                                    }
                                    viewModel.setThemeMode(next)
                                },
                                onOpenPickerPdf = { openPdfLauncher.launch(arrayOf("application/pdf")) },
                                onImportImages = {
                                    importImagesLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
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
                                onCreateBlankPdf = {
                                    viewModel.createBlankPdf {
                                        val canEdit = viewModel.toolAccessManager.isToolUnlocked(PdfToolId.PDF_EDITOR)
                                        activeWorkspaceMode = if (canEdit) WorkspaceMode.EDIT else WorkspaceMode.READ
                                        navController.navigate(PaperPilotRoutes.WORKSPACE)
                                    }
                                },
                                onImportFromCloud = {
                                    filesInitialLocalBrowser = false
                                    navigateTopLevel(PaperPilotRoutes.FILES)
                                },
                                onOpenDocument = { path ->
                                    activeWorkspaceMode = WorkspaceMode.READ
                                    viewModel.openDocument(path)
                                    navController.navigate(PaperPilotRoutes.WORKSPACE)
                                },
                                onToggleStar = { viewModel.toggleStar(it) },
                                onRenameDocument = { doc, name -> viewModel.renameDocument(doc, name) },
                                onCopyDocument = { viewModel.copyDocument(it) },
                                onMoveDocumentToFolder = { doc, folder -> viewModel.moveDocumentToFolder(doc, folder) },
                                onDeleteDocument = { viewModel.deleteDocument(it) },
                                onShareDocument = { shareFile(it) },
                                onLaunchTool = { launchTool(it) },
                                onOpenCreateTab = { launchTool(PdfToolId.PDF_TEMPLATES) },
                                onOpenCreateTemplate = { cat ->
                                    if (!viewModel.toolAccessManager.isToolUnlocked(PdfToolId.PDF_TEMPLATES)) {
                                        lockedToolPromptTarget = PdfToolId.PDF_TEMPLATES
                                    } else {
                                        activeTemplatePreset = CreateTemplateCatalog.firstInCategory(cat)
                                        navController.navigate(PaperPilotRoutes.TEMPLATE_EDITOR)
                                    }
                                },
                                onOpenAllTools = { navigateTopLevel(PaperPilotRoutes.TOOLS) },
                                onOpenSettings = { navController.navigate(PaperPilotRoutes.SETTINGS) }
                            )
                        }

                        // CREATE & TEMPLATES (Route-Guarded: Authenticated Only)
                        composable(PaperPilotRoutes.CREATE) {
                            if (PdfToolId.PDF_TEMPLATES !in accessState.availableToolIds) {
                                LockedToolGateScreen(
                                    tool = PdfToolId.PDF_TEMPLATES,
                                    onBack = { navController.popBackStack() },
                                    onLogin = { navController.navigate(PaperPilotRoutes.AUTH) }
                                )
                            } else {
                                CreateScreen(
                                    user = authState.user,
                                    isGeneratingAi = workspace.isProcessing,
                                    onOpenSearch = { navController.navigate(PaperPilotRoutes.SEARCH) },
                                    onOpenProfile = { navController.navigate(PaperPilotRoutes.PROFILE) },
                                    onLogoClick = { navigateTopLevel(PaperPilotRoutes.HOME) },
                                    onOpenTemplateEditor = { preset ->
                                        activeTemplatePreset = preset
                                        navController.navigate(PaperPilotRoutes.TEMPLATE_EDITOR)
                                    },
                                    onLaunchTool = { launchTool(it) },
                                    onGenerateAiCreation = { prompt ->
                                        viewModel.generateAiCreativeDraft(prompt) { heading, subheading, body ->
                                            activeTemplatePreset = StudioTemplatePreset(
                                                id = "ai_${System.currentTimeMillis()}",
                                                title = prompt.take(28),
                                                category = "AI Draft",
                                                subtitle = "Generated with PaperPilot AI",
                                                defaultHeading = heading,
                                                defaultSubheading = subheading,
                                                defaultBody = body,
                                                accentHex = 0xFF2563EB,
                                                surfaceTintHex = 0xFFEFF6FF
                                            )
                                            navController.navigate(PaperPilotRoutes.TEMPLATE_EDITOR)
                                        }
                                    }
                                )
                            }
                        }

                        // TAB 2: FILES
                        composable(PaperPilotRoutes.FILES) {
                            FilesScreen(
                                documents = documents,
                                starredDocuments = starredDocs,
                                history = history,
                                localFolders = localFolders,
                                user = authState.user,
                                initialInLocalBrowser = filesInitialLocalBrowser,
                                cloudStatuses = cloudStatuses,
                                cloudItems = cloudItems,
                                isCloudLoading = isCloudLoading,
                                cloudErrorMessage = cloudError,
                                cloudSuccessMessage = cloudSuccess,
                                cloudTransfer = cloudTransfer,
                                onOpenSearch = { navController.navigate(PaperPilotRoutes.SEARCH) },
                                onOpenProfile = { navController.navigate(PaperPilotRoutes.PROFILE) },
                                onOpenPickerPdf = { openPdfLauncher.launch(arrayOf("application/pdf")) },
                                onImportImages = {
                                    importImagesLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                onImportAnyDocument = {
                                    importAnyLauncher.launch(
                                        arrayOf(
                                            "application/pdf",
                                            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                            "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                                            "image/*",
                                            "text/plain",
                                            "text/html"
                                        )
                                    )
                                },
                                onBrowseExternalStorageSaf = {
                                    importAnyLauncher.launch(arrayOf("application/pdf"))
                                },
                                onOpenCreatePdf = { launchTool(PdfToolId.PDF_TEMPLATES) },
                                onOpenScanDocument = { launchTool(PdfToolId.SCAN_TO_PDF) },
                                onConnectCloudOAuth = { provider ->
                                    viewModel.buildCloudOAuthUri(provider).fold(
                                        onSuccess = { authUri ->
                                            runCatching {
                                                context.startActivity(Intent(Intent.ACTION_VIEW, authUri))
                                            }.onFailure { err ->
                                                viewModel.showStatusMessage(err.localizedMessage ?: "No browser available for OAuth sign-in.")
                                            }
                                        },
                                        onFailure = { err ->
                                            viewModel.showStatusMessage(err.localizedMessage ?: "OAuth not configured.")
                                        }
                                    )
                                },
                                onDisconnectCloudRevoke = { provider -> viewModel.disconnectCloudProvider(provider) },
                                onRefreshCloudFiles = { provider, q, folder -> viewModel.refreshCloudFiles(provider, q, folder) },
                                onDownloadCloudFile = { item ->
                                    viewModel.downloadAndOpenCloudFile(item) {
                                        activeWorkspaceMode = WorkspaceMode.READ
                                        navController.navigate(PaperPilotRoutes.WORKSPACE)
                                    }
                                },
                                onDownloadMultipleCloudFiles = { items -> viewModel.downloadMultipleCloudFiles(items) },
                                onUploadLocalPdfToCloud = { provider, doc, targetFolder ->
                                    viewModel.uploadLocalPdfToCloud(provider, doc, targetFolder)
                                },
                                onCreateCloudFolder = { provider, name, parent ->
                                    viewModel.createCloudFolder(provider, name, parent)
                                },
                                onRenameCloudItem = { provider, item, newName, currentFolder ->
                                    viewModel.renameCloudItem(provider, item, newName, currentFolder)
                                },
                                onDeleteCloudItems = { provider, items, currentFolder ->
                                    viewModel.deleteCloudItems(provider, items, currentFolder)
                                },
                                onOpenConfigDiagnostics = { navController.navigate(PaperPilotRoutes.CONFIGURATION) },
                                onDismissCloudFeedback = { viewModel.clearCloudFeedback() },
                                onOpenSignIn = { navController.navigate(PaperPilotRoutes.AUTH) },
                                onOpenDocument = { path ->
                                    activeWorkspaceMode = WorkspaceMode.READ
                                    viewModel.openDocument(path)
                                    navController.navigate(PaperPilotRoutes.WORKSPACE)
                                },
                                onToggleStar = { viewModel.toggleStar(it) },
                                onRenameDocument = { doc, name -> viewModel.renameDocument(doc, name) },
                                onCopyDocument = { viewModel.copyDocument(it) },
                                onMoveDocumentToFolder = { doc, folder -> viewModel.moveDocumentToFolder(doc, folder) },
                                onCreateFolder = { viewModel.createLocalFolder(it) },
                                onDeleteDocument = { viewModel.deleteDocument(it) },
                                onShareDocument = { shareFile(it) },
                                onLogoClick = { navigateTopLevel(PaperPilotRoutes.HOME) }
                            )
                        }

                        // TAB 3: TOOLS (5 Free Guest Tools + All 20 Unlocked Free After Firebase Sign-In)
                        composable(PaperPilotRoutes.TOOLS) {
                            AllToolsScreen(
                                isExpandedScreen = isExpandedScreen,
                                isOnline = isOnline,
                                user = authState.user,
                                accessState = accessState,
                                onOpenSearch = { navController.navigate(PaperPilotRoutes.SEARCH) },
                                onOpenProfile = { navController.navigate(PaperPilotRoutes.PROFILE) },
                                onOpenAuth = { navController.navigate(PaperPilotRoutes.AUTH) },
                                onLogoClick = { navigateTopLevel(PaperPilotRoutes.HOME) },
                                onSelectTool = { launchTool(it) }
                            )
                        }

                        // GLOBAL SEARCH
                        composable(PaperPilotRoutes.SEARCH) {
                            GlobalSearchScreen(
                                documents = documents,
                                accessState = accessState,
                                onBack = { navController.popBackStack() },
                                onOpenDocument = { path ->
                                    activeWorkspaceMode = WorkspaceMode.READ
                                    viewModel.openDocument(path)
                                    navController.navigate(PaperPilotRoutes.WORKSPACE)
                                },
                                onSelectTool = { launchTool(it) },
                                onOpenTemplate = { preset ->
                                    if (!viewModel.toolAccessManager.isToolUnlocked(PdfToolId.PDF_TEMPLATES)) {
                                        lockedToolPromptTarget = PdfToolId.PDF_TEMPLATES
                                    } else {
                                        activeTemplatePreset = preset
                                        navController.navigate(PaperPilotRoutes.TEMPLATE_EDITOR)
                                    }
                                }
                            )
                        }

                        // LOGIN & SIGNUP (Strict Firebase Google Sign-In + Guest Mode)
                        composable(PaperPilotRoutes.AUTH) {
                            AuthScreen(
                                authState = authState,
                                onSignInWithGoogle = { act ->
                                    viewModel.signInWithGoogle(act) {
                                        navController.popBackStack()
                                    }
                                },
                                onContinueAsGuest = {
                                    viewModel.continueAsGuest()
                                    navController.popBackStack()
                                },
                                onBack = { navController.popBackStack() }
                            )
                        }

                        // PROFILE (accessed via top-right Profile icon — 100% Free + Google AdMob Ad Services)
                        composable(PaperPilotRoutes.PROFILE) {
                            val connectedClouds = cloudStatuses.values.count { it.isConnected && it.provider != com.example.paperpilot.cloud.CloudProviderId.PAPERPILOT_CLOUD }
                            ProfileScreen(
                                authState = authState,
                                accessState = accessState,
                                documentCount = documents.size,
                                totalWorkspaceBytes = documents.sumOf { it.fileSizeBytes.coerceAtLeast(0L) },
                                connectedCloudCount = connectedClouds,
                                onBack = { navController.popBackStack() },
                                onOpenAuth = { navController.navigate(PaperPilotRoutes.AUTH) },
                                onOpenPreferences = { navController.navigate(PaperPilotRoutes.PREFERENCES) },
                                onOpenHelpAndSupport = { navController.navigate(PaperPilotRoutes.HELP_SUPPORT) },
                                onOpenAboutPaperPilot = { navController.navigate(PaperPilotRoutes.ABOUT) },
                                onRevokeAllCloudAccounts = { viewModel.revokeAllCloudAccounts() },
                                onOpenSettings = { navController.navigate(PaperPilotRoutes.SETTINGS) },
                                onOpenConfiguration = { navController.navigate(PaperPilotRoutes.CONFIGURATION) },
                                onUpdateDisplayName = { viewModel.updateDisplayName(it) },
                                onSignOut = { viewModel.signOut(context) },
                                onDeleteAccount = { viewModel.deleteAccount(context) },
                                onShowMessage = { viewModel.showStatusMessage(it) }
                            )
                        }

                        // MODULE 3: COMPLETE PREFERENCES SCREEN
                        composable(PaperPilotRoutes.PREFERENCES) {
                            PreferencesScreen(
                                preferences = preferences,
                                onBack = { navController.popBackStack() },
                                onSetProcessingNotifications = { viewModel.setProcessingNotificationsEnabled(it) },
                                onSetCloudUploadNotifications = { viewModel.setCloudUploadNotificationsEnabled(it) },
                                onSetGenerativeAiEnabled = { viewModel.setGenerativeAiEnabled(it) },
                                onSetStudentExperienceEnabled = { viewModel.setStudentExperienceEnabled(it) },
                                onSetOpenImagesInEditor = { viewModel.setOpenImagesInEditor(it) },
                                onSetPreviewScreenshots = { viewModel.setPreviewScreenshotsInPaperPilot(it) },
                                onSetSnippetSharing = { viewModel.setSnippetSharingEnabled(it) },
                                onSetOcrLanguage = { viewModel.setOcrLanguage(it) },
                                onSetSendUsageInfo = { viewModel.setSendUsageInfo(it) },
                                onSetCrashReportMode = { viewModel.setCrashReportMode(it) },
                                onSetAutoLiquidMode = { viewModel.setAutoLiquidMode(it) },
                                onSetLiquidModeWifiOnly = { viewModel.setLiquidModeWifiOnly(it) },
                                onSetStarredFileLocation = { loc, uri, lbl -> viewModel.setStarredFileLocation(loc, uri, lbl) },
                                onSetFormAutoSuggestions = { viewModel.setFormAutoSuggestionsEnabled(it) },
                                onClearFormSuggestions = { viewModel.clearFormSuggestions() },
                                onSetAuthorName = { viewModel.setAuthorName(it) },
                                onSetScreenBrightnessLock = { viewModel.setScreenBrightnessLock(it) },
                                onClearCloudAndTempCache = { viewModel.clearCloudAndTempCache() },
                                onSetThemeMode = { viewModel.setThemeMode(it) },
                                onSetReaderMode = { viewModel.setReaderMode(it) },
                                onSetScanQuality = { viewModel.setScanQuality(it) },
                                onSetCompressionQuality = { viewModel.setCompressionQuality(it) }
                            )
                        }

                        // MODULE 4: HELP & SUPPORT SCREEN
                        composable(PaperPilotRoutes.HELP_SUPPORT) {
                            HelpAndSupportScreen(
                                isSignedIn = authState.isSignedIn,
                                supportTickets = supportTickets,
                                featureRequests = featureRequests,
                                onBack = { navController.popBackStack() },
                                onOpenSignIn = { navController.navigate(PaperPilotRoutes.AUTH) },
                                onSubmitSupportTicket = { subj, cat, desc, diag, attach, cb ->
                                    viewModel.submitSupportTicket(subj, cat, desc, diag, attach, cb)
                                },
                                onSubmitFeatureRequest = { title, cat, desc, attach, cb ->
                                    viewModel.submitFeatureRequest(title, cat, desc, attach, cb)
                                }
                            )
                        }

                        // MODULE 2: ABOUT PAPERPILOT SCREEN
                        composable(PaperPilotRoutes.ABOUT) {
                            AboutPaperPilotScreen(
                                doNotSellPersonalInfo = preferences.doNotSellOrSharePersonalInfo,
                                onSetDoNotSellPersonalInfo = { viewModel.setDoNotSellOrSharePersonalInfo(it) },
                                onBack = { navController.popBackStack() }
                            )
                        }

                        // SETTINGS (accessed from Profile — NOT a bottom tab)
                        composable(PaperPilotRoutes.SETTINGS) {
                            CloudAndSettingsScreen(
                                localDocuments = documents,
                                preferences = preferences,
                                isOnline = isOnline,
                                onBack = { navController.popBackStack() },
                                onSetThemeMode = { viewModel.setThemeMode(it) },
                                onSetReaderMode = { viewModel.setReaderMode(it) },
                                onSetAppLanguage = { viewModel.setAppLanguage(it) },
                                onSetDefaultSaveLocation = { viewModel.setDefaultSaveLocation(it) },
                                onSetScanQuality = { viewModel.setScanQuality(it) },
                                onSetOcrLanguage = { viewModel.setOcrLanguage(it) },
                                onSetCompressionQuality = { viewModel.setCompressionQuality(it) },
                                onClearTempCache = { viewModel.clearTempCache() },
                                onOpenConfiguration = { navController.navigate(PaperPilotRoutes.CONFIGURATION) }
                            )
                        }

                        // CONFIGURATION & CREDENTIALS DIAGNOSTICS DASHBOARD
                        composable(PaperPilotRoutes.CONFIGURATION) {
                            ConfigurationDashboardScreen(
                                onBack = { navController.popBackStack() },
                                onShowMessage = { viewModel.showStatusMessage(it) }
                            )
                        }

                        // TEMPLATE STUDIO EDITOR (Route-Guarded: Authenticated Only)
                        composable(PaperPilotRoutes.TEMPLATE_EDITOR) {
                            if (PdfToolId.PDF_TEMPLATES !in accessState.availableToolIds) {
                                LockedToolGateScreen(
                                    tool = PdfToolId.PDF_TEMPLATES,
                                    onBack = { navController.popBackStack() },
                                    onLogin = { navController.navigate(PaperPilotRoutes.AUTH) }
                                )
                            } else {
                                TemplateStudioEditorScreen(
                                    preset = activeTemplatePreset,
                                    onBack = { navController.popBackStack() },
                                    onExportedPdfReady = { file ->
                                        activeWorkspaceMode = WorkspaceMode.READ
                                        viewModel.registerAndOpenGeneratedPdf(file)
                                        navController.navigate(PaperPilotRoutes.WORKSPACE)
                                    },
                                    onExportedImageReady = { file ->
                                        viewModel.showStatusMessage("Exported image '${file.name}'")
                                        shareFile(file.absolutePath)
                                    }
                                )
                            }
                        }

                        // DOCUMENT SCANNER (Route-Guarded: Authenticated Only)
                        composable(PaperPilotRoutes.SCANNER) {
                            if (PdfToolId.SCAN_TO_PDF !in accessState.availableToolIds) {
                                LockedToolGateScreen(
                                    tool = PdfToolId.SCAN_TO_PDF,
                                    onBack = { navController.popBackStack() },
                                    onLogin = { navController.navigate(PaperPilotRoutes.AUTH) }
                                )
                            } else {
                                ScannerScreen(
                                    onBack = { navController.popBackStack() },
                                    onSaveScansAsPdf = { scans, mode, filter, crop, title ->
                                        activeWorkspaceMode = WorkspaceMode.READ
                                        viewModel.saveScannedBitmapsAsPdf(scans, mode, filter, crop, title)
                                        navController.navigate(PaperPilotRoutes.WORKSPACE)
                                    },
                                    onSaveScansAsImages = { pngFile ->
                                        viewModel.showStatusMessage("Saved scan image '${pngFile.name}'")
                                        shareFile(pngFile.absolutePath)
                                    }
                                )
                            }
                        }

                        // AI PDF ASSISTANT (Route-Guarded: Authenticated Only)
                        composable(PaperPilotRoutes.AI) {
                            if (PdfToolId.AI_ASSISTANT !in accessState.availableToolIds) {
                                LockedToolGateScreen(
                                    tool = PdfToolId.AI_ASSISTANT,
                                    onBack = { navController.popBackStack() },
                                    onLogin = { navController.navigate(PaperPilotRoutes.AUTH) }
                                )
                            } else {
                                AiWorkspaceScreen(
                                    documents = documents,
                                    workspace = workspace,
                                    aiState = aiState,
                                    isOnline = isOnline,
                                    generativeAiEnabled = preferences.generativeAiEnabled,
                                    studentExperienceEnabled = preferences.studentExperienceEnabled,
                                    onBack = { navController.popBackStack() },
                                    onOpenPreferences = { navController.navigate(PaperPilotRoutes.PREFERENCES) },
                                    onGrantConsent = { viewModel.grantAiConsentForDocument(it) },
                                    onRunOfflineAnalysis = { path, q -> viewModel.runOfflineDocumentAnalysis(path, q) },
                                    onRunAiAction = { path, action, q, lang -> viewModel.runAiWorkspaceAction(path, action, q, lang) },
                                    onSaveOutputAsPdf = { title, text -> viewModel.saveAiOutputAsPdf(title, text) },
                                    onOpenPageCitation = { path, pageIdx ->
                                        activeWorkspaceMode = WorkspaceMode.READ
                                        viewModel.openDocument(path, initialPageIndex = pageIdx)
                                        navController.navigate(PaperPilotRoutes.WORKSPACE)
                                    }
                                )
                            }
                        }

                        // FULL-SCREEN PDF VIEWER & ADVANCED EDITOR (READ mode always unlocked; editing modes require auth)
                        composable(PaperPilotRoutes.WORKSPACE) {
                            val activeEntity = documents.firstOrNull { it.filePath == workspace.activeDocPath }
                            val safeInitialMode = if (accessState.isAuthenticated) activeWorkspaceMode else WorkspaceMode.READ
                            PaperPilotEditorScreen(
                                activeDocPath = workspace.activeDocPath,
                                openTabPaths = workspace.openTabPaths,
                                initialPageIndex = workspace.currentPageIndex,
                                initialMode = safeInitialMode,
                                formFields = workspace.formFields,
                                bookmarks = bookmarks,
                                isStarred = activeEntity?.starred == true,
                                isReadingAloud = workspace.isReadingAloud,
                                savedSignatureText = preferences.savedSignatureText,
                                savedInitialsText = preferences.savedInitialsText,
                                authorName = preferences.authorName,
                                screenBrightnessLock = preferences.screenBrightnessLock,
                                autoLiquidMode = preferences.autoLiquidMode,
                                liquidModeWifiOnly = preferences.liquidModeWifiOnly,
                                snippetSharingEnabled = preferences.snippetSharingEnabled,
                                formAutoSuggestionsEnabled = preferences.formAutoSuggestionsEnabled,
                                savedFormSuggestions = preferences.savedFormSuggestions,
                                generativeAiEnabled = preferences.generativeAiEnabled,
                                onRecordFormSuggestions = { viewModel.recordFormSuggestions(it) },
                                onShareCopiedSnippet = { snippet ->
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, snippet)
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, "Share copied snippet"))
                                },
                                onBack = { navController.popBackStack() },
                                onOpenPickerPdf = { openPdfLauncher.launch(arrayOf("application/pdf")) },
                                onSelectDocTab = { viewModel.openDocument(it) },
                                onCloseDocTab = { viewModel.closeTab(it) },
                                onSavedFileReady = { file, overwritten ->
                                    viewModel.onEditorSavedFile(file, overwritten)
                                },
                                onExportPdfSaf = { srcPath ->
                                    pendingExportPath = srcPath
                                    exportPdfLauncher.launch(File(srcPath).name)
                                },
                                onSharePdf = { shareFile(it) },
                                onPrintPdf = { viewModel.printPdfDocument(context, it) },
                                onToggleStarActiveDoc = { activeEntity?.let { viewModel.toggleStar(it) } },
                                onToggleReadAloud = { viewModel.toggleReadAloud() },
                                onAddBookmark = { viewModel.addBookmark(it) },
                                onDeleteBookmark = { viewModel.deleteBookmark(it) },
                                onSaveSignatureDefaults = { sig, init ->
                                    viewModel.setSavedSignatureDefaults(sig, init)
                                },
                                onConvertActivePdf = { path, fmt ->
                                    viewModel.convertPdfToOfficeOrFormat(path, fmt)
                                },
                                onOpenOrganizePages = {
                                    launchTool(PdfToolId.ORGANIZE_PAGES, skipPickerBecauseAlreadyOpen = true)
                                },
                                onApplyPageDesign = { wm, pgNum, hdr, ftr ->
                                    viewModel.applyPageDesignToActiveDoc(
                                        watermarkText = wm,
                                        opacity = 0.16f,
                                        size = 42f,
                                        addPageNumbers = pgNum,
                                        batesPrefix = "",
                                        batesStart = 1,
                                        header = hdr,
                                        footer = ftr,
                                        border = false,
                                        tintBg = false
                                    )
                                },
                                onProtectPdf = { path, u, o, p, c, m, s256 ->
                                    viewModel.protectDocument(path, u, o, p, c, m, s256)
                                },
                                onUnlockPdf = { path, pass ->
                                    viewModel.unlockDocument(path, pass)
                                },
                                onRedactPdf = { path, terms, scrub ->
                                    viewModel.runPermanentRedaction(path, terms.joinToString(","), scrub)
                                },
                                onScrubMetadata = { path ->
                                    viewModel.scrubMetadata(path)
                                },
                                onAddFormField = { name, type, x, y, req, defVal, opts ->
                                    viewModel.addFormFieldToActivePage(name, type, x, y, req, defVal, opts)
                                },
                                onFillFormFields = { vals -> viewModel.fillFormFieldsActiveDocument(vals) },
                                onLaunchToolAction = { action ->
                                    when (action) {
                                        "MERGE" -> launchTool(PdfToolId.MERGE_PDF)
                                        "SPLIT" -> launchTool(PdfToolId.SPLIT_PDF, skipPickerBecauseAlreadyOpen = true)
                                        "COMPRESS" -> launchTool(PdfToolId.COMPRESS_PDF, skipPickerBecauseAlreadyOpen = true)
                                        "OCR" -> launchTool(PdfToolId.OCR_PDF, skipPickerBecauseAlreadyOpen = true)
                                        "COMPARE" -> launchTool(PdfToolId.COMPARE_PDF)
                                        "REPAIR" -> workspace.activeDocPath?.let { viewModel.repairAndValidateDocument(it) }
                                        "BULK_SIGN" -> launchTool(PdfToolId.BULK_SIGN_PDF)
                                        "ASK_AI" -> launchTool(PdfToolId.AI_ASSISTANT, skipPickerBecauseAlreadyOpen = true)
                                    }
                                }
                            )
                        }

                        // BULK SIGNATURE STUDIO (Route-Guarded: Authenticated Only)
                        composable(PaperPilotRoutes.BULK_SIGN) {
                            if (PdfToolId.BULK_SIGN_PDF !in accessState.availableToolIds) {
                                LockedToolGateScreen(
                                    tool = PdfToolId.BULK_SIGN_PDF,
                                    onBack = { navController.popBackStack() },
                                    onLogin = { navController.navigate(PaperPilotRoutes.AUTH) }
                                )
                            } else {
                                BulkSignatureStudioScreen(
                                    workspaceDocuments = documents,
                                    onBack = { navController.popBackStack() },
                                    onOpenSignedPdfInWorkspace = { path ->
                                        activeWorkspaceMode = WorkspaceMode.READ
                                        viewModel.openDocument(path)
                                        navController.navigate(PaperPilotRoutes.WORKSPACE)
                                    },
                                    onShareFile = { shareFile(it) }
                                )
                            }
                        }

                        // STANDALONE TOOL WORKFLOWS (Route-Guarded against Guest deep links)
                        composable(
                            route = PaperPilotRoutes.TOOL_DETAIL,
                            arguments = listOf(navArgument("toolName") { type = NavType.StringType })
                        ) { entry ->
                            val raw = entry.arguments?.getString("toolName")
                            val toolId = PdfToolId.entries.firstOrNull { it.name == raw } ?: PdfToolId.MERGE_PDF
                            if (toolId !in accessState.availableToolIds) {
                                LockedToolGateScreen(
                                    tool = toolId,
                                    onBack = { navController.popBackStack() },
                                    onLogin = { navController.navigate(PaperPilotRoutes.AUTH) }
                                )
                            } else {
                                ToolsWorkflowScreen(
                                    toolId = toolId,
                                    documents = documents,
                                    workspace = workspace,
                                    onBack = { navController.popBackStack() },
                                    onOpenDocumentInWorkspace = { path ->
                                        activeWorkspaceMode = WorkspaceMode.READ
                                        viewModel.openDocument(path)
                                        navController.navigate(PaperPilotRoutes.WORKSPACE)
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
}

@Composable
private fun LockedToolGateScreen(
    tool: PdfToolId,
    onBack: () -> Unit,
    onLogin: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .testTag("locked_tool_gate_screen"),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        IconButton(
            onClick = onBack,
            modifier = Modifier.align(Alignment.Start)
        ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
        }
        Spacer(Modifier.height(24.dp))
        Icon(
            Icons.Filled.Lock,
            contentDescription = null,
            tint = PaperIndigo,
            modifier = Modifier.size(48.dp)
        )
        Spacer(Modifier.height(14.dp))
        Text(
            text = "${tool.title} requires a free account",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "Guest Mode includes 5 essential PDF tools. Sign in free with Google to unlock all 20 PDF tools and private cloud sync with zero subscriptions.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(22.dp))
        Button(
            onClick = onLogin,
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = PaperIndigo),
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("locked_gate_login_button")
        ) {
            Icon(Icons.Filled.AccountCircle, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            Text("Login to Unlock All 20 Tools Free", fontWeight = FontWeight.SemiBold)
        }
    }
}
