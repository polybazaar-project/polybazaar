// Co-authored-by: Copilot GPT-5.6 Terra
// Co-authored-by: Copilot (Auto)
// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.browse.ui

import android.Manifest
import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.polybazaar.R
import com.android.polybazaar.browse.viewmodel.BrowseFilters
import com.android.polybazaar.browse.viewmodel.BrowseListing
import com.android.polybazaar.browse.viewmodel.BrowseUiState
import com.android.polybazaar.browse.viewmodel.BrowseViewModel
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.listing.model.FakeListingRepository
import com.android.polybazaar.listing.model.ItemListing
import com.android.polybazaar.listing.model.ListingCategory
import com.android.polybazaar.listing.model.ListingLocation
import com.android.polybazaar.listing.model.ListingType
import com.android.polybazaar.listing.model.ServiceListing
import com.android.polybazaar.map.model.Campus
import com.android.polybazaar.map.model.FakeLocationRepository
import com.android.polybazaar.map.ui.MapLocationTags
import com.android.polybazaar.map.viewmodel.MapCentre
import com.android.polybazaar.map.viewmodel.RenterLocationViewModel
import com.android.polybazaar.photo.DecodedPhotoCache
import com.android.polybazaar.photo.FakePhotoDecoder
import com.android.polybazaar.photo.jpeg
import com.android.polybazaar.photo.solidImage
import com.android.polybazaar.testing.hasClickLabel
import com.android.polybazaar.ui.theme.PolyBazaarTheme
import com.android.polybazaar.ui.theme.TextPrimary
import com.android.polybazaar.ui.theme.Wordmark
import java.net.UnknownHostException
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
class BrowseScreenTest {

  @get:Rule val composeTestRule = createComposeRule()

  private val currentUid = "uid-me"

  /** Where the renter is, shared with the map. Undecided: the location permission isn't granted. */
  private val location = RenterLocationViewModel(FakeLocationRepository(), SavedStateHandle())

  private val sampleListings =
      listOf(
          ItemListing(ListingCategory.ITEM_TOOLS, 8.0, "Bosch drill set", "", listingId = "drill"),
          ItemListing(
              ListingCategory.ITEM_ELECTRONICS,
              12.0,
              "Mini projector",
              "",
              listingId = "projector",
          ),
          ItemListing(ListingCategory.ITEM_TOOLS, 5.0, "Claw hammer", "", listingId = "hammer"),
      )
  private val sampleCategories =
      listOf(ListingCategory.ITEM_TOOLS, ListingCategory.ITEM_ELECTRONICS)

  @Test
  fun search_filtersViewModelListings() {
    val viewModel =
        BrowseViewModel(FakeListingRepository(sampleListings), currentUid, location.centre)
    composeTestRule.setContent { BrowseScreen(viewModel = viewModel, locationViewModel = location) }

    composeTestRule.onNodeWithText("Bosch drill set").assertIsDisplayed()
    composeTestRule.onNodeWithTag(BrowseScreenTags.SEARCH_FIELD).performTextInput("projector")

    composeTestRule.onNodeWithText("Mini projector").assertIsDisplayed()
    composeTestRule.onNodeWithText("Bosch drill set").assertDoesNotExist()
  }

  @Test
  fun categoryFilter_showsOnlyListingsInCategory() {
    val viewModel =
        BrowseViewModel(FakeListingRepository(sampleListings), currentUid, location.centre)
    composeTestRule.setContent { BrowseScreen(viewModel = viewModel, locationViewModel = location) }

    clickCategory("Tools")

    composeTestRule.onNodeWithText("Bosch drill set").assertIsDisplayed()
    composeTestRule.onNodeWithText("Claw hammer").assertIsDisplayed()
    composeTestRule.onNodeWithText("Mini projector").assertDoesNotExist()
  }

  @Test
  fun categoryToggle_clearsCategoryFilter() {
    val viewModel =
        BrowseViewModel(FakeListingRepository(sampleListings), currentUid, location.centre)
    composeTestRule.setContent { BrowseScreen(viewModel = viewModel, locationViewModel = location) }

    clickCategory("Tools")
    clickCategory("Tools")

    composeTestRule.onNodeWithText("Bosch drill set").assertIsDisplayed()
    composeTestRule.onNodeWithText("Mini projector").assertIsDisplayed()
    composeTestRule.onNodeWithText("Claw hammer").assertIsDisplayed()
  }

  @Test
  fun searchAndCategoryTogether_showsIntersection() {
    val viewModel =
        BrowseViewModel(FakeListingRepository(sampleListings), currentUid, location.centre)
    composeTestRule.setContent { BrowseScreen(viewModel = viewModel, locationViewModel = location) }

    clickCategory("Tools")
    composeTestRule.onNodeWithTag(BrowseScreenTags.SEARCH_FIELD).performTextInput("hammer")

    composeTestRule.onNodeWithText("Claw hammer").assertIsDisplayed()
    composeTestRule.onNodeWithText("Bosch drill set").assertDoesNotExist()
    composeTestRule.onNodeWithText("Mini projector").assertDoesNotExist()
  }

  @Test
  fun browseHeader_displaysCorrectly() {
    composeTestRule.setContent { BrowseHeader() }
    composeTestRule.onNodeWithTag(BrowseScreenTags.HEADER).assertIsDisplayed()
  }

  @Test
  fun browseHeader_showsWordmark() {
    composeTestRule.setContent { BrowseHeader() }
    composeTestRule
        .onNodeWithTag(BrowseScreenTags.WORDMARK)
        .assertIsDisplayed()
        .assertTextEquals("PolyBazaar")
  }

  @Test
  fun browseHeader_showsDecorativeLogo() {
    composeTestRule.setContent { BrowseHeader() }
    composeTestRule
        .onNodeWithTag(BrowseScreenTags.LOGO)
        .assertIsDisplayed()
        .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
  }

  @Test
  fun browseHeader_wordmarkColoursPolyInInkAndBazaarInTerracotta() {
    composeTestRule.setContent { PolyBazaarTheme { BrowseHeader() } }
    val text =
        composeTestRule
            .onNodeWithTag(BrowseScreenTags.WORDMARK)
            .fetchSemanticsNode()
            .config[SemanticsProperties.Text]
            .single()
    val spans = text.spanStyles.filter { it.start < it.end }
    assertEquals(2, spans.size)
    val (poly, bazaar) = spans.sortedBy { it.start }
    assertEquals("Poly", text.text.substring(poly.start, poly.end))
    assertEquals(TextPrimary, poly.item.color)
    assertEquals("Bazaar", text.text.substring(bazaar.start, bazaar.end))
    assertEquals(Wordmark, bazaar.item.color)
  }

  @Test
  fun browseHeader_wordmarkUsesTheCurrentTheme() {
    val colors = lightColorScheme(onSurface = Color.Blue, tertiary = Color.Red)
    composeTestRule.setContent { MaterialTheme(colorScheme = colors) { BrowseHeader() } }
    val spans =
        composeTestRule
            .onNodeWithTag(BrowseScreenTags.WORDMARK)
            .fetchSemanticsNode()
            .config[SemanticsProperties.Text]
            .single()
            .spanStyles
            .filter { it.start < it.end }
            .sortedBy { it.start }
    assertEquals(colors.onSurface, spans[0].item.color)
    assertEquals(colors.tertiary, spans[1].item.color)
  }

  @Test
  fun searchField_displaysPlaceholder_whenEmpty() {
    composeTestRule.setContent { SearchField(query = "", onQueryChange = {}) }
    composeTestRule.onNodeWithTag(BrowseScreenTags.SEARCH_FIELD).assertIsDisplayed()
  }

  @Test
  fun searchField_showsQuery() {
    composeTestRule.setContent { SearchField(query = "test", onQueryChange = {}) }
    composeTestRule.onNodeWithText("test", substring = true).assertIsDisplayed()
  }

  @Test
  fun categorySelector_displaysAllCategories() {
    composeTestRule.setContent {
      CategorySelector(
          categories = sampleCategories,
          selectedCategory = null,
          onCategorySelected = {},
      )
    }
    composeTestRule.onNodeWithTag(BrowseScreenTags.CATEGORY_SELECTOR).assertIsDisplayed()
    composeTestRule.onNodeWithText(string(R.string.category_tools)).assertIsDisplayed()
    composeTestRule.onNodeWithText(string(R.string.category_electronics)).assertIsDisplayed()
  }

  @Test
  fun categorySelector_highlightsSelected() {
    composeTestRule.setContent {
      CategorySelector(
          categories = sampleCategories,
          selectedCategory = ListingCategory.ITEM_TOOLS,
          onCategorySelected = {},
      )
    }
    // Announced as selected, so TalkBack users know which filter is on.
    categoryChip("Tools").assertIsDisplayed().assertIsSelected()
    categoryChip("Electronics").assertIsNotSelected()
  }

  @Test
  fun categorySelector_withAllCategories_scrollsTheLastChipIntoViewAndSelectsIt() {
    var selected: ListingCategory? = null
    composeTestRule.setContent {
      Box(Modifier.width(NARROW_WIDTH)) {
        CategorySelector(
            categories = allCategories,
            selectedCategory = null,
            onCategorySelected = { selected = it },
        )
      }
    }

    val lastChip = categoryChip(allCategories.last())
    lastChip.assertIsNotDisplayed()

    lastChip.performScrollTo().assertIsDisplayed().performClick()

    assertEquals(allCategories.last(), selected)
  }

  // Real text measurement, so a squeezed chip would wrap its label onto several lines.
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Test
  fun categorySelector_withAllCategories_allChipsHaveTheSameHeight() {
    composeTestRule.setContent {
      Box(Modifier.width(NARROW_WIDTH)) {
        CategorySelector(
            categories = allCategories,
            selectedCategory = allCategories.last(),
            onCategorySelected = {},
        )
      }
    }

    val heights = allCategories.map { categoryChip(it).fetchSemanticsNode().size.height }
    assertTrue("chip heights differ: $heights", heights.all { it == heights.first() })
  }

  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Test
  fun categorySelector_heightDoesNotGrowWithMoreCategories() {
    val categories = mutableStateOf(sampleCategories)
    composeTestRule.setContent {
      Box(Modifier.width(NARROW_WIDTH)) {
        CategorySelector(
            categories = categories.value,
            selectedCategory = null,
            onCategorySelected = {},
        )
      }
    }
    val selector = composeTestRule.onNodeWithTag(BrowseScreenTags.CATEGORY_SELECTOR)
    val fewCategoriesHeight = selector.fetchSemanticsNode().size.height

    categories.value = allCategories
    composeTestRule.waitForIdle()

    assertEquals(fewCategoriesHeight, selector.fetchSemanticsNode().size.height)
  }

  @Test
  fun browseScreen_withListingsInEveryCategory_canFilterByTheLastCategory() {
    val listings =
        ListingCategory.entries.map {
          if (it.type == ListingType.ITEM) {
            ItemListing(it, 5.0, "${it.id} listing", "", listingId = it.id)
          } else {
            ServiceListing(it, 5.0, "${it.id} listing", "", listingId = it.id)
          }
        }
    val viewModel = BrowseViewModel(FakeListingRepository(listings), currentUid, location.centre)
    composeTestRule.setContent { BrowseScreen(viewModel = viewModel, locationViewModel = location) }
    composeTestRule.waitForIdle()
    // Read from the ViewModel, not recomputed here, so this still taps the chip the screen shows
    // last if the ViewModel orders categories differently.
    val lastCategory = viewModel.uiState.value.categories.last()
    val inLastCategory = listings.first { it.category == lastCategory }
    val inAnotherCategory = listings.first { it.category != lastCategory }

    openThePanel()
    val lastChip = categoryChip(lastCategory)
    lastChip.assertIsNotDisplayed()

    lastChip.performScrollTo().performClick()
    composeTestRule.onNodeWithTag(BrowseScreenTags.FILTER_APPLY).performScrollTo().performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithText(inLastCategory.title).assertIsDisplayed()
    composeTestRule.onNodeWithText(inAnotherCategory.title).assertDoesNotExist()
  }

  @Test
  fun listingCard_displaysAllInfo() {
    val listing =
        BrowseListing(
            "id1",
            "Test Item",
            ListingCategory.ITEM_TOOLS,
            15.0,
            distanceMeters = 2_534.0,
        )
    composeTestRule.setContent { ListingCard(listing) }

    composeTestRule.onNodeWithTag(BrowseScreenTags.LISTING_CARD).assertIsDisplayed()
    composeTestRule.onNodeWithText("Test Item").assertIsDisplayed()
    composeTestRule
        .onNodeWithText("${string(R.string.category_tools)} · About 3 km")
        .assertIsDisplayed()
    composeTestRule.onNodeWithText("CHF 15").assertIsDisplayed()
    composeTestRule.onNodeWithText(string(R.string.browse_price_per_day)).assertIsDisplayed()
  }

  @Test
  fun emptyListings_displaysPricingFormat() {
    val listing = ItemListing(ListingCategory.ITEM_OTHER, 10.0, "Test Item", "", listingId = "id1")
    val viewModel =
        BrowseViewModel(FakeListingRepository(listOf(listing)), currentUid, location.centre)
    composeTestRule.setContent { BrowseScreen(viewModel = viewModel, locationViewModel = location) }

    composeTestRule.onNodeWithText("Test Item").assertIsDisplayed()
    // Without a distance the card shows only the category, which is also a selector chip.
    composeTestRule
        .onNode(
            hasTestTag(BrowseScreenTags.LISTING_CARD) and hasText(string(R.string.category_other))
        )
        .assertIsDisplayed()
    composeTestRule.onNodeWithText("CHF 10").assertIsDisplayed()
    composeTestRule.onNodeWithText(string(R.string.browse_price_per_day)).assertIsDisplayed()
  }

  @Test
  fun multipleListingsDisplay_withCorrectMetadata() {
    val viewModel =
        BrowseViewModel(FakeListingRepository(sampleListings), currentUid, location.centre)
    composeTestRule.setContent { BrowseScreen(viewModel = viewModel, locationViewModel = location) }

    composeTestRule.onNodeWithText("Bosch drill set").assertIsDisplayed()
    composeTestRule.onNodeWithText("Mini projector").assertIsDisplayed()
    composeTestRule.onNodeWithText("Claw hammer").assertIsDisplayed()
  }

  @Test
  fun noResultsFound_stillShowsUI() {
    val viewModel =
        BrowseViewModel(FakeListingRepository(sampleListings), currentUid, location.centre)
    composeTestRule.setContent { BrowseScreen(viewModel = viewModel, locationViewModel = location) }

    composeTestRule.onNodeWithTag(BrowseScreenTags.SEARCH_FIELD).performTextInput("nonexistent")

    composeTestRule.onNodeWithText("Bosch drill set").assertDoesNotExist()
  }

  @Test
  fun preview_showsSampleListings() {
    composeTestRule.setContent { BrowseScreenPreview() }

    composeTestRule.onNodeWithText("Bosch drill set").assertIsDisplayed()
    composeTestRule.onNodeWithText("Mini projector").assertIsDisplayed()
  }

  @Test
  fun firstLoad_showsTheLoadingIndicatorUntilListingsArrive() {
    val gate = CompletableDeferred<Unit>()
    val repository = FakeListingRepository(sampleListings).apply { this.gate = gate }
    val viewModel = BrowseViewModel(repository, currentUid, location.centre)
    composeTestRule.setContent { BrowseScreen(viewModel = viewModel, locationViewModel = location) }

    composeTestRule.onNodeWithTag(BrowseScreenTags.LOADING_INDICATOR).assertIsDisplayed()
    composeTestRule.onNodeWithTag(BrowseScreenTags.LISTING_CARD).assertDoesNotExist()

    gate.complete(Unit)
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag(BrowseScreenTags.LOADING_INDICATOR).assertDoesNotExist()
    composeTestRule.onNodeWithText("Bosch drill set").assertIsDisplayed()
  }

  @Test
  fun reload_keepsTheListingsInsteadOfTheLoadingIndicator() {
    composeTestRule.setContent {
      BrowseContent(
          uiState = BrowseUiState(listings = listOf(drillCard), isLoading = true),
          onQueryChange = {},
          onTypeSelected = {},
          onCategorySelected = {},
          onRetry = {},
      )
    }

    composeTestRule.onNodeWithTag(BrowseScreenTags.LOADING_INDICATOR).assertDoesNotExist()
    composeTestRule.onNodeWithTag(BrowseScreenTags.LISTING_CARD).assertIsDisplayed()
  }

  @Test
  fun tappingAListingCard_opensThatListing() {
    val opened = mutableListOf<String>()
    composeTestRule.setContent {
      BrowseContent(
          uiState = BrowseUiState(listings = listOf(drillCard)),
          onQueryChange = {},
          onTypeSelected = {},
          onCategorySelected = {},
          onRetry = {},
          onOpenListing = { opened += it },
      )
    }

    composeTestRule
        .onNodeWithTag(BrowseScreenTags.LISTING_CARD)
        .assert(hasClickLabel(string(R.string.open_listing)))
        .performClick()

    assertEquals(listOf(drillCard.id), opened)
  }

  @Test
  fun listingCardWithoutOnClick_cannotBeTapped() {
    composeTestRule.setContent { ListingCard(drillCard) }

    composeTestRule.onNodeWithTag(BrowseScreenTags.LISTING_CARD).assertHasNoClickAction()
  }

  @Test
  fun error_showsItsMessageNextToTheListingsAlreadyShown() {
    var retries = 0
    composeTestRule.setContent {
      BrowseContent(
          uiState = BrowseUiState(listings = listOf(drillCard), error = AppError.NETWORK),
          onQueryChange = {},
          onTypeSelected = {},
          onCategorySelected = {},
          onRetry = { retries++ },
      )
    }

    composeTestRule
        .onNode(
            hasAnyAncestor(hasTestTag(BrowseScreenTags.ERROR)) and
                hasText(string(R.string.error_network))
        )
        .assertIsDisplayed()
    composeTestRule.onNodeWithTag(BrowseScreenTags.LISTING_CARD).assertIsDisplayed()
    composeTestRule.onNodeWithTag(BrowseScreenTags.RETRY_BUTTON).performClick()
    assertEquals(1, retries)
  }

  @Test
  fun retry_reloadsTheListingsAndHidesTheError() {
    val repository =
        FakeListingRepository(sampleListings).apply { failure = UnknownHostException("offline") }
    val viewModel = BrowseViewModel(repository, currentUid, location.centre)
    composeTestRule.setContent { BrowseScreen(viewModel = viewModel, locationViewModel = location) }
    composeTestRule.onNodeWithTag(BrowseScreenTags.ERROR).assertIsDisplayed()

    repository.failure = null
    composeTestRule.onNodeWithTag(BrowseScreenTags.RETRY_BUTTON).performClick()
    composeTestRule.waitForIdle()

    assertEquals(2, repository.getAllListingsCalls)
    composeTestRule.onNodeWithTag(BrowseScreenTags.ERROR).assertDoesNotExist()
    composeTestRule.onNodeWithText("Bosch drill set").assertIsDisplayed()
  }

  @Test
  fun listingCard_withoutDistance_showsOnlyTheCategory() {
    composeTestRule.setContent { ListingCard(drillCard) }

    composeTestRule
        .onNode(
            hasAnyAncestor(hasTestTag(BrowseScreenTags.LISTING_CARD)) and
                hasText(string(R.string.category_tools))
        )
        .assertTextEquals(string(R.string.category_tools))
    composeTestRule.onNodeWithText("·", substring = true).assertDoesNotExist()
  }

  @Test
  fun scrollingToTheLastListing_keepsTheSearchFieldAndScrollsTheHeaderAway() {
    showManyListingsScrolledToTheLast()

    composeTestRule.onNodeWithTag(BrowseScreenTags.SEARCH_FIELD).assertIsDisplayed()
    composeTestRule.onNodeWithTag(BrowseScreenTags.HEADER).assertDoesNotExist()
    assertLastListingIsClearOfTheSearchField()
  }

  @Config(qualifiers = "w640dp-h360dp-land")
  @Test
  fun scrollingToTheLastListingOnAShortWindow_showsItBelowTheSearchField() {
    showManyListingsScrolledToTheLast()

    composeTestRule.onNodeWithTag(BrowseScreenTags.SEARCH_FIELD).assertIsDisplayed()
    assertLastListingIsClearOfTheSearchField()
  }

  @Test
  fun typingAfterScrolling_filtersTheListings() {
    showManyListingsScrolledToTheLast()

    composeTestRule.onNodeWithTag(BrowseScreenTags.SEARCH_FIELD).performTextInput("10")

    composeTestRule.onNodeWithText("Listing 10").assertIsDisplayed()
    composeTestRule.onNodeWithText(LAST_LISTING).assertDoesNotExist()
  }

  private val drillCard =
      BrowseListing(
          id = "drill",
          title = "Bosch drill set",
          category = ListingCategory.ITEM_TOOLS,
          price = 8.0,
      )

  private fun showManyListingsScrolledToTheLast() {
    val listings =
        List(12) {
          ItemListing(ListingCategory.ITEM_TOOLS, 8.0, "Listing $it", "", listingId = "listing-$it")
        }
    val viewModel = BrowseViewModel(FakeListingRepository(listings), currentUid, location.centre)
    composeTestRule.setContent { BrowseScreen(viewModel = viewModel, locationViewModel = location) }
    composeTestRule
        .onNodeWithTag(BrowseScreenTags.SCREEN)
        .performScrollToNode(hasText(LAST_LISTING))
  }

  private fun assertLastListingIsClearOfTheSearchField() {
    val card =
        composeTestRule
            .onNode(hasTestTag(BrowseScreenTags.LISTING_CARD) and hasText(LAST_LISTING))
            .getBoundsInRoot()
    val search = composeTestRule.onNodeWithTag(BrowseScreenTags.SEARCH_FIELD).getBoundsInRoot()
    val screen = composeTestRule.onNodeWithTag(BrowseScreenTags.SCREEN).getBoundsInRoot()
    assertTrue(card.top >= search.bottom)
    assertTrue(card.bottom <= screen.bottom)
  }

  private fun string(id: Int, vararg args: Any): String =
      ApplicationProvider.getApplicationContext<android.content.Context>().getString(id, *args)

  // In the order the ViewModel offers them.
  private val allCategories =
      ListingCategory.entries.sortedWith(
          compareBy({ string(it.displayNameRes) }, { it.type != ListingType.ITEM })
      )

  // Cards show the category too, so this targets the chip in the category selector.
  private fun categoryChip(label: String): SemanticsNodeInteraction =
      composeTestRule.onNode(
          hasText(label) and hasAnyAncestor(hasTestTag(BrowseScreenTags.CATEGORY_SELECTOR))
      )

  private fun categoryChip(category: ListingCategory): SemanticsNodeInteraction =
      categoryChip(chipLabelOf(category))

  /** What the chip of [category] says, as [chipLabel] gives it. */
  private fun chipLabelOf(category: ListingCategory): String =
      when (category) {
        ListingCategory.ITEM_OTHER -> string(R.string.browse_category_other_items)
        ListingCategory.SERVICE_OTHER -> string(R.string.browse_category_other_services)
        else -> string(category.displayNameRes)
      }

  /** Opens the filter panel, taps the chip of [category] and taps "Show results". */
  private fun clickCategory(category: String) {
    inThePanel { categoryChip(category).performScrollTo().performClick() }
  }

  /** Opens the filter panel, does [choose] in it, then taps "Show results". */
  private fun inThePanel(choose: () -> Unit) {
    composeTestRule.onNodeWithTag(BrowseScreenTags.FILTER_BUTTON).performClick()
    composeTestRule.waitForIdle()
    choose()
    composeTestRule.onNodeWithTag(BrowseScreenTags.FILTER_APPLY).performScrollTo().performClick()
    composeTestRule.waitForIdle()
  }

  /** Opens the filter panel and leaves it open. */
  private fun openThePanel() {
    composeTestRule.onNodeWithTag(BrowseScreenTags.FILTER_BUTTON).performClick()
    composeTestRule.waitForIdle()
  }

  // Decoding a real photo needs Robolectric's native graphics. The photo is decoded on
  // Dispatchers.IO, which the test clock does not wait for, so the tests poll for it.

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun listingCard_withAPhoto_showsIt() {
    val listing =
        BrowseListing(
            "id1",
            "Test Item",
            ListingCategory.ITEM_TOOLS,
            15.0,
            "listings/id1/0",
        )
    composeTestRule.setContent { ListingCard(listing, photo = jpeg()) }

    composeTestRule.waitUntil(5_000) {
      composeTestRule
          .onAllNodes(hasTestTag(BrowseScreenTags.LISTING_PHOTO))
          .fetchSemanticsNodes()
          .isNotEmpty()
    }
    composeTestRule.onNodeWithTag(BrowseScreenTags.LISTING_PHOTO).assertIsDisplayed()
  }

  @Test
  fun listingCard_withoutAPhoto_showsNoPhoto() {
    val listing =
        BrowseListing(
            "id1",
            "Test Item",
            ListingCategory.ITEM_TOOLS,
            15.0,
            "listings/id1/0",
        )
    composeTestRule.setContent { ListingCard(listing) }

    composeTestRule.onNodeWithTag(BrowseScreenTags.LISTING_PHOTO).assertDoesNotExist()
    composeTestRule.onNodeWithText("Test Item").assertIsDisplayed()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun browseScreen_showsTheDownloadedPhotoOnItsCard() {
    val repository =
        FakeListingRepository(
            listOf(
                ItemListing(
                    ListingCategory.ITEM_TOOLS,
                    8.0,
                    "Bosch drill set",
                    "",
                    listingId = "drill",
                    imagePaths = listOf("listings/drill/0"),
                )
            )
        )
    repository.images["listings/drill/0"] = jpeg()
    val viewModel = BrowseViewModel(repository, currentUid, location.centre)
    composeTestRule.setContent { BrowseScreen(viewModel = viewModel, locationViewModel = location) }

    composeTestRule.waitUntil(5_000) {
      composeTestRule
          .onAllNodes(hasTestTag(BrowseScreenTags.LISTING_PHOTO), useUnmergedTree = true)
          .fetchSemanticsNodes()
          .isNotEmpty()
    }
    // The card is clickable, so it merges its children: the photo is in the unmerged tree only.
    composeTestRule
        .onNodeWithTag(BrowseScreenTags.LISTING_PHOTO, useUnmergedTree = true)
        .assertIsDisplayed()
  }

  // The card photo tests below decode through a FakePhotoDecoder, on the composition's own
  // coroutines, so the test clock controls them and each decode is counted.

  /** A Browse card's listing, with its photo at `listings/<id>/0`. */
  private fun cardListing(id: String) =
      BrowseListing(id, "Listing $id", ListingCategory.ITEM_TOOLS, 5.0, "listings/$id/0")

  /** Cards in a short [LazyColumn], as in Browse, each in a box tagged `card-<id>`. */
  @Composable
  private fun CardColumn(
      listings: List<BrowseListing>,
      photos: Map<String, ByteArray>,
      cache: DecodedPhotoCache,
      state: LazyListState = LazyListState(),
  ) {
    LazyColumn(state = state, modifier = Modifier.height(300.dp)) {
      items(listings, key = { it.id }) {
        Box(Modifier.testTag("card-${it.id}")) {
          ListingCard(it, photo = it.photoPath?.let(photos::get), photoCache = cache)
        }
      }
    }
  }

  /** The photo on the card of listing [id]. */
  private fun photoOn(id: String) =
      composeTestRule.onNode(
          hasTestTag(BrowseScreenTags.LISTING_PHOTO) and hasAnyAncestor(hasTestTag("card-$id")),
          useUnmergedTree = true,
      )

  /** The colour in the middle of the photo on the card of listing [id]. */
  private fun colourOfPhotoOn(id: String): Int {
    val pixels = photoOn(id).captureToImage().toPixelMap()
    return pixels[pixels.width / 2, pixels.height / 2].toArgb()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE) // Real bitmaps.
  fun listingCard_scrolledOffAndBack_showsItsPhotoAtOnceWithoutDecodingAgain() {
    val listings = (0 until 20).map { cardListing("$it") }
    val photos = listings.associate { it.photoPath!! to byteArrayOf(it.id.toByte()) }
    val decoder = FakePhotoDecoder()
    val cache = decoder.cache()
    val state = LazyListState()
    composeTestRule.setContent { CardColumn(listings, photos, cache, state) }
    photoOn("0").assertExists()

    composeTestRule.runOnIdle { state.requestScrollToItem(19) }
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("card-0").assertDoesNotExist()

    // Back on the first frame after scrolling: the photo shows, no placeholder in between.
    composeTestRule.mainClock.autoAdvance = false
    composeTestRule.runOnIdle { state.requestScrollToItem(0) }
    composeTestRule.mainClock.advanceTimeByFrame()
    photoOn("0").assertExists()

    assertEquals(1, decoder.decodesOf(photos.getValue("listings/0/0")))
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE) // Real bitmaps.
  fun listingCard_photoReplacedAtTheSamePath_showsTheNewPhoto() {
    val listing = cardListing("drill")
    val old = byteArrayOf(1)
    val edited = old.copyOf()
    val editedDecoding = CompletableDeferred<ImageBitmap>()
    val decoder = FakePhotoDecoder {
      if (it === old) solidImage(Color.Red.toArgb()) else editedDecoding.await()
    }
    val cache = decoder.cache()
    val photos = mutableStateOf(mapOf(listing.photoPath!! to old))
    composeTestRule.setContent { CardColumn(listOf(listing), photos.value, cache) }
    assertEquals(Color.Red.toArgb(), colourOfPhotoOn("drill"))

    // An edit put new bytes at the same Storage path, and Browse downloaded them again.
    photos.value = mapOf(listing.photoPath to edited)
    composeTestRule.waitForIdle()

    // While the new photo decodes, the old one is not shown.
    photoOn("drill").assertDoesNotExist()
    editedDecoding.complete(solidImage(Color.Blue.toArgb()))
    composeTestRule.waitForIdle()
    assertEquals(Color.Blue.toArgb(), colourOfPhotoOn("drill"))
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE) // Real bitmaps.
  fun listingCard_removedWhileItsPhotoDecodes_leavesTheOtherCardsAlone() {
    val kept = cardListing("kept")
    val removed = cardListing("removed")
    val removedPhoto = byteArrayOf(2)
    val removedDecoding = CompletableDeferred<ImageBitmap>()
    val decoder = FakePhotoDecoder {
      if (it === removedPhoto) removedDecoding.await() else solidImage(Color.Red.toArgb())
    }
    val cache = decoder.cache()
    val photos = mapOf(kept.photoPath!! to byteArrayOf(1), removed.photoPath!! to removedPhoto)
    val listings = mutableStateOf(listOf(kept, removed))
    composeTestRule.setContent { CardColumn(listings.value, photos, cache) }

    // Deleted or hidden while its photo is still decoding.
    listings.value = listOf(kept)
    composeTestRule.waitForIdle()
    removedDecoding.complete(solidImage(Color.Blue.toArgb()))
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag("card-removed").assertDoesNotExist()
    composeTestRule
        .onAllNodes(hasTestTag(BrowseScreenTags.LISTING_PHOTO), useUnmergedTree = true)
        .assertCountEquals(1)
    assertEquals(Color.Red.toArgb(), colourOfPhotoOn("kept"))
    // Its decode was cut short, so nothing was cached for it.
    assertNull(cache.cached(removedPhoto))
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE) // Real bitmaps.
  fun listingCard_photosArrivingOneByOne_leaveTheCardsAlreadyShownAsTheyAre() {
    val listings = (0 until 3).map { cardListing("$it") }
    val decoder = FakePhotoDecoder()
    val cache = decoder.cache()
    val photos = mutableStateOf(emptyMap<String, ByteArray>())
    composeTestRule.setContent { CardColumn(listings, photos.value, cache) }

    // Each download produces a new map, as BrowseViewModel does with each photo it adds.
    listings.forEach { listing ->
      composeTestRule.mainClock.autoAdvance = false
      photos.value = photos.value + (listing.photoPath!! to byteArrayOf(listing.id.toByte()))
      composeTestRule.mainClock.advanceTimeByFrame()
      // On the frame the new photo arrives, every card already shown keeps its photo.
      listings.takeWhile { it != listing }.forEach { shown -> photoOn(shown.id).assertExists() }
      composeTestRule.mainClock.autoAdvance = true
      composeTestRule.waitForIdle()
      photoOn(listing.id).assertExists()
    }

    photos.value.values.forEach { assertEquals(1, decoder.decodesOf(it)) }
    listings.forEach { photoOn(it.id).assertExists() }
  }

  /** One listing per category, items and services, titled after the category id. */
  private val everyCategory =
      ListingCategory.entries.map {
        if (it.type == ListingType.ITEM)
            ItemListing(it, 5.0, "${it.id} listing", "", listingId = it.id)
        else ServiceListing(it, 5.0, "${it.id} listing", "", listingId = it.id)
      }

  private fun showEveryCategory(): BrowseViewModel {
    val viewModel =
        BrowseViewModel(FakeListingRepository(everyCategory), currentUid, location.centre)
    composeTestRule.setContent { BrowseScreen(viewModel = viewModel, locationViewModel = location) }
    return viewModel
  }

  @Test
  fun typeSelector_startsOnAll() {
    showEveryCategory()
    openThePanel()

    composeTestRule.onNodeWithTag(BrowseScreenTags.TYPE_SELECTOR).assertIsDisplayed()
    composeTestRule.onNodeWithTag(BrowseScreenTags.TYPE_ALL).assertIsSelected()
    composeTestRule.onNodeWithTag(BrowseScreenTags.TYPE_ITEMS).assertIsNotSelected()
    composeTestRule.onNodeWithTag(BrowseScreenTags.TYPE_SERVICES).assertIsNotSelected()
  }

  @Test
  fun chips_tellTalkBackHowTheyChoose() {
    showEveryCategory()
    openThePanel()

    // The type row is one choice among three; a category chip turns off when tapped again.
    composeTestRule
        .onNodeWithTag(BrowseScreenTags.TYPE_SELECTOR)
        .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup))
    listOf(BrowseScreenTags.TYPE_ALL, BrowseScreenTags.TYPE_ITEMS, BrowseScreenTags.TYPE_SERVICES)
        .forEach {
          composeTestRule
              .onNodeWithTag(it)
              .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
        }
    categoryChip("Tools")
        .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Checkbox))
  }

  @Test
  fun choosingItems_showsOnlyItemsAndTheirCategories() {
    val viewModel = showEveryCategory()
    openThePanel()

    composeTestRule.onNodeWithTag(BrowseScreenTags.TYPE_ITEMS).performClick()

    // The panel offers only the categories of items, before anything is applied.
    composeTestRule.onNodeWithTag(BrowseScreenTags.TYPE_ITEMS).assertIsSelected()
    composeTestRule.onNodeWithTag(BrowseScreenTags.TYPE_ALL).assertIsNotSelected()
    categoryChip("Tools").assertExists()
    categoryChip("Tutoring").assertDoesNotExist()
    categoryChip(string(R.string.browse_category_other_services)).assertDoesNotExist()
    composeTestRule.onNodeWithTag(BrowseScreenTags.FILTER_APPLY).performScrollTo().performClick()
    composeTestRule.waitForIdle()

    assertTrue(
        viewModel.uiState.value.filteredListings.all { it.category.type == ListingType.ITEM }
    )
    composeTestRule.onNodeWithText("item_tools listing").assertExists()
    composeTestRule.onNodeWithText("service_tutoring listing").assertDoesNotExist()
    composeTestRule.onNodeWithTag(BrowseScreenTags.TYPE_PILL).assert(hasText("Items"))
  }

  @Test
  fun choosingServices_showsOnlyServicesAndTheirCategories() {
    val viewModel = showEveryCategory()

    inThePanel {
      composeTestRule.onNodeWithTag(BrowseScreenTags.TYPE_SERVICES).performClick()
      categoryChip("Tutoring").assertExists()
      categoryChip("Tools").assertDoesNotExist()
    }

    assertTrue(
        viewModel.uiState.value.filteredListings.all { it.category.type == ListingType.SERVICE }
    )
    composeTestRule.onNodeWithText("service_tutoring listing").assertExists()
    composeTestRule.onNodeWithText("item_tools listing").assertDoesNotExist()
  }

  @Test
  fun choosingAllAgain_showsEveryListing() {
    val viewModel = showEveryCategory()

    inThePanel { composeTestRule.onNodeWithTag(BrowseScreenTags.TYPE_SERVICES).performClick() }
    inThePanel { composeTestRule.onNodeWithTag(BrowseScreenTags.TYPE_ALL).performClick() }

    assertEquals(everyCategory.size, viewModel.uiState.value.filteredListings.size)
    composeTestRule.onNodeWithTag(BrowseScreenTags.TYPE_PILL).assertDoesNotExist()
  }

  @Test
  fun theTwoOtherCategories_haveTheirOwnChips() {
    showEveryCategory()
    openThePanel()

    categoryChip(ListingCategory.SERVICE_OTHER).performScrollTo().performClick()

    categoryChip(ListingCategory.SERVICE_OTHER).assertIsSelected()
    categoryChip(ListingCategory.ITEM_OTHER).assertIsNotSelected()
    composeTestRule.onNodeWithTag(BrowseScreenTags.FILTER_APPLY).performScrollTo().performClick()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("service_other listing").assertExists()
    composeTestRule.onNodeWithText("item_other listing").assertDoesNotExist()
    composeTestRule
        .onNodeWithTag(BrowseScreenTags.CATEGORY_PILL)
        .assert(hasText(string(R.string.browse_category_other_services)))
  }

  // Max price filter: the drill costs 8, the projector 12 and the hammer 5.

  private fun showSampleListings(): BrowseViewModel {
    val viewModel =
        BrowseViewModel(FakeListingRepository(sampleListings), currentUid, location.centre)
    composeTestRule.setContent { BrowseScreen(viewModel = viewModel, locationViewModel = location) }
    return viewModel
  }

  private fun openFilters() {
    composeTestRule.onNodeWithTag(BrowseScreenTags.FILTER_BUTTON).performClick()
    composeTestRule.waitForIdle()
  }

  /** Opens the filter panel, types [amount] as the max price and taps "Show results". */
  private fun applyMaxPrice(amount: String) {
    openFilters()
    composeTestRule.onNodeWithTag(BrowseScreenTags.MAX_PRICE_FIELD).performTextInput(amount)
    composeTestRule.onNodeWithTag(BrowseScreenTags.FILTER_APPLY).performClick()
    composeTestRule.waitForIdle()
  }

  /** Asserts that of the sample listings, exactly those titled [titles] are shown. */
  private fun assertShown(vararg titles: String) {
    sampleListings
        .map { it.title }
        .forEach { title ->
          if (title in titles) composeTestRule.onNodeWithText(title).assertIsDisplayed()
          else composeTestRule.onNodeWithText(title).assertDoesNotExist()
        }
  }

  @Test
  fun filterButton_opensThePanel() {
    showSampleListings()

    openFilters()

    composeTestRule.onNodeWithTag(BrowseScreenTags.FILTER_SHEET).assertIsDisplayed()
    composeTestRule.onNodeWithTag(BrowseScreenTags.MAX_PRICE_FIELD).assertIsDisplayed()
  }

  @Test
  fun maxPrice_showsOnlyListingsAtOrBelowIt_andClosesThePanel() {
    showSampleListings()

    applyMaxPrice("8")

    assertShown("Bosch drill set", "Claw hammer")
    composeTestRule.onNodeWithTag(BrowseScreenTags.FILTER_SHEET).assertDoesNotExist()
  }

  @Test
  fun maxPrice_showsARemovablePill() {
    showSampleListings()

    applyMaxPrice("8.5")

    composeTestRule
        .onNodeWithTag(BrowseScreenTags.MAX_PRICE_PILL)
        .assertIsDisplayed()
        .assert(hasText("≤ CHF 8.50"))
        .assert(hasClickLabel(string(R.string.browse_remove_filter)))
  }

  @Test
  fun filterButton_showsHowManyFiltersAreOn() {
    showSampleListings()
    val button = composeTestRule.onNodeWithTag(BrowseScreenTags.FILTER_BUTTON)
    button.assert(hasContentDescription("Filters"))
    composeTestRule
        .onNodeWithTag(BrowseScreenTags.FILTER_BADGE, useUnmergedTree = true)
        .assertDoesNotExist()

    applyMaxPrice("8")

    // TalkBack reads the count from the label, not from the badge a second time.
    button.assert(hasContentDescription("Filters, 1 on")).assert(!hasText("1"))
    composeTestRule
        .onNodeWithTag(BrowseScreenTags.FILTER_BADGE, useUnmergedTree = true)
        .assertIsDisplayed()
  }

  @Test
  fun thePill_removesTheMaxPrice() {
    val viewModel = showSampleListings()
    applyMaxPrice("8")

    composeTestRule.onNodeWithTag(BrowseScreenTags.MAX_PRICE_PILL).performClick()

    assertEquals(null, viewModel.uiState.value.filters.maxPrice)
    assertShown("Bosch drill set", "Mini projector", "Claw hammer")
    composeTestRule.onNodeWithTag(BrowseScreenTags.ACTIVE_FILTERS).assertDoesNotExist()
    composeTestRule
        .onNodeWithTag(BrowseScreenTags.FILTER_BADGE, useUnmergedTree = true)
        .assertDoesNotExist()
  }

  @Test
  fun clearInThePanel_removesTheMaxPriceAndClosesIt() {
    val viewModel = showSampleListings()
    applyMaxPrice("8")
    openFilters()

    composeTestRule.onNodeWithTag(BrowseScreenTags.FILTER_CLEAR).performClick()
    composeTestRule.waitForIdle()

    assertEquals(null, viewModel.uiState.value.filters.maxPrice)
    assertShown("Bosch drill set", "Mini projector", "Claw hammer")
    composeTestRule.onNodeWithTag(BrowseScreenTags.FILTER_SHEET).assertDoesNotExist()
  }

  @Test
  fun emptiedFieldAndShowResults_removesTheMaxPrice() {
    val viewModel = showSampleListings()
    applyMaxPrice("8")
    openFilters()

    composeTestRule.onNodeWithTag(BrowseScreenTags.MAX_PRICE_FIELD).performTextClearance()
    composeTestRule.onNodeWithTag(BrowseScreenTags.FILTER_APPLY).performClick()
    composeTestRule.waitForIdle()

    assertEquals(null, viewModel.uiState.value.filters.maxPrice)
    assertShown("Bosch drill set", "Mini projector", "Claw hammer")
  }

  @Test
  fun thePanel_opensWithTheMaxPriceSet() {
    showSampleListings()
    applyMaxPrice("8.5")

    openFilters()

    composeTestRule
        .onNodeWithTag(BrowseScreenTags.MAX_PRICE_FIELD)
        .assert(hasText("8.5", substring = true))
  }

  @Test
  fun anAmountOutOfRange_isRefused() {
    val viewModel = showSampleListings()
    openFilters()

    composeTestRule.onNodeWithTag(BrowseScreenTags.MAX_PRICE_FIELD).performTextInput("0")

    composeTestRule.onNodeWithTag(BrowseScreenTags.MAX_PRICE_ERROR).assertIsDisplayed()
    composeTestRule.onNodeWithTag(BrowseScreenTags.FILTER_APPLY).assertIsNotEnabled()
    assertEquals(null, viewModel.uiState.value.filters.maxPrice)
  }

  @Test
  fun anAmountWithAComma_canBeApplied() {
    val viewModel = showSampleListings()

    applyMaxPrice("12,5")

    assertEquals(12.5, viewModel.uiState.value.filters.maxPrice)
  }

  @Test
  fun maxPrice_combinesWithSearchAndCategory() {
    showSampleListings()
    applyMaxPrice("10")
    assertShown("Bosch drill set", "Claw hammer")

    clickCategory("Tools")
    composeTestRule.onNodeWithTag(BrowseScreenTags.SEARCH_FIELD).performTextInput("hammer")

    assertShown("Claw hammer")
  }

  @Test
  fun noMatch_offersToClearEveryFilter() {
    val viewModel = showSampleListings()
    composeTestRule.onNodeWithTag(BrowseScreenTags.NO_MATCH).assertDoesNotExist()
    composeTestRule.onNodeWithTag(BrowseScreenTags.SEARCH_FIELD).performTextInput("projector")
    clickCategory("Electronics")

    applyMaxPrice("5")

    assertShown()
    composeTestRule.onNodeWithTag(BrowseScreenTags.NO_MATCH).assertIsDisplayed()
    composeTestRule.onNodeWithTag(BrowseScreenTags.CLEAR_FILTERS_BUTTON).performClick()

    assertEquals(BrowseFilters(), viewModel.uiState.value.filters)
    assertShown("Bosch drill set", "Mini projector", "Claw hammer")
    composeTestRule.onNodeWithTag(BrowseScreenTags.NO_MATCH).assertDoesNotExist()
  }

  @Test
  fun noListingsAtAll_doesNotBlameTheFilters() {
    val viewModel = BrowseViewModel(FakeListingRepository(emptyList()), currentUid, location.centre)
    composeTestRule.setContent { BrowseScreen(viewModel = viewModel, locationViewModel = location) }

    applyMaxPrice("5")

    composeTestRule.onNodeWithTag(BrowseScreenTags.NO_MATCH).assertDoesNotExist()
  }

  @Test
  fun cards_showTheUnitOfTheirType() {
    val viewModel =
        BrowseViewModel(
            FakeListingRepository(
                listOf(
                    ItemListing(ListingCategory.ITEM_TOOLS, 8.0, "Drill", "", listingId = "drill"),
                    ServiceListing(
                        ListingCategory.SERVICE_TUTORING,
                        25.0,
                        "Math",
                        "",
                        listingId = "math",
                    ),
                )
            ),
            currentUid,
            location.centre,
        )
    composeTestRule.setContent { BrowseScreen(viewModel = viewModel, locationViewModel = location) }

    composeTestRule
        .onNode(hasTestTag(BrowseScreenTags.LISTING_CARD) and hasText("Drill"))
        .assert(hasText("CHF 8") and hasText("/ day"))
    composeTestRule
        .onNode(hasTestTag(BrowseScreenTags.LISTING_CARD) and hasText("Math"))
        .assert(hasText("CHF 25") and hasText("/ hour"))
  }

  @Test
  fun thePill_showsTheUnitOfTheChosenType() {
    showSampleListings()
    applyMaxPrice("10")
    val pill = composeTestRule.onNodeWithTag(BrowseScreenTags.MAX_PRICE_PILL)

    pill.assert(hasText("≤ CHF 10"))
    inThePanel { composeTestRule.onNodeWithTag(BrowseScreenTags.TYPE_ITEMS).performClick() }
    pill.assert(hasText("≤ CHF 10 / day"))
    inThePanel { composeTestRule.onNodeWithTag(BrowseScreenTags.TYPE_SERVICES).performClick() }
    pill.assert(hasText("≤ CHF 10 / hour"))
  }

  @Test
  fun thePanel_saysWhichUnitTheMaxPriceIsIn() {
    showSampleListings()

    openFilters()

    composeTestRule
        .onNodeWithText(string(R.string.browse_max_price_label).uppercase())
        .assertIsDisplayed()
    composeTestRule.onNodeWithText(string(R.string.browse_max_price_hint)).assertIsDisplayed()
  }

  // Type and category in the filter panel.

  @Test
  fun typeAndCategory_areChosenInThePanel_notOnTheScreen() {
    showSampleListings()

    composeTestRule.onNodeWithTag(BrowseScreenTags.TYPE_SELECTOR).assertDoesNotExist()
    composeTestRule.onNodeWithTag(BrowseScreenTags.CATEGORY_SELECTOR).assertDoesNotExist()
    openThePanel()
    composeTestRule.onNodeWithTag(BrowseScreenTags.TYPE_SELECTOR).assertIsDisplayed()
    composeTestRule.onNodeWithTag(BrowseScreenTags.CATEGORY_SELECTOR).assertIsDisplayed()
  }

  @Test
  fun aChoiceInThePanel_onlyAppliesWithShowResults() {
    val viewModel = showSampleListings()
    openThePanel()

    categoryChip("Tools").performClick()
    // Closed without "Show results", as with a swipe down or a tap outside.
    composeTestRule.runOnIdle { Espresso.pressBack() }
    composeTestRule.waitForIdle()

    assertEquals(BrowseFilters(), viewModel.uiState.value.filters)
    assertShown("Bosch drill set", "Mini projector", "Claw hammer")
  }

  @Test
  fun anotherTypeInThePanel_dropsACategoryOfTheFirstType() {
    val viewModel = showEveryCategory()

    inThePanel {
      categoryChip("Tools").performScrollTo().performClick()
      composeTestRule.onNodeWithTag(BrowseScreenTags.TYPE_SERVICES).performClick()
    }

    assertEquals(ListingType.SERVICE, viewModel.uiState.value.filters.type)
    assertEquals(null, viewModel.uiState.value.filters.category)
  }

  @Test
  fun typeAndCategoryPills_removeTheirFilter_andTheBadgeCountsEveryFilter() {
    val viewModel = showSampleListings()
    inThePanel {
      composeTestRule.onNodeWithTag(BrowseScreenTags.TYPE_ITEMS).performClick()
      categoryChip("Tools").performClick()
      composeTestRule.onNodeWithTag(BrowseScreenTags.MAX_PRICE_FIELD).performTextInput("10")
    }
    composeTestRule
        .onNodeWithTag(BrowseScreenTags.FILTER_BUTTON)
        .assert(hasContentDescription("Filters, 3 on"))
    composeTestRule.onNodeWithTag(BrowseScreenTags.TYPE_PILL).assert(hasText("Items"))
    composeTestRule.onNodeWithTag(BrowseScreenTags.CATEGORY_PILL).assert(hasText("Tools"))

    composeTestRule.onNodeWithTag(BrowseScreenTags.CATEGORY_PILL).performClick()
    composeTestRule.onNodeWithTag(BrowseScreenTags.TYPE_PILL).performClick()

    assertEquals(BrowseFilters(maxPrice = 10.0), viewModel.uiState.value.filters)
    composeTestRule.onNodeWithTag(BrowseScreenTags.CATEGORY_PILL).assertDoesNotExist()
    composeTestRule.onNodeWithTag(BrowseScreenTags.TYPE_PILL).assertDoesNotExist()
    composeTestRule
        .onNodeWithTag(BrowseScreenTags.FILTER_BUTTON)
        .assert(hasContentDescription("Filters, 1 on"))
  }

  @Test
  fun clearInThePanel_turnsOffTypeCategoryAndPrice_butKeepsTheSearch() {
    val viewModel = showSampleListings()
    composeTestRule.onNodeWithTag(BrowseScreenTags.SEARCH_FIELD).performTextInput("drill")
    inThePanel {
      composeTestRule.onNodeWithTag(BrowseScreenTags.TYPE_ITEMS).performClick()
      categoryChip("Tools").performClick()
    }
    openThePanel()

    composeTestRule.onNodeWithTag(BrowseScreenTags.FILTER_CLEAR).performClick()
    composeTestRule.waitForIdle()

    assertEquals(BrowseFilters(query = "drill"), viewModel.uiState.value.filters)
  }

  // ---- Distances (#467) ----

  /** Near EPFL, in Renens, in Lausanne, and one without a location, in no particular order. */
  private val spreadListings =
      listOf(
          locatedListing("Lausanne lamp", ListingLocation(46.52, 6.63, "Lausanne")),
          locatedListing("Mystery box", null),
          locatedListing("Renens bike", ListingLocation(46.54, 6.58, "Renens")),
          locatedListing("Campus kettle", ListingLocation(46.52, 6.56, "EPFL campus")),
      )

  private fun locatedListing(title: String, location: ListingLocation?) =
      ItemListing(
          ListingCategory.ITEM_TOOLS,
          8.0,
          title,
          "",
          listingId = title,
          location = location,
      )

  private fun showSpreadListings(onOpenListing: (String) -> Unit = {}) {
    val viewModel =
        BrowseViewModel(FakeListingRepository(spreadListings), currentUid, location.centre)
    composeTestRule.setContent {
      BrowseScreen(
          viewModel = viewModel,
          locationViewModel = location,
          onOpenListing = onOpenListing,
      )
    }
    composeTestRule.waitForIdle()
  }

  /** The cards' titles, top to bottom. */
  private fun shownTitles(): List<String> =
      composeTestRule
          .onAllNodes(hasTestTag(BrowseScreenTags.LISTING_CARD))
          .fetchSemanticsNodes()
          .sortedBy { it.boundsInRoot.top }
          .map { node ->
            spreadListings
                .first { listing ->
                  node.config.getOrNull(SemanticsProperties.Text).orEmpty().any {
                    it.text == listing.title
                  }
                }
                .title
          }

  /** The "Near you" row's text saying where distances are measured from. */
  private fun originText(id: Int, vararg args: Any) =
      hasText(string(id, *args)) and hasAnyAncestor(hasTestTag(BrowseScreenTags.DISTANCE_ORIGIN))

  private fun cardWith(title: String, text: String) =
      composeTestRule.onNode(
          hasTestTag(BrowseScreenTags.LISTING_CARD) and
              hasText(title) and
              hasText(text, substring = true)
      )

  @Test
  fun withoutALocation_offersToShowDistances_andCardsShowNone() {
    showSpreadListings()

    composeTestRule.onNodeWithTag(BrowseScreenTags.SHOW_DISTANCES_BUTTON).assertIsDisplayed()
    // Unlike the map, Browse doesn't ask before the renter wants distances.
    composeTestRule.onNodeWithTag(MapLocationTags.REASON_CARD).assertDoesNotExist()
    composeTestRule.onNodeWithText("km", substring = true).assertDoesNotExist()
  }

  @Test
  fun showDistances_thenNotNow_andACampus_measuresFromTheCampus() {
    showSpreadListings()

    composeTestRule.onNodeWithTag(BrowseScreenTags.SHOW_DISTANCES_BUTTON).performClick()
    composeTestRule.onNodeWithTag(MapLocationTags.REASON_CARD).assertIsDisplayed()
    composeTestRule.onNodeWithTag(MapLocationTags.NOT_NOW_BUTTON).performClick()
    composeTestRule.onNodeWithTag(MapLocationTags.campusButton(Campus.EPFL)).performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag(MapLocationTags.CHOOSER_CARD).assertDoesNotExist()
    composeTestRule
        .onNode(originText(R.string.browse_distance_from_campus, "EPFL"))
        .assertIsDisplayed()
    composeTestRule.onNodeWithTag(BrowseScreenTags.CHANGE_CAMPUS_BUTTON).assertIsDisplayed()
    cardWith("Campus kettle", "Under 1 km").assertIsDisplayed()
    cardWith("Renens bike", "About 3 km").assertIsDisplayed()
    cardWith("Lausanne lamp", "About 5 km").assertIsDisplayed()
  }

  @Test
  fun aKnownLocation_sortsNearestFirst_andThoseWithoutALocationLast() {
    location.chooseCampus(Campus.EPFL)

    showSpreadListings()

    assertEquals(listOf("Campus kettle", "Renens bike", "Lausanne lamp"), shownTitles().take(3))
    composeTestRule
        .onNodeWithTag(BrowseScreenTags.SCREEN)
        .performScrollToNode(hasText("Mystery box"))
    assertEquals("Mystery box", shownTitles().last())
    cardWith("Mystery box", string(R.string.category_tools)).assertIsDisplayed()
    composeTestRule
        .onNode(hasTestTag(BrowseScreenTags.LISTING_CARD) and hasText("Mystery box"))
        .assert(!hasText("km", substring = true))
  }

  @Test
  fun aGrantedPermission_measuresFromTheRenter_withoutAsking() {
    shadowOf(ApplicationProvider.getApplicationContext<Application>())
        .grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)

    showSpreadListings()

    composeTestRule.onNodeWithTag(MapLocationTags.REASON_CARD).assertDoesNotExist()
    composeTestRule.onNode(originText(R.string.browse_distance_from_you)).assertIsDisplayed()
    // The fake location is the EPFL campus centre.
    cardWith("Campus kettle", "Under 1 km").assertIsDisplayed()
  }

  @Test
  fun change_opensTheChooser_andCancelKeepsTheCampus() {
    location.chooseCampus(Campus.EPFL)
    showSpreadListings()

    composeTestRule.onNodeWithTag(BrowseScreenTags.CHANGE_CAMPUS_BUTTON).performClick()
    composeTestRule.onNodeWithTag(MapLocationTags.CHOOSER_CARD).assertIsDisplayed()
    composeTestRule.onNodeWithTag(MapLocationTags.CANCEL_BUTTON).performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag(MapLocationTags.CHOOSER_CARD).assertDoesNotExist()
    cardWith("Campus kettle", "Under 1 km").assertIsDisplayed()
  }

  @Test
  fun change_thenBack_closesTheChooser_andKeepsTheCampus() {
    location.chooseCampus(Campus.EPFL)
    showSpreadListings()

    composeTestRule.onNodeWithTag(BrowseScreenTags.CHANGE_CAMPUS_BUTTON).performClick()
    composeTestRule.onNodeWithTag(MapLocationTags.CHOOSER_CARD).assertIsDisplayed()
    Espresso.pressBack()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag(MapLocationTags.CHOOSER_CARD).assertDoesNotExist()
    // The shared centre is back on the campus too, so the map doesn't open on the chooser.
    assertEquals(MapCentre.OnCampus(Campus.EPFL), location.centre.value)
    composeTestRule
        .onNode(originText(R.string.browse_distance_from_campus, "EPFL"))
        .assertIsDisplayed()
    cardWith("Campus kettle", "Under 1 km").assertIsDisplayed()
  }

  // ---- The dim behind the location card (#709) ----

  /** The top of the location card tagged [cardTag], in pixels from the top of the screen. */
  private fun cardTop(cardTag: String): Float =
      composeTestRule.onNodeWithTag(cardTag).fetchSemanticsNode().boundsInRoot.top

  /** The listing shown first, top to bottom. */
  private fun firstListing() =
      composeTestRule.onNode(
          hasTestTag(BrowseScreenTags.LISTING_CARD) and hasText(shownTitles().first())
      )

  /**
   * A tap on the first listing, where it shows above the location card tagged [cardTag], so the tap
   * lands on the dim and not on the card.
   */
  private fun tapTheFirstListingAbove(cardTag: String) {
    val top = cardTop(cardTag)
    val listing = firstListing().fetchSemanticsNode().boundsInRoot
    assertTrue("The first listing must show above the card", listing.top < top)
    val y = (minOf(listing.bottom, top) - listing.top) / 2
    firstListing().performTouchInput { click(Offset(centerX, y)) }
    composeTestRule.waitForIdle()
  }

  @Test
  fun showDistances_thenTapAListingBehindTheCard_opensNothing_andClosesIt() {
    val opened = mutableListOf<String>()
    showSpreadListings(onOpenListing = { opened += it })

    composeTestRule.onNodeWithTag(BrowseScreenTags.SHOW_DISTANCES_BUTTON).performClick()
    tapTheFirstListingAbove(MapLocationTags.REASON_CARD)

    assertEquals(emptyList<String>(), opened)
    composeTestRule.onNodeWithTag(MapLocationTags.REASON_CARD).assertDoesNotExist()
    // Closed like Back: the renter still hasn't said where they are, and can ask again.
    assertEquals(MapCentre.Undecided, location.centre.value)
    composeTestRule.onNodeWithTag(BrowseScreenTags.SHOW_DISTANCES_BUTTON).performClick()
    composeTestRule.onNodeWithTag(MapLocationTags.REASON_CARD).assertIsDisplayed()
  }

  @Test
  fun change_thenTapTheDim_closesTheChooser_andKeepsTheCampus() {
    val opened = mutableListOf<String>()
    location.chooseCampus(Campus.EPFL)
    showSpreadListings(onOpenListing = { opened += it })

    composeTestRule.onNodeWithTag(BrowseScreenTags.CHANGE_CAMPUS_BUTTON).performClick()
    tapTheFirstListingAbove(MapLocationTags.CHOOSER_CARD)

    composeTestRule.onNodeWithTag(MapLocationTags.CHOOSER_CARD).assertDoesNotExist()
    // The shared centre is back on the campus too, as with Back.
    assertEquals(MapCentre.OnCampus(Campus.EPFL), location.centre.value)
    assertEquals(emptyList<String>(), opened)
  }

  @Test
  fun notNow_thenTapTheDim_closesTheChooser_andOpensNothing() {
    val opened = mutableListOf<String>()
    showSpreadListings(onOpenListing = { opened += it })

    composeTestRule.onNodeWithTag(BrowseScreenTags.SHOW_DISTANCES_BUTTON).performClick()
    composeTestRule.onNodeWithTag(MapLocationTags.NOT_NOW_BUTTON).performClick()
    composeTestRule.onNodeWithTag(MapLocationTags.CHOOSER_CARD).assertIsDisplayed()
    tapTheFirstListingAbove(MapLocationTags.CHOOSER_CARD)

    composeTestRule.onNodeWithTag(MapLocationTags.CHOOSER_CARD).assertDoesNotExist()
    assertEquals(emptyList<String>(), opened)
  }

  @Test
  fun aSwipeOnTheDimmedList_doesNotScrollIt() {
    showSpreadListings()
    composeTestRule.onNodeWithTag(BrowseScreenTags.SHOW_DISTANCES_BUTTON).performClick()
    val firstTop = firstListing().fetchSemanticsNode().boundsInRoot.top

    val startY = cardTop(MapLocationTags.REASON_CARD) - 1f
    composeTestRule.onRoot().performTouchInput { swipeUp(startY = startY, endY = 0f) }
    composeTestRule.waitForIdle()

    assertEquals(firstTop, firstListing().fetchSemanticsNode().boundsInRoot.top)
    composeTestRule.onNodeWithTag(MapLocationTags.REASON_CARD).assertIsDisplayed()
  }

  @Test
  fun aTapOnTheCardsBlankSpace_keepsItUp() {
    showSpreadListings()
    composeTestRule.onNodeWithTag(BrowseScreenTags.SHOW_DISTANCES_BUTTON).performClick()

    composeTestRule.onNodeWithText(string(R.string.map_location_reason_title)).performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag(MapLocationTags.REASON_CARD).assertIsDisplayed()
  }

  @Test
  fun afterTheCardCloses_tappingAListing_opensIt() {
    val opened = mutableListOf<String>()
    showSpreadListings(onOpenListing = { opened += it })
    composeTestRule.onNodeWithTag(BrowseScreenTags.SHOW_DISTANCES_BUTTON).performClick()
    tapTheFirstListingAbove(MapLocationTags.REASON_CARD)

    firstListing().performClick()

    assertEquals(listOf(shownTitles().first()), opened)
  }

  @Test
  fun distanceLabel_isRoundedToWhatTheGridAllows() {
    val labels = mutableListOf<String>()
    composeTestRule.setContent {
      listOf(0.0, 999.0, 1_000.0, 1_499.0, 1_500.0, 2_534.0, 4_837.0, 12_400.0).forEach {
        labels += distanceLabel(it)
      }
    }
    composeTestRule.waitForIdle()

    // Listings sit on a grid of about 500 m (#666): anything closer than 1 km reads "Under 1 km".
    assertEquals(
        listOf(
            "Under 1 km",
            "Under 1 km",
            "About 1 km",
            "About 1 km",
            "About 2 km",
            "About 3 km",
            "About 5 km",
            "About 12 km",
        ),
        labels.take(8),
    )
  }
}

private const val LAST_LISTING = "Listing 11"

// Narrower than all category chips together, so the chip row overflows.
private val NARROW_WIDTH = 360.dp
