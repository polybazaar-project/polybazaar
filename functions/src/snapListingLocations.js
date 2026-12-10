// Co-authored-by: Claude Code (Claude Opus 5.5)

// Grid cells per degree, the same as ListingLocation.APPROXIMATE_STEPS_PER_DEGREE in the app and
// onApproximateGrid in firestore.rules: 0.02°, about 2 km. The three must change together.
export const STEPS_PER_DEGREE = 50;

// The coordinate as the app stores it (#479): Math.round here and in Kotlin both round halves up,
// so a point snaps to the same grid point in both, and snapping twice changes nothing.
export function snapToGrid(degrees) {
  return Math.round(degrees * STEPS_PER_DEGREE) / STEPS_PER_DEGREE;
}

// Firestore's code for a failed precondition: the listing changed after it was read.
const FAILED_PRECONDITION = 9;

// Listings saved before #479 keep the exact point the lender picked, often their home, and any
// signed-in user can read the raw document (#524). This snaps every stored `location` to the grid,
// keeping its name, and returns { listings, snapped, unreadable, editedMeanwhile }:
// - listings: those with a location;
// - snapped: those rewritten (with dryRun, those a real run would rewrite);
// - unreadable: a location whose coordinates aren't numbers, left alone and counted so it gets
//   looked at by hand;
// - editedMeanwhile: changed by their lender between the read and the write, left alone since the
//   app already snapped the new point. A second run checks them again and writes nothing else.
export async function snapListingLocations(db, { dryRun = false } = {}) {
  const counts = { listings: 0, snapped: 0, unreadable: 0, editedMeanwhile: 0 };
  const listings = await db.collection("listings").get();
  // One at a time, like the other backfills: the collection is small, and it keeps the load low.
  for (const listing of listings.docs) {
    const location = listing.get("location");
    if (location == null) continue;
    counts.listings += 1;
    const { latitude, longitude } = location;
    if (typeof latitude !== "number" || typeof longitude !== "number") {
      counts.unreadable += 1;
      continue;
    }
    const snapped = { latitude: snapToGrid(latitude), longitude: snapToGrid(longitude) };
    if (snapped.latitude === latitude && snapped.longitude === longitude) continue;
    if (!dryRun && !(await writeSnapped(listing, snapped))) {
      counts.editedMeanwhile += 1;
      continue;
    }
    counts.snapped += 1;
  }
  return counts;
}

// Writes only the two coordinates (the name and every other field stay), and only if the listing
// is still the one read: a lender's edit in between already stored a snapped point, which this
// must not replace with the old one. Returns false when the listing had changed.
async function writeSnapped(listing, { latitude, longitude }) {
  try {
    await listing.ref.update(
      { "location.latitude": latitude, "location.longitude": longitude },
      { lastUpdateTime: listing.updateTime },
    );
    return true;
  } catch (error) {
    if (error.code === FAILED_PRECONDITION) return false;
    throw error;
  }
}
