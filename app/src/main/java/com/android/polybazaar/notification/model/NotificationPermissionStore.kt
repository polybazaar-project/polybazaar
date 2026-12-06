// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.notification.model

import android.content.Context
import androidx.core.content.edit

/**
 * Remembers on this device whether the user was already asked to allow notifications, so they are
 * asked only once, whoever signs in.
 */
interface NotificationPermissionStore {
  fun hasAsked(): Boolean

  fun markAsked()
}

class SharedPreferencesNotificationPermissionStore(context: Context) : NotificationPermissionStore {
  private val preferences =
      context.getSharedPreferences("notification_permission", Context.MODE_PRIVATE)

  override fun hasAsked(): Boolean = preferences.getBoolean(ASKED, false)

  override fun markAsked() = preferences.edit { putBoolean(ASKED, true) }

  private companion object {
    const val ASKED = "asked"
  }
}
