// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.profile.viewmodel

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.polybazaar.auth.model.User
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.profile.model.FakePendingProfileEditStore
import com.android.polybazaar.profile.model.FakeProfilePhotoCache
import com.android.polybazaar.profile.model.PendingProfileEdit
import com.android.polybazaar.profile.model.ProfileRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import java.net.UnknownHostException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowLog

@RunWith(AndroidJUnit4::class) // Robolectric, for ShadowLog.
@OptIn(ExperimentalCoroutinesApi::class)
class ProfileViewModelTest {

  private val testDispatcher = StandardTestDispatcher()
  private lateinit var repository: FakeProfileRepository
  private lateinit var viewModel: ProfileViewModel
  private lateinit var photoCache: FakeProfilePhotoCache
  private lateinit var pendingEdits: FakePendingProfileEditStore

  private val profile =
      User(
          uid = "user-1",
          email = "user@example.com",
          username = "Student",
          photoPath = "users/user-123/profile.jpg",
          bio = "Available for tutoring",
      )

  @Before
  fun setUp() {
    ShadowLog.reset()
    Dispatchers.setMain(testDispatcher)
    repository = FakeProfileRepository()
    photoCache = FakeProfilePhotoCache()
    pendingEdits = FakePendingProfileEditStore()
    viewModel = ProfileViewModel(repository, photoCache, pendingEdits)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  @Test
  fun initialState_isIdleWithoutProfile() {
    // Confirms the ViewModel starts with no profile, loading, or error.
    assertEquals(ProfileUiState(), viewModel.uiState.value)
  }

  @Test
  fun observeProfile_emitsRepositoryProfile() = runTest {
    // Confirms a profile from the repository is exposed as ready UI state.
    repository.profiles.value = profile

    viewModel.observeProfile(profile.uid)
    testDispatcher.scheduler.runCurrent()

    assertEquals(profile.uid, repository.observedUid)
    assertEquals(profile, viewModel.uiState.value.profile)
    assertFalse(viewModel.uiState.value.isLoading)
    assertNull(viewModel.uiState.value.error)
  }

  @Test
  fun observeProfile_showsLoadingWhileWaitingForEmission() = runTest {
    // Confirms loading remains active while the profile flow has not emitted a value.
    repository.observationFlow = flow {
      suspendCancellableCoroutine<Unit> { continuation -> continuation.invokeOnCancellation {} }
    }

    viewModel.observeProfile(profile.uid)
    testDispatcher.scheduler.runCurrent()

    assertTrue(viewModel.uiState.value.isLoading)
    assertNull(viewModel.uiState.value.profile)
    assertNull(viewModel.uiState.value.error)
  }

  @Test
  fun observeProfile_nullEmissionClearsDisplayedProfile() = runTest {
    // Confirms a null repository emission clears a previously displayed profile.
    repository.profiles.value = profile
    viewModel.observeProfile(profile.uid)
    testDispatcher.scheduler.runCurrent()
    assertEquals(profile, viewModel.uiState.value.profile)

    repository.profiles.value = null
    testDispatcher.scheduler.runCurrent()

    assertNull(viewModel.uiState.value.profile)
    assertFalse(viewModel.uiState.value.isLoading)
    assertNull(viewModel.uiState.value.error)
  }

  @Test
  fun observeProfile_clearsPreviousProfileWhenUidChanges() = runTest {
    // Confirms switching to a different user clears the stale profile while the new observation
    // loads.
    repository.observationFlowForUid = { uid ->
      if (uid == profile.uid) {
        MutableStateFlow(profile)
      } else {
        flow {
          suspendCancellableCoroutine<Unit> { continuation -> continuation.invokeOnCancellation {} }
        }
      }
    }

    viewModel.observeProfile(profile.uid)
    testDispatcher.scheduler.runCurrent()
    assertEquals(profile, viewModel.uiState.value.profile)

    viewModel.observeProfile("other-user")
    testDispatcher.scheduler.runCurrent()

    assertNull(viewModel.uiState.value.profile)
    assertNull(viewModel.uiState.value.photo)
    assertTrue(viewModel.uiState.value.isLoading)
    assertNull(viewModel.uiState.value.error)
  }

  @Test
  fun observeProfile_unrecognisedFailure_isUnknown() = runTest {
    // A repository IllegalStateException, such as a profile missing its username, carries
    // internal text, so it is shown as UNKNOWN rather than as its message.
    repository.observationFlow = flow { throw IllegalStateException("Profile unavailable") }

    viewModel.observeProfile(profile.uid)
    testDispatcher.scheduler.runCurrent()

    assertFalse(viewModel.uiState.value.isLoading)
    assertEquals(AppError.UNKNOWN, viewModel.uiState.value.error)
  }

  @Test
  fun observeProfile_offlineFirestoreFailure_isNetwork() = runTest {
    repository.observationFlow = flow {
      throw FirebaseFirestoreException("offline", FirebaseFirestoreException.Code.UNAVAILABLE)
    }

    observeWithoutEmitting()

    assertFalse(viewModel.uiState.value.isLoading)
    assertEquals(AppError.NETWORK, viewModel.uiState.value.error)
  }

  @Test
  fun observeProfile_unknownHostFailure_isNetwork() = runTest {
    repository.observationFlow = flow { throw UnknownHostException("firestore.googleapis.com") }

    observeWithoutEmitting()

    assertEquals(AppError.NETWORK, viewModel.uiState.value.error)
  }

  @Test
  fun observeProfile_again_clearsThePreviousErrorWhileLoading() = runTest {
    repository.observationFlow = flow { throw UnknownHostException("offline") }
    observeWithoutEmitting()
    assertEquals(AppError.NETWORK, viewModel.uiState.value.error)
    repository.observationFlow = flow {
      suspendCancellableCoroutine<Unit> { continuation -> continuation.invokeOnCancellation {} }
    }

    observeWithoutEmitting()

    assertTrue(viewModel.uiState.value.isLoading)
    assertNull(viewModel.uiState.value.error)
  }

  @Test
  fun observeProfile_cancelsPreviousObservation() = runTest {
    // Confirms starting a new observation cancels the previous user's profile flow.
    val firstUid = "first-user"
    repository.observationFlowForUid = { uid ->
      if (uid == firstUid) {
        flow {
          suspendCancellableCoroutine<Unit> { continuation ->
            continuation.invokeOnCancellation { repository.cancelledObservationUids += uid }
          }
        }
      } else {
        MutableStateFlow<User?>(profile)
      }
    }

    viewModel.observeProfile(firstUid)
    testDispatcher.scheduler.runCurrent()
    viewModel.observeProfile(profile.uid)
    testDispatcher.scheduler.advanceUntilIdle()

    assertEquals(listOf(firstUid), repository.cancelledObservationUids)
    assertEquals(profile, viewModel.uiState.value.profile)
  }

  @Test
  fun observeProfile_loadsThePhotoOnceTheProfileHasOne() = runTest {
    // Also the first photo a user saves. Without a photo, Storage is not touched.
    observe(profile.copy(photoPath = null))
    assertTrue(repository.loadedPhotoPaths.isEmpty())

    repository.profiles.value = profile
    testDispatcher.scheduler.runCurrent()

    assertEquals(listOf(profile.photoPath), repository.loadedPhotoPaths)
    assertSame(repository.photo, viewModel.uiState.value.photo)
  }

  @Test
  fun unchangedPhoto_isNotDownloadedAgain() = runTest {
    // Neither by a bio change, nor by coming back from another screen, which observes again.
    observe()

    repository.profiles.value = profile.copy(bio = "New bio")
    testDispatcher.scheduler.runCurrent()
    observe()

    assertEquals(listOf(profile.photoPath), repository.loadedPhotoPaths)
  }

  @Test
  fun observeProfile_again_retriesAPhotoThatFailedToLoad() = runTest {
    repository.photoFailure = IllegalStateException("Offline")
    observe()
    repository.photoFailure = null

    observe()

    assertSame(repository.photo, viewModel.uiState.value.photo)
  }

  @Test
  fun observeProfile_again_retriesWhenOnlyTheCachedPhotoIsShown() = runTest {
    // The kept copy may be outdated: a photo changed elsewhere keeps the same Storage path.
    photoCache.photos[profile.uid] = byteArrayOf(7, 7)
    repository.photoFailure = UnknownHostException("offline")
    observe()
    repository.photoFailure = null

    observe()

    assertSame(repository.photo, viewModel.uiState.value.photo)
    assertSame(repository.photo, photoCache.photos[profile.uid])
  }

  @Test
  fun observeProfile_again_afterTheObservationFailed_observesAgain() = runTest {
    repository.observationFlow = flow { throw IllegalStateException("Profile unavailable") }
    observe()
    repository.observationFlow = repository.profiles

    observe()

    assertEquals(profile, viewModel.uiState.value.profile)
    assertNull(viewModel.uiState.value.error)
  }

  @Test
  fun observeProfile_again_afterTheObservationFailed_keepsTheShownPhotoOverTheKeptOne() = runTest {
    val failure = CompletableDeferred<Unit>()
    repository.observationFlow = flow {
      emit(profile)
      failure.await()
      throw IllegalStateException("Profile unavailable")
    }
    observeWithoutEmitting()
    failure.complete(Unit)
    testDispatcher.scheduler.runCurrent()
    photoCache.photos[profile.uid] = byteArrayOf(7, 7)
    repository.observationFlow = neverEmits()

    observeWithoutEmitting()

    assertSame(repository.photo, viewModel.uiState.value.photo)
  }

  @Test
  fun reloadPhoto_showsThePhotoThatReplacedTheOldOne() = runTest {
    // A new photo overwrites the same path, so the document is unchanged and only this picks it up.
    observe()
    val replacement = byteArrayOf(9, 9)
    repository.photo = replacement

    viewModel.reloadPhoto()
    testDispatcher.scheduler.runCurrent()

    assertSame(replacement, viewModel.uiState.value.photo)
  }

  @Test
  fun photoRemovedDuringADownload_clearsThePhotoAndCancelsTheDownload() = runTest {
    observe()
    val slowDownload = CompletableDeferred<Unit>()
    repository.photoGate = slowDownload
    viewModel.reloadPhoto()
    testDispatcher.scheduler.runCurrent()

    repository.profiles.value = profile.copy(photoPath = null)
    testDispatcher.scheduler.runCurrent()
    slowDownload.complete(Unit)
    testDispatcher.scheduler.runCurrent()

    assertNull(viewModel.uiState.value.photo)
    // A cancelled download is not a failure.
    assertTrue(ShadowLog.getLogsForTag("ProfileViewModel").isEmpty())
  }

  @Test
  fun photoFailsToLoad_keepsTheShownPhotoAndLogsInsteadOfReportingAnError() = runTest {
    observe()
    val failure = IllegalStateException("Permission denied")
    repository.photoFailure = failure

    viewModel.reloadPhoto()
    testDispatcher.scheduler.runCurrent()

    assertSame(repository.photo, viewModel.uiState.value.photo)
    assertNull(viewModel.uiState.value.error)
    assertSame(failure, ShadowLog.getLogsForTag("ProfileViewModel").single().throwable)
  }

  @Test
  fun photoFailsToLoadOffline_stillReportsNoError() = runTest {
    // Even a failure that maps to NETWORK is only logged: the profile itself loaded.
    repository.photoFailure = UnknownHostException("offline")

    observe()

    assertEquals(profile, viewModel.uiState.value.profile)
    assertNull(viewModel.uiState.value.photo)
    assertNull(viewModel.uiState.value.error)
  }

  @Test
  fun cachedPhoto_showsBeforeTheProfileArrives() = runTest {
    // After a restart, the kept photo shows at once, before Firestore answers.
    val cached = byteArrayOf(7, 7)
    photoCache.photos[profile.uid] = cached
    repository.observationFlow = neverEmits()

    observeWithoutEmitting()

    assertSame(cached, viewModel.uiState.value.photo)
    assertNull(viewModel.uiState.value.profile)
  }

  @Test
  fun cachedPhoto_staysWithTheProfileWhenTheDownloadFailsOffline() = runTest {
    val cached = byteArrayOf(7, 7)
    photoCache.photos[profile.uid] = cached
    repository.photoFailure = UnknownHostException("offline")

    observe()

    assertEquals(profile, viewModel.uiState.value.profile)
    assertSame(cached, viewModel.uiState.value.photo)
    assertSame(cached, photoCache.photos[profile.uid])
  }

  @Test
  fun downloadedPhoto_replacesTheCachedCopy() = runTest {
    photoCache.photos[profile.uid] = byteArrayOf(7, 7)

    observe()

    assertSame(repository.photo, viewModel.uiState.value.photo)
    assertSame(repository.photo, photoCache.photos[profile.uid])
  }

  @Test
  fun reloadPhoto_downloadsAgainAndUpdatesTheCache() = runTest {
    observe()
    val replacement = byteArrayOf(9, 9)
    repository.photo = replacement

    viewModel.reloadPhoto()
    testDispatcher.scheduler.runCurrent()

    assertEquals(listOf(profile.photoPath, profile.photoPath), repository.loadedPhotoPaths)
    assertSame(replacement, photoCache.photos[profile.uid])
  }

  @Test
  fun profileWithoutPhoto_clearsTheCacheAndShowsNoPhoto() = runTest {
    photoCache.photos[profile.uid] = byteArrayOf(7, 7)

    observe(profile.copy(photoPath = null))

    assertNull(viewModel.uiState.value.photo)
    assertFalse(photoCache.photos.containsKey(profile.uid))
  }

  @Test
  fun missingProfile_keepsTheCachedPhoto() = runTest {
    // A profile not in Firestore's offline cache yet may still have a photo.
    val cached = byteArrayOf(7, 7)
    photoCache.photos[profile.uid] = cached

    observeWithoutEmitting()

    assertNull(viewModel.uiState.value.photo)
    assertSame(cached, photoCache.photos[profile.uid])
  }

  @Test
  fun switchingUser_dropsThePreviousUsersPhoto() = runTest {
    photoCache.photos[profile.uid] = byteArrayOf(7, 7)
    repository.observationFlowForUid = { uid ->
      if (uid == profile.uid) MutableStateFlow(profile) else neverEmits()
    }
    observeWithoutEmitting()
    assertSame(repository.photo, viewModel.uiState.value.photo)

    viewModel.observeProfile("other-user")
    testDispatcher.scheduler.runCurrent()

    assertNull(viewModel.uiState.value.photo)
  }

  @Test
  fun switchingUser_showsTheNewUsersCachedPhoto() = runTest {
    val otherCached = byteArrayOf(8, 8)
    photoCache.photos["other-user"] = otherCached
    repository.observationFlowForUid = { uid ->
      if (uid == profile.uid) MutableStateFlow(profile) else neverEmits()
    }
    observeWithoutEmitting()

    viewModel.observeProfile("other-user")
    testDispatcher.scheduler.runCurrent()

    assertSame(otherCached, viewModel.uiState.value.photo)
  }

  @Test
  fun queuedEdit_isShownOverTheSavedProfileUntilRemoved() = runTest {
    val queuedPhoto = Uri.parse("file:///pending/photo_1.jpg")
    val queuedBytes = byteArrayOf(4, 4)
    pendingEdits.photos[queuedPhoto] = queuedBytes
    val queued = PendingProfileEdit(profile.uid, "Queued bio", queuedPhoto)
    pendingEdits.edits.value = listOf(queued)
    photoCache.photos[profile.uid] = byteArrayOf(7, 7)
    repository.photoFailure = UnknownHostException("offline")

    observe()

    assertEquals(profile.copy(bio = "Queued bio"), viewModel.uiState.value.profile)
    assertSame(queuedBytes, viewModel.uiState.value.photo)
    assertTrue(viewModel.uiState.value.isWaitingToSync)

    // A later edit removing the photo replaces it.
    pendingEdits.edits.value =
        listOf(PendingProfileEdit(profile.uid, "No photo", removePhoto = true))
    testDispatcher.scheduler.runCurrent()

    assertEquals("No photo", viewModel.uiState.value.profile?.bio)
    assertNull(viewModel.uiState.value.photo)
    assertTrue(viewModel.uiState.value.isWaitingToSync)

    // Once sent, the saved profile and photo show again.
    pendingEdits.edits.value = emptyList()
    testDispatcher.scheduler.runCurrent()

    assertEquals(profile, viewModel.uiState.value.profile)
    assertSame(photoCache.photos[profile.uid], viewModel.uiState.value.photo)
    assertFalse(viewModel.uiState.value.isWaitingToSync)
  }

  @Test
  fun queuedEditWithAnUnreadablePhoto_keepsTheSavedPhoto() = runTest {
    // No bytes for the queued photo in the store.
    pendingEdits.edits.value =
        listOf(PendingProfileEdit(profile.uid, "Queued bio", Uri.parse("file:///gone.jpg")))

    observe()

    assertEquals("Queued bio", viewModel.uiState.value.profile?.bio)
    assertSame(repository.photo, viewModel.uiState.value.photo)
    assertTrue(viewModel.uiState.value.isWaitingToSync)
  }

  @Test
  fun anotherUsersQueuedEdit_isIgnored() = runTest {
    pendingEdits.edits.value =
        listOf(PendingProfileEdit("other-user", "Not mine", removePhoto = true))

    observe()

    assertEquals(profile, viewModel.uiState.value.profile)
    assertSame(repository.photo, viewModel.uiState.value.photo)
    assertFalse(viewModel.uiState.value.isWaitingToSync)
  }

  @Test
  fun queuedPhotoEditLeavingTheQueue_downloadsThePhotoAgain() = runTest {
    // The sent photo overwrites the saved one at the same path, so the document does not change.
    val queuedPhoto = Uri.parse("file:///pending/photo_1.jpg")
    pendingEdits.edits.value = listOf(PendingProfileEdit(profile.uid, "Queued bio", queuedPhoto))
    observe()
    assertEquals(listOf(profile.photoPath), repository.loadedPhotoPaths)
    val sent = byteArrayOf(9, 9)
    repository.photo = sent

    pendingEdits.edits.value = emptyList()
    testDispatcher.scheduler.runCurrent()

    assertEquals(listOf(profile.photoPath, profile.photoPath), repository.loadedPhotoPaths)
    assertSame(sent, viewModel.uiState.value.photo)
    assertSame(sent, photoCache.photos[profile.uid])
  }

  @Test
  fun queuedEditWithoutAPhotoLeavingTheQueue_downloadsNothing() = runTest {
    pendingEdits.edits.value = listOf(PendingProfileEdit(profile.uid, "Queued bio"))
    observe()

    pendingEdits.edits.value = emptyList()
    testDispatcher.scheduler.runCurrent()

    assertEquals(listOf(profile.photoPath), repository.loadedPhotoPaths)
    assertEquals(profile, viewModel.uiState.value.profile)
  }

  private fun neverEmits(): Flow<User?> = flow {
    suspendCancellableCoroutine<Unit> { continuation -> continuation.invokeOnCancellation {} }
  }

  private fun observeWithoutEmitting() {
    viewModel.observeProfile(profile.uid)
    testDispatcher.scheduler.runCurrent()
  }

  private fun observe(initial: User = profile) {
    repository.profiles.value = initial
    viewModel.observeProfile(profile.uid)
    testDispatcher.scheduler.runCurrent()
  }

  private class FakeProfileRepository : ProfileRepository {
    var photo = byteArrayOf(1, 2, 3)
    var photoFailure: Exception? = null
    /** While set, downloads wait for it. */
    var photoGate: CompletableDeferred<Unit>? = null
    val loadedPhotoPaths = mutableListOf<String>()
    val profiles = MutableStateFlow<User?>(null)
    var observationFlow: Flow<User?> = profiles
    var observationFlowForUid: (String) -> Flow<User?> = { observationFlow }
    val cancelledObservationUids = mutableListOf<String>()
    var observedUid: String? = null

    override fun observeProfile(uid: String): Flow<User?> {
      observedUid = uid
      return observationFlowForUid(uid)
    }

    override suspend fun uploadProfilePhoto(uid: String, photoUri: Uri) = ""

    override suspend fun loadProfilePhoto(photoPath: String): ByteArray {
      loadedPhotoPaths += photoPath
      photoFailure?.let { throw it }
      photoGate?.await()
      return photo
    }

    override suspend fun removeProfilePhoto(uid: String) = Unit

    override suspend fun updateProfile(uid: String, photoPath: String?, bio: String) = Unit
  }
}
