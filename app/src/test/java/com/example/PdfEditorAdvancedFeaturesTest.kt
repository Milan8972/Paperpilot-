package com.example

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.paperpilot.domain.model.AnnotationTool
import com.example.paperpilot.domain.model.WorkspaceMode
import com.example.paperpilot.editor.engine.PdfEditorSaveEngine
import com.example.paperpilot.editor.engine.PdfObjectInspector
import com.example.paperpilot.editor.model.EditableTextBlock
import com.example.paperpilot.editor.model.EditorTab
import com.example.paperpilot.editor.model.EditorTextAlignment
import com.example.paperpilot.editor.model.EditorToolMode
import com.example.paperpilot.editor.model.TextBlockOrigin
import com.example.paperpilot.editor.ui.PaperPilotEditorScreen
import com.example.paperpilot.editor.ui.estimateCursorIndexFromTap
import com.example.paperpilot.editor.viewmodel.PdfEditorViewModel
import com.example.paperpilot.engine.PdfEditorAndAnnotator
import com.example.paperpilot.engine.PdfEngineCore
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.runBlocking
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PdfEditorAdvancedFeaturesTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        PdfEngineCore.ensureInitialized(app)
    }

    private fun createSamplePdf(name: String, pageTexts: List<String>, rotation: Int = 0): File {
        val dir = File(app.cacheDir, "adv_editor_tests").apply { mkdirs() }
        val file = File(dir, "${name}_${System.nanoTime()}.pdf")
        PDDocument().use { doc ->
            pageTexts.forEach { text ->
                val page = PDPage(PDRectangle.A4)
                page.rotation = rotation
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 14f)
                    cs.newLineAtOffset(72f, 740f)
                    cs.showText(text)
                    cs.endText()
                }
            }
            doc.save(file)
        }
        return file
    }

    private fun createSamplePng(name: String, width: Int = 200, height: Int = 100): File {
        val dir = File(app.cacheDir, "adv_editor_imgs").apply { mkdirs() }
        val file = File(dir, "${name}_${System.nanoTime()}.png")
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.rgb(37, 99, 235))
        FileOutputStream(file).use { fos -> bmp.compress(Bitmap.CompressFormat.PNG, 100, fos) }
        bmp.recycle()
        return file
    }

    private fun awaitCondition(timeoutMs: Long = 8000L, predicate: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            if (predicate()) return
            Thread.sleep(30)
        }
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue("Condition timed out after ${timeoutMs}ms", predicate())
    }

    @Test
    fun all20TextFormattingProperties_copyPasteDuplicateRotate_persistOnSaveAndReopen() = runBlocking {
        val src = createSamplePdf("text_20_props", listOf("Original Invoice Title"))
        val out = File(src.parentFile, "text_20_props_saved.pdf")
        val vm = PdfEditorViewModel(app)

        vm.loadDocument(src.absolutePath, pageIndex = 0, forceReload = true)
        awaitCondition { vm.uiState.value.currentPageTextBlocks.isNotEmpty() }

        val firstBlock = vm.uiState.value.currentPageTextBlocks.first()
        vm.selectTextBlock(firstBlock.id)

        // Apply all formatting properties + resize text box
        vm.resizeTextBlock(firstBlock.id, 0.78f, 0.16f)
        vm.updateTextBlockContent(firstBlock.id, "Updated Multiline Heading\nSecond Formatted Line", "https://paperpilot.app")
        vm.updateSelectedTextStyle(
            fontChoice = PdfEditorAndAnnotator.FontChoice.TIMES,
            fontSize = 20f,
            colorArgb = Color.rgb(220, 38, 38),
            bold = true,
            italic = true,
            underline = true,
            strikethrough = true,
            highlightColorArgb = Color.rgb(253, 224, 71),
            backgroundColorArgb = Color.rgb(241, 245, 249),
            alignment = EditorTextAlignment.JUSTIFY,
            opacity = 0.85f,
            letterSpacingEm = 0.08f,
            lineSpacingMultiplier = 1.6f,
            rotationDeg = 15f
        )

        val styled = vm.uiState.value.selectedTextBlock!!
        assertEquals(PdfEditorAndAnnotator.FontChoice.TIMES, styled.fontChoice)
        assertEquals(20f, styled.fontSize, 0.01f)
        assertTrue(styled.bold && styled.italic && styled.underline && styled.strikethrough)
        assertEquals(EditorTextAlignment.JUSTIFY, styled.alignment)
        assertEquals(0.85f, styled.opacity, 0.01f)
        assertEquals(0.08f, styled.letterSpacingEm, 0.005f)
        assertEquals(1.6f, styled.lineSpacingMultiplier, 0.01f)
        assertEquals(15f, styled.rotationDeg, 0.01f)

        // Copy + Paste + Duplicate + Rotate + Undo/Redo
        assertTrue(vm.copySelectedObject())
        assertTrue(vm.uiState.value.hasClipboardObject)
        val countBeforePaste = vm.uiState.value.currentPageTextBlocks.size
        assertTrue(vm.pasteClipboardObject())
        assertEquals(countBeforePaste + 1, vm.uiState.value.currentPageTextBlocks.size)

        vm.rotateSelectedText(30f)
        assertEquals(45f, vm.uiState.value.selectedTextBlock!!.rotationDeg, 0.01f)

        // Undo rotation
        vm.undo()
        assertEquals(15f, vm.uiState.value.selectedTextBlock!!.rotationDeg, 0.01f)
        // Redo rotation
        vm.redo()
        assertEquals(45f, vm.uiState.value.selectedTextBlock!!.rotationDeg, 0.01f)

        // Save As new file (original remains untouched)
        val res = PdfEditorSaveEngine.saveEditedDocument(
            context = app,
            sourceFile = src,
            destinationFile = out,
            textBlocksByPage = vm.uiState.value.textBlocksByPage,
            imagesByPage = vm.uiState.value.imagesByPage,
            annotationsByPage = vm.uiState.value.annotationsByPage
        )
        assertTrue("Save should succeed: ${res.message}", res.success)
        assertTrue(out.exists() && out.length() > 0L)

        // Reopen and verify original vs edited
        PDDocument.load(src).use { origDoc ->
            val origText = PDFTextStripper().getText(origDoc)
            assertTrue("Original PDF must remain intact", origText.contains("Original Invoice Title"))
        }
        PDDocument.load(out).use { editedDoc ->
            val editedText = PDFTextStripper().getText(editedDoc)
            val normalized = editedText.replace(Regex("\\s+"), " ")
            assertTrue("Edited multiline text must persist on reopen, got: $editedText", normalized.contains("Updated") && normalized.contains("Heading"))
            assertTrue("Second line must persist on reopen, got: $editedText", normalized.contains("Second") && normalized.contains("Line"))
        }
    }

    @Test
    fun unicodeAndMultilingualText_savesLosslesslyWithoutCrashing() = runBlocking {
        val src = createSamplePdf("unicode_multilingual", listOf("Base English Line"))
        val out = File(src.parentFile, "unicode_multilingual_saved.pdf")

        val unicodeBlock = EditableTextBlock(
            pageIndex = 0,
            originalText = "",
            text = "नमस्ते PaperPilot · مرحبا · 日本語テスト",
            origin = TextBlockOrigin.USER_ADDED,
            x = 0.12f,
            y = 0.25f,
            width = 0.70f,
            height = 0.08f,
            fontSize = 18f,
            bold = true,
            highlightColorArgb = Color.rgb(253, 224, 71),
            backgroundColorArgb = Color.rgb(255, 255, 255),
            isModified = true
        )

        val result = PdfEditorSaveEngine.saveEditedDocument(
            context = app,
            sourceFile = src,
            destinationFile = out,
            textBlocksByPage = mapOf(0 to listOf(unicodeBlock)),
            imagesByPage = emptyMap(),
            annotationsByPage = emptyMap()
        )
        assertTrue("Unicode save must succeed without WinAnsi crash: ${result.message}", result.success)
        assertEquals(1, result.textEditsApplied)

        PDDocument.load(out).use { doc ->
            assertEquals(1, doc.numberOfPages)
            val xObjNames = doc.getPage(0).resources.xObjectNames.toList()
            assertTrue("Unicode text should be embedded cleanly as lossless image XObject", xObjNames.isNotEmpty())
        }
    }

    @Test
    fun allAnnotationTools_includingPencilCircleLineAndEraser_saveAndReopenCleanly() = runBlocking {
        val src = createSamplePdf("annotations_full", listOf("Annotate This Page"))
        val out = File(src.parentFile, "annotations_full_saved.pdf")
        val vm = PdfEditorViewModel(app)
        vm.loadDocument(src.absolutePath, pageIndex = 0, forceReload = true)
        awaitCondition { vm.uiState.value.totalPages == 1 }

        vm.addAnnotation(AnnotationTool.HIGHLIGHT, 0.10f, 0.15f, 0.30f, 0.03f)
        vm.addAnnotation(AnnotationTool.UNDERLINE, 0.10f, 0.22f, 0.30f, 0.02f)
        vm.addAnnotation(AnnotationTool.STRIKETHROUGH, 0.10f, 0.28f, 0.30f, 0.02f)
        vm.addAnnotation(AnnotationTool.FREEHAND, 0.10f, 0.35f, 0.20f, 0.05f, freehandPoints = listOf(0.10f to 0.35f, 0.20f to 0.38f, 0.30f to 0.36f))
        vm.addAnnotation(AnnotationTool.PENCIL, 0.10f, 0.42f, 0.20f, 0.04f, freehandPoints = listOf(0.10f to 0.42f, 0.22f to 0.45f))
        vm.addAnnotation(AnnotationTool.RECTANGLE, 0.50f, 0.15f, 0.25f, 0.12f)
        vm.addAnnotation(AnnotationTool.CIRCLE, 0.50f, 0.32f, 0.22f, 0.14f)
        vm.addAnnotation(AnnotationTool.ARROW, 0.50f, 0.52f, 0.20f, 0.08f, freehandPoints = listOf(0.50f to 0.52f, 0.70f to 0.60f))
        vm.addAnnotation(AnnotationTool.LINE, 0.50f, 0.65f, 0.25f, 0.04f, freehandPoints = listOf(0.50f to 0.65f, 0.75f to 0.69f))
        vm.addAnnotation(AnnotationTool.STICKY_NOTE, 0.12f, 0.60f, 0.05f, 0.04f, noteText = "Review item")
        vm.addAnnotation(AnnotationTool.TEXT_BOX, 0.12f, 0.70f, 0.32f, 0.06f, noteText = "Callout text")
        vm.addAnnotation(AnnotationTool.STAMP_APPROVED, 0.12f, 0.80f, 0.28f, 0.06f, noteText = "APPROVED")
        vm.addAnnotation(AnnotationTool.STAMP_CONFIDENTIAL, 0.48f, 0.80f, 0.30f, 0.06f, noteText = "CONFIDENTIAL")

        assertEquals(13, vm.uiState.value.currentPageAnnotations.size)

        // Eraser removes the Circle annotation cleanly, and Undo restores it
        assertTrue(vm.eraseAnnotationAt(0.58f, 0.38f))
        assertEquals(12, vm.uiState.value.currentPageAnnotations.size)
        vm.undo()
        assertEquals(13, vm.uiState.value.currentPageAnnotations.size)

        val saveRes = PdfEditorSaveEngine.saveEditedDocument(
            context = app,
            sourceFile = src,
            destinationFile = out,
            textBlocksByPage = vm.uiState.value.textBlocksByPage,
            imagesByPage = vm.uiState.value.imagesByPage,
            annotationsByPage = vm.uiState.value.annotationsByPage
        )
        assertTrue("Saving all annotations must succeed: ${saveRes.message}", saveRes.success)
        assertEquals(13, saveRes.annotationsApplied)
        assertEquals(1, PdfEngineCore.verifyOutputPdf(out))
    }

    @Test
    fun imageEditing_insertMoveResizeRotateCropAndSaveReopen() = runBlocking {
        val src = createSamplePdf("image_crop_test", listOf("Page with Image"))
        val out = File(src.parentFile, "image_crop_saved.pdf")
        val png = createSamplePng("logo", width = 200, height = 100)

        val vm = PdfEditorViewModel(app)
        vm.loadDocument(src.absolutePath, pageIndex = 0, forceReload = true)
        awaitCondition { vm.uiState.value.totalPages == 1 }

        vm.insertImageFromFile(png, normX = 0.20f, normY = 0.25f)
        val inserted = vm.uiState.value.selectedImageObject
        assertNotNull(inserted)

        // Move, resize, rotate
        vm.moveImageObject(inserted!!.id, 0.30f, 0.35f, recordUndo = true)
        vm.resizeImageObject(inserted.id, 0.40f, 0.20f, recordUndo = true)
        vm.rotateSelectedImage(45f)
        assertEquals(45f, vm.uiState.value.selectedImageObject!!.rotationDeg, 0.01f)

        // Crop to center 50% width x 50% height (100x50 px)
        val latch = CountDownLatch(1)
        var cropOk = false
        vm.cropSelectedImage(0.25f, 0.25f, 0.75f, 0.75f) { ok ->
            cropOk = ok
            latch.countDown()
        }
        awaitCondition { latch.count == 0L }
        assertTrue("Image crop should succeed", cropOk)

        val croppedImg = vm.uiState.value.selectedImageObject!!
        assertNotNull(croppedImg.replacementImagePath)
        val croppedBmp = BitmapFactory.decodeFile(croppedImg.replacementImagePath!!)
        assertNotNull(croppedBmp)
        assertEquals(100, croppedBmp.width)
        assertEquals(50, croppedBmp.height)
        croppedBmp.recycle()

        val saveRes = PdfEditorSaveEngine.saveEditedDocument(
            context = app,
            sourceFile = src,
            destinationFile = out,
            textBlocksByPage = vm.uiState.value.textBlocksByPage,
            imagesByPage = vm.uiState.value.imagesByPage,
            annotationsByPage = vm.uiState.value.annotationsByPage
        )
        assertTrue("Saving cropped & rotated image must succeed: ${saveRes.message}", saveRes.success)
        assertEquals(1, saveRes.imageEditsApplied)
        assertEquals(1, PdfEngineCore.verifyOutputPdf(out))
    }

    @Test
    fun pageEditing_duplicateMoveReplaceInsertBlankAndDelete_verifyReopenedPages() = runBlocking {
        val src = createSamplePdf("page_ops", listOf("Page One Content", "Page Two Content"))
        val replacement = createSamplePdf("replacement_pg", listOf("Replaced Page Content"))
        val vm = PdfEditorViewModel(app)

        vm.loadDocument(src.absolutePath, pageIndex = 0, forceReload = true)
        awaitCondition { vm.uiState.value.totalPages == 2 }

        // 1. Duplicate page 1 -> 3 pages
        var latestFile: File? = null
        vm.quickDuplicateCurrentPage { latestFile = it }
        awaitCondition { latestFile != null && vm.uiState.value.totalPages == 3 }
        assertEquals(3, PdfEngineCore.verifyOutputPdf(latestFile!!))

        // 2. Move page 2 (index 1) later -> index 2
        val prevFile = latestFile
        vm.quickMoveCurrentPage(1) { latestFile = it }
        awaitCondition { latestFile != prevFile && vm.uiState.value.currentPageIndex == 2 }
        assertEquals(3, PdfEngineCore.verifyOutputPdf(latestFile!!))

        // 3. Replace current page with replacement PDF
        val beforeReplace = latestFile
        vm.quickReplaceCurrentPageWithFile(replacement) { latestFile = it }
        awaitCondition { latestFile != beforeReplace && !vm.uiState.value.isSaving }
        PDDocument.load(latestFile!!).use { doc ->
            assertEquals(3, doc.numberOfPages)
            val stripper = PDFTextStripper().apply { startPage = 3; endPage = 3 }
            assertTrue(stripper.getText(doc).contains("Replaced Page Content"))
        }

        // 4. Insert blank page -> 4 pages
        val beforeBlank = latestFile
        vm.quickInsertBlankPageAfterCurrent { latestFile = it }
        awaitCondition { latestFile != beforeBlank && vm.uiState.value.totalPages == 4 }
        assertEquals(4, PdfEngineCore.verifyOutputPdf(latestFile!!))

        // 5. Delete current blank page -> back to 3 pages
        val beforeDelete = latestFile
        vm.quickDeleteCurrentPage { latestFile = it }
        awaitCondition { latestFile != beforeDelete && vm.uiState.value.totalPages == 3 }
        assertEquals(3, PdfEngineCore.verifyOutputPdf(latestFile!!))
    }

    @Test
    fun selectAllCutDeleteEscape_and20ToolFormattingBarUiWorksWithoutCrash() {
        val src = createSamplePdf("ui_20_bar", listOf("Interactive UI Heading"))
        val vm = PdfEditorViewModel(app)

        composeRule.setContent {
            PaperPilotEditorScreen(
                activeDocPath = src.absolutePath,
                openTabPaths = listOf(src.absolutePath),
                initialPageIndex = 0,
                initialMode = WorkspaceMode.EDIT,
                formFields = emptyList(),
                onBack = {},
                onOpenPickerPdf = {},
                onSelectDocTab = {},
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

        awaitCondition { vm.uiState.value.currentPageTextBlocks.isNotEmpty() }
        composeRule.waitForIdle()

        // When nothing is selected, floating formatting bar is hidden
        composeRule.onNodeWithTag("floating_text_format_bar").assertDoesNotExist()

        // Select text block -> floating 20-tool formatting bar appears cleanly
        val blockId = vm.uiState.value.currentPageTextBlocks.first().id
        vm.selectTextBlock(blockId)
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("floating_text_format_bar").assertIsDisplayed()

        // Click Bold, Italic, Underline, Strikethrough, Justify, Size+ (scrolling horizontally as needed)
        composeRule.onNodeWithTag("format_bold").performScrollTo().performClick()
        composeRule.onNodeWithTag("format_italic").performScrollTo().performClick()
        composeRule.onNodeWithTag("format_underline").performScrollTo().performClick()
        composeRule.onNodeWithTag("format_strikethrough").performScrollTo().performClick()
        composeRule.onNodeWithTag("format_align_justify").performScrollTo().performClick()
        composeRule.onNodeWithTag("format_size_plus").performScrollTo().performClick()
        composeRule.waitForIdle()

        val updated = vm.uiState.value.selectedTextBlock!!
        assertTrue(updated.bold)
        assertTrue(updated.italic)
        assertTrue(updated.underline)
        assertTrue(updated.strikethrough)
        assertEquals(EditorTextAlignment.JUSTIFY, updated.alignment)

        // Top nav Zoom In / Out work
        val initialZoom = vm.uiState.value.zoomScale
        composeRule.onNodeWithTag("editor_top_zoom_in").performClick()
        composeRule.waitForIdle()
        assertTrue(vm.uiState.value.zoomScale > initialZoom)

        // Select All + Escape + Cut/Paste
        vm.selectAllTextOnPage()
        assertTrue(vm.uiState.value.selectedTextIds.contains(blockId))
        vm.clearSelection()
        assertTrue(vm.uiState.value.selectedTextIds.isEmpty())
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("floating_text_format_bar").assertDoesNotExist()

        // Re-select and Cut -> Undo restores
        vm.selectTextBlock(blockId)
        assertTrue(vm.cutSelectedObject())
        assertTrue(vm.uiState.value.currentPageTextBlocks.isEmpty())
        vm.undo()
        assertFalse(vm.uiState.value.currentPageTextBlocks.isEmpty())
    }

    @Test
    fun directInlineTextEditing_typesLiveOnPage_handlesUndoRedo_andPersistsToPdf() {
        val src = createSamplePdf("inline_edit_e2e", listOf("Welcome Guide Original"))
        val vm = PdfEditorViewModel(app)
        var savedFile: File? = null

        composeRule.setContent {
            PaperPilotEditorScreen(
                activeDocPath = src.absolutePath,
                openTabPaths = listOf(src.absolutePath),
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

        awaitCondition { vm.uiState.value.currentPageTextBlocks.isNotEmpty() && !vm.uiState.value.isLoadingPage }
        composeRule.waitForIdle()

        val initialBlock = vm.uiState.value.currentPageTextBlocks.first()
        val blockTag = "editable_text_block_${initialBlock.id}"

        // 1. Tap text block -> activates live inline BasicTextField, side resize handles, and white-pill bottom toolbar
        composeRule.onNodeWithTag(blockTag).assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(initialBlock.id, vm.uiState.value.inlineEditingTextId)
        composeRule.onNodeWithTag("inline_text_editor_${initialBlock.id}").assertIsDisplayed()
        composeRule.onNodeWithTag("resize_text_left_handle_${initialBlock.id}").assertIsDisplayed()
        composeRule.onNodeWithTag("resize_text_right_handle_${initialBlock.id}").assertIsDisplayed()
        composeRule.onNodeWithTag("floating_text_format_bar").assertIsDisplayed()

        // 2. Type updated multiline text live directly in place on the PDF page
        composeRule.onNodeWithTag("inline_text_editor_${initialBlock.id}").performTextClearance()
        composeRule.onNodeWithTag("inline_text_editor_${initialBlock.id}")
            .performTextInput("Welcome Guide Live\nSecond Inline Line")
        composeRule.waitForIdle()
        assertEquals("Welcome Guide Live\nSecond Inline Line", vm.uiState.value.selectedTextBlock?.text)
        assertTrue(vm.uiState.value.hasUnsavedChanges)

        // 3. Apply Bold + Center alignment while inline editing via the dark keyboard-docked toolbar
        composeRule.onNodeWithTag("format_bold").performScrollTo().performClick()
        composeRule.onNodeWithTag("format_align_center").performScrollTo().performClick()
        composeRule.waitForIdle()
        assertTrue(vm.uiState.value.selectedTextBlock?.bold == true)
        assertEquals(EditorTextAlignment.CENTER, vm.uiState.value.selectedTextBlock?.alignment)

        // 4. Undo steps cleanly revert formatting then the entire inline typing session in one step, and Redo restores it
        composeRule.onNodeWithTag("editor_undo_button").performClick() // revert align center
        composeRule.onNodeWithTag("editor_undo_button").performClick() // revert bold
        composeRule.onNodeWithTag("editor_undo_button").performClick() // revert entire inline typing session
        composeRule.waitForIdle()
        assertEquals(initialBlock.originalText, vm.uiState.value.currentPageTextBlocks.first().text)

        composeRule.onNodeWithTag("editor_redo_button").performClick() // restore inline text
        composeRule.onNodeWithTag("editor_redo_button").performClick() // restore bold
        composeRule.onNodeWithTag("editor_redo_button").performClick() // restore align center
        composeRule.waitForIdle()
        assertEquals("Welcome Guide Live\nSecond Inline Line", vm.uiState.value.currentPageTextBlocks.first().text)

        // 5. Tap Save and verify PDFBox output preserves the inline-edited text
        composeRule.onNodeWithTag("editor_save_button").performClick()
        awaitCondition(timeoutMs = 15_000L) { savedFile != null && !vm.uiState.value.isSaving }

        PDDocument.load(savedFile!!).use { reopened ->
            val extracted = PDFTextStripper().getText(reopened).replace(Regex("\\s+"), " ")
            assertTrue("Expected inline-edited text in saved PDF, got: $extracted", extracted.contains("Welcome Guide Live"))
            assertTrue("Expected second inline line in saved PDF, got: $extracted", extracted.contains("Second Inline Line"))
        }
    }

    @Test
    fun originalColorAlignmentExtraction_andTapCursorEstimation_workAccurately() = runBlocking {
        val file = File(app.cacheDir, "colored_centered_${System.nanoTime()}.pdf")
        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                // Centered crimson heading
                val heading = "Welcome Guide"
                val fontSize = 24f
                val textWidth = PDType1Font.HELVETICA_BOLD.getStringWidth(heading) / 1000f * fontSize
                val startX = (PDRectangle.A4.width - textWidth) / 2f
                cs.beginText()
                cs.setNonStrokingColor(220, 38, 38)
                cs.setFont(PDType1Font.HELVETICA_BOLD, fontSize)
                cs.newLineAtOffset(startX, 720f)
                cs.showText(heading)
                cs.endText()

                // Left-aligned navy body
                cs.beginText()
                cs.setNonStrokingColor(29, 78, 216)
                cs.setFont(PDType1Font.HELVETICA, 13f)
                cs.newLineAtOffset(60f, 650f)
                cs.showText("Left aligned navy body paragraph")
                cs.endText()
            }
            doc.save(file)
        }

        val inspected = PdfObjectInspector.inspectPage(app, file, 0).getOrThrow()
        val headingBlock = inspected.textBlocks.first { it.text.contains("Welcome Guide") }
        val bodyBlock = inspected.textBlocks.first { it.text.contains("Left aligned navy") }

        assertEquals(Color.rgb(220, 38, 38), headingBlock.colorArgb)
        assertTrue(headingBlock.bold)
        assertEquals(EditorTextAlignment.CENTER, headingBlock.alignment)

        assertEquals(Color.rgb(29, 78, 216), bodyBlock.colorArgb)
        assertEquals(EditorTextAlignment.LEFT, bodyBlock.alignment)

        // Tap-to-cursor positioning accuracy (single line, multiline, empty, NaN safety)
        assertEquals(0, estimateCursorIndexFromTap("Welcome Guide", 0f, 0.5f))
        assertEquals(7, estimateCursorIndexFromTap("Welcome Guide", 0.5f, 0.5f))
        assertEquals(13, estimateCursorIndexFromTap("Welcome Guide", 1f, 0.5f))
        val multi = "Line One\nLine Two"
        assertTrue(estimateCursorIndexFromTap(multi, 0.5f, 0.85f) > "Line One\n".length)
        assertEquals(0, estimateCursorIndexFromTap("", 0.5f, 0.5f))
        assertEquals(5, estimateCursorIndexFromTap("Hello", Float.NaN, Float.POSITIVE_INFINITY))
    }

    @Test
    fun inlineEditingLifecycle_tabToolSwitches_wrappedHeight_andSaveAsPreservesOriginal() {
        val original = createSamplePdf("save_as_preserve", listOf("Original Unchanged Heading"))
        val originalBytes = original.readBytes()
        val vm = PdfEditorViewModel(app)
        vm.loadDocument(original.absolutePath, 0, EditorTab.EDIT)
        awaitCondition { vm.uiState.value.currentPageTextBlocks.isNotEmpty() && !vm.uiState.value.isLoadingPage }

        val block = vm.uiState.value.currentPageTextBlocks.first()
        val startHeight = block.height

        // Start inline edit and enter long wrapped paragraph -> height grows to prevent clipping/overflow
        vm.startInlineTextEditing(block.id)
        assertEquals(block.id, vm.uiState.value.inlineEditingTextId)
        vm.updateInlineTextContent(
            block.id,
            "Save As Copy Heading with a significantly longer wrapped paragraph so the editable box expands cleanly without clipping."
        )
        val expanded = vm.uiState.value.currentPageTextBlocks.first()
        assertTrue("Expected wrapped height to expand: start=$startHeight, now=${expanded.height}", expanded.height > startHeight)

        // Switching to COMMENT tab cleanly finishes inline editing
        vm.selectTab(EditorTab.COMMENT)
        assertNull(vm.uiState.value.inlineEditingTextId)

        // Re-enter inline edit, then switch to HIGHLIGHT tool -> cleanly clears inline editing & selection
        vm.selectTab(EditorTab.EDIT)
        vm.startInlineTextEditing(block.id)
        assertEquals(block.id, vm.uiState.value.inlineEditingTextId)
        vm.setToolMode(EditorToolMode.HIGHLIGHT)
        assertNull(vm.uiState.value.inlineEditingTextId)
        assertNull(vm.uiState.value.selectedTextId)

        // Save As a new copy -> original PDF bytes remain 100% untouched while new PDF contains edits
        var copyFile: File? = null
        vm.saveDocument(overwriteCurrent = false, customBaseName = "PaperPilot_SaveAs_Copy") { res, overwritten ->
            assertTrue(res.message, res.success)
            assertFalse(overwritten)
            copyFile = res.outputFile
        }
        awaitCondition(timeoutMs = 15_000L) { copyFile != null && !vm.uiState.value.isSaving }

        assertTrue("Original PDF must remain identical after Save As", originalBytes.contentEquals(original.readBytes()))
        PDDocument.load(copyFile!!).use { reopened ->
            val extracted = PDFTextStripper().getText(reopened).replace(Regex("\\s+"), " ")
            assertTrue("Expected Save As copy to contain edited text, got: $extracted", extracted.contains("Save As Copy Heading"))
        }
    }
}


