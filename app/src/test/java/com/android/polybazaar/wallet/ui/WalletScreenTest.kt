// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.wallet.ui

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.polybazaar.R
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.wallet.viewmodel.WalletUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WalletScreenTest {

  @get:Rule val composeTestRule = createComposeRule()

  private val context = ApplicationProvider.getApplicationContext<Context>()
  private var backs = 0
  private var retries = 0
  private var removes = 0
  private var dismisses = 0
  private var state by mutableStateOf(WalletUiState())
  private var isOnline by mutableStateOf(true)

  private val actions =
      WalletActions(
          onBack = { backs++ },
          onRetry = { retries++ },
          onRemove = { removes++ },
          onDismissError = { dismisses++ },
      )

  private fun setContent(initial: WalletUiState = WalletUiState(), online: Boolean = true) {
    state = initial
    isOnline = online
    composeTestRule.setContent {
      WalletContent(
          state = state,
          isOnline = isOnline,
          actions = actions,
          // A stand-in for AppKit's sheet, which can't run in Robolectric.
          connectSheet = { onClose ->
            Box(modifier = Modifier.testTag(SHEET))
            closeSheet = onClose
          },
      )
    }
  }

  private var closeSheet: () -> Unit = {}

  @Test
  fun withoutAWallet_connectOpensTheWalletList() {
    setContent()

    composeTestRule
        .onNodeWithTag(WalletScreenTags.ADDRESS)
        .assertTextEquals(context.getString(R.string.wallet_none))
    composeTestRule.onNodeWithTag(WalletScreenTags.REMOVE_BUTTON).assertDoesNotExist()
    composeTestRule.onNodeWithTag(SHEET).assertDoesNotExist()

    composeTestRule.onNodeWithTag(WalletScreenTags.CONNECT_BUTTON).performScrollTo().performClick()

    composeTestRule.onNodeWithTag(SHEET).assertExists()
  }

  @Test
  fun closingTheWalletList_hidesIt() {
    setContent()
    composeTestRule.onNodeWithTag(WalletScreenTags.CONNECT_BUTTON).performScrollTo().performClick()

    composeTestRule.runOnIdle { closeSheet() }

    composeTestRule.onNodeWithTag(SHEET).assertDoesNotExist()
  }

  @Test
  fun onceAWalletConnects_theListClosesAndTheWalletShows() {
    setContent()
    composeTestRule.onNodeWithTag(WalletScreenTags.CONNECT_BUTTON).performScrollTo().performClick()

    state = WalletUiState(savedAddress = WALLET, connectedAddress = WALLET)

    composeTestRule.onNodeWithTag(SHEET).assertDoesNotExist()
    composeTestRule.onNodeWithTag(WalletScreenTags.ADDRESS).assertTextEquals(WALLET)
    composeTestRule
        .onNodeWithTag(WalletScreenTags.STATUS)
        .assertTextEquals(context.getString(R.string.wallet_status_connected))
    composeTestRule.onNodeWithTag(WalletScreenTags.CONNECT_BUTTON).assertDoesNotExist()
  }

  @Test
  fun aConnectedWallet_canBeDisconnected() {
    setContent(WalletUiState(savedAddress = WALLET, connectedAddress = WALLET.lowercase()))

    composeTestRule
        .onNodeWithTag(WalletScreenTags.STATUS)
        .assertTextEquals(context.getString(R.string.wallet_status_connected))
    composeTestRule
        .onNodeWithTag(WalletScreenTags.REMOVE_BUTTON)
        .performScrollTo()
        .assertTextEquals(context.getString(R.string.wallet_disconnect_button))
        .performClick()

    assertEquals(1, removes)
  }

  @Test
  fun aSavedWalletWithoutSession_canBeReconnectedOrRemoved() {
    setContent(WalletUiState(savedAddress = WALLET))

    composeTestRule
        .onNodeWithTag(WalletScreenTags.STATUS)
        .assertTextEquals(context.getString(R.string.wallet_status_saved_only))
    composeTestRule.onNodeWithTag(WalletScreenTags.CONNECT_BUTTON).assertIsEnabled()
    composeTestRule
        .onNodeWithTag(WalletScreenTags.REMOVE_BUTTON)
        .performScrollTo()
        .assertTextEquals(context.getString(R.string.wallet_remove_button))
        .performClick()

    assertEquals(1, removes)
  }

  @Test
  fun offline_connectingIsOffAndSaysWhy() {
    setContent(online = false)

    composeTestRule.onNodeWithTag(WalletScreenTags.OFFLINE).assertIsDisplayed()
    composeTestRule.onNodeWithTag(WalletScreenTags.CONNECT_BUTTON).assertIsNotEnabled()

    isOnline = true

    composeTestRule.onNodeWithTag(WalletScreenTags.OFFLINE).assertDoesNotExist()
    composeTestRule.onNodeWithTag(WalletScreenTags.CONNECT_BUTTON).assertIsEnabled()
  }

  @Test
  fun whileSaving_theButtonsWait_butBackStillLeaves() {
    setContent(WalletUiState(savedAddress = WALLET, isSaving = true))

    composeTestRule
        .onNodeWithTag(WalletScreenTags.STATUS)
        .assertTextEquals(context.getString(R.string.wallet_status_saving))
    composeTestRule.onNodeWithTag(WalletScreenTags.CONNECT_BUTTON).assertIsNotEnabled()
    composeTestRule.onNodeWithTag(WalletScreenTags.REMOVE_BUTTON).assertIsNotEnabled()

    composeTestRule.onNodeWithTag(WalletScreenTags.BACK_BUTTON).performClick()

    assertEquals(1, backs)
  }

  @Test
  fun aFailedSave_saysWhy_andCanBeRetriedOrDismissed() {
    setContent(WalletUiState(connectedAddress = WALLET, error = AppError.NETWORK, canRetry = true))

    composeTestRule
        .onNodeWithTag(WalletScreenTags.STATUS)
        .assertTextEquals(context.getString(R.string.wallet_status_not_saved))
    composeTestRule.onNodeWithText(context.getString(R.string.error_network)).assertExists()
    composeTestRule.onNodeWithTag(WalletScreenTags.RETRY_BUTTON).performScrollTo().performClick()
    composeTestRule.onNodeWithTag(WalletScreenTags.DISMISS_BUTTON).performScrollTo().performClick()

    assertEquals(1, retries)
    assertEquals(1, dismisses)
  }

  @Test
  fun aLockedWallet_explainsTheEscrow_andOffersNoRetry() {
    setContent(
        WalletUiState(
            savedAddress = WALLET,
            connectedAddress = OTHER_WALLET,
            error = AppError.PERMISSION_DENIED,
            isLocked = true,
        )
    )

    composeTestRule.onNodeWithText(context.getString(R.string.wallet_locked)).assertExists()
    composeTestRule.onNodeWithTag(WalletScreenTags.RETRY_BUTTON).assertDoesNotExist()
    composeTestRule.onNodeWithTag(WalletScreenTags.DISMISS_BUTTON).assertExists()
  }

  @Test
  fun aFailedRemoval_ofTheSavedWallet_canBeRetried() {
    // The ViewModel says Retry repeats the removal, even though the wallet is the saved one.
    setContent(
        WalletUiState(
            savedAddress = WALLET,
            connectedAddress = WALLET,
            error = AppError.NETWORK,
            canRetry = true,
        )
    )

    composeTestRule.onNodeWithTag(WalletScreenTags.RETRY_BUTTON).performScrollTo().performClick()

    assertEquals(1, retries)
  }

  @Test
  fun anErrorWithNothingToRepeat_offersNoRetry() {
    setContent(WalletUiState(connectedAddress = WALLET, error = AppError.NETWORK))

    composeTestRule.onNodeWithTag(WalletScreenTags.ERROR).assertExists()
    composeTestRule.onNodeWithTag(WalletScreenTags.RETRY_BUTTON).assertDoesNotExist()
    composeTestRule.onNodeWithTag(WalletScreenTags.DISMISS_BUTTON).assertExists()
  }

  private companion object {
    const val SHEET = "wallet_connect_sheet_stand_in"
    const val WALLET = "0xB4Fa236625AbF3b98DFe087963593827D16Ec7E7"
    const val OTHER_WALLET = "0x1111111111111111111111111111111111111111"
  }
}
