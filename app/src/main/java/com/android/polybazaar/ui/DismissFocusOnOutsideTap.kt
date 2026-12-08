// Co-authored-by: Copilot (Auto)
package com.android.polybazaar.ui

import android.graphics.Rect
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView

internal class FocusDismissalState {
  var preserveFocus = false
}

internal val LocalFocusDismissalState = staticCompositionLocalOf<FocusDismissalState?> { null }

@Composable
internal fun Modifier.preserveFocusOnTap(): Modifier {
  val state = LocalFocusDismissalState.current ?: return this
  return pointerInput(state) {
    awaitEachGesture {
      awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
      state.preserveFocus = true
    }
  }
}

@Composable
internal fun Modifier.dismissFocusOnOutsideTap(state: FocusDismissalState): Modifier {
  val focusManager = LocalFocusManager.current
  val view = LocalView.current
  val coordinates = remember { arrayOfNulls<LayoutCoordinates>(1) }
  return onGloballyPositioned { coordinates[0] = it }
      .pointerInput(focusManager, view, state) {
        awaitEachGesture {
          val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
          state.preserveFocus = false
          var isTap = true
          var change = down
          do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.changes.size != 1) isTap = false
            change = event.changes.firstOrNull { it.id == down.id } ?: break
            if (
                (change.position - down.position).getDistance() > viewConfiguration.touchSlop ||
                    change.uptimeMillis - down.uptimeMillis >=
                        viewConfiguration.longPressTimeoutMillis
            ) {
              isTap = false
            }
          } while (change.pressed)
          val layout = coordinates[0]
          if (
              isTap &&
                  !change.pressed &&
                  !state.preserveFocus &&
                  layout != null &&
                  layout.isAttached
          ) {
            val tap = layout.localToRoot(change.position)
            val focusedRect = Rect()
            view.getFocusedRect(focusedRect)
            if (
                tap.x < focusedRect.left ||
                    tap.x >= focusedRect.right ||
                    tap.y < focusedRect.top ||
                    tap.y >= focusedRect.bottom
            ) {
              focusManager.clearFocus()
            }
          }
        }
      }
}
