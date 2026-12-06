// Co-authored-by: Claude Code (Claude Opus 5.5)
// Tells whether a review is old enough to be shown, without Firebase, so its tests need no emulator.

// A review is shown 7 days after it was written, even without a counter-review. Keep in step with
// ReviewRules.VISIBLE_AFTER in the app and shownByTime() in firestore.rules.
export const VISIBLE_AFTER_MS = 7 * 24 * 60 * 60 * 1000;

// True once createdAt + 7 days <= now, so exactly 7 days counts, like the rules. createdAt is a
// Firestore Timestamp or a Date; anything else (missing, odd data) is never old enough.
export function isOldEnough(createdAt, now) {
  const createdMs = toMillis(createdAt);
  if (createdMs == null) return false;
  return createdMs + VISIBLE_AFTER_MS <= now.getTime();
}

function toMillis(value) {
  if (value instanceof Date) return value.getTime();
  if (value != null && typeof value.toMillis === "function") return value.toMillis();
  return null;
}
