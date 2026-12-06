// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.wallet.model

import com.google.firebase.Firebase
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.firestore
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.tasks.await

/** A [WalletRepository] on the user's Firestore profile. */
class FirebaseWalletRepository(private val firestore: FirebaseFirestore = Firebase.firestore) :
    WalletRepository {

  override suspend fun saveWalletAddress(uid: String, address: String?): Result<Unit> =
      try {
        require(address == null || WalletAddress.isValid(address)) { "Not a wallet address" }
        if (hasFundedBooking(uid)) throw WalletLockedException()
        // update, not set: the profile exists since sign-up, and set would need the username too.
        val value: Any = address ?: FieldValue.delete()
        firestore.collection(USERS).document(uid).update(WALLET_ADDRESS, value).await()
        Result.success(Unit)
      } catch (e: Exception) {
        if (e is CancellationException) throw e
        Result.failure(e)
      }

  /**
   * Whether a booking of [uid], as renter or lender, has USDC in the escrow.
   *
   * The escrow pays the wallets it recorded at deposit, and `syncEscrow` checks them against the
   * profiles: a wallet changed mid-rental would make it refuse the payment. Read from the server,
   * since the cache may not hold every booking: offline, saving fails instead of guessing.
   */
  private suspend fun hasFundedBooking(uid: String): Boolean =
      listOf(RENTER_UID, LENDER_UID).any { party ->
        !firestore
            .collection(BOOKINGS)
            .whereEqualTo(party, uid)
            .whereEqualTo(PAYMENT_STATE, FUNDED)
            .limit(1)
            .get(Source.SERVER)
            .await()
            .isEmpty
      }

  private companion object {
    const val USERS = "users"
    const val BOOKINGS = "bookings"
    const val WALLET_ADDRESS = "walletAddress"
    const val RENTER_UID = "renterUid"
    const val LENDER_UID = "lenderUid"
    // The mirror of the escrow that only the Cloud Functions write (#559).
    const val PAYMENT_STATE = "payment.state"
    const val FUNDED = "FUNDED"
  }
}
