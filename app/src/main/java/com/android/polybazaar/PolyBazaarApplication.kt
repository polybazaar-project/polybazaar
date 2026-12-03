// Co-authored-by: Claude Code (Claude Opus 5.5)
// Co-authored-by: Copilot (Auto)
package com.android.polybazaar

import android.app.Application
import com.android.polybazaar.booking.model.ConfirmationJournal
import com.android.polybazaar.booking.model.SharedPreferencesConfirmationJournal
import com.android.polybazaar.notification.model.PushNotifier
import com.android.polybazaar.toolbox.model.SharedPreferencesToolboxSyncLog
import com.android.polybazaar.toolbox.model.ToolboxSyncLog

class PolyBazaarApplication : Application() {
  val confirmationJournal: ConfirmationJournal by lazy {
    SharedPreferencesConfirmationJournal(this)
  }
  val toolboxSyncLog: ToolboxSyncLog by lazy { SharedPreferencesToolboxSyncLog(this) }

  override fun onCreate() {
    super.onCreate()
    PushNotifier.createChannels(this)
  }
}
