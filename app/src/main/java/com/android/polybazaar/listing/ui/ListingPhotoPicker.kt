// Co-authored-by: Claude Code (Claude Opus 5.5)
// Co-authored-by: Copilot (Auto)
package com.android.polybazaar.listing.ui

import android.content.ContentResolver
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.android.polybazaar.R
import com.android.polybazaar.listing.model.ListingRules.MAX_PHOTOS
import com.android.polybazaar.photo.PHOTO_PREVIEW_MAX_SIZE
import com.android.polybazaar.photo.decodePhotoPreview
import com.android.polybazaar.ui.theme.LargeFontScale
import com.android.polybazaar.ui.theme.appBody
import com.android.polybazaar.ui.theme.appCaption
import com.android.polybazaar.ui.theme.appFine
import java.io.IOException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The "Photos" field wired to the system photo pickers and the camera, with the camera permission
 * explanation when it is needed.
 *
 * @param storedPhotos when editing, the Storage paths of the saved photos, shown before [photos].
 * @param enabled whether photos can be added, retaken or removed.
 * @param showError whether to say that the listing needs a photo.
 * @param storedPhotoBytes the saved photos downloaded so far, by Storage path. A missing photo is
 *   asked for through [ListingFormActions.onStoredPhotoShown].
 */
@Composable
internal fun ListingPhotosField(
    photos: List<Uri>,
    actions: ListingFormActions,
    enabled: Boolean,
    showError: Boolean,
    storedPhotos: List<String> = emptyList(),
    storedPhotoBytes: Map<String, ByteArray> = emptyMap(),
) {
  val remainingPhotos = MAX_PHOTOS - storedPhotos.size - photos.size
  // PickMultipleVisualMedia needs a limit above 1, so the last free slot uses the single picker.
  val singlePhotoPicker =
      rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) actions.onPhotosPicked(listOf(uri))
      }
  val multiplePhotoPicker =
      rememberLauncherForActivityResult(
          ActivityResultContracts.PickMultipleVisualMedia(maxOf(remainingPhotos, 2))
      ) { uris ->
        actions.onPhotosPicked(uris)
      }
  val camera = rememberPhotoCamera(actions.startTakingPhoto, actions.finishTakingPhoto)

  PhotoPicker(
      photos = photos,
      onAddPhotos = {
        val request = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        if (remainingPhotos > 1) multiplePhotoPicker.launch(request)
        else singlePhotoPicker.launch(request)
      },
      onTakePhoto = camera::takePhoto,
      onRetakePhoto = camera::retakePhoto,
      onRemovePhoto = actions.onPhotoRemoved,
      enabled = enabled,
      storedPhotos = storedPhotos,
      onRemoveStoredPhoto = actions.onStoredPhotoRemoved,
      storedPreview = { path ->
        rememberStoredPhotoPreview(path, storedPhotoBytes[path], actions.onStoredPhotoShown)
      },
  )
  if (showError) {
    FieldError(
        text = stringResource(R.string.listing_photo_required),
        tag = CreateListingScreenTags.PHOTO_ERROR,
    )
  }
  if (camera.showPermissionExplanation) {
    CameraPermissionDialog(onDismiss = camera::dismissPermissionExplanation)
  }
}

/** Loads a downscaled preview of [uri], or null while loading or when it cannot be read. */
@Composable
private fun rememberPhotoPreview(uri: Uri): ImageBitmap? {
  val contentResolver = LocalContext.current.contentResolver
  val preview by
      produceState<ImageBitmap?>(initialValue = null, uri) {
        value = loadPhotoPreview(contentResolver, uri)
      }
  return preview
}

/**
 * Decodes [uri] scaled down to at most [PHOTO_PREVIEW_MAX_SIZE] pixels on its longest side, or
 * returns null when it cannot be read. Internal so its scaling and error handling can be tested.
 *
 * @param ioDispatcher runs the decoding, off the main thread.
 */
internal suspend fun loadPhotoPreview(
    contentResolver: ContentResolver,
    uri: Uri,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
): ImageBitmap? =
    withContext(ioDispatcher) {
      try {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(contentResolver, uri)) {
                decoder,
                info,
                _ ->
              val scale =
                  PHOTO_PREVIEW_MAX_SIZE.toFloat() / maxOf(info.size.width, info.size.height)
              if (scale < 1f) {
                decoder.setTargetSize(
                    (info.size.width * scale).toInt(),
                    (info.size.height * scale).toInt(),
                )
              }
            }
            .asImageBitmap()
      } catch (e: IOException) {
        // Deleted, offline cloud photo or undecodable: show an empty thumbnail, don't crash.
        null
      } catch (e: SecurityException) {
        // The picker's temporary read access can be lost, e.g. after the app is restored.
        null
      }
    }

/**
 * The thumbnail of the saved photo at [path], decoded from its downloaded [bytes], or null until
 * they are there. Asks for them with [download] when the thumbnail first shows.
 */
@Composable
private fun rememberStoredPhotoPreview(
    path: String,
    bytes: ByteArray?,
    download: (String) -> Unit,
): ImageBitmap? {
  LaunchedEffect(path) { if (bytes == null) download(path) }
  val preview by
      produceState<ImageBitmap?>(initialValue = null, bytes) {
        value = bytes?.let { decodePhotoPreview(it) }
      }
  return preview
}

/**
 * The "Photos" field: "Take photo" and "Gallery" buttons that become a row of thumbnails, followed
 * by "Camera" and "Gallery" tiles until [MAX_PHOTOS] are chosen. Tapping a thumbnail retakes it.
 *
 * When editing, the saved [storedPhotos] come first. They can be removed but not retaken: a retake
 * replaces a photo on this device.
 *
 * @param onAddPhotos opens the gallery.
 * @param onRetakePhoto called with the index of the tapped thumbnail in [photos].
 * @param enabled whether photos can be added, retaken or removed.
 * @param preview loads the thumbnail of a photo; replaceable in tests.
 * @param storedPreview loads the thumbnail of a saved photo from its Storage path.
 */
@Composable
internal fun PhotoPicker(
    photos: List<Uri>,
    onAddPhotos: () -> Unit,
    onTakePhoto: () -> Unit,
    onRetakePhoto: (Int) -> Unit,
    onRemovePhoto: (Uri) -> Unit,
    enabled: Boolean = true,
    preview: @Composable (Uri) -> ImageBitmap? = { rememberPhotoPreview(it) },
    storedPhotos: List<String> = emptyList(),
    onRemoveStoredPhoto: (String) -> Unit = {},
    storedPreview: @Composable (String) -> ImageBitmap? = { null },
) {
  val photoCount = storedPhotos.size + photos.size
  Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
      FieldLabel(
          text = stringResource(R.string.listing_photos_label),
          modifier = Modifier.weight(1f),
      )
      Text(
          text =
              if (photoCount == 0) stringResource(R.string.listing_photos_empty_help)
              else stringResource(R.string.common_count_format, photoCount, MAX_PHOTOS),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appFine),
      )
    }
    if (photoCount == 0) {
      val takePhoto: @Composable (Modifier) -> Unit = { modifier ->
        EmptyPhotoOption(
            title = stringResource(R.string.listing_photo_take),
            subtitle = stringResource(R.string.listing_photo_take_help),
            icon = R.drawable.ic_camera,
            onClick = onTakePhoto,
            enabled = enabled,
            tag = CreateListingScreenTags.TAKE_PHOTO,
            modifier = modifier,
        )
      }
      val gallery: @Composable (Modifier) -> Unit = { modifier ->
        EmptyPhotoOption(
            title = stringResource(R.string.listing_photo_gallery),
            subtitle = pluralStringResource(R.plurals.listing_photo_limit, MAX_PHOTOS, MAX_PHOTOS),
            icon = R.drawable.ic_image,
            onClick = onAddPhotos,
            enabled = enabled,
            tag = CreateListingScreenTags.PHOTO_PICKER,
            modifier = modifier,
        )
      }
      // With large text, side by side cards are too narrow: their subtitles wrap word by word.
      if (LocalDensity.current.fontScale >= LargeFontScale) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          takePhoto(Modifier.fillMaxWidth())
          gallery(Modifier.fillMaxWidth())
        }
      } else {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
          takePhoto(Modifier.weight(1f))
          gallery(Modifier.weight(1f))
        }
      }
    } else {
      Row(
          modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        storedPhotos.forEachIndexed { index, path ->
          PhotoThumbnail(
              preview = storedPreview(path),
              number = index + 1,
              onRetake = null,
              onRemove = { onRemoveStoredPhoto(path) },
              enabled = enabled,
              tag = CreateListingScreenTags.storedPhoto(index),
              removeTag = CreateListingScreenTags.removeStoredPhoto(index),
          )
        }
        photos.forEachIndexed { index, uri ->
          PhotoThumbnail(
              preview = preview(uri),
              number = storedPhotos.size + index + 1,
              onRetake = { onRetakePhoto(index) },
              onRemove = { onRemovePhoto(uri) },
              enabled = enabled,
              tag = CreateListingScreenTags.photo(index),
              removeTag = CreateListingScreenTags.removePhoto(index),
          )
        }
        if (photoCount < MAX_PHOTOS) {
          AddPhotoTile(
              text = stringResource(R.string.listing_photo_camera),
              icon = R.drawable.ic_camera,
              onClick = onTakePhoto,
              enabled = enabled,
              tag = CreateListingScreenTags.TAKE_PHOTO,
          )
          AddPhotoTile(
              text = stringResource(R.string.listing_photo_gallery),
              icon = R.drawable.ic_image,
              onClick = onAddPhotos,
              enabled = enabled,
              tag = CreateListingScreenTags.ADD_PHOTO,
          )
        }
      }
      if (photos.isNotEmpty()) {
        Text(
            text =
                stringResource(
                    if (storedPhotos.isEmpty()) R.string.listing_photo_retake_help
                    else R.string.listing_photo_retake_new_help
                ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = LocalTextStyle.current.merge(MaterialTheme.typography.appFine),
        )
      }
    }
  }
}

private val PhotoShape = RoundedCornerShape(14.dp)
private val ThumbnailSize = 88.dp

@Composable
private fun EmptyPhotoOption(
    title: String,
    subtitle: String,
    icon: Int,
    onClick: () -> Unit,
    enabled: Boolean,
    tag: String,
    modifier: Modifier = Modifier,
) {
  Column(
      modifier =
          modifier
              .clip(PhotoShape)
              .background(MaterialTheme.colorScheme.background)
              .border(1.dp, MaterialTheme.colorScheme.outline, PhotoShape)
              .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
              .padding(14.dp)
              .testTag(tag),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    PhotoBadge(icon = icon)
    Text(
        text = title,
        color = MaterialTheme.colorScheme.primary,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
        fontWeight = FontWeight.SemiBold,
    )
    Text(
        text = subtitle,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appFine),
    )
  }
}

/**
 * A photo with its remove button, numbered from 1 in the row.
 *
 * @param onRetake called when the photo is tapped, or null for a saved photo, which cannot be
 *   retaken.
 */
@Composable
private fun PhotoThumbnail(
    preview: ImageBitmap?,
    number: Int,
    onRetake: (() -> Unit)?,
    onRemove: () -> Unit,
    enabled: Boolean,
    tag: String,
    removeTag: String,
) {
  val retakeLabel = stringResource(R.string.listing_photo_retake, number)
  val removeLabel = stringResource(R.string.listing_photo_remove, number)
  val retake =
      if (onRetake == null) Modifier
      else
          Modifier.clickable(
              enabled = enabled,
              onClickLabel = retakeLabel,
              role = Role.Button,
              onClick = onRetake,
          )
  Box(
      modifier =
          Modifier.size(ThumbnailSize)
              .clip(PhotoShape)
              .background(MaterialTheme.colorScheme.background)
              .border(1.dp, MaterialTheme.colorScheme.outline, PhotoShape)
              .then(retake)
              .testTag(tag)
  ) {
    if (preview != null) {
      Image(
          bitmap = preview,
          contentDescription = stringResource(R.string.listing_photo_number, number),
          contentScale = ContentScale.Crop,
          modifier = Modifier.fillMaxSize(),
      )
    }
    Box(
        modifier =
            Modifier.align(Alignment.TopEnd)
                .padding(4.dp)
                .size(24.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surface)
                .clickable(enabled = enabled, role = Role.Button, onClick = onRemove)
                .semantics { contentDescription = removeLabel }
                .testTag(removeTag),
        contentAlignment = Alignment.Center,
    ) {
      Text(
          text = stringResource(R.string.listing_photo_remove_symbol),
          color = MaterialTheme.colorScheme.onSurface,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
      )
    }
  }
}

@Composable
private fun AddPhotoTile(
    text: String,
    icon: Int,
    onClick: () -> Unit,
    enabled: Boolean,
    tag: String,
) {
  Column(
      modifier =
          Modifier.size(ThumbnailSize)
              .clip(PhotoShape)
              .background(MaterialTheme.colorScheme.background)
              .border(1.dp, MaterialTheme.colorScheme.outline, PhotoShape)
              .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
              .testTag(tag),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
  ) {
    PhotoBadge(icon = icon)
    Text(
        text = text,
        color = MaterialTheme.colorScheme.primary,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appCaption),
        fontWeight = FontWeight.SemiBold,
    )
  }
}

@Composable
private fun PhotoBadge(icon: Int) {
  Box(
      modifier =
          Modifier.size(36.dp)
              .background(
                  MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                  RoundedCornerShape(10.dp),
              ),
      contentAlignment = Alignment.Center,
  ) {
    Icon(
        painter = painterResource(icon),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(20.dp),
    )
  }
}
