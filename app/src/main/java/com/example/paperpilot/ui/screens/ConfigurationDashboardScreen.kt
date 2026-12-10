package com.example.paperpilot.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.paperpilot.config.ConfigStatus
import com.example.paperpilot.config.ConfigurationManager
import com.example.paperpilot.config.ConfigurationReport
import com.example.paperpilot.config.EnvChecklistEntry
import com.example.paperpilot.config.IntegrationConfigItem
import com.example.ui.theme.PaperIndigo
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusCrimson
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.ToolCyan
import kotlinx.coroutines.launch

/**
 * Read-only Configuration & Credentials Diagnostics Dashboard for Mr PaperPilot.
 * Auto-detects Android package identity, live signing SHA-1/SHA-256, Firebase configuration,
 * Cloud OAuth PKCE client status, AdMob test/production mode, and runs live connection checks.
 * Never embeds or requests confidential secrets inside the APK.
 */
@Composable
fun ConfigurationDashboardScreen(
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val configManager = remember(context) { ConfigurationManager(context) }

    var report by remember { mutableStateOf(configManager.inspectStaticConfiguration()) }
    var isRunningChecks by remember { mutableStateOf(false) }
    val expandedIntegrations = remember { mutableStateMapOf<String, Boolean>() }

    fun copyToClipboard(label: String, text: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, text))
        onShowMessage("Copied $label to clipboard.")
    }

    fun triggerLiveChecks() {
        if (isRunningChecks) return
        scope.launch {
            isRunningChecks = true
            report = configManager.runLiveConnectionTests()
            isRunningChecks = false
            onShowMessage(
                "Live checks finished: ${report.verifiedLiveCount} verified, " +
                    "${report.missingCount} missing, ${report.invalidCount} invalid."
            )
        }
    }

    LaunchedEffect(Unit) {
        isRunningChecks = true
        report = configManager.runLiveConnectionTests()
        isRunningChecks = false
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("configuration_dashboard_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("config_dashboard_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Configuration & Credentials",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Auto-detected Firebase, signing, OAuth PKCE & AdMob status",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = {
                        copyToClipboard("Configuration Report", configManager.buildPlainTextReport(report))
                    },
                    modifier = Modifier.testTag("config_copy_report_button")
                ) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = "Copy configuration report")
                }
            }
        }

        // Status Summary + Run Live Checks
        item {
            ConfigurationSummaryCard(
                report = report,
                isRunningChecks = isRunningChecks,
                onRunChecks = { triggerLiveChecks() }
            )
        }

        // App Identity, Signing SHA-1 / SHA-256 & Permissions
        item {
            AppIdentityCard(
                report = report,
                onCopy = { label, value -> copyToClipboard(label, value) }
            )
        }

        // Environment Variable Inventory Checklist
        item {
            EnvChecklistCard(entries = report.checklist)
        }

        // Section Heading for Detailed Integrations
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Filled.Security, contentDescription = null, tint = PaperIndigo, modifier = Modifier.size(20.dp))
                Text(
                    "Integration Diagnostics & Setup Guides",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        items(report.integrations, key = { it.id }) { item ->
            val expanded = expandedIntegrations[item.id] ?: (item.status == ConfigStatus.MISSING || item.status == ConfigStatus.INVALID)
            IntegrationDiagnosticCard(
                item = item,
                expanded = expanded,
                onToggleExpand = { expandedIntegrations[item.id] = !expanded },
                onCopyRedirect = { copyToClipboard("${item.name} Redirect URI", item.redirectUri) }
            )
        }
    }
}

@Composable
private fun ConfigurationSummaryCard(
    report: ConfigurationReport,
    isRunningChecks: Boolean,
    onRunChecks: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().testTag("config_summary_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatusMetricPill("Configured", report.configuredCount, StatusEmerald, Modifier.weight(1f))
                StatusMetricPill("Test Mode", report.testModeCount, StatusAmber, Modifier.weight(1f))
                StatusMetricPill("Missing", report.missingCount, PaperIndigo, Modifier.weight(1f))
                StatusMetricPill("Invalid", report.invalidCount, StatusCrimson, Modifier.weight(1f))
            }

            Text(
                text = "Guest Mode (5 essential tools) and all on-device PDF processing stay 100% operational even when optional cloud OAuth keys are missing. Confidential secrets are never embedded in the APK.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Button(
                onClick = onRunChecks,
                enabled = !isRunningChecks,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("config_run_checks_button")
            ) {
                if (isRunningChecks) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Running Live Connection Checks…")
                } else {
                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Run Live Connection Checks (${report.verifiedLiveCount} Verified)")
                }
            }
        }
    }
}

@Composable
private fun StatusMetricPill(
    label: String,
    count: Int,
    color: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = color.copy(alpha = 0.12f),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = color
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun AppIdentityCard(
    report: ConfigurationReport,
    onCopy: (String, String) -> Unit
) {
    val id = report.identity
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().testTag("config_identity_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.Fingerprint, contentDescription = null, tint = PaperIndigo, modifier = Modifier.size(20.dp))
                Text("Detected App Identity & Signing", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            IdentityRow("Package Name", id.packageName, onCopy = { onCopy("Package Name", id.packageName) })
            IdentityRow("Version / SDK", "v${id.versionName} (code ${id.versionCode}) • minSdk ${id.minSdk} / targetSdk ${id.targetSdk}")
            IdentityRow("OAuth Redirect Base", id.oauthRedirectBase, onCopy = { onCopy("OAuth Redirect Base", id.oauthRedirectBase) })
            IdentityRow("Firebase Project ID", id.firebaseProjectId.ifBlank { "Not detected" })
            IdentityRow("Firestore Named DB", id.firestoreDatabaseId.ifBlank { "Not detected" })
            IdentityRow("App Check (reCAPTCHA)", if (id.appCheckConfigured) "Configured" else "Missing")
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            IdentityRow("APK Signing SHA-1", id.signingSha1, monospace = true, onCopy = { onCopy("SHA-1", id.signingSha1) })
            IdentityRow("APK Signing SHA-256", id.signingSha256, monospace = true, onCopy = { onCopy("SHA-256", id.signingSha256) })
            if (id.missingRuntimePermissions.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text(
                    "Optional Runtime Permissions Not Yet Granted:",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = StatusAmber
                )
                id.missingRuntimePermissions.forEach { perm ->
                    Text("• $perm", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun IdentityRow(
    label: String,
    value: String,
    monospace: Boolean = false,
    onCopy: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                text = value,
                style = MaterialTheme.typography.bodySmall,
                fontFamily = if (monospace) FontFamily.Monospace else FontFamily.Default,
                fontWeight = FontWeight.Medium
            )
        }
        if (onCopy != null) {
            IconButton(onClick = onCopy) {
                Icon(Icons.Filled.ContentCopy, contentDescription = "Copy $label", modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun EnvChecklistCard(entries: List<EnvChecklistEntry>) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().testTag("config_env_checklist_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.Key, contentDescription = null, tint = PaperIndigo, modifier = Modifier.size(20.dp))
                Text("Credential & Environment Checklist", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            entries.forEachIndexed { index, entry ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = entry.variableName,
                            style = MaterialTheme.typography.labelLarge,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        StatusBadge(entry.status)
                    }
                    Text(
                        text = "Value: ${entry.maskedValue} • Storage: ${entry.storageTarget}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Source: ${entry.sourceCodeLocation}",
                        style = MaterialTheme.typography.labelSmall,
                        color = PaperIndigo
                    )
                    Text(
                        text = entry.summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun IntegrationDiagnosticCard(
    item: IntegrationConfigItem,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onCopyRedirect: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().testTag("config_integration_${item.id}")
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                StatusIcon(item.status)
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(item.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        StatusBadge(item.status)
                        if (item.connectionVerified) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = StatusEmerald.copy(alpha = 0.14f)
                            ) {
                                Text(
                                    "Live Verified",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StatusEmerald,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = if (expanded) "Collapse details" else "Expand details"
                )
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = item.liveCheckSummary,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(10.dp)
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    DetailLine("Credential Type", item.credentialType)
                    DetailLine("Environment / File", item.envVarName)
                    DetailLine("Source Location", item.sourceCodeLocation)
                    DetailLine("Provider Console", item.providerConsole)
                    DetailLine("Storage Target", item.storageLocation)
                    DetailLine("Redirect URI", item.redirectUri)
                    if (item.redirectUri.startsWith("com.")) {
                        OutlinedButton(
                            onClick = onCopyRedirect,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copy Redirect URI")
                        }
                    }
                    if (item.scopes.isNotEmpty()) {
                        DetailLine("Scopes / Capabilities", item.scopes.joinToString("\n• ", prefix = "• "))
                    }
                    if (item.missingPermissions.isNotEmpty()) {
                        DetailLine("Missing Permissions", item.missingPermissions.joinToString(", "))
                    }
                    Text("Setup Steps", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                    item.setupSteps.forEachIndexed { idx, step ->
                        Text(
                            "${idx + 1}. $step",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = StatusEmerald.copy(alpha = 0.08f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(Icons.Filled.VerifiedUser, contentDescription = null, tint = StatusEmerald, modifier = Modifier.size(16.dp))
                            Text(
                                text = "Offline / Guest Mode: ${item.guestFallbackNote}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun StatusBadge(status: ConfigStatus) {
    val color = statusColor(status)
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = color.copy(alpha = 0.14f)
    ) {
        Text(
            text = status.label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = color,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

@Composable
private fun StatusIcon(status: ConfigStatus) {
    val (icon, color) = when (status) {
        ConfigStatus.CONFIGURED -> Icons.Filled.CheckCircle to StatusEmerald
        ConfigStatus.TEST_MODE -> Icons.Filled.Warning to StatusAmber
        ConfigStatus.MISSING -> Icons.Filled.Info to PaperIndigo
        ConfigStatus.INVALID -> Icons.Filled.Error to StatusCrimson
        ConfigStatus.BACKEND_ONLY_NOT_REQUIRED -> Icons.Filled.Security to ToolCyan
    }
    Icon(icon, contentDescription = status.label, tint = color, modifier = Modifier.size(22.dp))
}

private fun statusColor(status: ConfigStatus): Color = when (status) {
    ConfigStatus.CONFIGURED -> StatusEmerald
    ConfigStatus.TEST_MODE -> StatusAmber
    ConfigStatus.MISSING -> PaperIndigo
    ConfigStatus.INVALID -> StatusCrimson
    ConfigStatus.BACKEND_ONLY_NOT_REQUIRED -> ToolCyan
}
