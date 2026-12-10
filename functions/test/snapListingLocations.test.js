// Co-authored-by: Claude Code (Claude Opus 5.5)
import assert from "node:assert/strict";
import { execFile } from "node:child_process";
import { fileURLToPath } from "node:url";
import { promisify } from "node:util";
import { after, beforeEach, describe, test } from "node:test";
import { deleteApp, initializeApp } from "firebase-admin/app";
import { getFirestore } from "firebase-admin/firestore";
import { snapListingLocations, snapToGrid } from "../src/snapListingLocations.js";

const PROJECT_ID = "demo-polybazaar";
const FUNCTIONS_DIR = fileURLToPath(new URL("..", import.meta.url));
// A lender's exact point near the Rolex Learning Center, and where the app snaps it.
const EXACT = { latitude: 46.51851, longitude: 6.56824, name: "Rolex Learning Center" };
const SNAPPED = { latitude: 46.52, longitude: 6.56, name: "Rolex Learning Center" };

const EMULATOR_HOST = process.env.FIRESTORE_EMULATOR_HOST;
assert.ok(
  EMULATOR_HOST,
  "FIRESTORE_EMULATOR_HOST is unset: run these tests with `npm test`, which starts the emulator",
);

const app = initializeApp({ projectId: PROJECT_ID }, "snap-listing-locations-test");
const db = getFirestore(app);

after(() => deleteApp(app));

beforeEach(async () => {
  const cleared = await fetch(
    `http://${EMULATOR_HOST}/emulator/v1/projects/${PROJECT_ID}/databases/(default)/documents`,
    { method: "DELETE" },
  );
  assert.ok(cleared.ok, `Clearing the emulator failed: ${cleared.status}`);
});

// An old listing with an exact point, a new one already snapped, and one without a location.
async function seedListings() {
  await db.doc("listings/old").set({ title: "Drill", location: EXACT });
  await db.doc("listings/new").set({ title: "Tent", location: SNAPPED });
  await db.doc("listings/none").set({ title: "Tutoring" });
}

async function location(id) {
  return (await db.doc(`listings/${id}`).get()).get("location");
}

describe("snapToGrid", () => {
  test("snaps to 0.02° as ListingLocation.approximate does, and twice changes nothing", () => {
    assert.equal(snapToGrid(46.51851), 46.52);
    assert.equal(snapToGrid(6.56824), 6.56);
    // A half step rounds up, as Kotlin's Math.round does.
    assert.equal(snapToGrid(6.57), 6.58);
    assert.equal(snapToGrid(-73.98765), -73.98);
    assert.equal(snapToGrid(snapToGrid(46.51851)), 46.52);
  });
});

describe("snapListingLocations", () => {
  test("snaps an old listing's point, keeps its name and other fields, leaves the rest", async () => {
    await seedListings();

    assert.deepEqual(await snapListingLocations(db), {
      listings: 2,
      snapped: 1,
      unreadable: 0,
      editedMeanwhile: 0,
    });

    assert.deepEqual(await location("old"), SNAPPED);
    assert.equal((await db.doc("listings/old").get()).get("title"), "Drill");
    assert.deepEqual(await location("new"), SNAPPED);
    assert.equal(await location("none"), undefined);
  });

  test("a dry run writes nothing and counts what a real run would snap", async () => {
    await seedListings();

    const counts = await snapListingLocations(db, { dryRun: true });

    assert.equal(counts.snapped, 1);
    assert.deepEqual(await location("old"), EXACT);
  });

  test("a second run writes nothing", async () => {
    await seedListings();
    await snapListingLocations(db);
    const before = (await db.doc("listings/old").get()).updateTime;

    assert.equal((await snapListingLocations(db)).snapped, 0);

    assert.ok((await db.doc("listings/old").get()).updateTime.isEqual(before), "old was written");
  });

  test("a location whose coordinates aren't numbers is counted and left alone", async () => {
    const broken = { latitude: "46.5", longitude: 6.56, name: "EPFL" };
    await db.doc("listings/broken").set({ location: broken });

    const counts = await snapListingLocations(db);

    assert.deepEqual(counts, { listings: 1, snapped: 0, unreadable: 1, editedMeanwhile: 0 });
    assert.deepEqual(await location("broken"), broken);
  });

  test("a listing its lender edits during the run keeps the lender's new point", async () => {
    await seedListings();
    const edited = { latitude: 46.5, longitude: 6.6, name: "Lausanne Gare" };
    // Reads the listings, then the lender saves a new (already snapped) point before the write.
    const racing = {
      collection: (name) => ({
        get: async () => {
          const read = await db.collection(name).get();
          await db.doc("listings/old").update({ location: edited });
          return read;
        },
      }),
    };

    const counts = await snapListingLocations(racing);

    assert.equal(counts.snapped, 0);
    assert.equal(counts.editedMeanwhile, 1);
    assert.deepEqual(await location("old"), edited);
  });
});

describe("scripts/snapListingLocations.js", () => {
  // Runs the script from functions/ on the test emulator, resolving with its exit code and output.
  async function runScript(...args) {
    try {
      const { stdout, stderr } = await promisify(execFile)(
        process.execPath,
        ["scripts/snapListingLocations.js", ...args],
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
    assert.match(stderr, /^Missing --project\.\nUsage: node scripts\/snapListingLocations\.js/);
  });

  test("a dry run on the emulator prints what it would snap and writes nothing", async () => {
    await seedListings();

    const { code, stdout } = await runScript("--project", PROJECT_ID, "--dry-run");

    assert.equal(code, 0);
    assert.deepEqual(stdout.trim().split("\n"), [
      `Project ${PROJECT_ID} (emulator), dry run: nothing is written`,
      "Listings with a location: 2",
      "Locations that would be snapped to the grid: 1",
    ]);
    assert.deepEqual(await location("old"), EXACT);
  });

  test("a real run on the emulator snaps the old listing and prints how many", async () => {
    await seedListings();

    const { code, stdout } = await runScript("--project", PROJECT_ID);

    assert.equal(code, 0);
    assert.deepEqual(stdout.trim().split("\n"), [
      `Project ${PROJECT_ID} (emulator)`,
      "Listings with a location: 2",
      "Locations snapped to the grid: 1",
    ]);
    assert.deepEqual(await location("old"), SNAPPED);
  });
});
