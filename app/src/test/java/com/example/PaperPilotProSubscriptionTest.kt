package com.example

import android.app.Activity
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.paperpilot.domain.model.PdfToolId
import com.example.paperpilot.engine.PdfEngineCore
import com.example.paperpilot.subscription.HttpsSubscriptionVerificationClient
import com.example.paperpilot.subscription.MembershipRecord
import com.example.paperpilot.subscription.MembershipState
import com.example.paperpilot.subscription.MembershipStore
import com.example.paperpilot.subscription.PaperPilotSubscriptionController
import com.example.paperpilot.subscription.PlayBillingGateway
import com.example.paperpilot.subscription.PlayBillingUpdateEvent
import com.example.paperpilot.subscription.PlayOfferCandidate
import com.example.paperpilot.subscription.PlayPricingCalculator
import com.example.paperpilot.subscription.PlayPricingPhase
import com.example.paperpilot.subscription.PlayPurchaseSnapshot
import com.example.paperpilot.subscription.ProFeaturePolicy
import com.example.paperpilot.subscription.PurchaseVerificationPayload
import com.example.paperpilot.subscription.SubscriptionCatalogConfig
import com.example.paperpilot.subscription.SubscriptionPlanType
import com.example.paperpilot.subscription.SubscriptionPlanUiModel
import com.example.paperpilot.subscription.SubscriptionVerificationApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/**
 * Comprehensive 20-scenario verification suite for PaperPilot Pro subscriptions,
 * Google Play Billing pricing/discounts/trials, server verification, membership lifecycle,
 * cancellation grace, expiration file preservation, restore, revocation, and multi-device sync.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PaperPilotProSubscriptionTest {

    private lateinit var context: Context
    private lateinit var activity: Activity
    private var virtualNowMs: Long = System.currentTimeMillis()

    private val dayMs = 86_400_000L

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        activity = Robolectric.buildActivity(Activity::class.java).create().get()
        virtualNowMs = System.currentTimeMillis()
    }

    // --- Test Fixtures ---

    private fun configuredPlayOffers(includeYearlyTrial: Boolean): List<PlayOfferCandidate> {
        val yearlyPhases = buildList {
            if (includeYearlyTrial) {
                add(PlayPricingPhase("Free", 0L, "INR", "P7D", 1))
            }
            add(PlayPricingPhase("₹2,950.00", 2_950_000_000L, "INR", "P1Y", 0))
        }
        return listOf(
            // Yearly base plan (original ₹5,900/year)
            PlayOfferCandidate(
                productId = SubscriptionCatalogConfig.PRODUCT_ID_PRO,
                basePlanId = SubscriptionCatalogConfig.BASE_PLAN_YEARLY,
                offerId = null,
                offerToken = "tok_yearly_base",
                pricingPhases = listOf(PlayPricingPhase("₹5,900.00", 5_900_000_000L, "INR", "P1Y", 0))
            ),
            // Yearly 50% discount offer (₹2,950/year + optional 7-day trial)
            PlayOfferCandidate(
                productId = SubscriptionCatalogConfig.PRODUCT_ID_PRO,
                basePlanId = SubscriptionCatalogConfig.BASE_PLAN_YEARLY,
                offerId = SubscriptionCatalogConfig.OFFER_YEARLY_50,
                offerToken = "tok_yearly_50",
                offerTags = if (includeYearlyTrial) listOf("trial-7d", "discount-50") else listOf("discount-50"),
                pricingPhases = yearlyPhases
            ),
            // Monthly base plan (original ₹690/month)
            PlayOfferCandidate(
                productId = SubscriptionCatalogConfig.PRODUCT_ID_PRO,
                basePlanId = SubscriptionCatalogConfig.BASE_PLAN_MONTHLY,
                offerId = null,
                offerToken = "tok_monthly_base",
                pricingPhases = listOf(PlayPricingPhase("₹690.00", 690_000_000L, "INR", "P1M", 0))
            ),
            // Monthly 50% discount offer (₹345/month)
            PlayOfferCandidate(
                productId = SubscriptionCatalogConfig.PRODUCT_ID_PRO,
                basePlanId = SubscriptionCatalogConfig.BASE_PLAN_MONTHLY,
                offerId = SubscriptionCatalogConfig.OFFER_MONTHLY_50,
                offerToken = "tok_monthly_50",
                offerTags = listOf("discount-50"),
                pricingPhases = listOf(PlayPricingPhase("₹345.00", 345_000_000L, "INR", "P1M", 0))
            )
        )
    }

    private class FakePlayBillingGateway(
        var offers: List<PlayOfferCandidate> = emptyList(),
        var activePurchases: List<PlayPurchaseSnapshot> = emptyList(),
        var failCatalog: Boolean = false
    ) : PlayBillingGateway {
        private var listener: ((PlayBillingUpdateEvent) -> Unit)? = null
        var lastLaunchedPlan: SubscriptionPlanUiModel? = null
        var lastObfuscatedAccountId: String? = null

        override fun setUpdateListener(listener: (PlayBillingUpdateEvent) -> Unit) {
            this.listener = listener
        }

        override suspend fun ensureConnected(): Result<Unit> =
            if (failCatalog) Result.failure(IllegalStateException("Play Store unavailable")) else Result.success(Unit)

        override suspend fun querySubscriptionOffers(): Result<List<PlayOfferCandidate>> =
            if (failCatalog) Result.failure(IllegalStateException("Play Store unavailable")) else Result.success(offers)

        override suspend fun queryActiveSubscriptions(): Result<List<PlayPurchaseSnapshot>> =
            Result.success(activePurchases)

        override fun launchPurchaseFlow(
            activity: Activity,
            plan: SubscriptionPlanUiModel,
            obfuscatedAccountId: String?
        ): Result<Unit> {
            lastLaunchedPlan = plan
            lastObfuscatedAccountId = obfuscatedAccountId
            return Result.success(Unit)
        }

        override fun endConnection() = Unit

        fun emit(event: PlayBillingUpdateEvent) {
            listener?.invoke(event)
        }
    }

    private class FakeVerificationBackend(
        override var isConfigured: Boolean = true,
        var verifyHandler: (PurchaseVerificationPayload, String?) -> Result<MembershipRecord>,
        var statusHandler: (String) -> Result<MembershipRecord> = { Result.success(MembershipRecord(userId = it)) }
    ) : SubscriptionVerificationApi {
        var verifyCalls = 0
        var restoreCalls = 0

        override suspend fun verifyPurchase(
            payload: PurchaseVerificationPayload,
            firebaseIdToken: String?
        ): Result<MembershipRecord> {
            verifyCalls++
            return verifyHandler(payload, firebaseIdToken)
        }

        override suspend fun restorePurchases(
            packageName: String,
            purchases: List<PurchaseVerificationPayload>,
            firebaseIdToken: String?
        ): Result<MembershipRecord> {
            restoreCalls++
            val first = purchases.firstOrNull()
                ?: return Result.success(MembershipRecord(status = MembershipState.FREE.name))
            return verifyHandler(first, firebaseIdToken)
        }

        override suspend fun fetchMembershipStatus(firebaseIdToken: String): Result<MembershipRecord> =
            statusHandler(firebaseIdToken)
    }

    private class InMemoryMembershipStore(
        initial: MembershipRecord = MembershipRecord()
    ) : MembershipStore {
        private val cached = MutableStateFlow(initial)
        val remoteByUid = mutableMapOf<String, MutableStateFlow<MembershipRecord?>>()

        override val cachedMembershipFlow: Flow<MembershipRecord> = cached.asStateFlow()
        override suspend fun readCached(): MembershipRecord = cached.value
        override suspend fun saveCached(record: MembershipRecord) {
            cached.value = record
        }

        override suspend fun clearCached() {
            cached.value = MembershipRecord()
        }

        override fun observeRemoteMembership(userId: String): Flow<MembershipRecord?> {
            return remoteByUid.getOrPut(userId) { MutableStateFlow(null) }.asStateFlow()
        }
    }

    private fun buildController(
        gateway: FakePlayBillingGateway,
        backend: SubscriptionVerificationApi,
        store: InMemoryMembershipStore,
        scope: CoroutineScope,
        idToken: String? = "fake_firebase_jwt_token"
    ): PaperPilotSubscriptionController {
        return PaperPilotSubscriptionController(
            packageName = context.packageName,
            billingGateway = gateway,
            verificationApi = backend,
            membershipStore = store,
            idTokenProvider = { idToken },
            nowProvider = { virtualNowMs },
            scope = scope
        )
    }

    // --- Scenarios 1, 2, 3: Free user opens page, 50% discount pricing rules, Monthly & Yearly selection ---

    @Test
    fun `scenarios 1 to 3 free user sees live 50 percent discounted yearly and monthly pricing and selects plans`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val gateway = FakePlayBillingGateway(offers = configuredPlayOffers(includeYearlyTrial = true))
        val backend = FakeVerificationBackend(verifyHandler = { _, _ -> Result.failure(IllegalStateException("unused")) })
        val store = InMemoryMembershipStore()
        val controller = buildController(gateway, backend, store, CoroutineScope(dispatcher))

        controller.refreshCatalog()

        val state = controller.state.value
        assertEquals(MembershipState.FREE, state.effectiveState)
        assertFalse(state.hasProAccess)

        // Yearly: ₹5,900/year strikethrough -> ₹2,950/year (50% OFF), Best Value, 7-day trial eligible
        val yearly = state.yearlyPlan
        assertNotNull(yearly)
        assertEquals("₹5,900.00/year", yearly!!.formattedOriginalPrice)
        assertEquals("₹2,950.00/year", yearly.formattedDiscountedPrice)
        assertEquals(50, yearly.discountPercent)
        assertTrue(yearly.isBestValue)
        assertTrue(yearly.hasEligibleFreeTrial)
        assertEquals(7, yearly.trialDurationDays)
        assertEquals("Start 7-Day Free Trial", yearly.ctaButtonLabel)

        // Monthly: ₹690/month strikethrough -> ₹345/month (50% OFF), no free trial
        val monthly = state.monthlyPlan
        assertNotNull(monthly)
        assertEquals("₹690.00/month", monthly!!.formattedOriginalPrice)
        assertEquals("₹345.00/month", monthly.formattedDiscountedPrice)
        assertEquals(50, monthly.discountPercent)
        assertFalse(monthly.isBestValue)
        assertFalse(monthly.hasEligibleFreeTrial)
        assertEquals("Subscribe Now", monthly.ctaButtonLabel)

        // Scenario 2: Select Monthly
        controller.selectPlan(SubscriptionPlanType.MONTHLY)
        assertEquals(SubscriptionPlanType.MONTHLY, controller.state.value.selectedPlan)
        assertEquals("Subscribe Now", controller.state.value.activeSelectedPlanModel?.ctaButtonLabel)

        // Scenario 3: Select Yearly
        controller.selectPlan(SubscriptionPlanType.YEARLY)
        assertEquals(SubscriptionPlanType.YEARLY, controller.state.value.selectedPlan)
        assertEquals("Start 7-Day Free Trial", controller.state.value.activeSelectedPlanModel?.ctaButtonLabel)

        // Verify trial is NOT advertised when Google Play does not return a trial offer
        val noTrialPlan = PlayPricingCalculator.buildPlanFromPlayOffers(
            SubscriptionPlanType.YEARLY,
            configuredPlayOffers(includeYearlyTrial = false),
            virtualNowMs
        )!!
        assertFalse(noTrialPlan.hasEligibleFreeTrial)
        assertEquals("Subscribe Now", noTrialPlan.ctaButtonLabel)

        // Verify 50% OFF is NOT shown if base plan has no discounted offer
        val baseOnlyOffers = listOf(
            PlayOfferCandidate(
                productId = SubscriptionCatalogConfig.PRODUCT_ID_PRO,
                basePlanId = SubscriptionCatalogConfig.BASE_PLAN_MONTHLY,
                offerId = null,
                offerToken = "tok_base",
                pricingPhases = listOf(PlayPricingPhase("₹690.00", 690_000_000L, "INR", "P1M", 0))
            )
        )
        val noDiscount = PlayPricingCalculator.buildPlanFromPlayOffers(SubscriptionPlanType.MONTHLY, baseOnlyOffers, virtualNowMs)!!
        assertNull(noDiscount.formattedOriginalPrice)
        assertNull(noDiscount.discountPercent)
    }

    // --- Scenarios 4, 5, 6, 10: Monthly Pro, Yearly Pro, Eligible 7-Day Free Trial, Verified Payment Success ---

    @Test
    fun `scenarios 4 5 6 10 monthly yearly and 7-day trial purchases unlock only after server verification`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val gateway = FakePlayBillingGateway(offers = configuredPlayOffers(includeYearlyTrial = true))
        val backend = FakeVerificationBackend(
            verifyHandler = { payload, _ ->
                val isYearly = payload.basePlanId == SubscriptionCatalogConfig.BASE_PLAN_YEARLY
                Result.success(
                    MembershipRecord(
                        userId = "user_milan",
                        purchaseTokenHash = PaperPilotSubscriptionController.sha256Short(payload.purchaseToken),
                        productId = payload.productId,
                        basePlanId = payload.basePlanId,
                        status = MembershipState.PRO_ACTIVE.name,
                        purchaseTimeMillis = virtualNowMs,
                        expirationTimeMillis = virtualNowMs + (if (isYearly) 365L else 30L) * dayMs,
                        autoRenewing = true,
                        inFreeTrial = isYearly && payload.purchaseToken.contains("trial"),
                        verifiedAtMillis = virtualNowMs,
                        lastSyncedAtMillis = virtualNowMs
                    )
                )
            }
        )
        val store = InMemoryMembershipStore()
        val controller = buildController(gateway, backend, store, CoroutineScope(dispatcher))
        controller.refreshCatalog()

        // Clicking Subscribe NEVER unlocks Pro prematurely
        controller.startPurchase(activity, SubscriptionPlanType.MONTHLY)
        assertTrue(controller.state.value.isPurchaseInFlight)
        assertFalse("Pro must NEVER unlock simply on clicking Subscribe", controller.state.value.hasProAccess)

        // Scenario 4 & 10: Monthly purchase verified by server
        gateway.emit(
            PlayBillingUpdateEvent.PurchasesReceived(
                listOf(
                    PlayPurchaseSnapshot(
                        productId = SubscriptionCatalogConfig.PRODUCT_ID_PRO,
                        purchaseToken = "play_tok_monthly_001",
                        orderId = "GPA.1111",
                        isPurchased = true,
                        isPending = false,
                        isAcknowledged = false,
                        isAutoRenewing = true,
                        purchaseTimeMillis = virtualNowMs
                    )
                )
            )
        )
        assertEquals(1, backend.verifyCalls)
        assertEquals(MembershipState.PRO_ACTIVE, controller.state.value.effectiveState)
        assertTrue(controller.state.value.hasProAccess)
        assertEquals(SubscriptionCatalogConfig.BASE_PLAN_MONTHLY, controller.state.value.membership.basePlanId)

        // Scenario 5 & 6: Yearly 7-day free trial purchase verified
        controller.startPurchase(activity, SubscriptionPlanType.YEARLY)
        gateway.emit(
            PlayBillingUpdateEvent.PurchasesReceived(
                listOf(
                    PlayPurchaseSnapshot(
                        productId = SubscriptionCatalogConfig.PRODUCT_ID_PRO,
                        purchaseToken = "play_tok_yearly_trial_002",
                        orderId = "GPA.2222",
                        isPurchased = true,
                        isPending = false,
                        isAcknowledged = false,
                        isAutoRenewing = true,
                        purchaseTimeMillis = virtualNowMs
                    )
                )
            )
        )
        assertEquals(2, backend.verifyCalls)
        assertTrue(controller.state.value.hasProAccess)
        assertTrue(controller.state.value.membership.inFreeTrial)
        assertEquals(SubscriptionCatalogConfig.BASE_PLAN_YEARLY, controller.state.value.membership.basePlanId)
    }

    // --- Scenarios 7, 8, 9: Cancelled Flow, Payment Pending, Payment Failed, Unconfigured Backend ---

    @Test
    fun `scenarios 7 8 9 user cancel pending payment and failed payment keep Pro locked`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val gateway = FakePlayBillingGateway(offers = configuredPlayOffers(includeYearlyTrial = false))
        val backend = FakeVerificationBackend(
            verifyHandler = { _, _ -> Result.failure(IllegalStateException("Google Play token rejected")) }
        )
        val store = InMemoryMembershipStore()
        val controller = buildController(gateway, backend, store, CoroutineScope(dispatcher))
        controller.refreshCatalog()

        // Scenario 7: User cancels Google Play checkout
        controller.startPurchase(activity, SubscriptionPlanType.YEARLY)
        gateway.emit(PlayBillingUpdateEvent.UserCancelled)
        assertFalse(controller.state.value.isPurchaseInFlight)
        assertFalse(controller.state.value.hasProAccess)
        assertEquals(MembershipState.FREE, controller.state.value.effectiveState)

        // Scenario 8: Payment Pending (e.g. cash/UPI slow clearance)
        controller.startPurchase(activity, SubscriptionPlanType.MONTHLY)
        gateway.emit(
            PlayBillingUpdateEvent.PurchasesReceived(
                listOf(
                    PlayPurchaseSnapshot(
                        productId = SubscriptionCatalogConfig.PRODUCT_ID_PRO,
                        purchaseToken = "tok_pending_1",
                        orderId = "GPA.PENDING",
                        isPurchased = false,
                        isPending = true,
                        isAcknowledged = false,
                        isAutoRenewing = false,
                        purchaseTimeMillis = virtualNowMs
                    )
                )
            )
        )
        assertEquals(MembershipState.PAYMENT_PENDING, controller.state.value.effectiveState)
        assertFalse("Pending payment must NOT unlock Pro", controller.state.value.hasProAccess)

        // Scenario 9: Payment Failed from Play Billing
        controller.startPurchase(activity, SubscriptionPlanType.MONTHLY)
        gateway.emit(PlayBillingUpdateEvent.PaymentFailed(6, "Card declined by issuer"))
        assertEquals(MembershipState.PAYMENT_FAILED, controller.state.value.effectiveState)
        assertFalse(controller.state.value.hasProAccess)
        assertNotNull(controller.state.value.errorMessage)

        // Unconfigured HTTPS client must NEVER simulate a verified Pro unlock
        val realUnconfiguredClient = HttpsSubscriptionVerificationClient(baseUrlProvider = { "" })
        assertFalse(realUnconfiguredClient.isConfigured)
        val rejectRes = realUnconfiguredClient.verifyPurchase(
            PurchaseVerificationPayload(context.packageName, SubscriptionCatalogConfig.PRODUCT_ID_PRO, SubscriptionCatalogConfig.BASE_PLAN_YEARLY, "tok_abc1234567890"),
            null
        )
        assertTrue(rejectRes.isFailure)
    }

    // --- Scenarios 11, 12, 13: App Restart, Reinstall, Restore Purchase ---

    @Test
    fun `scenarios 11 12 13 app restart preserves Pro and reinstall restores verified subscription`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val verifiedRecord = MembershipRecord(
            userId = "user_milan",
            purchaseTokenHash = "hash_abc",
            productId = SubscriptionCatalogConfig.PRODUCT_ID_PRO,
            basePlanId = SubscriptionCatalogConfig.BASE_PLAN_YEARLY,
            status = MembershipState.PRO_ACTIVE.name,
            purchaseTimeMillis = virtualNowMs,
            expirationTimeMillis = virtualNowMs + 365L * dayMs,
            autoRenewing = true,
            verifiedAtMillis = virtualNowMs,
            lastSyncedAtMillis = virtualNowMs
        )
        val sharedStore = InMemoryMembershipStore(initial = verifiedRecord)
        val backend = FakeVerificationBackend(verifyHandler = { _, _ -> Result.success(verifiedRecord) })

        // Scenario 11: App restart reads cached verified membership immediately
        val restartedController = buildController(
            FakePlayBillingGateway(),
            backend,
            sharedStore,
            CoroutineScope(dispatcher)
        )
        assertEquals(MembershipState.PRO_ACTIVE, restartedController.state.value.effectiveState)
        assertTrue(restartedController.state.value.hasProAccess)

        // Scenario 12 & 13: Fresh reinstall (empty local cache) + Restore Purchases from Google Play
        val freshReinstallStore = InMemoryMembershipStore(initial = MembershipRecord())
        val playGatewayWithExistingSub = FakePlayBillingGateway(
            activePurchases = listOf(
                PlayPurchaseSnapshot(
                    productId = SubscriptionCatalogConfig.PRODUCT_ID_PRO,
                    purchaseToken = "tok_reinstall_valid_999",
                    orderId = "GPA.9999",
                    isPurchased = true,
                    isPending = false,
                    isAcknowledged = true,
                    isAutoRenewing = true,
                    purchaseTimeMillis = virtualNowMs - 5L * dayMs
                )
            )
        )
        val reinstalledController = buildController(
            playGatewayWithExistingSub,
            backend,
            freshReinstallStore,
            CoroutineScope(dispatcher)
        )
        assertEquals(MembershipState.FREE, reinstalledController.state.value.effectiveState)

        val restoreResult = reinstalledController.restorePurchases()
        assertTrue(restoreResult.isSuccess)
        assertEquals(1, backend.restoreCalls)
        assertEquals(MembershipState.PRO_ACTIVE, reinstalledController.state.value.effectiveState)
        assertTrue(reinstalledController.state.value.hasProAccess)
    }

    // --- Scenarios 14, 15, 16, 17: Renewal, Expiration (preserves files), Cancellation Grace, Revocation/Refund ---

    @Test
    fun `scenarios 14 15 16 17 renewal cancellation grace expiration preserves files and revocation locks Pro`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val store = InMemoryMembershipStore()
        val backend = FakeVerificationBackend(verifyHandler = { _, _ -> Result.failure(IllegalStateException("unused")) })
        val controller = buildController(FakePlayBillingGateway(), backend, store, CoroutineScope(dispatcher))

        // Create a real local user PDF to prove expiration NEVER deletes user documents
        PdfEngineCore.ensureInitialized(context)
        val userPdf = File(PdfEngineCore.documentsDir(context), "Important_Contract.pdf").apply {
            parentFile?.mkdirs()
            writeText("%PDF-1.4 user file fixture")
        }
        assertTrue(userPdf.exists())

        // Scenario 14: Active subscription renews forward by +30 days
        val firstExpiry = virtualNowMs + 30L * dayMs
        val renewedExpiry = virtualNowMs + 60L * dayMs
        controller.applyVerifiedServerUpdate(
            MembershipRecord(
                userId = "u1",
                productId = SubscriptionCatalogConfig.PRODUCT_ID_PRO,
                basePlanId = SubscriptionCatalogConfig.BASE_PLAN_MONTHLY,
                status = MembershipState.PRO_ACTIVE.name,
                purchaseTimeMillis = virtualNowMs,
                expirationTimeMillis = firstExpiry,
                autoRenewing = true
            )
        )
        controller.applyVerifiedServerUpdate(
            controller.state.value.membership.copy(expirationTimeMillis = renewedExpiry)
        )
        assertEquals(MembershipState.PRO_ACTIVE, controller.state.value.effectiveState)
        assertEquals(renewedExpiry, controller.state.value.membership.expirationTimeMillis)

        // Scenario 16: User cancels renewal -> PRO_CANCELLED MUST retain Pro access until expiration date
        controller.applyVerifiedServerUpdate(
            controller.state.value.membership.copy(
                status = MembershipState.PRO_CANCELLED.name,
                autoRenewing = false
            )
        )
        assertEquals(MembershipState.PRO_CANCELLED, controller.state.value.effectiveState)
        assertTrue("Cancelled subscription must remain active until paid expiration", controller.state.value.hasProAccess)

        // Scenario 15: Clock passes expiration date -> automatically becomes PRO_EXPIRED, locks Pro, preserves files!
        virtualNowMs = renewedExpiry + 60_000L
        controller.evaluateExpiration()
        assertEquals(MembershipState.PRO_EXPIRED, controller.state.value.effectiveState)
        assertFalse("Expired subscription must lock Pro access", controller.state.value.hasProAccess)
        assertTrue("Expiration MUST preserve existing user PDF files", userPdf.exists())

        // Scenario 17: Refund / Revocation immediately revokes Pro access
        controller.applyVerifiedServerUpdate(
            MembershipRecord(
                userId = "u1",
                productId = SubscriptionCatalogConfig.PRODUCT_ID_PRO,
                basePlanId = SubscriptionCatalogConfig.BASE_PLAN_YEARLY,
                status = MembershipState.PRO_ACTIVE.name,
                purchaseTimeMillis = virtualNowMs,
                expirationTimeMillis = virtualNowMs + 365L * dayMs,
                autoRenewing = true
            )
        )
        assertTrue(controller.state.value.hasProAccess)

        // Server RTDN notifies revocation/refund
        controller.applyVerifiedServerUpdate(
            controller.state.value.membership.copy(
                status = MembershipState.PRO_EXPIRED.name,
                autoRenewing = false,
                expirationTimeMillis = virtualNowMs,
                lastErrorMessage = "Subscription revoked or refunded via Google Play."
            )
        )
        assertEquals(MembershipState.PRO_EXPIRED, controller.state.value.effectiveState)
        assertFalse("Revoked/refunded subscription must lose Pro entitlement immediately", controller.state.value.hasProAccess)
    }

    // --- Scenarios 18, 19, 20: Free Blocking, Pro Unlocking, Cross-Device Account Login Sync ---

    @Test
    fun `scenarios 18 19 20 premium feature gating and cross-device account login sync`() = runTest {
        val dispatcher = UnconfinedTestDispatcher(testScheduler)
        val store = InMemoryMembershipStore()
        val syncedProRecord = MembershipRecord(
            userId = "uid_device_sync",
            purchaseTokenHash = "hash_synced",
            productId = SubscriptionCatalogConfig.PRODUCT_ID_PRO,
            basePlanId = SubscriptionCatalogConfig.BASE_PLAN_YEARLY,
            status = MembershipState.PRO_ACTIVE.name,
            purchaseTimeMillis = virtualNowMs - 2L * dayMs,
            expirationTimeMillis = virtualNowMs + 363L * dayMs,
            autoRenewing = true,
            verifiedAtMillis = virtualNowMs,
            lastSyncedAtMillis = virtualNowMs
        )
        val backend = FakeVerificationBackend(
            isConfigured = true,
            verifyHandler = { _, _ -> Result.success(syncedProRecord) },
            statusHandler = { Result.success(syncedProRecord) }
        )

        // Device B starts logged out as Free
        val deviceBController = buildController(FakePlayBillingGateway(), backend, store, CoroutineScope(dispatcher))
        assertFalse(deviceBController.state.value.hasProAccess)

        // Scenario 18: Verify Free user is blocked on Pro tools, allowed on Free tools
        assertFalse(ProFeaturePolicy.requiresPro(PdfToolId.PDF_READER))
        assertFalse(ProFeaturePolicy.requiresPro(PdfToolId.LOCAL_FILES))
        val lockedForFree = listOf(
            PdfToolId.PDF_EDITOR,
            PdfToolId.CONVERT_PDF,
            PdfToolId.MERGE_PDF,
            PdfToolId.SPLIT_PDF,
            PdfToolId.COMPRESS_PDF,
            PdfToolId.ORGANIZE_PAGES,
            PdfToolId.PROTECT_PDF,
            PdfToolId.REDACT_PDF,
            PdfToolId.OCR_PDF,
            PdfToolId.AI_ASSISTANT,
            PdfToolId.BATCH_PROCESS,
            PdfToolId.BULK_SIGN_PDF
        )
        lockedForFree.forEach { tool ->
            assertTrue("Tool $tool must require PaperPilot Pro", ProFeaturePolicy.requiresPro(tool))
            assertFalse("Free user must not have Pro access for $tool", deviceBController.state.value.hasProAccess)
        }

        // Scenario 20: User signs in on Device B -> Firestore / backend status syncs Pro automatically
        store.remoteByUid["uid_device_sync"] = MutableStateFlow(syncedProRecord)
        deviceBController.onAuthUserChanged("uid_device_sync")

        // Scenario 19: Verified Pro user has full access to all premium features
        assertEquals(MembershipState.PRO_ACTIVE, deviceBController.state.value.effectiveState)
        assertTrue("Synced Pro user must have full access to all Pro features", deviceBController.state.value.hasProAccess)
        assertEquals(10, ProFeaturePolicy.comparisonTableRows.size)
        assertTrue(ProFeaturePolicy.comparisonTableRows.all { it.includedInPro })
    }
}
