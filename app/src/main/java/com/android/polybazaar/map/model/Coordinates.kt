// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.map.model

import kotlin.math.cos
import kotlin.math.sqrt

/**
 * A point on the map, in degrees. The model's own type rather than the Maps SDK's `LatLng`, so the
 * model and the ViewModels don't depend on the map library; the map screen converts it.
 *
 * @property latitude from -90 to 90.
 * @property longitude from -180 to 180.
 */
data class Coordinates(val latitude: Double, val longitude: Double) {

  /**
   * The straight-line distance to [other], in meters. Equirectangular: within a few meters of the
   * exact distance over the tens of kilometers around Lausanne, which is all the app measures.
   */
  fun distanceMetersTo(other: Coordinates): Double {
    val meanLatitude = Math.toRadians((latitude + other.latitude) / 2)
    val x = Math.toRadians(other.longitude - longitude) * cos(meanLatitude)
    val y = Math.toRadians(other.latitude - latitude)
    return EARTH_RADIUS_METERS * sqrt(x * x + y * y)
  }

  private companion object {
    const val EARTH_RADIUS_METERS = 6_371_000.0
  }
}
