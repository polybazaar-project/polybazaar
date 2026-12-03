// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.profile.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.android.polybazaar.auth.model.User
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.model.toAppError
import com.android.polybazaar.profile.model.ProfilePhotoCache
import com.android.polybazaar.profile.model.ProfileRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ProfileUiState(
    val profile: User? = null,
    /** The saved profile photo's encoded bytes, or null if there is none or it has not loaded. */
    val photo: ByteArray? = null,
    val isLoading: Boolean = false,
    val error: AppError? = null,
)

/** @param photoCache keeps the last downloaded photo, shown at once and offline. */
class ProfileViewModel(
    private val profileRepository: ProfileRepository,
    private val photoCache: ProfilePhotoCache,
) : ViewModel() {

  private val _uiState = MutableStateFlow(ProfileUiState())
  val uiState: StateFlow<ProfileUiState> = _uiState.asStateFlow()

  private var profileObservation: Job? = null
  private var observedUid: String? = null
  private val photoReloads = MutableStateFlow(0)
  /** Whether this observation's latest download succeeded; until then the photo may be outdated. */
  private var isPhotoDownloaded = false

  fun observeProfile(uid: String) {
    // The screen calls this every time it comes back from another screen, but the observation keeps
    // running behind that screen. Only a photo that could not be downloaded needs another try, even
    // when the kept copy is shown, since it may be outdated.
    if (uid == observedUid && profileObservation?.isActive == true) {
      if (!isPhotoDownloaded) reloadPhoto()
      return
    }
    profileObservation?.cancel()
    val shouldClearProfile = observedUid != null && observedUid != uid
    observedUid = uid
    isPhotoDownloaded = false
    profileObservation = viewModelScope.launch {
      showLoading(clearProfile = shouldClearProfile)
      showCachedPhoto(uid)
      collectProfile(uid)
    }
  }

  /**
   * Downloads the photo again. A new photo overwrites the same Storage path, so the profile
   * document does not change and the observation cannot notice it by itself.
   */
  fun reloadPhoto() {
    photoReloads.update { it + 1 }
  }

  private fun showLoading(clearProfile: Boolean) {
    _uiState.update {
      it.copy(
          profile = if (clearProfile) null else it.profile,
          photo = if (clearProfile) null else it.photo,
          isLoading = true,
          error = null,
      )
    }
  }

  /** Shows the photo kept on the device while the profile and its photo load, if none is shown. */
  private suspend fun showCachedPhoto(uid: String) {
    if (_uiState.value.photo != null) return
    val cached = photoCache.read(uid) ?: return
    _uiState.update { it.copy(photo = cached) }
  }

  /** Follows the profile of [uid], and downloads its photo whenever the path or a reload asks. */
  private suspend fun collectProfile(uid: String) {
    try {
      profileRepository
          .observeProfile(uid)
          .onEach { profile ->
            showProfile(profile)
            // Only a profile known to have no photo: a missing one may just not be cached yet.
            if (profile != null && profile.photoPath == null) photoCache.clear(uid)
          }
          .map { it?.photoPath }
          .distinctUntilChanged()
          .combine(photoReloads) { photoPath, _ -> photoPath }
          .collectLatest { photoPath -> photoPath?.let { loadPhoto(uid, it) } }
    } catch (exception: Exception) {
      if (exception is CancellationException) throw exception
      _uiState.update { it.copy(isLoading = false, error = exception.toAppError()) }
    }
  }

  private fun showProfile(profile: User?) {
    _uiState.update {
      it.copy(
          profile = profile,
          photo = if (profile?.photoPath == null) null else it.photo,
          isLoading = false,
      )
    }
  }

  /**
   * Keeps the downloaded photo on the device. On failure (when offline, for example) the avatar
   * keeps what it was showing, which may be the kept photo.
   */
  private suspend fun loadPhoto(uid: String, photoPath: String) {
    isPhotoDownloaded = false
    try {
      val photo = profileRepository.loadProfilePhoto(photoPath)
      _uiState.update { it.copy(photo = photo) }
      isPhotoDownloaded = true
      photoCache.write(uid, photo)
    } catch (exception: Exception) {
      if (exception is CancellationException) throw exception
      Log.w(TAG, "Could not load the profile photo", exception)
    }
  }

  private companion object {
    const val TAG = "ProfileViewModel"
  }
}
