// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.booking.model

/**
 * Where the app finds the USDC escrow (#554): the `RentalEscrow` contract of
 * `contracts/src/RentalEscrow.sol`, deployed on Arc testnet with
 * `contracts/script/DeployRentalEscrow.s.sol`.
 */
object EscrowConfig {
  /**
   * The deployed `RentalEscrow` on Arc testnet, as recorded in `contracts/README.md`. It is public
   * onchain, so it can live in the code. A redeploy changes it there and here.
   */
  const val ESCROW_ADDRESS = "0xc33E832Ed8e1aFdF157672E84736A58868d8371B"

  /**
   * USDC's ERC-20 interface on Arc testnet, the `token` the escrow was deployed with
   * (`RentalEscrow.token()`). It has 6 decimals, like `EscrowCalls.usdcUnits` counts.
   */
  const val USDC_ADDRESS = "0x3600000000000000000000000000000000000000"

  /**
   * Arc testnet's public JSON-RPC: the wallet connection's chain, and where the app reads the
   * receipts of the transactions the wallet sent.
   */
  const val ARC_RPC_URL = "https://rpc.testnet.arc.io"

  /**
   * Whether renters may choose USDC. Not until they can pay into the escrow from the app (#559): a
   * USDC booking that can't be paid could never be handed over, since the rules wait for the
   * payment. How the app reaches the user's wallet is still to be decided by the team.
   */
  const val IS_USDC_OFFERED = false
}
