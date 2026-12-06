// Co-authored-by: Claude Code (Claude Opus 5.5)
import assert from "node:assert/strict";
import { after, afterEach, beforeEach, describe, mock, test } from "node:test";
import { deleteApp, initializeApp } from "firebase-admin/app";
import { FieldValue, getFirestore } from "firebase-admin/firestore";
import { logger } from "firebase-functions";
import { tagReview } from "../src/tagReview.js";

const PROJECT_ID = "demo-polybazaar";
const RENTER = "renter-uid";
const LENDER = "lender-uid";
const BY_RENTER = `b1_${RENTER}`;
const BY_LENDER = `b1_${LENDER}`;

const EMULATOR_HOST = process.env.FIRESTORE_EMULATOR_HOST;
assert.ok(
  EMULATOR_HOST,
  "FIRESTORE_EMULATOR_HOST is unset: run these tests with `npm test`, which starts the emulator",
);

const app = initializeApp({ projectId: PROJECT_ID }, "tag-review-test");
const db = getFirestore(app);

after(() => deleteApp(app));

let warn;

beforeEach(async () => {
  const cleared = await fetch(
    `http://${EMULATOR_HOST}/emulator/v1/projects/${PROJECT_ID}/databases/(default)/documents`,
    { method: "DELETE" },
  );
  assert.ok(cleared.ok, `Clearing the emulator failed: ${cleared.status}`);
  await seedBooking("b1");
  warn = mock.method(logger, "warn", () => {});
});

afterEach(() => mock.restoreAll());

async function seedBooking(bookingId) {
  await db.doc(`bookings/${bookingId}`).set({
    renterUid: RENTER,
    lenderUid: LENDER,
    status: "CONFIRMED",
    days: [20500],
    lenderReturnConfirmed: true,
  });
}

// Writes a review as the app does, with `extra` for tags already there; returns its id.
async function seedReview(authorUid, subjectUid, { bookingId = "b1", ...extra } = {}) {
  const id = `${bookingId}_${authorUid}`;
  await db.doc(`reviews/${id}`).set({
    bookingId,
    authorUid,
    subjectUid,
    rating: 4,
    comment: "Great",
    createdAt: FieldValue.serverTimestamp(),
    ...extra,
  });
  return id;
}
const seedByRenter = (extra) => seedReview(RENTER, LENDER, extra);
const seedByLender = (extra) => seedReview(LENDER, RENTER, extra);

const tag = (reviewId) => tagReview(db, { reviewId });

async function read(reviewId) {
  return (await db.doc(`reviews/${reviewId}`).get()).data();
}

// The tags only, to compare without the review's own fields.
async function tags(reviewId) {
  const { subjectRole, visible } = await read(reviewId);
  return { subjectRole, visible };
}

describe("tagReview", () => {
  test("the renter's review alone is about the lender and stays hidden", async () => {
    await tag(await seedByRenter());

    assert.deepEqual(await tags(BY_RENTER), { subjectRole: "LENDER", visible: false });
  });

  test("the tags are added without touching the review's own fields", async () => {
    await tag(await seedByRenter());

    const { bookingId, authorUid, subjectUid, rating, comment, createdAt } = await read(BY_RENTER);
    assert.deepEqual(
      { bookingId, authorUid, subjectUid, rating, comment },
      { bookingId: "b1", authorUid: RENTER, subjectUid: LENDER, rating: 4, comment: "Great" },
    );
    assert.ok(createdAt != null);
  });

  test("the lender's review back makes both visible, each keeping its own role", async () => {
    await tag(await seedByRenter());
    await tag(await seedByLender());

    assert.deepEqual(await tags(BY_LENDER), { subjectRole: "RENTER", visible: true });
    assert.deepEqual(await tags(BY_RENTER), { subjectRole: "LENDER", visible: true });
  });

  test("a second run on the same review writes nothing", async () => {
    const id = await seedByRenter();
    await tag(id);
    const first = await db.doc(`reviews/${id}`).get();

    await tag(id);

    const second = await db.doc(`reviews/${id}`).get();
    assert.deepEqual(second.data(), first.data());
    assert.ok(second.updateTime.isEqual(first.updateTime), "the review was written again");
  });

  test("a second run on the second review writes neither review", async () => {
    await tag(await seedByRenter());
    const id = await seedByLender();
    await tag(id);
    const before = await db.getAll(db.doc(`reviews/${BY_RENTER}`), db.doc(`reviews/${id}`));

    await tag(id);

    const afterRun = await db.getAll(db.doc(`reviews/${BY_RENTER}`), db.doc(`reviews/${id}`));
    afterRun.forEach((snapshot, i) => {
      assert.ok(snapshot.updateTime.isEqual(before[i].updateTime), `${snapshot.id} was written`);
    });
  });

  test("both reviews tagged at the same time both end up visible with their own role", async () => {
    // Two triggers in parallel: whichever commits second must not hide what the first showed. Each
    // round takes seconds, as the emulator makes one transaction wait for the other, so only a few.
    for (let round = 0; round < 3; round++) {
      await db.recursiveDelete(db.collection("reviews"));
      const [r1, r2] = await Promise.all([seedByRenter(), seedByLender()]);

      await Promise.all([tag(r1), tag(r2)]);

      assert.deepEqual(
        await tags(BY_RENTER),
        { subjectRole: "LENDER", visible: true },
        `round ${round}`,
      );
      assert.deepEqual(
        await tags(BY_LENDER),
        { subjectRole: "RENTER", visible: true },
        `round ${round}`,
      );
    }
  });

  test("a counterpart from before tagging gets visible but no role", async () => {
    await seedByRenter();

    await tag(await seedByLender());

    const counterpart = await read(BY_RENTER);
    assert.equal(counterpart.visible, true);
    assert.equal("subjectRole" in counterpart, false);
  });

  test("a review already visible stays visible when it has no counterpart", async () => {
    await tag(await seedByRenter({ visible: true }));

    assert.deepEqual(await tags(BY_RENTER), { subjectRole: "LENDER", visible: true });
  });

  test("a review whose booking is missing is left untouched, with a warning naming only its id", async () => {
    const id = await seedByRenter({ bookingId: "gone" });

    await tag(id);

    const untouched = await read(id);
    assert.equal("subjectRole" in untouched, false);
    assert.equal("visible" in untouched, false);
    assert.deepEqual(
      warn.mock.calls.map((call) => call.arguments),
      [["Review not tagged", { reviewId: id }]],
    );
  });

  test("a review about someone who isn't a party is left untouched, with a warning", async () => {
    const id = await seedReview(RENTER, "eve-uid");

    await tag(id);

    const untouched = await read(id);
    assert.equal("subjectRole" in untouched, false);
    assert.equal("visible" in untouched, false);
    assert.deepEqual(
      warn.mock.calls.map((call) => call.arguments),
      [["Review not tagged", { reviewId: id }]],
    );
  });

  test("a review that doesn't exist resolves quietly and creates nothing", async () => {
    await tag("b1_nobody");

    assert.equal((await db.doc("reviews/b1_nobody").get()).exists, false);
    assert.equal((await db.collection("reviews").get()).size, 0);
    assert.equal(warn.mock.callCount(), 0);
  });

  test("the same people's review of another booking is left untouched", async () => {
    await seedBooking("b2");
    const other = await seedByLender({ bookingId: "b2" });

    await tag(await seedByRenter());

    const untouched = await read(other);
    assert.equal("subjectRole" in untouched, false);
    assert.equal("visible" in untouched, false);
    assert.deepEqual(await tags(BY_RENTER), { subjectRole: "LENDER", visible: false });
  });

  test("a tagged review produces no warning", async () => {
    await tag(await seedByRenter());

    assert.equal(warn.mock.callCount(), 0);
  });
});
