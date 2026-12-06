// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.review.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.model.attempt
import com.android.polybazaar.error.model.toAppError
import com.android.polybazaar.profile.model.ProfileRepository
import com.android.polybazaar.review.model.Review
import com.android.polybazaar.review.model.ReviewRepository
import com.android.polybazaar.review.model.ReviewRole
import com.android.polybazaar.review.model.ReviewRules
import com.android.polybazaar.review.model.RoleRating
import com.android.polybazaar.review.model.TrustSummary
import com.android.polybazaar.review.model.TrustSummaryRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * One row of the Reviews screen.
 *
 * @property review the review, as the repository emitted it.
 * @property authorName the author's username; null while unknown, when they have no profile or when
 *   it could not be read. The screen shows a fallback.
 * @property authorPhotoPath Storage path of the author's profile photo, null when they have none or
 *   it is unknown. The downloaded photo is in [ReviewsUiState.photos] under this path.
 */
data class ReviewRow(
    val review: Review,
    val authorName: String? = null,
    val authorPhotoPath: String? = null,
)

/** Where the list of reviews about the user in one role stands. */
sealed interface RoleReviews {
  /** The list hasn't answered yet; offline, a list never loaded stays here. */
  data object Loading : RoleReviews

  /** The list answered with [rows], newest first; empty when nobody has reviewed them yet. */
  data class Loaded(val rows: List<ReviewRow>) : RoleReviews

  /** The list could not be loaded, for the reason in [error]. */
  data class Failed(val error: AppError) : RoleReviews
}

/**
 * State of the Reviews screen: every visible review about one user, in the role picked by the
 * lender/renter switch, filtered by grade.
 */
data class ReviewsUiState(
    /** The reviewed user's username, null while unknown or when their profile could not be read. */
    val subjectName: String? = null,
    /** The role picked by the lender/renter switch. */
    val selectedRole: ReviewRole = ReviewRole.LENDER,
    /** The grade picked by the chips, from 1 to 5; null for All. */
    val selectedGrade: Int? = null,
    /** The list of reviews in each role, both loaded from the start so the switch is instant. */
    val roleReviews: Map<ReviewRole, RoleReviews> =
        ReviewRole.entries.associateWith { RoleReviews.Loading },
    /**
     * The user's averages, from the same summary as their profile; null while it hasn't arrived,
     * offline when it isn't cached, or after it failed to load.
     */
    val summary: TrustSummary? = null,
    /**
     * The authors' photos downloaded so far, keyed by Storage path. A photo still downloading or
     * that failed to download is missing, and the screen shows the default avatar.
     */
    val photos: Map<String, ByteArray> = emptyMap(),
) {
  private val selected: RoleReviews
    get() = roleReviews.getValue(selectedRole)

  /** The average shown in the header for [selectedRole]; null when [summary] is. */
  val rating: RoleRating?
    get() =
        when (selectedRole) {
          ReviewRole.LENDER -> summary?.asLender
          ReviewRole.RENTER -> summary?.asRenter
        }

  /** The rows to show: [selectedRole]'s reviews with [selectedGrade], newest first. */
  val reviews: List<ReviewRow>
    get() {
      val rows = (selected as? RoleReviews.Loaded)?.rows.orEmpty()
      return if (selectedGrade == null) rows else rows.filter { it.review.rating == selectedGrade }
    }

  /** Whether [selectedRole]'s list hasn't answered yet. */
  val isLoading: Boolean
    get() = selected == RoleReviews.Loading

  /** Why [selectedRole]'s list could not be loaded; null when it loaded or is loading. */
  val error: AppError?
    get() = (selected as? RoleReviews.Failed)?.error

  /**
   * Whether [selectedRole]'s list loaded with no review at all: the screen says "No ratings yet"
   * and hides the grade chips.
   */
  val isRoleEmpty: Boolean
    get() = (selected as? RoleReviews.Loaded)?.rows?.isEmpty() == true

  /** Whether [selectedRole] has reviews but none with [selectedGrade]. */
  val isNoMatch: Boolean
    get() = !isRoleEmpty && selected is RoleReviews.Loaded && reviews.isEmpty()
}

/**
 * Loads the visible reviews about a user in both roles, with the averages from their trust summary,
 * and keeps the lender/renter switch and the grade filter. The filter runs on the loaded lists, so
 * changing it needs no new query and works offline on the cached reviews.
 */
class ReviewsViewModel(
    private val reviewRepository: ReviewRepository,
    private val trustSummaryRepository: TrustSummaryRepository,
    private val profileRepository: ProfileRepository,
) : ViewModel() {

  private val _uiState = MutableStateFlow(ReviewsUiState())

  /** The screen's state. */
  val uiState: StateFlow<ReviewsUiState> = _uiState.asStateFlow()

  private var loadedUid: String? = null
  private var loadedRole: ReviewRole? = null
  private val jobs = mutableListOf<Job>()

  /**
   * Loads the reviews about [uid], starting on [initialRole], and keeps them updated while the
   * screen is open. Whatever was shown for a previous user is dropped. Called again with the same
   * [uid] and [initialRole], it does nothing, so a recomposition or a configuration change doesn't
   * load again.
   */
  fun load(uid: String, initialRole: ReviewRole) {
    if (uid == loadedUid && initialRole == loadedRole) return
    jobs.forEach { it.cancel() }
    jobs.clear()
    loadedUid = uid
    loadedRole = initialRole
    _uiState.value = ReviewsUiState(selectedRole = initialRole)
    ReviewRole.entries.forEach { role ->
      jobs += viewModelScope.launch { collectReviews(uid, role) }
    }
    jobs += viewModelScope.launch { collectSummary(uid) }
    jobs += viewModelScope.launch { loadSubjectName(uid) }
  }

  /** Switches the list to [role]; the grade filter stays. */
  fun selectRole(role: ReviewRole) {
    _uiState.update { it.copy(selectedRole = role) }
  }

  /**
   * Keeps only the reviews with [grade] stars, or every review when it is null. A grade outside
   * [ReviewRules.MIN_RATING]..[ReviewRules.MAX_RATING] is ignored.
   */
  fun selectGrade(grade: Int?) {
    if (grade != null && grade !in ReviewRules.MIN_RATING..ReviewRules.MAX_RATING) return
    _uiState.update { it.copy(selectedGrade = grade) }
  }

  private suspend fun collectReviews(uid: String, role: ReviewRole) {
    try {
      reviewRepository.observeVisibleReviewsAbout(uid, role).collect { reviews ->
        setRole(role, RoleReviews.Loaded(reviews.map { ReviewRow(it) }))
      }
    } catch (exception: Exception) {
      if (exception is CancellationException) throw exception
      setRole(role, RoleReviews.Failed(exception.toAppError()))
    }
  }

  /** Follows the summary for the header; a failure only hides the average, the list still shows. */
  private suspend fun collectSummary(uid: String) {
    try {
      trustSummaryRepository.observeTrustSummary(uid).collect { summary ->
        _uiState.update { it.copy(summary = summary) }
      }
    } catch (exception: Exception) {
      if (exception is CancellationException) throw exception
      exception.toAppError()
      _uiState.update { it.copy(summary = null) }
    }
  }

  /** Reads the reviewed user's name once; a failure leaves it null, without an error. */
  private suspend fun loadSubjectName(uid: String) {
    attempt { profileRepository.observeProfile(uid).first() }
        .onSuccess { user -> _uiState.update { it.copy(subjectName = user?.username) } }
        // Not shown to the user, but an unexpected failure is logged, to explain a missing name.
        .onFailure { it.toAppError() }
  }

  private fun setRole(role: ReviewRole, reviews: RoleReviews) {
    _uiState.update { it.copy(roleReviews = it.roleReviews + (role to reviews)) }
  }
}
