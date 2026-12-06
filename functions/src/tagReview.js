// Co-authored-by: Claude Code (Claude Opus 5.5)
import { logger } from "firebase-functions";
import { counterpartReviewId, reviewTagChanges } from "./review.js";

// Tags a new review with its subject's role and whether others may see it. Both parties can review
// at the same moment, so the two triggers may run in parallel: the transaction reads everything
// again before writing, and retries if the other one wrote in between. The review is read here,
// not taken from the event, since the counterpart's trigger may have tagged it already.
export async function tagReview(db, { reviewId }) {
  await db.runTransaction(async (tx) => {
    const reviewRef = db.doc(`reviews/${reviewId}`);
    const reviewSnapshot = await tx.get(reviewRef);
    // Only a delete from the console removes a review before its trigger runs.
    if (!reviewSnapshot.exists) return;
    const review = reviewSnapshot.data();

    const counterpartRef = db.doc(
      `reviews/${counterpartReviewId(review.bookingId, review.subjectUid)}`,
    );
    const [bookingSnapshot, counterpartSnapshot] = await Promise.all([
      tx.get(db.doc(`bookings/${review.bookingId}`)),
      tx.get(counterpartRef),
    ]);

    const changes = reviewTagChanges({
      review,
      booking: bookingSnapshot.exists ? bookingSnapshot.data() : null,
      counterpart: counterpartSnapshot.exists ? counterpartSnapshot.data() : null,
    });
    if (changes == null) {
      // The review id alone: no uid, rating or comment in the logs.
      logger.warn("Review not tagged", { reviewId });
      return;
    }
    if (changes.review != null) tx.update(reviewRef, changes.review);
    if (changes.counterpart != null) tx.update(counterpartRef, changes.counterpart);
  });
}
