// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.browse.ui

import android.content.Context
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.android.polybazaar.listing.model.ListingCategory

/**
 * Taps [category]'s chip in Browse's filter panel, then "Show results". The chip is looked up
 * inside the panel's category selector, since the cards show their category name too.
 */
fun ComposeTestRule.chooseBrowseCategory(category: ListingCategory) {
  onNodeWithTag(BrowseScreenTags.FILTER_BUTTON).performClick()
  waitForIdle()
  val name = ApplicationProvider.getApplicationContext<Context>().getString(category.displayNameRes)
  onNode(hasText(name) and hasAnyAncestor(hasTestTag(BrowseScreenTags.CATEGORY_SELECTOR)))
      .performClick()
  onNodeWithTag(BrowseScreenTags.FILTER_APPLY).performClick()
  waitForIdle()
}
