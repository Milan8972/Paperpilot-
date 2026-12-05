package com.example.paperpilot.ui.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.paperpilot.data.local.LocalDocumentEntity

@Composable
fun DocumentSelectorChips(
    label: String,
    documents: List<LocalDocumentEntity>,
    selectedPath: String?,
    onSelect: (LocalDocumentEntity) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
        if (documents.isEmpty()) {
            Text(
                "No PDFs in workspace yet. Open or scan a PDF from Home.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(documents, key = { it.filePath }) { doc ->
                    FilterChip(
                        selected = doc.filePath == selectedPath,
                        onClick = { onSelect(doc) },
                        label = {
                            Text(
                                "${doc.displayName} (${doc.pageCount}p)",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    )
                }
            }
        }
    }
}
