package com.trendoc.pdflite.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import android.content.Context
import androidx.compose.ui.graphics.Color
import com.trendoc.pdflite.appearance.AccentColor
import com.trendoc.pdflite.appearance.BorderTint
import com.trendoc.pdflite.appearance.CardTint
import com.trendoc.pdflite.appearance.MutedTint
import com.trendoc.pdflite.appearance.ThemeMode

@Composable
fun ThemeMode.isDark(): Boolean = when (this) {
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
}

@Composable
fun TrenDocTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    accent: AccentColor = AccentColor.STAMP_RED,
    cardTint: CardTint = CardTint.PAPER,
    borderTint: BorderTint = BorderTint.SOFT,
    mutedTint: MutedTint = MutedTint.WARM,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val darkTheme = themeMode.isDark()
    val context = androidx.compose.ui.platform.LocalContext.current
    val baseScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> darkColorScheme()
        else -> lightColorScheme()
    }

    val accentColor = accent.color(darkTheme)
    val onAccent = if (accentColor.luminance() > 0.5f) Color(0xFF1E2430) else Color.White
    val cardColor = cardTint.color(darkTheme)
    val borderColor = borderTint.color(darkTheme)
    val mutedColor = mutedTint.color(darkTheme)
    val colorScheme = baseScheme.copy(
        primary = accentColor,
        onPrimary = onAccent,
        secondary = accentColor,
        onSecondary = onAccent,
        tertiary = accentColor,
        surface = cardColor,
        surfaceVariant = cardColor,
        outline = borderColor,
        outlineVariant = borderColor.copy(alpha = 0.6f),
        onSurfaceVariant = mutedColor
    )

    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}

private fun Color.luminance(): Float = (0.299f * red + 0.587f * green + 0.114f * blue)
