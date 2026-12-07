package com.example.paperpilot.subscription

import androidx.annotation.Keep
import com.example.paperpilot.domain.model.PdfToolId
import com.google.firebase.firestore.IgnoreExtraProperties
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Currency
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Six explicit membership states for PaperPilot Pro.
 * IMPORTANT: PRO_CANCELLED retains Pro access until [MembershipRecord.expirationTimeMillis] passes.
 */
enum class MembershipState(val displayLabel: String) {
    FREE("Free"),
    PRO_ACTIVE("Pro Active"),
    PRO_EXPIRED("Pro Expired"),
    PRO_CANCELLED("Pro Cancelled"),
    PAYMENT_PENDING("Payment Pending"),
    PAYMENT_FAILED("Payment Failed");

    companion object {
        fun fromRaw(raw: String?): MembershipState =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: FREE
    }
}

enum class SubscriptionPlanType(
    val title: String,
    val basePlanId: String,
    val discountOfferId: String,
    val billingUnitShort: String,
    val renewalAdverb: String
) {
    YEARLY(
        title = "Yearly PaperPilot Pro",
        basePlanId = SubscriptionCatalogConfig.BASE_PLAN_YEARLY,
        discountOfferId = SubscriptionCatalogConfig.OFFER_YEARLY_50,
        billingUnitShort = "year",
        renewalAdverb = "yearly"
    ),
    MONTHLY(
        title = "Monthly PaperPilot Pro",
        basePlanId = SubscriptionCatalogConfig.BASE_PLAN_MONTHLY,
        discountOfferId = SubscriptionCatalogConfig.OFFER_MONTHLY_50,
        billingUnitShort = "month",
        renewalAdverb = "monthly"
    )
}

object SubscriptionCatalogConfig {
    const val PRODUCT_ID_PRO = "paperpilot_pro_subscription"
    const val BASE_PLAN_YEARLY = "yearly-base"
    const val BASE_PLAN_MONTHLY = "monthly-base"
    const val OFFER_YEARLY_50 = "yearly-50-off"
    const val OFFER_MONTHLY_50 = "monthly-50-off"
    const val OFFER_YEARLY_TRIAL_7D = "yearly-trial-7d"

    fun playStoreSubscriptionManageUrl(packageName: String, productId: String = PRODUCT_ID_PRO): String {
        return "https://play.google.com/store/account/subscriptions?sku=$productId&package=$packageName"
    }
}

/**
 * Normalized pricing phase extracted from Google Play Billing (or unit test fixtures).
 * Keeps pricing/discount/trial calculation 100% deterministic and unit-testable.
 */
data class PlayPricingPhase(
    val formattedPrice: String,
    val priceAmountMicros: Long,
    val priceCurrencyCode: String,
    val billingPeriodIso: String, // e.g. "P7D", "P1W", "P1M", "P1Y"
    val billingCycleCount: Int = 0
)

/**
 * Normalized Google Play subscription offer details used to render the PaperPilot Pro paywall.
 */
data class PlayOfferCandidate(
    val productId: String,
    val basePlanId: String,
    val offerId: String?,
    val offerToken: String,
    val offerTags: List<String> = emptyList(),
    val pricingPhases: List<PlayPricingPhase>
)

/**
 * Rendered subscription plan model derived strictly from Google Play Billing offers.
 * Discount strikethrough & 50% OFF badge are ONLY populated when genuine original > discounted
 * pricing is returned by Google Play Billing.
 */
data class SubscriptionPlanUiModel(
    val planType: SubscriptionPlanType,
    val productId: String,
    val basePlanId: String,
    val offerId: String?,
    val offerToken: String?,
    val formattedOriginalPrice: String?,     // e.g. "₹5,900/year" (ONLY when genuinely discounted)
    val formattedDiscountedPrice: String,    // e.g. "₹2,950/year" (actual Google Play price)
    val discountPercent: Int?,               // e.g. 50 (ONLY when genuine discount > 0%)
    val monthlyEquivalentText: String?,      // e.g. "₹245.83/mo"
    val hasEligibleFreeTrial: Boolean,
    val trialDurationDays: Int,
    val trialBillingStartDate: String?,
    val postTrialPriceText: String?,
    val isBestValue: Boolean,
    val isLivePlayCatalog: Boolean
) {
    val ctaButtonLabel: String
        get() = if (planType == SubscriptionPlanType.YEARLY && hasEligibleFreeTrial && trialDurationDays > 0) {
            "Start $trialDurationDays-Day Free Trial"
        } else {
            "Subscribe Now"
        }
}

/**
 * Pure calculator that builds [SubscriptionPlanUiModel] strictly from Google Play Billing offers.
 * Never invents fake discounts or fake free trials when Google Play does not return them.
 */
object PlayPricingCalculator {

    fun parseDurationDays(isoPeriod: String): Int {
        val upper = isoPeriod.uppercase(Locale.US)
        return when {
            upper.startsWith("P") && upper.endsWith("D") ->
                upper.removePrefix("P").removeSuffix("D").toIntOrNull() ?: 0
            upper.startsWith("P") && upper.endsWith("W") ->
                (upper.removePrefix("P").removeSuffix("W").toIntOrNull() ?: 0) * 7
            else -> 0
        }
    }

    fun formatDateLabel(epochMillis: Long): String {
        val sdf = SimpleDateFormat("MMM d, yyyy", Locale.US)
        return sdf.format(Date(epochMillis))
    }

    fun computeMonthlyEquivalent(yearlyMicros: Long, currencyCode: String): String? {
        if (yearlyMicros <= 0L) return null
        val monthly = (yearlyMicros / 1_000_000.0) / 12.0
        return runCatching {
            val nf = NumberFormat.getCurrencyInstance(Locale.getDefault())
            nf.currency = Currency.getInstance(currencyCode)
            nf.maximumFractionDigits = 2
            "${nf.format(monthly)}/mo"
        }.getOrNull()
    }

    /**
     * Resolves the best eligible offer for [planType] from Google Play's returned [offers].
     * Compares the base plan recurring price against any discounted offer price so that:
     * - Original price strikethrough + "50% OFF" badge are shown ONLY when Google Play genuinely
     *   returns both a higher base price and a lower eligible offer price.
     * - Free trial ("Start 7-Day Free Trial") is shown ONLY when Google Play returns a 0-cost
     *   trial phase for the current user.
     */
    fun buildPlanFromPlayOffers(
        planType: SubscriptionPlanType,
        offers: List<PlayOfferCandidate>,
        nowMillis: Long = System.currentTimeMillis()
    ): SubscriptionPlanUiModel? {
        val matchingBaseOffers = offers.filter { it.basePlanId == planType.basePlanId }
        if (matchingBaseOffers.isEmpty()) return null

        // Base plan (offerId == null) gives the standard recurring price (original price)
        val baseOffer = matchingBaseOffers.firstOrNull { it.offerId == null }
        val basePaidPhase = baseOffer?.pricingPhases?.lastOrNull { it.priceAmountMicros > 0L }
            ?: matchingBaseOffers.flatMap { it.pricingPhases }.maxByOrNull { it.priceAmountMicros }

        // Prefer eligible offer with free trial + discount, or eligible discount offer, else base plan
        val chosenOffer = matchingBaseOffers
            .filter { it.offerId != null }
            .sortedWith(
                compareByDescending<PlayOfferCandidate> { candidate ->
                    candidate.pricingPhases.any { it.priceAmountMicros == 0L }
                }.thenBy { candidate ->
                    candidate.pricingPhases.firstOrNull { it.priceAmountMicros > 0L }?.priceAmountMicros
                        ?: Long.MAX_VALUE
                }
            )
            .firstOrNull()
            ?: baseOffer
            ?: matchingBaseOffers.first()

        val trialPhase = chosenOffer.pricingPhases.firstOrNull { it.priceAmountMicros == 0L }
        val paidPhases = chosenOffer.pricingPhases.filter { it.priceAmountMicros > 0L }
        val primaryPaidPhase = paidPhases.firstOrNull() ?: basePaidPhase ?: return null
        val recurringPostPhase = paidPhases.lastOrNull() ?: primaryPaidPhase

        val originalMicros = basePaidPhase?.priceAmountMicros ?: primaryPaidPhase.priceAmountMicros
        val discountedMicros = primaryPaidPhase.priceAmountMicros
        val hasGenuineDiscount = originalMicros > discountedMicros && discountedMicros > 0L
        val computedDiscountPct = if (hasGenuineDiscount) {
            (((originalMicros - discountedMicros).toDouble() / originalMicros.toDouble()) * 100.0)
                .roundToInt()
                .coerceIn(1, 99)
        } else {
            null
        }

        val trialDays = trialPhase?.let { parseDurationDays(it.billingPeriodIso) } ?: 0
        val hasTrial = trialPhase != null && trialDays > 0
        val trialBillingStart = if (hasTrial) {
            val cal = Calendar.getInstance().apply {
                timeInMillis = nowMillis
                add(Calendar.DAY_OF_YEAR, trialDays)
            }
            formatDateLabel(cal.timeInMillis)
        } else {
            null
        }

        val unit = planType.billingUnitShort
        val formattedDiscounted = "${primaryPaidPhase.formattedPrice}/$unit"
        val formattedOriginal = if (hasGenuineDiscount && basePaidPhase != null) {
            "${basePaidPhase.formattedPrice}/$unit"
        } else {
            null
        }
        val monthlyEq = if (planType == SubscriptionPlanType.YEARLY) {
            computeMonthlyEquivalent(discountedMicros, primaryPaidPhase.priceCurrencyCode)
        } else {
            null
        }

        return SubscriptionPlanUiModel(
            planType = planType,
            productId = chosenOffer.productId,
            basePlanId = chosenOffer.basePlanId,
            offerId = chosenOffer.offerId,
            offerToken = chosenOffer.offerToken,
            formattedOriginalPrice = formattedOriginal,
            formattedDiscountedPrice = formattedDiscounted,
            discountPercent = computedDiscountPct,
            monthlyEquivalentText = monthlyEq,
            hasEligibleFreeTrial = hasTrial,
            trialDurationDays = trialDays,
            trialBillingStartDate = trialBillingStart,
            postTrialPriceText = if (hasTrial) "${recurringPostPhase.formattedPrice}/$unit" else null,
            isBestValue = planType == SubscriptionPlanType.YEARLY,
            isLivePlayCatalog = true
        )
    }
}

/**
 * Verified membership record stored in Firestore (`/memberships/{userId}`) and cached locally.
 * Only verified server responses (Google Play Developer API) may activate PRO_ACTIVE.
 * Raw Google Play purchase tokens are NEVER exposed here; only a truncated SHA-256 hash is kept.
 */
@Keep
@IgnoreExtraProperties
data class MembershipRecord(
    val userId: String = "",
    val purchaseTokenHash: String = "",
    val productId: String = "",
    val basePlanId: String = "",
    val status: String = MembershipState.FREE.name,
    val purchaseTimeMillis: Long = 0L,
    val expirationTimeMillis: Long = 0L,
    val autoRenewing: Boolean = false,
    val inFreeTrial: Boolean = false,
    val verifiedAtMillis: Long = 0L,
    val lastSyncedAtMillis: Long = 0L,
    val lastErrorMessage: String = ""
) {
    /**
     * Computes effective [MembershipState] at [nowMillis], automatically transitioning
     * expired active/cancelled plans to [MembershipState.PRO_EXPIRED].
     */
    fun effectiveState(nowMillis: Long = System.currentTimeMillis()): MembershipState {
        val stored = MembershipState.fromRaw(status)
        return when (stored) {
            MembershipState.PRO_ACTIVE,
            MembershipState.PRO_CANCELLED -> {
                if (expirationTimeMillis > 0L && nowMillis >= expirationTimeMillis) {
                    MembershipState.PRO_EXPIRED
                } else {
                    stored
                }
            }
            else -> stored
        }
    }

    /**
     * Returns true ONLY when the user has a verified, unexpired Pro entitlement.
     * Cancelled subscriptions remain active until [expirationTimeMillis].
     */
    fun hasProAccess(nowMillis: Long = System.currentTimeMillis()): Boolean {
        val state = effectiveState(nowMillis)
        return state == MembershipState.PRO_ACTIVE || state == MembershipState.PRO_CANCELLED
    }

    val planDisplayName: String
        get() = when (basePlanId) {
            SubscriptionCatalogConfig.BASE_PLAN_YEARLY -> "PaperPilot Pro (Yearly)"
            SubscriptionCatalogConfig.BASE_PLAN_MONTHLY -> "PaperPilot Pro (Monthly)"
            else -> if (hasProAccess()) "PaperPilot Pro" else "PaperPilot Free"
        }
}

data class ComparisonFeatureRow(
    val title: String,
    val includedInFree: Boolean,
    val includedInPro: Boolean = true
)

/**
 * Single source of truth for Free vs PaperPilot Pro feature entitlement gating.
 */
object ProFeaturePolicy {
    val freeTools: Set<PdfToolId> = setOf(
        PdfToolId.PDF_READER,
        PdfToolId.ANNOTATE_PDF,
        PdfToolId.LOCAL_FILES,
        PdfToolId.PDF_TEMPLATES,
        PdfToolId.SCAN_TO_PDF
    )

    val proTools: Set<PdfToolId> = PdfToolId.entries.toSet() - freeTools

    fun requiresPro(tool: PdfToolId): Boolean = tool in proTools

    fun featureTitleFor(tool: PdfToolId): String = tool.title

    fun featureReasonFor(tool: PdfToolId): String = when (tool) {
        PdfToolId.PDF_EDITOR -> "Unlimited PDF text, font, image & layout editing requires PaperPilot Pro."
        PdfToolId.CONVERT_PDF -> "Converting PDFs to Word, Excel, PowerPoint, images & PDF/A requires PaperPilot Pro."
        PdfToolId.MERGE_PDF -> "Combining multiple PDFs into one document requires PaperPilot Pro."
        PdfToolId.SPLIT_PDF -> "Splitting PDFs by page range, size or single pages requires PaperPilot Pro."
        PdfToolId.COMPRESS_PDF -> "Unlimited PDF compression & optimization requires PaperPilot Pro."
        PdfToolId.ORGANIZE_PAGES -> "Organizing, rotating, cropping & reordering pages requires PaperPilot Pro."
        PdfToolId.OCR_PDF -> "Recognizing searchable text with PDF OCR requires PaperPilot Pro."
        PdfToolId.AI_ASSISTANT -> "AI PDF Assistant summaries, Q&A and insights require PaperPilot Pro."
        PdfToolId.PROTECT_PDF -> "AES encryption, password protection & unlock tools require PaperPilot Pro."
        PdfToolId.REDACT_PDF -> "Permanent PDF redaction and audit scrubbing require PaperPilot Pro."
        PdfToolId.CREATE_FORM -> "Creating interactive fillable PDF forms requires PaperPilot Pro."
        PdfToolId.WATERMARK_DESIGN -> "Custom watermarks, Bates numbering & headers require PaperPilot Pro."
        PdfToolId.COMPARE_PDF -> "Side-by-side PDF visual & text comparison requires PaperPilot Pro."
        PdfToolId.BATCH_PROCESS -> "Batch PDF processing across multiple files requires PaperPilot Pro."
        PdfToolId.BULK_SIGN_PDF -> "Bulk PDF signature placement across multiple files requires PaperPilot Pro."
        else -> "${tool.title} is a PaperPilot Pro feature."
    }

    val comparisonTableRows: List<ComparisonFeatureRow> = listOf(
        ComparisonFeatureRow("Basic PDF Viewer", includedInFree = true, includedInPro = true),
        ComparisonFeatureRow("PDF Editing", includedInFree = false, includedInPro = true),
        ComparisonFeatureRow("PDF Conversion", includedInFree = false, includedInPro = true),
        ComparisonFeatureRow("PDF Merging", includedInFree = false, includedInPro = true),
        ComparisonFeatureRow("PDF Compression", includedInFree = false, includedInPro = true),
        ComparisonFeatureRow("PDF Splitting", includedInFree = false, includedInPro = true),
        ComparisonFeatureRow("PDF OCR", includedInFree = false, includedInPro = true),
        ComparisonFeatureRow("AI Assistant", includedInFree = false, includedInPro = true),
        ComparisonFeatureRow("Advanced PDF Tools", includedInFree = false, includedInPro = true),
        ComparisonFeatureRow("Cloud Storage", includedInFree = false, includedInPro = true)
    )
}
