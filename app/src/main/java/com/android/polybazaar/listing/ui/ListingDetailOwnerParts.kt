// Co-authored-by: Copilot (Auto)
// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.listing.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.polybazaar.R
import com.android.polybazaar.auth.ui.AuthRoundIconButton
import com.android.polybazaar.ui.theme.appBody
import com.android.polybazaar.ui.theme.appCaption
import com.android.polybazaar.ui.theme.appCardTitle
import com.android.polybazaar.ui.theme.appFine
import com.android.polybazaar.ui.theme.appNote
import com.android.polybazaar.ui.theme.pausedBadgeText

/**
 * The owner's ⋮ button on the photo area and its menu: Pause or Resume, and Delete. Delete only
 * asks [onDeleteRequest] to confirm; the listing is deleted once the owner confirms.
 *
 * @param enabled false while a pause or delete is being saved, so a second one cannot start.
 */
@Composable
internal fun OwnerMenu(
    isPaused: Boolean,
    enabled: Boolean,
    onSetPaused: (Boolean) -> Unit,
    onDeleteRequest: () -> Unit,
    modifier: Modifier = Modifier,
) {
  // Whether the menu is open is the screen's own state: the ViewModel only hears the choice.
  var expanded by remember { mutableStateOf(false) }
  Box(modifier = modifier) {
    AuthRoundIconButton(
        iconRes = R.drawable.ic_more_vertical,
        contentDescription = stringResource(R.string.listing_detail_owner_menu),
        onClick = { expanded = true },
        enabled = enabled,
        modifier = Modifier.testTag(ListingDetailScreenTags.OWNER_MENU_BUTTON),
    )
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = { expanded = false },
        shape = RoundedCornerShape(14.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
      // One item that flips, so the menu never offers what the listing already is.
      OwnerMenuItem(
          text =
              stringResource(
                  if (isPaused) R.string.listing_detail_resume else R.string.listing_detail_pause
              ),
          iconRes = if (isPaused) R.drawable.ic_play else R.drawable.ic_pause,
          color = MaterialTheme.colorScheme.onSurface,
          tag =
              if (isPaused) ListingDetailScreenTags.RESUME_ITEM
              else ListingDetailScreenTags.PAUSE_ITEM,
          onClick = {
            expanded = false
            onSetPaused(!isPaused)
          },
      )
      OwnerMenuItem(
          text = stringResource(R.string.listing_detail_delete),
          iconRes = R.drawable.ic_trash,
          color = MaterialTheme.colorScheme.error,
          tag = ListingDetailScreenTags.DELETE_ITEM,
          onClick = {
            expanded = false
            onDeleteRequest()
          },
      )
    }
  }
}

/** A 48dp menu row with its icon before the text, both in [color]. */
@Composable
private fun OwnerMenuItem(
    text: String,
    iconRes: Int,
    color: Color,
    tag: String,
    onClick: () -> Unit,
) {
  DropdownMenuItem(
      text = {
        Text(
            text = text,
            color = color,
            style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
            fontWeight = FontWeight.SemiBold,
        )
      },
      // Decorative: the text says what the item does.
      leadingIcon = {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = color,
            modifier = Modifier.size(17.dp),
        )
      },
      onClick = onClick,
      modifier = Modifier.testTag(tag),
  )
}

/**
 * Asks the owner to confirm the delete, which cannot be undone. Both buttons are text buttons (48dp
 * touch target), as in the Figma "Owner delete confirm".
 */
@Composable
internal fun DeleteListingDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
  AlertDialog(
      onDismissRequest = onDismiss,
      containerColor = MaterialTheme.colorScheme.surface,
      shape = RoundedCornerShape(20.dp),
      modifier = Modifier.testTag(ListingDetailScreenTags.DELETE_DIALOG),
      title = {
        Text(
            text = stringResource(R.string.listing_detail_delete_title),
            color = MaterialTheme.colorScheme.onSurface,
            style = LocalTextStyle.current.merge(MaterialTheme.typography.appCardTitle),
            fontWeight = FontWeight.Bold,
        )
      },
      text = {
        Text(
            text = stringResource(R.string.listing_detail_delete_text),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
            lineHeight = 18.sp,
        )
      },
      confirmButton = {
        TextButton(
            onClick = onConfirm,
            modifier = Modifier.testTag(ListingDetailScreenTags.DELETE_CONFIRM),
        ) {
          Text(
              text = stringResource(R.string.listing_detail_delete_confirm),
              color = MaterialTheme.colorScheme.error,
              style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
              fontWeight = FontWeight.SemiBold,
          )
        }
      },
      dismissButton = {
        TextButton(
            onClick = onDismiss,
            modifier = Modifier.testTag(ListingDetailScreenTags.DELETE_CANCEL),
        ) {
          Text(
              text = stringResource(R.string.listing_detail_delete_cancel),
              color = MaterialTheme.colorScheme.primary,
              style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
              fontWeight = FontWeight.SemiBold,
          )
        }
      },
  )
}

/**
 * Opens the requests renters made on the listing, where the owner accepts the ones they want.
 * Styled like the renter's "Message lender".
 */
@Composable
internal fun BookingRequestsButton(onClick: () -> Unit) {
  OutlinedButton(
      onClick = onClick,
      modifier = Modifier.fillMaxWidth().testTag(ListingDetailScreenTags.BOOKING_REQUESTS_BUTTON),
      shape = RoundedCornerShape(10.dp),
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
      colors =
          ButtonDefaults.outlinedButtonColors(
              containerColor = MaterialTheme.colorScheme.surface,
              contentColor = MaterialTheme.colorScheme.primary,
          ),
  ) {
    // Decorative: the text says what the button does.
    Icon(
        painter = painterResource(R.drawable.ic_calendar),
        contentDescription = null,
        modifier = Modifier.size(17.dp),
    )
    Text(
        text = stringResource(R.string.listing_detail_booking_requests),
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 8.dp),
    )
  }
}

/**
 * The listing's status pill, "Paused" by default, next to the condition badge and with its size.
 * The Toolbox shows it on paused rows too.
 *
 * @param modifier for the screen's own test tag, for example.
 * @param verticalPadding inside the pill. The Toolbox passes 0.dp so a paused row is as tall as an
 *   active one: the badge's line is then as tall as the title's.
 * @param text the pill's text, for example the detail's "Waiting to sync" in the same style.
 */
@Composable
internal fun ListingStatusBadge(
    modifier: Modifier = Modifier,
    verticalPadding: Dp = 7.dp,
    @StringRes text: Int = R.string.listing_detail_paused,
) {
  Text(
      text = stringResource(text).uppercase(),
      color = MaterialTheme.colorScheme.pausedBadgeText,
      style = LocalTextStyle.current.merge(MaterialTheme.typography.appFine),
      fontWeight = FontWeight.SemiBold,
      maxLines = 1,
      modifier =
          modifier
              .background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
              .padding(horizontal = 10.dp, vertical = verticalPadding),
  )
}

/**
 * Why a paused listing cannot be booked, under the title: [text] tells the owner how to resume it,
 * or a renter that the lender isn't taking bookings.
 */
@Composable
internal fun PausedNotice(text: String) {
  Row(
      modifier =
          Modifier.fillMaxWidth()
              .background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(14.dp))
              .padding(12.dp)
              .testTag(ListingDetailScreenTags.PAUSED_NOTICE),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    // Decorative: the title says the listing is paused.
    Icon(
        painter = painterResource(R.drawable.ic_pause),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(18.dp),
    )
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
      Text(
          text = stringResource(R.string.listing_detail_paused_title),
          color = MaterialTheme.colorScheme.onSurface,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
          fontWeight = FontWeight.SemiBold,
      )
      Text(
          text = text,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appCaption),
          lineHeight = 17.sp,
      )
    }
  }
}
