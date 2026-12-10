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

  /**
   * Asks the connected wallet to send [call] from the user's account, and returns the transaction's
   * hash once the wallet has sent it (#559). The user confirms in their wallet app, which this
   * opens. Fails with [NoWalletException] without a connected wallet, and with
   * [WalletRequestException] when the user refuses or the wallet can't send it.
   *
   * It waits as long as the user takes in their wallet: callers set their own timeout. A sent
   * transaction can still fail onchain; the hash is what `syncEscrow` checks.
   */
  suspend fun sendTransaction(call: EvmCall): Result<String>
}

/** No wallet is connected, so there is nothing to send a transaction from. */
class NoWalletException : IllegalStateException("No wallet is connected")

/**
 * The wallet answered a request with an error: [code] 4001 or 5000 when the user refused, as most
 * wallets do (EIP-1193 and WalletConnect), anything else when the wallet couldn't send it.
 */
class WalletRequestException(val code: Int, message: String) : Exception(message) {

  /** Whether the user refused in their wallet, rather than the wallet failing. */
  val isRefusedByUser: Boolean
    get() = code == USER_REJECTED || code == USER_REJECTED_WALLETCONNECT

  private companion object {
    const val USER_REJECTED = 4001
    const val USER_REJECTED_WALLETCONNECT = 5000
  }
}
