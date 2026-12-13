// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.wallet.model

import com.google.android.gms.tasks.Tasks
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.Source
import java.net.UnknownHostException
import java.time.LocalDate
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class FirebaseWalletRepositoryTest {

  private val firestore = mock<FirebaseFirestore>()
  private val profile = mock<DocumentReference>()
  private val bookings = mock<CollectionReference>()
  // The funded-booking query per party, renterUid or lenderUid.
  private val fundedAs = mapOf("renterUid" to mock<Query>(), "lenderUid" to mock<Query>())
  // The accepted-USDC-booking query per party.
  private val acceptedUsdcAs = mapOf("renterUid" to mock<Query>(), "lenderUid" to mock<Query>())
  private val repository = FirebaseWalletRepository({ firestore }) { TODAY }

  @Before
  fun setUp() {
    val users = mock<CollectionReference>()
    whenever(firestore.collection("users")).thenReturn(users)
    whenever(users.document(UID)).thenReturn(profile)
    whenever(firestore.collection("bookings")).thenReturn(bookings)
    whenever(profile.update(eq("walletAddress"), any())).thenReturn(Tasks.forResult(null))
    savedWallet(OLD_WALLET)
    for ((party, query) in fundedAs) {
      val byParty = mock<Query>()
      whenever(bookings.whereEqualTo(party, UID)).thenReturn(byParty)
      whenever(byParty.whereEqualTo("payment.state", "FUNDED")).thenReturn(query)
      whenever(query.limit(1)).thenReturn(query)
      funded(party, false)
      val usdc = mock<Query>()
      val accepted = acceptedUsdcAs.getValue(party)
      whenever(byParty.whereEqualTo("paymentMethod", "USDC")).thenReturn(usdc)
      whenever(usdc.whereEqualTo("status", "CONFIRMED")).thenReturn(accepted)
      acceptedUsdc(party)
    }
  }

  @Test
  fun aValidAddress_isSavedOnTheProfile() = runTest {
    assertTrue(repository.saveWalletAddress(UID, WALLET).isSuccess)

    verify(profile).update("walletAddress", WALLET)
  }

  @Test
  fun null_removesTheWallet() = runTest {
    assertTrue(repository.saveWalletAddress(UID, null).isSuccess)

    verify(profile).update("walletAddress", FieldValue.delete())
  }

  @Test
  fun anInvalidAddress_isRefusedBeforeAnyRead() = runTest {
    for (address in listOf("", "0x123", WALLET.drop(2), WALLET + "0", "0x" + "g".repeat(40))) {
      val result = repository.saveWalletAddress(UID, address)

      assertTrue(address, result.exceptionOrNull() is IllegalArgumentException)
    }
    verify(firestore, never()).collection("bookings")
    verify(profile, never()).update(eq("walletAddress"), anyOrNull())
  }

  @Test
  fun aFundedBooking_asRenterOrLender_locksTheWallet() = runTest {
    for (party in fundedAs.keys) {
      fundedAs.keys.forEach { funded(it, it == party) }

      val result = repository.saveWalletAddress(UID, WALLET)

      assertTrue(party, result.exceptionOrNull() is WalletLockedException)
    }
    // Removing it is locked too: the escrow would then pay a wallet no profile names.
    assertTrue(repository.saveWalletAddress(UID, null).exceptionOrNull() is WalletLockedException)
    verify(profile, never()).update(eq("walletAddress"), anyOrNull())
  }

  @Test
  fun anAcceptedUsdcBookingNotSyncedYet_locksTheWallet() = runTest {
    // Deposited, but syncEscrow hasn't marked it FUNDED: the escrow is keyed by this wallet.
    for (party in acceptedUsdcAs.keys) {
      acceptedUsdcAs.keys.forEach { acceptedUsdc(it, if (it == party) listOf(false) else listOf()) }

      val result = repository.saveWalletAddress(UID, WALLET)

      assertTrue(party, result.exceptionOrNull() is WalletLockedException)
    }
    verify(profile, never()).update(eq("walletAddress"), anyOrNull())
  }

  @Test
  fun aFirstWallet_isntLockedByAnAcceptedUsdcBookingNotPaidYet() = runTest {
    // A renter or lender who connects a wallet only once the request is accepted: without saved
    // wallets nobody could have paid, so there is no deposit to protect.
    savedWallet(null)
    for (party in acceptedUsdcAs.keys) {
      acceptedUsdcAs.keys.forEach { acceptedUsdc(it, if (it == party) listOf(false) else listOf()) }

      assertTrue(party, repository.saveWalletAddress(UID, WALLET).isSuccess)
    }
  }

  @Test
  fun savedWalletAddress_readsTheProfileFromTheServer() = runTest {
    assertEquals(OLD_WALLET, repository.savedWalletAddress(UID).getOrNull())

    savedWallet(null)
    assertEquals(null, repository.savedWalletAddress(UID).getOrThrow())

    val offline = UnknownHostException("offline")
    whenever(profile.get(Source.SERVER)).thenReturn(Tasks.forException(offline))
    assertEquals(offline, repository.savedWalletAddress(UID).exceptionOrNull())
  }

  @Test(expected = CancellationException::class)
  fun savedWalletAddress_rethrowsCancellation() = runTest {
    whenever(profile.get(Source.SERVER))
        .thenReturn(Tasks.forException(CancellationException("left")))

    repository.savedWalletAddress(UID)
  }

  @Test
  fun aFirstWallet_isStillLockedByAFundedBooking() = runTest {
    savedWallet(null)
    funded("renterUid", true)

    assertTrue(repository.saveWalletAddress(UID, WALLET).exceptionOrNull() is WalletLockedException)
  }

  @Test
  fun anAcceptedUsdcBookingWhoseDaysArePast_doesntLockTheWallet() = runTest {
    // Never paid and never will be: the renter didn't show up. Today still locks.
    acceptedUsdc("renterUid", listOf(false), days = listOf(TODAY.minusDays(2), TODAY.minusDays(1)))
    assertTrue(repository.saveWalletAddress(UID, WALLET).isSuccess)

    acceptedUsdc("renterUid", listOf(false), days = listOf(TODAY.minusDays(1), TODAY))
    assertTrue(repository.saveWalletAddress(UID, WALLET).exceptionOrNull() is WalletLockedException)
  }

  @Test
  fun anAcceptedUsdcBookingAlreadySettled_doesntLockTheWallet() = runTest {
    // Released or refunded: it has a payment, and isn't funded any more.
    acceptedUsdc("renterUid", listOf(true))

    assertTrue(repository.saveWalletAddress(UID, WALLET).isSuccess)
  }

  @Test
  fun offline_theCheckFails_andNothingIsSaved() = runTest {
    val offline = UnknownHostException("offline")
    whenever(fundedAs.getValue("renterUid").get(Source.SERVER))
        .thenReturn(Tasks.forException(offline))

    val result = repository.saveWalletAddress(UID, WALLET)

    assertEquals(offline, result.exceptionOrNull())
    verify(profile, never()).update(eq("walletAddress"), anyOrNull())
  }

  @Test(expected = CancellationException::class)
  fun cancellation_isRethrown() = runTest {
    whenever(profile.update(eq("walletAddress"), any()))
        .thenReturn(Tasks.forException(CancellationException("left")))

    repository.saveWalletAddress(UID, WALLET)
  }

  @Test
  fun walletAddress_acceptsEveryCase_andOnlyEvmAddresses() {
    assertTrue(WalletAddress.isValid(WALLET))
    assertTrue(WalletAddress.isValid("0xB4Fa236625AbF3b98DFe087963593827D16Ec7E7"))
    assertFalse(WalletAddress.isValid(" $WALLET"))
  }

  private fun funded(party: String, isFunded: Boolean) {
    val snapshot = mock<QuerySnapshot>()
    whenever(snapshot.isEmpty).thenReturn(!isFunded)
    whenever(fundedAs.getValue(party).get(Source.SERVER)).thenReturn(Tasks.forResult(snapshot))
  }

  /** The wallet on the profile, as the server returns it. */
  private fun savedWallet(address: String?) {
    val snapshot = mock<DocumentSnapshot>()
    whenever(snapshot.getString("walletAddress")).thenReturn(address)
    whenever(profile.get(Source.SERVER)).thenReturn(Tasks.forResult(snapshot))
  }

  /** The accepted USDC bookings of [party]: for each, whether it has a payment recorded. */
  private fun acceptedUsdc(
      party: String,
      hasPayment: List<Boolean> = emptyList(),
      days: List<LocalDate> = listOf(TODAY),
  ) {
    val documents = hasPayment.map { paid ->
      mock<DocumentSnapshot>().also {
        whenever(it.contains("payment")).thenReturn(paid)
        whenever(it.get("days")).thenReturn(days.map(LocalDate::toEpochDay))
      }
    }
    val snapshot = mock<QuerySnapshot>()
    whenever(snapshot.documents).thenReturn(documents)
    whenever(acceptedUsdcAs.getValue(party).get(Source.SERVER))
        .thenReturn(Tasks.forResult(snapshot))
  }

  private companion object {
    const val UID = "uid-1"
    val TODAY: LocalDate = LocalDate.of(2026, 12, 8)
    const val WALLET = "0x1111111111111111111111111111111111111111"
    const val OLD_WALLET = "0x2222222222222222222222222222222222222222"
  }
}
