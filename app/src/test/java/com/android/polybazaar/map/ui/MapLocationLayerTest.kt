// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.map.ui

import android.Manifest
import android.app.Application
import android.content.Context
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.down
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocusable
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.test.up
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityOptionsCompat
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.polybazaar.R
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.map.model.Campus
import com.android.polybazaar.map.model.Coordinates
import com.android.polybazaar.map.model.FakeLocationRepository
import com.android.polybazaar.map.viewmodel.MapCentre
import com.android.polybazaar.map.viewmodel.RenterLocationViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

@RunWith(AndroidJUnit4::class)
class MapLocationLayerTest {

  @get:Rule val composeTestRule = createComposeRule()

  private val context: Context = ApplicationProvider.getApplicationContext()

  private fun node(tag: String) = composeTestRule.onNodeWithTag(tag, useUnmergedTree = true)

  private fun setContent(centre: MapCentre, actions: MapLocationActions = MapLocationActions()) {
    composeTestRule.setContent { MapLocationContent(centre = centre, actions = actions) }
  }

  @Test
  fun undecided_explainsWhy_andContinueOrNotNowCallBack() {
    val calls = mutableListOf<String>()
    setContent(
        MapCentre.Undecided,
        MapLocationActions(onContinue = { calls += "continue" }, onNotNow = { calls += "not now" }),
    )

    composeTestRule
        .onNodeWithText(context.getString(R.string.map_location_reason_title))
        .assertIsDisplayed()
    node(MapLocationTags.CONTINUE_BUTTON).performClick()
    node(MapLocationTags.NOT_NOW_BUTTON).assertHeightIsAtLeast(48.dp).performClick()

    assertEquals(listOf("continue", "not now"), calls)
  }

  @Test
  fun locating_showsThePill() {
    setContent(MapCentre.Locating)

    node(MapLocationTags.LOCATING_PILL).assertIsDisplayed()
    composeTestRule.onNodeWithText(context.getString(R.string.map_locating)).assertIsDisplayed()
  }

  @Test
  fun located_showsNothingOverTheMap() {
    setContent(MapCentre.Located(Coordinates(46.52, 6.57)))

    node(MapLocationTags.REASON_CARD).assertDoesNotExist()
    node(MapLocationTags.LOCATING_PILL).assertDoesNotExist()
    node(MapLocationTags.CAMPUS_PILL).assertDoesNotExist()
    node(MapLocationTags.CHOOSER_CARD).assertDoesNotExist()
  }

  @Test
  fun onCampus_saysWhichOne_andChangeCallsBack() {
    var changes = 0
    setContent(MapCentre.OnCampus(Campus.UNIL), MapLocationActions(onChangeCampus = { changes++ }))

    composeTestRule
        .onNodeWithText(context.getString(R.string.map_showing_campus, "UNIL"))
        .assertIsDisplayed()
    node(MapLocationTags.CHANGE_BUTTON).assertHeightIsAtLeast(48.dp).performClick()

    assertEquals(1, changes)
  }

  @Test
  fun needsChoice_offersBothCampuses_withoutCancel() {
    val chosen = mutableListOf<Campus>()
    setContent(MapCentre.NeedsChoice(), MapLocationActions(onChooseCampus = { chosen += it }))

    node(MapLocationTags.campusButton(Campus.EPFL)).assertIsNotSelected()
    node(MapLocationTags.campusButton(Campus.UNIL)).assertHeightIsAtLeast(48.dp).performClick()
    // The map needs a centre, so there is nothing to cancel to.
    node(MapLocationTags.CANCEL_BUTTON).assertDoesNotExist()

    assertEquals(listOf(Campus.UNIL), chosen)
  }

  @Test
  fun changingCampus_showsTheCurrentOneSelected_andCancelCallsBack() {
    var cancels = 0
    setContent(
        MapCentre.NeedsChoice(current = Campus.EPFL),
        MapLocationActions(onCancelChoice = { cancels++ }),
    )

    node(MapLocationTags.campusButton(Campus.EPFL)).assertIsSelected()
    node(MapLocationTags.campusButton(Campus.UNIL)).assertIsNotSelected()
    node(MapLocationTags.CANCEL_BUTTON).performClick()

    assertEquals(1, cancels)
  }

  // ---- The dim blocks the screen behind the card (#709) ----

  /** Taps that reached the screen behind the card. */
  private var tapsBehind = 0

  /** Long presses that reached the screen behind the card. */
  private var longPressesBehind = 0

  /** How far the screen behind the card was scrolled. */
  private val scrollBehind = ScrollState(0)

  /** A tall, scrollable, tappable screen, like the listings or the map behind the card. */
  @OptIn(ExperimentalFoundationApi::class)
  @Composable
  private fun ScreenBehind() {
    Column(Modifier.fillMaxSize().verticalScroll(scrollBehind)) {
      Box(
          Modifier.fillMaxWidth().height(3000.dp).combinedClickable(
              onLongClick = { longPressesBehind++ }
          ) {
            tapsBehind++
          }
      )
    }
  }

  /** The map's layer over [ScreenBehind]: no way to dismiss the card. */
  private fun showOnTheMap(centre: MapCentre, actions: MapLocationActions = MapLocationActions()) {
    composeTestRule.setContent {
      Box(Modifier.fillMaxSize()) {
        ScreenBehind()
        MapLocationContent(centre = centre, actions = actions)
      }
    }
  }

  /** Browse's cards over [ScreenBehind]: a tap on the dim calls [onDismiss]. */
  private fun showOnBrowse(
      centre: MapCentre,
      onDismiss: () -> Unit,
      actions: MapLocationActions = MapLocationActions(),
  ) {
    composeTestRule.setContent {
      Box(Modifier.fillMaxSize()) {
        ScreenBehind()
        LocationCards(centre, actions, onDismiss)
      }
    }
  }

  /** The top of the card tagged [tag], in pixels from the top of the screen. */
  private fun cardTop(tag: String): Float = node(tag).fetchSemanticsNode().boundsInRoot.top

  /** A tap on the dim, halfway between the top of the screen and the card's top. */
  private fun tapAboveTheCard(tag: String) {
    val y = cardTop(tag) / 2
    composeTestRule.onRoot().performTouchInput { click(Offset(centerX, y)) }
  }

  /** A swipe up on the dim, from just above the card to the top of the screen. */
  private fun swipeAboveTheCard(tag: String) {
    val startY = cardTop(tag) - 1f
    composeTestRule.onRoot().performTouchInput { swipeUp(startY = startY, endY = 0f) }
  }

  @Test
  fun reasonCard_aTapOnTheDim_doesNotReachTheScreenBehind() {
    showOnTheMap(MapCentre.Undecided)

    tapAboveTheCard(MapLocationTags.REASON_CARD)

    assertEquals(0, tapsBehind)
  }

  @Test
  fun chooserCard_aTapOnTheDim_doesNotReachTheScreenBehind() {
    showOnTheMap(MapCentre.NeedsChoice())

    tapAboveTheCard(MapLocationTags.CHOOSER_CARD)

    assertEquals(0, tapsBehind)
  }

  @Test
  fun aLongPressOnTheDim_doesNotReachTheScreenBehind() {
    showOnTheMap(MapCentre.Undecided)
    val y = cardTop(MapLocationTags.REASON_CARD) / 2

    composeTestRule.onRoot().performTouchInput { longClick(Offset(centerX, y)) }
    composeTestRule.waitForIdle()

    assertEquals(0, longPressesBehind)
    assertEquals(0, tapsBehind)
  }

  @Test
  fun aSwipeOnTheDim_doesNotScrollTheScreenBehind() {
    showOnTheMap(MapCentre.Undecided)

    swipeAboveTheCard(MapLocationTags.REASON_CARD)
    composeTestRule.waitForIdle()

    assertEquals(0, scrollBehind.value)
  }

  @Test
  fun onTheMap_aTapOnTheDim_keepsTheCardUp_andCallsNoAction() {
    val calls = mutableListOf<String>()
    showOnTheMap(
        MapCentre.NeedsChoice(current = Campus.EPFL),
        MapLocationActions(
            onChooseCampus = { calls += "campus" },
            onCancelChoice = { calls += "cancel" },
        ),
    )

    tapAboveTheCard(MapLocationTags.CHOOSER_CARD)

    node(MapLocationTags.CHOOSER_CARD).assertIsDisplayed()
    assertEquals(emptyList<String>(), calls)
    assertEquals(0, tapsBehind)
  }

  @Test
  fun onBrowse_aTapOnTheDim_dismissesOnce() {
    var dismissals = 0
    showOnBrowse(MapCentre.Undecided, onDismiss = { dismissals++ })

    tapAboveTheCard(MapLocationTags.REASON_CARD)

    assertEquals(1, dismissals)
    assertEquals(0, tapsBehind)
  }

  @Test
  fun onBrowse_aTapOnTheCardsBlankSpace_doesNotDismiss() {
    var dismissals = 0
    showOnBrowse(MapCentre.Undecided, onDismiss = { dismissals++ })

    // The header's title, then the card's top padding beside the drag handle.
    composeTestRule
        .onNodeWithText(context.getString(R.string.map_location_reason_title))
        .performClick()
    val top = cardTop(MapLocationTags.REASON_CARD)
    composeTestRule.onRoot().performTouchInput { click(Offset(width / 4f, top + 4f)) }

    assertEquals(0, dismissals)
    assertEquals(0, tapsBehind)
  }

  @Test
  fun onBrowse_aDragOnTheDim_doesNotDismiss() {
    var dismissals = 0
    showOnBrowse(MapCentre.Undecided, onDismiss = { dismissals++ })

    swipeAboveTheCard(MapLocationTags.REASON_CARD)
    composeTestRule.waitForIdle()

    assertEquals(0, dismissals)
    assertEquals(0, scrollBehind.value)
  }

  @Test
  fun onBrowse_aLongPressOnTheDim_doesNotDismiss() {
    var dismissals = 0
    showOnBrowse(MapCentre.Undecided, onDismiss = { dismissals++ })
    val y = cardTop(MapLocationTags.REASON_CARD) / 2

    composeTestRule.onRoot().performTouchInput { longClick(Offset(centerX, y)) }
    composeTestRule.waitForIdle()

    assertEquals(0, dismissals)
    assertEquals(0, longPressesBehind)
    node(MapLocationTags.REASON_CARD).assertIsDisplayed()
  }

  @Test
  fun onBrowse_aSecondFingerOnTheDim_doesNotDismiss() {
    var dismissals = 0
    showOnBrowse(MapCentre.Undecided, onDismiss = { dismissals++ })
    val y = cardTop(MapLocationTags.REASON_CARD) / 2

    // Two fingers down on the dim, still, then both lift. The second lands within the touch slop of
    // the first, so it's the second finger that stops the tap, not the distance between them.
    composeTestRule.onRoot().performTouchInput {
      down(0, Offset(centerX, y))
      down(1, Offset(centerX + 1f, y))
      up(1)
      up(0)
    }
    composeTestRule.waitForIdle()

    assertEquals(0, dismissals)
    assertEquals(0, tapsBehind)
  }

  @Test
  fun onBrowse_theReasonCardsButtons_stillWork_withoutDismissing() {
    val calls = mutableListOf<String>()
    showOnBrowse(
        MapCentre.Undecided,
        onDismiss = { calls += "dismiss" },
        actions =
            MapLocationActions(
                onContinue = { calls += "continue" },
                onNotNow = { calls += "not now" },
            ),
    )

    node(MapLocationTags.CONTINUE_BUTTON).performClick()
    node(MapLocationTags.NOT_NOW_BUTTON).performClick()

    assertEquals(listOf("continue", "not now"), calls)
  }

  @Test
  fun onBrowse_theChoosersButtons_stillWork_withoutDismissing() {
    val calls = mutableListOf<String>()
    showOnBrowse(
        MapCentre.NeedsChoice(current = Campus.EPFL),
        onDismiss = { calls += "dismiss" },
        actions =
            MapLocationActions(
                onChooseCampus = { calls += "campus ${it.name}" },
                onCancelChoice = { calls += "cancel" },
            ),
    )

    node(MapLocationTags.campusButton(Campus.UNIL)).performClick()
    node(MapLocationTags.CANCEL_BUTTON).performClick()

    assertEquals(listOf("campus UNIL", "cancel"), calls)
  }

  @Test
  fun theDim_addsNothingTalkBackCanFocus() {
    setContent(MapCentre.Undecided)
    val outsideTheCard =
        !isRoot() and
            !hasTestTag(MapLocationTags.REASON_CARD) and
            !hasAnyAncestor(hasTestTag(MapLocationTags.REASON_CARD))
    val talkBackCanReach =
        hasClickAction() or
            isFocusable() or
            hasText("", substring = true) or
            hasContentDescription("", substring = true)

    // TalkBack only reaches the card: the dim has no click action, focus, text or description.
    composeTestRule
        .onAllNodes(outsideTheCard and talkBackCanReach, useUnmergedTree = true)
        .assertCountEquals(0)
  }

  @Test
  fun onceLocated_theCardAndItsDimGo_andTheScreenBehindTakesTapsAgain() {
    var centre by mutableStateOf<MapCentre>(MapCentre.Undecided)
    composeTestRule.setContent {
      Box(Modifier.fillMaxSize()) {
        ScreenBehind()
        MapLocationContent(centre = centre, actions = MapLocationActions())
      }
    }
    val y = cardTop(MapLocationTags.REASON_CARD) / 2

    // The location read finishes while the card is up.
    centre = MapCentre.Located(Coordinates(46.52, 6.57))
    composeTestRule.waitForIdle()
    composeTestRule.onRoot().performTouchInput { click(Offset(centerX, y)) }

    node(MapLocationTags.REASON_CARD).assertDoesNotExist()
    assertEquals(1, tapsBehind)
  }

  // ---- With the real ViewModel and Android's permission ----

  private val location = FakeLocationRepository(Coordinates(46.518, 6.568))

  /** Stands in for Android's permission dialog: every request is answered [granted]. */
  /**
   * Android's dialog for the permissions asked: [results] answers each one, all [granted] by
   * default, like a renter who allows the precise location.
   */
  private fun permissionDialog(
      granted: Boolean,
      onAsk: (List<String>) -> Unit = {},
      results: (List<String>) -> Map<String, Boolean> = { asked ->
        asked.associateWith { granted }
      },
  ) =
      object : ActivityResultRegistryOwner {
        override val activityResultRegistry =
            object : ActivityResultRegistry() {
              override fun <I, O> onLaunch(
                  requestCode: Int,
                  contract: ActivityResultContract<I, O>,
                  input: I,
                  options: ActivityOptionsCompat?,
              ) {
                val asked = (input as Array<*>).map { it as String }
                onAsk(asked)
                dispatchResult(requestCode, results(asked))
              }
            }
      }

  private fun showLayer(
      viewModel: RenterLocationViewModel,
      owner: ActivityResultRegistryOwner? = null,
  ) {
    composeTestRule.setContent {
      if (owner == null) {
        MapLocationLayer(viewModel)
      } else {
        CompositionLocalProvider(LocalActivityResultRegistryOwner provides owner) {
          MapLocationLayer(viewModel)
        }
      }
    }
  }

  @Test
  fun hasLocationPermission_followsThePermission() {
    val app = shadowOf(context as Application)
    app.denyPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
    assertFalse(hasLocationPermission(context))

    app.grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
    assertTrue(hasLocationPermission(context))
  }

  @Test
  fun permissionAlreadyGranted_skipsTheExplanation_andCentresOnTheRenter() {
    shadowOf(context as Application).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
    val viewModel = RenterLocationViewModel(location, SavedStateHandle())

    showLayer(viewModel)
    composeTestRule.waitForIdle()

    node(MapLocationTags.REASON_CARD).assertDoesNotExist()
    assertEquals(MapCentre.Located(Coordinates(46.518, 6.568)), viewModel.centre.value)
  }

  @Test
  fun permissionGrantedInSettingsWhileExplaining_readsTheLocationOnTheNextRedraw() {
    val viewModel = RenterLocationViewModel(location, SavedStateHandle())
    var redraws by mutableIntStateOf(0)
    // A new modifier on each redraw, like a parent recomposing around the layer.
    composeTestRule.setContent { MapLocationLayer(viewModel, Modifier.testTag("layer_$redraws")) }
    node(MapLocationTags.REASON_CARD).assertIsDisplayed()

    // The renter grants the permission in Android's settings and comes back.
    shadowOf(context as Application).grantPermissions(Manifest.permission.ACCESS_COARSE_LOCATION)
    redraws++
    composeTestRule.waitForIdle()

    assertEquals(1, location.calls)
    assertEquals(MapCentre.Located(Coordinates(46.518, 6.568)), viewModel.centre.value)
  }

  @Test
  fun continue_asksForThePreciseLocation_andAGrantCentresOnTheRenter() {
    val asked = mutableListOf<String>()
    val viewModel = RenterLocationViewModel(location, SavedStateHandle())
    showLayer(viewModel, permissionDialog(granted = true, onAsk = { asked += it }))

    node(MapLocationTags.CONTINUE_BUTTON).performClick()
    composeTestRule.waitForIdle()

    // Both in one request, as Android requires for the precise location (#665).
    assertEquals(
        listOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ),
        asked,
    )
    assertEquals(MapCentre.Located(Coordinates(46.518, 6.568)), viewModel.centre.value)
  }

  @Test
  fun approximateOnly_stillCentresOnTheRenter() {
    val viewModel = RenterLocationViewModel(location, SavedStateHandle())
    // The renter picks "Approximate" in Android's dialog.
    val approximateOnly =
        permissionDialog(
            granted = true,
            results = { asked ->
              asked.associateWith { it == Manifest.permission.ACCESS_COARSE_LOCATION }
            },
        )
    showLayer(viewModel, approximateOnly)

    node(MapLocationTags.CONTINUE_BUTTON).performClick()
    composeTestRule.waitForIdle()

    assertEquals(MapCentre.Located(Coordinates(46.518, 6.568)), viewModel.centre.value)
  }

  @Test
  fun aRefusal_showsTheChooser_andPickingACampusCentresOnIt() {
    val viewModel = RenterLocationViewModel(location, SavedStateHandle())
    showLayer(viewModel, permissionDialog(granted = false))

    node(MapLocationTags.CONTINUE_BUTTON).performClick()
    node(MapLocationTags.campusButton(Campus.EPFL)).performClick()

    node(MapLocationTags.CAMPUS_PILL).assertIsDisplayed()
    assertEquals(MapCentre.OnCampus(Campus.EPFL), viewModel.centre.value)
    assertEquals(0, location.calls)
  }

  @Test
  fun notNow_showsTheChooser_withoutAskingAndroid() {
    val asked = mutableListOf<String>()
    val viewModel = RenterLocationViewModel(location, SavedStateHandle())
    showLayer(viewModel, permissionDialog(granted = true, onAsk = { asked += it }))

    node(MapLocationTags.NOT_NOW_BUTTON).performClick()

    node(MapLocationTags.CHOOSER_CARD).assertIsDisplayed()
    assertEquals(emptyList<String>(), asked)
  }

  @Test
  fun changeThenCancel_goesBackToTheCampus() {
    val viewModel = RenterLocationViewModel(location, SavedStateHandle())
    viewModel.chooseCampus(Campus.UNIL)
    showLayer(viewModel)

    node(MapLocationTags.CHANGE_BUTTON).performClick()
    node(MapLocationTags.campusButton(Campus.UNIL)).assertIsSelected()
    node(MapLocationTags.CANCEL_BUTTON).performClick()

    node(MapLocationTags.CAMPUS_PILL).assertIsDisplayed()
    assertEquals(MapCentre.OnCampus(Campus.UNIL), viewModel.centre.value)
  }

  // ---- Why the map didn't centre on the renter (#377) ----

  @Test
  fun chooser_afterTheLocationFailed_saysWhy() {
    setContent(MapCentre.NeedsChoice(locationError = AppError.LOCATION_UNAVAILABLE))

    node(MapLocationTags.LOCATION_ERROR)
        .assertTextEquals(context.getString(R.string.error_location_unavailable))
  }

  @Test
  fun chooser_whenTheRenterRefused_showsNoError() {
    setContent(MapCentre.NeedsChoice())

    node(MapLocationTags.CHOOSER_CARD).assertIsDisplayed()
    node(MapLocationTags.LOCATION_ERROR).assertDoesNotExist()
  }

  // ---- A card taller than the space it has scrolls (#716) ----

  /** [centre]'s card in a space shorter than it, like the one above the bottom bar in landscape. */
  private fun showInAShortSpace(
      centre: MapCentre,
      actions: MapLocationActions = MapLocationActions(),
      onDismiss: (() -> Unit)? = null,
  ) {
    composeTestRule.setContent {
      Box(Modifier.fillMaxWidth().height(SHORT_SPACE)) {
        ScreenBehind()
        LocationCards(centre, actions, onDismiss)
      }
    }
  }

  @Test
  fun chooser_inAShortSpace_cancelCanBeScrolledTo_andCallsBack() {
    var cancels = 0
    showInAShortSpace(
        MapCentre.NeedsChoice(current = Campus.EPFL),
        MapLocationActions(onCancelChoice = { cancels++ }),
    )
    // Below the space at first, as it was out of reach before #716.
    node(MapLocationTags.CANCEL_BUTTON).assertIsNotDisplayed()

    node(MapLocationTags.CANCEL_BUTTON).performScrollTo().assertIsDisplayed().performClick()

    assertEquals(1, cancels)
  }

  @Test
  fun reasonCard_inAShortSpace_notNowCanBeScrolledTo_andCallsBack() {
    var notNows = 0
    showInAShortSpace(MapCentre.Undecided, MapLocationActions(onNotNow = { notNows++ }))
    node(MapLocationTags.NOT_NOW_BUTTON).assertIsNotDisplayed()

    node(MapLocationTags.NOT_NOW_BUTTON).performScrollTo().assertIsDisplayed().performClick()

    assertEquals(1, notNows)
  }

  @Test
  fun onBrowse_inAShortSpace_aSwipeOnTheCard_scrollsItAlone_withoutDismissing() {
    var dismissals = 0
    showInAShortSpace(MapCentre.NeedsChoice(current = Campus.EPFL), onDismiss = { dismissals++ })

    node(MapLocationTags.CHOOSER_CARD).performTouchInput { swipeUp() }

    node(MapLocationTags.CANCEL_BUTTON).assertIsDisplayed()
    assertEquals(0, scrollBehind.value)
    assertEquals(0, tapsBehind)
    assertEquals(0, dismissals)
  }

  @Test
  fun onBrowse_inAShortSpace_aStripOfDimStaysAboveTheCard_andATapOnItDismisses() {
    var dismissals = 0
    showInAShortSpace(MapCentre.NeedsChoice(current = Campus.EPFL), onDismiss = { dismissals++ })

    // The card takes at most 85% of the height: 27dp of the 180dp stay dimmed above it.
    val strip = with(composeTestRule.density) { cardTop(MapLocationTags.CHOOSER_CARD).toDp() }
    assertTrue("No dim left above the card: $strip", strip >= SHORT_SPACE * 0.15f - 1.dp)
    composeTestRule.onRoot().performTouchInput { click(Offset(centerX, 4f)) }

    assertEquals(1, dismissals)
    assertEquals(0, tapsBehind)
  }

  @Test
  fun onTheMap_inAShortSpace_aTapOnTheStripOfDim_keepsTheCardUp() {
    showInAShortSpace(MapCentre.NeedsChoice(current = Campus.EPFL))

    composeTestRule.onRoot().performTouchInput { click(Offset(centerX, 4f)) }

    node(MapLocationTags.CHOOSER_CARD).assertExists()
    assertEquals(0, tapsBehind)
  }

  private companion object {
    /**
     * Shorter than either card, like the space above the bottom bar on a small phone in landscape.
     */
    val SHORT_SPACE = 180.dp
  }
}
