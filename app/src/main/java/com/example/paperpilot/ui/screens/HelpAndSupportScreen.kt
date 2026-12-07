package com.example.paperpilot.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.paperpilot.data.firebase.FeatureCategory
import com.example.paperpilot.data.firebase.FeatureRequestRecord
import com.example.paperpilot.data.firebase.SupportCategory
import com.example.paperpilot.data.firebase.SupportRepository
import com.example.paperpilot.data.firebase.SupportTicketRecord
import com.example.ui.theme.PaperIndigo
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusEmerald

private val HelpBlueLink = Color(0xFF1473E6)

enum class HelpSupportSubPage {
    MENU,
    HELP_CENTER,
    ASK_EXPERTS,
    REQUEST_FEATURE
}

data class HelpArticle(
    val id: String,
    val category: String,
    val title: String,
    val summary: String,
    val steps: String
)

object PaperPilotHelpCatalog {
    val categories = listOf("All", "PDF Tools", "Subscriptions", "Account & Login", "Cloud & Files", "Troubleshooting")

    val articles: List<HelpArticle> = listOf(
        HelpArticle(
            id = "edit_pdf",
            category = "PDF Tools",
            title = "Edit PDF text, images, and pages",
            summary = "Modify existing PDF content directly in the PaperPilot Studio Editor.",
            steps = "1. Open any PDF from Home or Files.\n2. Tap Edit PDF on the bottom toolbar.\n3. Select a text block or tap Add Text / Add Image.\n4. Save changes directly or use Save As to preserve the original file."
        ),
        HelpArticle(
            id = "photos_to_pdf",
            category = "PDF Tools",
            title = "Convert and reorder Photos into a multi-page PDF",
            summary = "Use the zero-permission Android Photo Picker with full page ordering.",
            steps = "1. Go to Files → Photos (or tap the + button → Select Images).\n2. Pick one or more images.\n3. Use the Up/Down arrows in the Photos to PDF composer to reorder pages and keep Preserve Original Quality ON.\n4. Tap Create PDF."
        ),
        HelpArticle(
            id = "liquid_mode",
            category = "PDF Tools",
            title = "Using Liquid Mode for comfortable reading",
            summary = "Reflow text-based PDFs without altering the original file.",
            steps = "1. Enable automatic Liquid Mode in Preferences → Liquid Mode, or tap the Liquid Mode button in the PDF Reader.\n2. Adjust reading size smoothly.\n3. Tap Standard PDF View anytime to return. Note: scanned image-only PDFs require OCR before Liquid Mode can reflow text."
        ),
        HelpArticle(
            id = "pro_subscription",
            category = "Subscriptions",
            title = "Manage, restore, or cancel PaperPilot Pro",
            summary = "Everything about Google Play Billing, 50% offers, and 7-day trials.",
            steps = "1. Open Profile → Manage Subscription.\n2. Tap Restore Purchases after reinstalling or switching Android devices.\n3. To cancel or change plans, tap Manage on Google Play. Cancelled subscriptions remain active until the end of your paid period, and your PDF files are never deleted."
        ),
        HelpArticle(
            id = "account_signin",
            category = "Account & Login",
            title = "Google Sign-In vs Offline Guest Mode",
            summary = "How account sync, Pro verification, and local privacy work.",
            steps = "1. Local PDF tools work offline in Guest Mode without an account.\n2. Signing in with Google syncs your verified PaperPilot Pro membership, PDF Spaces, and Support Tickets across devices.\n3. You can sign out anytime from Profile without losing local PDFs."
        ),
        HelpArticle(
            id = "cloud_oauth",
            category = "Cloud & Files",
            title = "Connect or revoke Google Drive, OneDrive, Dropbox & Gmail",
            summary = "Secure OAuth 2.0 PKCE access with zero cloud password storage.",
            steps = "1. Open Files and select a cloud provider.\n2. Tap Connect OAuth (or use Android System Picker immediately).\n3. To disconnect, open the provider in Files and tap Revoke — tokens are wiped from Android Keystore immediately."
        ),
        HelpArticle(
            id = "troubleshoot_ocr",
            category = "Troubleshooting",
            title = "OCR or scanned PDF text not recognized",
            summary = "Improve text recognition accuracy on photographed documents.",
            steps = "1. Check Preferences → Text recognition language matches your document.\n2. Re-scan using Enhanced or Monochrome filter in Scanner.\n3. Run Tools → OCR PDF to embed a searchable text layer."
        ),
        HelpArticle(
            id = "troubleshoot_cache",
            category = "Troubleshooting",
            title = "Free up space safely without losing PDFs",
            summary = "Clear temporary processing and cloud caches safely.",
            steps = "1. Open Profile → Preferences → PaperPilot cloud storage Cache Location.\n2. Review the current cache size and tap Clear Cache.\n3. Only temporary cache files are removed — your saved PDFs and cloud files remain untouched."
        )
    )

    fun search(query: String, category: String): List<HelpArticle> {
        val q = query.trim()
        return articles.filter { article ->
            val catOk = category == "All" || article.category == category
            val queryOk = q.isEmpty() ||
                article.title.contains(q, ignoreCase = true) ||
                article.summary.contains(q, ignoreCase = true) ||
                article.steps.contains(q, ignoreCase = true)
            catOk && queryOk
        }
    }
}

/**
 * MODULE 4: Help & Support Screen matching the uploaded clean Acrobat reference:
 * - Help (searchable Help Center with tutorials, FAQs, troubleshooting, subscription & account guides)
 * - Ask our experts (Firestore-backed Support Tickets with optional screenshot, diagnostics & status tracking)
 * - Request a feature (Firestore-backed Feature Request form with category, attachment & duplicate prevention)
 */
@Composable
fun HelpAndSupportScreen(
    isSignedIn: Boolean,
    supportTickets: List<SupportTicketRecord>,
    featureRequests: List<FeatureRequestRecord>,
    onBack: () -> Unit,
    onOpenSignIn: () -> Unit,
    onSubmitSupportTicket: (
        subject: String,
        category: SupportCategory,
        description: String,
        includeDiagnostics: Boolean,
        attachmentName: String,
        onResult: (Result<String>) -> Unit
    ) -> Unit,
    onSubmitFeatureRequest: (
        title: String,
        category: FeatureCategory,
        description: String,
        attachmentName: String,
        onResult: (Result<String>) -> Unit
    ) -> Unit
) {
    var subPage by remember { mutableStateOf(HelpSupportSubPage.MENU) }

    BackHandler(enabled = subPage != HelpSupportSubPage.MENU) {
        subPage = HelpSupportSubPage.MENU
    }

    when (subPage) {
        HelpSupportSubPage.MENU -> {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .testTag("help_support_screen")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(horizontal = 6.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("help_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                    Text(
                        text = "Help & Support",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(start = 6.dp)
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                HelpMenuRow(
                    title = "Help",
                    subtitle = "Searchable guides, PDF tutorials, FAQs & troubleshooting",
                    showExternalIcon = false,
                    testTag = "help_menu_center",
                    onClick = { subPage = HelpSupportSubPage.HELP_CENTER }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                HelpMenuRow(
                    title = "Ask our experts",
                    subtitle = if (supportTickets.isNotEmpty()) "${supportTickets.size} support ticket(s) tracked" else "Create a support request & track responses",
                    showExternalIcon = false,
                    testTag = "help_menu_ask_experts",
                    onClick = { subPage = HelpSupportSubPage.ASK_EXPERTS }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Spacer(Modifier.height(14.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                HelpMenuRow(
                    title = "Request a feature",
                    subtitle = if (featureRequests.isNotEmpty()) "${featureRequests.size} feature request(s) submitted" else "Suggest a new PaperPilot capability",
                    showExternalIcon = true,
                    testTag = "help_menu_request_feature",
                    onClick = { subPage = HelpSupportSubPage.REQUEST_FEATURE }
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
        }

        HelpSupportSubPage.HELP_CENTER -> HelpCenterSubScreen(onBack = { subPage = HelpSupportSubPage.MENU })

        HelpSupportSubPage.ASK_EXPERTS -> AskOurExpertsSubScreen(
            isSignedIn = isSignedIn,
            tickets = supportTickets,
            onBack = { subPage = HelpSupportSubPage.MENU },
            onOpenSignIn = onOpenSignIn,
            onSubmit = onSubmitSupportTicket
        )

        HelpSupportSubPage.REQUEST_FEATURE -> RequestFeatureSubScreen(
            isSignedIn = isSignedIn,
            existingRequests = featureRequests,
            onBack = { subPage = HelpSupportSubPage.MENU },
            onOpenSignIn = onOpenSignIn,
            onSubmit = onSubmitFeatureRequest
        )
    }
}

@Composable
private fun HelpMenuRow(
    title: String,
    subtitle: String,
    showExternalIcon: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 16.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = HelpBlueLink,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (showExternalIcon) {
            Icon(
                Icons.AutoMirrored.Filled.OpenInNew,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun HelpCenterSubScreen(onBack: () -> Unit) {
    var query by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    var expandedId by remember { mutableStateOf<String?>(null) }

    val results = remember(query, selectedCategory) {
        PaperPilotHelpCatalog.search(query, selectedCategory)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("help_center_screen")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 6.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Text("PaperPilot Help Center", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    placeholder = { Text("Search tutorials, FAQs, billing, OCR…") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("help_search_input")
                )
            }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(PaperPilotHelpCatalog.categories) { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(cat) }
                        )
                    }
                }
            }

            items(results, key = { it.id }) { article ->
                val expanded = expandedId == article.id
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { expandedId = if (expanded) null else article.id }
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(article.category, style = MaterialTheme.typography.labelSmall, color = HelpBlueLink)
                                Text(article.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            }
                            Icon(
                                if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                contentDescription = if (expanded) "Collapse" else "Expand"
                            )
                        }
                        Text(article.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (expanded) {
                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                            Text(article.steps, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AskOurExpertsSubScreen(
    isSignedIn: Boolean,
    tickets: List<SupportTicketRecord>,
    onBack: () -> Unit,
    onOpenSignIn: () -> Unit,
    onSubmit: (String, SupportCategory, String, Boolean, String, (Result<String>) -> Unit) -> Unit
) {
    val context = LocalContext.current
    val diagPreview = remember(context) { SupportRepository.buildDiagnosticSummary(context) }

    var subject by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(SupportCategory.PDF_TOOLS) }
    var description by remember { mutableStateOf("") }
    var includeDiagnostics by remember { mutableStateOf(true) }
    var attachmentUri by remember { mutableStateOf<Uri?>(null) }
    var isSubmitting by remember { mutableStateOf(false) }
    var confirmationId by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val screenshotPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri -> if (uri != null) attachmentUri = uri }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("ask_experts_screen")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 6.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Text("Ask Our Experts", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!isSignedIn) {
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = StatusAmber.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, StatusAmber.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Sign in to create & track support tickets", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text(
                                "Support tickets and responses are synced securely to your PaperPilot account in Firestore.",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Button(onClick = onOpenSignIn) { Text("Sign In with Google") }
                        }
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = subject,
                    onValueChange = { subject = it; errorMessage = null },
                    label = { Text("Subject") },
                    placeholder = { Text("Brief summary of your question") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("support_subject_input")
                )
            }

            item {
                Text("Category", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(SupportCategory.entries) { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat.label) }
                        )
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it; errorMessage = null },
                    label = { Text("Describe your issue") },
                    minLines = 4,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("support_description_input")
                )
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = includeDiagnostics,
                        onCheckedChange = { includeDiagnostics = it },
                        modifier = Modifier.testTag("support_diagnostics_checkbox")
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Include device diagnostics", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(diagPreview, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }

            item {
                OutlinedButton(
                    onClick = {
                        screenshotPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier.fillMaxWidth().testTag("support_attach_screenshot_button")
                ) {
                    Icon(Icons.Filled.AttachFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        attachmentUri?.lastPathSegment?.let { "Attached: ${it.takeLast(28)}" }
                            ?: "Attach Optional Screenshot"
                    )
                }
            }

            if (!errorMessage.isNullOrBlank()) {
                item {
                    Text(errorMessage!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }

            item {
                Button(
                    enabled = !isSubmitting && isSignedIn,
                    onClick = {
                        isSubmitting = true
                        errorMessage = null
                        onSubmit(
                            subject,
                            category,
                            description,
                            includeDiagnostics,
                            attachmentUri?.lastPathSegment.orEmpty()
                        ) { res ->
                            isSubmitting = false
                            res.fold(
                                onSuccess = { id ->
                                    confirmationId = id
                                    subject = ""
                                    description = ""
                                    attachmentUri = null
                                },
                                onFailure = { err ->
                                    errorMessage = err.localizedMessage ?: "Failed to submit support ticket."
                                }
                            )
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("support_submit_button")
                ) {
                    Text(if (isSubmitting) "Submitting…" else "Submit Support Request", fontWeight = FontWeight.SemiBold)
                }
            }

            if (tickets.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(6.dp))
                    Text("Your Support Tickets", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                items(tickets, key = { it.id }) { ticket ->
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(ticket.subject, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = PaperIndigo.copy(alpha = 0.12f)
                                ) {
                                    Text(
                                        ticket.status,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = PaperIndigo,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(ticket.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (ticket.latestResponse.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = StatusEmerald.copy(alpha = 0.12f),
                                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                                ) {
                                    Text(
                                        "Support Response: ${ticket.latestResponse}",
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    confirmationId?.let { id ->
        AlertDialog(
            onDismissRequest = { confirmationId = null },
            icon = { Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = StatusEmerald) },
            title = { Text("Support Ticket Created") },
            text = { Text("Your support request ($id) has been recorded in Firestore. You can track status and replies right here.") },
            confirmButton = { TextButton(onClick = { confirmationId = null }) { Text("Done") } }
        )
    }
}

@Composable
private fun RequestFeatureSubScreen(
    isSignedIn: Boolean,
    existingRequests: List<FeatureRequestRecord>,
    onBack: () -> Unit,
    onOpenSignIn: () -> Unit,
    onSubmit: (String, FeatureCategory, String, String, (Result<String>) -> Unit) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(FeatureCategory.EDITOR) }
    var description by remember { mutableStateOf("") }
    var attachmentUri by remember { mutableStateOf<Uri?>(null) }
    var isSubmitting by remember { mutableStateOf(false) }
    var confirmationId by remember { mutableStateOf<String?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val attachmentPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri -> if (uri != null) attachmentUri = uri }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("request_feature_screen")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = 6.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Text("Request a Feature", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!isSignedIn) {
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = StatusAmber.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, StatusAmber.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Sign in to submit feature requests", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            Text("Signing in ties your request to your account and prevents duplicate submissions.", style = MaterialTheme.typography.bodySmall)
                            Button(onClick = onOpenSignIn) { Text("Sign In with Google") }
                        }
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it; errorMessage = null },
                    label = { Text("Feature Title") },
                    placeholder = { Text("e.g., Sepia dark mode in PDF Reader") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("feature_title_input")
                )
            }

            item {
                Text("Category", style = MaterialTheme.typography.labelLarge)
                Spacer(Modifier.height(6.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(FeatureCategory.entries) { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat.label) }
                        )
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = description,
                    onValueChange = { description = it; errorMessage = null },
                    label = { Text("Detailed Description") },
                    minLines = 4,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("feature_description_input")
                )
            }

            item {
                OutlinedButton(
                    onClick = {
                        attachmentPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier.fillMaxWidth().testTag("feature_attach_button")
                ) {
                    Icon(Icons.Filled.AttachFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        attachmentUri?.lastPathSegment?.let { "Attached: ${it.takeLast(28)}" }
                            ?: "Attach Optional Mockup / Screenshot"
                    )
                }
            }

            if (!errorMessage.isNullOrBlank()) {
                item {
                    Text(errorMessage!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }

            item {
                Button(
                    enabled = !isSubmitting && isSignedIn,
                    onClick = {
                        isSubmitting = true
                        errorMessage = null
                        onSubmit(
                            title,
                            category,
                            description,
                            attachmentUri?.lastPathSegment.orEmpty()
                        ) { res ->
                            isSubmitting = false
                            res.fold(
                                onSuccess = { id ->
                                    confirmationId = id
                                    title = ""
                                    description = ""
                                    attachmentUri = null
                                },
                                onFailure = { err ->
                                    errorMessage = err.localizedMessage ?: "Failed to submit feature request."
                                }
                            )
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("feature_submit_button")
                ) {
                    Text(if (isSubmitting) "Submitting…" else "Submit Feature Request", fontWeight = FontWeight.SemiBold)
                }
            }

            if (existingRequests.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(6.dp))
                    Text("Your Submitted Requests", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
                items(existingRequests, key = { it.id }) { req ->
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(req.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                Surface(shape = RoundedCornerShape(6.dp), color = StatusEmerald.copy(alpha = 0.14f)) {
                                    Text(
                                        req.status,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = StatusEmerald,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(req.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }

    confirmationId?.let { id ->
        AlertDialog(
            onDismissRequest = { confirmationId = null },
            icon = { Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = StatusEmerald) },
            title = { Text("Feature Request Submitted") },
            text = { Text("Thank you! Your request ($id) has been saved to PaperPilot's roadmap queue.") },
            confirmButton = { TextButton(onClick = { confirmationId = null }) { Text("Done") } }
        )
    }
}
