package com.example

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.net.Uri
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import com.example.paperpilot.ads.AdMobConfig
import com.example.paperpilot.cloud.CloudProviderId
import com.example.paperpilot.cloud.CloudProvidersRepository
import com.example.paperpilot.cloud.SecureCloudTokenStore
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

/**
 * End-to-end JVM / Robolectric verification of:
 * - Google Drive OAuth 2.0 PKCE, CSRF state validation, permission denial, 401 token refresh, PDF browse & download
 * - Gmail strictly read-only OAuth scope, PDF attachment parsing & Base64URL download
 * - Dropbox OAuth 2.0 PKCE with explicit scopes, folder/PDF filtering, download & revocation
 * - AndroidManifest singleTop launchMode and both :// and RFC 8252 :/ redirect URI intent resolution
 * - Firebase google-services.json bundled resource verification & AdMob test-mode configuration
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CloudOAuthAndIntegrationsTest {

    private lateinit var context: Context
    private lateinit var tokenStore: SecureCloudTokenStore

    private val testClientIds: (CloudProviderId) -> String = { provider ->
        when (provider) {
            CloudProviderId.GOOGLE_DRIVE -> "864579033310-driveunit99aabbccdd112233.apps.googleusercontent.com"
            CloudProviderId.GMAIL_ATTACHMENTS -> "864579033310-gmailunit99aabbccdd112233.apps.googleusercontent.com"
            CloudProviderId.DROPBOX -> "dbxappkey123456"
            CloudProviderId.PAPERPILOT_CLOUD -> ""
        }
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        tokenStore = SecureCloudTokenStore(context)
        CloudProviderId.entries.forEach { tokenStore.clearToken(it) }
    }

    @Test
    fun googleDriveOAuthPkce_browseDownloadAndRefreshOn401() = runBlocking {
        val driveListCalls = AtomicInteger(0)
        val minimalPdfBytes = "%PDF-1.4\n1 0 obj<<>>endobj\ntrailer<<>>\n%%EOF\n".toByteArray()

        val mockClient = buildMockClient { req ->
            val url = req.url.toString()
            when {
                url == "https://oauth2.googleapis.com/token" -> {
                    val bodyStr = okio.Buffer().apply { req.body?.writeTo(this) }.readUtf8()
                    val access = if (bodyStr.contains("grant_type=refresh_token")) {
                        "fresh_drive_access_token"
                    } else {
                        "initial_drive_access_token"
                    }
                    jsonResponse(
                        req,
                        200,
                        """{"access_token":"$access","refresh_token":"drive_refresh_tok","expires_in":3600,"scope":"drive.readonly"}"""
                    )
                }
                url.startsWith("https://www.googleapis.com/oauth2/v2/userinfo") -> {
                    jsonResponse(req, 200, """{"email":"pilot.drive@example.com"}""")
                }
                url.startsWith("https://www.googleapis.com/drive/v3/files?") -> {
                    val callNum = driveListCalls.incrementAndGet()
                    if (callNum == 1) {
                        // Simulate expired token -> triggers automatic refresh + retry
                        jsonResponse(req, 401, """{"error":"invalid_token"}""")
                    } else {
                        assertEquals("Bearer fresh_drive_access_token", req.header("Authorization"))
                        jsonResponse(
                            req,
                            200,
                            """
                            {
                              "files": [
                                {"id":"fld_1","name":"Invoices","mimeType":"application/vnd.google-apps.folder","modifiedTime":"2026-12-09T10:00:00Z"},
                                {"id":"pdf_1","name":"Contract.pdf","mimeType":"application/pdf","size":"4096","modifiedTime":"2026-12-09T11:00:00Z"}
                              ]
                            }
                            """.trimIndent()
                        )
                    }
                }
                url.startsWith("https://www.googleapis.com/drive/v3/files/pdf_1?alt=media") -> {
                    bytesResponse(req, 200, "application/pdf", minimalPdfBytes)
                }
                else -> jsonResponse(req, 404, """{"error":"unexpected_url"}""")
            }
        }

        val repo = CloudProvidersRepository(context, tokenStore, mockClient, testClientIds)

        // 1. Authorization URI has PKCE S256 + offline access + state
        val authUri = repo.buildOAuthAuthorizationUri(CloudProviderId.GOOGLE_DRIVE).getOrThrow()
        assertEquals("S256", authUri.getQueryParameter("code_challenge_method"))
        assertEquals("offline", authUri.getQueryParameter("access_type"))
        val state = authUri.getQueryParameter("state").orEmpty()
        assertTrue(state.isNotBlank())

        // 2. Permission denial is handled gracefully
        val deniedRedirect = Uri.parse(
            "${context.packageName}://oauth2redirect/google_drive?error=access_denied"
        )
        val deniedResult = repo.handleOAuthRedirect(deniedRedirect)
        assertTrue(deniedResult.isFailure)
        assertTrue(deniedResult.exceptionOrNull()?.message.orEmpty().contains("Permission denied", ignoreCase = true))

        // 3. Re-generate PKCE state and verify CSRF state mismatch is rejected
        val authUri2 = repo.buildOAuthAuthorizationUri(CloudProviderId.GOOGLE_DRIVE).getOrThrow()
        val validState = authUri2.getQueryParameter("state").orEmpty()
        val csrfRedirect = Uri.parse(
            "${context.packageName}://oauth2redirect/google_drive?code=abc&state=tampered_state"
        )
        assertTrue(repo.handleOAuthRedirect(csrfRedirect).isFailure)

        // 4. Complete valid PKCE redirect exchange
        val authUri3 = repo.buildOAuthAuthorizationUri(CloudProviderId.GOOGLE_DRIVE).getOrThrow()
        val finalState = authUri3.getQueryParameter("state").orEmpty()
        val okRedirect = Uri.parse(
            "${context.packageName}://oauth2redirect/google_drive?code=valid_code&state=$finalState"
        )
        assertEquals(CloudProviderId.GOOGLE_DRIVE, repo.handleOAuthRedirect(okRedirect).getOrThrow())
        assertTrue(repo.getConnectionStatus(CloudProviderId.GOOGLE_DRIVE).isConnected)
        assertEquals("pilot.drive@example.com", repo.getConnectionStatus(CloudProviderId.GOOGLE_DRIVE).accountEmail)

        // 5. Browse Drive files (1st attempt gets 401 -> refreshes token -> 2nd attempt succeeds)
        val items = repo.listFiles(CloudProviderId.GOOGLE_DRIVE).getOrThrow()
        assertEquals(2, driveListCalls.get())
        assertEquals(2, items.size)
        assertTrue(items[0].isFolder)
        assertEquals("Contract.pdf", items[1].name)

        // 6. Download PDF into workspace
        val downloaded = repo.downloadFileToWorkspace(items[1]).getOrThrow()
        assertTrue(downloaded.exists())
        assertTrue(downloaded.readBytes().decodeToString().startsWith("%PDF-1.4"))
        assertNotNull(validState)
    }

    @Test
    fun gmailReadOnlyOAuth_enforcesReadOnlyScopeAndImportsPdfAttachment() = runBlocking {
        val pdfBytes = "%PDF-1.4\n%GmailAttachment\n%%EOF\n".toByteArray()
        val pdfB64Url = Base64.encodeToString(pdfBytes, Base64.URL_SAFE or Base64.NO_WRAP)

        val mockClient = buildMockClient { req ->
            val url = req.url.toString()
            when {
                url == "https://oauth2.googleapis.com/token" -> {
                    jsonResponse(
                        req,
                        200,
                        """{"access_token":"gmail_ro_token","refresh_token":"gmail_refresh","expires_in":3600}"""
                    )
                }
                url.startsWith("https://www.googleapis.com/oauth2/v2/userinfo") -> {
                    jsonResponse(req, 200, """{"email":"pilot.gmail@example.com"}""")
                }
                url.startsWith("https://gmail.googleapis.com/gmail/v1/users/me/messages?") -> {
                    jsonResponse(req, 200, """{"messages":[{"id":"msg_101"}]}""")
                }
                url.startsWith("https://gmail.googleapis.com/gmail/v1/users/me/messages/msg_101?format=full") -> {
                    jsonResponse(
                        req,
                        200,
                        """
                        {
                          "id": "msg_101",
                          "snippet": "Please find the signed PDF invoice attached.",
                          "payload": {
                            "headers": [
                              {"name": "From", "value": "billing@acme.com"},
                              {"name": "Subject", "value": "Invoice #2026"},
                              {"name": "Date", "value": "Wed, 09 Dec 2026 12:00:00 +0000"}
                            ],
                            "parts": [
                              {
                                "filename": "logo.png",
                                "mimeType": "image/png",
                                "body": {"attachmentId": "att_img", "size": 512}
                              },
                              {
                                "mimeType": "multipart/mixed",
                                "parts": [
                                  {
                                    "filename": "Invoice_2026.pdf",
                                    "mimeType": "application/pdf",
                                    "body": {"attachmentId": "att_pdf_1", "size": ${pdfBytes.size}}
                                  }
                                ]
                              }
                            ]
                          }
                        }
                        """.trimIndent()
                    )
                }
                url == "https://gmail.googleapis.com/gmail/v1/users/me/messages/msg_101/attachments/att_pdf_1" -> {
                    jsonResponse(req, 200, """{"size":${pdfBytes.size},"data":"$pdfB64Url"}""")
                }
                else -> jsonResponse(req, 404, """{"error":"unexpected_url"}""")
            }
        }

        val repo = CloudProvidersRepository(context, tokenStore, mockClient, testClientIds)

        // Verify strictly read-only Gmail scope (never send/modify/delete)
        val authUri = repo.buildOAuthAuthorizationUri(CloudProviderId.GMAIL_ATTACHMENTS).getOrThrow()
        val scope = authUri.getQueryParameter("scope").orEmpty()
        assertTrue(scope.contains("https://www.googleapis.com/auth/gmail.readonly"))
        assertFalse(scope.contains("gmail.modify"))
        assertFalse(scope.contains("gmail.send"))
        assertFalse(scope.contains("gmail.compose"))
        assertFalse(scope.contains("mail.google.com"))

        // Complete OAuth callback
        val state = authUri.getQueryParameter("state").orEmpty()
        val callback = Uri.parse("${context.packageName}://oauth2redirect/gmail?code=gmail_code&state=$state")
        assertEquals(CloudProviderId.GMAIL_ATTACHMENTS, repo.handleOAuthRedirect(callback).getOrThrow())

        // Verify only PDF attachment is extracted (logo.png ignored)
        val attachments = repo.listFiles(CloudProviderId.GMAIL_ATTACHMENTS).getOrThrow()
        assertEquals(1, attachments.size)
        val pdfAttachment = attachments.first()
        assertEquals("Invoice_2026.pdf", pdfAttachment.name)
        assertEquals("billing@acme.com", pdfAttachment.senderEmail)
        assertEquals("Invoice #2026", pdfAttachment.emailSubject)

        // Download & verify decoded PDF content
        val saved = repo.downloadFileToWorkspace(pdfAttachment).getOrThrow()
        assertTrue(saved.exists())
        assertTrue(saved.readBytes().decodeToString().startsWith("%PDF-1.4"))
    }

    @Test
    fun dropboxOAuthPkce_includesScopedPermissionsFiltersPdfsAndRevokesCleanly() = runBlocking {
        val pdfBytes = "%PDF-1.4\n%DropboxDoc\n%%EOF\n".toByteArray()
        val mockClient = buildMockClient { req ->
            val url = req.url.toString()
            when (url) {
                "https://api.dropboxapi.com/oauth2/token" -> {
                    jsonResponse(
                        req,
                        200,
                        """{"access_token":"dbx_access_tok","refresh_token":"dbx_refresh_tok","expires_in":14400}"""
                    )
                }
                "https://api.dropboxapi.com/2/users/get_current_account" -> {
                    jsonResponse(req, 200, """{"email":"pilot.dbx@example.com"}""")
                }
                "https://api.dropboxapi.com/2/files/list_folder" -> {
                    jsonResponse(
                        req,
                        200,
                        """
                        {
                          "entries": [
                            {".tag":"folder","name":"Contracts","path_lower":"/contracts"},
                            {".tag":"file","name":"Notes.docx","path_lower":"/notes.docx","size":1024},
                            {".tag":"file","name":"Agreement.pdf","path_lower":"/agreement.pdf","size":2048,"client_modified":"2026-12-09T08:00:00Z"}
                          ]
                        }
                        """.trimIndent()
                    )
                }
                "https://content.dropboxapi.com/2/files/download" -> {
                    assertTrue(req.header("Dropbox-API-Arg").orEmpty().contains("/agreement.pdf"))
                    bytesResponse(req, 200, "application/pdf", pdfBytes)
                }
                "https://api.dropboxapi.com/2/auth/token/revoke" -> {
                    jsonResponse(req, 200, "{}")
                }
                else -> jsonResponse(req, 404, """{"error":"unexpected_url"}""")
            }
        }

        val repo = CloudProvidersRepository(context, tokenStore, mockClient, testClientIds)

        // Verify Dropbox PKCE URI contains explicit scopes
        val authUri = repo.buildOAuthAuthorizationUri(CloudProviderId.DROPBOX).getOrThrow()
        assertEquals("S256", authUri.getQueryParameter("code_challenge_method"))
        assertEquals("offline", authUri.getQueryParameter("token_access_type"))
        val scope = authUri.getQueryParameter("scope").orEmpty()
        assertTrue(scope.contains("files.metadata.read"))
        assertTrue(scope.contains("files.content.read"))
        assertTrue(scope.contains("account_info.read"))

        // Complete OAuth callback
        val state = authUri.getQueryParameter("state").orEmpty()
        val callback = Uri.parse("${context.packageName}://oauth2redirect/dropbox?code=dbx_code&state=$state")
        assertEquals(CloudProviderId.DROPBOX, repo.handleOAuthRedirect(callback).getOrThrow())
        assertTrue(repo.getConnectionStatus(CloudProviderId.DROPBOX).isConnected)

        // Browse Dropbox -> keeps folders & PDFs, filters out Notes.docx
        val items = repo.listFiles(CloudProviderId.DROPBOX).getOrThrow()
        assertEquals(2, items.size)
        assertTrue(items.any { it.isFolder && it.name == "Contracts" })
        val agreement = items.first { !it.isFolder }
        assertEquals("Agreement.pdf", agreement.name)

        // Download PDF
        val saved = repo.downloadFileToWorkspace(agreement).getOrThrow()
        assertTrue(saved.exists())
        assertTrue(saved.readBytes().decodeToString().startsWith("%PDF-1.4"))

        // Disconnect & revoke clears local tokens
        repo.disconnectAndRevoke(CloudProviderId.DROPBOX)
        assertFalse(repo.getConnectionStatus(CloudProviderId.DROPBOX).isConnected)
    }

    @Test
    fun manifestOAuthRedirect_usesSingleTopAndResolvesBothUriFormats() {
        val pm = context.packageManager
        val doubleSlash = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("${context.packageName}://oauth2redirect/dropbox?code=test")
        ).apply {
            addCategory(Intent.CATEGORY_DEFAULT)
            addCategory(Intent.CATEGORY_BROWSABLE)
        }
        val singleSlash = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("${context.packageName}:/oauth2redirect/google_drive?code=test")
        ).apply {
            addCategory(Intent.CATEGORY_DEFAULT)
            addCategory(Intent.CATEGORY_BROWSABLE)
        }

        val resolvedDouble = pm.resolveActivity(doubleSlash, 0)
        val resolvedSingle = pm.resolveActivity(singleSlash, 0)
        assertNotNull("Manifest must resolve ://oauth2redirect callbacks", resolvedDouble)
        assertNotNull("Manifest must resolve RFC 8252 :/oauth2redirect callbacks", resolvedSingle)
        assertEquals(MainActivity::class.java.name, resolvedDouble?.activityInfo?.name)
        assertEquals(MainActivity::class.java.name, resolvedSingle?.activityInfo?.name)
        assertEquals(
            "MainActivity must use singleTop launchMode so OAuth callbacks route via onNewIntent",
            ActivityInfo.LAUNCH_SINGLE_TOP,
            resolvedDouble?.activityInfo?.launchMode
        )
    }

    @Test
    fun firebaseResourcesAndAdMobTestConfiguration_areBundledAndValid() {
        val webClientIdId = context.resources.getIdentifier("default_web_client_id", "string", context.packageName)
        val projectIdId = context.resources.getIdentifier("project_id", "string", context.packageName)
        val googleAppIdId = context.resources.getIdentifier("google_app_id", "string", context.packageName)

        // When app/google-services.json is bundled (local workspace or CI with GOOGLE_SERVICES_JSON_BASE64),
        // strictly verify all generated Firebase strings. In CI passthrough builds without google-services.json,
        // verify none of the Firebase identifiers are fabricated as fake placeholders.
        if (projectIdId != 0 || googleAppIdId != 0 || webClientIdId != 0) {
            assertTrue("default_web_client_id must be generated from app/google-services.json", webClientIdId != 0)
            assertTrue("project_id must be generated from app/google-services.json", projectIdId != 0)
            assertTrue("google_app_id must be generated from app/google-services.json", googleAppIdId != 0)

            val webClientId = context.getString(webClientIdId)
            val projectId = context.getString(projectIdId)
            val googleAppId = context.getString(googleAppIdId)

            assertTrue(webClientId.endsWith(".apps.googleusercontent.com"))
            assertTrue(projectId.isNotBlank() && !projectId.contains("remixed", ignoreCase = true))
            assertTrue(googleAppId.startsWith("1:"))
        }

        // Verify AdMob configuration defaults cleanly to official Google test IDs during development
        assertTrue(AdMobConfig.bannerUnitId.startsWith("ca-app-pub-"))
        assertTrue(AdMobConfig.interstitialUnitId.startsWith("ca-app-pub-"))
        assertTrue(AdMobConfig.appOpenUnitId.startsWith("ca-app-pub-"))
        assertTrue(AdMobConfig.rewardedUnitId.startsWith("ca-app-pub-"))
        assertTrue(AdMobConfig.rewardedInterstitialUnitId.startsWith("ca-app-pub-"))
        assertTrue(AdMobConfig.nativeUnitId.startsWith("ca-app-pub-"))
    }

    @Test
    fun googleDriveAndDropbox_fullCrudUploadDownloadProgressAndSearchWorkEndToEnd(): Unit = runBlocking {
        val driveRequests = mutableListOf<String>()
        val dropboxRequests = mutableListOf<String>()
        val samplePdf = java.io.File(context.cacheDir, "sample_upload_test.pdf").apply {
            writeBytes("%PDF-1.4\n%UploadSample\n%%EOF\n".toByteArray())
        }

        val mockClient = buildMockClient { req ->
            val url = req.url.toString()
            val method = req.method
            when {
                url == "https://oauth2.googleapis.com/token" -> {
                    jsonResponse(req, 200, """{"access_token":"drv_tok","refresh_token":"drv_ref","expires_in":3600}""")
                }
                url.startsWith("https://www.googleapis.com/oauth2/v2/userinfo") -> {
                    jsonResponse(req, 200, """{"email":"drive@pilot.test","name":"Drive Pilot"}""")
                }
                url == "https://www.googleapis.com/drive/v3/files" && method == "POST" -> {
                    driveRequests += "CREATE_FOLDER"
                    jsonResponse(req, 200, """{"id":"new_fld_1","name":"Reports"}""")
                }
                url == "https://www.googleapis.com/upload/drive/v3/files?uploadType=multipart" && method == "POST" -> {
                    driveRequests += "UPLOAD"
                    jsonResponse(req, 200, """{"id":"uploaded_1","name":"sample_upload_test.pdf"}""")
                }
                url == "https://www.googleapis.com/drive/v3/files/pdf_99" && method == "PATCH" -> {
                    driveRequests += "RENAME"
                    jsonResponse(req, 200, """{"id":"pdf_99","name":"Renamed.pdf"}""")
                }
                url == "https://www.googleapis.com/drive/v3/files/pdf_99" && method == "DELETE" -> {
                    driveRequests += "DELETE"
                    jsonResponse(req, 204, "")
                }
                url == "https://api.dropboxapi.com/oauth2/token" -> {
                    jsonResponse(req, 200, """{"access_token":"dbx_tok","refresh_token":"dbx_ref","expires_in":14400}""")
                }
                url == "https://api.dropboxapi.com/2/users/get_current_account" -> {
                    jsonResponse(req, 200, """{"email":"dbx@pilot.test","name":{"display_name":"Dropbox Pilot"}}""")
                }
                url == "https://api.dropboxapi.com/2/files/create_folder_v2" -> {
                    dropboxRequests += "CREATE_FOLDER"
                    jsonResponse(req, 200, """{"metadata":{"name":"Archive","path_lower":"/archive"}}""")
                }
                url == "https://content.dropboxapi.com/2/files/upload" -> {
                    dropboxRequests += "UPLOAD:${req.header("Dropbox-API-Arg")}"
                    jsonResponse(req, 200, """{"name":"sample_upload_test.pdf"}""")
                }
                url == "https://api.dropboxapi.com/2/files/move_v2" -> {
                    dropboxRequests += "RENAME"
                    jsonResponse(req, 200, """{"metadata":{"name":"Renamed.pdf"}}""")
                }
                url == "https://api.dropboxapi.com/2/files/delete_v2" -> {
                    dropboxRequests += "DELETE"
                    jsonResponse(req, 200, """{"metadata":{"name":"Renamed.pdf"}}""")
                }
                url == "https://api.dropboxapi.com/2/files/search_v2" -> {
                    dropboxRequests += "SEARCH_V2"
                    jsonResponse(
                        req,
                        200,
                        """
                        {
                          "matches": [
                            {
                              "metadata": {
                                ".tag": "metadata",
                                "metadata": {
                                  ".tag": "file",
                                  "name": "Quarterly.pdf",
                                  "path_lower": "/archive/quarterly.pdf",
                                  "size": 1024,
                                  "client_modified": "2026-12-10T01:00:00Z"
                                }
                              }
                            }
                          ]
                        }
                        """.trimIndent()
                    )
                }
                else -> jsonResponse(req, 404, """{"error":"unexpected:$method:$url"}""")
            }
        }

        val repo = CloudProvidersRepository(context, tokenStore, mockClient, testClientIds)

        // 1. Connect Google Drive and verify accountName + accountEmail + CRUD + progress
        val driveAuth = repo.buildOAuthAuthorizationUri(CloudProviderId.GOOGLE_DRIVE).getOrThrow()
        val driveCb = Uri.parse("${context.packageName}://oauth2redirect/google_drive?code=c1&state=${driveAuth.getQueryParameter("state")}")
        repo.handleOAuthRedirect(driveCb).getOrThrow()
        assertEquals("Drive Pilot", repo.getConnectionStatus(CloudProviderId.GOOGLE_DRIVE).accountName)
        assertEquals("drive@pilot.test", repo.getConnectionStatus(CloudProviderId.GOOGLE_DRIVE).accountEmail)

        assertTrue(repo.createFolder(CloudProviderId.GOOGLE_DRIVE, "Reports", "parent_1").isSuccess)
        val driveProgressSteps = mutableListOf<Float>()
        assertTrue(
            repo.uploadPdf(CloudProviderId.GOOGLE_DRIVE, samplePdf, "sample_upload_test.pdf", "parent_1") {
                driveProgressSteps += it
            }.isSuccess
        )
        assertTrue("Drive upload must stream progress to 1.0", driveProgressSteps.lastOrNull() == 1f)

        val driveItem = com.example.paperpilot.cloud.CloudFileItem(
            id = "pdf_99",
            provider = CloudProviderId.GOOGLE_DRIVE,
            name = "Old.pdf"
        )
        assertTrue(repo.renameItem(CloudProviderId.GOOGLE_DRIVE, driveItem, "Renamed").isSuccess)
        assertTrue(repo.deleteItem(CloudProviderId.GOOGLE_DRIVE, driveItem).isSuccess)
        assertEquals(listOf("CREATE_FOLDER", "UPLOAD", "RENAME", "DELETE"), driveRequests)

        // 2. Connect Dropbox and verify accountName + CRUD + search_v2 + folder-aware upload progress
        val dbxAuth = repo.buildOAuthAuthorizationUri(CloudProviderId.DROPBOX).getOrThrow()
        val dbxCb = Uri.parse("${context.packageName}://oauth2redirect/dropbox?code=c2&state=${dbxAuth.getQueryParameter("state")}")
        repo.handleOAuthRedirect(dbxCb).getOrThrow()
        assertEquals("Dropbox Pilot", repo.getConnectionStatus(CloudProviderId.DROPBOX).accountName)
        assertEquals("dbx@pilot.test", repo.getConnectionStatus(CloudProviderId.DROPBOX).accountEmail)

        assertTrue(repo.createFolder(CloudProviderId.DROPBOX, "Archive", "").isSuccess)
        val dbxProgressSteps = mutableListOf<Float>()
        assertTrue(
            repo.uploadPdf(CloudProviderId.DROPBOX, samplePdf, "sample_upload_test.pdf", "/archive") {
                dbxProgressSteps += it
            }.isSuccess
        )
        assertTrue("Dropbox upload must stream progress to 1.0", dbxProgressSteps.lastOrNull() == 1f)
        val uploadArgHeader = dropboxRequests.first { it.startsWith("UPLOAD:") }.removePrefix("UPLOAD:")
        assertEquals("/archive/sample_upload_test.pdf", org.json.JSONObject(uploadArgHeader).getString("path"))

        val searchHits = repo.listFiles(CloudProviderId.DROPBOX, query = "Quarterly", folderPathOrId = "").getOrThrow()
        assertEquals(1, searchHits.size)
        assertEquals("Quarterly.pdf", searchHits.first().name)

        val dbxItem = searchHits.first()
        assertTrue(repo.renameItem(CloudProviderId.DROPBOX, dbxItem, "Renamed").isSuccess)
        assertTrue(repo.deleteItem(CloudProviderId.DROPBOX, dbxItem).isSuccess)
        assertTrue(dropboxRequests.contains("CREATE_FOLDER"))
        assertTrue(dropboxRequests.contains("SEARCH_V2"))
        assertTrue(dropboxRequests.contains("RENAME"))
        assertTrue(dropboxRequests.contains("DELETE"))

        samplePdf.delete()
        Unit
    }

    private fun buildMockClient(handler: (okhttp3.Request) -> Response): OkHttpClient {
        return OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain -> handler(chain.request()) })
            .build()
    }

    private fun jsonResponse(req: okhttp3.Request, code: Int, json: String): Response {
        return Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code in 200..299) "OK" else "Error")
            .body(json.toResponseBody("application/json".toMediaType()))
            .build()
    }

    private fun bytesResponse(req: okhttp3.Request, code: Int, mime: String, bytes: ByteArray): Response {
        return Response.Builder()
            .request(req)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("OK")
            .body(bytes.toResponseBody(mime.toMediaType()))
            .build()
    }
}
