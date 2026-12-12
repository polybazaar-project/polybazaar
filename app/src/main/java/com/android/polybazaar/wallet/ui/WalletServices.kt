// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.wallet.ui

import android.app.Application
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import com.android.polybazaar.booking.model.EscrowSyncRepository
import com.android.polybazaar.booking.model.FirebaseEscrowSyncRepository
import com.android.polybazaar.wallet.model.AppKitWalletConnection
import com.android.polybazaar.wallet.model.ArcTransactionReceipts
import com.android.polybazaar.wallet.model.FirebaseWalletRepository
import com.android.polybazaar.wallet.model.TransactionReceipts
import com.android.polybazaar.wallet.model.WalletConnection
import com.android.polybazaar.wallet.model.WalletRepository
import com.reown.appkit.ui.components.internal.AppKitComponent

/**
 * Everything the wallet screen needs from outside the app (#558): where the wallet is saved, the
 * WalletConnect session, and the sheet where the user picks their wallet app. The app uses
 * [AppKitWallet]; tests pass fakes, since AppKit needs a network relay and can't run in Robolectric
 * (as the map has a stand-in, `MapSlot`).
 *
 * @property repository saves the connected wallet on the user's profile.
 * @property connection the wallet connected right now.
 * @property start starts the connection; called each time the wallet screen opens, so it must do
 *   nothing after the first call.
 * @property connectSheet the sheet that lists the wallet apps; [onClose] hides it.
 * @property escrowSync has `syncEscrow` read a booking's escrow after a payment (#559).
 * @property receipts reads whether the wallet's `approve` was mined, before the deposit (#559).
 */
class WalletServices(
    val repository: WalletRepository,
    val connection: WalletConnection,
    val start: (Application) -> Unit,
    val connectSheet: @Composable (onClose: () -> Unit) -> Unit,
    val escrowSync: EscrowSyncRepository = EscrowSyncRepository { id, hash ->
      firebaseEscrowSync.sync(id, hash)
    },
    val receipts: TransactionReceipts = ArcTransactionReceipts(),
)

// Created on the first save: AppNavHost reads AppKitWallet as a default argument on every
// composition, including in tests where Firebase isn't set up.
private val firebaseWallets by lazy { FirebaseWalletRepository() }
private val firebaseEscrowSync by lazy { FirebaseEscrowSyncRepository() }

/** Forwards to [firebaseWallets], so Firebase is only reached on the first save or read. */
private object LazyFirebaseWallets : WalletRepository {
  override suspend fun saveWalletAddress(uid: String, address: String?) =
      firebaseWallets.saveWalletAddress(uid, address)

  override suspend fun savedWalletAddress(uid: String) = firebaseWallets.savedWalletAddress(uid)
}

/**
 * Reown AppKit on Arc testnet, the wallet the app uses. Neither Firebase nor AppKit is touched
 * until someone opens the wallet screen.
 */
val AppKitWallet: WalletServices by lazy {
  WalletServices(
      repository = LazyFirebaseWallets,
      connection = AppKitWalletConnection,
      start = AppKitWalletConnection::initialize,
      connectSheet = { onClose -> AppKitSheet(onClose) },
  )
}

/**
 * AppKit's wallet list in a Material bottom sheet. AppKit also ships its own sheet, but only as a
 * destination of a Fragment or bottom-sheet navigator, which our Compose NavHost doesn't use; its
 * `AppKitComponent` is the same content without the navigator.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppKitSheet(onClose: () -> Unit) {
  // Fully open, so the wallet list isn't cut on a small phone or in landscape.
  ModalBottomSheet(
      onDismissRequest = onClose,
      sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
  ) {
    // Arc testnet is the only chain (AppKitWalletConnection.arcTestnet): nothing to choose.
    AppKitComponent(shouldOpenChooseNetwork = false, closeModal = onClose)
  }
}
