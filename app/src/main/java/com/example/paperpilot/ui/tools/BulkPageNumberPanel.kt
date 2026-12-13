package com.example.paperpilot.ui.tools

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrandingWatermark
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.paperpilot.engine.BulkPageNumberEngine
import com.example.paperpilot.engine.PageNumberConfig
import com.example.paperpilot.engine.PageNumberFormat
import com.example.paperpilot.engine.PageNumberPosition
import com.example.paperpilot.engine.PageNumberScope
import com.example.ui.theme.PaperIndigo
import com.example.ui.theme.StatusEmerald

private val PageNumberColorPresets: List<Pair<String, Color>> = listOf(
    "Charcoal" to Color(0xFF1F2937),
    "Indigo" to Color(0xFF4F46E5),
    "Royal Blue" to Color(0xFF1D4ED8),
    "Slate" to Color(0xFF64748B),
    "Crimson" to Color(0xFFDC2626),
    "Emerald" to Color(0xFF059669)
)

/**
 * Dedicated Bulk Page Number configuration panel, cleanly separated from Watermark controls.
 * Supports All Pages, Custom Page Range (From / To), and Selected Pages with real-time
 * validation against [totalPages], live page preview, and single-pass batch application.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BulkPageNumberSection(
    totalPages: Int,
    isProcessing: Boolean = false,
    statusMessage: String? = null,
    statusIsError: Boolean = false,
    onApplyBulkPageNumbers: (PageNumberConfig) -> Unit,
    modifier: Modifier = Modifier
) {
    val safeTotalPages = totalPages.coerceAtLeast(1)

    var scope by remember { mutableStateOf(PageNumberScope.ALL_PAGES) }
    var fromPageInput by remember(safeTotalPages) { mutableStateOf("1") }
    var toPageInput by remember(safeTotalPages) { mutableStateOf(safeTotalPages.toString()) }
    var selectedPagesInput by remember(safeTotalPages) { mutableStateOf("1") }
    var selectedPagesSet by remember(safeTotalPages) { mutableStateOf(setOf(1)) }
    var selectedPagesParseError by remember { mutableStateOf<String?>(null) }

    var startingNumberInput by remember { mutableStateOf("1") }
    var format by remember { mutableStateOf(PageNumberFormat.PAGE_N_OF_TOTAL) }
    var prefix by remember { mutableStateOf("") }
    var suffix by remember { mutableStateOf("") }
    var position by remember { mutableStateOf(PageNumberPosition.BOTTOM_CENTER) }
    var fontSizePt by remember { mutableFloatStateOf(11f) }
    var marginPt by remember { mutableFloatStateOf(28f) }
    var selectedColorIdx by remember { mutableIntStateOf(0) }

    LaunchedEffect(safeTotalPages) {
        if (toPageInput.toIntOrNull() == null || (toPageInput.toIntOrNull() ?: 0) > safeTotalPages) {
            toPageInput = safeTotalPages.toString()
        }
        selectedPagesSet = selectedPagesSet.filter { it in 1..safeTotalPages }.ifEmpty { setOf(1) }.toSet()
    }

    val fromInt = fromPageInput.trim().toIntOrNull()
    val toInt = toPageInput.trim().toIntOrNull()
    val startInt = startingNumberInput.trim().toIntOrNull()

    val numericInputError: String? = when {
        startInt == null -> "Enter a valid Starting Number (0 or higher)."
        scope == PageNumberScope.CUSTOM_RANGE && fromInt == null -> "Enter a valid From Page number."
        scope == PageNumberScope.CUSTOM_RANGE && toInt == null -> "Enter a valid To Page number."
        scope == PageNumberScope.SELECTED_PAGES && selectedPagesParseError != null -> selectedPagesParseError
        else -> null
    }

    val currentConfig = PageNumberConfig(
        scope = scope,
        fromPage = fromInt ?: 0,
        toPage = toInt ?: 0,
        selectedPages = selectedPagesSet,
        startingNumber = startInt ?: -1,
        format = format,
        prefix = prefix,
        suffix = suffix,
        position = position,
        fontSizePt = fontSizePt,
        textColorArgb = PageNumberColorPresets[selectedColorIdx].second.toArgb(),
        marginPt = marginPt
    )

    val validation = remember(currentConfig, totalPages, numericInputError) {
        if (numericInputError != null) {
            com.example.paperpilot.engine.PageRangeValidationResult(
                isValid = false,
                errorMessage = numericInputError
            )
        } else {
            BulkPageNumberEngine.validateAndResolvePages(currentConfig, totalPages)
        }
    }

    val previewSampleLabel = remember(currentConfig, validation, safeTotalPages) {
        val count = if (validation.isValid && validation.targetPages.isNotEmpty()) {
            validation.targetPages.size
        } else {
            safeTotalPages
        }
        BulkPageNumberEngine.formatPageLabel(
            config = currentConfig.copy(startingNumber = (startInt ?: 1).coerceAtLeast(0)),
            sequenceIndexZeroBased = 0,
            totalTargetPages = count,
            totalDocumentPages = safeTotalPages
        )
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Section Header + Document Page Count Pill
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.FormatListNumbered,
                    contentDescription = "Bulk Page Numbering",
                    tint = PaperIndigo
                )
                Text(
                    text = "Bulk Page Numbering",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Text(
                    text = if (totalPages == 1) "1 page" else "$totalPages pages",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                        .testTag("page_num_total_pages_badge")
                )
            }
        }

        // 1. APPLY TO
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "1. Apply To",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                PageNumberScope.entries.forEach { option ->
                    val tag = when (option) {
                        PageNumberScope.ALL_PAGES -> "page_num_scope_all"
                        PageNumberScope.CUSTOM_RANGE -> "page_num_scope_range"
                        PageNumberScope.SELECTED_PAGES -> "page_num_scope_selected"
                    }
                    FilterChip(
                        selected = scope == option,
                        onClick = { scope = option },
                        label = { Text(option.label) },
                        modifier = Modifier.testTag(tag)
                    )
                }
            }
        }

        // 2. PAGE RANGE
        if (scope == PageNumberScope.CUSTOM_RANGE) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "2. Page Range (1 – $safeTotalPages)",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = fromPageInput,
                        onValueChange = { raw ->
                            fromPageInput = raw.filter { it.isDigit() }.take(5)
                        },
                        label = { Text("From Page") },
                        singleLine = true,
                        isError = !validation.isValid,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("page_num_from_input")
                    )
                    OutlinedTextField(
                        value = toPageInput,
                        onValueChange = { raw ->
                            toPageInput = raw.filter { it.isDigit() }.take(5)
                        },
                        label = { Text("To Page") },
                        singleLine = true,
                        isError = !validation.isValid,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("page_num_to_input")
                    )
                }
            }
        } else if (scope == PageNumberScope.SELECTED_PAGES) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "2. Select Pages (1 – $safeTotalPages)",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                OutlinedTextField(
                    value = selectedPagesInput,
                    onValueChange = { raw ->
                        selectedPagesInput = raw
                        val (parsed, err) = BulkPageNumberEngine.parseSelectedPagesExpression(raw, totalPages)
                        selectedPagesParseError = err
                        if (err == null) {
                            selectedPagesSet = parsed
                        }
                    },
                    label = { Text("Pages (e.g. 1, 3, 5-8)") },
                    singleLine = true,
                    isError = !validation.isValid,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("page_num_selected_input")
                )
                // Quick selection helpers
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FilterChip(
                        selected = false,
                        onClick = {
                            val odd = (1..safeTotalPages).filter { it % 2 == 1 }.toSet()
                            selectedPagesSet = odd
                            selectedPagesInput = odd.sorted().joinToString(", ")
                            selectedPagesParseError = null
                        },
                        label = { Text("Odd Pages") },
                        modifier = Modifier.testTag("page_num_select_odd")
                    )
                    FilterChip(
                        selected = false,
                        onClick = {
                            val even = (1..safeTotalPages).filter { it % 2 == 0 }.toSet()
                            selectedPagesSet = even
                            selectedPagesInput = even.sorted().joinToString(", ")
                            selectedPagesParseError = null
                        },
                        label = { Text("Even Pages") },
                        modifier = Modifier.testTag("page_num_select_even")
                    )
                    FilterChip(
                        selected = false,
                        onClick = {
                            val skipCover = if (safeTotalPages > 1) (2..safeTotalPages).toSet() else setOf(1)
                            selectedPagesSet = skipCover
                            selectedPagesInput = if (safeTotalPages > 1) "2-$safeTotalPages" else "1"
                            selectedPagesParseError = null
                        },
                        label = { Text("Skip Cover") },
                        modifier = Modifier.testTag("page_num_select_skip_cover")
                    )
                }
                // Tappable page chips for compact multi-page PDFs
                if (safeTotalPages <= 24) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        for (p in 1..safeTotalPages) {
                            val isSelected = p in selectedPagesSet
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    val next = if (isSelected) selectedPagesSet - p else selectedPagesSet + p
                                    selectedPagesSet = next
                                    selectedPagesInput = next.sorted().joinToString(", ")
                                    selectedPagesParseError = null
                                },
                                label = { Text("$p") },
                                modifier = Modifier.testTag("page_num_chip_$p")
                            )
                        }
                    }
                }
            }
        }

        // Validation error callout
        if (!validation.isValid && validation.errorMessage != null) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("page_num_validation_error")
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.ErrorOutline,
                        contentDescription = "Validation error",
                        tint = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = validation.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // 3. NUMBERING CONFIGURATION
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "3. Numbering",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = startingNumberInput,
                    onValueChange = { raw -> startingNumberInput = raw.filter { it.isDigit() }.take(5) },
                    label = { Text("Start #") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .weight(0.85f)
                        .testTag("page_num_start_input")
                )
                OutlinedTextField(
                    value = prefix,
                    onValueChange = { prefix = it.take(24) },
                    label = { Text("Prefix") },
                    placeholder = { Text("e.g. Ch. ") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("page_num_prefix_input")
                )
                OutlinedTextField(
                    value = suffix,
                    onValueChange = { suffix = it.take(24) },
                    label = { Text("Suffix") },
                    placeholder = { Text("e.g.  - Draft") },
                    singleLine = true,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("page_num_suffix_input")
                )
            }

            Text(
                text = "Number Format",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                PageNumberFormat.entries.forEach { fmt ->
                    FilterChip(
                        selected = format == fmt,
                        onClick = { format = fmt },
                        label = { Text(fmt.label) },
                        modifier = Modifier.testTag("page_num_format_${fmt.name.lowercase()}")
                    )
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // 4. POSITION (6-POINT GRID)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = "4. Position",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
            val topPositions = listOf(
                PageNumberPosition.TOP_LEFT,
                PageNumberPosition.TOP_CENTER,
                PageNumberPosition.TOP_RIGHT
            )
            val bottomPositions = listOf(
                PageNumberPosition.BOTTOM_LEFT,
                PageNumberPosition.BOTTOM_CENTER,
                PageNumberPosition.BOTTOM_RIGHT
            )
            listOf(topPositions, bottomPositions).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowItems.forEach { pos ->
                        val isSelected = position == pos
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            border = BorderStroke(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected) PaperIndigo else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { position = pos }
                                .testTag("page_num_pos_${pos.name.lowercase()}")
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp)) {
                                Text(
                                    text = pos.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) PaperIndigo else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // 5. APPEARANCE + LIVE PREVIEW
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                text = "5. Appearance & Live Preview",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1.25f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Font Size: ${fontSizePt.toInt()} pt",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Slider(
                        value = fontSizePt,
                        onValueChange = { fontSizePt = it },
                        valueRange = 8f..28f,
                        modifier = Modifier.testTag("page_num_font_size_slider")
                    )

                    Text(
                        text = "Margin: ${marginPt.toInt()} pt",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Slider(
                        value = marginPt,
                        onValueChange = { marginPt = it },
                        valueRange = 12f..72f,
                        modifier = Modifier.testTag("page_num_margin_slider")
                    )

                    Text(
                        text = "Text Color",
                        style = MaterialTheme.typography.labelMedium
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        PageNumberColorPresets.forEachIndexed { idx, (_, swatch) ->
                            val selected = selectedColorIdx == idx
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(swatch)
                                    .border(
                                        width = if (selected) 2.5.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.onSurface else Color.White.copy(alpha = 0.7f),
                                        shape = CircleShape
                                    )
                                    .clickable { selectedColorIdx = idx }
                                    .testTag("page_num_color_$idx")
                            ) {
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Filled.Check,
                                        contentDescription = "Selected color",
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Miniature live page preview
                PageNumberLivePreviewCard(
                    sampleLabel = previewSampleLabel,
                    position = position,
                    textColor = PageNumberColorPresets[selectedColorIdx].second,
                    fontSizePt = fontSizePt,
                    marginPt = marginPt,
                    modifier = Modifier
                        .weight(0.85f)
                        .height(176.dp)
                        .testTag("page_num_preview_card")
                )
            }

            // Summary strip showing exact batch target
            if (validation.isValid) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Ready to number ${validation.targetPages.size} page(s) · First label: \"$previewSampleLabel\" at ${position.label}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                            .testTag("page_num_summary_text")
                    )
                }
            }
        }

        if (isProcessing) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        if (!statusMessage.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (statusIsError) MaterialTheme.colorScheme.errorContainer else StatusEmerald.copy(alpha = 0.14f),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("page_num_status_banner")
            ) {
                Row(
                    modifier = Modifier.padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (statusIsError) Icons.Filled.ErrorOutline else Icons.Filled.CheckCircle,
                        contentDescription = null,
                        tint = if (statusIsError) MaterialTheme.colorScheme.error else StatusEmerald,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = statusMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (statusIsError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        // 6. APPLY ACTIONS
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val primaryLabel = if (scope == PageNumberScope.ALL_PAGES) {
                "Apply to All Pages ($safeTotalPages)"
            } else {
                "Apply to Selected Range (${validation.targetPages.size})"
            }

            Button(
                onClick = { onApplyBulkPageNumbers(currentConfig) },
                enabled = validation.isValid && !isProcessing,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("apply_page_numbers_primary_button")
            ) {
                Icon(Icons.Filled.FormatListNumbered, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(primaryLabel, fontWeight = FontWeight.SemiBold)
            }

            if (scope != PageNumberScope.ALL_PAGES) {
                val allPagesConfig = currentConfig.copy(
                    scope = PageNumberScope.ALL_PAGES,
                    fromPage = 1,
                    toPage = safeTotalPages
                )
                val allValid = BulkPageNumberEngine.validateAndResolvePages(allPagesConfig, totalPages).isValid && startInt != null
                OutlinedButton(
                    onClick = { onApplyBulkPageNumbers(allPagesConfig) },
                    enabled = allValid && !isProcessing,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("apply_page_numbers_all_button")
                ) {
                    Text("Apply to All Pages ($safeTotalPages)")
                }
            }
        }
    }
}

@Composable
private fun PageNumberLivePreviewCard(
    sampleLabel: String,
    position: PageNumberPosition,
    textColor: Color,
    fontSizePt: Float,
    marginPt: Float,
    modifier: Modifier = Modifier
) {
    val alignment = when (position) {
        PageNumberPosition.TOP_LEFT -> Alignment.TopStart
        PageNumberPosition.TOP_CENTER -> Alignment.TopCenter
        PageNumberPosition.TOP_RIGHT -> Alignment.TopEnd
        PageNumberPosition.BOTTOM_LEFT -> Alignment.BottomStart
        PageNumberPosition.BOTTOM_CENTER -> Alignment.BottomCenter
        PageNumberPosition.BOTTOM_RIGHT -> Alignment.BottomEnd
    }
    val previewPad = (marginPt / 5.5f).coerceIn(4f, 16.dp.value).dp
    val previewFontSp = (fontSizePt * 0.78f).coerceIn(8f, 16f).sp

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = Color.White,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 1.dp,
        modifier = modifier
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Subtle mock page content lines so user sees margin separation clearly
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp, vertical = 32.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                repeat(6) { idx ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(if (idx == 5) 0.55f else if (idx == 0) 0.72f else 0.94f)
                            .height(if (idx == 0) 6.dp else 4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(Color(0xFFE2E8F0))
                    )
                }
            }

            // Positioned live page number label
            Box(
                contentAlignment = alignment,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(previewPad)
            ) {
                Text(
                    text = sampleLabel,
                    color = textColor,
                    fontSize = previewFontSp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("page_num_preview_label")
                )
            }
        }
    }
}

/**
 * Unified Watermark & Page Number panel that keeps Bulk Page Numbering cleanly separated
 * from Watermark, Headers/Footers, Bates, and Page Style controls.
 */
@Composable
fun WatermarkAndPageNumberWorkspacePanel(
    totalPages: Int,
    initialTab: Int = 0, // 0: Page Numbers, 1: Watermark & Headers
    isProcessing: Boolean = false,
    onApplyBulkPageNumbers: (PageNumberConfig) -> Unit,
    onApplyWatermarkAndDesign: (
        watermarkText: String,
        opacity: Float,
        size: Float,
        batesPrefix: String,
        batesStart: Int,
        header: String,
        footer: String,
        border: Boolean,
        tintBg: Boolean
    ) -> Unit,
    modifier: Modifier = Modifier
) {
    var activeTab by remember(initialTab) { mutableIntStateOf(initialTab) }

    // Watermark & Headers state (kept strictly separate from Page Numbers)
    var wmText by remember { mutableStateOf("CONFIDENTIAL") }
    var wmOpacity by remember { mutableFloatStateOf(0.35f) }
    var wmSize by remember { mutableFloatStateOf(42f) }
    var batesPrefix by remember { mutableStateOf("") }
    var header by remember { mutableStateOf("") }
    var footer by remember { mutableStateOf("") }
    var border by remember { mutableStateOf(false) }
    var tintBg by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = activeTab == 0,
                onClick = { activeTab = 0 },
                leadingIcon = { Icon(Icons.Filled.FormatListNumbered, null, modifier = Modifier.size(18.dp)) },
                label = { Text("Page Numbers") },
                modifier = Modifier
                    .weight(1f)
                    .testTag("design_tab_page_numbers")
            )
            FilterChip(
                selected = activeTab == 1,
                onClick = { activeTab = 1 },
                leadingIcon = { Icon(Icons.Filled.BrandingWatermark, null, modifier = Modifier.size(18.dp)) },
                label = { Text("Watermark") },
                modifier = Modifier
                    .weight(1f)
                    .testTag("design_tab_watermark")
            )
        }

        if (activeTab == 0) {
            BulkPageNumberSection(
                totalPages = totalPages,
                isProcessing = isProcessing,
                onApplyBulkPageNumbers = onApplyBulkPageNumbers
            )
        } else {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Watermark, Headers & Page Style",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1.3f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            OutlinedTextField(
                                value = wmText,
                                onValueChange = { wmText = it },
                                label = { Text("Watermark Text") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("watermark_text_input")
                            )
                            Text("Opacity: ${(wmOpacity * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
                            Slider(value = wmOpacity, onValueChange = { wmOpacity = it }, valueRange = 0.08f..0.75f)
                            Text("Font Size: ${wmSize.toInt()} pt", style = MaterialTheme.typography.labelMedium)
                            Slider(value = wmSize, onValueChange = { wmSize = it }, valueRange = 18f..72f)
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color.White,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .weight(0.75f)
                                .height(148.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                                Text(
                                    text = wmText.ifBlank { "PREVIEW" },
                                    color = Color(0xFFDC4C5B).copy(alpha = wmOpacity),
                                    fontWeight = FontWeight.ExtraBold,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    modifier = Modifier.graphicsLayer(rotationZ = -35f)
                                )
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = header,
                            onValueChange = { header = it },
                            label = { Text("Header") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = batesPrefix,
                            onValueChange = { batesPrefix = it },
                            label = { Text("Bates Prefix") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    OutlinedTextField(
                        value = footer,
                        onValueChange = { footer = it },
                        label = { Text("Footer Text") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = border, onClick = { border = !border }, label = { Text("Page Border") })
                        FilterChip(selected = tintBg, onClick = { tintBg = !tintBg }, label = { Text("Paper Tint") })
                    }

                    Button(
                        onClick = {
                            onApplyWatermarkAndDesign(
                                wmText,
                                wmOpacity,
                                wmSize,
                                batesPrefix,
                                1,
                                header,
                                footer,
                                border,
                                tintBg
                            )
                        },
                        enabled = !isProcessing,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("apply_page_design_button")
                    ) {
                        Text("Apply Watermark & Design", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
