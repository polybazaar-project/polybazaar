// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.connectivity.model

import kotlinx.coroutines.flow.Flow

/**
 * Collects this online state, such as [ConnectivityRepository.isOnline], until cancelled, and calls
 * [action] each time it goes from offline to online (#690). The first value counts as the state
 * before: starting offline and then going online calls [action], starting online does not. Going
 * offline, or the same value again, calls nothing.
 */
suspend fun Flow<Boolean>.onBackOnline(action: () -> Unit) {
  var wasOnline: Boolean? = null
  collect { online ->
    if (online && wasOnline == false) action()
    wasOnline = online
  }
}
