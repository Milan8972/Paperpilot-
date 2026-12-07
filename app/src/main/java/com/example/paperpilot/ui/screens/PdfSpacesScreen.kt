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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Workspaces
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import com.example.paperpilot.auth.PaperPilotUser
import com.example.paperpilot.data.local.LocalDocumentEntity
import com.example.paperpilot.engine.PdfEngineCore
import com.example.paperpilot.ui.components.PaperPilotAppTopBar
import com.example.ui.theme.PaperIndigo
import com.example.ui.theme.StatusEmerald

data class PdfSpaceCollection(
    val id: String,
    val name: String,
    val description: String,
    val documentPaths: List<String>,
    val createdAt: Long = System.currentTimeMillis()
)

/**
 * MODULE 5: PDF Spaces Screen (3rd bottom navigation tab).
 * Groups related PDFs into focused project/study spaces, opens documents directly,
 * and integrates with Student Experience and AI/Offline analysis.
 */
@Composable
fun PdfSpacesScreen(
    spaces: List<PdfSpaceCollection>,
    documents: List<LocalDocumentEntity>,
    user: PaperPilotUser?,
    generativeAiEnabled: Boolean,
    studentExperienceEnabled: Boolean,
    onOpenSearch: () -> Unit,
    onOpenProfile: () -> Unit,
    onCreateSpace: (name: String, description: String, docPaths: List<String>) -> Unit,
    onDeleteSpace: (spaceId: String) -> Unit,
    onAddDocumentToSpace: (spaceId: String, docPath: String) -> Unit,
    onRemoveDocumentFromSpace: (spaceId: String, docPath: String) -> Unit,
    onOpenDocument: (String) -> Unit,
    onAnalyzeDocument: (String) -> Unit,
    onLogoClick: () -> Unit = {}
) {
    var selectedSpaceId by remember { mutableStateOf<String?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var addDocTargetSpace by remember { mutableStateOf<PdfSpaceCollection?>(null) }
    val activeSpace = spaces.firstOrNull { it.id == selectedSpaceId }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("pdf_spaces_screen")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            PaperPilotAppTopBar(
                user = user,
                onOpenSearch = onOpenSearch,
                onOpenProfile = onOpenProfile,
                onLogoClick = onLogoClick
            )

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 92.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = if (activeSpace == null) "PDF Spaces" else activeSpace.name,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (activeSpace == null) {
                                "Organize related PDFs into dedicated project or study workspaces."
                            } else {
                                activeSpace.description.ifBlank { "${activeSpace.documentPaths.size} document(s) in this space" }
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (studentExperienceEnabled) {
                            Spacer(Modifier.height(4.dp))
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = PaperIndigo.copy(alpha = 0.09f),
                                border = BorderStroke(1.dp, PaperIndigo.copy(alpha = 0.25f))
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Filled.School, contentDescription = null, tint = PaperIndigo, modifier = Modifier.size(16.dp))
                                    Text(
                                        "Student Experience active — group course PDFs for study guides & summaries",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = PaperIndigo
                                    )
                                }
                            }
                        }
                    }
                }

                if (activeSpace != null) {
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { selectedSpaceId = null },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.testTag("spaces_back_to_list")
                            ) {
                                Text("All Spaces")
                            }
                            Button(
                                onClick = { addDocTargetSpace = activeSpace },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.testTag("space_add_doc_button")
                            ) {
                                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Add PDF")
                            }
                        }
                    }

                    val docsInSpace = activeSpace.documentPaths.mapNotNull { path ->
                        documents.firstOrNull { it.filePath == path }
                    }
                    if (docsInSpace.isEmpty()) {
                        item {
                            Card(
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(18.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text("No PDFs in '${activeSpace.name}' yet", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "Tap 'Add PDF' to attach local documents into this PDF Space.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    } else {
                        items(docsInSpace, key = { it.filePath }) { doc ->
                            Card(
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenDocument(doc.filePath) }
                                    .testTag("space_doc_${doc.displayName}")
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Icon(Icons.Filled.PictureAsPdf, contentDescription = null, tint = Color(0xFFD93831), modifier = Modifier.size(28.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(doc.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            "${doc.pageCount} pages • ${PdfEngineCore.formatBytes(doc.fileSizeBytes)}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(onClick = { onAnalyzeDocument(doc.filePath) }) {
                                        Icon(
                                            Icons.Filled.AutoAwesome,
                                            contentDescription = if (generativeAiEnabled) "Analyze with AI" else "Run Offline Analyzer",
                                            tint = if (generativeAiEnabled) PaperIndigo else StatusEmerald
                                        )
                                    }
                                    IconButton(onClick = { onRemoveDocumentFromSpace(activeSpace.id, doc.filePath) }) {
                                        Icon(Icons.Filled.DeleteOutline, contentDescription = "Remove from space")
                                    }
                                }
                            }
                        }
                    }
                } else {
                    if (spaces.isEmpty()) {
                        item {
                            Card(
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(20.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier.size(52.dp).clip(CircleShape).background(PaperIndigo.copy(alpha = 0.12f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Filled.Workspaces, contentDescription = null, tint = PaperIndigo, modifier = Modifier.size(28.dp))
                                    }
                                    Text("Create your first PDF Space", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Text(
                                        "Group lecture slides, contracts, or project specs together for faster access and study workflows.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Button(
                                        onClick = { showCreateDialog = true },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.testTag("empty_create_space_button")
                                    ) {
                                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("New PDF Space")
                                    }
                                }
                            }
                        }
                    } else {
                        items(spaces, key = { it.id }) { space ->
                            Card(
                                shape = RoundedCornerShape(16.dp),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { selectedSpaceId = space.id }
                                    .testTag("pdf_space_card_${space.id}")
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(PaperIndigo.copy(alpha = 0.12f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Filled.FolderSpecial, contentDescription = null, tint = PaperIndigo)
                                    }
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(space.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                        if (space.description.isNotBlank()) {
                                            Text(
                                                space.description,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Text(
                                            "${space.documentPaths.size} PDF(s)",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = PaperIndigo,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    IconButton(onClick = { onDeleteSpace(space.id) }) {
                                        Icon(Icons.Filled.DeleteOutline, contentDescription = "Delete space")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { showCreateDialog = true },
            shape = CircleShape,
            containerColor = PaperIndigo,
            contentColor = Color.White,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 20.dp, bottom = 20.dp)
                .testTag("create_pdf_space_fab")
        ) {
            Icon(Icons.Filled.Add, contentDescription = "Create PDF Space")
        }
    }

    if (showCreateDialog) {
        var name by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        val chosenPaths = remember { mutableStateListOf<String>() }

        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("New PDF Space", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Space name") },
                        placeholder = { Text("e.g., Biology Midterm, Q3 Contracts") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("new_space_name_input")
                    )
                    OutlinedTextField(
                        value = desc,
                        onValueChange = { desc = it },
                        label = { Text("Description (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (documents.isNotEmpty()) {
                        HorizontalDivider()
                        Text("Include PDFs (${chosenPaths.size} selected)", style = MaterialTheme.typography.labelLarge)
                        documents.take(6).forEach { doc ->
                            val isChecked = doc.filePath in chosenPaths
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (isChecked) chosenPaths.remove(doc.filePath) else chosenPaths.add(doc.filePath)
                                    }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    if (isChecked) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
                                    contentDescription = null,
                                    tint = if (isChecked) PaperIndigo else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(doc.displayName, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = name.isNotBlank(),
                    onClick = {
                        onCreateSpace(name.trim(), desc.trim(), chosenPaths.toList())
                        showCreateDialog = false
                    },
                    modifier = Modifier.testTag("confirm_create_space_button")
                ) {
                    Text("Create Space")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("Cancel") }
            }
        )
    }

    addDocTargetSpace?.let { targetSpace ->
        val available = documents.filter { it.filePath !in targetSpace.documentPaths }
        AlertDialog(
            onDismissRequest = { addDocTargetSpace = null },
            title = { Text("Add PDF to ${targetSpace.name}") },
            text = {
                if (available.isEmpty()) {
                    Text("All local workspace PDFs are already included in this space.", style = MaterialTheme.typography.bodySmall)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        available.take(10).forEach { doc ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onAddDocumentToSpace(targetSpace.id, doc.filePath)
                                        addDocTargetSpace = null
                                    }
                                    .padding(vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Filled.PictureAsPdf, contentDescription = null, tint = Color(0xFFD93831), modifier = Modifier.size(20.dp))
                                Text(doc.displayName, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { addDocTargetSpace = null }) { Text("Close") }
            }
        )
    }
}
