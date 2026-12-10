// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.wallet.model

import java.math.BigInteger
import org.bouncycastle.jcajce.provider.digest.Keccak
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * The expected values come from Foundry, from the contract's own ABI: `cast keccak 'booking-1'`,
 * `cast calldata 'approve(address,uint256)' …` and `cast calldata 'deposit(bytes32,address,uint96)'
 * …`.
 */
class EscrowCallsTest {

  @Test
  fun bookingHash_isKeccakOfTheId_likeTheCloudFunction() {
    assertEquals(BOOKING_HASH, EscrowCalls.bookingHash("booking-1"))
    // UTF-8, not the platform charset: ids are random ASCII today, but the hash must not depend
    // on the phone.
    assertEquals(
        "0x1b0509425d89dd3a98b0fd715bc626d0da2444f3f2807812abf3fdd134baaab6",
        EscrowCalls.bookingHash("réservation-é"),
    )
  }

  @Test
  fun selectors_areTheFunctionsSignatures() {
    assertEquals(EscrowCalls.APPROVE_SELECTOR, selector("approve(address,uint256)"))
    assertEquals(EscrowCalls.DEPOSIT_SELECTOR, selector("deposit(bytes32,address,uint96)"))
    assertEquals(EscrowCalls.RELEASE_SELECTOR, selector("release(bytes32)"))
    assertEquals(EscrowCalls.REFUND_SELECTOR, selector("refund(bytes32,address)"))
  }

  @Test
  fun usdcUnits_countsInCents_likeTheCloudFunction() {
    // 25.5 CHF a day for 1 day is 25,500,000 units (6 decimals).
    assertEquals(BigInteger.valueOf(25_500_000), EscrowCalls.usdcUnits(25.5, 1))
    // 0.1 + 0.2 isn't 0.3 in floating point; rounding to cents first keeps the sum exact.
    assertEquals(BigInteger.valueOf(900_000), EscrowCalls.usdcUnits(0.1 + 0.2, 3))
  }

  @Test
  fun approve_matchesCastCalldata() {
    val call = EscrowCalls.approve(USDC, ESCROW, BigInteger.valueOf(25_500_000))

    assertEquals(USDC, call.to)
    assertEquals(
        "0x095ea7b3" +
            "000000000000000000000000c33e832ed8e1afdf157672e84736a58868d8371b" +
            "0000000000000000000000000000000000000000000000000000000001851960",
        call.data,
    )
  }

  @Test
  fun deposit_matchesCastCalldata() {
    val call = EscrowCalls.deposit(ESCROW, "booking-1", LENDER, BigInteger.valueOf(25_500_000))

    assertEquals(ESCROW, call.to)
    assertEquals(
        "0xe87cf25b" +
            BOOKING_HASH.removePrefix("0x") +
            "0000000000000000000000001111111111111111111111111111111111111111" +
            "0000000000000000000000000000000000000000000000000000000001851960",
        call.data,
    )
  }

  @Test
  fun release_matchesCastCalldata() {
    val call = EscrowCalls.release(ESCROW, "booking-1")

    assertEquals(ESCROW, call.to)
    assertEquals("0x67d42a8b" + BOOKING_HASH.removePrefix("0x"), call.data)
  }

  @Test
  fun refund_matchesCastCalldata() {
    val call = EscrowCalls.refund(ESCROW, "booking-1", LENDER)

    assertEquals(ESCROW, call.to)
    assertEquals(
        "0x45b4032c" +
            BOOKING_HASH.removePrefix("0x") +
            "0000000000000000000000001111111111111111111111111111111111111111",
        call.data,
    )
  }

  @Test
  fun aBadAddressOrAmount_isRefusedBeforeReachingTheWallet() {
    assertThrows(IllegalArgumentException::class.java) {
      EscrowCalls.deposit(ESCROW, "booking-1", "0x1234", BigInteger.ONE)
    }
    assertThrows(IllegalArgumentException::class.java) {
      EscrowCalls.approve(USDC, ESCROW, BigInteger.ZERO)
    }
    assertThrows(IllegalArgumentException::class.java) {
      EscrowCalls.refund(ESCROW, "booking-1", "not an address")
    }
    // One more than the escrow's uint96 can hold.
    assertThrows(IllegalArgumentException::class.java) {
      EscrowCalls.approve(USDC, ESCROW, BigInteger.ONE.shiftLeft(96))
    }
  }

  private fun selector(signature: String): String =
      Keccak.Digest256().digest(signature.toByteArray()).take(4).joinToString("") {
        "%02x".format(it)
      }

  private companion object {
    const val USDC = "0x3600000000000000000000000000000000000000"
    const val ESCROW = "0xc33E832Ed8e1aFdF157672E84736A58868d8371B"
    const val LENDER = "0x1111111111111111111111111111111111111111"
    const val BOOKING_HASH = "0x53e4ead7d357eea385ec8a63f36b95541bb7ce6b12b105f93e5d3d5017b0d323"
  }
}
