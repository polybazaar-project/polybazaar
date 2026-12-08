// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.map.model

import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.model.AppException
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

/**
 * A [LocationRepository] reading the device's location from Play Services' fused location provider.
 *
 * @param client the fused location client, injected so tests can mock it. Built in the app with
 *   `LocationServices.getFusedLocationProviderClient(context)`.
 */
class FusedLocationRepository(private val client: FusedLocationProviderClient) :
    LocationRepository {

  // await(CancellationTokenSource), which cancels Play Services' request with the caller, is
  // marked experimental in kotlinx-coroutines-play-services.
  @OptIn(ExperimentalCoroutinesApi::class)
  override suspend fun currentLocation(): Result<Coordinates> {
    // Cancelled with the caller (for example the map screen closing), so Play Services stops
    // looking for a fix nobody waits for.
    val cancellation = CancellationTokenSource()
    return try {
      // Bounded, so the map never waits forever for a fix (indoors, offline, no recent one): past
      // the limit the request is cancelled and the renter gets the campus choice instead.
      val location =
          withTimeoutOrNull(LOCATION_TIMEOUT_MILLIS) {
            // High accuracy (#665): the exact spot, which only the renter sees, for their dot on
            // the map and the distances. One fix, so GPS is on only briefly; with only the
            // approximate location allowed, Android blurs it anyway.
            client
                .getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cancellation.token)
                .await(cancellation)
          }
              // Null when the time ran out, location is turned off, or no fix could be obtained.
              ?: return Result.failure(AppException(AppError.LOCATION_UNAVAILABLE))
      Result.success(Coordinates(location.latitude, location.longitude))
    } catch (e: SecurityException) {
      // Same result as the catch below, but lint's MissingPermission check only accepts a call to
      // getCurrentLocation that handles SecurityException explicitly: removing this branch fails
      // the build. Here the permission was refused or revoked, so the caller offers a campus.
      Result.failure(AppException(AppError.LOCATION_UNAVAILABLE, e))
    } catch (e: Exception) {
      // Cancellation means the caller is gone and must propagate.
      if (e is CancellationException) throw e
      // Play Services failing is, for the renter, the same as no location: wrapped, so callers get
      // one error they can show, with the cause kept for the log (#377).
      Result.failure(AppException(AppError.LOCATION_UNAVAILABLE, e))
    }
  }

  private companion object {
    /**
     * How long to wait for a fix: the fused provider answers within a few seconds from GPS, Wi-Fi
     * or cell towers, so after 10 s it is unlikely to come and the campus choice is the better
     * answer.
     */
    const val LOCATION_TIMEOUT_MILLIS = 10_000L
  }
}
