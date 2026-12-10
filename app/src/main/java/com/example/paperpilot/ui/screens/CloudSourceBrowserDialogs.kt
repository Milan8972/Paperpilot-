package com.example.paperpilot.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.paperpilot.cloud.CloudFileItem
import com.example.paperpilot.cloud.CloudProviderId
import com.example.paperpilot.data.local.LocalDocumentEntity
import com.example.paperpilot.engine.PdfEngineCore
import com.example.ui.theme.StatusCrimson

@Composable
internal fun CloudFilePreviewDialog(
    item: CloudFileItem,
    supportsManagement: Boolean,
    onDismiss: () -> Unit,
    onDownloadAndOpen: (CloudFileItem) -> Unit,
    onRequestRename: (CloudFileItem) -> Unit,
    onRequestDelete: (CloudFileItem) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Filled.PictureAsPdf,
                contentDescription = null,
                tint = StatusCrimson,
                modifier = Modifier.size(28.dp)
            )
        },
        title = {
            Text(
                text = item.name,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Source: ${item.provider.displayName}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium
                )
                if (item.sizeBytes > 0L) {
                    Text(
                        text = "Size: ${PdfEngineCore.formatBytes(item.sizeBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (item.modifiedLabel.isNotBlank()) {
                    Text(
                        text = "Modified: ${item.modifiedLabel}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (item.mimeType.isNotBlank()) {
                    Text(
                        text = "Type: ${item.mimeType}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (item.senderEmail.isNotBlank()) {
                    HorizontalDivider()
                    Text("Sender: ${item.senderEmail}", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                }
                if (item.emailSubject.isNotBlank()) {
                    Text("Subject: ${item.emailSubject}", style = MaterialTheme.typography.bodySmall)
                }
                if (item.emailSnippet.isNotBlank()) {
                    Text(item.emailSnippet, style = MaterialTheme.typography.bodySmall)
                }
                if (supportsManagement) {
                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                onRequestRename(item)
                            },
                            modifier = Modifier.weight(1f).testTag("cloud_preview_rename")
                        ) {
                            Icon(Icons.Filled.DriveFileRenameOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Rename")
                        }
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                onRequestDelete(item)
                            },
                            modifier = Modifier.weight(1f).testTag("cloud_preview_delete")
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = null, tint = StatusCrimson, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Delete", color = StatusCrimson)
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        },
        confirmButton = {
            Button(
                onClick = {
                    onDismiss()
                    onDownloadAndOpen(item)
                },
                modifier = Modifier.testTag("cloud_preview_open_button")
            ) {
                Icon(Icons.Filled.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("Download & Open")
            }
        }
    )
}

@Composable
internal fun CloudUploadPickerDialog(
    provider: CloudProviderId,
    currentFolderLabel: String,
    localDocuments: List<LocalDocumentEntity>,
    onDismiss: () -> Unit,
    onSelectDocument: (LocalDocumentEntity) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Upload PDF to ${provider.displayName}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Destination: $currentFolderLabel",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (localDocuments.isEmpty()) {
                    Text(
                        "No local PDFs available in your workspace yet. Open or create a PDF first.",
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.height(260.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(localDocuments, key = { it.filePath }) { doc ->
                            OutlinedButton(
                                onClick = { onSelectDocument(doc) },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        text = doc.displayName,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = PdfEngineCore.formatBytes(doc.fileSizeBytes),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
internal fun CloudCreateFolderDialog(
    provider: CloudProviderId,
    onDismiss: () -> Unit,
    onCreate: (String) -> Unit
) {
    var folderName by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.CreateNewFolder, contentDescription = null) },
        title = { Text("New Folder in ${provider.displayName}") },
        text = {
            OutlinedTextField(
                value = folderName,
                onValueChange = { folderName = it },
                label = { Text("Folder name") },
                placeholder = { Text("e.g. Contracts 2026") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("cloud_new_folder_input")
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        confirmButton = {
            Button(
                onClick = { onCreate(folderName.trim()) },
                enabled = folderName.trim().isNotEmpty(),
                modifier = Modifier.testTag("cloud_new_folder_confirm")
            ) {
                Text("Create")
            }
        }
    )
}

@Composable
internal fun CloudRenameItemDialog(
    item: CloudFileItem,
    onDismiss: () -> Unit,
    onConfirmRename: (String) -> Unit
) {
    var newName by remember(item.id) { mutableStateOf(item.name) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.DriveFileRenameOutline, contentDescription = null) },
        title = { Text("Rename ${if (item.isFolder) "Folder" else "File"}") },
        text = {
            OutlinedTextField(
                value = newName,
                onValueChange = { newName = it },
                label = { Text("New name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("cloud_rename_input")
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        confirmButton = {
            Button(
                onClick = { onConfirmRename(newName.trim()) },
                enabled = newName.trim().isNotEmpty() && newName.trim() != item.name,
                modifier = Modifier.testTag("cloud_rename_confirm")
            ) {
                Text("Rename")
            }
        }
    )
}

@Composable
internal fun CloudDeleteConfirmDialog(
    provider: CloudProviderId,
    items: List<CloudFileItem>,
    onDismiss: () -> Unit,
    onConfirmDelete: () -> Unit
) {
    val summary = if (items.size == 1) {
        "'${items.first().name}'"
    } else {
        "${items.size} selected item(s)"
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Filled.Delete, contentDescription = null, tint = StatusCrimson) },
        title = { Text("Delete from ${provider.displayName}?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Are you sure you want to delete $summary from ${provider.displayName}?",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "This action removes the cloud item from your account. Local copies already saved on this device are not affected.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        confirmButton = {
            Button(
                onClick = onConfirmDelete,
                colors = ButtonDefaults.buttonColors(containerColor = StatusCrimson),
                modifier = Modifier.testTag("cloud_delete_confirm")
            ) {
                Text("Delete")
            }
        }
    )
}
