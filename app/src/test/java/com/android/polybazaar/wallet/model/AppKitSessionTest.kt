// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.wallet.model

import com.reown.appkit.client.Modal
import com.reown.appkit.client.Modal.Model.JsonRpcResponse.JsonRpcError
import com.reown.appkit.client.Modal.Model.JsonRpcResponse.JsonRpcResult
import java.io.IOException
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.mock

class AppKitSessionTest {

  /**
   * AppKit for tests: [account] is the connected wallet, [disconnectError] fails a disconnect.
   * Requests get ids from 1 and are recorded in [requests]; [requestError] fails the next one.
   */
  private class FakeAppKit : AppKitClient {
    var account: String? = null
    var disconnectError: Throwable? = null
    var disconnects = 0
    var requestError: Throwable? = null
    val requests = mutableListOf<Pair<String, String>>()
    var walletOpens = 0

    override fun request(
        method: String,
        params: String,
        onSent: (requestId: Long) -> Unit,
        onError: (Throwable) -> Unit,
    ) {
      requestError?.let {
        onError(it)
        return
      }
      requests += method to params
      onSent(requests.size.toLong())
    }

    override fun openWallet() {
      walletOpens++
    }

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
  fun aSessionEndedWhileARequestWaits_failsItAtOnce_asNoWallet() = runTest {
    connect()
    val answer = async { session.sendTransaction(CALL) }
    runCurrent()

    session.onSessionDelete(mock())

    assertTrue(answer.await().exceptionOrNull() is NoWalletException)
    // A late answer from the wallet finds nobody waiting.
    session.onSessionRequestResponse(response(JsonRpcResult(1, "0xlate")))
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
  fun sendingATransaction_opensTheWallet_andReturnsItsHash() = runTest {
    connect()

    val answer = async { session.sendTransaction(CALL) }
    runCurrent()
    assertEquals(
        listOf(
            "eth_sendTransaction" to
                """[{"from":"$WALLET","to":"${CALL.to}","data":"${CALL.data}"}]"""
        ),
        appKit.requests,
    )
    assertEquals(1, appKit.walletOpens)
    session.onSessionRequestResponse(response(JsonRpcResult(1, "0xabc")))

    assertEquals("0xabc", answer.await().getOrThrow())
  }

  @Test
  fun aRefusalInTheWallet_isAFailureThatSaysSo() = runTest {
    connect()

    val answer = async { session.sendTransaction(CALL) }
    runCurrent()
    session.onSessionRequestResponse(response(JsonRpcError(1, 4001, "User rejected")))

    val failure = answer.await().exceptionOrNull() as WalletRequestException
    assertTrue(failure.isRefusedByUser)
  }

  @Test
  fun aWalletError_isAFailureThatIsntARefusal() = runTest {
    connect()

    val answer = async { session.sendTransaction(CALL) }
    runCurrent()
    session.onSessionRequestResponse(response(JsonRpcError(1, -32000, "insufficient funds")))

    val failure = answer.await().exceptionOrNull() as WalletRequestException
    assertFalse(failure.isRefusedByUser)
    assertEquals(-32000, failure.code)
  }

  @Test
  fun withoutAWallet_orWhenTheRequestCantBeSent_nothingWaits() = runTest {
    assertTrue(session.sendTransaction(CALL).exceptionOrNull() is NoWalletException)

    connect()
    appKit.requestError = IOException("relay down")

    assertTrue(session.sendTransaction(CALL).exceptionOrNull() is IOException)
    assertEquals(0, appKit.walletOpens)
  }

  @Test
  fun answersAreMatchedToTheirRequest_andALateOneIsDropped() = runTest {
    connect()
    val abandoned = async { session.sendTransaction(CALL) }
    runCurrent()
    abandoned.cancel()
    val second = async { session.sendTransaction(CALL) }
    runCurrent()

    // The first request's answer arrives after its caller gave up: nobody gets it.
    session.onSessionRequestResponse(response(JsonRpcResult(1, "0xlate")))
    session.onSessionRequestResponse(response(JsonRpcResult(2, "0xsecond")))

    assertEquals("0xsecond", second.await().getOrThrow())
  }

  @Test
  fun refusalCodes_followEip1193AndWalletConnect() {
    assertTrue(WalletRequestException(4001, "").isRefusedByUser)
    assertTrue(WalletRequestException(5000, "").isRefusedByUser)
    assertFalse(WalletRequestException(4100, "").isRefusedByUser)
  }

  private fun connect() {
    appKit.account = WALLET
    session.refresh()
  }

  private fun response(result: Modal.Model.JsonRpcResponse) =
      Modal.Model.SessionRequestResponse(
          topic = "topic",
          chainId = "eip155:5042002",
          method = "eth_sendTransaction",
          result = result,
      )

  @Test
  fun callbacksThatChangeNoSession_leaveTheAddressAlone() {
    appKit.account = WALLET
    session.refresh()
    // AppKit could report another account here; these callbacks must not read it.
    appKit.account = OTHER_WALLET

    @Suppress("DEPRECATION") session.onSessionEvent(mock<Modal.Model.SessionEvent>())
    session.onSessionRejected(mock())
    session.onSessionExtend(mock())
    // An answer to a request nobody sent.
    session.onSessionRequestResponse(response(JsonRpcResult(99, "0xunknown")))
    session.onProposalExpired(mock())
    session.onRequestExpired(mock())
    session.onConnectionStateChange(mock())
    session.onError(Modal.Model.Error(IOException("relay")))

    assertEquals(WALLET, session.address.value)
  }

  private companion object {
    const val WALLET = "0xB4Fa236625AbF3b98DFe087963593827D16Ec7E7"
    const val OTHER_WALLET = "0x1111111111111111111111111111111111111111"
    val CALL = EvmCall(to = "0xc33E832Ed8e1aFdF157672E84736A58868d8371B", data = "0xe87cf25b")
  }
}
