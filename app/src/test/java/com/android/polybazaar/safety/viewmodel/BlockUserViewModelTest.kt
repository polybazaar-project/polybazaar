// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.safety.viewmodel

import com.android.polybazaar.booking.model.Booking
import com.android.polybazaar.booking.model.BookingStatus
import com.android.polybazaar.booking.model.FakeBookingRepository
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.safety.model.FakeSafetyRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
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
class BlockUserViewModelTest {
  private val testDispatcher = StandardTestDispatcher()
  private val safety = FakeSafetyRepository()
  private val bookings = FakeBookingRepository()
  private val today = LocalDate.of(2026, 12, 7)

  @Before
  fun setUp() {
    Dispatchers.setMain(testDispatcher)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  private fun viewModel() = BlockUserViewModel(BOB, safety, bookings, today = { today })

  // Whether Bob is blocked

  @Test
  fun isBlockedIsUnknownUntilTheBlocksLoad() = runTest {
    val viewModel = viewModel()

    assertNull(viewModel.uiState.value.isBlocked)
    advanceUntilIdle()
    assertEquals(false, viewModel.uiState.value.isBlocked)
  }

  @Test
  fun isBlockedFollowsTheBlocks() = runTest {
    val viewModel = viewModel()
    advanceUntilIdle()

    safety.blocked.value = setOf("eve", BOB)
    advanceUntilIdle()
    assertEquals(true, viewModel.uiState.value.isBlocked)

    safety.blocked.value = setOf("eve")
    advanceUntilIdle()
    assertEquals(false, viewModel.uiState.value.isBlocked)
  }

  @Test
  fun aFailedLoadLeavesIsBlockedUnknownWithoutAnErrorDialog() = runTest {
    safety.observeFailure = permissionDenied()
    val viewModel = viewModel()
    advanceUntilIdle()

    assertNull(viewModel.uiState.value.isBlocked)
    assertTrue(viewModel.uiState.value.loadFailed)
    assertNull(viewModel.uiState.value.error)
  }

  @Test
  fun retryLoadFindsOutAfterAFailedLoad() = runTest {
    safety.observeFailure = permissionDenied()
    val viewModel = viewModel()
    advanceUntilIdle()

    safety.observeFailure = null
    safety.blocked.value = setOf(BOB)
    viewModel.retryLoad()
    advanceUntilIdle()

    assertEquals(true, viewModel.uiState.value.isBlocked)
    assertFalse(viewModel.uiState.value.loadFailed)
  }

  // The confirmation

  @Test
  fun requestBlockAsksToConfirmWithoutBlocking() = runTest {
    val viewModel = loaded()

    viewModel.requestBlock()
    advanceUntilIdle()

    assertEquals(
        BlockConfirmation(hasConfirmedBooking = false),
        viewModel.uiState.value.confirmingBlock,
    )
    assertTrue(safety.blocked.value.isEmpty())
  }

  @Test
  fun theConfirmationWarnsAboutAConfirmedBookingUnderWayEitherWay() = runTest {
    bookings.lenderBookings =
        listOf(booking("mine", renter = BOB, status = BookingStatus.CONFIRMED))
    assertWarns(true)

    bookings.lenderBookings = emptyList()
    bookings.renterBookings =
        listOf(booking("theirs", renter = ME, lender = BOB, status = BookingStatus.CONFIRMED))
    assertWarns(true)
  }

  @Test
  fun theConfirmationDoesNotWarnAboutFinishedOrOtherUsersBookings() = runTest {
    bookings.lenderBookings =
        listOf(
            booking("returned", renter = BOB, status = BookingStatus.CONFIRMED, returned = true),
            booking("eve", renter = "eve", status = BookingStatus.CONFIRMED),
            booking("waiting", renter = BOB),
            booking("cancelled", renter = BOB, status = BookingStatus.CANCELLED),
        )
    assertWarns(false)
  }

  @Test
  fun theConfirmationOpensWithoutTheWarningWhenBookingsCantBeRead() = runTest {
    bookings.lenderLoadFailure = permissionDenied()
    assertWarns(false)
  }

  @Test
  fun dismissBlockClosesTheConfirmationWithoutBlocking() = runTest {
    val viewModel = loaded()
    viewModel.requestBlock()
    advanceUntilIdle()

    viewModel.dismissBlock()

    assertNull(viewModel.uiState.value.confirmingBlock)
    assertTrue(safety.blocked.value.isEmpty())
  }

  @Test
  fun requestBlockDoesNothingForABlockedUser() = runTest {
    safety.blocked.value = setOf(BOB)
    val viewModel = loaded()

    viewModel.requestBlock()
    advanceUntilIdle()

    assertNull(viewModel.uiState.value.confirmingBlock)
  }

  // Blocking

  @Test
  fun confirmBlockBlocksAndClosesTheWaitingRequestsBothWays() = runTest {
    bookings.lenderBookings =
        listOf(
            booking("theirs-waiting", renter = BOB),
            booking("theirs-confirmed", renter = BOB, status = BookingStatus.CONFIRMED),
            booking("eve-waiting", renter = "eve"),
        )
    bookings.renterBookings =
        listOf(
            booking("mine-waiting", renter = ME, lender = BOB),
            booking("mine-elsewhere", renter = ME, lender = "eve"),
        )
    val viewModel = confirmed()

    assertEquals(setOf(BOB), safety.blocked.value)
    assertEquals(listOf("theirs-waiting"), bookings.declinedIds)
    assertEquals(listOf("mine-waiting"), bookings.withdrawnIds)
    assertEquals(true, viewModel.uiState.value.isBlocked)
    assertFalse(viewModel.uiState.value.isWorking)
    assertNull(viewModel.uiState.value.confirmingBlock)
  }

  @Test
  fun confirmBlockLeavesRequestsWhoseDaysArePast() = runTest {
    bookings.lenderBookings =
        listOf(
            booking("past", renter = BOB, days = setOf(today.minusDays(1))),
            booking("ends-today", renter = BOB, days = setOf(today.minusDays(2), today)),
        )

    confirmed()

    assertEquals(listOf("ends-today"), bookings.declinedIds)
  }

  @Test
  fun requestsThatCantBeReadAfterBlockingShowNoError() = runTest {
    bookings.lenderLoadFailure = permissionDenied()

    val viewModel = confirmed()

    assertEquals(setOf(BOB), safety.blocked.value)
    assertEquals(true, viewModel.uiState.value.isBlocked)
    assertNull(viewModel.uiState.value.error)
  }

  @Test
  fun requestsLeftOpenAreClosedTheNextTimeTheScreenOpens() = runTest {
    safety.blocked.value = setOf(BOB)
    bookings.lenderBookings = listOf(booking("theirs-waiting", renter = BOB))
    bookings.renterBookings = listOf(booking("mine-waiting", renter = ME, lender = BOB))

    loaded()

    assertEquals(listOf("theirs-waiting"), bookings.declinedIds)
    assertEquals(listOf("mine-waiting"), bookings.withdrawnIds)
  }

  @Test
  fun nothingIsClosedForAUserWhoIsNotBlocked() = runTest {
    bookings.lenderBookings = listOf(booking("theirs-waiting", renter = BOB))

    loaded()

    assertTrue(bookings.declinedIds.isEmpty())
  }

  @Test
  fun aFailedBlockShowsTheErrorAndClosesNoRequest() = runTest {
    bookings.lenderBookings = listOf(booking("theirs-waiting", renter = BOB))
    safety.writeError = permissionDenied()

    val viewModel = confirmed()

    assertEquals(AppError.PERMISSION_DENIED, viewModel.uiState.value.error)
    assertTrue(bookings.declinedIds.isEmpty())
    assertFalse(viewModel.uiState.value.isWorking)
  }

  @Test
  fun aBlockTheServerRefusesLaterShowsTheError() = runTest {
    val viewModel = confirmed()

    safety.writeFailure!!(permissionDenied())

    assertEquals(AppError.PERMISSION_DENIED, viewModel.uiState.value.error)
  }

  @Test
  fun dismissErrorClearsIt() = runTest {
    safety.writeError = permissionDenied()
    val viewModel = confirmed()

    viewModel.dismissError()

    assertNull(viewModel.uiState.value.error)
  }

  // Unblocking

  @Test
  fun unblockRemovesTheBlock() = runTest {
    safety.blocked.value = setOf(BOB)
    val viewModel = loaded()

    viewModel.unblock()
    advanceUntilIdle()

    assertTrue(safety.blocked.value.isEmpty())
    assertEquals(false, viewModel.uiState.value.isBlocked)
  }

  @Test
  fun unblockDoesNothingForAUserWhoIsNotBlocked() = runTest {
    val viewModel = loaded()
    safety.writeError = permissionDenied()

    viewModel.unblock()
    advanceUntilIdle()

    assertNull(viewModel.uiState.value.error)
  }

  @Test
  fun aFailedUnblockShowsTheError() = runTest {
    safety.blocked.value = setOf(BOB)
    val viewModel = loaded()
    safety.writeError = permissionDenied()

    viewModel.unblock()
    advanceUntilIdle()

    assertEquals(AppError.PERMISSION_DENIED, viewModel.uiState.value.error)
  }

  private suspend fun kotlinx.coroutines.test.TestScope.loaded(): BlockUserViewModel {
    val viewModel = viewModel()
    advanceUntilIdle()
    return viewModel
  }

  /** A view model whose block of Bob the user just confirmed. */
  private suspend fun kotlinx.coroutines.test.TestScope.confirmed(): BlockUserViewModel {
    val viewModel = loaded()
    viewModel.requestBlock()
    advanceUntilIdle()
    viewModel.confirmBlock()
    advanceUntilIdle()
    return viewModel
  }

  private suspend fun kotlinx.coroutines.test.TestScope.assertWarns(expected: Boolean) {
    val viewModel = loaded()
    viewModel.requestBlock()
    advanceUntilIdle()
    assertEquals(BlockConfirmation(expected), viewModel.uiState.value.confirmingBlock)
  }

  private fun booking(
      id: String,
      renter: String,
      lender: String = ME,
      status: BookingStatus = BookingStatus.REQUESTED,
      returned: Boolean = false,
      days: Set<LocalDate> = setOf(today.plusDays(3)),
  ) =
      Booking(
          listingId = "listing",
          renterUid = renter,
          lenderUid = lender,
          days = days,
          status = status,
          id = id,
          lenderReturnConfirmed = returned,
      )

  private fun permissionDenied() =
      FirebaseFirestoreException("Denied", FirebaseFirestoreException.Code.PERMISSION_DENIED)

  private companion object {
    const val ME = "me"
    const val BOB = "bob"
  }
}
