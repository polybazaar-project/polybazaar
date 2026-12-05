// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.review.model

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MetadataChanges
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

/** [TrustSummaryRepository] backed by the Firestore `trustSummaries` collection. */
class FirebaseTrustSummaryRepository(
    private val firestore: FirebaseFirestore = FirebaseFirestore.getInstance(),
) : TrustSummaryRepository {

  override fun observeTrustSummary(uid: String): Flow<TrustSummary> {
    // The uid becomes the document path: a blank one or one with a `/` would name another path.
    require(uid.isNotBlank() && '/' !in uid) { "A trust summary needs a user id" }
    return callbackFlow {
      // The last value sent: with MetadataChanges.INCLUDE the same document arrives twice (from
      // the cache, then confirmed by the server), and the second copy changes nothing.
      var last: TrustSummary? = null
      // MetadataChanges.INCLUDE, so the server's confirmation of a summary missing from the cache
      // arrives as a new snapshot even though the data did not change.
      val registration =
          firestore.collection(TRUST_SUMMARIES).document(uid).addSnapshotListener(
              MetadataChanges.INCLUDE
          ) { snapshot, error ->
            when {
              error != null -> close(error)
              snapshot == null -> close(IllegalStateException("Trust summary snapshot was null"))
              else ->
                  summaryOf(snapshot)
                      ?.takeIf { it != last }
                      ?.let {
                        last = it
                        trySend(it)
                      }
            }
          }
      awaitClose { registration.remove() }
    }
  }

  /**
   * The summary [snapshot] holds, or null when it can't tell yet: a summary missing from the cache
   * may still exist on the server.
   */
  private fun summaryOf(snapshot: DocumentSnapshot): TrustSummary? =
      when {
        !snapshot.exists() && snapshot.metadata.isFromCache -> null
        !snapshot.exists() -> TrustSummary.NONE
        else ->
            TrustSummary(
                asLender = parseRoleRating(snapshot.get(AS_LENDER)),
                asRenter = parseRoleRating(snapshot.get(AS_RENTER)),
            )
      }

  internal companion object {
    const val TRUST_SUMMARIES = "trustSummaries"

    // The stored field names. #614's Cloud Function (functions/src/trustSummary.js) writes them,
    // so the two must match.
    const val AS_LENDER = "asLender"
    const val AS_RENTER = "asRenter"
    const val COUNT = "count"
    const val AVERAGE = "average"

    /**
     * Reads one role (`{ count, average }`) of a stored summary. Anything malformed, such as a role
     * that isn't a map, a `count` that isn't a whole non-negative number, or an `average` outside
     * the star range when `count` is positive, reads as [RoleRating.NONE] rather than failing.
     * Values are read with `as?`, as Firestore gives a `Long` or a `Double` for a number.
     */
    internal fun parseRoleRating(value: Any?): RoleRating {
      val role = value as? Map<*, *> ?: return RoleRating.NONE
      val count = role[COUNT] as? Number ?: return RoleRating.NONE
      val wholeCount = count.toLong()
      if (wholeCount.toDouble() != count.toDouble() || wholeCount !in 1..Int.MAX_VALUE) {
        return RoleRating.NONE
      }
      val average = (role[AVERAGE] as? Number)?.toDouble() ?: return RoleRating.NONE
      if (average !in ReviewRules.MIN_RATING.toDouble()..ReviewRules.MAX_RATING.toDouble()) {
        return RoleRating.NONE
      }
      return RoleRating(count = wholeCount.toInt(), average = average)
    }
  }
}
