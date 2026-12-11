package com.example.paperpilot.data.firebase

import android.content.Context
import android.os.Build
import androidx.annotation.Keep
import com.example.BuildConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.UUID

enum class SupportCategory(val code: String, val label: String) {
    PDF_TOOLS("PDF_TOOLS", "PDF Tools & Editing"),
    STORAGE("STORAGE", "Local Files & Storage"),
    BUG_REPORT("BUG_REPORT", "Bug Report"),
    OTHER("OTHER", "General Inquiry")
}

enum class FeatureCategory(val code: String, val label: String) {
    EDITOR("EDITOR", "PDF Editor & Annotations"),
    FILES("FILES", "Files & Local Storage"),
    SCANNER_OCR("SCANNER_OCR", "Scanner & OCR"),
    AI_STUDY("AI_STUDY", "AI Assistant & Study Mode"),
    PREFERENCES("PREFERENCES", "Preferences & Reading"),
    PERFORMANCE("PERFORMANCE", "Speed & Battery"),
    OTHER("OTHER", "Other")
}

@Keep
data class SupportTicketRecord(
    val id: String = "",
    val subject: String = "",
    val category: String = SupportCategory.PDF_TOOLS.code,
    val description: String = "",
    val includeDiagnostics: Boolean = false,
    val diagnosticSummary: String = "",
    val attachmentName: String = "",
    val status: String = "OPEN",
    val latestResponse: String = "",
    val createdAtMillis: Long = 0L
)

@Keep
data class FeatureRequestRecord(
    val id: String = "",
    val title: String = "",
    val category: String = FeatureCategory.EDITOR.code,
    val description: String = "",
    val attachmentName: String = "",
    val fingerprint: String = "",
    val status: String = "SUBMITTED",
    val createdAtMillis: Long = 0L
)

/**
 * Local-first Help & Support repository storing support tickets and deduplicated
 * feature requests directly on the device with zero account or sign-in required.
 */
class SupportRepository(private val context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(
        "paperpilot_local_support",
        Context.MODE_PRIVATE
    )

    private val _tickets = MutableStateFlow(loadTickets())
    private val _featureRequests = MutableStateFlow(loadFeatureRequests())

    fun observeSupportTickets(): Flow<List<SupportTicketRecord>> = _tickets.asStateFlow()

    fun observeFeatureRequests(): Flow<List<FeatureRequestRecord>> = _featureRequests.asStateFlow()

    suspend fun submitSupportTicket(
        subject: String,
        category: SupportCategory,
        description: String,
        includeDiagnostics: Boolean,
        attachmentName: String = ""
    ): Result<String> {
        val cleanSubject = subject.trim()
        val cleanDesc = description.trim()
        if (cleanSubject.length < 3 || cleanSubject.length > 120) {
            return Result.failure(IllegalArgumentException("Subject must be between 3 and 120 characters."))
        }
        if (cleanDesc.length < 5 || cleanDesc.length > 2000) {
            return Result.failure(IllegalArgumentException("Please describe your issue in 5 to 2000 characters."))
        }
        val ticketId = "tk_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val diag = if (includeDiagnostics) buildDiagnosticSummary(context) else ""
        val record = SupportTicketRecord(
            id = ticketId,
            subject = cleanSubject,
            category = category.code,
            description = cleanDesc,
            includeDiagnostics = includeDiagnostics,
            diagnosticSummary = diag.take(1000),
            attachmentName = attachmentName.trim().take(160),
            status = "OPEN",
            latestResponse = "Saved locally on device. You can copy or share this ticket reference with support anytime.",
            createdAtMillis = System.currentTimeMillis()
        )
        val updated = listOf(record) + _tickets.value
        saveTickets(updated)
        _tickets.value = updated
        return Result.success(ticketId)
    }

    suspend fun submitFeatureRequest(
        title: String,
        category: FeatureCategory,
        description: String,
        attachmentName: String = ""
    ): Result<String> {
        val cleanTitle = title.trim()
        val cleanDesc = description.trim()
        if (cleanTitle.length < 3 || cleanTitle.length > 120) {
            return Result.failure(IllegalArgumentException("Feature title must be between 3 and 120 characters."))
        }
        if (cleanDesc.length < 5 || cleanDesc.length > 2000) {
            return Result.failure(IllegalArgumentException("Description must be between 5 and 2000 characters."))
        }
        val fingerprint = computeFeatureFingerprint("local_device", cleanTitle)
        if (isDuplicateLocalFingerprint(fingerprint)) {
            return Result.failure(
                IllegalStateException("You have already submitted a feature request with this title.")
            )
        }
        val docId = "fr_${fingerprint.take(24)}"
        val record = FeatureRequestRecord(
            id = docId,
            title = cleanTitle,
            category = category.code,
            description = cleanDesc,
            attachmentName = attachmentName.trim().take(160),
            fingerprint = fingerprint,
            status = "SUBMITTED",
            createdAtMillis = System.currentTimeMillis()
        )
        val updated = listOf(record) + _featureRequests.value
        saveFeatureRequests(updated)
        _featureRequests.value = updated
        markLocalFingerprintSubmitted(fingerprint)
        return Result.success(docId)
    }

    fun isDuplicateLocalFingerprint(fingerprint: String): Boolean {
        val existing = prefs.getStringSet(KEY_FINGERPRINTS, emptySet()) ?: emptySet()
        return fingerprint in existing
    }

    fun markLocalFingerprintSubmitted(fingerprint: String) {
        val updated = (prefs.getStringSet(KEY_FINGERPRINTS, emptySet()) ?: emptySet()) + fingerprint
        prefs.edit().putStringSet(KEY_FINGERPRINTS, updated).apply()
    }

    private fun loadTickets(): List<SupportTicketRecord> {
        val raw = prefs.getString(KEY_TICKETS_JSON, null).orEmpty()
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        SupportTicketRecord(
                            id = obj.optString("id"),
                            subject = obj.optString("subject"),
                            category = obj.optString("category", SupportCategory.PDF_TOOLS.code),
                            description = obj.optString("description"),
                            includeDiagnostics = obj.optBoolean("includeDiagnostics", false),
                            diagnosticSummary = obj.optString("diagnosticSummary"),
                            attachmentName = obj.optString("attachmentName"),
                            status = obj.optString("status", "OPEN"),
                            latestResponse = obj.optString("latestResponse"),
                            createdAtMillis = obj.optLong("createdAtMillis", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveTickets(records: List<SupportTicketRecord>) {
        val arr = JSONArray()
        records.take(50).forEach { r ->
            arr.put(
                JSONObject()
                    .put("id", r.id)
                    .put("subject", r.subject)
                    .put("category", r.category)
                    .put("description", r.description)
                    .put("includeDiagnostics", r.includeDiagnostics)
                    .put("diagnosticSummary", r.diagnosticSummary)
                    .put("attachmentName", r.attachmentName)
                    .put("status", r.status)
                    .put("latestResponse", r.latestResponse)
                    .put("createdAtMillis", r.createdAtMillis)
            )
        }
        prefs.edit().putString(KEY_TICKETS_JSON, arr.toString()).apply()
    }

    private fun loadFeatureRequests(): List<FeatureRequestRecord> {
        val raw = prefs.getString(KEY_FEATURES_JSON, null).orEmpty()
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        FeatureRequestRecord(
                            id = obj.optString("id"),
                            title = obj.optString("title"),
                            category = obj.optString("category", FeatureCategory.EDITOR.code),
                            description = obj.optString("description"),
                            attachmentName = obj.optString("attachmentName"),
                            fingerprint = obj.optString("fingerprint"),
                            status = obj.optString("status", "SUBMITTED"),
                            createdAtMillis = obj.optLong("createdAtMillis", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveFeatureRequests(records: List<FeatureRequestRecord>) {
        val arr = JSONArray()
        records.take(50).forEach { r ->
            arr.put(
                JSONObject()
                    .put("id", r.id)
                    .put("title", r.title)
                    .put("category", r.category)
                    .put("description", r.description)
                    .put("attachmentName", r.attachmentName)
                    .put("fingerprint", r.fingerprint)
                    .put("status", r.status)
                    .put("createdAtMillis", r.createdAtMillis)
            )
        }
        prefs.edit().putString(KEY_FEATURES_JSON, arr.toString()).apply()
    }

    companion object {
        private const val KEY_FINGERPRINTS = "submitted_feature_fingerprints"
        private const val KEY_TICKETS_JSON = "local_support_tickets_json"
        private const val KEY_FEATURES_JSON = "local_feature_requests_json"

        fun computeFeatureFingerprint(scopeId: String, title: String): String {
            val normalized = "${scopeId.trim().lowercase()}::${title.trim().lowercase().replace(Regex("\\s+"), " ")}"
            val hash = MessageDigest.getInstance("SHA-256").digest(normalized.toByteArray(Charsets.UTF_8))
            return hash.take(16).joinToString("") { "%02x".format(it) }
        }

        fun buildDiagnosticSummary(context: Context): String {
            val pkgInfo = runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
            val verName = pkgInfo?.versionName ?: BuildConfig.VERSION_NAME
            val verCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pkgInfo?.longVersionCode ?: BuildConfig.VERSION_CODE.toLong()
            } else {
                @Suppress("DEPRECATION")
                pkgInfo?.versionCode?.toLong() ?: BuildConfig.VERSION_CODE.toLong()
            }
            return "PaperPilot v$verName ($verCode) • Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) • ${Build.MANUFACTURER} ${Build.MODEL}"
        }
    }
}
