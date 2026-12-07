package com.example.paperpilot.subscription

import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

data class PurchaseVerificationPayload(
    val packageName: String,
    val productId: String,
    val basePlanId: String,
    val purchaseToken: String,
    val orderId: String? = null
)

/**
 * Contract for secure server-side Google Play purchase verification.
 * All verification happens over HTTPS against the PaperPilot backend which talks to
 * Google Play Developer API using server-side service account credentials (never stored in APK).
 */
interface SubscriptionVerificationApi {
    val isConfigured: Boolean

    suspend fun verifyPurchase(
        payload: PurchaseVerificationPayload,
        firebaseIdToken: String?
    ): Result<MembershipRecord>

    suspend fun restorePurchases(
        packageName: String,
        purchases: List<PurchaseVerificationPayload>,
        firebaseIdToken: String?
    ): Result<MembershipRecord>

    suspend fun fetchMembershipStatus(
        firebaseIdToken: String
    ): Result<MembershipRecord>
}

class HttpsSubscriptionVerificationClient(
    private val baseUrlProvider: () -> String = { BuildConfig.SUBSCRIPTION_API_BASE_URL },
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()
) : SubscriptionVerificationApi {

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private fun normalizedBaseUrl(): String? {
        val raw = baseUrlProvider().trim().trimEnd('/')
        if (raw.isEmpty()) return null
        if (!raw.startsWith("https://", ignoreCase = true)) {
            return null
        }
        return raw
    }

    override val isConfigured: Boolean
        get() = normalizedBaseUrl() != null

    override suspend fun verifyPurchase(
        payload: PurchaseVerificationPayload,
        firebaseIdToken: String?
    ): Result<MembershipRecord> = withContext(Dispatchers.IO) {
        val base = normalizedBaseUrl()
            ?: return@withContext Result.failure(
                IllegalStateException(
                    "Subscription verification server URL (SUBSCRIPTION_API_BASE_URL) is not configured. " +
                        "Purchases cannot be verified or unlocked until the HTTPS verification backend is deployed."
                )
            )
        if (payload.purchaseToken.isBlank() || payload.productId.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Invalid purchase verification payload."))
        }

        val bodyJson = JSONObject().apply {
            put("packageName", payload.packageName)
            put("productId", payload.productId)
            put("basePlanId", payload.basePlanId)
            put("purchaseToken", payload.purchaseToken)
            if (!payload.orderId.isNullOrBlank()) put("orderId", payload.orderId)
        }
        executeJsonPost("$base/api/subscriptions/verify", bodyJson, firebaseIdToken)
    }

    override suspend fun restorePurchases(
        packageName: String,
        purchases: List<PurchaseVerificationPayload>,
        firebaseIdToken: String?
    ): Result<MembershipRecord> = withContext(Dispatchers.IO) {
        val base = normalizedBaseUrl()
            ?: return@withContext Result.failure(
                IllegalStateException(
                    "Subscription verification server URL (SUBSCRIPTION_API_BASE_URL) is not configured."
                )
            )

        val itemsArray = JSONArray()
        purchases.forEach { item ->
            itemsArray.put(
                JSONObject().apply {
                    put("productId", item.productId)
                    put("basePlanId", item.basePlanId)
                    put("purchaseToken", item.purchaseToken)
                    if (!item.orderId.isNullOrBlank()) put("orderId", item.orderId)
                }
            )
        }
        val bodyJson = JSONObject().apply {
            put("packageName", packageName)
            put("purchases", itemsArray)
        }
        executeJsonPost("$base/api/subscriptions/restore", bodyJson, firebaseIdToken)
    }

    override suspend fun fetchMembershipStatus(
        firebaseIdToken: String
    ): Result<MembershipRecord> = withContext(Dispatchers.IO) {
        val base = normalizedBaseUrl()
            ?: return@withContext Result.failure(
                IllegalStateException("Subscription verification server URL is not configured.")
            )
        if (firebaseIdToken.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Sign in to synchronize cloud membership."))
        }
        val req = Request.Builder()
            .url("$base/api/subscriptions/status")
            .get()
            .header("Authorization", "Bearer $firebaseIdToken")
            .header("Accept", "application/json")
            .build()
        executeRequest(req)
    }

    private fun executeJsonPost(
        url: String,
        body: JSONObject,
        firebaseIdToken: String?
    ): Result<MembershipRecord> {
        val builder = Request.Builder()
            .url(url)
            .post(body.toString().toRequestBody(jsonMediaType))
            .header("Accept", "application/json")
        if (!firebaseIdToken.isNullOrBlank()) {
            builder.header("Authorization", "Bearer $firebaseIdToken")
        }
        return executeRequest(builder.build())
    }

    private fun executeRequest(request: Request): Result<MembershipRecord> {
        return try {
            httpClient.newCall(request).execute().use { response ->
                val raw = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val serverErr = runCatching {
                        JSONObject(raw).optString("error").takeIf { it.isNotBlank() }
                    }.getOrNull()
                    return Result.failure(
                        IOException(serverErr ?: "Verification server returned HTTP ${response.code}.")
                    )
                }
                val json = JSONObject(raw)
                val membershipJson = json.optJSONObject("membership") ?: json
                Result.success(parseMembershipRecord(membershipJson))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    companion object {
        fun parseMembershipRecord(json: JSONObject): MembershipRecord {
            return MembershipRecord(
                userId = json.optString("userId", ""),
                purchaseTokenHash = json.optString("purchaseTokenHash", ""),
                productId = json.optString("productId", ""),
                basePlanId = json.optString("basePlanId", ""),
                status = MembershipState.fromRaw(json.optString("status", MembershipState.FREE.name)).name,
                purchaseTimeMillis = json.optLong("purchaseTimeMillis", 0L),
                expirationTimeMillis = json.optLong("expirationTimeMillis", 0L),
                autoRenewing = json.optBoolean("autoRenewing", false),
                inFreeTrial = json.optBoolean("inFreeTrial", false),
                verifiedAtMillis = json.optLong("verifiedAtMillis", System.currentTimeMillis()),
                lastSyncedAtMillis = json.optLong("lastSyncedAtMillis", System.currentTimeMillis()),
                lastErrorMessage = json.optString("lastErrorMessage", "")
            )
        }
    }
}
