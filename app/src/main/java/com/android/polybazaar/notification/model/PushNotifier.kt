// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.notification.model

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.annotation.StringRes
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.android.polybazaar.MainActivity
import com.android.polybazaar.R

/**
 * Shows [PushNotification]s on this device: one per conversation, one per booking, and for the
 * admins one per USDC escrow, each replaced by the next one about the same thing.
 *
 * @param currentUid the signed-in user's uid, or null when signed out.
 * @param openConversationId the conversation on screen, whose messages need no notification.
 */
class PushNotifier(
    private val context: Context,
    private val currentUid: () -> String?,
    private val openConversationId: () -> String? = { OpenConversation.id },
) {
  private val manager = NotificationManagerCompat.from(context)

  /**
   * Posts [notification], unless it is for another user, it is a message in the conversation on
   * screen, or the user has not allowed notifications.
   */
  fun show(notification: PushNotification) {
    if (notification.recipientUid != currentUid()) return
    if (
        notification is PushNotification.Message &&
            notification.conversationId == openConversationId()
    ) {
      return
    }
    if (
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
    ) {
      return
    }
    createChannels(context)
    manager.notify(notification.tag, NOTIFICATION_ID, build(notification))
  }

  private fun build(notification: PushNotification): Notification {
    val isMessage = notification is PushNotification.Message
    val channel = if (isMessage) MESSAGES_CHANNEL else BOOKINGS_CHANNEL
    val content = contentOf(notification)
    val public =
        NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(
                context.getString(
                    if (isMessage) R.string.notification_public_message
                    else R.string.notification_public_booking
                )
            )
            .build()
    return NotificationCompat.Builder(context, channel)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentTitle(content.title)
        .setContentText(content.text)
        .setStyle(NotificationCompat.BigTextStyle().bigText(content.text))
        .setSubText(content.subText)
        .setCategory(if (isMessage) NotificationCompat.CATEGORY_MESSAGE else null)
        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        .setPublicVersion(public)
        .setAutoCancel(true)
        .setContentIntent(tapIntent(notification))
        .addExtras(Bundle().apply { putString(POSTED_FOR_UID, notification.recipientUid) })
        .build()
  }

  private class Content(val title: String, val text: String, val subText: String? = null)

  private fun contentOf(notification: PushNotification): Content =
      when (notification) {
        is PushNotification.Message ->
            Content(
                title =
                    notification.senderName.ifBlank {
                      context.getString(R.string.notification_public_message)
                    },
                text =
                    notification.preview.ifEmpty {
                      context.getString(R.string.notification_message_photo)
                    },
                subText = notification.listingTitle.ifBlank { null },
            )
        is PushNotification.BookingRequested ->
            Content(
                title = context.getString(R.string.notification_booking_requested_title),
                text =
                    context.getString(
                        R.string.notification_booking_requested_text,
                        notification.renterName.ifBlank {
                          context.getString(R.string.notification_someone)
                        },
                        ownListing(notification),
                    ),
            )
        is PushNotification.BookingConfirmed ->
            Content(
                title = context.getString(R.string.notification_booking_confirmed_title),
                text =
                    context.getString(
                        R.string.notification_booking_confirmed_text,
                        othersListing(notification),
                    ),
            )
        is PushNotification.BookingDeclined -> declined(notification)
        is PushNotification.EscrowDispute -> escrowDispute(notification)
        is PushNotification.BookingCancelled ->
            when {
              // The lender's refusal of a request, as an older app version wrote it.
              notification.toRenter && notification.wasRequest -> declined(notification)
              notification.toRenter ->
                  cancelled(
                      R.string.notification_booking_cancelled_by_lender_text,
                      othersListing(notification),
                  )
              notification.wasRequest ->
                  Content(
                      title = context.getString(R.string.notification_booking_withdrawn_title),
                      text =
                          context.getString(
                              R.string.notification_booking_withdrawn_text,
                              ownListing(notification),
                          ),
                  )
              else ->
                  cancelled(
                      R.string.notification_booking_cancelled_by_renter_text,
                      ownListing(notification),
                  )
            }
      }

  /**
   * What an admin reads: why, then which booking and how much, to run the resolve script. Both in
   * the body, which BigTextStyle shows whole: a sub-text sits in the one-line header and would cut
   * the 20-character booking id (see the review of #569).
   */
  private fun escrowDispute(notification: PushNotification.EscrowDispute): Content {
    val text =
        when (notification.reason) {
          PushNotification.EscrowDispute.Reason.DISPUTE -> R.string.notification_escrow_dispute_text
          PushNotification.EscrowDispute.Reason.DEADLINE ->
              R.string.notification_escrow_deadline_text
        }
    val booking =
        context.getString(
            R.string.notification_escrow_booking,
            notification.bookingId,
            notification.amount.ifBlank { "?" },
        )
    return Content(
        title = context.getString(R.string.notification_escrow_dispute_title),
        text = "${context.getString(text)}\n$booking",
    )
  }

  private fun declined(notification: PushNotification.Booking) =
      Content(
          title = context.getString(R.string.notification_booking_declined_title),
          text =
              context.getString(
                  R.string.notification_booking_declined_text,
                  othersListing(notification),
              ),
      )

  private fun cancelled(@StringRes text: Int, listing: String) =
      Content(
          title = context.getString(R.string.notification_booking_cancelled_title),
          text = context.getString(text, listing),
      )

  /** The title of a listing the recipient owns. */
  private fun ownListing(notification: PushNotification.Booking) =
      notification.listingTitle.ifBlank { context.getString(R.string.notification_your_listing) }

  /** The title of a listing the recipient wants to rent. */
  private fun othersListing(notification: PushNotification.Booking) =
      notification.listingTitle.ifBlank { context.getString(R.string.notification_a_listing) }

  /**
   * Opens `MainActivity` with the notification's [NotificationTap]. A running `MainActivity`
   * receives it in `onNewIntent`, after the activities above it, such as the camera, are closed;
   * without CLEAR_TOP a second `MainActivity` would open on top of them. The tag in the intent's
   * data makes each notification's intent distinct, so that posting one does not overwrite another
   * one's extras.
   */
  private fun tapIntent(notification: PushNotification): PendingIntent {
    val intent =
        NotificationTap(notification.recipientUid, notification.target)
            .putInto(Intent(context, MainActivity::class.java))
            .setData(Uri.fromParts(TAP_SCHEME, notification.tag, null))
            .addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
    return PendingIntent.getActivity(
        context,
        0,
        intent,
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
  }

  companion object {
    const val MESSAGES_CHANNEL = "messages"
    const val BOOKINGS_CHANNEL = "booking_updates"

    /** The tag tells notifications apart, so they all share this id. */
    private const val NOTIFICATION_ID = 1

    private const val TAP_SCHEME = "polybazaar-notification"

    /** The notification's extra that names its recipient, so it can be cleared at sign-out. */
    private const val POSTED_FOR_UID = "com.android.polybazaar.notification.POSTED_FOR_UID"

    /**
     * Creates both channels. It runs at app start, so the user can mute either one in the system's
     * settings before a first notification, and again before every post, which only updates their
     * names to the current language.
     */
    fun createChannels(context: Context) {
      NotificationManagerCompat.from(context)
          .createNotificationChannelsCompat(
              listOf(
                  NotificationChannelCompat.Builder(
                          MESSAGES_CHANNEL,
                          NotificationManagerCompat.IMPORTANCE_HIGH,
                      )
                      .setName(context.getString(R.string.notification_channel_messages))
                      .build(),
                  NotificationChannelCompat.Builder(
                          BOOKINGS_CHANNEL,
                          NotificationManagerCompat.IMPORTANCE_DEFAULT,
                      )
                      .setName(context.getString(R.string.notification_channel_bookings))
                      .build(),
              )
          )
    }

    /** Removes the notification of the conversation [conversationId], once the user sees it. */
    fun cancelConversation(context: Context, conversationId: String) {
      NotificationManagerCompat.from(context)
          .cancel(PushNotification.messageTag(conversationId), NOTIFICATION_ID)
    }

    /**
     * Removes the push notifications for anyone but [uid], or all of them when [uid] is null, so
     * that the next person on this device cannot read a signed-out user's messages.
     */
    fun cancelAllBut(context: Context, uid: String?) {
      val manager = NotificationManagerCompat.from(context)
      for (active in manager.activeNotifications) {
        val recipient = active.notification.extras.getString(POSTED_FOR_UID) ?: continue
        if (recipient != uid) manager.cancel(active.tag, active.id)
      }
    }
  }
}
