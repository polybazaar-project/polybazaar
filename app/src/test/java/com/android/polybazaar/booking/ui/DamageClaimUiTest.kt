// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.booking.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DamageClaimUiTest {
  @get:Rule val composeTestRule = createComposeRule()

  @Test
  fun dialogOpensAlone() {
    composeTestRule.setContent {
      ReportDamageButton(
          bookingId = "cy",
          amount = 120.0,
          retry = false,
          lastNote = null,
          onSend = {},
      )
    }
    composeTestRule.onNodeWithTag(DamageClaimTags.REPORT_BUTTON).performClick()
    composeTestRule.onNodeWithTag(DamageClaimTags.FORM).assertIsDisplayed()
  }
}
