// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.notification.model

class FakeNotificationPermissionStore(var asked: Boolean = false) : NotificationPermissionStore {
  override fun hasAsked(): Boolean = asked

  override fun markAsked() {
    asked = true
  }
}
