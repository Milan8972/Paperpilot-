package com.example.paperpilot.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.DriveFileMove
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Style
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.paperpilot.access.ToolAccessState
import com.example.paperpilot.auth.PaperPilotUser
import com.example.paperpilot.data.local.LocalDocumentEntity
import com.example.paperpilot.data.local.ProcessingJobEntity
import com.example.paperpilot.domain.model.PdfToolId
import com.example.paperpilot.engine.PdfEngineCore
import com.example.paperpilot.ui.components.PaperPilotAppTopBar
import com.example.paperpilot.ui.components.PdfThumbnailBox
import com.example.ui.theme.PaperCrimson
import com.example.ui.theme.PaperIndigo
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusCrimson
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.ThemeMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class HomeWelcomeCardSpec(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val panelBg: Color,
    val iconTint: Color,
    val toolId: PdfToolId
)

data class HomeQuickToolSpec(
    val actionId: String,
    val label: String,
    val icon: ImageVector,
    val tileBg: Color,
    val iconTint: Color,
    val isPremium: Boolean
)

data class HomeFabActionSpec(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector
)

object MrPaperPilotHomeCatalog {
    val welcomeCards: List<HomeWelcomeCardSpec> = listOf(
        HomeWelcomeCardSpec(
            id = "edit",
            title = "Easily Edit PDFs",
            subtitle = "Fix typos and add text or images to your PDFs.",
            icon = Icons.Filled.Edit,
            panelBg = Color(0xFFF8E8F0),
            iconTint = Color(0xFFC2185B),
            toolId = PdfToolId.PDF_EDITOR
        ),
        HomeWelcomeCardSpec(
            id = "merge",
            title = "Merge Files",
            subtitle = "Combine multiple documents into one PDF.",
            icon = Icons.Filled.MergeType,
            panelBg = Color(0xFFE4E6FB),
            iconTint = Color(0xFF4F46E5),
            toolId = PdfToolId.MERGE_PDF
        ),
        HomeWelcomeCardSpec(
            id = "compress",
            title = "Compress PDF",
            subtitle = "Reduce PDF file size for easier sharing.",
            icon = Icons.Filled.Compress,
            panelBg = Color(0xFFFBF0E4),
            iconTint = Color(0xFFD97706),
            toolId = PdfToolId.COMPRESS_PDF
        ),
        HomeWelcomeCardSpec(
            id = "ai",
            title = "AI Assistant",
            subtitle = "Understand, summarize and ask questions about PDFs.",
            icon = Icons.Filled.AutoAwesome,
            panelBg = Color(0xFFEEE8FD),
            iconTint = Color(0xFF7C3AED),
            toolId = PdfToolId.AI_ASSISTANT
        ),
        HomeWelcomeCardSpec(
            id = "sign",
            title = "Sign PDF",
            subtitle = "Sign and fill PDF documents.",
            icon = Icons.Filled.Draw,
            panelBg = Color(0xFFE7F6F4),
            iconTint = Color(0xFF0F766E),
            toolId = PdfToolId.BULK_SIGN_PDF
        )
    )

    val quickTools: List<HomeQuickToolSpec> = listOf(
        HomeQuickToolSpec(
            actionId = "AI_ASSISTANT",
            label = "AI Assistant",
            icon = Icons.Filled.AutoAwesome,
            tileBg = Color(0xFFEEF0FE),
            iconTint = Color(0xFF4C51BF),
            isPremium = false
        ),
        HomeQuickToolSpec(
            actionId = "CREATE_PDF",
            label = "Create PDF",
            icon = Icons.Filled.NoteAdd,
            tileBg = Color(0xFFFCEEEB),
            iconTint = Color(0xFFD93831),
            isPremium = false
        ),
        HomeQuickToolSpec(
            actionId = "EDIT_PDF",
            label = "Edit PDF",
            icon = Icons.Filled.Edit,
            tileBg = Color(0xFFFCEAF2),
            iconTint = Color(0xFFC2185B),
            isPremium = false
        ),
        HomeQuickToolSpec(
            actionId = "CREATE_FLASHCARDS",
            label = "Create\nFlashcards",
            icon = Icons.Filled.Style,
            tileBg = Color(0xFFFBF0E4),
            iconTint = Color(0xFFD97706),
            isPremium = false
        ),
        HomeQuickToolSpec(
            actionId = "FILL_SIGN",
            label = "Fill & Sign",
            icon = Icons.Filled.Draw,
            tileBg = Color(0xFFF2ECFA),
            iconTint = Color(0xFF7C3AED),
            isPremium = false
        ),
        HomeQuickToolSpec(
            actionId = "EXPORT_PDF",
            label = "Export PDF",
            icon = Icons.Filled.IosShare,
            tileBg = Color(0xFFE7F6F4),
            iconTint = Color(0xFF0F766E),
            isPremium = false
        )
    )

    val fabActions: List<HomeFabActionSpec> = listOf(
        HomeFabActionSpec("create_pdf", "Create PDF", "Create from templates, text, or HTML", Icons.Filled.NoteAdd),
        HomeFabActionSpec("scan_document", "Scan Document", "Capture paper pages with camera scanner", Icons.Filled.DocumentScanner),
        HomeFabActionSpec("import_pdf", "Import PDF", "Browse PDFs from device storage", Icons.Filled.FileOpen),
        HomeFabActionSpec("import_images", "Import Images", "Convert photos into a crisp PDF", Icons.Filled.Image),
        HomeFabActionSpec("merge_documents", "Merge Documents", "Combine multiple PDFs into one file", Icons.Filled.MergeType),
        HomeFabActionSpec("create_blank_pdf", "Create Blank PDF", "Start with a clean empty A4 PDF page", Icons.Filled.Description),
        HomeFabActionSpec("import_from_cloud", "Import from Cloud", "Open from Google Drive, Dropbox or Gmail", Icons.Filled.CloudDownload)
    )
}

/**
 * Mr PaperPilot Home / Welcome Screen:
 * - Minimal white header with official red geometric M logo, Search, and Profile icons
 * - "Welcome" heading + 5 dismissible feature cards
 * - 6 quick-access pastel tool tiles with Pro crown badges
 * - Document tabs: Recent | Starred | On device + sort/options menu
 * - Configurable, dismissible horizontal promotional strip (never blocks documents)
 * - Async-cached PDF thumbnail rows with pagination and 7-item overflow menu
 * - Circular blue (#0866E8) + FAB opening the 7-action quick creation bottom sheet
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeDashboardScreen(
    documents: List<LocalDocumentEntity>,
    starredDocuments: List<LocalDocumentEntity>,
    history: List<ProcessingJobEntity>,
    localFolders: List<String> = emptyList(),
    user: PaperPilotUser? = null,
    accessState: ToolAccessState = ToolAccessState(),
    showHomePromotions: Boolean = true,
    themeMode: ThemeMode,
    isOnline: Boolean,
    onLogoClick: () -> Unit = {},
    onOpenSearch: () -> Unit = {},
    onOpenProfile: () -> Unit = {},
    onOpenAuth: () -> Unit = {},
    onSetShowHomePromotions: (Boolean) -> Unit = {},
    onCycleTheme: () -> Unit = {},
    onOpenPickerPdf: () -> Unit,
    onImportImages: () -> Unit = {},
    onImportAnyDocument: () -> Unit = {},
    onCreateBlankPdf: () -> Unit = {},
    onImportFromCloud: () -> Unit = {},
    onOpenDocument: (String) -> Unit,
    onToggleStar: (LocalDocumentEntity) -> Unit,
    onRenameDocument: (LocalDocumentEntity, String) -> Unit,
    onCopyDocument: (LocalDocumentEntity) -> Unit = {},
    onMoveDocumentToFolder: (LocalDocumentEntity, String?) -> Unit = { _, _ -> },
    onDeleteDocument: (LocalDocumentEntity) -> Unit,
    onShareDocument: (String) -> Unit,
    onLaunchTool: (PdfToolId) -> Unit,
    onOpenCreateTab: () -> Unit = {},
    onOpenCreateTemplate: (String) -> Unit = {},
    onOpenAllTools: () -> Unit = {},
    onOpenSettings: () -> Unit = {}
) {
    var selectedTab by remember { mutableIntStateOf(0) } // 0: Recent, 1: Starred, 2: On device
    var sortMode by remember { mutableIntStateOf(0) } // 0: Recent, 1: Name, 2: Size
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var visibleLimit by remember(selectedTab, sortMode) { mutableIntStateOf(20) }
    var showFabSheet by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<LocalDocumentEntity?>(null) }
    var renameText by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<LocalDocumentEntity?>(null) }
    var moveTarget by remember { mutableStateOf<LocalDocumentEntity?>(null) }

    val dismissedCards = remember { mutableStateListOf<String>() }

    val visibleDocs = remember(documents, starredDocuments, selectedTab, sortMode) {
        val base = when (selectedTab) {
            1 -> starredDocuments
            else -> documents
        }
        when (sortMode) {
            1 -> base.sortedBy { it.displayName.lowercase(Locale.US) }
            2 -> base.sortedByDescending { it.fileSizeBytes }
            else -> base.sortedByDescending { it.lastOpenedAt }
        }
    }

    val pagedDocs = remember(visibleDocs, visibleLimit) {
        visibleDocs.take(visibleLimit)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("home_dashboard_list"),
            contentPadding = PaddingValues(bottom = 96.dp)
        ) {
            // 1. Minimal Top Bar with Official Red Geometric M Logo
            item {
                PaperPilotAppTopBar(
                    user = user,
                    onOpenSearch = onOpenSearch,
                    onOpenProfile = onOpenProfile,
                    onLogoClick = onLogoClick
                )
            }

            // 2. "Welcome" Heading + Subtle Guest Access Pill
            item {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Welcome",
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontSize = 26.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.testTag("home_welcome_heading")
                        )
                        if (!accessState.isAuthenticated) {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = PaperIndigo.copy(alpha = 0.10f),
                                border = BorderStroke(1.dp, PaperIndigo.copy(alpha = 0.25f)),
                                modifier = Modifier
                                    .clickable(onClick = onOpenAuth)
                                    .testTag("home_guest_login_pill")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        Icons.Filled.Lock,
                                        contentDescription = "Guest Mode",
                                        tint = PaperIndigo,
                                        modifier = Modifier.size(13.dp)
                                    )
                                    Text(
                                        text = "Guest ${accessState.unlockedCount}/${accessState.totalToolCount} • Sign in free",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = PaperIndigo
                                    )
                                }
                            }
                        }
                    }
                    if (!isOnline) {
                        Spacer(Modifier.height(6.dp))
                        Surface(
                            color = StatusAmber.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, StatusAmber.copy(alpha = 0.35f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Filled.CloudOff,
                                    contentDescription = null,
                                    tint = StatusAmber,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    "Offline — All local PDF tools work without internet.",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                }
            }

            // 3. Dismissible Horizontal Feature Cards Carousel (5 cards)
            val activeCards = MrPaperPilotHomeCatalog.welcomeCards.filterNot { it.id in dismissedCards }
            if (activeCards.isNotEmpty()) {
                item {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.testTag("home_welcome_carousel")
                    ) {
                        items(activeCards, key = { it.id }) { card ->
                            Card(
                                shape = RoundedCornerShape(10.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                                modifier = Modifier
                                    .width(276.dp)
                                    .clickable { onLaunchTool(card.toolId) }
                                    .testTag("home_feature_${card.id}")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(92.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val cardLocked = card.toolId !in accessState.availableToolIds
                                    Box(
                                        modifier = Modifier
                                            .width(74.dp)
                                            .fillMaxHeight()
                                            .background(card.panelBg),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = card.icon,
                                            contentDescription = card.title,
                                            tint = card.iconTint,
                                            modifier = Modifier.size(32.dp)
                                        )
                                        if (cardLocked) {
                                            Surface(
                                                shape = CircleShape,
                                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(6.dp)
                                                    .size(20.dp)
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        Icons.Filled.Lock,
                                                        contentDescription = "Login to unlock ${card.title}",
                                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.size(12.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(start = 12.dp, top = 12.dp, bottom = 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = card.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onBackground,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = card.subtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(
                                        onClick = { dismissedCards.add(card.id) },
                                        modifier = Modifier
                                            .align(Alignment.Top)
                                            .size(36.dp)
                                            .testTag("home_dismiss_card_${card.id}")
                                    ) {
                                        Icon(
                                            Icons.Filled.Close,
                                            contentDescription = "Dismiss ${card.title}",
                                            tint = MaterialTheme.colorScheme.onBackground,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 4. Quick Access Tools Row (6 tools matching Reference Image 2)
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.testTag("home_quick_tools_row")
                ) {
                    items(MrPaperPilotHomeCatalog.quickTools, key = { it.actionId }) { tool ->
                        val mappedToolId = when (tool.actionId) {
                            "AI_ASSISTANT" -> PdfToolId.AI_ASSISTANT
                            "CREATE_PDF" -> PdfToolId.PDF_TEMPLATES
                            "EDIT_PDF" -> PdfToolId.PDF_EDITOR
                            "CREATE_FLASHCARDS" -> PdfToolId.AI_ASSISTANT
                            "FILL_SIGN" -> PdfToolId.BULK_SIGN_PDF
                            "EXPORT_PDF" -> PdfToolId.CONVERT_PDF
                            else -> PdfToolId.PDF_READER
                        }
                        val quickLocked = mappedToolId !in accessState.availableToolIds
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .width(60.dp)
                                .clickable {
                                    when (tool.actionId) {
                                        "AI_ASSISTANT" -> onLaunchTool(PdfToolId.AI_ASSISTANT)
                                        "CREATE_PDF" -> onOpenCreateTab()
                                        "EDIT_PDF" -> onLaunchTool(PdfToolId.PDF_EDITOR)
                                        "CREATE_FLASHCARDS" -> onLaunchTool(PdfToolId.AI_ASSISTANT)
                                        "FILL_SIGN" -> onLaunchTool(PdfToolId.BULK_SIGN_PDF)
                                        "EXPORT_PDF" -> onLaunchTool(PdfToolId.CONVERT_PDF)
                                    }
                                }
                                .testTag("home_quick_${tool.actionId.lowercase(Locale.US)}")
                        ) {
                            Box(
                                modifier = Modifier.size(56.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(54.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(tool.tileBg),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = tool.icon,
                                        contentDescription = tool.label.replace("\n", " "),
                                        tint = tool.iconTint,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                                if (quickLocked) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .size(18.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                Icons.Filled.Lock,
                                                contentDescription = "Sign in to unlock ${tool.label}",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(11.dp)
                                            )
                                        }
                                    }
                                }
                            }
                            Text(
                                text = tool.label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 11.sp,
                                    lineHeight = 14.sp
                                ),
                                fontWeight = FontWeight.Normal,
                                color = MaterialTheme.colorScheme.onBackground,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // 5. Document Shelf Tabs (Recent | Starred | On device) + 3-dot Options Menu
            item {
                Column(modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                            listOf("Recent", "Starred", "On device").forEachIndexed { idx, label ->
                                val selected = selectedTab == idx
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .clickable { selectedTab = idx }
                                        .padding(top = 8.dp)
                                        .testTag("home_tab_${label.lowercase(Locale.US).replace(" ", "_")}")
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp),
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Box(
                                        modifier = Modifier
                                            .width(44.dp)
                                            .height(2.5.dp)
                                            .background(if (selected) MaterialTheme.colorScheme.onBackground else Color.Transparent)
                                    )
                                }
                            }
                        }

                        Box {
                            IconButton(
                                onClick = { sortMenuExpanded = true },
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("home_sort_button")
                            ) {
                                Icon(
                                    Icons.Filled.MoreVert,
                                    contentDescription = "Document list options",
                                    tint = MaterialTheme.colorScheme.onBackground
                                )
                            }
                            DropdownMenu(
                                expanded = sortMenuExpanded,
                                onDismissRequest = { sortMenuExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Sort by Recent" + if (sortMode == 0) " ✓" else "") },
                                    onClick = { sortMode = 0; sortMenuExpanded = false }
                                )
                                DropdownMenuItem(
                                    text = { Text("Sort by Name" + if (sortMode == 1) " ✓" else "") },
                                    onClick = { sortMode = 1; sortMenuExpanded = false }
                                )
                                DropdownMenuItem(
                                    text = { Text("Sort by File Size" + if (sortMode == 2) " ✓" else "") },
                                    onClick = { sortMode = 2; sortMenuExpanded = false }
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text(if (showHomePromotions) "Hide Promotions Strip" else "Show Promotions Strip") },
                                    onClick = {
                                        onSetShowHomePromotions(!showHomePromotions)
                                        sortMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }

            // 6. Configurable Quick Discovery Strip (dismissible, 100% free tools)
            if (showHomePromotions) {
                item {
                    HomePromotionalStrip(
                        onOpenAiAssistant = { onLaunchTool(PdfToolId.AI_ASSISTANT) },
                        onOpenAllTools = onOpenAllTools,
                        onDismissPromotions = { onSetShowHomePromotions(false) }
                    )
                }
            }

            // 7. Document List Rows (with Pagination & Empty States)
            if (visibleDocs.isEmpty()) {
                item {
                    HomeEmptyDocumentsState(
                        selectedTab = selectedTab,
                        onImportPdf = onOpenPickerPdf,
                        onCreateBlankPdf = onCreateBlankPdf
                    )
                }
            } else {
                items(pagedDocs, key = { it.filePath }) { doc ->
                    MrPaperPilotDocumentRow(
                        doc = doc,
                        onOpen = { onOpenDocument(doc.filePath) },
                        onToggleStar = { onToggleStar(doc) },
                        onRename = {
                            renameTarget = doc
                            renameText = doc.displayName.removeSuffix(".pdf")
                        },
                        onShare = { onShareDocument(doc.filePath) },
                        onCopy = { onCopyDocument(doc) },
                        onMove = { moveTarget = doc },
                        onDelete = { deleteTarget = doc }
                    )
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 72.dp, end = 16.dp),
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
                    )
                }

                if (visibleDocs.size > pagedDocs.size) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            OutlinedButton(
                                onClick = { visibleLimit += 20 },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.testTag("home_load_more_button")
                            ) {
                                Text("Load more (${visibleDocs.size - pagedDocs.size} remaining)")
                            }
                        }
                    }
                }
            }
        }

        // Large Circular Blue (#0866E8) Floating + Button
        FloatingActionButton(
            onClick = { showFabSheet = true },
            shape = CircleShape,
            containerColor = PaperIndigo,
            contentColor = Color.White,
            elevation = FloatingActionButtonDefaults.elevation(defaultElevation = 4.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(18.dp)
                .size(60.dp)
                .testTag("home_fab_add")
        ) {
            Icon(
                Icons.Filled.Add,
                contentDescription = "Create or import PDF",
                modifier = Modifier.size(30.dp)
            )
        }
    }

    // 7-Action Quick Creation Bottom Sheet
    if (showFabSheet) {
        ModalBottomSheet(
            onDismissRequest = { showFabSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    "Quick Actions",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                MrPaperPilotHomeCatalog.fabActions.forEach { action ->
                    FabSheetActionRow(
                        icon = action.icon,
                        title = action.title,
                        subtitle = action.subtitle,
                        testTag = "fab_${action.id}"
                    ) {
                        showFabSheet = false
                        when (action.id) {
                            "create_pdf" -> onOpenCreateTab()
                            "scan_document" -> onLaunchTool(PdfToolId.SCAN_TO_PDF)
                            "import_pdf" -> onOpenPickerPdf()
                            "import_images" -> onImportImages()
                            "merge_documents" -> onLaunchTool(PdfToolId.MERGE_PDF)
                            "create_blank_pdf" -> onCreateBlankPdf()
                            "import_from_cloud" -> onImportFromCloud()
                        }
                    }
                }
            }
        }
    }

    // Rename Dialog
    if (renameTarget != null) {
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename PDF") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    label = { Text("New file name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            dismissButton = { TextButton(onClick = { renameTarget = null }) { Text("Cancel") } },
            confirmButton = {
                Button(onClick = {
                    renameTarget?.let { onRenameDocument(it, renameText) }
                    renameTarget = null
                }) { Text("Rename") }
            }
        )
    }

    // Move Dialog
    if (moveTarget != null) {
        AlertDialog(
            onDismissRequest = { moveTarget = null },
            title = { Text("Move to Folder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            moveTarget?.let { onMoveDocumentToFolder(it, null) }
                            moveTarget = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Workspace Root") }
                    localFolders.forEach { folder ->
                        OutlinedButton(
                            onClick = {
                                moveTarget?.let { onMoveDocumentToFolder(it, folder) }
                                moveTarget = null
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(folder) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { moveTarget = null }) { Text("Close") } }
        )
    }

    // Delete Confirmation Dialog
    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete PDF?") },
            text = { Text("Remove '${target.displayName}' from local storage? This cannot be undone.") },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = StatusCrimson),
                    onClick = {
                        onDeleteDocument(target)
                        deleteTarget = null
                    }
                ) { Text("Delete") }
            }
        )
    }
}

@Composable
private fun HomePromotionalStrip(
    onOpenAiAssistant: () -> Unit,
    onOpenAllTools: () -> Unit,
    onDismissPromotions: () -> Unit
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.testTag("home_promo_strip")
    ) {
        // Card 1: All 20 PDF Tools — 100% Free
        item {
            Box(
                modifier = Modifier
                    .width(248.dp)
                    .height(60.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(PaperIndigo, StatusEmerald)
                        )
                    )
                    .clickable(onClick = onOpenAllTools)
                    .padding(start = 14.dp, end = 6.dp)
                    .testTag("home_promo_free_tools_card")
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            Icons.Filled.Build,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                        Column {
                            Text(
                                text = "All 20 PDF Tools Free",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Zero subscriptions • Edit, convert & sign",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.90f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismissPromotions,
                        modifier = Modifier
                            .size(32.dp)
                            .testTag("home_dismiss_promotions_button")
                    ) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = "Dismiss strip",
                            tint = Color.White.copy(alpha = 0.85f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        // Card 2: Explore AI Assistant
        item {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color(0xFFEEF0FE),
                border = BorderStroke(1.dp, Color(0xFFD6DAFA)),
                modifier = Modifier
                    .width(214.dp)
                    .height(60.dp)
                    .clickable(onClick = onOpenAiAssistant)
                    .testTag("home_promo_ai_card")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Filled.AutoAwesome,
                        contentDescription = null,
                        tint = Color(0xFF4C51BF),
                        modifier = Modifier.size(22.dp)
                    )
                    Column {
                        Text(
                            text = "Explore AI Assistant",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF171717),
                            maxLines = 1
                        )
                        Text(
                            text = "Summarize & ask PDFs",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF555555),
                            maxLines = 1
                        )
                    }
                }
            }
        }

        // Card 3: Try Premium PDF Tools
        item {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color(0xFFFDF0F1),
                border = BorderStroke(1.dp, Color(0xFFF5D0D3)),
                modifier = Modifier
                    .width(210.dp)
                    .height(60.dp)
                    .clickable(onClick = onOpenAllTools)
                    .testTag("home_promo_tools_card")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Filled.Build,
                        contentDescription = null,
                        tint = PaperCrimson,
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "All PDF Tools",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF171717),
                            maxLines = 1
                        )
                        Text(
                            text = "Edit, convert, protect & more",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF555555),
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeEmptyDocumentsState(
    selectedTab: Int,
    onImportPdf: () -> Unit,
    onCreateBlankPdf: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 36.dp)
            .testTag("home_empty_state"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            Icons.Filled.FolderOpen,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(44.dp)
        )
        Text(
            text = when (selectedTab) {
                1 -> "No Starred PDFs Yet"
                2 -> "No PDFs Found On Device"
                else -> "No Recent Documents"
            },
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = when (selectedTab) {
                1 -> "Tap the three-dot menu on any PDF and choose Add to Starred for quick access."
                2 -> "Import a PDF from storage or create a blank PDF to get started."
                else -> "Tap the blue + button to import a PDF, scan pages, or start a blank document."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = onImportPdf,
                shape = RoundedCornerShape(10.dp)
            ) {
                Text("Import PDF")
            }
            Button(
                onClick = onCreateBlankPdf,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = PaperIndigo)
            ) {
                Text("Blank PDF")
            }
        }
    }
}

@Composable
private fun FabSheetActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon,
                contentDescription = title,
                tint = PaperIndigo,
                modifier = Modifier.size(21.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun MrPaperPilotDocumentRow(
    doc: LocalDocumentEntity,
    onOpen: () -> Unit,
    onToggleStar: () -> Unit,
    onRename: () -> Unit,
    onShare: () -> Unit,
    onCopy: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val dateStr = remember(doc.lastOpenedAt) {
        SimpleDateFormat("h:mm a • MMM d", Locale.US).format(Date(doc.lastOpenedAt)).lowercase(Locale.US)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(start = 16.dp, end = 6.dp, top = 11.dp, bottom = 11.dp)
            .testTag("doc_card_${doc.displayName}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        PdfThumbnailBox(
            filePath = doc.filePath,
            encrypted = doc.encrypted,
            width = 42.dp,
            height = 52.dp
        )

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                text = doc.displayName.removeSuffix(".pdf"),
                style = MaterialTheme.typography.titleSmall.copy(fontSize = 15.sp),
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.PhoneAndroid,
                    contentDescription = "Stored on device",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = "PDF • $dateStr • ${PdfEngineCore.formatBytes(doc.fileSizeBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (doc.starred) {
                    Icon(
                        Icons.Filled.Star,
                        contentDescription = "Starred",
                        tint = Color(0xFFF59E0B),
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }

        Box {
            IconButton(
                onClick = { menuExpanded = true },
                modifier = Modifier
                    .size(48.dp)
                    .testTag("doc_more_${doc.displayName}")
            ) {
                Icon(
                    Icons.Filled.MoreVert,
                    contentDescription = "Document actions",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                DropdownMenuItem(
                    text = { Text("Open") },
                    leadingIcon = { Icon(Icons.Filled.FileOpen, null) },
                    onClick = { menuExpanded = false; onOpen() }
                )
                DropdownMenuItem(
                    text = { Text("Rename") },
                    leadingIcon = { Icon(Icons.Filled.DriveFileRenameOutline, null) },
                    onClick = { menuExpanded = false; onRename() }
                )
                DropdownMenuItem(
                    text = { Text("Share") },
                    leadingIcon = { Icon(Icons.Filled.Share, null) },
                    onClick = { menuExpanded = false; onShare() }
                )
                DropdownMenuItem(
                    text = { Text(if (doc.starred) "Remove from Starred" else "Add to Starred") },
                    leadingIcon = { Icon(if (doc.starred) Icons.Filled.Star else Icons.Filled.StarBorder, null) },
                    onClick = { menuExpanded = false; onToggleStar() }
                )
                DropdownMenuItem(
                    text = { Text("Save a Copy") },
                    leadingIcon = { Icon(Icons.Filled.ContentCopy, null) },
                    onClick = { menuExpanded = false; onCopy() }
                )
                DropdownMenuItem(
                    text = { Text("Move to Folder") },
                    leadingIcon = { Icon(Icons.Filled.DriveFileMove, null) },
                    onClick = { menuExpanded = false; onMove() }
                )
                DropdownMenuItem(
                    text = { Text("Delete", color = StatusCrimson) },
                    leadingIcon = { Icon(Icons.Filled.DeleteOutline, null, tint = StatusCrimson) },
                    onClick = { menuExpanded = false; onDelete() }
                )
            }
        }
    }
}
