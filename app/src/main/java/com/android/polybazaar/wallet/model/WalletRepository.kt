// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.wallet.model

/**
 * Saves the wallet a user pays and is paid with in USDC (#558), on their profile as
 * `users/{uid}.walletAddress`. The renter's app reads the lender's to deposit into
 * `RentalEscrow.deposit`, and `functions/src/escrow.js` checks both against the escrow.
 */
interface WalletRepository {

  /**
   * Saves [address] as [uid]'s wallet, or removes it when null.
   *
   * Fails with [IllegalArgumentException] for an address that isn't one ([WalletAddress.isValid]),
   * and with [WalletLockedException] while one of their bookings holds USDC in the escrow.
   */
  suspend fun saveWalletAddress(uid: String, address: String?): Result<Unit>

  /**
   * [uid]'s saved wallet, or null when they have none, read from the server. Paying reads both
   * wallets here rather than from a cached profile: a deposit names wallets that `syncEscrow` then
   * checks against the saved ones, so a stale copy would leave money it can't match (review
   * of #721). Fails offline.
   */
  suspend fun savedWalletAddress(uid: String): Result<String?>
}

/** A booking of the user still holds USDC in the escrow, so their wallet can't change yet. */
class WalletLockedException : IllegalStateException("A booking's USDC is still in the escrow")

/** What a wallet address must look like before it is saved. */
object WalletAddress {
  // An EVM address: 0x then 20 bytes in hex. Mixed case is only a checksum, so any case passes.
  private val PATTERN = Regex("^0x[0-9a-fA-F]{40}$")

  /** True when [address] is an EVM address, the only kind the escrow on Arc can pay. */
  fun isValid(address: String): Boolean = PATTERN.matches(address)
}
