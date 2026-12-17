// Co-authored-by: Copilot (Auto)
// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.map.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.android.polybazaar.R
import com.android.polybazaar.listing.model.ListingType
import com.android.polybazaar.listing.ui.priceUnit
import com.android.polybazaar.map.viewmodel.MapMarker
import com.android.polybazaar.photo.rememberCachedPhoto
import com.android.polybazaar.ui.theme.appBody
import com.android.polybazaar.ui.theme.appCaption
import com.android.polybazaar.ui.theme.appFine
import com.android.polybazaar.ui.theme.listingPhotoPlaceholder

/**
 * The previewed listing at the bottom of the map (#342): its photo, whether it's an item or a
 * skill, its title and its price per day. The whole card opens the listing; the cross closes it.
 *
 * The photo fills the card's left edge, top to bottom, so it grows with the text at a large font
 * size instead of floating beside it.
 *
 * @param photo the listing's downloaded photo, or null while it downloads or when it has none: a
 *   placeholder shows instead.
 */
@Composable
internal fun MarkerPreview(
    marker: MapMarker,
    photo: ByteArray?,
    onOpen: () -> Unit,
    onClose: () -> Unit,
) {
  val shape = RoundedCornerShape(20.dp)
  Row(
      modifier =
          Modifier.fillMaxWidth()
              .padding(horizontal = 18.dp)
              .shadow(4.dp, shape)
              // Rounds the photo's corners with the card's.
              .clip(shape)
              .background(MaterialTheme.colorScheme.surface, shape)
              .border(1.dp, MaterialTheme.colorScheme.outline, shape)
              // Role and label: TalkBack reads "Open Bosch drill set", then the card's text.
              .clickable(
                  role = Role.Button,
                  onClickLabel = stringResource(R.string.map_preview_open, marker.title),
                  onClick = onOpen,
              )
              .heightIn(min = 72.dp)
              // As tall as the text, so the photo can fill the card's height.
              .height(IntrinsicSize.Min)
              .padding(end = 4.dp)
              .testTag(MapScreenTags.PREVIEW),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    PreviewPhoto(photo)
    Column(
        modifier = Modifier.weight(1f).padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      TypePill(marker.type)
      Text(
          text = marker.title,
          color = MaterialTheme.colorScheme.onSurface,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
          fontWeight = FontWeight.SemiBold,
          // One line, so a long title doesn't push the price off the card.
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
      )
      Text(
          text = "${marker.price} ${priceUnit(marker.type)}",
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appCaption),
      )
      // The marker sits on the snapped point, not the lender's spot (#23).
      Text(
          text = stringResource(R.string.map_preview_approximate),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appFine),
          modifier = Modifier.testTag(MapScreenTags.PREVIEW_AREA),
      )
    }
    // 48dp: Material 3's IconButton is 40dp, under the touch target the app keeps everywhere.
    IconButton(
        onClick = onClose,
        modifier = Modifier.size(48.dp).testTag(MapScreenTags.PREVIEW_CLOSE),
    ) {
      Icon(
          painter = painterResource(R.drawable.ic_close),
          contentDescription = stringResource(R.string.map_preview_close),
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(18.dp),
      )
    }
  }
}

/** Width of the preview's photo, in dp: about square at the default font size. */
private const val PREVIEW_PHOTO_WIDTH_DP = 104

/**
 * The listing's photo, as tall as the card and cropped to fit, or an image icon while it is missing
 * or decoding.
 */
@Composable
private fun PreviewPhoto(photo: ByteArray?) {
  val decoded = rememberCachedPhoto(photo)
  Box(
      modifier =
          Modifier.width(PREVIEW_PHOTO_WIDTH_DP.dp)
              .fillMaxHeight()
              .background(MaterialTheme.colorScheme.listingPhotoPlaceholder),
      contentAlignment = Alignment.Center,
  ) {
    if (decoded != null) {
      // Decorative: the title next to it names the listing.
      Image(
          painter = BitmapPainter(decoded),
          contentDescription = null,
          contentScale = ContentScale.Crop,
          modifier = Modifier.matchParentSize().testTag(MapScreenTags.PREVIEW_PHOTO),
      )
    } else {
      Icon(
          painter = painterResource(R.drawable.ic_image),
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(20.dp).testTag(MapScreenTags.PREVIEW_PHOTO_PLACEHOLDER),
      )
    }
  }
}

/** "Item" or "Skill" in a small pill, as the markers distinguish them. */
@Composable
private fun TypePill(type: ListingType) {
  Text(
      text =
          stringResource(
              when (type) {
                ListingType.ITEM -> R.string.map_preview_item
                ListingType.SERVICE -> R.string.map_preview_skill
              }
          ),
      color = MaterialTheme.colorScheme.primary,
      style = LocalTextStyle.current.merge(MaterialTheme.typography.appFine),
      fontWeight = FontWeight.SemiBold,
      modifier =
          Modifier.background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
              .padding(horizontal = 8.dp, vertical = 2.dp),
  )
}
