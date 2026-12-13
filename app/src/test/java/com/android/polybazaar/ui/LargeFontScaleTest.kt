// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.polybazaar.R
import com.android.polybazaar.auth.model.User
import com.android.polybazaar.browse.ui.BrowseContent
import com.android.polybazaar.browse.ui.BrowseScreenTags
import com.android.polybazaar.browse.viewmodel.BrowseListing
import com.android.polybazaar.browse.viewmodel.BrowseUiState
import com.android.polybazaar.chat.model.Conversation
import com.android.polybazaar.chat.ui.InboxActions
import com.android.polybazaar.chat.ui.InboxContent
import com.android.polybazaar.chat.ui.InboxScreenTags
import com.android.polybazaar.chat.viewmodel.InboxConversation
import com.android.polybazaar.chat.viewmodel.InboxUiState
import com.android.polybazaar.chat.viewmodel.ListingStatus
import com.android.polybazaar.listing.model.ListingCategory
import com.android.polybazaar.listing.model.formatChf
import com.android.polybazaar.profile.ui.ProfileContent
import com.android.polybazaar.profile.ui.ProfileScreenTags
import com.android.polybazaar.ui.theme.PolyBazaarTheme
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The screens at a large system font size (#712): text that grows with the font stays whole inside
 * its card, header or tab, and at the default size nothing moves.
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h914dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE) // Measures the text for real, so a clipped line shows.
class LargeFontScaleTest {

  @get:Rule val composeTestRule = createComposeRule()

  private val context: Context = ApplicationProvider.getApplicationContext()

  private val drill = BrowseListing("drill", "Bosch drill set", ListingCategory.ITEM_TOOLS, 10.0)

  private val now = Instant.parse("2026-11-11T12:00:00Z")
  private val alice = User(uid = "alice", email = "", username = "Alice")
  private val conversation =
      Conversation(
          listingId = "drill",
          listingTitle = "Bosch drill set",
          renterUid = "me",
          lenderUid = alice.uid,
          lastMessageAt = now,
      )

  /** Renders [content] in the app theme, with the system font size set to [fontScale]. */
  private fun setContent(fontScale: Float, content: @Composable () -> Unit) {
    composeTestRule.setContent {
      val density = LocalDensity.current.density
      CompositionLocalProvider(LocalDensity provides Density(density, fontScale)) {
        PolyBazaarTheme(content)
      }
    }
  }

  private fun setBrowse(fontScale: Float) =
      setContent(fontScale) {
        BrowseContent(
            uiState = BrowseUiState(listings = listOf(drill)),
            onQueryChange = {},
            onTypeSelected = {},
            onCategorySelected = {},
            onRetry = {},
        )
      }

  private fun setProfile(fontScale: Float) =
      setContent(fontScale) {
        ProfileContent(
            profile = User(uid = "uid-1", email = "james.richard@epfl.ch", username = "james"),
            isLoading = false,
            error = null,
            onEditProfile = {},
            onOpenSettings = {},
        )
      }

  private fun setInbox(fontScale: Float) =
      setContent(fontScale) {
        InboxContent(
            state =
                InboxUiState(
                    conversations =
                        listOf(
                            InboxConversation(
                                conversation = conversation,
                                otherUser = alice,
                                listingTitle = conversation.listingTitle,
                                listingStatus = ListingStatus.ACTIVE,
                                listingPhotoPath = null,
                                isUnread = false,
                                isLastMessageMine = false,
                            )
                        ),
                    isLoading = false,
                ),
            actions = InboxActions(),
            now = now,
        )
      }

  private fun node(tag: String) = composeTestRule.onNodeWithTag(tag, useUnmergedTree = true)

  /** The text node showing exactly [text]; headers and prices have no tag. */
  private fun textNode(text: String) =
      composeTestRule.onNode(hasText(text, substring = false), useUnmergedTree = true)

  private fun SemanticsNodeInteraction.bounds(): DpRect = getUnclippedBoundsInRoot()

  private val DpRect.height: Dp
    get() = bottom - top

  /**
   * Checks that the text of [text] is fully shown: it lies inside [container] (when given), and its
   * layout is neither clipped at the bottom nor cut with an ellipsis.
   */
  private fun assertFullyShown(text: SemanticsNodeInteraction, container: DpRect? = null) {
    val bounds = text.bounds()
    container?.let {
      assertTrue(
          "Text $bounds is not inside $it",
          bounds.left >= it.left &&
              bounds.top >= it.top &&
              bounds.right <= it.right &&
              bounds.bottom <= it.bottom,
      )
    }
    // Not hasVisualOverflow: a text sized to its content is laid out at the full available width,
    // which counts as a width overflow although nothing is cut.
    val layout = text.textLayout()
    assertFalse("Text is clipped at the bottom", layout.didOverflowHeight)
    assertFalse("Text ends in an ellipsis", layout.isLineEllipsized(layout.lineCount - 1))
  }

  private fun SemanticsNodeInteraction.textLayout(): TextLayoutResult {
    val layouts = mutableListOf<TextLayoutResult>()
    performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
    return layouts.single()
  }

  @Test
  fun browse_atLargeFont_showsThePriceWholeInsideATallerCard() {
    setBrowse(fontScale = 1.5f)

    val card = node(BrowseScreenTags.LISTING_CARD).bounds()
    assertFullyShown(textNode(formatChf(10.0)), container = card)
    assertFullyShown(textNode(context.getString(R.string.browse_price_per_day)), container = card)
    assertTrue("Card is only ${card.height} high", card.height > 118.dp)
  }

  @Test
  fun browse_atDefaultFont_keepsTheCard118dpHigh() {
    setBrowse(fontScale = 1f)

    assertEquals(118.dp, node(BrowseScreenTags.LISTING_CARD).bounds().height)
  }

  @Test
  fun profile_atLargeFont_showsTheTitleWholeAboveTheProfileCard() {
    setProfile(fontScale = 1.5f)

    val title = textNode(context.getString(R.string.profile_title))
    assertFullyShown(title)
    // The identity card follows the header; the name is the first text inside it.
    val name = node(ProfileScreenTags.NAME).bounds()
    assertTrue(title.bounds().top >= 0.dp)
    assertTrue(title.bounds().bottom <= name.top)
  }

  @Test
  fun conversations_atLargeFont_showsTheTitleWholeAboveTheList() {
    setInbox(fontScale = 1.5f)

    val title = textNode(context.getString(R.string.inbox_title))
    assertFullyShown(title)
    // The list, starting with the "Messages" heading, follows the header.
    val list = node(InboxScreenTags.LIST).bounds()
    assertTrue(title.bounds().top >= 0.dp)
    assertTrue(title.bounds().bottom <= list.top)
  }

  @Test
  fun profileHeader_atDefaultFont_staysAt54dp() {
    setProfile(fontScale = 1f)

    // The settings button is centred in the header row, so the header is twice its centre high.
    val button = node(ProfileScreenTags.SETTINGS_BUTTON).bounds()
    assertEquals(54.dp, button.top + button.bottom)
  }

  @Test
  fun conversationsHeader_atDefaultFont_staysAt54dp() {
    setInbox(fontScale = 1f)

    // The list starts right under the header.
    assertEquals(54.dp, node(InboxScreenTags.LIST).bounds().top)
  }
}
