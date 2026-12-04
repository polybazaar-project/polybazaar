// Co-authored-by: Copilot (Auto)
package com.android.polybazaar.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.polybazaar.auth.ui.AuthColors
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class PolyBazaarThemeTest {
  @get:Rule val composeTestRule = createComposeRule()

  @Test
  @Config(qualifiers = "+notnight")
  fun lightMode_usesAppPaletteByDefault() {
    assertAppTheme(expectedDarkTheme = false)
  }

  @Test
  @Config(qualifiers = "+night")
  fun darkMode_keepsTheAppLightPalette() {
    assertAppTheme(expectedDarkTheme = true)
  }

  private fun assertAppTheme(expectedDarkTheme: Boolean) {
    composeTestRule.setContent {
      PolyBazaarTheme {
        val colors = MaterialTheme.colorScheme
        val typography = MaterialTheme.typography
        assertEquals(expectedDarkTheme, isSystemInDarkTheme())
        assertEquals(AuthColors.Background, colors.background)
        assertEquals(AuthColors.CardBackground, colors.surface)
        assertEquals(AuthColors.Outline, colors.outline)
        assertEquals(AuthColors.Accent, colors.primary)
        assertEquals(AuthColors.AccentContainer, colors.primaryContainer)
        assertEquals(AuthColors.SelectedBackground, colors.secondaryContainer)
        assertEquals(AuthColors.TextPrimary, colors.onSurface)
        assertEquals(AuthColors.Wordmark, colors.tertiary)
        assertEquals(AuthColors.TextSecondary, colors.onSurfaceVariant)
        assertEquals(AuthColors.Danger, colors.error)
        assertEquals(OfflineBanner, colors.offlineBanner)
        assertEquals(androidx.compose.material3.Typography().labelLarge, typography.labelLarge)
        assertEquals(22.sp, typography.titleLarge.fontSize)
        assertEquals(FontWeight.Bold, typography.titleLarge.fontWeight)
        assertEquals(11.sp, typography.labelSmall.fontSize)
        assertEquals(FontWeight.SemiBold, typography.labelSmall.fontWeight)
      }
    }
    composeTestRule.waitForIdle()
  }
}
