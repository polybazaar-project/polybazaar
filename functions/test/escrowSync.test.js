// Co-authored-by: Claude Code (Claude Opus 5.5)
import assert from "node:assert/strict";
import { after, beforeEach, describe, test } from "node:test";
import { deleteApp, initializeApp } from "firebase-admin/app";
import { getFirestore } from "firebase-admin/firestore";
import { syncEscrowPayment } from "../src/escrowSync.js";
import { pad } from "viem";
import { bookingHash, escrowKey } from "../src/escrow.js";

const PROJECT_ID = "demo-polybazaar";
const RENTER = "renter-uid";
const LENDER = "lender-uid";
const RENTER_WALLET = "0x1111111111111111111111111111111111111111";
const LENDER_WALLET = "0x2222222222222222222222222222222222222222";

const EMULATOR_HOST = process.env.FIRESTORE_EMULATOR_HOST;
assert.ok(
  EMULATOR_HOST,
  "FIRESTORE_EMULATOR_HOST is unset: run these tests with `npm test`, which starts the emulator",
);

const app = initializeApp({ projectId: PROJECT_ID }, "escrow-sync-test");
const db = getFirestore(app);

after(() => deleteApp(app));

// A USDC booking at 12.5 a day for 3 days (#557), and both users' connected wallets (#558).
beforeEach(async () => {
  const cleared = await fetch(
    `http://${EMULATOR_HOST}/emulator/v1/projects/${PROJECT_ID}/databases/(default)/documents`,
    { method: "DELETE" },
  );
  assert.ok(cleared.ok, `Clearing the emulator failed: ${cleared.status}`);
  await db.doc("bookings/b1").set({
    listingId: "l1",
    renterUid: RENTER,
    lenderUid: LENDER,
    days: [20500, 20501, 20502],
    status: "CONFIRMED",
    paymentMethod: "USDC",
    agreedPrice: 12.5,
  });
  await db.doc(`users/${RENTER}`).set({ username: "renter", walletAddress: RENTER_WALLET });
  await db.doc(`users/${LENDER}`).set({ username: "lender", walletAddress: LENDER_WALLET });
});

// The escrow's event topics for a transaction about `bookingId`'s escrow paid by `wallet`.
const eventOf = (bookingId, wallet = RENTER_WALLET) => [["0xsig", bookingHash(bookingId), pad(wallet)]];
const deposited = { status: "success", toEscrow: true, escrowTopics: eventOf("b1") };

// RentalEscrow as the chain would answer for b1, with `state` (0 None … 3 Refunded). Transactions
// listed in `receipts` exist; any other hash isn't mined.
function fakeChain(state, receipts = { "0xdeposit": deposited }) {
  const reads = [];
  return {
    reads,
    async readEscrow(key) {
      reads.push(key);
      return { renter: RENTER_WALLET, amount: 37_500_000n, lender: LENDER_WALLET, state };
    },
    async readReceipt(hash) {
      return receipts[hash] ?? null;
    },
  };
}

const sync = (chain, args = {}) =>
  syncEscrowPayment(db, chain, { uid: RENTER, bookingId: "b1", txHash: "0xdeposit", ...args });

const stored = async () => (await db.doc("bookings/b1").get()).get("payment");

describe("syncEscrowPayment", () => {
  test("stores a deposit as FUNDED, read with the renter's escrow key", async () => {
    const chain = fakeChain(1);
    const payment = await sync(chain);

    assert.deepEqual(payment, { state: "FUNDED", amount: 37.5, txHash: "0xdeposit" });
    assert.deepEqual(await stored(), payment);
    assert.deepEqual(chain.reads, [escrowKey("b1", RENTER_WALLET)]);
  });

  test("the lender can sync too, and a refresh keeps the stored transaction", async () => {
    await sync(fakeChain(1));
    const payment = await sync(fakeChain(2), { uid: LENDER, txHash: undefined });

    assert.deepEqual(payment, { state: "RELEASED", amount: 37.5, txHash: "0xdeposit" });
  });

  test("before any deposit, nothing is stored", async () => {
    assert.deepEqual(await sync(fakeChain(0), { txHash: undefined }), { state: "NONE" });
    assert.equal(await stored(), undefined);
  });

  test("a settled escrow is never put back to FUNDED by a slower sync", async () => {
    await db.doc("bookings/b1").update({
      payment: { state: "REFUNDED", amount: 37.5, txHash: "0xrefund" },
    });
    await sync(fakeChain(1));

    assert.equal((await stored()).state, "REFUNDED");
  });

  test("a settled payment is returned as stored, even after a wallet change", async () => {
    const released = { state: "RELEASED", amount: 37.5, txHash: "0xrelease" };
    await db.doc("bookings/b1").update({ payment: released });
    // Allowed once the escrow is no longer funded (#558).
    await db.doc(`users/${LENDER}`).update({ walletAddress: "0x3333333333333333333333333333333333333333" });
    const chain = fakeChain(2);

    assert.deepEqual(await sync(chain, { uid: LENDER, txHash: undefined }), released);
    assert.deepEqual(chain.reads, []);
  });

  test("only the booking's parties can sync it", async () => {
    await assert.rejects(sync(fakeChain(1), { uid: "eve-uid" }), { code: "permission-denied" });
    // The admin's script (#561) runs trusted.
    const payment = await sync(fakeChain(1), { uid: null, trusted: true });
    assert.equal(payment.state, "FUNDED");
  });

  test("refuses a missing booking, a cash booking and a bad transaction", async () => {
    await assert.rejects(sync(fakeChain(1), { bookingId: "nope" }), { code: "not-found" });
    await assert.rejects(sync(fakeChain(1), { bookingId: "" }), { code: "invalid-argument" });
    await assert.rejects(sync(fakeChain(1), { bookingId: "b1/x/y" }), { code: "invalid-argument" });
    await assert.rejects(sync(fakeChain(1), { txHash: "0xunknown" }), { code: "invalid-argument" });
    const failed = { "0xdeposit": { ...deposited, status: "reverted" } };
    await assert.rejects(sync(fakeChain(1, failed)), { code: "invalid-argument" });
    const elsewhere = { "0xdeposit": { ...deposited, toEscrow: false } };
    await assert.rejects(sync(fakeChain(1, elsewhere)), { code: "invalid-argument" });

    await db.doc("bookings/b1").update({ paymentMethod: "CASH" });
    await assert.rejects(sync(fakeChain(1)), { code: "failed-precondition" });
    assert.equal(await stored(), undefined);
  });

  test("refuses another booking's escrow transaction, so its hash is never stored here", async () => {
    const otherBooking = { "0xdeposit": { ...deposited, escrowTopics: eventOf("b2") } };
    await assert.rejects(sync(fakeChain(1, otherBooking)), { code: "invalid-argument" });
    assert.equal(await stored(), undefined);
  });

  test("a deposit is mirrored only once the lender accepted", async () => {
    await db.doc("bookings/b1").update({ status: "REQUESTED" });
    const chain = fakeChain(1);

    await assert.rejects(sync(chain), { code: "failed-precondition" });
    assert.deepEqual(chain.reads, []);
    assert.equal(await stored(), undefined);

    await db.doc("bookings/b1").update({ status: "CONFIRMED" });
    assert.equal((await sync(chain)).state, "FUNDED");
  });

  test("a renter without a wallet has no escrow to read", async () => {
    await db.doc(`users/${RENTER}`).update({ walletAddress: null });
    const chain = fakeChain(1);

    await assert.rejects(sync(chain), { code: "failed-precondition" });
    assert.deepEqual(chain.reads, []);
    assert.equal(await stored(), undefined);
  });

  test("an escrow to another lender wallet leaves the booking unpaid", async () => {
    // The renter deposited naming a wallet of their own as the lender.
    await db.doc(`users/${LENDER}`).update({ walletAddress: "0x3333333333333333333333333333333333333333" });

    await assert.rejects(sync(fakeChain(1)), { code: "failed-precondition" });
    assert.equal(await stored(), undefined);
  });
});
