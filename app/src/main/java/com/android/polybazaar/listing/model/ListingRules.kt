// Co-authored-by: Claude Code (Claude Opus 5.5, Claude Sonnet 5.5, Claude Fable 5.2)
// Co-authored-by: Copilot GPT-5.6 Terra
// Co-authored-by: Copilot (Auto)
package com.android.polybazaar.listing.model

import android.net.Uri
import com.android.polybazaar.auth.model.User
import java.math.BigDecimal
import java.time.LocalDate
import java.util.Locale

/** Constraints a listing must respect, shared by every screen that creates or edits one. */
object ListingRules {
  /** Maximum number of photos a listing can have. */
  const val MAX_PHOTOS = 5

  const val MAX_TITLE_LENGTH = 80
  const val MAX_DESCRIPTION_LENGTH = 1000

  /** Upper bound, in CHF, for a price. */
  const val MAX_PRICE = 10_000.0

  /**
   * Upper bound, in CHF, for a refund value. Higher than [MAX_PRICE] because the refund value can
   * be a deposit on valuable equipment, which is worth more than a rental's price.
   */
  const val MAX_REFUND_VALUE = 100_000.0

  /**
   * Upper bound, in days, for [ItemListing.maxRentalDays]: long enough to rent an item for a whole
   * semester, exams included. Change it here and in `firestore.rules` together.
   */
  const val MAX_RENTAL_DAYS = 180

  /**
   * Maximum number of available days a listing can store: a year of them, leap day included. Change
   * it here and in `firestore.rules` together.
   */
  const val MAX_AVAILABLE_DAYS = 366

  /**
   * Maximum length of a [ListingLocation.name]. Change it here and in `firestore.rules` together.
   */
  const val MAX_LOCATION_NAME_LENGTH = 80

  fun categoriesFor(type: ListingType): List<ListingCategory> =
      ListingCategory.entries.filter { it.type == type }

  // Repository validation diagnostics; screens use localized resources instead.
  val PRICE_RANGE_MESSAGE =
      "Enter a price between CHF 0 and CHF ${formatAmountLimit(MAX_PRICE, Locale.US)}"
  val REFUND_RANGE_MESSAGE =
      "Enter a refund value between CHF 0 and CHF ${formatAmountLimit(MAX_REFUND_VALUE, Locale.US)}"
  const val PHOTOS_LIMIT_MESSAGE = "A listing can have at most $MAX_PHOTOS photos"
  const val PHOTO_REQUIRED_MESSAGE = "A listing needs at least one photo"
  const val RENTAL_DAYS_RANGE_MESSAGE =
      "Enter a rental duration between 1 and $MAX_RENTAL_DAYS days"
  const val AVAILABLE_DAYS_LIMIT_MESSAGE =
      "A listing can have at most $MAX_AVAILABLE_DAYS available days"
  const val LOCATION_MESSAGE =
      "A location needs a name of at most $MAX_LOCATION_NAME_LENGTH characters and valid coordinates"

  /** Whether [amount] is above zero and at most [max]. */
  fun isValidAmount(amount: Double, max: Double = MAX_PRICE): Boolean = amount > 0 && amount <= max

  /**
   * Whether [listing] has a stored photo kept or a new one. Renters need to see what they would
   * rent, so every listing has at least one photo.
   */
  fun hasPhoto(listing: Listing): Boolean =
      listing.imagePaths.isNotEmpty() || listing.images.isNotEmpty()

  /**
   * Returns why [listing] cannot be stored, or null if it is valid. Lengths are measured on the
   * trimmed text because that is what gets stored.
   */
  fun errorFor(listing: Listing): String? {
    val title = listing.title.trim()
    val description = listing.description.trim()
    return when {
      title.isEmpty() -> "Title is required"
      title.length > MAX_TITLE_LENGTH -> "Title must be at most $MAX_TITLE_LENGTH characters"
      // Stored photos kept plus new ones: storage.rules only allow images/0 to images/4.
      listing.imagePaths.size + listing.images.size > MAX_PHOTOS -> PHOTOS_LIMIT_MESSAGE
      !hasPhoto(listing) -> PHOTO_REQUIRED_MESSAGE
      description.isEmpty() -> "Description is required"
      description.length > MAX_DESCRIPTION_LENGTH ->
          "Description must be at most $MAX_DESCRIPTION_LENGTH characters"
      !isValidAmount(listing.price) -> PRICE_RANGE_MESSAGE
      listing is ItemListing && !isValidAmount(listing.refundValue, MAX_REFUND_VALUE) ->
          REFUND_RANGE_MESSAGE
      // Null means no limit, so only a set duration is checked.
      listing is ItemListing && listing.maxRentalDays?.let { it !in 1..MAX_RENTAL_DAYS } == true ->
          RENTAL_DAYS_RANGE_MESSAGE
      // The calendar never offers more than a year of days. Checked all the same, like the rental
      // duration, so the repository refuses what the security rules would, before uploading photos.
      listing.availableDates.size > MAX_AVAILABLE_DAYS -> AVAILABLE_DAYS_LIMIT_MESSAGE
      // Null means no location yet, so only a set one is checked.
      listing.location?.let(::isValidLocation) == false -> LOCATION_MESSAGE
      else -> null
    }
  }

  /**
   * Whether [location] is on the globe and has a name that is not blank nor too long once trimmed.
   * Also used when reading a stored location, so a bad one never blocks saving the listing.
   */
  internal fun isValidLocation(location: ListingLocation): Boolean {
    val name = location.name.trim()
    return location.latitude in -90.0..90.0 &&
        location.longitude in -180.0..180.0 &&
        name.isNotEmpty() &&
        name.length <= MAX_LOCATION_NAME_LENGTH
  }

  /**
   * Whether [viewer] may contact the lender of [listing]: true only when the viewer's email is
   * verified, the listing belongs to someone else and its owner has not paused it. A listing
   * without an owner (not saved yet) has nobody to contact.
   *
   * One rule for both the "Message" and "Request booking" actions of the listing detail (#22). The
   * ViewModel exposes the result in its UI state, and the screen never recomputes it.
   */
  fun canContactLender(viewer: User, listing: Listing): Boolean =
      viewer.isEmailVerified &&
          listing.ownerUid != null &&
          listing.ownerUid != viewer.uid &&
          !listing.isPaused

  /**
   * Up to five integer digits (10000.00 is the largest valid amount), at most one decimal separator
   * and two decimals: what the price field accepts.
   */
  private val PRICE_INPUT = Regex("""\d{0,5}([.,]\d{0,2})?""")

  /** Same as [PRICE_INPUT] with a sixth integer digit, since 100000.00 is the largest refund. */
  private val REFUND_INPUT = Regex("""\d{0,6}([.,]\d{0,2})?""")

  /** Up to three digits, since [MAX_RENTAL_DAYS] is 180: what the max rental days field accepts. */
  private val RENTAL_DAYS_INPUT = Regex("""\d{0,3}""")

  fun isValidPriceInput(input: String): Boolean = PRICE_INPUT.matches(input)

  fun isValidRefundInput(input: String): Boolean = REFUND_INPUT.matches(input)

  fun isValidRentalDaysInput(input: String): Boolean = RENTAL_DAYS_INPUT.matches(input)

  /**
   * Parses a user-typed max rental duration: the number of days if it is in 1..[MAX_RENTAL_DAYS].
   */
  fun parseRentalDays(input: String): Int? =
      input.trim().toIntOrNull()?.takeIf { it in 1..MAX_RENTAL_DAYS }

  /** Parses a user-typed amount, accepting either "." or "," as decimal separator. */
  fun parsePrice(input: String, max: Double = MAX_PRICE): Double? =
      input.trim().replace(',', '.').toDoubleOrNull()?.takeIf { isValidAmount(it, max) }

  /**
   * An amount as the price and refund fields show it: "25" rather than "25.0", and "12.5" rather
   * than "12.50", so a saved listing's amounts fill the edit form in a form [parsePrice] accepts.
   */
  fun formatAmountInput(amount: Double): String =
      BigDecimal.valueOf(amount).stripTrailingZeros().toPlainString()

  /** Builds the listing described by [input], or returns null while the form is incomplete. */
  fun buildListing(input: ListingFormInput): Listing? {
    val parsedPrice = parsePrice(input.price) ?: return null
    val category = input.category
    if (input.title.isBlank() || input.description.isBlank() || category?.type != input.type)
        return null
    if (input.photos.isEmpty() && input.imagePaths.isEmpty()) return null
    val location = input.location
    if (location != null && location.name.isBlank()) return null
    val trimmedLocation = location?.copy(name = location.name.trim())
    return when (input.type) {
      ListingType.ITEM ->
          ItemListing(
              category = category,
              price = parsedPrice,
              title = input.title.trim(),
              description = input.description.trim(),
              // Left blank, the refund value falls back to the price, like in ItemListing.
              refundValue =
                  if (input.refundValue.isBlank()) parsedPrice
                  else parsePrice(input.refundValue, MAX_REFUND_VALUE) ?: return null,
              // Left blank, the item has no limit.
              maxRentalDays =
                  if (input.maxRentalDays.isBlank()) null
                  else parseRentalDays(input.maxRentalDays) ?: return null,
              images = input.photos,
              imagePaths = input.imagePaths,
              listingId = input.listingId,
              availableDates = input.availableDates,
              location = trimmedLocation,
          )
      ListingType.SERVICE ->
          ServiceListing(
              category = category,
              price = parsedPrice,
              title = input.title.trim(),
              description = input.description.trim(),
              images = input.photos,
              imagePaths = input.imagePaths,
              listingId = input.listingId,
              availableDates = input.availableDates,
              location = trimmedLocation,
          )
    }
  }
}

/**
 * What a listing form holds, as [ListingRules.buildListing] reads it.
 *
 * @property price the price as typed.
 * @property photos photos on this device, to upload.
 * @property refundValue the refund value as typed; blank falls back to the price.
 * @property imagePaths when editing, the stored photos to keep.
 * @property listingId when editing, the listing being edited.
 * @property maxRentalDays the longest rental, in days, as typed; blank means no limit. Ignored for
 *   services.
 * @property availableDates the days the owner offers the listing on.
 * @property location where the listing is offered, set in the form. A location with a blank name
 *   leaves the form incomplete; its name is stored trimmed.
 */
data class ListingFormInput(
    val type: ListingType,
    val title: String,
    val description: String,
    val price: String,
    val category: ListingCategory?,
    val photos: List<Uri> = emptyList(),
    val refundValue: String = "",
    val imagePaths: List<String> = emptyList(),
    val listingId: String? = null,
    val maxRentalDays: String = "",
    val availableDates: Set<LocalDate> = emptySet(),
    val location: ListingLocation? = null,
)
