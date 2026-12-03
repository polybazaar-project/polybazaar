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

/** The screens holding input that going back down past them would throw away. */
private val formRoutes =
    setOf(Routes.EDIT_LISTING, Routes.BOOKING_REQUEST, Routes.EDIT_PROFILE, Routes.WRITE_REVIEW)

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
 * Opens [target] on top of the current screen. A conversation already on the back stack is gone
 * back down to instead, as `openConversation` does to keep its draft, unless that would close a
 * form above it.
 */
private fun NavHostController.openNotificationTarget(target: NotificationTarget) {
  when (target) {
    is NotificationTarget.Conversation -> {
      val route = Routes.conversation(target.listingId, target.renterUid)
      val top = currentBackStackEntry
      val onIt =
          top?.isOn(
              Routes.CONVERSATION,
              Routes.LISTING_ID to target.listingId,
              Routes.RENTER_UID to target.renterUid,
          ) == true
      // Forms only ever go back, so a form above the conversation is the screen on top. Not single
      // top, for the same reason as the requests below.
      val onForm = top?.destination?.route in formRoutes
      if (!onIt && (onForm || !popBackStack(route, inclusive = false))) navigate(route)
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
  }
}

/** Whether this entry is on [route] with each of [arguments]. */
private fun NavBackStackEntry.isOn(route: String, vararg arguments: Pair<String, String>) =
    destination.route == route &&
        arguments.all { (key, value) -> this.arguments?.getString(key) == value }
