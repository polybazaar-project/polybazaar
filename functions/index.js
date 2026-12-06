// Co-authored-by: Claude Code (Claude Opus 5.5)
import { initializeApp } from "firebase-admin/app";
import { getFirestore } from "firebase-admin/firestore";
import { getMessaging } from "firebase-admin/messaging";
import { logger } from "firebase-functions";
import { defineString } from "firebase-functions/params";
import { setGlobalOptions } from "firebase-functions/v2";
import {
  onDocumentCreated,
  onDocumentDeleted,
  onDocumentUpdated,
  onDocumentUpdatedWithAuthContext,
} from "firebase-functions/v2/firestore";
import { HttpsError, onCall } from "firebase-functions/v2/https";
import { onSchedule } from "firebase-functions/v2/scheduler";
import { checkOverdueEscrows, notifyDispute } from "./src/adminNotify.js";
import { arcChain } from "./src/chain.js";
import { syncEscrowPayment } from "./src/escrowSync.js";
import { notifyBookingChange, notifyNewMessage, notifyUploadedPhoto } from "./src/notify.js";
import { revealOldReviews } from "./src/revealReviews.js";
import { tagReview } from "./src/tagReview.js";
import { becameVisible } from "./src/trustSummary.js";
import { updateTrustSummary } from "./src/updateTrustSummary.js";

initializeApp();

// The Firestore database is in eur3, and its triggers must run in a region inside it.
// maxInstances caps the cost if a bug or a flood of writes fires the triggers in a loop.
setGlobalOptions({ region: "europe-west1", maxInstances: 10 });

// A message sent offline is created when it syncs, so its notification goes out then.
export const onMessageCreated = onDocumentCreated(
  "conversations/{conversationId}/messages/{messageId}",
  (event) => {
    if (event.data == null) return;
    return notifyNewMessage(getFirestore(), getMessaging(), event.params, event.data.data());
  },
);

export const onMessagePhotoUploaded = onDocumentUpdated(
  "conversations/{conversationId}/messages/{messageId}",
  (event) => {
    if (event.data == null) return;
    return notifyUploadedPhoto(getFirestore(), getMessaging(), event.params, {
      before: event.data.before.data(),
      after: event.data.after.data(),
    });
  },
);

export const onBookingCreated = onDocumentCreated("bookings/{bookingId}", (event) => {
  if (event.data == null) return;
  return notifyBookingChange(getFirestore(), getMessaging(), event.params, {
    before: null,
    after: event.data.data(),
  });
});

// Only a renter withdrawing their request deletes a booking (#400), so no auth context is needed.
export const onBookingDeleted = onDocumentDeleted("bookings/{bookingId}", (event) => {
  if (event.data == null) return;
  return notifyBookingChange(getFirestore(), getMessaging(), event.params, {
    before: event.data.data(),
    after: null,
  });
});

// A booking has no field that says who cancelled it, so the auth context names the writer. The same
// update may also make a USDC escrow disputed, which the admins hear about (#561).
export const onBookingUpdated = onDocumentUpdatedWithAuthContext(
  "bookings/{bookingId}",
  (event) => {
    if (event.data == null) return;
    const change = { before: event.data.before.data(), after: event.data.after.data() };
    return Promise.all([
      notifyBookingChange(getFirestore(), getMessaging(), event.params, change, {
        authType: event.authType,
        authId: event.authId,
      }),
      notifyDispute(getFirestore(), getMessaging(), event.params, change),
    ]);
  },
);

// The deployed RentalEscrow (contracts/README.md) and Arc's RPC, set per project in functions/.env.
// Empty until the escrow is deployed: syncing then fails clearly instead of reading a wrong address.
const ESCROW_ADDRESS = defineString("ESCROW_ADDRESS", { default: "" });
const ARC_RPC_URL = defineString("ARC_RPC_URL", { default: "https://rpc.testnet.arc.io" });

// Called by the app after each escrow transaction (deposit, release, refund) and on refresh (#559):
// reads the escrow and stores it as the booking's `payment`. Signed-in parties only.
export const syncEscrow = onCall(async (request) => {
  if (request.auth == null) throw new HttpsError("unauthenticated", "Sign in to sync a payment");
  if (ESCROW_ADDRESS.value() === "") {
    throw new HttpsError("failed-precondition", "The escrow isn't deployed yet");
  }
  return syncEscrowPayment(getFirestore(), arcChain(ARC_RPC_URL.value(), ESCROW_ADDRESS.value()), {
    uid: request.auth.uid,
    bookingId: request.data?.bookingId,
    txHash: request.data?.txHash,
  });
});

// Every morning, the admins hear of USDC escrows still funded 3 days after the rental (#561).
export const checkEscrowDeadlines = onSchedule(
  { schedule: "every day 09:00", timeZone: "Europe/Zurich" },
  async () => {
    if (ESCROW_ADDRESS.value() === "") return;
    const todayEpochDay = Math.floor(Date.now() / 86_400_000);
    await checkOverdueEscrows(
      getFirestore(),
      getMessaging(),
      arcChain(ARC_RPC_URL.value(), ESCROW_ADDRESS.value()),
      todayEpochDay,
    );
  },
);

// The deployed RentalEscrow (contracts/README.md) and Arc's RPC, set per project in functions/.env.
// Empty until the escrow is deployed: syncing then fails clearly instead of reading a wrong address.
const ESCROW_ADDRESS = defineString("ESCROW_ADDRESS", { default: "" });
const ARC_RPC_URL = defineString("ARC_RPC_URL", { default: "https://rpc.testnet.arc.io" });

// Called by the app after each escrow transaction (deposit, release, refund) and on refresh (#559):
// reads the escrow and stores it as the booking's `payment`. Signed-in parties only.
export const syncEscrow = onCall(async (request) => {
  if (request.auth == null) throw new HttpsError("unauthenticated", "Sign in to sync a payment");
  if (ESCROW_ADDRESS.value() === "") {
    throw new HttpsError("failed-precondition", "The escrow isn't deployed yet");
  }
  return syncEscrowPayment(getFirestore(), arcChain(ARC_RPC_URL.value(), ESCROW_ADDRESS.value()), {
    uid: request.auth.uid,
    bookingId: request.data?.bookingId,
    txHash: request.data?.txHash,
  });
});

// A review written offline is created when it syncs, so it is tagged then.
export const onReviewCreated = onDocumentCreated("reviews/{reviewId}", (event) => {
  if (event.data == null) return;
  return tagReview(getFirestore(), event.params);
});

// A review is shown 7 days after it was written even without a counter-review. Hourly, so lists are
// at most an hour late (a read by id already follows the rules' exact time). It only writes
// visible: true, so it can't fight with onReviewCreated.
export const revealReviewsAfterDelay = onSchedule(
  { schedule: "every 60 minutes" },
  () => revealOldReviews(getFirestore()),
);

// A shown review updates its subject's average ratings. They are recomputed rather than raised by
// one, since a trigger can run twice for the same change.
export const onReviewUpdated = onDocumentUpdated("reviews/{reviewId}", (event) => {
  if (event.data == null) return;
  const before = event.data.before.data();
  const after = event.data.after.data();
  if (!becameVisible({ before, after })) return;
  if (after.subjectUid == null) {
    // The review id alone: no uid, rating or comment in the logs.
    logger.warn("Trust summary not updated", { reviewId: event.params.reviewId });
    return;
  }
  return updateTrustSummary(getFirestore(), { uid: after.subjectUid });
});
