// Co-authored-by: Claude Code (Claude Opus 5.5, Claude Sonnet 5.5)
// Co-authored-by: Copilot (Auto)
// Co-authored-by: Copilot (GPT-6 Luna)
package com.android.polybazaar.auth.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.android.polybazaar.R

/** Colors shared by the "Sign in" and "Create account" Figma frames. */
internal object AuthColors {
  val Background = com.android.polybazaar.ui.theme.Background
  val CardBackground = com.android.polybazaar.ui.theme.CardBackground
  val Outline = com.android.polybazaar.ui.theme.Outline
  val Accent = com.android.polybazaar.ui.theme.Accent
  val AccentContainer = com.android.polybazaar.ui.theme.AccentContainer
  /** The fill of a selected pill, such as a Browse category or a Toolbox filter. */
  val SelectedBackground = com.android.polybazaar.ui.theme.SelectedBackground
  val TextPrimary = com.android.polybazaar.ui.theme.TextPrimary
  /** The "Bazaar" half of the PolyBazaar wordmark. */
  val Wordmark = com.android.polybazaar.ui.theme.Wordmark
  val TextSecondary = com.android.polybazaar.ui.theme.TextSecondary
  val Danger = com.android.polybazaar.ui.theme.Danger
  val OfflineBanner = com.android.polybazaar.ui.theme.OfflineBanner
}

/** The rounded, outlined card holding an auth form. */
@Composable
internal fun AuthCard(content: @Composable ColumnScope.() -> Unit) {
  Column(
      modifier =
          Modifier.fillMaxWidth()
              .padding(horizontal = 18.dp, vertical = 10.dp)
              .background(AuthColors.CardBackground, RoundedCornerShape(20.dp))
              .border(1.dp, AuthColors.Outline, RoundedCornerShape(20.dp))
              .padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
      content = content,
  )
}

/**
 * The filled accent button that submits an auth form, with an optional [trailingIcon] after its
 * text (the arrow of "Choose dates" on the listing detail).
 */
@Composable
internal fun AuthPrimaryButton(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    @DrawableRes trailingIcon: Int? = null,
) {
  Button(
      onClick = onClick,
      enabled = enabled,
      modifier = modifier,
      shape = RoundedCornerShape(20.dp),
      colors =
          ButtonDefaults.buttonColors(
              containerColor = AuthColors.Accent,
              contentColor = Color.White,
              disabledContainerColor = AuthColors.Accent.copy(alpha = 0.5f),
              disabledContentColor = Color.White,
          ),
  ) {
    Text(text = text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    // Decorative: the text already says what the button does, so TalkBack skips the icon. Tinted
    // with the button's content colour (white), so it works on any background.
    trailingIcon?.let {
      Icon(
          painter = painterResource(it),
          contentDescription = null,
          modifier = Modifier.padding(start = 10.dp).size(17.dp),
      )
    }
  }
}

/**
 * Accent text link with a 48dp touch target, announced as a button by TalkBack. Faded when
 * disabled.
 */
@Composable
internal fun AuthLinkButton(
    text: String,
    onClick: () -> Unit,
    tag: String,
    enabled: Boolean = true,
) {
  TextButton(
      onClick = onClick,
      enabled = enabled,
      modifier = Modifier.testTag(tag).alpha(if (enabled) 1f else DISABLED_ALPHA),
      contentPadding = PaddingValues(horizontal = 4.dp),
  ) {
    Text(text = text, color = AuthColors.Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
  }
}

/** The outlined button next to [AuthPrimaryButton] that cancels a form. Faded when disabled. */
@Composable
internal fun AuthSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
  OutlinedButton(
      onClick = onClick,
      enabled = enabled,
      modifier = modifier.alpha(if (enabled) 1f else DISABLED_ALPHA),
      shape = RoundedCornerShape(20.dp),
      border = BorderStroke(1.dp, AuthColors.Outline),
      colors = ButtonDefaults.outlinedButtonColors(containerColor = AuthColors.CardBackground),
  ) {
    Text(text = text, color = AuthColors.Danger, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
  }
}

/** A 38dp round, outlined icon button, as used in the screen headers. Faded when disabled. */
@Composable
internal fun AuthRoundIconButton(
    @DrawableRes iconRes: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
  IconButton(
      onClick = onClick,
      enabled = enabled,
      modifier =
          modifier
              // The icon keeps its own colours (Color.Unspecified), so it is faded here instead.
              .alpha(if (enabled) 1f else DISABLED_ALPHA)
              .size(38.dp)
              .background(AuthColors.Background, CircleShape)
              .border(1.dp, AuthColors.Outline, CircleShape),
  ) {
    Icon(
        painter = painterResource(iconRes),
        contentDescription = contentDescription,
        tint = Color.Unspecified,
        modifier = Modifier.size(19.dp),
    )
  }
}

/** The round back arrow at the start of a screen header. */
@Composable
internal fun AuthBackButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
  AuthRoundIconButton(
      iconRes = R.drawable.ic_back_arrow,
      contentDescription = stringResource(R.string.auth_back),
      onClick = onClick,
      modifier = modifier,
      enabled = enabled,
  )
}

/** How faded a disabled button is. */
private const val DISABLED_ALPHA = 0.45f

/** A screen title with its eyebrow ("ACCOUNT" by default) above it. */
@Composable
internal fun AuthTitleGroup(
    title: String,
    eyebrow: String = stringResource(R.string.auth_account_eyebrow),
) {
  Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Text(
        text = eyebrow,
        color = AuthColors.Accent,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
    )
    Text(
        text = title,
        color = AuthColors.TextPrimary,
        fontSize = 22.sp,
        fontWeight = FontWeight.Bold,
    )
  }
}

@Composable
internal fun LabeledField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    tag: String,
    keyboardType: KeyboardType = KeyboardType.Text,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    readOnly: Boolean = false,
    minLines: Int = 1,
    counter: String? = null,
    counterTag: String? = null,
) {
  Column(
      modifier = Modifier.fillMaxWidth(),
      verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Text(
          text = label.uppercase(),
          color = AuthColors.Accent,
          fontSize = 11.sp,
          fontWeight = FontWeight.SemiBold,
          modifier = Modifier.weight(1f),
      )
      counter?.let {
        Text(
            text = it,
            color = AuthColors.TextSecondary,
            fontSize = 11.sp,
            modifier = if (counterTag != null) Modifier.testTag(counterTag) else Modifier,
        )
      }
    }
    // Multi-line fields (e.g. a bio) use regular body text, as in the Figma frames.
    val textStyle =
        if (minLines > 1) TextStyle(fontSize = 14.sp, lineHeight = 1.35.em)
        else TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        readOnly = readOnly,
        singleLine = minLines == 1,
        minLines = minLines,
        textStyle = textStyle.copy(color = AuthColors.TextPrimary),
        cursorBrush = SolidColor(AuthColors.Accent),
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        visualTransformation = visualTransformation,
        modifier = Modifier.fillMaxWidth().testTag(tag),
        decorationBox = { innerTextField ->
          Box(
              modifier =
                  Modifier.fillMaxWidth()
                      .background(AuthColors.Background, RoundedCornerShape(14.dp))
                      .border(1.dp, AuthColors.Outline, RoundedCornerShape(14.dp))
                      .padding(horizontal = 14.dp, vertical = 12.dp)
          ) {
            if (value.isEmpty()) {
              Text(text = placeholder, style = textStyle.copy(color = AuthColors.TextSecondary))
            }
            innerTextField()
          }
        },
    )
  }
}

/** The house icon and tagline at the bottom of the auth screens. */
@Composable
internal fun CommunityReassurance(modifier: Modifier = Modifier) {
  Column(
      modifier = modifier,
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Icon(
        painter = painterResource(R.drawable.ic_house),
        contentDescription = null,
        tint = Color.Unspecified,
        modifier = Modifier.size(20.dp),
    )
    Text(
        text = stringResource(R.string.auth_reassurance),
        color = AuthColors.TextSecondary,
        fontSize = 12.sp,
        lineHeight = 1.4.em,
        textAlign = TextAlign.Center,
    )
  }
}
