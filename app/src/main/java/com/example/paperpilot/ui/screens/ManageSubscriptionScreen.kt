package com.example.paperpilot.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.paperpilot.subscription.MembershipState
import com.example.paperpilot.subscription.PlayPricingCalculator
import com.example.paperpilot.subscription.SubscriptionCatalogConfig
import com.example.paperpilot.subscription.SubscriptionUiState
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusCrimson
import com.example.ui.theme.StatusEmerald

/**
 * Dedicated Manage Subscription screen:
 * - Displays current plan, authoritative status across all 6 MembershipStates,
 *   renewal/expiration dates, and clear cancellation explanation
 * - Launches official Google Play Subscriptions management URL (no unauthorized local cancel)
 * - Supports Restore Purchases and Upgrading to PaperPilot Pro
 */
@Composable
fun ManageSubscriptionScreen(
    uiState: SubscriptionUiState,
    onBack: () -> Unit,
    onOpenUpgradePaywall: () -> Unit,
    onRestorePurchases: () -> Unit,
    onRefreshStatus: () -> Unit
) {
    val context = LocalContext.current
    val membership = uiState.membership
    val state = uiState.effectiveState

    BackHandler(onBack = onBack)

    val (badgeBg, badgeFg) = when (state) {
        MembershipState.PRO_ACTIVE -> StatusEmerald.copy(alpha = 0.14f) to StatusEmerald
        MembershipState.PRO_CANCELLED -> StatusAmber.copy(alpha = 0.16f) to StatusAmber
        MembershipState.PAYMENT_PENDING -> StatusAmber.copy(alpha = 0.16f) to StatusAmber
        MembershipState.PAYMENT_FAILED -> StatusCrimson.copy(alpha = 0.14f) to StatusCrimson
        MembershipState.PRO_EXPIRED -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
        MembershipState.FREE -> ProPurpleLight to ProPurple
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("manage_subscription_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("manage_sub_back")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Text(
                    text = "Manage Subscription",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onRefreshStatus, modifier = Modifier.testTag("manage_sub_refresh")) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Refresh membership status")
                }
            }
        }

        // Current Membership Summary Card
        item {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, if (uiState.hasProAccess) ProPurpleBorder else MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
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
                                imageVector = if (uiState.hasProAccess) Icons.Filled.VerifiedUser else Icons.Filled.WorkspacePremium,
                                contentDescription = null,
                                tint = ProPurple,
                                modifier = Modifier.size(28.dp)
                            )
                            Column {
                                Text(
                                    text = membership.planDisplayName,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (uiState.hasProAccess) "All premium PDF & AI tools unlocked" else "Basic PDF viewer & local tools",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Surface(shape = RoundedCornerShape(8.dp), color = badgeBg) {
                            Text(
                                text = state.displayLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = badgeFg,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    DetailLine("Membership Status", state.displayLabel)
                    if (membership.purchaseTimeMillis > 0L) {
                        DetailLine("Started On", PlayPricingCalculator.formatDateLabel(membership.purchaseTimeMillis))
                    }
                    if (membership.expirationTimeMillis > 0L) {
                        val label = when {
                            state == MembershipState.PRO_ACTIVE && membership.autoRenewing -> "Next Renewal Date"
                            state == MembershipState.PRO_CANCELLED -> "Pro Access Active Until"
                            else -> "Expired On"
                        }
                        DetailLine(label, PlayPricingCalculator.formatDateLabel(membership.expirationTimeMillis))
                    }
                    DetailLine(
                        "Auto-Renewal",
                        when {
                            state == MembershipState.PRO_ACTIVE && membership.autoRenewing -> "Enabled via Google Play"
                            state == MembershipState.PRO_CANCELLED -> "Cancelled (Active until period ends)"
                            else -> "Not active"
                        }
                    )
                    if (membership.inFreeTrial && state == MembershipState.PRO_ACTIVE) {
                        DetailLine("Trial Status", "7-Day Free Trial Active")
                    }
                }
            }
        }

        val feedback = uiState.errorMessage ?: uiState.statusMessage
        if (!feedback.isNullOrBlank()) {
            item {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = ProPurpleLight,
                    border = BorderStroke(1.dp, ProPurpleBorder),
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

        // Actions: Upgrade or Manage/Cancel via Google Play + Restore Purchases
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!uiState.hasProAccess) {
                    Button(
                        onClick = onOpenUpgradePaywall,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ProPurple),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("manage_sub_upgrade_button")
                    ) {
                        Icon(Icons.Filled.WorkspacePremium, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Upgrade to PaperPilot Pro", fontWeight = FontWeight.Bold)
                    }
                }

                Button(
                    onClick = {
                        val url = SubscriptionCatalogConfig.playStoreSubscriptionManageUrl(
                            packageName = context.packageName,
                            productId = membership.productId.ifBlank { SubscriptionCatalogConfig.PRODUCT_ID_PRO }
                        )
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                        runCatching { context.startActivity(intent) }
                    },
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (uiState.hasProAccess) ProPurple else MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = if (uiState.hasProAccess) Color.White else MaterialTheme.colorScheme.onSecondaryContainer
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("manage_sub_open_google_play_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Manage or Cancel in Google Play", fontWeight = FontWeight.SemiBold)
                }

                OutlinedButton(
                    enabled = !uiState.isRestoring,
                    onClick = onRestorePurchases,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, ProPurple),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("manage_sub_restore_button")
                ) {
                    Icon(Icons.Filled.Restore, contentDescription = null, tint = ProPurple, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (uiState.isRestoring) "Restoring Purchases…" else "Restore Purchases",
                        color = ProPurple,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        // Clear Cancellation Consequences Explanation
        item {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(Icons.Filled.Info, contentDescription = null, tint = ProPurple, modifier = Modifier.size(20.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "What happens if you cancel?",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "• Subscriptions are managed and cancelled directly in Google Play.\n" +
                                "• You keep full PaperPilot Pro access until the end of your current paid billing cycle.\n" +
                                "• After expiration, your account returns to PaperPilot Free. All your existing PDF documents, folders, and bookmarks remain safely preserved on your device.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold
        )
    }
}
