// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.listing.model

import com.android.polybazaar.map.model.Campus
import com.android.polybazaar.map.model.Coordinates

/**
 * Where a listing is offered: a point on the map and the name shown for it.
 *
 * @property latitude in degrees, from -90 to 90.
 * @property longitude in degrees, from -180 to 180.
 * @property name what the listing detail shows, for example "Rolex Learning Center". At most
 *   [ListingRules.MAX_LOCATION_NAME_LENGTH] characters once trimmed.
 */
data class ListingLocation(val latitude: Double, val longitude: Double, val name: String) {

  /**
   * This location as stored and shown (#23): both coordinates snapped to a grid of
   * 1/[APPROXIMATE_STEPS_PER_DEGREE] degree, so the point the lender picked, often their home, is
   * never shared. The name is kept, since the lender chooses what it says.
   *
   * A grid rather than a random offset: saving the same point again gives the same result, so
   * editing a listing many times can't reveal the real point by averaging. Applying it twice
   * changes nothing.
   */
  fun approximate(): ListingLocation =
      copy(latitude = snapToGrid(latitude), longitude = snapToGrid(longitude))

  companion object {
    /**
     * Grid cells per degree: 0.005°, about 560 m north-south and 380 m east-west around Lausanne:
     * the "about 500 m" the app tells users (#666). firestore.rules checks the same grid, so the
     * two must change together. Points on the earlier 0.02° grid lie on this one too.
     */
    const val APPROXIMATE_STEPS_PER_DEGREE = 200

    private fun snapToGrid(degrees: Double): Double =
        Math.round(degrees * APPROXIMATE_STEPS_PER_DEGREE).toDouble() / APPROXIMATE_STEPS_PER_DEGREE
  }
}

/** Names for the points the lender picks on the map for a listing's location. */
object ListingLocations {

  /** How far from a campus centre a point still counts as on that campus. */
  private const val CAMPUS_RADIUS_METERS = 600.0

  /** The name stored for [campus]: listing data, not a string resource. */
  private fun nameOf(campus: Campus): String =
      when (campus) {
        Campus.EPFL -> "EPFL campus"
        Campus.UNIL -> "UNIL campus"
      }

  /**
   * The name of the campus [point] is on, the nearest one if it is close to both, or null when it
   * is on neither.
   */
  fun campusNameFor(point: Coordinates): String? =
      Campus.entries
          .map { it to point.distanceMetersTo(it.centre) }
          .filter { (_, distance) -> distance <= CAMPUS_RADIUS_METERS }
          .minByOrNull { (_, distance) -> distance }
          ?.let { (campus, _) -> nameOf(campus) }

  /** Whether [name] is one [campusNameFor] gives, rather than one the lender typed. */
  fun isCampusName(name: String): Boolean = Campus.entries.any { nameOf(it) == name }
}
