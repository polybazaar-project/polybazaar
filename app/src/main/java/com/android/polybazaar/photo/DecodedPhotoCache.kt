// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.photo

import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap

/**
 * The longest side, in pixels, a listing card's photo is decoded for: the card shows it at 90 dp,
 * about 240 px. Decoding keeps the longest side between this and twice it, so a 1600 px photo
 * becomes 400 x 300, about 470 KB.
 */
internal const val CARD_PHOTO_MAX_SIZE = 256

/**
 * Photos already decoded, so a listing card that scrolls back shows its photo at once instead of
 * decoding it again (#510).
 *
 * Keyed by the downloaded [ByteArray] itself: an array is equal only to itself, so the new bytes of
 * an edited photo, downloaded to the same Storage path, are decoded again rather than showing the
 * old photo. Least recently used photos are dropped once the cache holds [maxBytes] of bitmaps.
 * Safe to use from any thread.
 *
 * @param maxBytes the memory the decoded bitmaps may take, counted as 4 bytes a pixel.
 * @param decode decodes downloaded bytes, or returns null when they are not an image.
 */
internal class DecodedPhotoCache(
    maxBytes: Int,
    private val decode: suspend (ByteArray) -> ImageBitmap?,
) {
  private val bitmaps =
      object : LruCache<ByteArray, ImageBitmap>(maxBytes) {
        override fun sizeOf(key: ByteArray, value: ImageBitmap): Int =
            value.width * value.height * BYTES_PER_PIXEL
      }

  /** The decoded [photo] if it is still cached, without decoding it. */
  fun cached(photo: ByteArray): ImageBitmap? = bitmaps.get(photo)

  /**
   * The decoded [photo], from the cache or decoded and then cached. Null, and nothing cached, when
   * the bytes are not an image.
   */
  suspend fun get(photo: ByteArray): ImageBitmap? =
      cached(photo) ?: decode(photo)?.also { bitmaps.put(photo, it) }

  /** Drops every cached photo. */
  fun clear() = bitmaps.evictAll()

  private companion object {
    const val BYTES_PER_PIXEL = 4
  }
}

/**
 * The listing cards' photos, for the whole process, so they outlive leaving the Browse tab and a
 * rotation. Up to an eighth of the app's heap: about 24 MB, some 50 card photos, with a 192 MB
 * heap.
 */
internal val cardPhotoCache =
    DecodedPhotoCache(
        maxBytes =
            (Runtime.getRuntime().maxMemory() / 8).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    ) {
      decodePhotoPreview(it, maxSize = CARD_PHOTO_MAX_SIZE)
    }

/**
 * Like [rememberPhoto], but through [cache]: a photo already decoded shows from the first frame,
 * with no placeholder. Null while missing or decoding. A decode cut short by the card leaving the
 * screen is not cached, and starts again when it comes back.
 */
@Composable
internal fun rememberCachedPhoto(
    photo: ByteArray?,
    cache: DecodedPhotoCache = cardPhotoCache,
): ImageBitmap? {
  // Keyed by the bytes, so new bytes never show the previous photo while they decode.
  val decoded = remember(photo, cache) { mutableStateOf(photo?.let(cache::cached)) }
  LaunchedEffect(photo, cache) {
    if (photo != null && decoded.value == null) decoded.value = cache.get(photo)
  }
  return decoded.value
}
