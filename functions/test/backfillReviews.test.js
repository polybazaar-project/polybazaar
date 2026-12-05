// Co-authored-by: Claude Code (Claude Opus 5.5)
import assert from "node:assert/strict";
import { execFile } from "node:child_process";
import { fileURLToPath } from "node:url";
import { promisify } from "node:util";
import { after, afterEach, beforeEach, describe, mock, test } from "node:test";
import { deleteApp, initializeApp } from "firebase-admin/app";
import { getFirestore, Timestamp } from "firebase-admin/firestore";
import { logger } from "firebase-functions";
import { backfillReviews } from "../src/backfillReviews.js";

const PROJECT_ID = "demo-polybazaar";
const RENTER = "renter-uid";
const LENDER = "lender-uid";
const DAY = 24 * 60 * 60 * 1000;
const NOW = new Date("2026-12-05T12:00:00Z");
const FUNCTIONS_DIR = fileURLToPath(new URL("..", import.meta.url));

const EMULATOR_HOST = process.env.FIRESTORE_EMULATOR_HOST;
assert.ok(
  EMULATOR_HOST,
  "FIRESTORE_EMULATOR_HOST is unset: run these tests with `npm test`, which starts the emulator",
);

const app = initializeApp({ projectId: PROJECT_ID }, "backfill-reviews-test");
const db = getFirestore(app);

after(() => deleteApp(app));

beforeEach(async () => {
  const cleared = await fetch(
    `http://${EMULATOR_HOST}/emulator/v1/projects/${PROJECT_ID}/databases/(default)/documents`,
    { method: "DELETE" },
  );
  assert.ok(cleared.ok, `Clearing the emulator failed: ${cleared.status}`);
  await seedBooking("b1");
  // tagReview warns about reviews it can't tag; revealOldReviews logs its count.
  mock.method(logger, "warn", () => {});
  mock.method(logger, "info", () => {});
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

// Writes a review from before #611 (no subjectRole or visible) written `daysAgo` days before NOW,
// with `extra` for tags already there; returns its id, `${bookingId}_${authorUid}`.
async function seedReview(authorUid, subjectUid, { bookingId = "b1", daysAgo, ...extra } = {}) {
  const id = `${bookingId}_${authorUid}`;
  await db.doc(`reviews/${id}`).set({
    bookingId,
    authorUid,
    subjectUid,
    rating: 4,
    comment: "Great",
    createdAt: Timestamp.fromMillis(NOW.getTime() - daysAgo * DAY),
    ...extra,
  });
  return id;
}
const seedByRenter = (extra) => seedReview(RENTER, LENDER, extra);
const seedByLender = (extra) => seedReview(LENDER, RENTER, extra);

const backfill = (options) => backfillReviews(db, { now: NOW, ...options });

async function read(reviewId) {
  return (await db.doc(`reviews/${reviewId}`).get()).data();
}

// The tags only; a missing one reads as undefined.
async function tags(reviewId) {
  const { subjectRole, visible } = await read(reviewId);
  return { subjectRole, visible };
}

// Every review's last write time, to check a run wrote nothing.
async function updateTimes() {
  const reviews = await db.collection("reviews").get();
  return new Map(reviews.docs.map((doc) => [doc.id, doc.updateTime.toMillis()]));
}

// One review of each kind the backfill meets, with the counts a real run gives.
async function seedOneOfEach() {
  await seedBooking("b2");
  await seedBooking("b3");
  await seedBooking("b4");
  await seedByRenter({ daysAgo: 8 }); // old pair, untagged: 2 tagged
  await seedByLender({ daysAgo: 8 });
  await seedByRenter({ bookingId: "b2", daysAgo: 8 }); // old lone: tagged, then revealed
  await seedByRenter({ bookingId: "b3", daysAgo: 2 }); // recent lone: tagged, stays hidden
  await seedByRenter({ bookingId: "gone", daysAgo: 8 }); // booking missing: skipped
  await seedByLender({ bookingId: "b4", daysAgo: 9, subjectRole: "RENTER", visible: false }); // revealed
  return { tagged: 4, revealed: 2, skipped: 1 };
}

describe("backfillReviews", () => {
  test("both old reviews of a booking get their own role and are visible", async () => {
    const byRenter = await seedByRenter({ daysAgo: 8 });
    const byLender = await seedByLender({ daysAgo: 8 });

    const counts = await backfill();

    assert.deepEqual(counts, { tagged: 2, revealed: 0, skipped: 0 });
    assert.deepEqual(await tags(byRenter), { subjectRole: "LENDER", visible: true });
    assert.deepEqual(await tags(byLender), { subjectRole: "RENTER", visible: true });
  });

  test("an old lone review is tagged, then made visible by the 7-day pass", async () => {
    const id = await seedByRenter({ daysAgo: 8 });

    const counts = await backfill();

    assert.deepEqual(counts, { tagged: 1, revealed: 1, skipped: 0 });
    assert.deepEqual(await tags(id), { subjectRole: "LENDER", visible: true });
  });

  test("a recent lone review is tagged and stays hidden", async () => {
    const id = await seedByLender({ daysAgo: 2 });

    const counts = await backfill();

    assert.deepEqual(counts, { tagged: 1, revealed: 0, skipped: 0 });
    assert.deepEqual(await tags(id), { subjectRole: "RENTER", visible: false });
  });

  test("a review whose booking is gone is left untouched and counted as skipped", async () => {
    const id = await seedByRenter({ bookingId: "gone", daysAgo: 8 });
    const before = await updateTimes();

    const counts = await backfill();

    assert.deepEqual(counts, { tagged: 0, revealed: 0, skipped: 1 });
    assert.deepEqual(await tags(id), { subjectRole: undefined, visible: undefined });
    assert.deepEqual(await updateTimes(), before);
  });

  test("reviews already tagged are left untouched", async () => {
    await seedByRenter({ daysAgo: 8, subjectRole: "LENDER", visible: true });
    await seedByLender({ daysAgo: 2, subjectRole: "RENTER", visible: false });
    const before = await updateTimes();

    const counts = await backfill();

    assert.deepEqual(counts, { tagged: 0, revealed: 0, skipped: 0 });
    assert.deepEqual(await updateTimes(), before);
  });

  test("a dry run writes nothing and returns the counts of the real run", async () => {
    const expected = await seedOneOfEach();
    const before = await updateTimes();

    const planned = await backfill({ dryRun: true });

    assert.deepEqual(planned, expected);
    assert.deepEqual(await updateTimes(), before);
    assert.deepEqual(await backfill(), planned);
  });

  test("a second run finds nothing left to do", async () => {
    await seedByRenter({ daysAgo: 8 });
    await seedByLender({ daysAgo: 8 });
    await seedBooking("b2");
    await seedByRenter({ bookingId: "b2", daysAgo: 8 });
    await seedBooking("b3");
    await seedByRenter({ bookingId: "b3", daysAgo: 2 });
    await backfill();
    const before = await updateTimes();

    const counts = await backfill();

    assert.deepEqual(counts, { tagged: 0, revealed: 0, skipped: 0 });
    assert.deepEqual(await updateTimes(), before);
  });

  test("a second run counts the review it can't tag again, and writes nothing", async () => {
    await seedByRenter({ bookingId: "gone", daysAgo: 8 });
    await backfill();
    const before = await updateTimes();

    const counts = await backfill();

    assert.deepEqual(counts, { tagged: 0, revealed: 0, skipped: 1 });
    assert.deepEqual(await updateTimes(), before);
  });
});

describe("scripts/backfillReviews.js", () => {
  // Runs the script from functions/ on the test emulator, resolving with its exit code and output.
  async function runScript(...args) {
    try {
      const { stdout, stderr } = await promisify(execFile)(
        process.execPath,
        ["scripts/backfillReviews.js", ...args],
        { cwd: FUNCTIONS_DIR },
      );
      return { code: 0, stdout, stderr };
    } catch (error) {
      return { code: error.code, stdout: error.stdout, stderr: error.stderr };
    }
  }

  test("without --project it exits with code 2 and prints the usage", async () => {
    const { code, stderr } = await runScript("--dry-run");

    assert.equal(code, 2);
    assert.match(stderr, /^Missing --project\.\nUsage: node scripts\/backfillReviews\.js/);
  });

  test("an unknown option exits with code 2 and prints the usage", async () => {
    const { code, stderr } = await runScript("--project", PROJECT_ID, "--force");

    assert.equal(code, 2);
    assert.match(stderr, /Usage: node scripts\/backfillReviews\.js --project <project id>/);
  });

  test("a dry run on the emulator prints what it would change and writes nothing", async () => {
    // Its own clock is the real time, so a review from 2020 is old for it too.
    await db.doc(`reviews/b1_${RENTER}`).set({
      bookingId: "b1",
      authorUid: RENTER,
      subjectUid: LENDER,
      rating: 4,
      createdAt: Timestamp.fromDate(new Date("2020-01-01T00:00:00Z")),
    });
    const before = await updateTimes();

    const { code, stdout } = await runScript("--project", PROJECT_ID, "--dry-run");

    assert.equal(code, 0);
    assert.deepEqual(stdout.trim().split("\n"), [
      `Project ${PROJECT_ID} (emulator), dry run: nothing is written`,
      "Reviews would be tagged: 1",
      "Reviews would be made visible: 1",
      "Reviews that can't be tagged (booking gone or subject not a party): 0",
    ]);
    assert.deepEqual(await updateTimes(), before);
  });
});
