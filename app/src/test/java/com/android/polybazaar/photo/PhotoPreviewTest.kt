// Co-authored-by: Claude Code (Claude Fable 5.2, Claude Opus 5.5)
package com.android.polybazaar.photo

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
class PhotoPreviewTest {

  @get:Rule val composeTestRule = createComposeRule()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE) // Decoding needs real bitmaps.
  fun decodePhotoPreview_scalesALargePhotoDown() =
      runTest(StandardTestDispatcher()) {
        val bytes = jpeg(width = 2048, height = 1024)

        val preview = decodePhotoPreview(bytes, StandardTestDispatcher(testScheduler))

        assertNotNull(preview)
        // Halved until one more halving would go below the preview size: 2048 / 4 = 512.
        assertEquals(PHOTO_PREVIEW_MAX_SIZE, preview!!.width)
        assertEquals(PHOTO_PREVIEW_MAX_SIZE / 2, preview.height)
      }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE) // Decoding needs real bitmaps.
  fun decodePhotoPreview_keepsASmallPhotoAsIs() =
      runTest(StandardTestDispatcher()) {
        val preview =
            decodePhotoPreview(jpeg(width = 64, height = 32), StandardTestDispatcher(testScheduler))

        assertEquals(64, preview?.width)
      }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE) // The legacy shadow decodes any bytes.
  fun decodePhotoPreview_returnsNullForBytesThatAreNotAnImage() =
      runTest(StandardTestDispatcher()) {
        assertNull(decodePhotoPreview(byteArrayOf(1, 2, 3), StandardTestDispatcher(testScheduler)))
      }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE) // Decoding needs real bitmaps.
  fun rememberPhoto_stillDecodesAThumbnailWithoutTheCardCache() {
    val photo = jpeg(width = 2048, height = 1024)
    var shown: ImageBitmap? = null
    composeTestRule.setContent { shown = rememberPhoto(photo) }

    // Decoded on Dispatchers.Default, which the test clock does not wait for.
    composeTestRule.waitUntil(5_000) { shown != null }

    // The Inbox, conversation and review photos keep their size, and stay out of the card cache.
    assertEquals(PHOTO_PREVIEW_MAX_SIZE, shown?.width)
    assertNull(cardPhotoCache.cached(photo))
  }
}
