// Co-authored-by: Claude Code (Claude Opus 5.5)
// Decides what a user's trust summary holds, without Firebase, so its tests need no emulator.

// Each review role and the summary field holding its average.
export const ROLES = Object.freeze({ LENDER: "asLender", RENTER: "asRenter" });

// One role's count and unrounded average. Average is null when there is no review: the aggregation
// already returns null then, but this doesn't rely on it.
export function roleRating(count, average) {
  return { count, average: count === 0 ? null : average };
}

// Only a review going from hidden (or untagged) to shown changes anyone's summary.
export function becameVisible({ before, after }) {
  return before?.visible !== true && after?.visible === true;
}

// The summary to write, or null when it would equal the stored one. A role keeps the stored count
// and average when they count more reviews than the fresh ones: counts only grow, so a lower fresh
// count comes from a run that read before another review was shown. force (from the backfill
// script) takes the fresh values anyway, so a summary left too high can be fixed.
export function mergeSummary(stored, fresh, { force = false } = {}) {
  const merged = {};
  for (const field of Object.values(ROLES)) {
    const kept = stored?.[field];
    merged[field] = !force && kept != null && kept.count > fresh[field].count ? kept : fresh[field];
  }
  const fields = Object.values(ROLES);
  const unchanged = fields.every((field) => sameRating(stored?.[field], merged[field]));
  return unchanged ? null : merged;
}

function sameRating(a, b) {
  return a != null && a.count === b.count && a.average === b.average;
}
