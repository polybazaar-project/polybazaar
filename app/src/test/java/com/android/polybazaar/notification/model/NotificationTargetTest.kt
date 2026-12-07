// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.notification.model

import android.content.Intent
import android.os.Bundle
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
  fun aLaunch_carriesItsTap() {
    val tap = NotificationTap("uid-1", NotificationTarget.RenterBookings)

    assertEquals(tap, NotificationTap.fromLaunch(tap.putInto(Intent())))
  }

  @Test
  fun aLaunchFromRecents_carriesNoTap() {
    val intent =
        NotificationTap("uid-1", NotificationTarget.RenterBookings)
            .putInto(Intent())
            .addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)

    assertNull(NotificationTap.fromLaunch(intent))
  }

  @Test
  fun atCreate_onALaunch_isTheTapItLaunchedWith() {
    val tap = NotificationTap("uid-1", NotificationTarget.RenterBookings)

    assertEquals(tap, NotificationTap.atCreate(null, tap.putInto(Intent())))
  }

  @Test
  fun atCreate_onRecreation_isTheSavedTap_notTheLaunchOne() {
    val launch = NotificationTap("uid-1", NotificationTarget.RenterBookings).putInto(Intent())
    val pending = NotificationTap("uid-1", NotificationTarget.ReceivedRequests("listing-1"))
    val saved = Bundle().also(pending::saveInto)

    assertEquals(pending, NotificationTap.atCreate(saved, launch))
  }

  @Test
  fun atCreate_onRecreation_withNothingSaved_hasNoTap() {
    val launch = NotificationTap("uid-1", NotificationTarget.RenterBookings).putInto(Intent())

    assertNull(NotificationTap.atCreate(Bundle(), launch))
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
