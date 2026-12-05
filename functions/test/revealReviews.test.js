// Co-authored-by: Claude Code (Claude Opus 5.5)
import assert from "node:assert/strict";
import { after, afterEach, beforeEach, describe, mock, test } from "node:test";
import { deleteApp, initializeApp } from "firebase-admin/app";
import { getFirestore, Timestamp } from "firebase-admin/firestore";
import { logger } from "firebase-functions";
import { revealOldReviews } from "../src/revealReviews.js";
import { tagReview } from "../src/tagReview.js";

const PROJECT_ID = "demo-polybazaar";
const RENTER = "renter-uid";
const LENDER = "lender-uid";
const DAY = 24 * 60 * 60 * 1000;
const NOW = new Date("2026-12-05T12:00:00Z");

const EMULATOR_HOST = process.env.FIRESTORE_EMULATOR_HOST;
assert.ok(
  EMULATOR_HOST,
  "FIRESTORE_EMULATOR_HOST is unset: run these tests with `npm test`, which starts the emulator",
);

const app = initializeApp({ projectId: PROJECT_ID }, "reveal-reviews-test");
const db = getFirestore(app);

after(() => deleteApp(app));

let info;

beforeEach(async () => {
  const cleared = await fetch(
    `http://${EMULATOR_HOST}/emulator/v1/projects/${PROJECT_ID}/databases/(default)/documents`,
    { method: "DELETE" },
  );
  assert.ok(cleared.ok, `Clearing the emulator failed: ${cleared.status}`);
  await seedBooking("b1");
  info = mock.method(logger, "info", () => {});
  mock.method(logger, "warn", () => {});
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

// Writes a review written `daysAgo` days before NOW, tagged as #611 does unless `extra` says
// otherwise (a field set to undefined is left out); returns its id, `${bookingId}_${authorUid}`.
async function seedReview(authorUid, subjectUid, { bookingId = "b1", daysAgo, ...extra } = {}) {
  const id = `${bookingId}_${authorUid}`;
  const fields = {
    bookingId,
    authorUid,
    subjectUid,
    rating: 4,
    comment: "Great",
    createdAt: Timestamp.fromMillis(NOW.getTime() - daysAgo * DAY),
    subjectRole: subjectUid === LENDER ? "LENDER" : "RENTER",
    visible: false,
    ...extra,
  };
  for (const key of Object.keys(fields)) if (fields[key] === undefined) delete fields[key];
  await db.doc(`reviews/${id}`).set(fields);
  return id;
}
const seedByRenter = (extra) => seedReview(RENTER, LENDER, extra);
const seedByLender = (extra) => seedReview(LENDER, RENTER, extra);

const reveal = () => revealOldReviews(db, NOW);

const snapshot = (reviewId) => db.doc(`reviews/${reviewId}`).get();

async function read(reviewId) {
  return (await snapshot(reviewId)).data();
}

// Makes db.bulkWriter() hand out writers whose update of `reviewId` does `onUpdate` instead, to
// make that one write fail.
function stubUpdateOf(reviewId, onUpdate) {
  const real = db.bulkWriter.bind(db);
  mock.method(db, "bulkWriter", () => {
    const writer = real();
    const update = writer.update.bind(writer);
    writer.update = (ref, data) =>
      ref.id === reviewId ? onUpdate(writer, update, ref, data) : update(ref, data);
    return writer;
  });
}

// Deletes `reviewId` once the job's query has found it, before any write. Not through the job's
// writer: a BulkWriter doesn't order two writes to one document, so its update could go first.
function deleteAfterQuery(reviewId) {
  const realCollection = db.collection.bind(db);
  mock.method(db, "collection", (path) => {
    const collection = realCollection(path);
    if (path !== "reviews") return collection;
    return {
      where: (...filter) => {
        const query = collection.where(...filter);
        return {
          get: async () => {
            const found = await query.get();
            await db.doc(`reviews/${reviewId}`).delete();
            return found;
          },
        };
      },
    };
  });
}

describe("revealOldReviews", () => {
  test("a hidden review written 8 days ago becomes visible, its other fields unchanged", async () => {
    const id = await seedByRenter({ daysAgo: 8 });
    const before = await read(id);

    await reveal();

    assert.deepEqual(await read(id), { ...before, visible: true });
  });

  test("a hidden review written 6 days ago stays hidden", async () => {
    const id = await seedByRenter({ daysAgo: 6 });

    const count = await reveal();

    assert.equal(count, 0);
    assert.equal((await read(id)).visible, false);
  });

  test("a hidden review written exactly 7 days ago becomes visible", async () => {
    const id = await seedByRenter({ daysAgo: 7 });

    await reveal();

    assert.equal((await read(id)).visible, true);
  });

  test("an old review already visible isn't written again", async () => {
    const id = await seedByRenter({ daysAgo: 8, visible: true });
    const before = await snapshot(id);

    const count = await reveal();

    assert.equal(count, 0);
    assert.ok((await snapshot(id)).updateTime.isEqual(before.updateTime), "the review was written");
  });

  test("an old review from before tagging, without visible, is left to the backfill", async () => {
    const id = await seedByRenter({ daysAgo: 8, subjectRole: undefined, visible: undefined });
    const before = await snapshot(id);

    const count = await reveal();

    const afterRun = await snapshot(id);
    assert.equal(count, 0);
    assert.equal("visible" in afterRun.data(), false);
    assert.ok(afterRun.updateTime.isEqual(before.updateTime), "the review was written");
  });

  test("several old reviews are shown in one run, which returns and logs their number once", async () => {
    await seedBooking("b2");
    await seedBooking("b3");
    const old = [
      await seedByRenter({ daysAgo: 8 }),
      await seedByLender({ bookingId: "b2", daysAgo: 10 }),
      await seedByRenter({ bookingId: "b3", daysAgo: 30 }),
    ];
    const recent = await seedByLender({ daysAgo: 1 });

    const count = await reveal();

    assert.equal(count, 3);
    for (const id of old) assert.equal((await read(id)).visible, true, id);
    assert.equal((await read(recent)).visible, false);
    assert.deepEqual(
      info.mock.calls.map((call) => call.arguments),
      [["Reviews made visible", { count: 3 }]],
    );
  });

  test("a run that shows nothing logs nothing", async () => {
    await seedByRenter({ daysAgo: 6 });

    await reveal();

    assert.equal(info.mock.callCount(), 0);
  });

  test("a review deleted before its write is skipped, not recreated, and the others are shown", async () => {
    await seedBooking("b2");
    const gone = await seedByRenter({ daysAgo: 8 });
    const kept = await seedByLender({ bookingId: "b2", daysAgo: 8 });
    // The query finds it, then it's deleted, so its update fails with NOT_FOUND.
    deleteAfterQuery(gone);

    const count = await reveal();

    assert.equal(count, 1);
    assert.equal((await snapshot(gone)).exists, false);
    assert.equal((await read(kept)).visible, true);
    assert.deepEqual(
      info.mock.calls.map((call) => call.arguments),
      [["Reviews made visible", { count: 1 }]],
    );
  });

  test("a write failing for another reason fails the run after the others are shown", async () => {
    await seedBooking("b2");
    const failing = await seedByRenter({ daysAgo: 8 });
    const kept = await seedByLender({ bookingId: "b2", daysAgo: 8 });
    const denied = Object.assign(new Error("denied"), { code: 7 });
    stubUpdateOf(failing, () => Promise.reject(denied));

    await assert.rejects(reveal(), denied);

    assert.equal((await read(failing)).visible, false);
    assert.equal((await read(kept)).visible, true);
  });

  test("a second run shows nothing more", async () => {
    await seedByRenter({ daysAgo: 8 });
    await reveal();

    assert.equal(await reveal(), 0);
  });

  test("the job and the counter-review's tagging at the same time leave both reviews visible", async () => {
    // The renter's review is 8 days old and hidden; the lender reviews back as the job runs. The job
    // only writes true and the trigger never hides a shown review, so neither order hides anything.
    // Each round can take seconds while the emulator makes the writes wait, so only a few.
    for (let round = 0; round < 3; round++) {
      await db.recursiveDelete(db.collection("reviews"));
      const byRenter = await seedByRenter({ daysAgo: 8 });
      const byLender = await seedByLender({ daysAgo: 0, subjectRole: undefined, visible: undefined });

      await Promise.all([reveal(), tagReview(db, { reviewId: byLender })]);

      const renterReview = await read(byRenter);
      const lenderReview = await read(byLender);
      assert.deepEqual(
        { subjectRole: renterReview.subjectRole, visible: renterReview.visible },
        { subjectRole: "LENDER", visible: true },
        `round ${round}`,
      );
      assert.deepEqual(
        { subjectRole: lenderReview.subjectRole, visible: lenderReview.visible },
        { subjectRole: "RENTER", visible: true },
        `round ${round}`,
      );
    }
  });
});
