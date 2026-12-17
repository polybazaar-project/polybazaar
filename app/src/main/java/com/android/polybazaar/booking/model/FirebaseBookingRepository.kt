// Co-authored-by: Copilot (Auto)
// Co-authored-by: Copilot (GPT-5.6 Terra)
// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.booking.model

import android.util.Log
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.model.toAppError
import com.google.android.gms.tasks.Task
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import java.time.DateTimeException
import java.time.LocalDate
import java.util.UUID
import java.util.concurrent.Executor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class FirebaseBookingRepository(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
    private val journal: ConfirmationJournal,
    /** The current day, to leave finished requests alone when accepting. */
    private val today: () -> LocalDate = LocalDate::now,
    private val logWriteFailure: (Exception) -> Unit = {
      Log.e("BookingRepository", "Booking write failed", it)
    },
) : BookingRepository {
  private val journalScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  override suspend fun requestBooking(
      booking: Booking,
      onWriteFailure: (Exception) -> Unit,
  ) {
    val renterUid = signedInUid("Sign in to request a booking")
    require(booking.status == BookingStatus.REQUESTED) { "A new booking must be requested" }
    require(booking.days.isNotEmpty()) { "A booking needs at least one day" }
    firestore
        .collection(BOOKINGS)
        .document()
        .set(
            buildMap {
              put("listingId", booking.listingId)
              put("renterUid", renterUid)
              put("lenderUid", booking.lenderUid)
              // Earliest first: the rules check that the first day is not in the past.
              put(DAYS, booking.days.sorted().map { it.toEpochDay() })
              put(STATUS, booking.status.name)
              // Items only; the rules check it is the listing's refund value (#32).
              booking.agreedCompensation?.let { put(AGREED_COMPENSATION, it) }
              // Always written, cash included, so each booking says how it is paid (#557).
              put(PAYMENT_METHOD, booking.paymentMethod.name)
              // USDC only; the rules check it is the listing's price (#557).
              booking.agreedPrice?.let { put(AGREED_PRICE, it) }
              // Services only; the rules check it is from 1 to MAX_HOURS_PER_DAY (#692).
              booking.hoursPerDay?.let { put(HOURS_PER_DAY, it) }
            }
        )
        .addOnFailureListener(Executor { it.run() }) {
          logWriteFailure(it)
          onWriteFailure(it)
        }
  }

  override suspend fun getBookingsForListing(listingId: String): List<Booking> {
    val uid = signedInUid(SIGN_IN_TO_READ_BOOKINGS)
    return firestore
        .collection(BOOKINGS)
        .whereEqualTo("listingId", listingId)
        .whereEqualTo("lenderUid", uid)
        .get()
        .await()
        .documents
        .map { it.toBooking() }
  }

  override suspend fun getBookingsForLender(): List<Booking> {
    val uid = signedInUid(SIGN_IN_TO_READ_BOOKINGS)
    // The rules let a lender read the bookings that name them, so the query passes as a whole.
    return firestore
        .collection(BOOKINGS)
        .whereEqualTo("lenderUid", uid)
        .get()
        .await()
        .documents
        .map { it.toBooking() }
  }

  override suspend fun getBookingsForRenter(): List<Booking> {
    val uid = signedInUid(SIGN_IN_TO_READ_BOOKINGS)
    return firestore
        .collection(BOOKINGS)
        .whereEqualTo("renterUid", uid)
        .get()
        .await()
        .documents
        .map { it.toBooking() }
  }

  override fun observeBookingsForListing(listingId: String): Flow<ObservedBookings> =
      observeBookings {
        val uid = signedInUid(SIGN_IN_TO_READ_BOOKINGS)
        firestore
            .collection(BOOKINGS)
            .whereEqualTo("listingId", listingId)
            .whereEqualTo("lenderUid", uid)
      }

  override fun observeBookingsForRenter(): Flow<ObservedBookings> = observeBookings {
    val uid = signedInUid(SIGN_IN_TO_READ_BOOKINGS)
    firestore.collection(BOOKINGS).whereEqualTo("renterUid", uid)
  }

  private data class BookingSnapshot(val observed: ObservedBookings, val fromCache: Boolean)

  private fun observeBookings(query: () -> Query): Flow<ObservedBookings> {
    val uid = signedInUid(SIGN_IN_TO_READ_BOOKINGS)
    val recovered =
        journal.attempts.value
            .filter { it.uid == uid && it.token !in journal.activeTokens.value }
            .map { it.token }
            .toSet()
    return combine(observeSnapshots(query), journal.attempts, journal.activeTokens) {
        snapshot,
        attempts,
        activeTokens ->
      val observed = snapshot.observed
      val relevant = attempts.filter { attempt ->
        attempt.uid == uid && observed.bookings.any { it.id == attempt.bookingId }
      }
      reconcileConfirmations(snapshot, relevant, recovered)
      val current =
          journal.attempts.value.filter { attempt ->
            attempt.uid == uid && observed.bookings.any { it.id == attempt.bookingId }
          }
      observed.copy(
          checkingConfirmationIds =
              current
                  .filter {
                    (it.error == null || it.token in activeTokens) &&
                        it.bookingId !in observed.pendingIds
                  }
                  .mapTo(mutableSetOf()) { it.bookingId },
          confirmationFailures =
              current
                  .mapNotNull { attempt ->
                    attempt.error
                        ?.takeIf { attempt.token !in activeTokens }
                        ?.let {
                          attempt.bookingId to
                              RecoveredConfirmationFailure(attempt.action, it, attempt.note)
                        }
                  }
                  .toMap(),
      )
    }
  }

  private suspend fun reconcileConfirmations(
      snapshot: BookingSnapshot,
      attempts: List<ConfirmationAttempt>,
      recovered: Set<String>,
  ) {
    if (snapshot.fromCache) return
    for (attempt in attempts) {
      val booking = snapshot.observed.bookings.first { it.id == attempt.bookingId }
      if (booking.id in snapshot.observed.pendingIds) continue
      if (attempt.action.isRecorded(booking)) journal.remove(attempt.token)
      else if (attempt.error == null && attempt.token in recovered) {
        journal.fail(attempt.token, AppError.CONFIRMATION_NOT_SAVED)
      }
    }
  }

  private fun observeSnapshots(query: () -> Query): Flow<BookingSnapshot> = callbackFlow {
    val listener =
        query().addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
          when {
            error != null -> close(error)
            snapshot == null -> close(IllegalStateException("Booking snapshot was null"))
            else -> {
              try {
                val documents = snapshot.documents
                trySend(
                    BookingSnapshot(
                        observed =
                            ObservedBookings(
                                bookings = documents.map { it.toBooking() },
                                pendingIds =
                                    documents
                                        .filter { it.metadata.hasPendingWrites() }
                                        .mapTo(mutableSetOf()) { it.id },
                            ),
                        fromCache = snapshot.metadata.isFromCache,
                    )
                )
              } catch (exception: Exception) {
                close(exception)
              }
            }
          }
        }
    awaitClose { listener.remove() }
  }

  override suspend fun getRenterBookingsForListing(listingId: String): List<Booking> {
    val uid = signedInUid("Sign in to read bookings")
    // Both equalities: the renter's own bookings, which the rules let them read, on this listing.
    return firestore
        .collection(BOOKINGS)
        .whereEqualTo("renterUid", uid)
        .whereEqualTo("listingId", listingId)
        .get()
        .await()
        .documents
        .map { it.toBooking() }
  }

  override suspend fun cancelBooking(booking: Booking, onWriteFailure: (Exception) -> Unit) {
    signedInUid("Sign in to cancel a booking")
    if (booking.status != BookingStatus.CONFIRMED) {
      queueStatus(booking.id, BookingStatus.CANCELLED, onWriteFailure)
      return
    }
    // A confirmed booking holds days on its listing: they go back to the available ones in the same
    // write, which the rules require. A batch, not a transaction, so that it also queues offline.
    val days = booking.days.map { it.toEpochDay() }.toTypedArray()
    firestore
        .batch()
        .update(
            firestore.collection(BOOKINGS).document(booking.id),
            STATUS,
            BookingStatus.CANCELLED.name,
        )
        .update(
            firestore.collection(LISTINGS).document(booking.listingId),
            mapOf(
                AVAILABLE_DATES to FieldValue.arrayUnion(*days),
                BOOKED_DATES to FieldValue.arrayRemove(*days),
                BOOKING_ID to booking.id,
            ),
        )
        .commit()
        .addOnFailureListener(Executor { it.run() }) {
          if ((it as? FirebaseFirestoreException)?.code in STATUS_ONLY_CANCEL_CODES) {
            // The listing was deleted, or recreated under its id by someone else, so it has no
            // days to give back; or the other party cancelled first. The rules then let the status
            // change alone, and refuse it otherwise: that refusal is the one reported.
            queueStatus(booking.id, BookingStatus.CANCELLED, onWriteFailure)
          } else {
            logWriteFailure(it)
            onWriteFailure(it)
          }
        }
  }

  override suspend fun withdrawBooking(id: String, onWriteFailure: (Exception) -> Unit) {
    signedInUid("Sign in to withdraw a request")
    firestore.collection(BOOKINGS).document(id).delete().addOnFailureListener(
        Executor { it.run() }
    ) {
      logWriteFailure(it)
      onWriteFailure(it)
    }
  }

  override suspend fun declineBooking(id: String, onWriteFailure: (Exception) -> Unit) {
    signedInUid("Sign in to decline a request")
    queueStatus(id, BookingStatus.DECLINED, onWriteFailure)
  }

  override suspend fun requestRefund(id: String, onWriteFailure: (Exception) -> Unit) {
    signedInUid("Sign in to ask for a refund")
    queueField(id, RENTER_REFUND_REQUESTED, true, onWriteFailure)
  }

  override suspend fun confirmSatisfied(id: String, onWriteFailure: (Exception) -> Unit) {
    signedInUid("Sign in to confirm the rental")
    queueField(id, LENDER_SATISFIED, true, onWriteFailure)
  }

  /** Queues [status] on the booking [id], reporting a later rejection to [onWriteFailure]. */
  private fun queueStatus(
      id: String,
      status: BookingStatus,
      onWriteFailure: (Exception) -> Unit,
  ) = queueField(id, STATUS, status.name, onWriteFailure)

  /** Queues one [field] of the booking [id], reporting a later rejection to [onWriteFailure]. */
  private fun queueField(
      id: String,
      field: String,
      value: Any,
      onWriteFailure: (Exception) -> Unit,
  ) {
    firestore.collection(BOOKINGS).document(id).update(field, value).addOnFailureListener(
        Executor { it.run() }
    ) {
      logWriteFailure(it)
      onWriteFailure(it)
    }
  }

  override suspend fun notifyHandover(id: String, onWriteFailure: (Exception) -> Unit) =
      queueConfirmation(
          id,
          ConfirmationAction.NOTIFY_HANDOVER,
          LENDER_HANDOVER_CONFIRMED,
          onWriteFailure,
      )

  override suspend fun confirmHandover(id: String, onWriteFailure: (Exception) -> Unit) =
      queueConfirmation(
          id,
          ConfirmationAction.CONFIRM_HANDOVER,
          RENTER_HANDOVER_CONFIRMED,
          onWriteFailure,
      )

  override suspend fun notifyReturn(id: String, onWriteFailure: (Exception) -> Unit) =
      queueConfirmation(
          id,
          ConfirmationAction.NOTIFY_RETURN,
          RENTER_RETURN_CONFIRMED,
          onWriteFailure,
      )

  override suspend fun confirmReturn(id: String, onWriteFailure: (Exception) -> Unit) =
      queueConfirmation(
          id,
          ConfirmationAction.CONFIRM_RETURN,
          LENDER_RETURN_CONFIRMED,
          onWriteFailure,
      )

  override suspend fun reportDamage(
      booking: Booking,
      note: String,
      onWriteFailure: (Exception) -> Unit,
  ) {
    require(booking.canReportDamage()) { "Damage can only be reported when the item comes back" }
    require(DamageClaimRules.isValidNote(note)) { "A damage report needs a note" }
    val amount = checkNotNull(booking.agreedCompensation)
    queueConfirmation(
        booking.id,
        ConfirmationAction.REPORT_DAMAGE,
        mapOf(
            DAMAGE_CLAIM to
                mapOf(
                    CLAIM_AMOUNT to amount,
                    CLAIM_NOTE to note.trim(),
                    // The server's time, which the rules check, not the phone's.
                    CLAIM_REPORTED_AT to FieldValue.serverTimestamp(),
                ),
            // Closes the return in the same write: the rules accept the two only together.
            LENDER_RETURN_CONFIRMED to true,
        ),
        onWriteFailure,
        note = note.trim(),
    )
  }

  private suspend fun queueConfirmation(
      id: String,
      action: ConfirmationAction,
      field: String,
      onWriteFailure: (Exception) -> Unit,
  ) = queueConfirmation(id, action, onWriteFailure) { it.update(field, true) }

  private suspend fun queueConfirmation(
      id: String,
      action: ConfirmationAction,
      fields: Map<String, Any>,
      onWriteFailure: (Exception) -> Unit,
      note: String? = null,
  ) = queueConfirmation(id, action, onWriteFailure, note) { it.update(fields) }

  /**
   * Runs [update] on booking [id] for [action], through the journal: offline the write is queued
   * and a failure is kept so the user can retry, as for every confirmation.
   */
  private suspend fun queueConfirmation(
      id: String,
      action: ConfirmationAction,
      onWriteFailure: (Exception) -> Unit,
      note: String? = null,
      update: (DocumentReference) -> Task<Void>,
  ) {
    val uid = signedInUid("Sign in to confirm a booking")
    val attempt = ConfirmationAttempt(uid, id, action, UUID.randomUUID().toString(), note = note)
    journal.put(attempt)
    try {
      val write = update(firestore.collection(BOOKINGS).document(id))
      write.addOnSuccessListener(Executor { it.run() }) { journal.finish(attempt.token) }
      write.addOnFailureListener(Executor { it.run() }) { failure ->
        logWriteFailure(failure)
        journalScope.launch {
          try {
            journal.fail(attempt.token, failure.toAppError())
          } catch (exception: Exception) {
            logWriteFailure(exception)
          } finally {
            try {
              onWriteFailure(failure)
            } finally {
              journal.finish(attempt.token)
            }
          }
        }
      }
    } catch (exception: Exception) {
      try {
        journal.fail(attempt.token, exception.toAppError())
      } finally {
        journal.finish(attempt.token)
      }
      throw exception
    }
  }

  override suspend fun dismissConfirmationFailure(id: String) {
    val uid = signedInUid("Sign in to confirm a booking")
    journal.attempts.value
        .filter { it.uid == uid && it.bookingId == id && it.error != null }
        .forEach { journal.remove(it.token) }
  }

  override suspend fun acceptBooking(booking: Booking) {
    signedInUid("Sign in to accept a booking")
    require(booking.status == BookingStatus.REQUESTED) { "Only a request can be accepted" }
    require(booking.id.isNotEmpty()) { "Only a stored booking can be accepted" }
    // Read again rather than taken from the screen: a request sent since it loaded must be
    // declined too. One sent between this read and the write stays requested; the rules then
    // refuse to accept it, since its days are no longer offered. A finished request is history:
    // the rules refuse to decline it, which would refuse the whole accept, so it is left as it is.
    val today = today()
    val overlapping =
        getBookingsForListing(booking.listingId).filter {
          it.id != booking.id &&
              it.status == BookingStatus.REQUESTED &&
              it.overlaps(booking) &&
              !it.isFinished(today)
        }
    val bookings = firestore.collection(BOOKINGS)
    firestore
        .runTransaction { transaction ->
          // The request itself first: its renter may have withdrawn it since, deleting it (#400).
          if (!transaction.get(bookings.document(booking.id)).exists()) {
            throw BookingWithdrawnException(booking.id)
          }
          // Each other one is read again too, and only declined while still waiting: its renter may
          // have withdrawn it since, and declining a missing booking would make the whole accept
          // fail. All reads come before the writes.
          val stillWaiting = overlapping.filter {
            transaction.get(bookings.document(it.id)).getString(STATUS) ==
                BookingStatus.REQUESTED.name
          }
          transaction.update(bookings.document(booking.id), STATUS, BookingStatus.CONFIRMED.name)
          stillWaiting.forEach {
            transaction.update(bookings.document(it.id), STATUS, BookingStatus.DECLINED.name)
          }
          // The rules only confirm a booking whose days this same write moves to the booked ones.
          // The listing names the booking, for the rules to check the move against its days.
          val days = booking.days.map { it.toEpochDay() }.toTypedArray()
          transaction.update(
              firestore.collection(LISTINGS).document(booking.listingId),
              mapOf(
                  AVAILABLE_DATES to FieldValue.arrayRemove(*days),
                  BOOKED_DATES to FieldValue.arrayUnion(*days),
                  BOOKING_ID to booking.id,
              ),
          )
          null
        }
        .await()
  }

  /** The signed-in user's uid, or an UNAUTHENTICATED failure saying [message]. */
  private fun signedInUid(message: String): String =
      auth.currentUser?.uid
          ?: throw FirebaseFirestoreException(
              message,
              FirebaseFirestoreException.Code.UNAUTHENTICATED,
          )

  private fun DocumentSnapshot.toBooking(): Booking {
    fun string(field: String): String =
        getString(field) ?: throw IllegalStateException("Booking $id is missing $field")
    fun confirmation(field: String): Boolean {
      if (!contains(field)) return false
      return get(field) as? Boolean
          ?: throw IllegalStateException("Booking $id has an invalid $field")
    }

    fun days(): Set<LocalDate> {
      val epochDays =
          (get(DAYS) as? List<*>)?.takeIf { it.isNotEmpty() }
              ?: throw IllegalStateException("Booking $id is missing $DAYS")
      return epochDays.mapTo(mutableSetOf()) {
        val epochDay =
            it as? Long ?: throw IllegalStateException("Booking $id has an invalid day: $it")
        try {
          LocalDate.ofEpochDay(epochDay)
        } catch (e: DateTimeException) {
          throw IllegalStateException("Booking $id has an invalid day: $it", e)
        }
      }
    }

    return Booking(
        listingId = string("listingId"),
        renterUid = string("renterUid"),
        lenderUid = string("lenderUid"),
        days = days(),
        status = BookingStatus.valueOf(string(STATUS)),
        id = id,
        handoverNotified = confirmation(LENDER_HANDOVER_CONFIRMED),
        renterHandoverConfirmed = confirmation(RENTER_HANDOVER_CONFIRMED),
        returnNotified = confirmation(RENTER_RETURN_CONFIRMED),
        lenderReturnConfirmed = confirmation(LENDER_RETURN_CONFIRMED),
        // Absent on a service and on a booking made before #32. A whole amount comes back as a
        // Long.
        agreedCompensation = (get(AGREED_COMPENSATION) as? Number)?.toDouble(),
        // Absent on a booking made before #557, which was paid in cash.
        paymentMethod =
            getString(PAYMENT_METHOD)?.let(PaymentMethod::valueOf) ?: PaymentMethod.CASH,
        agreedPrice = (get(AGREED_PRICE) as? Number)?.toDouble(),
        // Absent on an item and on a service booked before #692. Firestore returns a Long.
        hoursPerDay = (get(HOURS_PER_DAY) as? Number)?.toInt(),
        payment = escrowPayment(get(PAYMENT)),
        renterRefundRequested = confirmation(RENTER_REFUND_REQUESTED),
        lenderSatisfied = confirmation(LENDER_SATISFIED),
        damageClaim = damageClaim(),
    )
  }

  /**
   * The lender's damage report, or null when there is none. Its time is null while the write is
   * only on this device, until the server sets it.
   */
  private fun DocumentSnapshot.damageClaim(): DamageClaim? {
    val claim = get(DAMAGE_CLAIM) as? Map<*, *> ?: return null
    val amount =
        (claim[CLAIM_AMOUNT] as? Number)?.toDouble()
            ?: throw IllegalStateException("Booking $id has an invalid damage claim")
    val note =
        claim[CLAIM_NOTE] as? String
            ?: throw IllegalStateException("Booking $id has an invalid damage claim")
    val reportedAt = (claim[CLAIM_REPORTED_AT] as? Timestamp)?.toDate()?.toInstant()
    return DamageClaim(amount, note, reportedAt)
  }

  private companion object {
    const val BOOKINGS = "bookings"
    // Shared by every read: they all need a signed-in user.
    const val SIGN_IN_TO_READ_BOOKINGS = "Sign in to read bookings"
    const val STATUS = "status"
    // Keep the original Firestore field names for bookings written by earlier clients.
    const val LENDER_HANDOVER_CONFIRMED = "lenderHandoverConfirmed"
    const val RENTER_HANDOVER_CONFIRMED = "renterHandoverConfirmed"
    const val RENTER_RETURN_CONFIRMED = "renterReturnConfirmed"
    const val LENDER_RETURN_CONFIRMED = "lenderReturnConfirmed"

    /** The booked days, as epoch days. */
    const val DAYS = "days"

    /** The damage compensation agreed when an item was requested (#32). */
    const val AGREED_COMPENSATION = "agreedCompensation"

    /** Cash or USDC, and the price agreed for a USDC booking (#557). */
    const val PAYMENT_METHOD = "paymentMethod"
    const val AGREED_PRICE = "agreedPrice"
    const val HOURS_PER_DAY = "hoursPerDay"

    /** The escrow's mirror, written only by Cloud Functions (#559). */
    const val PAYMENT = "payment"

    /** The answers that move no money (#560); missing means not given. */
    const val RENTER_REFUND_REQUESTED = "renterRefundRequested"
    const val LENDER_SATISFIED = "lenderSatisfied"

    /** The lender's damage report (#32), a map of its amount, note and server time. */
    const val DAMAGE_CLAIM = "damageClaim"
    const val CLAIM_AMOUNT = "amount"
    const val CLAIM_NOTE = "note"
    const val CLAIM_REPORTED_AT = "reportedAt"

    /** The listings, and their offered days, as FirebaseListingRepository stores them. */
    const val LISTINGS = "listings"
    const val AVAILABLE_DATES = "availableDates"
    const val BOOKED_DATES = "bookedDates"

    /** Refusals of a confirmed booking's cancel after which the status alone is tried (#399). */
    private val STATUS_ONLY_CANCEL_CODES =
        setOf(
            FirebaseFirestoreException.Code.NOT_FOUND,
            FirebaseFirestoreException.Code.PERMISSION_DENIED,
        )

    /** The booking whose days the last booking write on a listing moved, for the rules (#399). */
    const val BOOKING_ID = "bookingId"
  }
}

/**
 * Reads a booking's `payment` map, the escrow as the Cloud Function of #559 mirrors it from
 * `RentalEscrow.sol`: `{state, amount, txHash}`. Null when there is none yet (`syncEscrow` answers
 * `{state: "NONE"}`), or when the map can't be read: the booking then shows as unpaid rather than
 * failing to load, and the function writes it again on the next escrow event.
 */
internal fun escrowPayment(value: Any?): EscrowPayment? {
  val map = value as? Map<*, *> ?: return null
  val state = EscrowState.entries.firstOrNull { it.name == map["state"] } ?: return null
  // Firestore returns a whole amount such as 45 as a Long.
  val amount = (map["amount"] as? Number)?.toDouble() ?: return null
  // syncEscrow stores txHash null when a refresh found the escrow funded without the app sending a
  // hash (escrowSync.js); the payment still counts, only the explorer link is missing.
  return EscrowPayment(state, amount, map["txHash"] as? String)
}
