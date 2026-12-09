// Co-authored-by: Copilot GPT-5.6 Terra
// Co-authored-by: Copilot (Auto)
// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.browse.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.android.polybazaar.R
import com.android.polybazaar.auth.ui.AuthPrimaryButton
import com.android.polybazaar.auth.ui.AuthSecondaryButton
import com.android.polybazaar.browse.viewmodel.BrowseFilters
import com.android.polybazaar.browse.viewmodel.BrowseListing
import com.android.polybazaar.browse.viewmodel.BrowseUiState
import com.android.polybazaar.browse.viewmodel.BrowseViewModel
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.ui.message
import com.android.polybazaar.listing.model.ListingCategory
import com.android.polybazaar.listing.model.ListingRules
import com.android.polybazaar.listing.model.ListingType
import com.android.polybazaar.listing.model.formatChf
import com.android.polybazaar.listing.ui.FieldLabel
import com.android.polybazaar.listing.ui.FormField
import com.android.polybazaar.listing.ui.FormTextField
import com.android.polybazaar.map.model.Campus
import com.android.polybazaar.map.ui.LocationCards
import com.android.polybazaar.map.ui.rememberLocationActions
import com.android.polybazaar.map.ui.shownCentre
import com.android.polybazaar.map.viewmodel.MapCentre
import com.android.polybazaar.map.viewmodel.RenterLocationViewModel
import com.android.polybazaar.photo.DecodedPhotoCache
import com.android.polybazaar.photo.cardPhotoCache
import com.android.polybazaar.photo.rememberCachedPhoto
import com.android.polybazaar.ui.theme.PolyBazaarTheme
import com.android.polybazaar.ui.theme.SpaceGrotesk
import com.android.polybazaar.ui.theme.appBody
import com.android.polybazaar.ui.theme.appCaption
import com.android.polybazaar.ui.theme.appCardTitle
import com.android.polybazaar.ui.theme.appHeading
import com.android.polybazaar.ui.theme.appIntro
import com.android.polybazaar.ui.theme.appPanelTitle
import com.android.polybazaar.ui.theme.appPrice
import com.android.polybazaar.ui.theme.appRegular
import com.android.polybazaar.ui.theme.appSearchGlyph
import com.android.polybazaar.ui.theme.appWordmark
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

object BrowseScreenTags {
  const val SCREEN = "browse_screen"
  const val SEARCH_FIELD = "browse_search_field"
  const val HEADER = "browse_header"
  const val LOGO = "browse_logo"
  const val WORDMARK = "browse_wordmark"
  const val TYPE_SELECTOR = "browse_type_selector"
  const val TYPE_ALL = "browse_type_all"
  const val TYPE_ITEMS = "browse_type_items"
  const val TYPE_SERVICES = "browse_type_services"
  const val CATEGORY_SELECTOR = "browse_category_selector"
  const val FILTER_BUTTON = "browse_filter_button"
  const val FILTER_BADGE = "browse_filter_badge"
  const val FILTER_SHEET = "browse_filter_sheet"
  const val MAX_PRICE_FIELD = "browse_max_price_field"
  const val MAX_PRICE_ERROR = "browse_max_price_error"
  const val FILTER_APPLY = "browse_filter_apply"
  const val FILTER_CLEAR = "browse_filter_clear"
  const val ACTIVE_FILTERS = "browse_active_filters"
  const val MAX_PRICE_PILL = "browse_max_price_pill"
  const val TYPE_PILL = "browse_type_pill"
  const val CATEGORY_PILL = "browse_category_pill"
  const val NO_MATCH = "browse_no_match"
  const val CLEAR_FILTERS_BUTTON = "browse_clear_filters_button"
  const val LISTING_CARD = "browse_listing_card"
  const val LISTING_PHOTO = "browse_listing_photo"
  const val LOADING_INDICATOR = "browse_loading_indicator"
  const val ERROR = "browse_error"
  const val RETRY_BUTTON = "browse_retry_button"
  const val DISTANCE_ORIGIN = "browse_distance_origin"
  const val SHOW_DISTANCES_BUTTON = "browse_show_distances_button"
  const val CHANGE_CAMPUS_BUTTON = "browse_change_campus_button"
}

/** Side margin of the filter panel's content. */
private val SHEET_MARGIN = 20.dp

/** Space kept above and below the search field, part of the gaps around it when not pinned. */
private val SEARCH_PINNED_MARGIN = 8.dp

/**
 * @param locationViewModel where the renter is, shared with the map: the cards' distances are
 *   measured from it (#467).
 * @param onOpenListing called with a listing's id when the user taps its card.
 */
@Composable
fun BrowseScreen(
    viewModel: BrowseViewModel,
    locationViewModel: RenterLocationViewModel,
    onOpenListing: (String) -> Unit = {},
) {
  val uiState by viewModel.uiState.collectAsState()
  val centre = shownCentre(locationViewModel.centre.collectAsState().value)
  val locationActions = rememberLocationActions(locationViewModel)
  // Browse is usable without a location, so unlike the map it asks only when the renter taps "Show
  // distances" or "Change", and the cards go away once there is somewhere to measure from.
  var askingLocation by rememberSaveable { mutableStateOf(false) }
  // Keyed on the centre, not the origin: Change then Cancel keeps the same origin, and must still
  // close the chooser.
  LaunchedEffect(centre) {
    if (centre is MapCentre.Located || centre is MapCentre.OnCampus) askingLocation = false
  }
  BackHandler(enabled = askingLocation) {
    // Back leaves the chooser like Cancel. Only hiding it would leave the shared centre waiting for
    // a campus, and the map would open on the chooser.
    locationActions.onCancelChoice()
    askingLocation = false
  }
  Box(modifier = Modifier.fillMaxSize()) {
    BrowseContent(
        uiState = uiState,
        onQueryChange = viewModel::updateQuery,
        onTypeSelected = viewModel::selectType,
        onCategorySelected = viewModel::selectCategory,
        onRetry = viewModel::loadListings,
        onOpenListing = onOpenListing,
        centre = centre,
        onShowDistances = { askingLocation = true },
        onChangeCampus = {
          askingLocation = true
          locationActions.onChangeCampus()
        },
        onMaxPriceChange = viewModel::setMaxPrice,
        onClearFilters = viewModel::clearFilters,
        onApplyPanel = viewModel::applyPanelFilters,
    )
    if (askingLocation) LocationCards(centre, locationActions)
  }
}

/**
 * @param onTypeSelected called with the type the user picks, or null for All: its pill removes it.
 * @param onCategorySelected called with the selected category again when its pill removes it.
 * @param onOpenListing called with a listing's id when the user taps its card.
 * @param centre where the renter is, which the "Near you" row says.
 * @param onShowDistances asks where the renter is, while no distance can be measured.
 * @param onChangeCampus opens the campus chooser, when distances are measured from a campus.
 * @param onMaxPriceChange called with null when the max price pill removes it.
 * @param onClearFilters called when the user asks to turn every filter off.
 * @param onApplyPanel called with the type, category and max price chosen in the filter panel.
 */
@Composable
fun BrowseContent(
    uiState: BrowseUiState,
    onQueryChange: (String) -> Unit,
    onTypeSelected: (ListingType?) -> Unit,
    onCategorySelected: (ListingCategory) -> Unit,
    onRetry: () -> Unit,
    onOpenListing: (String) -> Unit = {},
    centre: MapCentre = MapCentre.Undecided,
    onShowDistances: () -> Unit = {},
    onChangeCampus: () -> Unit = {},
    onMaxPriceChange: (Double?) -> Unit = {},
    onClearFilters: () -> Unit = {},
    onApplyPanel: (ListingType?, ListingCategory?, Double?) -> Unit = { _, _, _ -> },
) {
  var showFilters by rememberSaveable { mutableStateOf(false) }
  // Only the search field stays pinned: the full heading would leave the listings no room on a
  // short window, such as a phone in landscape.
  LazyColumn(
      modifier =
          Modifier.fillMaxSize()
              .background(MaterialTheme.colorScheme.background)
              .testTag(BrowseScreenTags.SCREEN),
      contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 16.dp),
  ) {
    item { BrowseHeader() }
    stickyHeader {
      // Opaque, with its own margin, so listings pass cleanly behind the pinned field.
      Row(
          modifier =
              Modifier.fillMaxWidth()
                  .background(MaterialTheme.colorScheme.background)
                  .padding(horizontal = 24.dp, vertical = SEARCH_PINNED_MARGIN),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          verticalAlignment = Alignment.CenterVertically,
      ) {
        SearchField(
            query = uiState.filters.query,
            onQueryChange = onQueryChange,
            modifier = Modifier.weight(1f),
        )
        FilterButton(
            activeCount = uiState.filters.panelFilterCount,
            onClick = { showFilters = true },
        )
      }
    }
    item {
      ActiveFilters(
          filters = uiState.filters,
          onRemoveType = { onTypeSelected(null) },
          onRemoveCategory = onCategorySelected,
          onRemoveMaxPrice = { onMaxPriceChange(null) },
      )
      Row(
          modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 14.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
            text = stringResource(R.string.browse_nearby_title),
            color = MaterialTheme.colorScheme.onSurface,
            style = LocalTextStyle.current.merge(MaterialTheme.typography.appHeading),
            fontWeight = FontWeight.Bold,
        )
        DistanceOrigin(centre, onShowDistances, onChangeCampus)
      }
      uiState.error?.let { BrowseError(error = it, onRetry = onRetry) }
      // Once listings are shown, a reload keeps them on screen instead of a spinner.
      if (uiState.isLoading && uiState.listings.isEmpty()) {
        Box(
            modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
          CircularProgressIndicator(
              color = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(32.dp).testTag(BrowseScreenTags.LOADING_INDICATOR),
          )
        }
      }
      if (uiState.isEmptyBecauseOfFilters) NoMatch(onClearFilters = onClearFilters)
    }
    itemsIndexed(uiState.filteredListings, key = { _, listing -> listing.id }) { index, listing ->
      Box(
          modifier =
              Modifier.padding(start = 24.dp, end = 24.dp, top = if (index == 0) 0.dp else 14.dp)
      ) {
        ListingCard(
            listing = listing,
            photo = listing.photoPath?.let { uiState.photos[it] },
            onClick = { onOpenListing(listing.id) },
        )
      }
    }
  }
  if (showFilters) {
    BrowseFilterSheet(
        filters = uiState.filters,
        categoriesOf = uiState::categoriesOf,
        onApply = onApplyPanel,
        onDismiss = { showFilters = false },
    )
  }
}

/**
 * Where distances are measured from, next to "Near you": the renter's location, their campus with
 * "Change", "Finding your location…", or "Show distances" while neither is known.
 */
@Composable
private fun DistanceOrigin(
    centre: MapCentre,
    onShowDistances: () -> Unit,
    onChangeCampus: () -> Unit,
) {
  Row(
      modifier = Modifier.testTag(BrowseScreenTags.DISTANCE_ORIGIN),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    when (centre) {
      is MapCentre.Located -> OriginText(stringResource(R.string.browse_distance_from_you))
      is MapCentre.OnCampus -> {
        OriginText(stringResource(R.string.browse_distance_from_campus, campusName(centre.campus)))
        OriginButton(
            text = stringResource(R.string.map_change_campus),
            description = stringResource(R.string.map_change_campus_description),
            onClick = onChangeCampus,
            tag = BrowseScreenTags.CHANGE_CAMPUS_BUTTON,
        )
      }
      MapCentre.Locating -> OriginText(stringResource(R.string.map_locating))
      else ->
          OriginButton(
              text = stringResource(R.string.browse_show_distances),
              onClick = onShowDistances,
              tag = BrowseScreenTags.SHOW_DISTANCES_BUTTON,
          )
    }
  }
}

@Composable
private fun OriginText(text: String) {
  Text(
      text = text,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
  )
}

@Composable
private fun OriginButton(
    text: String,
    onClick: () -> Unit,
    tag: String,
    description: String? = null,
) {
  TextButton(
      onClick = onClick,
      modifier = Modifier.testTag(tag).semantics { description?.let { contentDescription = it } },
  ) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.primary,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
        fontWeight = FontWeight.Bold,
    )
  }
}

/** The campus's short name, as the chooser shows it. */
@Composable
private fun campusName(campus: Campus): String =
    stringResource(
        when (campus) {
          Campus.EPFL -> R.string.map_campus_epfl
          Campus.UNIL -> R.string.map_campus_unil
        }
    )

/**
 * [meters] rounded to what the approximate locations allow (#467): "Under 1 km", since listings are
 * placed on a grid of about 500 m (#666) and the renter's own location may be approximate, and
 * otherwise "About N km" to the nearest kilometer.
 */
@Composable
internal fun distanceLabel(meters: Double): String =
    if (meters < NEAR_METERS) stringResource(R.string.browse_distance_near)
    else stringResource(R.string.browse_distance_about, (meters / 1000).roundToInt())

/**
 * Below this, a distance is shown as "Under 1 km": listings are placed on a grid of about 500 m
 * (#666), and the renter's own location may be approximate.
 */
private const val NEAR_METERS = 1_000.0

@Composable
internal fun BrowseError(error: AppError, onRetry: () -> Unit) {
  Row(
      modifier =
          Modifier.fillMaxWidth()
              .padding(horizontal = 24.dp, vertical = 4.dp)
              .testTag(BrowseScreenTags.ERROR),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
        text = error.message(),
        color = MaterialTheme.colorScheme.error,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
        modifier = Modifier.weight(1f),
    )
    TextButton(onClick = onRetry, modifier = Modifier.testTag(BrowseScreenTags.RETRY_BUTTON)) {
      Text(
          text = stringResource(R.string.browse_retry),
          color = MaterialTheme.colorScheme.primary,
          fontWeight = FontWeight.Bold,
      )
    }
  }
}

@Composable
internal fun BrowseHeader() {
  Column(
      modifier =
          Modifier.padding(
                  start = 24.dp,
                  end = 24.dp,
                  top = 34.dp,
                  bottom = 20.dp - SEARCH_PINNED_MARGIN,
              )
              .testTag(BrowseScreenTags.HEADER)
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      // Decorative: the wordmark next to it names the app.
      Image(
          painter = painterResource(R.drawable.ic_logo),
          contentDescription = null,
          modifier = Modifier.size(36.dp).testTag(BrowseScreenTags.LOGO),
      )
      Spacer(modifier = Modifier.width(10.dp))
      Text(
          text = wordmark(stringResource(R.string.browse_header_title)),
          fontFamily = SpaceGrotesk,
          fontWeight = FontWeight.SemiBold,
          style = LocalTextStyle.current.merge(appWordmark),
          letterSpacing = (-0.02).em,
          modifier = Modifier.testTag(BrowseScreenTags.WORDMARK),
      )
    }
    Text(
        text = stringResource(R.string.browse_header_subtitle),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appRegular),
        modifier = Modifier.padding(top = 2.dp),
    )
  }
}

/** [name] in ink, with what follows a leading "Poly" in the wordmark's terracotta. */
@Composable
private fun wordmark(name: String): AnnotatedString {
  val split = if (name.startsWith("Poly")) 4 else name.length
  val textColor = MaterialTheme.colorScheme.onSurface
  val wordmarkColor = MaterialTheme.colorScheme.tertiary
  return buildAnnotatedString {
    withStyle(SpanStyle(color = textColor)) { append(name.take(split)) }
    withStyle(SpanStyle(color = wordmarkColor)) { append(name.drop(split)) }
  }
}

@Composable
internal fun SearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
  val shape = RoundedCornerShape(20.dp)
  Row(
      modifier =
          modifier
              .fillMaxWidth()
              .height(66.dp)
              .background(MaterialTheme.colorScheme.surface, shape)
              .border(1.dp, MaterialTheme.colorScheme.outline, shape)
              .padding(horizontal = 18.dp),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
        text = "⌕",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = LocalTextStyle.current.merge(appSearchGlyph),
    )
    Spacer(modifier = Modifier.width(12.dp))
    BasicTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = Modifier.weight(1f).testTag(BrowseScreenTags.SEARCH_FIELD),
        singleLine = true,
        textStyle =
            MaterialTheme.typography.appRegular.copy(color = MaterialTheme.colorScheme.onSurface),
        decorationBox = { innerTextField ->
          if (query.isBlank()) {
            Text(
                text = stringResource(R.string.browse_search_placeholder),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = LocalTextStyle.current.merge(MaterialTheme.typography.appRegular),
                // The filter button leaves the field narrower: one line, like the typed text.
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
          }
          innerTextField()
        },
    )
  }
}

/**
 * The button next to the search field that opens the filter panel. While [activeCount] filters of
 * the panel are on, it is highlighted and a badge shows how many.
 */
@Composable
internal fun FilterButton(activeCount: Int, onClick: () -> Unit) {
  val shape = RoundedCornerShape(20.dp)
  val isActive = activeCount > 0
  val label =
      if (isActive) stringResource(R.string.browse_filters_button_count, activeCount)
      else stringResource(R.string.browse_filters_button)
  Box(
      modifier =
          Modifier.size(66.dp)
              .clip(shape)
              .background(
                  if (isActive) MaterialTheme.colorScheme.secondaryContainer
                  else MaterialTheme.colorScheme.surface
              )
              .border(
                  1.dp,
                  if (isActive) MaterialTheme.colorScheme.primary
                  else MaterialTheme.colorScheme.outline,
                  shape,
              )
              .clickable(role = Role.Button, onClick = onClick)
              .testTag(BrowseScreenTags.FILTER_BUTTON),
      contentAlignment = Alignment.Center,
  ) {
    // The label says how many filters are on, so TalkBack reads the count once.
    Icon(
        painter = painterResource(R.drawable.ic_filter),
        contentDescription = label,
        tint =
            if (isActive) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.size(26.dp),
    )
    if (isActive) {
      Box(
          modifier =
              Modifier.align(Alignment.TopEnd)
                  .padding(8.dp)
                  .size(20.dp)
                  .background(MaterialTheme.colorScheme.primary, CircleShape)
                  .testTag(BrowseScreenTags.FILTER_BADGE),
          contentAlignment = Alignment.Center,
      ) {
        Text(
            text = activeCount.toString(),
            color = MaterialTheme.colorScheme.surface,
            style = LocalTextStyle.current.merge(MaterialTheme.typography.appCaption),
            fontWeight = FontWeight.Bold,
            modifier = Modifier.clearAndSetSemantics {},
        )
      }
    }
  }
}

/** The unit a price of [type] is given in: "/ day" for items, "/ hour" for services. */
@Composable
internal fun priceUnit(type: ListingType): String =
    when (type) {
      ListingType.ITEM -> stringResource(R.string.browse_price_per_day)
      ListingType.SERVICE -> stringResource(R.string.browse_price_per_hour)
    }

/**
 * A pill per filter of the panel that is on (type, category, max price), each removing its filter
 * when tapped. Nothing when none is on.
 */
@Composable
internal fun ActiveFilters(
    filters: BrowseFilters,
    onRemoveType: () -> Unit,
    onRemoveCategory: (ListingCategory) -> Unit,
    onRemoveMaxPrice: () -> Unit,
) {
  if (filters.panelFilterCount == 0) return
  Row(
      modifier =
          // Scrolls, so the three pills stay reachable on a narrow screen.
          Modifier.fillMaxWidth()
              .horizontalScroll(rememberScrollState())
              .padding(
                  start = 24.dp,
                  end = 24.dp,
                  top = 12.dp - SEARCH_PINNED_MARGIN,
                  bottom = 4.dp,
              )
              .testTag(BrowseScreenTags.ACTIVE_FILTERS),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    filters.type?.let { type ->
      FilterPill(
          text =
              stringResource(
                  when (type) {
                    ListingType.ITEM -> R.string.browse_type_items
                    ListingType.SERVICE -> R.string.browse_type_services
                  }
              ),
          onRemove = onRemoveType,
          modifier = Modifier.testTag(BrowseScreenTags.TYPE_PILL),
      )
    }
    val category = filters.category
    if (category != null) {
      FilterPill(
          text = chipLabel(category),
          onRemove = { onRemoveCategory(category) },
          modifier = Modifier.testTag(BrowseScreenTags.CATEGORY_PILL),
      )
    }
    filters.maxPrice?.let { maxPrice ->
      FilterPill(
          // Items are priced per day and services per hour: with both shown, no unit fits.
          text =
              filters.type?.let {
                stringResource(
                    R.string.browse_max_price_pill_with_unit,
                    formatChf(maxPrice),
                    priceUnit(it),
                )
              } ?: stringResource(R.string.browse_max_price_pill, formatChf(maxPrice)),
          onRemove = onRemoveMaxPrice,
          modifier = Modifier.testTag(BrowseScreenTags.MAX_PRICE_PILL),
      )
    }
  }
}

@Composable
private fun FilterPill(text: String, onRemove: () -> Unit, modifier: Modifier = Modifier) {
  val shape = RoundedCornerShape(24.dp)
  Row(
      modifier =
          modifier
              .clip(shape)
              .background(MaterialTheme.colorScheme.secondaryContainer)
              .border(1.dp, MaterialTheme.colorScheme.primary, shape)
              .clickable(
                  role = Role.Button,
                  onClickLabel = stringResource(R.string.browse_remove_filter),
                  onClick = onRemove,
              )
              .padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.primary,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appIntro),
        fontWeight = FontWeight.SemiBold,
    )
    Spacer(modifier = Modifier.width(6.dp))
    // Decorative: the click label says the pill removes its filter.
    Icon(
        painter = painterResource(R.drawable.ic_close),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(16.dp),
    )
  }
}

/** Says that the filters hide every listing, with a button to turn them all off. */
@Composable
internal fun NoMatch(onClearFilters: () -> Unit) {
  Column(
      modifier =
          Modifier.fillMaxWidth()
              .padding(horizontal = 24.dp, vertical = 24.dp)
              .testTag(BrowseScreenTags.NO_MATCH),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Text(
        text = stringResource(R.string.browse_no_match),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appRegular),
    )
    AuthSecondaryButton(
        text = stringResource(R.string.browse_clear_filters),
        onClick = onClearFilters,
        modifier = Modifier.testTag(BrowseScreenTags.CLEAR_FILTERS_BUTTON),
    )
  }
}

/**
 * The filter panel, sliding up from the bottom, opened on [filters]. [onApply] gets the type,
 * category and max price the user chose, each null for none; the sheet then slides away and
 * [onDismiss] is called for the caller to stop showing it.
 *
 * @param categoriesOf the categories to offer for a type, or for both types given null.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BrowseFilterSheet(
    filters: BrowseFilters,
    categoriesOf: (ListingType?) -> List<ListingCategory>,
    onApply: (ListingType?, ListingCategory?, Double?) -> Unit,
    onDismiss: () -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val scope = rememberCoroutineScope()
  // A second tap while the sheet slides away must not dismiss twice.
  var isClosing by remember { mutableStateOf(false) }
  val keyboard = LocalSoftwareKeyboardController.current
  ModalBottomSheet(
      onDismissRequest = onDismiss,
      sheetState = sheetState,
      containerColor = MaterialTheme.colorScheme.surface,
      // Kept small: the title row sits at the top, and a swipe down or a tap outside still closes
      // it.
      dragHandle = null,
  ) {
    BrowseFilterSheetContent(
        filters = filters,
        categoriesOf = categoriesOf,
        onApply = { type, category, price ->
          // Otherwise the keyboard stays up over Browse while the sheet slides away.
          keyboard?.hide()
          onApply(type, category, price)
          if (!isClosing) {
            isClosing = true
            scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() }
          }
        },
    )
  }
}

/**
 * What the filter panel holds: its title with "Clear", the type, the category, the max price field
 * and "Show results". What the renter picks only filters the listings once "Show results" is
 * tapped; an empty price field means any price.
 */
@Composable
internal fun BrowseFilterSheetContent(
    filters: BrowseFilters,
    categoriesOf: (ListingType?) -> List<ListingCategory>,
    onApply: (ListingType?, ListingCategory?, Double?) -> Unit,
) {
  var type by rememberSaveable { mutableStateOf(filters.type) }
  var category by rememberSaveable { mutableStateOf(filters.category) }
  var input by rememberSaveable {
    mutableStateOf(filters.maxPrice?.let(ListingRules::formatAmountInput).orEmpty())
  }
  val parsed = ListingRules.parsePrice(input)
  val isValid = input.isBlank() || parsed != null
  // The sheet's sides are padded per row, so the category chips can scroll to its edges.
  val sides = Modifier.padding(horizontal = SHEET_MARGIN)
  Column(
      modifier =
          Modifier.fillMaxWidth()
              // On a small or sideways screen the sheet is taller than the screen.
              .verticalScroll(rememberScrollState())
              .padding(vertical = 16.dp)
              .testTag(BrowseScreenTags.FILTER_SHEET),
      verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Row(modifier = sides, verticalAlignment = Alignment.CenterVertically) {
      Text(
          text = stringResource(R.string.browse_filters_title),
          color = MaterialTheme.colorScheme.onSurface,
          style = LocalTextStyle.current.merge(appPanelTitle),
          fontWeight = FontWeight.Bold,
          modifier = Modifier.weight(1f),
      )
      TextButton(
          onClick = { onApply(null, null, null) },
          modifier = Modifier.testTag(BrowseScreenTags.FILTER_CLEAR),
      ) {
        Text(
            text = stringResource(R.string.browse_filters_clear),
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
        )
      }
    }
    FormField(label = stringResource(R.string.browse_type_label), modifier = sides) {
      TypeSelector(
          selectedType = type,
          onTypeSelected = {
            type = it
            // A category of the other type is no longer offered, so it can't stay chosen.
            val selectedCategory = category
            if (selectedCategory != null && it != null && selectedCategory.type != it) {
              category = null
            }
          },
      )
    }
    val categories = categoriesOf(type)
    if (categories.isNotEmpty()) {
      // A FormField's label, kept outside the sides' padding so the chips scroll edge to edge.
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        FieldLabel(text = stringResource(R.string.browse_category_label), modifier = sides)
        CategorySelector(
            categories = categories,
            selectedCategory = category,
            onCategorySelected = { category = if (category == it) null else it },
        )
      }
    }
    FormField(label = stringResource(R.string.browse_max_price_label), modifier = sides) {
      FormTextField(
          value = input,
          // Same keystrokes as the listing form's price field: digits and up to two decimals.
          onValueChange = { if (ListingRules.isValidPriceInput(it)) input = it },
          placeholder = stringResource(R.string.browse_max_price_placeholder),
          tag = BrowseScreenTags.MAX_PRICE_FIELD,
          keyboardType = KeyboardType.Decimal,
          prefix = "CHF",
      )
    }
    Text(
        text = stringResource(R.string.browse_max_price_hint),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appCaption),
        modifier = sides,
    )
    if (!isValid) {
      Text(
          text = stringResource(R.string.browse_max_price_error),
          color = MaterialTheme.colorScheme.error,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appCaption),
          modifier = sides.testTag(BrowseScreenTags.MAX_PRICE_ERROR),
      )
    }
    AuthPrimaryButton(
        text = stringResource(R.string.browse_filters_apply),
        onClick = { onApply(type, category, parsed) },
        enabled = isValid,
        modifier = sides.fillMaxWidth().height(48.dp).testTag(BrowseScreenTags.FILTER_APPLY),
    )
  }
}

/** The All / Items / Services row: shows both types, or only one, given to [onTypeSelected]. */
@Composable
internal fun TypeSelector(selectedType: ListingType?, onTypeSelected: (ListingType?) -> Unit) {
  Row(
      modifier =
          Modifier.fillMaxWidth()
              // One group of radio buttons, so TalkBack reads the row as one choice among three.
              .selectableGroup()
              .testTag(BrowseScreenTags.TYPE_SELECTOR),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    BrowseChip(
        text = stringResource(R.string.browse_type_all),
        isSelected = selectedType == null,
        onClick = { onTypeSelected(null) },
        role = Role.RadioButton,
        modifier = Modifier.testTag(BrowseScreenTags.TYPE_ALL),
    )
    BrowseChip(
        text = stringResource(R.string.browse_type_items),
        isSelected = selectedType == ListingType.ITEM,
        onClick = { onTypeSelected(ListingType.ITEM) },
        role = Role.RadioButton,
        modifier = Modifier.testTag(BrowseScreenTags.TYPE_ITEMS),
    )
    BrowseChip(
        text = stringResource(R.string.browse_type_services),
        isSelected = selectedType == ListingType.SERVICE,
        onClick = { onTypeSelected(ListingType.SERVICE) },
        role = Role.RadioButton,
        modifier = Modifier.testTag(BrowseScreenTags.TYPE_SERVICES),
    )
  }
}

/**
 * The category chips. Tapping the selected chip clears it, which [onCategorySelected] handles by
 * getting the same category again.
 */
@Composable
internal fun CategorySelector(
    categories: List<ListingCategory>,
    selectedCategory: ListingCategory?,
    onCategorySelected: (ListingCategory) -> Unit,
) {
  Row(
      modifier =
          // Scrolls so every chip stays reachable; the padding sits inside the scroll so chips
          // align with the search field at rest but scroll to the screen edge.
          Modifier.fillMaxWidth()
              .horizontalScroll(rememberScrollState())
              .padding(horizontal = SHEET_MARGIN)
              .testTag(BrowseScreenTags.CATEGORY_SELECTOR),
      horizontalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    categories.forEach { category ->
      BrowseChip(
          text = chipLabel(category),
          isSelected = category == selectedCategory,
          onClick = { onCategorySelected(category) },
          // A checkbox, not a radio button: tapping the selected chip turns it off.
          role = Role.Checkbox,
      )
    }
  }
}

/**
 * The name on a category's chip. Items and services both have an "Other" category, so their chips
 * say which one they are; every other category keeps its name.
 */
@Composable
internal fun chipLabel(category: ListingCategory): String =
    when (category) {
      ListingCategory.ITEM_OTHER -> stringResource(R.string.browse_category_other_items)
      ListingCategory.SERVICE_OTHER -> stringResource(R.string.browse_category_other_services)
      else -> stringResource(category.displayNameRes)
    }

/**
 * A filter chip of Browse, highlighted and announced as selected when [isSelected].
 *
 * @param role how TalkBack announces the chip, such as a radio button or a checkbox.
 */
@Composable
private fun BrowseChip(
    text: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    role: Role,
    modifier: Modifier = Modifier,
) {
  val shape = RoundedCornerShape(24.dp)
  Text(
      text = text,
      color =
          if (isSelected) MaterialTheme.colorScheme.primary
          else MaterialTheme.colorScheme.onSurfaceVariant,
      style = LocalTextStyle.current.merge(MaterialTheme.typography.appRegular),
      fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
      maxLines = 1,
      softWrap = false,
      modifier =
          modifier
              .clip(shape)
              .background(
                  if (isSelected) MaterialTheme.colorScheme.secondaryContainer
                  else MaterialTheme.colorScheme.surface
              )
              .border(
                  1.dp,
                  if (isSelected) MaterialTheme.colorScheme.primary
                  else MaterialTheme.colorScheme.outline,
                  shape,
              )
              .selectable(selected = isSelected, role = role, onClick = onClick)
              .padding(horizontal = 18.dp, vertical = 11.dp),
  )
}

/**
 * A listing's card in Browse.
 *
 * @param photo the listing's first photo, downloaded; null shows a placeholder icon instead, for a
 *   listing without photos or while the photo is downloading.
 * @param onClick called when the user taps the card, or null for a card that cannot be tapped.
 * @param photoCache keeps the decoded photo, so the card shows it at once when it scrolls back
 *   (#510).
 */
@Composable
internal fun ListingCard(
    listing: BrowseListing,
    photo: ByteArray? = null,
    onClick: (() -> Unit)? = null,
    photoCache: DecodedPhotoCache = cardPhotoCache,
) {
  val shape = RoundedCornerShape(28.dp)
  val openLabel = stringResource(R.string.open_listing)
  // Clipped first, so the ripple follows the card's rounded corners.
  val clickModifier =
      if (onClick == null) Modifier
      else
          Modifier.clip(shape)
              // Role.Button and the label let TalkBack announce the card as "Open listing".
              .clickable(role = Role.Button, onClickLabel = openLabel, onClick = onClick)
  Row(
      modifier =
          Modifier.fillMaxWidth()
              .height(118.dp)
              .then(clickModifier)
              .background(MaterialTheme.colorScheme.surface, shape)
              .border(1.dp, MaterialTheme.colorScheme.outline, shape)
              .padding(14.dp)
              .testTag(BrowseScreenTags.LISTING_CARD),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    val decoded = rememberCachedPhoto(photo, photoCache)
    Box(
        modifier =
            Modifier.size(90.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center,
    ) {
      if (decoded != null) {
        // Decorative: the title next to it names the listing.
        Image(
            painter = BitmapPainter(decoded),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().testTag(BrowseScreenTags.LISTING_PHOTO),
        )
      } else {
        androidx.compose.material3.Icon(
            painter = painterResource(R.drawable.ic_item),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(36.dp),
        )
      }
    }
    Spacer(modifier = Modifier.width(18.dp))
    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
      Text(
          text = listing.title,
          color = MaterialTheme.colorScheme.onSurface,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appCardTitle),
          fontWeight = FontWeight.Bold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
      )
      Text(
          text =
              listOfNotNull(
                      stringResource(listing.category.displayNameRes),
                      listing.distanceMeters?.let { distanceLabel(it) },
                  )
                  .joinToString(" · "),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appIntro),
          maxLines = 1,
      )
      Row {
        Text(
            text = formatChf(listing.price),
            color = MaterialTheme.colorScheme.primary,
            style = LocalTextStyle.current.merge(MaterialTheme.typography.appPrice),
            fontWeight = FontWeight.Bold,
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = priceUnit(listing.category.type),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = LocalTextStyle.current.merge(MaterialTheme.typography.appPrice),
        )
      }
    }
  }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 844)
@Composable
internal fun BrowseScreenPreview() {
  PolyBazaarTheme {
    BrowseContent(
        uiState =
            BrowseUiState(
                listings =
                    listOf(
                        BrowseListing(
                            id = "drill",
                            title = "Bosch drill set",
                            category = ListingCategory.ITEM_TOOLS,
                            price = 8.0,
                        ),
                        BrowseListing(
                            id = "projector",
                            title = "Mini projector",
                            category = ListingCategory.ITEM_ELECTRONICS,
                            price = 12.0,
                        ),
                    ),
            ),
        onQueryChange = {},
        onTypeSelected = {},
        onCategorySelected = {},
        onRetry = {},
    )
  }
}
