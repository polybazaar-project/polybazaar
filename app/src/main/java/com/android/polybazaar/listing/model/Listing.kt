// Co-authored-by: Copilot GPT-5.6 Terra
// Co-authored-by: Claude Code (Claude Opus 5.5, Claude Fable 5.2)
// Co-authored-by: Copilot (Auto)
package com.android.polybazaar.listing.model

import android.net.Uri
import androidx.annotation.StringRes
import com.android.polybazaar.R
import java.time.LocalDate

enum class ListingType {
  SERVICE,
  ITEM,
}

// These IDs are persisted in Firestore and must match the category lists in firestore.rules.
enum class ListingCategory(
    val id: String,
    val type: ListingType,
    @param:StringRes val displayNameRes: Int,
) {
  ITEM_TOOLS("item_tools", ListingType.ITEM, R.string.category_tools),
  ITEM_ELECTRONICS("item_electronics", ListingType.ITEM, R.string.category_electronics),
  ITEM_BOOKS("item_books", ListingType.ITEM, R.string.category_books),
  ITEM_SPORTS("item_sports", ListingType.ITEM, R.string.category_sports),
  ITEM_KITCHEN("item_kitchen", ListingType.ITEM, R.string.category_kitchen),
  ITEM_OTHER("item_other", ListingType.ITEM, R.string.category_other),
  SERVICE_TUTORING("service_tutoring", ListingType.SERVICE, R.string.category_tutoring),
  SERVICE_REPAIRS("service_repairs", ListingType.SERVICE, R.string.category_repairs),
  SERVICE_MOVING_HELP("service_moving_help", ListingType.SERVICE, R.string.category_moving_help),
  SERVICE_GARDENING("service_gardening", ListingType.SERVICE, R.string.category_gardening),
  SERVICE_CLEANING("service_cleaning", ListingType.SERVICE, R.string.category_cleaning),
  SERVICE_OTHER("service_other", ListingType.SERVICE, R.string.category_other);

  companion object {
    fun fromId(id: String): ListingCategory? = entries.find { it.id == id }
  }
}

/**
 * @property images photos on this device, to upload when the listing is created.
 * @property imagePaths where the photos are stored once the listing is saved, as Storage paths to
 *   read through the repository. Empty until then. When editing, the stored photos to keep.
 * @property ownerUid uid of the user who created the listing. Null until the listing is saved; the
 *   repository sets it from the stored `ownerUid`. The security rules only let a user with a
 *   verified EPFL email create a listing, so every owner was verified when creating it.
 * @property isPaused whether the owner paused the listing. A paused listing is hidden from Browse
 *   and from the lender's profile, but stays in the owner's Toolbox. Only
 *   [ListingRepository.setPaused] changes it: creating and editing a listing ignore it.
 * @property availableDates the days the owner offers the listing on. Empty until the owner chooses
 *   some, which is also what older listings without the field read as: no day can be requested.
 * @property bookedDates the days of the listing's confirmed bookings (#399). Accepting a request
 *   moves its days here from [availableDates], and cancelling a confirmed booking moves them back,
 *   so the two never share a day and a booked day cannot be offered again. Only the booking flow
 *   changes them: creating and editing a listing never write them. Empty on older listings.
 * @property location where the listing is offered. Null until the owner sets one, which is also
 *   what older listings without the field read as.
 */
sealed class Listing(
    open val category: ListingCategory,
    open val price: Double,
    open val title: String,
    open val description: String,
    open val images: List<Uri>,
    open val imagePaths: List<String>,
    open val listingId: String?,
    open val ownerUid: String?,
    open val isPaused: Boolean,
    open val availableDates: Set<LocalDate>,
    open val location: ListingLocation?,
    open val bookedDates: Set<LocalDate>,
) {
  abstract val type: ListingType

  /**
   * This listing as saved under [listingId] by [ownerUid], with its photos at [imagePaths] and the
   * stored pause state [isPaused]. The photos on the device are uploaded by then, so [images] is
   * empty, and its location is the approximate one stored (#23).
   */
  abstract fun saved(
      listingId: String,
      imagePaths: List<String>,
      ownerUid: String,
      isPaused: Boolean,
  ): Listing
}

/** This listing with these offered and booked days, everything else unchanged. */
fun Listing.withDates(availableDates: Set<LocalDate>, bookedDates: Set<LocalDate>): Listing =
    when (this) {
      is ServiceListing -> copy(availableDates = availableDates, bookedDates = bookedDates)
      is ItemListing -> copy(availableDates = availableDates, bookedDates = bookedDates)
    }

/** This listing with its pause state set to [isPaused], everything else unchanged. */
fun Listing.withPaused(isPaused: Boolean): Listing =
    when (this) {
      is ServiceListing -> copy(isPaused = isPaused)
      is ItemListing -> copy(isPaused = isPaused)
    }

data class ServiceListing(
    override val category: ListingCategory,
    override val price: Double,
    override val title: String,
    override val description: String,
    override val images: List<Uri> = emptyList(),
    override val imagePaths: List<String> = emptyList(),
    override val listingId: String? = null,
    override val ownerUid: String? = null,
    override val isPaused: Boolean = false,
    override val availableDates: Set<LocalDate> = emptySet(),
    override val location: ListingLocation? = null,
    override val bookedDates: Set<LocalDate> = emptySet(),
) :
    Listing(
        category,
        price,
        title,
        description,
        images,
        imagePaths,
        listingId,
        ownerUid,
        isPaused,
        availableDates,
        location,
        bookedDates,
    ) {
  override val type = ListingType.SERVICE

  init {
    require(category.type == type) { "A service listing requires a service category" }
  }

  override fun saved(
      listingId: String,
      imagePaths: List<String>,
      ownerUid: String,
      isPaused: Boolean,
  ) =
      copy(
          listingId = listingId,
          images = emptyList(),
          imagePaths = imagePaths,
          ownerUid = ownerUid,
          isPaused = isPaused,
          location = location?.approximate(),
      )
}

/**
 * @property maxRentalDays the longest a renter can keep the item, in days. Null means the lender
 *   set no limit, which is also what older listings without the field read as. Services don't have
 *   it: they aren't rented by the day.
 */
data class ItemListing(
    override val category: ListingCategory,
    override val price: Double,
    override val title: String,
    override val description: String,
    val refundValue: Double = price,
    val maxRentalDays: Int? = null,
    override val images: List<Uri> = emptyList(),
    override val imagePaths: List<String> = emptyList(),
    override val listingId: String? = null,
    override val ownerUid: String? = null,
    override val isPaused: Boolean = false,
    override val availableDates: Set<LocalDate> = emptySet(),
    override val location: ListingLocation? = null,
    override val bookedDates: Set<LocalDate> = emptySet(),
) :
    Listing(
        category,
        price,
        title,
        description,
        images,
        imagePaths,
        listingId,
        ownerUid,
        isPaused,
        availableDates,
        location,
        bookedDates,
    ) {
  override val type = ListingType.ITEM

  init {
    require(category.type == type) { "An item listing requires an item category" }
  }

  override fun saved(
      listingId: String,
      imagePaths: List<String>,
      ownerUid: String,
      isPaused: Boolean,
  ) =
      copy(
          listingId = listingId,
          images = emptyList(),
          imagePaths = imagePaths,
          ownerUid = ownerUid,
          isPaused = isPaused,
          location = location?.approximate(),
      )
}

/**
 * The listings shown to [uid] when browsing, on the list and on the map (#393): everyone's but
 * their own and those of the users in [blocked], the users they blocked (#37). Paused listings are
 * already left out by the query. One rule for both screens, so they can't disagree.
 */
fun List<Listing>.visibleTo(uid: String?, blocked: Set<String> = emptySet()): List<Listing> =
    // Without a user nothing is "their own": `null != null` would also drop ownerless listings.
    filter { (uid == null || it.ownerUid != uid) && it.ownerUid !in blocked }
