// Co-authored-by: Claude Code (Claude Opus 5.5)
import { logger } from "firebase-functions";
import { isOldEnough } from "./reviewAge.js";

// gRPC code of a write to a document that no longer exists.
const NOT_FOUND = 5;

// The hidden reviews written at least 7 days before now. Hidden reviews are few, since each one is
// shown within 7 days, so the query keeps to the automatic index on visible and the age is checked
// here rather than with a composite index.
export async function findReviewsToReveal(db, now) {
  const hidden = await db.collection("reviews").where("visible", "==", false).get();
  return hidden.docs.filter((doc) => isOldEnough(doc.get("createdAt"), now));
}

// Shows every hidden review written at least 7 days before now, and returns how many it showed.
// It only ever writes visible: true, so it can't undo the tagging trigger, which never hides a
// shown review either. update, not set, so a review deleted since the query isn't recreated: that
// write fails with NOT_FOUND and is skipped, and the others still go through.
export async function revealOldReviews(db, now = new Date()) {
  const reviews = await findReviewsToReveal(db, now);
  if (reviews.length === 0) return 0;

  // The BulkWriter batches the writes and limits how many run at once.
  const writer = db.bulkWriter();
  let count = 0;
  const failures = [];
  const writes = reviews.map((review) =>
    writer
      .update(review.ref, { visible: true })
      .then(() => {
        count += 1;
      })
      .catch((error) => {
        if (error.code !== NOT_FOUND) failures.push(error);
      }),
  );
  await writer.close();
  await Promise.all(writes);

  // Counts only: no review id, uid or content in the logs.
  if (count > 0) logger.info("Reviews made visible", { count });
  // Fail the run so the scheduler shows it; the next run tries the rest again.
  if (failures.length > 0) throw failures[0];
  return count;
}
