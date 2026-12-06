// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.review.model

/**
 * How one user is rated in one role: the number of visible reviews about them in that role and
 * their average rating.
 *
 * @property count the number of visible reviews; 0 when nobody has rated the user in this role.
 * @property average the unrounded mean rating, from [ReviewRules.MIN_RATING] to
 *   [ReviewRules.MAX_RATING]; null when [count] is 0. The UI rounds it for display.
 */
data class RoleRating(val count: Int, val average: Double?) {
  companion object {
    /** No rating yet in this role. */
    val NONE = RoleRating(count = 0, average = null)
  }
}

/**
 * A user's average ratings in their two roles, kept by the Cloud Functions in the `trustSummaries`
 * collection.
 *
 * @property asLender the reviews written by the renters who rented from this user.
 * @property asRenter the reviews written by the lenders this user rented from.
 */
data class TrustSummary(val asLender: RoleRating, val asRenter: RoleRating) {
  companion object {
    /** A user nobody has rated yet, in either role. */
    val NONE = TrustSummary(asLender = RoleRating.NONE, asRenter = RoleRating.NONE)
  }
}
