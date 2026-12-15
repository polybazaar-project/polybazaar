// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.wallet.model

import com.google.firebase.Firebase
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.firestore
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.tasks.await

/**
 * A [WalletRepository] on the user's Firestore profile. Firestore is only reached on the first save
 * or read: the app builds this repository on every composition, including in tests where Firebase
 * isn't set up.
 */
class FirebaseWalletRepository(
    firestore: () -> FirebaseFirestore = { Firebase.firestore },
    private val today: () -> LocalDate = { LocalDate.now(ZoneOffset.UTC) },
) : WalletRepository {

  private val firestore by lazy(firestore)

  override suspend fun saveWalletAddress(uid: String, address: String?): Result<Unit> =
      try {
        require(address == null || WalletAddress.isValid(address)) { "Not a wallet address" }
        if (hasFundedBooking(uid) || (hasSavedWallet(uid) && awaitsDeposit(uid))) {
          throw WalletLockedException()
        }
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

  override suspend fun savedWalletAddress(uid: String): Result<String?> =
      try {
        Result.success(readSavedWallet(uid))
      } catch (e: Exception) {
        if (e is CancellationException) throw e
        Result.failure(e)
      }

  /** [uid]'s `walletAddress`, read from the server: the cache may be older than another phone's. */
  private suspend fun readSavedWallet(uid: String): String? =
      firestore.collection(USERS).document(uid).get(Source.SERVER).await().getString(WALLET_ADDRESS)

  /**
   * Whether [uid]'s profile already names a wallet, read from the server like the bookings.
   *
   * Without one, no deposit can be waiting for `syncEscrow`: paying needs the renter's and the
   * lender's saved wallets (`EscrowPaymentViewModel`). So a first wallet is never locked by an
   * accepted booking, or a renter whose USDC booking was accepted before they connected a wallet
   * could never pay it.
   */
  private suspend fun hasSavedWallet(uid: String): Boolean = readSavedWallet(uid) != null

  /**
   * Whether a booking of [uid] is accepted, paid in USDC, has a day still to come (UTC [today]) and
   * has no payment recorded yet. The renter may already have deposited: the escrow is keyed by the
   * renter's wallet, and `syncEscrow` only marks the booking FUNDED once it runs. If the app is
   * killed in between, a wallet changed meanwhile would make the deposit unfindable (see the review
   * of #572). Equality filters only, so no composite index; the few accepted bookings are filtered
   * here.
   */
  private suspend fun awaitsDeposit(uid: String): Boolean =
      listOf(RENTER_UID, LENDER_UID).any { party ->
        firestore
            .collection(BOOKINGS)
            .whereEqualTo(party, uid)
            .whereEqualTo(PAYMENT_METHOD, USDC)
            .whereEqualTo(STATUS, CONFIRMED)
            .get(Source.SERVER)
            .await()
            .documents
            // A booking whose days are all past was never paid and never will be: it no longer
            // locks, or a renter who didn't show up would freeze both wallets (review of #572).
            .any { !it.contains(PAYMENT) && !isPast(it) }
      }

  /** Whether every day of [booking] (epoch days in `days`) is before [today]. */
  private fun isPast(booking: DocumentSnapshot): Boolean {
    val days = (booking.get(DAYS) as? List<*>)?.filterIsInstance<Number>().orEmpty()
    val todayEpoch = today().toEpochDay()
    // A booking without readable days is kept locked rather than guessed finished.
    return days.isNotEmpty() && days.all { it.toLong() < todayEpoch }
  }

  private companion object {
    const val USERS = "users"
    const val DAYS = "days"
    const val BOOKINGS = "bookings"
    const val WALLET_ADDRESS = "walletAddress"
    const val RENTER_UID = "renterUid"
    const val LENDER_UID = "lenderUid"
    // The mirror of the escrow that only the Cloud Functions write (#559).
    const val PAYMENT_STATE = "payment.state"
    const val FUNDED = "FUNDED"
    const val PAYMENT = "payment"
    const val PAYMENT_METHOD = "paymentMethod"
    const val USDC = "USDC"
    const val STATUS = "status"
    const val CONFIRMED = "CONFIRMED"
  }
}
