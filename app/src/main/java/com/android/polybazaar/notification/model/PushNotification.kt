// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.notification.model

import com.android.polybazaar.chat.model.conversationId

/**
 * A push notification the Cloud Functions in `functions/` sent this device. Each one carries facts,
 * and the app writes the words. A name or title the backend could not read arrives empty.
 */
sealed interface PushNotification {
  /** Who it is for. An offline sign-out can leave a previous user's device registered. */
  val recipientUid: String

  /** Names it on the device, so that the next notification about the same thing replaces it. */
  val tag: String

  /** What a tap opens. */
  val target: NotificationTarget

  /** A new message in a conversation. [preview] is the text's start, empty for a photo. */
  data class Message(
      override val recipientUid: String,
      val listingId: String,
      val renterUid: String,
      val senderName: String,
      val listingTitle: String,
      val preview: String,
  ) : PushNotification {
    val conversationId: String
      get() = conversationId(listingId, renterUid)

    override val tag: String
      get() = messageTag(conversationId)

    override val target: NotificationTarget
      get() = NotificationTarget.Conversation(listingId, renterUid)
  }

  /** A change to the booking [bookingId] of the listing [listingId]. */
  sealed interface Booking : PushNotification {
    val bookingId: String
    val listingId: String
    val listingTitle: String

    override val tag: String
      get() = "booking:$bookingId"
  }

  /** A renter asked the lender for some days. */
  data class BookingRequested(
      override val recipientUid: String,
      override val bookingId: String,
      override val listingId: String,
      override val listingTitle: String,
      val renterName: String,
  ) : Booking {
    override val target: NotificationTarget
      get() = NotificationTarget.ReceivedRequests(listingId)
  }

  /** The lender accepted the renter's request. */
  data class BookingConfirmed(
      override val recipientUid: String,
      override val bookingId: String,
      override val listingId: String,
      override val listingTitle: String,
  ) : Booking {
    override val target: NotificationTarget
      get() = NotificationTarget.RenterBookings
  }

  /** The lender declined the renter's request, alone or by accepting another for the same days. */
  data class BookingDeclined(
      override val recipientUid: String,
      override val bookingId: String,
      override val listingId: String,
      override val listingTitle: String,
  ) : Booking {
    override val target: NotificationTarget
      get() = NotificationTarget.RenterBookings
  }

  /**
   * One party cancelled the booking and the other is told. [wasRequest] says whether the lender had
   * not accepted it yet.
   */
  data class BookingCancelled(
      override val recipientUid: String,
      override val bookingId: String,
      override val listingId: String,
      override val listingTitle: String,
      val wasRequest: Boolean,
      val renterUid: String,
  ) : Booking {
    /** Whether the renter is told, because the lender cancelled. */
    val toRenter: Boolean
      get() = recipientUid == renterUid

    override val target: NotificationTarget
      get() =
          if (toRenter) NotificationTarget.RenterBookings
          else NotificationTarget.ReceivedRequests(listingId)
  }

  /**
   * A USDC escrow needs an admin's decision (#561), sent by `functions/src/adminNotify.js` to the
   * admins only. The admin settles it with `functions/scripts/resolve-dispute.js`, which calls
   * `RentalEscrow.resolve` (`contracts/src/RentalEscrow.sol`).
   *
   * @property reason why it needs them.
   * @property amount the USDC held in the escrow, as the function wrote it, or empty.
   */
  data class EscrowDispute(
      override val recipientUid: String,
      val bookingId: String,
      val reason: Reason,
      val amount: String,
  ) : PushNotification {
    enum class Reason {
      /** The renter asked for a refund and the lender is satisfied. */
      DISPUTE,

      /** Still in the escrow 3 days after the rental: someone didn't answer. */
      DEADLINE,
    }

    // Not "booking:…": an admin may also rent or lend, and this must not replace their own.
    override val tag: String
      get() = "escrow:$bookingId"

    override val target: NotificationTarget
      get() = NotificationTarget.Home
  }

  companion object {
    /** The tag of the notification of the conversation [conversationId]. */
    fun messageTag(conversationId: String) = "message:$conversationId"

    /**
     * Reads an FCM data payload, or returns null for an unknown type or a missing field. The ids
     * must not be blank either, since they name the notification and its target.
     */
    fun parse(data: Map<String, String>): PushNotification? {
      fun id(key: String) = data[key]?.takeIf { it.isNotBlank() }
      val recipientUid = id("recipientUid") ?: return null
      return when (data["type"]) {
        "message" ->
            Message(
                recipientUid = recipientUid,
                listingId = id("listingId") ?: return null,
                renterUid = id("renterUid") ?: return null,
                senderName = data["senderName"] ?: return null,
                listingTitle = data["listingTitle"] ?: return null,
                preview = data["preview"] ?: return null,
            )
        "booking_requested" ->
            BookingRequested(
                recipientUid = recipientUid,
                bookingId = id("bookingId") ?: return null,
                listingId = id("listingId") ?: return null,
                listingTitle = data["listingTitle"] ?: return null,
                renterName = data["renterName"] ?: return null,
            )
        "booking_confirmed" ->
            BookingConfirmed(
                recipientUid = recipientUid,
                bookingId = id("bookingId") ?: return null,
                listingId = id("listingId") ?: return null,
                listingTitle = data["listingTitle"] ?: return null,
            )
        "booking_declined" ->
            BookingDeclined(
                recipientUid = recipientUid,
                bookingId = id("bookingId") ?: return null,
                listingId = id("listingId") ?: return null,
                listingTitle = data["listingTitle"] ?: return null,
            )
        "booking_cancelled" ->
            BookingCancelled(
                recipientUid = recipientUid,
                bookingId = id("bookingId") ?: return null,
                listingId = id("listingId") ?: return null,
                listingTitle = data["listingTitle"] ?: return null,
                wasRequest = data["wasRequest"]?.toBooleanStrictOrNull() ?: return null,
                renterUid = id("renterUid") ?: return null,
            )
        "escrow_dispute" -> escrowDispute(data, recipientUid, id("bookingId") ?: return null)
        else -> null
      }
    }

    /** The admins' notification, read apart to keep [parse] simple. Null for an unknown reason. */
    private fun escrowDispute(
        data: Map<String, String>,
        recipientUid: String,
        bookingId: String,
    ): EscrowDispute? {
      val reason =
          EscrowDispute.Reason.entries.firstOrNull { it.name.lowercase() == data["reason"] }
              ?: return null
      return EscrowDispute(recipientUid, bookingId, reason, data["amount"].orEmpty())
    }
  }
}
