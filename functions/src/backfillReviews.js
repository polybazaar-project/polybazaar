// Co-authored-by: Claude Code (Claude Opus 5.5)
import { isOldEnough } from "./reviewAge.js";
import { revealOldReviews } from "./revealReviews.js";
import { counterpartReviewId, reviewTagChanges } from "./review.js";
import { tagReview } from "./tagReview.js";

// Reviews written before onReviewCreated was deployed have no subjectRole or visible. This tags
// them with the trigger's own code, then shows those 7 days old, and returns
// { tagged, revealed, skipped }: skipped are those that can't be tagged (booking gone, subject not
// a party). A second run finds nothing left to do. With dryRun it writes nothing and returns what
// a real run would. Run once from scripts/backfillReviews.js after the deploy.
export async function backfillReviews(db, { now = new Date(), dryRun = false } = {}) {
  const reviews = await db.collection("reviews").get();
  const untagged = reviews.docs.filter(isUntagged);
  if (dryRun) return planBackfill(db, reviews.docs, untagged, now);

  let tagged = 0;
  let skipped = 0;
  // One at a time: an old collection is small, and tagging both reviews of a booking at once would
  // only make one transaction retry.
  for (const review of untagged) {
    await tagReview(db, { reviewId: review.id });
    const after = await review.ref.get();
    if (!after.exists) continue;
    if (isUntagged(after)) skipped += 1;
    else tagged += 1;
  }
  const revealed = await revealOldReviews(db, now);
  return { tagged, revealed, skipped };
}

function isUntagged(review) {
  return review.get("subjectRole") == null || review.get("visible") == null;
}

// The real run's counts, worked out on a copy of the reviews in memory: tagging a review can show
// its counterpart, so each tag is applied to the copy before the next one is planned.
async function planBackfill(db, docs, untagged, now) {
  const reviews = new Map(docs.map((doc) => [doc.id, doc.data()]));
  let tagged = 0;
  let skipped = 0;
  for (const { id } of untagged) {
    const review = reviews.get(id);
    const counterpartId = counterpartReviewId(review.bookingId, review.subjectUid);
    const booking = await db.doc(`bookings/${review.bookingId}`).get();
    const changes = reviewTagChanges({
      review,
      booking: booking.exists ? booking.data() : null,
      counterpart: reviews.get(counterpartId) ?? null,
    });
    if (changes == null) {
      skipped += 1;
      continue;
    }
    tagged += 1;
    if (changes.review != null) Object.assign(review, changes.review);
    if (changes.counterpart != null) Object.assign(reviews.get(counterpartId), changes.counterpart);
  }
  let revealed = 0;
  for (const review of reviews.values()) {
    if (review.visible === false && isOldEnough(review.createdAt, now)) revealed += 1;
  }
  return { tagged, revealed, skipped };
}
