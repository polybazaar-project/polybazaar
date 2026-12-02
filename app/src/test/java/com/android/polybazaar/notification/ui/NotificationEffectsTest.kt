// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.notification.ui

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.polybazaar.notification.model.OpenConversation
import com.android.polybazaar.notification.model.PushNotification
import com.android.polybazaar.notification.model.PushNotifier
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class NotificationEffectsTest {
  @get:Rule val composeTestRule = createComposeRule()

  private val context = ApplicationProvider.getApplicationContext<Application>()
  private val manager =
      context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
  private val owner = ManualLifecycleOwner()

  @Before
  fun grantPermission() {
    shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
  }

  @After
  fun closeAll() {
    OpenConversation.id?.let(OpenConversation::close)
  }

  // OpenConversationEffect

  private var shown by mutableStateOf(true)
  private var conversationId by mutableStateOf(CONVERSATION_1)

  private fun showConversation() {
    composeTestRule.setContent {
      CompositionLocalProvider(LocalLifecycleOwner provides owner) {
        if (shown) OpenConversationEffect(conversationId)
      }
    }
    composeTestRule.waitForIdle()
  }

  @Test
  fun resumed_marksTheConversationOpen() {
    showConversation()

    assertEquals(CONVERSATION_1, OpenConversation.id)
  }

  @Test
  fun paused_marksItClosed_andResumed_opensItAgain() {
    showConversation()

    composeTestRule.runOnIdle { owner.registry.currentState = Lifecycle.State.STARTED }
    composeTestRule.waitForIdle()
    assertNull(OpenConversation.id)

    composeTestRule.runOnIdle { owner.registry.currentState = Lifecycle.State.RESUMED }
    composeTestRule.waitForIdle()
    assertEquals(CONVERSATION_1, OpenConversation.id)
  }

  @Test
  fun leavingTheComposition_marksItClosed() {
    showConversation()

    shown = false
    composeTestRule.waitForIdle()

    assertNull(OpenConversation.id)
  }

  @Test
  fun anotherConversation_replacesIt() {
    showConversation()

    conversationId = CONVERSATION_2
    composeTestRule.waitForIdle()

    assertEquals(CONVERSATION_2, OpenConversation.id)
  }

  @Test
  fun openingAConversation_clearsOnlyItsNotification() {
    post(message(LENDER, RENTER_1))
    post(message(LENDER, RENTER_2))

    showConversation()

    assertEquals(listOf("message:$CONVERSATION_2"), manager.activeNotifications.map { it.tag })
  }

  @Test
  fun resumingAConversation_clearsANotificationPostedWhilePaused() {
    showConversation()
    composeTestRule.runOnIdle { owner.registry.currentState = Lifecycle.State.STARTED }
    composeTestRule.waitForIdle()
    post(message(LENDER, RENTER_1))

    composeTestRule.runOnIdle { owner.registry.currentState = Lifecycle.State.RESUMED }
    composeTestRule.waitForIdle()

    assertEquals(0, manager.activeNotifications.size)
  }

  // SignedInUserNotificationsEffect

  private var sessionChecked by mutableStateOf(false)
  private var signedIn by mutableStateOf<String?>(null)

  private fun followSession() {
    composeTestRule.setContent { SignedInUserNotificationsEffect(sessionChecked, signedIn) }
    composeTestRule.waitForIdle()
  }

  @Test
  fun beforeTheSessionIsChecked_keepsEveryNotification() {
    post(message(LENDER, RENTER_1))

    followSession()

    assertEquals(1, manager.activeNotifications.size)
  }

  @Test
  fun signedInAsTheRecipient_keepsTheirNotifications() {
    post(message(LENDER, RENTER_1))
    sessionChecked = true
    signedIn = LENDER

    followSession()

    assertEquals(1, manager.activeNotifications.size)
  }

  @Test
  fun signingOut_clearsTheNotifications() {
    post(message(LENDER, RENTER_1))
    sessionChecked = true
    signedIn = LENDER
    followSession()

    signedIn = null
    composeTestRule.waitForIdle()

    assertEquals(0, manager.activeNotifications.size)
  }

  @Test
  fun signedInAsSomeoneElse_clearsThePreviousUsersNotifications() {
    post(message(LENDER, RENTER_1))
    post(message(RENTER_1, RENTER_1))
    sessionChecked = true
    signedIn = RENTER_1

    followSession()

    assertEquals(listOf(RENTER_1), manager.activeNotifications.map { recipients[it.tag] })
  }

  private val recipients = mutableMapOf<String, String>()

  private fun post(notification: PushNotification) {
    recipients[notification.tag] = notification.recipientUid
    PushNotifier(context, { notification.recipientUid }, { null }).show(notification)
  }

  /** A message to [recipient] about the listing they lend, or the one they rent, from [renter]. */
  private fun message(recipient: String, renter: String) =
      PushNotification.Message(
          recipientUid = recipient,
          listingId = if (recipient == LENDER) "listing-1" else "listing-2",
          renterUid = renter,
          senderName = "Alice",
          listingTitle = "Drill",
          preview = "Hello",
      )

  private class ManualLifecycleOwner : LifecycleOwner {
    val registry =
        LifecycleRegistry.createUnsafe(this).apply { currentState = Lifecycle.State.RESUMED }

    override val lifecycle: Lifecycle
      get() = registry
  }

  private companion object {
    const val LENDER = "lender-1"
    const val RENTER_1 = "renter-1"
    const val RENTER_2 = "renter-2"
    const val CONVERSATION_1 = "listing-1_renter-1"
    const val CONVERSATION_2 = "listing-1_renter-2"
  }
}
