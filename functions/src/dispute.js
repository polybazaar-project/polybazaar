// Co-authored-by: Claude Code (Claude Opus 5.5)
// When a USDC booking's escrow needs an admin (#561), decided without Firebase so its tests need no
// emulator. Mirrors Booking.isDisputed and Booking.settleDeadline in the app (Booking.kt, #560).

// Days after the last booked day for the users to settle, as SETTLE_DAYS_AFTER_RENTAL in the app.
export const SETTLE_DAYS_AFTER_RENTAL = 3;

// The escrow holds the price: paid (RentalEscrow.State.Funded), not yet released or refunded.
export function isFunded(booking) {
  return booking.paymentMethod === "USDC" && booking.payment?.state === "FUNDED";
}

// The renter asked for a refund while the lender is satisfied: the one disagreement the users can't
// settle onchain themselves, so an admin calls RentalEscrow.resolve.
export function isDisputed(booking) {
  return isFunded(booking) && booking.renterRefundRequested === true && booking.lenderSatisfied === true;
}

// The update that made a booking disputed, so each dispute notifies the admins once.
export function becameDisputed(before, after) {
  return !isDisputed(before) && isDisputed(after);
}

// Still funded after the deadline: someone didn't answer. `days` are epoch days, as stored.
export function isOverdue(booking, todayEpochDay) {
  if (!isFunded(booking) || booking.days.length === 0) return false;
  return Math.max(...booking.days) + SETTLE_DAYS_AFTER_RENTAL < todayEpochDay;
}

// FCM data for the admins: every value a string. `reason` is "dispute" or "deadline".
export function disputePayload({ bookingId, booking, reason, recipientUid }) {
  return {
    type: "escrow_dispute",
    recipientUid,
    bookingId,
    listingId: booking.listingId ?? "",
    reason,
    amount: String(booking.payment?.amount ?? ""),
  };
}
