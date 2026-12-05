// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.review.model

import kotlinx.coroutines.flow.Flow

/** Reads the average ratings the Cloud Functions keep for each user, as a lender and a renter. */
fun interface TrustSummaryRepository {
  /**
   * Observes [uid]'s [TrustSummary], emitting again whenever it changes.
   *
   * A user without a summary has no ratings yet: the flow emits [TrustSummary.NONE], but only once
   * the server confirms the summary is missing. Offline, a summary that isn't in the cache emits
   * nothing until the connection returns, so the screen keeps showing it as loading instead of "no
   * ratings" for someone who has some. A role missing or malformed in the stored summary is read as
   * [RoleRating.NONE]; bad data never fails the flow.
   *
   * The flow fails when Firestore refuses the read, for example when nobody is signed in or the
   * user is not verified.
   *
   * @throws IllegalArgumentException when [uid] is blank or contains `/`.
   */
  fun observeTrustSummary(uid: String): Flow<TrustSummary>
}
