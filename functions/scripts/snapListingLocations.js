// Co-authored-by: Claude Code (Claude Opus 5.5)
// Snaps the location of every listing saved before #479 to the app's 0.02° grid, so no listing
// keeps the exact point its lender picked (#524). Run it once, after #479 and #480 are deployed;
// running it again changes nothing. From functions/, with your own Google account (no key file):
//
//   gcloud auth application-default login
//   node scripts/snapListingLocations.js --project <project id> --dry-run  # writes nothing
//   node scripts/snapListingLocations.js --project <project id>
//
// With FIRESTORE_EMULATOR_HOST set (as under `firebase emulators:exec`) it uses the emulator.
import { parseArgs } from "node:util";
import { initializeApp } from "firebase-admin/app";
import { getFirestore } from "firebase-admin/firestore";
import { snapListingLocations } from "../src/snapListingLocations.js";

const USAGE = "Usage: node scripts/snapListingLocations.js --project <project id> [--dry-run]";

let options;
try {
  ({ values: options } = parseArgs({
    options: { project: { type: "string" }, "dry-run": { type: "boolean", default: false } },
  }));
} catch (error) {
  console.error(`${error.message}\n${USAGE}`);
  process.exit(2);
}
if (!options.project) {
  console.error(`Missing --project.\n${USAGE}`);
  process.exit(2);
}

const dryRun = options["dry-run"];
const target = process.env.FIRESTORE_EMULATOR_HOST ? " (emulator)" : "";
console.log(`Project ${options.project}${target}${dryRun ? ", dry run: nothing is written" : ""}`);

try {
  const db = getFirestore(initializeApp({ projectId: options.project }));
  const { listings, snapped, unreadable, editedMeanwhile } = await snapListingLocations(db, {
    dryRun,
  });
  console.log(`Listings with a location: ${listings}`);
  console.log(`Locations ${dryRun ? "that would be " : ""}snapped to the grid: ${snapped}`);
  // Left alone: worth a look by hand, or a second run.
  if (unreadable > 0) console.log(`Unreadable locations, left as they are: ${unreadable}`);
  if (editedMeanwhile > 0) {
    console.log(`Edited during the run, left as they are (run again): ${editedMeanwhile}`);
  }
} catch (error) {
  console.error(`Snapping failed: ${error.message}`);
  process.exit(1);
}
