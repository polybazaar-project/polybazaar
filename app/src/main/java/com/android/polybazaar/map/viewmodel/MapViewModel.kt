// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.map.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.android.polybazaar.connectivity.model.onBackOnline
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.model.attempt
import com.android.polybazaar.error.model.toAppError
import com.android.polybazaar.listing.model.Listing
import com.android.polybazaar.listing.model.ListingRepository
import com.android.polybazaar.listing.model.visibleTo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * State of the map tab (#21).
 *
 * @property centre where the map is centred, or why it isn't yet.
 * @property markers the listings to show on the map: the ones Browse shows (other users', not
 *   paused) that have a location.
 * @property isLoading true while the listings are being loaded.
 * @property error why the listings could not be loaded, or null. The markers already shown are
 *   kept.
 * @property selectedMarkerId the listing whose marker the renter tapped (#342), or null. The
 *   ViewModel's record of the selection: the screen reads [selectedMarker] instead.
 * @property photos the previewed listings' photos downloaded so far, by Storage path, so previewing
 *   a listing again shows its photo without downloading it again. Only the photos of listings still
 *   on the map are kept. The screen reads [selectedPhoto] instead.
 */
data class MapUiState(
    val centre: MapCentre = MapCentre.Undecided,
    val markers: List<MapMarker> = emptyList(),
    val isLoading: Boolean = false,
    val error: AppError? = null,
    val selectedMarkerId: String? = null,
    val photos: Map<String, ByteArray> = emptyMap(),
) {
  /**
   * The listing to preview at the bottom of the map, or null: what the screen reads.
   * [MapViewModel.loadListings] already clears an id the map no longer shows; looking the id up in
   * [markers] is a safety net, so the screen can never preview a listing that isn't on the map.
   */
  val selectedMarker: MapMarker?
    get() = selectedMarkerId?.let { id -> markers.firstOrNull { it.id == id } }

  /**
   * The previewed listing's photo, for its thumbnail, or null: none selected, the listing has no
   * photo, or it is still downloading or failed to.
   */
  val selectedPhoto: ByteArray?
    get() = selectedMarker?.photoPath?.let { photos[it] }
}

/**
 * Loads the listings to show on the map (#341) and the one previewed (#342), centred where [centre]
 * says (#340). [RenterLocationViewModel] decides the centre, so the Map and Browse tabs share it.
 *
 * @param currentUid the signed-in user, whose own listings are left out, as in Browse.
 * @param centre the renter's centre, copied into [MapUiState.centre] as it changes.
 * @param blockedUids the users the signed-in user blocked, whose listings are left out too, as in
 *   Browse (#37). A failure hides nobody's.
 * @param isOnline whether the device is online, which [reloadWhenBackOnline] follows (#690).
 */
class MapViewModel(
    private val listingRepository: ListingRepository,
    private val currentUid: String,
    centre: StateFlow<MapCentre>,
    blockedUids: Flow<Set<String>> = emptyFlow(),
    private val isOnline: Flow<Boolean> = MutableStateFlow(true),
) : ViewModel() {

  private val _uiState = MutableStateFlow(MapUiState(centre = centre.value))
  val uiState: StateFlow<MapUiState> = _uiState.asStateFlow()

  /** The listings last loaded, before the blocked users' are left out; null until loaded. */
  private var loaded: List<Listing>? = null
  private var blocked = emptySet<String>()

  /**
   * Set when the connection came back during a load, which may have answered from the cache: the
   * listings are then loaded again once that load ends.
   */
  private var reloadAfterLoad = false

  /** The photos being downloaded, so that no photo is downloaded twice at once. */
  private val photosDownloading = mutableSetOf<String>()

  /**
   * The photos downloaded since the listings were last loaded, which a tap doesn't download again;
   * always among the paths in [MapUiState.photos]. Cleared on each load: an edit can put a new
   * photo at the same Storage path, so the next tap downloads it again, and the photo already there
   * shows until the new one arrives.
   */
  private val photosUpToDate = mutableSetOf<String>()

  /**
   * How many times the listings were loaded, so that a download started before the last load
   * doesn't count as up to date: it may have fetched the photo the edit replaced.
   */
  private var loads = 0

  init {
    viewModelScope.launch { centre.collect { c -> _uiState.update { it.copy(centre = c) } } }
    viewModelScope.launch {
      blockedUids
          .catch { exception -> exception.toAppError() }
          .collect { uids ->
            blocked = uids
            loaded?.let(::show)
          }
    }
    loadListings()
  }

  /**
   * Loads the listings to show as markers, for example again after a failure (Retry) or when the
   * tab comes back. Same listings as Browse: every listing that isn't paused, except the signed-in
   * user's own, and only those with a location can be placed. Offline, Firestore answers from its
   * cache; on failure the markers already shown are kept. Ignored while a load is already running.
   */
  fun loadListings() {
    // Two loads at once could finish in any order, and the older answer would overwrite the newer.
    if (_uiState.value.isLoading) return
    _uiState.update { it.copy(isLoading = true, error = null) }
    viewModelScope.launch {
      try {
        listingRepository
            .getAllListings()
            .onSuccess { listings ->
              loaded = listings
              loads++
              photosUpToDate.clear()
              show(listings)
            }
            .onFailure { exception ->
              // Cancellation means the map was closed: it is not an error to show.
              if (exception is CancellationException) throw exception
              _uiState.update { it.copy(error = exception.toAppError()) }
            }
      } finally {
        // Also on cancellation, otherwise the guard above would block every later load.
        _uiState.update { it.copy(isLoading = false) }
      }
      // Not reached when the load was cancelled: the ViewModel was cleared.
      if (reloadAfterLoad) {
        reloadAfterLoad = false
        loadListings()
      }
    }
  }

  /**
   * Loads the listings again, as [loadListings] does, each time the device goes from offline to
   * online, until cancelled (#690): coming back to the map offline, the resume reload answers from
   * the cache, so listings changed meanwhile show once the connection is back. If a load is
   * running, one load runs after it, however many times the connection came back. Collect it only
   * while the map is shown: coming back to the tab already reloads.
   */
  suspend fun reloadWhenBackOnline() {
    isOnline.onBackOnline {
      if (_uiState.value.isLoading) reloadAfterLoad = true else loadListings()
    }
  }

  /** Shows [listings] as markers: the same as Browse, those with a location. */
  private fun show(listings: List<Listing>) {
    val markers = listings.visibleTo(currentUid, blocked).mapNotNull { it.toMapMarker() }
    val photoPaths = markers.mapNotNull { it.photoPath }.toSet()
    // Kept in step with the photos dropped below, so a listing hidden by a block shows its photo
    // again once unblocked: the next tap downloads it.
    photosUpToDate.retainAll(photoPaths)
    _uiState.update {
      it.copy(
          markers = markers,
          // A photo no marker shows any more is dropped with its marker.
          photos = it.photos.filterKeys { path -> path in photoPaths },
          // A listing deleted, paused or blocked since it was selected loses its preview, and it
          // doesn't come back by itself if the listing reappears later.
          selectedMarkerId = it.selectedMarkerId?.takeIf { id -> markers.any { m -> m.id == id } },
      )
    }
  }

  /**
   * Previews the listing whose marker was tapped (#342), and downloads its photo for the thumbnail
   * if it isn't downloaded yet. An id the map doesn't show is ignored.
   */
  fun selectMarker(id: String) {
    _uiState.update { state ->
      if (state.markers.any { it.id == id }) state.copy(selectedMarkerId = id) else state
    }
    _uiState.value.selectedMarker?.photoPath?.let(::downloadPhoto)
  }

  /**
   * Downloads the photo at [path] into [MapUiState.photos], unless it was downloaded since the last
   * load or is downloading: only on tap, so the map spends no data on the photos of listings nobody
   * previews. A failure, offline for example, keeps what was shown, the placeholder or the photo
   * downloaded before, without an error, and the next tap tries again. A download started before
   * the last load shows, but the next tap downloads the photo again.
   */
  private fun downloadPhoto(path: String) {
    if (path in photosUpToDate || !photosDownloading.add(path)) return
    val loadsAtStart = loads
    viewModelScope.launch {
      try {
        attempt { listingRepository.loadListingImage(path) }
            .onSuccess { photo ->
              _uiState.update { state ->
                // Dropped if a reload or a block removed its marker while it was downloading.
                if (state.markers.none { it.photoPath == path }) state
                else state.copy(photos = state.photos + (path to photo))
              }
              // Only a photo kept is up to date: a dropped one is downloaded on the next tap. So is
              // one whose download started before a load, which may predate an edit: it shows
              // until the next tap downloads the photo again.
              if (path in _uiState.value.photos && loads == loadsAtStart) photosUpToDate += path
            }
      } finally {
        photosDownloading.remove(path)
      }
    }
  }

  /** Closes the preview: its close button, or a tap on the map outside the markers. */
  fun clearSelection() {
    _uiState.update { it.copy(selectedMarkerId = null) }
  }
}
