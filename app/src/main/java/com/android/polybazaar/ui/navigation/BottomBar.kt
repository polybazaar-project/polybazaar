// Co-authored-by: Claude Code (Claude Opus 5.5)
// Co-authored-by: Copilot (Auto)
package com.android.polybazaar.ui.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.polybazaar.R
import com.android.polybazaar.ui.theme.LargeFontScale
import com.android.polybazaar.ui.theme.appFine
import kotlin.math.floor

object BottomBarTags {
  const val BAR = "bottom_bar"
  const val BROWSE_TAB = "bottom_bar_browse_tab"
  const val MAP_TAB = "bottom_bar_map_tab"
  const val CREATE_LISTING_TAB = "bottom_bar_create_listing_tab"
  const val CONVERSATIONS_TAB = "bottom_bar_conversations_tab"
  const val PROFILE_TAB = "bottom_bar_profile_tab"
}

private data class BottomBarTab(
    val route: String,
    @param:StringRes val label: Int,
    @param:DrawableRes val icon: Int,
    val testTag: String,
    /** The label shown when each tab has little room, as with large text. */
    @param:StringRes val shortLabel: Int = label,
)

private val tabs =
    listOf(
        BottomBarTab(
            Routes.BROWSE,
            R.string.nav_browse,
            R.drawable.ic_nav_browse,
            BottomBarTags.BROWSE_TAB,
        ),
        // Second, next to Browse: the same listings, on a map (Figma "Map — …" frames, #341).
        BottomBarTab(
            Routes.MAP,
            R.string.nav_map,
            R.drawable.ic_nav_map,
            BottomBarTags.MAP_TAB,
        ),
        BottomBarTab(
            Routes.CREATE_LISTING,
            R.string.nav_create_listing,
            R.drawable.ic_nav_create_listing,
            BottomBarTags.CREATE_LISTING_TAB,
            shortLabel = R.string.nav_create_listing_short,
        ),
        BottomBarTab(
            Routes.INBOX,
            R.string.nav_conversations,
            R.drawable.ic_nav_conversations,
            BottomBarTags.CONVERSATIONS_TAB,
            shortLabel = R.string.nav_conversations_short,
        ),
        BottomBarTab(
            Routes.PROFILE,
            R.string.nav_profile,
            R.drawable.ic_nav_profile,
            BottomBarTags.PROFILE_TAB,
        ),
    )

internal val tabRoutes = tabs.map { it.route }

private val barShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)

private val MinTabWidth = 56.dp

/** The step, in sp, by which an auto-sized bar label shrinks. */
private const val LabelStep = 0.5f

/**
 * The smallest auto-size for a bar label of [size]: its size at the default font scale, raised onto
 * the [LabelStep] grid below [size], since auto-size only tries sizes a whole number of steps above
 * its minimum and would otherwise never try [size] itself.
 */
private fun labelFloor(size: TextUnit, fontScale: Float): TextUnit {
  val steps = floor((size.value - size.value / fontScale) / LabelStep).coerceAtLeast(0f)
  return (size.value - steps * LabelStep).sp
}

/**
 * Whether labels of [labelWidths] each get their whole width in a bar of [barWidth], the way a
 * [Row] lays the tabs out: in order, each taking its label's width, at least [minTabWidth], from
 * what is left.
 */
private fun labelsFit(labelWidths: List<Int>, minTabWidth: Int, barWidth: Int): Boolean {
  var left = barWidth
  for (width in labelWidths) {
    if (width > left) return false
    left -= minOf(maxOf(width, minTabWidth), left)
  }
  return true
}

/** Whether [route] is one of the top-level destinations that show the bottom bar. */
internal fun showsBottomBar(route: String?): Boolean = route in tabRoutes

/**
 * The app's main navigation bar, with one destination per entry in [tabs].
 *
 * @param currentRoute the route on screen, which decides the selected destination.
 * @param onTabSelected called with the route of the tapped destination.
 */
@Composable
internal fun AppBottomBar(currentRoute: String?, onTabSelected: (String) -> Unit) {
  val density = LocalDensity.current
  val fontScale = density.fontScale
  val labelStyle = LocalTextStyle.current.merge(MaterialTheme.typography.appFine)
  val labels = tabs.map { stringResource(it.label) }
  val textMeasurer = rememberTextMeasurer()
  BoxWithConstraints(
      modifier =
          Modifier.fillMaxWidth()
              .testTag(BottomBarTags.BAR)
              .dropShadow(
                  shape = barShape,
                  shadow =
                      Shadow(
                          radius = 18.dp,
                          color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.05f),
                          offset = DpOffset(x = 0.dp, y = (-4).dp),
                      ),
              )
              .background(MaterialTheme.colorScheme.surface, barShape)
              // In landscape the cutout sits at a side, where the first or last tab would be.
              .windowInsetsPadding(
                  WindowInsets.navigationBars.union(
                      WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)
                  )
              )
              .heightIn(min = 80.dp)
              .padding(start = 24.dp, top = 7.dp, end = 24.dp, bottom = 9.dp)
              .selectableGroup()
  ) {
    // The full labels, each on 1 line and bold (as if selected, so the layout doesn't change with
    // the selection). On a narrow phone they may not fit even below LargeFontScale: the last tab
    // would then be crushed, so the bar goes compact there too.
    val labelWidths = labels.map { label ->
      textMeasurer
          .measure(
              label,
              labelStyle.copy(fontWeight = FontWeight.Bold),
              maxLines = 1,
              softWrap = false,
          )
          .size
          .width
    }
    val minTabWidth = with(density) { MinTabWidth.roundToPx() }
    val compact =
        fontScale >= LargeFontScale || !labelsFit(labelWidths, minTabWidth, constraints.maxWidth)
    BottomBarRow(compact, fontScale, currentRoute, onTabSelected)
  }
}

/**
 * The bar's tabs, side by side. When [compact] (large text, or a bar too narrow for the full
 * labels), the tabs share the width equally and show short labels on 1 line.
 */
@Composable
private fun BottomBarRow(
    compact: Boolean,
    fontScale: Float,
    currentRoute: String?,
    onTabSelected: (String) -> Unit,
) {
  // When compact, a short label stays on 1 line and shrinks to fit its tab, so words no
  // longer break. Floor: its size at the default font scale, so it never looks smaller than there.
  val labelSize = MaterialTheme.typography.appFine.fontSize
  val labelAutoSize =
      if (compact)
          TextAutoSize.StepBased(
              minFontSize = labelFloor(labelSize, fontScale),
              maxFontSize = labelSize,
              stepSize = LabelStep.sp,
          )
      else null
  Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      // Top, so the icons stay level when some labels wrap to 2 lines.
      verticalAlignment = Alignment.Top,
  ) {
    tabs.forEach { tab ->
      BottomBarDestination(
          tab = tab,
          selected = tab.route == currentRoute,
          onClick = { onTabSelected(tab.route) },
          // When compact, equal widths give each label a fixed width to fit in.
          modifier = if (compact) Modifier.weight(1f) else Modifier,
          labelAutoSize = labelAutoSize,
      )
    }
  }
}

@Composable
private fun BottomBarDestination(
    tab: BottomBarTab,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    labelAutoSize: TextAutoSize?,
) {
  val contentColor =
      if (selected) MaterialTheme.colorScheme.primary
      else MaterialTheme.colorScheme.onSurfaceVariant
  Column(
      modifier =
          modifier
              .widthIn(min = MinTabWidth)
              .heightIn(min = 64.dp)
              .selectable(selected = selected, role = Role.Tab, onClick = onClick)
              .testTag(tab.testTag)
              // From the top, so icons stay level when some labels wrap. 8dp: where centring put
              // the pill (28dp), gap (6dp) and 1-line label (14sp) in 64dp at the default size.
              .padding(top = 8.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.Top),
      horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Box(
        modifier =
            Modifier.size(width = 44.dp, height = 28.dp)
                .background(
                    color =
                        if (selected) MaterialTheme.colorScheme.primaryContainer
                        else Color.Transparent,
                    shape = CircleShape,
                ),
        contentAlignment = Alignment.Center,
    ) {
      // The visible label below names the destination for accessibility services.
      Icon(
          painter = painterResource(tab.icon),
          contentDescription = null,
          modifier = Modifier.size(21.dp),
          tint = contentColor,
      )
    }
    val label = stringResource(tab.label)
    val shortLabel = labelAutoSize != null && tab.shortLabel != tab.label
    Text(
        text = if (shortLabel) stringResource(tab.shortLabel) else label,
        // A short label still reads in full to accessibility services.
        modifier = if (shortLabel) Modifier.semantics { contentDescription = label } else Modifier,
        color = contentColor,
        // Hyphens, so a long word wraps as "Conver-sations" rather than mid-word without a mark.
        style =
            LocalTextStyle.current
                .merge(MaterialTheme.typography.appFine)
                .merge(TextStyle(hyphens = Hyphens.Auto)),
        lineHeight = 14.sp,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        textAlign = TextAlign.Center,
        maxLines = if (labelAutoSize != null) 1 else 2,
        overflow = TextOverflow.Ellipsis,
        autoSize = labelAutoSize,
    )
  }
}
