// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.safety.viewmodel

import com.android.polybazaar.safety.model.FakeSafetyRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BlockedCountViewModelTest {
  private val testDispatcher = StandardTestDispatcher()
  private val safety = FakeSafetyRepository()

  @Before
  fun setUp() {
    Dispatchers.setMain(testDispatcher)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  @Test
  fun theCountFollowsTheBlocks() = runTest {
    val viewModel = BlockedCountViewModel(safety)
    val collector = backgroundScope.launch { viewModel.count.collect {} }
    assertNull(viewModel.count.value)

    advanceUntilIdle()
    assertEquals(0, viewModel.count.value)
    safety.blocked.value = setOf("bob", "eve")
    advanceUntilIdle()

    assertEquals(2, viewModel.count.value)
    collector.cancel()
  }

  @Test
  fun aFailedLoadLeavesTheCountOut() = runTest {
    safety.observeFailure =
        FirebaseFirestoreException("Denied", FirebaseFirestoreException.Code.PERMISSION_DENIED)
    val viewModel = BlockedCountViewModel(safety)
    backgroundScope.launch { viewModel.count.collect {} }

    advanceUntilIdle()

    assertNull(viewModel.count.value)
  }
}
