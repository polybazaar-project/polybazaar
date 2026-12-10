// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.booking.model

import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.model.toAppError
import com.google.android.gms.tasks.Tasks
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import com.google.firebase.functions.HttpsCallableReference
import com.google.firebase.functions.HttpsCallableResult
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

class FirebaseEscrowSyncRepositoryTest {

  private val callable = mock<HttpsCallableReference>()
  private val functions =
      mock<FirebaseFunctions> { on { getHttpsCallable("syncEscrow") } doReturn callable }
  private val repository = FirebaseEscrowSyncRepository(functions)

  private fun answer(data: Any?) {
    val result = mock<HttpsCallableResult> { on { getData() } doReturn data }
    whenever(callable.call(any())).thenReturn(Tasks.forResult(result))
  }

  @Test
  fun afterATransaction_sendsTheBookingAndTheHash_andReturnsThePayment() = runTest {
    answer(mapOf("state" to "FUNDED", "amount" to 25.5, "txHash" to "0xabc"))

    val payment = repository.sync("booking-1", "0xabc").getOrThrow()

    assertEquals(EscrowPayment(EscrowState.FUNDED, 25.5, "0xabc"), payment)
    val sent = argumentCaptor<Any>()
    verify(callable).call(sent.capture())
    assertEquals(mapOf("bookingId" to "booking-1", "txHash" to "0xabc"), sent.firstValue)
  }

  @Test
  fun aRefresh_sendsNoHash() = runTest {
    // A whole amount comes back as an Integer.
    answer(mapOf("state" to "RELEASED", "amount" to 45, "txHash" to "0xdef"))

    val payment = repository.sync("booking-1", txHash = null).getOrThrow()

    assertEquals(EscrowPayment(EscrowState.RELEASED, 45.0, "0xdef"), payment)
    val sent = argumentCaptor<Any>()
    verify(callable).call(sent.capture())
    assertEquals(mapOf("bookingId" to "booking-1"), sent.firstValue)
  }

  @Test
  fun aRefreshThatNeverSawTheTransaction_stillReturnsTheFundedEscrow() = runTest {
    // escrowSync.js answers txHash null when no hash was ever stored: the escrow is still funded.
    answer(mapOf("state" to "FUNDED", "amount" to 25, "txHash" to null))

    val payment = repository.sync("booking-1", txHash = null).getOrThrow()

    assertEquals(EscrowPayment(EscrowState.FUNDED, 25.0, null), payment)
  }

  @Test
  fun beforeAnyDeposit_thereIsNoPayment() = runTest {
    answer(mapOf("state" to "NONE"))

    assertNull(repository.sync("booking-1", "0xabc").getOrThrow())
  }

  @Test
  fun aFailure_isReturned_withItsAppError() = runTest {
    // Firebase keeps the exception's constructor internal, so its code is stubbed.
    val offline =
        mock<FirebaseFunctionsException> {
          on { code } doReturn FirebaseFunctionsException.Code.UNAVAILABLE
        }
    whenever(callable.call(any())).thenReturn(Tasks.forException(offline))

    val failure = repository.sync("booking-1", "0xabc").exceptionOrNull()

    assertSame(offline, failure)
    assertEquals(AppError.NETWORK, failure!!.toAppError())
  }
}
