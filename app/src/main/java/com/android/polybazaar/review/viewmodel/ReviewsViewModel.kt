// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.review.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.android.polybazaar.auth.model.User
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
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
    val authorName: String?,
    val authorPhotoPath: String?,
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

  /**
   * The user loaded, the role [load] last opened on, and the scope running everything started for
   * them, cancelled when another user is loaded. Null before [load].
   */
  private class Session(val uid: String, var initialRole: ReviewRole, val scope: CoroutineScope)

  private var session: Session? = null

  /**
   * Each profile read for the current user, the reviewed user's and the authors', started once and
   * shared by both lists. A read that failed or found no profile is removed, so the next emission
   * or [retry] reads it again: offline, a profile missing from the cache reads as no profile.
   */
  private val profileLookups = mutableMapOf<String, Deferred<Result<User?>>>()

  /** The photo paths downloading or failed for the current user, so none is downloaded twice. */
  private val downloadingOrFailed = mutableSetOf<String>()

  /** The photo paths whose download failed, downloaded again by [retry]. */
  private val failedPhotos = mutableSetOf<String>()

  /** The stream of each role's list, cancelled before [retry] starts it again. */
  private val roleJobs = mutableMapOf<ReviewRole, Job>()
  private var summaryJob: Job? = null
  private var subjectJob: Job? = null

  /** Whether the summary failed, so [retry] reads it again. */
  private var summaryFailed = false

  /**
   * Whether reading the reviewed user's name failed or found no profile, so [retry] reads it again.
   */
  private var subjectNameFailed = false

  /**
   * Loads the reviews about [uid], starting on [initialRole], and keeps them updated while the
   * screen is open. Whatever was shown for a previous user is dropped. Called again with the same
   * [uid] and [initialRole], it does nothing, so a recomposition or a configuration change doesn't
   * load again; with the same [uid] and another [initialRole], it only switches to that role.
   */
  fun load(uid: String, initialRole: ReviewRole) {
    session
        ?.takeIf { it.uid == uid }
        ?.let { current ->
          if (initialRole != current.initialRole) {
            current.initialRole = initialRole
            selectRole(initialRole)
          }
          return
        }
    // A late profile or photo for the previous user is dropped with its scope.
    session?.scope?.cancel()
    profileLookups.clear()
    downloadingOrFailed.clear()
    failedPhotos.clear()
    summaryFailed = false
    subjectNameFailed = false
    _uiState.value = ReviewsUiState(selectedRole = initialRole)
    val scope =
        CoroutineScope(
            viewModelScope.coroutineContext + SupervisorJob(viewModelScope.coroutineContext.job)
        )
    session = Session(uid, initialRole, scope)
    ReviewRole.entries.forEach { role -> startReviews(scope, uid, role) }
    startSummary(scope, uid)
    startSubjectName(scope, uid)
  }

  /**
   * Loads again what failed for the current user: each role's list that failed, the authors whose
   * name is missing, the photos that failed to download, the summary and the reviewed user's name.
   * A loaded list keeps its rows while its authors are read again. The profiles already found and
   * the downloaded photos are kept. Does nothing before [load].
   */
  fun retry() {
    val (uid, scope) = session?.let { it.uid to it.scope } ?: return
    ReviewRole.entries.forEach { role ->
      when (val reviews = _uiState.value.roleReviews.getValue(role)) {
        is RoleReviews.Failed -> {
          setRole(role, RoleReviews.Loading)
          startReviews(scope, uid, role)
        }
        // Read again from the start, so a newer emission can't be overwritten by an older list.
        is RoleReviews.Loaded ->
            if (reviews.rows.any { it.authorName == null }) startReviews(scope, uid, role)
        RoleReviews.Loading -> Unit
      }
    }
    failedPhotos.toList().forEach { path ->
      failedPhotos -= path
      downloadingOrFailed -= path
      downloadPhoto(scope, path)
    }
    if (summaryFailed) startSummary(scope, uid)
    if (subjectNameFailed) startSubjectName(scope, uid)
  }

  // Each start cancels the stream it replaces, so a retry never leaves two collectors running.

  private fun startReviews(scope: CoroutineScope, uid: String, role: ReviewRole) {
    roleJobs[role]?.cancel()
    roleJobs[role] = scope.launch { collectReviews(scope, uid, role) }
  }

  private fun startSummary(scope: CoroutineScope, uid: String) {
    summaryJob?.cancel()
    summaryFailed = false
    summaryJob = scope.launch { collectSummary(uid) }
  }

  private fun startSubjectName(scope: CoroutineScope, uid: String) {
    subjectJob?.cancel()
    subjectNameFailed = false
    subjectJob = scope.launch { loadSubjectName(scope, uid) }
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

  /**
   * Shows each emission of [role]'s list once its authors are known, then downloads their missing
   * photos in the background. Authors not looked up yet are read first, in parallel; a failed read
   * leaves the name null and is tried again on the next emission.
   */
  private suspend fun collectReviews(scope: CoroutineScope, uid: String, role: ReviewRole) {
    try {
      reviewRepository.observeVisibleReviewsAbout(uid, role).collect { reviews ->
        val authorUids = reviews.map { it.authorUid }.distinct()
        val authors =
            authorUids
                .map { lookupProfile(scope, it) }
                .awaitAll()
                .let { results -> authorUids.zip(results).toMap() }
        val rows = reviews.map { review ->
          val author = authors.getValue(review.authorUid).getOrNull()
          ReviewRow(review, authorName = author?.username, authorPhotoPath = author?.photoPath)
        }
        setRole(role, RoleReviews.Loaded(rows))
        rows.mapNotNull { it.authorPhotoPath }.distinct().forEach { downloadPhoto(scope, it) }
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
      // Not shown to the user, but an unexpected failure is logged, to explain a missing average.
      exception.toAppError()
      summaryFailed = true
      _uiState.update { it.copy(summary = null) }
    }
  }

  /**
   * Reads the reviewed user's name once; a failure or a missing profile leaves it null, without an
   * error, and [retry] reads it again.
   */
  private suspend fun loadSubjectName(scope: CoroutineScope, uid: String) {
    val user = lookupProfile(scope, uid).await().getOrNull()
    if (user == null) subjectNameFailed = true
    else _uiState.update { it.copy(subjectName = user.username) }
  }

  /**
   * The read of [uid]'s profile, started in [scope] unless one is already running or done. The
   * profile is read once, not followed. A failure or a missing profile is removed from
   * [profileLookups] when it ends, so the next caller reads it again; it is never shown as an
   * error.
   */
  private fun lookupProfile(scope: CoroutineScope, uid: String): Deferred<Result<User?>> {
    profileLookups[uid]?.let {
      return it
    }
    // Lazy, so it is in the map before it runs: on Main.immediate a read that fails at once would
    // otherwise remove itself before being added, and never be read again.
    val lookup =
        scope.async(start = CoroutineStart.LAZY) {
          attempt { profileRepository.observeProfile(uid).first() }
              .onFailure {
                // Not shown to the user, but an unexpected failure is logged, to explain a missing
                // name.
                it.toAppError()
              }
              .also { if (it.getOrNull() == null) profileLookups -= uid }
        }
    profileLookups[uid] = lookup
    lookup.start()
    return lookup
  }

  /**
   * Downloads the photo at [path] into [ReviewsUiState.photos] unless it is downloaded, downloading
   * or failed already. A failure leaves the default avatar, without an error, and is tried again
   * only by [retry].
   */
  private fun downloadPhoto(scope: CoroutineScope, path: String) {
    if (path in _uiState.value.photos || !downloadingOrFailed.add(path)) return
    scope.launch {
      attempt { profileRepository.loadProfilePhoto(path) }
          .onSuccess { photo -> _uiState.update { it.copy(photos = it.photos + (path to photo)) } }
          .onFailure { failedPhotos += path }
    }
  }

  private fun setRole(role: ReviewRole, reviews: RoleReviews) {
    _uiState.update { it.copy(roleReviews = it.roleReviews + (role to reviews)) }
  }
}
