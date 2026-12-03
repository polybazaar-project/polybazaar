// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.toolbox.model

import java.time.Instant

/** A [ToolboxSyncLog] in memory, for tests. [syncs] holds each user's last recorded time. */
class FakeToolboxSyncLog(val syncs: MutableMap<String, Instant> = mutableMapOf()) : ToolboxSyncLog {
  override fun lastSyncedAt(uid: String): Instant? = syncs[uid]

  override fun recordSync(uid: String, at: Instant) {
    syncs[uid] = at
  }
}
