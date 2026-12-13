// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.connectivity.model

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BackOnlineTest {

  @Test
  fun startingOffline_thenOnline_callsTheActionOnce() = runTest {
    var calls = 0
    flowOf(false, true).onBackOnline { calls++ }
    assertEquals(1, calls)
  }

  @Test
  fun startingOnline_callsNothing() = runTest {
    var calls = 0
    flowOf(true).onBackOnline { calls++ }
    assertEquals(0, calls)
  }

  @Test
  fun eachOfflineToOnlineChange_callsTheActionAgain() = runTest {
    var calls = 0
    flowOf(true, false, true, false, true).onBackOnline { calls++ }
    assertEquals(2, calls)
  }

  @Test
  fun goingOffline_orTheSameValueAgain_callsNothing() = runTest {
    var calls = 0
    // A plain flow, not a StateFlow, so the repeated values do reach the collector.
    flowOf(false, false, true, true, false, false).onBackOnline { calls++ }
    assertEquals(1, calls)
  }

  @Test
  fun followsAStateFlow_untilCancelled() = runTest {
    val isOnline = MutableStateFlow(false)
    var calls = 0
    val job = launch(UnconfinedTestDispatcher(testScheduler)) { isOnline.onBackOnline { calls++ } }

    isOnline.value = true
    assertEquals(1, calls)
    isOnline.value = false
    assertEquals(1, calls)
    isOnline.value = true
    assertEquals(2, calls)

    job.cancel()
    isOnline.value = false
    isOnline.value = true
    assertEquals(2, calls)
  }
}
