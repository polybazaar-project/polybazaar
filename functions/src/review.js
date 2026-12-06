// Co-authored-by: Claude Code (Claude Opus 5.5)
// Decides how a new review is tagged, without Firebase, so its tests need no emulator.

const LENDER = "LENDER";
const RENTER = "RENTER";

// The other party's review of the same booking: its author is this review's subject. Same id as
// the app's FirebaseReviewRepository and the rules.
export function counterpartReviewId(bookingId, subjectUid) {
  return `${bookingId}_${subjectUid}`;
}

// Null when the subject is neither party, which the rules forbid, so only odd data gets there.
export function subjectRoleOf(booking, subjectUid) {
  if (subjectUid === booking.lenderUid) return LENDER;
  if (subjectUid === booking.renterUid) return RENTER;
  return null;
}

// Null when the review can't be tagged (booking gone, subject not a party). Otherwise the fields to
// write on the review and on its counterpart, each null when nothing changes, so a re-run writes
// nothing. A review once visible stays visible, so two triggers running at once can't hide it
// again. The counterpart's role is left to its own trigger.
export function reviewTagChanges({ review, booking, counterpart }) {
  if (booking == null) return null;
  const subjectRole = subjectRoleOf(booking, review.subjectUid);
  if (subjectRole == null) return null;

  const visible = review.visible === true || counterpart != null;
  const unchanged = review.subjectRole === subjectRole && review.visible === visible;
  return {
    review: unchanged ? null : { subjectRole, visible },
    counterpart: counterpart != null && counterpart.visible !== true ? { visible: true } : null,
  };
}
