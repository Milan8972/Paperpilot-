package com.example.paperpilot.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.paperpilot.domain.model.PdfToolId
import com.example.paperpilot.domain.model.ToolCategory
import com.example.paperpilot.ui.components.LocalityBadgeChip
import com.example.paperpilot.ui.components.SectionHeaderRow
import com.example.paperpilot.ui.components.ToolIconBadge
import com.example.ui.theme.StatusAmber

@Composable
fun AllToolsScreen(
    isExpandedScreen: Boolean,
    isOnline: Boolean,
    onSelectTool: (PdfToolId) -> Unit
) {
    var selectedCategory by remember { mutableStateOf<ToolCategory?>(null) }
    var searchQuery by remember { mutableStateOf("") }

    val visibleTools = remember(selectedCategory, searchQuery) {
        val byCat = if (selectedCategory == null) PdfToolId.entries
        else PdfToolId.entries.filter { it.category == selectedCategory }
        val q = searchQuery.trim()
        if (q.isEmpty()) byCat else byCat.filter {
            it.title.contains(q, ignoreCase = true) || it.subtitle.contains(q, ignoreCase = true)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp).testTag("all_tools_screen")
    ) {
        Spacer(Modifier.height(14.dp))
        SectionHeaderRow(
            title = "All PaperPilot Tools",
            subtitle = "${PdfToolId.entries.size} independent free PDF tools — zero subscriptions, zero paywalls, zero locks"
        )

        Spacer(Modifier.height(10.dp))
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search ${PdfToolId.entries.size} free PDF tools…") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = "Search tools") },
            singleLine = true,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth().testTag("all_tools_search_input")
        )

        if (!isOnline) {
            Spacer(Modifier.height(8.dp))
            Surface(
                color = StatusAmber.copy(alpha = 0.14f),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, StatusAmber.copy(alpha = 0.4f))
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Filled.CloudOff, contentDescription = null, tint = StatusAmber, modifier = Modifier.size(16.dp))
                    Text(
                        "Offline Mode — All ${PdfToolId.entries.size - 1} local PDF tools & offline document analysis stay active; optional Online AI is paused.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                FilterChip(
                    selected = selectedCategory == null,
                    onClick = { selectedCategory = null },
                    label = { Text("All (${PdfToolId.entries.size})") }
                )
            }
            items(ToolCategory.entries) { cat ->
                FilterChip(
                    selected = selectedCategory == cat,
                    onClick = { selectedCategory = cat },
                    label = { Text(cat.title) }
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        LazyVerticalGrid(
            columns = GridCells.Fixed(if (isExpandedScreen) 3 else 2),
            contentPadding = PaddingValues(bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(visibleTools, key = { it.name }) { tool ->
                ToolGridCard(tool = tool, isOnline = isOnline, onSelectTool = onSelectTool)
            }
        }
    }
}

@Composable
private fun ToolGridCard(
    tool: PdfToolId,
    isOnline: Boolean,
    onSelectTool: (PdfToolId) -> Unit
) {
    val showOfflineFallback = tool == PdfToolId.AI_ASSISTANT && !isOnline

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onSelectTool(tool) }
            .testTag("tool_card_${tool.name.lowercase()}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                ToolIconBadge(tool)
                if (showOfflineFallback) {
                    Surface(color = StatusAmber.copy(alpha = 0.16f), shape = RoundedCornerShape(6.dp)) {
                        Text(
                            text = "Offline Fallback",
                            style = MaterialTheme.typography.labelSmall,
                            color = StatusAmber,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                } else {
                    LocalityBadgeChip(tool.locality)
                }
            }
            Text(
                text = tool.title,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = tool.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
