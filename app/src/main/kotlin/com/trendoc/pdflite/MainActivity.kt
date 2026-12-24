package com.trendoc.pdflite

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import com.trendoc.pdflite.billing.AdConsent
import com.trendoc.pdflite.nav.TrenDocNavHost
import com.trendoc.pdflite.nav.PendingPdfIntent
import com.trendoc.pdflite.ui.settings.AppearanceViewModel
import com.trendoc.pdflite.ui.theme.TrenDocTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        capturePdfViewIntent(intent)
        AdConsent.gather(this)

        setContent {
            val appearanceViewModel: AppearanceViewModel = viewModel()
            val prefs by appearanceViewModel.preferences.collectAsState()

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
