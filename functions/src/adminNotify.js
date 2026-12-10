// Co-authored-by: Claude Code (Claude Opus 5.5)
// Tells the admins when a USDC escrow needs their decision (#561): a dispute, or a booking still
// funded after the deadline. They then settle it with scripts/resolve-dispute.js, which calls
// RentalEscrow.resolve (contracts/src/RentalEscrow.sol).
import { FieldValue } from "firebase-admin/firestore";
import { logger } from "firebase-functions";
import { becameDisputed, disputePayload, isOverdue } from "./dispute.js";
import { syncEscrowPayment } from "./escrowSync.js";
import { sendToUser } from "./notify.js";

// Admins are the ids of `admins/{uid}`, documents only the server can read or write
// (firestore.rules), added with scripts/add-admin.js. No email in the code or the repository.
async function adminUids(db) {
  const admins = await db.collection("admins").get();
  return admins.docs.map((doc) => doc.id);
}

async function notifyAdmins(db, messaging, bookingId, booking, reason) {
  const uids = await adminUids(db);
  if (uids.length === 0) logger.warn("An escrow needs an admin, but there is none", { bookingId });
  // One admin's failure must not keep the others from hearing about it.
  await Promise.allSettled(
    uids.map((uid) =>
      sendToUser(db, messaging, uid, disputePayload({ bookingId, booking, reason, recipientUid: uid })),
    ),
  );
}

// On a booking update: notifies the admins the moment the answers disagree. `adminNotifiedAt`
// records it so the daily check doesn't notify again for the same booking.
export async function notifyDispute(db, messaging, { bookingId }, { before, after }) {
  if (!becameDisputed(before, after)) return;
  await db.doc(`bookings/${bookingId}`).update({ adminNotifiedAt: FieldValue.serverTimestamp() });
  await notifyAdmins(db, messaging, bookingId, after, "dispute");
}

// Daily: every funded escrow past its deadline that no admin heard of yet. Each is first synced
// from the chain, since a release or refund the app didn't report would otherwise look unsettled.
export async function checkOverdueEscrows(db, messaging, chain, todayEpochDay) {
  const funded = await db.collection("bookings").where("payment.state", "==", "FUNDED").get();
  for (const doc of funded.docs) {
    const booking = doc.data();
    if (booking.adminNotifiedAt != null || !isOverdue(booking, todayEpochDay)) continue;
    try {
      const payment = await syncEscrowPayment(db, chain, { bookingId: doc.id, trusted: true });
      if (payment.state !== "FUNDED") continue;
    } catch (error) {
      // The chain couldn't be read: still tell the admins, who check it themselves.
      logger.warn("Could not sync an overdue escrow", { bookingId: doc.id, code: error.code });
    }
    await doc.ref.update({ adminNotifiedAt: FieldValue.serverTimestamp() });
    await notifyAdmins(db, messaging, doc.id, booking, "deadline");
  }
}
