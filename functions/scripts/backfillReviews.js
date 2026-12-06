// Co-authored-by: Claude Code (Claude Opus 5.5)
// Tags the reviews written before onReviewCreated was deployed, then shows those 7 days old. Run it
// once, after the first deploy of onReviewCreated and revealReviewsAfterDelay; running it again
// changes nothing. From functions/, with your own Google account (no key file):
//
//   gcloud auth application-default login
//   node scripts/backfillReviews.js --project <project id> --dry-run   # prints, writes nothing
//   node scripts/backfillReviews.js --project <project id>
//
// With FIRESTORE_EMULATOR_HOST set (as under `firebase emulators:exec`) it uses the emulator.
import { parseArgs } from "node:util";
import { initializeApp } from "firebase-admin/app";
import { getFirestore } from "firebase-admin/firestore";
import { backfillReviews } from "../src/backfillReviews.js";

const USAGE = "Usage: node scripts/backfillReviews.js --project <project id> [--dry-run]";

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
  const { tagged, revealed, skipped } = await backfillReviews(db, { dryRun });
  const verb = dryRun ? "would be " : "";
  console.log(`Reviews ${verb}tagged: ${tagged}`);
  console.log(`Reviews ${verb}made visible: ${revealed}`);
  console.log(`Reviews that can't be tagged (booking gone or subject not a party): ${skipped}`);
} catch (error) {
  console.error(`Backfill failed: ${error.message}`);
  process.exit(1);
}
