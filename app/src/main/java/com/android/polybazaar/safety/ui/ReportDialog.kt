// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.safety.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.android.polybazaar.R
import com.android.polybazaar.error.ui.message
import com.android.polybazaar.safety.model.ReportReason
import com.android.polybazaar.safety.model.ReportRules
import com.android.polybazaar.safety.viewmodel.ReportOutcome
import com.android.polybazaar.safety.viewmodel.ReportUiState
import com.android.polybazaar.safety.viewmodel.ReportViewModel
import com.android.polybazaar.ui.theme.appBody
import com.android.polybazaar.ui.theme.appCardTitle
import com.android.polybazaar.ui.theme.appFine
import com.android.polybazaar.ui.theme.appNote
import com.android.polybazaar.ui.theme.appNoteMultiline

object ReportDialogTags {
  const val DIALOG = "report_dialog"
  const val DETAILS_FIELD = "report_details_field"
  const val DETAILS_LABEL = "report_details_label"
  const val DETAILS_ERROR = "report_details_error"
  const val DETAILS_COUNTER = "report_details_counter"
  const val ALSO_BLOCK = "report_also_block"
  const val ERROR = "report_error"
  const val SEND = "report_send"
  const val CANCEL = "report_cancel"

  fun reason(reason: ReportReason) = "report_reason_${reason.name}"
}

/** The text each [ReportReason] is offered with. */
@get:StringRes
private val ReportReason.labelRes: Int
  get() =
      when (this) {
        ReportReason.SPAM -> R.string.report_reason_spam
        ReportReason.HARASSMENT -> R.string.report_reason_harassment
        ReportReason.SCAM -> R.string.report_reason_scam
        ReportReason.INAPPROPRIATE -> R.string.report_reason_inappropriate
        ReportReason.OTHER -> R.string.report_reason_other
      }

/**
 * Asks why [username] is reported, with optional details (required for "Other") and "Also block
 * this user", ticked by default, as in the Figma "Report dialog" frames (#649). While sending,
 * everything is disabled and Send says so; a failure shows under the form with the text kept.
 */
@Composable
fun ReportDialog(
    state: ReportUiState,
    username: String,
    onReasonChange: (ReportReason) -> Unit,
    onDetailsChange: (String) -> Unit,
    onAlsoBlockChange: (Boolean) -> Unit,
    onSend: () -> Unit,
    onDismiss: () -> Unit,
) {
  Dialog(onDismissRequest = onDismiss) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag(ReportDialogTags.DIALOG),
    ) {
      ReportDialogContent(
          state = state,
          username = username,
          onReasonChange = onReasonChange,
          onDetailsChange = onDetailsChange,
          onAlsoBlockChange = onAlsoBlockChange,
          onSend = onSend,
          onDismiss = onDismiss,
      )
    }
  }
}

/**
 * What [ReportDialog] shows: the title, the form, and Cancel and Send. Apart from the dialog
 * window, so that tests can show it: under Robolectric, a text field in a dialog window never lets
 * Compose go idle.
 */
@Composable
internal fun ReportDialogContent(
    state: ReportUiState,
    username: String,
    onReasonChange: (ReportReason) -> Unit,
    onDetailsChange: (String) -> Unit,
    onAlsoBlockChange: (Boolean) -> Unit,
    onSend: () -> Unit,
    onDismiss: () -> Unit,
) {
  val enabled = !state.isSending
  Column(modifier = Modifier.padding(top = 24.dp, start = 24.dp, end = 24.dp, bottom = 12.dp)) {
    Text(
        text = stringResource(R.string.report_dialog_title, username),
        color = MaterialTheme.colorScheme.onSurface,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appCardTitle),
        fontWeight = FontWeight.Bold,
    )
    // Scrolls on a small screen or in landscape, where the form is taller than the dialog; the
    // buttons stay in view under it.
    Column(
        modifier =
            Modifier.weight(1f, fill = false)
                .padding(top = 12.dp)
                .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text(
          text = stringResource(R.string.report_dialog_text),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appNoteMultiline),
      )
      Column(modifier = Modifier.selectableGroup()) {
        ReportReason.entries.forEach { reason ->
          ReasonRow(
              reason = reason,
              selected = state.reason == reason,
              enabled = enabled,
              onClick = { onReasonChange(reason) },
          )
        }
      }
      Details(state = state, enabled = enabled, onDetailsChange = onDetailsChange)
      // Someone already blocked isn't offered to be blocked again.
      if (!state.alreadyBlocked) {
        AlsoBlock(checked = state.alsoBlock, enabled = enabled, onChange = onAlsoBlockChange)
      }
      state.error?.let {
        Text(
            text = it.message(),
            color = MaterialTheme.colorScheme.error,
            style = LocalTextStyle.current.merge(MaterialTheme.typography.appNoteMultiline),
            modifier =
                Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                    .testTag(ReportDialogTags.ERROR),
        )
      }
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
    ) {
      TextButton(
          onClick = onDismiss,
          enabled = enabled,
          modifier = Modifier.testTag(ReportDialogTags.CANCEL),
      ) {
        ButtonText(stringResource(R.string.block_dialog_cancel))
      }
      TextButton(
          onClick = onSend,
          enabled = state.canSend,
          modifier = Modifier.testTag(ReportDialogTags.SEND),
      ) {
        ButtonText(
            stringResource(
                if (state.isSending) R.string.report_dialog_sending else R.string.report_dialog_send
            )
        )
      }
    }
  }
}

/** One reason: the whole 48dp row is the touch target, and TalkBack reads it as a radio. */
@Composable
private fun ReasonRow(
    reason: ReportReason,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
  Row(
      modifier =
          Modifier.fillMaxWidth()
              .heightIn(min = 48.dp)
              .selectable(
                  selected = selected,
                  onClick = onClick,
                  enabled = enabled,
                  role = Role.RadioButton,
              )
              .testTag(ReportDialogTags.reason(reason)),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    // onClick null: the row handles the click, so the button isn't a second touch target.
    RadioButton(selected = selected, onClick = null, enabled = enabled)
    Text(
        text = stringResource(reason.labelRes),
        color = MaterialTheme.colorScheme.onSurface.dim(enabled),
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
        modifier = Modifier.padding(start = 12.dp),
    )
  }
}

/**
 * The details label, optional or required, the field, and under it why the details aren't valid and
 * the counter. "Add a few words" only shows once a reason that needs them is chosen.
 */
@Composable
private fun Details(state: ReportUiState, enabled: Boolean, onDetailsChange: (String) -> Unit) {
  val missing = state.detailsRequired && state.detailsLength == 0
  val tooLong = state.detailsLength > ReportRules.MAX_DETAILS_LENGTH
  val invalid = missing || tooLong
  Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(
        text =
            stringResource(
                if (state.detailsRequired) R.string.report_details_required
                else R.string.report_details_optional
            ),
        color = MaterialTheme.colorScheme.onSurface,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.testTag(ReportDialogTags.DETAILS_LABEL),
    )
    val shape = RoundedCornerShape(12.dp)
    val textStyle = MaterialTheme.typography.appNoteMultiline
    BasicTextField(
        value = state.details,
        onValueChange = onDetailsChange,
        enabled = enabled,
        textStyle = textStyle.copy(color = MaterialTheme.colorScheme.onSurface.dim(enabled)),
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        modifier = Modifier.fillMaxWidth().testTag(ReportDialogTags.DETAILS_FIELD),
        decorationBox = { innerTextField ->
          Box(
              modifier =
                  Modifier.fillMaxWidth()
                      .heightIn(min = 72.dp)
                      .background(MaterialTheme.colorScheme.background, shape)
                      .border(
                          1.dp,
                          if (invalid) MaterialTheme.colorScheme.error
                          else MaterialTheme.colorScheme.outline,
                          shape,
                      )
                      .padding(10.dp)
          ) {
            if (state.details.isEmpty()) {
              Text(
                  text = stringResource(R.string.report_details_placeholder),
                  style = textStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
              )
            }
            innerTextField()
          }
        },
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      Box(modifier = Modifier.weight(1f)) {
        if (missing) {
          Text(
              text = stringResource(R.string.report_details_missing),
              color = MaterialTheme.colorScheme.error,
              style = LocalTextStyle.current.merge(MaterialTheme.typography.appFine),
              modifier = Modifier.testTag(ReportDialogTags.DETAILS_ERROR),
          )
        }
      }
      Text(
          text =
              stringResource(
                  R.string.common_count_format,
                  state.detailsLength,
                  ReportRules.MAX_DETAILS_LENGTH,
              ),
          color =
              if (tooLong) MaterialTheme.colorScheme.error
              else MaterialTheme.colorScheme.onSurfaceVariant,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appFine),
          modifier = Modifier.testTag(ReportDialogTags.DETAILS_COUNTER),
      )
    }
  }
}

/** "Also block this user": the whole row toggles, and TalkBack reads it as a checkbox. */
@Composable
private fun AlsoBlock(checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
  Row(
      modifier =
          Modifier.fillMaxWidth()
              .heightIn(min = 48.dp)
              .toggleable(
                  value = checked,
                  onValueChange = onChange,
                  enabled = enabled,
                  role = Role.Checkbox,
              )
              .testTag(ReportDialogTags.ALSO_BLOCK),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
    Text(
        text = stringResource(R.string.report_also_block),
        color = MaterialTheme.colorScheme.onSurface.dim(enabled),
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
        modifier = Modifier.padding(start = 12.dp),
    )
  }
}

@Composable
private fun ButtonText(text: String) {
  Text(
      text = text,
      style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
      fontWeight = FontWeight.SemiBold,
  )
}

/** This color, faded while the form is disabled, as Material fades disabled text. */
private fun Color.dim(enabled: Boolean): Color = if (enabled) this else copy(alpha = 0.38f)

/**
 * [ReportDialog] for [viewModel] while it is open, for the user named [username] (or "this user"
 * while their profile loads). Once a report is sent, [onOutcome] is given the message to show,
 * once.
 */
@Composable
fun ReportUserDialog(viewModel: ReportViewModel, username: String?, onOutcome: (String) -> Unit) {
  val state by viewModel.uiState.collectAsState()
  val name = username ?: stringResource(R.string.report_someone)
  val message =
      when (state.outcome) {
        ReportOutcome.SENT -> stringResource(R.string.report_sent)
        ReportOutcome.SENT_AND_BLOCKED -> stringResource(R.string.report_sent_blocked, name)
        ReportOutcome.SENT_BLOCK_FAILED -> stringResource(R.string.report_sent_block_failed, name)
        null -> null
      }
  LaunchedEffect(message) {
    if (message != null) {
      onOutcome(message)
      viewModel.outcomeShown()
    }
  }
  if (state.isOpen) {
    ReportDialog(
        state = state,
        username = name,
        onReasonChange = viewModel::selectReason,
        onDetailsChange = viewModel::updateDetails,
        onAlsoBlockChange = viewModel::setAlsoBlock,
        onSend = viewModel::send,
        onDismiss = viewModel::close,
    )
  }
}
