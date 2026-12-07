// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.safety.model

/**
 * Why a user reports another.
 *
 * The names are the strings stored in a report's `reason` field, and `firestore.rules` accepts only
 * these: renaming or adding a value needs the same change there.
 */
enum class ReportReason {
  SPAM,
  HARASSMENT,
  SCAM,
  INAPPROPRIATE,
  /** Needs [Report.details] saying what happened ([ReportRules.isValid]). */
  OTHER,
}

/** Where the reported behaviour happened, when the report was made from there. */
sealed interface ReportContext {
  /** A conversation between the reporter and the reported user. */
  data class Conversation(val conversationId: String) : ReportContext

  /** A listing of the reported user. */
  data class Listing(val listingId: String) : ReportContext
}

/**
 * The signed-in user's report of [reportedUid], for moderators, who read it in the Firebase
 * console. Once sent, nobody can read or change it from the app, its reporter included.
 *
 * @param details what happened, in the reporter's words; blank for none. Required for
 *   [ReportReason.OTHER].
 */
data class Report(
    val reportedUid: String,
    val reason: ReportReason,
    val details: String = "",
    val context: ReportContext? = null,
)
