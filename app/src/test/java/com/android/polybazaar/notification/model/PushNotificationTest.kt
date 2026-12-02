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
}
