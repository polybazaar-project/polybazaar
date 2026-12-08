// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.safety.viewmodel

import com.android.polybazaar.auth.model.User
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.profile.model.FakeProfileRepository
import com.android.polybazaar.safety.model.FakeSafetyRepository
import com.android.polybazaar.safety.model.SafetyRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BlockedUsersViewModelTest {
  private val testDispatcher = StandardTestDispatcher()
  private val safety = FakeSafetyRepository()
  private val bob = User(uid = BOB, email = "", username = "bob", photoPath = "photos/bob")
  private val eve = User(uid = EVE, email = "", username = "Eve")
  private val profiles = FakeProfileRepository(mapOf(BOB to bob, EVE to eve))

  @Before
  fun setUp() {
    Dispatchers.setMain(testDispatcher)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  private fun TestScope.loaded(): BlockedUsersViewModel {
    val viewModel = BlockedUsersViewModel(safety, profiles)
    advanceUntilIdle()
    return viewModel
  }

  private val BlockedUsersViewModel.uids
    get() = uiState.value.users.map { it.uid }

  // Loading

  @Test
  fun isLoadingUntilTheBlocksLoad() = runTest {
    val viewModel = BlockedUsersViewModel(safety, profiles)

    assertTrue(viewModel.uiState.value.isLoading)
    advanceUntilIdle()
    assertFalse(viewModel.uiState.value.isLoading)
  }

  @Test
  fun nobodyBlockedGivesAnEmptyList() = runTest {
    val viewModel = loaded()

    assertTrue(viewModel.uiState.value.users.isEmpty())
    assertNull(viewModel.uiState.value.loadError)
  }

  @Test
  fun theBlockedUsersShowWithTheirProfileAndPhotoByUsername() = runTest {
    safety.blocked.value = setOf(EVE, BOB)

    val viewModel = loaded()

    assertEquals(
        listOf(BlockedUser(BOB, bob), BlockedUser(EVE, eve)),
        viewModel.uiState.value.users,
    )
    assertEquals(setOf("photos/bob"), viewModel.uiState.value.photos.keys)
  }

  @Test
  fun aRowShowsBeforeItsProfileLoads() = runTest {
    profiles.gate = CompletableDeferred()
    safety.blocked.value = setOf(BOB)

    val viewModel = loaded()

    assertEquals(listOf(BlockedUser(BOB)), viewModel.uiState.value.users)
    profiles.gate!!.complete(Unit)
    advanceUntilIdle()
    assertEquals(listOf(BlockedUser(BOB, bob)), viewModel.uiState.value.users)
  }

  @Test
  fun aUserWhoseProfileCantBeReadStaysLastWithoutAName() = runTest {
    profiles.failingUids += "aaron"
    safety.blocked.value = setOf("aaron", EVE, "gone")

    val viewModel = loaded()

    assertEquals(listOf(EVE, "aaron", "gone"), viewModel.uids)
    assertEquals(
        listOf(
            BlockedUser("aaron", profileMissing = true),
            BlockedUser("gone", profileMissing = true),
        ),
        viewModel.uiState.value.users.drop(1),
    )
  }

  @Test
  fun aProfileMissingOfflineShowsOnceItLoads() = runTest {
    profiles.users = mapOf(EVE to eve)
    safety.blocked.value = setOf(BOB)
    val viewModel = loaded()
    assertEquals(listOf(BlockedUser(BOB, profileMissing = true)), viewModel.uiState.value.users)

    // Back online, the server sends the profile the cache didn't have.
    profiles.users = mapOf(BOB to bob, EVE to eve)
    advanceUntilIdle()

    assertEquals(listOf(BlockedUser(BOB, bob)), viewModel.uiState.value.users)
    assertEquals(setOf("photos/bob"), viewModel.uiState.value.photos.keys)
    assertEquals(mapOf(BOB to 1), profiles.lookups)
  }

  @Test
  fun anUnblockedUsersProfileIsNoLongerFollowed() = runTest {
    safety.blocked.value = setOf(BOB, EVE)
    val viewModel = loaded()

    safety.blocked.value = setOf(EVE)
    advanceUntilIdle()
    profiles.users = mapOf(BOB to bob.copy(username = "bobby"), EVE to eve)
    advanceUntilIdle()

    assertEquals(listOf(BlockedUser(EVE, eve)), viewModel.uiState.value.users)
  }

  @Test
  fun aPhotoThatCantLoadIsLeftOut() = runTest {
    profiles.failingPhotoPaths += "photos/bob"
    safety.blocked.value = setOf(BOB)

    val viewModel = loaded()

    assertEquals(listOf(BlockedUser(BOB, bob)), viewModel.uiState.value.users)
    assertTrue(viewModel.uiState.value.photos.isEmpty())
  }

  @Test
  fun theListFollowsBlocksMadeElsewhereAndLoadsEachProfileOnce() = runTest {
    safety.blocked.value = setOf(BOB)
    val viewModel = loaded()

    safety.blocked.value = setOf(BOB, EVE)
    advanceUntilIdle()

    assertEquals(listOf(BOB, EVE), viewModel.uids)
    assertEquals(mapOf(BOB to 1, EVE to 1), profiles.lookups)
    assertEquals(mapOf("photos/bob" to 1), profiles.photoLoads)
  }

  @Test
  fun aUserBlockedAgainHasTheirProfileLoadedAgain() = runTest {
    safety.blocked.value = setOf(BOB)
    val viewModel = loaded()

    safety.blocked.value = emptySet()
    advanceUntilIdle()
    safety.blocked.value = setOf(BOB)
    advanceUntilIdle()

    assertEquals(listOf(BlockedUser(BOB, bob)), viewModel.uiState.value.users)
  }

  @Test
  fun aFailedLoadShowsTheError() = runTest {
    safety.observeFailure = permissionDenied()

    val viewModel = loaded()

    assertFalse(viewModel.uiState.value.isLoading)
    assertEquals(AppError.PERMISSION_DENIED, viewModel.uiState.value.loadError)
  }

  @Test
  fun retryLoadsTheBlocksAgain() = runTest {
    safety.observeFailure = permissionDenied()
    safety.blocked.value = setOf(BOB)
    val viewModel = loaded()

    safety.observeFailure = null
    viewModel.retry()
    assertTrue(viewModel.uiState.value.isLoading)
    assertNull(viewModel.uiState.value.loadError)
    advanceUntilIdle()

    assertFalse(viewModel.uiState.value.isLoading)
    assertEquals(listOf(BlockedUser(BOB, bob)), viewModel.uiState.value.users)
  }

  @Test
  fun retryWithoutALoadErrorDoesNothing() = runTest {
    safety.blocked.value = setOf(BOB)
    val viewModel = loaded()

    viewModel.retry()

    assertFalse(viewModel.uiState.value.isLoading)
  }

  // Unblocking

  @Test
  fun unblockRemovesTheRow() = runTest {
    safety.blocked.value = setOf(BOB, EVE)
    val viewModel = loaded()

    viewModel.unblock(BOB)
    advanceUntilIdle()

    assertEquals(setOf(EVE), safety.blocked.value)
    assertEquals(listOf(EVE), viewModel.uids)
    assertTrue(viewModel.uiState.value.unblocking.isEmpty())
  }

  @Test
  fun anUnblockBeingSavedCantBeStartedAgain() = runTest {
    safety.blocked.value = setOf(BOB)
    var unblocks = 0
    val counting =
        object : SafetyRepository by safety {
          override suspend fun unblock(uid: String, onWriteFailure: (Exception) -> Unit) {
            unblocks++
            safety.unblock(uid, onWriteFailure)
          }
        }
    val viewModel = BlockedUsersViewModel(counting, profiles)
    advanceUntilIdle()

    viewModel.unblock(BOB)
    assertEquals(setOf(BOB), viewModel.uiState.value.unblocking)
    viewModel.unblock(BOB)
    advanceUntilIdle()

    assertEquals(1, unblocks)
  }

  @Test
  fun aFailedUnblockKeepsTheRowAndShowsTheError() = runTest {
    safety.blocked.value = setOf(BOB)
    val viewModel = loaded()
    safety.writeError = permissionDenied()

    viewModel.unblock(BOB)
    advanceUntilIdle()

    assertEquals(listOf(BOB), viewModel.uids)
    assertTrue(viewModel.uiState.value.unblocking.isEmpty())
    assertEquals(AppError.PERMISSION_DENIED, viewModel.uiState.value.error)
  }

  @Test
  fun anUnblockTheServerRefusesLaterShowsTheError() = runTest {
    safety.blocked.value = setOf(BOB)
    val viewModel = loaded()
    viewModel.unblock(BOB)
    advanceUntilIdle()

    safety.writeFailure!!(permissionDenied())

    assertEquals(AppError.PERMISSION_DENIED, viewModel.uiState.value.error)
  }

  @Test
  fun dismissErrorClearsIt() = runTest {
    safety.blocked.value = setOf(BOB)
    val viewModel = loaded()
    safety.writeError = permissionDenied()
    viewModel.unblock(BOB)
    advanceUntilIdle()

    viewModel.dismissError()

    assertNull(viewModel.uiState.value.error)
  }

  private fun permissionDenied() =
      FirebaseFirestoreException("Denied", FirebaseFirestoreException.Code.PERMISSION_DENIED)

  private companion object {
    const val BOB = "bob"
    const val EVE = "eve"
  }
}
