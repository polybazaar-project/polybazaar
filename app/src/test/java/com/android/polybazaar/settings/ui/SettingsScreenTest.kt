// Co-authored-by: Claude Code (Claude Opus 5.5)
// Co-authored-by: Copilot (Auto)
package com.android.polybazaar.settings.ui

import android.app.Application
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.net.Uri
import android.provider.Settings
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.polybazaar.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowToast

@RunWith(AndroidJUnit4::class)
class SettingsScreenTest {

  @get:Rule val composeTestRule = createComposeRule()

  private var backs = 0
  private var signOuts = 0
  private var wallets = 0

  private fun setContent() {
    composeTestRule.setContent {
      SettingsContent(
          onBack = { backs++ },
          onOpenWallet = { wallets++ },
          onSignOut = { signOuts++ },
      )
    }
  }

  @Test
  fun blockedUsersRow_opensBlockedUsersAndShowsTheCount() {
    var opened = 0
    composeTestRule.setContent {
      SettingsContent(
          onBack = {},
          onOpenWallet = {},
          onSignOut = {},
          onOpenBlockedUsers = { opened++ },
          blockedCount = 3,
      )
    }

    composeTestRule
        .onNodeWithTag(SettingsScreenTags.BLOCKED_USERS_COUNT, useUnmergedTree = true)
        .assertTextEquals("3")
    composeTestRule.onNodeWithTag(SettingsScreenTags.BLOCKED_USERS_ROW).performClick()

    assertEquals(1, opened)
  }

  @Test
  fun blockedUsersRow_hasNoCountWhileUnknown() {
    setContent()

    composeTestRule.onNodeWithTag(SettingsScreenTags.BLOCKED_USERS_ROW).assertIsDisplayed()
    composeTestRule
        .onNodeWithTag(SettingsScreenTags.BLOCKED_USERS_COUNT, useUnmergedTree = true)
        .assertDoesNotExist()
  }

  @Test
  fun displaysNotificationsAndSignOutWithoutDialog() {
    setContent()

    composeTestRule.onNodeWithTag(SettingsScreenTags.SCREEN).assertIsDisplayed()
    composeTestRule.onNodeWithTag(SettingsScreenTags.NOTIFICATIONS_ROW).assertIsDisplayed()
    composeTestRule.onNodeWithTag(SettingsScreenTags.SIGN_OUT_BUTTON).assertIsDisplayed()
    composeTestRule.onNodeWithTag(SettingsScreenTags.SIGN_OUT_DIALOG).assertDoesNotExist()
  }

  @Test
  fun walletRow_opensTheWallet() {
    setContent()

    composeTestRule.onNodeWithTag(SettingsScreenTags.WALLET_BUTTON).performClick()

    assertEquals(1, wallets)
    assertEquals(0, signOuts)
  }

  @Test
  fun notificationsRow_opensTheAppNotificationSettings() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    setContent()

    composeTestRule.onNodeWithTag(SettingsScreenTags.NOTIFICATIONS_ROW).performClick()

    val intent = shadowOf(app).nextStartedActivity
    assertNotNull("No activity was started", intent)
    assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, intent.action)
    assertEquals(app.packageName, intent.getStringExtra(Settings.EXTRA_APP_PACKAGE))
  }

  @Test
  fun notificationsRow_withoutANotificationSettingsScreen_opensTheAppDetails() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    val appDetails =
        Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", app.packageName, null),
        )
    shadowOf(app).checkActivities(true)
    shadowOf(app.packageManager)
        .addResolveInfoForIntent(
            appDetails,
            ResolveInfo().apply {
              activityInfo =
                  ActivityInfo().apply {
                    packageName = "com.android.settings"
                    name = "AppDetails"
                  }
            },
        )
    setContent()

    composeTestRule.onNodeWithTag(SettingsScreenTags.NOTIFICATIONS_ROW).performClick()

    val intent = shadowOf(app).nextStartedActivity
    assertNotNull("No activity was started", intent)
    assertEquals(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, intent.action)
    assertEquals("package:${app.packageName}", intent.dataString)
  }

  @Test
  fun notificationsRow_withoutAnySettingsScreen_showsAMessageInsteadOfCrashing() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    shadowOf(app).checkActivities(true)
    setContent()

    composeTestRule.onNodeWithTag(SettingsScreenTags.NOTIFICATIONS_ROW).performClick()

    assertNull(shadowOf(app).nextStartedActivity)
    assertEquals(
        app.getString(R.string.settings_notifications_unavailable),
        ShadowToast.getTextOfLatestToast(),
    )
  }

  @Test
  fun sectionTitles_areHeadings() {
    val app = ApplicationProvider.getApplicationContext<Application>()
    setContent()

    for (title in
        listOf(
            R.string.settings_payments,
            R.string.settings_notifications,
            R.string.settings_account,
        )) {
      composeTestRule
          .onNodeWithText(app.getString(title))
          .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
    }
  }

  @Test
  fun backButton_callsOnBack() {
    setContent()

    composeTestRule.onNodeWithTag(SettingsScreenTags.BACK_BUTTON).performClick()

    assertEquals(1, backs)
  }

  @Test
  fun signOut_asksForConfirmationBeforeSigningOut() {
    setContent()

    composeTestRule.onNodeWithTag(SettingsScreenTags.SIGN_OUT_BUTTON).performClick()

    composeTestRule.onNodeWithTag(SettingsScreenTags.SIGN_OUT_DIALOG).assertIsDisplayed()
    assertEquals(0, signOuts)
  }

  @Test
  fun confirmingSignOut_callsOnSignOutAndClosesDialog() {
    setContent()

    composeTestRule.onNodeWithTag(SettingsScreenTags.SIGN_OUT_BUTTON).performClick()
    composeTestRule.onNodeWithTag(SettingsScreenTags.SIGN_OUT_CONFIRM).performClick()

    assertEquals(1, signOuts)
    composeTestRule.onNodeWithTag(SettingsScreenTags.SIGN_OUT_DIALOG).assertDoesNotExist()
  }

  @Test
  fun whileSigningOut_theRowSaysSoAndCannotOpenTheDialog() {
    composeTestRule.setContent {
      SettingsContent(
          onBack = {},
          onOpenWallet = {},
          onSignOut = { signOuts++ },
          signingOut = true,
      )
    }

    composeTestRule
        .onNodeWithTag(SettingsScreenTags.SIGN_OUT_BUTTON)
        .assertIsNotEnabled()
        .assertTextEquals(
            ApplicationProvider.getApplicationContext<android.content.Context>()
                .getString(R.string.settings_signing_out)
        )
        .performClick()

    composeTestRule.onNodeWithTag(SettingsScreenTags.SIGN_OUT_DIALOG).assertDoesNotExist()
  }

  @Test
  fun cancellingSignOut_closesDialogWithoutSigningOut() {
    setContent()

    composeTestRule.onNodeWithTag(SettingsScreenTags.SIGN_OUT_BUTTON).performClick()
    composeTestRule.onNodeWithTag(SettingsScreenTags.SIGN_OUT_CANCEL).performClick()

    assertEquals(0, signOuts)
    composeTestRule.onNodeWithTag(SettingsScreenTags.SIGN_OUT_DIALOG).assertDoesNotExist()
  }
}
