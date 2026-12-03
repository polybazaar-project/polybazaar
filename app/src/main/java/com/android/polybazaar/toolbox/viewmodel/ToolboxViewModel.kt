// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.toolbox.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.android.polybazaar.booking.model.Booking
import com.android.polybazaar.booking.model.BookingRepository
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.model.toAppError
import com.android.polybazaar.listing.model.Listing
import com.android.polybazaar.listing.model.ListingRepository
import com.android.polybazaar.listing.model.ListingType
import com.android.polybazaar.listing.model.PendingListingChange
import com.android.polybazaar.listing.model.withPaused
import com.android.polybazaar.toolbox.model.ToolboxListingStatus
import com.android.polybazaar.toolbox.model.ToolboxSyncLog
import com.android.polybazaar.toolbox.model.toolboxListingStatus
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * State of the Toolbox, the part of the profile that shows what the user is responsible for (#20).
 *
 * Only the user's own listings for now; the items they rent will be added once rentals exist.
 *
 * @property listings the signed-in user's listings, in the order the repository returns them.
 * @property isLoading true while the listings are being loaded.
 * @property error why the last load failed, or null.
 * @property selectedType the type the listings are filtered by, or null to show them all.
 * @property bookings the bookings of all the user's listings, or null until they are first loaded
 *   and after the last load of them failed: the listings then show only whether they are paused,
 *   since bookings from an earlier load may be out of date.
 * @property lastSyncedAt when the listings last loaded from the server on this device, or null if
 *   they never did.
 * @property isFromCache true when the last load answered from the on-device cache, as offline.
 * @property neverSynced true when the last load answered from the cache but the listings never
 *   loaded from the server on this device: the cache may then hold only some of them, so none are
 *   shown.
 */
data class ToolboxUiState(
    val listings: List<Listing> = emptyList(),
    val isLoading: Boolean = false,
    val error: AppError? = null,
    val selectedType: ListingType? = null,
    val bookings: List<Booking>? = null,
    val lastSyncedAt: Instant? = null,
    val isFromCache: Boolean = false,
    val neverSynced: Boolean = false,
) {
  /** Whether to say when the listings last loaded: they may be out of date. */
  val showsLastUpdated: Boolean
    get() = lastSyncedAt != null && (isFromCache || error != null)

  /**
   * The status of [listing] on [today], or null when it depends on [bookings] that are not loaded:
   * a paused listing is known to be paused without them.
   */
  fun statusOf(listing: Listing, today: LocalDate): ToolboxListingStatus? =
      when {
        listing.isPaused -> ToolboxListingStatus.Paused
        bookings == null -> null
        else -> toolboxListingStatus(listing, bookings, today)
      }

  /** The [listings] of the [selectedType], or all of them when no type is selected. */
  val filteredListings: List<Listing>
    get() = if (selectedType == null) listings else listings.filter { it.type == selectedType }
}

/**
 * Loads the signed-in user's listings for the Toolbox, with the bookings that give their status.
 *
 * @param uid the signed-in user, whose last load from the server [syncLog] records.
 * @param pendingChanges the user's changes made offline and not saved yet. A pending edit, pause or
 *   resume is shown on its listing; a pending delete is not shown yet (#42).
 * @param now the current time, recorded when the listings load from the server.
 */
class ToolboxViewModel(
    private val listingRepository: ListingRepository,
    private val bookingRepository: BookingRepository,
    private val uid: String,
    private val syncLog: ToolboxSyncLog,
    private val pendingChanges: StateFlow<List<PendingListingChange>> =
        MutableStateFlow(emptyList()),
    private val now: () -> Instant = Instant::now,
) : ViewModel() {

  // Read up front, so a first load that fails can still say when the listings last loaded.
  private val _uiState = MutableStateFlow(ToolboxUiState(lastSyncedAt = syncLog.lastSyncedAt(uid)))
  val uiState: StateFlow<ToolboxUiState> = _uiState.asStateFlow()

  /** The listings as last loaded, before [pendingChanges] are shown on them. */
  private var loadedListings: List<Listing> = emptyList()

  /** Set when a change was saved during a load, which may have read its listing before it. */
  private var reloadAfterLoad = false

  init {
    loadListings()
    viewModelScope.launch {
      var previous = emptyList<PendingListingChange>()
      pendingChanges.collect { changes ->
        _uiState.update { it.copy(listings = loadedListings.withChanges(changes)) }
        // Saved or dropped: the listing as Firestore now has it replaces the one shown.
        if (previous.any { old -> changes.none { it.listingId == old.listingId } }) {
          if (_uiState.value.isLoading) reloadAfterLoad = true else loadListings()
        }
        previous = changes
      }
    }
  }

  /** Shows only the listings of [type], or all of them when [type] is null. */
  fun selectType(type: ListingType?) {
    _uiState.update { it.copy(selectedType = type) }
  }

  /**
   * Loads the user's listings and their bookings, for example again after a failure (Retry) or
   * after creating one. Ignored while a load is already running. On failure the listings already
   * shown are kept, so a reload while offline does not empty the Toolbox, and the error says they
   * may be out of date. Listings read from the cache are shown only if they once loaded from the
   * server on this device, as the cache may otherwise hold only some of them. A failure of the
   * bookings shows no error, as the listings are still worth showing, so the bookings are dropped
   * instead: a status from an earlier load would look current.
   */
  fun loadListings() {
    // Two loads at once could finish in any order, and the older answer would overwrite the newer.
    if (_uiState.value.isLoading) return
    _uiState.update { it.copy(isLoading = true, error = null) }
    viewModelScope.launch {
      // At the same time as the listings, so the statuses do not arrive a round trip later.
      val bookings = async { loadBookings() }
      try {
        listingRepository
            .getMyListings()
            .onSuccess { fetched ->
              val lastSyncedAt =
                  if (fetched.isFromCache) syncLog.lastSyncedAt(uid)
                  else now().also { syncLog.recordSync(uid, it) }
              val neverSynced = lastSyncedAt == null
              loadedListings = if (neverSynced) emptyList() else fetched.value
              _uiState.update {
                it.copy(
                    listings = loadedListings.withChanges(pendingChanges.value),
                    lastSyncedAt = lastSyncedAt,
                    isFromCache = fetched.isFromCache,
                    neverSynced = neverSynced,
                )
              }
            }
            .onFailure { exception ->
              // Cancellation means the Toolbox was closed: it is not an error to show.
              if (exception is CancellationException) throw exception
              _uiState.update { it.copy(error = exception.toAppError()) }
            }
        val loaded = bookings.await()
        _uiState.update { it.copy(bookings = loaded) }
      } finally {
        // Also on cancellation, otherwise the guard above would block every later load.
        _uiState.update { it.copy(isLoading = false) }
      }
      if (reloadAfterLoad) {
        reloadAfterLoad = false
        loadListings()
      }
    }
  }

  /**
   * These listings with the user's edit, pause or resume made offline, until it is saved, as the
   * listing detail shows them. The edit's new photos are not shown until saved.
   */
  private fun List<Listing>.withChanges(changes: List<PendingListingChange>): List<Listing> =
      map { listing ->
        val change = changes.find { it.listingId == listing.listingId } ?: return@map listing
        val paused = change.paused ?: listing.isPaused
        val edit = change.edit?.takeIf { change.ownerUid == listing.ownerUid }
        val listingId = listing.listingId
        if (edit != null && listingId != null) {
          edit.saved(listingId, edit.imagePaths, change.ownerUid, paused)
        } else listing.withPaused(paused)
      }

  /**
   * The user's bookings as a lender, or null when they cannot be read. The failure is logged, as
   * nothing on screen reports it: a malformed booking would otherwise hide every status silently.
   */
  private suspend fun loadBookings(): List<Booking>? =
      try {
        bookingRepository.getBookingsForLender()
      } catch (exception: Exception) {
        if (exception is CancellationException) throw exception
        Log.w(TAG, "Could not load the bookings, so the listings show no status", exception)
        null
      }

  private companion object {
    const val TAG = "ToolboxViewModel"
  }
}
