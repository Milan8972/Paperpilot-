package com.example.paperpilot.ui.screens

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.paperpilot.access.ToolAccessState
import com.example.paperpilot.ads.PaperPilotAdManager
import com.example.paperpilot.ads.PaperPilotNativeAdCard
import com.example.paperpilot.auth.PaperPilotUser
import com.example.paperpilot.domain.model.ExecutionLocality
import com.example.paperpilot.domain.model.PdfToolId
import com.example.paperpilot.domain.model.ToolCategory
import com.example.paperpilot.ui.components.PaperPilotAppTopBar
import com.example.paperpilot.ui.components.ToolIconBadge
import com.example.ui.theme.PaperIndigo
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusEmerald

/**
 * Mr PaperPilot Tools Screen (100% Free — zero crowns, zero subscriptions, zero paywalls):
 * - Minimal top bar (official red M logo, Search, Profile) + bold "Tools" heading
 * - Clean underlined "Search tools" bar with voice mic
 * - Scrollable category tabs with underline indicator
 * - Crisp 3-column (portrait) / 4-column (expanded) bordered cards with pastel square icons
 * - Optional Google AdMob Native Ad card at the end of the tool grid
 */
@Composable
fun AllToolsScreen(
    isExpandedScreen: Boolean,
    isOnline: Boolean,
    user: PaperPilotUser? = null,
    accessState: ToolAccessState = ToolAccessState(),
    onOpenSearch: () -> Unit = {},
    onOpenProfile: () -> Unit = {},
    onOpenAuth: () -> Unit = {},
    onLogoClick: () -> Unit = {},
    onSelectTool: (PdfToolId) -> Unit
) {
    var selectedCategory by remember { mutableStateOf<ToolCategory?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    val nativeAd by PaperPilotAdManager.nativeAd.collectAsStateWithLifecycle()

    val voiceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let {
                searchQuery = it
            }
        }
    }

    val visibleTools = remember(selectedCategory, searchQuery) {
        val byCat = if (selectedCategory == null) PdfToolId.entries
        else PdfToolId.entries.filter { it.category == selectedCategory }
        val q = searchQuery.trim()
        if (q.isEmpty()) byCat else byCat.filter {
            it.title.contains(q, ignoreCase = true) ||
                it.subtitle.contains(q, ignoreCase = true) ||
                it.category.title.contains(q, ignoreCase = true)
        }
    }

    val columnCount = if (isExpandedScreen) 4 else 3

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("all_tools_screen")
    ) {
        PaperPilotAppTopBar(
            user = user,
            onOpenSearch = onOpenSearch,
            onOpenProfile = onOpenProfile,
            onLogoClick = onLogoClick
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Tools",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold
            )
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = if (accessState.isAuthenticated) StatusEmerald.copy(alpha = 0.12f) else PaperIndigo.copy(alpha = 0.12f),
                modifier = Modifier
                    .clickable(enabled = !accessState.isAuthenticated, onClick = onOpenAuth)
                    .testTag("tools_access_status_pill")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (!accessState.isAuthenticated) {
                        Icon(
                            Icons.Filled.Lock,
                            contentDescription = "Login to unlock all tools",
                            tint = PaperIndigo,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                    Text(
                        text = if (accessState.isAuthenticated) {
                            "All ${accessState.totalToolCount} Free"
                        } else {
                            "${accessState.unlockedCount}/${accessState.totalToolCount} Guest • Login Free"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (accessState.isAuthenticated) StatusEmerald else PaperIndigo
                    )
                }
            }
        }

        // Clean underlined "Search tools" bar with mic icon
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Filled.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            TextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search tools") },
                singleLine = true,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent
                ),
                modifier = Modifier.weight(1f).testTag("all_tools_search_input")
            )
            if (searchQuery.isNotBlank()) {
                IconButton(onClick = { searchQuery = "" }) {
                    Icon(Icons.Filled.Close, contentDescription = "Clear search")
                }
            } else {
                IconButton(onClick = {
                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    }
                    runCatching { voiceLauncher.launch(intent) }
                }) {
                    Icon(Icons.Filled.Mic, contentDescription = "Voice search tools", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 18.dp),
            color = MaterialTheme.colorScheme.outline
        )

        if (!isOnline) {
            Spacer(Modifier.height(8.dp))
            Surface(
                color = StatusAmber.copy(alpha = 0.12f),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, StatusAmber.copy(alpha = 0.35f)),
                modifier = Modifier.padding(horizontal = 18.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Filled.CloudOff, contentDescription = null, tint = StatusAmber, modifier = Modifier.size(16.dp))
                    Text(
                        "Offline — 19 local PDF tools active; Online AI uses offline analysis.",
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // Scrollable underline category tabs
        LazyRow(
            contentPadding = PaddingValues(horizontal = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            item {
                ToolsCategoryTab(
                    label = "All",
                    selected = selectedCategory == null,
                    onClick = { selectedCategory = null }
                )
            }
            items(ToolCategory.entries, key = { it.name }) { cat ->
                val displayLabel = when (cat) {
                    ToolCategory.VIEW_EDIT -> "Read & Edit"
                    ToolCategory.ORGANIZE -> "Organize"
                    ToolCategory.CONVERT_SCAN -> "Convert & Scan"
                    ToolCategory.FORMS_SECURITY -> "Sign & Protect"
                    ToolCategory.AI_FILES_BATCH -> "AI & Batch"
                }
                ToolsCategoryTab(
                    label = displayLabel,
                    selected = selectedCategory == cat,
                    onClick = { selectedCategory = cat }
                )
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // Clean 3-column (portrait) / 4-column (expanded) grid of all 20 free PDF tools
        LazyVerticalGrid(
            columns = GridCells.Fixed(columnCount),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(visibleTools, key = { it.name }) { tool ->
                val isLocked = tool !in accessState.availableToolIds
                MinimalToolCard(
                    tool = tool,
                    isOnline = isOnline,
                    isLocked = isLocked,
                    onSelectTool = onSelectTool
                )
            }

            if (nativeAd != null) {
                item(span = { GridItemSpan(columnCount) }) {
                    PaperPilotNativeAdCard(
                        nativeAd = nativeAd,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ToolsCategoryTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(top = 8.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .width(34.dp)
                .height(2.5.dp)
                .background(if (selected) MaterialTheme.colorScheme.onBackground else Color.Transparent)
        )
    }
}

@Composable
private fun MinimalToolCard(
    tool: PdfToolId,
    isOnline: Boolean,
    isLocked: Boolean,
    onSelectTool: (PdfToolId) -> Unit
) {
    val isAi = tool.locality == ExecutionLocality.ONLINE_OPTIONAL
    val badgeColor = when {
        isLocked -> MaterialTheme.colorScheme.onSurfaceVariant
        isAi && !isOnline -> StatusAmber
        isAi -> PaperIndigo
        else -> StatusEmerald
    }
    val badgeText = when {
        isLocked -> "Login"
        isAi && !isOnline -> "Offline"
        isAi -> "AI"
        else -> "Free"
    }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onSelectTool(tool) }
            .testTag("tool_card_${tool.name.lowercase()}")
    ) {
        Column(
            modifier = Modifier.padding(11.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                ToolIconBadge(tool)
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = badgeColor.copy(alpha = 0.11f),
                    modifier = if (isLocked) Modifier.testTag("tool_lock_${tool.name.lowercase()}") else Modifier
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        if (isLocked) {
                            Icon(
                                Icons.Filled.Lock,
                                contentDescription = "Login to unlock ${tool.title}",
                                tint = badgeColor,
                                modifier = Modifier.size(10.dp)
                            )
                        }
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                            fontWeight = FontWeight.SemiBold,
                            color = badgeColor
                        )
                    }
                }
            }
            Text(
                text = tool.title,
                style = MaterialTheme.typography.titleSmall.copy(fontSize = 12.5.sp, lineHeight = 16.sp),
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = tool.subtitle,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 10.5.sp, lineHeight = 14.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
