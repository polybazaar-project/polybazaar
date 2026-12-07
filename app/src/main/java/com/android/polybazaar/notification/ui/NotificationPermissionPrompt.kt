// Co-authored-by: Claude Code (Claude Opus 5.5)
// Co-authored-by: Copilot (Auto)
package com.android.polybazaar.notification.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import com.android.polybazaar.R
import com.android.polybazaar.notification.model.NotificationPermissionStore

object NotificationPermissionTags {
  const val DIALOG = "notification_permission_dialog"
  const val TURN_ON = "notification_permission_turn_on"
  const val NO_THANKS = "notification_permission_no_thanks"
}

/**
 * Explains why the app shows notifications, then asks Android for the permission, once per device.
 * Shown only from Android 13, which needs the permission, while it is not granted, and only until
 * the user answers: Turn on, No thanks, or dismissing the dialog, all remembered in [store].
 *
 * It reads and writes [store] itself, with no ViewModel, on purpose: the state is one flag that
 * only this dialog uses, read once and written once, so a ViewModel would add a factory and nothing
 * to test. State that is shared, loaded asynchronously or outlives the screen belongs in one.
 */
@Composable
fun NotificationPermissionPrompt(store: NotificationPermissionStore) {
  // The SDK level never changes while the app runs, so this return keeps the composition stable.
  if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
  val context = LocalContext.current
  var show by remember { mutableStateOf(needsAsking(context, store)) }
  // Android's answer needs no handling: PushNotifier checks the permission before each post.
  val requestPermission =
      rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
  if (!show) return

  val answer = { turnOn: Boolean ->
    store.markAsked()
    show = false
    if (turnOn) requestPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
  }
  AlertDialog(
      onDismissRequest = { answer(false) },
      modifier = Modifier.testTag(NotificationPermissionTags.DIALOG),
      containerColor = MaterialTheme.colorScheme.surface,
      title = {
        Text(
            text = stringResource(R.string.notification_permission_title),
            color = MaterialTheme.colorScheme.onSurface,
        )
      },
      text = {
        Text(
            text = stringResource(R.string.notification_permission_message),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      },
      confirmButton = {
        TextButton(
            onClick = { answer(true) },
            modifier = Modifier.testTag(NotificationPermissionTags.TURN_ON),
        ) {
          Text(
              text = stringResource(R.string.notification_permission_turn_on),
              color = MaterialTheme.colorScheme.primary,
          )
        }
      },
      dismissButton = {
        TextButton(
            onClick = { answer(false) },
            modifier = Modifier.testTag(NotificationPermissionTags.NO_THANKS),
        ) {
          Text(
              text = stringResource(R.string.notification_permission_no_thanks),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      },
  )
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private fun needsAsking(context: Context, store: NotificationPermissionStore): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
        PackageManager.PERMISSION_GRANTED && !store.hasAsked()
