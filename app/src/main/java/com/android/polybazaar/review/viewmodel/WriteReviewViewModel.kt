// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.review.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.android.polybazaar.auth.model.AuthRepository
import com.android.polybazaar.auth.model.NoSessionException
import com.android.polybazaar.auth.model.User
import com.android.polybazaar.auth.model.ViewerCache
import com.android.polybazaar.booking.model.Booking
import com.android.polybazaar.booking.model.BookingRepository
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.model.toAppError
import com.android.polybazaar.listing.model.ListingRepository
import com.android.polybazaar.profile.model.ProfileRepository
import com.android.polybazaar.review.model.ReviewRepository
import com.android.polybazaar.review.model.ReviewRules
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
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
 * @property loadError why the booking could not be loaded, or null. The screen offers Retry; a
 *   booking already shown stays.
 * @property sendError why the review could not be sent, now or when the server rejected it later,
 *   or null. Send is enabled again.
 * @property reviewingLender true when the signed-in user reviews the lender of [booking] (they are
 *   its renter), false when they review its renter (they are its lender), or null until [booking]
 *   is loaded or when they are not one of its parties. The screen says "Rate lender" or "Rate
 *   renter" from it.
 * @property isNotReviewable true when [booking] is loaded but the signed-in user may not review it
 *   ([ReviewRules.canReview]): it is not completed (nor, for its renter, is the return overdue), or
 *   they are not one of its parties.
 * @property alreadyReviewed true when the signed-in user has already reviewed [booking], a review
 *   still queued offline included.
 * @property subjectName the username of the party reviewed, or null until loaded or when it could
 *   not be: the screen shows the header without it.
 * @property subjectPhoto the profile photo of the party reviewed, or null without one, until loaded
 *   or when it could not be downloaded: the screen shows a placeholder. Compared by reference in
 *   [equals], as a [ByteArray] is.
 * @property listingTitle the title of the booked listing, or null until loaded or when it could not
 *   be. The booked days are in [booking].
 * @property rating the number of stars chosen, from [ReviewRules.MIN_RATING] to
 *   [ReviewRules.MAX_RATING], or 0 while none is chosen.
 * @property comment the comment as typed, not trimmed nor cut: a comment over the limit stays, so
 *   the screen can show how much too long it is ([isCommentTooLong]).
 * @property isSending true while the review is being handed to the repository.
 * @property isSent true once the review is queued, also offline. It goes back to false if the
 *   server rejects it later.
 */
data class WriteReviewUiState(
    val booking: Booking? = null,
    val isLoading: Boolean = false,
    val loadError: AppError? = null,
    val sendError: AppError? = null,
    val reviewingLender: Boolean? = null,
    val isNotReviewable: Boolean = false,
    val alreadyReviewed: Boolean = false,
    val subjectName: String? = null,
    val subjectPhoto: ByteArray? = null,
    val listingTitle: String? = null,
    val rating: Int = 0,
    val comment: String = "",
    val isSending: Boolean = false,
    val isSent: Boolean = false,
) {
  /** The length of [comment] that counts against [ReviewRules.MAX_COMMENT_LENGTH]. */
  val commentLength: Int
    get() = ReviewRules.countedLength(comment)

  /** Whether [comment] is over [ReviewRules.MAX_COMMENT_LENGTH]; sending is then disabled. */
  val isCommentTooLong: Boolean
    get() = !ReviewRules.isValidComment(comment)

  /**
   * Whether Send is enabled: [booking] is loaded and may be reviewed, it is not [alreadyReviewed],
   * a valid [rating] is chosen, [comment] fits, and the review is not being or already sent.
   */
  val canSend: Boolean
    get() =
        booking != null &&
            !isNotReviewable &&
            !alreadyReviewed &&
            ReviewRules.isValidRating(rating) &&
            !isCommentTooLong &&
            !isSending &&
            !isSent
}

/**
 * Loads the booking [bookingId] for its signed-in party to review the other one, and sends their
 * review. Works the same for the renter and the lender: it always reviews the other party of the
 * booking.
 */
class WriteReviewViewModel(
    private val bookingId: String,
    private val reviewRepository: ReviewRepository,
    private val bookingRepository: BookingRepository,
    private val authRepository: AuthRepository,
    private val profileRepository: ProfileRepository,
    private val listingRepository: ListingRepository,
    // The UTC day, the one the security rules use (ReviewRules.canReview). Read at each load: a
    // screen opened before UTC midnight of the renter's day + 7 stays not reviewable until
    // reopened.
    private val today: () -> LocalDate = { LocalDate.now(ZoneOffset.UTC) },
) : ViewModel() {

  private val _uiState = MutableStateFlow(WriteReviewUiState())
  val uiState: StateFlow<WriteReviewUiState> = _uiState.asStateFlow()

  /**
   * The signed-in user once read, kept for the rest of the screen's life: every
   * [AuthRepository.getCurrentUser] also writes their profile document. Not [ViewerCache], which
   * returns null both when nobody is signed in and when the user can't be read offline; this screen
   * shows a different error for each.
   */
  private var viewer: User? = null

  /** Whether the reviewed party's name and photo were read, so a Retry does not read them again. */
  private var subjectLoaded = false

  /** Whether the listing's title was read, so a Retry does not read it again. */
  private var listingLoaded = false

  /** The reads of the header still running, so a Retry meanwhile does not start them twice. */
  private var subjectJob: Job? = null
  private var listingJob: Job? = null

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
    _uiState.update { it.copy(isLoading = true, loadError = null) }
    viewModelScope.launch {
      try {
        val viewer = viewer ?: authRepository.getCurrentUser().also { viewer = it }
        // There is no lookup by id: the booking is one of the user's, as renter or as lender.
        val booking =
            bookingRepository.getBookingsForRenter().find { it.id == bookingId }
                ?: bookingRepository.getBookingsForLender().find { it.id == bookingId }
        if (booking == null) {
          _uiState.update { it.copy(loadError = AppError.NOT_FOUND) }
          return@launch
        }
        val reviewable = ReviewRules.canReview(booking, viewer.uid, today())
        val subjectUid = ReviewRules.subjectOf(booking, viewer.uid)
        _uiState.update {
          it.copy(
              booking = booking,
              reviewingLender = subjectUid?.let { uid -> uid == booking.lenderUid },
              isNotReviewable = !reviewable,
          )
        }
        if (reviewable && subjectUid != null) loadHeader(booking, subjectUid)
      } catch (exception: Exception) {
        // Cancellation means the screen was closed: it is not an error to show.
        if (exception is CancellationException) throw exception
        // Only a missing session is "signed out"; offline, reading the user fails like the rest.
        val error =
            if (exception is NoSessionException) AppError.UNAUTHENTICATED
            else exception.toAppError()
        _uiState.update { it.copy(loadError = error) }
      } finally {
        // Also on cancellation, otherwise the guard above would block every later load.
        _uiState.update { it.copy(isLoading = false) }
      }
    }
  }

  /**
   * Chooses [rating] stars. Ignored outside [ReviewRules.MIN_RATING]..[ReviewRules.MAX_RATING], and
   * once the review is being or has been sent.
   */
  fun setRating(rating: Int) {
    if (!ReviewRules.isValidRating(rating)) return
    _uiState.update { if (it.isSending || it.isSent) it else it.copy(rating = rating) }
  }

  /**
   * Replaces the comment by [text], kept as typed. Ignored once the review is being or has been
   * sent.
   */
  fun setComment(text: String) {
    _uiState.update { if (it.isSending || it.isSent) it else it.copy(comment = text) }
  }

  /**
   * Sends the review: [WriteReviewUiState.rating] and [WriteReviewUiState.comment] as typed.
   * Ignored unless [WriteReviewUiState.canSend], so a double tap sends once. The repository returns
   * as soon as the review is queued, so a review sent offline counts as sent. If the server rejects
   * it later, the review is no longer sent and [WriteReviewUiState.sendError] says why.
   */
  fun send() {
    val state = _uiState.value
    val booking = state.booking
    if (!state.canSend || booking == null) return
    _uiState.update { it.copy(isSending = true, sendError = null) }
    // Set by a rejection that arrives before submitReview returns, so it is not shown as sent.
    val rejected = AtomicBoolean(false)
    viewModelScope.launch {
      try {
        reviewRepository.submitReview(
            booking,
            state.rating,
            state.comment,
            onWriteFailure = { exception ->
              // May run on another thread, and after the screen is closed: only the thread-safe
              // state update, which does nothing harmful once nobody observes it.
              rejected.set(true)
              _uiState.update { it.copy(isSent = false, sendError = exception.toAppError()) }
            },
        )
        // Checked inside update: a rejection landing meanwhile makes it retry and see the flag.
        _uiState.update { if (rejected.get()) it else it.copy(isSent = true) }
      } catch (exception: Exception) {
        // Cancellation means the screen was closed: it is not an error to show.
        if (exception is CancellationException) throw exception
        _uiState.update { it.copy(sendError = exception.toAppError()) }
      } finally {
        _uiState.update { it.copy(isSending = false) }
      }
    }
  }

  /** Dismisses [WriteReviewUiState.sendError] once the screen has shown it. */
  fun clearSendError() {
    _uiState.update { it.copy(sendError = null) }
  }

  /**
   * Loads who and what is reviewed: [subjectUid]'s username and photo, and the listing's title.
   * Each piece that fails stays null without an error, as the header is not needed to send, and is
   * read again by the next successful [load]. A piece already read or still being read is skipped.
   */
  private fun loadHeader(booking: Booking, subjectUid: String) {
    if (!subjectLoaded && subjectJob?.isActive != true) {
      subjectJob = viewModelScope.launch { subjectLoaded = loadSubject(subjectUid) }
    }
    if (!listingLoaded && listingJob?.isActive != true) {
      listingJob = viewModelScope.launch { listingLoaded = loadListingTitle(booking.listingId) }
    }
  }

  /** Shows [subjectUid]'s username and photo; false when one of them could not be read. */
  private suspend fun loadSubject(subjectUid: String): Boolean {
    val subject =
        try {
          profileRepository.observeProfile(subjectUid).first()
        } catch (exception: Exception) {
          if (exception is CancellationException) throw exception
          return false
        }
    _uiState.update { it.copy(subjectName = subject?.username) }
    val photoPath = subject?.photoPath ?: return true
    val photo = orNull { profileRepository.loadProfilePhoto(photoPath) } ?: return false
    _uiState.update { it.copy(subjectPhoto = photo) }
    return true
  }

  /** Shows the title of the listing [listingId]; false when it could not be read. */
  private suspend fun loadListingTitle(listingId: String): Boolean {
    val listing = orNull { listingRepository.getListing(listingId).getOrThrow() } ?: return false
    _uiState.update { it.copy(listingTitle = listing.title) }
    return true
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
          // toAppError() still logs unrecognised failures.
          .catch { exception -> exception.toAppError() }
          .collect { ids -> _uiState.update { it.copy(alreadyReviewed = bookingId in ids) } }
    }
  }
}
