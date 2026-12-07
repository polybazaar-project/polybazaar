// Co-authored-by: Copilot (Auto)
// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.booking.model

import com.android.polybazaar.error.model.AppError
import kotlinx.coroutines.flow.Flow

/** Bookings and the IDs whose local writes have not yet been acknowledged by the server. */
data class ObservedBookings(
    val bookings: List<Booking>,
    val pendingIds: Set<String> = emptySet(),
    val checkingConfirmationIds: Set<String> = emptySet(),
    val confirmationFailures: Map<String, RecoveredConfirmationFailure> = emptyMap(),
)

/**
 * A confirmation the server refused, found again in the journal. [note] is the refused damage
 * report's note (#32), so the lender can send it again without typing it; null for other actions.
 */
data class RecoveredConfirmationFailure(
    val action: ConfirmationAction,
    val error: AppError,
    val note: String? = null,
)

interface BookingRepository {
  /**
   * Queues a booking request without waiting for server confirmation. Firestore may later reject
   * the write and report the failure through [onWriteFailure].
   *
   * @param onWriteFailure receives a write failure that arrives after local queuing.
   */
  suspend fun requestBooking(
      booking: Booking,
      onWriteFailure: (Exception) -> Unit = {},
  )

  /** Returns bookings for this listing owned by the signed-in lender. */
  suspend fun getBookingsForListing(listingId: String): List<Booking>

  /** Returns the bookings of all the listings of the signed-in lender, in any status. */
  suspend fun getBookingsForLender(): List<Booking>

  /** Returns bookings made by the signed-in renter. */
  suspend fun getBookingsForRenter(): List<Booking>

  /** Observes the lender's bookings for a listing, including local pending-write changes. */
  fun observeBookingsForListing(listingId: String): Flow<ObservedBookings>

  /** Observes the renter's bookings, including local pending-write changes. */
  fun observeBookingsForRenter(): Flow<ObservedBookings>

  /**
   * Returns the bookings the signed-in renter made on the listing [listingId], in any status
   * (#401). Other renters' bookings are not read: the rules only let a renter read their own.
   */
  suspend fun getRenterBookingsForListing(listingId: String): List<Booking>

  /**
   * Queues the cancellation of [booking] without waiting for server confirmation; offline, the
   * write stays queued until the connection returns. Cancelling a confirmed booking gives its days
   * back to the listing in the same write (#399), whoever cancels it; on a listing deleted since,
   * or recreated under its id by someone else, only its status changes. If the server later rejects
   * it, for example because the booking is no longer requested or confirmed, the failure reaches
   * [onWriteFailure].
   *
   * @param booking the booking as last read: its status decides whether days are given back.
   * @param onWriteFailure receives a write failure that arrives after local queuing.
   */
  suspend fun cancelBooking(booking: Booking, onWriteFailure: (Exception) -> Unit = {})

  /**
   * Queues the renter's withdrawal of their own request, which deletes it (#400), without waiting
   * for server confirmation; offline, the delete stays queued until the connection returns. If the
   * server later refuses it, for example because the lender answered the request meanwhile, the
   * failure reaches [onWriteFailure].
   *
   * @param onWriteFailure receives a write failure that arrives after local queuing.
   */
  suspend fun withdrawBooking(id: String, onWriteFailure: (Exception) -> Unit = {})

  /**
   * Queues the lender's decline of a request on one of their listings, without waiting for server
   * confirmation; offline, the write stays queued until the connection returns. The request becomes
   * [BookingStatus.DECLINED]. If the server later rejects it, for example because the request was
   * answered or withdrawn meanwhile, the failure reaches [onWriteFailure].
   *
   * @param onWriteFailure receives a write failure that arrives after local queuing.
   */
  suspend fun declineBooking(id: String, onWriteFailure: (Exception) -> Unit = {})

  /**
   * Queues one confirmation without waiting for server acknowledgement. Only confirmed bookings can
   * advance: the lender notifies handover, the renter confirms it, the renter notifies return, and
   * the lender confirms it. Rejections are reported through [onWriteFailure].
   */
  suspend fun notifyHandover(id: String, onWriteFailure: (Exception) -> Unit = {})

  /** Queues the renter's handover confirmation. */
  suspend fun confirmHandover(id: String, onWriteFailure: (Exception) -> Unit = {})

  /** Queues the renter's return notification. */
  suspend fun notifyReturn(id: String, onWriteFailure: (Exception) -> Unit = {})

  /** Queues the lender's return confirmation. */
  suspend fun confirmReturn(id: String, onWriteFailure: (Exception) -> Unit = {})

  /**
   * Queues the renter's "Refund" on a funded USDC booking (#560), without waiting for the server.
   * It moves no money: with the lender's "Satisfied" it makes a dispute for the admins (#561). The
   * rules refuse it unless the escrow holds the money; the failure reaches [onWriteFailure].
   */
  suspend fun requestRefund(id: String, onWriteFailure: (Exception) -> Unit = {})

  /**
   * Queues the lender's "Satisfied" after the return of a funded USDC booking (#560). It moves no
   * money: the renter's "Satisfied" releases it (`RentalEscrow.release`).
   */
  suspend fun confirmSatisfied(id: String, onWriteFailure: (Exception) -> Unit = {})

  /**
   * Queues the lender's damage report on [booking] (#32), which also confirms the return: one
   * write, so the return is never closed without the claim or the other way round. Claims
   * [Booking.agreedCompensation] with [note], trimmed. Requires [Booking.canReportDamage] and a
   * note [DamageClaimRules.isValidNote] accepts.
   */
  suspend fun reportDamage(
      booking: Booking,
      note: String,
      onWriteFailure: (Exception) -> Unit = {},
  )

  /** Dismisses a confirmation failure which can no longer be retried. */
  suspend fun dismissConfirmationFailure(id: String)

  /**
   * Accepts [booking], a request on one of the signed-in lender's listings, in a single
   * transaction: it becomes [BookingStatus.CONFIRMED], its days move from the listing's available
   * days to its booked days so no one can request or offer them again (#399), and every other
   * request on the listing that asks for one of those days and is still waiting becomes
   * [BookingStatus.DECLINED]. Requests for other days, and those answered or cancelled meanwhile,
   * stay as they are.
   *
   * Requests withdrawn meanwhile are skipped. Needs a connection. Fails with
   * [BookingWithdrawnException] when [booking] itself was withdrawn, when nobody is signed in, or
   * when Firestore cannot answer or refuses the write: for example when [booking] was already
   * answered, or one of its days was taken by another request accepted first.
   */
  suspend fun acceptBooking(booking: Booking)
}
