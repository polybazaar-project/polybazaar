// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.booking.viewmodel

import com.android.polybazaar.booking.model.Booking
import com.android.polybazaar.booking.model.BookingStatus
import com.android.polybazaar.booking.model.EscrowConfig
import com.android.polybazaar.booking.model.EscrowPayment
import com.android.polybazaar.booking.model.EscrowState
import com.android.polybazaar.booking.model.EscrowSyncRepository
import com.android.polybazaar.booking.model.PaymentMethod
import com.android.polybazaar.connectivity.model.FakeConnectivityRepository
import com.android.polybazaar.wallet.model.EscrowCalls
import com.android.polybazaar.wallet.model.FakeWalletConnection
import com.android.polybazaar.wallet.model.FakeWalletRepository
import com.android.polybazaar.wallet.model.NoWalletException
import com.android.polybazaar.wallet.model.ReceiptStatus
import com.android.polybazaar.wallet.model.TransactionReceipts
import com.android.polybazaar.wallet.model.WalletRequestException
import java.net.UnknownHostException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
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
class EscrowPaymentViewModelTest {

  private val dispatcher = StandardTestDispatcher()
  private val wallet = FakeWalletConnection().apply { address.value = RENTER_WALLET }
  // The wallets saved on the profiles, as the server returns them.
  private val wallets =
      FakeWalletRepository().apply {
        addresses[RENTER] = RENTER_WALLET
        addresses[LENDER] = LENDER_WALLET
      }
  private val connectivity = FakeConnectivityRepository()

  /** What syncEscrow answers, in order; nothing deposited once they run out. */
  private val escrowAnswers = ArrayDeque<Result<EscrowPayment?>>()
  private val syncCalls = mutableListOf<Pair<String, String?>>()
  private val escrowSync = EscrowSyncRepository { id, hash ->
    syncCalls += id to hash
    escrowAnswers.removeFirstOrNull() ?: Result.success(null)
  }

  /** What the approve's receipt says, in order; mined once they run out. */
  private val receiptAnswers = ArrayDeque<Result<ReceiptStatus>>()
  private val receiptReads = mutableListOf<String>()
  private val receipts = TransactionReceipts { hash ->
    receiptReads += hash
    receiptAnswers.removeFirstOrNull() ?: Result.success(ReceiptStatus.SUCCEEDED)
  }

  private lateinit var viewModel: EscrowPaymentViewModel

  @Before
  fun setUp() {
    Dispatchers.setMain(dispatcher)
    viewModel = EscrowPaymentViewModel(wallet, wallets, escrowSync, connectivity, receipts)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  private fun funded(hash: String) = Result.success(EscrowPayment(EscrowState.FUNDED, 25.5, hash))

  @Test
  fun pay_approvesThenDeposits_thenTheEscrowConfirmsIt() = runTest {
    // Nothing yet before paying, then the deposit, read onchain.
    escrowAnswers += Result.success(null)
    escrowAnswers += funded("0xhash2")

    viewModel.pay(BOOKING)
    advanceUntilIdle()

    val amount = EscrowCalls.usdcUnits(25.5, 1)
    assertEquals(
        listOf(
            EscrowCalls.approve(EscrowConfig.USDC_ADDRESS, EscrowConfig.ESCROW_ADDRESS, amount),
            EscrowCalls.deposit(EscrowConfig.ESCROW_ADDRESS, BOOKING.id, LENDER_WALLET, amount),
        ),
        wallet.sent,
    )
    assertEquals(listOf(BOOKING.id to null, BOOKING.id to "0xhash2"), syncCalls)
    assertEquals(PayStep.PAID, viewModel.uiState.value.step)
    assertNull(viewModel.uiState.value.error)
  }

  @Test
  fun aServiceBookedByTheHour_depositsEveryHour() = runTest {
    escrowAnswers += Result.success(null)
    escrowAnswers += funded("0xhash2")

    // 25.5 per hour, 4 hours a day (#692).
    viewModel.pay(BOOKING.copy(hoursPerDay = 4))
    advanceUntilIdle()

    val amount = EscrowCalls.usdcUnits(25.5, BOOKING.days.size * 4)
    assertEquals(
        EscrowCalls.deposit(EscrowConfig.ESCROW_ADDRESS, BOOKING.id, LENDER_WALLET, amount),
        wallet.sent.last(),
    )
    assertEquals(PayStep.PAID, viewModel.uiState.value.step)
  }

  @Test
  fun whileTheWalletWaits_theStepSaysSo_andASecondTapIsIgnored() = runTest {
    wallet.answerGate = CompletableDeferred()

    // runCurrent, not advanceUntilIdle: skipping ahead would reach the wallet timeout.
    viewModel.pay(BOOKING)
    runCurrent()
    assertEquals(PayStep.APPROVING, viewModel.uiState.value.step)
    assertTrue(viewModel.uiState.value.isBusy)
    viewModel.pay(BOOKING)
    runCurrent()

    assertEquals(1, wallet.sent.size)
  }

  @Test
  fun anEscrowAlreadyFunded_isPaid_withoutAskingTheWallet() = runTest {
    // Paid before the app was closed: the escrow says so, and paying again would fail onchain.
    escrowAnswers += funded("0xold")

    viewModel.pay(BOOKING)
    advanceUntilIdle()

    assertEquals(PayStep.PAID, viewModel.uiState.value.step)
    assertTrue(wallet.sent.isEmpty())
  }

  @Test
  fun refusedInTheWallet_stopsWithRefused_andRetryAsksAgain() = runTest {
    wallet.answers += Result.failure(WalletRequestException(4001, "User rejected"))

    viewModel.pay(BOOKING)
    advanceUntilIdle()
    assertEquals(PayError.REFUSED, viewModel.uiState.value.error)
    assertEquals(PayStep.IDLE, viewModel.uiState.value.step)
    assertEquals(1, wallet.sent.size)

    viewModel.pay(BOOKING)
    advanceUntilIdle()
    assertEquals(3, wallet.sent.size)
  }

  @Test
  fun aWalletError_stopsWithWalletFailed() = runTest {
    wallet.answers += Result.success("0xapprove")
    wallet.answers += Result.failure(WalletRequestException(-32000, "insufficient funds"))

    viewModel.pay(BOOKING)
    advanceUntilIdle()

    assertEquals(PayError.WALLET_FAILED, viewModel.uiState.value.error)
    assertNull(viewModel.uiState.value.depositHash)
  }

  @Test
  fun aWalletThatNeverAnswers_timesOut() = runTest {
    wallet.answerGate = CompletableDeferred()

    viewModel.pay(BOOKING)
    advanceTimeBy(viewModel.walletTimeout.inWholeMilliseconds + 1)

    assertEquals(PayError.TIMED_OUT, viewModel.uiState.value.error)
    assertEquals(PayStep.IDLE, viewModel.uiState.value.step)
  }

  @Test
  fun aDepositNotSeenYet_staysNotConfirmed_andRetryOnlyChecksAgain() = runTest {
    // syncEscrow sees no deposit before paying, and three more times after.
    viewModel.pay(BOOKING)
    advanceUntilIdle()
    assertEquals(PayError.NOT_CONFIRMED, viewModel.uiState.value.error)
    assertEquals("0xhash2", viewModel.uiState.value.depositHash)
    assertEquals(1 + EscrowPaymentViewModel.CONFIRM_ATTEMPTS, syncCalls.size)

    escrowAnswers += funded("0xhash2")
    viewModel.pay(BOOKING)
    advanceUntilIdle()

    // No second approve or deposit: the retry only read the escrow again.
    assertEquals(2, wallet.sent.size)
    assertEquals(BOOKING.id to "0xhash2", syncCalls.last())
    assertEquals(PayStep.PAID, viewModel.uiState.value.step)
  }

  @Test
  fun theDeposit_waitsForTheApproveToBeMined() = runTest {
    // Not mined at the first two reads: asking for the deposit then would make the wallet refuse
    // it, since the escrow can't take the USDC yet. Fails if the deposit doesn't wait.
    receiptAnswers += Result.success(ReceiptStatus.PENDING)
    receiptAnswers += Result.success(ReceiptStatus.PENDING)
    escrowAnswers += Result.success(null)
    escrowAnswers += funded("0xhash2")

    viewModel.pay(BOOKING)
    runCurrent()
    assertEquals(1, wallet.sent.size)
    assertEquals(PayStep.APPROVING, viewModel.uiState.value.step)
    advanceUntilIdle()

    assertEquals(listOf("0xhash1", "0xhash1", "0xhash1"), receiptReads.take(3))
    assertEquals(2, wallet.sent.size)
    assertEquals(PayStep.PAID, viewModel.uiState.value.step)
  }

  @Test
  fun anApproveNeverMined_stopsBeforeTheDeposit_andRetryApprovesAgain() = runTest {
    repeat(EscrowPaymentViewModel.MINED_ATTEMPTS) {
      receiptAnswers += Result.success(ReceiptStatus.PENDING)
    }

    viewModel.pay(BOOKING)
    advanceUntilIdle()

    assertEquals(PayError.APPROVAL_NOT_CONFIRMED, viewModel.uiState.value.error)
    assertEquals(1, wallet.sent.size)
    assertNull(viewModel.uiState.value.depositHash)

    // Nothing was paid, so Retry starts over: approve, then the deposit once it is mined.
    escrowAnswers += Result.success(null)
    escrowAnswers += Result.success(null)
    escrowAnswers += funded("0xhash3")
    viewModel.pay(BOOKING)
    advanceUntilIdle()
    assertEquals(3, wallet.sent.size)
    assertEquals(PayStep.PAID, viewModel.uiState.value.step)
  }

  @Test
  fun aRevertedApprove_failsWithoutADeposit() = runTest {
    receiptAnswers += Result.success(ReceiptStatus.REVERTED)

    viewModel.pay(BOOKING)
    advanceUntilIdle()

    assertEquals(PayError.WALLET_FAILED, viewModel.uiState.value.error)
    assertEquals(1, wallet.sent.size)
  }

  @Test
  fun aReceiptUnreadableOffline_isOffline_withoutADeposit() = runTest {
    receiptAnswers += Result.failure(UnknownHostException("offline"))

    viewModel.pay(BOOKING)
    advanceUntilIdle()

    assertEquals(PayError.OFFLINE, viewModel.uiState.value.error)
    assertEquals(1, wallet.sent.size)
  }

  @Test
  fun syncEscrow_waitsForTheDepositToBeMined() = runTest {
    // syncEscrow refuses a hash with no receipt yet (checkReceipt), so asking it before the
    // deposit is mined fails a payment that went through. Fails if confirm doesn't wait.
    receiptAnswers += Result.success(ReceiptStatus.SUCCEEDED) // the approve
    receiptAnswers += Result.success(ReceiptStatus.PENDING)
    receiptAnswers += Result.success(ReceiptStatus.PENDING)
    escrowAnswers += Result.success(null)
    escrowAnswers += funded("0xhash2")

    viewModel.pay(BOOKING)
    advanceUntilIdle()

    assertEquals(listOf("0xhash1", "0xhash2", "0xhash2", "0xhash2"), receiptReads)
    assertEquals(listOf(BOOKING.id to null, BOOKING.id to "0xhash2"), syncCalls)
    assertEquals(PayStep.PAID, viewModel.uiState.value.step)
  }

  @Test
  fun aDepositNeverMined_isNotConfirmed_andKeepsItsHash() = runTest {
    receiptAnswers += Result.success(ReceiptStatus.SUCCEEDED) // the approve
    repeat(EscrowPaymentViewModel.MINED_ATTEMPTS) {
      receiptAnswers += Result.success(ReceiptStatus.PENDING)
    }

    viewModel.pay(BOOKING)
    advanceUntilIdle()

    // It may still be mined: Retry checks it again instead of paying a second time.
    assertEquals(PayError.NOT_CONFIRMED, viewModel.uiState.value.error)
    assertEquals("0xhash2", viewModel.uiState.value.depositHash)
    assertEquals(listOf(BOOKING.id to null), syncCalls)
  }

  @Test
  fun aRevertedDeposit_forgetsItsHash_soRetryPaysFromScratch() = runTest {
    receiptAnswers += Result.success(ReceiptStatus.SUCCEEDED) // the approve
    receiptAnswers += Result.success(ReceiptStatus.REVERTED) // the deposit

    viewModel.pay(BOOKING)
    advanceUntilIdle()
    assertEquals(PayError.WALLET_FAILED, viewModel.uiState.value.error)
    assertNull(viewModel.uiState.value.depositHash)

    // Retry approves and deposits again rather than asking syncEscrow about a reverted hash.
    escrowAnswers += Result.success(null)
    escrowAnswers += Result.success(null)
    escrowAnswers += funded("0xhash4")
    viewModel.pay(BOOKING)
    advanceUntilIdle()
    assertEquals(4, wallet.sent.size)
    assertEquals(PayStep.PAID, viewModel.uiState.value.step)
  }

  @Test
  fun aBookingWithoutAUsdcPrice_failsBeforeTheWallet() = runTest {
    // syncEscrow would refuse it ("no USDC price to pay"): don't approve or deposit 0 USDC.
    for (booking in
        listOf(
            BOOKING.copy(agreedPrice = null),
            BOOKING.copy(paymentMethod = PaymentMethod.CASH),
        )) {
      viewModel.pay(booking)
      advanceUntilIdle()

      assertEquals(PayError.FAILED, viewModel.uiState.value.error)
    }
    assertTrue(wallet.sent.isEmpty())
    assertTrue(syncCalls.isEmpty())
  }

  @Test
  fun offline_sendsNothing() = runTest {
    connectivity.isOnline.value = false

    viewModel.pay(BOOKING)
    advanceUntilIdle()

    assertEquals(PayError.OFFLINE, viewModel.uiState.value.error)
    assertTrue(wallet.sent.isEmpty())
    assertTrue(syncCalls.isEmpty())
  }

  @Test
  fun syncEscrowOffline_isOffline_andAnyOtherRefusalFailed() = runTest {
    escrowAnswers += Result.failure(UnknownHostException("offline"))
    viewModel.pay(BOOKING)
    advanceUntilIdle()
    assertEquals(PayError.OFFLINE, viewModel.uiState.value.error)

    escrowAnswers += Result.failure(IllegalStateException("not this booking"))
    viewModel.pay(BOOKING)
    advanceUntilIdle()
    assertEquals(PayError.FAILED, viewModel.uiState.value.error)
    assertTrue(wallet.sent.isEmpty())
  }

  @Test
  fun withoutAConnectedWallet_asksToConnectOne() = runTest {
    wallet.address.value = null

    viewModel.pay(BOOKING)
    advanceUntilIdle()

    assertEquals(PayError.NO_WALLET, viewModel.uiState.value.error)
    assertTrue(wallet.sent.isEmpty())
  }

  @Test
  fun connectingAWallet_afterNoWallet_clearsTheError_soPayShowsAgain() = runTest {
    wallet.address.value = null
    viewModel.pay(BOOKING)
    advanceUntilIdle()
    assertEquals(PayError.NO_WALLET, viewModel.uiState.value.error)

    // The renter connects their wallet from "Open my wallet", then comes back.
    wallet.address.value = RENTER_WALLET
    advanceUntilIdle()

    assertNull(viewModel.uiState.value.error)
  }

  @Test
  fun anotherError_staysWhenTheWalletChanges() = runTest {
    wallets.failingReads += LENDER
    viewModel.pay(BOOKING)
    advanceUntilIdle()

    wallet.address.value = "0x2222222222222222222222222222222222222222"
    advanceUntilIdle()

    // Offline isn't fixed by another wallet: the card keeps saying so.
    assertEquals(PayError.OFFLINE, viewModel.uiState.value.error)
  }

  @Test
  fun aConnectedWalletThatIsntTheSavedOne_isRefused() = runTest {
    wallet.address.value = "0x2222222222222222222222222222222222222222"

    viewModel.pay(BOOKING)
    advanceUntilIdle()

    assertEquals(PayError.WALLET_NOT_SAVED, viewModel.uiState.value.error)
    assertTrue(wallet.sent.isEmpty())
  }

  @Test
  fun aWalletRemovedOnAnotherPhone_isRefused_evenIfStillConnectedHere() = runTest {
    // Removed on phone 2 while phone 1 still had it cached and connected: the server has no wallet
    // now, so a deposit naming this one couldn't be matched by syncEscrow (review of #721).
    wallets.addresses[RENTER] = null

    viewModel.pay(BOOKING)
    advanceUntilIdle()

    assertEquals(PayError.WALLET_NOT_SAVED, viewModel.uiState.value.error)
    assertTrue(wallet.sent.isEmpty())
  }

  @Test
  fun theRenterWalletUnreadableOffline_isOffline() = runTest {
    wallets.failingReads += RENTER

    viewModel.pay(BOOKING)
    advanceUntilIdle()

    assertEquals(PayError.OFFLINE, viewModel.uiState.value.error)
    assertTrue(wallet.sent.isEmpty())
  }

  @Test
  fun aLenderWalletThatIsntAnAddress_cantBePaid() = runTest {
    wallets.addresses[LENDER] = "not a wallet"

    viewModel.pay(BOOKING)
    advanceUntilIdle()

    assertEquals(PayError.LENDER_NO_WALLET, viewModel.uiState.value.error)
    assertTrue(wallet.sent.isEmpty())
  }

  @Test
  fun theSavedWallet_matchesWithoutCase() = runTest {
    // Wallets hand out checksummed or lowercase addresses.
    wallet.address.value = RENTER_WALLET.lowercase()
    escrowAnswers += Result.success(null)
    escrowAnswers += funded("0xhash2")

    viewModel.pay(BOOKING)
    advanceUntilIdle()

    assertEquals(PayStep.PAID, viewModel.uiState.value.step)
  }

  @Test
  fun aLenderWithoutAWallet_cantBePaid() = runTest {
    wallets.addresses[LENDER] = null

    viewModel.pay(BOOKING)
    advanceUntilIdle()

    assertEquals(PayError.LENDER_NO_WALLET, viewModel.uiState.value.error)
    assertTrue(wallet.sent.isEmpty())
  }

  @Test
  fun profilesUnreadableOffline_isOffline() = runTest {
    wallets.failingReads += LENDER

    viewModel.pay(BOOKING)
    advanceUntilIdle()

    assertEquals(PayError.OFFLINE, viewModel.uiState.value.error)
  }

  @Test
  fun dismissError_clearsIt() = runTest {
    connectivity.isOnline.value = false
    viewModel.pay(BOOKING)
    advanceUntilIdle()

    viewModel.dismissError()

    assertNull(viewModel.uiState.value.error)
  }

  @Test
  fun walletErrors_mapToTheirReason() {
    assertEquals(PayError.NO_WALLET, walletErrorOf(NoWalletException()))
    assertEquals(
        PayError.REFUSED,
        walletErrorOf(WalletRequestException(5000, "rejected")),
    )
    assertEquals(
        PayError.WALLET_FAILED,
        walletErrorOf(IllegalStateException("anything")),
    )
  }

  private companion object {
    const val RENTER = "grace"
    const val LENDER = "ada"
    const val RENTER_WALLET = "0x1111111111111111111111111111111111111111"
    const val LENDER_WALLET = "0x3333333333333333333333333333333333333333"
    val BOOKING =
        Booking(
            listingId = "drill",
            renterUid = RENTER,
            lenderUid = LENDER,
            days = setOf(java.time.LocalDate.of(2026, 12, 10)),
            status = BookingStatus.CONFIRMED,
            id = "booking-1",
            paymentMethod = PaymentMethod.USDC,
            agreedPrice = 25.5,
        )
  }
}
