// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.notification.model

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SharedPreferencesNotificationPermissionStoreTest {
  private val context = ApplicationProvider.getApplicationContext<Context>()

  @Test
  fun startsNotAsked() {
    assertFalse(SharedPreferencesNotificationPermissionStore(context).hasAsked())
  }

  @Test
  fun markAsked_isKeptByANewInstance() {
    SharedPreferencesNotificationPermissionStore(context).markAsked()

    assertTrue(SharedPreferencesNotificationPermissionStore(context).hasAsked())
  }
}
