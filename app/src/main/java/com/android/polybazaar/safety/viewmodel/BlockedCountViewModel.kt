// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.safety.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.android.polybazaar.safety.model.SafetyRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/**
 * How many users the signed-in user blocked, shown next to the Blocked users row in Settings.
 *
 * Only a count: null until it loads, and if it fails to, since the Blocked users screen shows the
 * error.
 */
class BlockedCountViewModel(safetyRepository: SafetyRepository) : ViewModel() {
  val count: StateFlow<Int?> =
      safetyRepository
          .observeBlocked()
          .map<Set<String>, Int?> { it.size }
          .catch {}
          .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS), null)

  private companion object {
    const val STOP_TIMEOUT_MILLIS = 5_000L
  }
}
