package com.example

import android.content.Context
import android.graphics.Color
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.example.paperpilot.domain.model.ProcessingOutcome
import com.example.paperpilot.engine.BulkPageNumberEngine
import com.example.paperpilot.engine.PageNumberConfig
import com.example.paperpilot.engine.PageNumberFormat
import com.example.paperpilot.engine.PageNumberPosition
import com.example.paperpilot.engine.PageNumberScope
import com.example.paperpilot.engine.PdfEngineCore
import com.example.paperpilot.ui.tools.BulkPageNumberSection
import com.example.paperpilot.ui.tools.ConvertFormatResolver
import com.example.paperpilot.ui.tools.ConvertOutputFormat
import com.example.paperpilot.ui.tools.ConvertPdfTool
import com.example.paperpilot.ui.tools.ConvertSelectedFile
import com.example.ui.theme.PaperPilotTheme
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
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
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ConvertAndBulkPageNumberUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        PdfEngineCore.ensureInitialized(context)
        PdfEngineCore.documentsDir(context).listFiles()?.forEach { it.deleteRecursively() }
        PdfEngineCore.exportsDir(context).listFiles()?.forEach { it.deleteRecursively() }
    }

    // --- PART 1: CONVERT FORMAT RESOLVER & 4-STEP UI TESTS ---

    @Test
    fun `format resolver returns only valid supported output formats per file type`() {
        val pdfOutputs = ConvertFormatResolver.supportedOutputsFor("pdf")
        assertEquals(
            listOf(
                ConvertOutputFormat.DOCX,
                ConvertOutputFormat.XLSX,
                ConvertOutputFormat.PPTX,
                ConvertOutputFormat.JPG,
                ConvertOutputFormat.PNG,
                ConvertOutputFormat.TXT,
                ConvertOutputFormat.PDF_A
            ),
            pdfOutputs
        )
        assertFalse("PDF source should not offer PDF target", ConvertOutputFormat.PDF in pdfOutputs)

        assertEquals(listOf(ConvertOutputFormat.PDF), ConvertFormatResolver.supportedOutputsFor("docx"))
        assertEquals(listOf(ConvertOutputFormat.PDF), ConvertFormatResolver.supportedOutputsFor("xlsx"))
        assertEquals(listOf(ConvertOutputFormat.PDF), ConvertFormatResolver.supportedOutputsFor("pptx"))
        assertEquals(listOf(ConvertOutputFormat.PDF, ConvertOutputFormat.PNG), ConvertFormatResolver.supportedOutputsFor("jpg"))
        assertEquals(listOf(ConvertOutputFormat.PDF, ConvertOutputFormat.PNG), ConvertFormatResolver.supportedOutputsFor("jpeg"))
        assertEquals(listOf(ConvertOutputFormat.PDF, ConvertOutputFormat.JPG), ConvertFormatResolver.supportedOutputsFor("png"))
        assertEquals(listOf(ConvertOutputFormat.PDF), ConvertFormatResolver.supportedOutputsFor("txt"))
        assertEquals(listOf(ConvertOutputFormat.PDF), ConvertFormatResolver.supportedOutputsFor("html"))
        assertTrue(ConvertFormatResolver.supportedOutputsFor("zip").isEmpty())
        assertTrue(ConvertFormatResolver.supportedOutputsFor("").isEmpty())
    }

    @Test
    fun `convert ui disables OK button until file and valid format selected and invokes callback`() {
        var capturedFile: ConvertSelectedFile? = null
        var capturedFormat: ConvertOutputFormat? = null

        val samplePdf = ConvertSelectedFile(
            displayName = "Quarterly_Report.pdf",
            extension = "pdf",
            sizeBytes = 256_000L,
            localPath = "/tmp/Quarterly_Report.pdf"
        )

        composeRule.setContent {
            PaperPilotTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    ConvertPdfTool(
                        documents = emptyList(),
                        defaultPath = null,
                        initialSelectedFile = samplePdf,
                        onConvertTextOrHtml = { _, _, _ -> },
                        onConvertSelectedFile = { f, fmt ->
                            capturedFile = f
                            capturedFormat = fmt
                        }
                    )
                }
            }
        }

        composeRule.onNodeWithTag("convert_selected_file_name").assertIsDisplayed()
        composeRule.onNodeWithText("Quarterly_Report.pdf").assertIsDisplayed()

        // No format selected yet -> OK / Convert must be disabled
        composeRule.onNodeWithTag("execute_convert_button").performScrollTo().assertIsNotEnabled()

        // Supported PDF formats exist; unsupported PDF-to-PDF card must NOT exist
        composeRule.onNodeWithTag("convert_to_docx").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("convert_to_pdf").assertDoesNotExist()

        // Select DOCX -> OK / Convert becomes enabled
        composeRule.onNodeWithTag("convert_to_docx").performScrollTo().performClick()
        composeRule.onNodeWithTag("execute_convert_button").performScrollTo().assertIsEnabled().performClick()

        assertEquals("Quarterly_Report.pdf", capturedFile?.displayName)
        assertEquals(ConvertOutputFormat.DOCX, capturedFormat)

        // Removing selected file disables convert button again and restores Upload File CTA
        composeRule.onNodeWithTag("convert_remove_file_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("convert_upload_file_button").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("execute_convert_button").performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun `convert ui for DOCX shows only PDF output format and hides unsupported options`() {
        val sampleDocx = ConvertSelectedFile(
            displayName = "Contract_Draft.docx",
            extension = "docx",
            sizeBytes = 84_500L,
            localPath = "/tmp/Contract_Draft.docx"
        )

        composeRule.setContent {
            PaperPilotTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    ConvertPdfTool(
                        documents = emptyList(),
                        defaultPath = null,
                        initialSelectedFile = sampleDocx,
                        onConvertTextOrHtml = { _, _, _ -> }
                    )
                }
            }
        }

        composeRule.onNodeWithTag("convert_to_pdf").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("convert_to_docx").assertDoesNotExist()
        composeRule.onNodeWithTag("convert_to_xlsx").assertDoesNotExist()
        composeRule.onNodeWithTag("convert_to_pptx").assertDoesNotExist()
        composeRule.onNodeWithTag("convert_to_jpg").assertDoesNotExist()
        composeRule.onNodeWithTag("convert_to_txt").assertDoesNotExist()
        // Single valid output format (PDF) is auto-selected so OK / Convert is ready
        composeRule.onNodeWithTag("execute_convert_button").performScrollTo().assertIsEnabled()
    }

    @Test
    fun `convert ui finished screen displays output file with working Open Share Save and collapsible Text HTML`() {
        val outFile = File(PdfEngineCore.exportsDir(context), "Report_Converted.docx").apply {
            parentFile?.mkdirs()
            writeText("fake docx payload")
        }
        var openedPath: String? = null
        var sharedPath: String? = null
        var savedPath: String? = null
        var textHtmlCalled = false

        composeRule.setContent {
            PaperPilotTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    ConvertPdfTool(
                        documents = emptyList(),
                        defaultPath = null,
                        onConvertTextOrHtml = { _, _, _ -> textHtmlCalled = true },
                        conversionOutcome = ProcessingOutcome(
                            success = true,
                            operationName = "PDF to DOCX",
                            outputFile = outFile,
                            outputBytes = outFile.length(),
                            message = "Converted cleanly to Word (.docx)."
                        ),
                        conversionOutputFormat = "DOCX",
                        onOpenOutputFile = { openedPath = it },
                        onShareOutputFile = { sharedPath = it },
                        onSaveOutputFile = { savedPath = it }
                    )
                }
            }
        }

        composeRule.onNodeWithTag("convert_finished_card").assertIsDisplayed()
        composeRule.onNodeWithText("Report_Converted.docx").assertIsDisplayed()

        composeRule.onNodeWithTag("convert_open_file_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("convert_share_file_button").performScrollTo().performClick()
        composeRule.onNodeWithTag("convert_save_file_button").performScrollTo().performClick()

        assertEquals(outFile.absolutePath, openedPath)
        assertEquals(outFile.absolutePath, sharedPath)
        assertEquals(outFile.absolutePath, savedPath)

        // Text / HTML to PDF is collapsed by default and works when expanded
        composeRule.onNodeWithTag("convert_text_html_button").assertDoesNotExist()
        composeRule.onNodeWithTag("convert_advanced_text_html_toggle").performScrollTo().performClick()
        composeRule.onNodeWithTag("convert_text_html_button").performScrollTo().performClick()
        assertTrue("Secondary Text / HTML to PDF functionality must remain preserved", textHtmlCalled)
    }

    // --- PART 2: BULK PAGE NUMBER VALIDATION, UI, AND REAL PDF ENGINE TESTS ---

    @Test
    fun `page range validation enforces bounds against actual PDF page count`() {
        // All pages on 12-page PDF
        val allRes = BulkPageNumberEngine.validateAndResolvePages(
            PageNumberConfig(scope = PageNumberScope.ALL_PAGES),
            totalPages = 12
        )
        assertTrue(allRes.isValid)
        assertEquals((1..12).toList(), allRes.targetPages)

        // Valid custom range 2..5
        val rangeRes = BulkPageNumberEngine.validateAndResolvePages(
            PageNumberConfig(scope = PageNumberScope.CUSTOM_RANGE, fromPage = 2, toPage = 5),
            totalPages = 10
        )
        assertTrue(rangeRes.isValid)
        assertEquals(listOf(2, 3, 4, 5), rangeRes.targetPages)

        // Invalid: fromPage > toPage
        val inverted = BulkPageNumberEngine.validateAndResolvePages(
            PageNumberConfig(scope = PageNumberScope.CUSTOM_RANGE, fromPage = 7, toPage = 3),
            totalPages = 10
        )
        assertFalse(inverted.isValid)
        assertNotNull(inverted.errorMessage)

        // Invalid: toPage > totalPages
        val outOfBounds = BulkPageNumberEngine.validateAndResolvePages(
            PageNumberConfig(scope = PageNumberScope.CUSTOM_RANGE, fromPage = 1, toPage = 25),
            totalPages = 10
        )
        assertFalse(outOfBounds.isValid)
        assertTrue(outOfBounds.errorMessage!!.contains("10"))

        // Invalid: fromPage == 0
        val zeroStart = BulkPageNumberEngine.validateAndResolvePages(
            PageNumberConfig(scope = PageNumberScope.CUSTOM_RANGE, fromPage = 0, toPage = 3),
            totalPages = 10
        )
        assertFalse(zeroStart.isValid)

        // Selected pages expression parser
        val (parsed, parseErr) = BulkPageNumberEngine.parseSelectedPagesExpression("1, 3, 5-7", totalPages = 8)
        assertNull(parseErr)
        assertEquals(setOf(1, 3, 5, 6, 7), parsed)

        val (_, badErr) = BulkPageNumberEngine.parseSelectedPagesExpression("1, 15", totalPages = 8)
        assertNotNull(badErr)
    }

    @Test
    fun `page label formatter supports starting number formats prefix suffix and Roman numerals`() {
        val cfg = PageNumberConfig(
            scope = PageNumberScope.CUSTOM_RANGE,
            fromPage = 2,
            toPage = 4,
            startingNumber = 10,
            format = PageNumberFormat.PAGE_N_OF_TOTAL,
            prefix = "Sec-",
            suffix = " (Rev A)"
        )
        assertEquals("Sec-Page 10 of 12 (Rev A)", BulkPageNumberEngine.formatPageLabel(cfg, 0, 3, 5))
        assertEquals("Sec-Page 12 of 12 (Rev A)", BulkPageNumberEngine.formatPageLabel(cfg, 2, 3, 5))

        val romanCfg = cfg.copy(startingNumber = 4, format = PageNumberFormat.ROMAN_UPPER, prefix = "", suffix = "")
        assertEquals("IV", BulkPageNumberEngine.formatPageLabel(romanCfg, 0, 3, 5))
    }

    @Test
    fun `bulk page number UI validates custom range live and submits exact config`() {
        var submittedConfig: PageNumberConfig? = null

        composeRule.setContent {
            PaperPilotTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    BulkPageNumberSection(
                        totalPages = 6,
                        onApplyBulkPageNumbers = { submittedConfig = it }
                    )
                }
            }
        }

        // Switch to Custom Page Range
        composeRule.onNodeWithTag("page_num_scope_range").performScrollTo().performClick()

        // Enter invalid To Page = 99 (> 6) -> error shown and Apply disabled
        composeRule.onNodeWithTag("page_num_to_input").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("page_num_to_input").performTextInput("99")
        composeRule.onNodeWithTag("page_num_validation_error").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("apply_page_numbers_primary_button").performScrollTo().assertIsNotEnabled()

        // Fix To Page to 5 and From Page to 2 -> valid and enabled
        composeRule.onNodeWithTag("page_num_from_input").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("page_num_from_input").performTextInput("2")
        composeRule.onNodeWithTag("page_num_to_input").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("page_num_to_input").performTextInput("5")
        composeRule.onNodeWithTag("page_num_validation_error").assertDoesNotExist()

        // Set Starting Number = 10, Prefix = "A-", Position = Top Right
        composeRule.onNodeWithTag("page_num_start_input").performScrollTo().performTextClearance()
        composeRule.onNodeWithTag("page_num_start_input").performTextInput("10")
        composeRule.onNodeWithTag("page_num_prefix_input").performScrollTo().performTextInput("A-")
        composeRule.onNodeWithTag("page_num_pos_top_right").performScrollTo().performClick()

        composeRule.onNodeWithTag("apply_page_numbers_primary_button").performScrollTo().assertIsEnabled().performClick()

        val cfg = submittedConfig
        assertNotNull(cfg)
        assertEquals(PageNumberScope.CUSTOM_RANGE, cfg!!.scope)
        assertEquals(2, cfg.fromPage)
        assertEquals(5, cfg.toPage)
        assertEquals(10, cfg.startingNumber)
        assertEquals("A-", cfg.prefix)
        assertEquals(PageNumberPosition.TOP_RIGHT, cfg.position)
    }

    @Test
    fun `bulk page number engine stamps range across multi-page PDF preserving original content`() = runTest {
        val sourcePdf = File(PdfEngineCore.documentsDir(context), "MultiPage_Report.pdf").apply {
            parentFile?.mkdirs()
        }
        PDDocument().use { doc ->
            for (p in 1..5) {
                val page = PDPage(PDRectangle.A4)
                doc.addPage(page)
                PDPageContentStream(doc, page).use { cs ->
                    cs.beginText()
                    cs.setFont(PDType1Font.HELVETICA_BOLD, 14f)
                    cs.newLineAtOffset(72f, 740f)
                    cs.showText("Original Content Page $p")
                    cs.endText()
                }
            }
            doc.save(sourcePdf)
        }

        val config = PageNumberConfig(
            scope = PageNumberScope.CUSTOM_RANGE,
            fromPage = 2,
            toPage = 4,
            startingNumber = 10,
            format = PageNumberFormat.PAGE_N,
            prefix = "Doc-",
            suffix = "",
            position = PageNumberPosition.BOTTOM_RIGHT,
            fontSizePt = 12f,
            textColorArgb = Color.rgb(30, 58, 138),
            marginPt = 28f
        )

        val outcome = BulkPageNumberEngine.applyBulkPageNumbers(context, sourcePdf, config)
        assertTrue("Bulk page numbering must succeed: ${outcome.message}", outcome.success)
        val outFile = outcome.outputFile
        assertNotNull(outFile)
        assertTrue(outFile!!.exists() && outFile.length() > 0)

        PDDocument.load(outFile).use { doc ->
            assertEquals("Page count must remain unchanged", 5, doc.numberOfPages)
            for (p in 1..5) {
                val stripper = PDFTextStripper().apply {
                    startPage = p
                    endPage = p
                }
                val pageText = stripper.getText(doc)
                assertTrue("Original content on page $p must be preserved", pageText.contains("Original Content Page $p"))
                when (p) {
                    1, 5 -> assertFalse("Untargeted page $p must not receive a page number", pageText.contains("Doc-Page"))
                    2 -> assertTrue("Page 2 must receive Doc-Page 10", pageText.contains("Doc-Page 10"))
                    3 -> assertTrue("Page 3 must receive Doc-Page 11", pageText.contains("Doc-Page 11"))
                    4 -> assertTrue("Page 4 must receive Doc-Page 12", pageText.contains("Doc-Page 12"))
                }
            }
        }
    }
}
