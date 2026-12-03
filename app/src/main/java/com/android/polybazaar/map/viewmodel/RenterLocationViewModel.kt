// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.map.viewmodel

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.model.toAppError
import com.android.polybazaar.map.model.Campus
import com.android.polybazaar.map.model.Coordinates
import com.android.polybazaar.map.model.LocationRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Where the renter is, for the map to centre on (#340) and Browse to measure distances from (#467).
 * Also tells the screens what to show while it isn't known.
 */
sealed interface MapCentre {
  /** The screen hasn't reported the location permission yet: nothing to centre on. */
  data object Undecided : MapCentre

  /** The permission is granted and the approximate location is being read. */
  data object Locating : MapCentre

  /** The renter's approximate location. */
  data class Located(val coordinates: Coordinates) : MapCentre

  /** The campus the renter picked. */
  data class OnCampus(val campus: Campus) : MapCentre

  /**
   * The renter has to pick a campus: they refused the permission, their location couldn't be read
   * (turned off, no fix offline), or they asked to change campus.
   *
   * @property current the campus picked earlier this session, which the chooser shows as selected
   *   and goes back to on Cancel, or null when there is none.
   * @property locationError why the location couldn't be read, for the chooser to say (#377), or
   *   null when the renter refused it or asked to change campus.
   */
  data class NeedsChoice(val current: Campus? = null, val locationError: AppError? = null) :
      MapCentre
}

/**
 * The point distances are measured from: the renter's location or their campus, else null. While
 * the renter picks another campus it stays the current one, so Browse keeps its distances and order
 * behind the chooser.
 */
val MapCentre.origin: Coordinates?
  get() =
      when (this) {
        is MapCentre.Located -> coordinates
        is MapCentre.OnCampus -> campus.centre
        is MapCentre.NeedsChoice -> current?.centre
        else -> null
      }

/**
 * Where the renter is: their approximate location, or a campus they pick when they don't share it
 * (#340). One for the whole app, so the Map and Browse tabs ask once and agree (#467). The screens
 * ask Android for the permission and report the answer with [onPermissionResult]; this ViewModel
 * never sees the permission itself.
 *
 * @param savedStateHandle remembers the campus picked for the session: across tab switches, and
 *   when Android kills the app in the background. Pass `createSavedStateHandle()` from the factory;
 *   it has no default, since a handle made by hand is not restored by Android (and its constructor
 *   is meant for tests).
 */
class RenterLocationViewModel(
    private val locationRepository: LocationRepository,
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {

  private val _centre = MutableStateFlow<MapCentre>(MapCentre.Undecided)
  val centre: StateFlow<MapCentre> = _centre.asStateFlow()

  /** The campus picked earlier this session, or null. An unknown saved name reads as none. */
  private val chosenCampus: Campus?
    get() =
        savedStateHandle.get<String>(CHOSEN_CAMPUS)?.let { name ->
          Campus.entries.firstOrNull { it.name == name }
        }

  /** Where the renter is without their location: their campus if picked, else ask for one. */
  private fun campusOrChoice(locationError: AppError? = null): MapCentre =
      chosenCampus?.let { MapCentre.OnCampus(it) }
          ?: MapCentre.NeedsChoice(locationError = locationError)

  /**
   * Called by a screen with the location permission's answer, also when it was already granted.
   * Granted, the approximate location is read; refused, the campus picked earlier this session is
   * used, or the renter has to pick one.
   */
  fun onPermissionResult(granted: Boolean) {
    // A second answer while the location is read (a recomposition, a quick resume, the other tab)
    // would start a second read whose late answer could overwrite the first.
    if (_centre.value == MapCentre.Locating) return
    if (!granted) {
      _centre.value = campusOrChoice()
      return
    }
    _centre.value = MapCentre.Locating
    viewModelScope.launch {
      locationRepository
          .currentLocation()
          .onSuccess { coordinates -> showIfStillLocating(MapCentre.Located(coordinates)) }
          // A location that can't be read is expected (turned off, offline): the renter gets their
          // campus, or picks one and is told why (#377). The repository wraps every failure, so
          // nothing reaches the UNKNOWN log here.
          .onFailure { showIfStillLocating(campusOrChoice(it.toAppError())) }
    }
  }

  /** Uses [campus] and remembers it for the session. */
  fun chooseCampus(campus: Campus) {
    savedStateHandle[CHOSEN_CAMPUS] = campus.name
    _centre.value = MapCentre.OnCampus(campus)
  }

  /**
   * Opens the campus chooser again ("Change"), with the current campus selected. Only from a
   * campus, where the screens show "Change" (Figma "Map — Centred on campus"): anywhere else,
   * Cancel would have no campus to go back to and the renter would be stuck in the chooser.
   */
  fun changeCampus() {
    _centre.update { centre ->
      if (centre is MapCentre.OnCampus) MapCentre.NeedsChoice(current = centre.campus) else centre
    }
  }

  /**
   * Closes the chooser opened with [changeCampus] without changing campus. Ignored when there is no
   * campus to go back to: the renter has to pick one.
   */
  fun cancelCampusChoice() {
    val campus = chosenCampus ?: return
    _centre.update { if (it is MapCentre.NeedsChoice) MapCentre.OnCampus(campus) else it }
  }

  /** Shows [centre] unless the renter picked a campus while the location was read. */
  private fun showIfStillLocating(centre: MapCentre) {
    _centre.update { if (it == MapCentre.Locating) centre else it }
  }

  private companion object {
    /** SavedStateHandle key of the campus picked this session, stored by its enum name. */
    const val CHOSEN_CAMPUS = "chosen_campus"
  }
}
