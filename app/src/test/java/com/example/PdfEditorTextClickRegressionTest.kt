package com.example

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.paperpilot.domain.model.WorkspaceMode
import com.example.paperpilot.editor.engine.PdfEditorSaveEngine
import com.example.paperpilot.editor.engine.PdfObjectInspector
import com.example.paperpilot.editor.model.EditableImageObject
import com.example.paperpilot.editor.model.EditableTextBlock
import com.example.paperpilot.editor.model.EditorToolMode
import com.example.paperpilot.editor.model.ImageOrigin
import com.example.paperpilot.editor.model.TextBlockOrigin
import com.example.paperpilot.editor.ui.EditTextBlockDialog
import com.example.paperpilot.editor.ui.PaperPilotEditorScreen
import com.example.paperpilot.editor.ui.PdfEditorCanvasWorkspace
import com.example.paperpilot.editor.viewmodel.PdfEditorUiState
import com.example.paperpilot.editor.viewmodel.PdfEditorViewModel
import com.example.paperpilot.engine.PdfEditorAndAnnotator
import com.example.paperpilot.engine.PdfEngineCore
import com.example.paperpilot.engine.PdfSecurityAndFormsEngine
import com.example.ui.theme.PaperPilotTheme
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.io.File

/**
 * Regression test suite for the critical "click text in PDF editor closes the app" bug.
 *
 * Covers:
 * 1. Real Jetpack Compose layout & touch flow: clicking native text -> mounting
 *    FloatingTextFormattingBar (previously threw IllegalStateException from nested horizontalScroll)
 *    -> tapping Edit -> EditTextBlockDialog -> applying edited text.
 * 2. Clicking images -> mounting FloatingImageActionBar safely without infinite constraints.
 * 3. Recycled bitmap and NaN coordinate safety on the Compose canvas.
 * 4. Coordinate conversion & extraction on rotated pages (90/180/270) and non-zero CropBox PDFs.
 * 5. Scanned pages, encrypted PDFs, unusual Unicode/WinAnsi text edits, and invalid tap inputs.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PdfEditorTextClickRegressionTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var app: Application
    private lateinit var context: Context

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        context = app
        PdfEngineCore.ensureInitialized(context)
        PdfEngineCore.documentsDir(context).listFiles()?.forEach { it.deleteRecursively() }
        PdfEngineCore.tempWorkDir(context).listFiles()?.forEach { it.deleteRecursively() }
    }

    private fun createSimplePdf(
        name: String,
        text: String = "Tap this native paragraph to edit",
        rotation: Int = 0,
        cropBox: PDRectangle? = null
    ): File {
        val out = File(PdfEngineCore.documentsDir(context), "$name.pdf").apply { parentFile?.mkdirs() }
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4)
            page.rotation = rotation
            if (cropBox != null) {
                page.cropBox = cropBox
            }
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA_BOLD, 16f)
                cs.newLineAtOffset(72f, 700f)
                cs.showText(text)
                cs.endText()
            }
            doc.save(out)
        }
        return out
    }

    private fun createScannedOnlyPdf(name: String): File {
        val out = File(PdfEngineCore.documentsDir(context), "$name.pdf").apply { parentFile?.mkdirs() }
        val scanBmp = Bitmap.createBitmap(400, 560, Bitmap.Config.ARGB_8888).apply {
            Canvas(this).drawColor(Color.rgb(240, 242, 246))
        }
        try {
            PDDocument().use { doc ->
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                val img = JPEGFactory.createFromImage(doc, scanBmp, 0.85f)
                PDPageContentStream(doc, page).use { cs ->
                    cs.drawImage(img, 10f, 10f, page.mediaBox.width - 20f, page.mediaBox.height - 20f)
                }
                doc.save(out)
            }
        } finally {
            scanBmp.recycle()
        }
        return out
    }

    @Test
    fun uiTest_clickingNativeTextMountsFormattingBarAndOpensEditDialogWithoutCrashing() {
        val sampleBmp = Bitmap.createBitmap(600, 840, Bitmap.Config.ARGB_8888).apply {
            Canvas(this).drawColor(Color.WHITE)
        }
        val nativeBlock = EditableTextBlock(
            id = "native_p0_t0",
            pageIndex = 0,
            originalText = "Quarterly Financial Summary",
            text = "Quarterly Financial Summary",
            origin = TextBlockOrigin.NATIVE_PDF,
            x = 0.12f,
            y = 0.14f,
            width = 0.65f,
            height = 0.06f,
            fontSize = 16f
        )

        var lastEditedText = nativeBlock.text

        composeRule.setContent {
            MaterialTheme {
                var uiState by remember {
                    mutableStateOf(
                        PdfEditorUiState(
                            toolMode = EditorToolMode.EDIT_ALL,
                            editAllActive = true,
                            currentPageIndex = 0,
                            totalPages = 1,
                            renderedPage = sampleBmp,
                            textBlocksByPage = mapOf(0 to listOf(nativeBlock))
                        )
                    )
                }
                var showEditDialog by remember { mutableStateOf(false) }

                PdfEditorCanvasWorkspace(
                    state = uiState,
                    onSelectAt = { nx, ny ->
                        val hit = uiState.currentPageTextBlocks.firstOrNull { blk ->
                            nx in (blk.x - 0.02f)..(blk.x + blk.width + 0.02f) &&
                                ny in (blk.y - 0.02f)..(blk.y + blk.height + 0.02f)
                        }
                        uiState = uiState.copy(selectedTextId = hit?.id)
                    },
                    onSelectText = { id -> uiState = uiState.copy(selectedTextId = id, selectedImageId = null) },
                    onSelectImage = { id -> uiState = uiState.copy(selectedImageId = id, selectedTextId = null) },
                    onAddTextAt = { _, _ -> },
                    onRequestEditSelectedText = { showEditDialog = true },
                    onUpdateTextStyle = { font, size, color, bold, italic, underline, align ->
                        val updated = uiState.currentPageTextBlocks.map { blk ->
                            if (blk.id == uiState.selectedTextId) {
                                blk.copy(
                                    fontChoice = font ?: blk.fontChoice,
                                    fontSize = (size ?: blk.fontSize).coerceIn(7f, 64f),
                                    colorArgb = color ?: blk.colorArgb,
                                    bold = bold ?: blk.bold,
                                    italic = italic ?: blk.italic,
                                    underline = underline ?: blk.underline,
                                    alignment = align ?: blk.alignment,
                                    isModified = true
                                )
                            } else blk
                        }
                        uiState = uiState.copy(textBlocksByPage = mapOf(0 to updated))
                    },
                    onRecordUndoCheckpoint = {},
                    onMoveText = { _, _, _ -> },
                    onResizeText = { _, _, _ -> },
                    onDeleteSelectedText = { uiState = uiState.copy(selectedTextId = null) },
                    onMoveImage = { _, _, _ -> },
                    onResizeImage = { _, _, _ -> },
                    onRotateSelectedImage = {},
                    onToggleImageAspectLock = {},
                    onRequestReplaceSelectedImage = {},
                    onDeleteSelectedImage = {},
                    onCommitAnnotation = { _, _, _, _, _, _, _ -> },
                    onRequestNoteAnnotation = { _, _, _ -> },
                    onDeleteSelectedAnnotation = {},
                    onPrevPage = {},
                    onNextPage = {},
                    onZoomIn = {},
                    onZoomOut = {},
                    onResetZoom = {},
                    onToggleDarkReading = {}
                )

                if (showEditDialog) {
                    uiState.selectedTextBlock?.let { blk ->
                        EditTextBlockDialog(
                            block = blk,
                            onDismiss = { showEditDialog = false },
                            onConfirm = { newText, newLink ->
                                lastEditedText = newText
                                val updated = uiState.currentPageTextBlocks.map {
                                    if (it.id == blk.id) it.copy(text = newText, hyperlinkUrl = newLink, isModified = true)
                                    else it
                                }
                                uiState = uiState.copy(textBlocksByPage = mapOf(0 to updated))
                                showEditDialog = false
                            }
                        )
                    }
                }
            }
        }

        // 1. Tap the native text block -> previously crashed immediately with nested infinite horizontalScroll!
        composeRule.onNodeWithTag("editable_text_block_native_p0_t0").assertIsDisplayed().performClick()
        composeRule.waitForIdle()

        // 2. Verify FloatingTextFormattingBar mounted cleanly and interactive buttons work
        composeRule.onNodeWithTag("floating_text_format_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("format_bold").performClick()
        composeRule.onNodeWithTag("format_size_plus").performClick()
        composeRule.waitForIdle()

        // 3. Scroll formatting bar to Edit button & tap -> opens EditTextBlockDialog -> type new text -> apply
        composeRule.onNodeWithTag("format_edit_text_content").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dialog_edit_text_input").assertIsDisplayed()
        composeRule.onNodeWithTag("dialog_edit_text_input").performTextClearance()
        composeRule.onNodeWithTag("dialog_edit_text_input").performTextInput("Updated Q4 Report — Ready!")
        composeRule.onNodeWithTag("dialog_edit_text_confirm").performClick()
        composeRule.waitForIdle()

        assertEquals("Updated Q4 Report — Ready!", lastEditedText)

        // 4. Tapping an already-selected text block directly also opens EditTextBlockDialog cleanly
        composeRule.onNodeWithTag("editable_text_block_native_p0_t0").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dialog_edit_text_input").assertIsDisplayed()
        sampleBmp.recycle()
    }

    @Test
    fun uiTest_clickingImageAndRenderingRecycledBitmapOrNaNCoordinatesNeverCrashes() {
        val recycledBmp = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888)
        recycledBmp.recycle()

        val malformedText = EditableTextBlock(
            id = "nan_text",
            pageIndex = 0,
            originalText = "NaN Safe Text",
            text = "NaN Safe Text",
            origin = TextBlockOrigin.NATIVE_PDF,
            x = Float.NaN,
            y = Float.POSITIVE_INFINITY,
            width = Float.NaN,
            height = Float.NaN,
            fontSize = Float.NaN
        )
        val imageObj = EditableImageObject(
            id = "img_0",
            pageIndex = 0,
            xObjectName = "Im0",
            origin = ImageOrigin.NATIVE_PDF,
            x = 0.25f,
            y = 0.30f,
            width = 0.40f,
            height = 0.25f
        )

        composeRule.setContent {
            MaterialTheme {
                var state by remember {
                    mutableStateOf(
                        PdfEditorUiState(
                            toolMode = EditorToolMode.EDIT_ALL,
                            editAllActive = true,
                            currentPageIndex = 0,
                            totalPages = 1,
                            renderedPage = recycledBmp,
                            pageWidthPt = Float.NaN,
                            pageHeightPt = Float.NaN,
                            textBlocksByPage = mapOf(0 to listOf(malformedText)),
                            imagesByPage = mapOf(0 to listOf(imageObj)),
                            selectedImageId = imageObj.id
                        )
                    )
                }
                PdfEditorCanvasWorkspace(
                    state = state,
                    onSelectAt = { _, _ -> },
                    onSelectText = { id -> state = state.copy(selectedTextId = id, selectedImageId = null) },
                    onSelectImage = { id -> state = state.copy(selectedImageId = id, selectedTextId = null) },
                    onAddTextAt = { _, _ -> },
                    onRequestEditSelectedText = {},
                    onUpdateTextStyle = { _, _, _, _, _, _, _ -> },
                    onRecordUndoCheckpoint = {},
                    onMoveText = { _, _, _ -> },
                    onResizeText = { _, _, _ -> },
                    onDeleteSelectedText = {},
                    onMoveImage = { _, _, _ -> },
                    onResizeImage = { _, _, _ -> },
                    onRotateSelectedImage = {},
                    onToggleImageAspectLock = {},
                    onRequestReplaceSelectedImage = {},
                    onDeleteSelectedImage = {},
                    onCommitAnnotation = { _, _, _, _, _, _, _ -> },
                    onRequestNoteAnnotation = { _, _, _ -> },
                    onDeleteSelectedAnnotation = {},
                    onPrevPage = {},
                    onNextPage = {},
                    onZoomIn = {},
                    onZoomOut = {},
                    onResetZoom = {},
                    onToggleDarkReading = {}
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("floating_image_action_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("editable_text_block_nan_text").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("floating_text_format_bar").assertIsDisplayed()
    }

    @Test
    fun rotatedPagesAndCropBoxCoordinateConversionAndEditSaveRoundTrip() = runTest {
        for (rotation in listOf(0, 90, 180, 270)) {
            val pdf = createSimplePdf(
                name = "Rotated_$rotation",
                text = "Rotatable Heading $rotation",
                rotation = rotation
            )
            val inspected = PdfObjectInspector.inspectPage(context, pdf, 0).getOrThrow()
            if (rotation == 90 || rotation == 270) {
                assertTrue(
                    "Visual width should exceed visual height for ${rotation}° rotated A4",
                    inspected.pageWidthPt > inspected.pageHeightPt
                )
            } else {
                assertTrue(
                    "Visual height should exceed visual width for ${rotation}° A4",
                    inspected.pageHeightPt > inspected.pageWidthPt
                )
            }
            assertTrue("Expected native text block for rotation $rotation", inspected.textBlocks.isNotEmpty())
            val block = inspected.textBlocks.first()
            assertTrue(block.x.isFinite() && block.x in 0f..1f)
            assertTrue(block.y.isFinite() && block.y in 0f..1f)
            assertTrue(block.width.isFinite() && block.width > 0f)
            assertTrue(block.height.isFinite() && block.height > 0f)

            // Save edited text with smart quotes, em-dash, and non-WinAnsi emoji (must sanitize cleanly)
            val editedBlocks = listOf(
                block.copy(
                    text = "Edited “Heading” — $rotation ✅",
                    isModified = true
                )
            )
            val out = File(PdfEngineCore.documentsDir(context), "Rotated_${rotation}_edited.pdf")
            val saveRes = PdfEditorSaveEngine.saveEditedDocument(
                context = context,
                sourceFile = pdf,
                destinationFile = out,
                textBlocksByPage = mapOf(0 to editedBlocks),
                imagesByPage = emptyMap(),
                annotationsByPage = emptyMap()
            )
            assertTrue("Save failed on ${rotation}° page: ${saveRes.message}", saveRes.success)
            PDDocument.load(out).use { reopened ->
                val text = PDFTextStripper().getText(reopened)
                assertTrue("Expected edited text on ${rotation}° page, got: $text", text.contains("Edited"))
                assertTrue("Expected rotation marker $rotation in saved text", text.contains("$rotation"))
            }
        }

        // Non-zero CropBox origin test
        val cropped = createSimplePdf(
            name = "CroppedOrigin",
            text = "Inside Cropped Viewport",
            cropBox = PDRectangle(36f, 36f, 520f, 760f)
        )
        val croppedRes = PdfObjectInspector.inspectPage(context, cropped, 0).getOrThrow()
        assertTrue(croppedRes.textBlocks.isNotEmpty())
        val cropBlk = croppedRes.textBlocks.first()
        assertTrue(cropBlk.x in 0f..0.5f)
        assertTrue(cropBlk.y in 0f..0.5f)
    }

    @Test
    fun scannedEncryptedAndInvalidCoordinateClicksFailGracefullyWithoutCrashing() = runTest {
        // 1. Scanned page: zero native text blocks; clicking anywhere clears selection without crashing
        val scanned = createScannedOnlyPdf("ScannedRegression")
        val scanInspected = PdfObjectInspector.inspectPage(context, scanned, 0).getOrThrow()
        assertTrue("Scanned PDF should be detected as scanned", scanInspected.isScannedPage)
        assertTrue("Scanned PDF should have 0 native text blocks", scanInspected.textBlocks.isEmpty())

        val vm = PdfEditorViewModel(app)
        vm.selectObjectAt(0.5f, 0.5f)
        vm.selectObjectAt(Float.NaN, Float.POSITIVE_INFINITY)
        vm.selectObjectAt(-5f, 99f)
        vm.selectTextBlock("non_existent_block_id")
        assertNull(vm.uiState.value.selectedTextId)
        assertNotNull(vm.uiState.value.inlineStatusMessage)

        // 2. Delta text move/resize & NaN guards on ViewModel
        val added = vm.addNewTextBlock(Float.NaN, Float.NEGATIVE_INFINITY, "Initial Block")
        assertTrue(added.x.isFinite() && added.y.isFinite())
        vm.moveTextBlockByDelta(added.id, 0.05f, 0.04f)
        val moved = vm.uiState.value.selectedTextBlock!!
        assertEquals(added.x + 0.05f, moved.x, 0.001f)
        assertEquals(added.y + 0.04f, moved.y, 0.001f)
        vm.moveTextBlockByDelta(added.id, Float.NaN, Float.NaN)
        assertEquals(moved.x, vm.uiState.value.selectedTextBlock!!.x, 0.001f)

        // 3. Encrypted PDF inspection returns helpful failure instead of throwing uncaught exception
        val plain = createSimplePdf("PlainForEncrypt")
        val encOutcome = PdfSecurityAndFormsEngine.protectPdf(
            context = context,
            source = plain,
            userPassword = "UserPass!23",
            ownerPassword = "OwnerPass!23",
            allowPrint = true,
            allowCopy = false,
            allowModify = false,
            scrubMetadata = false
        )
        assertTrue(encOutcome.success)
        val encInspect = PdfObjectInspector.inspectPage(context, encOutcome.outputFile!!, 0)
        assertTrue("Encrypted PDF inspection must fail gracefully", encInspect.isFailure)
        assertTrue(
            "Error message must guide user to unlock",
            encInspect.exceptionOrNull()?.message?.contains("password", ignoreCase = true) == true
        )

        // 4. WinAnsi sanitization check with soft hyphen, non-breaking space, smart quotes, emoji
        val sanitized = PdfEditorAndAnnotator.sanitizeWinAnsi("Test\u00AD\u00A0“Quotes”—Dash🚀")
        assertFalse("Soft hyphen must not pass through to WinAnsi showText", sanitized.contains('\u00AD'))
        assertTrue(sanitized.contains("\"Quotes\""))
    }

    private fun createMultiPagePdf(name: String): File {
        val out = File(PdfEngineCore.documentsDir(context), "$name.pdf").apply { parentFile?.mkdirs() }
        PDDocument().use { doc ->
            val p1 = PDPage(PDRectangle.A4)
            doc.addPage(p1)
            PDPageContentStream(doc, p1).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA_BOLD, 18f)
                cs.newLineAtOffset(72f, 720f)
                cs.showText("Page One Executive Title")
                cs.endText()

                cs.beginText()
                cs.setFont(PDType1Font.TIMES_ROMAN, 13f)
                cs.newLineAtOffset(72f, 620f)
                cs.showText("Second paragraph ready for editing.")
                cs.endText()
            }

            val p2 = PDPage(PDRectangle.A4)
            doc.addPage(p2)
            PDPageContentStream(doc, p2).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 15f)
                cs.newLineAtOffset(72f, 700f)
                cs.showText("Page Two Appendix Notes")
                cs.endText()
            }
            doc.save(out)
        }
        return out
    }

    private fun createPdfWithImageAndText(name: String): File {
        val out = File(PdfEngineCore.documentsDir(context), "$name.pdf").apply { parentFile?.mkdirs() }
        val bmp = Bitmap.createBitmap(180, 120, Bitmap.Config.ARGB_8888).apply {
            Canvas(this).drawColor(Color.rgb(37, 99, 235))
        }
        try {
            PDDocument().use { doc ->
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                val img = JPEGFactory.createFromImage(doc, bmp, 0.9f)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA_BOLD, 16f)
                    cs.newLineAtOffset(72f, 740f)
                    cs.showText("Header Above Embedded Image")
                    cs.endText()
                    cs.drawImage(img, 72f, 440f, 220f, 150f)
                }
                doc.save(out)
            }
        } finally {
            bmp.recycle()
        }
        return out
    }

    private fun waitForCondition(
        timeoutMs: Long = 12_000L,
        description: String,
        condition: () -> Boolean
    ) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            ShadowLooper.idleMainLooper()
            composeRule.waitForIdle()
            if (condition()) return
            Thread.sleep(40L)
        }
        ShadowLooper.idleMainLooper()
        composeRule.waitForIdle()
        assertTrue("Timed out after ${timeoutMs}ms waiting for: $description", condition())
    }

    @Test
    fun endToEnd_paperPilotEditorScreen_openSelectFormatEditCancelApplyAndSaveAcrossMultiplePdfs() {
        val multiPagePdf = createMultiPagePdf("EndToEndMultiPage")
        val vm = PdfEditorViewModel(app)
        var savedFile: File? = null

        composeRule.setContent {
            PaperPilotTheme {
                PaperPilotEditorScreen(
                    activeDocPath = multiPagePdf.absolutePath,
                    openTabPaths = listOf(multiPagePdf.absolutePath),
                    initialPageIndex = 0,
                    initialMode = WorkspaceMode.EDIT,
                    formFields = emptyList(),
                    onBack = {},
                    onOpenPickerPdf = {},
                    onSelectDocTab = {},
                    onCloseDocTab = {},
                    onSavedFileReady = { file, _ -> savedFile = file },
                    onExportPdfSaf = {},
                    onSharePdf = {},
                    onPrintPdf = {},
                    onConvertActivePdf = { _, _ -> },
                    onOpenOrganizePages = {},
                    onApplyPageDesign = { _, _, _, _ -> },
                    onProtectPdf = { _, _, _, _, _, _, _ -> },
                    onUnlockPdf = { _, _ -> },
                    onRedactPdf = { _, _, _ -> },
                    onScrubMetadata = {},
                    onAddFormField = { _, _, _, _, _, _, _ -> },
                    onFillFormFields = {},
                    onLaunchToolAction = {},
                    editorViewModel = vm
                )
            }
        }

        // Wait until PDFBox inspects page 0 and mounts native text blocks
        waitForCondition(description = "page 0 text blocks loaded (state=${vm.uiState.value.pageError})") {
            vm.uiState.value.currentPageTextBlocks.isNotEmpty() && !vm.uiState.value.isLoadingPage
        }
        composeRule.waitForIdle()

        val firstBlock = vm.uiState.value.currentPageTextBlocks.first()
        val firstBlockTag = "editable_text_block_${firstBlock.id}"

        // 1. Tap first native text block -> activates direct inline on-page editing & displays dark white-pill formatting bar
        composeRule.onNodeWithTag(firstBlockTag).assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(firstBlock.id, vm.uiState.value.selectedTextId)
        assertEquals(firstBlock.id, vm.uiState.value.inlineEditingTextId)
        composeRule.onNodeWithTag("inline_text_editor_${firstBlock.id}").assertIsDisplayed()
        composeRule.onNodeWithTag("floating_text_format_bar").assertIsDisplayed()

        // 2. Exercise formatting controls (bold, italic, size +)
        composeRule.onNodeWithTag("format_bold").performScrollTo().performClick()
        composeRule.onNodeWithTag("format_italic").performScrollTo().performClick()
        composeRule.onNodeWithTag("format_size_plus").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(vm.uiState.value.selectedTextBlock?.italic == true)

        // 3. Open EditTextBlockDialog via floating Edit button -> type -> Cancel
        composeRule.onNodeWithTag("format_edit_text_content").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dialog_edit_text_input").assertIsDisplayed()
        composeRule.onNodeWithTag("dialog_edit_text_input").performTextClearance()
        composeRule.onNodeWithTag("dialog_edit_text_input").performTextInput("Cancelled Draft Text")
        composeRule.onNodeWithTag("dialog_edit_text_cancel").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dialog_edit_text_input").assertDoesNotExist()
        assertEquals(firstBlock.originalText, vm.uiState.value.selectedTextBlock?.text)

        // 4. Open EditTextBlockDialog via floating Edit button -> edit text -> Apply
        composeRule.onNodeWithTag("format_edit_text_content").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dialog_edit_text_input").assertIsDisplayed()
        composeRule.onNodeWithTag("dialog_edit_text_input").performTextClearance()
        composeRule.onNodeWithTag("dialog_edit_text_input").performTextInput("Verified Edited Title 2026")
        composeRule.onNodeWithTag("dialog_edit_text_confirm").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dialog_edit_text_input").assertDoesNotExist()
        assertEquals("Verified Edited Title 2026", vm.uiState.value.selectedTextBlock?.text)
        assertTrue(vm.uiState.value.hasUnsavedChanges)

        // 5. Switch to Page 2 -> tap text on Page 2 -> type directly inline on the page -> Done
        composeRule.onNodeWithTag("editor_next_page").performClick()
        waitForCondition(description = "page 2 text blocks loaded") {
            vm.uiState.value.currentPageIndex == 1 &&
                vm.uiState.value.currentPageTextBlocks.isNotEmpty() &&
                !vm.uiState.value.isLoadingPage
        }
        composeRule.waitForIdle()

        val page2Block = vm.uiState.value.currentPageTextBlocks.first()
        composeRule.onNodeWithTag("editable_text_block_${page2Block.id}").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("inline_text_editor_${page2Block.id}").assertIsDisplayed()
        composeRule.onNodeWithTag("inline_text_editor_${page2Block.id}").performTextClearance()
        composeRule.onNodeWithTag("inline_text_editor_${page2Block.id}").performTextInput("Updated Page Two Appendix")
        composeRule.onNodeWithTag("inline_text_done_button").performClick()
        composeRule.waitForIdle()
        assertNull(vm.uiState.value.inlineEditingTextId)
        assertEquals("Updated Page Two Appendix", vm.uiState.value.selectedTextBlock?.text)

        // 6. Save via top editor Save button and verify both pages persisted cleanly in PDFBox
        composeRule.onNodeWithTag("editor_save_button").performClick()
        waitForCondition(timeoutMs = 15_000L, description = "saved PDF file ready") {
            savedFile != null && !vm.uiState.value.isSaving
        }
        composeRule.waitForIdle()

        val verifiedOut = savedFile!!
        assertTrue(verifiedOut.exists() && verifiedOut.length() > 0L)
        PDDocument.load(verifiedOut).use { reopened ->
            assertEquals(2, reopened.numberOfPages)
            val fullText = PDFTextStripper().getText(reopened)
            val normalizedText = fullText.replace(Regex("\\s+"), " ")
            assertTrue("Expected page 1 edit persisted, got: $fullText", normalizedText.contains("Verified Edited Title 2026"))
            assertTrue("Expected page 2 edit persisted, got: $fullText", normalizedText.contains("Updated Page Two Appendix"))
        }
    }

    @Test
    fun endToEnd_paperPilotEditorScreen_readModeToEditModeAndImagePlusRotatedPdfsNeverCrash() {
        val imageAndTextPdf = createPdfWithImageAndText("ImageAndTextPdf")
        val rotatedPdf = createSimplePdf("Rotated90UiTest", text = "Rotated Page Text", rotation = 90)
        val vm = PdfEditorViewModel(app)
        val activePathState = mutableStateOf(imageAndTextPdf.absolutePath)

        composeRule.setContent {
            PaperPilotTheme {
                PaperPilotEditorScreen(
                    activeDocPath = activePathState.value,
                    openTabPaths = listOf(imageAndTextPdf.absolutePath, rotatedPdf.absolutePath),
                    initialPageIndex = 0,
                    initialMode = WorkspaceMode.READ,
                    formFields = emptyList(),
                    onBack = {},
                    onOpenPickerPdf = {},
                    onSelectDocTab = { activePathState.value = it },
                    onCloseDocTab = {},
                    onSavedFileReady = { _, _ -> },
                    onExportPdfSaf = {},
                    onSharePdf = {},
                    onPrintPdf = {},
                    onConvertActivePdf = { _, _ -> },
                    onOpenOrganizePages = {},
                    onApplyPageDesign = { _, _, _, _ -> },
                    onProtectPdf = { _, _, _, _, _, _, _ -> },
                    onUnlockPdf = { _, _ -> },
                    onRedactPdf = { _, _, _ -> },
                    onScrubMetadata = {},
                    onAddFormField = { _, _, _, _, _, _, _ -> },
                    onFillFormFields = {},
                    onLaunchToolAction = {},
                    editorViewModel = vm
                )
            }
        }

        // Wait for initial READ load of PDF with image + text
        waitForCondition(description = "READ mode image+text PDF loaded") {
            vm.uiState.value.currentPageTextBlocks.isNotEmpty() &&
                vm.uiState.value.currentPageImages.isNotEmpty() &&
                !vm.uiState.value.isLoadingPage
        }
        composeRule.waitForIdle()

        // Enter Studio Editor from READ mode bottom toolbar ("Edit PDF")
        composeRule.onNodeWithText("Edit PDF").performClick()
        composeRule.waitForIdle()

        // Tap embedded image -> must show image action bar and NOT select underlying text
        val imgObj = vm.uiState.value.currentPageImages.first()
        composeRule.onNodeWithTag("editable_image_box_${imgObj.id}").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(imgObj.id, vm.uiState.value.selectedImageId)
        assertNull(vm.uiState.value.selectedTextId)
        composeRule.onNodeWithTag("floating_image_action_bar").assertIsDisplayed()

        // Now tap text block -> switches cleanly to text selection + formatting bar, then opens dialog
        val textBlk = vm.uiState.value.currentPageTextBlocks.first()
        composeRule.onNodeWithTag("editable_text_block_${textBlk.id}").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(textBlk.id, vm.uiState.value.selectedTextId)
        assertNull(vm.uiState.value.selectedImageId)
        composeRule.onNodeWithTag("floating_text_format_bar").assertIsDisplayed()

        // Switch to 90°-rotated PDF while a text block is selected -> selection/dialog clears cleanly
        activePathState.value = rotatedPdf.absolutePath
        waitForCondition(description = "rotated PDF loaded") {
            vm.uiState.value.activeFilePath == rotatedPdf.absolutePath &&
                vm.uiState.value.currentPageTextBlocks.isNotEmpty() &&
                !vm.uiState.value.isLoadingPage
        }
        composeRule.waitForIdle()

        val rotBlk = vm.uiState.value.currentPageTextBlocks.first()
        composeRule.onNodeWithTag("editable_text_block_${rotBlk.id}").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("inline_text_editor_${rotBlk.id}").assertIsDisplayed()
        composeRule.onNodeWithTag("format_edit_text_content").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("dialog_edit_text_input").assertIsDisplayed()

        // Deleting the block after cancelling closes cleanly without crashing or leaving state stuck
        composeRule.onNodeWithTag("dialog_edit_text_cancel").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("format_delete_text").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertNull(vm.uiState.value.selectedTextId)
        assertNull(vm.uiState.value.inlineEditingTextId)
        composeRule.onNodeWithTag("dialog_edit_text_input").assertDoesNotExist()
    }
}
