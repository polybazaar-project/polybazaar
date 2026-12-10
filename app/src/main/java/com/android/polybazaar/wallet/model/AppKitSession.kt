// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.wallet.model

import android.annotation.SuppressLint
import android.util.Log
import com.reown.appkit.client.AppKit
import com.reown.appkit.client.Modal
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * The AppKit calls a session needs. AppKit itself in the app (`AppKitWalletConnection`); a fake in
 * tests, since AppKit can't start without its network relay.
 */
interface AppKitClient {

  /** The address of the wallet connected right now, or null. */
  fun connectedAddress(): String?

  /** Ends the WalletConnect session, then calls [onSuccess] or [onError]. */
  fun disconnect(onSuccess: () -> Unit, onError: (Throwable) -> Unit)

  /**
   * Sends the JSON-RPC [method] with its JSON [params] to the wallet, then calls [onSent] with the
   * request's id (the answer comes later to `onSessionRequestResponse`) or [onError].
   */
  fun request(
      method: String,
      params: String,
      onSent: (requestId: Long) -> Unit,
      onError: (Throwable) -> Unit,
  )

  /** Brings the wallet app forward so the user sees the request, when the wallet gave its link. */
  fun openWallet()
}

/**
 * The user's wallet as AppKit's delegate sees it: every session change re-reads the connected
 * account from [client], so [address] always matches AppKit's own session.
 */
// The project logs with android.util.Log everywhere; Timber isn't a dependency.
@SuppressLint("LogNotTimber")
class AppKitSession(private val client: AppKitClient) : WalletConnection, AppKit.ModalDelegate {

  private val _address = MutableStateFlow<String?>(null)
  override val address: StateFlow<String?> = _address.asStateFlow()

  // Requests sent and waiting for the wallet's answer, by request id. Answers come on AppKit's
  // thread, so the map must be thread-safe.
  private val pending = ConcurrentHashMap<Long, CancellableContinuation<Result<String>>>()

  /** Reads the connected account again, e.g. a session left from the last time the app ran. */
  fun refresh() {
    _address.value = client.connectedAddress()
  }

  override suspend fun disconnect(): Result<Unit> = suspendCancellableCoroutine { continuation ->
    client.disconnect(
        onSuccess = {
          _address.value = null
          continuation.resume(Result.success(Unit))
        },
        // The session may still be there, so the address stays and the user can try again.
        onError = { continuation.resume(Result.failure(it)) },
    )
  }

  override suspend fun sendTransaction(call: EvmCall): Result<String> {
    val from = _address.value ?: return Result.failure(NoWalletException())
    return suspendCancellableCoroutine { continuation ->
      client.request(
          method = SEND_TRANSACTION,
          params = transactionParams(from, call),
          onSent = { requestId ->
            pending[requestId] = continuation
            // A caller that gives up (timeout, screen closed) no longer waits for this answer.
            continuation.invokeOnCancellation { pending.remove(requestId) }
            client.openWallet()
          },
          onError = { continuation.resume(Result.failure(it)) },
      )
    }
  }

  override fun onSessionApproved(approvedSession: Modal.Model.ApprovedSession) = refresh()

  override fun onSessionUpdate(updatedSession: Modal.Model.UpdatedSession) = refresh()

  // A wallet can switch account (accountsChanged), which AppKit reports as an event.
  override fun onSessionEvent(sessionEvent: Modal.Model.Event) = refresh()

  // Deprecated by AppKit for the overload above, but still abstract, so it must be implemented.
  // AppKit calls both for the same event: refreshing here too would only repeat the work.
  @Deprecated("Replaced by onSessionEvent(Modal.Model.Event)")
  override fun onSessionEvent(sessionEvent: Modal.Model.SessionEvent) = Unit

  // Ended from the wallet app's side. A request still waiting will never be answered: fail it now
  // as "no wallet", so the user sees at once that the wallet disconnected instead of waiting for
  // the caller's timeout (review of #639).
  override fun onSessionDelete(deletedSession: Modal.Model.DeletedSession) {
    _address.value = null
    val waiting = pending.keys.mapNotNull { pending.remove(it) }
    waiting.forEach { it.resume(Result.failure(NoWalletException())) }
  }

  // The wallet's answer to a sendTransaction: the hash, or why it didn't send. An answer to a
  // request nobody waits for any more (it timed out) is dropped.
  override fun onSessionRequestResponse(response: Modal.Model.SessionRequestResponse) {
    val answer = response.result
    val continuation = pending.remove(answer.id) ?: return
    val result =
        when (answer) {
          is Modal.Model.JsonRpcResponse.JsonRpcResult -> Result.success(answer.result.toString())
          is Modal.Model.JsonRpcResponse.JsonRpcError ->
              Result.failure(WalletRequestException(answer.code, answer.message))
        }
    continuation.resume(result)
  }

  // The callbacks below change nothing the app shows: a rejected or expired proposal leaves no
  // session, and an expired request is answered with an error above or left to the caller's
  // timeout.
  override fun onSessionRejected(rejectedSession: Modal.Model.RejectedSession) = Unit

  override fun onSessionExtend(session: Modal.Model.Session) = Unit

  override fun onProposalExpired(proposal: Modal.Model.ExpiredProposal) = Unit

  override fun onRequestExpired(request: Modal.Model.ExpiredRequest) = Unit

  override fun onConnectionStateChange(state: Modal.Model.ConnectionState) = Unit

  override fun onError(error: Modal.Model.Error) {
    Log.e(TAG, "WalletConnect error", error.throwable)
  }

  private companion object {
    const val TAG = "WalletConnection"
    const val SEND_TRANSACTION = "eth_sendTransaction"

    // eth_sendTransaction's params: one transaction object. Every value is a checked hex string
    // (WalletAddress, EscrowCalls), so nothing needs escaping. Gas is left to the wallet.
    fun transactionParams(from: String, call: EvmCall): String =
        """[{"from":"$from","to":"${call.to}","data":"${call.data}"}]"""
  }
}
