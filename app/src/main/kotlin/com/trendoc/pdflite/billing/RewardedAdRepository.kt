package com.trendoc.pdflite.billing

import android.app.Activity
import android.content.Context
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.rewarded.RewardedAd
import com.google.android.gms.ads.rewarded.RewardedAdLoadCallback
import com.trendoc.pdflite.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

const val VIDEO_REWARD_DURATION_MILLIS = 2L * 60 * 60 * 1000

class RewardedAdRepository(context: Context) {
    private val appContext = context.applicationContext

    private var rewardedAd: RewardedAd? = null

    private val _isReady = MutableStateFlow(false)
    val isReady: StateFlow<Boolean> = _isReady.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    fun load() {
        if (rewardedAd != null || _isLoading.value) return
        if (!AdConsent.ensureAdsInitialized(appContext)) return
        _isLoading.value = true
        RewardedAd.load(
            appContext,
            BuildConfig.REWARDED_AD_UNIT_ID,
            AdRequest.Builder().build(),
            object : RewardedAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedAd) {
                    rewardedAd = ad
                    _isLoading.value = false
                    _isReady.value = true
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    rewardedAd = null
                    _isLoading.value = false
                    _isReady.value = false
                }
            }
        )
    }

    fun show(activity: Activity, onEarned: () -> Unit) {
        val ad = rewardedAd ?: return
        _isReady.value = false
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                rewardedAd = null
                load()
            }

            override fun onAdFailedToShowFullScreenContent(error: AdError) {
                rewardedAd = null
                load()
            }
        }
        ad.show(activity) { onEarned() }
    }
}
