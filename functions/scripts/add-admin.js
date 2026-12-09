// Co-authored-by: Claude Code (Claude Opus 5.5)
// Makes a signed-up user an admin who is notified of escrow disputes (#561):
//   node scripts/add-admin.js <email>
// Runs with the admin SDK and Application Default Credentials (`gcloud auth application-default
// login`), against the project in GOOGLE_CLOUD_PROJECT. The email stays out of the repository:
// only the uid's document, `admins/{uid}`, is written.
import { initializeApp } from "firebase-admin/app";
import { getAuth } from "firebase-admin/auth";
import { FieldValue, getFirestore } from "firebase-admin/firestore";

const email = process.argv[2];
if (email == null) {
  console.error("Usage: node scripts/add-admin.js <email>");
  process.exit(1);
}

initializeApp();
const user = await getAuth().getUserByEmail(email);
await getFirestore().doc(`admins/${user.uid}`).set({ addedAt: FieldValue.serverTimestamp() });
console.log(`${user.uid} is now an admin`);
