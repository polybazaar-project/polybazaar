// Co-authored-by: Claude Code (Claude Opus 5.5)
// Co-authored-by: Copilot (Auto)
package com.android.polybazaar.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.android.polybazaar.R

/**
 * Space Grotesk (SIL OFL 1.1), the PolyBazaar wordmark's typeface. The bundled variable font
 * defaults to weight 300, so the variation setting is what makes it SemiBold.
 */
val SpaceGrotesk =
    FontFamily(
        Font(
            R.font.space_grotesk,
            weight = FontWeight.SemiBold,
            variationSettings = FontVariation.Settings(FontVariation.weight(600)),
        )
    )

private val BodyStyle =
    TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.5.sp,
    )

/**
 * System font scale from which layouts switch to a large-text arrangement, such as equal-width
 * bottom bar tabs or stacked cards: at 1.3× and above, labels no longer fit side by side.
 */
internal const val LargeFontScale = 1.3f

val Typography =
    Typography(
        bodyLarge = BodyStyle,
        titleLarge = BodyStyle.copy(fontSize = 22.sp, fontWeight = FontWeight.Bold),
        labelSmall = BodyStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
    )

// Partial styles retain the surrounding Text or field's existing weight and spacing.
internal val Typography.appFine: TextStyle
  get() = TextStyle(fontSize = labelSmall.fontSize)

internal val Typography.appTiny: TextStyle
  get() = TextStyle(fontSize = 10.sp)

internal val Typography.appCaption: TextStyle
  get() = TextStyle(fontSize = bodySmall.fontSize)

internal val Typography.appCaptionMultiline: TextStyle
  get() = appCaption.copy(lineHeight = 17.sp)

internal val Typography.appNote: TextStyle
  get() = TextStyle(fontSize = 13.sp)

internal val Typography.appNoteMultiline: TextStyle
  get() = appNote.copy(lineHeight = 18.sp)

internal val Typography.appBody: TextStyle
  get() = TextStyle(fontSize = bodyMedium.fontSize)

internal val Typography.appIntro: TextStyle
  get() = TextStyle(fontSize = 15.sp)

internal val Typography.appRegular: TextStyle
  get() = TextStyle(fontSize = bodyLarge.fontSize)

internal val Typography.appPrice: TextStyle
  get() = TextStyle(fontSize = 17.sp)

internal val Typography.appCardTitle: TextStyle
  get() = TextStyle(fontSize = 18.sp)

internal val appPanelTitle = TextStyle(fontSize = 20.sp)

internal val Typography.appChatTitle: TextStyle
  get() = TextStyle(fontSize = 21.sp)

internal val Typography.appHeading: TextStyle
  get() = TextStyle(fontSize = titleLarge.fontSize)

internal val Typography.appDisplay: TextStyle
  get() = TextStyle(fontSize = 24.sp)

internal val Typography.appProfileName: TextStyle
  get() = TextStyle(fontSize = 26.sp)

internal val appSearchGlyph = TextStyle(fontSize = 30.sp)

internal val appWordmark = TextStyle(fontSize = 32.sp)

/** The big average rating at the top of the Reviews screen. */
internal val Typography.appAverage: TextStyle
  get() = TextStyle(fontSize = 36.sp)
