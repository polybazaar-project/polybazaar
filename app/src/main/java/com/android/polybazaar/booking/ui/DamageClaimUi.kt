// Co-authored-by: Copilot (Auto)
// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.booking.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.android.polybazaar.R
import com.android.polybazaar.booking.model.DamageClaim
import com.android.polybazaar.booking.model.DamageClaimRules
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.ui.message
import com.android.polybazaar.listing.model.formatChf
import com.android.polybazaar.listing.ui.FormTextField
import com.android.polybazaar.ui.theme.appCaption
import com.android.polybazaar.ui.theme.appFine
import com.android.polybazaar.ui.theme.appIntro
import com.android.polybazaar.ui.theme.appNote

/** Test tags of the damage report (#32). */
object DamageClaimTags {
  const val REPORT_BUTTON = "booking_damage_report_button"
  const val FORM = "booking_damage_form"
  const val NOTE_FIELD = "booking_damage_note_field"
  const val SEND = "booking_damage_send"
  const val CANCEL = "booking_damage_cancel"
  const val SUMMARY = "booking_damage_summary"
}

/**
 * The lender's "Report damage" at the return step (#32): a button that unfolds, inside the booking
 * card, the agreed amount, a note and Send. Inline rather than in a dialog, so the keyboard pushes
 * the page up instead of covering a dialog. [retry] turns the button into "Report damage again"
 * after a report failed, the form refilled with [lastNote].
 *
 * @param amount the compensation agreed on the booking, which the report claims.
 * @param onSend sends the report with its note.
 * @param error why the last report was refused, shown above the button and the form, or null.
 */
@Composable
internal fun ReportDamageButton(
    bookingId: String,
    amount: Double,
    retry: Boolean,
    lastNote: String?,
    onSend: (String) -> Unit,
    error: AppError? = null,
) {
  // Saveable and keyed by booking, so the form survives a rotation and never opens on another one.
  var open by rememberSaveable(bookingId) { mutableStateOf(false) }
  var note by rememberSaveable(bookingId, lastNote) { mutableStateOf(lastNote.orEmpty()) }
  // Same look and tag as the card's other confirmation errors, only placed with the report.
  error?.let {
    Text(
        text = it.message(),
        color = MaterialTheme.colorScheme.error,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
        modifier = Modifier.padding(top = 8.dp).testTag(BookingListScreenTags.CONFIRMATION_ERROR),
    )
  }
  if (!open) {
    OutlinedButton(
        onClick = { open = true },
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
        modifier =
            Modifier.fillMaxWidth().padding(top = 8.dp).testTag(DamageClaimTags.REPORT_BUTTON),
    ) {
      Text(
          text =
              stringResource(
                  if (retry) R.string.booking_damage_report_again
                  else R.string.booking_report_damage
              ),
          color = MaterialTheme.colorScheme.error,
          fontWeight = FontWeight.Bold,
      )
    }
    return
  }
  Column(
      modifier = Modifier.fillMaxWidth().padding(top = 12.dp).testTag(DamageClaimTags.FORM),
      verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Text(
        text = stringResource(R.string.booking_damage_form_text, formatChf(amount)),
        color = MaterialTheme.colorScheme.onSurface,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
    )
    FormTextField(
        value = note,
        // Capped at the limit, so the counter can never go over it.
        onValueChange = { note = it.take(DamageClaimRules.MAX_NOTE_LENGTH) },
        placeholder = stringResource(R.string.booking_damage_note_placeholder),
        tag = DamageClaimTags.NOTE_FIELD,
        singleLine = false,
        // About three lines, so a short description fits without scrolling.
        minHeight = 72.dp,
    )
    Text(
        text =
            stringResource(
                R.string.booking_damage_note_counter,
                note.length,
                DamageClaimRules.MAX_NOTE_LENGTH,
            ),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appFine),
    )
    PaymentOutsideTheApp()
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      Button(
          onClick = {
            open = false
            onSend(note)
          },
          // Send only a note the repository and the rules accept.
          enabled = DamageClaimRules.isValidNote(note),
          colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
          modifier = Modifier.weight(1f).testTag(DamageClaimTags.SEND),
      ) {
        Text(stringResource(R.string.booking_damage_send))
      }
      TextButton(onClick = { open = false }, modifier = Modifier.testTag(DamageClaimTags.CANCEL)) {
        // The app's colours, not Material's default purple.
        Text(
            stringResource(R.string.booking_damage_cancel),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

/** The damage report on a booking, the same for the lender and the renter (#32). */
@Composable
internal fun DamageClaimSummary(claim: DamageClaim) {
  val shape = RoundedCornerShape(14.dp)
  Column(
      modifier =
          Modifier.fillMaxWidth()
              .padding(top = 12.dp)
              .background(MaterialTheme.colorScheme.background, shape)
              .border(1.dp, MaterialTheme.colorScheme.outline, shape)
              .padding(12.dp)
              .testTag(DamageClaimTags.SUMMARY),
      verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    Text(
        text = stringResource(R.string.booking_damage_reported_title),
        color = MaterialTheme.colorScheme.error,
        fontWeight = FontWeight.Bold,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
    )
    Text(
        text = stringResource(R.string.booking_damage_reported_amount, formatChf(claim.amount)),
        color = MaterialTheme.colorScheme.onSurface,
        fontWeight = FontWeight.Bold,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appIntro),
    )
    Text(
        text = claim.note,
        color = MaterialTheme.colorScheme.onSurface,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
    )
    PaymentOutsideTheApp()
  }
}

/** The story's rule (#32): the app records the claim, the two parties settle it themselves. */
@Composable
private fun PaymentOutsideTheApp() {
  Text(
      text = stringResource(R.string.booking_damage_payment),
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      style = LocalTextStyle.current.merge(MaterialTheme.typography.appCaption),
  )
}
