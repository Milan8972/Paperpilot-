package com.example.paperpilot.editor.ui

import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.paperpilot.domain.model.FormFieldType
import com.example.paperpilot.domain.model.FormFieldValue
import com.example.paperpilot.editor.model.EditableTextBlock
import com.example.paperpilot.engine.PageNumberConfig
import com.example.paperpilot.ui.tools.WatermarkAndPageNumberWorkspacePanel

private const val DIALOG_TAG = "PdfEditorDialogs"

@Composable
fun EditTextBlockDialog(
    block: EditableTextBlock,
    onDismiss: () -> Unit,
    onConfirm: (newText: String, hyperlinkUrl: String) -> Unit
) {
    var text by remember(block.id) { mutableStateOf(block.text) }
    var link by remember(block.id) { mutableStateOf(block.hyperlinkUrl) }

    LaunchedEffect(block.id) {
        Log.d(DIALOG_TAG, "EditTextBlockDialog composed: id=${block.id}, origin=${block.origin}, chars=${block.text.length}")
    }

    AlertDialog(
        onDismissRequest = {
            Log.d(DIALOG_TAG, "EditTextBlockDialog dismissed via outside/back: id=${block.id}")
            onDismiss()
        },
        title = { Text("Edit ${block.origin.badge}") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Text Content") },
                    minLines = 3,
                    maxLines = 7,
                    modifier = Modifier.fillMaxWidth().testTag("dialog_edit_text_input")
                )
                OutlinedTextField(
                    value = link,
                    onValueChange = { link = it },
                    label = { Text("Hyperlink URL (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("dialog_edit_link_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    Log.d(DIALOG_TAG, "EditTextBlockDialog confirm clicked: id=${block.id}, newChars=${text.length}")
                    onConfirm(text, link.trim())
                },
                enabled = text.isNotBlank(),
                modifier = Modifier.testTag("dialog_edit_text_confirm")
            ) {
                Text("Apply")
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    Log.d(DIALOG_TAG, "EditTextBlockDialog cancel clicked: id=${block.id}")
                    onDismiss()
                },
                modifier = Modifier.testTag("dialog_edit_text_cancel")
            ) {
                Text("Cancel")
            }
        }
    )
}

@Composable
fun FindAndReplaceDialog(
    onDismiss: () -> Unit,
    onReplace: (find: String, replace: String, allPages: Boolean) -> Unit
) {
    var find by remember { mutableStateOf("") }
    var replace by remember { mutableStateOf("") }
    var allPages by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Find & Replace Text") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = find,
                    onValueChange = { find = it },
                    label = { Text("Find exact text") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("find_input")
                )
                OutlinedTextField(
                    value = replace,
                    onValueChange = { replace = it },
                    label = { Text("Replace with") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("replace_input")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Search across all pages", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = allPages, onCheckedChange = { allPages = it })
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onReplace(find, replace, allPages)
                    onDismiss()
                },
                enabled = find.isNotBlank(),
                modifier = Modifier.testTag("find_replace_confirm")
            ) {
                Text("Replace")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun AnnotationNoteDialog(
    title: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var note by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                label = { Text("Comment text") },
                minLines = 2,
                maxLines = 5,
                modifier = Modifier.fillMaxWidth().testTag("annotation_note_input")
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(note.ifBlank { "Reviewer comment" })
                    onDismiss()
                },
                modifier = Modifier.testTag("annotation_note_confirm")
            ) {
                Text("Place")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun SaveAsPdfDialog(
    defaultBaseName: String,
    onDismiss: () -> Unit,
    onSaveCopyToWorkspace: (String) -> Unit,
    onExportToDeviceSaf: () -> Unit
) {
    var baseName by remember(defaultBaseName) { mutableStateOf("${defaultBaseName}_edited") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Save As PDF") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Save a verified new copy without overwriting the original file.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = baseName,
                    onValueChange = { baseName = it },
                    label = { Text("New file name (without .pdf)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("save_as_name_input")
                )
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onExportToDeviceSaf()
                    },
                    modifier = Modifier.fillMaxWidth().testTag("save_as_export_saf_button")
                ) {
                    Text("Export Active PDF to Device Storage (SAF)")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSaveCopyToWorkspace(baseName)
                    onDismiss()
                },
                enabled = baseName.isNotBlank(),
                modifier = Modifier.testTag("save_as_confirm_button")
            ) {
                Text("Save Copy")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
fun ProtectPdfDialog(
    onDismiss: () -> Unit,
    onEncrypt: (userPass: String, ownerPass: String, allowPrint: Boolean, allowCopy: Boolean, allowModify: Boolean, strong256: Boolean) -> Unit
) {
    var userPass by remember { mutableStateOf("") }
    var ownerPass by remember { mutableStateOf("") }
    var allowPrint by remember { mutableStateOf(true) }
    var allowCopy by remember { mutableStateOf(false) }
    var allowModify by remember { mutableStateOf(false) }
    var strong256 by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Encrypt PDF (AES-128)") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = userPass,
                    onValueChange = { userPass = it },
                    label = { Text("Open Password") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("protect_user_pass")
                )
                OutlinedTextField(
                    value = ownerPass,
                    onValueChange = { ownerPass = it },
                    label = { Text("Owner Password (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = allowPrint, onCheckedChange = { allowPrint = it })
                    Text("Allow printing")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = allowCopy, onCheckedChange = { allowCopy = it })
                    Text("Allow text copying")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = allowModify, onCheckedChange = { allowModify = it })
                    Text("Allow editing")
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = strong256, onCheckedChange = { strong256 = it })
                    Text("Scrub document metadata")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onEncrypt(userPass, ownerPass.ifBlank { userPass }, allowPrint, allowCopy, allowModify, strong256)
                    onDismiss()
                },
                enabled = userPass.isNotBlank(),
                modifier = Modifier.testTag("protect_confirm_button")
            ) {
                Text("Encrypt Copy")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun UnlockPdfDialog(
    onDismiss: () -> Unit,
    onUnlock: (password: String) -> Unit
) {
    var password by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Unlock Protected PDF") },
        text = {
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("Current PDF Password") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("unlock_password_input")
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    onUnlock(password)
                    onDismiss()
                },
                enabled = password.isNotBlank(),
                modifier = Modifier.testTag("unlock_confirm_button")
            ) {
                Text("Unlock")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun RedactPdfDialog(
    onDismiss: () -> Unit,
    onRedact: (terms: List<String>, scrubMetadata: Boolean) -> Unit
) {
    var rawTerms by remember { mutableStateOf("") }
    var scrub by remember { mutableStateOf(true) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Permanent Content Redaction") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Removes matched text from the PDF content stream permanently and draws opaque redaction masks.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = rawTerms,
                    onValueChange = { rawTerms = it },
                    label = { Text("Terms to redact (comma-separated)") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth().testTag("redact_terms_input")
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = scrub, onCheckedChange = { scrub = it })
                    Text("Also scrub author/document metadata")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val list = rawTerms.split(",", "\n").map { it.trim() }.filter { it.isNotEmpty() }
                    if (list.isNotEmpty()) onRedact(list, scrub)
                    onDismiss()
                },
                enabled = rawTerms.isNotBlank(),
                modifier = Modifier.testTag("redact_confirm_button")
            ) {
                Text("Redact Permanently")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun PageDesignDialog(
    totalPages: Int = 1,
    initialTab: Int = 0,
    onDismiss: () -> Unit,
    onApplyBulkPageNumbers: (PageNumberConfig) -> Unit = {},
    onApply: (watermark: String, pageNumbers: Boolean, header: String, footer: String) -> Unit,
    onApplyWatermarkFull: ((String, Float, Float, String, Int, String, String, Boolean, Boolean) -> Unit)? = null
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth(0.94f)
                .widthIn(max = 560.dp)
                .padding(vertical = 24.dp)
                .testTag("page_design_dialog")
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Watermark & Page Numbers",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.testTag("page_design_close_button")
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "Close dialog")
                    }
                }
                HorizontalDivider()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp)
                ) {
                    WatermarkAndPageNumberWorkspacePanel(
                        totalPages = totalPages.coerceAtLeast(1),
                        initialTab = initialTab,
                        onApplyBulkPageNumbers = { config ->
                            onApplyBulkPageNumbers(config)
                            onDismiss()
                        },
                        onApplyWatermarkAndDesign = { wm, opacity, size, batesPrefix, batesStart, header, footer, border, tint ->
                            if (onApplyWatermarkFull != null) {
                                onApplyWatermarkFull(wm, opacity, size, batesPrefix, batesStart, header, footer, border, tint)
                            } else {
                                onApply(wm, false, header, footer)
                            }
                            onDismiss()
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun AddFormFieldDialog(
    onDismiss: () -> Unit,
    onAddField: (name: String, type: FormFieldType, required: Boolean, defaultVal: String, options: List<String>) -> Unit
) {
    var name by remember { mutableStateOf("field_name") }
    var type by remember { mutableStateOf(FormFieldType.TEXT) }
    var required by remember { mutableStateOf(false) }
    var defaultVal by remember { mutableStateOf("") }
    var optionsRaw by remember { mutableStateOf("Option A, Option B, Option C") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Interactive AcroForm Field") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Field Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("form_field_name_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(FormFieldType.TEXT, FormFieldType.CHECKBOX, FormFieldType.DROPDOWN).forEach { ft ->
                        FilterChip(
                            selected = type == ft,
                            onClick = { type = ft },
                            label = { Text(ft.label) }
                        )
                    }
                }
                OutlinedTextField(
                    value = defaultVal,
                    onValueChange = { defaultVal = it },
                    label = { Text("Default Value") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (type == FormFieldType.DROPDOWN) {
                    OutlinedTextField(
                        value = optionsRaw,
                        onValueChange = { optionsRaw = it },
                        label = { Text("Options (comma-separated)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = required, onCheckedChange = { required = it })
                    Text("Mark field as required")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val opts = optionsRaw.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                    onAddField(name.trim(), type, required, defaultVal, opts)
                    onDismiss()
                },
                enabled = name.isNotBlank(),
                modifier = Modifier.testTag("form_field_add_confirm")
            ) {
                Text("Add Field")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun FillFormFieldsDialog(
    fields: List<FormFieldValue>,
    autoSuggestionsEnabled: Boolean = true,
    savedSuggestions: Set<String> = emptySet(),
    onRecordSuggestions: (Collection<String>) -> Unit = {},
    onDismiss: () -> Unit,
    onSaveFilledValues: (Map<String, String>) -> Unit
) {
    val values = remember(fields) {
        mutableStateMapOf<String, String>().apply {
            fields.forEach { put(it.fullyQualifiedName, it.value) }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Fill PDF Form Fields (${fields.size})") },
        text = {
            if (fields.isEmpty()) {
                Text(
                    "No AcroForm fields detected in this PDF yet. Use 'Add Form Field' first to create fillable fields.",
                    style = MaterialTheme.typography.bodyMedium
                )
            } else {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    fields.forEach { field ->
                        val currentVal = values[field.fullyQualifiedName].orEmpty()
                        OutlinedTextField(
                            value = currentVal,
                            onValueChange = { values[field.fullyQualifiedName] = it },
                            label = { Text("${field.fullyQualifiedName} (${field.fieldType})") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (autoSuggestionsEnabled && savedSuggestions.isNotEmpty()) {
                            val matches = savedSuggestions.filter { suggestion ->
                                suggestion.isNotBlank() &&
                                    !suggestion.equals(currentVal, ignoreCase = true) &&
                                    (currentVal.isBlank() || suggestion.contains(currentVal, ignoreCase = true))
                            }.take(4)
                            if (matches.isNotEmpty()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    matches.forEach { chip ->
                                        AssistChip(
                                            onClick = { values[field.fullyQualifiedName] = chip },
                                            label = { Text(chip, maxLines = 1) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (fields.isNotEmpty()) {
                Button(
                    onClick = {
                        val map = values.toMap()
                        if (autoSuggestionsEnabled) {
                            onRecordSuggestions(map.values.filter { it.isNotBlank() })
                        }
                        onSaveFilledValues(map)
                        onDismiss()
                    },
                    modifier = Modifier.testTag("form_fill_confirm")
                ) {
                    Text("Save Filled PDF")
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
fun UnsavedChangesExitDialog(
    onSaveAndExit: () -> Unit,
    onDiscardAndExit: () -> Unit,
    onCancel: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Unsaved PDF Changes", fontWeight = FontWeight.SemiBold) },
        text = { Text("You have unsaved edits in this PDF. Would you like to save your changes before leaving?") },
        confirmButton = {
            Button(onClick = onSaveAndExit, modifier = Modifier.testTag("unsaved_save_exit")) {
                Text("Save & Exit")
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onDiscardAndExit, modifier = Modifier.testTag("unsaved_discard_exit")) {
                    Text("Discard")
                }
                TextButton(onClick = onCancel) { Text("Keep Editing") }
            }
        }
    )
}
