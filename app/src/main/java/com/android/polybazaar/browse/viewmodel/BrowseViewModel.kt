// Co-authored-by: Copilot GPT-5.6 Terra
// Co-authored-by: Claude Code (Claude Opus 5.5)
// Co-authored-by: Copilot (Auto)
package com.android.polybazaar.browse.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.android.polybazaar.connectivity.model.onBackOnline
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.model.attempt
import com.android.polybazaar.error.model.toAppError
import com.android.polybazaar.listing.model.Listing
import com.android.polybazaar.listing.model.ListingCategory
import com.android.polybazaar.listing.model.ListingRepository
import com.android.polybazaar.listing.model.ListingType
import com.android.polybazaar.listing.model.visibleTo
import com.android.polybazaar.map.model.Coordinates
import com.android.polybazaar.map.viewmodel.MapCentre
import com.android.polybazaar.map.viewmodel.RenterLocationViewModel
import com.android.polybazaar.map.viewmodel.origin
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
 * @property category the listing's category, which also gives its type (item or service).
 * @property price the listing's price in CHF: per day for an item, per hour for a service.
 * @property photoPath Storage path of the listing's first photo, null when it has none.
 * @property location where the listing is offered, approximate (#23), or null when it has none.
 * @property distanceMeters how far [location] is from the renter's origin, or null when either is
 *   unknown. Set by [measuredFrom].
 */
data class BrowseListing(
    val id: String,
    val title: String,
    val category: ListingCategory,
    val price: Double,
    val photoPath: String? = null,
    val location: Coordinates? = null,
    val distanceMeters: Double? = null,
)

/** These listings with their distance from [origin], or without one when [origin] is null. */
internal fun List<BrowseListing>.measuredFrom(origin: Coordinates?): List<BrowseListing> = map {
  it.copy(distanceMeters = origin?.let { from -> it.location?.distanceMetersTo(from) })
}

/**
 * What the renter narrowed Browse down to. A listing is shown when it matches all of them.
 *
 * @property query text the listing's title must contain, ignoring case. Empty matches every title.
 * @property type the type listings must have, or null for both items and services.
 * @property category the category listings must be in, or null for any. When [type] is set, it is
 *   one of that type's categories.
 * @property maxPrice the highest price, in CHF, listings may have, or null for any price. It is
 *   compared with each listing's own price, per day for items and per hour for services.
 */
data class BrowseFilters(
    val query: String = "",
    val type: ListingType? = null,
    val category: ListingCategory? = null,
    val maxPrice: Double? = null,
) {
  fun matches(listing: BrowseListing): Boolean =
      (type == null || listing.category.type == type) &&
          (category == null || listing.category == category) &&
          (maxPrice == null || listing.price <= maxPrice) &&
          listing.title.contains(query, ignoreCase = true)

  /**
   * How many filters of the filter panel are on, for the badge on its button: the type, the
   * category and the max price. The search text is in sight, so it is not counted.
   */
  val panelFilterCount: Int
    get() = listOfNotNull(type, category, maxPrice).size
}

/**
 * @property photos the cards' photos downloaded so far, by Storage path. A photo still downloading,
 *   or whose download failed (offline, for example), is missing, and its card shows a placeholder.
 * @property origin where distances are measured from: the renter's location or their campus (#467),
 *   or null while neither is known.
 */
data class BrowseUiState(
    val listings: List<BrowseListing> = emptyList(),
    val origin: Coordinates? = null,
    val filters: BrowseFilters = BrowseFilters(),
    val isLoading: Boolean = false,
    val error: AppError? = null,
    val photos: Map<String, ByteArray> = emptyMap(),
) {
  /**
   * The categories to offer as chips: those with at least one listing, of the selected type when
   * one is. Ordered by name, items before services for the same name, so the two "Other" categories
   * sit side by side.
   */
  val categories: List<ListingCategory>
    get() = categoriesOf(filters.type)

  /**
   * The categories to offer once [type] is chosen in the filter panel, before it is applied: those
   * of [type] with at least one listing, or of both types for null, ordered as [categories].
   */
  fun categoriesOf(type: ListingType?): List<ListingCategory> =
      listings
          .map { it.category }
          .filter { type == null || it.type == type }
          .distinct()
          .sortedWith(compareBy({ it.id.substringAfter('_') }, { it.type != ListingType.ITEM }))

  /**
   * The listings that match [filters]. Nearest first once [origin] is known, and those without a
   * location last, since how far they are is unknown (#467); otherwise in the repository's order.
   */
  val filteredListings: List<BrowseListing>
    get() {
      val matching = listings.filter(filters::matches)
      return if (origin == null) matching
      else matching.sortedWith(compareBy(nullsLast()) { it.distanceMeters })
    }

  /**
   * Whether to say that no listing matches and offer to clear the filters: there are listings, but
   * the search text and filters hide them all.
   */
  val isEmptyBecauseOfFilters: Boolean
    get() = listings.isNotEmpty() && filteredListings.isEmpty()
}

/**
 * Maps a listing to its Browse card, or returns null for a listing that has not been saved yet.
 *
 * The distance is left out until [measuredFrom] sets it.
 */
internal fun Listing.toBrowseListing(): BrowseListing? {
  val id = listingId ?: return null
  return BrowseListing(
      id = id,
      title = title,
      category = category,
      price = price,
      photoPath = imagePaths.firstOrNull(),
      location = location?.let { Coordinates(it.latitude, it.longitude) },
  )
}

/**
 * Holds the Browse screen: the listings other users offer, with the renter's [BrowseFilters].
 * [currentUid] is the signed-in user, whose own listings are left out because they cannot rent from
 * themselves.
 *
 * @param centre where the renter is, from the [RenterLocationViewModel] shared with the map: the
 *   distances are measured from its [origin] (#467).
 * @param blockedUids the users the signed-in user blocked, whose listings are left out too (#37),
 *   and shown again once unblocked, without reloading. A failure hides nobody's.
 * @param isOnline whether the device is online, which [reloadWhenBackOnline] follows (#690).
 */
class BrowseViewModel(
    private val listingRepository: ListingRepository,
    private val currentUid: String,
    centre: StateFlow<MapCentre>,
    blockedUids: Flow<Set<String>> = emptyFlow(),
    private val isOnline: Flow<Boolean> = MutableStateFlow(true),
) : ViewModel() {

  private val _uiState = MutableStateFlow(BrowseUiState())
  val uiState: StateFlow<BrowseUiState> = _uiState.asStateFlow()

  /** The photos being downloaded, so that no photo is downloaded twice at once. */
  private val photosDownloading = mutableSetOf<String>()

  /** The listings last loaded, before the blocked users' are left out; null until loaded. */
  private var loaded: List<Listing>? = null
  /** The users I blocked, whose listings are left out (#37). */
  private var blocked = emptySet<String>()

  /**
   * Set when the connection came back during a load, which may have answered from the cache: the
   * listings are then refreshed once that load ends.
   */
  private var reloadAfterLoad = false

  init {
    viewModelScope.launch { centre.collect { setOrigin(it.origin) } }
    viewModelScope.launch {
      blockedUids
          // Without them, nobody's listings are hidden: the rules still refuse contacting them.
          .catch { exception -> exception.toAppError() }
          .collect { uids ->
            blocked = uids
            // The photos shown are kept: only those of cards shown again are downloaded.
            loaded?.let { show(it, downloadShown = false) }
          }
    }
    loadListings()
  }

  /**
   * Loads every listing from the repository except the signed-in user's own, which they manage from
   * the Toolbox, and those of the users they blocked, which come back if they unblock them. On
   * failure the listings already shown are kept, so a reload while offline does not empty the
   * screen. Each card's photo is then downloaded in the background, again even if it is already
   * shown, as on opening and Retry. Ignored while a load is already running.
   */
  fun loadListings() = load(downloadShownPhotos = true)

  /**
   * Reloads the listings when the user comes back to Browse, like [loadListings] but downloading
   * only the photos not shown yet: those of new listings, and those that failed before. A photo
   * already shown is kept, so switching tabs spends no data on it; an edit that put a new photo at
   * the same path shows on the next [loadListings]. Ignored while a load is already running.
   */
  fun refreshListings() = load(downloadShownPhotos = false)

  /**
   * Refreshes the listings, as [refreshListings] does, each time the device goes from offline to
   * online, until cancelled (#690): coming back to Browse offline, the resume reload answers from
   * the cache, so listings changed meanwhile show once the connection is back. If a load is
   * running, one refresh runs after it, however many times the connection came back. Collect it
   * only while Browse is shown: coming back to the tab already reloads.
   */
  suspend fun reloadWhenBackOnline() {
    isOnline.onBackOnline {
      if (_uiState.value.isLoading) reloadAfterLoad = true else refreshListings()
    }
  }

  /**
   * The load shared by [loadListings] and [refreshListings]: with [downloadShownPhotos] false, the
   * photos already in [BrowseUiState.photos] are not downloaded again.
   */
  private fun load(downloadShownPhotos: Boolean) {
    // Two loads at once could finish in any order, and the older answer would overwrite the newer.
    if (_uiState.value.isLoading) return
    _uiState.update { it.copy(isLoading = true, error = null) }
    viewModelScope.launch {
      try {
        listingRepository
            .getAllListings()
            .onSuccess { listings ->
              loaded = listings
              show(listings, downloadShown = downloadShownPhotos)
            }
            .onFailure { exception ->
              if (exception is CancellationException) throw exception
              _uiState.update { it.copy(error = exception.toAppError()) }
            }
      } finally {
        _uiState.update { it.copy(isLoading = false) }
      }
      // Not reached when the load was cancelled: the ViewModel was cleared.
      if (reloadAfterLoad) {
        reloadAfterLoad = false
        refreshListings()
      }
    }
  }

  /**
   * Shows [listings] as cards, less the signed-in user's own and those of the users they blocked,
   * and downloads each card's photo, or only those not shown yet when [downloadShown] is false.
   */
  private fun show(listings: List<Listing>, downloadShown: Boolean = true) {
    val cards = listings.visibleTo(currentUid, blocked).mapNotNull { it.toBrowseListing() }
    val photoPaths = cards.mapNotNull { it.photoPath }.toSet()
    _uiState.update {
      it.copy(
          listings = cards.measuredFrom(it.origin),
          // A category with no listing left has no chip, so could not be unselected.
          filters =
              it.filters.copy(
                  category =
                      it.filters.category?.takeIf { category ->
                        cards.any { card -> card.category == category }
                      }
              ),
          // A photo no card shows any more is dropped with its card.
          photos = it.photos.filterKeys { path -> path in photoPaths },
      )
    }
    val shown = _uiState.value.photos.keys
    photoPaths.filter { downloadShown || it !in shown }.forEach { downloadPhoto(it) }
  }

  /**
   * Downloads the photo at [path] into [BrowseUiState.photos], in its own coroutine so the cards
   * show without waiting for it. [loadListings] downloads it again even if it is already shown: an
   * edit can put a new photo at the same path, and the old one stays shown until the new one
   * arrives; [refreshListings] and an unblock skip it. A photo still downloading is skipped. A
   * failure leaves the placeholder without an error, and the photo is tried again on the next load.
   */
  private fun downloadPhoto(path: String) {
    if (!photosDownloading.add(path)) return
    viewModelScope.launch {
      try {
        attempt { listingRepository.loadListingImage(path) }
            .onSuccess { photo ->
              _uiState.update { state ->
                // Dropped if a reload removed its card while it was downloading.
                if (state.listings.none { it.photoPath == path }) state
                else state.copy(photos = state.photos + (path to photo))
              }
            }
      } finally {
        photosDownloading.remove(path)
      }
    }
  }

  /**
   * Measures the distances from [origin], the renter's location or campus, or leaves them out for
   * null.
   */
  private fun setOrigin(origin: Coordinates?) {
    _uiState.update {
      if (it.origin == origin) it
      else it.copy(origin = origin, listings = it.listings.measuredFrom(origin))
    }
  }

  fun updateQuery(query: String) {
    _uiState.update { it.copy(filters = it.filters.copy(query = query)) }
  }

  /**
   * Shows only listings of [type], or both items and services for null. A selected category of the
   * other type is cleared, since its chip is no longer shown.
   */
  fun selectType(type: ListingType?) {
    _uiState.update {
      val category =
          it.filters.category?.takeIf { category -> type == null || category.type == type }
      it.copy(filters = it.filters.copy(type = type, category = category))
    }
  }

  /** Shows only listings priced at or below [maxPrice] CHF, or at any price for null. */
  fun setMaxPrice(maxPrice: Double?) {
    _uiState.update { it.copy(filters = it.filters.copy(maxPrice = maxPrice)) }
  }

  /**
   * Applies what the renter chose in the filter panel: the [type], the [category] and the
   * [maxPrice], each null for none. The search text is kept. A category of the other type is
   * dropped, since it could never match.
   */
  fun applyPanelFilters(type: ListingType?, category: ListingCategory?, maxPrice: Double?) {
    _uiState.update {
      val kept = category?.takeIf { type == null || it.type == type }
      it.copy(filters = it.filters.copy(type = type, category = kept, maxPrice = maxPrice))
    }
  }

  /** Turns every filter off, the search text included, so that every listing shows again. */
  fun clearFilters() {
    _uiState.update { it.copy(filters = BrowseFilters()) }
  }

  /** Selects [category], or clears it when it is already selected. */
  fun selectCategory(category: ListingCategory) {
    _uiState.update {
      val selected = if (it.filters.category == category) null else category
      it.copy(filters = it.filters.copy(category = selected))
    }
  }
}
