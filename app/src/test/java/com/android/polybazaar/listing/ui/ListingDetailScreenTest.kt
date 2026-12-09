// Co-authored-by: Claude Code (Claude Opus 5.5)
// Co-authored-by: Copilot (Auto)
package com.android.polybazaar.listing.ui

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.polybazaar.R
import com.android.polybazaar.auth.model.AuthRepository
import com.android.polybazaar.auth.model.User
import com.android.polybazaar.booking.model.Booking
import com.android.polybazaar.booking.model.BookingStatus
import com.android.polybazaar.connectivity.model.FakeConnectivityRepository
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.listing.model.FakeListingRepository
import com.android.polybazaar.listing.model.FakePendingListingQueue
import com.android.polybazaar.listing.model.ItemListing
import com.android.polybazaar.listing.model.ListingCategory
import com.android.polybazaar.listing.model.ListingLocation
import com.android.polybazaar.listing.model.ListingPendingDetails
import com.android.polybazaar.listing.model.PendingListingChange
import com.android.polybazaar.listing.model.ServiceListing
import com.android.polybazaar.listing.viewmodel.ListingDetailUiState
import com.android.polybazaar.listing.viewmodel.ListingDetailViewModel
import com.android.polybazaar.photo.decodePhotoPreview
import com.android.polybazaar.profile.model.ProfileRepository
import com.android.polybazaar.profile.ui.ProfileComponentTags
import com.android.polybazaar.profile.ui.redPhoto
import com.android.polybazaar.profile.ui.waitForAvatar
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
class ListingDetailScreenTest {

  @get:Rule val composeTestRule = createComposeRule()

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val queue = FakePendingListingQueue()
  private val online = FakeConnectivityRepository()

  private val drill =
      ItemListing(
          category = ListingCategory.ITEM_TOOLS,
          price = 8.0,
          title = "Bosch drill set",
          description = "Cordless drill with two batteries.",
          refundValue = 120.0,
          maxRentalDays = 7,
          listingId = "drill",
          ownerUid = "lender-1",
      )
  private val tutoring =
      ServiceListing(
          category = ListingCategory.SERVICE_TUTORING,
          price = 25.5,
          title = "Analysis tutoring",
          description = "One hour before the exam.",
          listingId = "tutoring",
          ownerUid = "lender-1",
      )
  private val lender =
      User(uid = "lender-1", email = "james@epfl.ch", username = "james", bio = "Weekend maker")

  private fun setContent(
      uiState: ListingDetailUiState,
      actions: ListingDetailActions = ListingDetailActions(),
      onRetry: () -> Unit = {},
      onSetPaused: (Boolean) -> Unit = {},
      onDelete: () -> Unit = {},
  ) {
    composeTestRule.setContent {
      ListingDetailContent(
          uiState = uiState,
          actions = actions,
          onRetry = onRetry,
          onSetPaused = onSetPaused,
          onDelete = onDelete,
      )
    }
  }

  private fun ownBooking(id: String, days: IntRange, status: BookingStatus) =
      Booking(
          listingId = "drill",
          renterUid = "renter",
          lenderUid = "lender-1",
          days = days.mapTo(mutableSetOf()) { java.time.LocalDate.of(2026, 11, it) },
          status = status,
          id = id,
      )

  @Test
  fun aRenter_seesTheirRequestsAndBookingsHere_andTappingOpensMyBookings() {
    var opened = 0
    setContent(
        ListingDetailUiState(
            listing = drill,
            lender = lender,
            canContactLender = true,
            ownBookings =
                listOf(
                    ownBooking("w", 20..21, BookingStatus.REQUESTED),
                    ownBooking("c", 25..25, BookingStatus.CONFIRMED),
                ),
        ),
        ListingDetailActions(onOpenMyBookings = { opened++ }),
    )

    node(ListingDetailScreenTags.OWN_BOOKINGS)
        .assertTextEquals("Your requests: 20–21 Nov (waiting) · 25 Nov (confirmed)")
        .performClick()
    assertEquals(1, opened)
  }

  @Test
  fun withoutOwnBookings_thereIsNoLine() {
    setContent(ListingDetailUiState(listing = drill, lender = lender, canContactLender = true))

    node(ListingDetailScreenTags.OWN_BOOKINGS).assertDoesNotExist()
  }

  /** The drill as its owner, the lender, sees it. */
  private fun ownerState(listing: ItemListing = drill) =
      ListingDetailUiState(listing = listing, lender = lender, isOwner = true)

  /** The returns line of an item whose return terms are not stored yet. */
  private fun returnsPending() =
      context.getString(
          R.string.listing_detail_returns,
          context.getString(R.string.listing_detail_returns_pending),
      )

  private fun node(tag: String) = composeTestRule.onNodeWithTag(tag, useUnmergedTree = true)

  private fun text(text: String) = composeTestRule.onNodeWithText(text, useUnmergedTree = true)

  @Test
  fun beforeTheListingArrives_showsTheIndicatorAndBack() {
    var backs = 0
    // The state before the first load starts: no listing and no error counts as loading.
    setContent(ListingDetailUiState(), ListingDetailActions(onBack = { backs++ }))

    node(ListingDetailScreenTags.LOADING_INDICATOR).assertIsDisplayed()
    node(ListingDetailScreenTags.BACK_BUTTON).performClick()
    assertEquals(1, backs)
    node(ListingDetailScreenTags.TITLE).assertDoesNotExist()
  }

  @Test
  fun loadFailed_showsTheErrorAndRetry() {
    var retries = 0
    setContent(
        ListingDetailUiState(error = AppError.NETWORK),
        onRetry = { retries++ },
    )

    node(ListingDetailScreenTags.ERROR_MESSAGE)
        .assertTextEquals(context.getString(R.string.error_network))
    node(ListingDetailScreenTags.RETRY_BUTTON).performClick()
    assertEquals(1, retries)
    node(ListingDetailScreenTags.LOADING_INDICATOR).assertDoesNotExist()
  }

  @Test
  fun reloadFailed_keepsTheListingShown() {
    setContent(ListingDetailUiState(listing = drill, error = AppError.NETWORK))

    node(ListingDetailScreenTags.TITLE).assertTextEquals("Bosch drill set")
    node(ListingDetailScreenTags.ERROR_MESSAGE).assertDoesNotExist()
  }

  @Test
  fun item_showsItsOverviewDescriptionAndPrice() {
    setContent(ListingDetailUiState(listing = drill))

    node(ListingDetailScreenTags.CATEGORY)
        .assertTextEquals(context.getString(R.string.category_tools).uppercase())
    node(ListingDetailScreenTags.TITLE).assertTextEquals("Bosch drill set")
    node(ListingDetailScreenTags.DESCRIPTION).assertTextEquals("Cordless drill with two batteries.")
    val perDay = context.getString(R.string.browse_price_per_day)
    node(ListingDetailScreenTags.PRICE).assertTextEquals("CHF 8 $perDay")
    node(ListingDetailScreenTags.DEPOSIT)
        .assertTextEquals(context.getString(R.string.listing_detail_deposit, "CHF 120"))
  }

  @Test
  fun item_showsItsTermsWithToBeConfirmedForThoseNotStored() {
    setContent(ListingDetailUiState(listing = drill))

    text(context.getString(R.string.listing_detail_item_terms_title)).assertExists()
    text(returnsPending()).assertExists()
    text(context.getString(R.string.listing_detail_damage, "CHF 120")).assertExists()
  }

  @Test
  fun service_isPricedPerHour_andHasNoDepositReturnsOrDamageTerms() {
    setContent(ListingDetailUiState(listing = tutoring))

    text(context.getString(R.string.listing_detail_service_terms_title)).assertExists()
    // A service isn't rented by the day (#292).
    node(ListingDetailScreenTags.PRICE)
        .assertTextEquals("CHF 25.50 ${context.getString(R.string.browse_price_per_hour)}")
    node(ListingDetailScreenTags.DEPOSIT).assertDoesNotExist()
    text(returnsPending()).assertDoesNotExist()
  }

  @Test
  fun item_withARentalLimit_showsTheLongestRental() {
    setContent(ListingDetailUiState(listing = drill))

    text(context.resources.getQuantityString(R.plurals.listing_detail_max_days, 7, 7))
        .assertExists()
  }

  @Test
  fun item_withoutARentalLimit_leavesTheLengthOut() {
    setContent(ListingDetailUiState(listing = drill.copy(maxRentalDays = null)))

    // "Rental length", read from the string, so no length at all is shown, not only "7 days".
    val label =
        context.resources
            .getQuantityString(R.plurals.listing_detail_max_days, 7, 7)
            .substringBefore(":")
    composeTestRule.onAllNodesWithText(label, substring = true).assertCountEquals(0)
  }

  @Test
  fun pendingDetails_whenKnown_replaceThePlaceholders() {
    val details =
        ListingPendingDetails(
            condition = "Like new",
            specs = listOf("18 V", "2 batteries"),
            includedItems = listOf("Case", "Bits"),
            pickupTerms = "At the Rolex Learning Center.",
            returnTerms = "Within the week.",
            cancellationPolicy = "Free until the day before.",
        )
    setContent(ListingDetailUiState(listing = drill, pendingDetails = details))

    node(ListingDetailScreenTags.CONDITION).assertTextEquals("LIKE NEW")
    text("18 V  ·  2 batteries").assertExists()
    text(context.getString(R.string.listing_detail_included, "Case, Bits")).assertExists()
    text(context.getString(R.string.listing_detail_pickup, "At the Rolex Learning Center."))
        .assertExists()
    text(context.getString(R.string.listing_detail_returns, "Within the week.")).assertExists()
    text(context.getString(R.string.listing_detail_cancellation, "Free until the day before."))
        .assertExists()
  }

  @Test
  fun location_whenSet_showsItsNameAsAnApproximateArea() {
    setContent(
        ListingDetailUiState(
            listing =
                drill.copy(location = ListingLocation(46.5191, 6.5668, "Rolex Learning Center"))
        )
    )

    // Only an area is stored (#23), so the line says so.
    node(ListingDetailScreenTags.LOCATION)
        .assertTextEquals(
            context.getString(R.string.listing_detail_location_approximate, "Rolex Learning Center")
        )
        .assertTextEquals("Rolex Learning Center · area of about 500 m")
  }

  @Test
  fun location_whenNotSet_isLeftOut() {
    setContent(ListingDetailUiState(listing = tutoring))

    node(ListingDetailScreenTags.LOCATION).assertDoesNotExist()
  }

  @Test
  fun pendingDetails_whenUnknown_leaveTheBadgeAndIncludedLineOut() {
    setContent(ListingDetailUiState(listing = drill))

    node(ListingDetailScreenTags.CONDITION).assertDoesNotExist()
    composeTestRule
        .onAllNodesWithText(
            context.getString(R.string.listing_detail_included, ""),
            substring = true,
        )
        .assertCountEquals(0)
  }

  @Test
  fun lender_showsTheirNameAndBio_andOpensTheirProfile() {
    var opened: String? = null
    setContent(
        ListingDetailUiState(listing = drill, lender = lender),
        ListingDetailActions(onOpenLender = { opened = it }),
    )

    node(ListingDetailScreenTags.LENDER_NAME)
        .assertTextEquals(context.getString(R.string.listing_detail_lender_name, "james"))
    text("Weekend maker").assertExists()
    node(ListingDetailScreenTags.LENDER).performScrollTo().performClick()
    assertEquals("lender-1", opened)
  }

  @Test
  fun lenderWithoutAPhoto_showsTheDefault40dpAvatar() {
    setContent(ListingDetailUiState(listing = drill, lender = lender))

    node(ProfileComponentTags.AVATAR).assertWidthIsEqualTo(40.dp).assertHeightIsEqualTo(40.dp)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE) // Decoding and drawing the photo need real bitmaps.
  fun lenderPhoto_isDrawnNextToTheirName() {
    setContent(ListingDetailUiState(listing = drill, lender = lender, lenderPhoto = redPhoto()))

    composeTestRule.waitForAvatar(isRed = true)
  }

  @Test
  fun lenderWithoutABio_keepsA48dpTouchTarget() {
    setContent(ListingDetailUiState(listing = drill, lender = lender.copy(bio = "")))

    node(ListingDetailScreenTags.LENDER).assertHeightIsAtLeast(48.dp)
  }

  @Test
  fun lenderFailed_showsWhyInItsSectionOnly_andRetryReloads() {
    var retries = 0
    setContent(
        ListingDetailUiState(listing = drill, lenderError = AppError.NETWORK),
        onRetry = { retries++ },
    )

    node(ListingDetailScreenTags.LENDER_ERROR)
        .assertTextEquals(context.getString(R.string.error_network))
    node(ListingDetailScreenTags.LENDER).assertDoesNotExist()
    node(ListingDetailScreenTags.TITLE).assertIsDisplayed()
    node(ListingDetailScreenTags.LENDER_RETRY_BUTTON).performScrollTo().performClick()
    assertEquals(1, retries)
  }

  @Test
  fun lenderUnknown_showsOnlyMessageLender() {
    // Still loading, or the owner has no profile: both look the same.
    setContent(ListingDetailUiState(listing = drill, canContactLender = true))

    node(ListingDetailScreenTags.LENDER).assertDoesNotExist()
    node(ListingDetailScreenTags.LENDER_ERROR).assertDoesNotExist()
    node(ListingDetailScreenTags.MESSAGE_BUTTON).assertIsEnabled()
  }

  @Test
  fun lenderShown_staysWhenItsStreamFails() {
    setContent(
        ListingDetailUiState(listing = drill, lender = lender, lenderError = AppError.NETWORK)
    )

    node(ListingDetailScreenTags.LENDER_NAME)
        .assertTextEquals(context.getString(R.string.listing_detail_lender_name, "james"))
    node(ListingDetailScreenTags.LENDER_ERROR).assertDoesNotExist()
  }

  @Test
  fun canContactLender_enablesBothActions() {
    var messages = 0
    var dates = 0
    setContent(
        ListingDetailUiState(listing = drill, lender = lender, canContactLender = true),
        ListingDetailActions(onMessageLender = { messages++ }, onChooseDates = { dates++ }),
    )

    node(ListingDetailScreenTags.MESSAGE_BUTTON).performScrollTo().performClick()
    node(ListingDetailScreenTags.CHOOSE_DATES_BUTTON).performClick()
    assertEquals(1, messages)
    assertEquals(1, dates)
  }

  @Test
  fun cannotContactLender_disablesBothActions() {
    setContent(ListingDetailUiState(listing = drill, lender = lender, canContactLender = false))

    node(ListingDetailScreenTags.MESSAGE_BUTTON).assertIsNotEnabled()
    node(ListingDetailScreenTags.CHOOSE_DATES_BUTTON).assertIsNotEnabled()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE) // Real text widths, so the price really is wide.
  fun longPriceOnANarrowScreen_keepsChooseDatesFullWidth() {
    composeTestRule.setContent {
      Box(modifier = Modifier.width(320.dp)) {
        ListingDetailContent(
            uiState = ListingDetailUiState(listing = drill.copy(price = 9999.5)),
            actions = ListingDetailActions(),
        )
      }
    }

    node(ListingDetailScreenTags.CHOOSE_DATES_BUTTON).assertWidthIsEqualTo(166.dp)
  }

  @Test
  fun preview_showsTheSampleListing() {
    composeTestRule.setContent { ListingDetailContentPreview() }

    node(ListingDetailScreenTags.TITLE).assertTextEquals("Bosch drill set")
    node(ListingDetailScreenTags.CHOOSE_DATES_BUTTON).assertIsEnabled()
  }

  @Test
  fun screen_showsWhatTheViewModelLoaded_andRetryReloads() {
    // The first load fails as if offline; Retry then reaches the repository again.
    val listings =
        FakeListingRepository(allListings = listOf(drill)).apply {
          failure =
              FirebaseFirestoreException("offline", FirebaseFirestoreException.Code.UNAVAILABLE)
        }
    val profiles = mock<ProfileRepository> { on { observeProfile(any()) } doReturn flowOf(lender) }
    val auth = mock<AuthRepository> { onBlocking { getCurrentUser() } doReturn lender }
    val viewModel = ListingDetailViewModel("drill", listings, profiles, auth, queue, online)

    composeTestRule.setContent {
      ListingDetailScreen(viewModel = viewModel, actions = ListingDetailActions())
    }
    node(ListingDetailScreenTags.ERROR_MESSAGE)
        .assertTextEquals(context.getString(R.string.error_network))

    listings.failure = null
    node(ListingDetailScreenTags.RETRY_BUTTON).performClick()

    node(ListingDetailScreenTags.TITLE).assertTextEquals("Bosch drill set")
    // The viewer is the owner here, so they get the owner's view.
    node(ListingDetailScreenTags.LENDER_NAME)
        .assertTextEquals(context.getString(R.string.listing_detail_owner_name, "james"))
    node(ListingDetailScreenTags.EDIT_BUTTON).assertIsEnabled()
    assertEquals(2, listings.getListingCalls)
  }

  @Test
  fun owner_seesEditListing_insteadOfTheRenterActions() {
    val edited = mutableListOf<String>()
    val openedRequests = mutableListOf<String>()
    setContent(
        ownerState(),
        ListingDetailActions(
            onEdit = { edited += it },
            onOpenRequests = { openedRequests += it },
        ),
    )

    node(ListingDetailScreenTags.CHOOSE_DATES_BUTTON).assertDoesNotExist()
    node(ListingDetailScreenTags.MESSAGE_BUTTON).assertDoesNotExist()
    node(ListingDetailScreenTags.LENDER_NAME)
        .assertTextEquals(context.getString(R.string.listing_detail_owner_name, "james"))
    node(ListingDetailScreenTags.BOOKING_NOTE)
        .assertTextEquals(context.getString(R.string.listing_detail_owner_reassurance))
    node(ListingDetailScreenTags.EDIT_BUTTON).assertWidthIsEqualTo(166.dp).performClick()
    assertEquals(listOf("drill"), edited)
    node(ListingDetailScreenTags.BOOKING_REQUESTS_BUTTON).performClick()
    assertEquals(listOf("drill"), openedRequests)
  }

  @Test
  fun ownerListingWithoutId_doesNotShowBookingRequests() {
    setContent(ownerState(drill.copy(listingId = null)))

    node(ListingDetailScreenTags.BOOKING_REQUESTS_BUTTON).assertDoesNotExist()
  }

  @Test
  fun owner_opensTheBookingRequests_evenWhilePaused() {
    val opened = mutableListOf<String>()
    setContent(
        ownerState(drill.copy(isPaused = true)),
        ListingDetailActions(onOpenRequests = { opened += it }),
    )

    node(ListingDetailScreenTags.BOOKING_REQUESTS_BUTTON).performClick()

    assertEquals(listOf("drill"), opened)
  }

  @Test
  fun renter_seesNoOwnerMenuOrEdit() {
    setContent(ListingDetailUiState(listing = drill, lender = lender, canContactLender = true))

    node(ListingDetailScreenTags.OWNER_MENU_BUTTON).assertDoesNotExist()
    node(ListingDetailScreenTags.EDIT_BUTTON).assertDoesNotExist()
    node(ListingDetailScreenTags.BOOKING_REQUESTS_BUTTON).assertDoesNotExist()
    node(ListingDetailScreenTags.BOOKING_NOTE)
        .assertTextEquals(context.getString(R.string.listing_detail_reassurance))
  }

  @Test
  fun ownerMenu_pausesAnActiveListing() {
    val pauses = mutableListOf<Boolean>()
    setContent(ownerState(), onSetPaused = { pauses += it })

    node(ListingDetailScreenTags.OWNER_MENU_BUTTON).performClick()
    node(ListingDetailScreenTags.RESUME_ITEM).assertDoesNotExist()
    node(ListingDetailScreenTags.PAUSE_ITEM).performClick()

    assertEquals(listOf(true), pauses)
    // The menu closes once a choice is made.
    node(ListingDetailScreenTags.PAUSE_ITEM).assertDoesNotExist()
  }

  @Test
  fun ownerMenu_resumesAPausedListing() {
    val pauses = mutableListOf<Boolean>()
    setContent(ownerState(drill.copy(isPaused = true)), onSetPaused = { pauses += it })

    node(ListingDetailScreenTags.OWNER_MENU_BUTTON).performClick()
    node(ListingDetailScreenTags.PAUSE_ITEM).assertDoesNotExist()
    node(ListingDetailScreenTags.RESUME_ITEM).performClick()

    assertEquals(listOf(false), pauses)
  }

  @Test
  fun delete_asksFirst_andCancelKeepsTheListing() {
    var deletes = 0
    setContent(ownerState(), onDelete = { deletes++ })

    node(ListingDetailScreenTags.OWNER_MENU_BUTTON).performClick()
    node(ListingDetailScreenTags.DELETE_ITEM).performClick()
    node(ListingDetailScreenTags.DELETE_DIALOG).assertIsDisplayed()
    node(ListingDetailScreenTags.DELETE_CANCEL).performClick()

    node(ListingDetailScreenTags.DELETE_DIALOG).assertDoesNotExist()
    assertEquals(0, deletes)
  }

  @Test
  fun delete_confirmed_deletesTheListing() {
    var deletes = 0
    setContent(ownerState(), onDelete = { deletes++ })

    node(ListingDetailScreenTags.OWNER_MENU_BUTTON).performClick()
    node(ListingDetailScreenTags.DELETE_ITEM).performClick()
    node(ListingDetailScreenTags.DELETE_CONFIRM).performClick()

    node(ListingDetailScreenTags.DELETE_DIALOG).assertDoesNotExist()
    assertEquals(1, deletes)
  }

  @Test
  fun ownerAction_beingSaved_disablesEditAndTheMenu() {
    setContent(ownerState().copy(isUpdating = true))

    node(ListingDetailScreenTags.EDIT_BUTTON).assertIsNotEnabled()
    node(ListingDetailScreenTags.OWNER_MENU_BUTTON).assertIsNotEnabled()
  }

  @Test
  fun keptPause_toItsOwner_isMarkedWaitingToSync_andKeepsTheActions() {
    val change = PendingListingChange("drill", "lender-1", paused = true)
    setContent(ownerState(drill.copy(isPaused = true)).copy(pendingChange = change))

    node(ListingDetailScreenTags.SYNC_BADGE)
        .assertTextEquals(context.getString(R.string.listing_detail_waiting_to_sync).uppercase())
    node(ListingDetailScreenTags.EDIT_BUTTON).assertIsEnabled()
    node(ListingDetailScreenTags.OWNER_MENU_BUTTON).assertIsEnabled()
  }

  @Test
  fun keptDelete_toItsOwner_isMarkedWaitingToSync_andDisablesTheActions() {
    val change = PendingListingChange("drill", "lender-1", isDeleted = true)
    setContent(ownerState().copy(pendingChange = change))

    node(ListingDetailScreenTags.SYNC_BADGE)
        .assertTextEquals(context.getString(R.string.listing_detail_deletion_waiting).uppercase())
    node(ListingDetailScreenTags.EDIT_BUTTON).assertIsNotEnabled()
    node(ListingDetailScreenTags.OWNER_MENU_BUTTON).assertIsNotEnabled()
  }

  @Test
  fun keptChange_isNotShownToARenter() {
    val change = PendingListingChange("drill", "lender-1", paused = true)
    setContent(ListingDetailUiState(listing = drill, lender = lender, pendingChange = change))

    node(ListingDetailScreenTags.SYNC_BADGE).assertDoesNotExist()
  }

  @Test
  fun ownerActionFailed_saysWhyUnderTheButton() {
    setContent(ownerState().copy(ownerActionError = AppError.NETWORK))

    node(ListingDetailScreenTags.OWNER_ACTION_ERROR)
        .assertTextEquals(context.getString(R.string.error_network))
  }

  @Test
  fun pausedListing_toItsOwner_saysHowToResumeIt() {
    setContent(ownerState(drill.copy(isPaused = true)))

    node(ListingDetailScreenTags.PAUSED_BADGE).assertIsDisplayed()
    text(context.getString(R.string.listing_detail_owner_paused_text)).assertIsDisplayed()
    node(ListingDetailScreenTags.BOOKING_NOTE)
        .assertTextEquals(context.getString(R.string.listing_detail_owner_paused_reassurance))
  }

  @Test
  fun pausedListing_toARenter_saysWhyItCannotBeBooked() {
    // The ViewModel refuses contact on a paused listing (ListingRules.canContactLender); the screen
    // only follows it, so the state says so explicitly.
    setContent(
        ListingDetailUiState(
            listing = drill.copy(isPaused = true),
            lender = lender,
            canContactLender = false,
        )
    )

    node(ListingDetailScreenTags.PAUSED_BADGE).assertIsDisplayed()
    text(context.getString(R.string.listing_detail_renter_paused_text)).assertIsDisplayed()
  }

  @Test
  fun activeListing_hasNoPausedBadgeOrNotice() {
    setContent(ownerState())

    node(ListingDetailScreenTags.PAUSED_BADGE).assertDoesNotExist()
    node(ListingDetailScreenTags.PAUSED_NOTICE).assertDoesNotExist()
  }

  @Test
  fun screen_afterTheOwnerDeletes_leavesOnce() {
    val listings = FakeListingRepository(allListings = listOf(drill))
    val profiles = mock<ProfileRepository> { on { observeProfile(any()) } doReturn flowOf(lender) }
    val auth = mock<AuthRepository> { onBlocking { getCurrentUser() } doReturn lender }
    val viewModel = ListingDetailViewModel("drill", listings, profiles, auth, queue, online)
    var leaves = 0

    composeTestRule.setContent {
      ListingDetailScreen(
          viewModel = viewModel,
          actions = ListingDetailActions(onDeleted = { leaves++ }),
      )
    }
    node(ListingDetailScreenTags.OWNER_MENU_BUTTON).performClick()
    node(ListingDetailScreenTags.DELETE_ITEM).performClick()
    node(ListingDetailScreenTags.DELETE_CONFIRM).performClick()
    composeTestRule.waitForIdle()

    assertEquals(listOf("drill"), listings.deletedListingIds)
    assertEquals(1, leaves)
    // Handled, so coming back to the screen would not leave again.
    assertEquals(false, viewModel.uiState.value.isDeleted)
  }

  /** The drill with two photos, at [firstPhoto] and [secondPhoto]. */
  private val firstPhoto = "listings/lender-1/drill/images/0"
  private val secondPhoto = "listings/lender-1/drill/images/1"
  private val drillWithPhotos = drill.copy(imagePaths = listOf(firstPhoto, secondPhoto))

  @Test
  fun listingWithoutPhotos_showsOnlyThePlaceholder() {
    setContent(ListingDetailUiState(listing = drill))

    node(ListingDetailScreenTags.PHOTOS).assertDoesNotExist()
    node(ListingDetailScreenTags.PHOTO_COUNTER).assertDoesNotExist()
  }

  @Test
  fun onePhoto_hasNoCounter() {
    setContent(ListingDetailUiState(listing = drill.copy(imagePaths = listOf(firstPhoto))))

    node(ListingDetailScreenTags.PHOTOS).assertIsDisplayed()
    node(ListingDetailScreenTags.PHOTO_COUNTER).assertDoesNotExist()
  }

  @Test
  fun severalPhotos_countFromOne_andSwipingMovesTheCounter() {
    setContent(ListingDetailUiState(listing = drillWithPhotos))

    node(ListingDetailScreenTags.PHOTO_COUNTER)
        .assertTextEquals(context.getString(R.string.listing_detail_photo_counter, 1, 2))
    node(ListingDetailScreenTags.PHOTOS).performTouchInput { swipeLeft() }

    node(ListingDetailScreenTags.PHOTO_COUNTER)
        .assertTextEquals(context.getString(R.string.listing_detail_photo_counter, 2, 2))
  }

  @Test
  fun photoNotDownloaded_keepsThePlaceholderOnItsPage() {
    setContent(ListingDetailUiState(listing = drillWithPhotos))

    node(ListingDetailScreenTags.PHOTOS).assertIsDisplayed()
    node(ListingDetailScreenTags.PHOTO).assertDoesNotExist()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE) // Real decoding and drawing.
  fun downloadedPhoto_isDrawnAcrossTheArea_andDescribedForTalkBack() {
    setContent(
        ListingDetailUiState(
            listing = drillWithPhotos,
            listingPhotos = mapOf(firstPhoto to redPhoto()),
        )
    )

    // Decoded on Dispatchers.Default, which the test clock does not wait for.
    composeTestRule.waitUntil(5_000) {
      val image = node(ListingDetailScreenTags.PHOTOS).captureToImage()
      image.toPixelMap()[image.width / 4, image.height / 2] == Color.Red
    }
    node(ListingDetailScreenTags.PHOTO)
        .assertContentDescriptionEquals(context.getString(R.string.listing_detail_photo, 1, 2))
  }

  /** Waits for the photo on the current page to be decoded, so it can be tapped. */
  private fun waitForPhoto() {
    // Decoded on Dispatchers.Default, which the test clock does not wait for.
    composeTestRule.waitUntil(5_000) {
      composeTestRule
          .onAllNodesWithTag(ListingDetailScreenTags.PHOTO, useUnmergedTree = true)
          .fetchSemanticsNodes()
          .isNotEmpty()
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE) // Real decoding, so there is a photo to tap.
  fun tappingAPhoto_opensItFullScreen_andCloseLeaves() {
    setContent(
        ListingDetailUiState(
            listing = drillWithPhotos,
            listingPhotos = mapOf(firstPhoto to redPhoto()),
        )
    )
    waitForPhoto()

    node(ListingDetailScreenTags.FULL_SCREEN_PHOTOS).assertDoesNotExist()
    node(ListingDetailScreenTags.PHOTO).performClick()
    node(ListingDetailScreenTags.FULL_SCREEN_PHOTOS).assertIsDisplayed()

    // Found by its TalkBack label, which the icon inside the button carries.
    composeTestRule
        .onNodeWithContentDescription(context.getString(R.string.listing_detail_photo_close))
        .performClick()
    node(ListingDetailScreenTags.FULL_SCREEN_PHOTOS).assertDoesNotExist()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE) // Real decoding, so there is a photo to tap.
  fun systemBack_closesTheFullScreenPhotos() {
    setContent(
        ListingDetailUiState(
            listing = drillWithPhotos,
            listingPhotos = mapOf(firstPhoto to redPhoto()),
        )
    )
    waitForPhoto()
    node(ListingDetailScreenTags.PHOTO).performClick()
    node(ListingDetailScreenTags.FULL_SCREEN_PHOTOS).assertIsDisplayed()

    Espresso.pressBack()

    node(ListingDetailScreenTags.FULL_SCREEN_PHOTOS).assertDoesNotExist()
  }

  @Test
  fun tappingAPhotoNotDownloaded_opensNothing() {
    setContent(ListingDetailUiState(listing = drillWithPhotos))

    node(ListingDetailScreenTags.PHOTOS).performClick()

    node(ListingDetailScreenTags.FULL_SCREEN_PHOTOS).assertDoesNotExist()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE) // Real decoding, so there is a photo to tap.
  fun fullScreen_opensOnTheTappedPhoto() {
    setContent(
        ListingDetailUiState(
            listing = drillWithPhotos,
            listingPhotos = mapOf(firstPhoto to redPhoto(), secondPhoto to redPhoto()),
        )
    )
    node(ListingDetailScreenTags.PHOTOS).performTouchInput { swipeLeft() }
    waitForPhoto()

    node(ListingDetailScreenTags.PHOTO).performClick()

    // The detail's counter and the full screen one both show the second photo.
    composeTestRule
        .onAllNodesWithText(
            context.getString(R.string.listing_detail_photo_counter, 2, 2),
            useUnmergedTree = true,
        )
        .assertCountEquals(2)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE) // Real decoding, so there is a photo to tap.
  fun closingTheFullScreenPhotos_leavesTheDetailOnTheLastPhotoSeen() {
    setContent(
        ListingDetailUiState(
            listing = drillWithPhotos,
            listingPhotos = mapOf(firstPhoto to redPhoto(), secondPhoto to redPhoto()),
        )
    )
    waitForPhoto()
    node(ListingDetailScreenTags.PHOTO).performClick()

    node(ListingDetailScreenTags.FULL_SCREEN_PHOTOS).performTouchInput { swipeLeft() }
    node(ListingDetailScreenTags.FULL_SCREEN_CLOSE).performClick()

    node(ListingDetailScreenTags.FULL_SCREEN_PHOTOS).assertDoesNotExist()
    node(ListingDetailScreenTags.PHOTO_COUNTER)
        .assertTextEquals(context.getString(R.string.listing_detail_photo_counter, 2, 2))
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE) // Real decoding, so there is a photo to tap.
  fun fullScreenPhotos_stayOpen_afterRotation() {
    // Made once: new bytes on every recomposition would decode again each time.
    val uiState =
        ListingDetailUiState(
            listing = drillWithPhotos,
            listingPhotos = mapOf(firstPhoto to redPhoto()),
        )
    val restorationTester = StateRestorationTester(composeTestRule)
    restorationTester.setContent {
      ListingDetailContent(
          uiState = uiState,
          actions = ListingDetailActions(),
          onRetry = {},
          onSetPaused = {},
          onDelete = {},
      )
    }
    waitForPhoto()
    node(ListingDetailScreenTags.PHOTO).performClick()

    restorationTester.emulateSavedInstanceStateRestore()

    node(ListingDetailScreenTags.FULL_SCREEN_PHOTOS).assertIsDisplayed()
  }

  @Test
  fun buttonsOverThePhotos_stayTappable() {
    var backs = 0
    setContent(
        ownerState(drillWithPhotos).copy(listingPhotos = mapOf(firstPhoto to redPhoto())),
        ListingDetailActions(onBack = { backs++ }),
    )

    node(ListingDetailScreenTags.BACK_BUTTON).performClick()
    node(ListingDetailScreenTags.OWNER_MENU_BUTTON).performClick()

    assertEquals(1, backs)
    node(ListingDetailScreenTags.PAUSE_ITEM).assertIsDisplayed()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE) // Real decoding, so the sizes are the photo's.
  fun decodePhotoPreview_forTheDetail_keepsMoreDetailThanAThumbnail() = runTest {
    val photo = decodePhotoPreview(redPhoto(sizePx = 2400), maxSize = LISTING_PHOTO_MAX_SIZE)

    assertEquals(LISTING_PHOTO_MAX_SIZE, photo!!.width)
  }
}
