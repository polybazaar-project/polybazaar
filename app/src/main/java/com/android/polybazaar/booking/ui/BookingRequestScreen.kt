// Co-authored-by: Copilot (Auto)
// Co-authored-by: Claude Code (Claude Fable 5.2)
// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.booking.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.polybazaar.R
import com.android.polybazaar.auth.ui.AuthBackButton
import com.android.polybazaar.auth.ui.AuthPrimaryButton
import com.android.polybazaar.booking.model.MAX_HOURS_PER_DAY
import com.android.polybazaar.booking.model.PaymentMethod
import com.android.polybazaar.booking.model.formatRuns
import com.android.polybazaar.booking.model.groupIntoRuns
import com.android.polybazaar.booking.viewmodel.BookingRequestUiState
import com.android.polybazaar.booking.viewmodel.BookingRequestViewModel
import com.android.polybazaar.booking.viewmodel.BookingUiState
import com.android.polybazaar.booking.viewmodel.BookingViewModel
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.error.ui.message
import com.android.polybazaar.listing.model.ItemListing
import com.android.polybazaar.listing.model.Listing
import com.android.polybazaar.listing.model.ListingCategory
import com.android.polybazaar.listing.model.formatChf
import com.android.polybazaar.ui.theme.appBody
import com.android.polybazaar.ui.theme.appHeading
import com.android.polybazaar.ui.theme.appNote
import com.android.polybazaar.ui.theme.appRegular
import java.time.LocalDate

object BookingRequestScreenTags {
  const val SCREEN = "booking_request_screen"
  const val BACK_BUTTON = "booking_request_back_button"
  const val LOADING_INDICATOR = "booking_request_loading_indicator"
  const val ERROR_MESSAGE = "booking_request_error_message"
  const val RETRY_BUTTON = "booking_request_retry_button"
  const val LISTING_TITLE = "booking_request_listing_title"
  const val DATES_FIELD = "booking_request_dates_field"
  const val DATES_MESSAGE = "booking_request_dates_message"
  const val HOURS_VALUE = "booking_request_hours_value"
  const val HOURS_LESS = "booking_request_hours_less"
  const val HOURS_MORE = "booking_request_hours_more"
  const val PRICE_LINE = "booking_request_price_line"
  const val TOTAL = "booking_request_total"
  const val DAMAGE = "booking_request_damage"
  const val PAYMENT = "booking_request_payment"
  const val PAY_CASH = "booking_request_pay_cash"
  const val PAY_USDC = "booking_request_pay_usdc"
  const val USDC_HELP = "booking_request_usdc_help"
  const val NOT_ALLOWED = "booking_request_not_allowed"
  const val ACCOUNT_UNKNOWN = "booking_request_account_unknown"
  const val ACCOUNT_RETRY_BUTTON = "booking_request_account_retry_button"
  const val SUBMIT_ERROR = "booking_request_submit_error"
  const val REFUSED_HINT = "booking_request_refused_hint"
  const val SUBMIT_BUTTON = "booking_request_submit_button"
  const val SENT_MESSAGE = "booking_request_sent_message"
  const val DONE_BUTTON = "booking_request_done_button"
}

/** What the booking request screen can do; every action does nothing by default. */
class BookingRequestActions(
    val onBack: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onSelectionChange: (Set<LocalDate>) -> Unit = {},
    val onHoursPerDayChange: (Int) -> Unit = {},
    val onRequest: () -> Unit = {},
    val onPaymentMethodChange: (PaymentMethod) -> Unit = {},
    val onDone: () -> Unit = {},
)

/**
 * The screen where a renter chooses days on a listing and requests it (#26). [viewModel] loads the
 * listing and holds the days; [bookingViewModel] sends the request.
 *
 * @param onBack leaves the screen, from the back button and from "Done" once the request is sent.
 */
@Composable
fun BookingRequestScreen(
    viewModel: BookingRequestViewModel,
    bookingViewModel: BookingViewModel,
    onBack: () -> Unit,
) {
  val uiState by viewModel.uiState.collectAsState()
  val submitState by bookingViewModel.uiState.collectAsState()
  // A refused request usually means the listing changed since it was loaded (#32): a new refund
  // value, days taken back, or a pause. Reloading shows it as it is now, so the next request sends
  // what the renter sees instead of being refused again. Keyed on the refusal, which a new request
  // clears, so each refusal reloads once.
  val refused = submitState.error == AppError.PERMISSION_DENIED
  LaunchedEffect(refused) { if (refused) viewModel.loadListing() }
  BookingRequestContent(
      uiState = uiState,
      submitState = submitState,
      actions =
          BookingRequestActions(
              onBack = onBack,
              onRetry = viewModel::loadListing,
              onSelectionChange = viewModel::updateSelection,
              onHoursPerDayChange = viewModel::updateHoursPerDay,
              onPaymentMethodChange = viewModel::selectPaymentMethod,
              onRequest = { uiState.booking?.let(bookingViewModel::requestBooking) },
              // The request stays marked as sent: the screen is still shown while it leaves, and
              // the form coming back could be sent a second time.
              onDone = onBack,
          ),
  )
}

/** Side margin of the page, as on the listing detail. */
private val PageMargin = 18.dp

/**
 * The request as the renter sees it: the listing, the days to choose, the total, the damage
 * compensation of an item and how payment works, then "Request booking". Once the request is sent
 * ([BookingUiState.isQueued]) it shows a confirmation instead.
 */
@Composable
fun BookingRequestContent(
    uiState: BookingRequestUiState,
    submitState: BookingUiState,
    actions: BookingRequestActions,
) {
  Column(
      modifier =
          Modifier.fillMaxSize()
              .background(MaterialTheme.colorScheme.background)
              .safeDrawingPadding()
              .testTag(BookingRequestScreenTags.SCREEN)
  ) {
    AuthBackButton(
        onClick = actions.onBack,
        modifier =
            Modifier.padding(start = 20.dp, top = 6.dp)
                .testTag(BookingRequestScreenTags.BACK_BUTTON),
    )
    val listing = uiState.listing
    val error = uiState.error
    when {
      // A listing already shown stays shown if reading it again fails (Retry after the account
      // could not be checked).
      listing != null && submitState.isQueued -> RequestSent(uiState, actions.onDone)
      listing != null -> RequestForm(listing, uiState, submitState, actions)
      error != null -> LoadError(text = error.message(), onRetry = actions.onRetry)
      else -> LoadingIndicator()
    }
  }
}

@Composable
private fun RequestForm(
    listing: Listing,
    uiState: BookingRequestUiState,
    submitState: BookingUiState,
    actions: BookingRequestActions,
) {
  Column(
      modifier =
          Modifier.fillMaxSize()
              .verticalScroll(rememberScrollState())
              .padding(horizontal = PageMargin, vertical = 16.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    Heading(title = stringResource(R.string.booking_request_title), listingTitle = listing.title)
    DatesField(
        uiState = uiState,
        onChange = actions.onSelectionChange,
        enabled = !submitState.isSubmitting,
    )
    // A service is booked by the hour (#692); an item by the day only.
    if (uiState.isService) {
      HoursField(
          hours = uiState.hoursPerDay,
          onChange = actions.onHoursPerDayChange,
          enabled = !submitState.isSubmitting,
      )
    }
    Summary(listing, uiState)
    if (uiState.isUsdcOffered) {
      PaymentChoice(
          selected = uiState.paymentMethod,
          onSelect = actions.onPaymentMethodChange,
          enabled = !submitState.isSubmitting,
      )
    }
    if (uiState.isViewerUnknown) {
      // Not a refusal: the account could not be read, so the renter can try again from here.
      MessageWithRetry(
          text = stringResource(R.string.booking_request_account_unknown),
          messageTag = BookingRequestScreenTags.ACCOUNT_UNKNOWN,
          retryTag = BookingRequestScreenTags.ACCOUNT_RETRY_BUTTON,
          onRetry = actions.onRetry,
          enabled = !uiState.isLoading,
      )
    } else if (!uiState.canRequest) {
      Message(
          text = stringResource(R.string.booking_request_not_allowed),
          tag = BookingRequestScreenTags.NOT_ALLOWED,
          color = MaterialTheme.colorScheme.error,
      )
    }
    submitState.error?.let {
      Message(
          text = it.message(),
          tag = BookingRequestScreenTags.SUBMIT_ERROR,
          color = MaterialTheme.colorScheme.error,
      )
    }
    // Says why it was refused and what to check: the listing above was just reloaded.
    if (submitState.error == AppError.PERMISSION_DENIED) {
      Message(
          text = stringResource(R.string.booking_request_refused_hint),
          tag = BookingRequestScreenTags.REFUSED_HINT,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    AuthPrimaryButton(
        text = stringResource(R.string.booking_request_submit),
        onClick = actions.onRequest,
        enabled = uiState.booking != null && !submitState.isSubmitting,
        modifier =
            Modifier.fillMaxWidth().height(48.dp).testTag(BookingRequestScreenTags.SUBMIT_BUTTON),
    )
  }
}

/** The screen title with the listing's title under it. */
@Composable
private fun Heading(title: String, listingTitle: String) {
  Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Text(
        text = title,
        color = MaterialTheme.colorScheme.onSurface,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appHeading),
        fontWeight = FontWeight.Bold,
    )
    Text(
        text = listingTitle,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
        modifier = Modifier.testTag(BookingRequestScreenTags.LISTING_TITLE),
    )
  }
}

/**
 * The days chosen, written as "1, 4, 8–10 Nov". Tapping the field opens the calendar, where only
 * the days the lender offers can be chosen. Under it: why the days cannot be requested, if so.
 */
@Composable
private fun DatesField(
    uiState: BookingRequestUiState,
    onChange: (Set<LocalDate>) -> Unit,
    enabled: Boolean,
) {
  var isChoosing by rememberSaveable { mutableStateOf(false) }
  val shape = RoundedCornerShape(14.dp)
  val label = stringResource(R.string.booking_request_dates_label)
  // The renter's own days count too: the calendar shows them, even with nothing left to choose.
  val hasDays =
      uiState.selectableDays.isNotEmpty() ||
          uiState.requestedDays.isNotEmpty() ||
          uiState.bookedDays.isNotEmpty()
  Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    Text(
        text = label,
        color = MaterialTheme.colorScheme.onSurface,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
        fontWeight = FontWeight.SemiBold,
    )
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface, shape)
                .border(1.dp, MaterialTheme.colorScheme.outline, shape)
                .clickable(enabled = enabled && hasDays, role = Role.Button) { isChoosing = true }
                // TalkBack reads "Dates" before the days: the label above is not part of the
                // button.
                .semantics { contentDescription = label }
                .padding(horizontal = 12.dp, vertical = 12.dp)
                .testTag(BookingRequestScreenTags.DATES_FIELD),
        verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
          text =
              formatRuns(groupIntoRuns(uiState.selection)).ifEmpty {
                stringResource(R.string.booking_request_dates_placeholder)
              },
          color =
              if (uiState.selection.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant
              else MaterialTheme.colorScheme.onSurface,
          style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
      )
      Icon(
          painter = painterResource(R.drawable.ic_calendar),
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(16.dp),
      )
    }
    val message =
        when {
          !hasDays -> stringResource(R.string.booking_request_no_days)
          uiState.isTooLong ->
              uiState.maxRentalDays?.let {
                pluralStringResource(R.plurals.booking_request_too_long, it, it)
              }
          else -> null
        }
    if (message != null) {
      Message(
          text = message,
          tag = BookingRequestScreenTags.DATES_MESSAGE,
          color =
              if (hasDays) MaterialTheme.colorScheme.error
              else MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
  if (isChoosing) {
    AvailabilityCalendarSheet(
        title = stringResource(R.string.booking_request_dates_sheet_title),
        selection = uiState.selection,
        onSelectionChange = onChange,
        onDismiss = { isChoosing = false },
        selectableDays = uiState.selectableDays,
        today = uiState.today,
        // The renter's own requests and bookings on this listing (#401). Other renters' are not
        // shown: their confirmed days are already gone, and the lender chooses among requests.
        marks =
            uiState.requestedDays.associateWith { CalendarDayState.REQUESTED_BY_YOU } +
                uiState.bookedDays.associateWith { CalendarDayState.BOOKED_BY_YOU },
    )
  }
}

/**
 * The hours booked on each chosen day of a service (#692), with a button on each side to take one
 * away or add one, from 1 to [MAX_HOURS_PER_DAY]. A stepper rather than a text field: no keyboard,
 * and no value the rules would refuse.
 */
@Composable
private fun HoursField(hours: Int, onChange: (Int) -> Unit, enabled: Boolean) {
  Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Text(
        text = stringResource(R.string.booking_request_hours_label),
        color = MaterialTheme.colorScheme.onSurface,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.weight(1f),
    )
    HourButton(
        icon = R.drawable.ic_minus,
        description = stringResource(R.string.booking_request_hours_less),
        onClick = { onChange(hours - 1) },
        enabled = enabled && hours > 1,
        tag = BookingRequestScreenTags.HOURS_LESS,
    )
    Text(
        text = pluralStringResource(R.plurals.booking_request_hours_value, hours, hours),
        color = MaterialTheme.colorScheme.onSurface,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
        textAlign = TextAlign.Center,
        // Wide enough for "12 hours", so the buttons don't move as the number changes.
        modifier =
            Modifier.widthIn(min = 72.dp)
                // TalkBack reads the new hours after a tap on plus or minus, without moving there.
                .semantics { liveRegion = LiveRegionMode.Polite }
                .testTag(BookingRequestScreenTags.HOURS_VALUE),
    )
    HourButton(
        icon = R.drawable.ic_plus,
        description = stringResource(R.string.booking_request_hours_more),
        onClick = { onChange(hours + 1) },
        enabled = enabled && hours < MAX_HOURS_PER_DAY,
        tag = BookingRequestScreenTags.HOURS_MORE,
    )
  }
}

/** One of [HoursField]'s buttons: an IconButton, so it has a 48dp touch target and a label. */
@Composable
private fun HourButton(
    @DrawableRes icon: Int,
    description: String,
    onClick: () -> Unit,
    enabled: Boolean,
    tag: String,
) {
  IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.testTag(tag)) {
    Icon(painter = painterResource(icon), contentDescription = description)
  }
}

/**
 * What the request costs: the price for each day and the total once days are chosen, the damage
 * compensation of an item, and how payment works.
 */
@Composable
private fun Summary(listing: Listing, uiState: BookingRequestUiState) {
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    val total = uiState.total
    if (total != null) {
      Message(text = priceLine(listing, uiState), tag = BookingRequestScreenTags.PRICE_LINE)
      Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = stringResource(R.string.booking_request_total_label),
            color = MaterialTheme.colorScheme.onSurface,
            style = LocalTextStyle.current.merge(MaterialTheme.typography.appRegular),
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = formatChf(total),
            color = MaterialTheme.colorScheme.onSurface,
            style = LocalTextStyle.current.merge(MaterialTheme.typography.appHeading),
            fontWeight = FontWeight.Bold,
            modifier = Modifier.testTag(BookingRequestScreenTags.TOTAL),
        )
      }
    }
    if (listing is ItemListing) {
      Message(
          text = stringResource(R.string.booking_request_damage, formatChf(listing.refundValue)),
          tag = BookingRequestScreenTags.DAMAGE,
      )
    }
    // Without the USDC option, payment stays between the two users as before (#557).
    if (!uiState.isUsdcOffered) {
      Message(
          text = stringResource(R.string.booking_request_payment),
          tag = BookingRequestScreenTags.PAYMENT,
      )
    }
  }
}

/**
 * Cash or USDC (#557). Cash stays the default; USDC is presented as the safer option, with what the
 * escrow (`RentalEscrow.sol`) does for the renter.
 */
@Composable
private fun PaymentChoice(
    selected: PaymentMethod,
    onSelect: (PaymentMethod) -> Unit,
    enabled: Boolean,
) {
  Column(modifier = Modifier.selectableGroup()) {
    Text(
        text = stringResource(R.string.booking_request_payment_title),
        color = MaterialTheme.colorScheme.onSurface,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appRegular),
        fontWeight = FontWeight.SemiBold,
    )
    PaymentOption(
        text = stringResource(R.string.booking_request_pay_cash),
        selected = selected == PaymentMethod.CASH,
        onClick = { onSelect(PaymentMethod.CASH) },
        enabled = enabled,
        tag = BookingRequestScreenTags.PAY_CASH,
    )
    PaymentOption(
        text = stringResource(R.string.booking_request_pay_usdc),
        selected = selected == PaymentMethod.USDC,
        onClick = { onSelect(PaymentMethod.USDC) },
        enabled = enabled,
        tag = BookingRequestScreenTags.PAY_USDC,
    )
    if (selected == PaymentMethod.USDC) {
      Message(
          text = stringResource(R.string.booking_request_usdc_help),
          tag = BookingRequestScreenTags.USDC_HELP,
      )
    }
  }
}

/** One radio row: the whole 48dp row is the touch target, and TalkBack reads it as a radio. */
@Composable
private fun PaymentOption(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    enabled: Boolean,
    tag: String,
) {
  Row(
      modifier =
          Modifier.fillMaxWidth()
              .heightIn(min = 48.dp)
              .selectable(
                  selected = selected,
                  onClick = onClick,
                  enabled = enabled,
                  role = Role.RadioButton,
              )
              .testTag(tag),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    // onClick null: the row handles the click, so the button isn't a second touch target.
    RadioButton(selected = selected, onClick = null, enabled = enabled)
    Text(
        text = text,
        color = MaterialTheme.colorScheme.onSurface,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
        modifier = Modifier.padding(start = 12.dp),
    )
  }
}

/** The days asked for, and for a service the hours on each, as the booking cards write them. */
@Composable
private fun requestedTime(uiState: BookingRequestUiState): String {
  val days = formatRuns(groupIntoRuns(uiState.selection))
  // An item is booked by the day only; its request carries no hours.
  if (!uiState.isService) return days
  val hours = uiState.hoursPerDay
  return pluralStringResource(R.plurals.booking_card_days_with_hours, hours, days, hours)
}

/** Shown once the request is sent: the days asked for, and "Done" to leave. */
@Composable
private fun RequestSent(uiState: BookingRequestUiState, onDone: () -> Unit) {
  Column(
      modifier = Modifier.fillMaxSize().padding(horizontal = PageMargin, vertical = 16.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    Heading(
        title = stringResource(R.string.booking_request_sent_title),
        listingTitle = uiState.listing?.title.orEmpty(),
    )
    Message(
        text =
            stringResource(
                R.string.booking_request_sent_message,
                requestedTime(uiState),
            ),
        tag = BookingRequestScreenTags.SENT_MESSAGE,
        color = MaterialTheme.colorScheme.onSurface,
    )
    AuthPrimaryButton(
        text = stringResource(R.string.booking_request_done),
        onClick = onDone,
        enabled = true,
        modifier =
            Modifier.fillMaxWidth().height(48.dp).testTag(BookingRequestScreenTags.DONE_BUTTON),
    )
  }
}

/**
 * How the total is counted: "CHF 20 / day × 2 days" for an item, "CHF 20 / hour × 3 h × 2 days" for
 * a service (#692).
 */
@Composable
private fun priceLine(listing: Listing, uiState: BookingRequestUiState): String {
  val price = formatChf(listing.price)
  val days = uiState.dayCount
  return if (uiState.isService) {
    pluralStringResource(
        R.plurals.booking_request_price_line_hours,
        days,
        price,
        uiState.hoursPerDay,
        days,
    )
  } else {
    pluralStringResource(R.plurals.booking_request_price_line, days, price, days)
  }
}

/** A 13sp line of text, grey unless [color] says otherwise. */
@Composable
private fun Message(
    text: String,
    tag: String,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
  Text(
      text = text,
      color = color,
      style = LocalTextStyle.current.merge(MaterialTheme.typography.appNote),
      lineHeight = 18.sp,
      modifier = Modifier.testTag(tag),
  )
}

@Composable
private fun LoadingIndicator() {
  Box(
      modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
      contentAlignment = Alignment.Center,
  ) {
    CircularProgressIndicator(
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(32.dp).testTag(BookingRequestScreenTags.LOADING_INDICATOR),
    )
  }
}

/** Why the listing could not be loaded, with Retry. */
@Composable
private fun LoadError(text: String, onRetry: () -> Unit) {
  MessageWithRetry(
      text = text,
      messageTag = BookingRequestScreenTags.ERROR_MESSAGE,
      retryTag = BookingRequestScreenTags.RETRY_BUTTON,
      onRetry = onRetry,
      modifier = Modifier.padding(horizontal = PageMargin, vertical = 8.dp),
  )
}

/** An error [text] with a "Retry" button next to it. */
@Composable
private fun MessageWithRetry(
    text: String,
    messageTag: String,
    retryTag: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
  Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.error,
        style = LocalTextStyle.current.merge(MaterialTheme.typography.appBody),
        modifier = Modifier.weight(1f).testTag(messageTag),
    )
    TextButton(onClick = onRetry, enabled = enabled, modifier = Modifier.testTag(retryTag)) {
      Text(
          text = stringResource(R.string.booking_request_retry),
          color = MaterialTheme.colorScheme.primary,
          fontWeight = FontWeight.Bold,
      )
    }
  }
}

/** An item with four days chosen, for the IDE preview. */
@Preview(showBackground = true, widthDp = 412, heightDp = 917)
@Composable
private fun BookingRequestContentPreview() {
  val first = LocalDate.of(2026, 11, 13)
  val days = (0L..3L).map { first.plusDays(it) }.toSet()
  BookingRequestContent(
      uiState =
          BookingRequestUiState(
              listing =
                  ItemListing(
                      category = ListingCategory.ITEM_TOOLS,
                      price = 8.0,
                      title = "Bosch drill set",
                      description = "Cordless drill with two batteries and a set of bits.",
                      refundValue = 120.0,
                      maxRentalDays = 7,
                      listingId = "preview",
                      ownerUid = "lender",
                  ),
              renterUid = "renter",
              selectableDays = days,
              selection = days,
              today = first,
          ),
      submitState = BookingUiState(),
      actions = BookingRequestActions(),
  )
}
