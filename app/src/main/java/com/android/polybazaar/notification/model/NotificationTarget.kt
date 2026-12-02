// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.notification.model

import android.content.Intent

/**
 * The screen a tapped notification opens. The app has no booking screen, so a booking opens the
 * list holding it.
 */
sealed interface NotificationTarget {
  /** The conversation about [listingId] between [renterUid] and the listing's owner. */
  data class Conversation(val listingId: String, val renterUid: String) : NotificationTarget

  /** The booking requests renters made on [listingId], for its owner. */
  data class ReceivedRequests(val listingId: String) : NotificationTarget

  /** The signed-in renter's bookings. */
  data object RenterBookings : NotificationTarget

  /**
   * The app as the user left it, for a notification without a screen of its own: an admin's escrow
   * dispute (#561), settled with a script rather than in the app.
   */
  data object Home : NotificationTarget
}

/**
 * What a tapped notification opens, and for whom, as its intent to `MainActivity` carries it. The
 * target applies only while [recipientUid] is signed in.
 */
data class NotificationTap(val recipientUid: String, val target: NotificationTarget) {

  /** Writes this tap into [intent]'s extras, and returns [intent]. */
  fun putInto(intent: Intent): Intent =
      intent.putExtra(EXTRA_RECIPIENT_UID, recipientUid).apply {
        when (target) {
          is NotificationTarget.Conversation -> {
            putExtra(EXTRA_TARGET, CONVERSATION)
            putExtra(EXTRA_LISTING_ID, target.listingId)
            putExtra(EXTRA_RENTER_UID, target.renterUid)
          }
          is NotificationTarget.ReceivedRequests -> {
            putExtra(EXTRA_TARGET, RECEIVED_REQUESTS)
            putExtra(EXTRA_LISTING_ID, target.listingId)
          }
          NotificationTarget.RenterBookings -> putExtra(EXTRA_TARGET, RENTER_BOOKINGS)
          // No target extra: from() then reads no tap, and the app opens as from its icon.
          NotificationTarget.Home -> Unit
        }
      }

  companion object {
    internal const val EXTRA_RECIPIENT_UID = "com.android.polybazaar.notification.RECIPIENT_UID"
    internal const val EXTRA_TARGET = "com.android.polybazaar.notification.TARGET"
    internal const val EXTRA_LISTING_ID = "com.android.polybazaar.notification.LISTING_ID"
    internal const val EXTRA_RENTER_UID = "com.android.polybazaar.notification.RENTER_UID"

    private const val CONVERSATION = "conversation"
    private const val RECEIVED_REQUESTS = "received_requests"
    private const val RENTER_BOOKINGS = "renter_bookings"

    /**
     * The tap [intent] carries, or null when it carries none or only part of one, or a blank id.
     * `MainActivity` is exported, so any app can send it these extras.
     */
    fun from(intent: Intent): NotificationTap? {
      fun id(key: String) = intent.getStringExtra(key)?.takeIf { it.isNotBlank() }
      val recipientUid = id(EXTRA_RECIPIENT_UID) ?: return null
      val listingId = id(EXTRA_LISTING_ID)
      val target =
          when (intent.getStringExtra(EXTRA_TARGET)) {
            CONVERSATION ->
                NotificationTarget.Conversation(
                    listingId ?: return null,
                    id(EXTRA_RENTER_UID) ?: return null,
                )
            RECEIVED_REQUESTS -> NotificationTarget.ReceivedRequests(listingId ?: return null)
            RENTER_BOOKINGS -> NotificationTarget.RenterBookings
            else -> return null
          }
      return NotificationTap(recipientUid, target)
    }
  }
}
