// Co-authored-by: Copilot (Auto)
// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.booking.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.android.polybazaar.booking.model.Booking
import com.android.polybazaar.booking.model.BookingRepository
import com.android.polybazaar.booking.model.BookingStatus
import com.android.polybazaar.booking.model.ConfirmationAction
import com.android.polybazaar.booking.model.DamageClaimRules
import com.android.polybazaar.booking.model.ObservedBookings
import com.android.polybazaar.booking.model.awaitsPayment
import com.android.polybazaar.booking.model.canReportDamage
import com.android.polybazaar.booking.model.isEnded
import com.android.polybazaar.booking.model.isRecorded
import com.android.polybazaar.booking.model.isStillGoing
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.model.attempt
import com.android.polybazaar.error.model.toAppError
import com.android.polybazaar.listing.model.ItemListing
import com.android.polybazaar.listing.model.Listing
import com.android.polybazaar.listing.model.ListingRepository
import com.android.polybazaar.profile.model.ProfileRepository
import com.android.polybazaar.review.model.ReviewRepository
import java.time.LocalDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class BookingParty {
  LENDER,
  RENTER,
}

enum class ConfirmationStage(
    val step: Int,
    val party: BookingParty?,
    val action: ConfirmationAction?,
) {
  HANDOVER(1, BookingParty.LENDER, ConfirmationAction.NOTIFY_HANDOVER),
  HANDOVER_CONFIRMATION(2, BookingParty.RENTER, ConfirmationAction.CONFIRM_HANDOVER),
  RETURN(3, BookingParty.RENTER, ConfirmationAction.NOTIFY_RETURN),
  RETURN_CONFIRMATION(4, BookingParty.LENDER, ConfirmationAction.CONFIRM_RETURN),
  COMPLETED(5, null, null),
}

data class ConfirmationFailure(val action: ConfirmationAction, val error: AppError)

val Booking.confirmationStage: ConfirmationStage
  get() =
      when {
        !handoverNotified -> ConfirmationStage.HANDOVER
        !renterHandoverConfirmed -> ConfirmationStage.HANDOVER_CONFIRMATION
        !returnNotified -> ConfirmationStage.RETURN
        !lenderReturnConfirmed -> ConfirmationStage.RETURN_CONFIRMATION
        else -> ConfirmationStage.COMPLETED
      }

/**
 * The action available to this party at the current stage, if any. None at the handover while a
 * USDC booking waits for the renter's payment: the rules refuse it until the money is paid (#557).
 * Only the handover waits for it: once the item has left, a later refund must not hide the return.
 */
fun Booking.confirmationAction(party: BookingParty): ConfirmationAction? {
  if (status != BookingStatus.CONFIRMED) return null
  val stage = confirmationStage
  if (stage == ConfirmationStage.HANDOVER && awaitsPayment) return null
  return stage.action.takeIf { stage.party == party }
}

data class BookingUiState(
    val isSubmitting: Boolean = false,
    /** True after local queuing; it does not mean the server confirmed or lender accepted it. */
    val isQueued: Boolean = false,
    val bookings: List<Booking> = emptyList(),
    val isLoadingBookings: Boolean = false,
    val observationError: AppError? = null,
    val cancellingBookingIds: Set<String> = emptySet(),
    val pendingBookingIds: Set<String> = emptySet(),
    val checkingConfirmationIds: Set<String> = emptySet(),
    val submittingConfirmations: Map<String, ConfirmationAction> = emptyMap(),
    val confirmationFailures: Map<String, ConfirmationFailure> = emptyMap(),
    /** The booking whose cancellation the server refused or that failed, so Retry can redo it. */
    val failedCancelId: String? = null,
    /**
     * Titles of the booked listings by listing id, filled in once read; a missing one is unknown.
     */
    val listingTitles: Map<String, String> = emptyMap(),
    /** Usernames of the renters by uid, filled in once read; a missing one is unknown. */
    val renterNames: Map<String, String> = emptyMap(),
    /**
     * The note last sent with a damage report, by booking id, to refill the form on retry (#32).
     */
    val damageNotes: Map<String, String> = emptyMap(),
    /**
     * The bookings the signed-in user has reviewed, a review queued offline included, or null while
     * not known: not read yet, or never read because it failed.
     */
    val reviewedBookingIds: Set<String>? = null,
    val error: AppError? = null,
)

/**
 * Submits a booking request through [bookingRepository] and lists bookings. [listingRepository] and
 * [profileRepository] only name the bookings (listing titles for a renter, renter usernames for a
 * lender); when a name cannot be read, the booking is listed without it. [reviewRepository] tells
 * which of the listed bookings the signed-in user, renter or lender, has reviewed; without it, that
 * is never known.
 *
 * @param today the device's day, read at each update of the list: on the renter's "My bookings",
 *   the bookings still going on it come first (#674).
 */
class BookingViewModel(
    private val bookingRepository: BookingRepository,
    private val listingRepository: ListingRepository? = null,
    private val profileRepository: ProfileRepository? = null,
    private val reviewRepository: ReviewRepository? = null,
    private val today: () -> LocalDate = LocalDate::now,
) : ViewModel() {

  private val _uiState = MutableStateFlow(BookingUiState())
  val uiState: StateFlow<BookingUiState> = _uiState.asStateFlow()
  private var bookingObservation: Job? = null
  private var party: BookingParty? = null
  private val namingMutex = Mutex()

  /**
   * Queues [booking] once. A queued request is not yet confirmed by the server or accepted by the
   * lender. A later Firestore write failure moves the state to an error and allows retry.
   *
   * A refusal is [AppError.BLOCKED] when the listing still allows [booking] as it was sent: the
   * renter's app can't read a block the lender made, so a block is all that is left to refuse it
   * (see [showFailure]).
   */
  fun requestBooking(booking: Booking) {
    if (_uiState.value.isSubmitting || _uiState.value.isQueued) return
    _uiState.update { it.copy(isSubmitting = true, error = null) }
    viewModelScope.launch {
      try {
        bookingRepository.requestBooking(booking) { exception -> showFailure(booking, exception) }
        _uiState.update {
          if (it.isSubmitting) it.copy(isSubmitting = false, isQueued = true) else it
        }
      } catch (exception: Exception) {
        if (exception is CancellationException) {
          _uiState.update { it.copy(isSubmitting = false) }
          throw exception
        }
        showFailure(booking, exception)
      }
    }
  }

  /**
   * Shows why [booking] failed, on any thread: a queued write the server refuses later may be
   * reported from a background thread.
   *
   * Every rule on a request but the block is about the listing (paused, days no longer offered, a
   * new refund value or price). So a refusal turns into [AppError.BLOCKED] once the listing, read
   * again, still allows the request. When it changed or can't be read, it stays
   * [AppError.PERMISSION_DENIED], and the screen reloads the listing to show what changed.
   */
  private fun showFailure(booking: Booking, exception: Exception) {
    val error = exception.toAppError()
    _uiState.update { it.copy(isSubmitting = false, isQueued = false, error = error) }
    val listings = listingRepository ?: return
    if (error != AppError.PERMISSION_DENIED) return
    viewModelScope.launch {
      val listing = attempt { listings.getListing(booking.listingId).getOrThrow() }.getOrNull()
      if (listing?.stillAllows(booking) != true) return@launch
      // Unless a new request was sent meanwhile.
      _uiState.update { if (it.error == error) it.copy(error = AppError.BLOCKED) else it }
    }
  }

  /**
   * Loads bookings made by the signed-in renter, with the titles of their listings and the ids of
   * the bookings they reviewed.
   */
  fun observeRenterBookings() {
    party = BookingParty.RENTER
    observeBookings(
        observe = bookingRepository::observeBookingsForRenter,
        nameId = { it.listingId },
        name = { nameListings(it) },
        observeReviewedIds = reviewRepository?.let { it::observeReviewedBookingIds },
    )
  }

  /**
   * Loads the bookings of the lender's listing [listingId], with the usernames of their renters and
   * the ids of the bookings the lender reviewed.
   */
  fun observeListingBookings(listingId: String) {
    party = BookingParty.LENDER
    observeBookings(
        observe = { bookingRepository.observeBookingsForListing(listingId) },
        nameId = { it.renterUid },
        name = { nameRenters(it) },
        observeReviewedIds = reviewRepository?.let { it::observeReviewedBookingIds },
    )
  }

  fun stopObservingBookings() {
    bookingObservation?.cancel()
    bookingObservation = null
  }

  private fun observeBookings(
      observe: () -> Flow<ObservedBookings>,
      nameId: (Booking) -> String,
      name: suspend (Set<String>) -> Unit,
      observeReviewedIds: (() -> Flow<Set<String>>)? = null,
  ) {
    stopObservingBookings()
    _uiState.update { it.copy(isLoadingBookings = true) }
    bookingObservation = viewModelScope.launch {
      try {
        coroutineScope {
          val ids = MutableStateFlow<Set<String>>(emptySet())
          val nameJob = launch { ids.collect { name(it) } }
          val reviewedJob = observeReviewedIds?.let { launch { collectReviewedIds(it) } }
          try {
            observe().collect { observed ->
              val bookings = observed.bookings.sortedWith(bookingOrder())
              _uiState.update { it.withObservedBookings(observed, bookings) }
              ids.value = bookings.mapTo(mutableSetOf(), nameId)
            }
          } finally {
            nameJob.cancel()
            reviewedJob?.cancel()
          }
        }
      } catch (exception: Exception) {
        if (exception is CancellationException) throw exception
        _uiState.update {
          it.copy(
              isLoadingBookings = false,
              observationError = exception.toAppError(),
              pendingBookingIds = emptySet(),
              submittingConfirmations = emptyMap(),
          )
        }
      }
    }
  }

  /**
   * Keeps [BookingUiState.reviewedBookingIds] up to date. A failure, signed out for one, is no
   * error to show and must not stop the bookings: the last known set stays, or null when none was
   * ever read, so the list offers no "Rate lender" or "Rate renter" it cannot check. A set out of
   * date can at worst offer it for a booking already reviewed, and the review's fixed id and the
   * rules refuse a second review.
   */
  private suspend fun collectReviewedIds(observe: () -> Flow<Set<String>>) {
    try {
      observe().collect { ids -> _uiState.update { it.copy(reviewedBookingIds = ids) } }
    } catch (exception: Exception) {
      if (exception is CancellationException) throw exception
    }
  }

  private fun BookingUiState.withObservedBookings(
      observed: ObservedBookings,
      bookings: List<Booking>,
  ): BookingUiState {
    // Cancelled by the other party, declined by the lender or handed over meanwhile: there is
    // nothing left to retry.
    val cancellationObsolete =
        failedCancelId != null &&
            bookings.any { it.id == failedCancelId && (it.status.isEnded || it.handoverNotified) }
    return copy(
        bookings = bookings,
        pendingBookingIds = observed.pendingIds,
        checkingConfirmationIds = observed.checkingConfirmationIds,
        isLoadingBookings = false,
        observationError = null,
        failedCancelId = if (cancellationObsolete) null else failedCancelId,
        error = if (cancellationObsolete) null else error,
        submittingConfirmations =
            submittingConfirmations.filter { (id, action) ->
              bookings.any { it.id == id && !action.isRecorded(it) }
            },
        confirmationFailures =
            confirmationFailures.filter { (id, failure) ->
              bookings.any {
                it.id == id && (id in observed.pendingIds || !failure.action.isRecorded(it))
              }
            } +
                observed.confirmationFailures.mapValues { (_, failure) ->
                  ConfirmationFailure(failure.action, failure.error)
                },
        // A refused damage report found again in the journal, for example after a restart, brings
        // its note back, so "Report damage again" opens with it instead of an empty form (#32).
        damageNotes =
            damageNotes +
                observed.confirmationFailures.mapNotNull { (id, failure) ->
                  failure.note?.let { id to it }
                },
    )
  }

  /**
   * Whether booking [id] can take a confirmation or a damage report now: the bookings are up to
   * date, and nothing is in flight or being checked for it.
   */
  private fun BookingUiState.isFreeToConfirm(id: String): Boolean =
      observationError == null &&
          !isLoadingBookings &&
          id !in checkingConfirmationIds &&
          id !in pendingBookingIds &&
          id !in submittingConfirmations

  fun confirmBooking(id: String, action: ConfirmationAction) {
    val state = _uiState.value
    val booking = state.bookings.firstOrNull { it.id == id } ?: return
    val currentParty = party ?: return
    if (booking.confirmationAction(currentParty) != action || !state.isFreeToConfirm(id)) return

    _uiState.update {
      it.copy(
          submittingConfirmations = it.submittingConfirmations + (id to action),
          confirmationFailures = it.confirmationFailures - id,
      )
    }
    fun failed(exception: Exception) {
      _uiState.update {
        it.copy(
            submittingConfirmations = it.submittingConfirmations - id,
            confirmationFailures =
                it.confirmationFailures +
                    (id to ConfirmationFailure(action, exception.toAppError())),
        )
      }
    }
    viewModelScope.launch {
      try {
        when (action) {
          ConfirmationAction.NOTIFY_HANDOVER -> bookingRepository.notifyHandover(id, ::failed)
          ConfirmationAction.CONFIRM_HANDOVER -> bookingRepository.confirmHandover(id, ::failed)
          ConfirmationAction.NOTIFY_RETURN -> bookingRepository.notifyReturn(id, ::failed)
          ConfirmationAction.CONFIRM_RETURN -> bookingRepository.confirmReturn(id, ::failed)
          // Needs the lender's note, so the damage report has its own entry point (#542).
          ConfirmationAction.REPORT_DAMAGE ->
              throw IllegalArgumentException("A damage report is sent with its note")
        }
      } catch (exception: Exception) {
        if (exception is CancellationException) throw exception
        failed(exception)
      }
    }
  }

  /**
   * Sends the lender's damage report on booking [id] with [note] (#32), which also closes the
   * return. Ignored unless the lender can report damage on it now, with a valid note, and nothing
   * is in flight for it. Queued offline like a confirmation; a failure keeps the note for a retry.
   */
  fun reportDamage(id: String, note: String) {
    val state = _uiState.value
    val booking = state.bookings.firstOrNull { it.id == id } ?: return
    if (
        party != BookingParty.LENDER ||
            !booking.canReportDamage() ||
            !DamageClaimRules.isValidNote(note) ||
            !state.isFreeToConfirm(id)
    )
        return
    _uiState.update {
      it.copy(
          submittingConfirmations =
              it.submittingConfirmations + (id to ConfirmationAction.REPORT_DAMAGE),
          confirmationFailures = it.confirmationFailures - id,
          damageNotes = it.damageNotes + (id to note),
      )
    }
    fun failed(exception: Exception) {
      _uiState.update {
        it.copy(
            submittingConfirmations = it.submittingConfirmations - id,
            confirmationFailures =
                it.confirmationFailures +
                    (id to
                        ConfirmationFailure(
                            ConfirmationAction.REPORT_DAMAGE,
                            exception.toAppError(),
                        )),
        )
      }
    }
    viewModelScope.launch {
      try {
        bookingRepository.reportDamage(booking, note, ::failed)
      } catch (exception: Exception) {
        if (exception is CancellationException) throw exception
        failed(exception)
      }
    }
  }

  fun dismissConfirmationFailure(id: String) {
    viewModelScope.launch {
      try {
        bookingRepository.dismissConfirmationFailure(id)
        _uiState.update { it.copy(confirmationFailures = it.confirmationFailures - id) }
      } catch (exception: Exception) {
        if (exception is CancellationException) throw exception
        _uiState.update { it.copy(error = exception.toAppError()) }
      }
    }
  }

  private suspend fun nameListings(ids: Set<String>): Unit = namingMutex.withLock {
    val repository = listingRepository ?: return
    for (listingId in ids) {
      if (listingId in _uiState.value.listingTitles) continue
      readOrNull { repository.getListing(listingId).getOrNull() }
          ?.let { listing ->
            _uiState.update {
              it.copy(listingTitles = it.listingTitles + (listingId to listing.title))
            }
          }
    }
  }

  private suspend fun nameRenters(ids: Set<String>): Unit = namingMutex.withLock {
    val repository = profileRepository ?: return
    for (uid in ids) {
      if (uid in _uiState.value.renterNames) continue
      readOrNull { repository.observeProfile(uid).first() }
          ?.let { user ->
            _uiState.update { it.copy(renterNames = it.renterNames + (uid to user.username)) }
          }
    }
  }

  /** A failed read is no error to show: the booking is simply listed without the name. */
  private suspend fun <T> readOrNull(read: suspend () -> T?): T? =
      try {
        read()
      } catch (exception: Exception) {
        if (exception is CancellationException) throw exception
        null
      }

  /**
   * Queues a cancellation and shows the booking as cancelled at once, also offline. If the server
   * later rejects the write, the booking returns to its previous status and the error is exposed,
   * with the booking in [BookingUiState.failedCancelId] so that the cancellation can be retried.
   * [BookingUiState.cancellingBookingIds] holds the booking only until the write is queued.
   * Cancelling a confirmed booking gives its days back to its listing in the same write (#399), so
   * only a listed booking, whose status is known, can be cancelled.
   */
  fun cancelBooking(id: String) {
    val booking = _uiState.value.bookings.firstOrNull { it.id == id } ?: return
    val previousStatus = booking.status
    // Only a confirmed booking is cancelled: a request is withdrawn instead (#400), and a cancelled
    // or declined booking is over.
    if (id in _uiState.value.cancellingBookingIds || previousStatus != BookingStatus.CONFIRMED) {
      return
    }
    _uiState.update {
      it.copy(
          cancellingBookingIds = it.cancellingBookingIds + id,
          failedCancelId = null,
          error = null,
      )
    }
    viewModelScope.launch {
      var rejected = false
      try {
        bookingRepository.cancelBooking(booking) { exception ->
          rejected = true
          _uiState.update {
            it.copy(
                bookings = it.bookings.withStatus(id, previousStatus),
                cancellingBookingIds = it.cancellingBookingIds - id,
                failedCancelId = id,
                error = exception.toAppError(),
            )
          }
        }
        if (!rejected) {
          _uiState.update {
            it.copy(
                bookings = it.bookings.withStatus(id, BookingStatus.CANCELLED),
                cancellingBookingIds = it.cancellingBookingIds - id,
            )
          }
        }
      } catch (exception: Exception) {
        _uiState.update { it.copy(cancellingBookingIds = it.cancellingBookingIds - id) }
        if (exception is CancellationException) throw exception
        _uiState.update { it.copy(failedCancelId = id, error = exception.toAppError()) }
      }
    }
  }

  /**
   * Withdraws the renter's request [id], which deletes it (#400). Its row disappears at once, also
   * offline. If the server later refuses the delete, the row comes back with the error, unless the
   * lender answered the request meanwhile: the live list then shows their answer, with no error to
   * retry. Ignored for a booking not listed or no longer waiting: a confirmed booking is cancelled
   * instead.
   */
  fun withdrawBooking(id: String) {
    val request = _uiState.value.bookings.firstOrNull { it.id == id } ?: return
    if (request.status != BookingStatus.REQUESTED || id in _uiState.value.cancellingBookingIds) {
      return
    }
    _uiState.update {
      it.copy(bookings = it.bookings - request, failedCancelId = null, error = null)
    }
    viewModelScope.launch {
      try {
        bookingRepository.withdrawBooking(id) { exception -> putBack(request, exception) }
      } catch (exception: Exception) {
        if (exception is CancellationException) throw exception
        putBack(request, exception)
      }
    }
  }

  /**
   * Lists [request] again, in its place, after its withdrawal failed with [exception]. When the
   * live list already shows it answered by the lender, the refusal is no error: their answer stays.
   */
  private fun putBack(request: Booking, exception: Exception) {
    _uiState.update {
      val listed = it.bookings.firstOrNull { kept -> kept.id == request.id }
      when {
        listed != null && listed.status != BookingStatus.REQUESTED -> it
        listed != null -> it.copy(error = exception.toAppError())
        else ->
            it.copy(
                bookings = (it.bookings + request).sortedWith(bookingOrder()),
                error = exception.toAppError(),
            )
      }
    }
  }

  /**
   * The order of the listed bookings: [upcomingFirst] on the renter's "My bookings" (#674), and
   * [EARLIEST_FIRST] on a lender's listing, whose screen shows its accepted bookings by date.
   */
  private fun bookingOrder(): Comparator<Booking> =
      if (party == BookingParty.RENTER) upcomingFirst(today()) else EARLIEST_FIRST

  private fun List<Booking>.withStatus(id: String, status: BookingStatus?): List<Booking> =
      if (status == null) this else map { if (it.id == id) it.copy(status = status) else it }
}

/** Earliest first; the ID only keeps the order stable between bookings of the same day. */
private val EARLIEST_FIRST: Comparator<Booking> =
    compareBy({ it.days.minOrNull() ?: LocalDate.MAX }, { it.id })

/**
 * The bookings still going on [today] ([isStillGoing]) first, by their next day from [today] on:
 * the days of a booking needn't follow each other, so one whose first day is past may come after
 * the next rental. Then the others, cancelled, declined or over, most recent first, so the last
 * rental, the one to review, comes right after them. The ID only keeps the order stable within each
 * group.
 */
private fun upcomingFirst(today: LocalDate): Comparator<Booking> =
    compareBy<Booking> { !it.isStillGoing(today) }
        .thenComparator { a, b ->
          // Both are in the same group here.
          if (a.isStillGoing(today)) compareValues(a.nextDayFrom(today), b.nextDayFrom(today))
          else compareValues(b.days.maxOrNull(), a.days.maxOrNull())
        }
        .thenBy { it.id }

/** The first day of this booking from [today] on, or null if all of them are past. */
private fun Booking.nextDayFrom(today: LocalDate): LocalDate? =
    days.filter { !it.isBefore(today) }.minOrNull()

/**
 * Whether this listing still allows [booking] as `firestore.rules` checks it: not paused, the same
 * owner, every day still offered and within the longest rental, and the refund value and USDC price
 * the renter agreed to. Past days aren't checked: the request screen never offers them.
 */
internal fun Listing.stillAllows(booking: Booking): Boolean =
    !isPaused &&
        ownerUid == booking.lenderUid &&
        availableDates.containsAll(booking.days) &&
        (this as? ItemListing)?.maxRentalDays.let { it == null || booking.days.size <= it } &&
        (this as? ItemListing)?.refundValue == booking.agreedCompensation &&
        (booking.agreedPrice == null || booking.agreedPrice == price)
