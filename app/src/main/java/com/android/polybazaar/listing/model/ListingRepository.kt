// Co-authored-by: Copilot GPT-5.6 Terra
// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.listing.model

import com.android.polybazaar.connectivity.model.Fetched
import kotlinx.coroutines.flow.Flow

interface ListingRepository {

  /**
   * Uploads the listing's images, saves it, and returns it with its id and [Listing.imagePaths].
   */
  suspend fun createListing(listing: Listing): Listing

  /**
   * Returns a new, unused id to publish a listing under later, for example once a listing created
   * offline can be uploaded. Works offline: the id is generated on the device.
   */
  fun newListingId(): String

  /**
   * Publishes a draft created offline under [listingId], the id it was given on the device by
   * [newListingId], like [createListing] otherwise.
   *
   * If the signed-in user already has a listing with that id, from an earlier publish the device
   * did not record, succeeds without uploading or writing anything, so a draft is never published
   * twice. Fails with a Firestore `PERMISSION_DENIED` error when another user has one.
   */
  suspend fun publishListing(listingId: String, listing: Listing)

  /**
   * Deletes the [photoCount] photos an earlier [publishListing] of the draft [listingId] may have
   * uploaded, once the draft is refused for good and will never point to them (#714). Best effort:
   * a photo that is missing or cannot be deleted is left as it is, and nothing is thrown.
   */
  suspend fun deleteDraftPhotos(listingId: String, photoCount: Int)

  /**
   * Returns the listings created by the signed-in user, for the Toolbox (#20), and whether they
   * came from the on-device cache, for the Toolbox to say how old they are offline (#534).
   *
   * Fails when nobody is signed in or Firestore cannot answer; the caller maps the failure with
   * `toAppError()`.
   */
  suspend fun getMyListings(): Result<Fetched<List<Listing>>>

  /**
   * Returns the listings created by [ownerUid], for a lender's profile. Paused listings are
   * included, so the caller decides whether to show them.
   *
   * Fails when Firestore cannot answer; the caller maps the failure with `toAppError()`.
   */
  suspend fun getListingsByOwner(ownerUid: String): Result<List<Listing>>

  /**
   * Returns every listing on the marketplace that is not paused, for the Browse screen.
   *
   * Fails when Firestore cannot answer or the security rules deny the read; the caller maps the
   * failure with `toAppError()`.
   */
  suspend fun getAllListings(): Result<List<Listing>>

  /**
   * Returns the listing with this id, for the listing detail (#22) and edit screens.
   *
   * Offline, the answer comes from the local cache. Fails with a Firestore `NOT_FOUND` error when
   * the listing does not exist or is malformed, and when Firestore cannot answer or the security
   * rules deny the read; the caller maps the failure with `toAppError()`.
   */
  suspend fun getListing(listingId: String): Result<Listing>

  /**
   * Follows the listing with this id, for the conversation screen: emits it again whenever it
   * changes, as [ObservedListing.Found], or [ObservedListing.Missing] while the server says it does
   * not exist or it is malformed.
   *
   * Offline, a listing already seen comes from the local cache. One the cache does not have is
   * [ObservedListing.NotCached], and the flow keeps going, so the server's answer follows once it
   * can reach the device.
   *
   * The flow fails when Firestore cannot answer or the security rules deny the read; the caller
   * maps the failure with `toAppError()`.
   */
  fun observeListing(listingId: String): Flow<ObservedListing>

  /**
   * Saves the signed-in owner's changes to an existing [listing], identified by its
   * [Listing.listingId], and returns it as saved.
   *
   * [Listing.imagePaths] are the stored photos to keep, [Listing.images] the new photos to upload.
   * Stored photos left out are deleted once the changes are saved. The type cannot change.
   *
   * [base] is the listing as the edit form loaded it, or null. Days the server started offering
   * since then, for example given back by a cancelled booking (#399), stay offered: the form never
   * showed them, so leaving them out is no choice to stop offering them.
   */
  suspend fun updateListing(listing: Listing, base: Listing? = null): Listing

  /**
   * Saves [edit], made offline from [base], like [updateListing], once the server confirms the
   * listing is still as [base] was, its pause state aside. Succeeds without writing when the server
   * already has [edit], from an earlier save the device did not record, so an edit is never saved
   * twice.
   *
   * Fails with a Firestore `NOT_FOUND` error when the listing no longer exists, with
   * [com.android.polybazaar.error.model.AppError.CHANGED_ELSEWHERE] when it was changed meanwhile,
   * and as [updateListing] otherwise; the caller maps the failure with `toAppError()`.
   */
  suspend fun applyQueuedEdit(base: Listing, edit: Listing): Result<Unit>

  /**
   * Deletes the signed-in owner's listing and its photos. Succeeds if it was already deleted.
   *
   * Fails when Firestore cannot answer or the security rules refuse the delete; the caller maps the
   * failure with `toAppError()`.
   */
  suspend fun deleteListing(listingId: String): Result<Unit>

  /**
   * Pauses the signed-in owner's listing, hiding it from Browse and from the lender's profile, or
   * resumes it when [paused] is false. Its other fields are left as they are.
   *
   * Fails when nobody is signed in, the listing does not exist, Firestore cannot answer or the
   * security rules refuse the change; the caller maps the failure with `toAppError()`.
   */
  suspend fun setPaused(listingId: String, paused: Boolean): Result<Unit>

  /** Downloads one of a listing's images by its Storage path, as the signed-in user. */
  suspend fun loadListingImage(imagePath: String): ByteArray
}
