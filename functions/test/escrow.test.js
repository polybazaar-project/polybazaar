// Co-authored-by: Claude Code (Claude Opus 5.5)
import assert from "node:assert/strict";
import { describe, test } from "node:test";
import { keccak256, pad, toHex } from "viem";
import {
  bookingHash,
  escrowKey,
  expectedAmount,
  isAboutEscrow,
  isNewer,
  isSettled,
  MismatchError,
  paymentFromEscrow,
} from "../src/escrow.js";

const RENTER_WALLET = "0x1111111111111111111111111111111111111111";
const LENDER_WALLET = "0x2222222222222222222222222222222222222222";
const OTHER_WALLET = "0x3333333333333333333333333333333333333333";

// 12.5 CHF a day for 3 days, paid in USDC (#557).
const booking = { paymentMethod: "USDC", agreedPrice: 12.5, days: [20500, 20501, 20502] };

// RentalEscrow.escrows() for that booking once deposited: 37.5 USDC in 6-decimal units.
const funded = { renter: RENTER_WALLET, amount: 37_500_000n, lender: LENDER_WALLET, state: 1 };

const mirror = (escrow, wallets = {}) =>
  paymentFromEscrow({
    booking,
    escrow,
    renterWallet: wallets.renter ?? RENTER_WALLET,
    lenderWallet: wallets.lender ?? LENDER_WALLET,
    txHash: "0xabc",
  });

describe("bookingHash", () => {
  test("is keccak256 of the booking id's UTF-8 bytes, as the app passes it to deposit", () => {
    assert.equal(bookingHash("booking-1"), keccak256(toHex("booking-1")));
    assert.notEqual(bookingHash("booking-1"), bookingHash("booking-2"));
  });
});

describe("escrowKey", () => {
  test("is RentalEscrow.keyOf: the same vector as test_keyOf_matchesTheFunctionsVector", () => {
    const wallet = "0x00000000000000000000000000000000000000AA";
    assert.equal(
      escrowKey("booking-1", wallet),
      "0x36d5b9b31f2a4ea3b87fa0c7e37b07a4419b4fc23876cfd08eb55ae48bb7f8a8",
    );
  });

  test("differs for another renter, so a stranger's deposit is another escrow", () => {
    assert.notEqual(escrowKey("booking-1", RENTER_WALLET), escrowKey("booking-1", OTHER_WALLET));
  });
});

describe("isAboutEscrow", () => {
  // Topics as RentalEscrow emits them: signature, then the indexed bookingId and renter.
  const topics = (bookingId, renter) => ["0xsig", bookingHash(bookingId), pad(renter)];

  test("finds this renter's escrow for this booking among the events", () => {
    const events = [topics("booking-2", RENTER_WALLET), topics("booking-1", RENTER_WALLET)];
    assert.equal(isAboutEscrow(events, "booking-1", RENTER_WALLET), true);
  });

  test("ignores the case of the renter's address", () => {
    const checksummed = "0xAbCdEf0123456789aBcDeF0123456789AbCdEf01";
    const events = [topics("booking-1", checksummed.toLowerCase())];
    assert.equal(isAboutEscrow(events, "booking-1", checksummed), true);
  });

  test("refuses another booking's, another renter's, or no event at all", () => {
    assert.equal(isAboutEscrow([topics("booking-2", RENTER_WALLET)], "booking-1", RENTER_WALLET), false);
    assert.equal(isAboutEscrow([topics("booking-1", OTHER_WALLET)], "booking-1", RENTER_WALLET), false);
    assert.equal(isAboutEscrow([], "booking-1", RENTER_WALLET), false);
  });
});

describe("expectedAmount", () => {
  test("a service booked by the hour pays every hour of every day (#692)", () => {
    // 12.5 × 3 days × 4 hours.
    assert.equal(expectedAmount({ ...booking, hoursPerDay: 4 }), 150_000_000n);
    // Without whole hours (before #692, or an item): one unit per day.
    assert.equal(expectedAmount({ ...booking, hoursPerDay: 2.5 }), 37_500_000n);
  });

  test("is the agreed price for each day, in USDC base units", () => {
    assert.equal(expectedAmount(booking), 37_500_000n);
  });

  test("counts in cents, so prices like 12.1 don't drift", () => {
    // 12.1 * 3 is 36.300000000000004 in floating point.
    assert.equal(expectedAmount({ ...booking, agreedPrice: 12.1 }), 36_300_000n);
  });

  test("is null for cash, or without a price or days", () => {
    assert.equal(expectedAmount({ ...booking, paymentMethod: "CASH" }), null);
    assert.equal(expectedAmount({ paymentMethod: "USDC", days: [1] }), null);
    assert.equal(expectedAmount({ paymentMethod: "USDC", agreedPrice: 12.5 }), null);
  });
});

describe("paymentFromEscrow", () => {
  test("mirrors each state with the amount in USDC and the transaction", () => {
    assert.deepEqual(mirror(funded), { state: "FUNDED", amount: 37.5, txHash: "0xabc" });
    assert.equal(mirror({ ...funded, state: 2 }).state, "RELEASED");
    assert.equal(mirror({ ...funded, state: 3 }).state, "REFUNDED");
  });

  test("is null before any deposit", () => {
    const none = { renter: OTHER_WALLET, amount: 0n, lender: OTHER_WALLET, state: 0 };
    assert.equal(mirror(none), null);
  });

  test("ignores the case of the addresses", () => {
    const checksummed = "0xAbCdEf0123456789aBcDeF0123456789AbCdEf01";
    const escrow = { ...funded, lender: checksummed };
    assert.equal(mirror(escrow, { lender: checksummed.toLowerCase() }).state, "FUNDED");
  });

  test("refuses an escrow that doesn't pay this booking between these wallets", () => {
    const cases = {
      "a lower amount": [{ ...funded, amount: 1n }],
      "another renter": [{ ...funded, renter: OTHER_WALLET }],
      // The renter naming a second wallet of their own as the lender.
      "another lender": [{ ...funded, lender: OTHER_WALLET }],
      "a lender without a wallet": [funded, { lender: "" }],
      "a renter with a broken wallet": [funded, { renter: "0x12" }],
      "an unknown state": [{ ...funded, state: 7 }],
    };
    for (const [label, [escrow, wallets]] of Object.entries(cases)) {
      assert.throws(() => mirror(escrow, wallets), MismatchError, label);
    }
  });

  test("refuses an escrow on a booking without days, with a clear error", () => {
    const withoutDays = { ...booking, days: undefined };
    assert.throws(
      () =>
        paymentFromEscrow({
          booking: withoutDays,
          escrow: funded,
          renterWallet: RENTER_WALLET,
          lenderWallet: LENDER_WALLET,
          txHash: "0xabc",
        }),
      MismatchError,
    );
  });

  test("refuses an escrow on a cash booking", () => {
    assert.throws(
      () =>
        paymentFromEscrow({
          booking: { ...booking, paymentMethod: "CASH" },
          escrow: funded,
          renterWallet: RENTER_WALLET,
          lenderWallet: LENDER_WALLET,
          txHash: "0xabc",
        }),
      MismatchError,
    );
  });
});

describe("isSettled", () => {
  test("is true only once the money was released or refunded", () => {
    assert.equal(isSettled({ state: "RELEASED" }), true);
    assert.equal(isSettled({ state: "REFUNDED" }), true);
    assert.equal(isSettled({ state: "FUNDED" }), false);
    assert.equal(isSettled(undefined), false);
  });
});

describe("isNewer", () => {
  test("a settled escrow is never put back to funded", () => {
    const at = (state) => ({ state, amount: 37.5, txHash: "0xabc" });
    assert.equal(isNewer(null, at("FUNDED")), true);
    assert.equal(isNewer(at("FUNDED"), at("RELEASED")), true);
    assert.equal(isNewer(at("FUNDED"), at("REFUNDED")), true);
    assert.equal(isNewer(at("RELEASED"), at("FUNDED")), false);
    assert.equal(isNewer(at("REFUNDED"), at("RELEASED")), false);
    assert.equal(isNewer(at("FUNDED"), at("FUNDED")), false);
  });
});
