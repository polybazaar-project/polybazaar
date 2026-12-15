// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.ui

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.TextUnit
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
import com.android.polybazaar.listing.model.ItemListing
import com.android.polybazaar.listing.model.ListingCategory
import com.android.polybazaar.listing.model.ListingRules.MAX_PHOTOS
import com.android.polybazaar.listing.model.ListingType
import com.android.polybazaar.listing.model.formatChf
import com.android.polybazaar.listing.ui.CreateListingScreenTags
import com.android.polybazaar.listing.ui.ListingTypeSelector
import com.android.polybazaar.listing.ui.PhotoPicker
import com.android.polybazaar.profile.ui.ProfileContent
import com.android.polybazaar.profile.ui.ProfileScreenTags
import com.android.polybazaar.toolbox.ui.ToolboxCardTags
import com.android.polybazaar.toolbox.ui.ToolboxContent
import com.android.polybazaar.toolbox.viewmodel.ToolboxUiState
import com.android.polybazaar.ui.navigation.AppBottomBar
import com.android.polybazaar.ui.navigation.BottomBarTags
import com.android.polybazaar.ui.navigation.Routes
import com.android.polybazaar.ui.theme.PolyBazaarTheme
import com.android.polybazaar.ui.theme.appFine
import java.time.Instant
import kotlin.math.abs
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

  /** The `appFine` size of the theme, the bar labels' size at the default font scale. */
  private var appFineSize: TextUnit = TextUnit.Unspecified

  private fun setBottomBar(
      fontScale: Float,
      currentRoute: String = Routes.BROWSE,
      onTabSelected: (String) -> Unit = {},
  ) =
      setContent(fontScale) {
        appFineSize = MaterialTheme.typography.appFine.fontSize
        AppBottomBar(currentRoute = currentRoute, onTabSelected = onTabSelected)
      }

  /** The label of each tab, in [tabTags] order: the full ones, or the [shortTabLabels]. */
  private fun tabLabelNodes(labels: List<Int> = tabLabels) = labels.map {
    textNode(context.getString(it))
  }

  /** The width of this text's first line on screen, in pixels. */
  private val TextLayoutResult.lineWidth: Float
    get() = getLineRight(0) - getLineLeft(0)

  /**
   * The width, in pixels, this text would have on one line at [fontSize], everything else as on
   * screen. An auto-sized text keeps its largest size in `layoutInput.style`, so its chosen size
   * only shows in its width.
   */
  private fun TextLayoutResult.lineWidthAt(fontSize: TextUnit): Float =
      TextMeasurer(layoutInput.fontFamilyResolver, layoutInput.density, layoutInput.layoutDirection)
          .measure(layoutInput.text, layoutInput.style.copy(fontSize = fontSize), maxLines = 1)
          .lineWidth

  /** Checks that this one-line text is shown at [fontSize], within a pixel. */
  private fun SemanticsNodeInteraction.assertShownAt(fontSize: TextUnit) {
    val layout = textLayout()
    assertEquals(layout.lineWidthAt(fontSize), layout.lineWidth, 1f)
  }

  /** The type selector in a full-width column tagged [SELECTOR], as on Create listing. */
  private fun setTypeSelector(fontScale: Float) =
      setContent(fontScale) {
        Column(modifier = Modifier.fillMaxWidth().testTag(SELECTOR)) {
          ListingTypeSelector(selected = ListingType.ITEM, onSelect = {})
        }
      }

  /**
   * The photo picker with no photo yet, in a full-width column tagged [PICKER], as on Create
   * listing. Taps on Take photo and Gallery are recorded in [taps].
   */
  private fun setPhotoPicker(fontScale: Float, taps: MutableList<String> = mutableListOf()) =
      setContent(fontScale) {
        Column(modifier = Modifier.fillMaxWidth().testTag(PICKER)) {
          PhotoPicker(
              photos = emptyList(),
              onAddPhotos = { taps += CreateListingScreenTags.PHOTO_PICKER },
              onTakePhoto = { taps += CreateListingScreenTags.TAKE_PHOTO },
              onRetakePhoto = {},
              onRemovePhoto = {},
          )
        }
      }

  private fun setToolbox(fontScale: Float, listing: ItemListing) =
      setContent(fontScale) {
        ToolboxContent(
            uiState = ToolboxUiState(listings = listOf(listing)),
            onRetry = {},
            onTypeSelected = {},
            modifier = Modifier.padding(horizontal = 18.dp),
        )
      }

  private fun node(tag: String) = composeTestRule.onNodeWithTag(tag, useUnmergedTree = true)

  /** The text node showing exactly [text]; headers and prices have no tag. */
  private fun textNode(text: String) =
      composeTestRule.onNode(hasText(text, substring = false), useUnmergedTree = true)

  private fun SemanticsNodeInteraction.bounds(): DpRect = getUnclippedBoundsInRoot()

  private val DpRect.height: Dp
    get() = bottom - top

  private val DpRect.width: Dp
    get() = right - left

  private fun DpRect.overlaps(other: DpRect) =
      left < other.right && other.left < right && top < other.bottom && other.top < bottom

  /** The Service and Item cards, in that order. */
  private fun typeCards() =
      node(CreateListingScreenTags.TYPE_SERVICE).bounds() to
          node(CreateListingScreenTags.TYPE_ITEM).bounds()

  /** Checks that the Item card is under the Service card, with the 10dp gap between them. */
  private fun assertTypeCardsStacked() {
    val (service, item) = typeCards()
    assertTrue(
        "Item ${item.top} is not under Service ${service.bottom}",
        item.top >= service.bottom + 10.dp,
    )
  }

  /** Checks that the Service and Item cards sit side by side, at the same height. */
  private fun assertTypeCardsSideBySide() {
    val (service, item) = typeCards()
    assertEquals(service.top, item.top)
    assertTrue(item.left >= service.right)
  }

  /** The Take photo and Gallery cards, in that order. */
  private fun photoCards() =
      node(CreateListingScreenTags.TAKE_PHOTO).bounds() to
          node(CreateListingScreenTags.PHOTO_PICKER).bounds()

  /** Checks that the Gallery card is under the Take photo card, with the 10dp gap between them. */
  private fun assertPhotoCardsStacked() {
    val (takePhoto, gallery) = photoCards()
    assertTrue(
        "Gallery ${gallery.top} is not under Take photo ${takePhoto.bottom}",
        gallery.top >= takePhoto.bottom + 10.dp,
    )
  }

  /** Checks that the Take photo and Gallery cards sit side by side, at the same height. */
  private fun assertPhotoCardsSideBySide() {
    val (takePhoto, gallery) = photoCards()
    assertEquals(takePhoto.top, gallery.top)
    assertTrue(gallery.left >= takePhoto.right)
  }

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

  @Test
  fun bottomBar_atLargeFont_showsEveryLabelWholeWithoutOverlapInEqualTabs() {
    setBottomBar(fontScale = 1.5f)

    val labels = tabLabelNodes(shortTabLabels).map { it.bounds() }
    labels.forEachIndexed { i, label ->
      labels.drop(i + 1).forEach { other ->
        assertFalse("Label $label overlaps $other", label.overlaps(other))
      }
    }
    val profileTab = node(BottomBarTags.PROFILE_TAB).bounds()
    assertFullyShown(textNode(context.getString(R.string.nav_profile)), container = profileTab)
    // The weights may round the widths to whole pixels: 1dp is a few pixels of tolerance.
    val widths = tabTags.map { node(it).bounds().width.value }
    assertTrue("Tab widths $widths differ", widths.max() - widths.min() < 1f)
  }

  @Test
  fun bottomBar_atLargeFont_eachTabOpensItsOwnRoute() {
    val selected = mutableListOf<String>()
    setBottomBar(fontScale = 1.5f, onTabSelected = { selected += it })

    tabTags.forEach { node(it).performClick() }

    assertEquals(
        listOf(Routes.BROWSE, Routes.MAP, Routes.CREATE_LISTING, Routes.INBOX, Routes.PROFILE),
        selected,
    )
  }

  @Test
  fun bottomBar_atLargestFont_showsEveryLabelWholeOnOneLineInsideItsTabWithoutOverlap() {
    setBottomBar(fontScale = 2f)

    val labels = tabLabelNodes(shortTabLabels)
    labels.zip(tabTags).forEach { (label, tag) ->
      assertEquals("Label of $tag has several lines", 1, label.textLayout().lineCount)
      assertFullyShown(label, container = node(tag).bounds())
    }
    val bounds = labels.map { it.bounds() }
    bounds.forEachIndexed { i, label ->
      bounds.drop(i + 1).forEach { other ->
        assertFalse("Label $label overlaps $other", label.overlaps(other))
      }
    }
  }

  @Test
  fun bottomBar_atLargestFont_neverShrinksALabelBelowItsDefaultSizeNorGrowsItPastAppFine() {
    setBottomBar(fontScale = 2f)

    tabLabelNodes(shortTabLabels).forEach { label ->
      val layout = label.textLayout()
      val text = layout.layoutInput.text
      // Sizes in sp grow with the font scale: appFine / 2 at 2.0x looks like appFine at 1.0x.
      val floor = layout.lineWidthAt(appFineSize / 2f)
      assertTrue("$text is smaller than at the default size", layout.lineWidth >= floor - 1f)
      val full = layout.lineWidthAt(appFineSize)
      assertTrue("$text is larger than appFine", layout.lineWidth <= full + 1f)
    }
  }

  @Test
  fun bottomBar_atLargestFont_keepsTheSelectedBoldLabelWholeOnOneLine() {
    setBottomBar(fontScale = 2f, currentRoute = Routes.INBOX)

    val label = textNode(context.getString(R.string.nav_conversations_short))
    assertEquals(1, label.textLayout().lineCount)
    assertFullyShown(label, container = node(BottomBarTags.CONVERSATIONS_TAB).bounds())
  }

  @Test
  fun bottomBar_atLargeFont_readsEachShortLabelInFullToAccessibilityServices() {
    setBottomBar(fontScale = 1.5f)

    listOf(
            R.string.nav_create_listing_short to R.string.nav_create_listing,
            R.string.nav_conversations_short to R.string.nav_conversations,
        )
        .forEach { (short, full) ->
          composeTestRule
              .onNode(
                  hasText(context.getString(short)) and
                      hasContentDescription(context.getString(full)),
                  useUnmergedTree = true,
              )
              .assertExists()
        }
  }

  @Test
  fun bottomBar_atLargeFont_keepsAShortLabelAtTheFullSize() {
    setBottomBar(fontScale = 1.5f)

    textNode(context.getString(R.string.nav_map)).assertShownAt(appFineSize)
  }

  @Test
  fun bottomBar_atLargestFont_eachTabOpensItsOwnRoute() {
    val selected = mutableListOf<String>()
    setBottomBar(fontScale = 2f, onTabSelected = { selected += it })

    tabTags.forEach { node(it).performClick() }

    assertEquals(
        listOf(Routes.BROWSE, Routes.MAP, Routes.CREATE_LISTING, Routes.INBOX, Routes.PROFILE),
        selected,
    )
  }

  @Test
  fun bottomBar_justBelowTheLargeFontScale_keepsEveryLabelAtTheFullSize() {
    setBottomBar(fontScale = 1.29f)

    tabLabelNodes().forEach { it.assertShownAt(appFineSize) }
  }

  @Test
  @Config(qualifiers = NARROW_PHONE)
  fun bottomBar_onANarrowPhoneAtLargestFont_showsEveryLabelWholeOnOneLineEvenWhenSelected() {
    setBottomBar(fontScale = 2f, currentRoute = Routes.INBOX)

    tabLabelNodes(shortTabLabels).zip(tabTags).forEach { (label, tag) ->
      assertEquals("Label of $tag has several lines", 1, label.textLayout().lineCount)
      assertFullyShown(label, container = node(tag).bounds())
    }
  }

  @Test
  @Config(qualifiers = NARROW_PHONE)
  fun bottomBar_onANarrowPhoneAtLargestFont_neverShrinksALabelBelowItsDefaultSize() {
    setBottomBar(fontScale = 2f)

    tabLabelNodes(shortTabLabels).forEach { label ->
      val layout = label.textLayout()
      val floor = layout.lineWidthAt(appFineSize / 2f)
      assertTrue(
          "${layout.layoutInput.text} is smaller than at the default size",
          layout.lineWidth >= floor - 1f,
      )
    }
  }

  @Test
  @Config(qualifiers = NARROW_PHONE)
  fun bottomBar_onANarrowPhoneJustBelowTheLargeFontScale_usesShortLabelsInEqualTabs() {
    setBottomBar(fontScale = 1.29f)

    // The full labels don't fit side by side: before, the Profile tab was crushed.
    tabLabelNodes(shortTabLabels).zip(tabTags).forEach { (label, tag) ->
      assertEquals("Label of $tag has several lines", 1, label.textLayout().lineCount)
      assertFullyShown(label, container = node(tag).bounds())
    }
    val widths = tabTags.map { node(it).bounds().width.value }
    assertTrue("Tab widths $widths differ", widths.max() - widths.min() < 1f)
  }

  @Test
  @Config(qualifiers = NARROW_PHONE)
  fun bottomBar_onANarrowPhoneAtDefaultFont_keepsTheFullLabelsAtTheFullSize() {
    setBottomBar(fontScale = 1f)

    tabLabelNodes().forEach { it.assertShownAt(appFineSize) }
  }

  @Test
  fun typeCards_atLargeFont_stackAndFillTheWidth() {
    setTypeSelector(fontScale = 1.5f)

    assertTypeCardsStacked()
    // The selector keeps an 18dp margin on each side.
    val width = node(SELECTOR).bounds().width - 36.dp
    val (service, item) = typeCards()
    assertTrue(abs((service.width - width).value) < 1f)
    assertTrue(abs((item.width - width).value) < 1f)
  }

  @Test
  fun typeCards_atDefaultFont_staySideBySide() {
    setTypeSelector(fontScale = 1f)

    assertTypeCardsSideBySide()
  }

  @Test
  fun typeCards_justBelowTheLargeFontScale_staySideBySide() {
    setTypeSelector(fontScale = 1.29f)

    assertTypeCardsSideBySide()
  }

  @Test
  fun typeCards_atTheLargeFontScale_stack() {
    setTypeSelector(fontScale = 1.3f)

    assertTypeCardsStacked()
  }

  @Test
  fun photoCards_atLargeFont_stackAndFillTheWidth() {
    setPhotoPicker(fontScale = 1.5f)

    assertPhotoCardsStacked()
    val width = node(PICKER).bounds().width
    val (takePhoto, gallery) = photoCards()
    assertTrue(abs((takePhoto.width - width).value) < 1f)
    assertTrue(abs((gallery.width - width).value) < 1f)
  }

  @Test
  fun photoCards_atLargestFont_showEachSubtitleWholeOnOneLineInsideItsCard() {
    setPhotoPicker(fontScale = 2f)

    val limit =
        context.resources.getQuantityString(R.plurals.listing_photo_limit, MAX_PHOTOS, MAX_PHOTOS)
    listOf(
            context.getString(R.string.listing_photo_take_help) to
                CreateListingScreenTags.TAKE_PHOTO,
            limit to CreateListingScreenTags.PHOTO_PICKER,
        )
        .forEach { (subtitle, card) ->
          // Side by side, the cards were so narrow that "Show its real condition" wrapped.
          val text = textNode(subtitle)
          assertEquals("$subtitle has several lines", 1, text.textLayout().lineCount)
          assertFullyShown(text, container = node(card).bounds())
        }
  }

  @Test
  fun photoCards_atDefaultFont_staySideBySide() {
    setPhotoPicker(fontScale = 1f)

    assertPhotoCardsSideBySide()
  }

  @Test
  fun photoCards_justBelowTheLargeFontScale_staySideBySide() {
    setPhotoPicker(fontScale = 1.29f)

    assertPhotoCardsSideBySide()
  }

  @Test
  fun photoCards_atTheLargeFontScale_stack() {
    setPhotoPicker(fontScale = 1.3f)

    assertPhotoCardsStacked()
  }

  @Test
  fun photoCards_atLargeFont_takePhotoAndGalleryEachCallTheirOwnAction() {
    val taps = mutableListOf<String>()
    setPhotoPicker(fontScale = 1.5f, taps = taps)

    node(CreateListingScreenTags.TAKE_PHOTO).performClick()
    node(CreateListingScreenTags.PHOTO_PICKER).performClick()

    assertEquals(
        listOf(CreateListingScreenTags.TAKE_PHOTO, CreateListingScreenTags.PHOTO_PICKER),
        taps,
    )
  }

  @Test
  fun toolbox_atLargeFont_wrapsALongTitleOnTwoLinesAndKeepsTheBadgeInTheRow() {
    val longTitle = "Professional cordless drill with two batteries, a charger and a case"
    setToolbox(
        fontScale = 1.5f,
        listing =
            ItemListing(ListingCategory.ITEM_TOOLS, 8.0, longTitle, "", listingId = "long")
                .copy(isPaused = true),
    )

    assertEquals(2, textNode(longTitle).textLayout().lineCount)
    val row = node(ToolboxCardTags.LISTING_ROW).bounds()
    val badge = node(ToolboxCardTags.PAUSED_BADGE).bounds()
    assertTrue(
        "Badge $badge is not inside the row $row",
        badge.right <= row.right && badge.bottom <= row.bottom,
    )
  }

  private companion object {
    /** A common narrow phone: a fifth of its width is tight for a bar label. */
    const val NARROW_PHONE = "w360dp-h800dp-xxhdpi"

    /** Test-only tag of the column holding the photo picker. */
    const val PICKER = "photo_picker_column"

    /** Test-only tag of the column holding the type selector. */
    const val SELECTOR = "type_selector"

    val tabTags =
        listOf(
            BottomBarTags.BROWSE_TAB,
            BottomBarTags.MAP_TAB,
            BottomBarTags.CREATE_LISTING_TAB,
            BottomBarTags.CONVERSATIONS_TAB,
            BottomBarTags.PROFILE_TAB,
        )

    val tabLabels =
        listOf(
            R.string.nav_browse,
            R.string.nav_map,
            R.string.nav_create_listing,
            R.string.nav_conversations,
            R.string.nav_profile,
        )

    /** The labels shown with large text, in [tabTags] order. */
    val shortTabLabels =
        listOf(
            R.string.nav_browse,
            R.string.nav_map,
            R.string.nav_create_listing_short,
            R.string.nav_conversations_short,
            R.string.nav_profile,
        )
  }
}
