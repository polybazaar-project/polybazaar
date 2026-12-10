// Co-authored-by: Claude Code (Claude Sonnet 5.5, Claude Opus 5.5)
// Co-authored-by: GitHub Copilot coding agent
// Co-authored-by: Copilot (Auto)
package com.android.polybazaar

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import com.android.polybazaar.listing.ui.CreateListingScreenTags
import com.android.polybazaar.screens.BottomBarPage
import com.android.polybazaar.screens.CreateListingPage
import com.kaspersky.kaspresso.device.permissions.Permissions
import io.github.kakaocup.compose.node.element.ComposeScreen.Companion.onComposeScreen
import java.io.ByteArrayOutputStream
import java.util.regex.Pattern
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CameraPermissionTest : PolyBazaarTestCase() {
  private companion object {
    const val DIALOG_TIMEOUT_MS = 60_000L
    /** Taps on "Take photo" before giving up on the permission dialog (#525). */
    const val TAP_ATTEMPTS = 3
    const val CAMERA_TIMEOUT_MS = 15_000L
    const val MAX_BACK_PRESSES = 3
    const val HIERARCHY_DUMP_LIMIT = 3_000
    const val ANR_DIALOG_TIMEOUT_MS = 5_000L
  }

  private val appPackage: String
    get() = ApplicationProvider.getApplicationContext<Context>().packageName

  private val appLabel: String
    get() =
        ApplicationProvider.getApplicationContext<Context>().let {
          it.applicationInfo.loadLabel(it.packageManager).toString()
        }

  private fun cameraGranted() =
      ContextCompat.checkSelfPermission(
          ApplicationProvider.getApplicationContext(),
          Manifest.permission.CAMERA,
      ) == PackageManager.PERMISSION_GRANTED

  // Kaspresso's isDialogVisible only looks for an "Allow" button, which the camera dialog of
  // recent Android versions replaces with "While using the app". The permission-controller ids
  // below are the ones of Android 31+, checked on the API 34 image CI runs.
  //
  // On the CI emulator a tap on "Take photo" was sometimes lost and the dialog never came, even
  // after 60 s (#525): a dialog missing after a third of the wait may mean a lost tap, so it is
  // tapped again, but only when no request is pending (see [tapWasLost]). A dialog that is only
  // slow still has the whole wait across the attempts.
  private fun tapTakePhotoUntilPermissionDialog(buttonId: String) {
    val button = By.res("com.android.permissioncontroller", buttonId)
    repeat(TAP_ATTEMPTS) { attempt ->
      waitThroughOtherAppNotResponding()
      if (attempt == 0 || tapWasLost()) {
        onComposeScreen<CreateListingPage>(composeTestRule) { takePhoto.performClick() }
      }
      if (device.uiDevice.wait(Until.hasObject(button), DIALOG_TIMEOUT_MS / TAP_ATTEMPTS)) return
      if (attempt == TAP_ATTEMPTS - 1 && waitThroughOtherAppNotResponding()) {
        if (device.uiDevice.wait(Until.hasObject(button), DIALOG_TIMEOUT_MS / TAP_ATTEMPTS)) return
      }
    }
    fail(
        "No permission dialog after $TAP_ATTEMPTS attempts on Take photo. ${foregroundDiagnostics()}"
    )
  }

  /**
   * Whether the last tap on "Take photo" was lost rather than still being answered: PolyBazaar is
   * in front and isn't showing its own camera dialog. Tapping again while a request is pending
   * would make Android answer the new one at once as cancelled, which the app reads as a refusal
   * and shows its own dialog for (see the review of #529).
   */
  private fun tapWasLost(): Boolean =
      device.uiDevice.currentPackageName == appPackage &&
          composeTestRule
              .onAllNodesWithTag(CreateListingScreenTags.CAMERA_PERMISSION_DIALOG)
              .fetchSemanticsNodes()
              .isEmpty()

  /**
   * Lets a slow emulator app recover (System UI, the launcher, ...) without hiding an ANR of
   * PolyBazaar itself, which stays a failure.
   */
  private fun waitThroughOtherAppNotResponding(): Boolean {
    val title =
        device.uiDevice.findObject(
            By.res("android", "alertTitle").text(Pattern.compile(".+ isn.t responding"))
        ) ?: return false
    val titleText = runCatching { title.text }.getOrNull() ?: return false
    if (titleText.startsWith(appLabel)) return false
    val waitButton = By.res("android", "aerr_wait")
    val wait = device.uiDevice.findObject(waitButton) ?: return false
    wait.click()
    check(device.uiDevice.wait(Until.gone(waitButton), ANR_DIALOG_TIMEOUT_MS)) {
      "ANR dialog \"$titleText\" did not close. ${foregroundDiagnostics()}"
    }
    return true
  }

  private fun foregroundDiagnostics(): String {
    val hierarchy = ByteArrayOutputStream()
    device.uiDevice.dumpWindowHierarchy(hierarchy)
    return "Foreground package: ${device.uiDevice.currentPackageName}. " +
        "Window hierarchy: ${hierarchy.toString(Charsets.UTF_8).take(HIERARCHY_DUMP_LIMIT)}"
  }

  @Test
  fun takePhoto_explainsADeniedPermissionThenOpensCameraOnceAllowed() {
    // Revoking the permission from inside the test would kill the process that runs it, so the
    // test needs a fresh install, which connectedCheck gives it.
    assertFalse(
        "The camera permission is already granted: run `adb uninstall com.android.polybazaar` " +
            "first. An IDE run configuration that installs with -g grants it up front, so run " +
            "`./gradlew connectedCheck` or turn that option off.",
        cameraGranted(),
    )
    run {
      step("Open Create listing") {
        signInAda()
        launchApp()
        onComposeScreen<BottomBarPage>(composeTestRule) { createListingTab.performClick() }
        onComposeScreen<CreateListingPage>(composeTestRule) { assertIsDisplayed() }
      }
      step("Deny the camera permission") {
        tapTakePhotoUntilPermissionDialog("permission_deny_button")
        device.permissions.denyViaDialog()
        assertFalse(cameraGranted())
      }
      step("See why the camera is needed and dismiss it") {
        onComposeScreen<CreateListingPage>(composeTestRule) {
          cameraPermissionDialog.assertIsDisplayed()
          cameraPermissionCancel.performClick()
          cameraPermissionDialog.assertDoesNotExist()
          takePhoto.assertIsDisplayed()
        }
      }
      step("Allow the camera permission") {
        tapTakePhotoUntilPermissionDialog("permission_allow_foreground_only_button")
        device.permissions.allowViaDialog(Permissions.Button.ALLOW_FOREGROUND)
        assertTrue(cameraGranted())
      }
      step("Leave the camera app without taking a photo") {
        // PolyBazaar is also out of the foreground while the permission dialog closes, so wait for
        // another app: a back press before the camera opens would leave PolyBazaar instead.
        flakySafely(timeoutMs = CAMERA_TIMEOUT_MS) {
          val foreground = device.uiDevice.currentPackageName
          check(foreground != appPackage && !foreground.contains("permissioncontroller")) {
            "The camera app is not in the foreground yet: $foreground"
          }
        }
        // Back from the camera app, never from PolyBazaar: it would leave Create listing. A
        // first-run prompt of the camera app can swallow a press, hence the bounded retries.
        var returned = false
        for (attempt in 1..MAX_BACK_PRESSES) {
          device.uiDevice.pressBack()
          returned = device.uiDevice.wait(Until.hasObject(By.pkg(appPackage)), CAMERA_TIMEOUT_MS)
          if (returned) break
        }
        assertTrue(
            "PolyBazaar did not come back from the camera app. ${foregroundDiagnostics()}",
            returned,
        )
        onComposeScreen<CreateListingPage>(composeTestRule) {
          takePhoto.assertIsDisplayed()
          cameraPermissionDialog.assertDoesNotExist()
        }
      }
    }
  }
}
