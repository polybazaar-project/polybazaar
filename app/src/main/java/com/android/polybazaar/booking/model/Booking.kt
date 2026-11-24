// Co-authored-by: Claude Haiku 5.5
// Co-authored-by: Copilot (GPT-5.6 Terra)
// Co-authored-by: Claude Code (Claude Opus 5.5)
// Co-authored-by: Copilot (Auto)
package com.android.polybazaar.booking.model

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
}

fun ConfirmationAction.isRecorded(booking: Booking): Boolean =
    when (this) {
      ConfirmationAction.NOTIFY_HANDOVER -> booking.handoverNotified
      ConfirmationAction.CONFIRM_HANDOVER -> booking.renterHandoverConfirmed
      ConfirmationAction.NOTIFY_RETURN -> booking.returnNotified
      ConfirmationAction.CONFIRM_RETURN -> booking.lenderReturnConfirmed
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
)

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

/** Whether a booking with this status will not happen: cancelled, or declined by the lender. */
val BookingStatus.isEnded: Boolean
  get() = this == BookingStatus.CANCELLED || this == BookingStatus.DECLINED
