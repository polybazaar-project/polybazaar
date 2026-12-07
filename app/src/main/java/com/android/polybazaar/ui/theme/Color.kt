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
internal val AvailableText = Color(0xFF2E6B3A)
internal val AvailableBackground = Color(0xFFE3F1E1)
internal val ListingPhotoPlaceholder = Color(0xFFF6ECE5)
internal val PausedBadgeText = Color(0xFF8C491F)
internal val DeletedBadgeBackground = Color(0xFFF2EAE5)
internal val DeletedBadgeText = Color(0xFF67564D)

/** The offline banner has a distinct red from Material's error colour. */
val ColorScheme.offlineBanner: Color
  get() = OfflineBanner

/** Colours for an available listing's status badge. */
val ColorScheme.availableText: Color
  get() = AvailableText

val ColorScheme.availableBackground: Color
  get() = AvailableBackground

val ColorScheme.listingPhotoPlaceholder: Color
  get() = ListingPhotoPlaceholder

val ColorScheme.pausedBadgeText: Color
  get() = PausedBadgeText

val ColorScheme.deletedBadgeBackground: Color
  get() = DeletedBadgeBackground

val ColorScheme.deletedBadgeText: Color
  get() = DeletedBadgeText
