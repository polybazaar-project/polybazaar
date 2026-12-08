// Co-authored-by: Claude Code (Claude Opus 5.5)
// Co-authored-by: Claude Code (Claude Sonnet 5.5)
// Co-authored-by: Copilot Claude Sonnet 5.5
package com.android.polybazaar.profile.model

import android.net.Uri
import com.android.polybazaar.auth.model.User
import com.google.android.gms.tasks.TaskCompletionSource
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.SetOptions
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageMetadata
import com.google.firebase.storage.StorageReference
import com.google.firebase.storage.UploadTask
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class FirebaseProfileRepositoryTest {

  private lateinit var firestore: FirebaseFirestore
  private lateinit var storage: FirebaseStorage
  private lateinit var auth: FirebaseAuth
  private lateinit var usersCollection: CollectionReference
  private lateinit var profileDocument: DocumentReference
  private lateinit var storageRoot: StorageReference
  private lateinit var photoReference: StorageReference
  private lateinit var repository: FirebaseProfileRepository

  private val compressedPhotos = mutableListOf<Uri>()
  private val compressedBytes = byteArrayOf(9, 8, 7)
  private val uid = "user-123"
  private val email = "user@example.com"
  private val username = "student"

  @Before
  fun setup() {
    firestore = mock()
    storage = mock()
    auth = mock()
    usersCollection = mock()
    profileDocument = mock()
    storageRoot = mock()
    photoReference = mock()

    whenever(firestore.collection("users")).thenReturn(usersCollection)
    whenever(usersCollection.document(uid)).thenReturn(profileDocument)
    whenever(storage.reference).thenReturn(storageRoot)
    whenever(storageRoot.child("users/$uid/profile.jpg")).thenReturn(photoReference)

    compressedPhotos.clear()
    repository =
        FirebaseProfileRepository(
            { photo ->
              compressedPhotos += photo
              compressedBytes
            },
            firestore,
            storage,
            auth,
        )
  }

  @Test
  fun observeProfile_existingDocument_emitsMappedUser() = runTest {
    // Confirms Firestore profile fields are mapped into the app's User model.
    val snapshot = mock<DocumentSnapshot>()
    val listenerCaptor =
        argumentCaptor<com.google.firebase.firestore.EventListener<DocumentSnapshot>>()
    whenever(profileDocument.addSnapshotListener(listenerCaptor.capture())).thenReturn(mock())
    whenever(snapshot.exists()).thenReturn(true)
    whenever(snapshot.getString("email")).thenReturn(email)
    whenever(snapshot.getString("username")).thenReturn(username)
    whenever(snapshot.getString("photoPath")).thenReturn("users/$uid/profile.jpg")
    whenever(snapshot.getString("bio")).thenReturn("Hello")
    whenever(snapshot.getString("walletAddress")).thenReturn(WALLET)

    val observed = async { repository.observeProfile(uid).first() }
    runCurrent()
    listenerCaptor.firstValue.onEvent(snapshot, null)

    assertEquals(
        User(
            uid = uid,
            email = email,
            username = username,
            photoPath = "users/$uid/profile.jpg",
            bio = "Hello",
            walletAddress = WALLET,
        ),
        observed.await(),
    )
  }

  @Test
  fun observeProfile_missingDocument_emitsNull() = runTest {
    // Confirms a user with no Firestore profile document is reported as absent.
    val snapshot = mock<DocumentSnapshot>()
    val listenerCaptor =
        argumentCaptor<com.google.firebase.firestore.EventListener<DocumentSnapshot>>()
    whenever(profileDocument.addSnapshotListener(listenerCaptor.capture())).thenReturn(mock())
    whenever(snapshot.exists()).thenReturn(false)

    val observed = async { repository.observeProfile(uid).first() }
    runCurrent()
    listenerCaptor.firstValue.onEvent(snapshot, null)

    assertNull(observed.await())
  }

  @Test
  fun observeProfile_usesAuthenticatedEmailAndDefaultsForOptionalFields() = runTest {
    // Confirms missing email and optional fields use the authenticated user's data and defaults.
    val snapshot = mock<DocumentSnapshot>()
    val firebaseUser = mock<FirebaseUser>()
    val listenerCaptor =
        argumentCaptor<com.google.firebase.firestore.EventListener<DocumentSnapshot>>()
    whenever(profileDocument.addSnapshotListener(listenerCaptor.capture())).thenReturn(mock())
    whenever(snapshot.exists()).thenReturn(true)
    whenever(snapshot.getString("email")).thenReturn(null)
    whenever(snapshot.getString("username")).thenReturn(username)
    whenever(snapshot.getString("photoPath")).thenReturn(null)
    whenever(snapshot.getString("bio")).thenReturn(null)
    whenever(auth.currentUser).thenReturn(firebaseUser)
    whenever(firebaseUser.uid).thenReturn(uid)
    whenever(firebaseUser.email).thenReturn(email)

    val observed = async { repository.observeProfile(uid).first() }
    runCurrent()
    listenerCaptor.firstValue.onEvent(snapshot, null)

    assertEquals(
        User(
            uid = uid,
            email = email,
            username = username,
            photoPath = null,
            bio = "",
        ),
        observed.await(),
    )
  }

  @Test
  fun uploadProfilePhoto_success_returnsStoragePath() = runTest {
    // Confirms a completed upload returns the photo's Storage path and never asks for a download
    // URL, which would let anyone holding it read the photo without signing in.
    val photoUri = mock<Uri>()
    stubSuccessfulUpload()

    val result = repository.uploadProfilePhoto(uid, photoUri)

    assertEquals("users/$uid/profile.jpg", result)
    verify(storageRoot).child("users/$uid/profile.jpg")
    verify(photoReference).putBytes(eq(compressedBytes), any())
    verify(photoReference, never()).downloadUrl
  }

  @Test
  fun loadProfilePhoto_downloadsThePhotoAtItsPath() = runTest {
    // Confirms photos are read through the Storage SDK, so the Storage rules apply.
    val bytes = byteArrayOf(1, 2, 3)
    whenever(photoReference.getBytes(any())).thenReturn(Tasks.forResult(bytes))

    val result = repository.loadProfilePhoto("users/$uid/profile.jpg")

    assertTrue(result === bytes)
    // Allows the largest photo the Storage rules accept.
    verify(photoReference).getBytes(10L * 1024 * 1024)
  }

  @Test
  fun uploadProfilePhoto_uploadsTheCompressedBytesNotTheOriginal() = runTest {
    // Confirms the compressed bytes are what gets uploaded, so a multi-megabyte photo is not.
    val photoUri = mock<Uri>()
    stubSuccessfulUpload()

    repository.uploadProfilePhoto(uid, photoUri)

    assertEquals(listOf(photoUri), compressedPhotos)
    verify(photoReference).putBytes(eq(compressedBytes), any())
    verify(photoReference, never()).putFile(any(), any())
  }

  @Test
  fun uploadProfilePhoto_sendsAJpegContentType() = runTest {
    // Confirms the upload is typed as a JPEG, which the Storage rules require to be an image.
    val photoUri = mock<Uri>()
    stubSuccessfulUpload()

    repository.uploadProfilePhoto(uid, photoUri)

    val metadataCaptor = argumentCaptor<StorageMetadata>()
    verify(photoReference).putBytes(any(), metadataCaptor.capture())
    assertEquals("image/jpeg", metadataCaptor.firstValue.contentType)
  }

  @Test
  fun uploadProfilePhoto_compressionFails_uploadsNothing() = runTest {
    // Confirms a photo that cannot be compressed is not uploaded as the original.
    val failure = IllegalStateException("Cannot decode")
    repository = FirebaseProfileRepository({ throw failure }, firestore, storage, auth)

    val result = runCatching { repository.uploadProfilePhoto(uid, mock()) }.exceptionOrNull()

    assertTrue(result === failure)
    verify(photoReference, never()).putBytes(any(), any())
    verify(photoReference, never()).putFile(any(), any())
  }

  @Test
  fun uploadProfilePhoto_storageFails_propagatesFailure() = runTest {
    // Confirms upload failures reach the caller and the user's Storage path is used.
    val photoUri = mock<Uri>()
    val failure = IllegalStateException("Storage unavailable")
    whenever(photoReference.putBytes(any(), any())).thenThrow(failure)

    val result = runCatching { repository.uploadProfilePhoto(uid, photoUri) }.exceptionOrNull()

    assertTrue(result === failure)
    verify(storageRoot).child("users/$uid/profile.jpg")
    verify(photoReference).putBytes(eq(compressedBytes), any())
  }

  @Test
  fun uploadProfilePhoto_noLongerAwaited_isCancelled() = runTest {
    // Confirms an upload given up on, as after a timeout, does not land later over a newer photo.
    val uploadTask = mock<UploadTask>()
    whenever(photoReference.putBytes(any(), any())).thenReturn(uploadTask)

    val result = withTimeoutOrNull(1_000) { repository.uploadProfilePhoto(uid, mock()) }

    assertNull(result)
    verify(uploadTask).cancel()
  }

  @Test
  fun uploadAfterADeleteNoLongerAwaited_waitsUntilTheDeleteEnds() = runTest {
    // A delete given up on, as after a timeout, keeps running: a newer photo must not be uploaded
    // before it ends, or the delete would remove it.
    val snapshot = mock<DocumentSnapshot>()
    whenever(snapshot.getString("photoPath")).thenReturn("users/$uid/profile.jpg")
    whenever(profileDocument.get()).thenReturn(Tasks.forResult(snapshot))
    val delete = TaskCompletionSource<Void>()
    whenever(photoReference.delete()).thenReturn(delete.task)
    whenever(photoReference.putBytes(any(), any())).thenReturn(mock<UploadTask>())

    assertNull(withTimeoutOrNull(1_000) { repository.removeProfilePhoto(uid) })
    val upload = async { withTimeoutOrNull(1_000) { repository.uploadProfilePhoto(uid, mock()) } }
    runCurrent()

    verify(photoReference, never()).putBytes(any(), any())

    delete.setResult(null)
    runCurrent()

    verify(photoReference).putBytes(eq(compressedBytes), any())
    upload.cancel()
  }

  @Test
  fun removeProfilePhoto_deletesPhotoAndResetsFirestorePath() = runTest {
    // Confirms removing a photo also clears its Firestore path, so the default image is shown.
    whenever(photoReference.delete()).thenReturn(Tasks.forResult(null))
    whenever(profileDocument.set(any<Map<String, Any>>(), any<SetOptions>()))
        .thenReturn(Tasks.forResult(null))

    whenever(profileDocument.get()).thenReturn(Tasks.forResult(mock<DocumentSnapshot>()))
    val snapshot = mock<DocumentSnapshot>()
    whenever(snapshot.getString("photoPath")).thenReturn("users/$uid/profile.jpg")
    whenever(profileDocument.get()).thenReturn(Tasks.forResult(snapshot))
    whenever(photoReference.delete()).thenReturn(Tasks.forResult(null))
    whenever(profileDocument.update(eq("photoPath"), any())).thenReturn(Tasks.forResult(null))

    repository.removeProfilePhoto(uid)

    verify(photoReference).delete()
    verify(profileDocument).update(eq("photoPath"), any())
  }

  @Test
  fun updateProfile_mergesProfileFieldsIntoFirestore() = runTest {
    // Confirms profile edits update the intended fields without replacing the whole document.
    whenever(profileDocument.set(any<Map<String, Any?>>(), any<SetOptions>()))
        .thenReturn(Tasks.forResult(null))

    repository.updateProfile(uid, "users/$uid/profile.jpg", "Hello")

    verify(profileDocument)
        .set(
            eq(
                mapOf(
                    "photoPath" to "users/$uid/profile.jpg",
                    "bio" to "Hello",
                )
            ),
            any<SetOptions>(),
        )
  }

  @Test
  fun updateProfile_bioAtLimit_isWritten() = runTest {
    whenever(profileDocument.set(any<Map<String, Any?>>(), any<SetOptions>()))
        .thenReturn(Tasks.forResult(null))

    repository.updateProfile(uid, null, "a".repeat(500))

    verify(profileDocument).set(eq(mapOf("bio" to "a".repeat(500))), any<SetOptions>())
  }

  @Test
  fun updateProfile_bioOverLimit_isRejectedBeforeWriting() = runTest {
    val failure = runCatching {
      repository.updateProfile(uid, null, "a".repeat(501))
    }
        .exceptionOrNull()

    assertTrue(failure is IllegalArgumentException)
    assertEquals("Bio must be at most 500 characters", failure?.message)
    verify(profileDocument, never()).set(any<Map<String, Any?>>(), any<SetOptions>())
  }

  @Test
  fun observeProfile_firestoreError_isPropagated() = runTest {
    // Confirms Firestore listener failures reach the profile observer instead of being hidden.
    val listenerCaptor =
        argumentCaptor<com.google.firebase.firestore.EventListener<DocumentSnapshot>>()
    whenever(profileDocument.addSnapshotListener(listenerCaptor.capture())).thenReturn(mock())
    val failure = mock<FirebaseFirestoreException>()

    val observed = async {
      runCatching { repository.observeProfile(uid).first() }.exceptionOrNull()
    }
    runCurrent()
    listenerCaptor.firstValue.onEvent(null, failure)

    assertTrue(observed.await() === failure)
  }

  @Test
  fun observeProfile_nullSnapshot_emitsError() = runTest {
    // Confirms a null Firestore snapshot is surfaced as an explicit error.
    val listenerCaptor =
        argumentCaptor<com.google.firebase.firestore.EventListener<DocumentSnapshot>>()
    whenever(profileDocument.addSnapshotListener(listenerCaptor.capture())).thenReturn(mock())

    val observed = async {
      runCatching { repository.observeProfile(uid).first() }.exceptionOrNull()
    }
    runCurrent()
    listenerCaptor.firstValue.onEvent(null, null)

    assertEquals("Profile snapshot was null", observed.await()?.message)
  }

  @Test
  fun observeProfile_noEmailAndNoSignedInUser_emitsUserWithEmptyEmail() = runTest {
    // Confirms a public profile, which never stores the email, still maps to a User instead of
    // failing, so another user's listing can show its owner.
    val snapshot = mock<DocumentSnapshot>()
    val listenerCaptor =
        argumentCaptor<com.google.firebase.firestore.EventListener<DocumentSnapshot>>()
    whenever(profileDocument.addSnapshotListener(listenerCaptor.capture())).thenReturn(mock())
    whenever(snapshot.exists()).thenReturn(true)
    whenever(snapshot.getString("email")).thenReturn(null)
    whenever(snapshot.getString("username")).thenReturn(username)
    whenever(snapshot.getString("photoPath")).thenReturn("users/$uid/profile.jpg")
    whenever(snapshot.getString("bio")).thenReturn("Hello")
    whenever(auth.currentUser).thenReturn(null)

    val observed = async { repository.observeProfile(uid).first() }
    runCurrent()
    listenerCaptor.firstValue.onEvent(snapshot, null)

    assertEquals(
        User(
            uid = uid,
            email = "",
            username = username,
            photoPath = "users/$uid/profile.jpg",
            bio = "Hello",
        ),
        observed.await(),
    )
  }

  @Test
  fun observeProfile_noEmailAndAnotherUserSignedIn_emitsUserWithEmptyEmail() = runTest {
    // Confirms viewing someone else's profile never borrows the signed-in user's own email.
    val snapshot = mock<DocumentSnapshot>()
    val otherUser = mock<FirebaseUser>()
    val listenerCaptor =
        argumentCaptor<com.google.firebase.firestore.EventListener<DocumentSnapshot>>()
    whenever(profileDocument.addSnapshotListener(listenerCaptor.capture())).thenReturn(mock())
    whenever(snapshot.exists()).thenReturn(true)
    whenever(snapshot.getString("email")).thenReturn(null)
    whenever(snapshot.getString("username")).thenReturn(username)
    whenever(snapshot.getString("photoPath")).thenReturn(null)
    whenever(snapshot.getString("bio")).thenReturn("Hello")
    whenever(auth.currentUser).thenReturn(otherUser)
    whenever(otherUser.uid).thenReturn("other-user")
    whenever(otherUser.email).thenReturn("other@example.com")

    val observed = async { repository.observeProfile(uid).first() }
    runCurrent()
    listenerCaptor.firstValue.onEvent(snapshot, null)

    assertEquals(
        User(uid = uid, email = "", username = username, photoPath = null, bio = "Hello"),
        observed.await(),
    )
  }

  @Test
  fun observeProfile_usernameMissing_emitsError() = runTest {
    // Confirms a profile without the required username is reported as an error.
    val snapshot = mock<DocumentSnapshot>()
    val listenerCaptor =
        argumentCaptor<com.google.firebase.firestore.EventListener<DocumentSnapshot>>()
    whenever(profileDocument.addSnapshotListener(listenerCaptor.capture())).thenReturn(mock())
    whenever(snapshot.exists()).thenReturn(true)
    whenever(snapshot.getString("email")).thenReturn(email)
    whenever(snapshot.getString("username")).thenReturn(null)

    val observed = async {
      runCatching { repository.observeProfile(uid).first() }.exceptionOrNull()
    }
    runCurrent()
    listenerCaptor.firstValue.onEvent(snapshot, null)

    assertEquals("Username is missing from profile $uid", observed.await()?.message)
  }

  /** Makes uploading [photoUri] succeed. */
  private fun stubSuccessfulUpload() {
    val uploadTask = mock<UploadTask>()
    whenever(photoReference.putBytes(any(), any())).thenReturn(uploadTask)
    whenever(uploadTask.isComplete).thenReturn(true)
    whenever(uploadTask.isSuccessful).thenReturn(true)
    whenever(uploadTask.result).thenReturn(mock())
  }

  private companion object {
    const val WALLET = "0x1111111111111111111111111111111111111111"
  }
}
