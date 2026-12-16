// Co-authored-by: Claude Code (Claude Fable 5.2)
// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.booking.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.android.polybazaar.auth.model.AuthRepository
import com.android.polybazaar.auth.model.ViewerCache
import com.android.polybazaar.booking.model.Booking
import com.android.polybazaar.booking.model.BookingRepository
import com.android.polybazaar.booking.model.BookingStatus
import com.android.polybazaar.booking.model.EscrowConfig
import com.android.polybazaar.booking.model.MAX_HOURS_PER_DAY
import com.android.polybazaar.booking.model.PaymentMethod
import com.android.polybazaar.booking.model.stillGoing
import com.android.polybazaar.booking.model.upcomingDays
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.model.toAppError
import com.android.polybazaar.listing.model.ItemListing
import com.android.polybazaar.listing.model.Listing
import com.android.polybazaar.listing.model.ListingRepository
import com.android.polybazaar.listing.model.ListingRules
import com.android.polybazaar.listing.model.ServiceListing
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * State of the screen where a renter requests a listing for some days (#26).
 *
 * @property listing the listing to request, or null until it is loaded.
 * @property renterUid uid of the signed-in user when they may request [listing]
 *   ([ListingRules.canContactLender]): null for the owner, an unverified or unknown user, and a
 *   paused listing.
 * @property isViewerUnknown true when [listing] is loaded but the signed-in user could not be read,
 *   for example without a connection. The request is then disabled without the user being refused:
 *   loading again reads them again.
 * @property selectableDays the days the lender offers that are not in the past, less those the
 *   renter already requested: a second request for them would only show twice to the lender.
 * @property selection the days the renter chose, all among [selectableDays]. They need not follow
 *   each other.
 * @property requestedDays the days to come of the renter's own waiting requests on this listing
 *   (#401), marked in the calendar.
 * @property bookedDays the days to come of the renter's own confirmed bookings on this listing
 *   (#401), marked in the calendar. They are no longer offered, so not selectable either.
 * @property today the day earlier days cannot be requested from, for the calendar to use as well.
 * @property isUsdcOffered whether the renter may pay in USDC through the escrow (#557): only once
 *   renters can pay into the escrow from the app ([EscrowConfig.IS_USDC_OFFERED]).
 * @property paymentMethod how the renter chose to pay; cash unless they pick USDC.
 * @property hoursPerDay for a service, the hours the renter books on each chosen day (#692), from 1
 *   to [MAX_HOURS_PER_DAY]. Ignored for an item, which is booked by the day.
 * @property isLoading true while the listing is being loaded.
 * @property error why the listing could not be loaded, or null.
 */
data class BookingRequestUiState(
    val listing: Listing? = null,
    val renterUid: String? = null,
    val isViewerUnknown: Boolean = false,
    val selectableDays: Set<LocalDate> = emptySet(),
    val selection: Set<LocalDate> = emptySet(),
    val requestedDays: Set<LocalDate> = emptySet(),
    val bookedDays: Set<LocalDate> = emptySet(),
    val today: LocalDate = LocalDate.now(),
    val isUsdcOffered: Boolean = false,
    val paymentMethod: PaymentMethod = PaymentMethod.CASH,
    val hoursPerDay: Int = 1,
    val isLoading: Boolean = false,
    val error: AppError? = null,
) {
  /** Whether the signed-in user may request [listing]. */
  val canRequest: Boolean
    get() = renterUid != null

  /** How many days are chosen, counted one by one, whether they follow each other or not. */
  val dayCount: Int
    get() = selection.size

  /** Whether [listing] is a service, priced and booked by the hour (#692). */
  val isService: Boolean
    get() = listing is ServiceListing

  /**
   * How many times the price is paid for [selection]: once per day for an item, once per hour for a
   * service ([hoursPerDay] on each day). The same count as [Booking.billedUnits].
   */
  val billedUnits: Int
    get() = dayCount * (if (isService) hoursPerDay else 1)

  /** The longest the item can be kept, in days, or null for a service or an item without limit. */
  val maxRentalDays: Int?
    get() = (listing as? ItemListing)?.maxRentalDays

  /**
   * Whether more days are chosen than [maxRentalDays], so that they cannot be requested. Every day
   * counts: 1, 4 and 8–10 Nov make 5 days.
   */
  val isTooLong: Boolean
    get() = maxRentalDays?.let { dayCount > it } ?: false

  /**
   * The price of [selection]: the listing's price for each of the [billedUnits]. Null without days
   * that can be requested, so that no total is shown for days that [isTooLong]. It does not depend
   * on [canRequest]: a user who may not request the listing still sees what the days would cost.
   */
  val total: Double?
    get() = listing?.takeIf { selection.isNotEmpty() && !isTooLong }?.let { it.price * billedUnits }

  /**
   * The request to send, or null while it cannot be sent: no listing, a user who may not request
   * it, no day chosen or days that [isTooLong].
   */
  val booking: Booking?
    get() {
      val listingId = listing?.listingId
      val lenderUid = listing?.ownerUid
      if (listingId == null || lenderUid == null || renterUid == null) return null
      if (selection.isEmpty() || isTooLong) return null
      return Booking(
          listingId = listingId,
          renterUid = renterUid,
          lenderUid = lenderUid,
          days = selection,
          // What the request screen shows the renter they agree to; services have none (#32).
          agreedCompensation = (listing as? ItemListing)?.refundValue,
          paymentMethod = paymentMethod,
          // The price the renter sees, kept for the escrow's amount (Booking.escrowTotal). The
          // rules check it is the listing's price.
          agreedPrice = listing.price.takeIf { paymentMethod == PaymentMethod.USDC },
          // Services only: an item is booked by the day, and the rules refuse hours on it (#692).
          hoursPerDay = hoursPerDay.takeIf { isService },
      )
    }
}

/**
 * Loads one listing and holds the days the renter chooses on it. Sending the request is left to
 * [BookingViewModel], which takes [BookingRequestUiState.booking].
 *
 * @param today the day the screen is opened on: earlier days cannot be requested.
 * @param isUsdcOffered whether USDC can be chosen; the escrow's configuration by default.
 * @param bookingRepository reads the renter's own requests and bookings on the listing, to mark
 *   their days (#401), when the signed-in user may request it. Without it, no day is marked; when
 *   they cannot be read, the load fails, so no day can be requested twice.
 */
class BookingRequestViewModel(
    private val listingId: String,
    private val listingRepository: ListingRepository,
    authRepository: AuthRepository,
    private val today: LocalDate = LocalDate.now(),
    isUsdcOffered: Boolean = EscrowConfig.IS_USDC_OFFERED,
    private val bookingRepository: BookingRepository? = null,
) : ViewModel() {

  private val _uiState =
      MutableStateFlow(BookingRequestUiState(today = today, isUsdcOffered = isUsdcOffered))
  val uiState: StateFlow<BookingRequestUiState> = _uiState.asStateFlow()

  /** The signed-in user once read, kept for the rest of the screen's life (see [showListing]). */
  private val viewerCache = ViewerCache(authRepository)

  init {
    loadListing()
  }

  /**
   * Loads the listing and the signed-in user, for example again after a failure (Retry). Ignored
   * while a load is already running. On failure the listing already shown is kept.
   */
  fun loadListing() {
    if (_uiState.value.isLoading) return
    _uiState.update { it.copy(isLoading = true, error = null) }
    viewModelScope.launch {
      try {
        showListing(listingRepository.getListing(listingId).getOrThrow())
      } catch (exception: Exception) {
        // Cancellation means the screen was closed: it is not an error to show.
        if (exception is CancellationException) throw exception
        _uiState.update { it.copy(error = exception.toAppError()) }
      } finally {
        // Also on cancellation, otherwise the guard above would block every later load.
        _uiState.update { it.copy(isLoading = false) }
      }
    }
  }

  /** Replaces the days chosen by [selection], leaving out any day the lender does not offer. */
  fun updateSelection(selection: Set<LocalDate>) {
    _uiState.update { it.copy(selection = selection intersect it.selectableDays) }
  }

  /**
   * Sets the hours booked on each day of a service (#692), kept from 1 to [MAX_HOURS_PER_DAY], the
   * range the rules accept, so the request can always be sent.
   */
  fun updateHoursPerDay(hours: Int) {
    _uiState.update { it.copy(hoursPerDay = hours.coerceIn(1, MAX_HOURS_PER_DAY)) }
  }

  /** Chooses how to pay. USDC is ignored while it isn't offered, so a request stays payable. */
  fun selectPaymentMethod(method: PaymentMethod) {
    _uiState.update {
      if (method == PaymentMethod.USDC && !it.isUsdcOffered) it else it.copy(paymentMethod = method)
    }
  }

  private suspend fun showListing(listing: Listing) {
    // Read again only while unknown, so a reload after a failed read can still allow the request.
    val viewer = viewerCache.viewer()
    val renterUid = viewer?.takeIf { user -> ListingRules.canContactLender(user, listing) }?.uid
    // Only someone who may request needs their own bookings, and only they may read them.
    val own = if (renterUid != null) ownBookings() else emptyList()
    val requested = upcomingDays(own.filter { it.status == BookingStatus.REQUESTED }.days(), today)
    val booked = upcomingDays(own.filter { it.status == BookingStatus.CONFIRMED }.days(), today)
    val selectableDays = upcomingDays(listing.availableDates, today) - requested
    _uiState.update {
      it.copy(
          listing = listing,
          renterUid = renterUid,
          isViewerUnknown = viewer == null,
          selectableDays = selectableDays,
          requestedDays = requested,
          bookedDays = booked,
          // A reload may find days the lender has taken back since.
          selection = it.selection intersect selectableDays,
      )
    }
  }

  /**
   * The renter's own waiting and confirmed bookings on this listing. A failed read fails the load,
   * which shows its error and Retry: taken as "none", it would leave the days they already
   * requested selectable, and the rules can't refuse a second request for them, since they can't
   * look at the renter's other bookings.
   */
  private suspend fun ownBookings(): List<Booking> =
      bookingRepository?.getRenterBookingsForListing(listingId)?.stillGoing(today) ?: emptyList()
}

/** Every day of these bookings. */
private fun List<Booking>.days(): Set<LocalDate> = flatMapTo(mutableSetOf()) { it.days }
