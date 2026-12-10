// Co-authored-by: Claude Code (Claude Opus 5.5)
// Co-authored-by: Claude Code (Claude Sonnet 5.5)
// Co-authored-by: Copilot Claude Sonnet 5.5
package com.android.polybazaar.profile.model

import android.net.Uri
import com.android.polybazaar.auth.model.User
import com.android.polybazaar.photo.PhotoCompressor
import com.android.polybazaar.photo.PhotoStorage
import com.google.android.gms.tasks.Task
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.storage.FirebaseStorage
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

class FirebaseProfileRepository(
    private val photoCompressor: PhotoCompressor,
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val storage: FirebaseStorage = FirebaseStorage.getInstance(),
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
) : ProfileRepository {

  override fun observeProfile(uid: String): Flow<User?> = callbackFlow {
    val listener =
        profileDocument(uid).addSnapshotListener { snapshot, error ->
          when {
            error != null -> close(error)
            snapshot == null -> close(IllegalStateException("Profile snapshot was null"))
            !snapshot.exists() -> trySend(null)
            else -> {
              try {
                val result = trySend(snapshot.toUser(uid))
                result.exceptionOrNull()?.let { close(it) }
              } catch (e: Exception) {
                close(e)
              }
            }
          }
        }

    awaitClose { listener.remove() }
  }

  override suspend fun uploadProfilePhoto(uid: String, photoUri: Uri): String {
    awaitPendingDelete(uid)
    val photoReference = profilePhoto(uid)
    // Uploading the compressed JPEG rather than the original, which can weigh megabytes.
    val upload =
        photoReference.putBytes(photoCompressor.compress(photoUri), PhotoStorage.JPEG_METADATA)
    try {
      upload.await()
    } catch (exception: CancellationException) {
      // Waiting stops, but the upload would go on: an older photo could then land on the same
      // path after a newer one.
      upload.cancel()
      throw exception
    }
    // The path, not a download URL: a download URL works for anyone who has it, signed in or not.
    return profilePhotoPath(uid)
  }

  override suspend fun loadProfilePhoto(photoPath: String): ByteArray =
      storage.reference.child(photoPath).getBytes(PhotoStorage.MAX_PHOTO_BYTES).await()

  override suspend fun removeProfilePhoto(uid: String) {
    val profile = profileDocument(uid).get().await()
    if (profile.getString("photoPath") == null) return

    // A delete can't be cancelled: one given up on, as after a timeout, still runs. It is kept
    // until it ends, so the next upload waits for it rather than being deleted by it.
    val delete = profilePhoto(uid).delete()
    pendingDeletes[uid] = delete
    delete.addOnCompleteListener(Runnable::run) { pendingDeletes.remove(uid, delete) }
    delete.await()
    profileDocument(uid).update("photoPath", FieldValue.delete()).await()
  }

  /** Waits until a delete of [uid]'s photo still running has ended, whether or not it worked. */
  private suspend fun awaitPendingDelete(uid: String) {
    val delete = pendingDeletes[uid] ?: return
    try {
      delete.await()
    } catch (exception: Exception) {
      // Only the caller's own cancellation stops the upload; a failed delete doesn't.
      currentCoroutineContext().ensureActive()
    }
  }

  override suspend fun updateProfile(
      uid: String,
      photoPath: String?,
      bio: String,
  ) {
    require(bio.length <= ProfileRules.MAX_BIO_LENGTH) { ProfileRules.BIO_TOO_LONG_MESSAGE }
    val updates = mutableMapOf<String, Any?>()
    if (photoPath != null) updates["photoPath"] = photoPath
    // Stored as typed: spacing and line breaks are part of how the user wrote the bio.
    updates["bio"] = bio

    val data = updates.filterValues { it != null }.mapValues { (_, value) -> value as Any }

    profileDocument(uid)
        .set(
            data,
            SetOptions.merge(),
        )
        .await()
  }

  private fun profileDocument(uid: String) = firestore.collection("users").document(uid)

  private fun profilePhotoPath(uid: String) = "users/$uid/profile.jpg"

  private fun profilePhoto(uid: String) = storage.reference.child(profilePhotoPath(uid))

  private companion object {
    // For the whole process: the activity builds a new repository when rotated, while a sync
    // started by the old one may still be deleting. Only when a delete ends matters, not its
    // result.
    val pendingDeletes = ConcurrentHashMap<String, Task<*>>()
  }

  private fun com.google.firebase.firestore.DocumentSnapshot.toUser(uid: String): User {
    // The public profile does not store the email (see firestore.rules), so only the signed-in
    // user's own profile has one; other users' profiles get an empty email.
    val email = getString("email") ?: auth.currentUser?.takeIf { it.uid == uid }?.email ?: ""
    val username =
        getString("username")
            ?: throw IllegalStateException("Username is missing from profile $uid")

    return User(
        uid = uid,
        email = email,
        username = username,
        photoPath = getString("photoPath"),
        bio = getString("bio") ?: "",
        walletAddress = getString("walletAddress"),
    )
  }
}
