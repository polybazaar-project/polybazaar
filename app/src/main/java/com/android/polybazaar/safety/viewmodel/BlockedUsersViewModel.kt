// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.safety.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.android.polybazaar.auth.model.User
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.model.attempt
import com.android.polybazaar.error.model.toAppError
import com.android.polybazaar.profile.model.ProfileRepository
import com.android.polybazaar.safety.model.SafetyRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * One user the signed-in user blocked.
 *
 * @property profile their public profile, or null until it loads, or if it can't be read.
 * @property profileMissing true once their profile was found missing or unreadable (such as a
 *   deleted account, or one not cached yet while offline), rather than still loading. It changes
 *   back if the profile shows up later. They can be unblocked either way.
 */
data class BlockedUser(
    val uid: String,
    val profile: User? = null,
    val profileMissing: Boolean = false,
)

/**
 * State of the Blocked users screen.
 *
 * @property isLoading true until the blocks first load, or fail to.
 * @property users the blocked users, by username, those whose profile isn't known yet last.
 * @property photos the profile photos downloaded so far, keyed by Storage path.
 * @property unblocking the users whose unblock is being saved, so their button can't be tapped
 *   twice.
 * @property loadError why the blocks couldn't be loaded, shown instead of the list.
 * @property error why the last unblock failed, to show once.
 */
data class BlockedUsersUiState(
    val isLoading: Boolean = true,
    val users: List<BlockedUser> = emptyList(),
    val photos: Map<String, ByteArray> = emptyMap(),
    val unblocking: Set<String> = emptySet(),
    val loadError: AppError? = null,
    val error: AppError? = null,
)

/**
 * The users the signed-in user blocked, with their profile and photo, for the Blocked users screen
 * opened from Settings, where each can be unblocked.
 *
 * The list follows [SafetyRepository.observeBlocked], so a block or unblock made elsewhere, or
 * offline, shows at once. Each profile is followed while its user is blocked, so one missing from
 * the cache offline shows once the device is back online. Each photo is loaded once, in the
 * background: a row shows before its name does.
 */
class BlockedUsersViewModel(
    private val safetyRepository: SafetyRepository,
    private val profileRepository: ProfileRepository,
) : ViewModel() {

  private val _uiState = MutableStateFlow(BlockedUsersUiState())
  val uiState: StateFlow<BlockedUsersUiState> = _uiState.asStateFlow()

  // The profile followed for each blocked user, stopped once they are unblocked.
  private val profileJobs = mutableMapOf<String, Job>()
  // Started or failed photo loads, so each photo is asked for once.
  private val requestedPhotos = mutableSetOf<String>()
  private var blockedJob: Job? = null

  init {
    observeBlocked()
  }

  /** Loads the blocks again after they failed to load. */
  fun retry() {
    if (_uiState.value.loadError == null) return
    _uiState.update { it.copy(isLoading = true, loadError = null) }
    observeBlocked()
  }

  private fun observeBlocked() {
    blockedJob?.cancel()
    blockedJob = viewModelScope.launch {
      try {
        safetyRepository.observeBlocked().collect(::showBlocked)
      } catch (exception: Exception) {
        if (exception is CancellationException) throw exception
        _uiState.update { it.copy(isLoading = false, loadError = exception.toAppError()) }
      }
    }
  }

  /** Unblocks [uid]. Their row goes once the unblock is saved on the device. */
  fun unblock(uid: String) {
    if (uid in _uiState.value.unblocking) return
    _uiState.update { it.copy(unblocking = it.unblocking + uid) }
    viewModelScope.launch {
      attempt { safetyRepository.unblock(uid, onWriteFailure = ::onWriteFailure) }
          .onFailure { failure ->
            _uiState.update {
              it.copy(unblocking = it.unblocking - uid, error = failure.toAppError())
            }
          }
    }
  }

  fun dismissError() {
    _uiState.update { it.copy(error = null) }
  }

  private fun showBlocked(blocked: Set<String>) {
    _uiState.update { state ->
      val known = state.users.associateBy { it.uid }
      state.copy(
          isLoading = false,
          users = sorted(blocked.map { uid -> known[uid] ?: BlockedUser(uid) }),
          unblocking = state.unblocking intersect blocked,
      )
    }
    // Someone unblocked and blocked again has their profile followed again.
    val unblocked = profileJobs.keys - blocked
    unblocked.forEach { uid -> profileJobs.remove(uid)?.cancel() }
    blocked.filterNot(profileJobs::containsKey).forEach { uid ->
      profileJobs[uid] = followProfile(uid)
    }
  }

  private fun followProfile(uid: String): Job = viewModelScope.launch {
    // A profile that can't be read leaves the row without a name, still unblockable.
    attempt { profileRepository.observeProfile(uid).collect { showProfile(uid, it) } }
        .onFailure { showProfile(uid, null) }
  }

  private fun showProfile(uid: String, profile: User?) {
    _uiState.update { state ->
      state.copy(
          users =
              sorted(
                  state.users.map {
                    if (it.uid == uid) it.copy(profile = profile, profileMissing = profile == null)
                    else it
                  }
              )
      )
    }
    profile?.photoPath?.let(::loadPhoto)
  }

  private fun loadPhoto(path: String) {
    if (!requestedPhotos.add(path)) return
    viewModelScope.launch {
      // A photo that can't be loaded leaves the default one.
      attempt { profileRepository.loadProfilePhoto(path) }
          .onSuccess { photo -> _uiState.update { it.copy(photos = it.photos + (path to photo)) } }
    }
  }

  // A Firestore background thread may call this: update is thread-safe.
  private fun onWriteFailure(exception: Exception) {
    _uiState.update { it.copy(error = exception.toAppError()) }
  }

  private companion object {
    /** By username, ignoring case; users whose profile isn't known yet last, by uid. */
    fun sorted(users: List<BlockedUser>): List<BlockedUser> =
        users.sortedWith(
            compareBy<BlockedUser>({ it.profile == null }, { it.profile?.username?.lowercase() })
                .thenBy { it.uid }
        )
  }
}
