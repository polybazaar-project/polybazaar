// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.safety.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportRulesTest {
  @Test
  fun onlyOtherNeedsDetails() {
    assertTrue(ReportRules.needsDetails(ReportReason.OTHER))
    ReportReason.entries
        .filter { it != ReportReason.OTHER }
        .forEach { assertFalse(it.name, ReportRules.needsDetails(it)) }
  }

  @Test
  fun detailsAreOptionalForEveryReasonButOther() {
    ReportReason.entries
        .filter { it != ReportReason.OTHER }
        .forEach {
          assertTrue(it.name, ReportRules.isValid(it, ""))
          assertTrue(it.name, ReportRules.isValid(it, "   "))
        }
  }

  @Test
  fun otherNeedsDetailsThatAreNotBlank() {
    assertFalse(ReportRules.isValid(ReportReason.OTHER, ""))
    assertFalse(ReportRules.isValid(ReportReason.OTHER, " \n "))
    assertTrue(ReportRules.isValid(ReportReason.OTHER, "Asked for my password"))
  }

  @Test
  fun detailsMayHoldUpToTheLimitOnceTrimmed() {
    val longest = "x".repeat(ReportRules.MAX_DETAILS_LENGTH)
    assertTrue(ReportRules.isValid(ReportReason.SPAM, longest))
    assertTrue(ReportRules.isValid(ReportReason.SPAM, "  $longest\n"))
    assertFalse(ReportRules.isValid(ReportReason.SPAM, "${longest}x"))
  }

  @Test
  fun countedLengthIsTheTrimmedLengthInUtf16Units() {
    assertEquals(2, ReportRules.countedLength("  hi "))
    // An emoji is two UTF-16 units, as the rules' size() counts it.
    assertEquals(2, ReportRules.countedLength("😀"))
  }

  @Test
  fun reasonNamesAreTheOnesTheRulesAccept() {
    assertEquals(
        listOf("SPAM", "HARASSMENT", "SCAM", "INAPPROPRIATE", "OTHER"),
        ReportReason.entries.map { it.name },
    )
  }
}
