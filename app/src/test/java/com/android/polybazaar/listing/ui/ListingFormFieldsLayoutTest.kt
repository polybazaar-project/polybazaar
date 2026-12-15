// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.listing.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.polybazaar.listing.model.ListingCategory
import com.android.polybazaar.listing.viewmodel.ListingFormUiState
import com.android.polybazaar.ui.theme.PolyBazaarTheme
import java.time.LocalDate
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The fields of the listing form line up: same heights, errors under their own field (#710). */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w411dp-h914dp-xxhdpi")
class ListingFormFieldsLayoutTest {

  @get:Rule val composeTestRule = createComposeRule()

  /** The form's fields for [uiState], as Create listing and Edit listing show them. */
  private fun setFields(
      uiState: ListingFormUiState = ListingFormUiState(today = TODAY),
      fontScale: Float = 1f,
  ) {
    composeTestRule.setContent {
      val density = LocalDensity.current
      CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
        PolyBazaarTheme {
          Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(18.dp)) {
            ListingDetailsFields(
                uiState = uiState,
                actions = ListingFormActions(),
                errorScroll = rememberListingErrorScroll(uiState) {},
            )
          }
        }
      }
    }
  }

  private fun bounds(tag: String): DpRect =
      composeTestRule.onNodeWithTag(tag, useUnmergedTree = true).getBoundsInRoot()

  private fun assertSame(expected: Dp, actual: Dp, what: String) =
      assertTrue("$what: $actual, expected $expected", abs((expected - actual).value) < 0.5f)

  /** The heights of the one-line fields of an item's form, with no location picked. */
  private fun oneLineFieldHeights(): Map<String, Dp> =
      listOf(
              CreateListingScreenTags.TITLE_FIELD,
              CreateListingScreenTags.PRICE_FIELD,
              CreateListingScreenTags.CATEGORY_FIELD,
              CreateListingScreenTags.REFUND_FIELD,
              CreateListingScreenTags.MAX_RENTAL_DAYS_FIELD,
              CreateListingScreenTags.AVAILABILITY_FIELD,
              ListingLocationFieldTags.FIELD,
          )
          .associateWith { bounds(it).height }

  @Test
  fun atTheDefaultFontSize_everyOneLineFieldIs48dpTall() {
    setFields()

    oneLineFieldHeights().forEach { (tag, height) -> assertSame(48.dp, height, tag) }
  }

  @Test
  fun atALargeFontSize_everyOneLineFieldKeepsTheSameHeight() {
    setFields(fontScale = 1.5f)

    val heights = oneLineFieldHeights()
    val price = heights.getValue(CreateListingScreenTags.PRICE_FIELD)
    heights.forEach { (tag, height) -> assertSame(price, height, tag) }
  }

  @Test
  fun atTheLargestFontSize_priceAndCategoryLineUp() {
    setFields(fontScale = 2f)

    val price = bounds(CreateListingScreenTags.PRICE_FIELD)
    val category = bounds(CreateListingScreenTags.CATEGORY_FIELD)
    assertSame(price.top, category.top, "category top")
    assertSame(price.bottom, category.bottom, "category bottom")
  }

  @Test
  fun afterSavingAnEmptyForm_eachErrorSitsUnderItsOwnField() {
    setFields(ListingFormUiState(today = TODAY, saveAttempted = true))

    val price = bounds(CreateListingScreenTags.PRICE_FIELD)
    val priceError = bounds(CreateListingScreenTags.PRICE_ERROR)
    val category = bounds(CreateListingScreenTags.CATEGORY_FIELD)
    val categoryError = bounds(CreateListingScreenTags.CATEGORY_ERROR)
    assertSame(price.left, priceError.left, "price error left")
    assertTrue("Price error above its field", priceError.top >= price.bottom)
    assertTrue("Price error past its field", priceError.right <= price.right + 0.5.dp)
    assertSame(category.left, categoryError.left, "category error left")
    assertTrue("Category error above its field", categoryError.top >= category.bottom)
    assertTrue("Category error under the price", categoryError.left >= price.right)
  }

  @Test
  fun aWrappedError_keepsItsLinesClose() {
    setFields(ListingFormUiState(today = TODAY, saveAttempted = true))

    val priceError = bounds(CreateListingScreenTags.PRICE_ERROR)
    val layouts = mutableListOf<TextLayoutResult>()
    composeTestRule
        .onNodeWithTag(CreateListingScreenTags.PRICE_ERROR, useUnmergedTree = true)
        .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
    // 17sp a line, not the 24sp of the body text, however many lines it wraps to.
    assertSame(17.dp * layouts.single().lineCount, priceError.height, "price error height")
  }

  @Test
  fun theCategoryMenu_isAsWideAsItsField() {
    setFields()

    composeTestRule
        .onNodeWithTag(CreateListingScreenTags.CATEGORY_FIELD, useUnmergedTree = true)
        .performClick()

    val field = bounds(CreateListingScreenTags.CATEGORY_FIELD).width
    val option = ListingCategory.entries.first { it.type == ListingFormUiState(TODAY).type }
    val menuItem = bounds(CreateListingScreenTags.categoryOption(option)).width
    assertSame(field, menuItem, "menu item width")
  }

  @Test
  fun aSelectedCategory_keepsTheFieldAtTheSameHeight() {
    val category =
        ListingCategory.entries.first { it.type == ListingFormUiState(today = TODAY).type }
    setFields(ListingFormUiState(today = TODAY, category = category, price = "5"))

    val price = bounds(CreateListingScreenTags.PRICE_FIELD)
    val field = bounds(CreateListingScreenTags.CATEGORY_FIELD)
    assertEquals(48f, field.height.value, 0.5f)
    assertSame(price.height, field.height, "category height")
  }

  private companion object {
    val TODAY: LocalDate = LocalDate.of(2026, 12, 15)
  }
}
