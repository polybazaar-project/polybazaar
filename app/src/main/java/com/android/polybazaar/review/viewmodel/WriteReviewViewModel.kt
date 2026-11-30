// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.review.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.android.polybazaar.auth.model.AuthRepository
import com.android.polybazaar.auth.model.ViewerCache
import com.android.polybazaar.booking.model.Booking
import com.android.polybazaar.booking.model.BookingRepository
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.model.toAppError
import com.android.polybazaar.listing.model.ListingRepository
import com.android.polybazaar.profile.model.ProfileRepository
import com.android.polybazaar.review.model.ReviewRepository
import com.android.polybazaar.review.model.ReviewRules
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * State of the screen where one party of a completed booking reviews the other (#38, #39).
 *
 * @property booking the booking to review, or null until it is loaded.
 * @property isLoading true while the booking is being loaded.
 * @property error why the booking could not be loaded, or null. The screen offers Retry.
 * @property isNotReviewable true when [booking] is loaded but the signed-in user may not review it
 *   ([ReviewRules.canReview]): it is not completed, or they are not one of its parties.
 * @property alreadyReviewed true when the signed-in user has already reviewed [booking], a review
 *   still queued offline included.
 * @property subjectName the username of the party reviewed, or null until loaded or when it could
 *   not be: the screen shows the header without it.
 * @property subjectPhoto the profile photo of the party reviewed, or null without one, until loaded
 *   or when it could not be downloaded: the screen shows a placeholder. Compared by reference in
 *   [equals], as a [ByteArray] is.
 * @property listingTitle the title of the booked listing, or null until loaded or when it could not
 *   be. The booked days are in [booking].
 */
data class WriteReviewUiState(
    val booking: Booking? = null,
    val isLoading: Boolean = false,
    val error: AppError? = null,
    val isNotReviewable: Boolean = false,
    val alreadyReviewed: Boolean = false,
    val subjectName: String? = null,
    val subjectPhoto: ByteArray? = null,
    val listingTitle: String? = null,
)

/**
 * Loads the booking [bookingId] for its signed-in party to review the other one. Works the same for
 * the renter and the lender: it always reviews the other party of the booking.
 */
class WriteReviewViewModel(
    private val bookingId: String,
    private val reviewRepository: ReviewRepository,
    private val bookingRepository: BookingRepository,
    authRepository: AuthRepository,
    private val profileRepository: ProfileRepository,
    private val listingRepository: ListingRepository,
) : ViewModel() {

  private val _uiState = MutableStateFlow(WriteReviewUiState())
  val uiState: StateFlow<WriteReviewUiState> = _uiState.asStateFlow()

  /** The signed-in user once read, kept for the rest of the screen's life. */
  private val viewerCache = ViewerCache(authRepository)

  /**
   * Whether [loadHeader] has run, so that a Retry of the booking does not load the header again.
   */
  private var headerRequested = false

  init {
    load()
    observeReviewed()
  }

  /**
   * Loads the booking and the signed-in user, for example again after a failure (Retry). Ignored
   * while a load is already running. On failure the booking already shown is kept.
   */
  fun load() {
    if (_uiState.value.isLoading) return
    _uiState.update { it.copy(isLoading = true, error = null) }
    viewModelScope.launch {
      try {
        val viewer = viewerCache.viewer()
        if (viewer == null) {
          _uiState.update { it.copy(error = AppError.UNAUTHENTICATED) }
          return@launch
        }
        // There is no lookup by id: the booking is one of the user's, as renter or as lender.
        val booking =
            bookingRepository.getBookingsForRenter().find { it.id == bookingId }
                ?: bookingRepository.getBookingsForLender().find { it.id == bookingId }
        if (booking == null) {
          _uiState.update { it.copy(error = AppError.NOT_FOUND) }
          return@launch
        }
        val reviewable = ReviewRules.canReview(booking, viewer.uid)
        _uiState.update { it.copy(booking = booking, isNotReviewable = !reviewable) }
        val subjectUid = ReviewRules.subjectOf(booking, viewer.uid)
        if (reviewable && subjectUid != null && !headerRequested) {
          headerRequested = true
          loadHeader(booking, subjectUid)
        }
      } catch (exception: Exception) {
        // Cancellation means the screen was closed: it is not an error to show.
        if (exception is CancellationException) throw exception
        _uiState.update { it.copy(error = exception.toAppError()) }
      } finally {
        // Also on cancellation, otherwise the guard above would block every later load.
        _uiState.update { it.copy(isLoading = false) }
      }
    }
  }

  /**
   * Loads who and what is reviewed: [subjectUid]'s username and photo, and the listing's title.
   * Each piece that fails stays null without an error: the header is not needed to send.
   */
  private fun loadHeader(booking: Booking, subjectUid: String) {
    viewModelScope.launch {
      val subject = orNull { profileRepository.observeProfile(subjectUid).first() }
      _uiState.update { it.copy(subjectName = subject?.username) }
      val photoPath = subject?.photoPath ?: return@launch
      val photo = orNull { profileRepository.loadProfilePhoto(photoPath) }
      _uiState.update { it.copy(subjectPhoto = photo) }
    }
    viewModelScope.launch {
      val listing = orNull { listingRepository.getListing(booking.listingId).getOrNull() }
      _uiState.update { it.copy(listingTitle = listing?.title) }
    }
  }

  /** The result of [block], or null when it fails; cancellation still cancels. */
  private suspend fun <T> orNull(block: suspend () -> T): T? =
      try {
        block()
      } catch (exception: Exception) {
        if (exception is CancellationException) throw exception
        null
      }

  private fun observeReviewed() {
    viewModelScope.launch {
      reviewRepository
          .observeReviewedBookingIds()
          // Ignored on failure: the screen still lets the user send, and the repository's fixed
          // review id and the security rules refuse a second review of the same booking anyway.
          .catch {}
          .collect { ids -> _uiState.update { it.copy(alreadyReviewed = bookingId in ids) } }
    }
  }
}
