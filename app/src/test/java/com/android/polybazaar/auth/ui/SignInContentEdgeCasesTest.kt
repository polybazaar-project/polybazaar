// Portions of this code were generated with the help of Claude Code.
// Co-authored-by: Claude Code (Claude Opus 5.5)
// Co-authored-by: Copilot (Auto)
package com.android.polybazaar.auth.ui

import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.polybazaar.R
import com.android.polybazaar.auth.viewmodel.AuthUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Unit tests for [SignInContent] edge cases: static content, masking and blank input. */
@RunWith(AndroidJUnit4::class)
class SignInContentEdgeCasesTest {

  @get:Rule val composeTestRule = createComposeRule()
  private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

  private var submitted: Pair<String, String>? = null
  private var createAccountCount = 0
  private var forgotPasswordCount = 0

  private fun setContent(uiState: AuthUiState = AuthUiState()) {
    composeTestRule.setContent {
      SignInContent(
          uiState = uiState,
          onSignIn = { email, password -> submitted = email to password },
          onCreateAccount = { createAccountCount++ },
          onForgotPassword = { forgotPasswordCount++ },
      )
    }
  }

  private fun type(tag: String, text: String) =
      composeTestRule.onNodeWithTag(tag).performTextInput(text)

  private fun editableText(tag: String): String =
      composeTestRule
          .onNodeWithTag(tag)
          .fetchSemanticsNode()
          .config[SemanticsProperties.EditableText]
          .text

  @Test
  fun displaysTitleLabelsAndPlaceholders() {
    setContent()

    listOf(
            context.getString(R.string.auth_account_eyebrow),
            context.getString(R.string.auth_sign_in_details),
            context.getString(R.string.common_email_label).uppercase(),
            context.getString(R.string.auth_password).uppercase(),
            context.getString(R.string.common_email_placeholder),
            context.getString(R.string.auth_password_placeholder),
            context.getString(R.string.auth_forgot_password),
            context.getString(R.string.auth_new_here),
            context.getString(R.string.auth_create_account),
            context.getString(R.string.auth_reassurance),
        )
        .forEach { composeTestRule.onNodeWithText(it, useUnmergedTree = true).assertExists() }
    // "Sign in" is both the header title and the submit button label.
    composeTestRule
        .onAllNodesWithText(context.getString(R.string.auth_sign_in), useUnmergedTree = true)
        .assertCountEquals(2)
  }

  @Test
  fun placeholder_disappearsOnceFieldHasText() {
    setContent()

    type(SignInScreenTags.EMAIL_FIELD, "ada@epfl.ch")

    composeTestRule
        .onNodeWithText(context.getString(R.string.common_email_placeholder))
        .assertDoesNotExist()
    composeTestRule
        .onNodeWithText(context.getString(R.string.auth_password_placeholder))
        .assertExists()
  }

  @Test
  fun passwordField_isMaskedButEmailIsNot() {
    setContent()

    type(SignInScreenTags.EMAIL_FIELD, "ada@epfl.ch")
    type(SignInScreenTags.PASSWORD_FIELD, "secret")

    assertEquals("ada@epfl.ch", editableText(SignInScreenTags.EMAIL_FIELD))
    // EditableText exposes the transformed (masked) text, never the raw password.
    assertEquals("•".repeat(6), editableText(SignInScreenTags.PASSWORD_FIELD))
  }

  @Test
  fun disabledSignInButton_doesNotSubmit() {
    setContent()

    type(SignInScreenTags.EMAIL_FIELD, "ada@epfl.ch")
    composeTestRule.onNodeWithTag(SignInScreenTags.SIGN_IN_BUTTON).performClick()

    composeTestRule.onNodeWithTag(SignInScreenTags.SIGN_IN_BUTTON).assertIsNotEnabled()
    assertNull(submitted)
  }

  @Test
  fun loadingSignInButton_doesNotSubmit() {
    setContent(uiState = AuthUiState(isLoading = true))

    type(SignInScreenTags.EMAIL_FIELD, "ada@epfl.ch")
    type(SignInScreenTags.PASSWORD_FIELD, "secret")
    composeTestRule.onNodeWithTag(SignInScreenTags.SIGN_IN_BUTTON).performClick()

    assertNull(submitted)
  }

  @Test
  fun whitespaceOnlyPassword_isAcceptedAndSentUntrimmed() {
    setContent()

    type(SignInScreenTags.EMAIL_FIELD, "ada@epfl.ch")
    type(SignInScreenTags.PASSWORD_FIELD, "   ")
    composeTestRule.onNodeWithTag(SignInScreenTags.SIGN_IN_BUTTON).performClick()

    assertEquals("ada@epfl.ch" to "   ", submitted)
  }

  @Test
  fun whileLoading_createAccountIsDisabledButForgotPasswordWorks() {
    // Create account shares the sign-in error, so a pending sign-in's error would land there.
    setContent(uiState = AuthUiState(isLoading = true))

    composeTestRule.onNodeWithTag(SignInScreenTags.CREATE_ACCOUNT_LINK).assertIsNotEnabled()
    composeTestRule.onNodeWithTag(SignInScreenTags.CREATE_ACCOUNT_LINK).performClick()
    composeTestRule.onNodeWithTag(SignInScreenTags.FORGOT_PASSWORD_LINK).performClick()

    assertEquals(0, createAccountCount)
    assertEquals(1, forgotPasswordCount)
  }

  @Test
  fun links_areButtonsWithMinimumTouchTarget() {
    setContent()

    listOf(SignInScreenTags.FORGOT_PASSWORD_LINK, SignInScreenTags.CREATE_ACCOUNT_LINK).forEach {
      val link =
          composeTestRule
              .onNodeWithTag(it)
              .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
              .fetchSemanticsNode()
      // Material 3 widens the touch target, not the layout, so check the touch bounds.
      val touchBounds = link.touchBoundsInRoot
      val minTouchPx = 48 * link.layoutInfo.density.density
      assertTrue("$it touch target is $touchBounds", touchBounds.height >= minTouchPx)
      assertTrue("$it touch target is $touchBounds", touchBounds.width >= minTouchPx)
    }
  }

  @Test
  fun links_doNotSubmitTheForm() {
    setContent()

    type(SignInScreenTags.EMAIL_FIELD, "ada@epfl.ch")
    type(SignInScreenTags.PASSWORD_FIELD, "secret")
    composeTestRule.onNodeWithTag(SignInScreenTags.FORGOT_PASSWORD_LINK).performClick()
    composeTestRule.onNodeWithTag(SignInScreenTags.CREATE_ACCOUNT_LINK).performClick()

    assertNull(submitted)
  }

  @Test
  fun eachSignInClick_submitsTheCurrentValues() {
    val submissions = mutableListOf<Pair<String, String>>()
    composeTestRule.setContent {
      SignInContent(
          uiState = AuthUiState(),
          onSignIn = { email, password -> submissions += email to password },
          onCreateAccount = {},
          onForgotPassword = {},
      )
    }

    type(SignInScreenTags.EMAIL_FIELD, "ada@epfl.ch")
    type(SignInScreenTags.PASSWORD_FIELD, "wrong")
    composeTestRule.onNodeWithTag(SignInScreenTags.SIGN_IN_BUTTON).performClick()
    type(SignInScreenTags.PASSWORD_FIELD, "!")
    composeTestRule.onNodeWithTag(SignInScreenTags.SIGN_IN_BUTTON).performClick()

    assertEquals(listOf("ada@epfl.ch" to "wrong", "ada@epfl.ch" to "wrong!"), submissions)
  }

  @Test
  fun communityReassurance_staysBelowCardOnSmallScreen() {
    composeTestRule.setContent {
      Box(Modifier.size(width = 360.dp, height = 480.dp)) {
        SignInContent(
            uiState = AuthUiState(),
            onSignIn = { _, _ -> },
            onCreateAccount = {},
            onForgotPassword = {},
        )
      }
    }

    // The "Create account" link is the card's last row.
    val cardBottom =
        composeTestRule
            .onNodeWithTag(SignInScreenTags.CREATE_ACCOUNT_LINK)
            .getUnclippedBoundsInRoot()
            .bottom
    val reassuranceTop =
        composeTestRule
            .onNodeWithText(context.getString(R.string.auth_reassurance))
            .getUnclippedBoundsInRoot()
            .top

    assertTrue(
        "Reassurance (top=$reassuranceTop) overlaps the card (bottom=$cardBottom)",
        reassuranceTop >= cardBottom,
    )
  }

  @Test
  fun communityReassurance_sitsAtBottomOnTallScreen() {
    composeTestRule.setContent {
      Box(Modifier.size(width = 412.dp, height = 924.dp)) {
        SignInContent(
            uiState = AuthUiState(),
            onSignIn = { _, _ -> },
            onCreateAccount = {},
            onForgotPassword = {},
        )
      }
    }

    val screenBottom =
        composeTestRule.onNodeWithTag(SignInScreenTags.SCREEN).getUnclippedBoundsInRoot().bottom
    val cardBottom =
        composeTestRule
            .onNodeWithTag(SignInScreenTags.CREATE_ACCOUNT_LINK)
            .getUnclippedBoundsInRoot()
            .bottom
    val reassurance =
        composeTestRule
            .onNodeWithText(context.getString(R.string.auth_reassurance))
            .getUnclippedBoundsInRoot()

    // The tagline is the reassurance's last child, so its bottom is 105 dp above the screen's.
    val gap = screenBottom - reassurance.bottom
    assertTrue("Expected a 105 dp bottom gap, was $gap", gap in 104.dp..106.dp)
    // The spacer pushes it well below the card instead of right under it.
    assertTrue(
        "Reassurance (top=${reassurance.top}) is not well below the card (bottom=$cardBottom)",
        reassurance.top - cardBottom > 16.dp,
    )
  }

  @Test
  fun keyboardOpen_leavesReassuranceInPlaceAndReachableByScrolling() {
    lateinit var composeView: View
    composeTestRule.setContent {
      composeView = LocalView.current
      Box(Modifier.size(width = 412.dp, height = 924.dp)) {
        SignInContent(
            uiState = AuthUiState(),
            onSignIn = { _, _ -> },
            onCreateAccount = {},
            onForgotPassword = {},
        )
      }
    }
    val tagline = composeTestRule.onNodeWithText(context.getString(R.string.auth_reassurance))
    val before = tagline.getUnclippedBoundsInRoot()
    val keyboard = 300.dp
    val keyboardPx = with(composeTestRule.density) { keyboard.roundToPx() }

    // Straight to the Compose view: the test activity's window fits system windows, so an inset
    // sent to it would never reach Compose.
    composeTestRule.runOnUiThread {
      ViewCompat.dispatchApplyWindowInsets(
          composeView,
          WindowInsetsCompat.Builder()
              .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, keyboardPx))
              .setVisible(WindowInsetsCompat.Type.ime(), true)
              .build(),
      )
    }

    // The keyboard covers the reassurance instead of pushing it up over the card.
    assertEquals(before, tagline.getUnclippedBoundsInRoot())
    // It can still be scrolled into the space above the keyboard.
    tagline.performScrollTo()
    val screenBottom =
        composeTestRule.onNodeWithTag(SignInScreenTags.SCREEN).getUnclippedBoundsInRoot().bottom
    val scrolled = tagline.getUnclippedBoundsInRoot()
    assertTrue(
        "Tagline (bottom=${scrolled.bottom}) is still under the keyboard",
        scrolled.bottom <= screenBottom - keyboard,
    )
  }
}
