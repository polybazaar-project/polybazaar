// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.toolbox.model

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SharedPreferencesToolboxSyncLogTest {

  private val context = ApplicationProvider.getApplicationContext<Context>()
  private val synced = Instant.parse("2026-11-19T14:32:10.123Z")

  @Test
  fun lastSyncedAt_beforeAnyRecord_isNull() {
    assertNull(SharedPreferencesToolboxSyncLog(context).lastSyncedAt("alice"))
  }

  @Test
  fun recordSync_isReadBack_toTheMillisecond() {
    val log = SharedPreferencesToolboxSyncLog(context)

    log.recordSync("alice", synced)

    assertEquals(synced, log.lastSyncedAt("alice"))
  }

  @Test
  fun recordSync_survivesANewLog_asAfterARestart() {
    SharedPreferencesToolboxSyncLog(context).recordSync("alice", synced)

    assertEquals(synced, SharedPreferencesToolboxSyncLog(context).lastSyncedAt("alice"))
  }

  @Test
  fun recordSync_isKeptPerUser() {
    val log = SharedPreferencesToolboxSyncLog(context)
    val later = synced.plusSeconds(3600)

    log.recordSync("alice", synced)
    log.recordSync("bob", later)

    assertEquals(synced, log.lastSyncedAt("alice"))
    assertEquals(later, log.lastSyncedAt("bob"))
    assertNull(log.lastSyncedAt("carol"))
  }

  @Test
  fun recordSync_again_replacesTheEarlierTime() {
    val log = SharedPreferencesToolboxSyncLog(context)
    val later = synced.plusSeconds(60)

    log.recordSync("alice", synced)
    log.recordSync("alice", later)

    assertEquals(later, log.lastSyncedAt("alice"))
  }

  @Test
  fun syncAtTheEpoch_isNotMistakenForNever() {
    val log = SharedPreferencesToolboxSyncLog(context)

    log.recordSync("alice", Instant.EPOCH)

    assertEquals(Instant.EPOCH, log.lastSyncedAt("alice"))
  }
}
