// Co-authored-by: Claude Code (Claude Opus 5.5)
import { updateTrustSummary } from "./updateTrustSummary.js";

// Reviews shown before onReviewUpdated was deployed never fired it, so their subjects have no
// summary. This recomputes the summary of every user with a visible review or a summary already,
// and returns { users, written }: users are those checked, written the summaries that changed.
// force takes the fresh counts even when the stored ones are higher, so it also fixes a summary
// after a review was deleted by hand. A second run writes nothing. With dryRun it writes nothing
// and returns what a real run would write. Run once from scripts/backfillTrustSummaries.js after
// the deploy.
export async function backfillTrustSummaries(db, { dryRun = false } = {}) {
  const visible = await db.collection("reviews").where("visible", "==", true).get();
  const uids = new Set(visible.docs.map((review) => review.get("subjectUid")).filter(Boolean));
  // A summary whose last visible review was deleted by hand goes back to zero.
  for (const ref of await db.collection("trustSummaries").listDocuments()) uids.add(ref.id);

  let written = 0;
  // One at a time: the collection is small, and it keeps the load on Firestore low.
  for (const uid of uids) {
    if (await updateTrustSummary(db, { uid, force: true, write: !dryRun })) written += 1;
  }
  return { users: uids.size, written };
}
