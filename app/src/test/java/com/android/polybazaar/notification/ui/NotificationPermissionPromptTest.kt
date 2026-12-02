// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.notification.ui

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.core.app.ActivityOptionsCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.polybazaar.notification.model.FakeNotificationPermissionStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class NotificationPermissionPromptTest {
  @get:Rule val composeTestRule = createComposeRule()

  private val registry = FakeLaunchers()

  /** Records each launch and answers it as Android would after a refusal. */
  private class FakeLaunchers : ActivityResultRegistry() {
    val launched = mutableListOf<Pair<ActivityResultContract<*, *>, Any?>>()

    override fun <I, O> onLaunch(
        requestCode: Int,
        contract: ActivityResultContract<I, O>,
        input: I,
        options: ActivityOptionsCompat?,
    ) {
      launched += contract to input
      dispatchResult(requestCode, false)
    }
  }

  /** Shows the prompt; flipping [shown] to false and back composes it anew, as a later visit. */
  private var shown by mutableStateOf(true)

  private fun setContent(store: FakeNotificationPermissionStore) {
    val owner =
        object : ActivityResultRegistryOwner {
          override val activityResultRegistry = registry
        }
    composeTestRule.setContent {
      // rememberLauncherForActivityResult reads its registry from this composition local.
      CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
        if (shown) NotificationPermissionPrompt(store)
      }
    }
  }

  private fun revisit() {
    shown = false
    composeTestRule.waitForIdle()
    shown = true
    composeTestRule.waitForIdle()
  }

  private fun dialog() = composeTestRule.onNodeWithTag(NotificationPermissionTags.DIALOG)

  @Test
  fun notAskedYet_showsTheExplanation() {
    setContent(FakeNotificationPermissionStore())

    dialog().assertIsDisplayed()
    assertTrue(registry.launched.isEmpty())
  }

  @Test
  fun turnOn_asksAndroidAndIsRemembered() {
    val store = FakeNotificationPermissionStore()
    setContent(store)

    composeTestRule.onNodeWithTag(NotificationPermissionTags.TURN_ON).performClick()

    dialog().assertDoesNotExist()
    assertTrue(store.asked)
    val (contract, input) = registry.launched.single()
    assertTrue(contract is ActivityResultContracts.RequestPermission)
    assertEquals(Manifest.permission.POST_NOTIFICATIONS, input)
  }

  @Test
  fun noThanks_isRememberedOnTheNextVisit() {
    val store = FakeNotificationPermissionStore()
    setContent(store)
    // Unanswered, a later visit asks again.
    revisit()
    dialog().assertIsDisplayed()

    composeTestRule.onNodeWithTag(NotificationPermissionTags.NO_THANKS).performClick()
    dialog().assertDoesNotExist()
    revisit()

    dialog().assertDoesNotExist()
    assertTrue(store.asked)
    assertTrue(registry.launched.isEmpty())
  }

  @Test
  fun backPress_countsAsNoThanks() {
    val store = FakeNotificationPermissionStore()
    setContent(store)

    Espresso.pressBack()

    dialog().assertDoesNotExist()
    assertTrue(store.asked)
    assertTrue(registry.launched.isEmpty())
  }

  @Test
  fun alreadyAsked_showsNothing() {
    setContent(FakeNotificationPermissionStore(asked = true))

    dialog().assertDoesNotExist()
  }

  @Test
  fun alreadyGranted_showsNothing() {
    shadowOf(ApplicationProvider.getApplicationContext<Application>())
        .grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    setContent(FakeNotificationPermissionStore())

    dialog().assertDoesNotExist()
  }

  /**
   * Turned off, as below Android 13 ContextCompat reports the permission as granted while
   * notifications are on: there is no runtime permission to ask for even then.
   */
  @Test
  @Config(sdk = [32])
  fun beforeAndroid13_showsNothingEvenWithNotificationsOff() {
    val application = ApplicationProvider.getApplicationContext<Application>()
    shadowOf(application.getSystemService(NotificationManager::class.java))
        .setNotificationsEnabled(false)
    setContent(FakeNotificationPermissionStore())

    dialog().assertDoesNotExist()
  }
}
