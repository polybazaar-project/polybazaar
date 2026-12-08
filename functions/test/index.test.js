// Co-authored-by: Claude Code (Claude Opus 5.5)
// Loads index.js as `firebase deploy` does, so a syntax error or a broken import there fails CI
// instead of the next deploy (a duplicated block once slipped through, see the review of #568).
import assert from "node:assert/strict";
import { test } from "node:test";

test("index.js loads and exports every function", async () => {
  const functions = await import("../index.js");

  for (const name of ["syncEscrow", "checkEscrowDeadlines"]) {
    assert.equal(typeof functions[name], "function", `${name} is not exported`);
  }
});
