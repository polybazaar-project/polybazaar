// Co-authored-by: GitHub Copilot CLI (Claude Haiku 5.5)
// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.profile.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.android.polybazaar.auth.model.User
import com.android.polybazaar.browse.viewmodel.BrowseListing
import com.android.polybazaar.browse.viewmodel.toBrowseListing
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.model.toAppError
import com.android.polybazaar.listing.model.Listing
import com.android.polybazaar.listing.model.ListingRepository
import com.android.polybazaar.profile.model.ProfileRepository
import com.android.polybazaar.review.model.TrustSummary
import com.android.polybazaar.review.model.TrustSummaryRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

data class LenderProfileUiState(
    val profile: User? = null,
    /**
     * The profile photo's encoded bytes; null when there is none, it has not loaded or it failed.
     */
    val photo: ByteArray? = null,
    val listings: List<BrowseListing> = emptyList(),
    /** The listing cards' first photos downloaded so far, by Storage path. */
    val photos: Map<String, ByteArray> = emptyMap(),
    val profileLoaded: Boolean = false,
    val listingsLoaded: Boolean = false,
    /** Why the profile could not be read. It is shown only when no profile arrived. */
    val profileError: AppError? = null,
    /** Why the listings could not be read. It is shown in place of "no listings". */
    val listingsError: AppError? = null,
    /** The user's average rating as a lender and as a renter; null until it first arrives. */
    val trustSummary: TrustSummary? = null,
    /** Why the ratings could not be read. It hides only the ratings, never the profile. */
    val trustSummaryError: AppError? = null,
) {
  // Loading ends only when both parts have answered, so a missing profile is not shown before it
  // arrives.
  val isLoading: Boolean
    get() = !(profileLoaded && listingsLoaded)

  /**
   * Whether the ratings have answered, with a summary or [trustSummaryError]. The profile and
   * listings never wait for it: offline, a summary not in the cache may never arrive.
   */
  val trustSummaryLoaded: Boolean
    get() = trustSummary != null || trustSummaryError != null
}

/**
 * Shows another user's profile, their average ratings and their listings, opened from a listing or
 * a conversation.
 */
class LenderProfileViewModel(
    private val profileRepository: ProfileRepository,
    private val listingRepository: ListingRepository,
    private val trustSummaryRepository: TrustSummaryRepository,
) : ViewModel() {

  private val _uiState = MutableStateFlow(LenderProfileUiState())
  val uiState: StateFlow<LenderProfileUiState> = _uiState.asStateFlow()

  private var profileJob: Job? = null
  private var listingsJob: Job? = null
  private var trustSummaryJob: Job? = null

  /** Parent of the listing photo retries, so a full load cancels them all. */
  private var listingPhotoRetryJob: Job? = null

  /** The read of the listings started on return; it does not cover their photo downloads. */
  private var listingsRefreshJob: Job? = null

  /** The user whose profile was last asked for. */
  private var loadedUid: String? = null

  /** Whether the last download of the profile photo failed, so coming back tries it again. */
  private var profilePhotoFailed = false

  /** Bumped to download the current profile photo again. */
  private val profilePhotoRetries = MutableStateFlow(0)

  /** The listing photos whose last download failed, so coming back tries them again. */
  private var failedListingPhotos: Set<String> = emptySet()

  /**
   * Loads the profile, ratings and listings of [uid], dropping whatever was shown for a previous
   * user. The profile and ratings keep updating while the screen is open.
   *
   * The screen calls this every time it comes back into view (back from a listing, or after a
   * rotation), so the current state is kept when [uid] is already loaded or loading: same user,
   * profile still followed, and no listings or ratings error. After a profile, listings or ratings
   * error it loads again, which works as a retry. When it keeps the state, it downloads again the
   * profile and listing photos whose last download failed (when offline, for example), and only
   * those, and reads the listings again in the background, so one published, paused or deleted
   * meanwhile shows without the loading state.
   */
  fun loadLender(uid: String) {
    val state = _uiState.value
    if (
        uid == loadedUid &&
            // A profile error ends profileJob, so this also reloads after one.
            profileJob?.isActive == true &&
            state.listingsError == null &&
            state.trustSummaryError == null
    ) {
      if (profilePhotoFailed) {
        // Cleared now, so coming back again while the retry runs starts no other one.
        profilePhotoFailed = false
        profilePhotoRetries.update { it + 1 }
      }
      retryListingPhotos()
      refreshListings(uid)
      return
    }
    loadedUid = uid
    profilePhotoFailed = false
    failedListingPhotos = emptySet()
    listingPhotoRetryJob?.cancel()
    listingPhotoRetryJob = null
    listingsRefreshJob?.cancel()
    listingsRefreshJob = null
    profileJob?.cancel()
    listingsJob?.cancel()
    trustSummaryJob?.cancel()
    _uiState.value = LenderProfileUiState()
    profileJob = viewModelScope.launch { loadProfile(uid) }
    listingsJob = viewModelScope.launch { loadListings(uid) }
    trustSummaryJob = viewModelScope.launch { loadTrustSummary(uid) }
  }

  /**
   * Follows the profile of [uid], and downloads its photo whenever its path changes or a retry
   * asks. The previous photo is dropped as soon as the path changes, so a failed download of the
   * new one shows the default avatar rather than a photo the lender replaced or removed. A path
   * change also cancels a retry of the old path.
   */
  private suspend fun loadProfile(uid: String) {
    try {
      profileRepository
          .observeProfile(uid)
          .onEach { profile ->
            _uiState.update { it.copy(profile = profile, profileLoaded = true) }
          }
          .map { it?.photoPath }
          .distinctUntilChanged()
          // The current count only lets the first path through; a later bump downloads it again.
          .combine(profilePhotoRetries) { photoPath, _ -> photoPath }
          .collectLatest { photoPath ->
            profilePhotoFailed = false
            _uiState.update { it.copy(photo = null) }
            photoPath?.let { loadProfilePhoto(it) }
          }
    } catch (exception: Exception) {
      if (exception is CancellationException) throw exception
      _uiState.update { it.copy(profileError = exception.toAppError(), profileLoaded = true) }
    }
  }

  /**
   * On failure (when offline, for example) the avatar stays the default one, with no error, and
   * coming back to the screen tries again.
   */
  private suspend fun loadProfilePhoto(photoPath: String) {
    try {
      val photo = profileRepository.loadProfilePhoto(photoPath)
      _uiState.update { it.copy(photo = photo) }
    } catch (exception: Exception) {
      if (exception is CancellationException) throw exception
      Log.w(TAG, "Could not load the profile photo", exception)
      profilePhotoFailed = true
    }
  }

  // Kept apart from [LenderProfileUiState.profileError] and [LenderProfileUiState.listingsError]:
  // a failure here hides only the ratings.
  private suspend fun loadTrustSummary(uid: String) {
    try {
      trustSummaryRepository.observeTrustSummary(uid).collect { summary ->
        _uiState.update { it.copy(trustSummary = summary) }
      }
    } catch (exception: Exception) {
      if (exception is CancellationException) throw exception
      _uiState.update { it.copy(trustSummaryError = exception.toAppError()) }
    }
  }

  /**
   * Downloads again the listing photos that failed. Each path leaves the failed set as its retry
   * starts, so coming back while it runs does not download it twice.
   */
  private fun retryListingPhotos() {
    val paths = failedListingPhotos
    if (paths.isEmpty()) return
    failedListingPhotos = emptySet()
    paths.forEach { path -> launchListingPhoto(path) }
  }

  /**
   * Downloads the listing photo at [path] outside the first load, under [listingPhotoRetryJob], so
   * a full load cancels it.
   */
  private fun launchListingPhoto(path: String) {
    val parent =
        listingPhotoRetryJob
            ?: SupervisorJob(viewModelScope.coroutineContext.job).also { listingPhotoRetryJob = it }
    viewModelScope.launch(parent) { loadListingPhoto(path) }
  }

  /**
   * Reads the listings of [uid] again, once the first read has answered and when no other re-read
   * runs. The listings shown are replaced only when the answer arrives, with no loading state, and
   * only the photos no listing had before are downloaded: the others are downloaded, still
   * downloading, or failed and retried by [retryListingPhotos]. A failed re-read keeps the listings
   * shown, with no error, and the next return tries again.
   */
  private fun refreshListings(uid: String) {
    if (!_uiState.value.listingsLoaded || listingsRefreshJob?.isActive == true) return
    listingsRefreshJob = viewModelScope.launch {
      listingRepository
          .getListingsByOwner(uid)
          .onSuccess { listings ->
            val pathsBefore = _uiState.value.listings.mapNotNull { it.photoPath }.toSet()
            val shown = shownListings(listings)
            val paths = shown.mapNotNull { it.photoPath }.toSet()
            // The photos of listings no longer shown are dropped, and not retried.
            _uiState.update { state ->
              state.copy(listings = shown, photos = state.photos.filterKeys { it in paths })
            }
            failedListingPhotos = failedListingPhotos intersect paths
            paths.filterNot { it in pathsBefore }.forEach { path -> launchListingPhoto(path) }
          }
          .onFailure { exception ->
            if (exception is CancellationException) throw exception
            Log.w(TAG, "Could not read the listings again", exception)
          }
    }
  }

  // A paused listing is hidden from other users; its owner sees it in the Toolbox.
  private fun shownListings(listings: List<Listing>): List<BrowseListing> =
      listings.filterNot { listing -> listing.isPaused }.mapNotNull { it.toBrowseListing() }

  private suspend fun loadListings(uid: String) {
    listingRepository
        .getListingsByOwner(uid)
        .onSuccess { listings ->
          val shown = shownListings(listings)
          _uiState.update { it.copy(listings = shown, listingsLoaded = true) }
          // Children of the listings job, so opening another user cancels them.
          coroutineScope {
            shown
                .mapNotNull { it.photoPath }
                .distinct()
                .forEach { path -> launch { loadListingPhoto(path) } }
          }
        }
        .onFailure { exception ->
          if (exception is CancellationException) throw exception
          _uiState.update { it.copy(listingsError = exception.toAppError(), listingsLoaded = true) }
        }
  }

  /**
   * Downloads the listing photo at [path] into [LenderProfileUiState.photos]. A failure leaves the
   * placeholder, with no error, and coming back to the screen tries again. An answer that arrives
   * after a re-read removed every listing with [path] is ignored, so the photo does not come back.
   */
  private suspend fun loadListingPhoto(path: String) {
    try {
      val photo = listingRepository.loadListingImage(path)
      _uiState.update { state ->
        if (state.isShown(path)) state.copy(photos = state.photos + (path to photo)) else state
      }
    } catch (exception: Exception) {
      if (exception is CancellationException) throw exception
      Log.w(TAG, "Could not load a listing photo", exception)
      if (_uiState.value.isShown(path)) failedListingPhotos = failedListingPhotos + path
    }
  }

  private fun LenderProfileUiState.isShown(photoPath: String): Boolean = listings.any {
    it.photoPath == photoPath
  }

  private companion object {
    const val TAG = "LenderProfileViewModel"
  }
}
