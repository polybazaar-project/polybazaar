// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.photo

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.io.ByteArrayOutputStream

/** A blank [width] x [height] JPEG, as downloaded. Decoding it needs `GraphicsMode.NATIVE`. */
internal fun jpeg(width: Int = 40, height: Int = 40): ByteArray {
  val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
  return ByteArrayOutputStream().use {
    bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)
    it.toByteArray()
  }
}

/** A [width] x [height] image of one [color] (an ARGB int), so a test can tell photos apart. */
internal fun solidImage(color: Int, width: Int = 10, height: Int = 10): ImageBitmap =
    Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        .apply { eraseColor(color) }
        .asImageBitmap()

/**
 * A fake decoder for a [DecodedPhotoCache], which records every photo it is asked to decode.
 *
 * @param image what decoding the given bytes gives; it may suspend, to hold a decode in progress.
 */
internal class FakePhotoDecoder(
    private val image: suspend (ByteArray) -> ImageBitmap? = { ImageBitmap(10, 10) }
) {
  /** Every photo decoded so far, in order, counted when its decoding starts. */
  val decoded = mutableListOf<ByteArray>()

  /** How many times [photo], this very array, was decoded. */
  fun decodesOf(photo: ByteArray): Int = decoded.count { it === photo }

  /** A cache that decodes through this fake. */
  fun cache(maxBytes: Int = Int.MAX_VALUE) =
      DecodedPhotoCache(maxBytes) {
        decoded += it
        image(it)
      }
}
