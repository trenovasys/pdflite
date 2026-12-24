package com.trendoc.pdflite.ui.common

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.trendoc.pdflite.BuildConfig
import com.trendoc.pdflite.billing.AdConsent

@Composable
fun AdBanner(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val canRequestAds by AdConsent.canRequestAds.collectAsState()
    if (!canRequestAds || !AdConsent.ensureAdsInitialized(context)) return
    AndroidView(
        modifier = modifier.fillMaxWidth(),
        factory = {
            AdView(context).apply {
                setAdSize(AdSize.BANNER)
                adUnitId = BuildConfig.BANNER_AD_UNIT_ID
                loadAd(AdRequest.Builder().build())
            }
        },
        update = {},
        onRelease = { adView -> adView.destroy() }
    )
}
