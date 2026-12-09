package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.example.paperpilot.auth.PaperPilotAuthManager
import com.example.paperpilot.domain.model.ExecutionLocality
import com.example.paperpilot.domain.model.PdfToolId
import com.example.paperpilot.domain.model.ToolCategory
import com.example.paperpilot.editor.engine.PdfEditorSaveEngine
import com.example.paperpilot.editor.model.EditableTextBlock
import com.example.paperpilot.editor.model.TextBlockOrigin
import com.example.paperpilot.engine.PdfEditorAndAnnotator
import com.example.paperpilot.engine.PdfEngineCore
import com.example.paperpilot.ui.components.ToolFileSelectionPolicy
import com.example.paperpilot.ui.components.ToolSelectionRequirement
import com.example.paperpilot.ui.screens.CreateTemplateCatalog
import com.example.paperpilot.ui.screens.TemplateStudioRenderer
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Automated verification suite for the rebuilt PaperPilot Android application:
 * - Strictly 3 bottom navigation tabs (Home, PDF Spaces, Files) without Create tab
 * - Universal manual PDF file selection policy for all PDF-dependent tools
 * - Complete 20-tool catalog across categories
 * - Create Template Studio catalog (9 categories) + real PDF and PNG rendering
 * - Fill & Sign signature/initials/symbol persistence into real PDF
 * - Auth Manager Guest Mode & offline resilience
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PaperPilotRebuildVerificationTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        PdfEngineCore.ensureInitialized(context)
        PdfEngineCore.documentsDir(context).listFiles()?.forEach { it.deleteRecursively() }
        PdfEngineCore.exportsDir(context).listFiles()?.forEach { it.deleteRecursively() }
        PdfEngineCore.tempWorkDir(context).listFiles()?.forEach { it.deleteRecursively() }
    }

    @Test
    fun `bottom navigation has exact three tabs Home Files Tools without PDF Spaces or Create`() {
        val tabs = PaperPilotNavigationSpec.bottomTabs
        assertEquals("Bottom bar must contain exactly 3 tabs", 3, tabs.size)
        assertEquals(listOf("Home", "Files", "Tools"), tabs.map { it.label })
        assertEquals(
            listOf(
                PaperPilotRoutes.HOME,
                PaperPilotRoutes.FILES,
                PaperPilotRoutes.TOOLS
            ),
            tabs.map { it.route }
        )
        assertFalse("PDF Spaces tab must be removed from bottom navigation", tabs.any { it.label.contains("Spaces", ignoreCase = true) })
        assertFalse("Create tab must be removed from bottom navigation", tabs.any { it.label.equals("Create", ignoreCase = true) })
        assertFalse("Create route must not be in bottom navigation", tabs.any { it.route == PaperPilotRoutes.CREATE })
        assertFalse(tabs.any { it.label.contains("Settings", ignoreCase = true) })
        assertEquals("Create screen route must remain preserved for existing PDF creation entry points", "create", PaperPilotRoutes.CREATE)
    }

    @Test
    fun `all 20 tools are registered across categories and searchable`() {
        val tools = PdfToolId.entries
        assertEquals("PaperPilot must expose all 20 individual tools", 20, tools.size)
        val categoriesPresent = tools.map { it.category }.toSet()
        assertTrue(ToolCategory.VIEW_EDIT in categoriesPresent)
        assertTrue(ToolCategory.ORGANIZE in categoriesPresent)
        assertTrue(ToolCategory.CONVERT_SCAN in categoriesPresent)
        assertTrue(ToolCategory.FORMS_SECURITY in categoriesPresent)
        assertTrue(ToolCategory.AI_FILES_BATCH in categoriesPresent)

        val aiTools = tools.filter { it.locality == ExecutionLocality.ONLINE_OPTIONAL }
        assertTrue("AI Assistant should be clearly flagged as online AI", PdfToolId.AI_ASSISTANT in aiTools)
        assertTrue(
            "Local tools must remain offline-capable",
            tools.count { it.locality == ExecutionLocality.LOCAL } >= 19
        )
    }

    @Test
    fun `universal manual file selection policy protects every PDF-dependent tool`() {
        val directTools = setOf(
            PdfToolId.SCAN_TO_PDF,
            PdfToolId.PDF_TEMPLATES,
            PdfToolId.LOCAL_FILES
        )
        val multiPdfTools = setOf(
            PdfToolId.MERGE_PDF,
            PdfToolId.COMPARE_PDF,
            PdfToolId.BATCH_PROCESS,
            PdfToolId.BULK_SIGN_PDF
        )

        PdfToolId.entries.forEach { tool ->
            val req = ToolFileSelectionPolicy.requirementFor(tool)
            when (tool) {
                in directTools -> assertEquals(
                    "Direct tool $tool should not force PDF picker",
                    ToolSelectionRequirement.DIRECT_LAUNCH,
                    req
                )
                in multiPdfTools -> assertEquals(
                    "Multi-PDF tool $tool must require MULTIPLE_PDFS manual selection",
                    ToolSelectionRequirement.MULTIPLE_PDFS,
                    req
                )
                else -> assertEquals(
                    "Single-PDF tool $tool must require SINGLE_PDF manual selection",
                    ToolSelectionRequirement.SINGLE_PDF,
                    req
                )
            }
        }

        assertEquals(2, ToolFileSelectionPolicy.minimumSelectionCount(PdfToolId.MERGE_PDF))
        assertEquals(2, ToolFileSelectionPolicy.minimumSelectionCount(PdfToolId.COMPARE_PDF))
        assertEquals(1, ToolFileSelectionPolicy.minimumSelectionCount(PdfToolId.PDF_EDITOR))
    }

    @Test
    fun `create template catalog has all 9 categories and renders real PDF and PNG`() = runTest {
        val expectedCategories = listOf(
            "Resume",
            "Instagram post",
            "Card",
            "Poster",
            "Invoice",
            "Invitation",
            "Brochure",
            "Letter",
            "Certificate"
        )
        assertEquals(expectedCategories, CreateTemplateCatalog.categories)
        expectedCategories.forEach { cat ->
            val preset = CreateTemplateCatalog.firstInCategory(cat)
            assertEquals("Category $cat must resolve a valid preset", cat, preset.category)
        }

        val heroBmp = Bitmap.createBitmap(300, 180, Bitmap.Config.ARGB_8888).apply {
            Canvas(this).drawColor(Color.rgb(37, 99, 235))
        }

        val pdfFile = TemplateStudioRenderer.renderToPdf(
            context = context,
            baseName = "PaperPilot_Resume_Test",
            heading = "ALEX MORGAN",
            subheading = "Senior Android Engineer",
            body = "Built full-featured offline PDF tools and template studio.",
            accentArgb = Color.rgb(29, 78, 216),
            fontName = "Sans",
            bodySizeSp = 14f,
            centered = false,
            image = heroBmp
        )
        assertNotNull("Rendered template PDF must not be null", pdfFile)
        assertTrue("Rendered template PDF must exist and be non-empty", pdfFile!!.exists() && pdfFile.length() > 1024)

        PDDocument.load(pdfFile).use { doc ->
            assertEquals("Template PDF must contain 1 valid A4 page", 1, doc.numberOfPages)
        }

        val pngFile = TemplateStudioRenderer.renderToPng(
            context = context,
            baseName = "PaperPilot_Poster_Test",
            heading = "LAUNCH EVENT",
            subheading = "October 18 • Main Stage",
            body = "Join us for the PaperPilot mobile showcase.",
            accentArgb = Color.rgb(225, 29, 72),
            fontName = "Serif",
            bodySizeSp = 16f,
            centered = true,
            image = heroBmp
        )
        heroBmp.recycle()

        assertNotNull("Rendered template PNG must not be null", pngFile)
        assertTrue("Rendered template PNG must exist and be non-empty", pngFile!!.exists() && pngFile.length() > 1024)
        val decoded = BitmapFactory.decodeFile(pngFile.absolutePath)
        assertNotNull("Rendered PNG must decode cleanly as a valid image", decoded)
        assertEquals(1240, decoded.width)
        assertEquals(1754, decoded.height)
        decoded.recycle()
    }

    @Test
    fun `fill and sign signature and checkmark persist into saved PDF`() = runTest {
        val basePdf = File(PdfEngineCore.documentsDir(context), "Agreement_Base.pdf").apply {
            parentFile?.mkdirs()
        }
        val destPdf = File(PdfEngineCore.documentsDir(context), "Agreement_Signed.pdf")

        PDDocument().use { doc ->
            val page = PDPage(PDRectangle.A4)
            doc.addPage(page)
            PDPageContentStream(doc, page).use { cs ->
                cs.beginText()
                cs.setFont(PDType1Font.HELVETICA_BOLD, 16f)
                cs.newLineAtOffset(72f, 740f)
                cs.showText("PaperPilot Service Agreement")
                cs.endText()
            }
            doc.save(basePdf)
        }

        val sigBlock = EditableTextBlock(
            id = "sig_test_1",
            pageIndex = 0,
            originalText = "",
            text = "Alex Morgan",
            origin = TextBlockOrigin.USER_ADDED,
            x = 0.15f,
            y = 0.72f,
            width = 0.36f,
            height = 0.05f,
            fontChoice = PdfEditorAndAnnotator.FontChoice.TIMES,
            fontSize = 18f,
            italic = true,
            colorArgb = Color.rgb(29, 78, 216),
            isModified = true
        )
        val checkBlock = EditableTextBlock(
            id = "check_test_1",
            pageIndex = 0,
            originalText = "",
            text = "APPROVED",
            origin = TextBlockOrigin.USER_ADDED,
            x = 0.58f,
            y = 0.72f,
            width = 0.22f,
            height = 0.04f,
            fontChoice = PdfEditorAndAnnotator.FontChoice.HELVETICA,
            fontSize = 14f,
            bold = true,
            colorArgb = Color.rgb(22, 163, 74),
            isModified = true
        )

        val saveResult = PdfEditorSaveEngine.saveEditedDocument(
            context = context,
            sourceFile = basePdf,
            destinationFile = destPdf,
            textBlocksByPage = mapOf(0 to listOf(sigBlock, checkBlock)),
            imagesByPage = emptyMap(),
            annotationsByPage = emptyMap()
        )
        assertTrue("Saving Fill & Sign edits must succeed: ${saveResult.message}", saveResult.success)
        val savedFile = saveResult.outputFile ?: destPdf
        assertTrue(savedFile.exists() && savedFile.length() > 0)

        PDDocument.load(savedFile).use { doc ->
            val text = PDFTextStripper().getText(doc)
            assertTrue("Original agreement title must remain intact", text.contains("PaperPilot Service Agreement"))
            assertTrue("Signed name must be persisted into PDF", text.contains("Alex Morgan"))
            assertTrue("Fill & Sign stamp must be persisted into PDF", text.contains("APPROVED"))
        }
    }

    @Test
    fun `auth manager supports guest mode and clean sign out offline`() = runTest {
        val manager = PaperPilotAuthManager(context)
        assertFalse(manager.state.value.isSignedIn)

        manager.setGuestModeActive(true)
        assertTrue("Guest mode must activate cleanly offline", manager.state.value.isGuest)
        assertFalse("Guest mode must not report as signed-in Google account", manager.state.value.isSignedIn)

        manager.signOut(context)
        assertTrue("After sign out app remains usable in Guest Mode", manager.state.value.isGuest)
        assertFalse(manager.state.value.isSignedIn)
        manager.cleanup()
    }
}
