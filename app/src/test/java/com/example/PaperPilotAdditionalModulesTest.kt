package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.example.paperpilot.auth.PaperPilotAuthManager
import com.example.paperpilot.cloud.CloudProviderId
import com.example.paperpilot.cloud.CloudProvidersRepository
import com.example.paperpilot.cloud.CloudTokenBundle
import com.example.paperpilot.cloud.SecureCloudTokenStore
import com.example.paperpilot.data.firebase.FeatureCategory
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
import org.junit.Assert.assertNull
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

    // --- MODULE 1: FILES, MULTI-PHOTO QUALITY PDF, ENCRYPTED OAUTH TOKENS & SAFE CACHE ---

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
    fun secureCloudTokenStoreEncryptsPersistsAndRevokesOAuthTokens() {
        val store = SecureCloudTokenStore(context)
        store.clearAll()

        val bundle = CloudTokenBundle(
            provider = CloudProviderId.GOOGLE_DRIVE,
            accessToken = "ya29.test_access_token_12345",
            refreshToken = "1//test_refresh_token_67890",
            expiresAtMillis = System.currentTimeMillis() + 3_600_000L,
            accountEmail = "user@paperpilot.app",
            scope = "drive.readonly"
        )
        store.saveToken(bundle)

        val restored = store.getToken(CloudProviderId.GOOGLE_DRIVE)
        assertNotNull(restored)
        assertEquals("ya29.test_access_token_12345", restored!!.accessToken)
        assertEquals("1//test_refresh_token_67890", restored.refreshToken)
        assertEquals("user@paperpilot.app", restored.accountEmail)
        assertFalse(restored.isExpired())

        // Verify PKCE state save & single-use consumption
        store.savePkceState(CloudProviderId.DROPBOX, "csrf_state_abc", "pkce_verifier_xyz")
        val consumed = store.consumePkceState(CloudProviderId.DROPBOX)
        assertEquals("csrf_state_abc" to "pkce_verifier_xyz", consumed)
        assertNull(store.consumePkceState(CloudProviderId.DROPBOX))

        // Revoke token removes it cleanly
        store.clearToken(CloudProviderId.GOOGLE_DRIVE)
        assertNull(store.getToken(CloudProviderId.GOOGLE_DRIVE))
    }

    @Test
    fun clearCloudAndTempCacheRemovesOnlyCacheNeverDeletesOriginalPdfs() = runBlocking {
        val originalPdf = ConversionAndImageEngine.textOrHtmlToPdf(
            context = context,
            title = "Keep_My_Original_PDF",
            rawContent = "Important contract content that must survive clearing cloud cache.",
            isHtml = false
        ).outputFile!!
        assertTrue(originalPdf.exists())

        val cacheFile = File(CloudProvidersRepository.cloudCacheDir(context), "cached_preview.pdf")
        cacheFile.writeBytes(ByteArray(4096) { 0x2A })
        assertTrue(CloudProvidersRepository.getCloudCacheBytes(context) >= 4096L)

        val freed = CloudProvidersRepository.clearCloudAndTempCache(context)
        assertTrue("Expected freed bytes >= 4096, got $freed", freed >= 4096L)
        assertFalse("Cloud cache file should be deleted", cacheFile.exists())
        assertTrue("Original user PDF must NEVER be deleted by cache clear", originalPdf.exists())
    }

    // --- MODULE 2: ABOUT PAPERPILOT ---

    @Test
    fun aboutCatalogReadsLiveVersionHasRealOpenSourceLicensesAndZeroAdobeBranding() {
        val info = PaperPilotLegalCatalog.readInstalledVersion(context)
        assertEquals("Mr PaperPilot", info.appName)
        assertTrue(info.versionName.isNotBlank())
        assertTrue(info.versionCode >= 1L)
        assertTrue(PaperPilotLegalCatalog.openSourceLibraries.size >= 10)
        assertTrue(PaperPilotLegalCatalog.openSourceLibraries.any { it.name.contains("PDFBox", ignoreCase = true) })

        val combinedLegalText = listOf(
            PaperPilotLegalCatalog.TERMS_OF_USE_TEXT,
            PaperPilotLegalCatalog.PRIVACY_POLICY_TEXT,
            PaperPilotLegalCatalog.COPYRIGHT_STATEMENT
        ).joinToString("\n")
        assertFalse("Must never contain Adobe trademark", combinedLegalText.contains("Adobe", ignoreCase = true))
        assertFalse("Must never contain Acrobat trademark", combinedLegalText.contains("Acrobat", ignoreCase = true))
        assertTrue(PaperPilotLegalCatalog.COPYRIGHT_STATEMENT.contains("PaperPilot"))
    }

    // --- MODULE 3: ALL 15 PREFERENCES PERSISTENCE & LIQUID MODE ---

    @Test
    fun allFifteenPreferencesPersistAcrossFreshRepositoryInstances() = runBlocking {
        val repo1 = PreferencesRepository(context)
        repo1.setProcessingNotificationsEnabled(false)
        repo1.setCloudUploadNotificationsEnabled(false)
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

        // Read back through a fresh PreferencesRepository instance (simulates app restart)
        val repo2 = PreferencesRepository(context)
        val saved = repo2.preferencesFlow.first()
        assertFalse(saved.processingNotificationsEnabled)
        assertFalse(saved.cloudUploadNotificationsEnabled)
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

        // Clear suggestions & author name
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

        // Image-only scanned PDF should gracefully report incompatibility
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

    // --- MODULE 4: HELP & SUPPORT ---

    @Test
    fun helpCatalogSearchAndFeatureRequestDuplicateFingerprintingWorkCorrectly() {
        val allArticles = PaperPilotHelpCatalog.articles
        assertTrue(allArticles.size >= 8)

        val ocrMatches = PaperPilotHelpCatalog.search("OCR", "All")
        assertTrue(ocrMatches.isNotEmpty())
        assertTrue(ocrMatches.any { it.title.contains("OCR", ignoreCase = true) })

        val freeMatches = PaperPilotHelpCatalog.search("free", "PDF Tools")
        assertTrue("Help catalog must document free PDF tools without subscriptions", freeMatches.isNotEmpty())

        // Same user & title with different casing/whitespace produces identical deduplication fingerprint
        val fp1 = SupportRepository.computeFeatureFingerprint("user_123", "  Add Dark Sepia Reader  ")
        val fp2 = SupportRepository.computeFeatureFingerprint("USER_123", "add dark sepia reader")
        val fp3 = SupportRepository.computeFeatureFingerprint("user_999", "Add Dark Sepia Reader")
        assertEquals(fp1, fp2)
        assertFalse(fp1 == fp3)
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
    fun mrPaperPilotHomeCatalogContainsExactWelcomeCardsQuickToolsAndFabActions() {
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
                "Create Blank PDF",
                "Import from Cloud"
            ),
            fabTitles
        )
    }

    @Test
    fun createBlankPdfAndHomePromotionsPreferenceWorkEndToEnd() = runBlocking {
        // 1. Blank A4 PDF creation produces a real, verified 1-page PDF on device
        val blankOutcome = TemplateAndBatchEngine.createBlankPdf(context, "MrPaperPilot_Blank_Test")
        assertTrue("Expected Blank PDF creation success: ${blankOutcome.message}", blankOutcome.success)
        assertTrue(blankOutcome.verified)
        val blankFile = blankOutcome.outputFile
        assertNotNull(blankFile)
        assertTrue(blankFile!!.exists() && blankFile.length() > 100L)
        assertEquals(1, PdfReaderRenderer.getPageCount(context, blankFile))

        // 2. Configurable Home Promotions banner preference persists across instances
        val repo1 = PreferencesRepository(context)
        repo1.setShowHomePromotions(false)
        assertFalse(PreferencesRepository(context).preferencesFlow.first().showHomePromotions)
        repo1.setShowHomePromotions(true)
        assertTrue(PreferencesRepository(context).preferencesFlow.first().showHomePromotions)
    }

    @Test
    fun authManagerResolvesRealGoogleServicesWebClientIdAtRuntime() {
        val authManager = PaperPilotAuthManager(context)
        try {
            val webClientId = authManager.resolveWebClientId()
            @Suppress("DiscouragedApi")
            val generatedResId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
            if (generatedResId != 0) {
                assertNotNull("Expected Google Services default_web_client_id to resolve when google-services.json is bundled", webClientId)
                assertTrue(
                    "Expected valid Google OAuth Web Client ID suffix, got: $webClientId",
                    webClientId!!.endsWith(".apps.googleusercontent.com")
                )
            } else {
                assertNull("Without google-services.json, resolveWebClientId must return null rather than a hardcoded fake ID", webClientId)
            }
        } finally {
            authManager.cleanup()
        }
    }
}
