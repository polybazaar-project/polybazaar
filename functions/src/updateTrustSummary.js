// Co-authored-by: Claude Code (Claude Opus 5.5)
import { AggregateField } from "firebase-admin/firestore";
import { mergeSummary, ROLES, roleRating } from "./trustSummary.js";

// Recomputes a user's count and average of visible reviews as a lender and as a renter, and writes
// both to trustSummaries/{uid}; returns whether it wrote. With write: false (the backfill's dry
// run) it writes nothing and returns whether it would have. Two reviews about the same user can be
// shown at once, so two runs may overlap: the summary is read in the same transaction as the
// counts, which retries if the other run wrote it in between, and mergeSummary never lowers a
// count. The average needs the composite index on subjectRole, subjectUid, visible and rating in
// firestore.indexes.json; the emulator doesn't check indexes, so the tests can't catch it missing.
export async function updateTrustSummary(db, { uid, force = false, write = true }) {
  const ref = db.doc(`trustSummaries/${uid}`);
  return db.runTransaction(async (tx) => {
    const roles = Object.entries(ROLES);
    const [stored, ...ratings] = await Promise.all([
      tx.get(ref),
      ...roles.map(([role]) => tx.get(visibleReviews(db, uid, role))),
    ]);
    const fresh = {};
    roles.forEach(([, field], i) => {
      const { count, average } = ratings[i].data();
      fresh[field] = roleRating(count, average);
    });
    const summary = mergeSummary(stored.exists ? stored.data() : null, fresh, { force });
    if (summary == null) return false;
    if (write) tx.set(ref, summary);
    return true;
  });
}

function visibleReviews(db, uid, role) {
  return db
    .collection("reviews")
    .where("subjectUid", "==", uid)
    .where("subjectRole", "==", role)
    .where("visible", "==", true)
    .aggregate({ count: AggregateField.count(), average: AggregateField.average("rating") });
}
