package com.example.paperpilot.ui.screens

import android.app.Activity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.PersonOutline
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.paperpilot.access.ToolAccessState
import com.example.paperpilot.ads.AdServicesSupportCard
import com.example.paperpilot.auth.AuthUiState
import com.example.paperpilot.engine.PdfEngineCore
import com.example.ui.theme.PaperIndigo
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusCrimson
import com.example.ui.theme.StatusEmerald

/**
 * Real Firebase Authentication screen (Google Sign-In via Jetpack Credential Manager)
 * with transparent two-level free access:
 * - Guest Mode: 5 essential PDF tools (View, Merge, Split, Compress, Convert)
 * - Free Account: All 20 PDF tools + private Cloud Firestore sync (zero paywalls/subscriptions)
 */
@Composable
fun AuthScreen(
    authState: AuthUiState,
    onSignInWithGoogle: (Activity) -> Unit,
    onContinueAsGuest: () -> Unit,
    onBack: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val activity = context as? Activity
    var modeTab by remember { mutableIntStateOf(0) } // 0 = Sign In, 1 = Sign Up
    var validationNotice by remember { mutableStateOf<String?>(null) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("auth_screen"),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (onBack != null) {
            item {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("auth_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                    Text("Account", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Brand Header
        item {
            Column(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.ic_paperpilot_official),
                    contentDescription = "Mr PaperPilot Logo",
                    modifier = Modifier.size(56.dp).clip(RoundedCornerShape(14.dp))
                )
                Text(
                    text = if (modeTab == 0) "Sign in to Mr PaperPilot" else "Create your Mr PaperPilot account",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "Sign in free with Google to unlock all 20 PDF tools and private cloud sync. Zero subscriptions or paywalls.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }

        // Segmented Sign In / Sign Up Switch
        item {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(modifier = Modifier.padding(4.dp)) {
                    listOf("Sign In", "Sign Up").forEachIndexed { idx, label ->
                        val selected = modeTab == idx
                        Surface(
                            shape = RoundedCornerShape(9.dp),
                            color = if (selected) MaterialTheme.colorScheme.surface else Color.Transparent,
                            shadowElevation = if (selected) 1.dp else 0.dp,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(9.dp))
                                .clickable {
                                    modeTab = idx
                                    validationNotice = null
                                }
                                .testTag("auth_tab_${label.lowercase().replace(" ", "_")}")
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = 10.dp)
                            )
                        }
                    }
                }
            }
        }

        // Primary Real Google Sign-In / Sign-Up CTA
        item {
            Button(
                onClick = {
                    validationNotice = null
                    if (activity != null) {
                        onSignInWithGoogle(activity)
                    } else {
                        validationNotice = "Unable to launch Google Sign-In from this screen context."
                    }
                },
                enabled = !authState.isLoading,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = PaperIndigo),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("google_sign_in_button")
            ) {
                if (authState.isLoading) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text("Connecting with Google…", fontWeight = FontWeight.SemiBold)
                } else {
                    Icon(Icons.Filled.AccountCircle, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        if (modeTab == 0) "Continue with Google" else "Sign Up with Google",
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // Status / Error Banner (always visible immediately when Google Sign-In or Profile reports feedback)
        val statusMsg = validationNotice ?: authState.errorMessage ?: authState.infoMessage
        if (!statusMsg.isNullOrBlank()) {
            item {
                val isErr = validationNotice != null || authState.errorMessage != null
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isErr) StatusAmber.copy(alpha = 0.14f) else StatusEmerald.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, if (isErr) StatusAmber.copy(alpha = 0.45f) else StatusEmerald.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth().testTag("auth_status_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            if (isErr) Icons.Filled.Info else Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = if (isErr) StatusAmber else StatusEmerald,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(statusMsg, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }

        // Free Two-Level Access Overview Card
        item {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth().testTag("auth_access_overview_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        "100% Free Access — No Subscriptions",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = StatusEmerald,
                            modifier = Modifier.size(18.dp)
                        )
                        Column {
                            Text(
                                "Free Account (All 20 PDF Tools)",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "Unlocks PDF Editor, Fill & Sign, Bulk Signature, OCR, Scan, Protect, Redact, Compare, AI Assistant & private Firestore sync.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Filled.PersonOutline,
                            contentDescription = null,
                            tint = PaperIndigo,
                            modifier = Modifier.size(18.dp)
                        )
                        Column {
                            Text(
                                "Guest Mode (5 Essential PDF Tools)",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "Use PDF Viewer, Merge PDF, Split PDF, Compress PDF, and Convert PDF (JPG ↔ PDF) locally with no account.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // Continue as Guest (Local Offline Mode — 5 Free Tools)
        item {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onContinueAsGuest,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("continue_as_guest_button")
                ) {
                    Text(
                        "Continue as Guest (5 Free PDF Tools)",
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    "Your local PDFs always stay on your device. Sign in anytime to unlock all 20 tools free.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/**
 * Profile Screen accessed from the top-right Profile icon across Home, PDF Spaces, Files, and Tools.
 * Provides account status, Google Sign-In / Sign Out, profile name editing, AdMob support & privacy controls,
 * local workspace stats, account deletion, and direct navigation to Preferences, Help & About.
 */
@Composable
fun ProfileScreen(
    authState: AuthUiState,
    accessState: ToolAccessState = ToolAccessState(),
    documentCount: Int,
    totalWorkspaceBytes: Long,
    connectedCloudCount: Int = 0,
    onBack: () -> Unit,
    onOpenAuth: () -> Unit,
    onOpenPreferences: () -> Unit = {},
    onOpenHelpAndSupport: () -> Unit = {},
    onOpenAboutPaperPilot: () -> Unit = {},
    onRevokeAllCloudAccounts: () -> Unit = {},
    onOpenSettings: () -> Unit,
    onOpenConfiguration: () -> Unit = {},
    onUpdateDisplayName: (String) -> Unit,
    onShowMessage: (String) -> Unit = {},
    onSignOut: () -> Unit,
    onDeleteAccount: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    var showEditNameDialog by remember { mutableStateOf(false) }
    var nameInput by remember(authState.user?.displayName) {
        mutableStateOf(authState.user?.displayName.orEmpty())
    }
    var showDeleteConfirm by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("profile_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("profile_back_button")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Text(
                    "Profile & Account",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onOpenPreferences, modifier = Modifier.testTag("profile_top_settings_button")) {
                    Icon(Icons.Filled.Settings, contentDescription = "Preferences")
                }
            }
        }

        // User Identity Card
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        val user = authState.user
                        Box(
                            modifier = Modifier
                                .size(58.dp)
                                .clip(CircleShape)
                                .background(PaperIndigo.copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (!user?.photoUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = user?.photoUrl,
                                    contentDescription = "Profile avatar",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Text(
                                    text = (user?.displayName?.firstOrNull() ?: 'M').uppercase(),
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = PaperIndigo
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = user?.displayName ?: "Guest User",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = user?.email?.takeIf { it.isNotBlank() } ?: "Offline Local Mode",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            val badgeLabel = if (accessState.isAuthenticated) {
                                "Signed In • All ${accessState.totalToolCount} Tools Unlocked Free"
                            } else {
                                "Guest Mode • ${accessState.unlockedCount}/${accessState.totalToolCount} Tools Unlocked"
                            }
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (accessState.isAuthenticated) StatusEmerald.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Text(
                                    text = badgeLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (accessState.isAuthenticated) StatusEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                        if (authState.isSignedIn) {
                            IconButton(onClick = { showEditNameDialog = true }) {
                                Icon(Icons.Filled.Edit, contentDescription = "Edit display name")
                            }
                        }
                    }

                    if (!authState.isSignedIn) {
                        Button(
                            onClick = onOpenAuth,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("profile_sign_in_button")
                        ) {
                            Icon(Icons.Filled.AccountCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Sign In Free to Unlock All 20 Tools", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        // Feedback Banner
        val feedback = authState.errorMessage ?: authState.infoMessage
        if (!feedback.isNullOrBlank()) {
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = feedback,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }

        // 100% Free Ad-Supported Card (Google AdMob Rewarded, Rewarded Interstitial & UMP Privacy Options)
        item {
            AdServicesSupportCard(
                activity = activity,
                onShowMessage = onShowMessage
            )
        }

        // Profile Menu Items: Account, Preferences, Help & Support, About Mr PaperPilot, Workspace
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    ProfileActionRow(
                        icon = Icons.Filled.AccountCircle,
                        title = "Account",
                        subtitle = if (authState.isSignedIn) {
                            "${authState.user?.email ?: "Signed in"} • Manage account"
                        } else {
                            "Sign in with Google or create a Mr PaperPilot profile"
                        },
                        onClick = onOpenAuth,
                        testTag = "profile_account_row"
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    ProfileActionRow(
                        icon = Icons.Filled.Tune,
                        title = "Preferences",
                        subtitle = "Notifications, Generative AI, Liquid Mode, OCR language, author & cache",
                        onClick = onOpenPreferences,
                        testTag = "profile_preferences_row"
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    ProfileActionRow(
                        icon = Icons.Filled.HelpOutline,
                        title = "Help & Support",
                        subtitle = "Searchable guides, Ask our experts, and Request a feature",
                        onClick = onOpenHelpAndSupport,
                        testTag = "profile_help_support_row"
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    ProfileActionRow(
                        icon = Icons.Filled.Info,
                        title = "About Mr PaperPilot",
                        subtitle = "Version info, Terms of Use, Privacy Policy, and Open-Source Licenses",
                        onClick = onOpenAboutPaperPilot,
                        testTag = "profile_about_row"
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    ProfileActionRow(
                        icon = Icons.Filled.FolderOpen,
                        title = "Local Workspace & Storage",
                        subtitle = "$documentCount document(s) • ${PdfEngineCore.formatBytes(totalWorkspaceBytes)} used on device",
                        onClick = onOpenSettings,
                        testTag = "profile_workspace_row"
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    ProfileActionRow(
                        icon = Icons.Filled.Settings,
                        title = "Configuration & Credentials",
                        subtitle = "Firebase, signing SHA-1/256, Cloud OAuth & AdMob live diagnostics",
                        onClick = onOpenConfiguration,
                        testTag = "profile_configuration_row"
                    )
                    if (connectedCloudCount > 0) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        ProfileActionRow(
                            icon = Icons.Filled.LinkOff,
                            title = "Revoke Connected Cloud Accounts ($connectedCloudCount)",
                            subtitle = "Disconnect Google Drive, Dropbox & Gmail OAuth tokens",
                            tint = StatusCrimson,
                            onClick = onRevokeAllCloudAccounts,
                            testTag = "profile_revoke_cloud_row"
                        )
                    }
                }
            }
        }

        // Account Management (Sign Out / Delete Account)
        if (authState.isSignedIn) {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        ProfileActionRow(
                            icon = Icons.AutoMirrored.Filled.Logout,
                            title = "Sign Out",
                            subtitle = "Return to offline Guest Mode (local PDFs remain intact)",
                            onClick = onSignOut,
                            testTag = "profile_sign_out_button"
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        ProfileActionRow(
                            icon = Icons.Filled.DeleteForever,
                            title = "Delete Account",
                            subtitle = if (authState.isGoogleSignedIn) {
                                "Permanently remove your Firebase account authentication"
                            } else {
                                "Remove your saved Mr PaperPilot profile from this device"
                            },
                            tint = StatusCrimson,
                            onClick = { showDeleteConfirm = true },
                            testTag = "profile_delete_account_button"
                        )
                    }
                }
            }
        }
    }

    if (showEditNameDialog) {
        AlertDialog(
            onDismissRequest = { showEditNameDialog = false },
            title = { Text("Edit Display Name") },
            text = {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = { nameInput = it },
                    label = { Text("Display Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            dismissButton = { TextButton(onClick = { showEditNameDialog = false }) { Text("Cancel") } },
            confirmButton = {
                Button(onClick = {
                    onUpdateDisplayName(nameInput)
                    showEditNameDialog = false
                }) { Text("Save") }
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete Account?") },
            text = {
                Text("This removes your Mr PaperPilot account profile. Your local PDF files on this device will NOT be deleted.")
            },
            dismissButton = { TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") } },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = StatusCrimson),
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteAccount()
                    }
                ) { Text("Delete Account") }
            }
        )
    }
}

@Composable
private fun ProfileActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    testTag: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(icon, contentDescription = title, tint = tint, modifier = Modifier.size(22.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = tint)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}
