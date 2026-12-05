// Co-authored-by: Claude Code (Claude Opus 5.5)
import assert from "node:assert/strict";
import { describe, test } from "node:test";
import { counterpartReviewId, reviewTagChanges, subjectRoleOf } from "../src/review.js";

const RENTER = "renter-uid";
const LENDER = "lender-uid";

const booking = { renterUid: RENTER, lenderUid: LENDER, status: "CONFIRMED" };

// A review as the app writes it, plus any tag the function already added.
const review = (authorUid, subjectUid, extra = {}) => ({
  bookingId: "b1",
  authorUid,
  subjectUid,
  rating: 4,
  comment: "",
  ...extra,
});
const byRenter = (extra) => review(RENTER, LENDER, extra);
const byLender = (extra) => review(LENDER, RENTER, extra);

describe("counterpartReviewId", () => {
  test("is the booking id and the subject's uid, like the app's review ids", () => {
    assert.equal(counterpartReviewId("b1", "u2"), "b1_u2");
  });
});

describe("subjectRoleOf", () => {
  test("the lender is reviewed as the lender and the renter as the renter", () => {
    assert.equal(subjectRoleOf(booking, LENDER), "LENDER");
    assert.equal(subjectRoleOf(booking, RENTER), "RENTER");
  });

  test("someone who isn't a party has no role", () => {
    assert.equal(subjectRoleOf(booking, "eve-uid"), null);
  });
});

describe("reviewTagChanges", () => {
  test("a renter's first review of a booking is about the lender and stays hidden", () => {
    assert.deepEqual(reviewTagChanges({ review: byRenter(), booking, counterpart: null }), {
      review: { subjectRole: "LENDER", visible: false },
      counterpart: null,
    });
  });

  test("a lender's first review of a booking is about the renter and stays hidden", () => {
    assert.deepEqual(reviewTagChanges({ review: byLender(), booking, counterpart: null }), {
      review: { subjectRole: "RENTER", visible: false },
      counterpart: null,
    });
  });

  test("the second review makes both reviews visible", () => {
    const counterpart = byRenter({ subjectRole: "LENDER", visible: false });
    assert.deepEqual(reviewTagChanges({ review: byLender(), booking, counterpart }), {
      review: { subjectRole: "RENTER", visible: true },
      counterpart: { visible: true },
    });
  });

  test("a counterpart already visible is not written again", () => {
    const counterpart = byRenter({ subjectRole: "LENDER", visible: true });
    assert.deepEqual(reviewTagChanges({ review: byLender(), booking, counterpart }), {
      review: { subjectRole: "RENTER", visible: true },
      counterpart: null,
    });
  });

  test("a counterpart from before tagging existed only gets visible, not a role", () => {
    assert.deepEqual(reviewTagChanges({ review: byLender(), booking, counterpart: byRenter() }), {
      review: { subjectRole: "RENTER", visible: true },
      counterpart: { visible: true },
    });
  });

  test("a review already tagged with the same values needs no write", () => {
    const hidden = byRenter({ subjectRole: "LENDER", visible: false });
    assert.deepEqual(reviewTagChanges({ review: hidden, booking, counterpart: null }), {
      review: null,
      counterpart: null,
    });

    const shown = byLender({ subjectRole: "RENTER", visible: true });
    const counterpart = byRenter({ subjectRole: "LENDER", visible: true });
    assert.deepEqual(reviewTagChanges({ review: shown, booking, counterpart }), {
      review: null,
      counterpart: null,
    });
  });

  test("a review already visible stays visible with no counterpart, and only gains its role", () => {
    // Made visible by something else, e.g. the 7-day rule (#612), before its role was written.
    assert.deepEqual(
      reviewTagChanges({ review: byRenter({ visible: true }), booking, counterpart: null }),
      { review: { subjectRole: "LENDER", visible: true }, counterpart: null },
    );
  });

  test("a review with a role but no visibility gets both fields", () => {
    assert.deepEqual(
      reviewTagChanges({ review: byRenter({ subjectRole: "LENDER" }), booking, counterpart: null }),
      { review: { subjectRole: "LENDER", visible: false }, counterpart: null },
    );
  });

  test("a review whose booking is gone can't be tagged", () => {
    assert.equal(reviewTagChanges({ review: byRenter(), booking: null, counterpart: null }), null);
  });

  test("a review about someone who isn't a party can't be tagged", () => {
    const stranger = review(RENTER, "eve-uid");
    assert.equal(reviewTagChanges({ review: stranger, booking, counterpart: null }), null);
  });
});
