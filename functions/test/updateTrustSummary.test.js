// Co-authored-by: Claude Code (Claude Opus 5.5)
import assert from "node:assert/strict";
import { after, beforeEach, describe, test } from "node:test";
import { deleteApp, initializeApp } from "firebase-admin/app";
import { getFirestore } from "firebase-admin/firestore";
import { updateTrustSummary } from "../src/updateTrustSummary.js";

const PROJECT_ID = "demo-polybazaar";
const USER = "user-uid";
const OTHER = "other-uid";
const EMPTY = { count: 0, average: null };

const EMULATOR_HOST = process.env.FIRESTORE_EMULATOR_HOST;
assert.ok(
  EMULATOR_HOST,
  "FIRESTORE_EMULATOR_HOST is unset: run these tests with `npm test`, which starts the emulator",
);

const app = initializeApp({ projectId: PROJECT_ID }, "update-trust-summary-test");
const db = getFirestore(app);

after(() => deleteApp(app));

beforeEach(async () => {
  const cleared = await fetch(
    `http://${EMULATOR_HOST}/emulator/v1/projects/${PROJECT_ID}/databases/(default)/documents`,
    { method: "DELETE" },
  );
  assert.ok(cleared.ok, `Clearing the emulator failed: ${cleared.status}`);
});

let nextReview = 0;

// Writes a review already tagged by tagReview: visible and about USER as a lender unless `extra`
// says otherwise. A subjectRole of undefined leaves the field out, as on a review from before #611.
async function seedReview({ rating = 4, ...extra } = {}) {
  const review = {
    bookingId: `b${nextReview}`,
    authorUid: `author-${nextReview}`,
    subjectUid: USER,
    subjectRole: "LENDER",
    visible: true,
    rating,
    comment: "Great",
    ...extra,
  };
  if (review.subjectRole === undefined) delete review.subjectRole;
  const ref = db.doc(`reviews/r${nextReview++}`);
  await ref.set(review);
  return ref;
}

const update = (options) => updateTrustSummary(db, { uid: USER, ...options });

const summaryRef = (uid = USER) => db.doc(`trustSummaries/${uid}`);

async function readSummary(uid = USER) {
  return (await summaryRef(uid).get()).data();
}

describe("updateTrustSummary", () => {
  test("the first visible review gives its role a count of one, the other role stays empty", async () => {
    await seedReview({ rating: 5 });

    assert.equal(await update(), true);

    assert.deepEqual(await readSummary(), { asLender: { count: 1, average: 5 }, asRenter: EMPTY });
  });

  test("several visible reviews give their count and unrounded average", async () => {
    await seedReview({ rating: 5 });
    await seedReview({ rating: 4 });
    await seedReview({ rating: 4 });

    await update();

    assert.deepEqual(await readSummary(), {
      asLender: { count: 3, average: 13 / 3 },
      asRenter: EMPTY,
    });
  });

  test("a hidden review doesn't count", async () => {
    await seedReview({ rating: 5 });
    await seedReview({ rating: 1, visible: false });

    await update();

    assert.deepEqual((await readSummary()).asLender, { count: 1, average: 5 });
  });

  test("a review without a role doesn't count in either role", async () => {
    await seedReview({ rating: 5 });
    await seedReview({ rating: 1, subjectRole: undefined });

    await update();

    assert.deepEqual(await readSummary(), { asLender: { count: 1, average: 5 }, asRenter: EMPTY });
  });

  test("reviews as a lender and as a renter are kept apart", async () => {
    await seedReview({ rating: 5 });
    await seedReview({ rating: 3 });
    await seedReview({ rating: 2, subjectRole: "RENTER" });

    await update();

    assert.deepEqual(await readSummary(), {
      asLender: { count: 2, average: 4 },
      asRenter: { count: 1, average: 2 },
    });
  });

  test("another user's reviews don't count", async () => {
    await seedReview({ rating: 5 });
    await seedReview({ rating: 1, subjectUid: OTHER });

    await update();

    assert.deepEqual((await readSummary()).asLender, { count: 1, average: 5 });
    assert.equal((await summaryRef(OTHER).get()).exists, false);
  });

  test("a user with no visible review gets two empty roles", async () => {
    await seedReview({ visible: false });

    assert.equal(await update(), true);

    assert.deepEqual(await readSummary(), { asLender: EMPTY, asRenter: EMPTY });
  });

  test("a re-run gives the same summary and doesn't write it again", async () => {
    await seedReview({ rating: 5 });
    await update();
    const first = await summaryRef().get();

    assert.equal(await update(), false);

    const second = await summaryRef().get();
    assert.deepEqual(second.data(), first.data());
    assert.ok(second.updateTime.isEqual(first.updateTime), "the summary was written again");
  });

  test("a newly visible review raises the stored summary", async () => {
    await seedReview({ rating: 5 });
    await update();
    await seedReview({ rating: 2, subjectRole: "RENTER" });

    assert.equal(await update(), true);

    assert.deepEqual(await readSummary(), {
      asLender: { count: 1, average: 5 },
      asRenter: { count: 1, average: 2 },
    });
  });

  test("a stored summary with a higher count isn't lowered", async () => {
    await seedReview({ rating: 5 });
    await seedReview({ rating: 2, subjectRole: "RENTER" });
    await summaryRef().set({ asLender: { count: 9, average: 3 }, asRenter: EMPTY });

    assert.equal(await update(), true);

    assert.deepEqual(await readSummary(), {
      asLender: { count: 9, average: 3 },
      asRenter: { count: 1, average: 2 },
    });
  });

  test("force corrects a stored summary with a higher count", async () => {
    await seedReview({ rating: 5 });
    await summaryRef().set({ asLender: { count: 9, average: 3 }, asRenter: EMPTY });

    assert.equal(await update({ force: true }), true);

    assert.deepEqual(await readSummary(), { asLender: { count: 1, average: 5 }, asRenter: EMPTY });
  });

  test("without writing, it says a summary would change and leaves it as it was", async () => {
    await seedReview({ rating: 5 });
    await summaryRef().set({ asLender: EMPTY, asRenter: EMPTY });
    const before = await summaryRef().get();

    assert.equal(await update({ write: false }), true);

    const afterRun = await summaryRef().get();
    assert.deepEqual(afterRun.data(), { asLender: EMPTY, asRenter: EMPTY });
    assert.ok(afterRun.updateTime.isEqual(before.updateTime), "the summary was written");
  });

  test("without writing, a missing summary stays missing", async () => {
    await seedReview({ rating: 5 });

    assert.equal(await update({ write: false }), true);

    assert.equal((await summaryRef().get()).exists, false);
  });

  test("two runs at once after two reviews became visible end with both counted", async () => {
    // Two triggers for the same user in parallel: whichever finishes second must not lower the
    // count. The emulator makes one transaction wait for the other, so only a few rounds.
    for (let round = 0; round < 3; round++) {
      await db.recursiveDelete(db.collection("reviews"));
      await db.recursiveDelete(db.collection("trustSummaries"));
      const [first, second] = await Promise.all([
        seedReview({ rating: 5, visible: false }),
        seedReview({ rating: 3, visible: false }),
      ]);
      await Promise.all([first.update({ visible: true }), second.update({ visible: true })]);

      const results = await Promise.all([update(), update()]);

      assert.ok(results.includes(true), `round ${round}: nothing was written`);
      assert.deepEqual(
        await readSummary(),
        { asLender: { count: 2, average: 4 }, asRenter: EMPTY },
        `round ${round}`,
      );
    }
  });
});
