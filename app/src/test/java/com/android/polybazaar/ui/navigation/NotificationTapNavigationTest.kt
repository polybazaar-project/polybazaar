// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.ui.navigation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.polybazaar.auth.model.User
import com.android.polybazaar.notification.model.NotificationTap
import com.android.polybazaar.notification.model.NotificationTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NotificationTapNavigationTest {
  @get:Rule val composeTestRule = createComposeRule()

  private val recipient =
      User(uid = "uid-ada", email = "ada@epfl.ch", username = "ada", isEmailVerified = true)

  private lateinit var navController: NavHostController
  private var tap by mutableStateOf<NotificationTap?>(null)
  private var sessionChecked by mutableStateOf(true)
  private var user by mutableStateOf<User?>(recipient)
  private var handled = 0

  /** Shows a stand-in graph starting on [start], with the tap handled as `MainActivity` does. */
  private fun setContent(start: String = Routes.BROWSE) {
    composeTestRule.setContent {
      navController = rememberNavController()
      val currentRoute = navController.currentBackStackEntryAsState().value?.destination?.route
      NavHost(navController = navController, startDestination = start) {
        for (route in
            listOf(
                Routes.LOADING,
                Routes.SIGN_IN,
                Routes.BROWSE,
                Routes.PROFILE,
                Routes.CONVERSATION,
                Routes.EDIT_LISTING,
                Routes.RECEIVED_REQUESTS,
                Routes.RENTER_BOOKINGS,
            )) {
          composable(route) {}
        }
      }
      OpenNotificationTarget(
          tap = tap,
          sessionChecked = sessionChecked,
          user = user,
          currentRoute = currentRoute,
          navController = navController,
          onHandled = {
            handled++
            tap = null
          },
      )
    }
    composeTestRule.waitForIdle()
  }

  private fun tapFor(target: NotificationTarget, uid: String = recipient.uid) {
    composeTestRule.runOnIdle { tap = NotificationTap(uid, target) }
    composeTestRule.waitForIdle()
  }

  private fun currentRoute() = navController.currentBackStackEntry?.destination?.route

  private fun currentArgument(key: String) =
      navController.currentBackStackEntry?.arguments?.getString(key)

  private fun goBack() {
    composeTestRule.runOnIdle { navController.popBackStack() }
    composeTestRule.waitForIdle()
  }

  @Test
  fun aMessageTap_opensItsConversationOnTopOfBrowse_once() {
    setContent()

    tapFor(NotificationTarget.Conversation("drill", "uid-grace"))

    assertEquals(Routes.CONVERSATION, currentRoute())
    assertEquals("drill", currentArgument(Routes.LISTING_ID))
    assertEquals("uid-grace", currentArgument(Routes.RENTER_UID))
    goBack()
    assertEquals(Routes.BROWSE, currentRoute())
    assertEquals(1, handled)
  }

  @Test
  fun aRequestTap_opensThatListingsRequests() {
    setContent()

    tapFor(NotificationTarget.ReceivedRequests("drill"))

    assertEquals(Routes.RECEIVED_REQUESTS, currentRoute())
    assertEquals("drill", currentArgument(Routes.LISTING_ID))
    goBack()
    assertEquals(Routes.BROWSE, currentRoute())
  }

  @Test
  fun aRequestTapForAnotherListing_onTheRequestsOfOne_opensTheOther() {
    setContent()
    tapFor(NotificationTarget.ReceivedRequests("drill"))

    tapFor(NotificationTarget.ReceivedRequests("tent"))

    assertEquals("tent", currentArgument(Routes.LISTING_ID))
    goBack()
    assertEquals("drill", currentArgument(Routes.LISTING_ID))
  }

  @Test
  fun aRequestTapForTheListingOnScreen_replacesItsScreen_soTheRequestsAreReadAgain() {
    setContent()
    tapFor(NotificationTarget.ReceivedRequests("drill"))
    val shown = navController.currentBackStackEntry?.id

    tapFor(NotificationTarget.ReceivedRequests("drill"))

    assertEquals(Routes.RECEIVED_REQUESTS, currentRoute())
    assertNotEquals(shown, navController.currentBackStackEntry?.id)
    goBack()
    assertEquals(Routes.BROWSE, currentRoute())
    assertEquals(2, handled)
  }

  @Test
  fun aRenterBookingTap_opensTheirBookings() {
    setContent()

    tapFor(NotificationTarget.RenterBookings)

    assertEquals(Routes.RENTER_BOOKINGS, currentRoute())
    goBack()
    assertEquals(Routes.BROWSE, currentRoute())
  }

  @Test
  fun aMessageTap_goesBackToItsConversation_rightUnderTheScreenOnTop() {
    setContent()
    composeTestRule.runOnIdle {
      navController.navigate(Routes.conversation("drill", "uid-grace"))
      navController.navigate(Routes.PROFILE)
    }
    val conversation = navController.previousBackStackEntry?.id

    tapFor(NotificationTarget.Conversation("drill", "uid-grace"))

    assertEquals(conversation, navController.currentBackStackEntry?.id)
    assertEquals(Routes.BROWSE, navController.previousBackStackEntry?.destination?.route)
  }

  @Test
  fun aMessageTap_opensItsConversationOnTop_whenItIsDeeperDown() {
    setContent()
    composeTestRule.runOnIdle {
      navController.navigate(Routes.conversation("drill", "uid-grace"))
      navController.navigate(Routes.PROFILE)
      navController.navigate(Routes.RENTER_BOOKINGS)
    }

    tapFor(NotificationTarget.Conversation("drill", "uid-grace"))

    assertEquals(Routes.CONVERSATION, currentRoute())
    assertEquals(Routes.RENTER_BOOKINGS, navController.previousBackStackEntry?.destination?.route)
  }

  @Test
  fun aMessageTap_onAnotherConversation_opensItsOwnOnTop() {
    setContent()
    composeTestRule.runOnIdle { navController.navigate(Routes.conversation("tent", "uid-bob")) }

    tapFor(NotificationTarget.Conversation("drill", "uid-grace"))

    assertEquals("drill", currentArgument(Routes.LISTING_ID))
    assertEquals(
        "tent",
        navController.previousBackStackEntry?.arguments?.getString(Routes.LISTING_ID),
    )
  }

  @Test
  fun aMessageTap_opensItsConversationOnTop_whenGoingBackDownWouldCloseAForm() {
    setContent()
    composeTestRule.runOnIdle {
      navController.navigate(Routes.conversation("drill", "uid-grace"))
      navController.navigate(Routes.editListing("drill"))
    }

    tapFor(NotificationTarget.Conversation("drill", "uid-grace"))

    assertEquals(Routes.CONVERSATION, currentRoute())
    assertEquals(Routes.EDIT_LISTING, navController.previousBackStackEntry?.destination?.route)
  }

  @Test
  fun aMessageTap_forTheConversationOnScreen_staysOnIt() {
    setContent()
    composeTestRule.runOnIdle { navController.navigate(Routes.conversation("drill", "uid-grace")) }
    val conversation = navController.currentBackStackEntry?.id

    tapFor(NotificationTarget.Conversation("drill", "uid-grace"))

    assertEquals(conversation, navController.currentBackStackEntry?.id)
    assertEquals(Routes.BROWSE, navController.previousBackStackEntry?.destination?.route)
    assertEquals(1, handled)
  }

  @Test
  fun aTapJustAfterSigningIn_waitsForBrowse() {
    setContent(start = Routes.SIGN_IN)

    tapFor(NotificationTarget.RenterBookings)
    assertEquals(Routes.SIGN_IN, currentRoute())
    assertEquals(0, handled)

    composeTestRule.runOnIdle {
      navController.navigate(Routes.BROWSE) { popUpTo(Routes.SIGN_IN) { inclusive = true } }
    }
    composeTestRule.waitForIdle()
    assertEquals(Routes.RENTER_BOOKINGS, currentRoute())
    assertEquals(1, handled)
  }

  @Test
  fun aTapForSomeoneElse_isDropped() {
    setContent()

    tapFor(NotificationTarget.RenterBookings, uid = "uid-grace")

    assertEquals(Routes.BROWSE, currentRoute())
    assertEquals(1, handled)
    assertNull(tap)
  }

  @Test
  fun aTapWhileSignedOut_isDropped() {
    user = null
    setContent()

    tapFor(NotificationTarget.RenterBookings)

    assertEquals(Routes.BROWSE, currentRoute())
    assertEquals(1, handled)
  }

  @Test
  fun aTapForAnUnverifiedRecipient_isDropped() {
    user = recipient.copy(isEmailVerified = false)
    setContent()

    tapFor(NotificationTarget.RenterBookings)

    assertEquals(Routes.BROWSE, currentRoute())
    assertEquals(1, handled)
  }

  @Test
  fun aTapAtColdStart_waitsForTheSessionAndBrowse() {
    sessionChecked = false
    setContent(start = Routes.LOADING)

    tapFor(NotificationTarget.RenterBookings)
    assertEquals(Routes.LOADING, currentRoute())

    composeTestRule.runOnIdle { sessionChecked = true }
    composeTestRule.waitForIdle()
    assertEquals(Routes.LOADING, currentRoute())
    assertEquals(0, handled)

    composeTestRule.runOnIdle {
      navController.navigate(Routes.BROWSE) { popUpTo(Routes.LOADING) { inclusive = true } }
    }
    composeTestRule.waitForIdle()
    assertEquals(Routes.RENTER_BOOKINGS, currentRoute())
    goBack()
    assertEquals(Routes.BROWSE, currentRoute())
    assertEquals(1, handled)
  }
}
