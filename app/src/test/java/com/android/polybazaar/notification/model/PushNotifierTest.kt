// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.notification.model

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.polybazaar.MainActivity
import com.android.polybazaar.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
class PushNotifierTest {
  private val context = ApplicationProvider.getApplicationContext<Application>()
  private val manager =
      context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

  private var signedIn: String? = LENDER
  private var openConversation: String? = null
  private val notifier = PushNotifier(context, { signedIn }, { openConversation })

  private val message =
      PushNotification.Message(LENDER, "listing-1", RENTER, "Alice", "Drill", "Is it still free?")

  @Before
  fun grantPermission() {
    shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
  }

  /** Each notification, with the title and text it shows. */
  private val copy =
      listOf(
          Triple(message, "Alice", "Is it still free?"),
          Triple(message.copy(preview = ""), "Alice", "Sent a photo"),
          Triple(message.copy(senderName = ""), "New message", "Is it still free?"),
          Triple(
              PushNotification.BookingRequested(LENDER, BOOKING, "listing-1", "Drill", "Alice"),
              "New booking request",
              "Alice wants to book Drill.",
          ),
          Triple(
              PushNotification.BookingRequested(LENDER, BOOKING, "listing-1", "", ""),
              "New booking request",
              "Someone wants to book your listing.",
          ),
          Triple(
              PushNotification.BookingConfirmed(RENTER, BOOKING, "listing-1", "Drill"),
              "Booking accepted",
              "Your request for Drill was accepted.",
          ),
          Triple(
              PushNotification.BookingDeclined(RENTER, BOOKING, "listing-1", "Drill"),
              "Booking declined",
              "Your request for Drill was declined.",
          ),
          Triple(
              PushNotification.BookingDeclined(RENTER, BOOKING, "listing-1", ""),
              "Booking declined",
              "Your request for a listing was declined.",
          ),
          Triple(
              cancelled(recipient = LENDER, wasRequest = false),
              "Booking cancelled",
              "The renter cancelled their booking of Drill.",
          ),
          Triple(
              cancelled(recipient = LENDER, wasRequest = true),
              "Request withdrawn",
              "A request for Drill was withdrawn.",
          ),
          Triple(
              cancelled(recipient = RENTER, wasRequest = false),
              "Booking cancelled",
              "The lender cancelled your booking of Drill.",
          ),
          Triple(
              PushNotification.EscrowDispute(
                  LENDER,
                  BOOKING,
                  PushNotification.EscrowDispute.Reason.DISPUTE,
                  "37.5",
              ),
              "A USDC payment needs your decision",
              "The renter asked for a refund and the lender is satisfied.\nBooking $BOOKING · 37.5 USDC",
          ),
          Triple(
              PushNotification.EscrowDispute(
                  LENDER,
                  BOOKING,
                  PushNotification.EscrowDispute.Reason.DEADLINE,
                  "",
              ),
              "A USDC payment needs your decision",
              "The payment is still in the escrow 3 days after the rental.\nBooking $BOOKING · ? USDC",
          ),
          // The lender's refusal of a request, as an older app version wrote it.
          Triple(
              cancelled(recipient = RENTER, wasRequest = true),
              "Booking declined",
              "Your request for Drill was declined.",
          ),
      )

  @Test
  fun eachNotification_showsItsWordsOnItsChannel() {
    for ((notification, title, text) in copy) {
      manager.cancelAll()
      signedIn = notification.recipientUid

      notifier.show(notification)

      val posted = posted(notification.tag)
      val channel =
          if (notification is PushNotification.Message) PushNotifier.MESSAGES_CHANNEL
          else PushNotifier.BOOKINGS_CHANNEL
      assertEquals("$notification", channel, posted.channelId)
      assertEquals("$notification", title, posted.title)
      assertEquals("$notification", text, posted.text)
    }
  }

  @Test
  fun aMessage_showsItsListingAndCountsAsAMessage() {
    notifier.show(message)

    val posted = posted(message.tag)
    assertEquals("Drill", posted.extras.getString(Notification.EXTRA_SUB_TEXT))
    assertEquals(Notification.CATEGORY_MESSAGE, posted.category)
  }

  @Test
  fun aSecondMessage_replacesTheFirst_butNotAnotherConversations() {
    notifier.show(message)
    notifier.show(message.copy(preview = "Hello?"))
    notifier.show(message.copy(renterUid = "renter-2"))

    assertEquals(2, manager.activeNotifications.size)
    assertEquals("Hello?", posted(message.tag).text)
  }

  @Test
  fun bookingUpdates_replaceEachOther() {
    signedIn = RENTER

    notifier.show(PushNotification.BookingConfirmed(RENTER, BOOKING, "listing-1", "Drill"))
    notifier.show(cancelled(recipient = RENTER, wasRequest = false))

    assertEquals(1, manager.activeNotifications.size)
    assertEquals("Booking cancelled", posted("booking:$BOOKING").title)
  }

  @Test
  fun aNotificationForAnotherUserOrWhileSignedOut_isNotPosted() {
    for (user in listOf("someone-else", null)) {
      signedIn = user

      notifier.show(message)

      assertTrue("signed in as $user", manager.activeNotifications.isEmpty())
    }
  }

  @Test
  fun theLockScreen_showsNoText() {
    notifier.show(message)
    notifier.show(cancelled(recipient = LENDER, wasRequest = false))

    for ((tag, title) in
        listOf(message.tag to "New message", "booking:$BOOKING" to "Booking update")) {
      val posted = posted(tag)
      assertEquals(Notification.VISIBILITY_PRIVATE, posted.visibility)
      assertEquals(title, posted.publicVersion.title)
      assertNull(posted.publicVersion.text)
      assertNull(posted.publicVersion.extras.getString(Notification.EXTRA_SUB_TEXT))
    }
  }

  @Test
  fun bothChannels_existFromAppStart() {
    // Before any notification, so that the user can mute either one in the system's settings.
    assertTrue(manager.activeNotifications.isEmpty())

    assertEquals("Messages", manager.getNotificationChannel(PushNotifier.MESSAGES_CHANNEL).name)
    assertEquals(
        "Booking updates",
        manager.getNotificationChannel(PushNotifier.BOOKINGS_CHANNEL).name,
    )
  }

  @Test
  fun aTap_opensMainActivityWithItsTarget_andDismissesTheNotification() {
    notifier.show(message)

    val posted = posted(message.tag)
    val intent = shadowOf(posted.contentIntent).savedIntent
    assertEquals(MainActivity::class.java.name, intent.component?.className)
    assertEquals(
        NotificationTap(LENDER, NotificationTarget.Conversation("listing-1", RENTER)),
        NotificationTap.from(intent),
    )
    // Reuses a running MainActivity, even under the camera, instead of opening a second one.
    val reuse =
        Intent.FLAG_ACTIVITY_NEW_TASK or
            Intent.FLAG_ACTIVITY_CLEAR_TOP or
            Intent.FLAG_ACTIVITY_SINGLE_TOP
    assertEquals(reuse, intent.flags and reuse)
    assertTrue(posted.flags and Notification.FLAG_AUTO_CANCEL != 0)
  }

  @Test
  fun tapsOfTwoNotifications_keepTheirOwnTargets() {
    notifier.show(message)
    notifier.show(cancelled(recipient = LENDER, wasRequest = false))

    assertEquals(
        listOf(
            NotificationTarget.Conversation("listing-1", RENTER),
            NotificationTarget.ReceivedRequests("listing-1"),
        ),
        listOf(message.tag, "booking:$BOOKING").map {
          NotificationTap.from(shadowOf(posted(it).contentIntent).savedIntent)?.target
        },
    )
  }

  @Test
  fun aMessage_forTheOpenConversation_isNotPosted_butOneForAnotherIs() {
    openConversation = "listing-1_renter-1"

    notifier.show(message)
    assertTrue(manager.activeNotifications.isEmpty())

    notifier.show(message.copy(renterUid = "renter-2"))
    assertEquals(1, manager.activeNotifications.size)
  }

  @Test
  fun aBookingUpdate_isPostedWhileItsConversationIsOpen() {
    openConversation = "listing-1_renter-1"

    notifier.show(cancelled(recipient = LENDER, wasRequest = false))

    assertEquals(1, manager.activeNotifications.size)
  }

  @Test
  fun cancelConversation_removesOnlyThatConversationsNotification() {
    notifier.show(message)
    notifier.show(message.copy(renterUid = "renter-2"))
    notifier.show(cancelled(recipient = LENDER, wasRequest = false))

    PushNotifier.cancelConversation(context, "listing-1_renter-1")

    assertEquals(
        setOf("message:listing-1_renter-2", "booking:$BOOKING"),
        manager.activeNotifications.map { it.tag }.toSet(),
    )
  }

  @Test
  fun cancelAllBut_keepsOnlyThatUsersNotifications_orNoneForNobody() {
    notifier.show(message)
    signedIn = RENTER
    notifier.show(PushNotification.BookingConfirmed(RENTER, BOOKING, "listing-1", "Drill"))

    PushNotifier.cancelAllBut(context, RENTER)
    assertEquals(listOf("booking:$BOOKING"), manager.activeNotifications.map { it.tag })

    PushNotifier.cancelAllBut(context, null)
    assertTrue(manager.activeNotifications.isEmpty())
  }

  @Test
  @Config(sdk = [33])
  fun withoutThePermission_nothingIsPosted() {
    shadowOf(context).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)

    notifier.show(message)

    assertTrue(manager.activeNotifications.isEmpty())
  }

  @Test
  @Config(sdk = [32])
  fun belowAndroid13_isPostedWithoutTheRuntimePermission() {
    shadowOf(context).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)

    notifier.show(message)

    assertEquals(1, manager.activeNotifications.size)
  }

  @Test
  fun anEscrowDispute_namesTheBookingAndTheAmount_forTheResolveScript() {
    signedIn = LENDER
    val dispute =
        PushNotification.EscrowDispute(
            LENDER,
            BOOKING,
            PushNotification.EscrowDispute.Reason.DISPUTE,
            "37.5",
        )

    notifier.show(dispute)
    // In the body, under the reason: the header would cut the id.
    assertEquals(
        context.getString(R.string.notification_escrow_dispute_text) +
            "\nBooking $BOOKING · 37.5 USDC",
        posted("escrow:$BOOKING").text,
    )

    notifier.show(dispute.copy(amount = ""))

    // The second replaces the first: one notification per escrow, "?" for an unknown amount.
    assertTrue(posted("escrow:$BOOKING").text.orEmpty().endsWith("Booking $BOOKING · ? USDC"))
  }

  private fun posted(tag: String): Notification =
      manager.activeNotifications.single { it.tag == tag }.notification

  private val Notification.title
    get() = extras.getCharSequence(NotificationCompat.EXTRA_TITLE)?.toString()

  private val Notification.text
    get() = extras.getCharSequence(NotificationCompat.EXTRA_TEXT)?.toString()

  private fun cancelled(recipient: String, wasRequest: Boolean) =
      PushNotification.BookingCancelled(
          recipient,
          BOOKING,
          "listing-1",
          "Drill",
          wasRequest = wasRequest,
          renterUid = RENTER,
      )

  private companion object {
    const val LENDER = "lender-1"
    const val RENTER = "renter-1"
    const val BOOKING = "booking-1"
  }
}
