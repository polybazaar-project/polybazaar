// Co-authored-by: Claude Code (Claude Fable 5.2)
// Co-authored-by: Claude Code (Claude Opus 5.5)
// Co-authored-by: Copilot (Auto)
package com.android.polybazaar.booking.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.polybazaar.R
import com.android.polybazaar.auth.model.AuthRepository
import com.android.polybazaar.auth.model.User
import com.android.polybazaar.booking.model.Booking
import com.android.polybazaar.booking.model.FakeBookingRepository
import com.android.polybazaar.booking.model.MAX_HOURS_PER_DAY
import com.android.polybazaar.booking.model.PaymentMethod
import com.android.polybazaar.booking.viewmodel.BookingRequestUiState
import com.android.polybazaar.booking.viewmodel.BookingRequestViewModel
import com.android.polybazaar.booking.viewmodel.BookingUiState
import com.android.polybazaar.booking.viewmodel.BookingViewModel
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.model.AppException
import com.android.polybazaar.listing.model.FakeListingRepository
import com.android.polybazaar.listing.model.ItemListing
import com.android.polybazaar.listing.model.ListingCategory
import com.android.polybazaar.listing.model.ServiceListing
import com.android.polybazaar.listing.model.formatChf
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock

@RunWith(AndroidJUnit4::class)
class BookingRequestScreenTest {

  @get:Rule val composeTestRule = createComposeRule()

  private val context: Context = ApplicationProvider.getApplicationContext()

  private fun day(dayOfMonth: Int): LocalDate = LocalDate.of(2026, 11, dayOfMonth)

  private fun days(range: IntRange): Set<LocalDate> = range.mapTo(mutableSetOf()) { day(it) }

  private val drill =
      ItemListing(
          category = ListingCategory.ITEM_TOOLS,
          price = 8.0,
          title = "Bosch drill set",
          description = "Cordless drill with two batteries.",
          refundValue = 120.0,
          maxRentalDays = 3,
          listingId = "drill",
          ownerUid = "lender",
          availableDates = days(13..16) + day(20),
      )
  private val tutoring =
      ServiceListing(
          category = ListingCategory.SERVICE_TUTORING,
          price = 25.5,
          title = "Analysis tutoring",
          description = "One hour before the exam.",
          listingId = "tutoring",
          ownerUid = "lender",
          availableDates = days(13..16),
      )

  /** The drill as a renter who may request it sees it, with [selection] chosen. */
  private fun drillState(selection: Set<LocalDate> = emptySet()) =
      BookingRequestUiState(
          listing = drill,
          renterUid = "renter",
          selectableDays = drill.availableDates,
          selection = selection,
      )

  private fun setContent(
      uiState: BookingRequestUiState,
      submitState: BookingUiState = BookingUiState(),
      actions: BookingRequestActions = BookingRequestActions(),
  ) {
    composeTestRule.setContent {
      BookingRequestContent(uiState = uiState, submitState = submitState, actions = actions)
    }
  }

  private fun node(tag: String) = composeTestRule.onNodeWithTag(tag)

  @Test
  fun whileLoading_showsTheIndicator() {
    setContent(BookingRequestUiState(isLoading = true))

    node(BookingRequestScreenTags.LOADING_INDICATOR).assertIsDisplayed()
    node(BookingRequestScreenTags.SUBMIT_BUTTON).assertDoesNotExist()
  }

  @Test
  fun aLoadError_isShown_withRetry() {
    var retries = 0
    setContent(
        BookingRequestUiState(error = AppError.NETWORK),
        actions = BookingRequestActions(onRetry = { retries++ }),
    )

    node(BookingRequestScreenTags.ERROR_MESSAGE).assertIsDisplayed()
    node(BookingRequestScreenTags.RETRY_BUTTON).performClick()
    assertEquals(1, retries)
  }

  @Test
  fun back_leavesTheScreen() {
    var backs = 0
    setContent(drillState(), actions = BookingRequestActions(onBack = { backs++ }))

    node(BookingRequestScreenTags.BACK_BUTTON).performClick()

    assertEquals(1, backs)
  }

  @Test
  fun beforeAnyDayIsChosen_asksForDates_andCannotBeRequested() {
    setContent(drillState())

    node(BookingRequestScreenTags.LISTING_TITLE).assertTextEquals("Bosch drill set")
    composeTestRule
        .onNodeWithText(context.getString(R.string.booking_request_dates_placeholder))
        .assertIsDisplayed()
    node(BookingRequestScreenTags.DATES_MESSAGE).assertDoesNotExist()
    node(BookingRequestScreenTags.TOTAL).assertDoesNotExist()
    node(BookingRequestScreenTags.SUBMIT_BUTTON).assertIsNotEnabled()
  }

  @Test
  fun daysInARow_showTheDatesThePriceAndTheTotal() {
    setContent(drillState(selection = days(13..15)))

    composeTestRule.onNodeWithText("13–15 Nov").assertIsDisplayed()
    node(BookingRequestScreenTags.PRICE_LINE)
        .assertTextEquals(
            context.resources.getQuantityString(R.plurals.booking_request_price_line, 3, "CHF 8", 3)
        )
    node(BookingRequestScreenTags.TOTAL).assertTextEquals("CHF 24")
    node(BookingRequestScreenTags.SUBMIT_BUTTON).assertIsEnabled()
  }

  @Test
  fun separateDays_showTogether_withThePriceOfEachDay() {
    setContent(drillState(selection = setOf(day(13), day(15), day(20))))

    composeTestRule.onNodeWithText("13, 15, 20 Nov").assertIsDisplayed()
    node(BookingRequestScreenTags.PRICE_LINE)
        .assertTextEquals(
            context.resources.getQuantityString(R.plurals.booking_request_price_line, 3, "CHF 8", 3)
        )
    node(BookingRequestScreenTags.TOTAL).assertTextEquals("CHF 24")
    node(BookingRequestScreenTags.SUBMIT_BUTTON).assertIsEnabled()
  }

  @Test
  fun aSingleDay_isWrittenInTheSingular() {
    setContent(drillState(selection = setOf(day(20))))

    node(BookingRequestScreenTags.PRICE_LINE)
        .assertTextEquals(
            context.resources.getQuantityString(R.plurals.booking_request_price_line, 1, "CHF 8", 1)
        )
    node(BookingRequestScreenTags.TOTAL).assertTextEquals("CHF 8")
  }

  @Test
  fun anItem_showsItsDamageCompensation_andHowPaymentWorks() {
    setContent(drillState())

    node(BookingRequestScreenTags.DAMAGE)
        .assertTextEquals(context.getString(R.string.booking_request_damage, "CHF 120"))
    node(BookingRequestScreenTags.PAYMENT)
        .assertTextEquals(context.getString(R.string.booking_request_payment))
  }

  @Test
  fun aService_hasNoDamageCompensation() {
    setContent(
        BookingRequestUiState(
            listing = tutoring,
            renterUid = "renter",
            selectableDays = tutoring.availableDates,
            selection = days(13..14),
        )
    )

    node(BookingRequestScreenTags.DAMAGE).assertDoesNotExist()
    node(BookingRequestScreenTags.TOTAL).assertTextEquals("CHF 51")
    node(BookingRequestScreenTags.PAYMENT).assertIsDisplayed()
  }

  private fun tutoringState(hours: Int) =
      BookingRequestUiState(
          listing = tutoring,
          renterUid = "renter",
          selectableDays = tutoring.availableDates,
          selection = days(13..14),
          hoursPerDay = hours,
      )

  @Test
  fun theHours_areReadByTalkBack_whenTheyChange() {
    setContent(tutoringState(hours = 3))

    // Polite: TalkBack reads the new value after the tap, without moving its focus there.
    node(BookingRequestScreenTags.HOURS_VALUE)
        .assert(SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite))
  }

  @Test
  fun aService_showsItsHours_andIsPricedByTheHour() {
    setContent(tutoringState(hours = 3))

    node(BookingRequestScreenTags.HOURS_VALUE)
        .assertTextEquals(
            context.resources.getQuantityString(R.plurals.booking_request_hours_value, 3, 3)
        )
    node(BookingRequestScreenTags.PRICE_LINE)
        .assertTextEquals(
            context.resources.getQuantityString(
                R.plurals.booking_request_price_line_hours,
                2,
                formatChf(25.5),
                3,
                2,
            )
        )
    // 25.5 × 3 hours × 2 days (#692).
    node(BookingRequestScreenTags.TOTAL).assertTextEquals(formatChf(153.0))
  }

  @Test
  fun theHourButtons_changeTheHours_withinTheirRange() {
    val changes = mutableListOf<Int>()
    setContent(
        tutoringState(hours = 3),
        actions = BookingRequestActions(onHoursPerDayChange = { changes += it }),
    )

    node(BookingRequestScreenTags.HOURS_MORE).performClick()
    node(BookingRequestScreenTags.HOURS_LESS).performClick()

    assertEquals(listOf(4, 2), changes)
  }

  @Test
  fun theHourButtons_stopAtOneAndAtTheMost() {
    var hours by mutableIntStateOf(1)
    composeTestRule.setContent {
      BookingRequestContent(
          uiState = tutoringState(hours),
          submitState = BookingUiState(),
          actions = BookingRequestActions(onHoursPerDayChange = { hours = it }),
      )
    }

    node(BookingRequestScreenTags.HOURS_LESS).assertIsNotEnabled()
    hours = MAX_HOURS_PER_DAY
    node(BookingRequestScreenTags.HOURS_MORE).assertIsNotEnabled()
    node(BookingRequestScreenTags.HOURS_LESS).assertIsEnabled()
  }

  @Test
  fun anItem_hasNoHours() {
    setContent(drillState(selection = days(13..14)))

    node(BookingRequestScreenTags.HOURS_VALUE).assertDoesNotExist()
  }

  @Test
  fun aListingWithoutDays_saysSo_andTheDatesCannotBeOpened() {
    setContent(drillState().copy(selectableDays = emptySet()))

    node(BookingRequestScreenTags.DATES_MESSAGE)
        .assertTextEquals(context.getString(R.string.booking_request_no_days))
    node(BookingRequestScreenTags.DATES_FIELD).assertIsNotEnabled()
    node(BookingRequestScreenTags.SUBMIT_BUTTON).assertIsNotEnabled()
  }

  @Test
  fun moreDaysThanTheItemAllows_areRefused() {
    setContent(drillState(selection = days(13..16)))

    node(BookingRequestScreenTags.DATES_MESSAGE)
        .assertTextEquals(
            context.resources.getQuantityString(R.plurals.booking_request_too_long, 3, 3)
        )
    node(BookingRequestScreenTags.PRICE_LINE).assertDoesNotExist()
    node(BookingRequestScreenTags.TOTAL).assertDoesNotExist()
    node(BookingRequestScreenTags.SUBMIT_BUTTON).assertIsNotEnabled()
  }

  @Test
  fun aUserWhoMayNotRequest_isTold_andCannotRequest() {
    setContent(drillState(selection = days(13..14)).copy(renterUid = null))

    node(BookingRequestScreenTags.NOT_ALLOWED).assertIsDisplayed()
    node(BookingRequestScreenTags.ACCOUNT_UNKNOWN).assertDoesNotExist()
    node(BookingRequestScreenTags.SUBMIT_BUTTON).assertIsNotEnabled()
  }

  @Test
  fun aUserWhoMayRequest_isNotWarned() {
    setContent(drillState())

    node(BookingRequestScreenTags.NOT_ALLOWED).assertDoesNotExist()
    node(BookingRequestScreenTags.ACCOUNT_UNKNOWN).assertDoesNotExist()
  }

  @Test
  fun whenTheAccountCouldNotBeChecked_theRenterIsNotRefused_andCanRetry() {
    var retries = 0
    setContent(
        drillState(selection = days(13..14)).copy(renterUid = null, isViewerUnknown = true),
        actions = BookingRequestActions(onRetry = { retries++ }),
    )

    node(BookingRequestScreenTags.ACCOUNT_UNKNOWN)
        .assertTextEquals(context.getString(R.string.booking_request_account_unknown))
    node(BookingRequestScreenTags.NOT_ALLOWED).assertDoesNotExist()
    node(BookingRequestScreenTags.SUBMIT_BUTTON).assertIsNotEnabled()
    node(BookingRequestScreenTags.ACCOUNT_RETRY_BUTTON).performScrollTo().performClick()

    assertEquals(1, retries)
  }

  @Test
  fun whileTheAccountIsCheckedAgain_retryIsDisabled() {
    setContent(drillState().copy(renterUid = null, isViewerUnknown = true, isLoading = true))

    node(BookingRequestScreenTags.ACCOUNT_RETRY_BUTTON).assertIsNotEnabled()
  }

  @Test
  fun requestBooking_asksForTheRequest() {
    var requests = 0
    setContent(
        drillState(selection = days(13..15)),
        actions = BookingRequestActions(onRequest = { requests++ }),
    )

    node(BookingRequestScreenTags.SUBMIT_BUTTON).performScrollTo().performClick()

    assertEquals(1, requests)
  }

  @Test
  fun whileSubmitting_nothingCanBeChanged() {
    setContent(drillState(selection = days(13..15)), BookingUiState(isSubmitting = true))

    node(BookingRequestScreenTags.SUBMIT_BUTTON).assertIsNotEnabled()
    node(BookingRequestScreenTags.DATES_FIELD).assertIsNotEnabled()
  }

  @Test
  fun aFailedRequest_showsTheError_andCanBeSentAgain() {
    setContent(drillState(selection = days(13..15)), BookingUiState(error = AppError.NETWORK))

    node(BookingRequestScreenTags.SUBMIT_ERROR).assertIsDisplayed()
    node(BookingRequestScreenTags.SUBMIT_BUTTON).assertIsEnabled()
  }

  @Test
  fun onceSent_aService_confirmsTheHoursADay() {
    setContent(tutoringState(hours = 3), BookingUiState(isQueued = true))

    val time =
        context.resources.getQuantityString(
            R.plurals.booking_card_days_with_hours,
            3,
            "13–14 Nov",
            3,
        )
    node(BookingRequestScreenTags.SENT_MESSAGE)
        .assertTextEquals(context.getString(R.string.booking_request_sent_message, time))
  }

  @Test
  fun onceSent_confirmsSeparateDays() {
    setContent(
        drillState(selection = setOf(day(13), day(15), day(16))),
        BookingUiState(isQueued = true),
    )

    node(BookingRequestScreenTags.SENT_MESSAGE)
        .assertTextEquals(context.getString(R.string.booking_request_sent_message, "13, 15–16 Nov"))
  }

  @Test
  fun onceSent_confirmsTheDays_andDoneLeaves() {
    var dones = 0
    setContent(
        drillState(selection = days(13..15)),
        BookingUiState(isQueued = true),
        BookingRequestActions(onDone = { dones++ }),
    )

    node(BookingRequestScreenTags.SENT_MESSAGE)
        .assertTextEquals(context.getString(R.string.booking_request_sent_message, "13–15 Nov"))
    node(BookingRequestScreenTags.SUBMIT_BUTTON).assertDoesNotExist()
    node(BookingRequestScreenTags.DONE_BUTTON).performClick()
    assertEquals(1, dones)
  }

  @Test
  fun theDatesField_isNamedForTalkBack() {
    setContent(drillState())

    composeTestRule
        .onNode(hasContentDescription(context.getString(R.string.booking_request_dates_label)))
        .assertIsDisplayed()
  }

  @Test
  fun inTheCalendar_theRentersOwnDaysAreMarked_andCannotBeChosen() {
    var selection: Set<LocalDate>? = null
    setContent(
        drillState()
            .copy(
                today = day(11),
                selectableDays = setOf(day(13), day(16), day(20)),
                requestedDays = days(14..15),
                bookedDays = setOf(day(18)),
            ),
        actions = BookingRequestActions(onSelectionChange = { selection = it }),
    )

    node(BookingRequestScreenTags.DATES_FIELD).performClick()
    node(AvailabilityCalendarTags.day(day(14))).performClick()
    node(AvailabilityCalendarTags.day(day(18))).performClick()

    assertEquals(null, selection)
    node(AvailabilityCalendarTags.legend(CalendarDayState.REQUESTED_BY_YOU)).assertExists()
    node(AvailabilityCalendarTags.legend(CalendarDayState.BOOKED_BY_YOU)).assertExists()
    node(AvailabilityCalendarTags.legend(CalendarDayState.BOOKED)).assertDoesNotExist()
  }

  @Test
  fun tappingTheDates_opensTheCalendar_whereOnlyOfferedDaysCanBeChosen() {
    var selection: Set<LocalDate>? = null
    setContent(
        drillState().copy(today = day(11)),
        actions = BookingRequestActions(onSelectionChange = { selection = it }),
    )

    node(BookingRequestScreenTags.DATES_FIELD).performClick()
    node(AvailabilityCalendarSheetTags.TITLE)
        .assertTextEquals(context.getString(R.string.booking_request_dates_sheet_title))
    // The 17th is not offered.
    node(AvailabilityCalendarTags.day(day(17))).performClick()
    assertEquals(null, selection)
    node(AvailabilityCalendarTags.day(day(13))).performClick()

    assertEquals(setOf(day(13)), selection)
  }

  @Test
  fun withItsViewModels_separateDaysAreRequested_thenConfirmed() {
    val renter =
        User(uid = "renter", email = "renter@epfl.ch", username = "Rita", isEmailVerified = true)
    val auth: AuthRepository = mock { onBlocking { getCurrentUser() } doReturn renter }
    val bookings = FakeBookingRepository()
    val viewModel =
        BookingRequestViewModel(
            listingId = "drill",
            listingRepository = FakeListingRepository(allListings = listOf(drill)),
            authRepository = auth,
            today = day(11),
        )
    val bookingViewModel = BookingViewModel(bookings)
    var backs = 0
    composeTestRule.setContent {
      BookingRequestScreen(viewModel, bookingViewModel, onBack = { backs++ })
    }
    composeTestRule.waitForIdle()

    viewModel.updateSelection(setOf(day(13), day(15), day(20)))
    node(BookingRequestScreenTags.SUBMIT_BUTTON).performScrollTo().performClick()
    composeTestRule.waitForIdle()

    assertEquals(
        Booking(
            listingId = "drill",
            renterUid = "renter",
            lenderUid = "lender",
            days = setOf(day(13), day(15), day(20)),
            // The drill's refund value, as the screen showed it (#32).
            agreedCompensation = 120.0,
        ),
        bookings.requestedBooking,
    )
    assertEquals(1, bookings.requestCount)
    node(BookingRequestScreenTags.SENT_MESSAGE).assertIsDisplayed()
    node(BookingRequestScreenTags.DONE_BUTTON).performClick()
    assertEquals(1, backs)
    // The confirmation stays while the screen is leaving: the form coming back could be sent again.
    node(BookingRequestScreenTags.SENT_MESSAGE).assertIsDisplayed()
    node(BookingRequestScreenTags.SUBMIT_BUTTON).assertDoesNotExist()
  }

  @Test
  fun aRefusedRequest_explainsIt_onlyWhenRefused() {
    setContent(drillState(selection = days(13..15)), BookingUiState(error = AppError.NETWORK))
    node(BookingRequestScreenTags.REFUSED_HINT).assertDoesNotExist()
  }

  @Test
  fun aRequestRefusedByABlock_saysSo_withoutTheHintToCheckTheListing() {
    setContent(drillState(selection = days(13..15)), BookingUiState(error = AppError.BLOCKED))

    node(BookingRequestScreenTags.SUBMIT_ERROR)
        .performScrollTo()
        .assertTextEquals(context.getString(R.string.error_blocked))
    node(BookingRequestScreenTags.REFUSED_HINT).assertDoesNotExist()
  }

  @Test
  fun withItsViewModels_aRequestRefusedForANewRefundValue_reloadsIt_andSendsTheNewOne() {
    val renter =
        User(uid = "renter", email = "renter@epfl.ch", username = "Rita", isEmailVerified = true)
    val auth: AuthRepository = mock { onBlocking { getCurrentUser() } doReturn renter }
    val listings = FakeListingRepository(allListings = listOf(drill))
    val bookings = FakeBookingRepository()
    val viewModel =
        BookingRequestViewModel(
            listingId = "drill",
            listingRepository = listings,
            authRepository = auth,
            today = day(11),
        )
    val bookingViewModel = BookingViewModel(bookings)
    composeTestRule.setContent { BookingRequestScreen(viewModel, bookingViewModel, onBack = {}) }
    composeTestRule.waitForIdle()
    viewModel.updateSelection(setOf(day(13)))
    node(BookingRequestScreenTags.SUBMIT_BUTTON).performScrollTo().performClick()
    composeTestRule.waitForIdle()

    // The lender raised the refund value meanwhile, so the rules refuse the old one.
    listings.allListings = listOf(drill.copy(refundValue = 150.0))
    composeTestRule.runOnIdle {
      bookings.writeFailure?.invoke(AppException(AppError.PERMISSION_DENIED))
    }
    composeTestRule.waitUntil {
      (viewModel.uiState.value.listing as? ItemListing)?.refundValue == 150.0
    }

    node(BookingRequestScreenTags.REFUSED_HINT).performScrollTo().assertIsDisplayed()
    composeTestRule
        .onNodeWithText(context.getString(R.string.booking_request_damage, formatChf(150.0)))
        .assertExists()
    node(BookingRequestScreenTags.SUBMIT_BUTTON).performScrollTo().performClick()
    composeTestRule.waitForIdle()
    assertEquals(2, bookings.requestCount)
    assertEquals(150.0, bookings.requestedBooking?.agreedCompensation)
  }

  @Test
  fun withoutTheEscrow_noPaymentChoiceIsOffered() {
    setContent(drillState())

    node(BookingRequestScreenTags.PAY_CASH).assertDoesNotExist()
    node(BookingRequestScreenTags.PAY_USDC).assertDoesNotExist()
  }

  @Test
  fun withTheEscrow_cashIsChosen_andUsdcCanBePicked() {
    val chosen = mutableListOf<PaymentMethod>()
    setContent(
        drillState().copy(isUsdcOffered = true),
        actions = BookingRequestActions(onPaymentMethodChange = { chosen += it }),
    )

    // The choice replaces "Payment is arranged between you".
    node(BookingRequestScreenTags.PAYMENT).assertDoesNotExist()
    node(BookingRequestScreenTags.PAY_CASH).assertIsSelected()
    node(BookingRequestScreenTags.PAY_USDC)
        .assertIsNotSelected()
        .assertTextEquals(context.getString(R.string.booking_request_pay_usdc))
    node(BookingRequestScreenTags.USDC_HELP).assertDoesNotExist()

    node(BookingRequestScreenTags.PAY_USDC).performClick()
    assertEquals(listOf(PaymentMethod.USDC), chosen)
  }

  @Test
  fun choosingUsdc_explainsTheEscrow() {
    setContent(drillState().copy(isUsdcOffered = true, paymentMethod = PaymentMethod.USDC))

    node(BookingRequestScreenTags.PAY_USDC).assertIsSelected()
    node(BookingRequestScreenTags.USDC_HELP)
        .assertTextEquals(context.getString(R.string.booking_request_usdc_help))
  }

  @Test
  fun whileSending_thePaymentChoiceIsLocked() {
    setContent(
        drillState().copy(isUsdcOffered = true),
        submitState = BookingUiState(isSubmitting = true),
    )

    node(BookingRequestScreenTags.PAY_USDC).assertIsNotEnabled()
  }
}
