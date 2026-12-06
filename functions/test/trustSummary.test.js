// Co-authored-by: Claude Code (Claude Opus 5.5)
import assert from "node:assert/strict";
import { describe, test } from "node:test";
import { becameVisible, mergeSummary, ROLES, roleRating } from "../src/trustSummary.js";

const EMPTY = { count: 0, average: null };

// A summary with the given role ratings; a role left out is empty.
const summary = ({ asLender = EMPTY, asRenter = EMPTY } = {}) => ({ asLender, asRenter });

describe("ROLES", () => {
  test("maps each review role to its summary field", () => {
    assert.deepEqual({ ...ROLES }, { LENDER: "asLender", RENTER: "asRenter" });
  });

  test("can't be changed", () => {
    assert.equal(Object.isFrozen(ROLES), true);
  });
});

describe("roleRating", () => {
  test("no review gives a null average", () => {
    assert.deepEqual(roleRating(0, null), EMPTY);
  });

  test("no review gives a null average even if one is passed", () => {
    assert.deepEqual(roleRating(0, 3), EMPTY);
  });

  test("some reviews keep their count and unrounded average", () => {
    assert.deepEqual(roleRating(3, 4.5), { count: 3, average: 4.5 });
  });
});

describe("becameVisible", () => {
  test("hidden to visible is a change", () => {
    assert.equal(becameVisible({ before: { visible: false }, after: { visible: true } }), true);
  });

  test("untagged to visible is a change", () => {
    assert.equal(becameVisible({ before: { rating: 4 }, after: { visible: true } }), true);
  });

  test("visible to visible is no change", () => {
    assert.equal(becameVisible({ before: { visible: true }, after: { visible: true } }), false);
  });

  test("hidden to hidden is no change", () => {
    assert.equal(becameVisible({ before: { visible: false }, after: { visible: false } }), false);
  });

  test("visible to hidden is no change", () => {
    assert.equal(becameVisible({ before: { visible: true }, after: { visible: false } }), false);
  });

  test("missing before and after are no change", () => {
    assert.equal(becameVisible({ before: null, after: undefined }), false);
  });
});

describe("mergeSummary", () => {
  const fresh = summary({ asLender: { count: 2, average: 4.5 } });

  test("no stored summary takes the fresh one", () => {
    assert.deepEqual(mergeSummary(null, fresh), fresh);
  });

  test("a stored role with a higher count is kept, the other role comes from fresh", () => {
    const stored = summary({
      asLender: { count: 3, average: 4 },
      asRenter: { count: 1, average: 2 },
    });
    const newer = summary({
      asLender: { count: 2, average: 4.5 },
      asRenter: { count: 2, average: 3 },
    });

    assert.deepEqual(
      mergeSummary(stored, newer),
      summary({ asLender: { count: 3, average: 4 }, asRenter: { count: 2, average: 3 } }),
    );
  });

  test("force takes the fresh summary even when the stored count is higher", () => {
    const stored = summary({ asLender: { count: 9, average: 1 } });

    assert.deepEqual(mergeSummary(stored, fresh, { force: true }), fresh);
  });

  test("a fresh summary equal to the stored one gives nothing to write", () => {
    assert.equal(mergeSummary(summary({ asLender: { count: 2, average: 4.5 } }), fresh), null);
  });

  test("a stored summary higher in every role gives nothing to write", () => {
    const stored = summary({
      asLender: { count: 3, average: 4 },
      asRenter: { count: 1, average: 5 },
    });

    assert.equal(mergeSummary(stored, fresh), null);
  });

  test("the same count with another average takes the fresh average", () => {
    const stored = summary({ asLender: { count: 2, average: 3 } });

    assert.deepEqual(mergeSummary(stored, fresh), fresh);
  });

  test("a stored summary missing a role gets it filled", () => {
    const stored = { asLender: { count: 2, average: 4.5 } };

    assert.deepEqual(mergeSummary(stored, fresh), fresh);
  });
});
