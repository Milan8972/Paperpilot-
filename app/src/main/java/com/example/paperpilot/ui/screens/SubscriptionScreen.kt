package com.example.paperpilot.ui.screens

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.HeadsetMic
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.VerifiedUser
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
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.paperpilot.subscription.MembershipState
import com.example.paperpilot.subscription.ProFeaturePolicy
import com.example.paperpilot.subscription.SubscriptionPlanType
import com.example.paperpilot.subscription.SubscriptionPlanUiModel
import com.example.paperpilot.subscription.SubscriptionUiState

val ProPurple = Color(0xFF6D28D9)
val ProPurpleDeep = Color(0xFF5B21B6)
val ProPurpleLight = Color(0xFFF5F3FF)
val ProPurpleBorder = Color(0xFFDDD6FE)
val ProBadgeBg = Color(0xFFEDE9FE)
val ProGreyStrike = Color(0xFF6B7280)

private data class ProBenefitItem(
    val title: String,
    val icon: ImageVector
)

private val PaperPilotProBenefits = listOf(
    ProBenefitItem("Unlimited PDF Editing", Icons.Filled.Edit),
    ProBenefitItem("Unlimited PDF Conversion", Icons.Filled.SwapHoriz),
    ProBenefitItem("Advanced PDF Tools", Icons.Filled.Build),
    ProBenefitItem("Unlimited PDF Compression", Icons.Filled.Compress),
    ProBenefitItem("PDF OCR", Icons.Filled.DocumentScanner),
    ProBenefitItem("AI PDF Assistant", Icons.Filled.AutoAwesome),
    ProBenefitItem("Secure PDF Protection", Icons.Filled.Lock),
    ProBenefitItem("Cloud Storage", Icons.Filled.CloudDone),
    ProBenefitItem("Priority Support", Icons.Filled.HeadsetMic)
)

/**
 * PaperPilot Pro Subscription Screen:
 * - Purple & white minimal premium layout inspired by Adobe Acrobat's subscription screen
 * - NO large promotional discount banner or oversized 50% OFF heading
 * - Small grey strikethrough original price, large bold purple discounted price, small inline 50% OFF badge
 * - Live pricing, discounts, and 7-day trial strictly sourced from Google Play Billing
 */
@Composable
fun SubscriptionScreen(
    uiState: SubscriptionUiState,
    lockedFeatureTitle: String? = null,
    lockedFeatureReason: String? = null,
    isSignedIn: Boolean,
    onClose: () -> Unit,
    onSelectPlan: (SubscriptionPlanType) -> Unit,
    onRefreshCatalog: () -> Unit,
    onSubscribeClick: (Activity, SubscriptionPlanType) -> Unit,
    onRestorePurchases: () -> Unit,
    onOpenManageSubscription: () -> Unit,
    onOpenSignIn: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity
    var activeLegalDialog by remember { mutableStateOf<String?>(null) }

    BackHandler(onBack = onClose)

    LaunchedEffect(Unit) {
        if (uiState.yearlyPlan == null && uiState.monthlyPlan == null && !uiState.isLoadingCatalog) {
            onRefreshCatalog()
        }
    }

    val selectedPlanModel = uiState.activeSelectedPlanModel
    val ctaText = selectedPlanModel?.ctaButtonLabel ?: "Subscribe Now"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("paperpilot_pro_screen")
    ) {
        // Scrollable top content: Header + Benefits + Free vs Pro Comparison Table
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // A. HEADER (Clean purple brand top bar with logo, title, short description, close button)
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(ProPurpleDeep, ProPurple)
                            )
                        )
                        .padding(top = 12.dp, bottom = 22.dp, start = 20.dp, end = 12.dp)
                ) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .testTag("pro_close_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Close PaperPilot Pro",
                            tint = Color.White
                        )
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp, end = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = Color.White,
                            shadowElevation = 2.dp,
                            modifier = Modifier.size(48.dp)
                        ) {
                            Image(
                                painter = painterResource(id = R.drawable.ic_paperpilot_official),
                                contentDescription = "PaperPilot Logo",
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(6.dp)
                            )
                        }
                        Text(
                            text = "PaperPilot Pro",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        Text(
                            text = "Full access to every PDF editing, OCR, security & AI tool",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White.copy(alpha = 0.9f),
                            textAlign = TextAlign.Center
                        )

                        if (!lockedFeatureTitle.isNullOrBlank()) {
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = Color.White.copy(alpha = 0.18f),
                                modifier = Modifier.padding(top = 4.dp)
                            ) {
                                Text(
                                    text = lockedFeatureReason ?: "Unlock $lockedFeatureTitle with PaperPilot Pro",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Active Pro Banner if user already has verified Pro
            if (uiState.hasProAccess) {
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = ProPurpleLight,
                        border = BorderStroke(1.dp, ProPurpleBorder),
                        modifier = Modifier
                            .widthIn(max = 600.dp)
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 12.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Filled.VerifiedUser, contentDescription = null, tint = ProPurple)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${uiState.membership.planDisplayName} (${uiState.effectiveState.displayLabel})",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = ProPurpleDeep
                                )
                                Text(
                                    text = "All PaperPilot Pro tools are unlocked on this account.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(
                                onClick = onOpenManageSubscription,
                                modifier = Modifier.testTag("pro_manage_existing_button")
                            ) {
                                Text("Manage", color = ProPurple, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            // Status / Pending / Error Feedback Banner
            val bannerText = uiState.errorMessage ?: uiState.statusMessage
            if (!bannerText.isNullOrBlank()) {
                item {
                    val isErr = uiState.errorMessage != null || uiState.effectiveState == MembershipState.PAYMENT_FAILED
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isErr) Color(0xFFFEF2F2) else ProPurpleLight,
                        border = BorderStroke(1.dp, if (isErr) Color(0xFFFCA5A5) else ProPurpleBorder),
                        modifier = Modifier
                            .widthIn(max = 600.dp)
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 10.dp)
                            .testTag("pro_status_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Info,
                                contentDescription = null,
                                tint = if (isErr) Color(0xFFDC2626) else ProPurple,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = bannerText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            // B. PREMIUM BENEFITS (Clean purple icon list)
            item {
                Column(
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Included in PaperPilot Pro",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    PaperPilotProBenefits.chunked(3).forEach { rowItems ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowItems.forEach { benefit ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(34.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(ProPurpleLight),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = benefit.icon,
                                                contentDescription = null,
                                                tint = ProPurple,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        Text(
                                            text = benefit.title,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Medium,
                                            textAlign = TextAlign.Center,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            lineHeight = 14.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // C. FREE VS PRO COMPARISON TABLE (Inspired by reference screenshot 1)
            item {
                Column(
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Free vs PaperPilot Pro",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pro_comparison_table")
                    ) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            // Table Header
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Feature",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .weight(1.7f)
                                        .padding(horizontal = 14.dp, vertical = 12.dp)
                                )
                                Box(
                                    modifier = Modifier
                                        .weight(0.65f)
                                        .padding(vertical = 12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Free",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(0.65f)
                                        .background(ProPurpleLight)
                                        .padding(vertical = 12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Pro",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = ProPurple
                                    )
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                            ProFeaturePolicy.comparisonTableRows.forEachIndexed { idx, row ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = row.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier
                                            .weight(1.7f)
                                            .padding(horizontal = 14.dp, vertical = 10.dp)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .weight(0.65f)
                                            .padding(vertical = 10.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (row.includedInFree) {
                                            Icon(
                                                imageVector = Icons.Filled.Check,
                                                contentDescription = "Included in Free",
                                                tint = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        } else {
                                            Text(
                                                text = "—",
                                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                            )
                                        }
                                    }
                                    Box(
                                        modifier = Modifier
                                            .weight(0.65f)
                                            .background(ProPurpleLight)
                                            .padding(vertical = 10.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Check,
                                            contentDescription = "Included in Pro",
                                            tint = ProPurple,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                if (idx < ProFeaturePolicy.comparisonTableRows.lastIndex) {
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                                }
                            }
                        }
                    }
                }
            }
        }

        // D, E, F: Sticky Bottom Plan Selector + Purchase CTA + Trust Disclosures
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 10.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (uiState.isLoadingCatalog) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 14.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(color = ProPurple, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text("Loading live Google Play pricing…", style = MaterialTheme.typography.bodySmall)
                    }
                } else if (uiState.yearlyPlan == null && uiState.monthlyPlan == null) {
                    // Honest Play Billing unavailable state (NEVER hardcodes fake checkout prices)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ProPurpleLight,
                        border = BorderStroke(1.dp, ProPurpleBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Google Play Pricing Unavailable",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = ProPurpleDeep
                            )
                            Text(
                                text = uiState.catalogUnavailableReason
                                    ?: "Install PaperPilot from Google Play and connect to the internet to load verified localized subscription pricing.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedButton(
                                onClick = onRefreshCatalog,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, ProPurple),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(44.dp)
                                    .testTag("pro_refresh_pricing_button")
                            ) {
                                Icon(Icons.Filled.Refresh, contentDescription = null, tint = ProPurple, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Retry Google Play Pricing", color = ProPurple, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                } else {
                    // Subscription Plan Cards (Yearly + Monthly) — NO large promotional banner
                    uiState.yearlyPlan?.let { yearly ->
                        SubscriptionPlanCard(
                            plan = yearly,
                            selected = uiState.selectedPlan == SubscriptionPlanType.YEARLY,
                            onSelect = { onSelectPlan(SubscriptionPlanType.YEARLY) },
                            testTag = "plan_card_yearly"
                        )
                    }
                    uiState.monthlyPlan?.let { monthly ->
                        SubscriptionPlanCard(
                            plan = monthly,
                            selected = uiState.selectedPlan == SubscriptionPlanType.MONTHLY,
                            onSelect = { onSelectPlan(SubscriptionPlanType.MONTHLY) },
                            testTag = "plan_card_monthly"
                        )
                    }
                }

                // E. Primary Purchase CTA Button
                Button(
                    enabled = !uiState.isPurchaseInFlight &&
                        !uiState.isLoadingCatalog &&
                        selectedPlanModel != null &&
                        selectedPlanModel.isLivePlayCatalog &&
                        activity != null,
                    onClick = {
                        if (activity != null) {
                            onSubscribeClick(activity, uiState.selectedPlan)
                        }
                    },
                    shape = RoundedCornerShape(28.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ProPurple,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("pro_subscribe_button")
                ) {
                    if (uiState.isPurchaseInFlight) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("Verifying with Google Play…", fontWeight = FontWeight.Bold)
                    } else {
                        Text(
                            text = ctaText,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                // F. Auto-renewal & Trial Disclosure (strictly accurate to Google Play offer)
                val disclosureText = when {
                    selectedPlanModel != null && selectedPlanModel.hasEligibleFreeTrial ->
                        "${selectedPlanModel.trialDurationDays}-day free trial, then ${selectedPlanModel.postTrialPriceText ?: selectedPlanModel.formattedDiscountedPrice}. " +
                            "Billing begins ${selectedPlanModel.trialBillingStartDate ?: "when trial ends"}. " +
                            "Auto-renews ${selectedPlanModel.planType.renewalAdverb}. Cancel anytime through Google Play."
                    selectedPlanModel != null ->
                        "Secure payment through Google Play. Subscription automatically renews ${selectedPlanModel.planType.renewalAdverb} at ${selectedPlanModel.formattedDiscountedPrice} until cancelled. Cancel anytime in Google Play."
                    else ->
                        "Secure payment through Google Play. Cancel anytime through Google Play Subscriptions."
                }
                Text(
                    text = disclosureText,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    lineHeight = 15.sp
                )

                // Trust & Legal Links Row (every link functional)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (uiState.isRestoring) "Restoring…" else "Restore",
                        style = MaterialTheme.typography.labelSmall,
                        color = ProPurple,
                        fontWeight = FontWeight.SemiBold,
                        textDecoration = TextDecoration.Underline,
                        modifier = Modifier
                            .clickable(enabled = !uiState.isRestoring) { onRestorePurchases() }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                            .testTag("pro_restore_link")
                    )
                    Text("•", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (!isSignedIn) {
                        Text(
                            text = "Sign in",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textDecoration = TextDecoration.Underline,
                            modifier = Modifier
                                .clickable { onOpenSignIn() }
                                .padding(horizontal = 6.dp, vertical = 4.dp)
                                .testTag("pro_signin_link")
                        )
                        Text("•", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(
                        text = "Support",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textDecoration = TextDecoration.Underline,
                        modifier = Modifier
                            .clickable { activeLegalDialog = "support" }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                            .testTag("pro_support_link")
                    )
                    Text("•", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = "Terms",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textDecoration = TextDecoration.Underline,
                        modifier = Modifier
                            .clickable { activeLegalDialog = "terms" }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                            .testTag("pro_terms_link")
                    )
                    Text("•", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        text = "Privacy",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textDecoration = TextDecoration.Underline,
                        modifier = Modifier
                            .clickable { activeLegalDialog = "privacy" }
                            .padding(horizontal = 6.dp, vertical = 4.dp)
                            .testTag("pro_privacy_link")
                    )
                }
            }
        }
    }

    if (activeLegalDialog != null) {
        val (title, body) = when (activeLegalDialog) {
            "support" -> "PaperPilot Pro Support" to
                "Need help with your PaperPilot Pro subscription, billing, or purchase restoration?\n\n" +
                    "• Priority Support Email: support@paperpilot.app\n" +
                    "• Restore Purchases: Tap 'Restore' below or open Profile → Manage Subscription.\n" +
                    "• Refunds & Cancellations: Managed securely through Google Play Subscriptions."
            "terms" -> "Terms of Service" to
                "PaperPilot Pro subscriptions are billed through your Google Play account upon purchase confirmation.\n\n" +
                    "• Subscriptions renew automatically unless cancelled at least 24 hours before the end of the current billing period.\n" +
                    "• Cancelled subscriptions retain Pro access through the end of the already-paid period.\n" +
                    "• Free trials, when offered and eligible on Google Play, automatically convert to a paid subscription unless cancelled before the trial ends.\n" +
                    "• Expiration never deletes your local PDF documents."
            else -> "Privacy Policy" to
                "PaperPilot processes local PDF edits, merges, splits, compression, OCR, and redactions directly on your device.\n\n" +
                    "• Payment details are processed exclusively by Google Play Billing; PaperPilot never stores credit card numbers.\n" +
                    "• Purchase tokens are verified securely over HTTPS and stored only as hashed references for membership synchronization.\n" +
                    "• AI PDF Assistant sends document text only when you explicitly consent and invoke an AI action."
        }
        AlertDialog(
            onDismissRequest = { activeLegalDialog = null },
            title = { Text(title, fontWeight = FontWeight.Bold) },
            text = { Text(body, style = MaterialTheme.typography.bodySmall) },
            confirmButton = {
                TextButton(onClick = { activeLegalDialog = null }) {
                    Text("Close", color = ProPurple, fontWeight = FontWeight.SemiBold)
                }
            }
        )
    }
}

/**
 * Clean, minimal rounded plan card:
 * - Original price in small grey strikethrough (ONLY when genuine discount returned by Google Play)
 * - Discounted price in large bold purple (main visual focal point)
 * - Small inline "50% OFF" badge beside the plan (NO large promo banner)
 * - "Best Value" small pill on Yearly plan
 */
@Composable
private fun SubscriptionPlanCard(
    plan: SubscriptionPlanUiModel,
    selected: Boolean,
    onSelect: () -> Unit,
    testTag: String
) {
    val borderColor by animateColorAsState(
        targetValue = if (selected) ProPurple else MaterialTheme.colorScheme.outlineVariant,
        label = "plan_border"
    )
    val bgColor by animateColorAsState(
        targetValue = if (selected) ProPurpleLight else MaterialTheme.colorScheme.surface,
        label = "plan_bg"
    )

    Box(modifier = Modifier.fillMaxWidth()) {
        Card(
            shape = RoundedCornerShape(14.dp),
            colors = CardDefaults.cardColors(containerColor = bgColor),
            border = BorderStroke(if (selected) 2.dp else 1.dp, borderColor),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = if (plan.isBestValue) 8.dp else 0.dp)
                .clickable(onClick = onSelect)
                .testTag(testTag)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RadioButton(
                    selected = selected,
                    onClick = onSelect,
                    colors = RadioButtonDefaults.colors(
                        selectedColor = ProPurple,
                        unselectedColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                )

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = if (plan.planType == SubscriptionPlanType.YEARLY) "Yearly" else "Monthly",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        if (plan.discountPercent != null && plan.discountPercent > 0) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = ProBadgeBg
                            ) {
                                Text(
                                    text = "${plan.discountPercent}% OFF",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = ProPurple,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    // Price Row: Small grey strikethrough original + Large bold purple discounted price
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (!plan.formattedOriginalPrice.isNullOrBlank()) {
                            Text(
                                text = plan.formattedOriginalPrice,
                                style = MaterialTheme.typography.bodySmall,
                                color = ProGreyStrike,
                                textDecoration = TextDecoration.LineThrough,
                                modifier = Modifier.padding(bottom = 2.dp)
                            )
                        }
                        Text(
                            text = plan.formattedDiscountedPrice,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = ProPurple
                        )
                    }

                    val subtitleLine = when {
                        plan.hasEligibleFreeTrial -> "${plan.trialDurationDays}-day free trial • Auto-renews ${plan.planType.renewalAdverb}"
                        plan.monthlyEquivalentText != null -> "${plan.monthlyEquivalentText} • Billed annually"
                        else -> "Billed monthly • Cancel anytime"
                    }
                    Text(
                        text = subtitleLine,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (plan.isBestValue) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = ProPurple,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(end = 14.dp)
            ) {
                Text(
                    text = "Best Value",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                )
            }
        }
    }
}
