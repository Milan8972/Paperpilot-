package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.core.app.ApplicationProvider
import com.example.paperpilot.domain.model.SignatureCreationMethod
import com.example.paperpilot.domain.model.SignatureEditParams
import com.example.paperpilot.domain.model.SignaturePageScope
import com.example.paperpilot.domain.model.SignaturePlacementConfig
import com.example.paperpilot.domain.model.SignaturePositionPreset
import com.example.paperpilot.domain.model.TypedSignatureFont
import com.example.paperpilot.engine.BulkSignatureEngine
import com.example.paperpilot.engine.ConversionAndImageEngine
import com.example.paperpilot.engine.PdfEngineCore
import com.example.paperpilot.engine.PdfPageManager
import com.example.paperpilot.engine.PdfReaderRenderer
import com.example.paperpilot.engine.PdfSecurityAndFormsEngine
import com.tom_roush.pdfbox.pdmodel.PDDocument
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
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipFile

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BulkSignatureAcceptanceTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        PdfEngineCore.ensureInitialized(context)
        PdfEngineCore.documentsDir(context).listFiles()?.forEach { it.deleteRecursively() }
        PdfEngineCore.exportsDir(context).listFiles()?.forEach { it.deleteRecursively() }
        PdfEngineCore.signaturesDir(context).listFiles()?.forEach { it.deleteRecursively() }
        BulkSignatureEngine.cleanupTemporarySignatureFiles(context)
    }

    private fun createTransparentPngSignatureFile(): File {
        val bmp = Bitmap.createBitmap(320, 120, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.TRANSPARENT)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(23, 17, 63)
            strokeWidth = 6f
            style = Paint.Style.STROKE
        }
        c.drawLine(30f, 80f, 280f, 40f, p)
        c.drawLine(50f, 40f, 250f, 95f, p)
        val file = File(BulkSignatureEngine.signatureTempDir(context), "transparent_sig.png")
        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bmp.recycle()
        return file
    }

    private fun createOpaqueWhiteBgJpgSignatureFile(): File {
        val bmp = Bitmap.createBitmap(300, 120, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.WHITE)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(18, 18, 22)
            strokeWidth = 8f
            style = Paint.Style.STROKE
        }
        c.drawLine(40f, 60f, 260f, 60f, p)
        val file = File(BulkSignatureEngine.signatureTempDir(context), "photo_sig.jpg")
        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        bmp.recycle()
        return file
    }

    @Test
    fun acceptance1_multiPdfInspection_detectsValidEncryptedAndCorruptedFiles() = runTest {
        val valid1 = ConversionAndImageEngine.textOrHtmlToPdf(context, "ContractA", "Agreement A page 1", false).outputFile!!
        val valid2 = ConversionAndImageEngine.textOrHtmlToPdf(context, "ContractB", "Agreement B page 1", false).outputFile!!
        val encrypted = PdfSecurityAndFormsEngine.protectPdf(
            context = context,
            source = valid1,
            userPassword = "secret",
            ownerPassword = "owner",
            allowPrint = true,
            allowCopy = false,
            allowModify = false
        ).outputFile!!
        val corrupt = File(PdfEngineCore.documentsDir(context), "broken.pdf").apply {
            writeText("NOT_A_PDF_FILE_CONTENT")
        }

        val item1 = BulkSignatureEngine.inspectPdfForBulkSign(context, valid1)
        val item2 = BulkSignatureEngine.inspectPdfForBulkSign(context, valid2)
        val encItem = BulkSignatureEngine.inspectPdfForBulkSign(context, encrypted)
        val badItem = BulkSignatureEngine.inspectPdfForBulkSign(context, corrupt)

        assertNull(item1.validationError)
        assertEquals(1, item1.pageCount)
        assertTrue(item1.fileSizeBytes > 0L)

        assertNull(item2.validationError)
        assertEquals(1, item2.pageCount)

        assertTrue(encItem.isEncrypted)
        assertNotNull(encItem.validationError)

        assertFalse(badItem.isEncrypted)
        assertNotNull(badItem.validationError)
    }

    @Test
    fun acceptance2And3_transparentPngUpload_whiteBgRemoval_typedFonts_andSavedLibrary() = runTest {
        // 1. Transparent PNG upload preserves alpha
        val pngFile = createTransparentPngSignatureFile()
        val decodedPng = BulkSignatureEngine.decodeSignatureBitmapFromFile(pngFile).getOrThrow()
        assertEquals(Bitmap.Config.ARGB_8888, decodedPng.config)
        assertEquals("Corner pixel must remain transparent", 0, Color.alpha(decodedPng.getPixel(0, 0)))

        // 2. JPG photo decode + white-background removal + crop + resize + auto-trim
        val jpgFile = createOpaqueWhiteBgJpgSignatureFile()
        val decodedJpg = BulkSignatureEngine.decodeSignatureBitmapFromFile(jpgFile).getOrThrow()
        assertEquals(Bitmap.Config.ARGB_8888, decodedJpg.config)
        assertTrue(decodedJpg.width > 0 && decodedJpg.height > 0)

        // Build deterministic white-paper + dark-ink bitmap (independent of Robolectric JPEG stub colors)
        val whitePaperBmp = Bitmap.createBitmap(300, 120, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.WHITE)
            for (x in 50..250) {
                for (y in 56..64) setPixel(x, y, Color.rgb(18, 18, 22))
            }
        }
        assertEquals(255, Color.alpha(whitePaperBmp.getPixel(0, 0)))

        val editedNoTrim = BulkSignatureEngine.processEditedSignatureBitmap(
            raw = whitePaperBmp,
            params = SignatureEditParams(
                cropLeft = 0.05f,
                cropRight = 0.95f,
                cropTop = 0.1f,
                cropBottom = 0.9f,
                resizeScalePercent = 80,
                removeWhiteBackground = true,
                autoTrimTransparency = false
            )
        )
        assertEquals(Bitmap.Config.ARGB_8888, editedNoTrim.config)
        assertTrue("White background should become transparent", Color.alpha(editedNoTrim.getPixel(0, 0)) < 20)

        val edited = BulkSignatureEngine.processEditedSignatureBitmap(
            raw = whitePaperBmp,
            params = SignatureEditParams(
                cropLeft = 0.05f,
                cropRight = 0.95f,
                cropTop = 0.1f,
                cropBottom = 0.9f,
                resizeScalePercent = 80,
                removeWhiteBackground = true,
                autoTrimTransparency = true
            )
        )
        assertEquals(Bitmap.Config.ARGB_8888, edited.config)
        assertTrue(edited.width in 32..300)
        assertTrue("Auto-trim should tighten vertical empty margins", edited.height < editedNoTrim.height)
        whitePaperBmp.recycle()
        editedNoTrim.recycle()

        // 3. All 4 Typed signature fonts generate crisp transparent bitmaps
        TypedSignatureFont.entries.forEach { font ->
            val typed = BulkSignatureEngine.renderTypedSignatureBitmap("Alex Rivera", font)
            assertTrue(typed.width >= 200)
            assertTrue(typed.height >= 80)
            assertEquals(0, Color.alpha(typed.getPixel(0, 0)))
            typed.recycle()
        }

        // 4. Save, reload, and delete from signature library
        val saved = BulkSignatureEngine.saveSignatureToLibrary(
            context = context,
            bitmap = decodedPng,
            label = "Executive Ink",
            method = SignatureCreationMethod.DRAW
        ).getOrThrow()
        assertTrue(File(saved.filePath).exists())

        val reloaded = BulkSignatureEngine.loadSavedSignatures(context)
        assertEquals(1, reloaded.size)
        assertEquals("Executive Ink", reloaded.first().label)

        val afterDelete = BulkSignatureEngine.deleteSavedSignature(context, saved.id)
        assertTrue(afterDelete.isEmpty())
        assertFalse(File(saved.filePath).exists())

        decodedPng.recycle()
        decodedJpg.recycle()
        edited.recycle()
    }

    @Test
    fun acceptance4To8_bulkSignSpecificPages_presetsRotationOpacity_zipExport_andOriginalsUntouched() = runTest {
        // Build a 3-page PDF and a 2-page PDF
        val p1 = ConversionAndImageEngine.textOrHtmlToPdf(context, "Page1", "Page One Content", false).outputFile!!
        val p2 = ConversionAndImageEngine.textOrHtmlToPdf(context, "Page2", "Page Two Content", false).outputFile!!
        val p3 = ConversionAndImageEngine.textOrHtmlToPdf(context, "Page3", "Page Three Content", false).outputFile!!

        val doc3Pages = PdfPageManager.mergePdfs(context, listOf(p1, p2, p3), "ThreePageContract").outputFile!!
        val doc2Pages = PdfPageManager.mergePdfs(context, listOf(p1, p2), "TwoPageMemo").outputFile!!

        val origHash3 = PdfEngineCore.sha256Short(doc3Pages)
        val origHash2 = PdfEngineCore.sha256Short(doc2Pages)
        val origBox3 = PDDocument.load(doc3Pages).use { it.getPage(0).mediaBox.let { b -> b.width to b.height } }

        val sigBmp = BulkSignatureEngine.renderTypedSignatureBitmap("Jordan Lee", TypedSignatureFont.CLASSIC_CURSIVE)

        // Verify page range parser
        assertEquals(listOf(0, 2), BulkSignatureEngine.resolveTargetPageIndices(3, SignaturePageScope.SPECIFIC_PAGES, "1, 3"))
        assertEquals(listOf(0, 1, 2), BulkSignatureEngine.resolveTargetPageIndices(3, SignaturePageScope.ALL_PAGES, ""))
        assertEquals(listOf(2), BulkSignatureEngine.resolveTargetPageIndices(3, SignaturePageScope.LAST_PAGE, ""))

        // Apply to specific pages (1 and 3) with rotation + opacity + bottom-right preset
        val placementSpecific = SignaturePlacementConfig(
            xFraction = SignaturePositionPreset.BOTTOM_RIGHT.defaultX,
            yFractionFromTop = SignaturePositionPreset.BOTTOM_RIGHT.defaultYFromTop,
            widthFraction = 0.28f,
            rotationDegrees = -12f,
            opacity = 0.85f,
            preset = SignaturePositionPreset.BOTTOM_RIGHT,
            pageScope = SignaturePageScope.SPECIFIC_PAGES,
            specificPagesExpression = "1, 3"
        )
        val res1 = BulkSignatureEngine.applySignatureToSinglePdf(context, doc3Pages, sigBmp, placementSpecific)
        assertTrue("Expected first PDF to sign cleanly: ${res1.errorMessage}", res1.success)
        assertEquals(2, res1.signedPagesCount)
        assertNotNull(res1.outputFile)

        // Apply to all pages on second PDF with top-left preset
        val placementAll = SignaturePlacementConfig(
            xFraction = SignaturePositionPreset.TOP_LEFT.defaultX,
            yFractionFromTop = SignaturePositionPreset.TOP_LEFT.defaultYFromTop,
            widthFraction = 0.24f,
            rotationDegrees = 5f,
            opacity = 0.9f,
            preset = SignaturePositionPreset.TOP_LEFT,
            pageScope = SignaturePageScope.ALL_PAGES
        )
        val res2 = BulkSignatureEngine.applySignatureToSinglePdf(context, doc2Pages, sigBmp, placementAll)
        assertTrue("Expected second PDF to sign cleanly: ${res2.errorMessage}", res2.success)
        assertEquals(2, res2.signedPagesCount)

        // Verify original PDFs are 100% untouched (SHA-256 unchanged)
        assertEquals("Original 3-page PDF must never be overwritten", origHash3, PdfEngineCore.sha256Short(doc3Pages))
        assertEquals("Original 2-page PDF must never be overwritten", origHash2, PdfEngineCore.sha256Short(doc2Pages))

        // Verify page dimensions preserved and honest non-cryptographic visual signature metadata present
        PDDocument.load(res1.outputFile!!).use { signedDoc ->
            assertEquals(3, signedDoc.numberOfPages)
            val newBox = signedDoc.getPage(0).mediaBox
            assertEquals(origBox3.first, newBox.width, 0.5f)
            assertEquals(origBox3.second, newBox.height, 0.5f)
            val sigType = signedDoc.documentInformation.getCustomMetadataValue("PaperPilotSignatureType")
            assertTrue(sigType.orEmpty().contains("Non-Cryptographic", ignoreCase = true))
        }

        // Verify ZIP Export packages all signed PDFs cleanly
        val zipFile = BulkSignatureEngine.exportSignedPdfsToZip(
            context = context,
            signedFiles = listOf(res1.outputFile!!, res2.outputFile!!)
        ).getOrThrow()
        assertTrue(zipFile.exists() && zipFile.length() > 0L)
        ZipFile(zipFile).use { zf ->
            assertEquals(2, zf.size())
            assertNotNull(zf.getEntry(res1.outputFile!!.name))
            assertNotNull(zf.getEntry(res2.outputFile!!.name))
        }

        // Verify temporary signature files cleanup
        BulkSignatureEngine.cleanupTemporarySignatureFiles(context)
        assertEquals(0, BulkSignatureEngine.signatureTempDir(context).listFiles()?.size ?: 0)
        sigBmp.recycle()
    }

    @Test
    fun acceptance9_errorHandlingForEncryptedAndCorruptPdfs_failsGracefullyWithoutCrash() = runTest {
        val basePdf = ConversionAndImageEngine.textOrHtmlToPdf(context, "Base", "Sensitive doc", false).outputFile!!
        val encryptedPdf = PdfSecurityAndFormsEngine.protectPdf(
            context = context,
            source = basePdf,
            userPassword = "pw",
            ownerPassword = "pw",
            allowPrint = true,
            allowCopy = false,
            allowModify = false
        ).outputFile!!
        val corruptPdf = File(PdfEngineCore.documentsDir(context), "corrupt.pdf").apply {
            writeText("%PDF-1.4\nGARBAGE_TRUNCATED_STREAM")
        }
        val sigBmp = BulkSignatureEngine.renderTypedSignatureBitmap("Signer", TypedSignatureFont.MODERN_SANS)

        val encResult = BulkSignatureEngine.applySignatureToSinglePdf(
            context,
            encryptedPdf,
            sigBmp,
            SignaturePlacementConfig()
        )
        assertFalse(encResult.success)
        assertNotNull(encResult.errorMessage)

        val corruptResult = BulkSignatureEngine.applySignatureToSinglePdf(
            context,
            corruptPdf,
            sigBmp,
            SignaturePlacementConfig()
        )
        assertFalse(corruptResult.success)
        assertNotNull(corruptResult.errorMessage)

        sigBmp.recycle()
    }

    @Test
    fun acceptance10_largeBatch25Pdfs_completesWithoutMemoryCrashAndProducesValidZip() = runTest {
        val sigBmp = BulkSignatureEngine.renderTypedSignatureBitmap("Batch Officer", TypedSignatureFont.ELEGANT_SERIF)
        val placement = SignaturePlacementConfig(pageScope = SignaturePageScope.ALL_PAGES)
        val signedOutputs = mutableListOf<File>()

        for (i in 1..25) {
            val src = ConversionAndImageEngine.textOrHtmlToPdf(
                context = context,
                title = "BatchDoc_$i",
                rawContent = "Bulk signing stress document #$i.\nLine 2 verifying clean PDF memory handling.",
                isHtml = false
            ).outputFile!!
            val res = BulkSignatureEngine.applySignatureToSinglePdf(context, src, sigBmp, placement)
            assertTrue("Document #$i failed: ${res.errorMessage}", res.success)
            assertNotNull(res.outputFile)
            assertEquals(1, PdfReaderRenderer.getPageCount(context, res.outputFile!!))
            signedOutputs.add(res.outputFile!!)
        }

        assertEquals(25, signedOutputs.size)
        val zipFile = BulkSignatureEngine.exportSignedPdfsToZip(context, signedOutputs, "Batch25_Signed").getOrThrow()
        ZipFile(zipFile).use { zf ->
            assertEquals(25, zf.size())
        }
        sigBmp.recycle()
    }
}
