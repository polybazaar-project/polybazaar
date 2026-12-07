// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.profile.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.android.polybazaar.connectivity.model.ConnectivityRepository
import com.android.polybazaar.profile.model.PendingProfileEdit
import com.android.polybazaar.profile.model.PendingProfileEditStore
import com.android.polybazaar.profile.model.ProfileRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** The outcome of sending a profile edit saved offline, to tell the user. */
enum class ProfileSyncNotice {
  SAVED,
  FAILED,
}

/**
 * Saves the signed-in user's profile edit kept in [pendingEdits] when the app starts online, the
 * connection returns or a user signs in. Other users' edits stay on the device.
 *
 * The edit wins over changes made elsewhere meanwhile. A saved edit is removed; one that fails or
 * takes longer than [timeoutMillis] stays, and is tried again only once the connection returns or
 * the signed-in user changes, never in a loop. Saving an edit again does no harm, so one saved but
 * cut short before its removal is simply saved again.
 *
 * @param timeoutMillis how long saving one edit, photo upload included, may take: the device may
 *   report being online while Firebase never answers.
 */
class ProfileEditSyncViewModel(
    private val pendingEdits: PendingProfileEditStore,
    private val profileRepository: ProfileRepository,
    connectivityRepository: ConnectivityRepository,
    private val timeoutMillis: Long = SYNC_TIMEOUT_MILLIS,
) : ViewModel() {

  private val signedInUid = MutableStateFlow<String?>(null)

  private val _notice = MutableStateFlow<ProfileSyncNotice?>(null)
  /** The outcome of the last edit sent, until [clearNotice]. */
  val notice: StateFlow<ProfileSyncNotice?> = _notice.asStateFlow()

  init {
    viewModelScope.launch {
      combine(connectivityRepository.isOnline, signedInUid, ::Pair)
          .distinctUntilChanged()
          // Going offline or signing out cancels the session's send; the edit stays.
          .collectLatest { (isOnline, uid) ->
            if (!isOnline || uid == null) return@collectLatest
            // An edit is tried once per session: only a newer one, even with the same content as
            // an older one, is tried next.
            var lastTried: PendingProfileEdit? = null
            pendingEdits.edits.collect { edits ->
              val edit = edits.find { it.uid == uid }
              if (edit == null || edit == lastTried) return@collect
              lastTried = edit
              send(edit)
            }
          }
    }
  }

  /** Sets the signed-in user, or null when nobody is signed in. */
  fun setSignedInUser(uid: String?) {
    signedInUid.value = uid
  }

  fun clearNotice() {
    _notice.value = null
  }

  /**
   * Saves [edit] as the edit screen does online, then removes it unless a newer one replaced it.
   */
  private suspend fun send(edit: PendingProfileEdit) {
    try {
      // withTimeoutOrNull, not withTimeout: its TimeoutCancellationException would be rethrown
      // below as a cancellation, ending the session without telling the user.
      val done =
          withTimeoutOrNull(timeoutMillis) {
            val photoPath = edit.photo?.let { profileRepository.uploadProfilePhoto(edit.uid, it) }
            profileRepository.updateProfile(edit.uid, photoPath = photoPath, bio = edit.bio)
            if (edit.removePhoto) profileRepository.removeProfilePhoto(edit.uid)
          }
      if (done == null) {
        Log.w(LOG_TAG, "Saving a profile edit timed out")
        tellFailed(edit)
        return
      }
      pendingEdits.remove(edit)
      _notice.value = ProfileSyncNotice.SAVED
    } catch (exception: Exception) {
      // Only the sync's own cancellation ends the session. A Firebase task cancelled while the sync
      // runs is a failed send: rethrowing it would stop every later edit until the app restarts.
      if (exception is CancellationException) currentCoroutineContext().ensureActive()
      Log.w(LOG_TAG, "Could not save a profile edit", exception)
      tellFailed(edit)
    }
  }

  /**
   * Tells the user [edit] failed, unless a newer edit replaced it: that one is sent next and tells
   * how it went. Replacing it may even be why it failed, as its photo copy is then deleted.
   */
  private fun tellFailed(edit: PendingProfileEdit) {
    if (edit in pendingEdits.edits.value) _notice.value = ProfileSyncNotice.FAILED
  }

  private companion object {
    const val LOG_TAG = "ProfileEditSync"
    // Generous, as it includes uploading the photo.
    const val SYNC_TIMEOUT_MILLIS = 60_000L
  }
}
