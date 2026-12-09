// Co-authored-by: Copilot (Auto)
// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.ui.navigation

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.polybazaar.review.model.ReviewRole
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RoutesTest {

  @Test
  fun receivedRequests_encodesTheListingId() {
    assertEquals("received_requests/a%2Fb%3Fc%20d", Routes.receivedRequests("a/b?c d"))
  }

  @Test
  fun writeReview_encodesTheBookingId() {
    assertEquals("write_review/a%2Fb", Routes.writeReview("a/b"))
  }

  @Test
  fun reviews_buildsTheRouteOfTheUidAndRole() {
    assertEquals("reviews/uid-grace/RENTER", Routes.reviews("uid-grace", ReviewRole.RENTER))
    assertEquals("reviews/uid-grace/LENDER", Routes.reviews("uid-grace", ReviewRole.LENDER))
  }

  @Test
  fun reviews_encodesTheUid() {
    assertEquals("reviews/a%2Fb%20c/LENDER", Routes.reviews("a/b c", ReviewRole.LENDER))
  }
}
