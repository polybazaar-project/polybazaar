// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.photo

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/** Every image here is a real bitmap, which needs Robolectric's native graphics. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DecodedPhotoCacheTest {

  @get:Rule val composeTestRule = createComposeRule()

  /** 10 x 10 at 4 bytes a pixel, the size of [FakePhotoDecoder]'s default image. */
  private val imageBytes = 400

  @Test
  fun get_samePhotoTwice_decodesItOnce() = runTest {
    val decoder = FakePhotoDecoder()
    val cache = decoder.cache()
    val photo = byteArrayOf(1)

    val first = cache.get(photo)
    val second = cache.get(photo)

    assertEquals(1, decoder.decodesOf(photo))
    assertNotNull(first)
    assertSame(first, second)
    assertSame(first, cache.cached(photo))
  }

  @Test
  fun get_newBytesForAnEditedPhoto_decodesThemAndReturnsTheNewImage() = runTest {
    val old = byteArrayOf(1, 2, 3)
    // Downloaded again from the same Storage path: equal bytes, but a new array.
    val edited = old.copyOf()
    val oldImage = ImageBitmap(10, 10)
    val editedImage = ImageBitmap(10, 10)
    val decoder = FakePhotoDecoder { if (it === old) oldImage else editedImage }
    val cache = decoder.cache()

    cache.get(old)
    val shown = cache.get(edited)

    assertSame(editedImage, shown)
    assertEquals(1, decoder.decodesOf(edited))
  }

  @Test
  fun get_pastItsSize_dropsTheLeastRecentlyUsedPhotoAndDecodesItAgain() = runTest {
    val decoder = FakePhotoDecoder()
    val cache = decoder.cache(maxBytes = 2 * imageBytes)
    val a = byteArrayOf(1)
    val b = byteArrayOf(2)
    val c = byteArrayOf(3)

    cache.get(a)
    cache.get(b)
    cache.get(a) // a is now used more recently than b.
    cache.get(c)

    assertNull(cache.cached(b))
    assertNotNull(cache.cached(a))
    assertNotNull(cache.cached(c))
    cache.get(b)
    assertEquals(2, decoder.decodesOf(b))
    assertEquals(1, decoder.decodesOf(a))
  }

  @Test
  fun get_aPhotoLargerThanTheCache_returnsItWithoutKeepingIt() = runTest {
    val cache = FakePhotoDecoder().cache(maxBytes = imageBytes - 1)
    val photo = byteArrayOf(1)

    assertNotNull(cache.get(photo))
    assertNull(cache.cached(photo))
  }

  @Test
  fun get_bytesThatAreNotAnImage_returnsNullAndCachesNothing() = runTest {
    var decodes = 0
    val cache =
        DecodedPhotoCache(Int.MAX_VALUE) {
          decodes++
          decodePhotoPreview(it, StandardTestDispatcher(testScheduler))
        }
    val broken = byteArrayOf(1, 2, 3)

    assertNull(cache.get(broken))
    assertNull(cache.cached(broken))
    // Nothing was kept, so asking again tries again rather than answering null from the cache.
    assertNull(cache.get(broken))
    assertEquals(2, decodes)
    // A valid photo downloaded later to the same path still shows.
    assertEquals(40, cache.get(jpeg())?.width)
  }

  @Test
  fun get_decodesOnTheDecodersDispatcher_notInlineOnTheCallers() = runTest {
    val decodeDispatcher = StandardTestDispatcher(testScheduler)
    val cache =
        DecodedPhotoCache(Int.MAX_VALUE) {
          decodePhotoPreview(it, decodeDispatcher, maxSize = CARD_PHOTO_MAX_SIZE)
        }

    val photo = async(start = CoroutineStart.UNDISPATCHED) { cache.get(jpeg(2048, 1024)) }

    // Started on the caller, but the decoding waits for its own dispatcher.
    assertFalse(photo.isCompleted)
    advanceUntilIdle()
    assertEquals(CARD_PHOTO_MAX_SIZE, photo.await()?.width)
  }

  @Test
  fun clear_dropsEveryPhoto() = runTest {
    val decoder = FakePhotoDecoder()
    val cache = decoder.cache()
    val a = byteArrayOf(1)
    val b = byteArrayOf(2)
    cache.get(a)
    cache.get(b)

    cache.clear()

    assertNull(cache.cached(a))
    assertNull(cache.cached(b))
    cache.get(a)
    assertEquals(2, decoder.decodesOf(a))
  }

  @Test
  fun cardPhotoCache_decodesAtTheCardSize() = runTest {
    val photo = jpeg(2048, 1024)

    val image = cardPhotoCache.get(photo)

    // Halved until one more halving would go below the card size: 2048 / 8 = 256.
    assertEquals(CARD_PHOTO_MAX_SIZE, image?.width)
    assertEquals(CARD_PHOTO_MAX_SIZE / 2, image?.height)
    assertSame(image, cardPhotoCache.cached(photo))
  }

  @Test
  fun rememberCachedPhoto_decodesOnceThenShowsFromTheFirstFrame() {
    val decoder = FakePhotoDecoder()
    val cache = decoder.cache()
    val photo = byteArrayOf(1)
    val shown = mutableListOf<ImageBitmap?>()
    val visible = mutableStateOf(true)
    composeTestRule.setContent { if (visible.value) shown += rememberCachedPhoto(photo, cache) }
    composeTestRule.waitForIdle()

    // Not cached yet: nothing while it decodes, then the photo.
    assertNull(shown.first())
    assertSame(cache.cached(photo), shown.last())

    // Left and shown again, like a card scrolled off and back.
    visible.value = false
    composeTestRule.waitForIdle()
    shown.clear()
    visible.value = true
    composeTestRule.waitForIdle()

    assertSame(cache.cached(photo), shown.first())
    assertEquals(1, decoder.decodesOf(photo))
  }

  @Test
  fun rememberCachedPhoto_aDecodeCutShort_isNotCachedAndStartsAgain() {
    val decoding = CompletableDeferred<ImageBitmap>()
    val decoder = FakePhotoDecoder { decoding.await() }
    val cache = decoder.cache()
    val photo = byteArrayOf(1)
    val visible = mutableStateOf(true)
    var shown: ImageBitmap? = null
    composeTestRule.setContent { if (visible.value) shown = rememberCachedPhoto(photo, cache) }
    composeTestRule.waitForIdle()

    // Leaves the screen before its decode finishes.
    visible.value = false
    composeTestRule.waitForIdle()
    decoding.complete(ImageBitmap(10, 10))
    composeTestRule.waitForIdle()

    assertNull(cache.cached(photo))

    visible.value = true
    composeTestRule.waitForIdle()

    assertEquals(2, decoder.decodesOf(photo))
    assertSame(cache.cached(photo), shown)
    assertNotNull(shown)
  }

  @Test
  fun rememberCachedPhoto_byDefault_usesTheCardPhotoCache() {
    val photo = jpeg()
    var shown: ImageBitmap? = null
    composeTestRule.setContent { shown = rememberCachedPhoto(photo) }

    // Decoded on Dispatchers.Default, which the test clock does not wait for.
    composeTestRule.waitUntil(5_000) { shown != null }

    assertSame(cardPhotoCache.cached(photo), shown)
  }

  @Test
  fun rememberCachedPhoto_withoutAPhoto_showsNothingAndDecodesNothing() {
    val decoder = FakePhotoDecoder()
    var shown: ImageBitmap? = ImageBitmap(1, 1)
    composeTestRule.setContent { shown = rememberCachedPhoto(null, decoder.cache()) }
    composeTestRule.waitForIdle()

    assertNull(shown)
    assertEquals(0, decoder.decoded.size)
  }
}
