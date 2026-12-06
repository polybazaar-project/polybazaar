// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.review.model

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow

/**
 * A [TrustSummaryRepository] in memory, for tests.
 *
 * [observeTrustSummary] records the uid in [observedUids], then fails with [observeFailure] when
 * set, like Firestore refusing the read. Otherwise it waits for [pendingFirstValue] when set, like
 * a summary missing from the cache while offline, and then follows [summaryOf] that uid. A uid
 * nobody set holds [TrustSummary.NONE], like a user who was never reviewed.
 */
class FakeTrustSummaryRepository : TrustSummaryRepository {
  private val summaries = mutableMapOf<String, MutableStateFlow<TrustSummary>>()

  /** The uids passed to [observeTrustSummary], in order. */
  val observedUids = mutableListOf<String>()

  /** When set, [observeTrustSummary] fails with it instead of emitting. */
  var observeFailure: Exception? = null

  /**
   * When set, [observeTrustSummary] emits nothing until it completes, so a test can look at the
   * loading state.
   */
  var pendingFirstValue: CompletableDeferred<Unit>? = null

  /** The summary of [uid]; set its value to change what [observeTrustSummary] emits. */
  fun summaryOf(uid: String): MutableStateFlow<TrustSummary> =
      summaries.getOrPut(uid) { MutableStateFlow(TrustSummary.NONE) }

  override fun observeTrustSummary(uid: String): Flow<TrustSummary> = flow {
    observedUids += uid
    observeFailure?.let { throw it }
    pendingFirstValue?.await()
    emitAll(summaryOf(uid))
  }
}
