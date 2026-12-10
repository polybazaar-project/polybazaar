// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.listing.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ListingLocationTest {

  @Test
  fun approximate_snapsBothCoordinatesToTheGrid_andKeepsTheName() {
    val rolex = ListingLocation(46.5191, 6.5668, "Rolex Learning Center")

    assertEquals(ListingLocation(46.52, 6.565, "Rolex Learning Center"), rolex.approximate())
  }

  @Test
  fun approximate_movesThePointByAtMostHalfAGridCell() {
    // A cell is 0.005°, about 500 m (#666), so the point moves by at most 0.0025°.
    val half = 0.0025
    val points =
        listOf(46.5191 to 6.5668, 46.5299 to 6.5701, -33.8568 to 151.2153, 0.0099 to -0.0099)

    for ((latitude, longitude) in points) {
      val snapped = ListingLocation(latitude, longitude, "").approximate()
      // A hair over half a cell for floating point.
      assertEquals(latitude, snapped.latitude, half + 1e-9)
      assertEquals(longitude, snapped.longitude, half + 1e-9)
    }
  }

  @Test
  fun approximate_handlesNegativeCoordinates() {
    assertEquals(
        ListingLocation(-33.855, 151.215, "Opera House"),
        ListingLocation(-33.8568, 151.2153, "Opera House").approximate(),
    )
    assertEquals(
        ListingLocation(-0.015, -0.065, "Gulf"),
        ListingLocation(-0.0151, -0.0649, "Gulf").approximate(),
    )
  }

  @Test
  fun approximate_keepsTheEdgesOfTheValidRange() {
    // Within the range the rules accept, so a snapped location is still a valid one.
    val edges = ListingLocation(90.0, -180.0, "Edge").approximate()

    assertEquals(90.0, edges.latitude, 0.0)
    assertEquals(-180.0, edges.longitude, 0.0)
    assertTrue(ListingRules.isValidLocation(ListingLocation(89.999, 179.999, "N").approximate()))
  }

  @Test
  fun approximate_twice_changesNothing() {
    // Saving a listing again, after reading its snapped location back, keeps the same point.
    val once = ListingLocation(46.5191, 6.5668, "EPFL").approximate()

    assertEquals(once, once.approximate())
  }

  @Test
  fun approximate_keepsPointsOnThe0005DegreeGrid_includingTheEarlier002DegreeOnes() {
    // Listings saved on the 0.02° grid before #666 keep their point when edited again.
    val onGrid =
        listOf(
            // The earlier 0.02° grid.
            46.52 to 6.56,
            46.54 to 6.58,
            -33.86 to 151.22,
            0.02 to -0.06,
            // Points of the 0.005° grid between them stay apart.
            46.515 to 6.565,
            46.525 to 6.57,
            -0.005 to 0.015,
        )

    for ((latitude, longitude) in onGrid) {
      val location = ListingLocation(latitude, longitude, "Spot")
      assertEquals(location, location.approximate())
    }
  }

  @Test
  fun approximate_separatesPointsAboutHalfAKilometreApart() {
    // On the earlier 0.02° grid both would have snapped to 46.52 / 6.56.
    val west = ListingLocation(46.5201, 6.5601, "West").approximate()
    val east = ListingLocation(46.5201, 6.5651, "East").approximate()

    assertEquals(ListingLocation(46.52, 6.56, "West"), west)
    assertEquals(ListingLocation(46.52, 6.565, "East"), east)
  }
}
