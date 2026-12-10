// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.booking.viewmodel

import com.android.polybazaar.auth.model.User
import com.android.polybazaar.booking.model.Booking
import com.android.polybazaar.booking.model.BookingStatus
import com.android.polybazaar.booking.model.EscrowConfig
import com.android.polybazaar.booking.model.EscrowPayment
import com.android.polybazaar.booking.model.EscrowState
import com.android.polybazaar.booking.model.EscrowSyncRepository
import com.android.polybazaar.booking.model.FakeBookingRepository
import com.android.polybazaar.booking.model.PaymentMethod
import com.android.polybazaar.connectivity.model.FakeConnectivityRepository
import com.android.polybazaar.profile.model.FakeProfileRepository
import com.android.polybazaar.wallet.model.EscrowCalls
import com.android.polybazaar.wallet.model.FakeWalletConnection
import com.android.polybazaar.wallet.model.ReceiptStatus
import com.android.polybazaar.wallet.model.TransactionReceipts
import com.android.polybazaar.wallet.model.WalletRequestException
import java.time.LocalDate
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EscrowSettleViewModelTest {

  private val dispatcher = StandardTestDispatcher()
  private val wallet = FakeWalletConnection().apply { address.value = RENTER_WALLET }
  private val profiles =
      FakeProfileRepository(
          mapOf(
              RENTER to User(RENTER, "", "grace", walletAddress = RENTER_WALLET),
              LENDER to User(LENDER, "", "ada", walletAddress = LENDER_WALLET),
          )
      )
  private val bookings = FakeBookingRepository()
  private val connectivity = FakeConnectivityRepository()

  /** What syncEscrow answers, in order; still funded once they run out. */
  private val escrowAnswers = ArrayDeque<Result<EscrowPayment?>>()
  private val syncCalls = mutableListOf<Pair<String, String?>>()
  private val escrowSync = EscrowSyncRepository { id, hash ->
    syncCalls += id to hash
    escrowAnswers.removeFirstOrNull() ?: Result.success(payment(EscrowState.FUNDED))
  }

  /** What the sent transaction's receipt says, in order; mined once they run out. */
  private val receiptAnswers = ArrayDeque<Result<ReceiptStatus>>()
  private val receiptReads = mutableListOf<String>()
  private val receipts = TransactionReceipts { hash ->
    receiptReads += hash
    receiptAnswers.removeFirstOrNull() ?: Result.success(ReceiptStatus.SUCCEEDED)
  }

  private lateinit var viewModel: EscrowSettleViewModel

  @Before
  fun setUp() {
    Dispatchers.setMain(dispatcher)
    viewModel =
        EscrowSettleViewModel(wallet, profiles, escrowSync, bookings, connectivity, receipts)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  private fun payment(state: EscrowState) = EscrowPayment(state, 25.5, "0xtx")

  private fun answerAndWait(answer: EscrowAnswer, booking: Booking = FUNDED) = runTest {
    viewModel.answer(booking, answer)
    advanceUntilIdle()
  }

  @Test
  fun renterSatisfied_releasesFromTheirWallet_untilTheEscrowShowsItReleased() = runTest {
    escrowAnswers += Result.success(payment(EscrowState.FUNDED))
    escrowAnswers += Result.success(payment(EscrowState.RELEASED))

    viewModel.answer(FUNDED, EscrowAnswer.RENTER_SATISFIED)
    advanceUntilIdle()

    assertEquals(listOf(EscrowCalls.release(EscrowConfig.ESCROW_ADDRESS, FUNDED.id)), wallet.sent)
    assertEquals(listOf(FUNDED.id to null, FUNDED.id to "0xhash1"), syncCalls)
    assertEquals(SettleStep.DONE, viewModel.uiState.value.step)
    assertNull(viewModel.uiState.value.error)
  }

  @Test
  fun syncEscrow_waitsForTheReleaseToBeMined() = runTest {
    // syncEscrow refuses a hash with no receipt yet (review of #704). Fails if confirm doesn't
    // wait.
    receiptAnswers += Result.success(ReceiptStatus.PENDING)
    escrowAnswers += Result.success(payment(EscrowState.FUNDED))
    escrowAnswers += Result.success(payment(EscrowState.RELEASED))

    viewModel.answer(FUNDED, EscrowAnswer.RENTER_SATISFIED)
    advanceUntilIdle()

    assertEquals(listOf("0xhash1", "0xhash1"), receiptReads)
    assertEquals(listOf(FUNDED.id to null, FUNDED.id to "0xhash1"), syncCalls)
    assertEquals(SettleStep.DONE, viewModel.uiState.value.step)
  }

  @Test
  fun aRevertedRelease_forgetsItsHash_soRetrySendsItAgain() = runTest {
    receiptAnswers += Result.success(ReceiptStatus.REVERTED)

    viewModel.answer(FUNDED, EscrowAnswer.RENTER_SATISFIED)
    advanceUntilIdle()
    assertEquals(PayError.WALLET_FAILED, viewModel.uiState.value.error)
    assertNull(viewModel.uiState.value.txHash)
    assertEquals(listOf(FUNDED.id to null), syncCalls)

    escrowAnswers += Result.success(payment(EscrowState.FUNDED))
    escrowAnswers += Result.success(payment(EscrowState.RELEASED))
    viewModel.answer(FUNDED, EscrowAnswer.RENTER_SATISFIED)
    advanceUntilIdle()
    assertEquals(2, wallet.sent.size)
    assertEquals(SettleStep.DONE, viewModel.uiState.value.step)
  }

  @Test
  fun lenderRefund_refundsTheRenterWhoPaid_fromTheLendersWallet() = runTest {
    wallet.address.value = LENDER_WALLET
    escrowAnswers += Result.success(payment(EscrowState.FUNDED))
    escrowAnswers += Result.success(payment(EscrowState.REFUNDED))

    viewModel.answer(FUNDED, EscrowAnswer.LENDER_REFUND)
    advanceUntilIdle()

    assertEquals(
        listOf(EscrowCalls.refund(EscrowConfig.ESCROW_ADDRESS, FUNDED.id, RENTER_WALLET)),
        wallet.sent,
    )
    assertEquals(SettleStep.DONE, viewModel.uiState.value.step)
  }

  @Test
  fun whileTheWalletWaits_aSecondAnswerIsIgnored() = runTest {
    wallet.answerGate = CompletableDeferred()

    viewModel.answer(FUNDED, EscrowAnswer.RENTER_SATISFIED)
    runCurrent()
    assertEquals(SettleStep.SENDING, viewModel.uiState.value.step)
    viewModel.answer(FUNDED, EscrowAnswer.RENTER_REFUND)
    runCurrent()

    assertEquals(1, wallet.sent.size)
    assertTrue(bookings.refundRequests.isEmpty())
  }

  @Test
  fun anEscrowSettledAlready_isDone_withoutAskingTheWallet() = runTest {
    // The lender refunded first: there is nothing left to release.
    escrowAnswers += Result.success(payment(EscrowState.REFUNDED))

    viewModel.answer(FUNDED, EscrowAnswer.RENTER_SATISFIED)
    advanceUntilIdle()

    assertEquals(SettleStep.DONE, viewModel.uiState.value.step)
    assertTrue(wallet.sent.isEmpty())
  }

  @Test
  fun aReleaseNotSeenYet_staysNotConfirmed_andRetryOnlyChecksAgain() = runTest {
    // Funded before sending, then still funded on each read.
    viewModel.answer(FUNDED, EscrowAnswer.RENTER_SATISFIED)
    advanceUntilIdle()
    assertEquals(PayError.NOT_CONFIRMED, viewModel.uiState.value.error)
    assertEquals("0xhash1", viewModel.uiState.value.txHash)

    escrowAnswers += Result.success(payment(EscrowState.RELEASED))
    viewModel.answer(FUNDED, EscrowAnswer.RENTER_SATISFIED)
    advanceUntilIdle()

    assertEquals(1, wallet.sent.size)
    // The retry reads the escrow after the release sent, so the booking records its hash.
    assertEquals(FUNDED.id to "0xhash1", syncCalls.last())
    assertEquals(SettleStep.DONE, viewModel.uiState.value.step)
  }

  @Test
  fun refusedInTheWallet_stopsWithRefused() = runTest {
    wallet.answers += Result.failure(WalletRequestException(4001, "User rejected"))

    viewModel.answer(FUNDED, EscrowAnswer.RENTER_SATISFIED)
    advanceUntilIdle()

    assertEquals(PayError.REFUSED, viewModel.uiState.value.error)
    assertEquals(SettleStep.IDLE, viewModel.uiState.value.step)
    assertNull(viewModel.uiState.value.txHash)
  }

  @Test
  fun offline_sendsNothing() = runTest {
    connectivity.isOnline.value = false

    viewModel.answer(FUNDED, EscrowAnswer.RENTER_SATISFIED)
    advanceUntilIdle()

    assertEquals(PayError.OFFLINE, viewModel.uiState.value.error)
    assertTrue(wallet.sent.isEmpty())
  }

  @Test
  fun aWalletThatIsntTheUsersSavedOne_isRefused() {
    // The lender's wallet can't release: only the renter who paid can.
    wallet.address.value = LENDER_WALLET

    answerAndWait(EscrowAnswer.RENTER_SATISFIED)

    assertEquals(PayError.WALLET_NOT_SAVED, viewModel.uiState.value.error)
    assertTrue(wallet.sent.isEmpty())
  }

  @Test
  fun withoutAConnectedWallet_asksToConnectOne() {
    wallet.address.value = null

    answerAndWait(EscrowAnswer.LENDER_REFUND)

    assertEquals(PayError.NO_WALLET, viewModel.uiState.value.error)
  }

  @Test
  fun renterRefund_isSavedOnTheBooking_evenOffline() {
    connectivity.isOnline.value = false

    answerAndWait(EscrowAnswer.RENTER_REFUND)

    assertEquals(listOf(FUNDED.id), bookings.refundRequests)
    assertEquals(SettleStep.DONE, viewModel.uiState.value.step)
    assertTrue(wallet.sent.isEmpty())
  }

  @Test
  fun lenderSatisfied_isSaved_afterTheReturn() {
    answerAndWait(EscrowAnswer.LENDER_SATISFIED, FUNDED.copy(lenderReturnConfirmed = true))

    assertEquals(listOf(FUNDED.id), bookings.satisfiedConfirmations)
    assertEquals(SettleStep.DONE, viewModel.uiState.value.step)
  }

  @Test
  fun aSavedAnswerTheServerRefuses_showsTheError() {
    bookings.answerWriteFailure = IllegalStateException("refused by the rules")

    answerAndWait(EscrowAnswer.RENTER_REFUND)

    assertEquals(PayError.FAILED, viewModel.uiState.value.error)
    assertEquals(SettleStep.IDLE, viewModel.uiState.value.step)
  }

  @Test
  fun aLateRefusal_ofAnEarlierAnswer_leavesTheRunningOneAlone() = runTest {
    // The renter's Refund is queued offline, then they release with Satisfied.
    viewModel.answer(FUNDED, EscrowAnswer.RENTER_REFUND)
    advanceUntilIdle()
    wallet.answerGate = CompletableDeferred()
    viewModel.answer(FUNDED, EscrowAnswer.RENTER_SATISFIED)
    runCurrent()
    assertEquals(SettleStep.SENDING, viewModel.uiState.value.step)

    // The server refuses the Refund while the release waits in the wallet.
    bookings.answerFailureCallbacks.single()(IllegalStateException("refused by the rules"))

    assertEquals(SettleStep.SENDING, viewModel.uiState.value.step)
    assertNull(viewModel.uiState.value.error)
    assertTrue(viewModel.uiState.value.isBusy)
    wallet.answerGate?.complete(Unit)
  }

  @Test
  fun anEscrowThatHoldsNothing_failsWithoutAskingTheWallet() = runTest {
    // The booking says funded, but the escrow has no deposit for it.
    escrowAnswers += Result.success(null)

    viewModel.answer(FUNDED, EscrowAnswer.RENTER_SATISFIED)
    advanceUntilIdle()

    assertEquals(PayError.FAILED, viewModel.uiState.value.error)
    assertTrue(wallet.sent.isEmpty())
  }

  @Test
  fun answersTheBookingCantTake_areIgnored() {
    // Not funded: nothing to release, refund or dispute.
    val unpaid = FUNDED.copy(payment = null)
    answerAndWait(EscrowAnswer.RENTER_SATISFIED, unpaid)
    answerAndWait(EscrowAnswer.RENTER_REFUND, unpaid)
    // The lender is satisfied only once the item is back.
    answerAndWait(EscrowAnswer.LENDER_SATISFIED)

    assertTrue(wallet.sent.isEmpty())
    assertTrue(bookings.refundRequests.isEmpty())
    assertTrue(bookings.satisfiedConfirmations.isEmpty())
    assertNull(viewModel.uiState.value.bookingId)
  }

  @Test
  fun dismissError_clearsIt() {
    connectivity.isOnline.value = false
    answerAndWait(EscrowAnswer.RENTER_SATISFIED)

    viewModel.dismissError()

    assertNull(viewModel.uiState.value.error)
  }

  private companion object {
    const val RENTER = "grace"
    const val LENDER = "ada"
    const val RENTER_WALLET = "0x1111111111111111111111111111111111111111"
    const val LENDER_WALLET = "0x3333333333333333333333333333333333333333"
    val FUNDED =
        Booking(
            listingId = "drill",
            renterUid = RENTER,
            lenderUid = LENDER,
            days = setOf(LocalDate.of(2026, 12, 10)),
            status = BookingStatus.CONFIRMED,
            id = "booking-1",
            paymentMethod = PaymentMethod.USDC,
            agreedPrice = 25.5,
            payment = EscrowPayment(EscrowState.FUNDED, 25.5, "0xdeposit"),
        )
  }
}
