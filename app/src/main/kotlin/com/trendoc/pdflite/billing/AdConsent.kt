package com.trendoc.pdflite.billing

import android.app.Activity
import android.content.Context
import android.util.Log
import com.google.android.gms.ads.MobileAds
import com.google.android.ump.ConsentDebugSettings
import com.google.android.ump.ConsentInformation
import com.google.android.ump.ConsentRequestParameters
import com.google.android.ump.UserMessagingPlatform
import com.trendoc.pdflite.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

object AdConsent {
    private const val TAG = "AdConsent"

    private val _canRequestAds = MutableStateFlow(false)
    val canRequestAds: StateFlow<Boolean> = _canRequestAds.asStateFlow()

    private val _privacyOptionsRequired = MutableStateFlow(false)
    val privacyOptionsRequired: StateFlow<Boolean> = _privacyOptionsRequired.asStateFlow()

    private val gathering = AtomicBoolean(false)
    private val adsInitialized = AtomicBoolean(false)

    fun gather(activity: Activity) {
        val info = UserMessagingPlatform.getConsentInformation(activity)
        publish(info)
        if (!gathering.compareAndSet(false, true)) return

        val params = ConsentRequestParameters.Builder().apply {
            if (BuildConfig.DEBUG && BuildConfig.UMP_TEST_DEVICE_ID.isNotEmpty()) {
                setConsentDebugSettings(
                    ConsentDebugSettings.Builder(activity)
                        .setDebugGeography(ConsentDebugSettings.DebugGeography.DEBUG_GEOGRAPHY_EEA)
                        .addTestDeviceHashedId(BuildConfig.UMP_TEST_DEVICE_ID)
                        .build()
                )
            }
        }.build()

        info.requestConsentInfoUpdate(
            activity,
            params,
            {
                UserMessagingPlatform.loadAndShowConsentFormIfRequired(activity) { error ->
                    if (error != null) Log.w(TAG, "Consent form: ${error.errorCode} ${error.message}")
                    publish(info)
                    gathering.set(false)
                }
            },
            { error ->
                Log.w(TAG, "Consent info update: ${error.errorCode} ${error.message}")
                publish(info)
                gathering.set(false)
            }
        )
    }

    fun showPrivacyOptions(activity: Activity) {
        UserMessagingPlatform.showPrivacyOptionsForm(activity) { error ->
            if (error != null) Log.w(TAG, "Privacy options: ${error.errorCode} ${error.message}")
            publish(UserMessagingPlatform.getConsentInformation(activity))
        }
    }

    fun ensureAdsInitialized(context: Context): Boolean {
        if (!_canRequestAds.value) return false
        if (adsInitialized.compareAndSet(false, true)) {
            MobileAds.initialize(context.applicationContext)
        }
        return true
    }

    private fun publish(info: ConsentInformation) {
        _canRequestAds.value = info.canRequestAds()
        _privacyOptionsRequired.value = info.privacyOptionsRequirementStatus ==
            ConsentInformation.PrivacyOptionsRequirementStatus.REQUIRED
    }
}
