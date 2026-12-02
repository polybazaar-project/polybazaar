// Co-authored-by: Copilot (Auto)
package com.android.polybazaar.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color

internal val Background = Color(0xFFFFF7F2)
internal val CardBackground = Color(0xFFFFFDF9)
internal val Outline = Color(0xFFF1E1D5)
internal val Accent = Color(0xFFC86A3B)
internal val AccentContainer = Color(0xFFF7E6D8)
internal val SelectedBackground = Color(0xFFFFE9DC)
internal val TextPrimary = Color(0xFF20231F)
internal val Wordmark = Color(0xFFB05A2E)
internal val TextSecondary = Color(0xFF70756D)
internal val Danger = Color(0xFFA63D2B)
internal val OfflineBanner = Color(0xFFBD1D20)

/** The offline banner has a distinct red from Material's error colour. */
val ColorScheme.offlineBanner: Color
  get() = OfflineBanner
