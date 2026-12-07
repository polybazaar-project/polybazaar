// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.safety.model

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow

/**
 * A [SafetyRepository] in memory, for tests.
 *
 * [observeBlocked] fails with [observeFailure] when set, otherwise follows [blocked].
 *
 * [block], [unblock] and [report] keep their `onWriteFailure` in [writeFailure], so a test can fire
 * the server's late rejection, then throw [writeError] when set, like a signed-out user or an
 * invalid argument. Otherwise they change [blocked] or add to [reports], like a write queued
 * locally. Firing [writeFailure] undoes nothing: the test does it, as Firestore drops the rejected
 * write in a later snapshot.
 */
class FakeSafetyRepository : SafetyRepository {
  /** The uids the signed-in user blocked, as [observeBlocked] emits them. */
  val blocked = MutableStateFlow<Set<String>>(emptySet())

  /** The reports sent, in order. */
  val reports = mutableListOf<Report>()

  /** When set, [observeBlocked] fails with it instead of emitting. */
  var observeFailure: Exception? = null

  /** Thrown by [block], [unblock] and [report] at once. */
  var writeError: Exception? = null

  /** The `onWriteFailure` of the last write, to fire a late rejection. */
  var writeFailure: ((Exception) -> Unit)? = null

  override fun observeBlocked(): Flow<Set<String>> = flow {
    observeFailure?.let { throw it }
    emitAll(blocked)
  }

  override suspend fun block(uid: String, onWriteFailure: (Exception) -> Unit) {
    write(onWriteFailure)
    blocked.value += uid
  }

  override suspend fun unblock(uid: String, onWriteFailure: (Exception) -> Unit) {
    write(onWriteFailure)
    blocked.value -= uid
  }

  override suspend fun report(report: Report, onWriteFailure: (Exception) -> Unit) {
    write(onWriteFailure)
    reports += report
  }

  private fun write(onWriteFailure: (Exception) -> Unit) {
    writeFailure = onWriteFailure
    writeError?.let { throw it }
  }
}
