// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.safety.ui

import android.content.Context
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.polybazaar.R
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.safety.viewmodel.BlockConfirmation
import com.android.polybazaar.safety.viewmodel.BlockUserUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UserMenuTest {
  @get:Rule val composeTestRule = createComposeRule()

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val calls = mutableListOf<String>()

  private fun setContent(
      state: BlockUserUiState,
      username: String? = "james",
      onReport: (() -> Unit)? = null,
  ) {
    composeTestRule.setContent {
      UserMenu(
          state = state,
          username = username,
          onBlock = { calls += "block" },
          onConfirmBlock = { calls += "confirm" },
          onDismissBlock = { calls += "dismiss" },
          onUnblock = { calls += "unblock" },
          onDismissError = { calls += "dismissError" },
          onRetry = { calls += "retry" },
          onReport = onReport,
      )
    }
  }

  @Test
  fun theButtonIsDisabledUntilWhetherTheUserIsBlockedIsKnown() {
    setContent(BlockUserUiState(isBlocked = null))

    composeTestRule.onNodeWithTag(UserMenuTags.BUTTON).assertIsNotEnabled()
  }

  @Test
  fun afterAFailedLoadTheButtonRetriesInsteadOfOpeningTheMenu() {
    setContent(BlockUserUiState(isBlocked = null, loadFailed = true))

    composeTestRule.onNodeWithTag(UserMenuTags.BUTTON).assertIsEnabled().performClick()

    assertEquals(listOf("retry"), calls)
    composeTestRule.onNodeWithTag(UserMenuTags.BLOCK).assertDoesNotExist()
    composeTestRule.onNodeWithTag(UserMenuTags.ERROR_DIALOG).assertDoesNotExist()
  }

  @Test
  fun theButtonIsDisabledWhileABlockIsSaved() {
    setContent(BlockUserUiState(isBlocked = false, isWorking = true))

    composeTestRule.onNodeWithTag(UserMenuTags.BUTTON).assertIsNotEnabled()
  }

  @Test
  fun theMenuOffersBlockForAUserNotBlocked() {
    setContent(BlockUserUiState(isBlocked = false))

    composeTestRule.onNodeWithTag(UserMenuTags.BUTTON).assertIsEnabled().performClick()
    composeTestRule.onNodeWithTag(UserMenuTags.UNBLOCK).assertDoesNotExist()
    composeTestRule.onNodeWithTag(UserMenuTags.BLOCK).performClick()

    assertEquals(listOf("block"), calls)
    composeTestRule.onNodeWithTag(UserMenuTags.BLOCK).assertDoesNotExist()
  }

  @Test
  fun reportIsOfferedForAnyUser_whenGiven() {
    setContent(BlockUserUiState(isBlocked = true), onReport = { calls += "report" })

    composeTestRule.onNodeWithTag(UserMenuTags.BUTTON).performClick()
    composeTestRule.onNodeWithTag(UserMenuTags.REPORT).performClick()

    assertEquals(listOf("report"), calls)
    composeTestRule.onNodeWithTag(UserMenuTags.REPORT).assertDoesNotExist()
  }

  @Test
  fun withoutOnReport_thereIsNoReportItem() {
    setContent(BlockUserUiState(isBlocked = false))

    composeTestRule.onNodeWithTag(UserMenuTags.BUTTON).performClick()

    composeTestRule.onNodeWithTag(UserMenuTags.BLOCK).assertExists()
    composeTestRule.onNodeWithTag(UserMenuTags.REPORT).assertDoesNotExist()
  }

  @Test
  fun theMenuOffersUnblockForABlockedUser() {
    setContent(BlockUserUiState(isBlocked = true))

    composeTestRule.onNodeWithTag(UserMenuTags.BUTTON).performClick()
    composeTestRule.onNodeWithTag(UserMenuTags.BLOCK).assertDoesNotExist()
    composeTestRule.onNodeWithTag(UserMenuTags.UNBLOCK).performClick()

    assertEquals(listOf("unblock"), calls)
  }

  @Test
  fun theDialogNamesTheUserAndConfirmsOrCancels() {
    setContent(
        BlockUserUiState(isBlocked = false, confirmingBlock = BlockConfirmation(false)),
    )

    composeTestRule
        .onNodeWithText(context.getString(R.string.block_dialog_title, "james"))
        .assertExists()
    composeTestRule.onNodeWithTag(UserMenuTags.BLOCK_DIALOG_BOOKING_WARNING).assertDoesNotExist()
    composeTestRule.onNodeWithTag(UserMenuTags.BLOCK_CANCEL).performClick()
    composeTestRule.onNodeWithTag(UserMenuTags.BLOCK_CONFIRM).performClick()

    assertEquals(listOf("dismiss", "confirm"), calls)
  }

  @Test
  fun theDialogWarnsAboutAConfirmedBooking() {
    setContent(
        BlockUserUiState(isBlocked = false, confirmingBlock = BlockConfirmation(true)),
    )

    composeTestRule.onNodeWithTag(UserMenuTags.BLOCK_DIALOG_BOOKING_WARNING).assertExists()
    composeTestRule
        .onNodeWithText(context.getString(R.string.block_dialog_booking_title, "james"))
        .assertExists()
  }

  @Test
  fun theDialogSaysThisUserWhileTheNameIsUnknown() {
    setContent(
        BlockUserUiState(isBlocked = false, confirmingBlock = BlockConfirmation(false)),
        username = null,
    )

    val someone = context.getString(R.string.block_dialog_someone)
    composeTestRule
        .onNodeWithText(context.getString(R.string.block_dialog_title, someone))
        .assertExists()
  }

  @Test
  fun anErrorShowsUntilDismissed() {
    setContent(BlockUserUiState(isBlocked = false, error = AppError.PERMISSION_DENIED))

    composeTestRule.onNodeWithTag(UserMenuTags.ERROR_DIALOG).assertExists()
    composeTestRule.onNodeWithTag(UserMenuTags.ERROR_OK).performClick()

    assertEquals(listOf("dismissError"), calls)
  }
}
