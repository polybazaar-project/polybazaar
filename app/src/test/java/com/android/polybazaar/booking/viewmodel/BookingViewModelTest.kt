// Co-authored-by: Copilot (Auto)
// Co-authored-by: Claude Code (Claude Fable 5.2)
// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.booking.viewmodel

import androidx.lifecycle.ViewModelStore
import com.android.polybazaar.auth.model.User
import com.android.polybazaar.booking.model.Booking
import com.android.polybazaar.booking.model.BookingStatus
import com.android.polybazaar.booking.model.ConfirmationAction
import com.android.polybazaar.booking.model.EscrowPayment
import com.android.polybazaar.booking.model.EscrowState
import com.android.polybazaar.booking.model.FakeBookingRepository
import com.android.polybazaar.booking.model.ObservedBookings
import com.android.polybazaar.booking.model.PaymentMethod
import com.android.polybazaar.booking.model.RecoveredConfirmationFailure
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.model.AppException
import com.android.polybazaar.listing.model.FakeListingRepository
import com.android.polybazaar.listing.model.ItemListing
import com.android.polybazaar.listing.model.ListingCategory
import com.android.polybazaar.listing.model.ServiceListing
import com.android.polybazaar.profile.model.FakeProfileRepository
import com.android.polybazaar.review.model.FakeReviewRepository
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BookingViewModelTest {

  private val testDispatcher = StandardTestDispatcher()
  private val booking =
      Booking(
          listingId = "listing",
          renterUid = "renter",
          lenderUid = "lender",
          days = setOf(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 3)),
      )

  /** Only a confirmed booking is cancelled: a request is withdrawn instead (#400). */
  private val confirmed = booking.copy(status = BookingStatus.CONFIRMED)

  private lateinit var repository: FakeBookingRepository

  @Before
  fun setUp() {
    Dispatchers.setMain(testDispatcher)
    repository = FakeBookingRepository()
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  @Test
  fun requestBooking_queuesAndExposesQueuedState() = runTest {
    val viewModel = BookingViewModel(repository)

    viewModel.requestBooking(booking)
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(booking, repository.requestedBooking)
    assertEquals(BookingUiState(isQueued = true), viewModel.uiState.value)
  }

  @Test
  fun requestBooking_showsPendingAndIgnoresDuplicateRequest() = runTest {
    val gate = CompletableDeferred<Unit>()
    repository.pendingRequest = gate
    val viewModel = BookingViewModel(repository)

    viewModel.requestBooking(booking)
    testDispatcher.scheduler.runCurrent()
    viewModel.requestBooking(booking.copy(listingId = "other-listing"))

    assertTrue(viewModel.uiState.value.isSubmitting)
    assertEquals(1, repository.requestCount)

    gate.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()

    assertTrue(viewModel.uiState.value.isQueued)
    assertFalse(viewModel.uiState.value.isSubmitting)
  }

  @Test
  fun requestBooking_reportsFailureAfterLocalQueueAndAllowsRetry() = runTest {
    val viewModel = BookingViewModel(repository)

    viewModel.requestBooking(booking)
    testDispatcher.scheduler.advanceUntilIdle()
    assertTrue(viewModel.uiState.value.isQueued)

    repository.writeFailure?.invoke(AppException(AppError.NETWORK))

    assertFalse(viewModel.uiState.value.isQueued)
    assertEquals(AppError.NETWORK, viewModel.uiState.value.error)

    repository.writeFailure = null
    viewModel.requestBooking(booking)
    testDispatcher.scheduler.advanceUntilIdle()

    assertTrue(viewModel.uiState.value.isQueued)
    assertEquals(null, viewModel.uiState.value.error)
  }

  /** A service offered on [booking]'s days, so that the rules would accept the request. */
  private val offered =
      ServiceListing(
          ListingCategory.SERVICE_REPAIRS,
          8.0,
          "Bike repair",
          "Any bike",
          listingId = booking.listingId,
          ownerUid = booking.lenderUid,
          availableDates = booking.days,
      )

  private val refused = AppException(AppError.PERMISSION_DENIED)

  @Test
  fun requestBooking_refusedWhileTheListingStillAllowsIt_isBlocked() = runTest {
    repository.immediateWriteFailure = refused
    val viewModel = BookingViewModel(repository, FakeListingRepository(listOf(offered)))

    viewModel.requestBooking(booking)
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(AppError.BLOCKED, viewModel.uiState.value.error)
    assertFalse(viewModel.uiState.value.isSubmitting)
  }

  @Test
  fun requestBooking_refusedLaterWhileTheListingStillAllowsIt_isBlocked() = runTest {
    val viewModel = BookingViewModel(repository, FakeListingRepository(listOf(offered)))
    viewModel.requestBooking(booking)
    testDispatcher.scheduler.advanceUntilIdle()

    repository.writeFailure?.invoke(refused)
    // Shown at once, then told apart once the listing is read again.
    assertEquals(AppError.PERMISSION_DENIED, viewModel.uiState.value.error)
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(AppError.BLOCKED, viewModel.uiState.value.error)
    assertFalse(viewModel.uiState.value.isQueued)
  }

  @Test
  fun requestBooking_refusedForAChangedListing_staysRefused() = runTest {
    val changed =
        listOf(
            offered.copy(isPaused = true),
            offered.copy(availableDates = setOf(LocalDate.of(2026, 12, 1))),
            offered.copy(ownerUid = "someone else"),
        )
    changed.forEach { listing ->
      repository = FakeBookingRepository().apply { immediateWriteFailure = refused }
      val viewModel = BookingViewModel(repository, FakeListingRepository(listOf(listing)))

      viewModel.requestBooking(booking)
      testDispatcher.scheduler.advanceUntilIdle()

      assertEquals(listing.toString(), AppError.PERMISSION_DENIED, viewModel.uiState.value.error)
    }
  }

  @Test
  fun requestBooking_refusedWhenTheListingCantBeRead_staysRefused() = runTest {
    repository.immediateWriteFailure = refused
    val viewModel = BookingViewModel(repository, FakeListingRepository())

    viewModel.requestBooking(booking)
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(AppError.PERMISSION_DENIED, viewModel.uiState.value.error)
  }

  @Test
  fun stillAllows_checksTheRefundValueAndTheLongestRental() {
    val item =
        ItemListing(
            ListingCategory.ITEM_TOOLS,
            8.0,
            "Drill",
            "Bits",
            listingId = booking.listingId,
            ownerUid = booking.lenderUid,
            availableDates = booking.days,
            refundValue = 120.0,
        )
    val agreed = booking.copy(agreedCompensation = 120.0)

    assertTrue(item.stillAllows(agreed))
    assertFalse(item.copy(refundValue = 150.0).stillAllows(agreed))
    assertFalse(item.copy(maxRentalDays = 1).stillAllows(agreed))
    assertFalse(
        offered.stillAllows(booking.copy(paymentMethod = PaymentMethod.USDC, agreedPrice = 9.0))
    )
  }

  @Test
  fun requestBooking_reportsWriteFailureBeforeRepositoryReturns() = runTest {
    repository.immediateWriteFailure = AppException(AppError.PERMISSION_DENIED)
    val viewModel = BookingViewModel(repository)

    viewModel.requestBooking(booking)
    testDispatcher.scheduler.advanceUntilIdle()

    assertFalse(viewModel.uiState.value.isSubmitting)
    assertFalse(viewModel.uiState.value.isQueued)
    assertEquals(AppError.PERMISSION_DENIED, viewModel.uiState.value.error)
  }

  @Test
  fun requestBooking_exposesFailureAndAllowsRetry() = runTest {
    repository.failure = AppException(AppError.NETWORK)
    val viewModel = BookingViewModel(repository)

    viewModel.requestBooking(booking)
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(AppError.NETWORK, viewModel.uiState.value.error)
    assertFalse(viewModel.uiState.value.isSubmitting)

    repository.failure = null
    viewModel.requestBooking(booking)
    testDispatcher.scheduler.advanceUntilIdle()

    assertTrue(viewModel.uiState.value.isQueued)
    assertEquals(null, viewModel.uiState.value.error)
  }

  @Test
  fun requestBooking_cancellationIsNotExposedAsAnAppError() = runTest {
    repository.failure = CancellationException("screen closed")
    val viewModel = BookingViewModel(repository)

    viewModel.requestBooking(booking)
    testDispatcher.scheduler.advanceUntilIdle()

    assertFalse(viewModel.uiState.value.isSubmitting)
    assertFalse(viewModel.uiState.value.isQueued)
    assertEquals(null, viewModel.uiState.value.error)
    assertTrue(repository.requestJob?.isCancelled == true)
  }

  @Test
  fun observeRenterBookings_exposesLoadingAndResults() = runTest {
    val expected = listOf(booking.copy(id = "booking-id"))
    val gate = CompletableDeferred<Unit>()
    repository.renterBookings = expected
    repository.pendingLoad = gate
    val viewModel = BookingViewModel(repository)

    viewModel.observeRenterBookings()
    testDispatcher.scheduler.runCurrent()

    assertTrue(viewModel.uiState.value.isLoadingBookings)
    gate.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(expected, viewModel.uiState.value.bookings)
    assertFalse(viewModel.uiState.value.isLoadingBookings)
  }

  @Test
  fun confirmationActionsFollowRolesAndHandoverReturnOrder() {
    val confirmed = booking.copy(status = BookingStatus.CONFIRMED)
    val notified = confirmed.copy(handoverNotified = true)
    val handedOver = notified.copy(renterHandoverConfirmed = true)
    val returning = handedOver.copy(returnNotified = true)
    val completed = returning.copy(lenderReturnConfirmed = true)

    assertEquals(
        ConfirmationAction.NOTIFY_HANDOVER,
        confirmed.confirmationAction(BookingParty.LENDER),
    )
    assertEquals(null, confirmed.confirmationAction(BookingParty.RENTER))
    assertEquals(
        ConfirmationAction.CONFIRM_HANDOVER,
        notified.confirmationAction(BookingParty.RENTER),
    )
    assertEquals(null, notified.confirmationAction(BookingParty.LENDER))
    assertEquals(
        ConfirmationAction.NOTIFY_RETURN,
        handedOver.confirmationAction(BookingParty.RENTER),
    )
    assertEquals(null, handedOver.confirmationAction(BookingParty.LENDER))
    assertEquals(
        ConfirmationAction.CONFIRM_RETURN,
        returning.confirmationAction(BookingParty.LENDER),
    )
    assertEquals(null, returning.confirmationAction(BookingParty.RENTER))
    assertEquals(null, completed.confirmationAction(BookingParty.LENDER))
    assertEquals(null, booking.confirmationAction(BookingParty.LENDER))
  }

  @Test
  fun onlyTheHandover_waitsForAUsdcPayment() {
    val usdc =
        booking.copy(
            status = BookingStatus.CONFIRMED,
            paymentMethod = PaymentMethod.USDC,
            agreedPrice = 10.0,
        )
    fun paid(state: EscrowState) = usdc.copy(payment = EscrowPayment(state, 10.0, "0x1"))

    // Refunded before the handover: the rules refuse it, so no button to tap.
    assertNull(paid(EscrowState.REFUNDED).confirmationAction(BookingParty.LENDER))
    assertEquals(
        ConfirmationAction.NOTIFY_HANDOVER,
        paid(EscrowState.FUNDED).confirmationAction(BookingParty.LENDER),
    )
    // Once the item has left, a refund (or a mirror not read yet) must not hide the return.
    val handedOver =
        paid(EscrowState.REFUNDED).copy(handoverNotified = true, renterHandoverConfirmed = true)
    assertEquals(
        ConfirmationAction.NOTIFY_RETURN,
        handedOver.confirmationAction(BookingParty.RENTER),
    )
    assertEquals(
        ConfirmationAction.NOTIFY_RETURN,
        handedOver.copy(payment = null).confirmationAction(BookingParty.RENTER),
    )
  }

  @Test
  fun eachPartyQueuesTheMatchingConfirmationOperation() = runTest {
    val base = booking.copy(id = "a", status = BookingStatus.CONFIRMED)
    val stages =
        listOf(
            Triple(BookingParty.LENDER, base, ConfirmationAction.NOTIFY_HANDOVER),
            Triple(
                BookingParty.RENTER,
                base.copy(handoverNotified = true),
                ConfirmationAction.CONFIRM_HANDOVER,
            ),
            Triple(
                BookingParty.RENTER,
                base.copy(handoverNotified = true, renterHandoverConfirmed = true),
                ConfirmationAction.NOTIFY_RETURN,
            ),
            Triple(
                BookingParty.LENDER,
                base.copy(
                    handoverNotified = true,
                    renterHandoverConfirmed = true,
                    returnNotified = true,
                ),
                ConfirmationAction.CONFIRM_RETURN,
            ),
        )
    for ((party, current, action) in stages) {
      repository.renterBookings = listOf(current)
      repository.listingBookings = listOf(current)
      val viewModel = BookingViewModel(repository)
      if (party == BookingParty.RENTER) viewModel.observeRenterBookings()
      else viewModel.observeListingBookings("listing")
      testDispatcher.scheduler.runCurrent()
      viewModel.confirmBooking("a", action)
      testDispatcher.scheduler.runCurrent()
      viewModel.stopObservingBookings()
    }

    assertEquals(listOf("a"), repository.handoverNotifications)
    assertEquals(listOf("a"), repository.handoverConfirmations)
    assertEquals(listOf("a"), repository.returnNotifications)
    assertEquals(listOf("a"), repository.returnConfirmations)
  }

  @Test
  fun confirmationTracksPendingSnapshotsAndReportsRejectionForRetry() = runTest {
    val confirmed =
        booking.copy(id = "a", status = BookingStatus.CONFIRMED, handoverNotified = true)
    repository.renterBookings = listOf(confirmed)
    val viewModel = BookingViewModel(repository)
    viewModel.observeRenterBookings()
    testDispatcher.scheduler.runCurrent()

    viewModel.confirmBooking("a", ConfirmationAction.NOTIFY_RETURN)
    viewModel.confirmBooking("a", ConfirmationAction.CONFIRM_HANDOVER)
    viewModel.confirmBooking("a", ConfirmationAction.CONFIRM_HANDOVER)
    testDispatcher.scheduler.runCurrent()
    assertEquals(listOf("a"), repository.handoverConfirmations)
    assertTrue("a" in viewModel.uiState.value.submittingConfirmations)

    val optimistic = confirmed.copy(renterHandoverConfirmed = true)
    repository.bookingUpdates.emit(ObservedBookings(listOf(optimistic), setOf("a")))
    testDispatcher.scheduler.runCurrent()
    assertTrue("a" in viewModel.uiState.value.pendingBookingIds)
    assertTrue(viewModel.uiState.value.submittingConfirmations.isEmpty())
    viewModel.confirmBooking("a", ConfirmationAction.NOTIFY_RETURN)
    testDispatcher.scheduler.runCurrent()
    assertTrue(repository.returnNotifications.isEmpty())

    repository.confirmationWriteFailure?.invoke(AppException(AppError.PERMISSION_DENIED))
    repository.bookingUpdates.emit(ObservedBookings(listOf(confirmed)))
    testDispatcher.scheduler.runCurrent()
    assertEquals(
        ConfirmationFailure(ConfirmationAction.CONFIRM_HANDOVER, AppError.PERMISSION_DENIED),
        viewModel.uiState.value.confirmationFailures["a"],
    )
    viewModel.confirmBooking("a", ConfirmationAction.CONFIRM_HANDOVER)
    testDispatcher.scheduler.runCurrent()
    assertEquals(listOf("a", "a"), repository.handoverConfirmations)
    assertTrue(viewModel.uiState.value.confirmationFailures.isEmpty())
    viewModel.stopObservingBookings()
  }

  @Test
  fun observationUpdatesOtherPartyAndClearsPendingOnAcknowledgement() = runTest {
    val original = booking.copy(id = "a", status = BookingStatus.CONFIRMED)
    repository.renterBookings = listOf(original)
    val viewModel = BookingViewModel(repository)
    viewModel.observeRenterBookings()
    testDispatcher.scheduler.runCurrent()

    val changed = original.copy(handoverNotified = true)
    repository.bookingUpdates.emit(ObservedBookings(listOf(changed), setOf("a")))
    testDispatcher.scheduler.runCurrent()
    assertEquals(changed, viewModel.uiState.value.bookings.single())
    assertEquals(setOf("a"), viewModel.uiState.value.pendingBookingIds)
    repository.bookingUpdates.emit(ObservedBookings(listOf(changed)))
    testDispatcher.scheduler.runCurrent()
    assertTrue(viewModel.uiState.value.pendingBookingIds.isEmpty())
    viewModel.stopObservingBookings()
  }

  @Test
  fun recoveredConfirmationIsBlockedWhileCheckingAndCanBeRetriedAfterFailure() = runTest {
    val handover = booking.copy(id = "a", status = BookingStatus.CONFIRMED, handoverNotified = true)
    repository.renterBookings = listOf(handover)
    val viewModel = BookingViewModel(repository)
    viewModel.observeRenterBookings()
    testDispatcher.scheduler.runCurrent()

    repository.bookingUpdates.emit(
        ObservedBookings(listOf(handover), checkingConfirmationIds = setOf("a"))
    )
    testDispatcher.scheduler.runCurrent()
    viewModel.confirmBooking("a", ConfirmationAction.CONFIRM_HANDOVER)
    testDispatcher.scheduler.runCurrent()
    assertTrue(repository.handoverConfirmations.isEmpty())

    repository.bookingUpdates.emit(
        ObservedBookings(
            listOf(handover),
            confirmationFailures =
                mapOf(
                    "a" to
                        RecoveredConfirmationFailure(
                            ConfirmationAction.CONFIRM_HANDOVER,
                            AppError.NETWORK,
                        )
                ),
        )
    )
    testDispatcher.scheduler.runCurrent()
    assertEquals(
        ConfirmationFailure(ConfirmationAction.CONFIRM_HANDOVER, AppError.NETWORK),
        viewModel.uiState.value.confirmationFailures["a"],
    )
    viewModel.confirmBooking("a", ConfirmationAction.CONFIRM_HANDOVER)
    testDispatcher.scheduler.runCurrent()
    assertEquals(listOf("a"), repository.handoverConfirmations)
    assertTrue(viewModel.uiState.value.confirmationFailures.isEmpty())
    viewModel.stopObservingBookings()
  }

  @Test
  fun dismissingRecoveredFailureReportsStorageErrorsAndAllowsRetry() = runTest {
    val cancelled = booking.copy(id = "a", status = BookingStatus.CANCELLED)
    repository.renterBookings = listOf(cancelled)
    val viewModel = BookingViewModel(repository)
    viewModel.observeRenterBookings()
    testDispatcher.scheduler.runCurrent()
    repository.bookingUpdates.emit(
        ObservedBookings(
            listOf(cancelled),
            confirmationFailures =
                mapOf(
                    "a" to
                        RecoveredConfirmationFailure(
                            ConfirmationAction.CONFIRM_HANDOVER,
                            AppError.PERMISSION_DENIED,
                        )
                ),
        )
    )
    testDispatcher.scheduler.runCurrent()

    repository.dismissConfirmationError = AppException(AppError.NETWORK)
    viewModel.dismissConfirmationFailure("a")
    testDispatcher.scheduler.runCurrent()
    assertEquals(AppError.NETWORK, viewModel.uiState.value.error)
    assertTrue("a" in viewModel.uiState.value.confirmationFailures)

    repository.dismissConfirmationError = null
    viewModel.dismissConfirmationFailure("a")
    testDispatcher.scheduler.runCurrent()
    assertEquals(listOf("a", "a"), repository.dismissedConfirmations)
    assertTrue(viewModel.uiState.value.confirmationFailures.isEmpty())
    viewModel.stopObservingBookings()
  }

  @Test
  fun bookingObservationCanRetryAfterALoadFailure() = runTest {
    val expected = booking.copy(id = "a")
    repository.renterBookings = listOf(expected)
    repository.loadFailure = AppException(AppError.NETWORK)
    val viewModel = BookingViewModel(repository)

    viewModel.observeRenterBookings()
    testDispatcher.scheduler.runCurrent()
    assertEquals(AppError.NETWORK, viewModel.uiState.value.observationError)
    assertFalse(viewModel.uiState.value.isLoadingBookings)

    repository.loadFailure = null
    viewModel.observeRenterBookings()
    testDispatcher.scheduler.runCurrent()
    assertEquals(listOf(expected), viewModel.uiState.value.bookings)
    assertEquals(null, viewModel.uiState.value.observationError)
    assertEquals(2, repository.loadCount)
    viewModel.stopObservingBookings()
  }

  @Test
  fun listenerFailureKeepsCancellationErrorSeparateAndRetryRestoresLiveUpdates() = runTest {
    val pending =
        booking.copy(
            id = "a",
            status = BookingStatus.CONFIRMED,
            handoverNotified = true,
            renterHandoverConfirmed = true,
            returnNotified = true,
            lenderReturnConfirmed = true,
        )
    val submitting =
        booking.copy(id = "b", status = BookingStatus.CONFIRMED, handoverNotified = true)
    val cancellable = confirmed.copy(id = "c")
    repository.renterBookings = listOf(pending, submitting, cancellable)
    val viewModel = BookingViewModel(repository)
    viewModel.observeRenterBookings()
    testDispatcher.scheduler.runCurrent()

    repository.cancelFailure = AppException(AppError.PERMISSION_DENIED)
    viewModel.cancelBooking("c")
    testDispatcher.scheduler.runCurrent()
    repository.bookingUpdates.emit(ObservedBookings(repository.renterBookings, setOf("a")))
    testDispatcher.scheduler.runCurrent()
    viewModel.confirmBooking("b", ConfirmationAction.CONFIRM_HANDOVER)
    testDispatcher.scheduler.runCurrent()
    assertEquals(setOf("a"), viewModel.uiState.value.pendingBookingIds)
    assertTrue("b" in viewModel.uiState.value.submittingConfirmations)

    repository.bookingUpdateFailure = AppException(AppError.NETWORK)
    repository.bookingUpdates.emit(ObservedBookings(repository.renterBookings))
    testDispatcher.scheduler.runCurrent()
    val failed = viewModel.uiState.value
    assertEquals(AppError.NETWORK, failed.observationError)
    assertEquals(AppError.PERMISSION_DENIED, failed.error)
    assertEquals("c", failed.failedCancelId)
    assertTrue(failed.pendingBookingIds.isEmpty())
    assertTrue(failed.submittingConfirmations.isEmpty())
    viewModel.confirmBooking("b", ConfirmationAction.CONFIRM_HANDOVER)
    testDispatcher.scheduler.runCurrent()
    assertEquals(listOf("b"), repository.handoverConfirmations)

    repository.cancelFailure = null
    viewModel.cancelBooking("c")
    testDispatcher.scheduler.runCurrent()
    assertEquals(AppError.NETWORK, viewModel.uiState.value.observationError)

    repository.bookingUpdateFailure = null
    val gate = CompletableDeferred<Unit>()
    repository.pendingLoad = gate
    viewModel.observeRenterBookings()
    testDispatcher.scheduler.runCurrent()
    assertEquals(AppError.NETWORK, viewModel.uiState.value.observationError)
    viewModel.confirmBooking("b", ConfirmationAction.CONFIRM_HANDOVER)
    testDispatcher.scheduler.runCurrent()
    assertEquals(listOf("b"), repository.handoverConfirmations)
    gate.complete(Unit)
    testDispatcher.scheduler.runCurrent()
    assertEquals(null, viewModel.uiState.value.observationError)
    viewModel.confirmBooking("b", ConfirmationAction.CONFIRM_HANDOVER)
    testDispatcher.scheduler.runCurrent()
    assertEquals(listOf("b", "b"), repository.handoverConfirmations)
    viewModel.stopObservingBookings()
  }

  // ---- Damage reports (#32) ----

  /** An item handed over and brought back, waiting for the lender to close the return. */
  private val returned =
      booking.copy(
          id = "a",
          status = BookingStatus.CONFIRMED,
          handoverNotified = true,
          renterHandoverConfirmed = true,
          returnNotified = true,
          agreedCompensation = 120.0,
      )

  private fun observedByLender(vararg bookings: Booking): BookingViewModel {
    repository.listingBookings = bookings.toList()
    val viewModel = BookingViewModel(repository)
    viewModel.observeListingBookings("listing")
    testDispatcher.scheduler.runCurrent()
    return viewModel
  }

  @Test
  fun reportDamage_sendsTheNote_andShowsItIsSaving() = runTest {
    val viewModel = observedByLender(returned)

    viewModel.reportDamage("a", "Scratched case")
    testDispatcher.scheduler.runCurrent()

    assertEquals(listOf("a" to "Scratched case"), repository.damageReports)
    assertEquals(
        ConfirmationAction.REPORT_DAMAGE,
        viewModel.uiState.value.submittingConfirmations["a"],
    )
    viewModel.stopObservingBookings()
  }

  @Test
  fun reportDamage_isIgnored_forTheRenter_anEmptyNote_orABookingThatCantBeClaimed() = runTest {
    val asLender = observedByLender(returned.copy(agreedCompensation = null))
    asLender.reportDamage("a", "Scratched case")
    testDispatcher.scheduler.runCurrent()
    asLender.stopObservingBookings()

    val stillOut = observedByLender(returned.copy(returnNotified = false))
    stillOut.reportDamage("a", "Scratched case")
    stillOut.reportDamage("a", "Dent")
    testDispatcher.scheduler.runCurrent()
    stillOut.stopObservingBookings()

    val emptyNote = observedByLender(returned)
    emptyNote.reportDamage("a", "   ")
    testDispatcher.scheduler.runCurrent()
    emptyNote.stopObservingBookings()

    repository.renterBookings = listOf(returned)
    val asRenter = BookingViewModel(repository)
    asRenter.observeRenterBookings()
    testDispatcher.scheduler.runCurrent()
    asRenter.reportDamage("a", "Scratched case")
    testDispatcher.scheduler.runCurrent()
    asRenter.stopObservingBookings()

    assertTrue(repository.damageReports.isEmpty())
  }

  @Test
  fun reportDamage_thatFails_keepsTheNoteForTheRetry() = runTest {
    repository.immediateConfirmationFailure = AppException(AppError.NETWORK)
    val viewModel = observedByLender(returned)

    viewModel.reportDamage("a", "Scratched case")
    testDispatcher.scheduler.runCurrent()

    assertEquals(
        ConfirmationFailure(ConfirmationAction.REPORT_DAMAGE, AppError.NETWORK),
        viewModel.uiState.value.confirmationFailures["a"],
    )
    assertEquals("Scratched case", viewModel.uiState.value.damageNotes["a"])
    assertTrue(viewModel.uiState.value.submittingConfirmations.isEmpty())

    repository.immediateConfirmationFailure = null
    viewModel.reportDamage("a", "Scratched case")
    testDispatcher.scheduler.runCurrent()
    assertEquals(2, repository.damageReports.size)
    assertTrue(viewModel.uiState.value.confirmationFailures.isEmpty())
    viewModel.stopObservingBookings()
  }

  @Test
  fun aDamageReportRefusedBeforeARestart_comesBackWithItsNote() = runTest {
    // A fresh screen: nothing typed here, only what the journal kept (#32, review on #544).
    val viewModel = observedByLender(returned)
    repository.bookingUpdates.emit(
        ObservedBookings(
            listOf(returned),
            confirmationFailures =
                mapOf(
                    "a" to
                        RecoveredConfirmationFailure(
                            ConfirmationAction.REPORT_DAMAGE,
                            AppError.PERMISSION_DENIED,
                            note = "Scratched case",
                        )
                ),
        )
    )
    testDispatcher.scheduler.runCurrent()

    assertEquals(
        ConfirmationFailure(ConfirmationAction.REPORT_DAMAGE, AppError.PERMISSION_DENIED),
        viewModel.uiState.value.confirmationFailures["a"],
    )
    assertEquals("Scratched case", viewModel.uiState.value.damageNotes["a"])
    viewModel.stopObservingBookings()
  }

  @Test
  fun immediateConfirmationFailureCanBeRetried() = runTest {
    val handover = booking.copy(id = "a", status = BookingStatus.CONFIRMED, handoverNotified = true)
    repository.renterBookings = listOf(handover)
    repository.immediateConfirmationFailure = AppException(AppError.NETWORK)
    val viewModel = BookingViewModel(repository)
    viewModel.observeRenterBookings()
    testDispatcher.scheduler.runCurrent()

    viewModel.confirmBooking("a", ConfirmationAction.CONFIRM_HANDOVER)
    testDispatcher.scheduler.runCurrent()
    assertTrue(viewModel.uiState.value.submittingConfirmations.isEmpty())
    assertEquals(
        ConfirmationFailure(ConfirmationAction.CONFIRM_HANDOVER, AppError.NETWORK),
        viewModel.uiState.value.confirmationFailures["a"],
    )

    repository.immediateConfirmationFailure = null
    viewModel.confirmBooking("a", ConfirmationAction.CONFIRM_HANDOVER)
    testDispatcher.scheduler.runCurrent()
    assertEquals(listOf("a", "a"), repository.handoverConfirmations)
    assertTrue(viewModel.uiState.value.confirmationFailures.isEmpty())
    viewModel.stopObservingBookings()
  }

  @Test
  fun listingNamesAreCachedAndSnapshotsDoNotOverlapInFlightReads() = runTest {
    val first =
        ItemListing(
            category = ListingCategory.ITEM_TOOLS,
            price = 8.0,
            title = "Drill",
            description = "Cordless drill",
            refundValue = 100.0,
            listingId = "listing",
            ownerUid = "lender",
        )
    val second = first.copy(listingId = "second", title = "Saw")
    val gate = CompletableDeferred<Unit>()
    val listings = FakeListingRepository(listOf(first, second)).apply { this.gate = gate }
    val original = booking.copy(id = "a")
    repository.renterBookings = listOf(original)
    val viewModel = BookingViewModel(repository, listingRepository = listings)
    viewModel.observeRenterBookings()
    testDispatcher.scheduler.runCurrent()
    assertEquals(1, listings.getListingCalls)

    repository.bookingUpdates.emit(ObservedBookings(listOf(original), setOf("a")))
    testDispatcher.scheduler.runCurrent()
    val added = original.copy(id = "b", listingId = "second")
    repository.bookingUpdates.emit(ObservedBookings(listOf(original, added)))
    testDispatcher.scheduler.runCurrent()
    assertEquals(1, listings.getListingCalls)
    assertEquals(2, viewModel.uiState.value.bookings.size)

    gate.complete(Unit)
    testDispatcher.scheduler.runCurrent()
    assertEquals(2, listings.getListingCalls)
    assertEquals(
        mapOf("listing" to "Drill", "second" to "Saw"),
        viewModel.uiState.value.listingTitles,
    )
    repository.bookingUpdates.emit(ObservedBookings(listOf(original, added), setOf("a")))
    testDispatcher.scheduler.runCurrent()
    assertEquals(2, listings.getListingCalls)
    viewModel.stopObservingBookings()
  }

  @Test
  fun renterNamesAreCachedAndFailedNamesRetryOnReobservation() = runTest {
    val james = User(uid = "renter", email = "j@epfl.ch", username = "James")
    val other = User(uid = "other", email = "o@epfl.ch", username = "Olivia")
    val profiles = FakeProfileRepository(mapOf("renter" to james, "other" to other))
    val original = booking.copy(id = "a")
    repository.listingBookings = listOf(original)
    val viewModel = BookingViewModel(repository, profileRepository = profiles)
    viewModel.observeListingBookings("listing")
    testDispatcher.scheduler.runCurrent()
    assertEquals(mapOf("renter" to 1), profiles.lookups)

    repository.bookingUpdates.emit(ObservedBookings(listOf(original), setOf("a")))
    testDispatcher.scheduler.runCurrent()
    assertEquals(mapOf("renter" to 1), profiles.lookups)

    val added = original.copy(id = "b", renterUid = "other")
    profiles.failingUids += "other"
    repository.bookingUpdates.emit(ObservedBookings(listOf(original, added)))
    testDispatcher.scheduler.runCurrent()
    assertEquals(mapOf("renter" to 1, "other" to 1), profiles.lookups)
    repository.bookingUpdates.emit(ObservedBookings(listOf(original, added), setOf("b")))
    testDispatcher.scheduler.runCurrent()
    assertEquals(mapOf("renter" to 1, "other" to 1), profiles.lookups)

    profiles.failingUids.clear()
    repository.listingBookings = listOf(original, added)
    viewModel.observeListingBookings("listing")
    testDispatcher.scheduler.runCurrent()
    assertEquals(mapOf("renter" to 1, "other" to 2), profiles.lookups)
    assertEquals(
        mapOf("renter" to "James", "other" to "Olivia"),
        viewModel.uiState.value.renterNames,
    )
    viewModel.stopObservingBookings()
  }

  @Test
  fun confirmedRemoteUpdateClearsAnOutdatedFailure() = runTest {
    val original = booking.copy(id = "a", status = BookingStatus.CONFIRMED, handoverNotified = true)
    repository.renterBookings = listOf(original)
    val viewModel = BookingViewModel(repository)
    viewModel.observeRenterBookings()
    testDispatcher.scheduler.runCurrent()
    viewModel.confirmBooking("a", ConfirmationAction.CONFIRM_HANDOVER)
    testDispatcher.scheduler.runCurrent()
    repository.confirmationWriteFailure?.invoke(AppException(AppError.PERMISSION_DENIED))
    assertTrue("a" in viewModel.uiState.value.confirmationFailures)

    repository.bookingUpdates.emit(
        ObservedBookings(listOf(original.copy(renterHandoverConfirmed = true)))
    )
    testDispatcher.scheduler.runCurrent()
    assertTrue(viewModel.uiState.value.confirmationFailures.isEmpty())
    viewModel.stopObservingBookings()
  }

  @Test
  fun observeListingBookings_exposesResultsAndFailures() = runTest {
    val expected = listOf(booking.copy(id = "booking-id"))
    repository.listingBookings = expected
    val viewModel = BookingViewModel(repository)

    viewModel.observeListingBookings("listing")
    testDispatcher.scheduler.advanceUntilIdle()
    assertEquals(expected, viewModel.uiState.value.bookings)

    repository.loadFailure = AppException(AppError.PERMISSION_DENIED)
    viewModel.observeListingBookings("listing")
    testDispatcher.scheduler.advanceUntilIdle()
    assertEquals(AppError.PERMISSION_DENIED, viewModel.uiState.value.observationError)
    assertFalse(viewModel.uiState.value.isLoadingBookings)
  }

  @Test
  fun observeRenterBookings_sortsByEarliestDayAndNamesListings() = runTest {
    val drill =
        ItemListing(
            category = ListingCategory.ITEM_TOOLS,
            price = 8.0,
            title = "Bosch drill set",
            description = "Cordless drill.",
            refundValue = 120.0,
            maxRentalDays = 3,
            listingId = "listing",
            ownerUid = "lender",
        )
    val later = booking.copy(id = "later", days = setOf(LocalDate.of(2026, 12, 20)))
    val earlier =
        booking.copy(id = "earlier", listingId = "gone", days = setOf(LocalDate.of(2026, 12, 2)))
    repository.renterBookings = listOf(later, earlier)
    val viewModel =
        BookingViewModel(
            repository,
            listingRepository = FakeListingRepository(listOf(drill)),
            // Before both bookings, so both are still going, soonest first.
            today = { LocalDate.of(2026, 11, 30) },
        )

    viewModel.observeRenterBookings()
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(listOf("earlier", "later"), viewModel.uiState.value.bookings.map { it.id })
    assertEquals(mapOf("listing" to "Bosch drill set"), viewModel.uiState.value.listingTitles)
  }

  /** The day the order tests below are run on. */
  private val today = LocalDate.of(2026, 12, 10)

  /** A booking of [status] on the days from [first] to [last] of December 2026. */
  private fun december(
      id: String,
      first: Int,
      last: Int = first,
      status: BookingStatus = BookingStatus.REQUESTED,
  ) =
      booking.copy(
          id = id,
          status = status,
          days = (first..last).mapTo(mutableSetOf()) { LocalDate.of(2026, 12, it) },
      )

  private fun renterOrderOf(vararg bookings: Booking): List<String> {
    repository.renterBookings = bookings.toList()
    val viewModel = BookingViewModel(repository, today = { today })
    viewModel.observeRenterBookings()
    testDispatcher.scheduler.advanceUntilIdle()
    return viewModel.uiState.value.bookings.map { it.id }
  }

  @Test
  fun myBookings_listUpcomingFirstSoonestFirst_thenThePastMostRecentFirst() = runTest {
    val order =
        renterOrderOf(
            december("past confirmed", 1, 3, BookingStatus.CONFIRMED),
            december("cancelled", 20, status = BookingStatus.CANCELLED),
            december("later request", 18),
            december("declined", 15, status = BookingStatus.DECLINED),
            december("past request", 5),
            december("next confirmed", 12, status = BookingStatus.CONFIRMED),
        )

    assertEquals(
        listOf(
            "next confirmed",
            "later request",
            // Cancelled and declined bookings are past even when their days are to come.
            "cancelled",
            "declined",
            "past request",
            "past confirmed",
        ),
        order,
    )
  }

  @Test
  fun myBookings_aBookingRunningThroughToday_isUpcoming_andOneEndingYesterdayIsPast() = runTest {
    val order =
        renterOrderOf(
            december("ended yesterday", 7, 9, BookingStatus.CONFIRMED),
            december("tomorrow", 11),
            december("through today", 9, 11, BookingStatus.CONFIRMED),
            december("ends today", 8, 10, BookingStatus.CONFIRMED),
        )

    assertEquals(listOf("ends today", "through today", "tomorrow", "ended yesterday"), order)
  }

  @Test
  fun myBookings_upcoming_areOrderedByTheirNextDay_notTheirFirstPastOne() = runTest {
    val order =
        renterOrderOf(
            // Its first day is past, but its next one comes after the 11th.
            booking.copy(
                id = "1st and 20th",
                status = BookingStatus.CONFIRMED,
                days = setOf(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 20)),
            ),
            december("11th", 11),
        )

    assertEquals(listOf("11th", "1st and 20th"), order)
  }

  @Test
  fun myBookings_onTheSameDays_areOrderedByIdInBothGroups() = runTest {
    val order =
        renterOrderOf(
            december("b", 12),
            december("d", 3, status = BookingStatus.CANCELLED),
            december("a", 12),
            december("c", 3, status = BookingStatus.CANCELLED),
        )

    assertEquals(listOf("a", "b", "c", "d"), order)
  }

  @Test
  fun myBookings_areOrderedAgainstTheDayOfEachUpdate() = runTest {
    var day = today
    val tomorrow = december("tomorrow", 11)
    val nextWeek = december("next week", 17)
    repository.renterBookings = listOf(tomorrow, nextWeek)
    val viewModel = BookingViewModel(repository, today = { day })
    viewModel.observeRenterBookings()
    testDispatcher.scheduler.advanceUntilIdle()
    assertEquals(listOf("tomorrow", "next week"), viewModel.uiState.value.bookings.map { it.id })

    day = LocalDate.of(2026, 12, 12)
    repository.bookingUpdates.emit(ObservedBookings(listOf(tomorrow, nextWeek)))
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(listOf("next week", "tomorrow"), viewModel.uiState.value.bookings.map { it.id })
  }

  @Test
  fun aLendersListingBookings_stayEarliestFirst() = runTest {
    repository.listingBookings =
        listOf(
            december("next", 12, status = BookingStatus.CONFIRMED),
            december("past", 1, 3, BookingStatus.CONFIRMED),
        )
    val viewModel = BookingViewModel(repository, today = { today })

    viewModel.observeListingBookings("listing")
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(listOf("past", "next"), viewModel.uiState.value.bookings.map { it.id })
  }

  @Test
  fun aRequestPutBackAfterARefusedWithdrawal_goesBackAmongTheUpcoming() = runTest {
    repository.renterBookings =
        listOf(
            december("next", 12, status = BookingStatus.CONFIRMED),
            december("request", 15),
            december("past", 1, 3, BookingStatus.CONFIRMED),
        )
    val viewModel = BookingViewModel(repository, today = { today })
    viewModel.observeRenterBookings()
    testDispatcher.scheduler.advanceUntilIdle()

    viewModel.withdrawBooking("request")
    testDispatcher.scheduler.advanceUntilIdle()
    assertEquals(listOf("next", "past"), viewModel.uiState.value.bookings.map { it.id })
    repository.withdrawWriteFailure!!(AppException(AppError.PERMISSION_DENIED))

    assertEquals(listOf("next", "request", "past"), viewModel.uiState.value.bookings.map { it.id })
  }

  @Test
  fun observeListingBookings_namesRentersAndSkipsUnreadableProfiles() = runTest {
    val james = User(uid = "renter", email = "j@epfl.ch", username = "James Richard")
    val profiles = FakeProfileRepository(mapOf("renter" to james)).apply { failingUids += "other" }
    repository.listingBookings =
        listOf(booking.copy(id = "a"), booking.copy(id = "b", renterUid = "other"))
    val viewModel = BookingViewModel(repository, profileRepository = profiles)

    viewModel.observeListingBookings("listing")
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(mapOf("renter" to "James Richard"), viewModel.uiState.value.renterNames)
    assertEquals(2, viewModel.uiState.value.bookings.size)
    assertEquals(null, viewModel.uiState.value.error)
  }

  @Test
  fun cancelBooking_remembersTheRefusedBookingForRetryUntilTheNextAction() = runTest {
    repository.renterBookings = listOf(confirmed.copy(id = "a"))
    val viewModel = BookingViewModel(repository)
    viewModel.observeRenterBookings()
    testDispatcher.scheduler.advanceUntilIdle()

    repository.cancelFailure = AppException(AppError.PERMISSION_DENIED)
    viewModel.cancelBooking("a")
    testDispatcher.scheduler.advanceUntilIdle()
    assertEquals("a", viewModel.uiState.value.failedCancelId)

    repository.cancelFailure = null
    viewModel.cancelBooking("a")
    testDispatcher.scheduler.advanceUntilIdle()
    assertEquals(null, viewModel.uiState.value.failedCancelId)
    assertEquals(BookingStatus.CANCELLED, viewModel.uiState.value.bookings.single().status)
  }

  @Test
  fun snapshotClearsCancellationFailureOnlyWhenTheFailedBookingCanNoLongerBeCancelled() = runTest {
    val original = booking.copy(id = "a", status = BookingStatus.CONFIRMED)
    val other = booking.copy(id = "b", status = BookingStatus.CONFIRMED)
    for (updated in
        listOf(
            original.copy(handoverNotified = true),
            original.copy(status = BookingStatus.CANCELLED),
            // The lender declined the request first, which the rules then refuse to cancel.
            original.copy(status = BookingStatus.DECLINED),
        )) {
      repository.renterBookings = listOf(original, other)
      repository.cancelFailure = AppException(AppError.PERMISSION_DENIED)
      val viewModel = BookingViewModel(repository)
      viewModel.observeRenterBookings()
      testDispatcher.scheduler.runCurrent()
      viewModel.cancelBooking("a")
      testDispatcher.scheduler.runCurrent()

      repository.bookingUpdates.emit(
          ObservedBookings(listOf(original, other.copy(status = BookingStatus.CANCELLED)))
      )
      testDispatcher.scheduler.runCurrent()
      assertEquals("a", viewModel.uiState.value.failedCancelId)
      assertEquals(AppError.PERMISSION_DENIED, viewModel.uiState.value.error)

      repository.bookingUpdates.emit(ObservedBookings(listOf(updated, other)))
      testDispatcher.scheduler.runCurrent()
      assertEquals(null, viewModel.uiState.value.failedCancelId)
      assertEquals(null, viewModel.uiState.value.error)
      assertEquals(updated, viewModel.uiState.value.bookings.first { it.id == "a" })
      viewModel.stopObservingBookings()
    }
  }

  @Test
  fun observeRenterBookings_exposesFailures() = runTest {
    repository.loadFailure = AppException(AppError.NETWORK)
    val viewModel = BookingViewModel(repository)

    viewModel.observeRenterBookings()
    testDispatcher.scheduler.advanceUntilIdle()

    assertFalse(viewModel.uiState.value.isLoadingBookings)
    assertEquals(AppError.NETWORK, viewModel.uiState.value.observationError)
  }

  @Test
  fun withdrawBooking_removesTheRequestAtOnce_andPutsItBackWhenRefusedLater() = runTest {
    val first = booking.copy(id = "first", days = setOf(LocalDate.of(2026, 12, 1)))
    val request = booking.copy(id = "request", days = setOf(LocalDate.of(2026, 12, 5)))
    repository.renterBookings = listOf(first, request)
    // Before both requests, so both are still going, soonest first.
    val viewModel = BookingViewModel(repository, today = { LocalDate.of(2026, 11, 30) })
    viewModel.observeRenterBookings()
    testDispatcher.scheduler.advanceUntilIdle()

    viewModel.withdrawBooking("request")
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(listOf("request"), repository.withdrawnIds)
    assertEquals(listOf(first), viewModel.uiState.value.bookings)

    repository.withdrawWriteFailure!!(AppException(AppError.PERMISSION_DENIED))

    assertEquals(listOf(first, request), viewModel.uiState.value.bookings)
    assertEquals(AppError.PERMISSION_DENIED, viewModel.uiState.value.error)
  }

  @Test
  fun withdrawBooking_ignoresABookingThatIsNotWaiting() = runTest {
    repository.renterBookings =
        listOf(booking.copy(id = "confirmed", status = BookingStatus.CONFIRMED))
    val viewModel = BookingViewModel(repository)
    viewModel.observeRenterBookings()
    testDispatcher.scheduler.advanceUntilIdle()

    viewModel.withdrawBooking("confirmed")
    viewModel.withdrawBooking("unknown")
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(emptyList<String>(), repository.withdrawnIds)
    assertEquals(1, viewModel.uiState.value.bookings.size)
  }

  @Test
  fun withdrawBooking_thatCannotBeQueued_putsTheRequestBack_andSaysWhy() = runTest {
    val request = booking.copy(id = "request")
    repository.renterBookings = listOf(request)
    repository.withdrawFailure = AppException(AppError.NETWORK)
    val viewModel = BookingViewModel(repository)
    viewModel.observeRenterBookings()
    testDispatcher.scheduler.advanceUntilIdle()

    viewModel.withdrawBooking("request")
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(listOf(request), viewModel.uiState.value.bookings)
    assertEquals(AppError.NETWORK, viewModel.uiState.value.error)
  }

  // The rules refuse to delete a request the lender answered meanwhile. The live list then shows
  // their answer: it is no error to retry, and the request must not come back as waiting.
  @Test
  fun aWithdrawalRefusedBecauseTheLenderAnswered_keepsTheAnswer_withNoError() = runTest {
    val request = booking.copy(id = "request")
    repository.renterBookings = listOf(request)
    val viewModel = BookingViewModel(repository)
    viewModel.observeRenterBookings()
    testDispatcher.scheduler.advanceUntilIdle()
    viewModel.withdrawBooking("request")
    testDispatcher.scheduler.advanceUntilIdle()

    val declined = request.copy(status = BookingStatus.DECLINED)
    repository.bookingUpdates.emit(ObservedBookings(listOf(declined)))
    testDispatcher.scheduler.advanceUntilIdle()
    repository.withdrawWriteFailure!!(AppException(AppError.PERMISSION_DENIED))

    assertEquals(listOf(declined), viewModel.uiState.value.bookings)
    assertNull(viewModel.uiState.value.error)
  }

  @Test
  fun cancelBooking_ignoresARequest_whichIsWithdrawnInstead() = runTest {
    repository.renterBookings = listOf(booking.copy(id = "request"))
    val viewModel = BookingViewModel(repository)
    viewModel.observeRenterBookings()
    testDispatcher.scheduler.advanceUntilIdle()

    viewModel.cancelBooking("request")
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(0, repository.cancellationCount)
    assertEquals(BookingStatus.REQUESTED, viewModel.uiState.value.bookings.single().status)
  }

  @Test
  fun cancelBooking_ignoresADeclinedRequest() = runTest {
    repository.renterBookings =
        listOf(booking.copy(id = "declined", status = BookingStatus.DECLINED))
    val viewModel = BookingViewModel(repository)
    viewModel.observeRenterBookings()
    testDispatcher.scheduler.advanceUntilIdle()

    viewModel.cancelBooking("declined")
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(0, repository.cancellationCount)
    assertEquals(BookingStatus.DECLINED, viewModel.uiState.value.bookings.single().status)
  }

  @Test
  fun cancelBooking_givesTheBookingAsShown_soAConfirmedOneGivesItsDaysBack() = runTest {
    // The repository gives a confirmed booking's days back to the listing (#399): it needs the
    // status the booking had when it was cancelled.
    val confirmed = booking.copy(id = "confirmed", status = BookingStatus.CONFIRMED)
    repository.renterBookings = listOf(confirmed)
    val viewModel = BookingViewModel(repository)
    viewModel.observeRenterBookings()
    testDispatcher.scheduler.advanceUntilIdle()

    viewModel.cancelBooking("confirmed")
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(listOf(confirmed), repository.cancelledBookings)
  }

  @Test
  fun cancelBooking_showsCancelledOnceQueuedAndPreventsDuplicates() = runTest {
    repository.renterBookings = listOf(confirmed.copy(id = "booking-id"))
    repository.pendingCancel = CompletableDeferred()
    val viewModel = BookingViewModel(repository)
    viewModel.observeRenterBookings()
    testDispatcher.scheduler.advanceUntilIdle()

    viewModel.cancelBooking("booking-id")
    testDispatcher.scheduler.runCurrent()
    viewModel.cancelBooking("booking-id")

    assertEquals(1, repository.cancellationCount)
    assertTrue("booking-id" in viewModel.uiState.value.cancellingBookingIds)

    repository.pendingCancel?.complete(Unit)
    testDispatcher.scheduler.advanceUntilIdle()

    assertTrue(viewModel.uiState.value.cancellingBookingIds.isEmpty())
    assertEquals(BookingStatus.CANCELLED, viewModel.uiState.value.bookings.single().status)
  }

  @Test
  fun cancelBooking_restoresStatusAndExposesErrorWhenWriteIsRejectedLater() = runTest {
    repository.renterBookings = listOf(confirmed.copy(id = "booking-id"))
    val viewModel = BookingViewModel(repository)
    viewModel.observeRenterBookings()
    testDispatcher.scheduler.advanceUntilIdle()
    viewModel.cancelBooking("booking-id")
    testDispatcher.scheduler.advanceUntilIdle()
    assertEquals(BookingStatus.CANCELLED, viewModel.uiState.value.bookings.single().status)

    repository.cancelWriteFailure?.invoke(AppException(AppError.PERMISSION_DENIED))

    assertEquals(BookingStatus.CONFIRMED, viewModel.uiState.value.bookings.single().status)
    assertEquals(AppError.PERMISSION_DENIED, viewModel.uiState.value.error)
    assertTrue(viewModel.uiState.value.cancellingBookingIds.isEmpty())

    viewModel.cancelBooking("booking-id")
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(2, repository.cancellationCount)
  }

  @Test
  fun cancelBooking_keepsStatusWhenWriteFailsBeforeReturning() = runTest {
    repository.renterBookings = listOf(confirmed.copy(id = "booking-id"))
    repository.immediateCancelWriteFailure = AppException(AppError.NETWORK)
    val viewModel = BookingViewModel(repository)
    viewModel.observeRenterBookings()
    testDispatcher.scheduler.advanceUntilIdle()

    viewModel.cancelBooking("booking-id")
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(BookingStatus.CONFIRMED, viewModel.uiState.value.bookings.single().status)
    assertEquals(AppError.NETWORK, viewModel.uiState.value.error)
    assertTrue(viewModel.uiState.value.cancellingBookingIds.isEmpty())
  }

  @Test
  fun cancelBooking_exposesLateWriteFailureAfterViewModelIsCleared() = runTest {
    val viewModel = BookingViewModel(repository)
    val viewModelStore = ViewModelStore()
    viewModelStore.put("booking", viewModel)
    // Only a listed booking can be cancelled: the repository needs the booking itself (#399).
    repository.renterBookings = listOf(confirmed.copy(id = "booking-id"))
    viewModel.observeRenterBookings()
    testDispatcher.scheduler.advanceUntilIdle()

    viewModel.cancelBooking("booking-id")
    testDispatcher.scheduler.advanceUntilIdle()

    viewModelStore.clear()
    repository.cancelWriteFailure?.invoke(AppException(AppError.NETWORK))

    assertTrue(viewModel.uiState.value.cancellingBookingIds.isEmpty())
    assertEquals(AppError.NETWORK, viewModel.uiState.value.error)
  }

  @Test
  fun cancelBooking_ignoresABookingNotListed() = runTest {
    val viewModel = BookingViewModel(repository)

    viewModel.cancelBooking("unknown")
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(0, repository.cancellationCount)
    assertTrue(viewModel.uiState.value.cancellingBookingIds.isEmpty())
  }

  @Test
  fun cancelBooking_ignoresAlreadyCancelledBooking() = runTest {
    repository.renterBookings =
        listOf(booking.copy(id = "booking-id", status = BookingStatus.CANCELLED))
    val viewModel = BookingViewModel(repository)
    viewModel.observeRenterBookings()
    testDispatcher.scheduler.advanceUntilIdle()

    viewModel.cancelBooking("booking-id")
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(0, repository.cancellationCount)
    assertTrue(viewModel.uiState.value.cancellingBookingIds.isEmpty())
  }

  @Test
  fun cancelBooking_onlyCancelsTheMatchingBooking() = runTest {
    val other = booking.copy(id = "other-id", status = BookingStatus.CONFIRMED)
    repository.renterBookings = listOf(confirmed.copy(id = "booking-id"), other)
    val viewModel = BookingViewModel(repository)
    viewModel.observeRenterBookings()
    testDispatcher.scheduler.advanceUntilIdle()

    viewModel.cancelBooking("booking-id")
    testDispatcher.scheduler.advanceUntilIdle()

    val bookings = viewModel.uiState.value.bookings
    assertEquals(BookingStatus.CANCELLED, bookings.first { it.id == "booking-id" }.status)
    assertEquals(other, bookings.first { it.id == "other-id" })
  }

  @Test
  fun cancelBooking_exposesRepositoryFailureAndAllowsRetry() = runTest {
    repository.cancelFailure = AppException(AppError.PERMISSION_DENIED)
    val viewModel = BookingViewModel(repository)
    // Only a listed booking can be cancelled: the repository needs the booking itself (#399).
    repository.renterBookings = listOf(confirmed.copy(id = "booking-id"))
    viewModel.observeRenterBookings()
    testDispatcher.scheduler.advanceUntilIdle()

    viewModel.cancelBooking("booking-id")
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(AppError.PERMISSION_DENIED, viewModel.uiState.value.error)
    assertTrue(viewModel.uiState.value.cancellingBookingIds.isEmpty())

    repository.cancelFailure = null
    viewModel.cancelBooking("booking-id")
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(2, repository.cancellationCount)
    assertEquals(null, viewModel.uiState.value.error)
  }

  @Test
  fun cancelBooking_cancellationIsNotExposedAsAnAppError() = runTest {
    repository.cancelFailure = CancellationException("screen closed")
    val viewModel = BookingViewModel(repository)
    // Only a listed booking can be cancelled: the repository needs the booking itself (#399).
    repository.renterBookings = listOf(booking.copy(id = "booking-id"))
    viewModel.observeRenterBookings()
    testDispatcher.scheduler.advanceUntilIdle()

    viewModel.cancelBooking("booking-id")
    testDispatcher.scheduler.advanceUntilIdle()

    assertTrue(viewModel.uiState.value.cancellingBookingIds.isEmpty())
    assertEquals(null, viewModel.uiState.value.error)
  }

  // The bookings the renter has reviewed (#442).

  /** A ViewModel of the renter's bookings, [completed] listed, that reads [reviews]. */
  private fun reviewingViewModel(reviews: FakeReviewRepository): BookingViewModel {
    repository.renterBookings = listOf(completed)
    return BookingViewModel(repository, reviewRepository = reviews)
  }

  private val completed =
      booking.copy(
          id = "a",
          status = BookingStatus.CONFIRMED,
          handoverNotified = true,
          renterHandoverConfirmed = true,
          returnNotified = true,
          lenderReturnConfirmed = true,
      )

  @Test
  fun observeRenterBookings_beforeTheReviewedBookingIdsArrive_doesNotKnowThem() = runTest {
    val viewModel = reviewingViewModel(FakeReviewRepository())

    viewModel.observeRenterBookings()

    assertNull(viewModel.uiState.value.reviewedBookingIds)
    testDispatcher.scheduler.runCurrent()
    assertEquals(emptySet<String>(), viewModel.uiState.value.reviewedBookingIds)
    viewModel.stopObservingBookings()
  }

  @Test
  fun observeRenterBookings_followsTheReviewedBookingIds_includingALateRejection() = runTest {
    val reviews = FakeReviewRepository()
    val viewModel = reviewingViewModel(reviews)
    viewModel.observeRenterBookings()
    testDispatcher.scheduler.runCurrent()
    assertEquals(emptySet<String>(), viewModel.uiState.value.reviewedBookingIds)

    reviews.reviewedBookingIds.value = setOf("a")
    testDispatcher.scheduler.runCurrent()
    assertEquals(setOf("a"), viewModel.uiState.value.reviewedBookingIds)

    // The server refused the queued review: Firestore drops it from the snapshot.
    reviews.reviewedBookingIds.value = emptySet()
    testDispatcher.scheduler.runCurrent()
    assertEquals(emptySet<String>(), viewModel.uiState.value.reviewedBookingIds)
    viewModel.stopObservingBookings()
  }

  @Test
  fun observeRenterBookings_withoutAReviewRepository_neverKnowsTheReviewedBookings() = runTest {
    repository.renterBookings = listOf(completed)
    val viewModel = BookingViewModel(repository)

    viewModel.observeRenterBookings()
    testDispatcher.scheduler.runCurrent()

    assertEquals(listOf(completed), viewModel.uiState.value.bookings)
    assertNull(viewModel.uiState.value.reviewedBookingIds)
    viewModel.stopObservingBookings()
  }

  @Test
  fun observeRenterBookings_whenReviewedIdsFail_showsNoErrorAndKeepsUpdatingBookings() = runTest {
    val reviews =
        FakeReviewRepository().apply { observeFailure = AppException(AppError.UNAUTHENTICATED) }
    val viewModel = reviewingViewModel(reviews)
    viewModel.observeRenterBookings()
    testDispatcher.scheduler.runCurrent()

    assertEquals(listOf(completed), viewModel.uiState.value.bookings)
    // Never read, so still unknown: the list offers no "Rate lender".
    assertNull(viewModel.uiState.value.reviewedBookingIds)
    assertNull(viewModel.uiState.value.error)
    assertNull(viewModel.uiState.value.observationError)

    val other = booking.copy(id = "b")
    repository.bookingUpdates.emit(ObservedBookings(listOf(completed, other)))
    testDispatcher.scheduler.runCurrent()
    assertEquals(listOf("a", "b"), viewModel.uiState.value.bookings.map { it.id })
    viewModel.stopObservingBookings()
  }

  @Test
  fun observeRenterBookings_whenReviewedIdsFailOnRetry_keepsTheLastKnownSet() = runTest {
    val reviews = FakeReviewRepository().apply { reviewedBookingIds.value = setOf("a") }
    val viewModel = reviewingViewModel(reviews)
    viewModel.observeRenterBookings()
    testDispatcher.scheduler.runCurrent()
    assertEquals(setOf("a"), viewModel.uiState.value.reviewedBookingIds)

    reviews.observeFailure = AppException(AppError.PERMISSION_DENIED)
    viewModel.observeRenterBookings()
    testDispatcher.scheduler.runCurrent()

    assertEquals(setOf("a"), viewModel.uiState.value.reviewedBookingIds)
    assertNull(viewModel.uiState.value.observationError)
    viewModel.stopObservingBookings()
  }

  @Test
  fun stopObservingBookings_stopsFollowingTheReviewedBookingIds() = runTest {
    val reviews = FakeReviewRepository()
    val viewModel = reviewingViewModel(reviews)
    viewModel.observeRenterBookings()
    testDispatcher.scheduler.runCurrent()

    viewModel.stopObservingBookings()
    reviews.reviewedBookingIds.value = setOf("a")
    testDispatcher.scheduler.runCurrent()

    assertEquals(emptySet<String>(), viewModel.uiState.value.reviewedBookingIds)
  }

  @Test
  fun observeRenterBookings_again_followsTheReviewedBookingIdsAgain() = runTest {
    val reviews = FakeReviewRepository()
    val viewModel = reviewingViewModel(reviews)
    viewModel.observeRenterBookings()
    testDispatcher.scheduler.runCurrent()
    viewModel.stopObservingBookings()
    reviews.reviewedBookingIds.value = setOf("a")

    viewModel.observeRenterBookings()
    testDispatcher.scheduler.runCurrent()
    assertEquals(setOf("a"), viewModel.uiState.value.reviewedBookingIds)

    reviews.reviewedBookingIds.value = setOf("a", "b")
    testDispatcher.scheduler.runCurrent()
    assertEquals(setOf("a", "b"), viewModel.uiState.value.reviewedBookingIds)
    viewModel.stopObservingBookings()
  }

  @Test
  fun observeListingBookings_readsTheReviewedBookingIds() = runTest {
    val reviews = FakeReviewRepository().apply { reviewedBookingIds.value = setOf("a") }
    repository.listingBookings = listOf(completed)
    val viewModel = BookingViewModel(repository, reviewRepository = reviews)

    viewModel.observeListingBookings("listing")
    testDispatcher.scheduler.runCurrent()

    assertEquals(listOf(completed), viewModel.uiState.value.bookings)
    assertEquals(setOf("a"), viewModel.uiState.value.reviewedBookingIds)
    viewModel.stopObservingBookings()
  }

  // The bookings the lender has reviewed (#548).

  /** A ViewModel of the lender's listing, [completed] listed, that reads [reviews]. */
  private fun lenderReviewingViewModel(reviews: FakeReviewRepository): BookingViewModel {
    repository.listingBookings = listOf(completed)
    return BookingViewModel(repository, reviewRepository = reviews)
  }

  @Test
  fun observeListingBookings_followsTheReviewedBookingIds_includingALateRejection() = runTest {
    val reviews = FakeReviewRepository()
    val viewModel = lenderReviewingViewModel(reviews)
    viewModel.observeListingBookings("listing")
    testDispatcher.scheduler.runCurrent()
    assertEquals(emptySet<String>(), viewModel.uiState.value.reviewedBookingIds)

    // The lender sent the review of the renter, queued offline or not.
    reviews.reviewedBookingIds.value = setOf("a")
    testDispatcher.scheduler.runCurrent()
    assertEquals(setOf("a"), viewModel.uiState.value.reviewedBookingIds)

    // The server refused it: Firestore drops it from the snapshot.
    reviews.reviewedBookingIds.value = emptySet()
    testDispatcher.scheduler.runCurrent()
    assertEquals(emptySet<String>(), viewModel.uiState.value.reviewedBookingIds)
    viewModel.stopObservingBookings()
  }

  @Test
  fun observeListingBookings_withoutAReviewRepository_neverKnowsTheReviewedBookings() = runTest {
    repository.listingBookings = listOf(completed)
    val viewModel = BookingViewModel(repository)

    viewModel.observeListingBookings("listing")
    testDispatcher.scheduler.runCurrent()

    assertEquals(listOf(completed), viewModel.uiState.value.bookings)
    assertNull(viewModel.uiState.value.reviewedBookingIds)
    viewModel.stopObservingBookings()
  }

  @Test
  fun observeListingBookings_whenReviewedIdsFail_showsNoErrorAndKeepsUpdatingBookings() = runTest {
    val reviews =
        FakeReviewRepository().apply { observeFailure = AppException(AppError.UNAUTHENTICATED) }
    val viewModel = lenderReviewingViewModel(reviews)
    viewModel.observeListingBookings("listing")
    testDispatcher.scheduler.runCurrent()

    assertEquals(listOf(completed), viewModel.uiState.value.bookings)
    assertNull(viewModel.uiState.value.reviewedBookingIds)
    assertNull(viewModel.uiState.value.error)
    assertNull(viewModel.uiState.value.observationError)

    val other = booking.copy(id = "b")
    repository.bookingUpdates.emit(ObservedBookings(listOf(completed, other)))
    testDispatcher.scheduler.runCurrent()
    assertEquals(listOf("a", "b"), viewModel.uiState.value.bookings.map { it.id })
    viewModel.stopObservingBookings()
  }

  @Test
  fun observeListingBookings_whenReviewedIdsFailOnRetry_keepsTheLastKnownSet() = runTest {
    val reviews = FakeReviewRepository().apply { reviewedBookingIds.value = setOf("a") }
    val viewModel = lenderReviewingViewModel(reviews)
    viewModel.observeListingBookings("listing")
    testDispatcher.scheduler.runCurrent()
    assertEquals(setOf("a"), viewModel.uiState.value.reviewedBookingIds)

    reviews.observeFailure = AppException(AppError.PERMISSION_DENIED)
    viewModel.observeListingBookings("listing")
    testDispatcher.scheduler.runCurrent()

    assertEquals(setOf("a"), viewModel.uiState.value.reviewedBookingIds)
    assertEquals(listOf(completed), viewModel.uiState.value.bookings)
    assertNull(viewModel.uiState.value.observationError)
    viewModel.stopObservingBookings()
  }

  @Test
  fun stopObservingListingBookings_stopsFollowingTheReviewedBookingIds() = runTest {
    val reviews = FakeReviewRepository()
    val viewModel = lenderReviewingViewModel(reviews)
    viewModel.observeListingBookings("listing")
    testDispatcher.scheduler.runCurrent()

    viewModel.stopObservingBookings()
    reviews.reviewedBookingIds.value = setOf("a")
    testDispatcher.scheduler.runCurrent()

    assertEquals(emptySet<String>(), viewModel.uiState.value.reviewedBookingIds)
  }

  @Test
  fun observeListingBookings_retryAfterALoadFailure_followsTheReviewedBookingIdsAgain() = runTest {
    val reviews = FakeReviewRepository().apply { reviewedBookingIds.value = setOf("a") }
    val viewModel = lenderReviewingViewModel(reviews)
    repository.loadFailure = AppException(AppError.NETWORK)
    viewModel.observeListingBookings("listing")
    testDispatcher.scheduler.runCurrent()
    assertEquals(AppError.NETWORK, viewModel.uiState.value.observationError)

    // Retry.
    repository.loadFailure = null
    viewModel.observeListingBookings("listing")
    testDispatcher.scheduler.runCurrent()
    assertEquals(listOf(completed), viewModel.uiState.value.bookings)
    assertEquals(setOf("a"), viewModel.uiState.value.reviewedBookingIds)

    reviews.reviewedBookingIds.value = setOf("a", "b")
    testDispatcher.scheduler.runCurrent()
    assertEquals(setOf("a", "b"), viewModel.uiState.value.reviewedBookingIds)
    viewModel.stopObservingBookings()
  }
}
