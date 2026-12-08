// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.wallet.model

import com.reown.appkit.client.Modal
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.mock

class AppKitSessionTest {

  /** AppKit for tests: [account] is the connected wallet, [disconnectError] fails a disconnect. */
  private class FakeAppKit : AppKitClient {
    var account: String? = null
    var disconnectError: Throwable? = null
    var disconnects = 0

    override fun connectedAddress(): String? = account

    override fun disconnect(onSuccess: () -> Unit, onError: (Throwable) -> Unit) {
      disconnects++
      disconnectError?.let(onError) ?: onSuccess()
    }
  }

  private val appKit = FakeAppKit()
  private val session = AppKitSession(appKit)

  @Test
  fun refresh_readsTheWalletAPreviousSessionLeftConnected() {
    appKit.account = WALLET

    session.refresh()

    assertEquals(WALLET, session.address.value)
  }

  @Test
  fun anApprovedSession_showsItsWallet() {
    appKit.account = WALLET

    session.onSessionApproved(mock())

    assertEquals(WALLET, session.address.value)
  }

  @Test
  fun anUpdateOrAnAccountChange_rereadsTheWallet() {
    appKit.account = WALLET
    session.onSessionUpdate(mock())
    assertEquals(WALLET, session.address.value)

    appKit.account = OTHER_WALLET
    session.onSessionEvent(mock<Modal.Model.Event>())

    assertEquals(OTHER_WALLET, session.address.value)
  }

  @Test
  fun aSessionEndedFromTheWallet_clearsTheAddress() {
    appKit.account = WALLET
    session.refresh()

    session.onSessionDelete(mock())

    assertNull(session.address.value)
  }

  @Test
  fun disconnecting_endsTheSessionAndClearsTheAddress() = runTest {
    appKit.account = WALLET
    session.refresh()

    val result = session.disconnect()

    assertTrue(result.isSuccess)
    assertEquals(1, appKit.disconnects)
    assertNull(session.address.value)
  }

  @Test
  fun aFailedDisconnect_keepsTheWallet_andReturnsTheFailure() = runTest {
    val failure = IOException("relay down")
    appKit.account = WALLET
    appKit.disconnectError = failure
    session.refresh()

    val result = session.disconnect()

    assertSame(failure, result.exceptionOrNull())
    assertEquals(WALLET, session.address.value)
  }

  @Test
  fun callbacksThatChangeNoSession_leaveTheAddressAlone() {
    appKit.account = WALLET
    session.refresh()
    // AppKit could report another account here; these callbacks must not read it.
    appKit.account = OTHER_WALLET

    @Suppress("DEPRECATION") session.onSessionEvent(mock<Modal.Model.SessionEvent>())
    session.onSessionRejected(mock())
    session.onSessionExtend(mock())
    session.onSessionRequestResponse(mock())
    session.onProposalExpired(mock())
    session.onRequestExpired(mock())
    session.onConnectionStateChange(mock())
    session.onError(Modal.Model.Error(IOException("relay")))

    assertEquals(WALLET, session.address.value)
  }

  private companion object {
    const val WALLET = "0xB4Fa236625AbF3b98DFe087963593827D16Ec7E7"
    const val OTHER_WALLET = "0x1111111111111111111111111111111111111111"
  }
}
