package com.example.paperpilot.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Analytics
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Summarize
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.paperpilot.data.local.LocalDocumentEntity
import com.example.paperpilot.domain.model.AiWorkspaceAction
import com.example.paperpilot.engine.PdfEngineCore
import com.example.paperpilot.ui.components.ExplicitConsentDialog
import com.example.paperpilot.ui.viewmodel.AiUiState
import com.example.paperpilot.ui.viewmodel.WorkspaceUiState
import com.example.ui.theme.PaperAccent
import com.example.ui.theme.PaperIndigo
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusCrimson
import com.example.ui.theme.StatusEmerald

/**
 * Tool 17: AI Chat & Local Document Analyzer — Matches the supplied PaperPilot Mobile AI Chat Reference:
 * Active PDF header card, lavender user prompt bubble, white AI response card with purple sparkle badge
 * & clickable [Page X] citation pills that jump into the PDF Reader, 3-up Summary/Translate/Explain tiles,
 * full-width Generate Notes tile, bottom rounded prompt bar, plus 100% Offline Local Analyzer tab.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiWorkspaceScreen(
    documents: List<LocalDocumentEntity>,
    workspace: WorkspaceUiState,
    aiState: AiUiState,
    isOnline: Boolean,
    generativeAiEnabled: Boolean = true,
    studentExperienceEnabled: Boolean = false,
    onBack: () -> Unit,
    onOpenPreferences: () -> Unit = {},
    onGrantConsent: (String) -> Unit,
    onRunOfflineAnalysis: (String, String) -> Unit,
    onRunAiAction: (String, AiWorkspaceAction, String, String) -> Unit,
    onSaveOutputAsPdf: (String, String) -> Unit,
    onOpenPageCitation: (String, Int) -> Unit = { _, _ -> }
) {
    var selectedDoc by remember(documents, workspace.activeDocPath) {
        mutableStateOf(documents.firstOrNull { it.filePath == workspace.activeDocPath } ?: documents.firstOrNull())
    }
    var aiModeTab by remember(isOnline, generativeAiEnabled) {
        mutableIntStateOf(if (isOnline && generativeAiEnabled) 0 else 1)
    } // 0: Online AI Chat, 1: Offline Local Analyzer
    var selectedAction by remember { mutableStateOf(AiWorkspaceAction.CHAT) }
    var lastSubmittedPrompt by remember { mutableStateOf("Summarize the key findings of this document.") }
    var userQuestion by remember { mutableStateOf("") }
    var targetLanguage by remember { mutableStateOf("Spanish") }
    var pendingActionAfterConsent by remember { mutableStateOf<AiWorkspaceAction?>(null) }
    var pendingPromptAfterConsent by remember { mutableStateOf("") }
    var showConsentDialog by remember { mutableStateOf(false) }

    val consentGranted = selectedDoc?.filePath?.let { it in workspace.aiConsentApprovedPaths } ?: false
    val languages = listOf("Spanish", "French", "German", "Japanese", "Arabic", "Portuguese", "Hindi")

    fun triggerOnlineAction(action: AiWorkspaceAction, promptText: String) {
        if (!generativeAiEnabled) return
        val doc = selectedDoc ?: return
        selectedAction = action
        lastSubmittedPrompt = promptText.ifBlank { "${action.label}: ${doc.displayName}" }
        if (doc.filePath !in workspace.aiConsentApprovedPaths) {
            pendingActionAfterConsent = action
            pendingPromptAfterConsent = promptText
            showConsentDialog = true
        } else {
            onRunAiAction(doc.filePath, action, promptText, targetLanguage)
        }
    }

    if (showConsentDialog && selectedDoc != null) {
        ExplicitConsentDialog(
            title = stringResource(R.string.consent_ai_title),
            body = stringResource(R.string.consent_ai_body),
            confirmLabel = "Approve & Analyze",
            onConfirm = {
                val path = selectedDoc!!.filePath
                onGrantConsent(path)
                showConsentDialog = false
                pendingActionAfterConsent?.let { act ->
                    val promptToRun = pendingPromptAfterConsent
                    pendingActionAfterConsent = null
                    pendingPromptAfterConsent = ""
                    onRunAiAction(path, act, promptToRun, targetLanguage)
                }
            },
            onDismiss = {
                showConsentDialog = false
                pendingActionAfterConsent = null
                pendingPromptAfterConsent = ""
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("ai_workspace_screen")
    ) {
        // Header matching Reference Mobile AI Chat
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("ai_back_button")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = PaperIndigo)
            Text("AI Chat", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Surface(
                color = if (aiModeTab == 1) StatusEmerald.copy(alpha = 0.14f) else PaperIndigo.copy(alpha = 0.12f),
                shape = RoundedCornerShape(16.dp)
            ) {
                Text(
                    text = if (aiModeTab == 1) "Offline Engine" else if (isOnline) "Gemini AI" else "Offline",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (aiModeTab == 1) StatusEmerald else PaperIndigo,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
        }
        HorizontalDivider()

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Mode Switch: Online Gemini vs 100% Offline Local Analyzer
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = aiModeTab == 0 && generativeAiEnabled,
                        enabled = generativeAiEnabled,
                        onClick = { if (generativeAiEnabled) aiModeTab = 0 },
                        label = {
                            Text(
                                when {
                                    !generativeAiEnabled -> "Online AI (Disabled)"
                                    isOnline -> "Online AI Chat"
                                    else -> "Online AI (Offline)"
                                }
                            )
                        },
                        leadingIcon = { Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("tab_online_ai")
                    )
                    FilterChip(
                        selected = aiModeTab == 1 || !generativeAiEnabled,
                        onClick = { aiModeTab = 1 },
                        label = { Text("Offline Analyzer") },
                        leadingIcon = { Icon(Icons.Filled.Analytics, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("tab_offline_ai")
                    )
                }
            }

            if (!generativeAiEnabled) {
                item {
                    Surface(
                        color = StatusAmber.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, StatusAmber.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth().testTag("ai_disabled_notice")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Filled.Security, contentDescription = null, tint = StatusAmber)
                                Text(
                                    "Generative AI is disabled in Preferences",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                "No document content is sent to cloud AI services while disabled. You can continue using the 100% on-device Offline Analyzer below or re-enable Generative AI in Preferences.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedButton(
                                onClick = onOpenPreferences,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.testTag("ai_open_preferences_button")
                            ) {
                                Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Open Preferences")
                            }
                        }
                    }
                }
            }

            if (studentExperienceEnabled) {
                item {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = PaperIndigo.copy(alpha = 0.08f)),
                        border = BorderStroke(1.dp, PaperIndigo.copy(alpha = 0.30f)),
                        modifier = Modifier.fillMaxWidth().testTag("student_experience_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Filled.School, contentDescription = null, tint = PaperIndigo, modifier = Modifier.size(20.dp))
                                Text(
                                    "Student Experience Active",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = PaperIndigo
                                )
                            }
                            Text(
                                "Generate structured study guides, key topics, concise summaries, and exam flashcards from the active PDF.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FilterChip(
                                    selected = false,
                                    enabled = selectedDoc != null,
                                    onClick = {
                                        if (generativeAiEnabled && isOnline && aiModeTab == 0) {
                                            triggerOnlineAction(AiWorkspaceAction.NOTES, "Create a structured student study guide with key definitions, main themes, and review questions.")
                                        } else {
                                            selectedDoc?.let { onRunOfflineAnalysis(it.filePath, "key concepts definitions summary") }
                                        }
                                    },
                                    label = { Text("Study Guide") },
                                    modifier = Modifier.testTag("student_study_guide_chip")
                                )
                                FilterChip(
                                    selected = false,
                                    enabled = selectedDoc != null,
                                    onClick = {
                                        if (generativeAiEnabled && isOnline && aiModeTab == 0) {
                                            triggerOnlineAction(AiWorkspaceAction.EXTRACT_POINTS, "Extract the top key topics and learning objectives from this PDF.")
                                        } else {
                                            selectedDoc?.let { onRunOfflineAnalysis(it.filePath, "main topics key points") }
                                        }
                                    },
                                    label = { Text("Key Topics") },
                                    modifier = Modifier.testTag("student_key_topics_chip")
                                )
                                FilterChip(
                                    selected = false,
                                    enabled = selectedDoc != null,
                                    onClick = {
                                        if (generativeAiEnabled && isOnline && aiModeTab == 0) {
                                            triggerOnlineAction(AiWorkspaceAction.FLASHCARDS, "Generate study flashcards (Q&A) for exam review.")
                                        } else {
                                            selectedDoc?.let { onRunOfflineAnalysis(it.filePath, "important facts formulas terms") }
                                        }
                                    },
                                    label = { Text("Flashcards") },
                                    modifier = Modifier.testTag("student_flashcards_chip")
                                )
                            }
                        }
                    }
                }
            }

            // Active PDF Card (matching Reference Mobile AI Chat PDF header card)
            item {
                if (selectedDoc != null) {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(StatusCrimson.copy(alpha = 0.12f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Filled.PictureAsPdf, contentDescription = null, tint = StatusCrimson, modifier = Modifier.size(22.dp))
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(selectedDoc!!.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${selectedDoc!!.pageCount} pages · ${PdfEngineCore.formatBytes(selectedDoc!!.fileSizeBytes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                if (documents.size > 1) {
                    Spacer(Modifier.height(6.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(documents, key = { it.filePath }) { doc ->
                            FilterChip(
                                selected = selectedDoc?.filePath == doc.filePath,
                                onClick = { selectedDoc = doc },
                                label = { Text(doc.displayName, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            )
                        }
                    }
                }
            }

            if (aiModeTab == 1 || !generativeAiEnabled) {
                // 100% OFFLINE LOCAL DOCUMENT ANALYZER
                item {
                    Surface(
                        color = StatusEmerald.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, StatusEmerald.copy(alpha = 0.35f))
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = StatusEmerald)
                            Text(
                                "100% Offline Local Analysis — Summarization, key findings, keywords & page references run on device with zero uploads.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }

                item {
                    Button(
                        onClick = { selectedDoc?.let { onRunOfflineAnalysis(it.filePath, userQuestion) } },
                        enabled = selectedDoc != null,
                        modifier = Modifier.fillMaxWidth().testTag("run_offline_analysis_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Filled.Analytics, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Analyze Document Offline")
                    }
                }

                workspace.localAnalysis?.let { report ->
                    item {
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, PaperIndigo.copy(alpha = 0.35f)),
                            modifier = Modifier.fillMaxWidth().testTag("offline_analysis_result_card")
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    "Offline Findings · ${report.pageCount}p · ${report.wordCount} words (~${report.estimatedReadMinutes} min)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = PaperIndigo
                                )
                                if (!report.queryAnswer.isNullOrBlank()) {
                                    Text("Direct Answer", style = MaterialTheme.typography.labelLarge)
                                    Text(report.queryAnswer, style = MaterialTheme.typography.bodySmall)
                                }
                                Text("Key Findings", style = MaterialTheme.typography.labelLarge)
                                report.extractiveSummary.forEach { s ->
                                    Text("• $s", style = MaterialTheme.typography.bodySmall)
                                }
                                if (report.keyPoints.isNotEmpty()) {
                                    Text("Highlights", style = MaterialTheme.typography.labelLarge)
                                    report.keyPoints.forEach { kp -> Text("• $kp", style = MaterialTheme.typography.bodySmall) }
                                }
                                // Clickable page jump chips
                                val detectedPages = remember(report) {
                                    extractPageNumbers(
                                        (report.queryAnswer.orEmpty() + " " + report.extractiveSummary.joinToString(" "))
                                    ).ifEmpty { (1..minOf(report.pageCount, 3)).toList() }
                                }
                                PageCitationPillRow(
                                    pages = detectedPages,
                                    onJumpToPage = { pageNum ->
                                        selectedDoc?.let { onOpenPageCitation(it.filePath, (pageNum - 1).coerceAtLeast(0)) }
                                    }
                                )
                                OutlinedButton(
                                    onClick = {
                                        val exportBody = buildString {
                                            appendLine("OFFLINE LOCAL ANALYSIS REPORT")
                                            appendLine("Document: ${report.documentName}")
                                            appendLine("Summary:")
                                            report.extractiveSummary.forEach { appendLine("- $it") }
                                        }
                                        onSaveOutputAsPdf("${report.documentName.removeSuffix(".pdf")}_Local_Analysis", exportBody)
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Export Analysis as PDF") }
                            }
                        }
                    }
                }
            } else {
                // ONLINE GEMINI AI CHAT (Reference Layout)
                if (!isOnline) {
                    item {
                        Surface(
                            color = StatusAmber.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, StatusAmber.copy(alpha = 0.4f))
                        ) {
                            Row(modifier = Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Filled.CloudOff, contentDescription = null, tint = StatusAmber)
                                Text("Offline Mode — Switch to 'Offline Analyzer' above for instant local document analysis.", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                } else {
                    item {
                        Surface(
                            color = if (consentGranted) StatusEmerald.copy(alpha = 0.10f) else PaperIndigo.copy(alpha = 0.08f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Row(modifier = Modifier.fillMaxWidth().padding(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(if (consentGranted) Icons.Filled.CheckCircle else Icons.Filled.Security, contentDescription = null, tint = if (consentGranted) StatusEmerald else PaperIndigo, modifier = Modifier.size(18.dp))
                                Text(
                                    if (consentGranted) "Consent granted · Excerpts sent only when you ask." else "Document remains local until you approve sending excerpts.",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                }

                // Lavender User Bubble (matches Reference Mobile AI Chat)
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            modifier = Modifier.size(32.dp).clip(CircleShape).background(PaperAccent),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Person, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                        Surface(
                            color = Color(0xFFEDE9FE),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = lastSubmittedPrompt,
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color(0xFF17113F),
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }

                // White AI Response Bubble with Purple Sparkle Badge & Clickable Page Citation Pills
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            modifier = Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(PaperIndigo),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                        Card(
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.weight(1f)
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                when (aiState) {
                                    AiUiState.Idle -> {
                                        Text("Ready to Analyze", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                        Text(
                                            "Tap Summary, Translate, Explain, or Generate Notes below—or type any question about '${selectedDoc?.displayName ?: "your PDF"}'. Responses include clickable [Page X] references.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    AiUiState.Loading -> {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                            Text("Reading document pages & asking Gemini…", style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                    is AiUiState.Streaming -> {
                                        Text("Key Findings (Streaming…)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = PaperIndigo)
                                        Text(aiState.text, style = MaterialTheme.typography.bodySmall)
                                    }
                                    is AiUiState.Success -> {
                                        Text("${selectedAction.label} Result", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                        Text(aiState.text, style = MaterialTheme.typography.bodySmall)
                                        val pages = remember(aiState.text) { extractPageNumbers(aiState.text) }
                                        if (pages.isNotEmpty()) {
                                            PageCitationPillRow(
                                                pages = pages,
                                                onJumpToPage = { pageNum ->
                                                    selectedDoc?.let { onOpenPageCitation(it.filePath, (pageNum - 1).coerceAtLeast(0)) }
                                                }
                                            )
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                val title = "${selectedDoc?.displayName?.removeSuffix(".pdf") ?: "PaperPilot"}_${selectedAction.name}"
                                                onSaveOutputAsPdf(title, aiState.text)
                                            },
                                            modifier = Modifier.fillMaxWidth().testTag("save_ai_as_pdf_button")
                                        ) {
                                            Text("Export Response to PDF")
                                        }
                                    }
                                    is AiUiState.Error -> {
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                                            Text(aiState.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 3-Up Quick Action Cards: Summary | Translate | Explain + Full-Width Generate Notes (matches Reference!)
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AiShortcutCard(
                                label = "Summary",
                                icon = Icons.Filled.Summarize,
                                enabled = isOnline && selectedDoc != null,
                                modifier = Modifier.weight(1f),
                                onClick = { triggerOnlineAction(AiWorkspaceAction.SUMMARY, "Summarize the key findings of this document.") }
                            )
                            AiShortcutCard(
                                label = "Translate",
                                icon = Icons.Filled.Translate,
                                enabled = isOnline && selectedDoc != null,
                                modifier = Modifier.weight(1f),
                                onClick = { triggerOnlineAction(AiWorkspaceAction.TRANSLATE, "Translate this document into $targetLanguage.") }
                            )
                            AiShortcutCard(
                                label = "Explain",
                                icon = Icons.Filled.Lightbulb,
                                enabled = isOnline && selectedDoc != null,
                                modifier = Modifier.weight(1f),
                                onClick = { triggerOnlineAction(AiWorkspaceAction.EXPLAIN, "Explain the main concepts in plain language.") }
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = isOnline && selectedDoc != null) {
                                    triggerOnlineAction(AiWorkspaceAction.NOTES, "Generate structured study and meeting notes.")
                                }
                                .testTag("ai_generate_notes_tile")
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Filled.Description, contentDescription = null, tint = PaperIndigo, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Generate Notes", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = PaperIndigo)
                            }
                        }
                        // Additional tools + translation language picker
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(listOf(AiWorkspaceAction.EXTRACT_POINTS, AiWorkspaceAction.FLASHCARDS, AiWorkspaceAction.QUIZ, AiWorkspaceAction.MIND_MAP, AiWorkspaceAction.PRESENTATION)) { extra ->
                                FilterChip(
                                    selected = selectedAction == extra,
                                    onClick = { if (isOnline) triggerOnlineAction(extra, extra.description) },
                                    label = { Text(extra.label) }
                                )
                            }
                        }
                        if (selectedAction == AiWorkspaceAction.TRANSLATE) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(languages) { lang ->
                                    FilterChip(selected = targetLanguage == lang, onClick = { targetLanguage = lang }, label = { Text(lang) })
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom Rounded Chat Prompt Input Bar matching Reference Mobile AI Chat
        HorizontalDivider()
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = userQuestion,
                onValueChange = { userQuestion = it },
                placeholder = { Text(if (aiModeTab == 1) "Ask offline keyword question…" else "Ask a question…") },
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
                ),
                modifier = Modifier.weight(1f).testTag("ai_prompt_input")
            )
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(if (selectedDoc != null && (aiModeTab == 1 || !generativeAiEnabled || isOnline)) PaperIndigo else Color.Gray)
                    .clickable(enabled = selectedDoc != null && (aiModeTab == 1 || !generativeAiEnabled || isOnline)) {
                        val prompt = userQuestion.trim()
                        if (aiModeTab == 1 || !generativeAiEnabled) {
                            selectedDoc?.let { onRunOfflineAnalysis(it.filePath, prompt) }
                        } else {
                            triggerOnlineAction(AiWorkspaceAction.CHAT, prompt.ifBlank { "Summarize the key findings of this document." })
                        }
                        userQuestion = ""
                    }
                    .testTag("run_ai_action_button"),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Send prompt", tint = Color.White)
            }
        }
    }
}

@Composable
private fun AiShortcutCard(
    label: String,
    icon: ImageVector,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.clickable(enabled = enabled, onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(icon, contentDescription = label, tint = if (enabled) PaperIndigo else Color.Gray, modifier = Modifier.size(20.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PageCitationPillRow(
    pages: List<Int>,
    onJumpToPage: (Int) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Page References:", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            pages.take(6).forEach { pg ->
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color(0xFFEDE9FE),
                    border = BorderStroke(1.dp, PaperAccent.copy(alpha = 0.45f)),
                    modifier = Modifier.clickable { onJumpToPage(pg) }.testTag("citation_page_$pg")
                ) {
                    Text(
                        text = "Page $pg",
                        style = MaterialTheme.typography.labelMedium,
                        color = PaperIndigo,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }
}

private fun extractPageNumbers(text: String): List<Int> {
    val regex = Regex("""\[?Page\s+(\d+)\]?""", RegexOption.IGNORE_CASE)
    return regex.findAll(text)
        .mapNotNull { it.groupValues.getOrNull(1)?.toIntOrNull() }
        .filter { it >= 1 }
        .distinct()
        .sorted()
        .toList()
}
