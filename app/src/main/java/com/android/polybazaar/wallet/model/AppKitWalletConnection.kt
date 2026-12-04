// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.wallet.model

import android.app.Application
import android.util.Log
import com.android.polybazaar.BuildConfig
import com.reown.android.Core
import com.reown.android.CoreClient
import com.reown.android.relay.ConnectionType
import com.reown.appkit.client.AppKit
import com.reown.appkit.client.Modal
import kotlin.coroutines.resume
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * A [WalletConnection] through Reown AppKit (WalletConnect), on Arc testnet.
 *
 * AppKit keeps one session for the whole app and calls a single delegate, so this is an object.
 * [initialize] is called when the wallet screen first opens rather than at app start: WalletConnect
 * then opens its relay only for users who use USDC, and never in tests.
 */
object AppKitWalletConnection : WalletConnection, AppKit.ModalDelegate {

  private const val TAG = "WalletConnection"

  /** Where the wallet app sends the user back; matches the intent filter in the manifest. */
  private const val REDIRECT = "polybazaar-wc://request"

  /**
   * Arc testnet, where `RentalEscrow` is deployed (`contracts/README.md`). USDC is its gas token,
   * with 18 decimals natively (the escrow uses its 6-decimal ERC-20 interface).
   */
  val arcTestnet =
      Modal.Model.Chain(
          chainName = "Arc Testnet",
          chainNamespace = "eip155",
          chainReference = "5042002",
          // eth_sendTransaction pays into the escrow (#559). personal_sign is optional: some
          // wallets ask for it to confirm the account.
          requiredMethods = listOf("eth_sendTransaction"),
          optionalMethods = listOf("personal_sign"),
          events = listOf("chainChanged", "accountsChanged"),
          token = Modal.Model.Token(name = "USDC", symbol = "USDC", decimal = 18),
          rpcUrl = "https://rpc.testnet.arc.io",
          blockExplorerUrl = "https://explorer.testnet.arc.io",
      )

  private val _address = MutableStateFlow<String?>(null)
  override val address: StateFlow<String?> = _address.asStateFlow()

  // Main thread only (the screen calls it), so a plain flag is enough.
  private var initialized = false

  /** Starts WalletConnect once, then reads the wallet a previous session left connected. */
  fun initialize(application: Application) {
    if (initialized) return
    initialized = true
    val metadata =
        Core.Model.AppMetaData(
            name = "PolyBazaar",
            description = "Rent tools between EPFL students",
            url = "https://polybazaar-63962.web.app",
            icons = emptyList(),
            redirect = REDIRECT,
        )
    CoreClient.initialize(
        application = application,
        projectId = BuildConfig.REOWN_PROJECT_ID,
        metaData = metadata,
        connectionType = ConnectionType.AUTOMATIC,
        onError = { Log.e(TAG, "WalletConnect failed to start", it.throwable) },
    )
    // Coinbase's own SDK needs the activity registered; WalletConnect covers its wallet too.
    AppKit.initialize(
        init =
            Modal.Params.Init(core = CoreClient, coinbaseEnabled = false, enableAnalytics = false),
        onSuccess = {
          AppKit.setChains(listOf(arcTestnet))
          AppKit.setDelegate(this)
          refresh()
        },
        onError = { Log.e(TAG, "AppKit failed to start", it.throwable) },
    )
  }

  override suspend fun disconnect(): Result<Unit> = suspendCancellableCoroutine { continuation ->
    AppKit.disconnect(
        onSuccess = {
          _address.value = null
          continuation.resume(Result.success(Unit))
        },
        onError = { continuation.resume(Result.failure(it)) },
    )
  }

  // The session's account is the source of truth; every session change re-reads it.
  private fun refresh() {
    _address.value = AppKit.getAccount()?.address
  }

  override fun onSessionApproved(approvedSession: Modal.Model.ApprovedSession) = refresh()

  override fun onSessionUpdate(updatedSession: Modal.Model.UpdatedSession) = refresh()

  override fun onSessionDelete(deletedSession: Modal.Model.DeletedSession) {
    _address.value = null
  }

  override fun onSessionRejected(rejectedSession: Modal.Model.RejectedSession) = Unit

  override fun onSessionEvent(sessionEvent: Modal.Model.SessionEvent) = refresh()

  override fun onSessionExtend(session: Modal.Model.Session) = Unit

  override fun onSessionRequestResponse(response: Modal.Model.SessionRequestResponse) = Unit

  override fun onProposalExpired(proposal: Modal.Model.ExpiredProposal) = Unit

  override fun onRequestExpired(request: Modal.Model.ExpiredRequest) = Unit

  override fun onConnectionStateChange(state: Modal.Model.ConnectionState) = Unit

  override fun onError(error: Modal.Model.Error) {
    Log.e(TAG, "WalletConnect error", error.throwable)
  }
}
