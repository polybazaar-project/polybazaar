// Co-authored-by: Claude Code (Claude Opus 5.5)
// Co-authored-by: Copilot (Auto)
package com.android.polybazaar.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val PolyBazaarColorScheme =
    lightColorScheme(
        primary = Accent,
        onPrimary = Color.White,
        primaryContainer = AccentContainer,
        onPrimaryContainer = Accent,
        secondary = Accent,
        onSecondary = Color.White,
        secondaryContainer = SelectedBackground,
        onSecondaryContainer = TextPrimary,
        tertiary = Wordmark,
        onTertiary = Color.White,
        tertiaryContainer = AccentContainer,
        onTertiaryContainer = Wordmark,
        background = Background,
        onBackground = TextPrimary,
        surface = CardBackground,
        onSurface = TextPrimary,
        surfaceDim = Background,
        surfaceBright = CardBackground,
        surfaceContainerLowest = CardBackground,
        surfaceContainerLow = CardBackground,
        surfaceContainer = CardBackground,
        surfaceContainerHigh = CardBackground,
        surfaceContainerHighest = CardBackground,
        surfaceVariant = AccentContainer,
        onSurfaceVariant = TextSecondary,
        outline = Outline,
        outlineVariant = Outline,
        error = Danger,
        onError = Color.White,
        errorContainer = AccentContainer,
        onErrorContainer = Danger,
        inverseSurface = TextPrimary,
        inverseOnSurface = CardBackground,
        inversePrimary = AccentContainer,
        surfaceTint = Accent,
    )

@Composable
fun PolyBazaarTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    // Dynamic colour is opt-in; the app's screens use the same light palette in both modes.
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
  val colorScheme =
      when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
          val context = LocalContext.current
          if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        else -> PolyBazaarColorScheme
      }
  MaterialTheme(colorScheme = colorScheme, typography = Typography, content = content)
}
