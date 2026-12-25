package com.trendoc.pdflite

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.trendoc.pdflite.billing.AdConsent
import com.trendoc.pdflite.nav.TrenDocNavHost
import com.trendoc.pdflite.nav.PendingPdfIntent
import com.trendoc.pdflite.ui.settings.AppearanceViewModel
import com.trendoc.pdflite.ui.theme.TrenDocTheme
import com.trendoc.pdflite.ui.theme.isDark

private val LIGHT_NAVIGATION_SCRIM = Color.argb(0xE6, 0xFF, 0xFF, 0xFF)
private val DARK_NAVIGATION_SCRIM = Color.argb(0x80, 0x1B, 0x1B, 0x1B)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) capturePdfViewIntent(intent)
        AdConsent.gather(this)

        setContent {
            val appearanceViewModel: AppearanceViewModel = viewModel()
            val prefs by appearanceViewModel.preferences.collectAsState()
            val darkTheme = prefs.theme.isDark()

            DisposableEffect(darkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { darkTheme },
                    navigationBarStyle = SystemBarStyle.auto(LIGHT_NAVIGATION_SCRIM, DARK_NAVIGATION_SCRIM) { darkTheme }
                )
                onDispose {}
            }

            TrenDocTheme(
                themeMode = prefs.theme,
                accent = prefs.accent,
                cardTint = prefs.cardTint,
                borderTint = prefs.borderTint,
                mutedTint = prefs.mutedTint
            ) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    TrenDocNavHost()
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        capturePdfViewIntent(intent)
    }

    private fun capturePdfViewIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW && intent.type == "application/pdf") {
            intent.data?.takeIf(::isAcceptableIncomingUri)?.let { PendingPdfIntent.uri.value = it }
        }
    }

    private fun isAcceptableIncomingUri(uri: android.net.Uri): Boolean =
        uri.scheme == android.content.ContentResolver.SCHEME_CONTENT &&
            uri.authority != null &&
            uri.authority != "$packageName.fileprovider"
}
