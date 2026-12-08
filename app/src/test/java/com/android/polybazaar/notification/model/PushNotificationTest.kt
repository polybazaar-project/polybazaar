// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.notification.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PushNotificationTest {

  private val message =
      mapOf(
          "type" to "message",
          "recipientUid" to "lender-1",
          "listingId" to "listing-1",
          "renterUid" to "renter-1",
          "senderName" to "Alice",
          "listingTitle" to "Drill",
          "preview" to "Is it still free?",
      )

  private val booking =
      mapOf("bookingId" to "booking-1", "listingId" to "listing-1", "listingTitle" to "Drill")

  private val requested =
      booking +
          mapOf(
              "type" to "booking_requested",
              "recipientUid" to "lender-1",
              "renterName" to "Alice",
          )
  private val confirmed =
      booking + mapOf("type" to "booking_confirmed", "recipientUid" to "renter-1")
  private val declined = booking + mapOf("type" to "booking_declined", "recipientUid" to "renter-1")
  private val cancelled =
      booking +
          mapOf(
              "type" to "booking_cancelled",
              "recipientUid" to "lender-1",
              "wasRequest" to "true",
              "renterUid" to "renter-1",
          )

  private val all = listOf(message, requested, confirmed, declined, cancelled)

  @Test
  fun everyType_isParsed() {
    assertEquals(
        listOf(
            PushNotification.Message(
                "lender-1",
                "listing-1",
                "renter-1",
                "Alice",
                "Drill",
                "Is it still free?",
            ),
            PushNotification.BookingRequested(
                "lender-1",
                "booking-1",
                "listing-1",
                "Drill",
                "Alice",
            ),
            PushNotification.BookingConfirmed("renter-1", "booking-1", "listing-1", "Drill"),
            PushNotification.BookingDeclined("renter-1", "booking-1", "listing-1", "Drill"),
            PushNotification.BookingCancelled(
                "lender-1",
                "booking-1",
                "listing-1",
                "Drill",
                wasRequest = true,
                renterUid = "renter-1",
            ),
        ),
        all.map(PushNotification::parse),
    )
  }

  @Test
  fun aMessage_isTaggedByItsConversation() {
    val parsed = PushNotification.parse(message) as PushNotification.Message

    assertEquals("listing-1_renter-1", parsed.conversationId)
    assertEquals("message:listing-1_renter-1", parsed.tag)
  }

  @Test
  fun aBookingUpdate_isTaggedByItsBooking() {
    for (payload in all - message) {
      assertEquals("booking:booking-1", PushNotification.parse(payload)?.tag)
    }
  }

  @Test
  fun aCancellation_knowsWhichPartyItTells() {
    val toLender = PushNotification.parse(cancelled) as PushNotification.BookingCancelled
    val toRenter =
        PushNotification.parse(cancelled + ("recipientUid" to "renter-1"))
            as PushNotification.BookingCancelled

    assertEquals(false, toLender.toRenter)
    assertEquals(true, toRenter.toRenter)
    assertEquals(
        false,
        (PushNotification.parse(cancelled + ("wasRequest" to "false"))
                as PushNotification.BookingCancelled)
            .wasRequest,
    )
  }

  @Test
  fun blankNamesAndAPhotoPreview_areKept() {
    val parsed =
        PushNotification.parse(
            message + mapOf("senderName" to "", "listingTitle" to "", "preview" to "")
        ) as PushNotification.Message
    val request =
        PushNotification.parse(requested + mapOf("listingTitle" to "", "renterName" to ""))
            as PushNotification.BookingRequested

    assertEquals(listOf("", "", ""), listOf(parsed.senderName, parsed.listingTitle, parsed.preview))
    assertEquals(listOf("", ""), listOf(request.listingTitle, request.renterName))
  }

  @Test
  fun anUnknownOrMissingType_isDropped() {
    assertNull(PushNotification.parse(message + ("type" to "booking_handed_over")))
    assertNull(PushNotification.parse(message - "type"))
  }

  @Test
  fun aPayloadMissingAnyField_isDropped() {
    for (payload in all) {
      for (key in payload.keys) {
        assertNull("${payload["type"]} without $key", PushNotification.parse(payload - key))
      }
    }
  }

  @Test
  fun aBlankId_isDropped() {
    for (key in listOf("recipientUid", "listingId", "renterUid")) {
      assertNull("message with a blank $key", PushNotification.parse(message + (key to " ")))
    }
    for (key in listOf("recipientUid", "bookingId", "listingId", "renterUid")) {
      assertNull("cancel with a blank $key", PushNotification.parse(cancelled + (key to "")))
    }
  }

  @Test
  fun aCancellation_withAnInvalidWasRequest_isDropped() {
    assertNull(PushNotification.parse(cancelled + ("wasRequest" to "yes")))
    assertNull(PushNotification.parse(cancelled + ("wasRequest" to "")))
  }

  @Test
  fun eachType_opensItsScreen() {
    assertEquals(
        listOf(
            NotificationTarget.Conversation("listing-1", "renter-1"),
            NotificationTarget.ReceivedRequests("listing-1"),
            NotificationTarget.RenterBookings,
            NotificationTarget.RenterBookings,
            NotificationTarget.ReceivedRequests("listing-1"),
        ),
        all.map { PushNotification.parse(it)?.target },
    )
    assertEquals(
        NotificationTarget.RenterBookings,
        PushNotification.parse(cancelled + ("recipientUid" to "renter-1"))?.target,
    )
  }

  private val escrowDispute =
      mapOf(
          "type" to "escrow_dispute",
          "recipientUid" to "admin-1",
          "bookingId" to "booking-1",
          "listingId" to "listing-1",
          "reason" to "dispute",
          "amount" to "37.5",
      )

  @Test
  fun anEscrowDispute_isParsedForTheAdmin_withItsOwnTag() {
    val parsed = PushNotification.parse(escrowDispute) as PushNotification.EscrowDispute

    assertEquals(
        PushNotification.EscrowDispute(
            "admin-1",
            "booking-1",
            PushNotification.EscrowDispute.Reason.DISPUTE,
            "37.5",
        ),
        parsed,
    )
    // Apart from the admin's own booking notifications, and a tap just opens the app.
    assertEquals("escrow:booking-1", parsed.tag)
    assertEquals(NotificationTarget.Home, parsed.target)
    val late = PushNotification.parse(escrowDispute + ("reason" to "deadline"))
    assertEquals(
        PushNotification.EscrowDispute.Reason.DEADLINE,
        (late as PushNotification.EscrowDispute).reason,
    )
  }

  @Test
  fun anEscrowDispute_withAnUnknownReasonOrNoBooking_isDropped() {
    assertNull(PushNotification.parse(escrowDispute + ("reason" to "boredom")))
    assertNull(PushNotification.parse(escrowDispute - "reason"))
    assertNull(PushNotification.parse(escrowDispute - "bookingId"))
  }
}
