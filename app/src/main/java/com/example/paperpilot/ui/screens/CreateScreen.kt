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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.IosShare
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.Style
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.paperpilot.auth.PaperPilotUser
import com.example.paperpilot.domain.model.PdfToolId
import com.example.paperpilot.ui.components.PaperPilotAppTopBar
import com.example.ui.theme.PaperIndigo
import com.example.ui.theme.PastelAmberBg
import com.example.ui.theme.PastelBlueBg
import com.example.ui.theme.PastelIndigoBg
import com.example.ui.theme.PastelMintBg
import com.example.ui.theme.PastelPurpleBg
import com.example.ui.theme.PastelRoseBg
import com.example.ui.theme.PastelSkyBg
import com.example.ui.theme.PastelTealBg

data class StudioTemplatePreset(
    val id: String,
    val title: String,
    val category: String,
    val subtitle: String,
    val defaultHeading: String,
    val defaultSubheading: String,
    val defaultBody: String,
    val accentHex: Long,
    val surfaceTintHex: Long
)

object CreateTemplateCatalog {
    val categories = listOf(
        "Resume",
        "Instagram post",
        "Card",
        "Poster",
        "Invoice",
        "Invitation",
        "Brochure",
        "Letter",
        "Certificate"
    )

    val presets = listOf(
        StudioTemplatePreset(
            id = "resume_executive",
            title = "Executive Minimal Resume",
            category = "Resume",
            subtitle = "Clean ATS-ready layout with bold header",
            defaultHeading = "ALEX MORGAN",
            defaultSubheading = "Senior Product Engineer • San Francisco, CA • alex@paperpilot.dev",
            defaultBody = "SUMMARY\nProduct-focused software engineer with 8+ years building high-reliability mobile and document platforms.\n\nEXPERIENCE\n• Lead Android Engineer — PaperPilot Suite (2022–Present)\n  Architected native PDF editing, OCR scanning, and offline workflows.\n• Mobile Systems Developer — Horizon Labs (2019–2022)\n  Delivered zero-crash camera pipelines and automated release CI/CD.\n\nSKILLS\nKotlin • Jetpack Compose • PDF Architecture • Security • Design Systems",
            accentHex = 0xFF1D4ED8,
            surfaceTintHex = 0xFFF8FAFC
        ),
        StudioTemplatePreset(
            id = "resume_modern",
            title = "Creative Split Resume",
            category = "Resume",
            subtitle = "Crisp portfolio CV for designers & builders",
            defaultHeading = "PRIYA SHARMA",
            defaultSubheading = "UI/UX & Brand Designer • Portfolio: priya.design",
            defaultBody = "PROFILE\nHuman-centered product designer specializing in clean typography, editorial grids, and accessible mobile apps.\n\nSELECTED WORK\n• Document Productivity Suite Redesign — Increased task speed by 42%\n• Design System Architecture — 60+ accessible Material 3 components\n\nEDUCATION\nB.Des Interaction Design • First Class Honours",
            accentHex = 0xFF0F766E,
            surfaceTintHex = 0xFFF0FDFA
        ),
        StudioTemplatePreset(
            id = "insta_launch",
            title = "Product Launch Post",
            category = "Instagram post",
            subtitle = "Square editorial announcement card",
            defaultHeading = "INTRODUCING NEW WORKFLOW",
            defaultSubheading = "Faster. Cleaner. Built for creators.",
            defaultBody = "Everything you need to edit, organize, scan, and export documents directly from your phone.\n\nAvailable today — start creating in seconds.",
            accentHex = 0xFF7C3AED,
            surfaceTintHex = 0xFFF5F3FF
        ),
        StudioTemplatePreset(
            id = "insta_quote",
            title = "Minimal Quote Square",
            category = "Instagram post",
            subtitle = "High-contrast typography card",
            defaultHeading = "SIMPLICITY IS CLARITY.",
            defaultSubheading = "Daily Design Notes • Issue 14",
            defaultBody = "Great tools get out of your way so your ideas can take center stage.\n\n#Design #Productivity #PaperPilot",
            accentHex = 0xFFE11D48,
            surfaceTintHex = 0xFFFFF1F2
        ),
        StudioTemplatePreset(
            id = "card_greeting",
            title = "Festive Greeting Card",
            category = "Card",
            subtitle = "Shareable WhatsApp & print greeting",
            defaultHeading = "WARMEST WISHES",
            defaultSubheading = "Wishing you joy, health & bright moments ahead",
            defaultBody = "May this special day bring happiness, peace, and memorable celebrations with everyone you love.\n\nWith warmest regards,\nYour Friends & Family",
            accentHex = 0xFFD97706,
            surfaceTintHex = 0xFFFFFBEB
        ),
        StudioTemplatePreset(
            id = "card_business",
            title = "Modern Business Card",
            category = "Card",
            subtitle = "Minimal contact card ready for PDF/PNG",
            defaultHeading = "MILAN PATEL",
            defaultSubheading = "Founder & Principal Architect • PaperPilot",
            defaultBody = "Email: hello@paperpilot.app\nWeb: paperpilot.app\nLocation: Global Remote\n\nPDF Workflows • Mobile Engineering • Document Automation",
            accentHex = 0xFF111827,
            surfaceTintHex = 0xFFF9FAFB
        ),
        StudioTemplatePreset(
            id = "poster_event",
            title = "Workshop Event Poster",
            category = "Poster",
            subtitle = "Bold headline flyer for seminars & meetups",
            defaultHeading = "ANNUAL DESIGN & TECH SUMMIT",
            defaultSubheading = "Saturday, November 14 • 10:00 AM • City Innovation Hall",
            defaultBody = "KEYNOTE SESSIONS\n• Building Local-First Mobile Apps\n• Practical Document Automation & AI\n• Live Hands-On Design Critiques\n\nRSVP & Details: events.paperpilot.app",
            accentHex = 0xFF2563EB,
            surfaceTintHex = 0xFFEFF6FF
        ),
        StudioTemplatePreset(
            id = "poster_flyer",
            title = "Promo Business Flyer",
            category = "Poster",
            subtitle = "Clean promotional one-pager",
            defaultHeading = "SPRING STUDIO OPEN HOUSE",
            defaultSubheading = "Free consultations, live demos & portfolio reviews",
            defaultBody = "Join our creative studio this weekend for live workshops, complimentary print guides, and networking with local creators.\n\n120 Market Street • Open 9 AM – 6 PM",
            accentHex = 0xFF059669,
            surfaceTintHex = 0xFFECFDF5
        ),
        StudioTemplatePreset(
            id = "invoice_pro",
            title = "Professional Invoice",
            category = "Invoice",
            subtitle = "Itemized billing PDF with totals",
            defaultHeading = "INVOICE #PP-2026-042",
            defaultSubheading = "Date: Dec 06, 2026 • Due: Dec 20, 2026",
            defaultBody = "BILL TO\nNorthstar Studio LLC\n450 Harbor Drive, Seattle, WA\n\nLINE ITEMS\n1. Mobile UI Architecture & Prototyping ........... $1,800.00\n2. PDF Engine Integration & Testing ............... $1,400.00\n3. Release Automation Pipeline .................... $600.00\n\nSUBTOTAL: $3,800.00\nTOTAL DUE: $3,800.00\n\nPayment Terms: Net 14 Days • Thank you for your business.",
            accentHex = 0xFF1D4ED8,
            surfaceTintHex = 0xFFF8FAFC
        ),
        StudioTemplatePreset(
            id = "invite_dinner",
            title = "Elegant Event Invitation",
            category = "Invitation",
            subtitle = "Clean formal celebration invite",
            defaultHeading = "YOU ARE CORDIALLY INVITED",
            defaultSubheading = "Celebration Dinner • Friday, 7:30 PM",
            defaultBody = "Join us for an evening of great conversation, music, and dinner at The Conservatory Courtyard.\n\nDress Code: Smart Casual\nKindly RSVP by Monday.",
            accentHex = 0xFFBE185D,
            surfaceTintHex = 0xFFFDF2F8
        ),
        StudioTemplatePreset(
            id = "brochure_company",
            title = "Company Overview Brochure",
            category = "Brochure",
            subtitle = "Structured service highlights layout",
            defaultHeading = "OUR SERVICES & SOLUTIONS",
            defaultSubheading = "Reliable, private & effortless document workflows",
            defaultBody = "WHO WE ARE\nWe craft thoughtful productivity tools engineered for speed, privacy, and everyday clarity.\n\nCORE CAPABILITIES\n• End-to-End PDF Editing & Annotation\n• Fast Multi-Page Document Scanning & OCR\n• Enterprise-Grade Security & Redaction",
            accentHex = 0xFF0284C7,
            surfaceTintHex = 0xFFF0F9FF
        ),
        StudioTemplatePreset(
            id = "letter_formal",
            title = "Formal Cover Letter",
            category = "Letter",
            subtitle = "Standard business correspondence format",
            defaultHeading = "FORMAL BUSINESS LETTER",
            defaultSubheading = "December 6, 2026 • To Whom It May Concern",
            defaultBody = "Dear Hiring Committee,\n\nI am writing to express my strong interest in contributing to your engineering and product design initiatives. With deep hands-on experience delivering reliable mobile software, I focus on clarity, performance, and user trust.\n\nThank you for your time and consideration.\n\nSincerely,\nPaperPilot Author",
            accentHex = 0xFF374151,
            surfaceTintHex = 0xFFF9FAFB
        ),
        StudioTemplatePreset(
            id = "certificate_award",
            title = "Certificate of Achievement",
            category = "Certificate",
            subtitle = "Printable award & completion certificate",
            defaultHeading = "CERTIFICATE OF ACHIEVEMENT",
            defaultSubheading = "Proudly Presented To — Jordan Taylor",
            defaultBody = "In recognition of outstanding dedication, leadership, and successful completion of the Advanced Product Engineering Program.\n\nAwarded on December 6, 2026\nAuthorized Signature: Program Director",
            accentHex = 0xFFB45309,
            surfaceTintHex = 0xFFFFFBEB
        )
    )

    fun findById(id: String): StudioTemplatePreset =
        presets.firstOrNull { it.id == id } ?: presets.first()

    fun firstInCategory(category: String): StudioTemplatePreset =
        presets.firstOrNull { it.category.equals(category, ignoreCase = true) } ?: presets.first()
}

private data class CreateQuickTile(
    val label: String,
    val icon: ImageVector,
    val tileBg: Color,
    val iconTint: Color,
    val actionId: String
)

/**
 * Rebuilt Adobe Acrobat-inspired PaperPilot Create Screen:
 * - Minimal top bar (PaperPilot logo, Search, Profile)
 * - Collapsible "Quick actions" 4x2 pastel square grid
 * - "Templates" section with scrollable category pills + 2-column rich visual template preview cards
 * - Bottom floating AI prompt input bar with voice input mic button
 */
@Composable
fun CreateScreen(
    user: PaperPilotUser? = null,
    isGeneratingAi: Boolean = false,
    onOpenSearch: () -> Unit,
    onOpenProfile: () -> Unit,
    onLogoClick: () -> Unit = {},
    onOpenTemplateEditor: (StudioTemplatePreset) -> Unit,
    onLaunchTool: (PdfToolId) -> Unit,
    onGenerateAiCreation: (String) -> Unit
) {
    var quickActionsExpanded by remember { mutableStateOf(true) }
    var selectedCategory by remember { mutableStateOf("Resume") }
    var aiPrompt by remember { mutableStateOf("") }

    val voiceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                aiPrompt = spoken
            }
        }
    }

    val quickTiles = remember {
        listOf(
            CreateQuickTile("Create PDF", Icons.Filled.NoteAdd, PastelBlueBg, Color(0xFF2563EB), "CREATE_PDF"),
            CreateQuickTile("Create\nResume", Icons.Filled.Badge, PastelTealBg, Color(0xFF0D9488), "RESUME"),
            CreateQuickTile("Create\nFlashcards", Icons.Filled.Style, PastelPurpleBg, Color(0xFF7C3AED), "FLASHCARDS"),
            CreateQuickTile("Edit Image", Icons.Filled.Image, PastelSkyBg, Color(0xFF0284C7), "EDIT_IMAGE"),
            CreateQuickTile("Create Flyer", Icons.Filled.Campaign, PastelRoseBg, Color(0xFFE11D48), "FLYER"),
            CreateQuickTile("WhatsApp\nGreetings", Icons.Filled.Chat, PastelMintBg, Color(0xFF16A34A), "GREETINGS"),
            CreateQuickTile("Remove\nBackground", Icons.Filled.AutoFixHigh, PastelIndigoBg, Color(0xFF4F46E5), "REMOVE_BG"),
            CreateQuickTile("Export PDF", Icons.Filled.IosShare, PastelAmberBg, Color(0xFFD97706), "EXPORT_PDF")
        )
    }

    val categoryTemplates = remember(selectedCategory) {
        val exact = CreateTemplateCatalog.presets.filter { it.category.equals(selectedCategory, ignoreCase = true) }
        val extras = CreateTemplateCatalog.presets.filterNot { it.category.equals(selectedCategory, ignoreCase = true) }.take(4)
        exact + extras
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("create_screen"),
            contentPadding = PaddingValues(bottom = 104.dp)
        ) {
            item {
                PaperPilotAppTopBar(
                    user = user,
                    onOpenSearch = onOpenSearch,
                    onOpenProfile = onOpenProfile,
                    onLogoClick = onLogoClick
                )
            }

            // Collapsible Quick actions header + 4x2 grid
            item {
                Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { quickActionsExpanded = !quickActionsExpanded }
                            .padding(vertical = 6.dp)
                            .testTag("create_quick_actions_toggle"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Quick actions",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Icon(
                            imageVector = if (quickActionsExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = if (quickActionsExpanded) "Collapse quick actions" else "Expand quick actions",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    if (quickActionsExpanded) {
                        Spacer(Modifier.height(8.dp))
                        quickTiles.chunked(4).forEach { rowTiles ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                rowTiles.forEach { tile ->
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable {
                                                when (tile.actionId) {
                                                    "CREATE_PDF" -> onOpenTemplateEditor(CreateTemplateCatalog.firstInCategory("Letter"))
                                                    "RESUME" -> onOpenTemplateEditor(CreateTemplateCatalog.firstInCategory("Resume"))
                                                    "FLASHCARDS" -> onLaunchTool(PdfToolId.AI_ASSISTANT)
                                                    "EDIT_IMAGE", "REMOVE_BG", "EXPORT_PDF" -> onLaunchTool(PdfToolId.CONVERT_PDF)
                                                    "FLYER" -> onOpenTemplateEditor(CreateTemplateCatalog.firstInCategory("Poster"))
                                                    "GREETINGS" -> onOpenTemplateEditor(CreateTemplateCatalog.firstInCategory("Card"))
                                                }
                                            }
                                            .testTag("create_quick_${tile.actionId.lowercase()}")
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(54.dp)
                                                .clip(RoundedCornerShape(14.dp))
                                                .background(tile.tileBg),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = tile.icon,
                                                contentDescription = tile.label.replace("\n", " "),
                                                tint = tile.iconTint,
                                                modifier = Modifier.size(24.dp)
                                            )
                                        }
                                        Text(
                                            text = tile.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Medium,
                                            textAlign = TextAlign.Center,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Templates Section + Category Pills
            item {
                Column(modifier = Modifier.padding(top = 6.dp)) {
                    Text(
                        text = "Templates",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(CreateTemplateCatalog.categories, key = { it }) { cat ->
                            val selected = selectedCategory == cat
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = if (selected) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.surface,
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.outlineVariant
                                ),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(20.dp))
                                    .clickable { selectedCategory = cat }
                                    .testTag("template_cat_${cat.lowercase().replace(" ", "_")}")
                            ) {
                                Text(
                                    text = cat,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (selected) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 2-column rich visual template cards
            items(categoryTemplates.chunked(2)) { pair ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    pair.forEach { preset ->
                        TemplatePreviewCard(
                            preset = preset,
                            onClick = { onOpenTemplateEditor(preset) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    if (pair.size == 1) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        // Bottom Floating AI Creation Prompt Bar with Voice Mic
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 6.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp)
                .testTag("create_ai_prompt_bar")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 12.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Filled.AutoAwesome,
                    contentDescription = null,
                    tint = PaperIndigo,
                    modifier = Modifier.size(20.dp)
                )
                TextField(
                    value = aiPrompt,
                    onValueChange = { aiPrompt = it },
                    placeholder = {
                        Text(
                            "Create a polished resume or flyer…",
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    singleLine = true,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent
                    ),
                    modifier = Modifier.weight(1f).testTag("create_ai_prompt_input")
                )
                if (isGeneratingAi) {
                    CircularProgressIndicator(
                        modifier = Modifier.padding(end = 10.dp).size(22.dp),
                        strokeWidth = 2.dp
                    )
                } else if (aiPrompt.isNotBlank()) {
                    IconButton(
                        onClick = {
                            val promptToSend = aiPrompt.trim()
                            aiPrompt = ""
                            onGenerateAiCreation(promptToSend)
                        },
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(PaperIndigo)
                            .testTag("create_ai_send_button")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Generate with AI", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                } else {
                    IconButton(
                        onClick = {
                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                putExtra(RecognizerIntent.EXTRA_PROMPT, "Describe what you want to create")
                            }
                            runCatching { voiceLauncher.launch(intent) }
                        },
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onBackground)
                            .testTag("create_ai_voice_button")
                    ) {
                        Icon(
                            Icons.Filled.Mic,
                            contentDescription = "Voice prompt",
                            tint = MaterialTheme.colorScheme.background,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TemplatePreviewCard(
    preset: StudioTemplatePreset,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = Color(preset.accentHex)
    val sheetBg = Color(preset.surfaceTintHex)

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = modifier
            .clickable(onClick = onClick)
            .testTag("template_card_${preset.id}")
    ) {
        Column {
            // Miniature crisp visual document preview
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(152.dp)
                    .background(sheetBg)
                    .padding(12.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.White)
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(accent)
                    )
                    Text(
                        text = preset.defaultHeading,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = accent,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = preset.defaultSubheading,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF4B5563),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = preset.defaultBody,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF6B7280),
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = preset.title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = preset.category,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
