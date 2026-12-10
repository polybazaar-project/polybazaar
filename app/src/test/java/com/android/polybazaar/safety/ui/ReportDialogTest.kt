// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.safety.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.polybazaar.R
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.safety.model.FakeSafetyRepository
import com.android.polybazaar.safety.model.ReportReason
import com.android.polybazaar.safety.model.ReportRules
import com.android.polybazaar.safety.model.SafetyRepository
import com.android.polybazaar.safety.viewmodel.ReportUiState
import com.android.polybazaar.safety.viewmodel.ReportViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReportDialogTest {
  @get:Rule val composeTestRule = createComposeRule()

  private val context: Context = ApplicationProvider.getApplicationContext()

  private fun string(id: Int, vararg args: Any): String = context.getString(id, *args)

  private fun node(tag: String) = composeTestRule.onNodeWithTag(tag, useUnmergedTree = true)

  /** The dialog for [initial], following what the user does, as the ViewModel would. */
  private fun setContent(initial: ReportUiState = ReportUiState(isOpen = true)): () -> Int {
    var sends = 0
    composeTestRule.setContent {
      var state by remember { mutableStateOf(initial) }
      ReportDialogContent(
          state = state,
          username = "james",
          onReasonChange = { state = state.copy(reason = it) },
          onDetailsChange = { state = state.copy(details = it) },
          onAlsoBlockChange = { state = state.copy(alsoBlock = it) },
          onSend = { sends++ },
          onDismiss = {},
      )
    }
    return { sends }
  }

  @Test
  fun sendIsOffUntilAReasonIsChosen_andAlsoBlockIsTicked() {
    val sends = setContent()

    composeTestRule.onNodeWithText(string(R.string.report_dialog_title, "james")).assertExists()
    node(ReportDialogTags.SEND).assertIsNotEnabled()
    node(ReportDialogTags.ALSO_BLOCK).performScrollTo().assertIsOn()

    node(ReportDialogTags.reason(ReportReason.SCAM)).performScrollTo().performClick()
    node(ReportDialogTags.reason(ReportReason.SCAM)).assertIsSelected()
    node(ReportDialogTags.SEND).assertIsEnabled().performClick()

    assertEquals(1, sends())
  }

  @Test
  fun otherMakesTheDetailsRequired_untilSomeAreTyped() {
    setContent()

    node(ReportDialogTags.reason(ReportReason.OTHER)).performScrollTo().performClick()

    node(ReportDialogTags.DETAILS_LABEL).assertTextEquals(string(R.string.report_details_required))
    node(ReportDialogTags.DETAILS_ERROR).assertExists()
    node(ReportDialogTags.SEND).assertIsNotEnabled()

    node(ReportDialogTags.DETAILS_FIELD).performScrollTo().performTextInput("Asked for cash")

    node(ReportDialogTags.DETAILS_ERROR).assertDoesNotExist()
    node(ReportDialogTags.DETAILS_COUNTER).assertTextEquals("14/1000")
    node(ReportDialogTags.SEND).assertIsEnabled()
  }

  @Test
  fun detailsOverTheLimit_turnSendOff_withoutTheMissingDetailsHint() {
    setContent(
        ReportUiState(
            isOpen = true,
            reason = ReportReason.SPAM,
            details = "a".repeat(ReportRules.MAX_DETAILS_LENGTH + 1),
        )
    )

    node(ReportDialogTags.DETAILS_COUNTER).assertTextEquals("1001/1000")
    node(ReportDialogTags.DETAILS_ERROR).assertDoesNotExist()
    node(ReportDialogTags.SEND).assertIsNotEnabled()
  }

  @Test
  fun cancelIsTapped() {
    var dismissals = 0
    composeTestRule.setContent {
      ReportDialogContent(
          state = ReportUiState(isOpen = true),
          username = "james",
          onReasonChange = {},
          onDetailsChange = {},
          onAlsoBlockChange = {},
          onSend = {},
          onDismiss = { dismissals++ },
      )
    }

    node(ReportDialogTags.CANCEL).performClick()

    assertEquals(1, dismissals)
  }

  @Test
  fun alsoBlockCanBeUnticked() {
    setContent()

    node(ReportDialogTags.ALSO_BLOCK).performScrollTo().performClick()

    node(ReportDialogTags.ALSO_BLOCK).assertIsOff()
  }

  @Test
  fun someoneAlreadyBlocked_isntOfferedToBeBlockedAgain() {
    setContent(ReportUiState(isOpen = true, alreadyBlocked = true))

    node(ReportDialogTags.ALSO_BLOCK).assertDoesNotExist()
  }

  @Test
  fun whileSending_everythingIsOff_andSendSaysSo() {
    setContent(
        ReportUiState(isOpen = true, reason = ReportReason.SPAM, details = "x", isSending = true)
    )

    node(ReportDialogTags.SEND).assertIsNotEnabled()
    composeTestRule.onNodeWithText(string(R.string.report_dialog_sending)).assertExists()
    node(ReportDialogTags.CANCEL).assertIsNotEnabled()
    node(ReportDialogTags.reason(ReportReason.SCAM)).assertIsNotEnabled()
    node(ReportDialogTags.ALSO_BLOCK).assertIsNotEnabled()
  }

  @Test
  fun aFailureShowsWhy_withTheTextKept() {
    setContent(
        ReportUiState(
            isOpen = true,
            reason = ReportReason.SCAM,
            details = "Fake listing",
            error = AppError.NETWORK,
        )
    )

    node(ReportDialogTags.ERROR).performScrollTo().assertTextEquals(string(R.string.error_network))
    node(ReportDialogTags.DETAILS_FIELD).assertTextEquals("Fake listing")
    node(ReportDialogTags.SEND).assertIsEnabled()
  }

  @Test
  fun withItsViewModel_aReportSentAndBlockedIsToldOnce() {
    val safety = FakeSafetyRepository()
    // Sent without opening the dialog: under Robolectric, its text field never lets Compose idle.
    val viewModel = ReportViewModel("bob", null, safety)
    val messages = mutableListOf<String>()
    composeTestRule.setContent {
      ReportUserDialog(viewModel = viewModel, username = "bob", onOutcome = { messages += it })
    }

    viewModel.selectReason(ReportReason.SPAM)
    viewModel.send()
    composeTestRule.waitForIdle()

    assertEquals(listOf(string(R.string.report_sent_blocked, "bob")), messages)
    assertEquals(setOf("bob"), safety.blocked.value)
    assertNull(viewModel.uiState.value.outcome)
    node(ReportDialogTags.DIALOG).assertDoesNotExist()
  }

  @Test
  fun withItsViewModel_aFailedBlockSaysTheReportWasSent() {
    val safety = FakeSafetyRepository()
    val failing =
        object : SafetyRepository by safety {
          override suspend fun block(uid: String, onWriteFailure: (Exception) -> Unit) =
              throw IllegalStateException("offline")
        }
    val viewModel = ReportViewModel("bob", null, failing)
    val messages = mutableListOf<String>()
    composeTestRule.setContent {
      ReportUserDialog(viewModel = viewModel, username = null, onOutcome = { messages += it })
    }

    viewModel.selectReason(ReportReason.SPAM)
    viewModel.send()
    composeTestRule.waitForIdle()

    assertEquals(
        listOf(string(R.string.report_sent_block_failed, string(R.string.report_someone))),
        messages,
    )
  }

  @Test
  fun withItsViewModel_aReportSentWithoutBlockingThanksTheUser() {
    val safety = FakeSafetyRepository()
    val viewModel = ReportViewModel("bob", null, safety)
    val messages = mutableListOf<String>()
    composeTestRule.setContent {
      ReportUserDialog(viewModel = viewModel, username = "bob", onOutcome = { messages += it })
    }

    viewModel.selectReason(ReportReason.SPAM)
    viewModel.setAlsoBlock(false)
    viewModel.send()
    composeTestRule.waitForIdle()

    assertEquals(listOf(string(R.string.report_sent)), messages)
    assertEquals(emptySet<String>(), safety.blocked.value)
  }
}
