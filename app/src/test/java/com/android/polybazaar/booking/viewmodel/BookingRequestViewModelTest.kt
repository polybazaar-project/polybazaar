// Co-authored-by: Claude Code (Claude Fable 5.2)
// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.booking.viewmodel

import com.android.polybazaar.auth.model.AuthRepository
import com.android.polybazaar.auth.model.User
import com.android.polybazaar.booking.model.Booking
import com.android.polybazaar.booking.model.BookingStatus
import com.android.polybazaar.booking.model.FakeBookingRepository
import com.android.polybazaar.booking.model.MAX_HOURS_PER_DAY
import com.android.polybazaar.booking.model.PaymentMethod
import com.android.polybazaar.booking.model.escrowTotal
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.listing.model.FakeListingRepository
import com.android.polybazaar.listing.model.ItemListing
import com.android.polybazaar.listing.model.Listing
import com.android.polybazaar.listing.model.ListingCategory
import com.android.polybazaar.listing.model.ServiceListing
import java.net.UnknownHostException
import java.time.LocalDate
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.mock
import org.mockito.kotlin.times
import org.mockito.kotlin.verifyBlocking

@OptIn(ExperimentalCoroutinesApi::class)
class BookingRequestViewModelTest {

  private val testDispatcher = StandardTestDispatcher()

  private val today = LocalDate.of(2026, 11, 11)

  private fun day(dayOfMonth: Int): LocalDate = LocalDate.of(2026, 11, dayOfMonth)

  private fun days(range: IntRange): Set<LocalDate> = range.mapTo(mutableSetOf()) { day(it) }

  /** Offered on the 9th and 10th (already past), from the 13th to the 16th and on the 20th. */
  private val drill =
      ItemListing(
          category = ListingCategory.ITEM_TOOLS,
          price = 8.0,
          title = "Bosch drill set",
          description = "With bits",
          refundValue = 120.0,
          maxRentalDays = 3,
          listingId = "drill",
          ownerUid = "lender",
          availableDates = days(9..10) + days(13..16) + day(20),
      )

  private val renter =
      User(uid = "renter", email = "renter@epfl.ch", username = "Rita", isEmailVerified = true)

  @Before
  fun setUp() {
    Dispatchers.setMain(testDispatcher)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  private fun signedInAs(user: User): AuthRepository = mock {
    onBlocking { getCurrentUser() } doReturn user
  }

  /** Creates the ViewModel for [listing] and runs its first load to the end. */
  private fun loadedViewModel(
      listing: Listing = drill,
      auth: AuthRepository = signedInAs(renter),
      listings: FakeListingRepository = FakeListingRepository(allListings = listOf(listing)),
      isUsdcOffered: Boolean = false,
  ): BookingRequestViewModel {
    val viewModel =
        BookingRequestViewModel(listing.listingId!!, listings, auth, today, isUsdcOffered)
    testDispatcher.scheduler.advanceUntilIdle()
    return viewModel
  }

  @Test
  fun loading_showsTheListing_andOffersOnlyTheDaysStillToCome() {
    val state = loadedViewModel().uiState.value

    assertEquals(drill, state.listing)
    assertEquals(days(13..16) + day(20), state.selectableDays)
    assertTrue(state.selection.isEmpty())
    assertFalse(state.isLoading)
    assertNull(state.error)
  }

  @Test
  fun isLoading_whileTheListingIsBeingRead() {
    val listings = FakeListingRepository(allListings = listOf(drill))
    listings.gate = CompletableDeferred()
    val viewModel = loadedViewModel(listings = listings)

    assertTrue(viewModel.uiState.value.isLoading)
    assertNull(viewModel.uiState.value.listing)

    listings.gate?.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()
    assertFalse(viewModel.uiState.value.isLoading)
    assertEquals(drill, viewModel.uiState.value.listing)
  }

  @Test
  fun aFailedLoad_showsTheError_andRetryLoadsTheListing() {
    val listings = FakeListingRepository(allListings = listOf(drill))
    listings.failure = UnknownHostException()
    val viewModel = loadedViewModel(listings = listings)

    assertEquals(AppError.NETWORK, viewModel.uiState.value.error)
    assertNull(viewModel.uiState.value.listing)

    listings.failure = null
    viewModel.loadListing()
    testDispatcher.scheduler.advanceUntilIdle()

    assertNull(viewModel.uiState.value.error)
    assertEquals(drill, viewModel.uiState.value.listing)
  }

  @Test
  fun aVerifiedRenter_mayRequestSomeoneElsesListing() {
    val state = loadedViewModel().uiState.value

    assertTrue(state.canRequest)
    assertEquals(renter.uid, state.renterUid)
  }

  @Test
  fun theOwner_mayNotRequestTheirOwnListing() {
    val owner = renter.copy(uid = "lender")

    assertFalse(loadedViewModel(auth = signedInAs(owner)).uiState.value.canRequest)
  }

  @Test
  fun anUnverifiedUser_mayNotRequest() {
    val unverified = renter.copy(isEmailVerified = false)

    assertFalse(loadedViewModel(auth = signedInAs(unverified)).uiState.value.canRequest)
  }

  @Test
  fun aPausedListing_cannotBeRequested() {
    assertFalse(loadedViewModel(listing = drill.copy(isPaused = true)).uiState.value.canRequest)
  }

  @Test
  fun withoutASignedInUser_theListingIsShown_butCannotBeRequested() {
    val signedOut: AuthRepository = mock {
      onBlocking { getCurrentUser() } doThrow IllegalStateException("No user")
    }
    val state = loadedViewModel(auth = signedOut).uiState.value

    assertEquals(drill, state.listing)
    assertNull(state.error)
    assertFalse(state.canRequest)
    assertTrue(state.isViewerUnknown)
  }

  @Test
  fun aReload_afterTheUserCouldNotBeRead_allowsTheRequest() {
    val auth: AuthRepository = mock {
      onBlocking { getCurrentUser() } doThrow IllegalStateException("No user") doReturn renter
    }
    val viewModel = loadedViewModel(auth = auth)
    assertFalse(viewModel.uiState.value.canRequest)

    viewModel.loadListing()
    testDispatcher.scheduler.advanceUntilIdle()

    assertTrue(viewModel.uiState.value.canRequest)
    assertFalse(viewModel.uiState.value.isViewerUnknown)
  }

  @Test
  fun updateSelection_keepsOnlyTheDaysTheLenderOffers() {
    val viewModel = loadedViewModel()

    // The 10th is past, the 17th is not offered.
    viewModel.updateSelection(setOf(day(10), day(13), day(14), day(17)))

    assertEquals(days(13..14), viewModel.uiState.value.selection)
  }

  @Test
  fun daysInARow_giveTheirTotalAndBooking() {
    val viewModel = loadedViewModel()

    viewModel.updateSelection(days(13..15))
    val state = viewModel.uiState.value

    assertEquals(3, state.dayCount)
    assertEquals(24.0, state.total!!, 0.0)
    assertFalse(state.isTooLong)
    assertEquals(
        Booking(
            listingId = "drill",
            renterUid = "renter",
            lenderUid = "lender",
            days = days(13..15),
            // The item's refund value now, which the booking keeps (#32).
            agreedCompensation = 120.0,
        ),
        state.booking,
    )
  }

  @Test
  fun separateDays_areRequestedTogether_andEachIsPaid() {
    val viewModel = loadedViewModel()

    viewModel.updateSelection(setOf(day(13), day(16), day(20)))
    val state = viewModel.uiState.value

    assertEquals(setOf(day(13), day(16), day(20)), state.selection)
    assertEquals(3, state.dayCount)
    assertEquals(24.0, state.total!!, 0.0)
    assertEquals(setOf(day(13), day(16), day(20)), state.booking?.days)
  }

  @Test
  fun aSingleDay_isRequestedAlone() {
    val viewModel = loadedViewModel()

    viewModel.updateSelection(setOf(day(20)))
    val state = viewModel.uiState.value

    assertEquals(1, state.dayCount)
    assertEquals(8.0, state.total!!, 0.0)
    assertEquals(setOf(day(20)), state.booking?.days)
  }

  @Test
  fun noDayChosen_isNotAProblem_butGivesNoBooking() {
    val state = loadedViewModel().uiState.value

    assertFalse(state.isTooLong)
    assertNull(state.total)
    assertEquals(0, state.dayCount)
    assertNull(state.booking)
  }

  @Test
  fun choosingADayAwayFromTheOthers_keepsThemAll() {
    val viewModel = loadedViewModel()
    viewModel.updateSelection(setOf(day(13)))

    viewModel.updateSelection(setOf(day(13), day(15)))

    assertEquals(setOf(day(13), day(15)), viewModel.uiState.value.selection)
  }

  @Test
  fun unselectingADayInTheMiddle_keepsTheDaysOnEitherSide() {
    val viewModel = loadedViewModel()
    viewModel.updateSelection(days(13..15))

    viewModel.updateSelection(setOf(day(13), day(15)))

    assertEquals(setOf(day(13), day(15)), viewModel.uiState.value.selection)
  }

  @Test
  fun aRangeOverDaysNotOffered_keepsOnlyTheOfferedOnes() {
    val viewModel = loadedViewModel(listing = drill.copy(maxRentalDays = null))

    // Holding the 13th then tapping the 20th skips the 17th to the 19th, which are not offered.
    viewModel.updateSelection(days(13..20))

    assertEquals(days(13..16) + day(20), viewModel.uiState.value.selection)
  }

  @Test
  fun separateDays_countTogether_towardsMaxRentalDays() {
    val viewModel = loadedViewModel()

    // Four days, no two of them in a row, are still four days: one more than the drill allows.
    viewModel.updateSelection(setOf(day(13), day(15), day(16), day(20)))
    val state = viewModel.uiState.value

    assertEquals(4, state.dayCount)
    assertTrue(state.isTooLong)
    assertNull(state.total)
    assertNull(state.booking)
  }

  @Test
  fun moreDaysThanMaxRentalDays_cannotBeRequested() {
    val viewModel = loadedViewModel()

    viewModel.updateSelection(days(13..16))
    val state = viewModel.uiState.value

    assertTrue(state.isTooLong)
    assertEquals(3, state.maxRentalDays)
    assertNull(state.total)
    assertNull(state.booking)
  }

  @Test
  fun anItemWithoutMaxRentalDays_hasNoLimit() {
    val viewModel = loadedViewModel(listing = drill.copy(maxRentalDays = null))

    viewModel.updateSelection(days(13..16))

    assertFalse(viewModel.uiState.value.isTooLong)
    assertEquals(days(13..16), viewModel.uiState.value.booking?.days)
  }

  private val tutoring =
      ServiceListing(
          category = ListingCategory.SERVICE_TUTORING,
          price = 25.5,
          title = "Analysis tutoring",
          description = "Before the exam",
          listingId = "tutoring",
          ownerUid = "lender",
          availableDates = days(13..16),
      )

  @Test
  fun aService_isPricedByTheHour_onEachDay() {
    val viewModel = loadedViewModel(listing = tutoring)
    viewModel.updateSelection(days(13..14))

    viewModel.updateHoursPerDay(3)
    val state = viewModel.uiState.value

    // 25.5 × 3 hours × 2 days (#692).
    assertEquals(6, state.billedUnits)
    assertEquals(153.0, state.total!!, 0.0)
    assertEquals(3, state.booking?.hoursPerDay)
  }

  @Test
  fun theHoursPerDay_stayBetweenOneAndTheMost() {
    val viewModel = loadedViewModel(listing = tutoring)

    viewModel.updateHoursPerDay(0)
    assertEquals(1, viewModel.uiState.value.hoursPerDay)
    viewModel.updateHoursPerDay(MAX_HOURS_PER_DAY + 1)
    assertEquals(MAX_HOURS_PER_DAY, viewModel.uiState.value.hoursPerDay)
  }

  @Test
  fun anItem_isPricedByTheDay_andSendsNoHours() {
    val viewModel = loadedViewModel()
    viewModel.updateSelection(days(13..14))

    // Hours left over from nothing: an item ignores them, and the rules would refuse them.
    viewModel.updateHoursPerDay(5)
    val state = viewModel.uiState.value

    assertEquals(16.0, state.total!!, 0.0)
    assertNull(state.booking?.hoursPerDay)
  }

  @Test
  fun aService_withOneHourADay_hasNoDayLimit() {
    val tutoring =
        ServiceListing(
            category = ListingCategory.SERVICE_TUTORING,
            price = 25.5,
            title = "Analysis tutoring",
            description = "Before the exam",
            listingId = "tutoring",
            ownerUid = "lender",
            availableDates = days(13..16),
        )
    val viewModel = loadedViewModel(listing = tutoring)

    viewModel.updateSelection(days(13..16))
    val state = viewModel.uiState.value

    assertFalse(state.isTooLong)
    assertEquals(102.0, state.total!!, 0.0)
    assertEquals("tutoring", state.booking?.listingId)
    // A service has no refund value, so nothing to agree to (#32).
    assertNull(state.booking?.agreedCompensation)
  }

  @Test
  fun aUserWhoMayNotRequest_getsNoBooking() {
    val viewModel = loadedViewModel(auth = signedInAs(renter.copy(isEmailVerified = false)))

    viewModel.updateSelection(days(13..14))

    assertEquals(16.0, viewModel.uiState.value.total!!, 0.0)
    assertNull(viewModel.uiState.value.booking)
    // Known and refused, which is not the same as an account that could not be read.
    assertFalse(viewModel.uiState.value.isViewerUnknown)
  }

  @Test
  fun aReload_dropsTheChosenDaysTheLenderTookBack() {
    val listings = FakeListingRepository(allListings = listOf(drill))
    val viewModel = loadedViewModel(listings = listings)
    viewModel.updateSelection(days(13..15))

    listings.allListings = listOf(drill.copy(availableDates = days(13..14)))
    viewModel.loadListing()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(days(13..14), viewModel.uiState.value.selection)
  }

  @Test
  fun aReload_keepsTheDaysOnEitherSide_whenTheLenderTookBackADayInTheMiddle() {
    val listings = FakeListingRepository(allListings = listOf(drill))
    val viewModel = loadedViewModel(listings = listings)
    viewModel.updateSelection(days(13..15))

    listings.allListings = listOf(drill.copy(availableDates = setOf(day(13), day(15))))
    viewModel.loadListing()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(setOf(day(13), day(15)), viewModel.uiState.value.selection)
  }

  private fun own(id: String, days: Set<LocalDate>, status: BookingStatus) =
      Booking("drill", "renter", "lender", days, status, id)

  private fun withOwnBookings(bookings: FakeBookingRepository): BookingRequestViewModel =
      BookingRequestViewModel(
              "drill",
              FakeListingRepository(allListings = listOf(drill)),
              signedInAs(renter),
              today,
              bookingRepository = bookings,
          )
          .also { testDispatcher.scheduler.advanceUntilIdle() }

  @Test
  fun daysTheRenterAlreadyRequested_areMarked_andCannotBeChosenAgain() {
    val bookings =
        FakeBookingRepository().apply {
          renterBookings =
              listOf(
                  own("waiting", days(14..15), BookingStatus.REQUESTED),
                  // Over: neither marked nor kept from being chosen.
                  own("declined", setOf(day(16)), BookingStatus.DECLINED),
              )
        }
    val viewModel = withOwnBookings(bookings)

    val state = viewModel.uiState.value
    assertEquals(days(14..15), state.requestedDays)
    assertEquals(setOf(day(13), day(16), day(20)), state.selectableDays)
    viewModel.updateSelection(days(13..16))
    assertEquals(setOf(day(13), day(16)), viewModel.uiState.value.selection)
  }

  @Test
  fun daysOfTheRentersConfirmedBookings_areMarkedBooked() {
    val bookings =
        FakeBookingRepository().apply {
          renterBookings = listOf(own("confirmed", setOf(day(18)), BookingStatus.CONFIRMED))
        }

    val state = withOwnBookings(bookings).uiState.value

    assertEquals(setOf(day(18)), state.bookedDays)
    assertTrue(state.requestedDays.isEmpty())
  }

  // Taken as "none", a failed read would let the renter request their waiting days again.
  @Test
  fun ownBookingsThatCannotBeRead_failTheLoad_soNothingCanBeRequested() {
    val bookings =
        FakeBookingRepository().apply {
          renterBookings = listOf(own("waiting", days(14..15), BookingStatus.REQUESTED))
          loadFailure = UnknownHostException()
        }

    val viewModel = withOwnBookings(bookings)
    viewModel.updateSelection(days(14..15))

    val state = viewModel.uiState.value
    assertEquals(AppError.NETWORK, state.error)
    assertTrue(state.selectableDays.isEmpty())
    assertNull(state.booking)
  }

  @Test
  fun aRetry_onceOwnBookingsCanBeRead_marksThem() {
    val bookings =
        FakeBookingRepository().apply {
          renterBookings = listOf(own("waiting", days(14..15), BookingStatus.REQUESTED))
          loadFailure = UnknownHostException()
        }
    val viewModel = withOwnBookings(bookings)

    bookings.loadFailure = null
    viewModel.loadListing()
    testDispatcher.scheduler.advanceUntilIdle()

    val state = viewModel.uiState.value
    assertNull(state.error)
    assertEquals(days(14..15), state.requestedDays)
    assertEquals(setOf(day(13), day(16), day(20)), state.selectableDays)
  }

  // Only a user who may request reads their bookings: here the owner, who may not request.
  @Test
  fun someoneWhoMayNotRequest_readsNoBookings_andStillSeesTheListing() {
    val bookings = FakeBookingRepository().apply { loadFailure = UnknownHostException() }

    val viewModel =
        BookingRequestViewModel(
                "drill",
                FakeListingRepository(allListings = listOf(drill)),
                signedInAs(renter.copy(uid = "lender")),
                today,
                bookingRepository = bookings,
            )
            .also { testDispatcher.scheduler.advanceUntilIdle() }

    val state = viewModel.uiState.value
    assertEquals(0, bookings.loadCount)
    assertNull(state.error)
    assertEquals(drill, state.listing)
    assertFalse(state.canRequest)
  }

  @Test
  fun aReload_doesNotReadTheSignedInUserAgain() {
    val auth = signedInAs(renter)
    val viewModel = loadedViewModel(auth = auth)

    viewModel.loadListing()
    testDispatcher.scheduler.advanceUntilIdle()

    verifyBlocking(auth, times(1)) { getCurrentUser() }
    assertTrue(viewModel.uiState.value.canRequest)
  }

  @Test
  fun theState_carriesTheDayTheScreenWasOpenedOn() {
    assertEquals(today, loadedViewModel().uiState.value.today)
  }

  @Test
  fun aRequest_isPaidInCashByDefault_withoutAPrice() {
    val viewModel = loadedViewModel(isUsdcOffered = true)
    viewModel.updateSelection(days(13..14))

    val booking = viewModel.uiState.value.booking!!
    assertEquals(PaymentMethod.CASH, booking.paymentMethod)
    assertNull(booking.agreedPrice)
  }

  @Test
  fun choosingUsdc_keepsTheListingsPriceForTheEscrow() {
    val viewModel = loadedViewModel(isUsdcOffered = true)
    viewModel.updateSelection(days(13..14))
    viewModel.selectPaymentMethod(PaymentMethod.USDC)

    val booking = viewModel.uiState.value.booking!!
    assertEquals(PaymentMethod.USDC, booking.paymentMethod)
    assertEquals(8.0, booking.agreedPrice)
    // What RentalEscrow.deposit will receive: the total the screen shows.
    assertEquals(viewModel.uiState.value.total, booking.escrowTotal)

    viewModel.selectPaymentMethod(PaymentMethod.CASH)
    assertNull(viewModel.uiState.value.booking!!.agreedPrice)
  }

  @Test
  fun usdc_cannotBeChosenBeforeTheEscrowIsDeployed() {
    val viewModel = loadedViewModel(isUsdcOffered = false)
    viewModel.updateSelection(days(13..14))
    viewModel.selectPaymentMethod(PaymentMethod.USDC)

    assertFalse(viewModel.uiState.value.isUsdcOffered)
    assertEquals(PaymentMethod.CASH, viewModel.uiState.value.booking!!.paymentMethod)
  }
}
