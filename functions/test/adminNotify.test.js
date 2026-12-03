// Co-authored-by: Claude Code (Claude Opus 5.5)
import assert from "node:assert/strict";
import { after, beforeEach, describe, test } from "node:test";
import { deleteApp, initializeApp } from "firebase-admin/app";
import { getFirestore } from "firebase-admin/firestore";
import { checkOverdueEscrows, notifyDispute } from "../src/adminNotify.js";

const PROJECT_ID = "demo-polybazaar";
const RENTER = "renter-uid";
const LENDER = "lender-uid";
const ADMINS = ["admin-1", "admin-2"];
const RENTER_WALLET = "0x1111111111111111111111111111111111111111";
const LENDER_WALLET = "0x2222222222222222222222222222222222222222";

const EMULATOR_HOST = process.env.FIRESTORE_EMULATOR_HOST;
assert.ok(
  EMULATOR_HOST,
  "FIRESTORE_EMULATOR_HOST is unset: run these tests with `npm test`, which starts the emulator",
);

const app = initializeApp({ projectId: PROJECT_ID }, "admin-notify-test");
const db = getFirestore(app);

after(() => deleteApp(app));

// A funded USDC booking at 12.5 a day on epoch days 100–102 (deadline 105), two admins with one
// device each, and the users' wallets for the sync.
const funded = {
  listingId: "l1",
  renterUid: RENTER,
  lenderUid: LENDER,
  days: [100, 101, 102],
  status: "CONFIRMED",
  paymentMethod: "USDC",
  agreedPrice: 12.5,
  payment: { state: "FUNDED", amount: 37.5, txHash: "0xdeposit" },
};

beforeEach(async () => {
  const cleared = await fetch(
    `http://${EMULATOR_HOST}/emulator/v1/projects/${PROJECT_ID}/databases/(default)/documents`,
    { method: "DELETE" },
  );
  assert.ok(cleared.ok, `Clearing the emulator failed: ${cleared.status}`);
  for (const uid of ADMINS) {
    await db.doc(`admins/${uid}`).set({ addedAt: 1 });
    await db.doc(`users/${uid}/devices/${uid}-phone`).set({ updatedAt: 1 });
  }
  await db.doc(`users/${RENTER}`).set({ walletAddress: RENTER_WALLET });
  await db.doc(`users/${LENDER}`).set({ walletAddress: LENDER_WALLET });
});

// Records each send, by device.
function fakeMessaging() {
  const sent = [];
  return {
    sent,
    async sendEachForMulticast(message) {
      sent.push(...message.fids.map((fid) => ({ fid, data: message.data })));
      return { responses: message.fids.map(() => ({ success: true })), successCount: 1, failureCount: 0 };
    },
  };
}

// The escrow onchain, in `state` (1 Funded, 2 Released, 3 Refunded), or unreadable with `fail`.
function fakeChain(state, fail = false) {
  return {
    async readEscrow() {
      if (fail) throw new Error("RPC down");
      return { renter: RENTER_WALLET, amount: 37_500_000n, lender: LENDER_WALLET, state };
    },
    async readReceipt() {
      return null;
    },
  };
}

const notifiedAt = async (id) => (await db.doc(`bookings/${id}`).get()).get("adminNotifiedAt");

describe("notifyDispute", () => {
  test("tells every admin once the renter's refund meets the lender's satisfaction", async () => {
    const before = { ...funded, renterRefundRequested: true };
    const afterUpdate = { ...before, lenderSatisfied: true };
    await db.doc("bookings/b1").set(afterUpdate);
    const messaging = fakeMessaging();

    await notifyDispute(db, messaging, { bookingId: "b1" }, { before, after: afterUpdate });

    assert.deepEqual(messaging.sent.map((s) => s.fid).sort(), ["admin-1-phone", "admin-2-phone"]);
    assert.equal(messaging.sent[0].data.type, "escrow_dispute");
    assert.equal(messaging.sent[0].data.reason, "dispute");
    assert.ok(await notifiedAt("b1"));
  });

  test("other updates notify no admin", async () => {
    await db.doc("bookings/b1").set(funded);
    const messaging = fakeMessaging();

    await notifyDispute(db, messaging, { bookingId: "b1" }, {
      before: funded,
      after: { ...funded, renterRefundRequested: true },
    });

    assert.equal(messaging.sent.length, 0);
    assert.equal(await notifiedAt("b1"), undefined);
  });
});

describe("checkOverdueEscrows", () => {
  test("tells the admins about a booking still funded after the deadline, once", async () => {
    await db.doc("bookings/late").set(funded);
    await db.doc("bookings/recent").set({ ...funded, days: [200] });
    const messaging = fakeMessaging();

    await checkOverdueEscrows(db, messaging, fakeChain(1), 106);
    await checkOverdueEscrows(db, messaging, fakeChain(1), 107);

    assert.equal(messaging.sent.length, 2, "two admins, one day");
    assert.ok(messaging.sent.every((s) => s.data.bookingId === "late" && s.data.reason === "deadline"));
    assert.equal(await notifiedAt("recent"), undefined);
  });

  test("an escrow settled onchain without the app knowing is synced, not reported", async () => {
    await db.doc("bookings/late").set(funded);
    const messaging = fakeMessaging();

    await checkOverdueEscrows(db, messaging, fakeChain(2), 106);

    assert.equal(messaging.sent.length, 0);
    assert.equal((await db.doc("bookings/late").get()).get("payment.state"), "RELEASED");
  });

  test("when the chain can't be read, the admins are still told", async () => {
    await db.doc("bookings/late").set(funded);
    const messaging = fakeMessaging();

    await checkOverdueEscrows(db, messaging, fakeChain(1, true), 106);

    assert.equal(messaging.sent.length, 2);
  });
});
