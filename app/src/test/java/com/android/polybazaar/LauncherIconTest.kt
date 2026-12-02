// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar

import android.content.Context
import android.graphics.drawable.AdaptiveIconDrawable
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser

@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class LauncherIconTest {

  private val context = ApplicationProvider.getApplicationContext<Context>()

  @Test
  fun launcherIcon_isAdaptiveWithAllLayers() = assertAdaptiveWithAllLayers(R.mipmap.ic_launcher)

  @Test
  fun roundLauncherIcon_isAdaptiveWithAllLayers() =
      assertAdaptiveWithAllLayers(R.mipmap.ic_launcher_round)

  @Test
  fun launcherIcon_usesDedicatedMonochromeDrawable() =
      assertMonochromeIsDedicated(R.mipmap.ic_launcher)

  @Test
  fun roundLauncherIcon_usesDedicatedMonochromeDrawable() =
      assertMonochromeIsDedicated(R.mipmap.ic_launcher_round)

  private fun assertAdaptiveWithAllLayers(iconRes: Int) {
    val icon = ContextCompat.getDrawable(context, iconRes)
    assertTrue("Launcher icon must be an AdaptiveIconDrawable", icon is AdaptiveIconDrawable)
    val adaptive = icon as AdaptiveIconDrawable
    assertNotNull("Foreground layer missing", adaptive.foreground)
    assertNotNull("Background layer missing", adaptive.background)
    assertNotNull("Monochrome layer missing", adaptive.monochrome)
  }

  /** Reads the adaptive-icon XML and returns the drawable id referenced by each layer element. */
  private fun layerDrawables(iconRes: Int): Map<String, Int> {
    val layers = mutableMapOf<String, Int>()
    context.resources.getXml(iconRes).use { parser ->
      while (parser.next() != XmlPullParser.END_DOCUMENT) {
        if (parser.eventType == XmlPullParser.START_TAG && parser.depth == 2) {
          layers[parser.name] = parser.getAttributeResourceValue(ANDROID_NS, "drawable", 0)
        }
      }
    }
    return layers
  }

  private fun assertMonochromeIsDedicated(iconRes: Int) {
    val layers = layerDrawables(iconRes)
    assertEquals(R.drawable.ic_launcher_background, layers["background"])
    assertEquals(R.drawable.ic_launcher_foreground, layers["foreground"])
    assertEquals(
        "Monochrome layer must use the dedicated outline drawable, not the foreground",
        R.drawable.ic_launcher_monochrome,
        layers["monochrome"],
    )
  }

  private companion object {
    const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
  }
}
