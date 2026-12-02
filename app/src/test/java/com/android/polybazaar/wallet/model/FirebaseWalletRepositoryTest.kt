// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.wallet.model

import com.google.android.gms.tasks.Tasks
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.Source
import java.net.UnknownHostException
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
  private val repository = FirebaseWalletRepository(firestore)

  @Before
  fun setUp() {
    val users = mock<CollectionReference>()
    whenever(firestore.collection("users")).thenReturn(users)
    whenever(users.document(UID)).thenReturn(profile)
    whenever(firestore.collection("bookings")).thenReturn(bookings)
    whenever(profile.update(eq("walletAddress"), any())).thenReturn(Tasks.forResult(null))
    for ((party, query) in fundedAs) {
      val byParty = mock<Query>()
      whenever(bookings.whereEqualTo(party, UID)).thenReturn(byParty)
      whenever(byParty.whereEqualTo("payment.state", "FUNDED")).thenReturn(query)
      whenever(query.limit(1)).thenReturn(query)
      funded(party, false)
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

  private companion object {
    const val UID = "uid-1"
    const val WALLET = "0x1111111111111111111111111111111111111111"
  }
}
