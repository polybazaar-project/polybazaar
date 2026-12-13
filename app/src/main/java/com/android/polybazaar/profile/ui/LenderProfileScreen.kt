// Co-authored-by: Copilot (Auto)
// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.profile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.android.polybazaar.R
import com.android.polybazaar.auth.model.User
import com.android.polybazaar.auth.ui.AuthBackButton
import com.android.polybazaar.auth.ui.AuthCard
import com.android.polybazaar.auth.ui.AuthTitleGroup
import com.android.polybazaar.browse.ui.ListingCard
import com.android.polybazaar.browse.viewmodel.BrowseListing
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.ui.message
import com.android.polybazaar.listing.model.ListingCategory
import com.android.polybazaar.profile.viewmodel.LenderProfileUiState
import com.android.polybazaar.profile.viewmodel.LenderProfileViewModel
import com.android.polybazaar.review.model.ReviewRole
import com.android.polybazaar.review.model.RoleRating
import com.android.polybazaar.ui.theme.appBody
import com.android.polybazaar.ui.theme.appCaption
import com.android.polybazaar.ui.theme.appIntro
import com.android.polybazaar.ui.theme.appNote
import com.android.polybazaar.ui.theme.appProfileName
import com.android.polybazaar.ui.theme.appRegular

object LenderProfileScreenTags {
  const val SCREEN = "lender_profile_screen"
  const val BACK_BUTTON = "lender_profile_back_button"
  const val LOADING_INDICATOR = "lender_profile_loading_indicator"
  const val ERROR_MESSAGE = "lender_profile_error_message"
  const val NOT_FOUND = "lender_profile_not_found"
  const val NAME = "lender_profile_name"
  const val VERIFIED = "lender_profile_verified"
  const val BIO = "lender_profile_bio"
  const val NO_LISTINGS = "lender_profile_no_listings"
  const val RATING_LENDER = "lender_profile_rating_lender"
  const val RATING_RENTER = "lender_profile_rating_renter"
  const val RATINGS_ERROR = "lender_profile_ratings_error"

  /** Tag of the card showing the listing with [listingId]. */
  fun listing(listingId: String) = "lender_profile_listing_$listingId"
}

/** What the page shows under its header, decided by [lenderProfileBody]. */
internal sealed interface LenderProfileBody {
  data object Loading : LenderProfileBody

  /** The profile could not be read, because of [error]. */
  class Error(val error: AppError) : LenderProfileBody

  data object NotFound : LenderProfileBody

  data object Profile : LenderProfileBody
}

/**
 * Picks the page body for [state]. A profile that arrived is shown even if it later stopped
 * updating or the listings failed; a listings error then appears in the listings section instead of
 * hiding the whole page. Without a profile, a profile error means it could not be read (offline,
 * for example), so it is not reported as "not found".
 */
internal fun lenderProfileBody(state: LenderProfileUiState): LenderProfileBody =
    when {
      state.isLoading -> LenderProfileBody.Loading
      state.profile != null -> LenderProfileBody.Profile
      state.profileError != null -> LenderProfileBody.Error(state.profileError)
      else -> LenderProfileBody.NotFound
    }

/** Gap between two listing cards, the same as on Browse. */
private val ListingSpacing = 14.dp

/** Side margin of the page, the x of the identity card in the Figma profile frames. */
private val PageMargin = 18.dp

/** Height of a rating row in the Figma "Role averages" block, also the minimum touch target. */
private val RatingRowMinHeight = 48.dp

/** Size of the star and the chevron of a rating row in the Figma "Role averages" block. */
private val RatingIconSize = 18.dp

/**
 * Another user's profile screen: loads the user with [lenderUid] into [viewModel] and shows it.
 *
 * @param onBack called when the user taps the back button.
 * @param onOpenListing called with a listing's id when the user taps its card.
 * @param menu the ⋮ menu at the end of the header, given the user once their profile has loaded.
 * @param onOpenReviews called with the user's uid and a role when one of their average ratings is
 *   tapped, to show their reviews in that role. Does nothing by default.
 */
@Composable
fun LenderProfileScreen(
    viewModel: LenderProfileViewModel,
    lenderUid: String,
    onBack: () -> Unit,
    onOpenListing: (String) -> Unit,
    menu: @Composable (otherUser: User?) -> Unit = {},
    onOpenReviews: (uid: String, role: ReviewRole) -> Unit = { _, _ -> },
) {
  // Keyed on the uid, so the screen loads again only when it is given another user.
  LaunchedEffect(lenderUid) { viewModel.loadLender(lenderUid) }
  val uiState by viewModel.uiState.collectAsState()
  LenderProfileContent(
      uiState = uiState,
      onBack = onBack,
      onOpenListing = onOpenListing,
      menu = { menu(uiState.profile) },
      onOpenReviews = onOpenReviews,
  )
}

/**
 * Another user's profile, a lender's or a renter's: their photo, name, bio, average ratings and
 * listings.
 *
 * The email is deliberately not shown (open question in #231).
 *
 * @param uiState what [LenderProfileViewModel] loaded.
 * @param onBack called when the user taps the back button.
 * @param onOpenListing called with a listing's id when the user taps its card.
 * @param menu the ⋮ menu at the end of the header, such as Block (#645).
 * @param onOpenReviews called with the user's uid and a role when one of their average ratings is
 *   tapped, to show their reviews in that role. Does nothing by default.
 */
@Composable
fun LenderProfileContent(
    uiState: LenderProfileUiState,
    onBack: () -> Unit,
    onOpenListing: (String) -> Unit,
    menu: @Composable () -> Unit = {},
    onOpenReviews: (uid: String, role: ReviewRole) -> Unit = { _, _ -> },
) {
  // A single lazy list, so the header, the card and any number of listings scroll together.
  LazyColumn(
      modifier =
          Modifier.fillMaxSize()
              .background(MaterialTheme.colorScheme.background)
              .safeDrawingPadding()
              .testTag(LenderProfileScreenTags.SCREEN),
      contentPadding = PaddingValues(bottom = 16.dp),
  ) {
    item { Header(onBack = onBack, menu = menu) }
    when (val body = lenderProfileBody(uiState)) {
      LenderProfileBody.Loading -> item { LoadingIndicator() }
      is LenderProfileBody.Error ->
          item {
            StatusText(
                text = body.error.message(),
                color = MaterialTheme.colorScheme.error,
                tag = LenderProfileScreenTags.ERROR_MESSAGE,
            )
          }
      LenderProfileBody.NotFound ->
          item {
            StatusText(
                text = stringResource(R.string.lender_profile_not_found),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                tag = LenderProfileScreenTags.NOT_FOUND,
            )
          }
      LenderProfileBody.Profile -> profileItems(uiState, onOpenListing, onOpenReviews)
    }
  }
}

/** The identity card, then the user's listings, or why there are none to show. */
private fun LazyListScope.profileItems(
    uiState: LenderProfileUiState,
    onOpenListing: (String) -> Unit,
    onOpenReviews: (String, ReviewRole) -> Unit,
) {
  // Only called for LenderProfileBody.Profile, where the profile is never null.
  val profile = uiState.profile ?: return
  item {
    IdentityCard(profile, uiState.photo) {
      RoleAverages(uiState = uiState, onOpenReviews = { role -> onOpenReviews(profile.uid, role) })
    }
  }
  item { ListingsTitle() }
  val error = uiState.listingsError
  when {
    // A failed load must not read as "no listings": offline, the user may well have some.
    error != null ->
        item {
          StatusText(
              text = error.message(),
              color = MaterialTheme.colorScheme.error,
              tag = LenderProfileScreenTags.ERROR_MESSAGE,
          )
        }
    uiState.listings.isEmpty() ->
        item {
          StatusText(
              text = stringResource(R.string.lender_profile_no_listings),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              tag = LenderProfileScreenTags.NO_LISTINGS,
          )
        }
    else ->
        items(uiState.listings, key = { it.id }) { listing ->
          LenderListingCard(
              listing = listing,
              photo = listing.photoPath?.let { uiState.photos[it] },
              onClick = { onOpenListing(listing.id) },
          )
        }
  }
}

@Composable
private fun Header(onBack: () -> Unit, menu: @Composable () -> Unit) {
  // 54dp: height of the "Profile header" row in the Figma profile frames.
  Row(
      modifier = Modifier.fillMaxWidth().height(54.dp).padding(horizontal = PageMargin),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    AuthBackButton(
        onClick = onBack,
        modifier = Modifier.testTag(LenderProfileScreenTags.BACK_BUTTON),
    )
    // Takes the free width, so the menu sits at the end of the row.
    Box(modifier = Modifier.weight(1f)) {
      AuthTitleGroup(
          title = stringResource(R.string.lender_profile_title),
          eyebrow = stringResource(R.string.lender_profile_eyebrow),
      )
    }
    menu()
  }
}

/**
 * Avatar showing [photo] (the default photo while it is null), name with the "Verified" mark, bio,
 * then [ratings], laid out like the profile identity card.
 */
@Composable
private fun IdentityCard(profile: User, photo: ByteArray?, ratings: @Composable () -> Unit) {
  AuthCard {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
      ProfileAvatar(savedPhoto = photo)
      Text(
          text = profile.username,
          color = MaterialTheme.colorScheme.onSurface,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appProfileName),
          fontWeight = FontWeight.Bold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          // Takes what is left of the row, so a long name ends in "…" before the mark.
          modifier = Modifier.weight(1f, fill = false).testTag(LenderProfileScreenTags.NAME),
      )
      // The person shown owns a listing or started a conversation, and the security rules let
      // only users with a verified EPFL email create either.
      Text(
          text = stringResource(R.string.lender_profile_verified),
          color = MaterialTheme.colorScheme.primary,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
          fontWeight = FontWeight.SemiBold,
          modifier = Modifier.testTag(LenderProfileScreenTags.VERIFIED),
      )
    }
    profile.bio
        .takeIf { it.isNotBlank() }
        ?.let { bio ->
          // Not cut to two lines as on "My profile": the bio is what others read to judge them.
          Text(
              text = bio,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              style = LocalTextStyle.current.merge(MaterialTheme.typography.appCaption),
              lineHeight = 1.35.em,
              modifier = Modifier.testTag(LenderProfileScreenTags.BIO),
          )
        }
    ratings()
  }
}

/**
 * The user's average rating as a lender and as a renter, each opening their reviews in that role
 * through [onOpenReviews]. Until the averages arrive (or offline, if they never do) both rows show
 * a dash and can't be tapped; if they can't be read, one line says so instead.
 */
@Composable
private fun RoleAverages(uiState: LenderProfileUiState, onOpenReviews: (ReviewRole) -> Unit) {
  if (uiState.trustSummaryError != null) {
    Text(
        text = stringResource(R.string.lender_profile_ratings_error),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
        modifier = Modifier.testTag(LenderProfileScreenTags.RATINGS_ERROR),
    )
    return
  }
  // Null while the averages are loading.
  val summary = uiState.trustSummary
  Column {
    RoleAverageRow(
        label = stringResource(R.string.lender_profile_as_lender),
        rating = summary?.asLender,
        onClick = { onOpenReviews(ReviewRole.LENDER) },
        tag = LenderProfileScreenTags.RATING_LENDER,
    )
    RoleAverageRow(
        label = stringResource(R.string.lender_profile_as_renter),
        rating = summary?.asRenter,
        onClick = { onOpenReviews(ReviewRole.RENTER) },
        tag = LenderProfileScreenTags.RATING_RENTER,
    )
  }
}

/**
 * One row of the "Role averages" block: [label], then a star and the average with one decimal, or
 * "No ratings yet", then a chevron. While [rating] is null (not loaded yet) it shows a dash and
 * [onClick] is disabled. Its minimum height doesn't depend on the value, so the card keeps its
 * height when the averages arrive.
 */
@Composable
private fun RoleAverageRow(
    label: String,
    rating: RoleRating?,
    onClick: () -> Unit,
    tag: String,
) {
  val average = rating?.average?.takeIf { rating.count > 0 }
  val locale = LocalConfiguration.current.locales[0]
  val value =
      when {
        rating == null -> stringResource(R.string.lender_profile_rating_loading)
        average == null -> stringResource(R.string.lender_profile_no_ratings)
        else -> String.format(locale, "%.1f", average)
      }
  val description = stringResource(R.string.lender_profile_open_reviews, label, value)
  Row(
      modifier =
          Modifier.fillMaxWidth()
              .heightIn(min = RatingRowMinHeight)
              .testTag(tag)
              .clickable(enabled = rating != null, role = Role.Button, onClick = onClick)
              // TalkBack reads only this label, not the texts below too.
              .clearAndSetSemantics { contentDescription = description },
      horizontalArrangement = Arrangement.spacedBy(8.dp),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    // The label wraps on a long translation or a large font; the value never does.
    Text(
        text = label,
        color = MaterialTheme.colorScheme.onSurface,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
        fontWeight = FontWeight.Medium,
        modifier = Modifier.weight(1f),
    )
    if (average != null) {
      Icon(
          painter = painterResource(R.drawable.ic_star),
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(RatingIconSize),
      )
      Text(
          text = value,
          color = MaterialTheme.colorScheme.onSurface,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appRegular),
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          softWrap = false,
      )
    } else {
      // "No ratings yet" and the loading dash, in the secondary text colour.
      Text(
          text = value,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
          maxLines = 1,
          softWrap = false,
      )
    }
    Icon(
        painter = painterResource(R.drawable.ic_chevron_down),
        contentDescription = null,
        // The down chevron turned to point right, dimmed while the row can't be tapped.
        tint =
            if (rating != null) MaterialTheme.colorScheme.onSurface
            else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(RatingIconSize).rotate(-90f),
    )
  }
}

@Composable
private fun ListingsTitle() {
  // 2dp on top: the Figma gap of 12dp between cards, minus the 10dp AuthCard keeps below itself.
  Text(
      text = stringResource(R.string.lender_profile_listings_title),
      color = MaterialTheme.colorScheme.onSurface,
      style = LocalTextStyle.current.merge(MaterialTheme.typography.appIntro),
      fontWeight = FontWeight.SemiBold,
      modifier = Modifier.padding(start = PageMargin, end = PageMargin, top = 2.dp, bottom = 12.dp),
  )
}

/**
 * Browse's listing card showing [photo] (the placeholder while it is null), which opens the listing
 * when tapped.
 */
@Composable
private fun LenderListingCard(listing: BrowseListing, photo: ByteArray?, onClick: () -> Unit) {
  Box(
      modifier =
          Modifier.padding(start = PageMargin, end = PageMargin, bottom = ListingSpacing)
              .testTag(LenderProfileScreenTags.listing(listing.id))
  ) {
    ListingCard(listing = listing, photo = photo, onClick = onClick)
  }
}

@Composable
private fun LoadingIndicator() {
  Box(
      modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
      contentAlignment = Alignment.Center,
  ) {
    CircularProgressIndicator(
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(32.dp).testTag(LenderProfileScreenTags.LOADING_INDICATOR),
    )
  }
}

/** A short line explaining why there is nothing to show (error, not found, no listings). */
@Composable
private fun StatusText(text: String, color: Color, tag: String) {
  Text(
      text = text,
      color = color,
      style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
      modifier =
          Modifier.fillMaxWidth().padding(horizontal = PageMargin, vertical = 8.dp).testTag(tag),
  )
}

/** A user with one listing, for the IDE preview. Internal so a test can render it too. */
@Preview(showBackground = true, widthDp = 412, heightDp = 844)
@Composable
internal fun LenderProfileContentPreview() {
  LenderProfileContent(
      uiState =
          LenderProfileUiState(
              profile =
                  User(
                      uid = "preview",
                      email = "",
                      username = "James Richard",
                      bio = "Weekend maker, careful borrower, and always happy to share tools.",
                  ),
              listings =
                  listOf(
                      BrowseListing(
                          id = "drill",
                          title = "Bosch drill set",
                          category = ListingCategory.ITEM_TOOLS,
                          price = 8.0,
                      )
                  ),
              profileLoaded = true,
              listingsLoaded = true,
          ),
      onBack = {},
      onOpenListing = {},
  )
}
