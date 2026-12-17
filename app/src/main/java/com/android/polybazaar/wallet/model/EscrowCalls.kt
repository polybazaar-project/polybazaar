// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.wallet.model

import java.math.BigInteger
import kotlin.math.roundToLong
import org.bouncycastle.jcajce.provider.digest.Keccak

/**
 * A contract call for the user's wallet to send: the contract's address and the ABI-encoded call.
 *
 * @property to the contract called, `0x` and 40 hex digits.
 * @property data the function selector then its arguments, `0x` and hex digits.
 */
data class EvmCall(val to: String, val data: String)

/**
 * The calls the users' wallets send to `RentalEscrow` (`contracts/src/RentalEscrow.sol`): USDC's
 * `approve`, then `RentalEscrow.deposit` to pay a booking (#559), and `release` or `refund` to
 * settle it (#560).
 *
 * Encoded by hand: both functions only take fixed-size arguments, each padded to one 32-byte word
 * after the 4-byte selector, which doesn't need a web3 library. `EscrowCallsTest` checks every
 * encoding against Foundry's `cast calldata`.
 */
object EscrowCalls {

  /** `approve(address,uint256)`: the first 4 bytes of the signature's keccak256. */
  internal const val APPROVE_SELECTOR = "095ea7b3"

  /** `deposit(bytes32,address,uint96)`, `RentalEscrow.deposit`. */
  internal const val DEPOSIT_SELECTOR = "e87cf25b"

  /** `release(bytes32)`, `RentalEscrow.release`. */
  internal const val RELEASE_SELECTOR = "67d42a8b"

  /** `refund(bytes32,address)`, `RentalEscrow.refund`. */
  internal const val REFUND_SELECTOR = "45b4032c"

  // USDC has 6 decimals: 1 USDC is 1,000,000 units, so a cent is 10,000.
  private const val UNITS_PER_CENT = 10_000L

  // The escrow stores amounts as uint96 (RentalEscrow.Escrow.amount).
  private val MAX_UINT96 = BigInteger.ONE.shiftLeft(96) - BigInteger.ONE

  /**
   * `RentalEscrow`'s `bookingId` for a Firestore booking: keccak256 of the id's UTF-8 bytes, as
   * `bookingHash` in `functions/src/escrow.js`, so `syncEscrow` finds the same escrow.
   */
  fun bookingHash(bookingId: String): String =
      "0x" + Keccak.Digest256().digest(bookingId.toByteArray(Charsets.UTF_8)).toHex()

  /**
   * What the renter pays in USDC units: [price] rounded to cents, times [units] (days, or hours for
   * a service: `Booking.billedUnits`). The same sum as `expectedAmount` in
   * `functions/src/escrow.js`, which refuses an escrow that holds any other amount; counting in
   * cents keeps a price like 25.5 from drifting in floating point.
   */
  fun usdcUnits(price: Double, units: Int): BigInteger =
      BigInteger.valueOf((price * 100).roundToLong()) *
          BigInteger.valueOf(units.toLong()) *
          BigInteger.valueOf(UNITS_PER_CENT)

  /** USDC's `approve(escrow, amount)` on [token]: lets `RentalEscrow.deposit` pull [amount]. */
  fun approve(token: String, escrow: String, amount: BigInteger): EvmCall =
      EvmCall(to = token, data = "0x$APPROVE_SELECTOR" + addressWord(escrow) + amountWord(amount))

  /**
   * `RentalEscrow.deposit(bookingId, lender, amount)` on [escrow]: the renter's wallet, the sender,
   * pays [amount] for [bookingId], to be released to [lender].
   */
  fun deposit(escrow: String, bookingId: String, lender: String, amount: BigInteger): EvmCall =
      EvmCall(
          to = escrow,
          data =
              "0x$DEPOSIT_SELECTOR" +
                  bookingHash(bookingId).removePrefix("0x") +
                  addressWord(lender) +
                  amountWord(amount),
      )

  /**
   * `RentalEscrow.release(bookingId)` on [escrow]: the renter's "Satisfied" (#560). The sender must
   * be the renter who paid: the escrow is found by the booking and the sender.
   */
  fun release(escrow: String, bookingId: String): EvmCall =
      EvmCall(to = escrow, data = "0x$RELEASE_SELECTOR" + bookingHash(bookingId).removePrefix("0x"))

  /**
   * `RentalEscrow.refund(bookingId, renter)` on [escrow]: the lender's "Refund" (#560), paying back
   * the [renter] who paid. The sender must be the escrow's lender.
   */
  fun refund(escrow: String, bookingId: String, renter: String): EvmCall =
      EvmCall(
          to = escrow,
          data =
              "0x$REFUND_SELECTOR" +
                  bookingHash(bookingId).removePrefix("0x") +
                  addressWord(renter),
      )

  // An address is 20 bytes, left-padded with zeros to a word. Lowercase: the checksum's case
  // isn't part of the value.
  private fun addressWord(address: String): String {
    require(WalletAddress.isValid(address)) { "Not an address: $address" }
    return address.removePrefix("0x").lowercase().padStart(WORD_HEX, '0')
  }

  // The escrow refuses 0 (ZeroAmount) and stores at most a uint96; checking here gives a clear
  // error instead of a transaction the wallet would send and the chain would revert.
  private fun amountWord(amount: BigInteger): String {
    require(amount.signum() > 0 && amount <= MAX_UINT96) { "Amount out of range: $amount" }
    return amount.toString(16).padStart(WORD_HEX, '0')
  }

  private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

  // 32 bytes, two hex digits each.
  private const val WORD_HEX = 64
}
