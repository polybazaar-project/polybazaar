// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.wallet.model

import kotlinx.coroutines.CompletableDeferred

/**
 * A [WalletRepository] for tests. Every call is recorded in [saved] (null for a removal) and
 * answers [result]. Set [gate] to keep calls waiting until the test completes it, to look at a save
 * in progress or one that never answers.
 */
class FakeWalletRepository : WalletRepository {
  val saved = mutableListOf<String?>()
  var result: Result<Unit> = Result.success(Unit)
  var gate: CompletableDeferred<Unit>? = null

  override suspend fun saveWalletAddress(uid: String, address: String?): Result<Unit> {
    saved += address
    gate?.await()
    return result
  }
}

/**
 * A [WalletConnection] for tests: set [address] to connect a wallet. [disconnect] clears it, or
 * answers [disconnectFailure] when set; [disconnects] counts the calls.
 */
class FakeWalletConnection : WalletConnection {
  override val address = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
  var disconnectFailure: Exception? = null
  var disconnects = 0

  override suspend fun disconnect(): Result<Unit> {
    disconnects++
    disconnectFailure?.let {
      return Result.failure(it)
    }
    address.value = null
    return Result.success(Unit)
  }
}
