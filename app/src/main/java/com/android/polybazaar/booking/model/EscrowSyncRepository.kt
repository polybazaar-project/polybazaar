// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.booking.model

import com.google.firebase.functions.FirebaseFunctions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

/**
 * Brings a USDC booking's `payment` up to date with its escrow onchain (#559), through the
 * `syncEscrow` Cloud Function (`functions/index.js`, #566). Only the function writes `payment`
 * (firestore.rules): the app never trusts its own idea of what was paid.
 */
fun interface EscrowSyncRepository {

  /**
   * Has [bookingId]'s escrow read onchain and stored on the booking, after the transaction [txHash]
   * the user's wallet just sent (deposit, release or refund), or as a refresh when null.
   *
   * Returns the payment now stored, or null when nothing was deposited yet. Fails with the
   * function's error: offline or a refusal, such as a transaction that isn't about this booking or
   * one with no receipt yet, so wait for [txHash] to be mined before calling it.
   */
  suspend fun sync(bookingId: String, txHash: String?): Result<EscrowPayment?>
}

/** [EscrowSyncRepository] through Firebase's callable functions. */
class FirebaseEscrowSyncRepository(
    // europe-west1, where functions/index.js deploys every function (setGlobalOptions).
    private val functions: FirebaseFunctions = FirebaseFunctions.getInstance(REGION),
) : EscrowSyncRepository {

  override suspend fun sync(bookingId: String, txHash: String?): Result<EscrowPayment?> =
      try {
        val request = buildMap {
          put("bookingId", bookingId)
          if (txHash != null) put("txHash", txHash)
        }
        val answer = functions.getHttpsCallable(SYNC_ESCROW).call(request).await()
        // The same {state, amount, txHash} map the function stores on the booking.
        Result.success(escrowPayment(answer.getData()))
      } catch (e: Exception) {
        if (e is CancellationException) throw e
        Result.failure(e)
      }

  internal companion object {
    const val REGION = "europe-west1"
    const val SYNC_ESCROW = "syncEscrow"
  }
}
