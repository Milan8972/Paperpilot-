package com.example.paperpilot.subscription

import android.content.Context
import android.util.Log
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.R
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

private val Context.paperPilotMembershipStore: DataStore<Preferences> by preferencesDataStore(
    name = "paperpilot_membership_cache"
)

interface MembershipStore {
    val cachedMembershipFlow: Flow<MembershipRecord>
    suspend fun readCached(): MembershipRecord
    suspend fun saveCached(record: MembershipRecord)
    suspend fun clearCached()
    fun observeRemoteMembership(userId: String): Flow<MembershipRecord?>
}

/**
 * Persists verified membership snapshots locally (surviving app restarts) and
 * listens to read-only server-verified Firestore records (`/memberships/{userId}`)
 * using the named database from `R.string.firestore_database_id`.
 */
class AndroidMembershipStore(private val appContext: Context) : MembershipStore {

    private object Keys {
        val USER_ID = stringPreferencesKey("membership_user_id")
        val TOKEN_HASH = stringPreferencesKey("membership_token_hash")
        val PRODUCT_ID = stringPreferencesKey("membership_product_id")
        val BASE_PLAN_ID = stringPreferencesKey("membership_base_plan_id")
        val STATUS = stringPreferencesKey("membership_status")
        val PURCHASE_TIME = longPreferencesKey("membership_purchase_time")
        val EXPIRATION_TIME = longPreferencesKey("membership_expiration_time")
        val AUTO_RENEWING = booleanPreferencesKey("membership_auto_renewing")
        val IN_FREE_TRIAL = booleanPreferencesKey("membership_in_free_trial")
        val VERIFIED_AT = longPreferencesKey("membership_verified_at")
        val LAST_SYNCED_AT = longPreferencesKey("membership_last_synced_at")
        val LAST_ERROR = stringPreferencesKey("membership_last_error")
    }

    override val cachedMembershipFlow: Flow<MembershipRecord> =
        appContext.paperPilotMembershipStore.data.map { prefs ->
            MembershipRecord(
                userId = prefs[Keys.USER_ID] ?: "",
                purchaseTokenHash = prefs[Keys.TOKEN_HASH] ?: "",
                productId = prefs[Keys.PRODUCT_ID] ?: "",
                basePlanId = prefs[Keys.BASE_PLAN_ID] ?: "",
                status = MembershipState.fromRaw(prefs[Keys.STATUS]).name,
                purchaseTimeMillis = prefs[Keys.PURCHASE_TIME] ?: 0L,
                expirationTimeMillis = prefs[Keys.EXPIRATION_TIME] ?: 0L,
                autoRenewing = prefs[Keys.AUTO_RENEWING] ?: false,
                inFreeTrial = prefs[Keys.IN_FREE_TRIAL] ?: false,
                verifiedAtMillis = prefs[Keys.VERIFIED_AT] ?: 0L,
                lastSyncedAtMillis = prefs[Keys.LAST_SYNCED_AT] ?: 0L,
                lastErrorMessage = prefs[Keys.LAST_ERROR] ?: ""
            )
        }

    override suspend fun readCached(): MembershipRecord = cachedMembershipFlow.first()

    override suspend fun saveCached(record: MembershipRecord) {
        appContext.paperPilotMembershipStore.edit { prefs ->
            prefs[Keys.USER_ID] = record.userId
            prefs[Keys.TOKEN_HASH] = record.purchaseTokenHash
            prefs[Keys.PRODUCT_ID] = record.productId
            prefs[Keys.BASE_PLAN_ID] = record.basePlanId
            prefs[Keys.STATUS] = record.status
            prefs[Keys.PURCHASE_TIME] = record.purchaseTimeMillis
            prefs[Keys.EXPIRATION_TIME] = record.expirationTimeMillis
            prefs[Keys.AUTO_RENEWING] = record.autoRenewing
            prefs[Keys.IN_FREE_TRIAL] = record.inFreeTrial
            prefs[Keys.VERIFIED_AT] = record.verifiedAtMillis
            prefs[Keys.LAST_SYNCED_AT] = record.lastSyncedAtMillis
            prefs[Keys.LAST_ERROR] = record.lastErrorMessage
        }
    }

    override suspend fun clearCached() {
        appContext.paperPilotMembershipStore.edit { it.clear() }
    }

    /**
     * Real-time read-only listener on `/memberships/{userId}` using the custom named database
     * (`R.string.firestore_database_id`). Only active when [userId] is authenticated and non-blank.
     */
    override fun observeRemoteMembership(userId: String): Flow<MembershipRecord?> {
        if (userId.isBlank()) return flowOf(null)
        val firestore = resolveFirestore() ?: return flowOf(null)

        return callbackFlow {
            val docRef = firestore.collection(COLLECTION_MEMBERSHIPS).document(userId)
            val registration = docRef.addSnapshotListener { snapshot, error ->
                if (error != null) {
                    logStructuredFirestoreError(error, "get", "$COLLECTION_MEMBERSHIPS/$userId")
                    return@addSnapshotListener
                }
                if (snapshot != null && snapshot.exists()) {
                    trySend(snapshot.toMembershipRecord(userId))
                } else {
                    trySend(null)
                }
            }
            awaitClose { registration.remove() }
        }
    }

    private fun resolveFirestore(): FirebaseFirestore? {
        return try {
            val dbId = appContext.getString(R.string.firestore_database_id)
            if (dbId.isBlank()) return null
            FirebaseFirestore.getInstance(dbId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Firestore named instance unavailable: ${e.localizedMessage}")
            null
        }
    }

    private fun DocumentSnapshot.toMembershipRecord(userId: String): MembershipRecord {
        return MembershipRecord(
            userId = getString("userId") ?: userId,
            purchaseTokenHash = getString("purchaseTokenHash").orEmpty(),
            productId = getString("productId").orEmpty(),
            basePlanId = getString("basePlanId").orEmpty(),
            status = MembershipState.fromRaw(getString("status")).name,
            purchaseTimeMillis = (get("purchaseTimeMillis") as? Number)?.toLong() ?: 0L,
            expirationTimeMillis = (get("expirationTimeMillis") as? Number)?.toLong() ?: 0L,
            autoRenewing = getBoolean("autoRenewing") ?: false,
            inFreeTrial = getBoolean("inFreeTrial") ?: false,
            verifiedAtMillis = (get("verifiedAtMillis") as? Number)?.toLong() ?: 0L,
            lastSyncedAtMillis = (get("lastSyncedAtMillis") as? Number)?.toLong() ?: System.currentTimeMillis(),
            lastErrorMessage = getString("lastErrorMessage").orEmpty()
        )
    }

    private fun logStructuredFirestoreError(
        error: FirebaseFirestoreException,
        operation: String,
        path: String
    ) {
        Log.e(
            TAG,
            """{"operation":"$operation","path":"$path","code":"${error.code}","message":"${error.localizedMessage}"}"""
        )
    }

    companion object {
        private const val TAG = "PaperPilotMembership"
        const val COLLECTION_MEMBERSHIPS = "memberships"
    }
}
