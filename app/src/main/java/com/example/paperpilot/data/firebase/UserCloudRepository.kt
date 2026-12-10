package com.example.paperpilot.data.firebase

import android.content.Context
import androidx.annotation.Keep
import com.example.R
import com.example.paperpilot.auth.PaperPilotUser
import com.example.paperpilot.data.local.LocalDocumentEntity
import com.example.paperpilot.data.local.UserPreferences
import com.google.firebase.FirebaseApp
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.ServerTimestamp
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.security.MessageDigest
import java.util.UUID

@Keep
@IgnoreExtraProperties
data class CloudUserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val photoUrl: String? = null,
    val provider: String = "google.com",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val lastLoginAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudUserSettings(
    @DocumentId val id: String = "",
    val themeMode: String = "SYSTEM",
    val appLanguage: String = "English",
    val defaultReaderMode: String = "CONTINUOUS",
    val ocrLanguage: String = "Latin / English",
    val scanQuality: String = "High",
    val compressionQuality: String = "Medium",
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudDocumentMetadata(
    @DocumentId val id: String = "",
    val title: String = "",
    val pageCount: Int = 1,
    val fileSizeBytes: Long = 0L,
    val starred: Boolean = false,
    val encrypted: Boolean = false,
    val ocrProcessed: Boolean = false,
    @ServerTimestamp val lastOpenedAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudToolActivity(
    @DocumentId val id: String = "",
    val toolId: String = "",
    val documentName: String = "",
    val succeeded: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null
)

/**
 * Private per-user Cloud Firestore repository for Mr PaperPilot:
 * - `users/{uid}` (profile metadata)
 * - `users/{uid}/settings/preferences` (theme/language/reader preferences)
 * - `users/{uid}/documents/{docId}` (PDF document metadata ONLY — zero binary PDFs)
 * - `users/{uid}/activity/{activityId}` (recent tool usage history)
 *
 * Always targets the named PaperPilot Firestore database (`R.string.firestore_database_id`),
 * strictly requires a verified Firebase Auth UID, and logs every failure via [handleFirestoreError].
 */
class UserCloudRepository(private val context: Context) {

    private fun getFirestoreOrNull(): FirebaseFirestore? {
        return runCatching {
            val appCtx = context.applicationContext
            if (FirebaseApp.getApps(appCtx).isEmpty()) {
                FirebaseApp.initializeApp(appCtx)
            }
            if (FirebaseApp.getApps(appCtx).isEmpty()) return@runCatching null
            val dbId = appCtx.getString(R.string.firestore_database_id)
            FirebaseFirestore.getInstance(dbId)
        }.getOrNull()
    }

    private fun currentVerifiedUid(): String? {
        return runCatching {
            val appCtx = context.applicationContext
            if (FirebaseApp.getApps(appCtx).isEmpty()) return@runCatching null
            FirebaseAuth.getInstance().currentUser?.uid?.takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    suspend fun syncUserProfileOnLogin(user: PaperPilotUser): Result<Unit> {
        val uid = currentVerifiedUid()
            ?: return Result.failure(IllegalStateException("User must be signed in with Firebase before syncing profile."))
        if (uid != user.uid) {
            return Result.failure(IllegalStateException("Authenticated UID mismatch."))
        }
        val db = getFirestoreOrNull()
            ?: return Result.failure(IllegalStateException("Firebase Firestore is not configured in this build."))
        val path = "users/$uid"
        return try {
            val docRef = db.collection("users").document(uid)
            val snap = docRef.get().await()
            val cleanName = user.displayName.trim().ifBlank { "Mr PaperPilot User" }.take(80)
            val cleanEmail = user.email.trim().take(160)
            val cleanPhoto = user.photoUrl?.trim()?.takeIf { it.isNotBlank() }?.take(500)
            if (snap.exists()) {
                val updatePayload = buildMap<String, Any> {
                    put("displayName", cleanName)
                    put("email", cleanEmail)
                    if (cleanPhoto != null) put("photoUrl", cleanPhoto)
                    put("lastLoginAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                docRef.update(updatePayload).await()
            } else {
                val createPayload = buildMap<String, Any> {
                    put("userId", uid)
                    put("displayName", cleanName)
                    put("email", cleanEmail)
                    if (cleanPhoto != null) put("photoUrl", cleanPhoto)
                    put("provider", "google.com")
                    put("createdAt", FieldValue.serverTimestamp())
                    put("lastLoginAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                docRef.set(createPayload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun updateDisplayName(newName: String): Result<Unit> {
        val uid = currentVerifiedUid()
            ?: return Result.failure(IllegalStateException("Sign in required."))
        val db = getFirestoreOrNull()
            ?: return Result.failure(IllegalStateException("Firestore unavailable."))
        val cleanName = newName.trim().take(80)
        if (cleanName.isEmpty()) return Result.failure(IllegalArgumentException("Display name cannot be blank."))
        val path = "users/$uid"
        return try {
            val docRef = db.collection("users").document(uid)
            val snap = docRef.get().await()
            if (snap.exists()) {
                docRef.update(
                    mapOf(
                        "displayName" to cleanName,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun syncUserSettings(prefs: UserPreferences): Result<Unit> {
        val uid = currentVerifiedUid() ?: return Result.success(Unit)
        val db = getFirestoreOrNull() ?: return Result.success(Unit)
        val path = "users/$uid/settings/preferences"
        return try {
            val payload = mapOf(
                "themeMode" to prefs.themeMode.name.take(32),
                "appLanguage" to prefs.appLanguage.trim().ifBlank { "English" }.take(40),
                "defaultReaderMode" to prefs.defaultReaderMode.name.take(32),
                "ocrLanguage" to prefs.defaultOcrLanguage.trim().ifBlank { "English" }.take(60),
                "scanQuality" to prefs.defaultScanQuality.trim().ifBlank { "High" }.take(32),
                "compressionQuality" to prefs.defaultCompressionQuality.trim().ifBlank { "Balanced" }.take(32),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("users").document(uid)
                .collection("settings").document("preferences")
                .set(payload)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    /**
     * Syncs ONLY lightweight PDF metadata (never raw binary bytes) for an authenticated user.
     */
    suspend fun syncDocumentMetadata(doc: LocalDocumentEntity): Result<Unit> {
        val uid = currentVerifiedUid() ?: return Result.success(Unit)
        val db = getFirestoreOrNull() ?: return Result.success(Unit)
        val docId = documentMetadataId(doc.filePath)
        val path = "users/$uid/documents/$docId"
        return try {
            val payload = mapOf(
                "title" to doc.displayName.trim().ifBlank { "Untitled.pdf" }.take(160),
                "pageCount" to doc.pageCount.coerceIn(1, 10000),
                "fileSizeBytes" to doc.fileSizeBytes.coerceAtLeast(0L),
                "starred" to doc.starred,
                "encrypted" to doc.encrypted,
                "ocrProcessed" to doc.ocrProcessed,
                "lastOpenedAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            db.collection("users").document(uid)
                .collection("documents").document(docId)
                .set(payload)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteDocumentMetadata(filePath: String): Result<Unit> {
        val uid = currentVerifiedUid() ?: return Result.success(Unit)
        val db = getFirestoreOrNull() ?: return Result.success(Unit)
        val docId = documentMetadataId(filePath)
        val path = "users/$uid/documents/$docId"
        return try {
            db.collection("users").document(uid)
                .collection("documents").document(docId)
                .delete()
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    suspend fun logToolActivity(toolId: String, documentName: String, succeeded: Boolean): Result<Unit> {
        val uid = currentVerifiedUid() ?: return Result.success(Unit)
        val db = getFirestoreOrNull() ?: return Result.success(Unit)
        val activityId = "act_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val path = "users/$uid/activity/$activityId"
        return try {
            val payload = mapOf(
                "toolId" to toolId.trim().ifBlank { "UNKNOWN" }.take(64),
                "documentName" to documentName.trim().ifBlank { "Workspace" }.take(160),
                "succeeded" to succeeded,
                "createdAt" to FieldValue.serverTimestamp()
            )
            db.collection("users").document(uid)
                .collection("activity").document(activityId)
                .set(payload)
                .await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    fun observeUserDocumentsMetadata(userId: String?): Flow<List<CloudDocumentMetadata>> {
        if (userId.isNullOrBlank()) return flowOf(emptyList())
        val db = getFirestoreOrNull() ?: return flowOf(emptyList())
        val path = "users/$userId/documents"
        return db.collection("users").document(userId).collection("documents")
            .orderBy("updatedAt", Query.Direction.DESCENDING)
            .limit(100)
            .snapshots()
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    doc.toObject(CloudDocumentMetadata::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val exceptionToLog = firestoreError ?: (error as? Exception)
                if (exceptionToLog != null && currentVerifiedUid() == userId) {
                    handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                }
                emit(emptyList())
            }
    }

    fun observeRecentActivity(userId: String?): Flow<List<CloudToolActivity>> {
        if (userId.isNullOrBlank()) return flowOf(emptyList())
        val db = getFirestoreOrNull() ?: return flowOf(emptyList())
        val path = "users/$userId/activity"
        return db.collection("users").document(userId).collection("activity")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(30)
            .snapshots()
            .map { snap ->
                snap.documents.mapNotNull { doc ->
                    doc.toObject(CloudToolActivity::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                }
            }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val exceptionToLog = firestoreError ?: (error as? Exception)
                if (exceptionToLog != null && currentVerifiedUid() == userId) {
                    handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                }
                emit(emptyList())
            }
    }

    companion object {
        fun documentMetadataId(filePath: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(filePath.toByteArray(Charsets.UTF_8))
            return "doc_" + digest.take(12).joinToString("") { "%02x".format(it) }
        }
    }
}
