package com.example.paperpilot.ui.tools

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.paperpilot.data.local.LocalDocumentEntity
import com.example.paperpilot.ui.viewmodel.WorkspaceUiState
import com.example.ui.theme.PaperIndigo
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusEmerald

/** Tool 13: Protect PDF — AES-128 password encryption, Print/Edit/Copy permissions, Metadata scrub & Unlock */
@Composable
fun ProtectPdfTool(
    documents: List<LocalDocumentEntity>,
    defaultPath: String?,
    onProtect: (String, String, String, Boolean, Boolean, Boolean, Boolean) -> Unit,
    onUnlock: (String, String) -> Unit,
    onScrubMetadata: (String) -> Unit
) {
    var selectedDoc by remember(documents, defaultPath) {
        mutableStateOf(documents.firstOrNull { it.filePath == defaultPath } ?: documents.firstOrNull())
    }
    var userPass by remember { mutableStateOf("") }
    var confirmPass by remember { mutableStateOf("") }
    var ownerPass by remember { mutableStateOf("") }
    var allowPrint by remember { mutableStateOf(true) }
    var allowCopy by remember { mutableStateOf(false) }
    var allowModify by remember { mutableStateOf(false) }
    var scrubMeta by remember { mutableStateOf(true) }
    var unlockPass by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DocumentSelectorChips("1. Choose PDF", documents, selectedDoc?.filePath) { selectedDoc = it }

        if (selectedDoc != null) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Set a Password & Permissions", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = userPass,
                        onValueChange = { userPass = it },
                        label = { Text("Open Password (User)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = confirmPass,
                        onValueChange = { confirmPass = it },
                        label = { Text("Confirm Open Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        isError = confirmPass.isNotEmpty() && confirmPass != userPass,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = ownerPass,
                        onValueChange = { ownerPass = it },
                        label = { Text("Permissions Password (Owner, optional)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Text("Permissions", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = allowPrint, onCheckedChange = { allowPrint = it })
                        Text("Print allowed")
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = allowModify, onCheckedChange = { allowModify = it })
                        Text("Edit allowed")
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = allowCopy, onCheckedChange = { allowCopy = it })
                        Text("Copy text allowed")
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = scrubMeta, onCheckedChange = { scrubMeta = it })
                        Text("Strip Author & Sensitive Metadata")
                    }

                    Surface(color = StatusAmber.copy(alpha = 0.12f), shape = RoundedCornerShape(10.dp)) {
                        Row(modifier = Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Filled.WarningAmber, contentDescription = null, tint = StatusAmber, modifier = Modifier.size(18.dp))
                            Text(stringResource(R.string.permission_limitation_notice), style = MaterialTheme.typography.bodySmall)
                        }
                    }

                    Button(
                        onClick = { onProtect(selectedDoc!!.filePath, userPass, ownerPass, allowPrint, allowCopy, allowModify, scrubMeta) },
                        enabled = userPass.isNotEmpty() && userPass == confirmPass,
                        modifier = Modifier.fillMaxWidth().testTag("encrypt_pdf_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) { Text("Protect PDF (AES-128)") }
                }
            }

            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Unlock PDF / Scrub Metadata", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = unlockPass,
                        onValueChange = { unlockPass = it },
                        label = { Text("Password to Unlock") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { onUnlock(selectedDoc!!.filePath, unlockPass) },
                            enabled = unlockPass.isNotEmpty(),
                            modifier = Modifier.weight(1f).testTag("unlock_pdf_button")
                        ) { Text("Unlock PDF") }
                        OutlinedButton(
                            onClick = { onScrubMetadata(selectedDoc!!.filePath) },
                            modifier = Modifier.weight(1f).testTag("scrub_metadata_button")
                        ) { Text("Scrub Metadata") }
                    }
                }
            }
        }
    }
}

/** Tool 16: Compare PDFs — Reference Tool #16 with text/image change checkboxes + Change Report PDF */
@Composable
fun ComparePdfTool(
    documents: List<LocalDocumentEntity>,
    workspace: WorkspaceUiState,
    onCompare: (String, String) -> Unit,
    onOpenDocument: (String) -> Unit
) {
    var leftDoc by remember(documents) { mutableStateOf(documents.firstOrNull()) }
    var rightDoc by remember(documents) { mutableStateOf(documents.getOrNull(1) ?: documents.firstOrNull()) }
    var showTextChanges by remember { mutableStateOf(true) }
    var showImageChanges by remember { mutableStateOf(true) }
    var generateReport by remember { mutableStateOf(true) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        DocumentSelectorChips("Original PDF (Left)", documents, leftDoc?.filePath) { leftDoc = it }
        DocumentSelectorChips("Revised PDF (Right)", documents, rightDoc?.filePath) { rightDoc = it }

        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Comparison Options", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = showTextChanges, onCheckedChange = { showTextChanges = it })
                    Text("Show text changes")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = showImageChanges, onCheckedChange = { showImageChanges = it })
                    Text("Show image & visual pixel changes")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = generateReport, onCheckedChange = { generateReport = it })
                    Text("Generate Change Report PDF")
                }
                Button(
                    onClick = {
                        val l = leftDoc?.filePath ?: return@Button
                        val r = rightDoc?.filePath ?: return@Button
                        onCompare(l, r)
                    },
                    enabled = leftDoc != null && rightDoc != null,
                    modifier = Modifier.fillMaxWidth().testTag("run_compare_button"),
                    shape = RoundedCornerShape(14.dp)
                ) { Text("Compare Files") }
            }
        }

        workspace.lastComparison?.let { report ->
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Comparison Report", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("${report.leftName} (${report.leftPageCount}p)  vs  ${report.rightName} (${report.rightPageCount}p)", style = MaterialTheme.typography.bodySmall)
                    Text("Added lines: ${report.addedLines.size}  •  Removed lines: ${report.removedLines.size}", style = MaterialTheme.typography.labelLarge, color = PaperIndigo)
                    if (showImageChanges && report.pageVisualDiffPercent.isNotEmpty()) {
                        report.pageVisualDiffPercent.forEach { (pageNum, diffPct) ->
                            Text("Page ${pageNum + 1} visual pixel delta: ${"%.2f".format(diffPct)}%", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (showTextChanges) {
                        report.addedLines.take(5).forEach { line ->
                            Text("+ $line", style = MaterialTheme.typography.bodySmall, color = StatusEmerald, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        report.removedLines.take(5).forEach { line ->
                            Text("- $line", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    if (generateReport) {
                        report.reportPdf?.let { pdf ->
                            Button(onClick = { onOpenDocument(pdf.absolutePath) }) {
                                Icon(Icons.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Open Change Report PDF")
                            }
                        }
                    }
                }
            }
        }
    }
}
