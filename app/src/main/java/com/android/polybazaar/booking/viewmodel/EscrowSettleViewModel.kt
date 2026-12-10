// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.booking.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.android.polybazaar.booking.model.Booking
import com.android.polybazaar.booking.model.BookingRepository
import com.android.polybazaar.booking.model.EscrowConfig
import com.android.polybazaar.booking.model.EscrowState
import com.android.polybazaar.booking.model.EscrowSyncRepository
import com.android.polybazaar.booking.model.canConfirmSatisfied
import com.android.polybazaar.booking.model.canRequestRefund
import com.android.polybazaar.booking.model.isFunded
import com.android.polybazaar.connectivity.model.ConnectivityRepository
import com.android.polybazaar.profile.model.ProfileRepository
import com.android.polybazaar.wallet.model.EscrowCalls
import com.android.polybazaar.wallet.model.EvmCall
import com.android.polybazaar.wallet.model.TransactionReceipts
import com.android.polybazaar.wallet.model.WalletConnection
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** The four answers on a funded booking (#560), two per party. */
enum class EscrowAnswer(
    /** Whether the answer moves the money: sent from the user's wallet, not saved in Firestore. */
    val isOnchain: Boolean
) {
  /** The renter is satisfied: `RentalEscrow.release` pays the lender. */
  RENTER_SATISFIED(isOnchain = true),

  /** The lender refunds: `RentalEscrow.refund` pays the renter back. */
  LENDER_REFUND(isOnchain = true),

  /** The renter asks for a refund: saved on the booking, a dispute if the lender is satisfied. */
  RENTER_REFUND(isOnchain = false),

  /** The lender is satisfied: saved on the booking, a dispute if the renter asked for a refund. */
  LENDER_SATISFIED(isOnchain = false),
}

/** Where an answer is. */
enum class SettleStep {
  /** Nothing running. */
  IDLE,

  /** Reading the wallets and the escrow before asking the wallet. */
  CHECKING,

  /** Waiting for the user to confirm in their wallet app. */
  SENDING,

  /** Sent: waiting for `syncEscrow` to read the escrow settled. */
  CONFIRMING,

  /** Done: settled onchain, or the answer saved (queued offline) on the booking. */
  DONE,
}

/**
 * The answer card's state.
 *
 * @property bookingId the booking answered, or null before the first answer.
 * @property answer the answer given.
 * @property step where it is.
 * @property error why it stopped, or null; the same reasons as a payment.
 * @property txHash the transaction already sent for [answer] on [bookingId]: a retry only reads the
 *   escrow again.
 */
data class EscrowSettleUiState(
    val bookingId: String? = null,
    val answer: EscrowAnswer? = null,
    val step: SettleStep = SettleStep.IDLE,
    val error: PayError? = null,
    val txHash: String? = null,
) {
  /** Whether an answer is running: the buttons wait until it ends. */
  val isBusy: Boolean
    get() = step != SettleStep.IDLE && step != SettleStep.DONE
}

/**
 * Sends a user's answer on a funded USDC booking (#560).
 *
 * The renter's "Satisfied" and the lender's "Refund" move the money: the user's wallet sends
 * `RentalEscrow.release` or `refund` (contracts/src/RentalEscrow.sol), then `syncEscrow` mirrors
 * the escrow as RELEASED or REFUNDED on the booking. The other two answers move nothing: they are
 * queued on the booking through [BookingRepository], offline too, and a later refusal shows as an
 * error.
 *
 * @param receipts reads whether the sent transaction was mined, before `syncEscrow` is asked.
 */
class EscrowSettleViewModel(
    private val walletConnection: WalletConnection,
    private val profileRepository: ProfileRepository,
    private val escrowSync: EscrowSyncRepository,
    private val bookingRepository: BookingRepository,
    private val connectivity: ConnectivityRepository,
    private val receipts: TransactionReceipts,
    private val walletTimeout: Duration = 3.minutes,
    private val confirmDelay: Duration = 2.seconds,
) : ViewModel() {

  private val _uiState = MutableStateFlow(EscrowSettleUiState())
  val uiState: StateFlow<EscrowSettleUiState> = _uiState.asStateFlow()

  /**
   * Sends [answer] on [booking], or retries it. Ignored while another answer runs, or when the
   * booking can't take it (not funded any more, already answered). Once its transaction was sent, a
   * retry only reads the escrow again.
   */
  fun answer(booking: Booking, answer: EscrowAnswer) {
    val current = _uiState.value
    if (current.isBusy || !booking.accepts(answer)) return
    val sentHash =
        current.txHash.takeIf { current.bookingId == booking.id && current.answer == answer }
    _uiState.value = EscrowSettleUiState(booking.id, answer, SettleStep.CHECKING, txHash = sentHash)
    viewModelScope.launch {
      when {
        !answer.isOnchain -> save(booking.id, answer)
        !connectivity.isOnline.value -> stop<Unit>(PayError.OFFLINE)
        sentHash != null -> confirm(booking.id, answer, sentHash)
        else -> settle(booking, answer)
      }
    }
  }

  /** Hides the error. */
  fun dismissError() {
    _uiState.update { it.copy(error = null) }
  }

  /** Queues a Firestore answer; a later refusal from the server ends it with the reason. */
  private suspend fun save(id: String, answer: EscrowAnswer) {
    // The server may refuse long after: only the answer it was for shows the error. Another answer
    // started since, on this booking or another, keeps running with its own state.
    fun failed(e: Exception) {
      _uiState.update {
        if (it.bookingId == id && it.answer == answer) {
          it.copy(step = SettleStep.IDLE, error = errorOf(e))
        } else {
          it
        }
      }
    }
    try {
      if (answer == EscrowAnswer.RENTER_REFUND) bookingRepository.requestRefund(id, ::failed)
      else bookingRepository.confirmSatisfied(id, ::failed)
      // Queued: done for the user even offline, as the handover steps are.
      _uiState.update { if (it.error == null) it.copy(step = SettleStep.DONE) else it }
    } catch (e: Exception) {
      if (e is CancellationException) throw e
      failed(e)
    }
  }

  private suspend fun settle(booking: Booking, answer: EscrowAnswer) {
    val call = callFor(booking, answer) ?: return
    // Settled already, by this user before the app closed or by the other party: nothing to send.
    val onchain =
        escrowSync.sync(booking.id, null).getOrElse {
          stop<Unit>(errorOf(it))
          return
        }
    when (onchain?.state) {
      EscrowState.FUNDED -> Unit
      // The booking says funded, but the escrow holds nothing for it: no money can move.
      null -> {
        stop<Unit>(PayError.FAILED)
        return
      }
      else -> {
        _uiState.update { it.copy(step = SettleStep.DONE) }
        return
      }
    }
    _uiState.update { it.copy(step = SettleStep.SENDING) }
    val hash =
        walletConnection.sendWithin(walletTimeout, call).getOrElse {
          stop<Unit>(errorOf(it))
          return
        }
    _uiState.update { it.copy(txHash = hash) }
    confirm(booking.id, answer, hash)
  }

  /**
   * The transaction for an onchain [answer], once the connected wallet is the user's saved one, or
   * null after stopping with the reason. The escrow only takes `release` from the renter who paid
   * and `refund` from its lender: both are the profiles' wallets, locked while funded (#572).
   */
  private suspend fun callFor(booking: Booking, answer: EscrowAnswer): EvmCall? {
    val connected = walletConnection.address.value ?: return stop(PayError.NO_WALLET)
    val (renterWallet, lenderWallet) =
        try {
          profileRepository.observeProfile(booking.renterUid).first()?.walletAddress to
              profileRepository.observeProfile(booking.lenderUid).first()?.walletAddress
        } catch (e: Exception) {
          if (e is CancellationException) throw e
          return stop(errorOf(e))
        }
    val renter = answer == EscrowAnswer.RENTER_SATISFIED
    // Addresses compare without case: wallets give checksummed or lowercase ones.
    if (!connected.equals(if (renter) renterWallet else lenderWallet, ignoreCase = true)) {
      return stop(PayError.WALLET_NOT_SAVED)
    }
    if (renter) return EscrowCalls.release(EscrowConfig.ESCROW_ADDRESS, booking.id)
    // Can't happen while funded, since the renter's wallet is locked; refused rather than sent.
    renterWallet ?: return stop(PayError.FAILED)
    return EscrowCalls.refund(EscrowConfig.ESCROW_ADDRESS, booking.id, renterWallet)
  }

  /**
   * Waits for [hash] to be mined, then reads the escrow until it shows the money paid out as
   * [answer] says. A reverted transaction moved nothing: its hash is forgotten so Retry sends it
   * again.
   */
  private suspend fun confirm(bookingId: String, answer: EscrowAnswer, hash: String) {
    _uiState.update { it.copy(step = SettleStep.CONFIRMING) }
    val unmined =
        receipts.awaitMined(hash, MINED_ATTEMPTS, confirmDelay, notMined = PayError.NOT_CONFIRMED)
    if (unmined != null) {
      if (unmined == PayError.WALLET_FAILED) _uiState.update { it.copy(txHash = null) }
      stop<Unit>(unmined)
      return
    }
    val expected =
        if (answer == EscrowAnswer.RENTER_SATISFIED) EscrowState.RELEASED else EscrowState.REFUNDED
    val error =
        escrowSync.awaitEscrow(bookingId, hash, CONFIRM_ATTEMPTS, confirmDelay) {
          it?.state == expected
        }
    if (error == null) _uiState.update { it.copy(step = SettleStep.DONE) } else stop<Unit>(error)
  }

  /** Ends the answer with [error]; returns null so callers can `?: return stop(...)`. */
  private fun <T> stop(error: PayError): T? {
    _uiState.update { it.copy(step = SettleStep.IDLE, error = error) }
    return null
  }

  internal companion object {
    /** Reads of a sent transaction before saying it isn't confirmed yet (see awaitEscrow). */
    const val CONFIRM_ATTEMPTS = 3

    /** Reads of a sent transaction's receipt before giving up (see awaitMined). */
    const val MINED_ATTEMPTS = 10

    /**
     * Whether [answer] can be given on this booking now, as the booking card offers it: the
     * renter's "Refund" and the lender's "Satisfied" by `Booking`'s rules, and the money answers
     * while the escrow holds the money.
     */
    fun Booking.accepts(answer: EscrowAnswer): Boolean =
        when (answer) {
          EscrowAnswer.RENTER_REFUND -> canRequestRefund
          EscrowAnswer.LENDER_SATISFIED -> canConfirmSatisfied
          EscrowAnswer.RENTER_SATISFIED,
          EscrowAnswer.LENDER_REFUND -> isFunded
        }
  }
}
