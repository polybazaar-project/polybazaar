// Co-authored-by: Claude Code (Claude Opus 5.5)
// Co-authored-by: Claude Code (Claude Sonnet 5.5)
package com.android.polybazaar.profile.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.android.polybazaar.auth.model.User
import com.android.polybazaar.connectivity.model.ConnectivityRepository
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.model.toAppError
import com.android.polybazaar.profile.model.PendingProfileEdit
import com.android.polybazaar.profile.model.PendingProfileEditStore
import com.android.polybazaar.profile.model.ProfileRepository
import com.android.polybazaar.profile.model.ProfileRules
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class EditProfileUiState(
    val profile: User? = null,
    val bio: String = "",
    val selectedPhotoUri: Uri? = null,
    val isPhotoRemoved: Boolean = false,
    val isLoading: Boolean = true,
    val isSaving: Boolean = false,
    val isSaved: Boolean = false,
    /** Whether the save that set [isSaved] uploaded a new photo. */
    val isNewPhotoSaved: Boolean = false,
    /** Whether the bio was saved but the photo removal failed; saving again retries it. */
    val isPartiallySaved: Boolean = false,
    val error: AppError? = null,
) {
  val photoPath: String?
    get() =
        when {
          isPartiallySaved -> profile?.photoPath
          isPhotoRemoved -> null
          selectedPhotoUri != null -> null
          else -> profile?.photoPath
        }
}

/**
 * @param connectivityRepository tells whether to save the profile now or keep the edit on the
 *   device.
 * @param pendingEdits keeps the edits saved offline; the screen starts from the user's kept edit.
 *   While one is kept, a save online is kept too, replacing it: [ProfileEditSyncViewModel] may be
 *   sending the kept edit, and saving directly could land before it.
 */
class EditProfileViewModel(
    private val profileRepository: ProfileRepository,
    private val uid: String,
    private val connectivityRepository: ConnectivityRepository,
    private val pendingEdits: PendingProfileEditStore,
) : ViewModel() {

  /** The user's edit saved offline when the screen opened, which the screen starts from. */
  private val queuedEdit = pendingEdits.edits.value.find { it.uid == uid }

  private val _uiState =
      MutableStateFlow(
          EditProfileUiState(
              bio = queuedEdit?.bio.orEmpty(),
              selectedPhotoUri = queuedEdit?.photo,
              isPhotoRemoved = queuedEdit?.removePhoto == true,
          )
      )
  val uiState: StateFlow<EditProfileUiState> = _uiState.asStateFlow()

  init {
    observeProfile()
    forgetSentPhoto()
  }

  fun updateBio(bio: String) {
    _uiState.update { it.withUpdatedBio(bio) }
  }

  fun selectProfilePhoto(photoUri: Uri) {
    _uiState.update { it.withSelectedPhoto(photoUri) }
  }

  fun removeProfilePhoto() {
    _uiState.update { it.withRemovedPhoto() }
  }

  fun saveProfile() {
    val state = _uiState.value
    if (!state.canEdit()) return
    if (state.profile == null) {
      _uiState.update { it.copy(error = AppError.NOT_FOUND) }
      return
    }

    _uiState.update { it.copy(isSaving = true, isSaved = false, error = null) }

    // While an edit is kept, the sync may be sending it, and a different save written directly
    // could land before it, so that save is kept too. The same edit saved again, after it failed
    // to send, is written directly: in any order the profile ends the same.
    val kept = pendingEdits.edits.value.find { it.uid == uid }
    val sameAsKept =
        kept == PendingProfileEdit(uid, state.bio, state.selectedPhotoUri, state.isPhotoRemoved)
    if (!connectivityRepository.isOnline.value || (kept != null && !sameAsKept)) {
      keepOffline(state)
      return
    }

    viewModelScope.launch {
      var profileUpdateSucceeded = false
      try {
        val photoPath =
            state.selectedPhotoUri?.let { profileRepository.uploadProfilePhoto(uid, it) }
        profileRepository.updateProfile(uid, photoPath = photoPath, bio = state.bio)
        profileUpdateSucceeded = true
        if (state.isPhotoRemoved) {
          profileRepository.removeProfilePhoto(uid)
        }
        kept?.let { pendingEdits.remove(it) }

        _uiState.update { it.withSavedProfile(state, photoPath) }
      } catch (exception: Exception) {
        if (exception is CancellationException) throw exception
        _uiState.update { it.withSaveFailure(state, exception, profileUpdateSucceeded) }
      }
    }
  }

  /** Keeps the edit on the device, for [ProfileEditSyncViewModel] to send once online. */
  private fun keepOffline(state: EditProfileUiState) {
    // Nothing to send: keeping it would only show the profile waiting to sync. An edit already
    // kept is still replaced, so it is not sent later.
    val isUnchanged =
        state.bio == state.profile?.bio && state.selectedPhotoUri == null && !state.isPhotoRemoved
    if (isUnchanged && pendingEdits.edits.value.none { it.uid == uid }) {
      _uiState.update { it.withSavedProfile(state, photoPath = null) }
      return
    }
    viewModelScope.launch {
      try {
        pendingEdits.enqueue(
            PendingProfileEdit(uid, state.bio, state.selectedPhotoUri, state.isPhotoRemoved)
        )
        _uiState.update { it.withSavedProfile(state, photoPath = null) }
      } catch (exception: Exception) {
        if (exception is CancellationException) throw exception
        _uiState.update { it.copy(isSaving = false, error = exception.toAppError()) }
      }
    }
  }

  /**
   * Once the edit the screen started from is sent, its photo copy is deleted: the photo is saved,
   * so it is no longer a change to save.
   */
  private fun forgetSentPhoto() {
    val photo = queuedEdit?.photo ?: return
    viewModelScope.launch {
      pendingEdits.edits.first { queuedEdit !in it }
      _uiState.update { if (it.selectedPhotoUri == photo) it.copy(selectedPhotoUri = null) else it }
    }
  }

  private fun observeProfile() {
    viewModelScope.launch {
      try {
        profileRepository.observeProfile(uid).collect { profile ->
          _uiState.update { it.withObservedProfile(profile) }
        }
      } catch (exception: Exception) {
        if (exception is CancellationException) throw exception
        _uiState.update { it.withObservationFailure(exception) }
      }
    }
  }

  private fun EditProfileUiState.canEdit(): Boolean = !isLoading && !isSaving

  private fun EditProfileUiState.withUpdatedBio(bio: String): EditProfileUiState =
      if (!canEdit()) this
      else
          copy(
              bio = ProfileRules.limitBio(bio),
              isSaved = false,
              isPartiallySaved = false,
              error = null,
          )

  private fun EditProfileUiState.withSelectedPhoto(photoUri: Uri): EditProfileUiState =
      if (!canEdit()) this
      else
          copy(
              selectedPhotoUri = photoUri,
              isPhotoRemoved = false,
              isSaved = false,
              isPartiallySaved = false,
              error = null,
          )

  private fun EditProfileUiState.withRemovedPhoto(): EditProfileUiState =
      if (!canEdit()) this
      else
          copy(
              selectedPhotoUri = null,
              isPhotoRemoved = true,
              isSaved = false,
              isPartiallySaved = false,
              error = null,
          )

  private fun EditProfileUiState.withObservedProfile(profile: User?): EditProfileUiState =
      if (profile == null) {
        copy(
            profile = null,
            isLoading = false,
            error = AppError.NOT_FOUND,
        )
      } else {
        val hasDraftChanges =
            this.profile != null &&
                (this.bio != this.profile.bio ||
                    this.selectedPhotoUri != null ||
                    this.isPhotoRemoved)
        // The first profile keeps the bio of the edit kept offline, which the screen starts from.
        val keepsQueuedBio = this.profile == null && queuedEdit != null
        copy(
            profile = profile,
            bio = if (hasDraftChanges || keepsQueuedBio) this.bio else profile.bio,
            isLoading = false,
            error = null,
        )
      }

  private fun EditProfileUiState.withObservationFailure(exception: Exception): EditProfileUiState =
      copy(
          isLoading = false,
          error = exception.toAppError(),
      )

  private fun EditProfileUiState.withSavedProfile(
      state: EditProfileUiState,
      photoPath: String?,
  ): EditProfileUiState =
      copy(
          profile =
              profile?.copy(
                  photoPath =
                      when {
                        state.isPhotoRemoved -> null
                        photoPath != null -> photoPath
                        else -> profile.photoPath
                      },
                  bio = state.bio,
              ),
          bio = state.bio,
          selectedPhotoUri = null,
          isPhotoRemoved = false,
          isSaving = false,
          isSaved = true,
          isNewPhotoSaved = photoPath != null,
          isPartiallySaved = false,
      )

  private fun EditProfileUiState.withSaveFailure(
      state: EditProfileUiState,
      exception: Exception,
      profileUpdateSucceeded: Boolean,
  ): EditProfileUiState =
      if (profileUpdateSucceeded && state.isPhotoRemoved) {
        copy(
            profile = profile?.copy(bio = state.bio),
            bio = state.bio,
            isSaving = false,
            isSaved = false,
            isPartiallySaved = true,
            error = null,
        )
      } else {
        copy(
            isSaving = false,
            error = exception.toAppError(),
        )
      }
}
