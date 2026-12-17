// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.toolbox.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.android.polybazaar.booking.model.Booking
import com.android.polybazaar.booking.model.BookingRepository
import com.android.polybazaar.connectivity.model.Fetched
import com.android.polybazaar.connectivity.model.onBackOnline
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.model.toAppError
import com.android.polybazaar.listing.model.Listing
import com.android.polybazaar.listing.model.ListingRepository
import com.android.polybazaar.listing.model.ListingType
import com.android.polybazaar.listing.model.PendingListing
import com.android.polybazaar.listing.model.PendingListingChange
import com.android.polybazaar.listing.model.withPaused
import com.android.polybazaar.toolbox.model.ToolboxListingStatus
import com.android.polybazaar.toolbox.model.ToolboxSyncLog
import com.android.polybazaar.toolbox.model.toolboxListingStatus
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * State of the Toolbox, the part of the profile that shows what the user is responsible for (#20).
 *
 * Only the user's own listings for now; the items they rent will be added once rentals exist.
 *
 * @property listings the signed-in user's listings: first their drafts not published yet, then the
 *   others in the order the repository returns them.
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
 *   loaded from the server on this device: the cache may then hold only some of them, so only the
 *   drafts created offline are shown.
 * @property draftIds the ids of the [listings] that are drafts created offline, not published yet.
 * @property waitingToSync the ids of the [listings] created or changed offline and not saved yet.
 * @property refusedDraftIds the ids of the drafts refused for good when published (#714), which
 *   will never sync: the user can only delete them.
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
    val draftIds: Set<String> = emptySet(),
    val waitingToSync: Set<String> = emptySet(),
    val refusedDraftIds: Set<String> = emptySet(),
) {
  /** Whether to say when the listings last loaded: they may be out of date. */
  val showsLastUpdated: Boolean
    get() = lastSyncedAt != null && (isFromCache || error != null)

  /**
   * The status of [listing] on [today], or null when it depends on [bookings] that are not loaded:
   * a paused listing is known to be paused without them. A draft has no status: it is not
   * published.
   */
  fun statusOf(listing: Listing, today: LocalDate): ToolboxListingStatus? =
      when {
        listing.listingId in draftIds -> null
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
 * @param pendingChanges the changes made offline and not saved yet. The user's pending edit, pause
 *   or resume is shown on its listing, and a listing they deleted is hidden.
 * @param pendingDrafts the listings created offline and not published yet; the user's are listed
 *   first.
 * @param removeDraft deletes a draft from the device, for [deleteRefusedDraft].
 * @param now the current time, recorded when the listings load from the server.
 * @param isOnline whether the device is online, which [reloadWhenBackOnline] follows (#690).
 */
class ToolboxViewModel(
    private val listingRepository: ListingRepository,
    private val bookingRepository: BookingRepository,
    private val uid: String,
    private val syncLog: ToolboxSyncLog,
    private val pendingChanges: StateFlow<List<PendingListingChange>> =
        MutableStateFlow(emptyList()),
    private val pendingDrafts: StateFlow<List<PendingListing>> = MutableStateFlow(emptyList()),
    private val removeDraft: suspend (String) -> Unit = {},
    private val now: () -> Instant = Instant::now,
    private val isOnline: Flow<Boolean> = MutableStateFlow(true),
) : ViewModel() {

  // Read up front, so a first load that fails can still say when the listings last loaded.
  private val _uiState = MutableStateFlow(ToolboxUiState(lastSyncedAt = syncLog.lastSyncedAt(uid)))
  val uiState: StateFlow<ToolboxUiState> = _uiState.asStateFlow()

  /** The listings as last loaded, before [pendingDrafts] and [pendingChanges] are shown on them. */
  private var loadedListings: List<Listing> = emptyList()

  /**
   * Set when a draft or change left the queue, or the connection came back, during a load, which
   * may have read before it was saved or answered from the cache: the listings are then read again
   * once that load ends.
   */
  private var reloadAfterLoad = false

  /**
   * The drafts published and listings deleted while a load ran. That load may have read before they
   * were saved, so it does not replace them: they stay as shown until the reload.
   */
  private var goneDuringLoad = emptySet<String>()

  /** The user's drafts and changes still waiting in the queue, as last collected. */
  private var drafts = emptyList<PendingListing>()
  private var changes = emptyList<PendingListingChange>()

  init {
    loadListings()
    viewModelScope.launch {
      combine(pendingDrafts, pendingChanges) { allDrafts, allChanges ->
            allDrafts.filter { it.ownerUid == uid } to allChanges.filter { it.ownerUid == uid }
          }
          .collect { (newDrafts, newChanges) ->
            // Only the sync removes a draft, once published, and a delete, once saved or the
            // listing gone: until the reload, the listings are shown as Firestore now has them. A
            // refused draft is never published: it goes only when the user deletes it.
            val published = drafts.filter { old ->
              !old.isRefused && newDrafts.none { it.id == old.id }
            }
            val left = changes.filter { old -> newChanges.none { it.listingId == old.listingId } }
            val gone =
                published.map { it.id }.toSet() + left.filter { it.isDeleted }.map { it.listingId }
            loadedListings =
                published.map { it.shown() } + loadedListings.filter { it.listingId !in gone }
            drafts = newDrafts
            changes = newChanges
            _uiState.update { it.withPending() }
            // Saved or dropped: the listing as Firestore now has it replaces the one shown.
            if (published.isNotEmpty() || left.isNotEmpty()) {
              if (_uiState.value.isLoading) {
                reloadAfterLoad = true
                goneDuringLoad += gone
              } else loadListings()
            }
          }
    }
  }

  /**
   * Deletes the user's draft [id] from the device, if it was refused for good (#714): it can never
   * be published. A draft still waiting to sync is never deleted here.
   */
  fun deleteRefusedDraft(id: String) {
    if (id !in _uiState.value.refusedDraftIds) return
    viewModelScope.launch {
      try {
        removeDraft(id)
      } catch (exception: Exception) {
        if (exception is CancellationException) throw exception
        // The draft stays listed, so the user can try again.
        Log.w(TAG, "Could not delete refused draft $id", exception)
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
   * server on this device, as the cache may otherwise hold only some of them; the drafts created
   * offline are shown either way. A failure of the bookings shows no error, as the listings are
   * still worth showing, so the bookings are dropped instead: a status from an earlier load would
   * look current.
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
            .onSuccess { showLoaded(it) }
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
        goneDuringLoad = emptySet()
        loadListings()
      }
    }
  }

  /**
   * Loads the listings again, as [loadListings] does, each time the device goes from offline to
   * online, until cancelled (#690): coming back to the Toolbox offline, the resume reload answers
   * from the cache, so listings changed meanwhile show once the connection is back. If a load is
   * running, one load runs after it, however many times the connection came back, and the drafts
   * published and listings deleted during it are kept as shown. Collect it only while the Toolbox
   * is shown: coming back to it already reloads.
   */
  suspend fun reloadWhenBackOnline() {
    isOnline.onBackOnline {
      if (_uiState.value.isLoading) reloadAfterLoad = true else loadListings()
    }
  }

  /**
   * Shows the [fetched] listings, recording when they loaded from the server. Listings read from
   * the cache are dropped if they never loaded from the server on this device. A draft published or
   * a listing deleted during the load stays as shown: the load may have read before it was saved.
   */
  private fun showLoaded(fetched: Fetched<List<Listing>>) {
    val lastSyncedAt: Instant? =
        if (fetched.isFromCache) syncLog.lastSyncedAt(uid)
        else now().also { syncLog.recordSync(uid, it) }
    val neverSynced = lastSyncedAt == null
    val loaded = if (neverSynced) emptyList() else fetched.value
    // Kept even if the reload that follows fails: only the listings it may have read too early are
    // left as shown. Those still loaded are the published drafts, a deleted listing being gone.
    loadedListings =
        loadedListings.filter { it.listingId in goneDuringLoad } +
            loaded.filter { it.listingId !in goneDuringLoad }
    _uiState.update {
      it.copy(
              lastSyncedAt = lastSyncedAt,
              isFromCache = fetched.isFromCache,
              neverSynced = neverSynced,
          )
          .withPending()
    }
  }

  /** This draft as a listing under the id it will be published with, without its local photos. */
  private fun PendingListing.shown(): Listing =
      listing.saved(id, listing.imagePaths, uid, listing.isPaused)

  /**
   * This state showing the [loadedListings] with the user's [drafts] first, shown from the device
   * even when the listings never loaded from the server, and their [changes]: a deleted listing is
   * hidden at once.
   */
  private fun ToolboxUiState.withPending(): ToolboxUiState {
    val draftIds = drafts.map { it.id }.toSet()
    // A draft just published stays queued until the sync removes it: shown once, as the draft.
    val hidden = draftIds + changes.filter { it.isDeleted }.map { it.listingId }
    return copy(
        listings =
            drafts.map { it.shown() } +
                loadedListings.filter { it.listingId !in hidden }.withChanges(changes),
        draftIds = draftIds,
        // A refused draft is not waiting: it will never sync.
        waitingToSync =
            drafts.filterNot { it.isRefused }.map { it.id }.toSet() +
                changes.filterNot { it.isDeleted }.map { it.listingId },
        refusedDraftIds = drafts.filter { it.isRefused }.map { it.id }.toSet(),
    )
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
