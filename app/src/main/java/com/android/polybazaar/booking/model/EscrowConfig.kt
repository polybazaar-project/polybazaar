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
   * Whether renters may choose USDC. On since they can pay into the escrow (#559) and settle it
   * (#560) from the app: a USDC booking that couldn't be paid could never be handed over, since the
   * rules wait for the payment.
   */
  const val IS_USDC_OFFERED = true
}
