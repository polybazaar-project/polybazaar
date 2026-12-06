// Co-authored-by: Claude Code (Claude Opus 5.5)
import assert from "node:assert/strict";
import { describe, test } from "node:test";
import { Timestamp } from "firebase-admin/firestore";
import { isOldEnough, VISIBLE_AFTER_MS } from "../src/reviewAge.js";

const DAY = 24 * 60 * 60 * 1000;
const NOW = new Date("2026-12-05T12:00:00Z");

// A Firestore Timestamp `ms` milliseconds before NOW.
const writtenAgo = (ms) => Timestamp.fromMillis(NOW.getTime() - ms);

describe("isOldEnough", () => {
  test("the delay is 7 days, like the app and the rules", () => {
    assert.equal(VISIBLE_AFTER_MS, 7 * DAY);
  });

  test("a review written exactly 7 days ago is old enough", () => {
    assert.equal(isOldEnough(writtenAgo(7 * DAY), NOW), true);
  });

  test("a review written 1 ms short of 7 days ago is not old enough yet", () => {
    assert.equal(isOldEnough(writtenAgo(7 * DAY - 1), NOW), false);
  });

  test("a review written 8 days ago is old enough", () => {
    assert.equal(isOldEnough(writtenAgo(8 * DAY), NOW), true);
  });

  test("a Date is read like a Timestamp", () => {
    assert.equal(isOldEnough(new Date(NOW.getTime() - 7 * DAY), NOW), true);
    assert.equal(isOldEnough(new Date(NOW.getTime() - 7 * DAY + 1), NOW), false);
  });

  test("a missing, null, string or number createdAt is never old enough", () => {
    for (const createdAt of [undefined, null, "2020-01-01T00:00:00Z", 0]) {
      assert.equal(isOldEnough(createdAt, NOW), false, `createdAt = ${JSON.stringify(createdAt)}`);
    }
  });
});
