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

/**
 * How the renter pays (#554): cash between the two users, as before, or USDC held by the escrow
 * smart contract `RentalEscrow` (`contracts/src/RentalEscrow.sol`) until they settle.
 */
enum class PaymentMethod {
  CASH,
  USDC,
}

/**
 * Where a booking's escrow is, the same states as `RentalEscrow.State` onchain, without `None`: a
 * booking without a deposit has no [EscrowPayment] at all.
 */
enum class EscrowState {
  /** `RentalEscrow.deposit` went through: the price waits in the escrow. */
  FUNDED,

  /** Paid to the lender: the renter's `release`, or the admin's `resolve` for the lender. */
  RELEASED,

  /** Paid back to the renter: the lender's `refund`, or the admin's `resolve` for the renter. */
  REFUNDED,
}

/**
 * The booking's escrow as read onchain by a Cloud Function (#559). The app only reads it: the rules
 * refuse any write from a user, so the chain stays the source of truth.
 *
 * @property state where the escrow is.
 * @property amount the USDC held or paid out, the escrow's `amount` without its 6 decimals.
 * @property txHash the last transaction that changed [state], to find it on the Arc explorer, or
 *   null when the function read the escrow on a refresh and never saw the transaction.
 */
data class EscrowPayment(val state: EscrowState, val amount: Double, val txHash: String?)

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
 * @property paymentMethod cash, the default and what every booking made before #554 used, or USDC
 *   through the escrow.
 * @property agreedPrice for a USDC booking, the listing's price when it was requested, so that the
 *   escrow asks what the renter saw even if the listing changes (#557). Null when paying cash.
 * @property hoursPerDay for a service, the hours booked on each day, priced per hour (#692): from 1
 *   to [MAX_HOURS_PER_DAY]. Null for an item, priced per day, and for a service booked before,
 *   which counts as one hour a day.
 * @property payment the escrow of a USDC booking once the renter has paid, or null.
 * @property renterRefundRequested the renter's "Refund" on a funded escrow (#560). Unlike the
 *   lender's refund, it moves no money: it only says the renter disagrees, kept in Firestore.
 * @property lenderSatisfied the lender's "Satisfied" after the return (#560). It moves no money
 *   either: the renter's own "Satisfied" is what calls `RentalEscrow.release`.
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
    val paymentMethod: PaymentMethod = PaymentMethod.CASH,
    val agreedPrice: Double? = null,
    val hoursPerDay: Int? = null,
    val payment: EscrowPayment? = null,
    val renterRefundRequested: Boolean = false,
    val lenderSatisfied: Boolean = false,
    val damageClaim: DamageClaim? = null,
)

/** The most hours a service can be booked for on one day (#692); the Firestore rules agree. */
const val MAX_HOURS_PER_DAY = 12

/**
 * How many times the price is paid: one per booked day for an item, one per hour for a service
 * (#692), [Booking.hoursPerDay] on each day. A service booked before #692 has no hours and counts
 * one per day, as it was priced then.
 */
val Booking.billedUnits: Int
  get() = days.size * (hoursPerDay ?: 1)

/**
 * Days after the last booked day for the two users to settle the escrow before the admins decide
 * (#554): `RentalEscrow.resolve`, notified by #561.
 */
const val SETTLE_DAYS_AFTER_RENTAL = 3L

/** Whether the escrow holds this booking's price: paid, not yet released or refunded. */
val Booking.isFunded: Boolean
  get() = payment?.state == EscrowState.FUNDED

/**
 * Whether the renter asked for a refund while the lender is satisfied: they disagree, and an admin
 * decides (#561). Every other pair of answers settles onchain without anyone else: the renter's
 * "Satisfied" pays the lender, the lender's "Refund" pays the renter back.
 */
val Booking.isDisputed: Boolean
  get() = isFunded && renterRefundRequested && lenderSatisfied

/**
 * The last day to settle before the admins are asked: [SETTLE_DAYS_AFTER_RENTAL] after the rental.
 */
val Booking.settleDeadline: LocalDate
  get() = days.max().plusDays(SETTLE_DAYS_AFTER_RENTAL)

/**
 * Whether the renter can still ask for a refund: a confirmed booking whose escrow holds the money,
 * at any step. The status check matches `isEscrowAnswer` in the rules. A request is never mirrored
 * as funded (syncEscrow waits for the accept), and a cancelled or declined booking takes no answer.
 */
val Booking.canRequestRefund: Boolean
  get() = status == BookingStatus.CONFIRMED && isFunded && !renterRefundRequested

/** Whether the lender can say they are satisfied: the item is back and the money still held. */
val Booking.canConfirmSatisfied: Boolean
  get() = status == BookingStatus.CONFIRMED && isFunded && lenderReturnConfirmed && !lenderSatisfied

/**
 * What the renter pays into the escrow: the agreed price for each of the [billedUnits] (days, or
 * hours for a service), like the total the request screen shows. Null when paying cash.
 * `RentalEscrow.deposit` gets it in 6-decimal units.
 *
 * Prices are in CHF and the escrow holds USDC, counted 1 CHF = 1 USDC on purpose (#554): only test
 * USDC is used on Arc testnet, and a CHF stablecoin can replace USDC later by deploying the escrow
 * with another token, with no conversion. The request screen's USDC help says so.
 */
val Booking.escrowTotal: Double?
  get() = agreedPrice?.takeIf { paymentMethod == PaymentMethod.USDC }?.let { it * billedUnits }

/**
 * Whether a USDC booking still waits for the renter's money before the handover: nothing deposited
 * yet, or refunded since. FUNDED (in the escrow) and RELEASED (already with the lender) both count
 * as paid. The lender can't notify the handover before, and `isPaidOrCash` in the rules refuses it
 * the same way, so the item never leaves without the money.
 */
val Booking.awaitsPayment: Boolean
  get() =
      paymentMethod == PaymentMethod.USDC &&
          payment?.state != EscrowState.FUNDED &&
          payment?.state != EscrowState.RELEASED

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
 * cancelled or declined booking is already ended. A USDC booking whose price is in the escrow can't
 * be cancelled either: the money would stay locked, so the lender refunds it first
 * (`RentalEscrow.refund`), as the rules require.
 */
fun Booking.canBeCancelled(today: LocalDate): Boolean =
    status == BookingStatus.CONFIRMED &&
        !handoverNotified &&
        !isFinished(today) &&
        payment?.state != EscrowState.FUNDED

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
 * Whether this booking is still going: waiting or confirmed, with a day from [today] on. A booking
 * that runs through [today] is still going.
 */
fun Booking.isStillGoing(today: LocalDate): Boolean =
    (status == BookingStatus.REQUESTED || status == BookingStatus.CONFIRMED) &&
        days.any { !it.isBefore(today) }

/**
 * Of these bookings, the ones still going ([isStillGoing]), earliest first: what a renter still has
 * going on a listing (#401).
 */
fun List<Booking>.stillGoing(today: LocalDate): List<Booking> = filter {
  it.isStillGoing(today)
}
    .sortedBy { it.days.min() }
