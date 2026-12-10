// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ScrollingStateColumnTest {

  @get:Rule val composeTestRule = createComposeRule()

  private fun node(tag: String) = composeTestRule.onNodeWithTag(tag)

  /** How far the column holding [COLUMN] can scroll, in dp. */
  private fun scrollRange(): Dp {
    val semantics = node(COLUMN).fetchSemanticsNode()
    val range = semantics.config[SemanticsProperties.VerticalScrollAxisRange].maxValue()
    return (range / composeTestRule.density.density).dp
  }

  private fun SemanticsNodeInteraction.top() = getBoundsInRoot().top

  private fun SemanticsNodeInteraction.bottom() = getBoundsInRoot().bottom

  @Test
  fun contentThatFits_isCentredByDefault_andDoesNotScroll() {
    composeTestRule.setContent {
      Box(Modifier.size(300.dp, 200.dp).testTag(SPACE)) {
        ScrollingStateColumn(contentModifier = Modifier.testTag(COLUMN)) {
          Spacer(Modifier.size(40.dp).testTag(ITEM))
        }
      }
    }

    assertEquals(0.dp, scrollRange())
    // The default arrangement centres the item in the 200dp: 80dp above and below it.
    assertEquals(80f, (node(ITEM).top() - node(SPACE).top()).value, 0.5f)
    assertEquals(80f, (node(SPACE).bottom() - node(ITEM).bottom()).value, 0.5f)
  }

  @Test
  fun contentTallerThanTheSpace_scrolls_andItsLastItemIsReachable() {
    composeTestRule.setContent {
      Box(Modifier.size(300.dp, 200.dp)) {
        ScrollingStateColumn(contentModifier = Modifier.testTag(COLUMN)) {
          Spacer(Modifier.height(150.dp))
          Text("last", Modifier.testTag(ITEM))
          Spacer(Modifier.height(150.dp))
        }
      }
    }

    assertTrue("scroll range ${scrollRange()}", scrollRange() > 0.dp)
    node(ITEM).performScrollTo().assertIsDisplayed()
  }

  @Test
  fun weightedChild_takesTheRoomLeft_whenTheContentFits() {
    composeTestRule.setContent {
      Box(Modifier.size(300.dp, 200.dp).testTag(SPACE)) {
        ScrollingStateColumn(
            modifier = Modifier.testTag(OUTER),
            contentModifier = Modifier.testTag(COLUMN),
            verticalArrangement = Arrangement.Top,
            horizontalAlignment = Alignment.Start,
        ) {
          Spacer(Modifier.height(40.dp))
          Spacer(Modifier.weight(1f))
          Text("bottom", Modifier.testTag(ITEM))
        }
      }
    }

    // As on the auth screens: the weighted spacer pushes the last item to the bottom.
    assertEquals(0.dp, scrollRange())
    assertEquals(node(SPACE).bottom().value, node(ITEM).bottom().value, 0.5f)
    assertEquals(node(SPACE).bottom().value, node(OUTER).bottom().value, 0.5f)
  }

  @Test
  fun scrollModifier_shrinksOnlyTheVisiblePart_notTheMinimumHeight() {
    composeTestRule.setContent {
      Box(Modifier.size(300.dp, 200.dp)) {
        ScrollingStateColumn(
            scrollModifier = Modifier.padding(bottom = 50.dp),
            contentModifier = Modifier.testTag(COLUMN),
        ) {
          Spacer(Modifier.size(40.dp))
        }
      }
    }

    // Still 200dp tall, as with imePadding on Sign in, but only 150dp shown: 50dp to scroll.
    assertEquals(50f, scrollRange().value, 0.5f)
  }

  @Test
  fun givenScrollState_isTheOneTheColumnScrolls() {
    lateinit var scrollState: ScrollState
    composeTestRule.setContent {
      scrollState = rememberScrollState()
      Box(Modifier.size(300.dp, 200.dp)) {
        ScrollingStateColumn(
            contentModifier = Modifier.testTag(COLUMN),
            scrollState = scrollState,
        ) {
          Spacer(Modifier.height(300.dp))
          Text("last", Modifier.testTag(ITEM))
        }
      }
    }

    node(ITEM).performScrollTo()
    composeTestRule.waitForIdle()
    assertTrue("offset ${scrollState.value}", scrollState.value > 0)
    assertEquals(scrollState.maxValue, scrollState.value)
  }

  private companion object {
    const val SPACE = "space"
    const val OUTER = "outer"
    const val COLUMN = "column"
    const val ITEM = "item"
  }
}
