// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.booking.model

/**
 * Where the app finds the USDC escrow (#554): the `RentalEscrow` contract of
 * `contracts/src/RentalEscrow.sol`, deployed on Arc testnet with
 * `contracts/script/DeployRentalEscrow.s.sol`.
 */
object EscrowConfig {
  /**
   * The deployed `RentalEscrow` address, or null until it is deployed and the app can pay into it
   * (the Pay card of #559 sets it). It is public onchain, so it can live in the code.
   */
  val ESCROW_ADDRESS: String? = null

  /**
   * Whether renters may choose USDC. Not before the escrow exists: a USDC booking that can't be
   * paid could never be handed over, since the rules wait for the payment.
   */
  val isUsdcOffered: Boolean
    get() = ESCROW_ADDRESS != null
}
