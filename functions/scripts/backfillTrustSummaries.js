// Co-authored-by: Claude Code (Claude Opus 5.5)
// Writes the trust summary (average ratings as a lender and as a renter) of every user whose
// reviews were already visible before onReviewUpdated was deployed. Run it once, after the first
// deploy of onReviewUpdated; running it again changes nothing. From functions/, with your own
// Google account (no key file):
//
//   gcloud auth application-default login
//   node scripts/backfillTrustSummaries.js --project <project id> --dry-run  # writes nothing
//   node scripts/backfillTrustSummaries.js --project <project id>
//
// With FIRESTORE_EMULATOR_HOST set (as under `firebase emulators:exec`) it uses the emulator.
import { parseArgs } from "node:util";
import { initializeApp } from "firebase-admin/app";
import { getFirestore } from "firebase-admin/firestore";
import { backfillTrustSummaries } from "../src/backfillTrustSummaries.js";

const USAGE = "Usage: node scripts/backfillTrustSummaries.js --project <project id> [--dry-run]";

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
  const { users, written } = await backfillTrustSummaries(db, { dryRun });
  console.log(`Users checked (a visible review or a summary): ${users}`);
  console.log(`Summaries ${dryRun ? "that would be " : ""}written: ${written}`);
} catch (error) {
  console.error(`Backfill failed: ${error.message}`);
  process.exit(1);
}
