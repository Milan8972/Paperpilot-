package com.example.paperpilot.ads

import android.app.Activity
import android.util.Log
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AdConsentState(
    val isGatheringComplete: Boolean = false,
    val canRequestAds: Boolean = false,
    val isPrivacyOptionsRequired: Boolean = false,
    val lastError: String? = null
)

/**
 * Manages Google User Messaging Platform (UMP) privacy consent for GDPR/CPRA compliance.
 * Always crash-safe so offline devices or headless Robolectric runs never throw.
 */
object AdMobConsentManager {
    private const val TAG = "AdMobConsentManager"

    private val _state = MutableStateFlow(AdConsentState())
    val state: StateFlow<AdConsentState> = _state.asStateFlow()

    fun gatherConsent(
        activity: Activity,
        onConsentReady: (canRequestAds: Boolean) -> Unit
    ) {
        try {
            val params = ConsentRequestParameters.Builder()
                .setTagForUnderAgeOfConsent(false)
                .build()
            val consentInfo = UserMessagingPlatform.getConsentInformation(activity)

            consentInfo.requestConsentInfoUpdate(
                activity,
                params,
                {
                    UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { formError ->
                        val canRequest = runCatching { consentInfo.canRequestAds() }.getOrDefault(true)
                        val privacyRequired = runCatching {
                            consentInfo.privacyOptionsRequirementStatus ==
                                ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
                        }.getOrDefault(false)
                        if (formError != null) {
                            Log.w(TAG, "UMP consent form warning: ${formError.message}")
                        }
                        _state.value = AdConsentState(
                            isGatheringComplete = true,
                            canRequestAds = canRequest,
                            isPrivacyOptionsRequired = privacyRequired,
                            lastError = formError?.message
                        )
                        onConsentReady(canRequest)
                    }
                },
                { requestError ->
                    Log.w(TAG, "UMP consent update unavailable: ${requestError.message}")
                    val canRequest = runCatching { consentInfo.canRequestAds() }.getOrDefault(true)
                    _state.value = AdConsentState(
                        isGatheringComplete = true,
                        canRequestAds = canRequest,
                        isPrivacyOptionsRequired = false,
                        lastError = requestError.message
                    )
                    onConsentReady(canRequest)
                }
            )
        } catch (t: Throwable) {
            Log.w(TAG, "UMP SDK skipped safely: ${t.localizedMessage}")
            _state.value = AdConsentState(
                isGatheringComplete = true,
                canRequestAds = true,
                isPrivacyOptionsRequired = false,
                lastError = t.localizedMessage
            )
            onConsentReady(true)
        }
    }

    fun showPrivacyOptionsForm(
        activity: Activity,
        onDismissed: (String?) -> Unit = {}
    ) {
        try {
            UserMessagingPlatform.showPrivacyOptionsForm(activity) { formError ->
                val consentInfo = runCatching { UserMessagingPlatform.getConsentInformation(activity) }.getOrNull()
                val canRequest = runCatching { consentInfo?.canRequestAds() }.getOrNull() ?: true
                val privacyRequired = runCatching {
                    consentInfo?.privacyOptionsRequirementStatus ==
                        ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
                }.getOrDefault(false)
                _state.value = AdConsentState(
                    isGatheringComplete = true,
                    canRequestAds = canRequest,
                    isPrivacyOptionsRequired = privacyRequired,
                    lastError = formError?.message
                )
                onDismissed(formError?.message)
            }
        } catch (t: Throwable) {
            Log.w(TAG, "Unable to show privacy options form: ${t.localizedMessage}")
            onDismissed(t.localizedMessage)
        }
    }
}
