package com.example

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.compose.ui.geometry.Offset
import androidx.test.core.app.ApplicationProvider
import com.example.paperpilot.editor.engine.PdfEditorSaveEngine
import com.example.paperpilot.editor.engine.SignatureImageFormat
import com.example.paperpilot.editor.engine.SignatureImageProcessor
import com.example.paperpilot.editor.engine.SignatureImageStore
import com.example.paperpilot.editor.model.EditableImageObject
import com.example.paperpilot.editor.model.ImageOrigin
import com.example.paperpilot.editor.model.ImageResizeCorner
import com.example.paperpilot.editor.viewmodel.PdfEditorViewModel
import com.example.paperpilot.engine.PdfEngineCore
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UploadSignatureVerificationTest {

    private lateinit var app: Application
    private lateinit var context: Context

    @Before
    fun setUp() {
        app = ApplicationProvider.getApplicationContext()
        context = app
        PdfEngineCore.ensureInitialized(context)
        SignatureImageStore.deleteReusableSignature(context, isInitials = false)
        SignatureImageStore.deleteReusableSignature(context, isInitials = true)
    }

    private fun createWhiteBgSignatureBitmap(width: Int = 400, height: Int = 160): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            setHasAlpha(true)
            eraseColor(Color.WHITE)
        }
        val inkColor = Color.rgb(18, 42, 128)
        val startX = (width * 0.22f).toInt().coerceIn(0, width - 1)
        val endX = (width * 0.78f).toInt().coerceIn(startX, width - 1)
        for (x in startX..endX) {
            val yCenter = (height / 2) + ((x - width / 2) / 8)
            for (dy in -4..4) {
                val y = (yCenter + dy).coerceIn(0, height - 1)
                bmp.setPixel(x, y, inkColor)
            }
        }
        return bmp
    }

    private fun createTransparentPngSignatureBitmap(width: Int = 360, height: Int = 140): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply {
            setHasAlpha(true)
            eraseColor(Color.TRANSPARENT)
        }
        val inkColor = Color.rgb(15, 23, 42)
        val startX = (width * 0.18f).toInt().coerceIn(0, width - 1)
        val endX = (width * 0.82f).toInt().coerceIn(startX, width - 1)
        for (x in startX..endX) {
            val yCenter = height / 2
            for (dy in -3..3) {
                val y = (yCenter + dy).coerceIn(0, height - 1)
                bmp.setPixel(x, y, inkColor)
            }
        }
        return bmp
    }

    private fun encodeBitmap(bmp: Bitmap, format: Bitmap.CompressFormat): ByteArray {
        val out = ByteArrayOutputStream()
        bmp.compress(format, 100, out)
        return out.toByteArray()
    }

    private fun createTwoPageSamplePdf(name: String): File {
        val file = File(PdfEngineCore.tempWorkDir(context), "$name.pdf").apply { parentFile?.mkdirs() }
        PDDocument().use { doc ->
            repeat(2) { idx ->
                val page = PDPage(PDRectangle.LETTER)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA_BOLD, 16f)
                    cs.newLineAtOffset(72f, 700f)
                    cs.showText("PaperPilot Agreement - Page ${idx + 1}")
                    cs.endText()
                }
            }
            doc.save(file)
        }
        return file
    }

    @Test
    fun validateFormatAndSize_acceptsPngJpgJpeg_andRejectsUnsupportedAndOversized() {
        val bmp = createWhiteBgSignatureBitmap(120, 60)
        val pngBytes = encodeBitmap(bmp, Bitmap.CompressFormat.PNG)
        val jpgBytes = encodeBitmap(bmp, Bitmap.CompressFormat.JPEG)
        bmp.recycle()

        val pngRes = SignatureImageProcessor.validateFormatAndSize("sig.png", "image/png", pngBytes)
        assertTrue(pngRes.isSuccess)
        assertEquals(SignatureImageFormat.PNG, pngRes.getOrNull())

        val jpgRes = SignatureImageProcessor.validateFormatAndSize("sig.jpg", "image/jpeg", jpgBytes)
        assertTrue(jpgRes.isSuccess)
        assertEquals(SignatureImageFormat.JPG, jpgRes.getOrNull())

        val jpegRes = SignatureImageProcessor.validateFormatAndSize("sig.jpeg", "image/jpeg", jpgBytes)
        assertTrue(jpegRes.isSuccess)
        assertEquals(SignatureImageFormat.JPG, jpegRes.getOrNull())

        // Unsupported formats rejected
        val gifHeader = byteArrayOf('G'.code.toByte(), 'I'.code.toByte(), 'F'.code.toByte(), '8'.code.toByte(), '9'.code.toByte(), 'a'.code.toByte())
        val gifRes = SignatureImageProcessor.validateFormatAndSize("anim.gif", "image/gif", gifHeader)
        assertTrue("GIF should be rejected", gifRes.isFailure)

        val pdfHeader = "%PDF-1.7\n".toByteArray()
        val pdfRes = SignatureImageProcessor.validateFormatAndSize("doc.pdf", "application/pdf", pdfHeader)
        assertTrue("PDF should be rejected", pdfRes.isFailure)

        // > 5 MB rejected
        val oversized = ByteArray((SignatureImageProcessor.MAX_UPLOAD_BYTES + 1).toInt())
        pngBytes.copyInto(oversized, endIndex = pngBytes.size.coerceAtMost(oversized.size))
        val sizeRes = SignatureImageProcessor.validateFormatAndSize("huge.png", "image/png", oversized)
        assertTrue("Files over 5 MB must be rejected", sizeRes.isFailure)
        assertTrue(sizeRes.exceptionOrNull()?.message?.contains("5 MB") == true)
    }

    @Test
    fun whiteBackgroundDetection_andRemoval_producesCleanTransparentSignature() {
        val whiteBgBmp = createWhiteBgSignatureBitmap()
        assertFalse("Opaque white-bg image has no native transparency", SignatureImageProcessor.hasNativeTransparency(whiteBgBmp))
        assertTrue("White background should be detected automatically", SignatureImageProcessor.detectWhiteBackground(whiteBgBmp))

        val cleaned = SignatureImageProcessor.removeWhiteBackground(whiteBgBmp)
        assertTrue("Cleaned bitmap must have alpha transparency", SignatureImageProcessor.hasNativeTransparency(cleaned))
        // Corner background pixel becomes fully transparent
        assertEquals(0, Color.alpha(cleaned.getPixel(5, 5)))
        // Center ink pixel remains opaque
        val midInkAlpha = Color.alpha(cleaned.getPixel(195, 80))
        assertTrue("Signature ink pixel should remain opaque (alpha=$midInkAlpha)", midInkAlpha > 200)

        whiteBgBmp.recycle()
        cleaned.recycle()
    }

    @Test
    fun transparentPngBackground_isPreservedIntact() {
        val transparentBmp = createTransparentPngSignatureBitmap()
        assertTrue("Native transparent PNG should be detected", SignatureImageProcessor.hasNativeTransparency(transparentBmp))

        val savedFile = SignatureImageStore.saveReusableSignature(context, transparentBmp, isInitials = false)
        val reloaded = SignatureImageProcessor.loadLocalSignatureFile(savedFile).getOrThrow()

        assertTrue("Reloaded PNG should preserve transparency", reloaded.hasNativeTransparency)
        assertEquals(0, Color.alpha(reloaded.bitmap.getPixel(4, 4)))

        transparentBmp.recycle()
        reloaded.bitmap.recycle()
    }

    @Test
    fun trimAndCrop_reduceSignatureBoundsCleanly() {
        val whiteBgBmp = createWhiteBgSignatureBitmap(400, 200)
        val cleaned = SignatureImageProcessor.removeWhiteBackground(whiteBgBmp)
        val trimmed = SignatureImageProcessor.trimSignatureMargins(cleaned, treatNearWhiteAsEmpty = false, paddingPx = 8)

        assertTrue("Trimmed width (${trimmed.width}) should be smaller than original (400)", trimmed.width < 320)
        assertTrue("Trimmed height (${trimmed.height}) should be smaller than original (200)", trimmed.height < 150)

        val cropped = SignatureImageProcessor.cropNormalized(trimmed, left = 0.1f, top = 0.1f, right = 0.9f, bottom = 0.9f)
        assertTrue(cropped.width < trimmed.width)
        assertTrue(cropped.height < trimmed.height)

        whiteBgBmp.recycle()
        cleaned.recycle()
        trimmed.recycle()
        cropped.recycle()
    }

    @Test
    fun drawnStrokes_renderToCrispTransparentBitmap() {
        val stroke = listOf(Offset(20f, 80f), Offset(100f, 30f), Offset(220f, 90f))
        val bmp = SignatureImageProcessor.renderDrawnStrokesToBitmap(
            strokes = listOf(stroke),
            canvasWidth = 300f,
            canvasHeight = 140f
        )
        assertNotNull(bmp)
        assertTrue(SignatureImageProcessor.hasNativeTransparency(bmp!!))
        bmp.recycle()
    }

    @Test
    fun signatureStore_savesReloadsReplacesAndRemovesReusableSignature() {
        assertNull(SignatureImageStore.getReusableSignatureFile(context, isInitials = false))

        val firstBmp = createTransparentPngSignatureBitmap(300, 120)
        val saved = SignatureImageStore.saveReusableSignature(context, firstBmp, isInitials = false)
        assertTrue(saved.exists())
        assertEquals(saved.absolutePath, SignatureImageStore.getReusableSignatureFile(context, false)?.absolutePath)

        // Stamp copy is independent of reusable file
        val stampCopy = SignatureImageStore.createStampCopy(context, saved, isInitials = false)
        assertTrue(stampCopy.exists())

        // Remove reusable signature; existing stamp copy remains intact
        assertTrue(SignatureImageStore.deleteReusableSignature(context, isInitials = false))
        assertNull(SignatureImageStore.getReusableSignatureFile(context, isInitials = false))
        assertTrue("Existing stamped file must not be deleted when reusable signature is removed", stampCopy.exists())

        firstBmp.recycle()
    }

    @Test
    fun stampUploadedSignature_acrossMultiplePages_resizeCornersRotateAndExportLosslessPdf() = runTest {
        val srcPdf = createTwoPageSamplePdf("signature_multipage_src")
        val outPdf = File(PdfEngineCore.exportsDir(context), "signature_multipage_signed.pdf")

        val rawBmp = createWhiteBgSignatureBitmap(480, 160) // 3:1 aspect ratio
        val cleaned = SignatureImageProcessor.removeWhiteBackground(rawBmp)
        val savedReusable = SignatureImageStore.saveReusableSignature(context, cleaned, isInitials = false)
        val stampPage1 = SignatureImageStore.createStampCopy(context, savedReusable, isInitials = false)
        val stampPage2 = SignatureImageStore.createStampCopy(context, savedReusable, isInitials = false)
        rawBmp.recycle()
        cleaned.recycle()

        val vm = PdfEditorViewModel(app)
        // Stamp on Page 0
        val sig1 = vm.insertSignatureImage(stampPage1, isInitials = false, normX = 0.25f, normY = 0.70f)
        assertEquals(ImageOrigin.SIGNATURE, sig1.origin)
        assertTrue(sig1.lockAspectRatio)

        // Move via drag delta
        vm.moveImageObjectByDelta(sig1.id, 0.08f, -0.05f)
        val moved = vm.uiState.value.imagesByPage[0]!!.first { it.id == sig1.id }
        assertEquals(sig1.x + 0.08f, moved.x, 0.002f)
        assertEquals(sig1.y - 0.05f, moved.y, 0.002f)

        // Resize via TOP_START and BOTTOM_END corners while maintaining aspect ratio
        val pageAspect = vm.uiState.value.pageWidthPt / vm.uiState.value.pageHeightPt
        val expectedRatio = moved.aspectRatio
        vm.resizeImageObjectFromCorner(sig1.id, ImageResizeCorner.BOTTOM_END, 0.08f, 0.02f)
        val resizedBottomEnd = vm.uiState.value.imagesByPage[0]!!.first { it.id == sig1.id }
        assertTrue(resizedBottomEnd.width > moved.width)
        val visualAspectAfterBottomEnd = (resizedBottomEnd.width * pageAspect) / resizedBottomEnd.height
        assertTrue(
            "Aspect ratio should be maintained after BOTTOM_END resize (expected $expectedRatio, actual $visualAspectAfterBottomEnd)",
            abs(visualAspectAfterBottomEnd - expectedRatio) < 0.15f
        )

        vm.resizeImageObjectFromCorner(sig1.id, ImageResizeCorner.TOP_START, -0.04f, -0.01f)
        val resizedTopStart = vm.uiState.value.imagesByPage[0]!!.first { it.id == sig1.id }
        assertTrue("TOP_START drag outward should expand width", resizedTopStart.width > resizedBottomEnd.width)

        // Rotate arbitrary angle (25 degrees)
        vm.rotateSelectedImage(25f)
        val rotated1 = vm.uiState.value.imagesByPage[0]!!.first { it.id == sig1.id }
        assertEquals(25f, rotated1.rotationDeg, 0.01f)

        // Prepare second page signature rotated -15 degrees (345 degrees)
        val sig2 = EditableImageObject(
            pageIndex = 1,
            origin = ImageOrigin.SIGNATURE,
            x = 0.40f,
            y = 0.72f,
            width = 0.28f,
            height = 0.08f,
            aspectRatio = 3f,
            lockAspectRatio = true,
            rotationDeg = 345f,
            replacementImagePath = stampPage2.absolutePath,
            isModified = true
        )

        val saveResult = PdfEditorSaveEngine.saveEditedDocument(
            context = context,
            sourceFile = srcPdf,
            destinationFile = outPdf,
            textBlocksByPage = emptyMap(),
            imagesByPage = mapOf(
                0 to listOf(rotated1),
                1 to listOf(sig2)
            ),
            annotationsByPage = emptyMap()
        )

        assertTrue("Exported PDF save must succeed: ${saveResult.message}", saveResult.success)
        assertEquals(2, saveResult.pagesModified)
        assertEquals(2, saveResult.imageEditsApplied)
        assertTrue(outPdf.exists() && outPdf.length() > srcPdf.length())

        // Verify both pages contain embedded lossless XObject image streams
        PDDocument.load(outPdf).use { exportedDoc ->
            assertEquals(2, exportedDoc.numberOfPages)
            for (p in 0 until 2) {
                val xObjects = exportedDoc.getPage(p).resources.xObjectNames.toList()
                assertTrue("Page ${p + 1} must contain stamped signature image XObject", xObjects.isNotEmpty())
            }
        }
    }
}
