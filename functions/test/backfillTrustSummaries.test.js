// Co-authored-by: Claude Code (Claude Opus 5.5)
import assert from "node:assert/strict";
import { execFile } from "node:child_process";
import { fileURLToPath } from "node:url";
import { promisify } from "node:util";
import { after, beforeEach, describe, test } from "node:test";
import { deleteApp, initializeApp } from "firebase-admin/app";
import { getFirestore } from "firebase-admin/firestore";
import { backfillTrustSummaries } from "../src/backfillTrustSummaries.js";

const PROJECT_ID = "demo-polybazaar";
const LENDER = "lender-uid";
const RENTER = "renter-uid";
const EMPTY = { count: 0, average: null };
const FUNCTIONS_DIR = fileURLToPath(new URL("..", import.meta.url));

const EMULATOR_HOST = process.env.FIRESTORE_EMULATOR_HOST;
assert.ok(
  EMULATOR_HOST,
  "FIRESTORE_EMULATOR_HOST is unset: run these tests with `npm test`, which starts the emulator",
);

const app = initializeApp({ projectId: PROJECT_ID }, "backfill-trust-summaries-test");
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

// Writes a review already tagged by tagReview, visible unless `extra` says otherwise; returns its ref.
async function seedReview(subjectUid, subjectRole, { rating = 4, ...extra } = {}) {
  const ref = db.doc(`reviews/r${nextReview++}`);
  await ref.set({
    bookingId: `b${nextReview}`,
    authorUid: `author-${nextReview}`,
    subjectUid,
    subjectRole,
    visible: true,
    rating,
    comment: "Great",
    ...extra,
  });
  return ref;
}

// One visible review about the lender (5) and one about the renter (3).
async function seedTwoUsers() {
  await seedReview(LENDER, "LENDER", { rating: 5 });
  await seedReview(RENTER, "RENTER", { rating: 3 });
}

const backfill = (options) => backfillTrustSummaries(db, options);

async function readSummary(uid) {
  return (await db.doc(`trustSummaries/${uid}`).get()).data();
}

async function summaryIds() {
  return (await db.collection("trustSummaries").listDocuments()).map((ref) => ref.id).sort();
}

describe("backfillTrustSummaries", () => {
  test("visible reviews about two users write both summaries", async () => {
    await seedTwoUsers();

    assert.deepEqual(await backfill(), { users: 2, written: 2 });

    assert.deepEqual(await readSummary(LENDER), {
      asLender: { count: 1, average: 5 },
      asRenter: EMPTY,
    });
    assert.deepEqual(await readSummary(RENTER), {
      asLender: EMPTY,
      asRenter: { count: 1, average: 3 },
    });
  });

  test("hidden reviews only write no summary", async () => {
    await seedReview(LENDER, "LENDER", { visible: false });

    assert.deepEqual(await backfill(), { users: 0, written: 0 });

    assert.deepEqual(await summaryIds(), []);
  });

  test("a visible review without a subject is skipped", async () => {
    await seedReview(LENDER, "LENDER");
    await seedReview("", "RENTER");

    assert.deepEqual(await backfill(), { users: 1, written: 1 });

    assert.deepEqual(await summaryIds(), [LENDER]);
  });

  test("a dry run writes nothing and counts what a real run would write", async () => {
    await seedTwoUsers();

    assert.deepEqual(await backfill({ dryRun: true }), { users: 2, written: 2 });

    assert.deepEqual(await summaryIds(), []);
  });

  test("a second run writes nothing", async () => {
    await seedTwoUsers();
    await backfill();
    const before = await db.collection("trustSummaries").get();

    assert.deepEqual(await backfill(), { users: 2, written: 0 });

    const afterRun = await db.collection("trustSummaries").get();
    afterRun.docs.forEach((snapshot, i) => {
      assert.ok(snapshot.updateTime.isEqual(before.docs[i].updateTime), `${snapshot.id} was written`);
    });
  });

  test("a summary left too high after a review was deleted by hand is corrected", async () => {
    await seedReview(LENDER, "LENDER", { rating: 5 });
    const deleted = await seedReview(LENDER, "LENDER", { rating: 1 });
    await backfill();
    await deleted.delete();

    assert.deepEqual(await backfill(), { users: 1, written: 1 });

    assert.deepEqual(await readSummary(LENDER), {
      asLender: { count: 1, average: 5 },
      asRenter: EMPTY,
    });
  });

  test("a summary whose only visible review was deleted goes back to two empty roles", async () => {
    const deleted = await seedReview(LENDER, "LENDER", { rating: 5 });
    await backfill();
    await deleted.delete();

    assert.deepEqual(await backfill(), { users: 1, written: 1 });

    assert.deepEqual(await readSummary(LENDER), { asLender: EMPTY, asRenter: EMPTY });
  });
});

describe("scripts/backfillTrustSummaries.js", () => {
  // Runs the script from functions/ on the test emulator, resolving with its exit code and output.
  async function runScript(...args) {
    try {
      const { stdout, stderr } = await promisify(execFile)(
        process.execPath,
        ["scripts/backfillTrustSummaries.js", ...args],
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
    assert.match(stderr, /^Missing --project\.\nUsage: node scripts\/backfillTrustSummaries\.js/);
  });

  test("an unknown option exits with code 2 and prints the usage", async () => {
    const { code, stderr } = await runScript("--project", PROJECT_ID, "--force");

    assert.equal(code, 2);
    assert.match(
      stderr,
      /Usage: node scripts\/backfillTrustSummaries\.js --project <project id> \[--dry-run\]/,
    );
  });

  test("a dry run on the emulator prints what it would write and writes nothing", async () => {
    await seedTwoUsers();

    const { code, stdout } = await runScript("--project", PROJECT_ID, "--dry-run");

    assert.equal(code, 0);
    assert.deepEqual(stdout.trim().split("\n"), [
      `Project ${PROJECT_ID} (emulator), dry run: nothing is written`,
      "Users checked (a visible review or a summary): 2",
      "Summaries that would be written: 2",
    ]);
    assert.deepEqual(await summaryIds(), []);
  });

  test("a real run on the emulator writes the summaries and prints how many", async () => {
    await seedTwoUsers();

    const { code, stdout } = await runScript("--project", PROJECT_ID);

    assert.equal(code, 0);
    assert.deepEqual(stdout.trim().split("\n"), [
      `Project ${PROJECT_ID} (emulator)`,
      "Users checked (a visible review or a summary): 2",
      "Summaries written: 2",
    ]);
    assert.deepEqual(await summaryIds(), [LENDER, RENTER]);
  });
});
