package com.example.paperpilot.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.paperpilot.engine.ConversionAndImageEngine
import com.example.paperpilot.engine.PdfEngineCore
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Interactive Template Studio Editor:
 * Customize title, subtitle, body text, font family, font size, accent color, alignment,
 * and optional hero image (via zero-permission Photo Picker), then export as a real PDF or PNG/JPG.
 */
@Composable
fun TemplateStudioEditorScreen(
    preset: StudioTemplatePreset,
    onBack: () -> Unit,
    onExportedPdfReady: (File) -> Unit,
    onExportedImageReady: (File) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var heading by remember(preset.id) { mutableStateOf(preset.defaultHeading) }
    var subheading by remember(preset.id) { mutableStateOf(preset.defaultSubheading) }
    var body by remember(preset.id) { mutableStateOf(preset.defaultBody) }
    var fileName by remember(preset.id) { mutableStateOf(preset.title.replace(" ", "_")) }
    var accentColor by remember(preset.id) { mutableStateOf(Color(preset.accentHex)) }
    var selectedFont by remember { mutableStateOf("Sans") }
    var bodyFontSize by remember { mutableFloatStateOf(14f) }
    var centered by remember { mutableStateOf(preset.category in setOf("Card", "Invitation", "Certificate", "Instagram post")) }
    var embeddedImage by remember { mutableStateOf<Bitmap?>(null) }
    var imageHeightDp by remember { mutableFloatStateOf(130f) }
    var isExporting by remember { mutableStateOf(false) }

    val colorSwatches = remember {
        listOf(
            Color(0xFF1D4ED8),
            Color(0xFF0F766E),
            Color(0xFFE11D48),
            Color(0xFF7C3AED),
            Color(0xFFD97706),
            Color(0xFF111827),
            Color(0xFF059669)
        )
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                ConversionAndImageEngine.decodeUriBitmap(context, uri).onSuccess { bmp ->
                    embeddedImage?.let { if (!it.isRecycled) it.recycle() }
                    embeddedImage = bmp
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            embeddedImage?.let { if (!it.isRecycled) it.recycle() }
        }
    }

    BackHandler(onBack = onBack)

    val composeFont = when (selectedFont) {
        "Serif" -> FontFamily.Serif
        "Mono" -> FontFamily.Monospace
        else -> FontFamily.SansSerif
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("template_studio_editor_screen"),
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
                IconButton(onClick = onBack, modifier = Modifier.testTag("template_editor_back")) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(preset.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("${preset.category} Template Studio", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        // Live WYSIWYG Document Canvas Preview
        item {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                modifier = Modifier.fillMaxWidth().testTag("template_live_preview")
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(20.dp),
                    horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(accentColor)
                    )
                    embeddedImage?.takeIf { !it.isRecycled }?.let { bmp ->
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Template visual",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(imageHeightDp.dp)
                                .clip(RoundedCornerShape(10.dp))
                        )
                    }
                    Text(
                        text = heading,
                        fontFamily = composeFont,
                        fontSize = (bodyFontSize + 8f).sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = accentColor,
                        textAlign = if (centered) TextAlign.Center else TextAlign.Start,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (subheading.isNotBlank()) {
                        Text(
                            text = subheading,
                            fontFamily = composeFont,
                            fontSize = (bodyFontSize - 1f).sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFF4B5563),
                            textAlign = if (centered) TextAlign.Center else TextAlign.Start,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    Text(
                        text = body,
                        fontFamily = composeFont,
                        fontSize = bodyFontSize.sp,
                        color = Color(0xFF1F2937),
                        textAlign = if (centered) TextAlign.Center else TextAlign.Start,
                        lineHeight = (bodyFontSize * 1.45f).sp,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        // Visual Styling Controls (Color, Font, Size, Alignment, Image)
        item {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Style & Media", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(colorSwatches) { swatch ->
                            val selected = accentColor == swatch
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(swatch)
                                    .border(
                                        width = if (selected) 3.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.onBackground else Color.Transparent,
                                        shape = CircleShape
                                    )
                                    .clickable { accentColor = swatch }
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Sans", "Serif", "Mono").forEach { f ->
                            FilterChip(
                                selected = selectedFont == f,
                                onClick = { selectedFont = f },
                                label = { Text(f) }
                            )
                        }
                        FilterChip(
                            selected = centered,
                            onClick = { centered = !centered },
                            label = { Text(if (centered) "Center" else "Left") }
                        )
                    }

                    Text("Font Size: ${bodyFontSize.toInt()} pt", style = MaterialTheme.typography.labelMedium)
                    Slider(value = bodyFontSize, onValueChange = { bodyFontSize = it }, valueRange = 11f..22f)

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                photoPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                            },
                            modifier = Modifier.weight(1f).testTag("template_add_image_button")
                        ) {
                            Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (embeddedImage == null) "Add Image" else "Replace Image")
                        }
                        if (embeddedImage != null) {
                            IconButton(onClick = {
                                embeddedImage?.let { if (!it.isRecycled) it.recycle() }
                                embeddedImage = null
                            }) {
                                Icon(Icons.Filled.DeleteOutline, contentDescription = "Remove image")
                            }
                        }
                    }
                    if (embeddedImage != null) {
                        Text("Image Height: ${imageHeightDp.toInt()} dp", style = MaterialTheme.typography.labelMedium)
                        Slider(value = imageHeightDp, onValueChange = { imageHeightDp = it }, valueRange = 80f..220f)
                    }
                }
            }
        }

        // Editable Text Content
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = fileName,
                    onValueChange = { fileName = it },
                    label = { Text("Document Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("template_filename_input")
                )
                OutlinedTextField(
                    value = heading,
                    onValueChange = { heading = it },
                    label = { Text("Heading") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("template_heading_input")
                )
                OutlinedTextField(
                    value = subheading,
                    onValueChange = { subheading = it },
                    label = { Text("Subheading") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = body,
                    onValueChange = { body = it },
                    label = { Text("Body Content") },
                    minLines = 5,
                    modifier = Modifier.fillMaxWidth().testTag("template_body_input")
                )
            }
        }

        // Export Actions: Save as PDF + Export PNG Image
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    enabled = !isExporting,
                    onClick = {
                        isExporting = true
                        scope.launch {
                            val pdfFile = TemplateStudioRenderer.renderToPdf(
                                context = context,
                                baseName = fileName,
                                heading = heading,
                                subheading = subheading,
                                body = body,
                                accentArgb = accentColor.toArgb(),
                                fontName = selectedFont,
                                bodySizeSp = bodyFontSize,
                                centered = centered,
                                image = embeddedImage
                            )
                            isExporting = false
                            pdfFile?.let(onExportedPdfReady)
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).height(50.dp).testTag("template_save_pdf_button")
                ) {
                    Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Save as PDF")
                }

                OutlinedButton(
                    enabled = !isExporting,
                    onClick = {
                        isExporting = true
                        scope.launch {
                            val pngFile = TemplateStudioRenderer.renderToPng(
                                context = context,
                                baseName = fileName,
                                heading = heading,
                                subheading = subheading,
                                body = body,
                                accentArgb = accentColor.toArgb(),
                                fontName = selectedFont,
                                bodySizeSp = bodyFontSize,
                                centered = centered,
                                image = embeddedImage
                            )
                            isExporting = false
                            pngFile?.let(onExportedImageReady)
                        }
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).height(50.dp).testTag("template_export_png_button")
                ) {
                    Icon(Icons.Filled.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Export PNG")
                }
            }
        }
    }
}

object TemplateStudioRenderer {
    fun renderToBitmap(
        heading: String,
        subheading: String,
        body: String,
        accentArgb: Int,
        fontName: String,
        bodySizeSp: Float,
        centered: Boolean,
        image: Bitmap?
    ): Bitmap {
        val width = 1240
        val height = 1754
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(android.graphics.Color.WHITE)

        val typeface = when (fontName) {
            "Serif" -> Typeface.SERIF
            "Mono" -> Typeface.MONOSPACE
            else -> Typeface.SANS_SERIF
        }

        val pad = 96f
        val contentWidth = (width - pad * 2).toInt()
        var cursorY = 88f

        // Accent top bar
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentArgb }
        canvas.drawRoundRect(RectF(pad, cursorY, width - pad, cursorY + 18f), 9f, 9f, barPaint)
        cursorY += 54f

        // Optional image
        if (image != null && !image.isRecycled) {
            val targetH = 340f
            val dst = RectF(pad, cursorY, width - pad, cursorY + targetH)
            canvas.drawBitmap(image, null, dst, Paint(Paint.FILTER_BITMAP_FLAG))
            cursorY += targetH + 40f
        }

        val align = if (centered) Layout.Alignment.ALIGN_CENTER else Layout.Alignment.ALIGN_NORMAL

        fun drawParagraph(text: String, textSizePx: Float, colorInt: Int, bold: Boolean, spacingAfter: Float) {
            if (text.isBlank()) return
            val tp = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = colorInt
                textSize = textSizePx
                this.typeface = Typeface.create(typeface, if (bold) Typeface.BOLD else Typeface.NORMAL)
            }
            val layout = StaticLayout.Builder.obtain(text, 0, text.length, tp, contentWidth)
                .setAlignment(align)
                .setLineSpacing(10f, 1.15f)
                .build()
            canvas.save()
            canvas.translate(pad, cursorY)
            layout.draw(canvas)
            canvas.restore()
            cursorY += layout.height + spacingAfter
        }

        val scale = 2.4f
        drawParagraph(heading, (bodySizeSp + 8f) * scale, accentArgb, bold = true, spacingAfter = 22f)
        drawParagraph(subheading, (bodySizeSp - 0.5f) * scale, android.graphics.Color.DKGRAY, bold = false, spacingAfter = 34f)
        drawParagraph(body, bodySizeSp * scale, android.graphics.Color.rgb(30, 41, 59), bold = false, spacingAfter = 20f)
        return bmp
    }

    suspend fun renderToPng(
        context: Context,
        baseName: String,
        heading: String,
        subheading: String,
        body: String,
        accentArgb: Int,
        fontName: String,
        bodySizeSp: Float,
        centered: Boolean,
        image: Bitmap?
    ): File? = withContext(Dispatchers.IO) {
        val bmp = renderToBitmap(heading, subheading, body, accentArgb, fontName, bodySizeSp, centered, image)
        try {
            val outFile = PdfEngineCore.uniqueOutputFile(
                PdfEngineCore.exportsDir(context),
                baseName.ifBlank { "PaperPilot_Template" },
                extension = "png"
            )
            FileOutputStream(outFile).use { fos -> bmp.compress(Bitmap.CompressFormat.PNG, 96, fos) }
            outFile
        } finally {
            bmp.recycle()
        }
    }

    suspend fun renderToPdf(
        context: Context,
        baseName: String,
        heading: String,
        subheading: String,
        body: String,
        accentArgb: Int,
        fontName: String,
        bodySizeSp: Float,
        centered: Boolean,
        image: Bitmap?
    ): File? = withContext(Dispatchers.IO) {
        PdfEngineCore.ensureInitialized(context)
        val bmp = renderToBitmap(heading, subheading, body, accentArgb, fontName, bodySizeSp, centered, image)
        try {
            val outFile = PdfEngineCore.uniqueOutputFile(
                PdfEngineCore.documentsDir(context),
                baseName.ifBlank { "PaperPilot_Template" },
                extension = "pdf"
            )
            PDDocument().use { doc ->
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                val pdImage = LosslessFactory.createFromImage(doc, bmp)
                PDPageContentStream(doc, page).use { cs ->
                    cs.drawImage(pdImage, 0f, 0f, page.mediaBox.width, page.mediaBox.height)
                }
                doc.save(outFile)
            }
            outFile
        } finally {
            bmp.recycle()
        }
    }
}
