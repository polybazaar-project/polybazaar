// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.notification.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.android.polybazaar.notification.model.OpenConversation
import com.android.polybazaar.notification.model.PushNotifier

/**
 * Marks the conversation [conversationId] as on screen while this composition is resumed, so its
 * new messages post no notification, and clears the one it already has. Once the app goes to the
 * background, it pauses, and they post again.
 */
@Composable
fun OpenConversationEffect(conversationId: String) {
  val context = LocalContext.current.applicationContext
  LifecycleResumeEffect(conversationId) {
    OpenConversation.open(conversationId)
    PushNotifier.cancelConversation(context, conversationId)
    onPauseOrDispose { OpenConversation.close(conversationId) }
  }
}

/**
 * Keeps only the notifications for the signed-in user [uid]: signing out clears them all, and
 * signing in as someone else clears the previous user's. It waits until [sessionChecked], since
 * [uid] is null until the saved session is restored.
 */
@Composable
fun SignedInUserNotificationsEffect(sessionChecked: Boolean, uid: String?) {
  val context = LocalContext.current.applicationContext
  LaunchedEffect(sessionChecked, uid) {
    if (sessionChecked) PushNotifier.cancelAllBut(context, uid)
  }
}
