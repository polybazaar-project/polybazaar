// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.booking.viewmodel

import com.android.polybazaar.booking.model.EscrowPayment
import com.android.polybazaar.booking.model.EscrowSyncRepository
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.model.toAppError
import com.android.polybazaar.wallet.model.EvmCall
import com.android.polybazaar.wallet.model.NoWalletException
import com.android.polybazaar.wallet.model.ReceiptStatus
import com.android.polybazaar.wallet.model.TransactionReceipts
import com.android.polybazaar.wallet.model.WalletConnection
import com.android.polybazaar.wallet.model.WalletRequestException
import kotlin.time.Duration
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/*
 * The two halves of every escrow transaction a user sends from their wallet, shared by paying
 * (#559) and settling (#560): the wallet sends it, then `syncEscrow` reads the escrow until the
 * booking shows the result.
 */

/** Why an escrow transaction stopped: [error] says what to show. */
internal class EscrowStop(val error: PayError) : Exception(error.name)

/**
 * Has the wallet send [call], waiting at most [timeout] for the user to answer in their wallet app.
 * Returns the transaction hash, or fails with an [EscrowStop].
 */
internal suspend fun WalletConnection.sendWithin(timeout: Duration, call: EvmCall): Result<String> {
  // withTimeoutOrNull, not withTimeout: its TimeoutCancellationException would look like the
  // screen closing, and callers rethrow cancellations.
  val result =
      withTimeoutOrNull(timeout) { sendTransaction(call) }
          ?: return Result.failure(EscrowStop(PayError.TIMED_OUT))
  return result.recoverCatching { throw EscrowStop(walletErrorOf(it)) }
}

/**
 * Waits for the transaction [hash] to be mined, reading its receipt up to [attempts] times [pause]
 * apart. Returns null once it succeeded, or why it stopped: [notMined] when it never was,
 * `WALLET_FAILED` when it reverted (the only way this returns it), and offline or failed when the
 * receipt can't be read. `syncEscrow` refuses a hash with no receipt yet (`checkReceipt`), so every
 * transaction is waited for before it is asked (review of #704).
 */
internal suspend fun TransactionReceipts.awaitMined(
    hash: String,
    attempts: Int,
    pause: Duration,
    notMined: PayError,
): PayError? {
  repeat(attempts) { attempt ->
    if (attempt > 0) delay(pause)
    val receipt =
        status(hash).getOrElse {
          return errorOf(it)
        }
    when (receipt) {
      ReceiptStatus.SUCCEEDED -> return null
      ReceiptStatus.REVERTED -> return PayError.WALLET_FAILED
      ReceiptStatus.PENDING -> Unit
    }
  }
  return notMined
}

/**
 * Asks `syncEscrow` to read [bookingId]'s escrow after [txHash], up to [attempts] times [pause]
 * apart, until [isDone] accepts what it read: Arc confirms in about a second, so a few reads cover
 * a transaction not mined yet. Returns null once done, or why it stopped.
 */
internal suspend fun EscrowSyncRepository.awaitEscrow(
    bookingId: String,
    txHash: String,
    attempts: Int,
    pause: Duration,
    isDone: (EscrowPayment?) -> Boolean,
): PayError? {
  repeat(attempts) { attempt ->
    if (attempt > 0) delay(pause)
    val payment =
        sync(bookingId, txHash).getOrElse {
          return errorOf(it)
        }
    if (isDone(payment)) return null
  }
  return PayError.NOT_CONFIRMED
}

/** The reason for a failure that didn't come from the wallet. */
internal fun errorOf(failure: Throwable): PayError =
    when {
      failure is EscrowStop -> failure.error
      failure.toAppError() == AppError.NETWORK -> PayError.OFFLINE
      else -> PayError.FAILED
    }

/** The reason for a wallet's failure: refused by the user, or anything else it said. */
internal fun walletErrorOf(failure: Throwable): PayError =
    when {
      failure is NoWalletException -> PayError.NO_WALLET
      failure is WalletRequestException && failure.isRefusedByUser -> PayError.REFUSED
      else -> PayError.WALLET_FAILED
    }
