// Co-authored-by: Claude Code (Claude Opus 5.5)
import assert from "node:assert/strict";
import { describe, test } from "node:test";
import { becameDisputed, disputePayload, isDisputed, isOverdue } from "../src/dispute.js";

// A USDC booking on epoch days 100 and 104, paid into the escrow.
const funded = {
  listingId: "l1",
  paymentMethod: "USDC",
  days: [100, 104],
  payment: { state: "FUNDED", amount: 25, txHash: "0xabc" },
};
const answered = { ...funded, renterRefundRequested: true, lenderSatisfied: true };

describe("isDisputed", () => {
  test("only a refund request against a satisfied lender, on a funded escrow", () => {
    assert.equal(isDisputed(answered), true);
    assert.equal(isDisputed({ ...funded, renterRefundRequested: true }), false);
    assert.equal(isDisputed({ ...funded, lenderSatisfied: true }), false);
    assert.equal(isDisputed({ ...answered, payment: { ...funded.payment, state: "REFUNDED" } }), false);
    assert.equal(isDisputed({ ...answered, paymentMethod: "CASH" }), false);
  });

  test("becameDisputed is true for the update that completes it, once", () => {
    const refundAsked = { ...funded, renterRefundRequested: true };
    assert.equal(becameDisputed(refundAsked, answered), true);
    assert.equal(becameDisputed(answered, { ...answered, adminNotifiedAt: 1 }), false);
    assert.equal(becameDisputed(funded, refundAsked), false);
  });
});

describe("isOverdue", () => {
  test("3 days after the last day, while the escrow still holds the money", () => {
    // Last day 104, deadline 107: overdue from 108.
    assert.equal(isOverdue(funded, 107), false);
    assert.equal(isOverdue(funded, 108), true);
    assert.equal(isOverdue({ ...funded, payment: { ...funded.payment, state: "RELEASED" } }, 200), false);
    assert.equal(isOverdue({ ...funded, payment: undefined }, 200), false);
  });
});

describe("disputePayload", () => {
  test("is all strings, for FCM", () => {
    const data = disputePayload({ bookingId: "b1", booking: funded, reason: "deadline", recipientUid: "admin" });
    assert.deepEqual(data, {
      type: "escrow_dispute",
      recipientUid: "admin",
      bookingId: "b1",
      listingId: "l1",
      reason: "deadline",
      amount: "25",
    });
  });
});
