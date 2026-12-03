// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.toolbox.model

import android.content.Context
import androidx.core.content.edit
import java.time.Instant

/**
 * When each user's Toolbox last loaded from the server, so offline it can say how old it is and
 * tell a Toolbox never loaded apart from an empty one (#534).
 */
interface ToolboxSyncLog {
  /** When [uid]'s Toolbox last loaded from the server on this device, or null if it never did. */
  fun lastSyncedAt(uid: String): Instant?

  /** Records that [uid]'s Toolbox loaded from the server [at] this time. */
  fun recordSync(uid: String, at: Instant)
}

/** A [ToolboxSyncLog] kept in its own shared preferences, so it survives the app closing. */
class SharedPreferencesToolboxSyncLog(context: Context) : ToolboxSyncLog {
  private val preferences =
      context.applicationContext.getSharedPreferences("toolbox_sync", Context.MODE_PRIVATE)

  override fun lastSyncedAt(uid: String): Instant? =
      preferences.getLong(uid, NEVER).takeIf { it != NEVER }?.let(Instant::ofEpochMilli)

  override fun recordSync(uid: String, at: Instant) {
    preferences.edit { putLong(uid, at.toEpochMilli()) }
  }

  private companion object {
    const val NEVER = -1L
  }
}
