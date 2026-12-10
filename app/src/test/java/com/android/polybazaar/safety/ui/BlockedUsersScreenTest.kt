// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.safety.ui

import android.content.Context
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.polybazaar.R
import com.android.polybazaar.auth.model.User
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.safety.viewmodel.BlockedUser
import com.android.polybazaar.safety.viewmodel.BlockedUsersUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BlockedUsersScreenTest {
  @get:Rule val composeTestRule = createComposeRule()

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val unblocked = mutableListOf<String>()
  private var backs = 0
  private var retries = 0

  private val bob = BlockedUser("bob", User("bob", "", "bob"))
  private val gone = BlockedUser("gone", profileMissing = true)
  private val loading = BlockedUser("loading")

  private fun setContent(state: BlockedUsersUiState) {
    composeTestRule.setContent {
      BlockedUsersContent(
          uiState = state,
          onBack = { backs++ },
          onUnblock = { unblocked += it },
          onRetry = { retries++ },
      )
    }
  }

  private fun node(tag: String) = composeTestRule.onNodeWithTag(tag, useUnmergedTree = true)

  @Test
  fun loadingShowsOnlyTheIndicator() {
    setContent(BlockedUsersUiState())

    node(BlockedUsersScreenTags.LOADING).assertIsDisplayed()
    node(BlockedUsersScreenTags.EMPTY_STATE).assertDoesNotExist()
    node(BlockedUsersScreenTags.LIST).assertDoesNotExist()
  }

  @Test
  fun nobodyBlockedShowsTheEmptyState() {
    setContent(BlockedUsersUiState(isLoading = false))

    node(BlockedUsersScreenTags.EMPTY_STATE).assertIsDisplayed()
    composeTestRule
        .onNodeWithText(context.getString(R.string.blocked_users_empty_title))
        .assertIsDisplayed()
    node(BlockedUsersScreenTags.LIST).assertDoesNotExist()
  }

  @Test
  fun aFailedLoadShowsTheError() {
    setContent(BlockedUsersUiState(isLoading = false, loadError = AppError.NETWORK))

    node(BlockedUsersScreenTags.LOAD_ERROR).assertIsDisplayed()
    node(BlockedUsersScreenTags.EMPTY_STATE).assertDoesNotExist()
  }

  @Test
  fun retryAfterAFailedLoadCallsOnRetry() {
    setContent(BlockedUsersUiState(isLoading = false, loadError = AppError.NETWORK))

    node(BlockedUsersScreenTags.RETRY_BUTTON).performClick()

    assertEquals(1, retries)
  }

  @Test
  fun aProfileStillLoadingShowsAPlaceholderNotUnknownUser() {
    setContent(BlockedUsersUiState(isLoading = false, users = listOf(loading)))

    node(BlockedUsersScreenTags.row("loading"))
        .assert(hasAnyDescendant(hasText(context.getString(R.string.blocked_users_loading_name))))
    composeTestRule
        .onNodeWithText(context.getString(R.string.blocked_users_unknown))
        .assertDoesNotExist()
  }

  @Test
  fun eachBlockedUserHasARowWithTheirNameAndUnblock() {
    setContent(BlockedUsersUiState(isLoading = false, users = listOf(bob, gone)))

    node(BlockedUsersScreenTags.row("bob")).assertIsDisplayed()
    node(BlockedUsersScreenTags.row("bob")).assert(hasAnyDescendant(hasText("bob")))
    node(BlockedUsersScreenTags.row("gone"))
        .assert(hasAnyDescendant(hasText(context.getString(R.string.blocked_users_unknown))))
    node(BlockedUsersScreenTags.unblock("bob"))
        .assertContentDescriptionEquals(
            context.getString(R.string.blocked_users_unblock_description, "bob")
        )
    node(BlockedUsersScreenTags.EMPTY_STATE).assertDoesNotExist()
  }

  @Test
  fun unblockPassesTheUser() {
    setContent(BlockedUsersUiState(isLoading = false, users = listOf(bob, gone)))

    node(BlockedUsersScreenTags.unblock("gone")).performClick()

    assertEquals(listOf("gone"), unblocked)
  }

  @Test
  fun anUnblockBeingSavedDisablesOnlyItsButton() {
    setContent(
        BlockedUsersUiState(isLoading = false, users = listOf(bob, gone), unblocking = setOf("bob"))
    )

    node(BlockedUsersScreenTags.unblock("bob")).assertIsNotEnabled()
    node(BlockedUsersScreenTags.unblock("gone")).assertIsEnabled()
  }

  @Test
  fun backCallsOnBack() {
    setContent(BlockedUsersUiState(isLoading = false))

    node(BlockedUsersScreenTags.BACK_BUTTON).performClick()

    assertEquals(1, backs)
  }
}
