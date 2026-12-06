// Co-authored-by: Claude Code (Claude Opus 5.5)
// Co-authored-by: Copilot (Auto)
package com.android.polybazaar

import android.content.Intent
import android.view.WindowManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.core.view.WindowCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.polybazaar.auth.ui.SignInScreenTags
import com.android.polybazaar.booking.model.ConfirmationAction
import com.android.polybazaar.booking.model.ConfirmationAttempt
import com.android.polybazaar.notification.model.NotificationTap
import com.android.polybazaar.notification.model.NotificationTarget
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
class MainActivityTest {

  @get:Rule val composeTestRule = createEmptyComposeRule()

  private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

  @Before
  fun initFirebase() {
    // Robolectric does not always run Firebase's init provider, and MainActivity builds the real
    // Firebase repositories.
    if (FirebaseApp.getApps(context).isEmpty()) FirebaseApp.initializeApp(context)
  }

  @Test
  fun launch_withoutSignedInUser_opensSignIn() {
    ActivityScenario.launch(MainActivity::class.java).use {
      composeTestRule.onNodeWithTag(SignInScreenTags.SCREEN).assertIsDisplayed()
    }
  }

  private val bookingTap = NotificationTap("uid-ada", NotificationTarget.RenterBookings)

  /** Runs [test] on a resumed [MainActivity], which Android hands new intents through [it]. */
  private fun withActivity(test: (ActivityController<MainActivity>) -> Unit) {
    val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
    try {
      test(controller)
    } finally {
      controller.pause().stop().destroy()
    }
  }

  private fun tapIntent() = bookingTap.putInto(Intent(context, MainActivity::class.java))

  @Test
  fun aTapReachingTheRunningApp_isRead_thenDroppedWhileNobodyIsSignedIn() = withActivity {
    composeTestRule.onNodeWithTag(SignInScreenTags.SCREEN).assertIsDisplayed()
    val tap = tapIntent()

    it.newIntent(tap)

    assertEquals(bookingTap, it.get().pendingNotificationTap.value)
    assertSame(tap, it.get().intent)
    composeTestRule.waitForIdle()
    assertNull(it.get().pendingNotificationTap.value)
    composeTestRule.onNodeWithTag(SignInScreenTags.SCREEN).assertIsDisplayed()
  }

  @Test
  fun reopeningFromRecents_opensNoTap() = withActivity {
    it.newIntent(tapIntent().addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY))

    assertNull(it.get().pendingNotificationTap.value)
  }

  @Test
  fun openingFromTheLauncher_keepsATapStillWaiting() = withActivity {
    it.newIntent(tapIntent())
    it.newIntent(
        Intent(context, MainActivity::class.java)
            .setAction(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
    )

    assertEquals(bookingTap, it.get().pendingNotificationTap.value)
  }

  @Test
  fun journalSurvivesActivityRecreation() {
    val attempt = ConfirmationAttempt("renter", "booking", ConfirmationAction.CONFIRM_HANDOVER, "t")
    val application = ApplicationProvider.getApplicationContext<PolyBazaarApplication>()
    val journal = application.confirmationJournal
    try {
      runBlocking { journal.put(attempt) }
      ActivityScenario.launch(MainActivity::class.java).use { scenario ->
        scenario.recreate()
        scenario.onActivity { activity ->
          assertSame(journal, (activity.application as PolyBazaarApplication).confirmationJournal)
          assertTrue(attempt.token in journal.activeTokens.value)
        }
      }
    } finally {
      runBlocking { journal.remove(attempt.token) }
      journal.finish(attempt.token)
    }
  }

  @Test
  fun launch_drawsEdgeToEdgeAndResizesForTheKeyboard() {
    ActivityScenario.launch(MainActivity::class.java).use { scenario ->
      scenario.onActivity { activity ->
        val window = activity.window
        // Compose only receives the keyboard's insets, and shrinks the screen above it, when the
        // window resizes for the keyboard instead of panning.
        assertEquals(
            WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE,
            window.attributes.softInputMode and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST,
        )
        // Set by enableEdgeToEdge on API 30+, which the theme does not touch.
        assertEquals(
            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS,
            window.attributes.layoutInDisplayCutoutMode,
        )
        assertTrue(
            WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars
        )
      }
    }
  }

  @Test
  @Config(qualifiers = "+night")
  fun launch_inDarkMode_keepsDarkSystemBarIcons() {
    // The screens stay light in dark mode, so light icons would vanish against them.
    ActivityScenario.launch(MainActivity::class.java).use { scenario ->
      scenario.onActivity { activity ->
        val window = activity.window
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        assertTrue(controller.isAppearanceLightStatusBars)
        assertTrue(controller.isAppearanceLightNavigationBars)
      }
    }
  }
}
