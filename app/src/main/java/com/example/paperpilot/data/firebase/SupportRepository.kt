package com.example.paperpilot.data.firebase

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.annotation.Keep
import com.example.BuildConfig
import com.example.R
import com.google.firebase.FirebaseApp
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.security.MessageDigest
import java.util.UUID

enum class SupportCategory(val code: String, val label: String) {
    PDF_TOOLS("PDF_TOOLS", "PDF Tools & Editing"),
    ACCOUNT("ACCOUNT", "Account & Sign-In"),
    CLOUD_SYNC("CLOUD_SYNC", "Cloud Storage & Email Import"),
    BUG_REPORT("BUG_REPORT", "Bug Report"),
    OTHER("OTHER", "General Inquiry")
}

enum class FeatureCategory(val code: String, val label: String) {
    EDITOR("EDITOR", "PDF Editor & Annotations"),
    FILES_CLOUD("FILES_CLOUD", "Files & Cloud Sync"),
    SCANNER_OCR("SCANNER_OCR", "Scanner & OCR"),
    AI_STUDY("AI_STUDY", "AI Assistant & Study Mode"),
    PREFERENCES("PREFERENCES", "Preferences & Reading"),
    PERFORMANCE("PERFORMANCE", "Speed & Battery"),
    OTHER("OTHER", "Other")
}

@Keep
@IgnoreExtraProperties
data class SupportTicketRecord(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val subject: String = "",
    val category: String = SupportCategory.PDF_TOOLS.code,
    val description: String = "",
    val includeDiagnostics: Boolean = false,
    val diagnosticSummary: String = "",
    val attachmentName: String = "",
    val status: String = "OPEN",
    val latestResponse: String = "",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FeatureRequestRecord(
    @DocumentId val id: String = "",
    val ownerId: String = "",
    val title: String = "",
    val category: String = FeatureCategory.EDITOR.code,
    val description: String = "",
    val attachmentName: String = "",
    val fingerprint: String = "",
    val status: String = "SUBMITTED",
    val createdAt: Timestamp? = null,
    val updatedAt: Timestamp? = null
)

/**
 * Firestore-backed Help & Support repository for Ask Our Experts tickets and
 * deduplicated Feature Requests using the named PaperPilot Firestore database.
 */
class SupportRepository(private val context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("paperpilot_support_dedup", Context.MODE_PRIVATE)

    private fun getFirestore(): FirebaseFirestore {
        check(FirebaseApp.getApps(context.applicationContext).isNotEmpty()) {
            "Cloud support is unavailable because Firebase is not configured in this build."
        }
        val dbId = context.getString(R.string.firestore_database_id)
        return FirebaseFirestore.getInstance(dbId)
    }

    private fun requireUserId(): String {
        val uid = runCatching {
            if (FirebaseApp.getApps(context.applicationContext).isEmpty()) null
            else FirebaseAuth.getInstance().currentUser?.uid
        }.getOrNull()
        require(!uid.isNullOrBlank()) { "Please sign in with Google to submit and track requests in your account." }
        return uid
    }

    fun observeSupportTickets(userId: String?): Flow<List<SupportTicketRecord>> {
        if (userId.isNullOrBlank()) return flowOf(emptyList())
        return runCatching {
            getFirestore()
                .collection(COL_SUPPORT_TICKETS)
                .whereEqualTo("ownerId", userId)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.documents.mapNotNull { doc ->
                        doc.toObject(SupportTicketRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    }
                }
                .catch { err ->
                    val firestoreError = generateSequence(err) { it.cause }
                        .filterIsInstance<com.google.firebase.firestore.FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && err is CancellationException) throw err
                    val exceptionToLog = firestoreError ?: (err as? Exception)
                    if (exceptionToLog != null) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, COL_SUPPORT_TICKETS)
                    }
                    emit(emptyList())
                }
        }.getOrElse { flowOf(emptyList()) }
    }

    fun observeFeatureRequests(userId: String?): Flow<List<FeatureRequestRecord>> {
        if (userId.isNullOrBlank()) return flowOf(emptyList())
        return runCatching {
            getFirestore()
                .collection(COL_FEATURE_REQUESTS)
                .whereEqualTo("ownerId", userId)
                .orderBy("createdAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snap ->
                    snap.documents.mapNotNull { doc ->
                        doc.toObject(FeatureRequestRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    }
                }
                .catch { err ->
                    val firestoreError = generateSequence(err) { it.cause }
                        .filterIsInstance<com.google.firebase.firestore.FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && err is CancellationException) throw err
                    val exceptionToLog = firestoreError ?: (err as? Exception)
                    if (exceptionToLog != null) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, COL_FEATURE_REQUESTS)
                    }
                    emit(emptyList())
                }
        }.getOrElse { flowOf(emptyList()) }
    }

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
        var docPath = COL_SUPPORT_TICKETS
        return try {
            val uid = requireUserId()
            val ticketId = "tk_${UUID.randomUUID().toString().replace("-", "").take(12)}"
            docPath = "$COL_SUPPORT_TICKETS/$ticketId"
            val diag = if (includeDiagnostics) buildDiagnosticSummary(context) else ""
            val payload = mapOf(
                "ownerId" to uid,
                "subject" to cleanSubject,
                "category" to category.code,
                "description" to cleanDesc,
                "includeDiagnostics" to includeDiagnostics,
                "diagnosticSummary" to diag.take(1000),
                "attachmentName" to attachmentName.trim().take(160),
                "status" to "OPEN",
                "latestResponse" to "",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            getFirestore().collection(COL_SUPPORT_TICKETS).document(ticketId).set(payload).await()
            Result.success(ticketId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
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
        var docPath = COL_FEATURE_REQUESTS
        return try {
            val uid = requireUserId()
            val fingerprint = computeFeatureFingerprint(uid, cleanTitle)
            if (isDuplicateLocalFingerprint(fingerprint)) {
                return Result.failure(
                    IllegalStateException("You have already submitted a feature request with this title.")
                )
            }
            val docId = "fr_${fingerprint.take(24)}"
            docPath = "$COL_FEATURE_REQUESTS/$docId"
            val docRef = getFirestore().collection(COL_FEATURE_REQUESTS).document(docId)
            val existing = runCatching { docRef.get().await() }.getOrNull()
            if (existing != null && existing.exists()) {
                markLocalFingerprintSubmitted(fingerprint)
                return Result.failure(
                    IllegalStateException("This feature request was already submitted and is tracked in your account.")
                )
            }
            val payload = mapOf(
                "ownerId" to uid,
                "title" to cleanTitle,
                "category" to category.code,
                "description" to cleanDesc,
                "attachmentName" to attachmentName.trim().take(160),
                "fingerprint" to fingerprint,
                "status" to "SUBMITTED",
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            markLocalFingerprintSubmitted(fingerprint)
            Result.success(docId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    fun isDuplicateLocalFingerprint(fingerprint: String): Boolean {
        val existing = prefs.getStringSet(KEY_FINGERPRINTS, emptySet()) ?: emptySet()
        return fingerprint in existing
    }

    fun markLocalFingerprintSubmitted(fingerprint: String) {
        val updated = (prefs.getStringSet(KEY_FINGERPRINTS, emptySet()) ?: emptySet()) + fingerprint
        prefs.edit().putStringSet(KEY_FINGERPRINTS, updated).apply()
    }

    companion object {
        private const val TAG = "SupportRepository"
        const val COL_SUPPORT_TICKETS = "support_tickets"
        const val COL_FEATURE_REQUESTS = "feature_requests"
        private const val KEY_FINGERPRINTS = "submitted_feature_fingerprints"

        fun computeFeatureFingerprint(userId: String, title: String): String {
            val normalized = "${userId.trim().lowercase()}::${title.trim().lowercase().replace(Regex("\\s+"), " ")}"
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
