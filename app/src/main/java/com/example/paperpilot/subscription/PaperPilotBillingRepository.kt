package com.example.paperpilot.subscription

import android.app.Activity
import android.content.Context
import android.util.Log
import com.android.billingclient.api.BillingClient
import com.android.billingclient.api.BillingClientStateListener
import com.android.billingclient.api.BillingFlowParams
import com.android.billingclient.api.BillingResult
import com.android.billingclient.api.PendingPurchasesParams
import com.android.billingclient.api.ProductDetails
import com.android.billingclient.api.Purchase
import com.android.billingclient.api.PurchasesUpdatedListener
import com.android.billingclient.api.QueryProductDetailsParams
import com.android.billingclient.api.QueryPurchasesParams
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import java.security.MessageDigest
import kotlin.coroutines.resume

/**
 * Normalized purchase event emitted by Google Play Billing (or a test double).
 */
data class PlayPurchaseSnapshot(
    val productId: String,
    val purchaseToken: String,
    val orderId: String?,
    val isPurchased: Boolean,
    val isPending: Boolean,
    val isAcknowledged: Boolean,
    val isAutoRenewing: Boolean,
    val purchaseTimeMillis: Long
)

sealed interface PlayBillingUpdateEvent {
    data class PurchasesReceived(val purchases: List<PlayPurchaseSnapshot>) : PlayBillingUpdateEvent
    data object UserCancelled : PlayBillingUpdateEvent
    data class PaymentFailed(val responseCode: Int, val message: String) : PlayBillingUpdateEvent
    data object AlreadyOwned : PlayBillingUpdateEvent
}

interface PlayBillingGateway {
    fun setUpdateListener(listener: (PlayBillingUpdateEvent) -> Unit)
    suspend fun ensureConnected(): Result<Unit>
    suspend fun querySubscriptionOffers(): Result<List<PlayOfferCandidate>>
    suspend fun queryActiveSubscriptions(): Result<List<PlayPurchaseSnapshot>>
    fun launchPurchaseFlow(
        activity: Activity,
        plan: SubscriptionPlanUiModel,
        obfuscatedAccountId: String?
    ): Result<Unit>
    fun endConnection()
}

/**
 * Official Google Play Billing Library v7 gateway.
 * - Fetches live localized subscription ProductDetails, base plans, offers, and free trials.
 * - Launches Google Play purchase sheet (never simulates purchase success).
 * - Emits purchase tokens to [PaperPilotSubscriptionController] for mandatory server verification.
 */
class GooglePlayBillingGateway(private val appContext: Context) : PlayBillingGateway {

    private var updateListener: ((PlayBillingUpdateEvent) -> Unit)? = null
    private var cachedProductDetails: Map<String, ProductDetails> = emptyMap()

    private val purchasesUpdatedListener = PurchasesUpdatedListener { billingResult, purchases ->
        when (billingResult.responseCode) {
            BillingClient.BillingResponseCode.OK -> {
                val mapped = purchases.orEmpty().map { it.toSnapshot() }
                updateListener?.invoke(PlayBillingUpdateEvent.PurchasesReceived(mapped))
            }
            BillingClient.BillingResponseCode.USER_CANCELED -> {
                updateListener?.invoke(PlayBillingUpdateEvent.UserCancelled)
            }
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED -> {
                updateListener?.invoke(PlayBillingUpdateEvent.AlreadyOwned)
            }
            else -> {
                updateListener?.invoke(
                    PlayBillingUpdateEvent.PaymentFailed(
                        responseCode = billingResult.responseCode,
                        message = billingResult.debugMessage.ifBlank {
                            mapBillingError(billingResult.responseCode)
                        }
                    )
                )
            }
        }
    }

    private val billingClient: BillingClient = BillingClient.newBuilder(appContext)
        .setListener(purchasesUpdatedListener)
        .enablePendingPurchases(
            PendingPurchasesParams.newBuilder()
                .enableOneTimeProducts()
                .enablePrepaidPlans()
                .build()
        )
        .build()

    override fun setUpdateListener(listener: (PlayBillingUpdateEvent) -> Unit) {
        updateListener = listener
    }

    override suspend fun ensureConnected(): Result<Unit> {
        if (billingClient.isReady) return Result.success(Unit)
        return suspendCancellableCoroutine { cont ->
            billingClient.startConnection(object : BillingClientStateListener {
                override fun onBillingSetupFinished(billingResult: BillingResult) {
                    if (!cont.isActive) return
                    if (billingResult.responseCode == BillingClient.BillingResponseCode.OK) {
                        cont.resume(Result.success(Unit))
                    } else {
                        cont.resume(
                            Result.failure(
                                IllegalStateException(
                                    mapBillingError(billingResult.responseCode)
                                )
                            )
                        )
                    }
                }

                override fun onBillingServiceDisconnected() {
                    if (cont.isActive) {
                        cont.resume(Result.failure(IllegalStateException("Google Play Billing service disconnected.")))
                    }
                }
            })
        }
    }

    override suspend fun querySubscriptionOffers(): Result<List<PlayOfferCandidate>> {
        val conn = ensureConnected()
        if (conn.isFailure) return Result.failure(conn.exceptionOrNull()!!)

        val productList = listOf(
            QueryProductDetailsParams.Product.newBuilder()
                .setProductId(SubscriptionCatalogConfig.PRODUCT_ID_PRO)
                .setProductType(BillingClient.ProductType.SUBS)
                .build()
        )
        val params = QueryProductDetailsParams.newBuilder()
            .setProductList(productList)
            .build()

        return suspendCancellableCoroutine { cont ->
            billingClient.queryProductDetailsAsync(params) { billingResult, productDetailsList ->
                if (!cont.isActive) return@queryProductDetailsAsync
                if (billingResult.responseCode != BillingClient.BillingResponseCode.OK) {
                    cont.resume(Result.failure(IllegalStateException(mapBillingError(billingResult.responseCode))))
                    return@queryProductDetailsAsync
                }

                cachedProductDetails = productDetailsList.associateBy { it.productId }
                val offers = productDetailsList.flatMap { details ->
                    details.subscriptionOfferDetails.orEmpty().map { offer ->
                        PlayOfferCandidate(
                            productId = details.productId,
                            basePlanId = offer.basePlanId,
                            offerId = offer.offerId,
                            offerToken = offer.offerToken,
                            offerTags = offer.offerTags,
                            pricingPhases = offer.pricingPhases.pricingPhaseList.map { phase ->
                                PlayPricingPhase(
                                    formattedPrice = phase.formattedPrice,
                                    priceAmountMicros = phase.priceAmountMicros,
                                    priceCurrencyCode = phase.priceCurrencyCode,
                                    billingPeriodIso = phase.billingPeriod,
                                    billingCycleCount = phase.billingCycleCount
                                )
                            }
                        )
                    }
                }
                cont.resume(Result.success(offers))
            }
        }
    }

    override suspend fun queryActiveSubscriptions(): Result<List<PlayPurchaseSnapshot>> {
        val conn = ensureConnected()
        if (conn.isFailure) return Result.failure(conn.exceptionOrNull()!!)

        val params = QueryPurchasesParams.newBuilder()
            .setProductType(BillingClient.ProductType.SUBS)
            .build()

        return suspendCancellableCoroutine { cont ->
            billingClient.queryPurchasesAsync(params) { billingResult, purchases ->
                if (!cont.isActive) return@queryPurchasesAsync
                if (billingResult.responseCode != BillingClient.BillingResponseCode.OK) {
                    cont.resume(Result.failure(IllegalStateException(mapBillingError(billingResult.responseCode))))
                    return@queryPurchasesAsync
                }
                cont.resume(Result.success(purchases.map { it.toSnapshot() }))
            }
        }
    }

    override fun launchPurchaseFlow(
        activity: Activity,
        plan: SubscriptionPlanUiModel,
        obfuscatedAccountId: String?
    ): Result<Unit> {
        if (!billingClient.isReady) {
            return Result.failure(IllegalStateException("Google Play Billing is not connected yet."))
        }
        val details = cachedProductDetails[plan.productId]
            ?: return Result.failure(
                IllegalStateException(
                    "Subscription product '${plan.productId}' was not returned by Google Play Console."
                )
            )
        val offerToken = plan.offerToken
            ?: return Result.failure(IllegalStateException("Missing Google Play offer token for selected plan."))

        val productParams = BillingFlowParams.ProductDetailsParams.newBuilder()
            .setProductDetails(details)
            .setOfferToken(offerToken)
            .build()

        val flowBuilder = BillingFlowParams.newBuilder()
            .setProductDetailsParamsList(listOf(productParams))
        if (!obfuscatedAccountId.isNullOrBlank()) {
            flowBuilder.setObfuscatedAccountId(obfuscatedAccountId)
        }

        val result = billingClient.launchBillingFlow(activity, flowBuilder.build())
        return if (result.responseCode == BillingClient.BillingResponseCode.OK) {
            Result.success(Unit)
        } else {
            Result.failure(IllegalStateException(mapBillingError(result.responseCode)))
        }
    }

    override fun endConnection() {
        runCatching { billingClient.endConnection() }
    }

    private fun Purchase.toSnapshot(): PlayPurchaseSnapshot = PlayPurchaseSnapshot(
        productId = products.firstOrNull().orEmpty(),
        purchaseToken = purchaseToken,
        orderId = orderId,
        isPurchased = purchaseState == Purchase.PurchaseState.PURCHASED,
        isPending = purchaseState == Purchase.PurchaseState.PENDING,
        isAcknowledged = isAcknowledged,
        isAutoRenewing = isAutoRenewing,
        purchaseTimeMillis = purchaseTime
    )

    companion object {
        fun mapBillingError(code: Int): String = when (code) {
            BillingClient.BillingResponseCode.BILLING_UNAVAILABLE ->
                "Google Play Billing is unavailable on this device or Play Store account."
            BillingClient.BillingResponseCode.ITEM_UNAVAILABLE ->
                "This subscription plan is currently unavailable on Google Play."
            BillingClient.BillingResponseCode.NETWORK_ERROR,
            BillingClient.BillingResponseCode.SERVICE_UNAVAILABLE ->
                "Unable to reach Google Play. Check your internet connection and try again."
            BillingClient.BillingResponseCode.DEVELOPER_ERROR ->
                "Subscription product configuration mismatch in Google Play Console."
            BillingClient.BillingResponseCode.ITEM_ALREADY_OWNED ->
                "You already have an active PaperPilot Pro subscription. Tap Restore Purchases to sync."
            BillingClient.BillingResponseCode.USER_CANCELED ->
                "Purchase was cancelled before completion."
            else -> "Google Play payment could not be completed (code $code)."
        }
    }
}

data class SubscriptionUiState(
    val membership: MembershipRecord = MembershipRecord(),
    val selectedPlan: SubscriptionPlanType = SubscriptionPlanType.YEARLY,
    val yearlyPlan: SubscriptionPlanUiModel? = null,
    val monthlyPlan: SubscriptionPlanUiModel? = null,
    val isLoadingCatalog: Boolean = false,
    val isPurchaseInFlight: Boolean = false,
    val isRestoring: Boolean = false,
    val catalogUnavailableReason: String? = null,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val isVerificationBackendConfigured: Boolean = false,
    val evaluatedAtMillis: Long = 0L
) {
    private val evaluationClockMillis: Long
        get() = if (evaluatedAtMillis > 0L) evaluatedAtMillis else System.currentTimeMillis()

    val effectiveState: MembershipState
        get() = membership.effectiveState(evaluationClockMillis)

    val hasProAccess: Boolean
        get() = membership.hasProAccess(evaluationClockMillis)

    val activeSelectedPlanModel: SubscriptionPlanUiModel?
        get() = when (selectedPlan) {
            SubscriptionPlanType.YEARLY -> yearlyPlan
            SubscriptionPlanType.MONTHLY -> monthlyPlan
        }
}

/**
 * Central orchestrator for PaperPilot Pro subscriptions:
 * - Loads live Google Play Billing products, base plans, offers, and trials
 * - Launches Google Play purchase flow
 * - Sends purchase tokens to the secure verification server (NEVER unlocks locally without verification)
 * - Synchronizes verified membership state with Firestore & local DataStore
 * - Handles restore purchases, renewals, cancellations (active until expiration), expirations & revocations
 */
class PaperPilotSubscriptionController(
    private val packageName: String,
    private val billingGateway: PlayBillingGateway,
    private val verificationApi: SubscriptionVerificationApi,
    private val membershipStore: MembershipStore,
    private val idTokenProvider: suspend () -> String? = { defaultFirebaseIdToken() },
    private val nowProvider: () -> Long = { System.currentTimeMillis() },
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
) {

    private val _state = MutableStateFlow(
        SubscriptionUiState(
            isVerificationBackendConfigured = verificationApi.isConfigured
        )
    )
    val state: StateFlow<SubscriptionUiState> = _state.asStateFlow()

    private var remoteSyncJob: Job? = null
    private var currentUserId: String = ""
    private var pendingSelectedBasePlanId: String = SubscriptionCatalogConfig.BASE_PLAN_YEARLY

    init {
        billingGateway.setUpdateListener { event ->
            scope.launch { handleBillingUpdate(event) }
        }
        scope.launch {
            val cached = runCatching { membershipStore.readCached() }.getOrElse { MembershipRecord() }
            applyMembershipRecord(cached, persistLocal = false)
        }
    }

    fun selectPlan(planType: SubscriptionPlanType) {
        pendingSelectedBasePlanId = planType.basePlanId
        _state.update { it.copy(selectedPlan = planType, errorMessage = null) }
    }

    fun clearMessages() {
        _state.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    /**
     * Loads live localized prices, 50% offers (if configured/eligible), and 7-day trials
     * directly from Google Play Billing.
     */
    suspend fun refreshCatalog() {
        _state.update { it.copy(isLoadingCatalog = true, catalogUnavailableReason = null) }
        val result = billingGateway.querySubscriptionOffers()
        if (result.isFailure) {
            val reason = result.exceptionOrNull()?.localizedMessage
                ?: "Unable to fetch live subscription pricing from Google Play."
            _state.update {
                it.copy(
                    isLoadingCatalog = false,
                    yearlyPlan = null,
                    monthlyPlan = null,
                    catalogUnavailableReason = reason
                )
            }
            return
        }

        val offers = result.getOrThrow()
        val now = nowProvider()
        val yearly = PlayPricingCalculator.buildPlanFromPlayOffers(SubscriptionPlanType.YEARLY, offers, now)
        val monthly = PlayPricingCalculator.buildPlanFromPlayOffers(SubscriptionPlanType.MONTHLY, offers, now)

        val missingReason = if (yearly == null && monthly == null) {
            "No active subscription plans were returned by Google Play for '${SubscriptionCatalogConfig.PRODUCT_ID_PRO}'. " +
                "Verify the product ID and base plans in Google Play Console."
        } else {
            null
        }

        _state.update {
            it.copy(
                isLoadingCatalog = false,
                yearlyPlan = yearly,
                monthlyPlan = monthly,
                catalogUnavailableReason = missingReason
            )
        }
    }

    /**
     * Starts Google Play Billing purchase flow for the currently selected plan.
     * NEVER unlocks Pro on button click — waits for Play purchase token + server verification.
     */
    fun startPurchase(activity: Activity, planType: SubscriptionPlanType = _state.value.selectedPlan): Result<Unit> {
        selectPlan(planType)
        val plan = when (planType) {
            SubscriptionPlanType.YEARLY -> _state.value.yearlyPlan
            SubscriptionPlanType.MONTHLY -> _state.value.monthlyPlan
        }
        if (plan == null || !plan.isLivePlayCatalog || plan.offerToken.isNullOrBlank()) {
            val msg = _state.value.catalogUnavailableReason
                ?: "Live Google Play pricing is required before starting a purchase. Tap Refresh Pricing when connected to Google Play."
            _state.update { it.copy(errorMessage = msg) }
            return Result.failure(IllegalStateException(msg))
        }

        _state.update { it.copy(isPurchaseInFlight = true, errorMessage = null, statusMessage = null) }
        val obfuscatedAccount = currentUserId.takeIf { it.isNotBlank() }?.let(::sha256Short)
        val launchRes = billingGateway.launchPurchaseFlow(activity, plan, obfuscatedAccount)
        if (launchRes.isFailure) {
            val msg = launchRes.exceptionOrNull()?.localizedMessage ?: "Unable to open Google Play checkout."
            _state.update { it.copy(isPurchaseInFlight = false, errorMessage = msg) }
        }
        return launchRes
    }

    /**
     * Restores active Google Play subscriptions by querying Google Play and verifying
     * every active token with the backend server.
     */
    suspend fun restorePurchases(): Result<MembershipRecord> {
        _state.update { it.copy(isRestoring = true, errorMessage = null, statusMessage = null) }
        val playPurchasesRes = billingGateway.queryActiveSubscriptions()
        if (playPurchasesRes.isFailure) {
            val err = playPurchasesRes.exceptionOrNull()!!
            _state.update {
                it.copy(
                    isRestoring = false,
                    errorMessage = err.localizedMessage ?: "Unable to query Google Play purchases."
                )
            }
            return Result.failure(err)
        }

        val purchases = playPurchasesRes.getOrThrow()
        val idToken = runCatching { idTokenProvider() }.getOrNull()

        if (purchases.isEmpty()) {
            // Also check account-level cloud entitlement (multi-device sign-in sync)
            if (!idToken.isNullOrBlank() && verificationApi.isConfigured) {
                val cloudStatus = verificationApi.fetchMembershipStatus(idToken)
                if (cloudStatus.isSuccess) {
                    val rec = cloudStatus.getOrThrow()
                    applyMembershipRecord(rec, persistLocal = true)
                    val msg = if (rec.hasProAccess(nowProvider())) {
                        "PaperPilot Pro restored from your account."
                    } else {
                        "No active PaperPilot Pro subscription was found for this Google Play account."
                    }
                    _state.update { it.copy(isRestoring = false, statusMessage = msg) }
                    return Result.success(rec)
                }
            }
            val current = _state.value.membership
            val updated = if (current.hasProAccess(nowProvider())) {
                // Re-validate expiration if no active Play purchase returned
                current.copy(
                    status = MembershipState.PRO_EXPIRED.name,
                    autoRenewing = false,
                    lastSyncedAtMillis = nowProvider()
                )
            } else {
                current.copy(lastSyncedAtMillis = nowProvider())
            }
            applyMembershipRecord(updated, persistLocal = true)
            _state.update {
                it.copy(
                    isRestoring = false,
                    statusMessage = "No active PaperPilot Pro subscription found on Google Play."
                )
            }
            return Result.success(updated)
        }

        val pending = purchases.firstOrNull { it.isPending }
        if (pending != null && purchases.none { it.isPurchased }) {
            val pendingRec = _state.value.membership.copy(
                productId = pending.productId,
                status = MembershipState.PAYMENT_PENDING.name,
                lastSyncedAtMillis = nowProvider()
            )
            applyMembershipRecord(pendingRec, persistLocal = true)
            _state.update {
                it.copy(
                    isRestoring = false,
                    statusMessage = "Your Google Play payment is pending confirmation. Pro unlocks automatically once completed."
                )
            }
            return Result.success(pendingRec)
        }

        val payloads = purchases.filter { it.isPurchased }.map { p ->
            PurchaseVerificationPayload(
                packageName = packageName,
                productId = p.productId.ifBlank { SubscriptionCatalogConfig.PRODUCT_ID_PRO },
                basePlanId = inferBasePlanId(p.productId),
                purchaseToken = p.purchaseToken,
                orderId = p.orderId
            )
        }

        val verifyRes = verificationApi.restorePurchases(packageName, payloads, idToken)
        return if (verifyRes.isSuccess) {
            val verified = verifyRes.getOrThrow()
            applyMembershipRecord(verified, persistLocal = true)
            val msg = when (verified.effectiveState(nowProvider())) {
                MembershipState.PRO_ACTIVE -> "PaperPilot Pro restored and verified."
                MembershipState.PRO_CANCELLED -> "PaperPilot Pro restored (cancelled renewal; active until ${PlayPricingCalculator.formatDateLabel(verified.expirationTimeMillis)})."
                MembershipState.PRO_EXPIRED -> "Your previous PaperPilot Pro subscription has expired."
                else -> "Subscription status synchronized."
            }
            _state.update { it.copy(isRestoring = false, statusMessage = msg, errorMessage = null) }
            Result.success(verified)
        } else {
            val err = verifyRes.exceptionOrNull()!!
            _state.update {
                it.copy(
                    isRestoring = false,
                    errorMessage = err.localizedMessage ?: "Restore verification failed."
                )
            }
            Result.failure(err)
        }
    }

    /**
     * Binds/unbinds authenticated user ID to synchronize verified membership across devices
     * via Firestore `/memberships/{userId}` and the backend status API.
     */
    fun onAuthUserChanged(userId: String?) {
        val cleanUid = userId.orEmpty()
        if (cleanUid == currentUserId && remoteSyncJob?.isActive == true) return
        currentUserId = cleanUid
        remoteSyncJob?.cancel()

        if (cleanUid.isBlank()) {
            // Guest mode: retain local device verification check, stop remote Firestore listener
            evaluateExpiration()
            return
        }

        remoteSyncJob = scope.launch {
            // 1. Real-time Firestore listener for verified server-written membership
            launch {
                membershipStore.observeRemoteMembership(cleanUid).collect { remoteRecord ->
                    if (remoteRecord != null) {
                        applyMembershipRecord(remoteRecord, persistLocal = true)
                    }
                }
            }
            // 2. Refresh status from verification backend if configured
            if (verificationApi.isConfigured) {
                val idToken = runCatching { idTokenProvider() }.getOrNull()
                if (!idToken.isNullOrBlank()) {
                    verificationApi.fetchMembershipStatus(idToken).onSuccess { remote ->
                        applyMembershipRecord(remote, persistLocal = true)
                    }
                }
            }
        }
    }

    /**
     * Re-evaluates subscription expiration against current wall clock.
     * Automatically transitions expired active/cancelled subscriptions to PRO_EXPIRED
     * without deleting any user PDF files or data.
     */
    fun evaluateExpiration() {
        val now = nowProvider()
        val current = _state.value.membership
        val effective = current.effectiveState(now)
        if (effective.name != current.status) {
            val expiredRecord = current.copy(
                status = effective.name,
                autoRenewing = false,
                lastSyncedAtMillis = now
            )
            scope.launch { applyMembershipRecord(expiredRecord, persistLocal = true) }
        } else {
            _state.update { it.copy(evaluatedAtMillis = now) }
        }
    }

    /**
     * Applies a verified server-side RTDN / status update directly (used by sync & tests).
     */
    suspend fun applyVerifiedServerUpdate(record: MembershipRecord) {
        applyMembershipRecord(record, persistLocal = true)
    }

    internal suspend fun handleBillingUpdate(event: PlayBillingUpdateEvent) {
        when (event) {
            PlayBillingUpdateEvent.UserCancelled -> {
                _state.update {
                    it.copy(
                        isPurchaseInFlight = false,
                        statusMessage = "Purchase cancelled. You were not charged.",
                        errorMessage = null
                    )
                }
            }
            PlayBillingUpdateEvent.AlreadyOwned -> {
                _state.update { it.copy(isPurchaseInFlight = false) }
                restorePurchases()
            }
            is PlayBillingUpdateEvent.PaymentFailed -> {
                val failedRecord = _state.value.membership.let { existing ->
                    if (existing.hasProAccess(nowProvider())) existing
                    else existing.copy(
                        status = MembershipState.PAYMENT_FAILED.name,
                        lastErrorMessage = event.message,
                        lastSyncedAtMillis = nowProvider()
                    )
                }
                applyMembershipRecord(failedRecord, persistLocal = true)
                _state.update {
                    it.copy(
                        isPurchaseInFlight = false,
                        errorMessage = event.message
                    )
                }
            }
            is PlayBillingUpdateEvent.PurchasesReceived -> {
                val purchases = event.purchases
                val pending = purchases.firstOrNull { it.isPending }
                val completed = purchases.firstOrNull { it.isPurchased }

                if (completed == null && pending != null) {
                    val pendingRecord = _state.value.membership.copy(
                        userId = currentUserId,
                        productId = pending.productId,
                        basePlanId = pendingSelectedBasePlanId,
                        status = MembershipState.PAYMENT_PENDING.name,
                        purchaseTimeMillis = pending.purchaseTimeMillis,
                        lastSyncedAtMillis = nowProvider()
                    )
                    applyMembershipRecord(pendingRecord, persistLocal = true)
                    _state.update {
                        it.copy(
                            isPurchaseInFlight = false,
                            statusMessage = "Payment pending in Google Play. PaperPilot Pro will unlock automatically once payment clears.",
                            errorMessage = null
                        )
                    }
                    return
                }

                if (completed == null) {
                    _state.update { it.copy(isPurchaseInFlight = false) }
                    return
                }

                // Mandatory secure server verification before unlocking Pro
                val payload = PurchaseVerificationPayload(
                    packageName = packageName,
                    productId = completed.productId.ifBlank { SubscriptionCatalogConfig.PRODUCT_ID_PRO },
                    basePlanId = pendingSelectedBasePlanId,
                    purchaseToken = completed.purchaseToken,
                    orderId = completed.orderId
                )
                val idToken = runCatching { idTokenProvider() }.getOrNull()
                val verifyRes = verificationApi.verifyPurchase(payload, idToken)
                if (verifyRes.isSuccess) {
                    val verified = verifyRes.getOrThrow()
                    applyMembershipRecord(verified, persistLocal = true)
                    _state.update {
                        it.copy(
                            isPurchaseInFlight = false,
                            statusMessage = if (verified.inFreeTrial) {
                                "Your 7-day PaperPilot Pro free trial is active!"
                            } else {
                                "Welcome to PaperPilot Pro! All premium PDF & AI tools are now unlocked."
                            },
                            errorMessage = null
                        )
                    }
                } else {
                    val errMsg = verifyRes.exceptionOrNull()?.localizedMessage
                        ?: "Server verification failed. Pro access remains locked until verified."
                    val failedRec = _state.value.membership.let { existing ->
                        if (existing.hasProAccess(nowProvider())) existing
                        else existing.copy(
                            status = MembershipState.PAYMENT_FAILED.name,
                            lastErrorMessage = errMsg,
                            lastSyncedAtMillis = nowProvider()
                        )
                    }
                    applyMembershipRecord(failedRec, persistLocal = true)
                    _state.update {
                        it.copy(
                            isPurchaseInFlight = false,
                            errorMessage = errMsg
                        )
                    }
                }
            }
        }
    }

    private suspend fun applyMembershipRecord(record: MembershipRecord, persistLocal: Boolean) {
        val now = nowProvider()
        val normalizedState = record.effectiveState(now)
        val normalized = record.copy(
            status = normalizedState.name,
            autoRenewing = if (normalizedState == MembershipState.PRO_EXPIRED) false else record.autoRenewing
        )
        _state.update { it.copy(membership = normalized, evaluatedAtMillis = now) }
        if (persistLocal) {
            runCatching { membershipStore.saveCached(normalized) }
        }
    }

    private fun inferBasePlanId(productId: String): String {
        return when {
            productId.contains("month", ignoreCase = true) -> SubscriptionCatalogConfig.BASE_PLAN_MONTHLY
            productId.contains("year", ignoreCase = true) -> SubscriptionCatalogConfig.BASE_PLAN_YEARLY
            else -> pendingSelectedBasePlanId
        }
    }

    fun shutdown() {
        remoteSyncJob?.cancel()
        billingGateway.endConnection()
    }

    companion object {
        private const val TAG = "PaperPilotBilling"

        fun sha256Short(input: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
            return digest.take(16).joinToString("") { "%02x".format(it) }
        }

        private suspend fun defaultFirebaseIdToken(): String? {
            return try {
                FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()?.token
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.d(TAG, "No Firebase ID token available (Guest Mode or offline): ${e.localizedMessage}")
                null
            }
        }
    }
}
