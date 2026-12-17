// Co-authored-by: Claude Code (Claude Opus 5.5)
// Co-authored-by: Copilot (Auto)
package com.android.polybazaar.toolbox.ui

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.polybazaar.R
import com.android.polybazaar.booking.model.Booking
import com.android.polybazaar.booking.model.BookingStatus
import com.android.polybazaar.booking.model.FakeBookingRepository
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.listing.model.FakeListingRepository
import com.android.polybazaar.listing.model.ItemListing
import com.android.polybazaar.listing.model.ListingCategory
import com.android.polybazaar.listing.model.ListingType
import com.android.polybazaar.listing.model.ServiceListing
import com.android.polybazaar.testing.hasClickLabel
import com.android.polybazaar.toolbox.model.FakeToolboxSyncLog
import com.android.polybazaar.toolbox.viewmodel.ToolboxUiState
import com.android.polybazaar.toolbox.viewmodel.ToolboxViewModel
import com.android.polybazaar.ui.theme.PolyBazaarTheme
import java.net.UnknownHostException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
class ToolboxCardTest {

  @get:Rule val composeTestRule = createComposeRule()

  private val bookings = FakeBookingRepository()
  private val uid = "owner-uid"
  private val syncLog = FakeToolboxSyncLog()
  private val today = LocalDate.of(2026, 11, 19)

  private val myListings =
      listOf(
          ItemListing(ListingCategory.ITEM_TOOLS, 8.0, "Bosch drill set", "", listingId = "drill"),
          ServiceListing(
              ListingCategory.SERVICE_TUTORING,
              25.5,
              "Math tutoring",
              "",
              listingId = "math",
          ),
      )

  @Test
  fun loading_showsTheSpinner() {
    setContent(ToolboxUiState(isLoading = true))

    composeTestRule.onNodeWithTag(ToolboxCardTags.LOADING_INDICATOR).assertIsDisplayed()
    composeTestRule.onNodeWithTag(ToolboxCardTags.EMPTY).assertDoesNotExist()
  }

  @Test
  fun noListings_showsTheEmptyMessageAndNoFilterButtons() {
    setContent(ToolboxUiState())

    composeTestRule
        .onNodeWithTag(ToolboxCardTags.EMPTY)
        .assertIsDisplayed()
        .assertTextEquals(string(R.string.toolbox_empty))
    composeTestRule.onNodeWithTag(ToolboxCardTags.LOADING_INDICATOR).assertDoesNotExist()
    composeTestRule.onNodeWithTag(ToolboxCardTags.FILTER_ALL).assertDoesNotExist()
    composeTestRule.onNodeWithTag(ToolboxCardTags.FILTER_ITEMS).assertDoesNotExist()
    composeTestRule.onNodeWithTag(ToolboxCardTags.FILTER_SERVICES).assertDoesNotExist()
    composeTestRule.onNodeWithTag(ToolboxCardTags.FILTER_EMPTY).assertDoesNotExist()
  }

  @Test
  fun listings_selectAllByDefaultAndShowAllRows() {
    setContent(ToolboxUiState(listings = myListings))

    composeTestRule
        .onNodeWithTag(ToolboxCardTags.FILTER_ALL)
        .assertIsDisplayed()
        .assertIsSelected()
        .assertTextEquals(string(R.string.toolbox_filter_all))
    composeTestRule
        .onNodeWithTag(ToolboxCardTags.FILTER_ITEMS)
        .assertIsDisplayed()
        .assertIsNotSelected()
        .assertTextEquals(string(R.string.toolbox_filter_items))
    composeTestRule
        .onNodeWithTag(ToolboxCardTags.FILTER_SERVICES)
        .assertIsDisplayed()
        .assertIsNotSelected()
        .assertTextEquals(string(R.string.toolbox_filter_services))
    composeTestRule.onAllNodesWithTag(ToolboxCardTags.LISTING_ROW).assertCountEquals(2)
    composeTestRule.onNodeWithTag(ToolboxCardTags.FILTER_EMPTY).assertDoesNotExist()
  }

  @Test
  fun listings_showTheFilterButtonsBelowTheTitle() {
    setContent(ToolboxUiState(listings = myListings))

    val title =
        composeTestRule
            .onNodeWithText(string(R.string.toolbox_title))
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
    val all = composeTestRule.onNodeWithTag(ToolboxCardTags.FILTER_ALL).getUnclippedBoundsInRoot()
    val items =
        composeTestRule.onNodeWithTag(ToolboxCardTags.FILTER_ITEMS).getUnclippedBoundsInRoot()
    val services =
        composeTestRule.onNodeWithTag(ToolboxCardTags.FILTER_SERVICES).getUnclippedBoundsInRoot()
    // The buttons sit on their own line under the title: All, Items, Services.
    for (button in listOf(all, items, services)) assertTrue(title.bottom <= button.top)
    assertTrue(all.right <= items.left)
    assertTrue(items.right <= services.left)
    val firstRow =
        composeTestRule.onAllNodesWithTag(ToolboxCardTags.LISTING_ROW)[0].getUnclippedBoundsInRoot()
    assertTrue(items.bottom <= firstRow.top)
  }

  @Test
  @Config(qualifiers = "w360dp")
  @GraphicsMode(GraphicsMode.Mode.NATIVE) // Measures the text for real, so truncation shows.
  fun narrowScreen_showsTheWholeTitle() {
    // The profile screen pads the card by 18dp on each side.
    composeTestRule.setContent {
      ToolboxContent(
          uiState = ToolboxUiState(listings = myListings),
          onRetry = {},
          onTypeSelected = {},
          modifier = Modifier.padding(horizontal = 18.dp),
      )
    }

    val layouts = mutableListOf<TextLayoutResult>()
    composeTestRule.onNodeWithText(string(R.string.toolbox_title)).performSemanticsAction(
        SemanticsActions.GetTextLayoutResult
    ) {
      it(layouts)
    }
    assertFalse(layouts.single().isLineEllipsized(0))
  }

  @Test
  fun listings_showOneBoxEachWithTitleCategoryAndPriceWithItsUnit() {
    setContent(ToolboxUiState(listings = myListings))

    val rows = composeTestRule.onAllNodesWithTag(ToolboxCardTags.LISTING_ROW)
    rows.assertCountEquals(2)
    // Each row is one button, so its texts are merged into it.
    val perDay = string(R.string.browse_price_per_day)
    rows[0].assert(hasText("Bosch drill set"))
    rows[0].assert(hasText("${string(R.string.category_tools)} · "))
    rows[0].assert(hasText("CHF 8"))
    rows[0].assert(hasText(perDay))
    rows[1].assert(hasText("Math tutoring"))
    rows[1].assert(hasText("${string(R.string.category_tutoring)} · "))
    rows[1].assert(hasText("CHF 25.50"))
    // The tutoring is a service, priced per hour (#292).
    rows[1].assert(hasText(string(R.string.browse_price_per_hour)))
    // The listing type is no longer written out on the rows.
    composeTestRule.onNodeWithText(string(R.string.listing_offer_item)).assertDoesNotExist()
    composeTestRule.onNodeWithText(string(R.string.listing_offer_service)).assertDoesNotExist()
    composeTestRule.onNodeWithTag(ToolboxCardTags.EMPTY).assertDoesNotExist()
  }

  @Test
  fun pausedListing_showsThePausedBadgeOnItsRowOnly() {
    val listings = listOf((myListings[0] as ItemListing).copy(isPaused = true), myListings[1])
    setContent(ToolboxUiState(listings = listings))

    val paused = string(R.string.listing_detail_paused).uppercase()
    composeTestRule
        .onAllNodesWithTag(ToolboxCardTags.PAUSED_BADGE, useUnmergedTree = true)
        .assertCountEquals(1)[0]
        .assertTextEquals(paused)
        .assertIsDisplayed()
    // Each row is one button, so the badge's text is merged into the row it belongs to.
    val rows = composeTestRule.onAllNodesWithTag(ToolboxCardTags.LISTING_ROW)
    rows[0].assert(hasText("Bosch drill set")).assert(hasText(paused))
    rows[1].assert(hasText("Math tutoring")).assert(!hasText(paused))
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE) // Measures the text for real, so heights are real.
  fun pausedRow_isAsTallAsAnActiveRow() {
    val listings = listOf((myListings[0] as ItemListing).copy(isPaused = true), myListings[1])
    // The app's theme, since its line height is what sets the title's height.
    composeTestRule.setContent {
      PolyBazaarTheme {
        ToolboxContent(
            uiState = ToolboxUiState(listings = listings),
            onRetry = {},
            onTypeSelected = {},
        )
      }
    }

    val rows = composeTestRule.onAllNodesWithTag(ToolboxCardTags.LISTING_ROW)
    val paused = rows[0].getUnclippedBoundsInRoot()
    val active = rows[1].getUnclippedBoundsInRoot()
    assertEquals(active.bottom - active.top, paused.bottom - paused.top)
  }

  @Test
  fun activeListings_showNoPausedBadge() {
    setContent(ToolboxUiState(listings = myListings))

    composeTestRule
        .onAllNodesWithTag(ToolboxCardTags.PAUSED_BADGE, useUnmergedTree = true)
        .assertCountEquals(0)
  }

  @Test
  @Config(qualifiers = "w360dp")
  @GraphicsMode(GraphicsMode.Mode.NATIVE) // Measures the text for real, so truncation shows.
  fun pausedListingWithALongTitle_wrapsThenCutsTheTitleAndKeepsTheBadgeInTheRow() {
    val longTitle = "Professional cordless drill with two batteries, a charger and a case"
    val listing =
        ItemListing(ListingCategory.ITEM_TOOLS, 8.0, longTitle, "", listingId = "long")
            .copy(isPaused = true)
    composeTestRule.setContent {
      ToolboxContent(
          uiState = ToolboxUiState(listings = listOf(listing)),
          onRetry = {},
          onTypeSelected = {},
          modifier = Modifier.padding(horizontal = 18.dp),
      )
    }

    val row = composeTestRule.onNodeWithTag(ToolboxCardTags.LISTING_ROW).getUnclippedBoundsInRoot()
    val badge =
        composeTestRule
            .onNodeWithTag(ToolboxCardTags.PAUSED_BADGE, useUnmergedTree = true)
            .assertIsDisplayed()
            .getUnclippedBoundsInRoot()
    assertTrue(badge.right <= row.right)
    val layouts = mutableListOf<TextLayoutResult>()
    composeTestRule.onNodeWithText(longTitle, useUnmergedTree = true).performSemanticsAction(
        SemanticsActions.GetTextLayoutResult
    ) {
      it(layouts)
    }
    assertTrue(layouts.single().isLineEllipsized(1))
  }

  @Test
  fun itemsSelected_showsOnlyItemsAndSelectsTheItemsButton() {
    setContent(ToolboxUiState(listings = myListings, selectedType = ListingType.ITEM))

    composeTestRule.onNodeWithTag(ToolboxCardTags.FILTER_ITEMS).assertIsSelected()
    composeTestRule.onNodeWithTag(ToolboxCardTags.FILTER_ALL).assertIsNotSelected()
    composeTestRule.onNodeWithTag(ToolboxCardTags.FILTER_SERVICES).assertIsNotSelected()
    composeTestRule.onAllNodesWithTag(ToolboxCardTags.LISTING_ROW).assertCountEquals(1)
    composeTestRule.onNodeWithText("Bosch drill set").assertIsDisplayed()
    composeTestRule.onNodeWithText("Math tutoring").assertDoesNotExist()
  }

  @Test
  fun servicesSelected_showsOnlyServicesAndSelectsTheServicesButton() {
    setContent(ToolboxUiState(listings = myListings, selectedType = ListingType.SERVICE))

    composeTestRule.onNodeWithTag(ToolboxCardTags.FILTER_SERVICES).assertIsSelected()
    composeTestRule.onNodeWithTag(ToolboxCardTags.FILTER_ALL).assertIsNotSelected()
    composeTestRule.onNodeWithTag(ToolboxCardTags.FILTER_ITEMS).assertIsNotSelected()
    composeTestRule.onAllNodesWithTag(ToolboxCardTags.LISTING_ROW).assertCountEquals(1)
    composeTestRule.onNodeWithText("Math tutoring").assertIsDisplayed()
    composeTestRule.onNodeWithText("Bosch drill set").assertDoesNotExist()
  }

  @Test
  fun filterButtons_reportTheTappedType() {
    val tapped = mutableListOf<ListingType?>()
    setContent(ToolboxUiState(listings = myListings), onTypeSelected = { tapped += it })

    composeTestRule.onNodeWithTag(ToolboxCardTags.FILTER_ITEMS).performClick()
    composeTestRule.onNodeWithTag(ToolboxCardTags.FILTER_SERVICES).performClick()
    composeTestRule.onNodeWithTag(ToolboxCardTags.FILTER_ALL).performClick()

    // All reports null: no type filter.
    assertEquals(listOf(ListingType.ITEM, ListingType.SERVICE, null), tapped)
  }

  @Test
  fun itemsSelectedWithNoItems_showsTheItemsMessageAndKeepsTheButtons() {
    setContent(ToolboxUiState(listings = listOf(myListings[1]), selectedType = ListingType.ITEM))

    composeTestRule
        .onNodeWithTag(ToolboxCardTags.FILTER_EMPTY)
        .assertIsDisplayed()
        .assertTextEquals(string(R.string.toolbox_empty_items))
    composeTestRule.onNodeWithTag(ToolboxCardTags.FILTER_ITEMS).assertIsSelected()
    composeTestRule.onNodeWithTag(ToolboxCardTags.FILTER_SERVICES).assertIsDisplayed()
    composeTestRule.onNodeWithTag(ToolboxCardTags.LISTING_ROW).assertDoesNotExist()
    composeTestRule.onNodeWithTag(ToolboxCardTags.EMPTY).assertDoesNotExist()
  }

  @Test
  fun servicesSelectedWithNoServices_showsTheServicesMessageAndKeepsTheButtons() {
    setContent(ToolboxUiState(listings = listOf(myListings[0]), selectedType = ListingType.SERVICE))

    composeTestRule
        .onNodeWithTag(ToolboxCardTags.FILTER_EMPTY)
        .assertIsDisplayed()
        .assertTextEquals(string(R.string.toolbox_empty_services))
    composeTestRule.onNodeWithTag(ToolboxCardTags.FILTER_SERVICES).assertIsSelected()
    composeTestRule.onNodeWithTag(ToolboxCardTags.FILTER_ITEMS).assertIsDisplayed()
    composeTestRule.onNodeWithTag(ToolboxCardTags.LISTING_ROW).assertDoesNotExist()
    composeTestRule.onNodeWithTag(ToolboxCardTags.EMPTY).assertDoesNotExist()
  }

  @Test
  fun previewSampleData_rendersBothListingRows() {
    composeTestRule.setContent { ToolboxContentPreview() }

    composeTestRule.onAllNodesWithTag(ToolboxCardTags.LISTING_ROW).assertCountEquals(2)
    composeTestRule.onNodeWithText("Bosch drill set").assertIsDisplayed()
    composeTestRule.onNodeWithText("Math tutoring").assertIsDisplayed()
  }

  @Test
  fun manyListings_scrollInsideTheCardAndKeepTheTitle() {
    val listings =
        List(30) {
          ItemListing(ListingCategory.ITEM_TOOLS, 8.0, "Listing $it", "", listingId = "id-$it")
        }
    composeTestRule.setContent {
      ToolboxContent(
          uiState = ToolboxUiState(listings = listings),
          onRetry = {},
          onTypeSelected = {},
          modifier = Modifier.height(240.dp),
      )
    }

    composeTestRule
        .onNodeWithTag(ToolboxCardTags.LISTINGS)
        .performScrollToNode(hasText("Listing 29"))

    composeTestRule.onNodeWithText("Listing 29").assertIsDisplayed()
    composeTestRule.onNodeWithText(string(R.string.toolbox_title)).assertIsDisplayed()
  }

  @Test
  fun reloadWithListings_keepsTheRowsAndShowsNoSpinner() {
    setContent(ToolboxUiState(listings = myListings, isLoading = true))

    composeTestRule.onAllNodesWithTag(ToolboxCardTags.LISTING_ROW).assertCountEquals(2)
    composeTestRule.onNodeWithTag(ToolboxCardTags.LOADING_INDICATOR).assertDoesNotExist()
  }

  @Test
  fun error_showsItsMessageAndRetryCallsOnRetry() {
    var retries = 0
    setContent(ToolboxUiState(error = AppError.NETWORK), onRetry = { retries++ })

    composeTestRule
        .onNode(
            hasAnyAncestor(hasTestTag(ToolboxCardTags.ERROR)) and
                hasText(string(R.string.error_network))
        )
        .assertIsDisplayed()
    composeTestRule.onNodeWithTag(ToolboxCardTags.RETRY_BUTTON).performClick()
    assertEquals(1, retries)
    // A failed load must not claim the user has no listings.
    composeTestRule.onNodeWithTag(ToolboxCardTags.EMPTY).assertDoesNotExist()
  }

  @Test
  fun errorWithListings_keepsTheRows() {
    setContent(ToolboxUiState(listings = myListings, error = AppError.NETWORK))

    composeTestRule.onNodeWithTag(ToolboxCardTags.ERROR).assertIsDisplayed()
    composeTestRule.onAllNodesWithTag(ToolboxCardTags.LISTING_ROW).assertCountEquals(2)
  }

  @Test
  fun card_showsTheListingsLoadedByTheViewModel() {
    val viewModel =
        ToolboxViewModel(FakeListingRepository(myListings = myListings), bookings, uid, syncLog)
    composeTestRule.setContent { ToolboxCard(viewModel = viewModel) }

    composeTestRule.onNodeWithText(string(R.string.toolbox_title)).assertIsDisplayed()
    composeTestRule.onNodeWithText("Bosch drill set").assertIsDisplayed()
    composeTestRule.onNodeWithText("Math tutoring").assertIsDisplayed()
  }

  @Test
  fun card_tappingTheFilterButtonsSelectsSwitchesAndShowsAllAgain() {
    val viewModel =
        ToolboxViewModel(FakeListingRepository(myListings = myListings), bookings, uid, syncLog)
    composeTestRule.setContent { ToolboxCard(viewModel = viewModel) }
    val all = composeTestRule.onNodeWithTag(ToolboxCardTags.FILTER_ALL)
    val items = composeTestRule.onNodeWithTag(ToolboxCardTags.FILTER_ITEMS)
    val services = composeTestRule.onNodeWithTag(ToolboxCardTags.FILTER_SERVICES)
    all.assertIsSelected()

    items.performClick()
    items.assertIsSelected()
    all.assertIsNotSelected()
    services.assertIsNotSelected()
    composeTestRule.onNodeWithText("Bosch drill set").assertIsDisplayed()
    composeTestRule.onNodeWithText("Math tutoring").assertDoesNotExist()

    // Tapping the other button switches directly.
    services.performClick()
    services.assertIsSelected()
    items.assertIsNotSelected()
    composeTestRule.onNodeWithText("Math tutoring").assertIsDisplayed()
    composeTestRule.onNodeWithText("Bosch drill set").assertDoesNotExist()

    // Tapping the selected button again keeps it selected.
    services.performClick()
    services.assertIsSelected()
    composeTestRule.onAllNodesWithTag(ToolboxCardTags.LISTING_ROW).assertCountEquals(1)

    // All shows everything again.
    all.performClick()
    all.assertIsSelected()
    services.assertIsNotSelected()
    items.assertIsNotSelected()
    composeTestRule.onAllNodesWithTag(ToolboxCardTags.LISTING_ROW).assertCountEquals(2)
  }

  @Test
  fun card_retryKeepsTheSelectedFilter() {
    val repository = FakeListingRepository(myListings = myListings)
    val viewModel = ToolboxViewModel(repository, bookings, uid, syncLog)
    composeTestRule.setContent { ToolboxCard(viewModel = viewModel) }
    composeTestRule.onNodeWithTag(ToolboxCardTags.FILTER_SERVICES).performClick()
    repository.failure = UnknownHostException("offline")
    composeTestRule.runOnIdle { viewModel.loadListings() }
    composeTestRule.onNodeWithTag(ToolboxCardTags.ERROR).assertIsDisplayed()

    repository.failure = null
    composeTestRule.onNodeWithTag(ToolboxCardTags.RETRY_BUTTON).performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag(ToolboxCardTags.ERROR).assertDoesNotExist()
    composeTestRule.onNodeWithTag(ToolboxCardTags.FILTER_SERVICES).assertIsSelected()
    composeTestRule.onNodeWithText("Math tutoring").assertIsDisplayed()
    composeTestRule.onNodeWithText("Bosch drill set").assertDoesNotExist()
  }

  @Test
  fun retry_reloadsTheListingsAndHidesTheError() {
    val repository =
        FakeListingRepository(myListings = myListings).apply {
          failure = UnknownHostException("offline")
        }
    val viewModel = ToolboxViewModel(repository, bookings, uid, syncLog)
    composeTestRule.setContent { ToolboxCard(viewModel = viewModel) }
    composeTestRule.onNodeWithTag(ToolboxCardTags.ERROR).assertIsDisplayed()

    repository.failure = null
    composeTestRule.onNodeWithTag(ToolboxCardTags.RETRY_BUTTON).performClick()
    composeTestRule.waitForIdle()

    assertEquals(2, repository.getMyListingsCalls)
    composeTestRule.onNodeWithTag(ToolboxCardTags.ERROR).assertDoesNotExist()
    composeTestRule.onNodeWithText("Bosch drill set").assertIsDisplayed()
  }

  @Test
  fun tappingAListingRow_opensThatListing() {
    val opened = mutableListOf<String>()
    setContent(uiState = ToolboxUiState(listings = myListings), onOpenListing = { opened += it })

    composeTestRule
        .onNode(hasTestTag(ToolboxCardTags.LISTING_ROW) and hasText("Math tutoring"))
        .assert(hasClickLabel(string(R.string.open_listing)))
        .performClick()

    assertEquals(listOf("math"), opened)
  }

  @Test
  fun listingWithoutId_cannotBeTapped() {
    val unsaved = ItemListing(ListingCategory.ITEM_TOOLS, 8.0, "Unsaved drill", "")
    setContent(uiState = ToolboxUiState(listings = listOf(unsaved)))

    composeTestRule.onNodeWithTag(ToolboxCardTags.LISTING_ROW).assertHasNoClickAction()
  }

  private val draft = ItemListing(ListingCategory.ITEM_BOOKS, 3.0, "Novel", "", listingId = "d1")

  @Test
  fun waitingRows_sayWaitingToSync_andADraftHasNoBadgeAndCannotBeOpened() {
    val opened = mutableListOf<String>()
    setContent(
        uiState =
            ToolboxUiState(
                listings = listOf(draft) + myListings,
                bookings = emptyList(),
                draftIds = setOf("d1"),
                waitingToSync = setOf("d1", "drill"),
            ),
        onOpenListing = { opened += it },
    )

    val waiting = string(R.string.toolbox_waiting_to_sync)
    composeTestRule
        .onAllNodesWithTag(ToolboxCardTags.WAITING_TO_SYNC, useUnmergedTree = true)
        .assertCountEquals(2)[0]
        .assertTextEquals(waiting)
    val rows = composeTestRule.onAllNodesWithTag(ToolboxCardTags.LISTING_ROW)
    rows[0].assert(hasText("Novel")).assert(hasText(waiting)).assertHasNoClickAction()
    rows[1].assert(hasText("Bosch drill set")).assert(hasText(waiting))
    rows[2].assert(hasText("Math tutoring")).assert(!hasText(waiting))
    // Available on the two published listings only, not on the draft.
    composeTestRule
        .onAllNodesWithTag(ToolboxCardTags.STATUS_BADGE, useUnmergedTree = true)
        .assertCountEquals(2)
    rows[1].performClick()
    assertEquals(listOf("drill"), opened)
  }

  // ---- A draft refused for good (#714) ----

  /** [draft] refused, above a draft still waiting and the published listings. */
  private fun setRefusedDraft(
      onOpenListing: (String) -> Unit = {},
      onDeleteRefusedDraft: (String) -> Unit = {},
  ) {
    val waiting = draft.copy(listingId = "d2", title = "Atlas")
    setContent(
        uiState =
            ToolboxUiState(
                listings = listOf(draft, waiting) + myListings,
                bookings = emptyList(),
                draftIds = setOf("d1", "d2"),
                waitingToSync = setOf("d2"),
                refusedDraftIds = setOf("d1"),
            ),
        onOpenListing = onOpenListing,
        onDeleteRefusedDraft = onDeleteRefusedDraft,
    )
  }

  @Test
  fun aRefusedDraft_saysItCouldNotBePublished_notWaitingToSync() {
    setRefusedDraft()

    val rows = composeTestRule.onAllNodesWithTag(ToolboxCardTags.LISTING_ROW)
    rows[0]
        .assert(hasText("Novel"))
        .assert(hasText(string(R.string.toolbox_refused)))
        .assert(!hasText(string(R.string.toolbox_waiting_to_sync)))
    rows[1].assert(hasText(string(R.string.toolbox_waiting_to_sync))).assertHasNoClickAction()
    composeTestRule
        .onAllNodesWithTag(ToolboxCardTags.REFUSED, useUnmergedTree = true)
        .assertCountEquals(1)
  }

  @Test
  fun tappingARefusedDraft_asksFirst_thenDeleteDeletesIt() {
    val deleted = mutableListOf<String>()
    val opened = mutableListOf<String>()
    setRefusedDraft(onOpenListing = { opened += it }, onDeleteRefusedDraft = { deleted += it })

    composeTestRule.onAllNodesWithTag(ToolboxCardTags.LISTING_ROW)[0].performClick()

    composeTestRule.onNodeWithTag(ToolboxCardTags.REFUSED_DIALOG).assertIsDisplayed()
    assertTrue(deleted.isEmpty())
    composeTestRule.onNodeWithTag(ToolboxCardTags.REFUSED_DELETE_BUTTON).performClick()
    assertEquals(listOf("d1"), deleted)
    assertTrue(opened.isEmpty())
    composeTestRule.onNodeWithTag(ToolboxCardTags.REFUSED_DIALOG).assertDoesNotExist()
  }

  @Test
  fun cancellingTheQuestion_keepsTheRefusedDraft() {
    val deleted = mutableListOf<String>()
    setRefusedDraft(onDeleteRefusedDraft = { deleted += it })

    composeTestRule.onAllNodesWithTag(ToolboxCardTags.LISTING_ROW)[0].performClick()
    composeTestRule.onNodeWithTag(ToolboxCardTags.REFUSED_CANCEL_BUTTON).performClick()

    composeTestRule.onNodeWithTag(ToolboxCardTags.REFUSED_DIALOG).assertDoesNotExist()
    assertTrue(deleted.isEmpty())
  }

  @Test
  fun aRefusedDraft_isAnnouncedAsDeleteListing() {
    setRefusedDraft()
    val label = string(R.string.toolbox_refused_action)

    composeTestRule
        .onAllNodesWithTag(ToolboxCardTags.LISTING_ROW)[0]
        .assert(
            SemanticsMatcher("has the Delete listing click label") {
              it.config.getOrNull(SemanticsActions.OnClick)?.label == label
            }
        )
  }

  @Test
  fun neverSyncedWithADraft_showsTheDraftUnderTheConnectOnceMessage_andTheItemsFilterKeepsIt() {
    setContent(
        ToolboxUiState(
            listings = listOf(draft),
            neverSynced = true,
            isFromCache = true,
            selectedType = ListingType.ITEM,
            draftIds = setOf("d1"),
            waitingToSync = setOf("d1"),
        )
    )

    // Otherwise the draft would look like the user's only listing.
    composeTestRule.onNodeWithTag(ToolboxCardTags.NEVER_SYNCED).assertIsDisplayed()
    composeTestRule.onNodeWithTag(ToolboxCardTags.FILTER_ITEMS).assertIsSelected()
    composeTestRule
        .onNodeWithTag(ToolboxCardTags.LISTING_ROW)
        .assertIsDisplayed()
        .assert(hasText("Novel"))
    composeTestRule.onNodeWithTag(ToolboxCardTags.FILTER_EMPTY).assertDoesNotExist()
  }

  @Test
  fun firstLoadWithADraft_showsTheSpinnerAboveTheDraft() {
    setContent(
        ToolboxUiState(
            listings = listOf(draft),
            isLoading = true,
            draftIds = setOf("d1"),
            waitingToSync = setOf("d1"),
        )
    )

    composeTestRule.onNodeWithTag(ToolboxCardTags.LOADING_INDICATOR).assertIsDisplayed()
    composeTestRule.onNodeWithTag(ToolboxCardTags.LISTING_ROW).assert(hasText("Novel"))
  }

  @Test
  fun reloadWithADraftAndLoadedListings_keepsThemWithoutTheSpinner() {
    setContent(
        ToolboxUiState(
            listings = listOf(draft) + myListings,
            isLoading = true,
            draftIds = setOf("d1"),
            waitingToSync = setOf("d1"),
        )
    )

    composeTestRule.onNodeWithTag(ToolboxCardTags.LOADING_INDICATOR).assertDoesNotExist()
    composeTestRule.onAllNodesWithTag(ToolboxCardTags.LISTING_ROW).assertCountEquals(3)
  }

  private fun setContent(
      uiState: ToolboxUiState,
      onRetry: () -> Unit = {},
      onTypeSelected: (ListingType?) -> Unit = {},
      onOpenListing: (String) -> Unit = {},
      onDeleteRefusedDraft: (String) -> Unit = {},
  ) {
    composeTestRule.setContent {
      ToolboxContent(
          uiState = uiState,
          onRetry = onRetry,
          onTypeSelected = onTypeSelected,
          onOpenListing = onOpenListing,
          today = today,
          zone = ZoneOffset.UTC,
          onDeleteRefusedDraft = onDeleteRefusedDraft,
      )
    }
  }

  /** Four listings: paused, booked today, and two available, one of them booked later. */
  private val statusListings =
      listOf(
          ItemListing(ListingCategory.ITEM_TOOLS, 5.0, "Kayak", "", listingId = "kayak")
              .copy(isPaused = true),
          ItemListing(ListingCategory.ITEM_TOOLS, 8.0, "Bosch drill", "", listingId = "drill"),
          ItemListing(ListingCategory.ITEM_TOOLS, 12.0, "Tent 3p", "", listingId = "tent"),
          ServiceListing(
              ListingCategory.SERVICE_TUTORING,
              20.0,
              "Bike repair",
              "",
              listingId = "bike",
          ),
      )

  private val statusBookings =
      listOf(
          // A paused listing stays paused whatever its bookings.
          Booking("kayak", "renter", "me", setOf(today)),
          Booking("drill", "renter", "me", setOf(today, today.plusDays(1))),
          Booking("tent", "renter", "me", setOf(today.plusDays(2))),
          Booking("tent", "other", "me", setOf(today.plusDays(4), today.plusDays(6))),
          // Neither counts: one is cancelled, the other is over.
          Booking("bike", "renter", "me", setOf(today), BookingStatus.CANCELLED),
          Booking("bike", "renter", "me", setOf(today.minusDays(2))),
      )

  @Test
  fun statuses_showOneBadgePerRow() {
    setContent(ToolboxUiState(listings = statusListings, bookings = statusBookings))

    val rows = composeTestRule.onAllNodesWithTag(ToolboxCardTags.LISTING_ROW)
    rows[0]
        .assert(hasText("Kayak"))
        .assert(hasText(string(R.string.listing_detail_paused).uppercase()))
    rows[1]
        .assert(hasText("Bosch drill"))
        .assert(hasText(string(R.string.toolbox_status_booked_today).uppercase()))
    val available = string(R.string.toolbox_status_available).uppercase()
    // Booked on later days only: still available today.
    rows[2].assert(hasText("Tent 3p")).assert(hasText(available))
    rows[3].assert(hasText("Bike repair")).assert(hasText(available))
    composeTestRule
        .onAllNodesWithTag(ToolboxCardTags.PAUSED_BADGE, useUnmergedTree = true)
        .assertCountEquals(1)
    composeTestRule
        .onAllNodesWithTag(ToolboxCardTags.STATUS_BADGE, useUnmergedTree = true)
        .assertCountEquals(3)
  }

  @Test
  fun bookingsNotLoaded_showOnlyThePausedBadge() {
    setContent(ToolboxUiState(listings = statusListings, bookings = null))

    composeTestRule
        .onAllNodesWithTag(ToolboxCardTags.PAUSED_BADGE, useUnmergedTree = true)
        .assertCountEquals(1)
    composeTestRule
        .onAllNodesWithTag(ToolboxCardTags.STATUS_BADGE, useUnmergedTree = true)
        .assertCountEquals(0)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE) // Measures the text for real, so heights are real.
  fun everyStatus_keepsTheRowsTheSameHeight() {
    composeTestRule.setContent {
      PolyBazaarTheme {
        ToolboxContent(
            uiState = ToolboxUiState(listings = statusListings, bookings = statusBookings),
            onRetry = {},
            onTypeSelected = {},
            today = today,
        )
      }
    }

    val rows = composeTestRule.onAllNodesWithTag(ToolboxCardTags.LISTING_ROW)
    val heights =
        (0 until 4).map { rows[it].getUnclippedBoundsInRoot().let { b -> b.bottom - b.top } }
    assertEquals(1, heights.distinct().size)
  }

  @Test
  fun card_showsTheStatusFromTheLenderBookings() {
    bookings.lenderBookings = listOf(Booking("drill", "renter", "me", setOf(LocalDate.now())))
    val viewModel =
        ToolboxViewModel(FakeListingRepository(myListings = myListings), bookings, uid, syncLog)
    composeTestRule.setContent { ToolboxCard(viewModel = viewModel) }

    val rows = composeTestRule.onAllNodesWithTag(ToolboxCardTags.LISTING_ROW)
    rows[0].assert(hasText(string(R.string.toolbox_status_booked_today).uppercase()))
    rows[1].assert(hasText(string(R.string.toolbox_status_available).uppercase()))
  }

  @Test
  fun card_aFailedRefreshOfTheBookings_showsNoStaleBadge() {
    bookings.lenderBookings = listOf(Booking("drill", "renter", "me", setOf(LocalDate.now())))
    val viewModel =
        ToolboxViewModel(FakeListingRepository(myListings = myListings), bookings, uid, syncLog)
    composeTestRule.setContent { ToolboxCard(viewModel = viewModel) }
    composeTestRule
        .onAllNodesWithTag(ToolboxCardTags.STATUS_BADGE, useUnmergedTree = true)
        .assertCountEquals(2)

    bookings.lenderLoadFailure = UnknownHostException("offline")
    viewModel.loadListings()
    composeTestRule.waitForIdle()

    composeTestRule
        .onAllNodesWithTag(ToolboxCardTags.STATUS_BADGE, useUnmergedTree = true)
        .assertCountEquals(0)
    composeTestRule.onAllNodesWithTag(ToolboxCardTags.LISTING_ROW).assertCountEquals(2)
  }

  private val syncedToday = Instant.parse("2026-11-19T14:32:00Z")
  private val syncedEarlier = Instant.parse("2026-11-03T09:05:00Z")

  @Test
  fun cachedListings_syncedToday_sayTheTimeOfTheLastSync() {
    setContent(
        ToolboxUiState(listings = myListings, lastSyncedAt = syncedToday, isFromCache = true)
    )

    composeTestRule
        .onNodeWithTag(ToolboxCardTags.LAST_UPDATED)
        .assertIsDisplayed()
        .assertTextEquals("Last updated today at 14:32")
    composeTestRule.onAllNodesWithTag(ToolboxCardTags.LISTING_ROW).assertCountEquals(2)
  }

  @Test
  fun cachedListings_syncedOnAnotherDay_sayTheDateAndTime() {
    setContent(
        ToolboxUiState(listings = myListings, lastSyncedAt = syncedEarlier, isFromCache = true)
    )

    composeTestRule
        .onNodeWithTag(ToolboxCardTags.LAST_UPDATED)
        .assertIsDisplayed()
        .assertTextEquals("Last updated 3 Nov at 09:05")
  }

  @Test
  fun lastUpdated_sitsBelowTheTitleAndAboveTheFilters() {
    setContent(
        ToolboxUiState(listings = myListings, lastSyncedAt = syncedToday, isFromCache = true)
    )

    val title =
        composeTestRule.onNodeWithText(string(R.string.toolbox_title)).getUnclippedBoundsInRoot()
    val line =
        composeTestRule.onNodeWithTag(ToolboxCardTags.LAST_UPDATED).getUnclippedBoundsInRoot()
    val all = composeTestRule.onNodeWithTag(ToolboxCardTags.FILTER_ALL).getUnclippedBoundsInRoot()
    assertTrue(title.bottom <= line.top)
    assertTrue(line.bottom <= all.top)
  }

  @Test
  fun freshListings_hideTheLastUpdatedLine() {
    setContent(ToolboxUiState(listings = myListings, lastSyncedAt = syncedToday))

    composeTestRule.onNodeWithTag(ToolboxCardTags.LAST_UPDATED).assertDoesNotExist()
    composeTestRule.onAllNodesWithTag(ToolboxCardTags.LISTING_ROW).assertCountEquals(2)
  }

  @Test
  fun failedReload_keepsTheRowsAndShowsTheErrorAndTheLastUpdatedLine() {
    setContent(
        ToolboxUiState(
            listings = myListings,
            lastSyncedAt = syncedEarlier,
            error = AppError.NETWORK,
        )
    )

    composeTestRule.onNodeWithTag(ToolboxCardTags.ERROR).assertIsDisplayed()
    composeTestRule
        .onNodeWithTag(ToolboxCardTags.LAST_UPDATED)
        .assertTextEquals("Last updated 3 Nov at 09:05")
    composeTestRule.onAllNodesWithTag(ToolboxCardTags.LISTING_ROW).assertCountEquals(2)
  }

  @Test
  fun neverSynced_showsOnlyTheConnectOnceMessage() {
    setContent(ToolboxUiState(isFromCache = true, neverSynced = true))

    composeTestRule
        .onNodeWithTag(ToolboxCardTags.NEVER_SYNCED)
        .assertIsDisplayed()
        .assertTextEquals(string(R.string.toolbox_never_synced))
    composeTestRule.onNodeWithTag(ToolboxCardTags.EMPTY).assertDoesNotExist()
    composeTestRule.onNodeWithTag(ToolboxCardTags.FILTER_ALL).assertDoesNotExist()
    composeTestRule.onNodeWithTag(ToolboxCardTags.LAST_UPDATED).assertDoesNotExist()
    composeTestRule.onAllNodesWithTag(ToolboxCardTags.LISTING_ROW).assertCountEquals(0)
  }

  @Test
  fun neverSynced_withAnError_showsTheErrorAndTheConnectOnceMessage() {
    setContent(ToolboxUiState(neverSynced = true, isFromCache = true, error = AppError.NETWORK))

    composeTestRule.onNodeWithTag(ToolboxCardTags.ERROR).assertIsDisplayed()
    composeTestRule.onNodeWithTag(ToolboxCardTags.NEVER_SYNCED).assertIsDisplayed()
    composeTestRule.onNodeWithTag(ToolboxCardTags.EMPTY).assertDoesNotExist()
    // The error's Retry is enough: a second one would only repeat it.
    composeTestRule.onNodeWithTag(ToolboxCardTags.RETRY_BUTTON).assertIsDisplayed()
    composeTestRule.onNodeWithTag(ToolboxCardTags.NEVER_SYNCED_RETRY_BUTTON).assertDoesNotExist()
  }

  @Test
  fun neverSynced_retryCallsOnRetry() {
    var retries = 0
    setContent(ToolboxUiState(isFromCache = true, neverSynced = true), onRetry = { retries++ })

    composeTestRule.onNodeWithTag(ToolboxCardTags.NEVER_SYNCED_RETRY_BUTTON).performClick()

    assertEquals(1, retries)
  }

  @Test
  fun card_neverSynced_retryOnceOnline_showsTheListings() {
    val repository =
        FakeListingRepository(myListings = myListings).apply { myListingsFromCache = true }
    val viewModel = ToolboxViewModel(repository, bookings, uid, syncLog)
    composeTestRule.setContent { ToolboxCard(viewModel = viewModel) }
    composeTestRule.onNodeWithTag(ToolboxCardTags.NEVER_SYNCED).assertIsDisplayed()

    repository.myListingsFromCache = false
    composeTestRule.onNodeWithTag(ToolboxCardTags.NEVER_SYNCED_RETRY_BUTTON).performClick()

    composeTestRule.onNodeWithText("Bosch drill set").assertIsDisplayed()
    composeTestRule.onNodeWithTag(ToolboxCardTags.NEVER_SYNCED).assertDoesNotExist()
  }

  @Test
  fun neverSynced_whileLoading_showsTheSpinnerOnly() {
    setContent(ToolboxUiState(neverSynced = true, isLoading = true))

    composeTestRule.onNodeWithTag(ToolboxCardTags.LOADING_INDICATOR).assertIsDisplayed()
    composeTestRule.onNodeWithTag(ToolboxCardTags.NEVER_SYNCED).assertDoesNotExist()
  }

  @Test
  fun card_offlineAfterASync_showsTheCachedListingsAndTheLastUpdatedLine() {
    syncLog.recordSync(uid, syncedEarlier)
    val repository =
        FakeListingRepository(myListings = myListings).apply { myListingsFromCache = true }
    val viewModel = ToolboxViewModel(repository, bookings, uid, syncLog)
    composeTestRule.setContent { ToolboxCard(viewModel = viewModel) }

    composeTestRule.onNodeWithTag(ToolboxCardTags.LAST_UPDATED).assertIsDisplayed()
    composeTestRule.onNodeWithText("Bosch drill set").assertIsDisplayed()
    composeTestRule.onNodeWithTag(ToolboxCardTags.NEVER_SYNCED).assertDoesNotExist()
  }

  @Test
  fun card_offlineNeverSynced_showsTheConnectOnceMessageEvenWithCachedListings() {
    val repository =
        FakeListingRepository(myListings = myListings).apply { myListingsFromCache = true }
    val viewModel = ToolboxViewModel(repository, bookings, uid, syncLog)
    composeTestRule.setContent { ToolboxCard(viewModel = viewModel) }

    composeTestRule.onNodeWithTag(ToolboxCardTags.NEVER_SYNCED).assertIsDisplayed()
    composeTestRule.onNodeWithText("Bosch drill set").assertDoesNotExist()
    composeTestRule.onNodeWithTag(ToolboxCardTags.LAST_UPDATED).assertDoesNotExist()
  }

  private fun string(id: Int): String =
      ApplicationProvider.getApplicationContext<android.content.Context>().getString(id)
}
