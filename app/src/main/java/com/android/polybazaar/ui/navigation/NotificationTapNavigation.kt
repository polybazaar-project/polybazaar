// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import com.android.polybazaar.auth.model.User
import com.android.polybazaar.notification.model.NotificationTap
import com.android.polybazaar.notification.model.NotificationTarget

/**
 * The routes a verified, signed-in user is on only until the app moves them to Browse: loading
 * until the session is checked, and sign-in or email verification for the moment after either
 * completes. A tap waits there rather than opening under the move.
 */
private val routesBeforeBrowse = setOf(Routes.LOADING, Routes.SIGN_IN, Routes.VERIFY_EMAIL)

/** The screens holding input, such as a conversation's draft, that closing them throws away. */
private val inputRoutes =
    setOf(
        Routes.EDIT_LISTING,
        Routes.BOOKING_REQUEST,
        Routes.EDIT_PROFILE,
        Routes.WRITE_REVIEW,
        Routes.CONVERSATION,
    )

/**
 * Opens the target of the notification [tap], then calls [onHandled] with it, which must clear it
 * so it opens only once. Only for its recipient, signed in with a verified email: once the session
 * is checked, anyone else gets the app as it is and the tap is dropped. After a cold start it waits
 * for Browse, so Back from the target returns there.
 */
@Composable
internal fun OpenNotificationTarget(
    tap: NotificationTap?,
    sessionChecked: Boolean,
    user: User?,
    currentRoute: String?,
    navController: NavHostController,
    onHandled: (NotificationTap) -> Unit,
) {
  LaunchedEffect(tap, sessionChecked, user, currentRoute) {
    if (tap == null || !sessionChecked) return@LaunchedEffect
    if (user?.uid == tap.recipientUid && user.isEmailVerified) {
      if (currentRoute == null || currentRoute in routesBeforeBrowse) return@LaunchedEffect
      navController.openNotificationTarget(tap.target)
    }
    onHandled(tap)
  }
}

/**
 * Opens [target] on top of the current screen. A conversation right under it is gone back to
 * instead, to keep its draft, unless the screen on top holds input of its own.
 */
private fun NavHostController.openNotificationTarget(target: NotificationTarget) {
  when (target) {
    is NotificationTarget.Conversation -> {
      val arguments =
          arrayOf(Routes.LISTING_ID to target.listingId, Routes.RENTER_UID to target.renterUid)
      val top = currentBackStackEntry
      // Only right under the top: the screens further between can't be seen, and may hold input.
      // Not single top, for the same reason as the requests below.
      when {
        top?.isOn(Routes.CONVERSATION, *arguments) == true -> Unit
        previousBackStackEntry?.isOn(Routes.CONVERSATION, *arguments) == true &&
            top?.destination?.route !in inputRoutes -> popBackStack()
        else -> navigate(Routes.conversation(target.listingId, target.renterUid))
      }
    }
    is NotificationTarget.ReceivedRequests -> {
      // The requests are read once per screen, so the one on top is replaced to show the new ones.
      // Not single top: that would keep the screen of another listing, built for its id.
      val onThem =
          currentBackStackEntry?.isOn(
              Routes.RECEIVED_REQUESTS,
              Routes.LISTING_ID to target.listingId,
          )
      if (onThem == true) popBackStack()
      navigate(Routes.receivedRequests(target.listingId))
    }
    NotificationTarget.RenterBookings -> navigate(Routes.RENTER_BOOKINGS) { launchSingleTop = true }
    // Never read back from an intent (NotificationTap writes no target for it): the app opens as
    // from its icon, so there is nothing to navigate to.
    NotificationTarget.Home -> Unit
  }
}

/** Whether this entry is on [route] with each of [arguments]. */
private fun NavBackStackEntry.isOn(route: String, vararg arguments: Pair<String, String>) =
    destination.route == route &&
        arguments.all { (key, value) -> this.arguments?.getString(key) == value }
