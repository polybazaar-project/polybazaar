// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.wallet.model

import android.annotation.SuppressLint
import android.util.Log
import com.reown.appkit.client.AppKit
import com.reown.appkit.client.Modal
import kotlin.coroutines.resume
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * The two AppKit calls a session needs. AppKit itself in the app (`AppKitWalletConnection`); a fake
 * in tests, since AppKit can't start without its network relay.
 */
interface AppKitClient {

  /** The address of the wallet connected right now, or null. */
  fun connectedAddress(): String?

  /** Ends the WalletConnect session, then calls [onSuccess] or [onError]. */
  fun disconnect(onSuccess: () -> Unit, onError: (Throwable) -> Unit)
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

  override fun onSessionApproved(approvedSession: Modal.Model.ApprovedSession) = refresh()

  override fun onSessionUpdate(updatedSession: Modal.Model.UpdatedSession) = refresh()

  // A wallet can switch account (accountsChanged), which AppKit reports as an event.
  override fun onSessionEvent(sessionEvent: Modal.Model.Event) = refresh()

  // Deprecated by AppKit for the overload above, but still abstract, so it must be implemented.
  // AppKit calls both for the same event: refreshing here too would only repeat the work.
  @Deprecated("Replaced by onSessionEvent(Modal.Model.Event)")
  override fun onSessionEvent(sessionEvent: Modal.Model.SessionEvent) = Unit

  // Ended from the wallet app's side.
  override fun onSessionDelete(deletedSession: Modal.Model.DeletedSession) {
    _address.value = null
  }

  // The callbacks below change nothing the app shows: a rejected or expired proposal leaves no
  // session, and transaction answers come with the payment (#559).
  override fun onSessionRejected(rejectedSession: Modal.Model.RejectedSession) = Unit

  override fun onSessionExtend(session: Modal.Model.Session) = Unit

  override fun onSessionRequestResponse(response: Modal.Model.SessionRequestResponse) = Unit

  override fun onProposalExpired(proposal: Modal.Model.ExpiredProposal) = Unit

  override fun onRequestExpired(request: Modal.Model.ExpiredRequest) = Unit

  override fun onConnectionStateChange(state: Modal.Model.ConnectionState) = Unit

  override fun onError(error: Modal.Model.Error) {
    Log.e(TAG, "WalletConnect error", error.throwable)
  }

  private companion object {
    const val TAG = "WalletConnection"
  }
}
