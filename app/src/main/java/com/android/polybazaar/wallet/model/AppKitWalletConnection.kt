// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.wallet.model

import android.annotation.SuppressLint
import android.app.Application
import android.content.Intent
import android.util.Log
import androidx.core.net.toUri
import com.android.polybazaar.BuildConfig
import com.android.polybazaar.booking.model.EscrowConfig
import com.reown.android.Core
import com.reown.android.CoreClient
import com.reown.android.relay.ConnectionType
import com.reown.appkit.client.AppKit
import com.reown.appkit.client.Modal
import com.reown.appkit.client.models.Session
import com.reown.appkit.client.models.request.Request
import com.reown.appkit.client.models.request.SentRequestResult
import java.util.concurrent.atomic.AtomicBoolean

/** The real AppKit, for [AppKitSession]. */
private object AppKitSdk : AppKitClient {
  override fun connectedAddress(): String? = AppKit.getAccount()?.address

  override fun disconnect(onSuccess: () -> Unit, onError: (Throwable) -> Unit) =
      AppKit.disconnect(onSuccess = onSuccess, onError = onError)

  override fun request(
      method: String,
      params: String,
      onSent: (requestId: Long) -> Unit,
      onError: (Throwable) -> Unit,
  ) =
      AppKit.request(
          request = Request(method = method, params = params),
          onSuccess = { sent ->
            // Coinbase's SDK answers differently; it is turned off (initialize), so every request
            // goes through WalletConnect and has an id.
            if (sent is SentRequestResult.WalletConnect) onSent(sent.requestId)
            else onError(IllegalStateException("Not a WalletConnect request"))
          },
          onError = onError,
      )

  override fun openWallet() {
    val link = (AppKit.getSession() as? Session.WalletConnectSession)?.redirect ?: return
    val context = application ?: return
    val intent = Intent(Intent.ACTION_VIEW, link.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    // A wallet that gave a link it can't open: the user switches to it by hand.
    runCatching { context.startActivity(intent) }
  }

  // Set by AppKitWalletConnection.initialize, to open the wallet app from outside an activity.
  var application: Application? = null
}

private val session = AppKitSession(AppKitSdk)

/**
 * A [WalletConnection] through Reown AppKit (WalletConnect), on Arc testnet.
 *
 * AppKit keeps one session for the whole app and calls a single delegate, so this is an object. The
 * session logic is in [AppKitSession], which is tested; this object only starts AppKit, which needs
 * the network relay and native libraries and so can't run in tests (excluded from coverage in
 * `app/build.gradle.kts`).
 *
 * [initialize] is called when the wallet screen first opens rather than at app start: WalletConnect
 * then opens its relay only for users who use USDC, and never in tests.
 */
// The project logs with android.util.Log everywhere; Timber isn't a dependency.
@SuppressLint("LogNotTimber")
object AppKitWalletConnection : WalletConnection by session {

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
          rpcUrl = EscrowConfig.ARC_RPC_URL,
          blockExplorerUrl = "https://explorer.testnet.arc.io",
      )

  // Set while starting or started, and cleared when a start fails (offline, relay down) so the
  // next open tries again. Atomic: AppKit's callbacks may come from another thread.
  private val started = AtomicBoolean(false)

  /**
   * Starts WalletConnect once, then reads the wallet a previous session left connected. After a
   * failed start, the next call tries again.
   */
  fun initialize(application: Application) {
    if (!started.compareAndSet(false, true)) return
    AppKitSdk.application = application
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
        onError = {
          Log.e(TAG, "WalletConnect failed to start", it.throwable)
          started.set(false)
        },
    )
    // Coinbase's own SDK needs the activity registered; WalletConnect covers its wallet too.
    AppKit.initialize(
        init =
            Modal.Params.Init(core = CoreClient, coinbaseEnabled = false, enableAnalytics = false),
        onSuccess = {
          AppKit.setChains(listOf(arcTestnet))
          AppKit.setDelegate(session)
          session.refresh()
        },
        onError = {
          Log.e(TAG, "AppKit failed to start", it.throwable)
          started.set(false)
        },
    )
  }
}
