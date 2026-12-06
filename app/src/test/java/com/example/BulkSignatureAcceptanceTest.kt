package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.core.app.ApplicationProvider
import com.example.paperpilot.domain.model.BulkSignFileStatus
import com.example.paperpilot.domain.model.BulkSignPageTarget
import com.example.paperpilot.domain.model.DrawnStroke
import com.example.paperpilot.domain.model.SignatureEditConfig
import com.example.paperpilot.domain.model.SignaturePlacementConfig
import com.example.paperpilot.domain.model.SignaturePositionPreset
import com.example.paperpilot.domain.model.TypedSignatureStyle
import com.example.paperpilot.engine.BulkSignatureEngine
import com.example.paperpilot.engine.ConversionAndImageEngine
import com.example.paperpilot.engine.PdfEngineCore
import com.example.paperpilot.engine.PdfPageManager
import com.example.paperpilot.engine.PdfSecurityAndFormsEngine
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.graphics.image.PDImageXObject
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.zip.ZipInputStream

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
        PdfEngineCore.tempWorkDir(context).listFiles()?.forEach { it.deleteRecursively() }
        BulkSignatureEngine.signaturesDir(context).listFiles()?.forEach { it.deleteRecursively() }
    }

    private suspend fun createMultiPagePdf(name: String, pageCount: Int): File {
        val singles = (1..pageCount).map { idx ->
            ConversionAndImageEngine.textOrHtmlToPdf(
                context = context,
                title = "${name}_p$idx",
                rawContent = "Document $name - Page $idx\nOfficial body text for signature testing.",
                isHtml = false
            ).outputFile!!
        }
        return if (singles.size == 1) singles.first()
        else PdfPageManager.mergePdfs(context, singles, name).outputFile!!
    }

    private fun createTransparentSignatureBitmap(): Bitmap {
        val bmp = Bitmap.createBitmap(260, 90, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.TRANSPARENT)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(20, 40, 120)
            strokeWidth = 8f
            style = Paint.Style.STROKE
        }
        canvas.drawLine(24f, 62f, 230f, 30f, paint)
        canvas.drawCircle(90f, 45f, 18f, paint)
        return bmp
    }

    private fun countImagesOnPage(pdfFile: File, pageIndex: Int): Int {
        PDDocument.load(pdfFile).use { doc ->
            val resources = doc.getPage(pageIndex).resources ?: return 0
            return resources.xObjectNames.count { name ->
                runCatching { resources.getXObject(name) is PDImageXObject }.getOrDefault(false)
            }
        }
    }

    @Test
    fun acceptance01_multiPdfInspectionReportsMetadataAndErrorsCleanly() = runTest {
        val pdf1 = createMultiPagePdf("ContractA", 2)
        val pdf2 = createMultiPagePdf("InvoiceB", 3)
        val corrupt = File(PdfEngineCore.documentsDir(context), "corrupt_doc.pdf").apply {
            writeText("NOT_A_PDF_HEADER")
        }

        val item1 = BulkSignatureEngine.inspectPdfForBulkSign(context, pdf1)
        val item2 = BulkSignatureEngine.inspectPdfForBulkSign(context, pdf2)
        val itemCorrupt = BulkSignatureEngine.inspectPdfForBulkSign(context, corrupt)

        assertTrue(item1.isValidForSigning)
        assertEquals(2, item1.pageCount)
        assertTrue(item1.fileSizeBytes > 0L)

        assertTrue(item2.isValidForSigning)
        assertEquals(3, item2.pageCount)

        assertFalse(itemCorrupt.isValidForSigning)
        assertNotNull(itemCorrupt.validationError)
    }

    @Test
    fun acceptance02_transparentPngPreservedAndPaperBackgroundRemoved() = runTest {
        // Opaque white paper with dark handwritten ink pixels
        val paperPhoto = Bitmap.createBitmap(200, 80, Bitmap.Config.ARGB_8888)
        paperPhoto.eraseColor(Color.WHITE)
        val darkInk = Color.rgb(15, 25, 45)
        for (x in 30..170) {
            for (y in 34..46) {
                paperPhoto.setPixel(x, y, darkInk)
            }
        }

        val edited = BulkSignatureEngine.editSignatureBitmap(
            source = paperPhoto,
            config = SignatureEditConfig(
                removeLightBackground = true,
                backgroundThreshold = 225,
                cropLeft = 0.05f,
                cropRight = 0.05f,
                scaleFactor = 0.8f
            )
        )
        try {
            // Corner pixel was white paper -> must now be fully transparent
            assertEquals("White paper corner must become transparent", 0, Color.alpha(edited.getPixel(1, 1)))
            // Center pixel on stroke -> must stay opaque
            assertTrue("Ink stroke must remain opaque", Color.alpha(edited.getPixel(edited.width / 2, edited.height / 2)) > 200)
        } finally {
            paperPhoto.recycle()
            edited.recycle()
        }
    }

    @Test
    fun acceptance03_drawTypeAndLocalSignatureLibraryPersistence() = runTest {
        val strokes = listOf(
            DrawnStroke(
                points = listOf(0.1f to 0.7f, 0.35f to 0.3f, 0.65f to 0.6f, 0.9f to 0.25f),
                colorArgb = Color.rgb(18, 28, 64),
                strokeWidthDp = 5f
            )
        )
        val drawn = BulkSignatureEngine.renderDrawnSignature(strokes)
        assertNotNull("Drawn signature bitmap should be created", drawn)
        assertEquals("Drawn signature background must remain transparent", 0, Color.alpha(drawn!!.getPixel(0, 0)))

        val typed = BulkSignatureEngine.renderTypedSignature("Jordan Blake", TypedSignatureStyle.CLASSIC_SCRIPT)
        assertNotNull("Typed signature bitmap should be created", typed)

        val savedDrawn = BulkSignatureEngine.saveSignatureToLibrary(context, drawn, "Executive Drawn").getOrThrow()
        val savedTyped = BulkSignatureEngine.saveSignatureToLibrary(context, typed!!, "Jordan Formal").getOrThrow()

        val listed = BulkSignatureEngine.listSavedSignatures(context)
        assertEquals(2, listed.size)
        assertTrue(listed.any { it.name == "Executive Drawn" })
        assertTrue(listed.any { it.name == "Jordan Formal" })

        val reloaded = BulkSignatureEngine.loadSignatureBitmap(savedDrawn.filePath).getOrThrow()
        assertEquals(drawn.width, reloaded.width)
        assertEquals(drawn.height, reloaded.height)

        assertTrue(BulkSignatureEngine.deleteSavedSignature(savedTyped))
        assertEquals(1, BulkSignatureEngine.listSavedSignatures(context).size)

        drawn.recycle()
        typed.recycle()
        reloaded.recycle()
    }

    @Test
    fun acceptance04And09_applyOneSignatureToMultipleDocsPreservesOriginalsAndCleansTemp() = runTest {
        val docs = listOf(
            createMultiPagePdf("Agreement_1", 2),
            createMultiPagePdf("Agreement_2", 1),
            createMultiPagePdf("Agreement_3", 3)
        )
        val originalHashes = docs.associate { it.absolutePath to PdfEngineCore.sha256Short(it) }
        val items = docs.map { BulkSignatureEngine.inspectPdfForBulkSign(context, it) }
        val sig = createTransparentSignatureBitmap()

        val placement = SignaturePlacementConfig(
            preset = SignaturePositionPreset.BOTTOM_RIGHT,
            pageTarget = BulkSignPageTarget.ALL_PAGES,
            opacity = 0.9f
        )

        val progressLog = mutableListOf<Float>()
        val results = BulkSignatureEngine.runBulkSign(
            context = context,
            items = items,
            signatureBitmap = sig,
            globalPlacement = placement,
            onProgress = { p, _ -> progressLog.add(p) }
        )
        sig.recycle()

        assertEquals(3, results.size)
        assertTrue("Progress callbacks should reach 100%", progressLog.lastOrNull() == 1.0f)

        results.forEachIndexed { idx, res ->
            assertEquals("Expected SUCCESS for ${res.sourceName}: ${res.message}", BulkSignFileStatus.SUCCESS, res.status)
            val outFile = res.outputFile!!
            assertTrue(outFile.exists())
            assertFalse("Signed copy must not overwrite original file", outFile.absolutePath == docs[idx].absolutePath)
            // Every page should now contain at least one embedded signature image XObject
            val expectedPages = items[idx].pageCount
            assertEquals(expectedPages, res.pagesSigned.size)
            for (p in 0 until expectedPages) {
                assertTrue("Page ${p + 1} missing signature image", countImagesOnPage(outFile, p) >= 1)
            }
            // Original file must remain byte-for-byte untouched
            assertEquals(originalHashes[docs[idx].absolutePath], PdfEngineCore.sha256Short(docs[idx]))
        }

        // Security rule: temp signature work files must be deleted after processing
        val leftoverTempSigs = PdfEngineCore.tempWorkDir(context)
            .listFiles { f -> f.name.startsWith("temp_bulk_sig_") }
            .orEmpty()
        assertTrue("Temporary signature work files must be cleaned up", leftoverTempSigs.isEmpty())
    }

    @Test
    fun acceptance05_applySignatureToSpecificPagesOnly() = runTest {
        val fourPagePdf = createMultiPagePdf("SpecPagesDoc", 4)
        val item = BulkSignatureEngine.inspectPdfForBulkSign(context, fourPagePdf)
        val sig = createTransparentSignatureBitmap()

        val placement = SignaturePlacementConfig(
            preset = SignaturePositionPreset.BOTTOM_LEFT,
            pageTarget = BulkSignPageTarget.CUSTOM_PAGES,
            customPagesSpec = "1, 3"
        )
        val res = BulkSignatureEngine.runBulkSign(context, listOf(item), sig, placement).single()
        sig.recycle()

        assertEquals(BulkSignFileStatus.SUCCESS, res.status)
        assertEquals(listOf(1, 3), res.pagesSigned)
        val signedPdf = res.outputFile!!
        assertTrue("Page 1 must be signed", countImagesOnPage(signedPdf, 0) >= 1)
        assertEquals("Page 2 must remain unsigned", 0, countImagesOnPage(signedPdf, 1))
        assertTrue("Page 3 must be signed", countImagesOnPage(signedPdf, 2) >= 1)
        assertEquals("Page 4 must remain unsigned", 0, countImagesOnPage(signedPdf, 3))
    }

    @Test
    fun acceptance06_placementPresetsCoordinatesRotationOpacityAndPerDocOverride() = runTest {
        val pageW = 612f
        val pageH = 792f

        val topLeft = BulkSignatureEngine.computePdfSignatureRect(
            pageW, pageH, SignaturePlacementConfig(preset = SignaturePositionPreset.TOP_LEFT)
        )
        val bottomRight = BulkSignatureEngine.computePdfSignatureRect(
            pageW, pageH, SignaturePlacementConfig(preset = SignaturePositionPreset.BOTTOM_RIGHT)
        )
        assertTrue("TOP_LEFT must sit left of BOTTOM_RIGHT", topLeft.xPt < bottomRight.xPt)
        assertTrue("TOP_LEFT must sit higher (larger PDF Y) than BOTTOM_RIGHT", topLeft.yBottomPt > bottomRight.yBottomPt)

        val custom = BulkSignatureEngine.computePdfSignatureRect(
            pageW, pageH,
            SignaturePlacementConfig(
                preset = SignaturePositionPreset.CUSTOM,
                xFraction = 0.25f,
                yFractionFromTop = 0.50f,
                widthFraction = 0.30f,
                heightFraction = 0.10f
            )
        )
        assertEquals(pageW * 0.25f, custom.xPt, 1.0f)
        assertEquals(pageW * 0.30f, custom.widthPt, 1.0f)
        assertEquals(pageH * 0.10f, custom.heightPt, 1.0f)

        // Verify rotated & translucent per-document override renders cleanly into PDF
        val docA = createMultiPagePdf("OverrideA", 2)
        val docB = createMultiPagePdf("OverrideB", 2)
        val itemA = BulkSignatureEngine.inspectPdfForBulkSign(context, docA)
        val itemB = BulkSignatureEngine.inspectPdfForBulkSign(context, docB).copy(
            customPlacement = SignaturePlacementConfig(
                preset = SignaturePositionPreset.TOP_RIGHT,
                rotationDeg = -25f,
                opacity = 0.6f,
                pageTarget = BulkSignPageTarget.FIRST_PAGE
            )
        )
        val sig = createTransparentSignatureBitmap()
        val results = BulkSignatureEngine.runBulkSign(
            context = context,
            items = listOf(itemA, itemB),
            signatureBitmap = sig,
            globalPlacement = SignaturePlacementConfig(pageTarget = BulkSignPageTarget.LAST_PAGE)
        )
        sig.recycle()

        assertEquals(BulkSignFileStatus.SUCCESS, results[0].status)
        assertEquals(listOf(2), results[0].pagesSigned)
        assertFalse(results[0].usedCustomPlacement)

        assertEquals(BulkSignFileStatus.SUCCESS, results[1].status)
        assertEquals(listOf(1), results[1].pagesSigned)
        assertTrue(results[1].usedCustomPlacement)
    }

    @Test
    fun acceptance07And08_errorIsolationForEncryptedAndCorruptPdfsPlusZipExport() = runTest {
        val good1 = createMultiPagePdf("GoodDoc1", 1)
        val good2 = createMultiPagePdf("GoodDoc2", 1)
        val encrypted = PdfSecurityAndFormsEngine.protectPdf(
            context = context,
            source = good1,
            userPassword = "SecretUser",
            ownerPassword = "SecretOwner",
            allowPrint = true,
            allowCopy = false,
            allowModify = false
        ).outputFile!!
        val corrupt = File(PdfEngineCore.documentsDir(context), "Broken.pdf").apply {
            writeText("CORRUPT_PAYLOAD")
        }

        val items = listOf(good1, encrypted, corrupt, good2).map {
            BulkSignatureEngine.inspectPdfForBulkSign(context, it)
        }
        val sig = createTransparentSignatureBitmap()
        val results = BulkSignatureEngine.runBulkSign(
            context = context,
            items = items,
            signatureBitmap = sig,
            globalPlacement = SignaturePlacementConfig()
        )
        sig.recycle()

        assertEquals(BulkSignFileStatus.SUCCESS, results[0].status)
        assertEquals(BulkSignFileStatus.FAILED, results[1].status)
        assertTrue("Encrypted error should be clear", results[1].message.contains("Encrypted", ignoreCase = true))
        assertEquals(BulkSignFileStatus.FAILED, results[2].status)
        assertEquals(BulkSignFileStatus.SUCCESS, results[3].status)

        // Export succeeded PDFs as ZIP and verify archive integrity
        val signedOutputs = results.mapNotNull { it.outputFile }
        assertEquals(2, signedOutputs.size)
        val zipFile = BulkSignatureEngine.exportSignedPdfsAsZip(context, signedOutputs).getOrThrow()
        assertTrue(zipFile.exists() && zipFile.length() > 0L)

        val entries = mutableListOf<String>()
        ZipInputStream(zipFile.inputStream()).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entries.add(entry.name)
                val header = ByteArray(5)
                val read = zis.read(header)
                assertEquals(5, read)
                assertEquals("%PDF-", String(header))
                entry = zis.nextEntry
            }
        }
        assertEquals(2, entries.size)
    }

    @Test
    fun acceptance10_largeBatchTwentyFivePdfsMemorySafeAndVerified() = runTest {
        val basePdf = createMultiPagePdf("BatchSeed", 2)
        val batchItems = (1..25).map { idx ->
            val copy = File(PdfEngineCore.documentsDir(context), "LargeBatch_$idx.pdf")
            basePdf.copyTo(copy, overwrite = true)
            BulkSignatureEngine.inspectPdfForBulkSign(context, copy)
        }
        val sig = createTransparentSignatureBitmap()
        val results = BulkSignatureEngine.runBulkSign(
            context = context,
            items = batchItems,
            signatureBitmap = sig,
            globalPlacement = SignaturePlacementConfig(
                preset = SignaturePositionPreset.BOTTOM_RIGHT,
                pageTarget = BulkSignPageTarget.LAST_PAGE
            )
        )
        sig.recycle()

        assertEquals(25, results.size)
        assertTrue("All 25 PDFs in large batch must succeed", results.all { it.status == BulkSignFileStatus.SUCCESS && it.outputFile?.exists() == true })
        val leftover = PdfEngineCore.tempWorkDir(context).listFiles().orEmpty()
        assertTrue("No temporary files should leak after 25-PDF batch", leftover.isEmpty())
    }
}
