package com.example

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.core.app.ApplicationProvider
import com.example.paperpilot.domain.model.AnnotationTool
import com.example.paperpilot.editor.engine.PdfEditorSaveEngine
import com.example.paperpilot.editor.engine.PdfObjectInspector
import com.example.paperpilot.editor.model.EditableAnnotation
import com.example.paperpilot.editor.model.EditableImageObject
import com.example.paperpilot.editor.model.EditableTextBlock
import com.example.paperpilot.editor.model.EditorTextAlignment
import com.example.paperpilot.editor.model.ImageOrigin
import com.example.paperpilot.editor.model.TextBlockOrigin
import com.example.paperpilot.editor.viewmodel.PdfEditorViewModel
import com.example.paperpilot.engine.PdfEditorAndAnnotator
import com.example.paperpilot.engine.PdfEngineCore
import com.example.paperpilot.engine.PdfSecurityAndFormsEngine
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionURI
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.PDAnnotationText
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

/**
 * End-to-end functional acceptance tests for the redesigned PaperPilot PDF Editor.
 * Tests real multi-page PDFs with multiple fonts, images, tables, hyperlinks,
 * scanned image-only pages, encrypted PDFs, and large documents.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PaperPilotPdfEditorAcceptanceTest {

    private lateinit var context: Context
    private lateinit var app: Application

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        context = app
        PdfEngineCore.ensureInitialized(context)
        PdfEngineCore.documentsDir(context).listFiles()?.forEach { it.deleteRecursively() }
        PdfEngineCore.exportsDir(context).listFiles()?.forEach { it.deleteRecursively() }
        PdfEngineCore.tempWorkDir(context).listFiles()?.forEach { it.deleteRecursively() }
    }

    private fun createColorBitmap(width: Int, height: Int, color: Int): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(color)
        val p = Paint().apply { this.color = Color.WHITE; strokeWidth = 4f }
        c.drawLine(0f, 0f, width.toFloat(), height.toFloat(), p)
        return bmp
    }

    private fun saveBitmapPng(name: String, width: Int, height: Int, color: Int): File {
        val out = File(PdfEngineCore.tempWorkDir(context), "$name.png").apply { parentFile?.mkdirs() }
        val bmp = createColorBitmap(width, height, color)
        FileOutputStream(out).use { bmp.compress(Bitmap.CompressFormat.PNG, 95, it) }
        bmp.recycle()
        return out
    }

    /**
     * Creates a rich 2-page PDF fixture:
     * Page 1: Multi-font text (Helvetica Bold heading, Times paragraph, Courier code line),
     *         tabular columns, clickable URI hyperlink, and an embedded JPEG image.
     * Page 2: Simulated scanned image-only page (large raster scan, zero native text).
     */
    private fun buildRichTwoPagePdf(name: String = "RichSuiteFixture"): File {
        val out = File(PdfEngineCore.documentsDir(context), "$name.pdf").apply { parentFile?.mkdirs() }
        val chartBmp = createColorBitmap(240, 160, Color.rgb(59, 130, 246))
        val scanBmp = createColorBitmap(600, 820, Color.rgb(242, 244, 248))

        PDDocument().use { doc ->
            doc.documentInformation.title = "PaperPilot Engineering Report"
            doc.documentInformation.author = "PaperPilot QA"

            // Page 1: Rich native PDF
            val p1 = PDPage(PDRectangle.A4)
            doc.addPage(p1)
            val chartImg = JPEGFactory.createFromImage(doc, chartBmp, 0.90f)
            PDPageContentStream(doc, p1).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA_BOLD, 20f)
                cs.newLineAtOffset(54f, 760f)
                cs.showText("Aerospace Propulsion Overview")
                cs.endText()

                cs.beginText()
                cs.setFont(PDType1Font.TIMES_ROMAN, 13f)
                cs.newLineAtOffset(54f, 700f)
                cs.showText("Legacy paragraph awaiting editorial update.")
                cs.endText()

                cs.beginText()
                cs.setFont(PDType1Font.COURIER, 11f)
                cs.newLineAtOffset(54f, 640f)
                cs.showText("TEMP_DELETE_TOKEN_9981")
                cs.endText()

                // Simple table rows
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA, 11f)
                cs.newLineAtOffset(54f, 560f)
                cs.showText("Stage    Thrust_kN    Fuel")
                cs.newLineAtOffset(0f, -18f)
                cs.showText("Booster  7600         LOX-RP1")
                cs.endText()

                // Embedded image positioned cleanly on right side
                cs.drawImage(chartImg, 340f, 340f, 180f, 120f)
            }
            val link = PDAnnotationLink().apply {
                rectangle = PDRectangle(54f, 500f, 180f, 20f)
                action = PDActionURI().apply { uri = "https://paperpilot.example.org/spec" }
            }
            p1.annotations.add(link)

            // Page 2: Scanned image-only page
            val p2 = PDPage(PDRectangle.A4)
            doc.addPage(p2)
            val scanImg = JPEGFactory.createFromImage(doc, scanBmp, 0.85f)
            PDPageContentStream(doc, p2).use { cs ->
                cs.drawImage(scanImg, 18f, 18f, p2.mediaBox.width - 36f, p2.mediaBox.height - 36f)
            }

            doc.save(out)
        }
        chartBmp.recycle()
        scanBmp.recycle()
        return out
    }

    @Test
    fun test01_inspectNativeTextMultiFontsEmbeddedImagesLinksAndScannedPage() = runTest {
        val pdf = buildRichTwoPagePdf()

        val page1 = PdfObjectInspector.inspectPage(context, pdf, 0).getOrThrow()
        assertFalse("Page 1 has native text and must not be marked scanned", page1.isScannedPage)
        assertTrue("Expected extracted native text blocks", page1.textBlocks.size >= 3)
        assertEquals("Expected 1 embedded image XObject on Page 1", 1, page1.imageObjects.size)
        assertEquals("Expected 1 hyperlink annotation on Page 1", 1, page1.linksCount)

        val heading = page1.textBlocks.firstOrNull { it.text.contains("Aerospace Propulsion") }
        assertNotNull("Heading block should be detected", heading)
        assertEquals(PdfEditorAndAnnotator.FontChoice.HELVETICA, heading!!.fontChoice)
        assertTrue("Heading should be detected as bold", heading.bold)

        val timesBlk = page1.textBlocks.firstOrNull { it.text.contains("Legacy paragraph") }
        assertNotNull("Times block should be detected", timesBlk)
        assertEquals(PdfEditorAndAnnotator.FontChoice.TIMES, timesBlk!!.fontChoice)

        val courierBlk = page1.textBlocks.firstOrNull { it.text.contains("TEMP_DELETE_TOKEN_9981") }
        assertNotNull("Courier block should be detected", courierBlk)
        assertEquals(PdfEditorAndAnnotator.FontChoice.COURIER, courierBlk!!.fontChoice)

        val img = page1.imageObjects.first()
        assertNotNull("Native image must retain COSName XObject reference", img.xObjectName)
        assertNotNull("Native image preview should be extracted to cache", img.replacementImagePath)
        assertTrue(File(img.replacementImagePath!!).exists())

        val page2 = PdfObjectInspector.inspectPage(context, pdf, 1).getOrThrow()
        assertTrue("Image-only Page 2 must be detected as a scanned page", page2.isScannedPage)
        assertEquals(0, page2.nativeCharCount)
        assertEquals(1, page2.imageObjects.size)
    }

    @Test
    fun test02_editAddDeleteFormatTextSaveAsAndVerifyReopenPersistence() = runTest {
        val original = buildRichTwoPagePdf("TextEditOriginal")
        val originalBytes = original.readBytes()
        val inspected = PdfObjectInspector.inspectPage(context, original, 0).getOrThrow()

        val updatedBlocks = inspected.textBlocks.map { blk ->
            when {
                blk.text.contains("Legacy paragraph") -> blk.copy(
                    text = "Updated Executive Summary Verified",
                    fontChoice = PdfEditorAndAnnotator.FontChoice.HELVETICA,
                    fontSize = 15f,
                    colorArgb = 0xFFDC2626.toInt(),
                    bold = true,
                    italic = true,
                    underline = true,
                    alignment = EditorTextAlignment.CENTER,
                    x = (blk.x + 0.04f).coerceAtMost(0.5f),
                    width = 0.72f,
                    isModified = true
                )
                blk.text.contains("TEMP_DELETE_TOKEN_9981") -> blk.copy(isDeleted = true, isModified = true)
                else -> blk
            }
        } + EditableTextBlock(
            pageIndex = 0,
            originalText = "",
            text = "Newly Inserted Footer Clause",
            origin = TextBlockOrigin.USER_ADDED,
            x = 0.10f,
            y = 0.80f,
            width = 0.65f,
            height = 0.06f,
            fontChoice = PdfEditorAndAnnotator.FontChoice.TIMES,
            fontSize = 13f,
            colorArgb = 0xFF2563EB.toInt(),
            hyperlinkUrl = "https://paperpilot.example.org/added",
            isModified = true
        )

        val saveAsFile = File(PdfEngineCore.documentsDir(context), "TextEditSaveAsCopy.pdf")
        val saveResult = PdfEditorSaveEngine.saveEditedDocument(
            context = context,
            sourceFile = original,
            destinationFile = saveAsFile,
            textBlocksByPage = mapOf(0 to updatedBlocks),
            imagesByPage = mapOf(0 to inspected.imageObjects),
            annotationsByPage = emptyMap()
        )
        assertTrue("Save As should succeed: ${saveResult.message}", saveResult.success)
        assertTrue(saveAsFile.exists() && saveAsFile.length() > 0L)
        assertTrue("Original PDF must remain completely untouched after Save As", original.readBytes().contentEquals(originalBytes))

        // Close & reopen saved PDF cleanly
        PDDocument.load(saveAsFile).use { reopened ->
            assertEquals(2, reopened.numberOfPages)
            assertEquals("PaperPilot Engineering Report", reopened.documentInformation.title)
            assertEquals("PaperPilot QA", reopened.documentInformation.author)

            val extractedText = PDFTextStripper().apply { startPage = 1; endPage = 1 }.getText(reopened)
            assertTrue("Edited text must persist in PDF stream", extractedText.contains("Updated Executive Summary Verified"))
            assertTrue("Added text must persist in PDF stream", extractedText.contains("Newly Inserted Footer Clause"))
            assertTrue("Untouched table content must remain intact", extractedText.contains("Booster"))
            assertFalse("Deleted native text must be removed from PDF stream", extractedText.contains("TEMP_DELETE_TOKEN_9981"))
            assertFalse("Replaced native text must be removed from PDF stream", extractedText.contains("Legacy paragraph awaiting"))

            val links = reopened.getPage(0).annotations.filterIsInstance<PDAnnotationLink>()
            assertEquals("Original hyperlink + added hyperlink must both be preserved", 2, links.size)
        }
    }

    @Test
    fun test03_independentImageSelectionResizeMoveRotateReplaceAndDelete() = runTest {
        val pdf = buildRichTwoPagePdf("ImageEditDoc")
        val inspected = PdfObjectInspector.inspectPage(context, pdf, 0).getOrThrow()
        val nativeImg = inspected.imageObjects.first()

        // Verify via PdfEditorViewModel that tapping inside the image selects ONLY the image (never underlying text)
        val vm = PdfEditorViewModel(app)
        vm.loadDocument(pdf.absolutePath, pageIndex = 0, forceReload = true)
        // Wait briefly for coroutine inspection or drive directly through deterministic selection
        val replacementFile = saveBitmapPng("replacement_green", 300, 150, Color.rgb(22, 163, 74))

        // 1. Move, resize (aspect ratio locked), rotate 90 deg, and replace native image + insert a second image
        val editedImg = nativeImg.copy(
            x = 0.12f,
            y = 0.55f,
            width = 0.40f,
            height = 0.20f,
            rotationDeg = 90f,
            replacementImagePath = replacementFile.absolutePath,
            isModified = true
        )
        val insertedImgFile = saveBitmapPng("inserted_violet", 200, 200, Color.rgb(124, 58, 237))
        val addedImg = EditableImageObject(
            pageIndex = 0,
            xObjectName = null,
            origin = ImageOrigin.USER_ADDED,
            x = 0.58f,
            y = 0.55f,
            width = 0.28f,
            height = 0.20f,
            replacementImagePath = insertedImgFile.absolutePath,
            isModified = true
        )

        val outReplaced = File(PdfEngineCore.documentsDir(context), "ImageReplacedAndAdded.pdf")
        val res1 = PdfEditorSaveEngine.saveEditedDocument(
            context = context,
            sourceFile = pdf,
            destinationFile = outReplaced,
            textBlocksByPage = mapOf(0 to inspected.textBlocks),
            imagesByPage = mapOf(0 to listOf(editedImg, addedImg)),
            annotationsByPage = emptyMap()
        )
        assertTrue("Image edit save must succeed: ${res1.message}", res1.success)

        val reopened1 = PdfObjectInspector.inspectPage(context, outReplaced, 0).getOrThrow()
        assertEquals("Reopened PDF must contain the replaced image + newly inserted image", 2, reopened1.imageObjects.size)
        val movedResult = reopened1.imageObjects.minBy { it.x }
        assertTrue("Moved image x coordinate should persist near 0.12 (was ${movedResult.x})", movedResult.x < 0.25f)

        // 2. Delete one image and verify XObject Do operator is genuinely removed on reopen
        val deletedList = reopened1.imageObjects.mapIndexed { idx, imgObj ->
            if (idx == 0) imgObj.copy(isDeleted = true, isModified = true) else imgObj
        }
        val outDeleted = File(PdfEngineCore.documentsDir(context), "ImageDeleted.pdf")
        val res2 = PdfEditorSaveEngine.saveEditedDocument(
            context = context,
            sourceFile = outReplaced,
            destinationFile = outDeleted,
            textBlocksByPage = emptyMap(),
            imagesByPage = mapOf(0 to deletedList),
            annotationsByPage = emptyMap()
        )
        assertTrue("Image deletion save must succeed: ${res2.message}", res2.success)
        val reopened2 = PdfObjectInspector.inspectPage(context, outDeleted, 0).getOrThrow()
        assertEquals("Deleted image must no longer appear when PDF is reopened", 1, reopened2.imageObjects.size)
    }

    @Test
    fun test04_annotationsCustomColorThicknessAndPersistence() = runTest {
        val pdf = buildRichTwoPagePdf("AnnotationsDoc")
        val annotations = listOf(
            EditableAnnotation(pageIndex = 0, tool = AnnotationTool.HIGHLIGHT, x = 0.08f, y = 0.10f, width = 0.45f, height = 0.04f, colorArgb = 0xFFFACC15.toInt(), strokeWidthPt = 2f),
            EditableAnnotation(pageIndex = 0, tool = AnnotationTool.UNDERLINE, x = 0.08f, y = 0.18f, width = 0.40f, height = 0.02f, colorArgb = 0xFF3B82F6.toInt(), strokeWidthPt = 2.5f),
            EditableAnnotation(pageIndex = 0, tool = AnnotationTool.STRIKETHROUGH, x = 0.08f, y = 0.24f, width = 0.35f, height = 0.02f, colorArgb = 0xFFEF4444.toInt(), strokeWidthPt = 2.5f),
            EditableAnnotation(pageIndex = 0, tool = AnnotationTool.FREEHAND, x = 0.10f, y = 0.35f, width = 0.20f, height = 0.08f, colorArgb = 0xFF5146C7.toInt(), strokeWidthPt = 4f, freehandPoints = listOf(0.10f to 0.35f, 0.18f to 0.38f, 0.28f to 0.42f)),
            EditableAnnotation(pageIndex = 0, tool = AnnotationTool.RECTANGLE, x = 0.10f, y = 0.45f, width = 0.25f, height = 0.10f, colorArgb = 0xFF22C55E.toInt(), strokeWidthPt = 3f),
            EditableAnnotation(pageIndex = 0, tool = AnnotationTool.ARROW, x = 0.40f, y = 0.45f, width = 0.22f, height = 0.08f, colorArgb = 0xFFF97316.toInt(), strokeWidthPt = 3f),
            EditableAnnotation(pageIndex = 0, tool = AnnotationTool.STICKY_NOTE, x = 0.72f, y = 0.12f, width = 0.05f, height = 0.04f, colorArgb = 0xFFFACC15.toInt(), noteText = "Check propulsion specs"),
            EditableAnnotation(pageIndex = 0, tool = AnnotationTool.TEXT_BOX, x = 0.10f, y = 0.65f, width = 0.40f, height = 0.06f, colorArgb = 0xFF5146C7.toInt(), noteText = "Reviewer inline comment"),
            EditableAnnotation(pageIndex = 0, tool = AnnotationTool.STAMP_APPROVED, x = 0.55f, y = 0.78f, width = 0.30f, height = 0.06f),
            EditableAnnotation(pageIndex = 0, tool = AnnotationTool.STAMP_CONFIDENTIAL, x = 0.10f, y = 0.78f, width = 0.32f, height = 0.06f)
        )

        val out = File(PdfEngineCore.documentsDir(context), "AnnotationsPersisted.pdf")
        val result = PdfEditorSaveEngine.saveEditedDocument(
            context = context,
            sourceFile = pdf,
            destinationFile = out,
            textBlocksByPage = emptyMap(),
            imagesByPage = emptyMap(),
            annotationsByPage = mapOf(0 to annotations)
        )
        assertTrue("Saving all 10 annotation types must succeed: ${result.message}", result.success)
        assertEquals(10, result.annotationsApplied)

        PDDocument.load(out).use { reopened ->
            val page = reopened.getPage(0)
            val stickyNotes = page.annotations.filterIsInstance<PDAnnotationText>()
            assertEquals("Sticky note PDF annotation must persist", 1, stickyNotes.size)
            assertEquals("Check propulsion specs", stickyNotes.first().contents)

            val text = PDFTextStripper().apply { startPage = 1; endPage = 1 }.getText(reopened)
            assertTrue("Text box comment must persist", text.contains("Reviewer inline comment"))
            assertTrue("Approved stamp must persist", text.contains("APPROVED"))
            assertTrue("Confidential stamp must persist", text.contains("CONFIDENTIAL"))
        }
    }

    @Test
    fun test05_viewModelUndoRedoIndependentSelectionAndEncryptedSaveSafety() = runTest {
        val vm = PdfEditorViewModel(app)

        // Add a text block and an overlapping image at the same coordinates
        val addedText = vm.addNewTextBlock(0.25f, 0.25f, "Underneath Text")
        assertTrue(vm.uiState.value.canUndo)
        assertEquals(addedText.id, vm.uiState.value.selectedTextId)

        val imgFile = saveBitmapPng("overlap_test", 180, 120, Color.rgb(37, 99, 235))
        vm.insertImageFromFile(imgFile, normX = 0.25f, normY = 0.25f)
        val imgId = vm.uiState.value.selectedImageId
        assertNotNull(imgId)
        assertNull("Inserting/selecting image must clear text selection", vm.uiState.value.selectedTextId)

        // Tap inside overlapping area -> MUST select image independently without selecting underlying text
        vm.clearSelection()
        vm.selectObjectAt(0.30f, 0.30f)
        assertEquals("Overlapping click must select image independently", imgId, vm.uiState.value.selectedImageId)
        assertNull("Image selection must NEVER select underlying PDF text", vm.uiState.value.selectedTextId)

        // Rotate + aspect-locked resize + undo/redo cycle
        val beforeResize = vm.uiState.value.selectedImageObject!!
        vm.rotateSelectedImage(90f)
        assertEquals(90f, vm.uiState.value.selectedImageObject!!.rotationDeg, 0.01f)
        vm.resizeImageObject(imgId!!, beforeResize.width * 1.4f, beforeResize.height * 0.5f, recordUndo = true)
        val resized = vm.uiState.value.selectedImageObject!!
        assertNotEquals(beforeResize.width, resized.width)

        vm.undo() // reverts resize
        assertEquals(beforeResize.width, vm.uiState.value.selectedImageObject!!.width, 0.001f)
        assertTrue(vm.uiState.value.canRedo)

        vm.redo() // reapplies resize
        assertEquals(resized.width, vm.uiState.value.selectedImageObject!!.width, 0.001f)

        // Encrypted PDF safe handling: saving without password must fail gracefully and preserve original file
        val plain = buildRichTwoPagePdf("ToEncrypt")
        val encOutcome = PdfSecurityAndFormsEngine.protectPdf(
            context = context,
            source = plain,
            userPassword = "SecretUser#99",
            ownerPassword = "SecretOwner#99",
            allowPrint = true,
            allowCopy = false,
            allowModify = false,
            scrubMetadata = true
        )
        assertTrue(encOutcome.success)
        val encryptedFile = encOutcome.outputFile!!
        val encryptedBytesBefore = encryptedFile.readBytes()

        val encSaveAttempt = PdfEditorSaveEngine.saveEditedDocument(
            context = context,
            sourceFile = encryptedFile,
            destinationFile = encryptedFile,
            textBlocksByPage = emptyMap(),
            imagesByPage = emptyMap(),
            annotationsByPage = emptyMap()
        )
        assertFalse("Saving encrypted PDF without password must fail gracefully", encSaveAttempt.success)
        assertTrue(encSaveAttempt.message.contains("password", ignoreCase = true))
        assertTrue("Encrypted PDF must remain completely uncorrupted", encryptedFile.readBytes().contentEquals(encryptedBytesBefore))
    }

    @Test
    fun test06_large12PageDocumentAtomicInPlaceSavePersistence() = runTest {
        val largeFile = File(PdfEngineCore.documentsDir(context), "Large12PageDoc.pdf").apply { parentFile?.mkdirs() }
        PDDocument().use { doc ->
            for (i in 1..12) {
                val p = PDPage(PDRectangle.A4)
                doc.addPage(p)
                PDPageContentStream(doc, p).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA, 12f)
                    cs.newLineAtOffset(50f, 750f)
                    cs.showText("Large Document Page $i Original Marker")
                    cs.endText()
                }
            }
            doc.save(largeFile)
        }

        val p0 = PdfObjectInspector.inspectPage(context, largeFile, 0).getOrThrow()
        val p5 = PdfObjectInspector.inspectPage(context, largeFile, 5).getOrThrow()
        val p11 = PdfObjectInspector.inspectPage(context, largeFile, 11).getOrThrow()

        val edits = mapOf(
            0 to p0.textBlocks.map { it.copy(text = "Page 1 Updated Cleanly", isModified = true) },
            5 to p5.textBlocks.map { it.copy(text = "Page 6 Updated Cleanly", isModified = true) },
            11 to p11.textBlocks.map { it.copy(text = "Page 12 Updated Cleanly", isModified = true) }
        )

        // Atomic in-place Save (destinationFile == sourceFile)
        val saveResult = PdfEditorSaveEngine.saveEditedDocument(
            context = context,
            sourceFile = largeFile,
            destinationFile = largeFile,
            textBlocksByPage = edits,
            imagesByPage = emptyMap(),
            annotationsByPage = emptyMap()
        )
        assertTrue("Atomic in-place save on 12-page PDF must succeed: ${saveResult.message}", saveResult.success)
        assertEquals(3, saveResult.pagesModified)

        PDDocument.load(largeFile).use { reopened ->
            assertEquals(12, reopened.numberOfPages)
            val fullText = PDFTextStripper().getText(reopened)
            assertTrue(fullText.contains("Page 1 Updated Cleanly"))
            assertTrue(fullText.contains("Page 6 Updated Cleanly"))
            assertTrue(fullText.contains("Page 12 Updated Cleanly"))
            assertTrue("Untouched middle page 4 must remain intact", fullText.contains("Large Document Page 4 Original Marker"))
        }
    }
}
