// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.profile.viewmodel

import android.net.Uri
import com.android.polybazaar.auth.model.User
import com.android.polybazaar.connectivity.model.FakeConnectivityRepository
import com.android.polybazaar.profile.model.FakePendingProfileEditStore
import com.android.polybazaar.profile.model.PendingProfileEdit
import com.android.polybazaar.profile.model.ProfileRepository
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.mock

@OptIn(ExperimentalCoroutinesApi::class)
class ProfileEditSyncViewModelTest {

  private val testDispatcher = StandardTestDispatcher()

  private val ada = "uid-ada"
  private val bob = "uid-bob"
  private val timeoutMillis = 1_000L

  private val pendingEdits = FakePendingProfileEditStore()
  private val profiles = RecordingProfileRepository()
  private val connectivity = FakeConnectivityRepository(online = true)

  @Before
  fun setUp() {
    Dispatchers.setMain(testDispatcher)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  private fun syncer(uid: String? = ada) =
      ProfileEditSyncViewModel(pendingEdits, profiles, connectivity, timeoutMillis).also {
        it.setSignedInUser(uid)
      }

  private fun queue(vararg edits: PendingProfileEdit) {
    pendingEdits.edits.value = edits.toList()
  }

  @Test
  fun bioEdit_isSaved_removed_andToldSaved() = runTest {
    queue(PendingProfileEdit(ada, "New bio"))

    val viewModel = syncer()
    advanceUntilIdle()

    assertEquals(listOf("update $ada null New bio"), profiles.calls)
    assertTrue(pendingEdits.edits.value.isEmpty())
    assertEquals(ProfileSyncNotice.SAVED, viewModel.notice.value)
  }

  @Test
  fun photoEdit_uploadsThePhoto_thenSavesItsPathWithTheBio() = runTest {
    val photo = mock<Uri>()
    queue(PendingProfileEdit(ada, "New bio", photo = photo))

    val viewModel = syncer()
    advanceUntilIdle()

    assertEquals(listOf(photo), profiles.uploadedPhotos)
    assertEquals(
        listOf("upload $ada", "update $ada users/$ada/profile.jpg New bio"),
        profiles.calls,
    )
    assertTrue(pendingEdits.edits.value.isEmpty())
    assertEquals(ProfileSyncNotice.SAVED, viewModel.notice.value)
  }

  @Test
  fun photoRemoval_savesTheBio_thenRemovesThePhoto() = runTest {
    queue(PendingProfileEdit(ada, "New bio", removePhoto = true))

    val viewModel = syncer()
    advanceUntilIdle()

    assertEquals(listOf("update $ada null New bio", "removePhoto $ada"), profiles.calls)
    assertTrue(pendingEdits.edits.value.isEmpty())
    assertEquals(ProfileSyncNotice.SAVED, viewModel.notice.value)
  }

  @Test
  fun offline_sendsNothing_untilTheConnectionReturns() = runTest {
    connectivity.isOnline.value = false
    queue(PendingProfileEdit(ada, "New bio"))

    val viewModel = syncer()
    advanceUntilIdle()

    assertTrue(profiles.calls.isEmpty())
    assertNull(viewModel.notice.value)

    connectivity.isOnline.value = true
    advanceUntilIdle()

    assertEquals(listOf("update $ada null New bio"), profiles.calls)
    assertTrue(pendingEdits.edits.value.isEmpty())
    assertEquals(ProfileSyncNotice.SAVED, viewModel.notice.value)
  }

  @Test
  fun signedOut_sendsNothing_untilTheUserSignsIn() = runTest {
    queue(PendingProfileEdit(ada, "New bio"))

    val viewModel = syncer(uid = null)
    advanceUntilIdle()

    assertTrue(profiles.calls.isEmpty())
    assertNull(viewModel.notice.value)

    viewModel.setSignedInUser(ada)
    advanceUntilIdle()

    assertEquals(listOf("update $ada null New bio"), profiles.calls)
    assertEquals(ProfileSyncNotice.SAVED, viewModel.notice.value)
  }

  @Test
  fun anotherUsersEdit_isNeverSent_untilThatUserSignsIn() = runTest {
    val bobs = PendingProfileEdit(bob, "Bob's bio")
    queue(bobs)

    val viewModel = syncer(uid = ada)
    advanceUntilIdle()

    assertTrue(profiles.calls.isEmpty())
    assertEquals(listOf(bobs), pendingEdits.edits.value)
    assertNull(viewModel.notice.value)

    viewModel.setSignedInUser(bob)
    advanceUntilIdle()

    assertEquals(listOf("update $bob null Bob's bio"), profiles.calls)
    assertTrue(pendingEdits.edits.value.isEmpty())
  }

  @Test
  fun editSavedWhileOnline_isSent() = runTest {
    val viewModel = syncer()
    advanceUntilIdle()
    assertNull(viewModel.notice.value)

    queue(PendingProfileEdit(ada, "New bio"))
    advanceUntilIdle()

    assertEquals(listOf("update $ada null New bio"), profiles.calls)
    assertTrue(pendingEdits.edits.value.isEmpty())
    assertEquals(ProfileSyncNotice.SAVED, viewModel.notice.value)
  }

  @Test
  fun failure_keepsTheEdit_tellsFailed_andIsNotRetriedWhileStillOnline() = runTest {
    val edit = PendingProfileEdit(ada, "New bio")
    queue(edit)
    profiles.failure = IOException("Network down")

    val viewModel = syncer()
    advanceUntilIdle()

    assertEquals(listOf("update $ada null New bio"), profiles.calls)
    assertEquals(listOf(edit), pendingEdits.edits.value)
    assertEquals(ProfileSyncNotice.FAILED, viewModel.notice.value)

    // The store changing for another user, or the same user signing in again, retries nothing.
    viewModel.clearNotice()
    queue(edit, PendingProfileEdit(bob, "Bob's bio"))
    viewModel.setSignedInUser(ada)
    advanceUntilIdle()

    assertEquals(1, profiles.calls.size)
    assertNull(viewModel.notice.value)
  }

  @Test
  fun failedEdit_isTriedAgainWhenTheConnectionReturns() = runTest {
    queue(PendingProfileEdit(ada, "New bio"))
    profiles.failure = IOException("Network down")
    val viewModel = syncer()
    advanceUntilIdle()

    profiles.failure = null
    connectivity.isOnline.value = false
    advanceUntilIdle()
    assertEquals(1, profiles.calls.size)
    connectivity.isOnline.value = true
    advanceUntilIdle()

    assertEquals(2, profiles.calls.size)
    assertTrue(pendingEdits.edits.value.isEmpty())
    assertEquals(ProfileSyncNotice.SAVED, viewModel.notice.value)
  }

  @Test
  fun failedEdit_isTriedAgainOnTheNextSignIn() = runTest {
    queue(PendingProfileEdit(ada, "New bio"))
    profiles.failure = IOException("Network down")
    val viewModel = syncer()
    advanceUntilIdle()

    profiles.failure = null
    viewModel.setSignedInUser(null)
    advanceUntilIdle()
    viewModel.setSignedInUser(ada)
    advanceUntilIdle()

    assertEquals(2, profiles.calls.size)
    assertTrue(pendingEdits.edits.value.isEmpty())
    assertEquals(ProfileSyncNotice.SAVED, viewModel.notice.value)
  }

  @Test
  fun firebaseTaskCancelled_isAFailure_andLaterEditsAreStillSent() = runTest {
    // A Firebase task cancelled on its own, while the sync still runs, must not end the sync.
    queue(PendingProfileEdit(ada, "First bio"))
    profiles.failure = CancellationException("Task was cancelled")
    val viewModel = syncer()
    advanceUntilIdle()

    assertEquals(ProfileSyncNotice.FAILED, viewModel.notice.value)

    profiles.failure = null
    queue(PendingProfileEdit(ada, "Second bio"))
    advanceUntilIdle()

    assertEquals(
        listOf("update $ada null First bio", "update $ada null Second bio"),
        profiles.calls,
    )
    assertTrue(pendingEdits.edits.value.isEmpty())
    assertEquals(ProfileSyncNotice.SAVED, viewModel.notice.value)
  }

  @Test
  fun newerEditAfterAFailure_isTriedAtOnce() = runTest {
    queue(PendingProfileEdit(ada, "First bio"))
    profiles.failure = IOException("Network down")
    val viewModel = syncer()
    advanceUntilIdle()

    profiles.failure = null
    queue(PendingProfileEdit(ada, "Second bio"))
    advanceUntilIdle()

    assertEquals(
        listOf("update $ada null First bio", "update $ada null Second bio"),
        profiles.calls,
    )
    assertTrue(pendingEdits.edits.value.isEmpty())
    assertEquals(ProfileSyncNotice.SAVED, viewModel.notice.value)
  }

  @Test
  fun editNeverAnswered_isKeptAfterTheTimeout_andToldFailed_thenRetriedWhenBackOnline() = runTest {
    val edit = PendingProfileEdit(ada, "New bio")
    queue(edit)
    profiles.hanging = true

    val viewModel = syncer()
    runCurrent()
    advanceTimeBy(timeoutMillis - 1)
    runCurrent()
    assertNull(viewModel.notice.value)

    advanceTimeBy(1)
    runCurrent()

    assertEquals(listOf(edit), pendingEdits.edits.value)
    assertEquals(ProfileSyncNotice.FAILED, viewModel.notice.value)

    profiles.hanging = false
    connectivity.isOnline.value = false
    advanceUntilIdle()
    connectivity.isOnline.value = true
    advanceUntilIdle()

    assertEquals(2, profiles.calls.size)
    assertTrue(pendingEdits.edits.value.isEmpty())
    assertEquals(ProfileSyncNotice.SAVED, viewModel.notice.value)
  }

  @Test
  fun newerEditSavedDuringASend_isNotRemovedWithTheSentOne() = runTest {
    queue(PendingProfileEdit(ada, "First bio"))
    val gate = CompletableDeferred<Unit>()
    profiles.gate = gate
    syncer()
    runCurrent()
    assertEquals(listOf("update $ada null First bio"), profiles.calls)

    val newer = PendingProfileEdit(ada, "Second bio")
    queue(newer)
    // The newer edit fails, so whatever stays in the store was left there by the first send.
    profiles.failingBios += "Second bio"
    gate.complete(Unit)
    advanceUntilIdle()

    assertEquals(
        listOf("update $ada null First bio", "update $ada null Second bio"),
        profiles.calls,
    )
    assertEquals(listOf(newer), pendingEdits.edits.value)
  }

  @Test
  fun newerEditSavedDuringASend_isSentLast_andToldSaved() = runTest {
    queue(PendingProfileEdit(ada, "First bio"))
    val gate = CompletableDeferred<Unit>()
    profiles.gate = gate
    val viewModel = syncer()
    runCurrent()

    // As Edit profile keeps a save made online while an edit is kept.
    queue(PendingProfileEdit(ada, "Second bio"))
    gate.complete(Unit)
    advanceUntilIdle()

    assertEquals(
        listOf("update $ada null First bio", "update $ada null Second bio"),
        profiles.calls,
    )
    assertTrue(pendingEdits.edits.value.isEmpty())
    assertEquals(ProfileSyncNotice.SAVED, viewModel.notice.value)
  }

  @Test
  fun olderEditSavedAgainAfterANewerOneFailed_isTried() = runTest {
    profiles.failure = IOException("Network down")
    queue(PendingProfileEdit(ada, "A"))
    val viewModel = syncer()
    advanceUntilIdle()
    queue(PendingProfileEdit(ada, "B"))
    advanceUntilIdle()

    profiles.failure = null
    queue(PendingProfileEdit(ada, "A"))
    advanceUntilIdle()

    assertEquals(
        listOf("update $ada null A", "update $ada null B", "update $ada null A"),
        profiles.calls,
    )
    assertEquals(ProfileSyncNotice.SAVED, viewModel.notice.value)
  }

  @Test
  fun editReplacedWhileItFails_tellsOnlyHowTheNewerOneWent() = runTest {
    queue(PendingProfileEdit(ada, "First bio"))
    profiles.failingBios += "First bio"
    val gate = CompletableDeferred<Unit>()
    profiles.gate = gate
    val viewModel = syncer()
    val notices = mutableListOf<ProfileSyncNotice?>()
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
      viewModel.notice.collect { notices += it }
    }
    runCurrent()

    queue(PendingProfileEdit(ada, "Second bio"))
    profiles.gate = null
    gate.complete(Unit)
    advanceUntilIdle()

    assertEquals(listOf(null, ProfileSyncNotice.SAVED), notices)
    assertTrue(pendingEdits.edits.value.isEmpty())
  }

  @Test
  fun goingOfflineDuringASend_cancelsIt_keepsTheEdit_andTellsNothing() = runTest {
    val edit = PendingProfileEdit(ada, "New bio")
    queue(edit)
    val gate = CompletableDeferred<Unit>()
    profiles.gate = gate
    val viewModel = syncer()
    runCurrent()

    connectivity.isOnline.value = false
    runCurrent()
    gate.complete(Unit)
    advanceUntilIdle()

    assertEquals(listOf(edit), pendingEdits.edits.value)
    assertNull(viewModel.notice.value)
  }

  @Test
  fun clearNotice_forgetsTheLastOutcome() = runTest {
    queue(PendingProfileEdit(ada, "New bio"))
    val viewModel = syncer()
    advanceUntilIdle()
    assertEquals(ProfileSyncNotice.SAVED, viewModel.notice.value)

    viewModel.clearNotice()

    assertNull(viewModel.notice.value)
  }

  /**
   * Records each write in [calls]. [updateProfile] waits for [gate] when set, never answers while
   * [hanging], and fails with [failure], or for a bio in [failingBios].
   */
  private class RecordingProfileRepository : ProfileRepository {
    val calls = mutableListOf<String>()
    val uploadedPhotos = mutableListOf<Uri>()
    var failure: Exception? = null
    val failingBios = mutableSetOf<String>()
    var hanging = false
    var gate: CompletableDeferred<Unit>? = null

    override fun observeProfile(uid: String): Flow<User?> = emptyFlow()

    override suspend fun uploadProfilePhoto(uid: String, photoUri: Uri): String {
      calls += "upload $uid"
      uploadedPhotos += photoUri
      return "users/$uid/profile.jpg"
    }

    override suspend fun loadProfilePhoto(photoPath: String) = ByteArray(0)

    override suspend fun removeProfilePhoto(uid: String) {
      calls += "removePhoto $uid"
    }

    override suspend fun updateProfile(uid: String, photoPath: String?, bio: String) {
      calls += "update $uid $photoPath $bio"
      gate?.await()
      if (hanging) awaitCancellation()
      failure?.let { throw it }
      if (bio in failingBios) throw IOException("Could not save $bio")
    }
  }
}
