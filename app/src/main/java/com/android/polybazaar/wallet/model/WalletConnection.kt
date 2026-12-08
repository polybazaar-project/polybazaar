// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.wallet.model

import kotlinx.coroutines.flow.StateFlow

/**
 * The user's own wallet, connected through WalletConnect (#558). Kept behind this interface so the
 * wallet screen can be tested without Reown's SDK, which needs a network relay.
 */
interface WalletConnection {

  /** The connected wallet's address, or null when none is connected. */
  val address: StateFlow<String?>

  /** Ends the WalletConnect session, so the app no longer talks to that wallet. */
  suspend fun disconnect(): Result<Unit>
}
