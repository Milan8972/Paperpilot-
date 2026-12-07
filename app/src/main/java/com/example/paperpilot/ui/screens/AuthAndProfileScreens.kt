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
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PersonOutline
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WorkspacePremium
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.paperpilot.auth.AuthUiState
import com.example.paperpilot.engine.PdfEngineCore
import com.example.paperpilot.subscription.SubscriptionUiState
import com.example.ui.theme.PaperIndigo
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusCrimson
import com.example.ui.theme.StatusEmerald

/**
 * Clean minimal Login & Create Account screen with real Google Sign-In (Credential Manager)
 * and offline Guest Mode so local PDF tools never block the user.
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
    var modeTab by remember { mutableIntStateOf(0) } // 0 = Sign In, 1 = Create Account
    var fullName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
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
                    text = "Access your workspace, sync preferences, or continue offline with all 20 local PDF tools.",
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

        // Primary Real Google Sign-In CTA
        item {
            Button(
                onClick = { activity?.let(onSignInWithGoogle) },
                enabled = !authState.isLoading && activity != null,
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
                    Text("Continue with Google", fontWeight = FontWeight.SemiBold)
                }
            }
        }

        // Status / Error Banner
        val statusMsg = authState.errorMessage ?: authState.infoMessage ?: validationNotice
        if (!statusMsg.isNullOrBlank()) {
            item {
                val isErr = authState.errorMessage != null || validationNotice != null
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isErr) StatusAmber.copy(alpha = 0.12f) else StatusEmerald.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, if (isErr) StatusAmber.copy(alpha = 0.45f) else StatusEmerald.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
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

        // Divider
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HorizontalDivider(modifier = Modifier.weight(1f))
                Text("or use email", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                HorizontalDivider(modifier = Modifier.weight(1f))
            }
        }

        // Email / Password form (honestly explains Firebase Console setup if attempted)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (modeTab == 1) {
                    OutlinedTextField(
                        value = fullName,
                        onValueChange = { fullName = it },
                        label = { Text("Full Name") },
                        leadingIcon = { Icon(Icons.Filled.PersonOutline, contentDescription = null) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().testTag("auth_name_input")
                    )
                }
                OutlinedTextField(
                    value = email,
                    onValueChange = { email = it },
                    label = { Text("Email address") },
                    leadingIcon = { Icon(Icons.Filled.Email, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("auth_email_input")
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null) },
                    trailingIcon = {
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(
                                if (passwordVisible) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                contentDescription = "Toggle password visibility"
                            )
                        }
                    },
                    visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().testTag("auth_password_input")
                )
                if (modeTab == 1) {
                    OutlinedTextField(
                        value = confirmPassword,
                        onValueChange = { confirmPassword = it },
                        label = { Text("Confirm Password") },
                        leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null) },
                        visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().testTag("auth_confirm_password_input")
                    )
                }

                OutlinedButton(
                    onClick = {
                        validationNotice = when {
                            modeTab == 1 && fullName.isBlank() -> "Enter your full name to continue."
                            email.isBlank() || !email.contains("@") -> "Enter a valid email address."
                            password.length < 6 -> "Password must be at least 6 characters."
                            modeTab == 1 && password != confirmPassword -> "Passwords do not match."
                            else -> "Google Sign-In is active out-of-the-box above. To enable Email/Password sign-in, activate the Email/Password provider in Firebase Console for this project."
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("email_auth_submit_button")
                ) {
                    Text(
                        if (modeTab == 0) "Sign In with Email" else "Create Account with Email",
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // Continue as Guest (Local Offline Mode)
        item {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextButton(
                    onClick = onContinueAsGuest,
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("continue_as_guest_button")
                ) {
                    Text(
                        "Continue as Guest (Use All Offline PDF Tools)",
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                Text(
                    "Use basic PDF viewing and local files free offline, or upgrade to PaperPilot Pro anytime.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

/**
 * Profile Screen accessed from the top-right Profile icon across Home, Create, Files, and Tools.
 * Provides account status, PaperPilot Pro membership & management, Google Sign-In / Sign Out,
 * profile name editing, local workspace stats, account deletion, and direct navigation to Settings.
 */
@Composable
fun ProfileScreen(
    authState: AuthUiState,
    subscriptionState: SubscriptionUiState = SubscriptionUiState(),
    documentCount: Int,
    totalWorkspaceBytes: Long,
    connectedCloudCount: Int = 0,
    onBack: () -> Unit,
    onOpenAuth: () -> Unit,
    onOpenProSubscription: () -> Unit = {},
    onOpenManageSubscription: () -> Unit = {},
    onOpenPreferences: () -> Unit = {},
    onOpenHelpAndSupport: () -> Unit = {},
    onOpenAboutPaperPilot: () -> Unit = {},
    onRevokeAllCloudAccounts: () -> Unit = {},
    onOpenSettings: () -> Unit,
    onUpdateDisplayName: (String) -> Unit,
    onSignOut: () -> Unit,
    onDeleteAccount: () -> Unit
) {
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
                                    text = (user?.displayName?.firstOrNull() ?: 'G').uppercase(),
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
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = if (authState.isSignedIn) StatusEmerald.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant
                            ) {
                                Text(
                                    text = if (authState.isSignedIn) "Google Account Active" else "Local Guest Mode",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (authState.isSignedIn) StatusEmerald else MaterialTheme.colorScheme.onSurfaceVariant,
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
                            Text("Sign In or Create Account", fontWeight = FontWeight.SemiBold)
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

        // PaperPilot Pro Membership Card
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (subscriptionState.hasProAccess) ProPurpleLight else MaterialTheme.colorScheme.surface
                ),
                border = BorderStroke(1.dp, if (subscriptionState.hasProAccess) ProPurpleBorder else MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth().testTag("profile_membership_card")
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                Icons.Filled.WorkspacePremium,
                                contentDescription = null,
                                tint = ProPurple,
                                modifier = Modifier.size(24.dp)
                            )
                            Column {
                                Text(
                                    text = subscriptionState.membership.planDisplayName,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Status: ${subscriptionState.effectiveState.displayLabel}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (!subscriptionState.hasProAccess) {
                            Button(
                                onClick = onOpenProSubscription,
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = ProPurple),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("profile_upgrade_pro_button")
                            ) {
                                Text("Upgrade", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = onOpenManageSubscription,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, ProPurpleBorder),
                        modifier = Modifier.fillMaxWidth().testTag("profile_manage_subscription_button")
                    ) {
                        Text(
                            text = if (subscriptionState.hasProAccess) "Manage Subscription" else "Manage / Restore Subscription",
                            color = ProPurple,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // Profile Menu Items: Account, Subscription, Preferences, Help & Support, About PaperPilot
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
                            "Sign in with Google or manage guest workspace"
                        },
                        onClick = onOpenAuth,
                        testTag = "profile_account_row"
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    ProfileActionRow(
                        icon = Icons.Filled.WorkspacePremium,
                        title = "Subscription",
                        subtitle = if (subscriptionState.hasProAccess) {
                            "${subscriptionState.membership.planDisplayName} • Active"
                        } else {
                            "Upgrade to PaperPilot Pro or restore purchases"
                        },
                        onClick = if (subscriptionState.hasProAccess) onOpenManageSubscription else onOpenProSubscription,
                        testTag = "profile_subscription_row"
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
                    if (connectedCloudCount > 0) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        ProfileActionRow(
                            icon = Icons.Filled.LinkOff,
                            title = "Revoke Connected Cloud Accounts ($connectedCloudCount)",
                            subtitle = "Disconnect Google Drive, OneDrive, Dropbox & Gmail OAuth tokens",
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
                            subtitle = "Permanently remove your Firebase account authentication",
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
                Text("This permanently deletes your PaperPilot Firebase authentication profile. Your local PDF files on this device will NOT be deleted.")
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
