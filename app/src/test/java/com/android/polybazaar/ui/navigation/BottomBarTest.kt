// Co-authored-by: Copilot (Auto)
package com.android.polybazaar.ui.navigation

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.polybazaar.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
class BottomBarTest {
  @get:Rule val composeTestRule = createComposeRule()

  @Test
  fun labels_useThemeColorsAndTypography() {
    val colors = lightColorScheme(primary = Color.Red, onSurfaceVariant = Color.Blue)
    val typography = Typography(labelSmall = Typography().labelSmall.copy(fontSize = 19.sp))
    composeTestRule.setContent {
      MaterialTheme(colorScheme = colors, typography = typography) {
        AppBottomBar(currentRoute = Routes.BROWSE, onTabSelected = {})
      }
    }

    fun labelStyle(label: Int): TextStyle {
      val layouts = mutableListOf<TextLayoutResult>()
      val text = ApplicationProvider.getApplicationContext<Context>().getString(label)
      composeTestRule.onNodeWithText(text, useUnmergedTree = true).performSemanticsAction(
          SemanticsActions.GetTextLayoutResult
      ) {
        it(layouts)
      }
      return layouts.single().layoutInput.style
    }

    val selected = labelStyle(R.string.nav_browse)
    val unselected = labelStyle(R.string.nav_map)
    assertEquals(colors.primary, selected.color)
    assertEquals(colors.onSurfaceVariant, unselected.color)
    assertEquals(19.sp, selected.fontSize)
    assertEquals(19.sp, unselected.fontSize)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun selectedPill_usesThemePrimaryContainer() {
    val colors = lightColorScheme(primaryContainer = Color.Green)
    composeTestRule.setContent {
      MaterialTheme(colorScheme = colors) {
        AppBottomBar(currentRoute = Routes.BROWSE, onTabSelected = {})
      }
    }

    fun hasPillColor(tag: String): Boolean {
      val pixels = composeTestRule.onNodeWithTag(tag).captureToImage().toPixelMap()
      return (0 until pixels.height).any { y ->
        (0 until pixels.width).any { x -> pixels[x, y] == colors.primaryContainer }
      }
    }

    assertTrue(hasPillColor(BottomBarTags.BROWSE_TAB))
    assertFalse(hasPillColor(BottomBarTags.MAP_TAB))
  }
}
