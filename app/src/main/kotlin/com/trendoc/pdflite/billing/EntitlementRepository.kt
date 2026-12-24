package com.trendoc.pdflite.billing

import android.content.Context
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transformLatest

private val Context.entitlementDataStore by preferencesDataStore(name = "entitlement_preferences")

class EntitlementRepository(private val context: Context) {

    private val adsRemovedUntilKey = longPreferencesKey("ads_removed_until_millis")

    val adsRemovedUntilMillis: Flow<Long> = context.entitlementDataStore.data.map { prefs ->
        prefs[adsRemovedUntilKey] ?: 0L
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val isAdFree: Flow<Boolean> = adsRemovedUntilMillis.transformLatest { until ->
        val remaining = until - System.currentTimeMillis()
        if (remaining > 0) {
            emit(true)
            delay(remaining)
            emit(false)
        } else {
            emit(false)
        }
    }

    val remainingMillis: Flow<Long> = adsRemovedUntilMillis.map { until ->
        (until - System.currentTimeMillis()).coerceAtLeast(0L)
    }

    suspend fun grantAdFreeFor(durationMillis: Long) {
        context.entitlementDataStore.edit { prefs ->
            prefs[adsRemovedUntilKey] =
                extendAdFreeUntil(prefs[adsRemovedUntilKey], System.currentTimeMillis(), durationMillis)
        }
    }
}

internal fun extendAdFreeUntil(currentUntil: Long?, now: Long, durationMillis: Long): Long =
    maxOf(currentUntil ?: 0L, now) + durationMillis
