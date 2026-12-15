// Co-authored-by: Copilot (Auto)
// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.map.ui

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.android.polybazaar.R
import com.android.polybazaar.auth.ui.AuthPrimaryButton
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.ui.message
import com.android.polybazaar.map.model.Campus
import com.android.polybazaar.map.viewmodel.MapCentre
import com.android.polybazaar.map.viewmodel.RenterLocationViewModel
import com.android.polybazaar.ui.theme.appBody
import com.android.polybazaar.ui.theme.appCaption
import com.android.polybazaar.ui.theme.appCardTitle
import com.android.polybazaar.ui.theme.appNote
import com.android.polybazaar.ui.theme.appNoteMultiline
import kotlin.math.roundToInt

object MapLocationTags {
  const val REASON_CARD = "map_location_reason_card"
  const val CONTINUE_BUTTON = "map_location_continue_button"
  const val NOT_NOW_BUTTON = "map_location_not_now_button"
  const val CHOOSER_CARD = "map_campus_chooser_card"
  const val LOCATION_ERROR = "map_location_error"
  const val CANCEL_BUTTON = "map_campus_cancel_button"
  const val LOCATING_PILL = "map_locating_pill"
  const val CAMPUS_PILL = "map_campus_pill"
  const val CHANGE_BUTTON = "map_change_campus_button"

  /** Tag of the chooser's button for [campus]. */
  fun campusButton(campus: Campus) = "map_campus_button_${campus.name}"
}

/** What the location layer can ask for; every action does nothing by default. */
class MapLocationActions(
    val onContinue: () -> Unit = {},
    val onNotNow: () -> Unit = {},
    val onChooseCampus: (Campus) -> Unit = {},
    val onChangeCampus: () -> Unit = {},
    val onCancelChoice: () -> Unit = {},
)

/** Side margin of the cards and pills, the page margin of the other screens. */
private val PageMargin = 18.dp

/**
 * The most of the screen's height a bottom card takes, so a strip of dim stays above it to tap on
 * Browse even when the card scrolls, as in landscape (#716).
 */
private const val MAX_CARD_HEIGHT_FRACTION = 0.85f

/**
 * Whether any location is allowed: Android grants the approximate one with the precise one, and the
 * renter may allow only the approximate one.
 */
internal fun hasLocationPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED

/**
 * What Continue asks Android for (#665): the precise location, which only the renter sees, with the
 * approximate one, as Android requires both in one request; the renter can still choose
 * "Approximate" in the dialog.
 */
internal val LOCATION_PERMISSIONS =
    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)

/**
 * The actions of the location cards, wired to [viewModel]: Continue asks Android for the location,
 * whose answer goes to [viewModel]: granted if either the precise or the approximate one is
 * allowed. Already granted, the location is read straight away, without the explanation. Shared by
 * the map and Browse (#467).
 */
@Composable
fun rememberLocationActions(viewModel: RenterLocationViewModel): MapLocationActions {
  val context = LocalContext.current
  val alreadyGranted = hasLocationPermission(context)
  val requestPermission =
      rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
          results ->
        viewModel.onPermissionResult(results.values.any { it })
      }
  // Keyed on the permission, not run once: if the renter grants it in Android's settings while the
  // explanation is open, the next redraw shows "Finding your location…", so the location must be
  // read then too, or the pill would never go away.
  LaunchedEffect(alreadyGranted) {
    if (alreadyGranted && viewModel.centre.value == MapCentre.Undecided) {
      viewModel.onPermissionResult(true)
    }
  }
  // Remembered: MapLocationActions is a plain class of lambdas, so a new one on every redraw would
  // make Compose redraw the whole content each time the screen around it redraws.
  return remember(viewModel, requestPermission) {
    MapLocationActions(
        onContinue = { requestPermission.launch(LOCATION_PERMISSIONS) },
        onNotNow = { viewModel.onPermissionResult(false) },
        onChooseCampus = viewModel::chooseCampus,
        onChangeCampus = viewModel::changeCampus,
        onCancelChoice = viewModel::cancelCampusChoice,
    )
  }
}

/**
 * [centre] as a screen should show it: Undecided but granted is the frame before
 * [rememberLocationActions] starts reading, shown as Locating rather than flashing the explanation.
 */
@Composable
fun shownCentre(centre: MapCentre): MapCentre =
    if (centre == MapCentre.Undecided && hasLocationPermission(LocalContext.current))
        MapCentre.Locating
    else centre

/**
 * The location layer drawn over the map (#340): asks for the location once the renter read why, and
 * reports Android's answer to [viewModel], which decides the centre. Already granted, it skips the
 * explanation and reads the location straight away.
 */
@Composable
fun MapLocationLayer(viewModel: RenterLocationViewModel, modifier: Modifier = Modifier) {
  val centre by viewModel.centre.collectAsState()
  MapLocationContent(
      centre = shownCentre(centre),
      actions = rememberLocationActions(viewModel),
      modifier = modifier,
  )
}

/**
 * What the map shows over itself for [centre] (Figma "Map — …" frames): the reason before asking
 * for the location, "Finding your location…", the campus it shows with "Change", or the campus
 * chooser. Nothing once centred on the renter.
 */
@Composable
fun MapLocationContent(
    centre: MapCentre,
    actions: MapLocationActions,
    modifier: Modifier = Modifier,
) {
  Box(modifier = modifier.fillMaxSize()) {
    when (centre) {
      MapCentre.Locating -> LocatingPill()
      is MapCentre.OnCampus -> CampusPill(centre.campus, actions.onChangeCampus)
      else -> Unit
    }
    LocationCards(centre, actions)
  }
}

/**
 * The bottom card for [centre], over a dim: why the app asks for the location before asking, or the
 * campus chooser. Nothing for any other centre. Shared by the map and Browse (#467). The dim blocks
 * every touch on the screen behind it (#709).
 *
 * @param onDismiss called on a tap on the dim. Null keeps the card up, as the map does: it needs an
 *   answer.
 */
@Composable
fun BoxScope.LocationCards(
    centre: MapCentre,
    actions: MapLocationActions,
    onDismiss: (() -> Unit)? = null,
) {
  when (centre) {
    MapCentre.Undecided ->
        BottomCard(MapLocationTags.REASON_CARD, onDismiss) { ReasonContent(actions) }
    is MapCentre.NeedsChoice ->
        BottomCard(MapLocationTags.CHOOSER_CARD, onDismiss) {
          ChooserContent(centre.current, centre.locationError, actions)
        }
    else -> Unit
  }
}

/**
 * A card at the bottom of the screen, with the screen dimmed behind it. It takes at most
 * [MAX_CARD_HEIGHT_FRACTION] of the height, and its content scrolls when it is taller, as in
 * landscape (#716): its last button stays reachable, and the dim above it can still be tapped.
 *
 * @param onDismiss called on a tap on the dim; null to only block it.
 */
@Composable
private fun BoxScope.BottomCard(
    tag: String,
    onDismiss: (() -> Unit)?,
    content: @Composable ColumnScope.() -> Unit,
) {
  // Read at tap time: a new lambda on a redraw must not restart the gesture under the finger.
  val currentOnDismiss by rememberUpdatedState(onDismiss)
  Box(
      modifier =
          Modifier.fillMaxSize()
              .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f))
              .blockTouches { currentOnDismiss?.invoke() }
  )
  val shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
  Column(
      modifier =
          Modifier.align(Alignment.BottomCenter)
              .fillMaxWidth()
              .maxHeightFraction(MAX_CARD_HEIGHT_FRACTION)
              .background(MaterialTheme.colorScheme.surface, shape)
              .border(1.dp, MaterialTheme.colorScheme.outline, shape)
              .catchTouches()
              // After the background and border, so they stay on the card's edges while it scrolls.
              .verticalScroll(rememberScrollState())
              .padding(start = PageMargin, end = PageMargin, top = 12.dp, bottom = PageMargin)
              .testTag(tag),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    // Drag handle, decorative: the card can't be dragged away. On Browse a tap on the dim or Back
    // closes it; on the map an answer is needed.
    Box(
        modifier =
            Modifier.size(width = 36.dp, height = 4.dp)
                .background(MaterialTheme.colorScheme.outline, RoundedCornerShape(2.dp))
    )
    content()
  }
}

/**
 * Caps this element's height at [fraction] of the most it may take. Its parent must bound its
 * height, as the card's scroll needs anyway: the card is always in the screen's Box.
 */
private fun Modifier.maxHeightFraction(fraction: Float): Modifier =
    layout { measurable, constraints ->
      val maxHeight = (constraints.maxHeight * fraction).roundToInt()
      val placeable =
          measurable.measure(
              constraints.copy(
                  minHeight = minOf(constraints.minHeight, maxHeight),
                  maxHeight = maxHeight,
              )
          )
      layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }

/**
 * Takes every touch on this element, so nothing behind it gets a tap, a long press, a scroll or a
 * map gesture, and calls [onTap] after a tap: one finger, lifted without moving past the touch slop
 * and before the long-press timeout. A pointer modifier rather than a click, so TalkBack still
 * skips the dim.
 */
private fun Modifier.blockTouches(onTap: () -> Unit): Modifier =
    pointerInput(Unit) {
      awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        down.consume()
        var isTap = true
        var liftedAt = down.uptimeMillis
        do {
          val event = awaitPointerEvent()
          event.changes.forEach { change ->
            val moved =
                (change.position - down.position).getDistance() > viewConfiguration.touchSlop
            if (change.id != down.id || moved) isTap = false
            if (change.id == down.id) liftedAt = change.uptimeMillis
            change.consume()
          }
        } while (event.changes.any { it.pressed })
        // A finger held still past the timeout is a long press, not a tap.
        val held = liftedAt - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis
        if (isTap && !held) onTap()
      }
    }

/**
 * Makes this element the target of the touches on it, so a tap on the card's blank space doesn't
 * reach the dim beside it in the same box. Consumes nothing: the card's buttons still get theirs.
 */
private fun Modifier.catchTouches(): Modifier =
    pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false) } }

/** Why the map asks for the location, then Continue (Android's dialog) or Not now. */
@Composable
private fun ColumnScope.ReasonContent(actions: MapLocationActions) {
  CardHeader(
      icon = R.drawable.ic_map_pin,
      title = R.string.map_location_reason_title,
      text = R.string.map_location_reason_text,
  )
  AuthPrimaryButton(
      text = stringResource(R.string.map_location_continue),
      onClick = actions.onContinue,
      enabled = true,
      modifier = Modifier.fillMaxWidth().height(48.dp).testTag(MapLocationTags.CONTINUE_BUTTON),
  )
  CardTextButton(
      text = stringResource(R.string.map_location_not_now),
      onClick = actions.onNotNow,
      tag = MapLocationTags.NOT_NOW_BUTTON,
  )
}

/**
 * EPFL and UNIL, with [current] shown selected, and Cancel when there is a campus to go back to
 * (opened from "Change").
 */
@Composable
private fun ColumnScope.ChooserContent(
    current: Campus?,
    locationError: AppError?,
    actions: MapLocationActions,
) {
  CardHeader(
      icon = R.drawable.ic_campus,
      title = R.string.map_campus_title,
      text = R.string.map_campus_text,
  )
  // Says why the map didn't centre on the renter, who allowed the location (#377).
  locationError?.let {
    Text(
        text = it.message(),
        color = MaterialTheme.colorScheme.error,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
        modifier = Modifier.testTag(MapLocationTags.LOCATION_ERROR),
    )
  }
  Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Campus.entries.forEach { campus ->
      CampusButton(
          campus = campus,
          selected = campus == current,
          onClick = { actions.onChooseCampus(campus) },
      )
    }
  }
  if (current != null) {
    CardTextButton(
        text = stringResource(R.string.map_campus_cancel),
        onClick = actions.onCancelChoice,
        tag = MapLocationTags.CANCEL_BUTTON,
    )
  }
}

/** The tinted icon circle, the title and the explanation at the top of a bottom card. */
@Composable
private fun CardHeader(@DrawableRes icon: Int, @StringRes title: Int, @StringRes text: Int) {
  Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Box(
        modifier =
            Modifier.size(40.dp)
                .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
      // Decorative: the title says what the card is about.
      Icon(
          painter = painterResource(icon),
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(22.dp),
      )
    }
    Text(
        text = stringResource(title),
        color = MaterialTheme.colorScheme.onSurface,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appCardTitle),
        fontWeight = FontWeight.Bold,
    )
    Text(
        text = stringResource(text),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appNoteMultiline),
    )
  }
}

/** A campus as a full-width outlined button: its name, its area, and a check when selected. */
@Composable
private fun CampusButton(campus: Campus, selected: Boolean, onClick: () -> Unit) {
  val (name, area) =
      when (campus) {
        Campus.EPFL -> R.string.map_campus_epfl to R.string.map_campus_epfl_area
        Campus.UNIL -> R.string.map_campus_unil to R.string.map_campus_unil_area
      }
  OutlinedButton(
      onClick = onClick,
      modifier =
          Modifier.fillMaxWidth()
              .heightIn(min = 48.dp)
              // TalkBack says "selected" on the current campus, as the check shows it.
              .semantics { this.selected = selected }
              .testTag(MapLocationTags.campusButton(campus)),
      shape = RoundedCornerShape(20.dp),
      border =
          BorderStroke(
              1.dp,
              if (selected) MaterialTheme.colorScheme.primary
              else MaterialTheme.colorScheme.outline,
          ),
      colors =
          ButtonDefaults.outlinedButtonColors(
              containerColor =
                  if (selected) MaterialTheme.colorScheme.secondaryContainer
                  else MaterialTheme.colorScheme.surface
          ),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
  ) {
    Icon(
        painter = painterResource(R.drawable.ic_campus),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(17.dp),
    )
    Column(modifier = Modifier.weight(1f).padding(start = 10.dp)) {
      Text(
          text = stringResource(name),
          color = MaterialTheme.colorScheme.onSurface,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
          fontWeight = FontWeight.SemiBold,
      )
      Text(
          text = stringResource(area),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appCaption),
      )
    }
    if (selected) {
      Icon(
          painter = painterResource(R.drawable.ic_check),
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(17.dp),
      )
    }
  }
}

/** A centred accent text button with a full-width, 48dp touch target. */
@Composable
private fun CardTextButton(text: String, onClick: () -> Unit, tag: String) {
  TextButton(
      onClick = onClick,
      modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag(tag),
  ) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.primary,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
        fontWeight = FontWeight.SemiBold,
    )
  }
}

/** A pill at the top of the map, over it, with a soft shadow so it reads on any map. */
@Composable
private fun BoxScope.TopPill(tag: String, content: @Composable () -> Unit) {
  Row(
      modifier =
          Modifier.align(Alignment.TopCenter)
              .padding(top = 16.dp)
              .shadow(2.dp, CircleShape)
              .background(MaterialTheme.colorScheme.surface, CircleShape)
              .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
              .padding(start = 12.dp, end = 4.dp)
              .heightIn(min = 32.dp)
              .testTag(tag),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    content()
  }
}

/** "Finding your location…", announced by TalkBack when it appears. */
@Composable
private fun BoxScope.LocatingPill() {
  TopPill(MapLocationTags.LOCATING_PILL) {
    CircularProgressIndicator(
        color = MaterialTheme.colorScheme.primary,
        strokeWidth = 2.dp,
        modifier = Modifier.size(16.dp),
    )
    Text(
        text = stringResource(R.string.map_locating),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appCaption),
        modifier =
            Modifier.padding(end = 8.dp, top = 8.dp, bottom = 8.dp).semantics {
              liveRegion = LiveRegionMode.Polite
            },
    )
  }
}

/** "Showing EPFL" with Change, which reopens the chooser. */
@Composable
private fun BoxScope.CampusPill(campus: Campus, onChange: () -> Unit) {
  val name =
      stringResource(
          when (campus) {
            Campus.EPFL -> R.string.map_campus_epfl
            Campus.UNIL -> R.string.map_campus_unil
          }
      )
  TopPill(MapLocationTags.CAMPUS_PILL) {
    Icon(
        painter = painterResource(R.drawable.ic_campus),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(16.dp),
    )
    Text(
        text = stringResource(R.string.map_showing_campus, name),
        color = MaterialTheme.colorScheme.onSurface,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appCaption),
        fontWeight = FontWeight.SemiBold,
    )
    Box(modifier = Modifier.width(1.dp).height(16.dp).background(MaterialTheme.colorScheme.outline))
    val changeDescription = stringResource(R.string.map_change_campus_description)
    // 48dp touch target although the pill looks smaller; read as "Change campus".
    TextButton(
        onClick = onChange,
        modifier =
            Modifier.heightIn(min = 48.dp)
                .semantics { contentDescription = changeDescription }
                .testTag(MapLocationTags.CHANGE_BUTTON),
        contentPadding = PaddingValues(horizontal = 8.dp),
    ) {
      Text(
          text = stringResource(R.string.map_change_campus),
          color = MaterialTheme.colorScheme.primary,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appCaption),
          fontWeight = FontWeight.SemiBold,
      )
    }
  }
}
