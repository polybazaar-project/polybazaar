// Co-authored-by: Claude Code (Claude Opus 5.5)
// Co-authored-by: Copilot (Auto)
// Co-authored-by: Copilot GPT-5.6 Terra
package com.android.polybazaar.listing.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import com.android.polybazaar.R
import com.android.polybazaar.listing.model.ListingCategory
import com.android.polybazaar.listing.viewmodel.ListingFormUiState
import com.android.polybazaar.ui.theme.appCaptionMultiline
import com.android.polybazaar.ui.theme.appFine
import com.android.polybazaar.ui.theme.appNote
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal enum class InvalidListingField {
  TITLE,
  DESCRIPTION,
  PRICE,
  CATEGORY,
  REFUND,
  RENTAL_DAYS,
  LOCATION,
}

internal class ListingErrorScroll(
    private val firstError: InvalidListingField?,
    private val canAttemptSave: Boolean,
    private val requester: BringIntoViewRequester,
    private val scope: CoroutineScope,
    private val onSave: () -> Unit,
) {
  fun Modifier.scrollToError(field: InvalidListingField): Modifier =
      if (field == firstError) bringIntoViewRequester(requester) else this

  fun save() {
    onSave()
    if (canAttemptSave && firstError != null) {
      scope.launch {
        withFrameNanos {}
        requester.bringIntoView()
      }
    }
  }
}

@Composable
internal fun rememberListingErrorScroll(
    uiState: ListingFormUiState,
    onSave: () -> Unit,
): ListingErrorScroll {
  val requester = remember { BringIntoViewRequester() }
  val scope = rememberCoroutineScope()
  val state = uiState.copy(saveAttempted = true)
  val firstError =
      when {
        state.showTitleError -> InvalidListingField.TITLE
        state.showDescriptionError -> InvalidListingField.DESCRIPTION
        state.showPriceError -> InvalidListingField.PRICE
        state.showCategoryError -> InvalidListingField.CATEGORY
        state.showRefundError -> InvalidListingField.REFUND
        state.showRentalDaysError -> InvalidListingField.RENTAL_DAYS
        state.showLocationNameError -> InvalidListingField.LOCATION
        else -> null
      }
  return ListingErrorScroll(firstError, uiState.canAttemptSave, requester, scope, onSave)
}

/**
 * The smallest height of a form field: one line of text with its padding, the same for every field
 * so fields side by side line up (#710).
 */
internal val FormFieldMinHeight = 48.dp

/**
 * The style of the text inside a form field, typed or chosen. Every field uses it, without the 24sp
 * line height of the surrounding text style, so their heights match at any font size (#710).
 */
internal val formFieldTextStyle: TextStyle
  @Composable get() = MaterialTheme.typography.appNote

/**
 * An error under a form field, on the listing form, sign-up and the photo picker. Its lines are as
 * close as the app's other captions: an error under a half-width field, such as the price, wraps
 * (#710).
 */
@Composable
internal fun FieldError(text: String, tag: String) {
  Text(
      text = text,
      color = MaterialTheme.colorScheme.error,
      style = LocalTextStyle.current.merge(MaterialTheme.typography.appCaptionMultiline),
      modifier = Modifier.testTag(tag),
  )
}

@Composable
internal fun FieldLabel(text: String, modifier: Modifier = Modifier) {
  Text(
      text = text.uppercase(),
      color = MaterialTheme.colorScheme.primary,
      style = LocalTextStyle.current.merge(MaterialTheme.typography.appFine),
      fontWeight = FontWeight.SemiBold,
      modifier = modifier,
  )
}

@Composable
internal fun FormField(
    label: String,
    modifier: Modifier = Modifier,
    labelTag: String? = null,
    counter: String? = null,
    counterTag: String? = null,
    labelAction: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
  Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      val tagModifier = if (labelTag != null) Modifier.testTag(labelTag) else Modifier
      // An action sits right after the label; the spacer then keeps the counter at the end.
      FieldLabel(
          text = label,
          modifier = if (labelAction == null) tagModifier.weight(1f) else tagModifier,
      )
      labelAction?.let {
        it()
        Spacer(modifier = Modifier.weight(1f))
      }
      counter?.let {
        Text(
            text = it,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = LocalTextStyle.current.merge(MaterialTheme.typography.appFine),
            modifier = if (counterTag != null) Modifier.testTag(counterTag) else Modifier,
        )
      }
    }
    content()
  }
}

@Composable
internal fun FormTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    tag: String,
    singleLine: Boolean = true,
    minHeight: Dp = 0.dp,
    keyboardType: KeyboardType = KeyboardType.Text,
    prefix: String? = null,
    onFocusLost: () -> Unit = {},
) {
  val textStyle = formFieldTextStyle
  // onFocusChanged also fires when the field is first composed, so only react to losing focus.
  var wasFocused by remember { mutableStateOf(false) }
  BasicTextField(
      value = value,
      onValueChange = onValueChange,
      singleLine = singleLine,
      textStyle = textStyle.copy(color = MaterialTheme.colorScheme.onSurface),
      cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
      keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
      modifier =
          Modifier.fillMaxWidth().testTag(tag).onFocusChanged { state ->
            if (wasFocused && !state.isFocused) onFocusLost()
            wasFocused = state.isFocused
          },
      decorationBox = { innerTextField ->
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .heightIn(min = max(minHeight, FormFieldMinHeight))
                    .background(MaterialTheme.colorScheme.background, RoundedCornerShape(14.dp))
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            // A one-line field is centred in its minimum height; a longer text starts at the top.
            verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
        ) {
          prefix?.let {
            Text(
                text = it,
                style =
                    textStyle.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold,
                    ),
            )
          }
          Box(modifier = Modifier.weight(1f)) {
            if (value.isEmpty()) {
              Text(
                  text = placeholder,
                  style = textStyle.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
              )
            }
            innerTextField()
          }
        }
      },
  )
}

@Composable
internal fun CategoryDropdown(
    selected: ListingCategory?,
    options: List<ListingCategory>,
    onSelect: (ListingCategory) -> Unit,
) {
  var expanded by remember { mutableStateOf(false) }
  // The menu is as wide as the field it opens from.
  var fieldWidth by remember { mutableStateOf(0.dp) }
  val density = LocalDensity.current
  Box(modifier = Modifier.onSizeChanged { fieldWidth = with(density) { it.width.toDp() } }) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(min = FormFieldMinHeight)
                .background(MaterialTheme.colorScheme.background, RoundedCornerShape(14.dp))
                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                .clickable(role = Role.DropdownList) { expanded = true }
                .padding(horizontal = 12.dp, vertical = 12.dp)
                .testTag(CreateListingScreenTags.CATEGORY_FIELD),
        verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
          text = stringResource(selected?.displayNameRes ?: R.string.listing_category_choose),
          color =
              if (selected == null) MaterialTheme.colorScheme.onSurfaceVariant
              else MaterialTheme.colorScheme.onSurface,
          style = formFieldTextStyle,
          maxLines = 1,
          modifier = Modifier.weight(1f),
      )
      Icon(
          painter = painterResource(R.drawable.ic_chevron_down),
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(16.dp),
      )
    }
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = { expanded = false },
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.width(fieldWidth),
    ) {
      options.forEach { option ->
        DropdownMenuItem(
            text = {
              Text(
                  text = stringResource(option.displayNameRes),
                  color = MaterialTheme.colorScheme.onSurface,
                  style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
              )
            },
            onClick = {
              onSelect(option)
              expanded = false
            },
            modifier = Modifier.testTag(CreateListingScreenTags.categoryOption(option)),
        )
      }
    }
  }
}
