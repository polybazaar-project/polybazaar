// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.wallet.viewmodel

import com.android.polybazaar.auth.model.User
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.profile.model.FakeProfileRepository
import com.android.polybazaar.wallet.model.FakeWalletConnection
import com.android.polybazaar.wallet.model.FakeWalletRepository
import com.android.polybazaar.wallet.model.WalletLockedException
import java.net.UnknownHostException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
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
class WalletViewModelTest {

  private val dispatcher = StandardTestDispatcher()
  private val profiles = FakeProfileRepository(mapOf(UID to user(null)))
  private val wallets = FakeWalletRepository()
  private val connection = FakeWalletConnection()

  @Before
  fun setUp() {
    Dispatchers.setMain(dispatcher)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  private fun TestScope.viewModel(): WalletViewModel =
      WalletViewModel(UID, profiles, wallets, connection).also { advanceUntilIdle() }

  @Test
  fun connectingAWallet_savesItOnTheProfile() =
      runTest(dispatcher) {
        val viewModel = viewModel()

        connection.address.value = WALLET
        advanceUntilIdle()

        assertEquals(listOf<String?>(WALLET), wallets.saved)
        assertEquals(WALLET, viewModel.uiState.value.savedAddress)
        assertEquals(WALLET, viewModel.uiState.value.connectedAddress)
        assertFalse(viewModel.uiState.value.isSaving)
      }

  @Test
  fun theWalletAlreadySaved_inAnotherCase_isNotSavedAgain() =
      runTest(dispatcher) {
        profiles.users = mapOf(UID to user(WALLET.lowercase()))
        viewModel()

        connection.address.value = WALLET.uppercase().replace("0X", "0x")
        advanceUntilIdle()

        assertTrue(wallets.saved.isEmpty())
      }

  @Test
  fun whileSaving_theScreenShowsIt() =
      runTest(dispatcher) {
        wallets.gate = CompletableDeferred()
        val viewModel = viewModel()

        connection.address.value = WALLET
        // Not advanceUntilIdle: it would skip virtual time past the save timeout.
        runCurrent()

        assertTrue(viewModel.uiState.value.isSaving)
        wallets.gate?.complete(Unit)
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.isSaving)
      }

  @Test
  fun aFundedBooking_locksTheWallet_andKeepsTheOldOne() =
      runTest(dispatcher) {
        profiles.users = mapOf(UID to user(OLD_WALLET))
        wallets.result = Result.failure(WalletLockedException())
        val viewModel = viewModel()

        connection.address.value = WALLET
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertTrue(state.isLocked)
        assertEquals(AppError.PERMISSION_DENIED, state.error)
        assertEquals(OLD_WALLET, state.savedAddress)
      }

  @Test
  fun offline_saysSo_andRetrySavesOnceOnline() =
      runTest(dispatcher) {
        wallets.result = Result.failure(UnknownHostException("offline"))
        val viewModel = viewModel()
        connection.address.value = WALLET
        advanceUntilIdle()
        assertEquals(AppError.NETWORK, viewModel.uiState.value.error)
        assertFalse(viewModel.uiState.value.isLocked)

        wallets.result = Result.success(Unit)
        viewModel.retry()
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.error)
        assertEquals(WALLET, viewModel.uiState.value.savedAddress)
        assertEquals(listOf<String?>(WALLET, WALLET), wallets.saved)
      }

  @Test
  fun aSaveThatNeverAnswers_endsAsANetworkError() =
      runTest(dispatcher) {
        wallets.gate = CompletableDeferred()
        val viewModel = viewModel()
        connection.address.value = WALLET
        advanceTimeBy(14_000)
        assertTrue(viewModel.uiState.value.isSaving)

        advanceTimeBy(2_000)

        assertFalse(viewModel.uiState.value.isSaving)
        assertEquals(AppError.NETWORK, viewModel.uiState.value.error)
        assertNull(viewModel.uiState.value.savedAddress)
      }

  @Test
  fun disconnecting_removesTheWallet_thenEndsTheSession() =
      runTest(dispatcher) {
        val viewModel = viewModel()
        connection.address.value = WALLET
        advanceUntilIdle()

        viewModel.disconnect()
        advanceUntilIdle()

        assertEquals(listOf(WALLET, null), wallets.saved)
        assertEquals(1, connection.disconnects)
        assertNull(viewModel.uiState.value.savedAddress)
        assertNull(viewModel.uiState.value.connectedAddress)
      }

  @Test
  fun aSavedWalletThatIsntConnected_isRemoved_withoutEndingASession() =
      runTest(dispatcher) {
        profiles.users = mapOf(UID to user(WALLET))
        val viewModel = viewModel()

        viewModel.disconnect()
        advanceUntilIdle()

        assertEquals(listOf<String?>(null), wallets.saved)
        assertEquals(0, connection.disconnects)
        assertNull(viewModel.uiState.value.savedAddress)
        assertNull(viewModel.uiState.value.error)
      }

  @Test
  fun aLockedRemoval_keepsTheWalletConnected() =
      runTest(dispatcher) {
        profiles.users = mapOf(UID to user(WALLET))
        val viewModel = viewModel()
        connection.address.value = WALLET
        advanceUntilIdle()
        wallets.result = Result.failure(WalletLockedException())

        viewModel.disconnect()
        advanceUntilIdle()

        assertEquals(0, connection.disconnects)
        assertTrue(viewModel.uiState.value.isLocked)
        assertEquals(WALLET, viewModel.uiState.value.savedAddress)
        assertFalse(viewModel.uiState.value.canRetry)
      }

  @Test
  fun removedButTheSessionDidntEnd_retryOnlyEndsTheSession() =
      runTest(dispatcher) {
        val viewModel = viewModel()
        connection.address.value = WALLET
        advanceUntilIdle()
        connection.disconnectFailure = UnknownHostException("relay down")

        viewModel.disconnect()
        advanceUntilIdle()
        assertEquals(AppError.NETWORK, viewModel.uiState.value.error)
        assertTrue(viewModel.uiState.value.canRetry)

        connection.disconnectFailure = null
        viewModel.retry()
        advanceUntilIdle()

        // Removed once: the retry doesn't remove again or repeat the connect-time save.
        assertEquals(listOf(WALLET, null), wallets.saved)
        assertEquals(2, connection.disconnects)
        assertNull(viewModel.uiState.value.savedAddress)
        assertFalse(viewModel.uiState.value.canRetry)
      }

  @Test
  fun aRemovalFailedOffline_canBeRetried_thoughTheWalletIsTheSavedOne() =
      runTest(dispatcher) {
        profiles.users = mapOf(UID to user(WALLET))
        val viewModel = viewModel()
        connection.address.value = WALLET
        advanceUntilIdle()
        wallets.result = Result.failure(UnknownHostException("offline"))

        viewModel.disconnect()
        advanceUntilIdle()
        // Saved and connected are the same wallet, yet Retry has the removal to repeat.
        assertTrue(viewModel.uiState.value.canRetry)

        wallets.result = Result.success(Unit)
        viewModel.retry()
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.savedAddress)
        assertEquals(1, connection.disconnects)
        assertFalse(viewModel.uiState.value.canRetry)
      }

  @Test
  fun withNothingSaved_disconnectingOnlyEndsTheSession_andAFailureIsShown() =
      runTest(dispatcher) {
        wallets.result = Result.failure(UnknownHostException("offline"))
        val viewModel = viewModel()
        connection.address.value = WALLET
        advanceUntilIdle()
        connection.disconnectFailure = UnknownHostException("relay down")

        viewModel.disconnect()
        advanceUntilIdle()

        // Only the failed connect-time save: nothing on the profile to remove.
        assertEquals(listOf<String?>(WALLET), wallets.saved)
        assertEquals(1, connection.disconnects)
        assertEquals(AppError.NETWORK, viewModel.uiState.value.error)
      }

  @Test
  fun aProfileThatCantBeRead_leavesTheScreenUsable_andErrorsCanBeDismissed() =
      runTest(dispatcher) {
        profiles.failingUids += UID
        wallets.result = Result.failure(WalletLockedException())
        val viewModel = viewModel()
        assertNull(viewModel.uiState.value.savedAddress)
        connection.address.value = WALLET
        advanceUntilIdle()

        viewModel.dismissError()

        assertNull(viewModel.uiState.value.error)
        assertFalse(viewModel.uiState.value.isLocked)
        assertEquals(WALLET, viewModel.uiState.value.connectedAddress)
      }

  @Test
  fun reopeningWithTheSavedWalletConnected_savesNothing_evenWhenTheProfileAnswersLate() =
      runTest(dispatcher) {
        // AppKit's session outlives the screen: the wallet is connected before the VM exists,
        // and Firestore answers after it.
        profiles.users = mapOf(UID to user(WALLET))
        profiles.gate = CompletableDeferred()
        connection.address.value = WALLET
        wallets.result = Result.failure(WalletLockedException())
        val viewModel = WalletViewModel(UID, profiles, wallets, connection)
        runCurrent()

        profiles.gate?.complete(Unit)
        advanceUntilIdle()

        assertTrue(wallets.saved.isEmpty())
        assertFalse(viewModel.uiState.value.isLocked)
        assertNull(viewModel.uiState.value.error)
      }

  @Test
  fun disconnectingAnotherWallet_keepsTheSavedOne() =
      runTest(dispatcher) {
        profiles.users = mapOf(UID to user(OLD_WALLET))
        wallets.result = Result.failure(UnknownHostException("offline"))
        val viewModel = viewModel()
        connection.address.value = WALLET
        advanceUntilIdle()

        viewModel.disconnect()
        advanceUntilIdle()

        // Only the failed save of the new wallet: the saved one isn't removed.
        assertEquals(listOf<String?>(WALLET), wallets.saved)
        assertEquals(1, connection.disconnects)
        assertEquals(OLD_WALLET, viewModel.uiState.value.savedAddress)
      }

  @Test
  fun retryAfterAFailedRemoval_retriesTheRemoval() =
      runTest(dispatcher) {
        profiles.users = mapOf(UID to user(WALLET))
        val viewModel = viewModel()
        connection.address.value = WALLET
        advanceUntilIdle()
        wallets.result = Result.failure(UnknownHostException("offline"))
        viewModel.disconnect()
        advanceUntilIdle()
        assertEquals(AppError.NETWORK, viewModel.uiState.value.error)

        wallets.result = Result.success(Unit)
        viewModel.retry()
        advanceUntilIdle()

        assertEquals(listOf<String?>(null, null), wallets.saved)
        assertEquals(1, connection.disconnects)
        assertNull(viewModel.uiState.value.savedAddress)
      }

  private fun user(wallet: String?) =
      User(uid = UID, email = "", username = "alice", walletAddress = wallet)

  private companion object {
    const val UID = "alice-uid"
    const val WALLET = "0xB4Fa236625AbF3b98DFe087963593827D16Ec7E7"
    const val OLD_WALLET = "0x1111111111111111111111111111111111111111"
  }
}
