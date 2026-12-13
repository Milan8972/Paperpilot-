package com.example.paperpilot.ads

import android.app.Activity
import android.graphics.Typeface
import android.text.TextUtils
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.PlayCircleOutline
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.VolunteerActivism
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.PaperIndigo
import com.example.ui.theme.StatusEmerald
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.nativead.NativeAd
import com.google.android.gms.ads.nativead.NativeAdView

/**
 * Anchored Adaptive Google AdMob Banner Ad composable.
 * Respects container width, UMP consent, lifecycle cleanup, and collapses gracefully on failure/offline.
 */
@Composable
fun PaperPilotBannerAd(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val adStatus by PaperPilotAdManager.status.collectAsStateWithLifecycle()
    var isLoaded by remember { mutableStateOf(false) }

    if (!adStatus.canRequestAds || !adStatus.sdkInitialized) return

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .testTag("admob_banner_container"),
        contentAlignment = Alignment.Center
    ) {
        val widthDp = maxWidth.value.toInt().coerceAtLeast(320)
        val adView = remember(widthDp) {
            runCatching {
                AdView(context).apply {
                    adUnitId = AdMobConfig.bannerUnitId
                    val adaptiveSize = AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(context, widthDp)
                    setAdSize(adaptiveSize)
                    adListener = object : AdListener() {
                        override fun onAdLoaded() {
                            isLoaded = true
                        }

                        override fun onAdFailedToLoad(error: LoadAdError) {
                            isLoaded = false
                        }
                    }
                    loadAd(AdRequest.Builder().build())
                }
            }.getOrNull()
        }

        DisposableEffect(adView) {
            onDispose {
                runCatching { adView?.destroy() }
            }
        }

        if (adView != null) {
            AndroidView(
                factory = { adView },
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (isLoaded) Modifier else Modifier.height(0.dp))
            )
        }
    }
}

/**
 * Policy-compliant Google AdMob Native Ad card wrapped in a real NativeAdView
 * with explicit "Ad" attribution badge, headline, body, icon, and CTA button.
 */
@Composable
fun PaperPilotNativeAdCard(
    nativeAd: NativeAd?,
    modifier: Modifier = Modifier
) {
    if (nativeAd == null) return

    val surfaceArgb = MaterialTheme.colorScheme.surface.toArgb()
    val onSurfaceArgb = MaterialTheme.colorScheme.onSurface.toArgb()
    val secondaryArgb = MaterialTheme.colorScheme.onSurfaceVariant.toArgb()
    val accentArgb = PaperIndigo.toArgb()

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .testTag("admob_native_ad_card")
    ) {
        AndroidView(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            factory = { ctx ->
                NativeAdView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                    setBackgroundColor(surfaceArgb)

                    val root = LinearLayout(ctx).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        )
                    }

                    val headerRow = LinearLayout(ctx).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                    }

                    val badgeView = TextView(ctx).apply {
                        text = "Ad"
                        textSize = 10f
                        setTypeface(null, Typeface.BOLD)
                        setTextColor(accentArgb)
                        setPadding(12, 4, 12, 4)
                    }
                    headerRow.addView(badgeView)

                    val iconView = ImageView(ctx).apply {
                        layoutParams = LinearLayout.LayoutParams(96, 96).apply {
                            marginEnd = 24
                        }
                        scaleType = ImageView.ScaleType.CENTER_CROP
                    }

                    val titleColumn = LinearLayout(ctx).apply {
                        orientation = LinearLayout.VERTICAL
                        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    }

                    val headlineText = TextView(ctx).apply {
                        textSize = 14f
                        setTypeface(null, Typeface.BOLD)
                        setTextColor(onSurfaceArgb)
                        maxLines = 2
                        ellipsize = TextUtils.TruncateAt.END
                    }

                    val bodyText = TextView(ctx).apply {
                        textSize = 12f
                        setTextColor(secondaryArgb)
                        maxLines = 2
                        ellipsize = TextUtils.TruncateAt.END
                    }

                    titleColumn.addView(headlineText)
                    titleColumn.addView(bodyText)

                    val contentRow = LinearLayout(ctx).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, 12, 0, 12)
                    }
                    contentRow.addView(iconView)
                    contentRow.addView(titleColumn)

                    val ctaButton = Button(ctx).apply {
                        textSize = 12f
                        isAllCaps = false
                        setBackgroundColor(accentArgb)
                        setTextColor(android.graphics.Color.WHITE)
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT
                        )
                    }

                    root.addView(headerRow)
                    root.addView(contentRow)
                    root.addView(ctaButton)
                    addView(root)

                    this.iconView = iconView
                    this.headlineView = headlineText
                    this.bodyView = bodyText
                    this.callToActionView = ctaButton
                }
            },
            update = { adView ->
                runCatching {
                    (adView.headlineView as? TextView)?.text = nativeAd.headline.orEmpty()
                    (adView.bodyView as? TextView)?.text = nativeAd.body.orEmpty()
                    val cta = adView.callToActionView as? Button
                    if (nativeAd.callToAction.isNullOrBlank()) {
                        cta?.visibility = android.view.View.GONE
                    } else {
                        cta?.visibility = android.view.View.VISIBLE
                        cta?.text = nativeAd.callToAction
                    }
                    val img = adView.iconView as? ImageView
                    val iconDrawable = nativeAd.icon?.drawable
                    if (iconDrawable != null) {
                        img?.visibility = android.view.View.VISIBLE
                        img?.setImageDrawable(iconDrawable)
                    } else {
                        img?.visibility = android.view.View.GONE
                    }
                    adView.setNativeAd(nativeAd)
                }
            }
        )
    }
}

/**
 * Transparent Ad Services & Support Card shown in Profile.
 * Gives users voluntary Rewarded / Rewarded Interstitial ad options and UMP Ad Privacy controls
 * while keeping 100% of Mr PaperPilot PDF tools completely free with zero subscriptions.
 */
@Composable
fun AdServicesSupportCard(
    activity: Activity?,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val adStatus by PaperPilotAdManager.status.collectAsStateWithLifecycle()
    val consentState by AdMobConsentManager.state.collectAsStateWithLifecycle()

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .testTag("admob_support_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.VolunteerActivism,
                    contentDescription = null,
                    tint = StatusEmerald,
                    modifier = Modifier.size(22.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "100% Free PDF Suite — Ad Supported",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Every PDF tool is unlocked for free with zero subscriptions. Supported by Google AdMob.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        if (activity == null) return@OutlinedButton
                        val shown = PaperPilotAdManager.showRewardedAd(
                            activity = activity,
                            onRewardEarned = { _, _ ->
                                onShowMessage("Thank you for supporting Mr PaperPilot!")
                            },
                            onNotReady = {
                                onShowMessage("Loading a rewarded video ad — try again in a moment.")
                            }
                        )
                        if (shown) onShowMessage("Opening rewarded support ad…")
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("admob_watch_rewarded_button")
                ) {
                    Icon(Icons.Filled.PlayCircleOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Support Ad", style = MaterialTheme.typography.labelMedium)
                }

                OutlinedButton(
                    onClick = {
                        if (activity == null) return@OutlinedButton
                        val shown = PaperPilotAdManager.showRewardedInterstitialAd(
                            activity = activity,
                            onRewardEarned = { _, _ ->
                                onShowMessage("Thank you for supporting free Mr PaperPilot tools!")
                            },
                            onNotReady = {
                                onShowMessage("Loading rewarded interstitial ad — try again in a moment.")
                            }
                        )
                        if (shown) onShowMessage("Opening rewarded interstitial…")
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("admob_watch_rewarded_interstitial_button")
                ) {
                    Icon(Icons.Filled.Campaign, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Quick Boost", style = MaterialTheme.typography.labelMedium)
                }
            }

            if (consentState.isPrivacyOptionsRequired && activity != null) {
                OutlinedButton(
                    onClick = {
                        AdMobConsentManager.showPrivacyOptionsForm(activity) { err ->
                            onShowMessage(err ?: "Ad privacy preferences updated.")
                        }
                    },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admob_privacy_options_button")
                ) {
                    Icon(Icons.Filled.PrivacyTip, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Manage Ad Privacy Consent", style = MaterialTheme.typography.labelMedium)
                }
            }

            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
            ) {
                Text(
                    text = buildString {
                        append("AdMob Formats: App Open, Banner, Interstitial, Rewarded, Rewarded Interstitial, Native")
                        if (adStatus.isUsingTestAds) append(" • Test Mode")
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
    }
}
