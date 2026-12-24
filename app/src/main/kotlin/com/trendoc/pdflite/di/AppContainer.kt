package com.trendoc.pdflite.di

import android.app.Application
import android.content.Context
import com.trendoc.pdflite.TrenDocApplication
import com.trendoc.pdflite.appearance.AppearanceRepository
import com.trendoc.pdflite.billing.EntitlementRepository
import com.trendoc.pdflite.onboarding.OnboardingRepository
import com.trendoc.pdflite.recents.RecentsRepository

class AppContainer(application: Application) {
    val recents: RecentsRepository by lazy { RecentsRepository(application) }
    val entitlements: EntitlementRepository by lazy { EntitlementRepository(application) }
    val appearance: AppearanceRepository by lazy { AppearanceRepository(application) }
    val onboarding: OnboardingRepository by lazy { OnboardingRepository(application) }
}

val Context.appContainer: AppContainer
    get() = (applicationContext as TrenDocApplication).container
