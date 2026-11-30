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
 */
data class WriteReviewUiState(
    val booking: Booking? = null,
    val isLoading: Boolean = false,
    val error: AppError? = null,
    val isNotReviewable: Boolean = false,
    val alreadyReviewed: Boolean = false,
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
        _uiState.update {
          it.copy(
              booking = booking,
              isNotReviewable = !ReviewRules.canReview(booking, viewer.uid),
          )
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
