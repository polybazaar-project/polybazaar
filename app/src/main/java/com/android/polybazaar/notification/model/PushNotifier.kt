// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.notification.model

import android.Manifest
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.annotation.StringRes
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.android.polybazaar.MainActivity
import com.android.polybazaar.R

/**
 * Shows [PushNotification]s on this device: one per conversation and one per booking, each replaced
 * by the next one about the same thing.
 *
 * @param currentUid the signed-in user's uid, or null when signed out.
 */
class PushNotifier(private val context: Context, private val currentUid: () -> String?) {
  private val manager = NotificationManagerCompat.from(context)

  /**
   * Posts [notification], unless it is for another user or the user has not allowed notifications.
   */
  fun show(notification: PushNotification) {
    if (notification.recipientUid != currentUid()) return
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
        .setContentIntent(openApp())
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
   * Opens the app as its launcher icon does: a running app comes back as the user left it, and a
   * closed one starts on its first screen.
   */
  private fun openApp(): PendingIntent =
      PendingIntent.getActivity(
          context,
          0,
          Intent(context, MainActivity::class.java)
              .setAction(Intent.ACTION_MAIN)
              .addCategory(Intent.CATEGORY_LAUNCHER)
              .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
          PendingIntent.FLAG_IMMUTABLE,
      )

  companion object {
    const val MESSAGES_CHANNEL = "messages"
    const val BOOKINGS_CHANNEL = "booking_updates"

    /** The tag tells notifications apart, so they all share this id. */
    private const val NOTIFICATION_ID = 1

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
  }
}
