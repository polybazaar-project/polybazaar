// Co-authored-by: Claude Haiku 5.5
// Co-authored-by: Copilot (GPT-5.6 Terra)
// Co-authored-by: Claude Code (Claude Opus 5.5)
// Co-authored-by: Copilot (Auto)
package com.android.polybazaar.booking.model

import java.time.Instant
import java.time.LocalDate

enum class BookingStatus {
  REQUESTED,
  CONFIRMED,
  CANCELLED,

  /** The lender turned the request down, or accepted another one for the same days (#398). */
  DECLINED,
}

enum class ConfirmationAction {
  NOTIFY_HANDOVER,
  CONFIRM_HANDOVER,
  NOTIFY_RETURN,
  CONFIRM_RETURN,

  /** The lender closes the return by reporting damage instead of only confirming it (#32). */
  REPORT_DAMAGE,
}

fun ConfirmationAction.isRecorded(booking: Booking): Boolean =
    when (this) {
      ConfirmationAction.NOTIFY_HANDOVER -> booking.handoverNotified
      ConfirmationAction.CONFIRM_HANDOVER -> booking.renterHandoverConfirmed
      ConfirmationAction.NOTIFY_RETURN -> booking.returnNotified
      ConfirmationAction.CONFIRM_RETURN -> booking.lenderReturnConfirmed
      ConfirmationAction.REPORT_DAMAGE -> booking.damageClaim != null
    }

/**
 * A rental or service booking of a listing.
 *
 * @property listingId ID of the booked listing.
 * @property renterUid uid of the user who books the listing.
 * @property lenderUid uid of the listing owner.
 * @property days the days booked, at least one. They need not follow each other: 1, 4 and 8–10 Nov
 *   can be one booking.
 * @property status where the booking is in its lifecycle, starting at [BookingStatus.REQUESTED].
 * @property id Firestore document ID, populated when the booking is read.
 * @property handoverNotified whether the lender has notified the handover.
 * @property renterHandoverConfirmed whether the renter has confirmed the handover.
 * @property returnNotified whether the renter has notified the return.
 * @property lenderReturnConfirmed whether the lender has confirmed the return.
 * @property damageClaim the lender's damage report at return, visible to both parties, or null.
 * @property agreedCompensation for an item, the damage compensation the renter agreed to when
 *   requesting it: the listing's refund value then, kept on the booking so that changing the
 *   listing later doesn't change it (#32). Null for a service, and for a booking made before.
 */
data class Booking(
    val listingId: String,
    val renterUid: String,
    val lenderUid: String,
    val days: Set<LocalDate>,
    val status: BookingStatus = BookingStatus.REQUESTED,
    val id: String = "",
    val handoverNotified: Boolean = false,
    val renterHandoverConfirmed: Boolean = false,
    val returnNotified: Boolean = false,
    val lenderReturnConfirmed: Boolean = false,
    val agreedCompensation: Double? = null,
    val damageClaim: DamageClaim? = null,
)

/**
 * A lender's damage report when an item comes back (#32): the compensation agreed on the booking
 * and their note. Final once sent. The payment itself is settled outside the app.
 *
 * @property amount the booking's [Booking.agreedCompensation].
 * @property note what was damaged, as the lender wrote it.
 * @property reportedAt when the server recorded it, or null while it is only on this device.
 */
data class DamageClaim(val amount: Double, val note: String, val reportedAt: Instant? = null)

/** What a damage report needs, checked by the app and, the same way, by firestore.rules. */
object DamageClaimRules {
  /** Longest note, in UTF-16 units like Firestore's size(); the same as a review's comment. */
  const val MAX_NOTE_LENGTH = 500

  /** Whether [note] can be sent: something written, once trimmed, and not too long. */
  fun isValidNote(note: String): Boolean =
      note.trim().let { it.isNotEmpty() && it.length <= MAX_NOTE_LENGTH }
}

/**
 * Whether the lender can report damage on this booking now: the renter has brought the item back
 * and the lender hasn't closed the return yet. Only items, which have an agreed compensation; a
 * booking made before #32 has none and can only be confirmed.
 */
fun Booking.canReportDamage(): Boolean =
    status == BookingStatus.CONFIRMED &&
        handoverNotified &&
        renterHandoverConfirmed &&
        returnNotified &&
        !lenderReturnConfirmed &&
        damageClaim == null &&
        agreedCompensation != null

/** Thrown when accepting a request its renter withdrew meanwhile (#400): it no longer exists. */
class BookingWithdrawnException(bookingId: String) :
    Exception("Booking $bookingId was withdrawn by its renter")

/** Whether this booking and [other] share at least one day. */
fun Booking.overlaps(other: Booking): Boolean = days.any { it in other.days }

/** Whether every day is before [today]: the booking is history and stays as it is. */
fun Booking.isFinished(today: LocalDate): Boolean = days.all { it.isBefore(today) }

/**
 * Whether the booking can still be cancelled on [today]: a confirmed booking, not yet handed over
 * or over. A request is withdrawn by its renter or declined by its lender instead (#400), and a
 * cancelled or declined booking is already ended.
 */
fun Booking.canBeCancelled(today: LocalDate): Boolean =
    status == BookingStatus.CONFIRMED && !handoverNotified && !isFinished(today)

/**
 * Whether the renter can still withdraw this booking on [today] (#400): a request waiting for an
 * answer, not over yet. A finished request is history, which the rules refuse to delete, as they
 * refuse to cancel or decline it.
 */
fun Booking.canBeWithdrawn(today: LocalDate): Boolean =
    status == BookingStatus.REQUESTED && !isFinished(today)

/** Whether a booking with this status will not happen: cancelled, or declined by the lender. */
val BookingStatus.isEnded: Boolean
  get() = this == BookingStatus.CANCELLED || this == BookingStatus.DECLINED

/**
 * Of these bookings, the waiting and confirmed ones with a day from [today] on, earliest first:
 * what a renter still has going on a listing (#401).
 */
fun List<Booking>.stillGoing(today: LocalDate): List<Booking> = filter { booking ->
  (booking.status == BookingStatus.REQUESTED || booking.status == BookingStatus.CONFIRMED) &&
      booking.days.any { !it.isBefore(today) }
}
    .sortedBy { it.days.min() }
