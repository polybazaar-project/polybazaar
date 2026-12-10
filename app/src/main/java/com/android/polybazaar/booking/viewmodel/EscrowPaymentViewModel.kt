// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.booking.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.android.polybazaar.booking.model.Booking
import com.android.polybazaar.booking.model.EscrowConfig
import com.android.polybazaar.booking.model.EscrowPayment
import com.android.polybazaar.booking.model.EscrowState
import com.android.polybazaar.booking.model.EscrowSyncRepository
import com.android.polybazaar.booking.model.escrowTotal
import com.android.polybazaar.connectivity.model.ConnectivityRepository
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.model.toAppError
import com.android.polybazaar.profile.model.ProfileRepository
import com.android.polybazaar.wallet.model.EscrowCalls
import com.android.polybazaar.wallet.model.EvmCall
import com.android.polybazaar.wallet.model.NoWalletException
import com.android.polybazaar.wallet.model.ReceiptStatus
import com.android.polybazaar.wallet.model.TransactionReceipts
import com.android.polybazaar.wallet.model.WalletAddress
import com.android.polybazaar.wallet.model.WalletConnection
import com.android.polybazaar.wallet.model.WalletRequestException
import java.math.BigInteger
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Where a payment into the escrow is (#559). */
enum class PayStep {
  /** Nothing running: the renter can tap Pay, or Retry after an error. */
  IDLE,

  /** Reading both wallets and the escrow, before asking the wallet for anything. */
  CHECKING,

  /**
   * Waiting for the renter to approve USDC's `approve` in their wallet app, then for it to be
   * mined.
   */
  APPROVING,

  /** Waiting for the renter to approve `RentalEscrow.deposit` in their wallet app. */
  DEPOSITING,

  /** The deposit was sent: waiting for `syncEscrow` to read it onchain. */
  CONFIRMING,

  /** The escrow holds the price, and the booking says so. */
  PAID,
}

/** Why a payment stopped, each with its own message and way out on the Pay card. */
enum class PayError {
  /** Offline: nothing was sent. Retry once online. */
  OFFLINE,

  /** No wallet connected in the app: open the wallet screen. */
  NO_WALLET,

  /**
   * The connected wallet isn't the one saved on the renter's profile. `syncEscrow` only counts a
   * deposit from the saved one, so paying from another would lock the money with nothing to show.
   */
  WALLET_NOT_SAVED,

  /** The lender has no wallet: the escrow has nobody to pay. They must add one, or use cash. */
  LENDER_NO_WALLET,

  /** The renter refused in their wallet. Nothing moved. */
  REFUSED,

  /** The wallet answered with an error, such as too little USDC or gas. */
  WALLET_FAILED,

  /** The wallet didn't answer in [EscrowPaymentViewModel.walletTimeout]. */
  TIMED_OUT,

  /**
   * The `approve` was sent but isn't mined yet, so the deposit wasn't asked for. Nothing was paid;
   * Retry asks for both again.
   */
  APPROVAL_NOT_CONFIRMED,

  /** The deposit was sent, but the escrow doesn't show it yet. Retry checks again, never pays. */
  NOT_CONFIRMED,

  /** Anything else, such as `syncEscrow` refusing the transaction. */
  FAILED,
}

/**
 * The Pay card's state.
 *
 * @property bookingId the booking being paid, or null before the first tap.
 * @property step where the payment is.
 * @property error why it stopped, or null.
 * @property depositHash the deposit already sent for [bookingId]. Once set, Retry only asks
 *   `syncEscrow` to read it again: it never sends a second deposit.
 */
data class EscrowPaymentUiState(
    val bookingId: String? = null,
    val step: PayStep = PayStep.IDLE,
    val error: PayError? = null,
    val depositHash: String? = null,
) {
  /** Whether a payment is running: Pay is disabled until it ends. */
  val isBusy: Boolean
    get() = step != PayStep.IDLE && step != PayStep.PAID
}

/**
 * Pays a USDC booking into `RentalEscrow` from the renter's own wallet (#559): USDC's `approve`,
 * then `RentalEscrow.deposit(bookingId, lender, amount)` (contracts/src/RentalEscrow.sol), then
 * `syncEscrow` so the booking shows it paid.
 *
 * @param receipts reads whether the `approve` and the deposit were mined; built where the ViewModel
 *   is (`WalletServices`), since a ViewModel depends only on interfaces.
 * @param walletTimeout how long to wait for the renter in their wallet app, for each transaction.
 * @param confirmDelay the wait between two reads of a transaction not mined yet.
 */
class EscrowPaymentViewModel(
    private val walletConnection: WalletConnection,
    private val profileRepository: ProfileRepository,
    private val escrowSync: EscrowSyncRepository,
    private val connectivity: ConnectivityRepository,
    private val receipts: TransactionReceipts,
    val walletTimeout: Duration = 3.minutes,
    private val confirmDelay: Duration = 2.seconds,
) : ViewModel() {

  private val _uiState = MutableStateFlow(EscrowPaymentUiState())
  val uiState: StateFlow<EscrowPaymentUiState> = _uiState.asStateFlow()

  init {
    // "Open my wallet" fixes these two errors in the wallet screen: once another wallet connects,
    // the card offers Pay again instead of the stale "connect your wallet first". drop(1) skips
    // the wallet already connected when the ViewModel starts.
    viewModelScope.launch {
      walletConnection.address.drop(1).collect {
        _uiState.update { state ->
          if (state.error in WALLET_SETUP_ERRORS) state.copy(error = null) else state
        }
      }
    }
  }

  /**
   * Pays [booking], or retries it. A second tap while a payment runs is ignored. Once its deposit
   * was sent, a retry only checks the escrow again.
   */
  fun pay(booking: Booking) {
    val current = _uiState.value
    if (current.isBusy) return
    val sentHash = current.depositHash.takeIf { current.bookingId == booking.id }
    _uiState.value =
        EscrowPaymentUiState(
            bookingId = booking.id,
            step = PayStep.CHECKING,
            depositHash = sentHash,
        )
    viewModelScope.launch {
      when {
        !connectivity.isOnline.value -> stop<Unit>(PayError.OFFLINE)
        sentHash != null -> confirm(booking.id, sentHash)
        else -> payFromScratch(booking)
      }
    }
  }

  /** Hides the error; the card shows Pay again. */
  fun dismissError() {
    _uiState.update { it.copy(error = null) }
  }

  private suspend fun payFromScratch(booking: Booking) {
    // No USDC price (or not a USDC booking): syncEscrow would refuse any deposit, so stop before
    // the wallet is asked for anything.
    if (booking.escrowTotal == null) {
      stop<Unit>(PayError.FAILED)
      return
    }
    val lender = checkWallets(booking) ?: return
    // Already paid, for example from before the app was closed: never pay twice.
    val onchain = readEscrow(booking.id, txHash = null) ?: return
    if (onchain.isPaid) return _uiState.update { it.copy(step = PayStep.PAID) }
    // From the price per day, not escrowTotal: rounding each day to cents first is how
    // `expectedAmount` in functions/src/escrow.js counts, so the amounts always match.
    val amount = EscrowCalls.usdcUnits(booking.agreedPrice ?: return, booking.days.size)
    val approval =
        send(
            PayStep.APPROVING,
            EscrowCalls.approve(EscrowConfig.USDC_ADDRESS, EscrowConfig.ESCROW_ADDRESS, amount),
        ) ?: return
    awaitMined(approval, notMined = PayError.APPROVAL_NOT_CONFIRMED) ?: return
    val hash = deposit(booking, lender, amount) ?: return
    _uiState.update { it.copy(depositHash = hash) }
    confirm(booking.id, hash)
  }

  /**
   * The lender's wallet, once both wallets are fit to pay, or null after stopping with the reason.
   */
  private suspend fun checkWallets(booking: Booking): String? {
    val connected = walletConnection.address.value ?: return stop(PayError.NO_WALLET)
    val profiles =
        try {
          val renter = profileRepository.observeProfile(booking.renterUid).first()
          val lender = profileRepository.observeProfile(booking.lenderUid).first()
          renter?.walletAddress to lender?.walletAddress
        } catch (e: Exception) {
          if (e is CancellationException) throw e
          return stop(errorOf(e))
        }
    // Addresses compare without case: wallets give checksummed or lowercase ones.
    if (!connected.equals(profiles.first, ignoreCase = true)) {
      return stop(PayError.WALLET_NOT_SAVED)
    }
    return profiles.second?.takeIf(WalletAddress::isValid) ?: stop(PayError.LENDER_NO_WALLET)
  }

  private suspend fun deposit(booking: Booking, lender: String, amount: BigInteger): String? =
      send(
          PayStep.DEPOSITING,
          EscrowCalls.deposit(EscrowConfig.ESCROW_ADDRESS, booking.id, lender, amount),
      )

  /** Asks the wallet to send [call], or stops with the reason; returns the transaction hash. */
  private suspend fun send(step: PayStep, call: EvmCall): String? {
    _uiState.update { it.copy(step = step) }
    // withTimeoutOrNull, not withTimeout: its TimeoutCancellationException would look like the
    // screen closing, and the catch below rethrows cancellations.
    val result =
        withTimeoutOrNull(walletTimeout) { walletConnection.sendTransaction(call) }
            ?: return stop(PayError.TIMED_OUT)
    return result.getOrElse { stop(walletErrorOf(it)) }
  }

  /**
   * Waits for the transaction [hash] to be mined, or stops with the reason ([notMined] when it
   * never is). The `approve` must be mined before the deposit, or the wallet simulates the deposit,
   * sees it revert, and refuses to send it (review of #639). The deposit must be mined before
   * `syncEscrow`, which refuses a hash with no receipt yet (`checkReceipt`, review of #704). Arc
   * mines in about a second, so [MINED_ATTEMPTS] reads [confirmDelay] apart leave plenty of margin.
   */
  private suspend fun awaitMined(hash: String, notMined: PayError): Unit? {
    repeat(MINED_ATTEMPTS) { attempt ->
      if (attempt > 0) delay(confirmDelay)
      val status =
          receipts.status(hash).getOrElse {
            return stop(errorOf(it))
          }
      when (status) {
        ReceiptStatus.SUCCEEDED -> return Unit
        // Reverted: it moved nothing. An approve set no allowance; a deposit paid nothing, so its
        // hash is forgotten and Retry pays from scratch instead of checking it forever.
        ReceiptStatus.REVERTED -> {
          _uiState.update { it.copy(depositHash = null) }
          return stop(PayError.WALLET_FAILED)
        }
        ReceiptStatus.PENDING -> Unit
      }
    }
    return stop(notMined)
  }

  /**
   * Waits for the deposit [hash] to be mined, then has `syncEscrow` read it, a few times in case
   * the function's RPC node sees the block a little after ours: [CONFIRM_ATTEMPTS] reads
   * [confirmDelay] apart. A deposit never mined keeps its hash: it may still be, so Retry checks it
   * again rather than paying twice.
   */
  private suspend fun confirm(bookingId: String, hash: String) {
    _uiState.update { it.copy(step = PayStep.CONFIRMING) }
    awaitMined(hash, notMined = PayError.NOT_CONFIRMED) ?: return
    repeat(CONFIRM_ATTEMPTS) { attempt ->
      if (attempt > 0) delay(confirmDelay)
      val payment = readEscrow(bookingId, hash) ?: return
      if (payment.isPaid) return _uiState.update { it.copy(step = PayStep.PAID) }
    }
    stop<Unit>(PayError.NOT_CONFIRMED)
  }

  /**
   * The escrow as `syncEscrow` read it ([NO_DEPOSIT] before any deposit), or null after stopping.
   */
  private suspend fun readEscrow(bookingId: String, txHash: String?): Escrow? =
      escrowSync
          .sync(bookingId, txHash)
          .fold(onSuccess = { Escrow(it) }, onFailure = { stop(errorOf(it)) })

  /** Ends the payment with [error]; returns null so callers can `?: return stop(...)`. */
  private fun <T> stop(error: PayError): T? {
    _uiState.update { it.copy(step = PayStep.IDLE, error = error) }
    return null
  }

  /** What `syncEscrow` answered, so "nothing deposited" isn't mistaken for a failure. */
  private class Escrow(val payment: EscrowPayment?) {
    // RELEASED counts too: the lender already has the money, so the booking is paid.
    val isPaid: Boolean
      get() = payment?.state == EscrowState.FUNDED || payment?.state == EscrowState.RELEASED
  }

  internal companion object {
    const val CONFIRM_ATTEMPTS = 3

    /** Reads of a transaction's receipt before giving up: 10, 2 seconds apart by default. */
    const val MINED_ATTEMPTS = 10

    /** Errors fixed by connecting the right wallet: cleared as soon as the wallet changes. */
    val WALLET_SETUP_ERRORS = setOf(PayError.NO_WALLET, PayError.WALLET_NOT_SAVED)

    /** The reason for a failure that didn't come from the wallet. */
    fun errorOf(failure: Throwable): PayError =
        if (failure.toAppError() == AppError.NETWORK) PayError.OFFLINE else PayError.FAILED

    /** The reason for a wallet's failure: refused by the user, or anything else it said. */
    fun walletErrorOf(failure: Throwable): PayError =
        when {
          failure is NoWalletException -> PayError.NO_WALLET
          failure is WalletRequestException && failure.isRefusedByUser -> PayError.REFUSED
          else -> PayError.WALLET_FAILED
        }
  }
}
