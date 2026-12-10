// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.safety.model

/**
 * Report rules shared by the report dialog and the repository; the same as `validReport` in
 * firestore.rules, which refuses any report the app would let through otherwise.
 */
object ReportRules {
  /** The most [Report.details] may hold once trimmed; firestore.rules allows the same. */
  const val MAX_DETAILS_LENGTH = 1000

  /**
   * The length [MAX_DETAILS_LENGTH] applies to: the trimmed details, as saved, in UTF-16 units, as
   * [String.length] counts them and as the rules' `size()` does, so an emoji counts as 2.
   */
  fun countedLength(details: String): Int = details.trim().length

  /** Whether [reason] needs details: only [ReportReason.OTHER] does. */
  fun needsDetails(reason: ReportReason): Boolean = reason == ReportReason.OTHER

  /**
   * Whether [details] fit in [MAX_DETAILS_LENGTH], and are not blank when [reason] needs them
   * ([needsDetails]). Blank details are otherwise fine: they are left out.
   */
  fun isValid(reason: ReportReason, details: String): Boolean {
    val length = countedLength(details)
    return length <= MAX_DETAILS_LENGTH && (length > 0 || !needsDetails(reason))
  }
}
