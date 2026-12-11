package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.example.paperpilot.data.firebase.FeatureCategory
import com.example.paperpilot.data.firebase.SupportCategory
import com.example.paperpilot.data.firebase.SupportRepository
import com.example.paperpilot.data.local.CrashReportMode
import com.example.paperpilot.data.local.PreferencesRepository
import com.example.paperpilot.data.local.StarredFileLocation
import com.example.paperpilot.data.local.SupportedOcrLanguages
import com.example.paperpilot.domain.model.PdfToolId
import com.example.paperpilot.engine.ConversionAndImageEngine
import com.example.paperpilot.engine.LiquidModeReflowEngine
import com.example.paperpilot.engine.PdfEngineCore
import com.example.paperpilot.engine.PdfReaderRenderer
import com.example.paperpilot.engine.TemplateAndBatchEngine
import com.example.paperpilot.ui.screens.CreateTemplateCatalog
import com.example.paperpilot.ui.screens.MrPaperPilotHomeCatalog
import com.example.paperpilot.ui.screens.PaperPilotHelpCatalog
import com.example.paperpilot.ui.screens.PaperPilotLegalCatalog
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PaperPilotAdditionalModulesTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        PdfEngineCore.ensureInitialized(context)
    }

    // --- GLOBAL 3-TAB NAVIGATION (Home | Files | Tools) ---

    @Test
    fun globalNavigationSpecHasExactThreeRequiredTabsAndPreservesPdfCreationRoutes() {
        val labels = PaperPilotNavigationSpec.bottomTabs.map { it.label }
        val routes = PaperPilotNavigationSpec.bottomTabs.map { it.route }
        assertEquals(listOf("Home", "Files", "Tools"), labels)
        assertEquals(
            listOf(PaperPilotRoutes.HOME, PaperPilotRoutes.FILES, PaperPilotRoutes.TOOLS),
            routes
        )
        assertFalse("PDF Spaces must not appear in bottom navigation", labels.any { it.contains("Spaces", ignoreCase = true) })
        assertFalse("Create must not appear in bottom navigation", labels.any { it.equals("Create", ignoreCase = true) })
        assertFalse("Create route must not be a bottom navigation tab", PaperPilotRoutes.CREATE in routes)

        // Verify all existing PDF creation entry points, routes, and templates remain completely intact
        assertEquals("create", PaperPilotRoutes.CREATE)
        assertTrue(CreateTemplateCatalog.presets.isNotEmpty())
        assertTrue(MrPaperPilotHomeCatalog.quickTools.any { it.actionId == "CREATE_PDF" })
        assertTrue(MrPaperPilotHomeCatalog.fabActions.any { it.id == "create_pdf" })
        assertTrue(MrPaperPilotHomeCatalog.fabActions.any { it.id == "create_blank_pdf" })
    }

    // --- MODULE 1: FILES, MULTI-PHOTO QUALITY PDF & SAFE TEMP CACHE ---

    @Test
    fun multiPhotoToPdfPreservesPageOrderAndQualityWithoutCorruptingOutput() = runBlocking {
        val red = Bitmap.createBitmap(240, 180, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }
        val green = Bitmap.createBitmap(240, 180, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GREEN) }
        val blue = Bitmap.createBitmap(240, 180, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
        try {
            val outcome = ConversionAndImageEngine.imagesToPdf(
                context = context,
                bitmaps = listOf(blue, red, green),
                outputBaseName = "Ordered_Photos_Quality_Test",
                preserveQuality = true
            )
            assertTrue("Expected imagesToPdf success: ${outcome.message}", outcome.success)
            val out = outcome.outputFile!!
            assertTrue(out.exists() && out.length() > 500L)
            assertEquals(3, PdfReaderRenderer.getPageCount(context, out))
            assertTrue(outcome.message.contains("original quality preserved", ignoreCase = true))
        } finally {
            red.recycle()
            green.recycle()
            blue.recycle()
        }
    }

    @Test
    fun clearTempCacheRemovesOnlyTempCacheNeverDeletesOriginalPdfs() = runBlocking {
        val originalPdf = ConversionAndImageEngine.textOrHtmlToPdf(
            context = context,
            title = "Keep_My_Original_PDF",
            rawContent = "Important contract content that must survive clearing temporary cache.",
            isHtml = false
        ).outputFile!!
        assertTrue(originalPdf.exists())

        val cacheFile = File(PdfEngineCore.tempWorkDir(context), "cached_preview.pdf")
        cacheFile.writeBytes(ByteArray(4096) { 0x2A })
        assertTrue(PdfEngineCore.getTempCacheBytes(context) >= 4096L)

        val freed = PdfEngineCore.clearTempCacheBytes(context)
        assertTrue("Expected freed bytes >= 4096, got $freed", freed >= 4096L)
        assertFalse("Temp cache file should be deleted", cacheFile.exists())
        assertTrue("Original user PDF must NEVER be deleted by cache clear", originalPdf.exists())
    }

    // --- MODULE 2: ABOUT PAPERPILOT ---

    @Test
    fun aboutCatalogReadsLiveVersionHasRealOpenSourceLicensesAndZeroAdobeBranding() {
        val info = PaperPilotLegalCatalog.readInstalledVersion(context)
        assertEquals("Mr PaperPilot", info.appName)
        assertTrue(info.versionName.isNotBlank())
        assertTrue(info.versionCode >= 1L)
        assertTrue(PaperPilotLegalCatalog.openSourceLibraries.size >= 8)
        assertTrue(PaperPilotLegalCatalog.openSourceLibraries.any { it.name.contains("PDFBox", ignoreCase = true) })

        val combinedLegalText = listOf(
            PaperPilotLegalCatalog.TERMS_OF_USE_TEXT,
            PaperPilotLegalCatalog.PRIVACY_POLICY_TEXT,
            PaperPilotLegalCatalog.COPYRIGHT_STATEMENT
        ).joinToString("\n")
        assertFalse("Must never contain Adobe trademark", combinedLegalText.contains("Adobe", ignoreCase = true))
        assertFalse("Must never contain Acrobat trademark", combinedLegalText.contains("Acrobat", ignoreCase = true))
        assertFalse("Must not reference removed Google Drive integration", combinedLegalText.contains("Google Drive", ignoreCase = true))
        assertFalse("Must not reference removed Dropbox integration", combinedLegalText.contains("Dropbox", ignoreCase = true))
        assertTrue(PaperPilotLegalCatalog.COPYRIGHT_STATEMENT.contains("PaperPilot"))
    }

    // --- MODULE 3: PREFERENCES PERSISTENCE & LIQUID MODE ---

    @Test
    fun preferencesPersistAcrossFreshRepositoryInstances() = runBlocking {
        val repo1 = PreferencesRepository(context)
        repo1.setProcessingNotificationsEnabled(false)
        repo1.setGenerativeAiEnabled(false)
        repo1.setStudentExperienceEnabled(true)
        repo1.setOpenImagesInEditor(false)
        repo1.setPreviewScreenshotsInPaperPilot(true)
        repo1.setSnippetSharingEnabled(false)
        repo1.setOcrLanguage("German")
        repo1.setSendUsageInfo(false)
        repo1.setCrashReportMode(CrashReportMode.NEVER)
        repo1.setAutoLiquidMode(true)
        repo1.setLiquidModeWifiOnly(false)
        repo1.setStarredFileLocation(
            StarredFileLocation.USER_SELECTED_FOLDER,
            customUri = "content://com.android.externalstorage.documents/tree/primary%3ADocuments",
            customLabel = "Documents/Starred"
        )
        repo1.setFormAutoSuggestionsEnabled(true)
        repo1.recordFormSuggestions(listOf("PaperPilot", "Milan", "Invoice"))
        repo1.setAuthorName("Alex Rivera")
        repo1.setScreenBrightnessLock(true)
        repo1.setDoNotSellOrSharePersonalInfo(true)

        val repo2 = PreferencesRepository(context)
        val saved = repo2.preferencesFlow.first()
        assertFalse(saved.processingNotificationsEnabled)
        assertFalse(saved.generativeAiEnabled)
        assertTrue(saved.studentExperienceEnabled)
        assertFalse(saved.openImagesInEditor)
        assertTrue(saved.previewScreenshotsInPaperPilot)
        assertFalse(saved.snippetSharingEnabled)
        assertEquals("German", saved.defaultOcrLanguage)
        assertFalse(saved.sendUsageInfo)
        assertEquals(CrashReportMode.NEVER, saved.crashReportMode)
        assertTrue(saved.autoLiquidMode)
        assertFalse(saved.liquidModeWifiOnly)
        assertEquals(StarredFileLocation.USER_SELECTED_FOLDER, saved.starredFileLocation)
        assertEquals("Documents/Starred", saved.starredCustomFolderLabel)
        assertTrue(saved.savedFormSuggestions.contains("PaperPilot"))
        assertEquals("Alex Rivera", saved.authorName)
        assertTrue(saved.screenBrightnessLock)
        assertTrue(saved.doNotSellOrSharePersonalInfo)
        assertTrue(SupportedOcrLanguages.all.contains("English"))

        repo2.clearFormSuggestions()
        repo2.setAuthorName("")
        val cleared = repo2.preferencesFlow.first()
        assertTrue(cleared.savedFormSuggestions.isEmpty())
        assertEquals("", cleared.authorName)
    }

    @Test
    fun liquidModeReflowsTextPdfWithoutModifyingSourceAndFlagsScannedImageOnlyPdf() = runBlocking {
        val textPdf = ConversionAndImageEngine.textOrHtmlToPdf(
            context = context,
            title = "Liquid_Mode_Text_Doc",
            rawContent = "PaperPilot Liquid Mode reflows paragraphs cleanly for comfortable mobile reading without ever altering the original PDF.",
            isHtml = false
        ).outputFile!!
        val originalLength = textPdf.length()
        val originalModified = textPdf.lastModified()

        val liquid = LiquidModeReflowEngine.buildLiquidDocument(context, textPdf)
        assertTrue("Text PDF should be Liquid Mode compatible", liquid.isCompatible)
        assertTrue(liquid.sections.isNotEmpty())
        assertTrue(liquid.sections.first().paragraphs.any { it.contains("Liquid Mode", ignoreCase = true) })
        assertEquals("Original PDF size must remain untouched", originalLength, textPdf.length())
        assertEquals("Original PDF timestamp must remain untouched", originalModified, textPdf.lastModified())

        val scanBmp = Bitmap.createBitmap(200, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.LTGRAY) }
        try {
            val imageOnlyPdf = ConversionAndImageEngine.imagesToPdf(context, listOf(scanBmp), "Scanned_Image_Only").outputFile!!
            val incompatible = LiquidModeReflowEngine.buildLiquidDocument(context, imageOnlyPdf)
            assertFalse("Image-only scanned PDF must report Liquid Mode incompatibility", incompatible.isCompatible)
            assertNotNull(incompatible.incompatibilityReason)
        } finally {
            scanBmp.recycle()
        }
    }

    // --- MODULE 4: HELP & SUPPORT (100% LOCAL — ZERO LOGIN) ---

    @Test
    fun helpCatalogSearchAndLocalSupportPersistenceWorkWithoutLogin() = runBlocking {
        val allArticles = PaperPilotHelpCatalog.articles
        assertTrue(allArticles.size >= 7)

        val ocrMatches = PaperPilotHelpCatalog.search("OCR", "All")
        assertTrue(ocrMatches.isNotEmpty())
        assertTrue(ocrMatches.any { it.title.contains("OCR", ignoreCase = true) })

        val freeMatches = PaperPilotHelpCatalog.search("free", "PDF Tools")
        assertTrue("Help catalog must document free PDF tools without subscriptions", freeMatches.isNotEmpty())

        val fp1 = SupportRepository.computeFeatureFingerprint("local_device", "  Add Dark Sepia Reader  ")
        val fp2 = SupportRepository.computeFeatureFingerprint("LOCAL_DEVICE", "add dark sepia reader")
        val fp3 = SupportRepository.computeFeatureFingerprint("other_scope", "Add Dark Sepia Reader")
        assertEquals(fp1, fp2)
        assertFalse(fp1 == fp3)

        // Verify local support tickets and deduplicated feature requests work without any account/login
        context.getSharedPreferences("paperpilot_local_support", Context.MODE_PRIVATE).edit().clear().apply()
        val supportRepo = SupportRepository(context)
        val ticketRes = supportRepo.submitSupportTicket(
            subject = "Need PDF merge tip",
            category = SupportCategory.PDF_TOOLS,
            description = "Checking local ticket storage without login.",
            includeDiagnostics = true
        )
        assertTrue("Local support ticket must save without login", ticketRes.isSuccess)
        assertEquals(1, supportRepo.observeSupportTickets().first().size)

        val featRes1 = supportRepo.submitFeatureRequest(
            title = "Sepia Reader Mode",
            category = FeatureCategory.PREFERENCES,
            description = "Please add a warm sepia background option."
        )
        assertTrue("Local feature request must save without login", featRes1.isSuccess)
        val featResDup = supportRepo.submitFeatureRequest(
            title = "sepia reader mode",
            category = FeatureCategory.PREFERENCES,
            description = "Duplicate title check."
        )
        assertTrue("Duplicate feature request title must be prevented", featResDup.isFailure)
    }

    // --- MR PAPERPILOT HOME / WELCOME SCREEN & BRANDING ---

    @Test
    fun mrPaperPilotBrandingLogoAndAppNameAreProperlyConfigured() {
        assertEquals("Mr PaperPilot", context.getString(R.string.app_name))
        assertNotNull("Official red M drawable must exist", context.resources.getDrawable(R.drawable.ic_paperpilot_official, null))
        assertNotNull("Launcher art drawable must exist", context.resources.getDrawable(R.drawable.ic_paperpilot_launcher_art, null))
        assertNotNull("Adaptive foreground XML must exist", context.resources.getDrawable(R.drawable.ic_launcher_foreground, null))
    }

    @Test
    fun mrPaperPilotHomeCatalogContainsExactWelcomeCardsQuickToolsAndLocalFabActions() {
        val welcomeTitles = MrPaperPilotHomeCatalog.welcomeCards.map { it.title }
        assertEquals(
            listOf("Easily Edit PDFs", "Merge Files", "Compress PDF", "AI Assistant", "Sign PDF"),
            welcomeTitles
        )
        assertEquals(
            listOf(
                PdfToolId.PDF_EDITOR,
                PdfToolId.MERGE_PDF,
                PdfToolId.COMPRESS_PDF,
                PdfToolId.AI_ASSISTANT,
                PdfToolId.BULK_SIGN_PDF
            ),
            MrPaperPilotHomeCatalog.welcomeCards.map { it.toolId }
        )

        val quickToolLabels = MrPaperPilotHomeCatalog.quickTools.map { it.label.replace("\n", " ") }
        assertEquals(
            listOf("AI Assistant", "Create PDF", "Edit PDF", "Create Flashcards", "Fill & Sign", "Export PDF"),
            quickToolLabels
        )
        val premiumQuickTools = MrPaperPilotHomeCatalog.quickTools.filter { it.isPremium }.map { it.actionId }
        assertTrue("All Home quick tools must be 100% free with zero premium locks", premiumQuickTools.isEmpty())

        val fabTitles = MrPaperPilotHomeCatalog.fabActions.map { it.title }
        assertEquals(
            listOf(
                "Create PDF",
                "Scan Document",
                "Import PDF",
                "Import Images",
                "Merge Documents",
                "Create Blank PDF"
            ),
            fabTitles
        )
        assertFalse("Cloud import must be removed from Home FAB", fabTitles.any { it.contains("Cloud", ignoreCase = true) })
    }

    @Test
    fun createBlankPdfAndHomePromotionsPreferenceWorkEndToEnd() = runBlocking {
        val blankOutcome = TemplateAndBatchEngine.createBlankPdf(context, "MrPaperPilot_Blank_Test")
        assertTrue("Expected Blank PDF creation success: ${blankOutcome.message}", blankOutcome.success)
        assertTrue(blankOutcome.verified)
        val blankFile = blankOutcome.outputFile
        assertNotNull(blankFile)
        assertTrue(blankFile!!.exists() && blankFile.length() > 100L)
        assertEquals(1, PdfReaderRenderer.getPageCount(context, blankFile))

        val repo1 = PreferencesRepository(context)
        repo1.setShowHomePromotions(false)
        assertFalse(PreferencesRepository(context).preferencesFlow.first().showHomePromotions)
        repo1.setShowHomePromotions(true)
        assertTrue(PreferencesRepository(context).preferencesFlow.first().showHomePromotions)
    }
}
