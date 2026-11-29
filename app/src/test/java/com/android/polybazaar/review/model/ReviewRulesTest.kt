// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.review.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewRulesTest {

  @Test
  fun isValidRating_acceptsOneAndFive() {
    assertTrue(ReviewRules.isValidRating(ReviewRules.MIN_RATING))
    assertTrue(ReviewRules.isValidRating(ReviewRules.MAX_RATING))
  }

  @Test
  fun isValidRating_refusesZeroSixAndNegative() {
    assertFalse(ReviewRules.isValidRating(0))
    assertFalse(ReviewRules.isValidRating(6))
    assertFalse(ReviewRules.isValidRating(-1))
  }

  @Test
  fun countedLength_ignoresWhitespaceAtBothEnds() {
    assertEquals(5, ReviewRules.countedLength("  \n great \t "))
  }

  @Test
  fun countedLength_countsUtf16Units() {
    assertEquals(2, ReviewRules.countedLength("😀"))
  }

  @Test
  fun isValidComment_acceptsEmptyAndWhitespaceOnly() {
    assertEquals(0, ReviewRules.countedLength("   "))
    assertTrue(ReviewRules.isValidComment(""))
    assertTrue(ReviewRules.isValidComment("   "))
  }

  @Test
  fun isValidComment_appliesTheLimitToTheCountedLength() {
    val max = "a".repeat(ReviewRules.MAX_COMMENT_LENGTH)

    assertTrue(ReviewRules.isValidComment(max))
    assertTrue(ReviewRules.isValidComment("  $max  "))
    assertFalse(ReviewRules.isValidComment(max + "a"))
  }

  @Test
  fun isValidComment_countsAnEmojiAsTwo() {
    val oneUnderMax = "a".repeat(ReviewRules.MAX_COMMENT_LENGTH - 1)

    assertFalse(ReviewRules.isValidComment(oneUnderMax + "😀"))
  }
}
