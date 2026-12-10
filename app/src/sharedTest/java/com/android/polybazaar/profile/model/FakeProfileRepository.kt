// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.profile.model

import android.net.Uri
import com.android.polybazaar.auth.model.User
import java.net.UnknownHostException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow

/** A call to [ProfileRepository.updateProfile], as [FakeProfileRepository] records it. */
data class ProfileUpdate(val uid: String, val photoPath: String?, val bio: String)

/**
 * A [ProfileRepository] for tests.
 *
 * [observeProfile] emits the user with that uid from [users], or [defaultUser] when [users] has
 * none, so null by default like the real repository for a missing profile. It emits again when a
 * test or a write changes either, like a new snapshot, even if that uid's user stays the same. Set
 * [observations] to emit a flow of the test's own instead. Every collection fails with
 * [observationFailure] when it is set, and the collections of a uid in [failingUids] fail with
 * [failure], a network error unless the test sets another. [lookups] counts how many times each
 * uid's profile was collected. Set [gate] to keep every collection waiting until the test completes
 * it, to look at one in progress.
 *
 * [loadProfilePhoto] answers from [photos], or for a path [photos] does not have with [photo] when
 * it is set, and with new empty bytes otherwise, so each download is a different array. With
 * [strictPhotos], that last case fails instead, so a download of a path the test never set leaves
 * the view model without a photo rather than with an empty one. It records each path in
 * [loadedPhotoPaths], waits for [photoGate] when it is set and for the gate in [photoGates] for
 * that path if any, then fails with [photoFailure] when that is set, and with [failure] for a path
 * in [failingPhotoPaths].
 *
 * The writes are recorded in [uploads], [photoRemovals] and [profileUpdates], and their order in
 * [operations]. [uploadProfilePhoto] answers with [uploadedPhotoPath]. Each write fails with its
 * own failure when it is set, after it is recorded, and [updateProfile] first waits for
 * [updateGate] when it is set. A successful [removeProfilePhoto] clears the photo of the profile
 * [observeProfile] emits for that uid, and a successful [updateProfile] sets its bio; neither
 * changes what [observations] emits.
 */
class FakeProfileRepository(
    users: Map<String, User> = emptyMap(),
    defaultUser: User? = null,
    private val strictPhotos: Boolean = false,
) : ProfileRepository {
  // Flows, so that observeProfile sees every change a test or a write makes.
  private val usersFlow = MutableStateFlow(users)
  private val defaultUserFlow = MutableStateFlow(defaultUser)

  var users: Map<String, User>
    get() = usersFlow.value
    set(value) {
      usersFlow.value = value
    }

  var defaultUser: User?
    get() = defaultUserFlow.value
    set(value) {
      defaultUserFlow.value = value
    }

  var observations: ((uid: String) -> Flow<User?>)? = null
  var observationFailure: Exception? = null
  val failingUids = mutableSetOf<String>()
  var gate: CompletableDeferred<Unit>? = null
  var failure: Exception = UnknownHostException("offline")

  var photo: ByteArray? = null
  val photos = mutableMapOf<String, ByteArray>()
  var photoFailure: Exception? = null
  val failingPhotoPaths = mutableSetOf<String>()
  var photoGate: CompletableDeferred<Unit>? = null
  val photoGates = mutableMapOf<String, CompletableDeferred<Unit>>()

  var uploadedPhotoPath = "photo-path"
  var uploadFailure: Exception? = null
  var removeFailure: Exception? = null
  var updateFailure: Exception? = null
  var updateGate: CompletableDeferred<Unit>? = null

  /** The names of the writes, "upload", "remove" and "update", in order. */
  val operations = mutableListOf<String>()

  private val lookupCounts = mutableMapOf<String, Int>()
  private val photoPaths = mutableListOf<String>()
  private val uploadCalls = mutableListOf<Pair<String, Uri>>()
  private val removalUids = mutableListOf<String>()
  private val updates = mutableListOf<ProfileUpdate>()

  /** How many times each uid's profile was collected. */
  val lookups: Map<String, Int>
    get() = lookupCounts

  /** The paths passed to [loadProfilePhoto], in order. */
  val loadedPhotoPaths: List<String>
    get() = photoPaths

  /** How many times each photo path was downloaded. */
  val photoLoads: Map<String, Int>
    get() = photoPaths.groupingBy { it }.eachCount()

  /** The (uid, photo) pairs passed to [uploadProfilePhoto], in order. */
  val uploads: List<Pair<String, Uri>>
    get() = uploadCalls

  /** The uids passed to [removeProfilePhoto], in order. */
  val photoRemovals: List<String>
    get() = removalUids

  /** The calls to [updateProfile], in order. */
  val profileUpdates: List<ProfileUpdate>
    get() = updates

  override fun observeProfile(uid: String): Flow<User?> = flow {
    lookupCounts[uid] = (lookupCounts[uid] ?: 0) + 1
    gate?.await()
    observationFailure?.let { throw it }
    if (uid in failingUids) throw failure
    emitAll(
        observations?.invoke(uid)
            ?: combine(usersFlow, defaultUserFlow) { users, default -> users[uid] ?: default }
    )
  }

  override suspend fun uploadProfilePhoto(uid: String, photoUri: Uri): String {
    operations += "upload"
    uploadCalls += uid to photoUri
    uploadFailure?.let { throw it }
    return uploadedPhotoPath
  }

  override suspend fun loadProfilePhoto(photoPath: String): ByteArray {
    photoPaths += photoPath
    photoGate?.await()
    photoGates[photoPath]?.await()
    photoFailure?.let { throw it }
    if (photoPath in failingPhotoPaths) throw failure
    return photos[photoPath]
        ?: photo
        ?: if (strictPhotos) throw NoSuchElementException("No photo at $photoPath")
        else ByteArray(0)
  }

  override suspend fun removeProfilePhoto(uid: String) {
    operations += "remove"
    removalUids += uid
    removeFailure?.let { throw it }
    changeProfile(uid) { it.copy(photoPath = null) }
  }

  override suspend fun updateProfile(uid: String, photoPath: String?, bio: String) {
    operations += "update"
    updates += ProfileUpdate(uid, photoPath, bio)
    updateGate?.await()
    updateFailure?.let { throw it }
    changeProfile(uid) { it.copy(bio = bio) }
  }

  /** Changes the profile [observeProfile] emits for [uid]: its own, or [defaultUser]. */
  private fun changeProfile(uid: String, change: (User) -> User) {
    val stored = users[uid]
    if (stored != null) users = users + (uid to change(stored))
    else defaultUser = defaultUser?.let(change)
  }
}
