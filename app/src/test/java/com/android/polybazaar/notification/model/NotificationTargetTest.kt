// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.notification.model

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NotificationTargetTest {

  @Test
  fun everyTarget_survivesTheIntent() {
    for (target in
        listOf(
            NotificationTarget.Conversation("listing-1", "renter-1"),
            NotificationTarget.ReceivedRequests("listing-1"),
            NotificationTarget.RenterBookings,
        )) {
      val tap = NotificationTap(recipientUid = "uid-1", target = target)

      assertEquals(tap, NotificationTap.from(tap.putInto(Intent())))
    }
  }

  @Test
  fun anIntentWithoutATap_hasNone() {
    assertNull(NotificationTap.from(Intent()))
  }

  @Test
  fun anIncompleteTap_isNone() {
    val intent =
        NotificationTap("uid-1", NotificationTarget.Conversation("listing-1", "renter-1"))
            .putInto(Intent())

    assertNull(
        NotificationTap.from(Intent(intent).apply { removeExtra(NotificationTap.EXTRA_RENTER_UID) })
    )
    assertNull(
        NotificationTap.from(
            Intent(intent).apply { removeExtra(NotificationTap.EXTRA_RECIPIENT_UID) }
        )
    )
    assertNull(
        NotificationTap.from(
            Intent(intent).putExtra(NotificationTap.EXTRA_TARGET, "listing_detail")
        )
    )
  }

  @Test
  fun aTapWithABlankId_isNone() {
    val intent =
        NotificationTap("uid-1", NotificationTarget.Conversation("listing-1", "renter-1"))
            .putInto(Intent())

    for (key in
        listOf(
            NotificationTap.EXTRA_RECIPIENT_UID,
            NotificationTap.EXTRA_LISTING_ID,
            NotificationTap.EXTRA_RENTER_UID,
        )) {
      assertNull(key, NotificationTap.from(Intent(intent).putExtra(key, " ")))
    }
  }

  @Test
  fun aHomeTap_carriesNoTarget_soTheAppOpensAsFromItsIcon() {
    val intent = NotificationTap("admin-1", NotificationTarget.Home).putInto(Intent())

    assertNull(NotificationTap.from(intent))
  }
}
