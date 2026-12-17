// Co-authored-by: Copilot GPT-5.6 Terra
// Co-authored-by: Claude Code (Claude Opus 5.5)
package com.android.polybazaar.browse.viewmodel

import androidx.lifecycle.ViewModelStore
import com.android.polybazaar.error.model.AppError
import com.android.polybazaar.listing.model.FakeListingRepository
import com.android.polybazaar.listing.model.ItemListing
import com.android.polybazaar.listing.model.ListingCategory
import com.android.polybazaar.listing.model.ListingLocation
import com.android.polybazaar.listing.model.ListingType
import com.android.polybazaar.listing.model.ServiceListing
import com.android.polybazaar.map.model.Campus
import com.android.polybazaar.map.model.Coordinates
import com.android.polybazaar.map.viewmodel.MapCentre
import java.net.UnknownHostException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class BrowseViewModelTest {

  private val currentUid = "uid-me"

  /** Where the renter is, as the shared location ViewModel would say. */
  private val centre = MutableStateFlow<MapCentre>(MapCentre.Undecided)
  private val otherUid = "uid-other"

  // The cards the repository's listings below map to.
  private val listings =
      listOf(
          BrowseListing(
              id = "drill",
              title = "Bosch drill set",
              category = ListingCategory.ITEM_TOOLS,
              price = 8.0,
          ),
          BrowseListing(
              id = "projector",
              title = "Mini projector",
              category = ListingCategory.ITEM_ELECTRONICS,
              price = 12.0,
          ),
      )

  private val repository =
      FakeListingRepository(
          listOf(
              ItemListing(
                  ListingCategory.ITEM_TOOLS,
                  8.0,
                  "Bosch drill set",
                  "",
                  listingId = "drill",
                  ownerUid = otherUid,
              ),
              ItemListing(
                  ListingCategory.ITEM_ELECTRONICS,
                  12.0,
                  "Mini projector",
                  "",
                  listingId = "projector",
                  ownerUid = otherUid,
              ),
          )
      )

  @Before
  fun setUp() {
    // init loads the listings on Dispatchers.Main; run it before each test's assertions.
    Dispatchers.setMain(UnconfinedTestDispatcher())
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  @Test
  fun updateQuery_filtersListings() {
    val viewModel = BrowseViewModel(repository, currentUid, centre)

    viewModel.updateQuery("projector")

    assertEquals(listOf(listings[1]), viewModel.uiState.value.filteredListings)
  }

  @Test
  fun selectCategory_filtersListings() {
    val viewModel = BrowseViewModel(repository, currentUid, centre)

    viewModel.selectCategory(ListingCategory.ITEM_TOOLS)

    assertEquals(listOf(listings[0]), viewModel.uiState.value.filteredListings)
  }

  @Test
  fun clearingCategory_resetsFilter() {
    val viewModel = BrowseViewModel(repository, currentUid, centre)

    viewModel.selectCategory(ListingCategory.ITEM_TOOLS)
    viewModel.selectCategory(ListingCategory.ITEM_TOOLS)

    assertEquals(listings, viewModel.uiState.value.filteredListings)
  }

  @Test
  fun queryAndCategory_filterListingsTogether() {
    val viewModel = BrowseViewModel(repository, currentUid, centre)

    viewModel.updateQuery("projector")
    viewModel.selectCategory(ListingCategory.ITEM_TOOLS)

    assertEquals(emptyList<BrowseListing>(), viewModel.uiState.value.filteredListings)
  }

  @Test
  fun clearingQuery_restoresListings() {
    val viewModel = BrowseViewModel(repository, currentUid, centre)

    viewModel.updateQuery("projector")
    viewModel.updateQuery("")

    assertEquals(listings, viewModel.uiState.value.filteredListings)
  }

  @Test
  fun toBrowseListing_mapsItemsAndServicesTheSameWay() {
    val item =
        ItemListing(
            ListingCategory.ITEM_TOOLS,
            8.0,
            "Bosch drill set",
            "With bits",
            120.0,
            listingId = "drill",
        )
    val service =
        ServiceListing(
            ListingCategory.SERVICE_TUTORING,
            25.0,
            "Math tutoring",
            "One hour",
            listingId = "math",
        )

    assertEquals(
        BrowseListing(
            id = "drill",
            title = "Bosch drill set",
            category = ListingCategory.ITEM_TOOLS,
            price = 8.0,
        ),
        item.toBrowseListing(),
    )
    assertEquals(
        BrowseListing(
            id = "math",
            title = "Math tutoring",
            category = ListingCategory.SERVICE_TUTORING,
            price = 25.0,
        ),
        service.toBrowseListing(),
    )
  }

  @Test
  fun toBrowseListing_withoutListingId_returnsNull() {
    assertNull(
        ServiceListing(ListingCategory.SERVICE_TUTORING, 25.0, "Math tutoring", "One hour")
            .toBrowseListing()
    )
  }

  @Test
  fun toBrowseListing_keepsThePriceAsANumber() {
    // The card formats it, with the unit of the listing's type.
    assertEquals(8.5, priced(8.5).toBrowseListing()?.price)
  }

  @Test
  fun toBrowseListing_keepsTheLocation_withoutADistance() {
    val listing = priced(8.0).copy(location = ListingLocation(46.52, 6.56, "Ecublens"))

    val card = listing.toBrowseListing()

    assertEquals(Coordinates(46.52, 6.56), card?.location)
    assertNull(card?.distanceMeters)
  }

  // ---- Distances (#467) ----

  private fun located(id: String, location: ListingLocation?) =
      ItemListing(ListingCategory.ITEM_TOOLS, 8.0, id, "", listingId = id, location = location)

  /** In the repository's order: Lausanne, one without a location, Renens, then on campus. */
  private val spread =
      listOf(
          located("lausanne", ListingLocation(46.52, 6.63, "Lausanne")),
          located("nowhere", null),
          located("renens", ListingLocation(46.54, 6.58, "Renens")),
          located("campus", ListingLocation(46.52, 6.56, "EPFL campus")),
      )

  @Test
  fun withoutAnOrigin_noDistance_andTheRepositoryOrder() {
    val viewModel = BrowseViewModel(FakeListingRepository(spread), currentUid, centre)

    assertEquals(listOf("lausanne", "nowhere", "renens", "campus"), viewModel.shownIds())
    assertTrue(viewModel.uiState.value.listings.all { it.distanceMeters == null })
  }

  @Test
  fun aCampus_measuresEachListing_nearestFirst_andThoseWithoutALocationLast() {
    val viewModel = BrowseViewModel(FakeListingRepository(spread), currentUid, centre)

    centre.value = MapCentre.OnCampus(Campus.EPFL)

    assertEquals(listOf("campus", "renens", "lausanne", "nowhere"), viewModel.shownIds())
    val distances = viewModel.uiState.value.filteredListings.map { it.distanceMeters }
    // About 0.5 km to the campus listing, 2.5 km to Renens and 4.8 km to Lausanne.
    assertEquals(530.0, distances[0]!!, 10.0)
    assertEquals(2_534.0, distances[1]!!, 10.0)
    assertEquals(4_837.0, distances[2]!!, 10.0)
    assertNull(distances[3])
  }

  @Test
  fun noOrigin_leavesTheDistancesOut_andTheRepositoryOrder() {
    val viewModel = BrowseViewModel(FakeListingRepository(spread), currentUid, centre)
    centre.value = MapCentre.OnCampus(Campus.EPFL)

    centre.value = MapCentre.NeedsChoice()

    assertEquals(listOf("lausanne", "nowhere", "renens", "campus"), viewModel.shownIds())
    assertTrue(viewModel.uiState.value.listings.all { it.distanceMeters == null })
  }

  @Test
  fun choosingAnotherCampus_keepsTheDistancesFromTheCurrentOne() {
    val viewModel = BrowseViewModel(FakeListingRepository(spread), currentUid, centre)
    centre.value = MapCentre.OnCampus(Campus.EPFL)

    centre.value = MapCentre.NeedsChoice(current = Campus.EPFL)

    assertEquals(listOf("campus", "renens", "lausanne", "nowhere"), viewModel.shownIds())
  }

  @Test
  fun reload_measuresTheNewListingsFromTheOrigin() {
    val repository = FakeListingRepository(spread.take(1))
    val viewModel = BrowseViewModel(repository, currentUid, centre)
    centre.value = MapCentre.OnCampus(Campus.EPFL)
    repository.allListings = spread

    viewModel.loadListings()

    assertEquals(listOf("campus", "renens", "lausanne", "nowhere"), viewModel.shownIds())
  }

  @Test
  fun nearestFirst_keepsTheFilters() {
    val viewModel = BrowseViewModel(FakeListingRepository(spread), currentUid, centre)
    centre.value = MapCentre.OnCampus(Campus.UNIL)

    viewModel.updateQuery("n")

    // "renens", "lausanne" and "nowhere" contain an n; "campus" doesn't.
    assertEquals(listOf("renens", "lausanne", "nowhere"), viewModel.shownIds())
  }

  private fun priced(price: Double) =
      ItemListing(ListingCategory.ITEM_TOOLS, price, "Drill", "", listingId = "drill")

  @Test
  fun init_loadsTheRepositoryListings() {
    val viewModel = BrowseViewModel(repository, currentUid, centre)

    val state = viewModel.uiState.value
    assertEquals(listings, state.listings)
    assertEquals(
        listOf(ListingCategory.ITEM_ELECTRONICS, ListingCategory.ITEM_TOOLS),
        state.categories,
    )
    assertFalse(state.isLoading)
    assertNull(state.error)
    assertEquals(1, repository.getAllListingsCalls)
  }

  @Test
  fun loadListings_dropsListingsWithoutAnId() {
    repository.allListings += ItemListing(ListingCategory.ITEM_BOOKS, 3.0, "Unsaved book", "")

    val viewModel = BrowseViewModel(repository, currentUid, centre)

    assertEquals(listings, viewModel.uiState.value.listings)
    assertEquals(
        listOf(ListingCategory.ITEM_ELECTRONICS, ListingCategory.ITEM_TOOLS),
        viewModel.uiState.value.categories,
    )
  }

  @Test
  fun loadListings_listsEachCategoryOnceInAlphabeticalOrder() {
    repository.allListings =
        listOf(
            ItemListing(ListingCategory.ITEM_TOOLS, 8.0, "Drill", "", listingId = "drill"),
            ServiceListing(ListingCategory.SERVICE_TUTORING, 25.0, "Math", "", listingId = "math"),
            ItemListing(ListingCategory.ITEM_BOOKS, 3.0, "Novel", "", listingId = "novel"),
            ItemListing(ListingCategory.ITEM_TOOLS, 5.0, "Hammer", "", listingId = "hammer"),
        )

    val viewModel = BrowseViewModel(repository, currentUid, centre)

    assertEquals(
        listOf(
            ListingCategory.ITEM_BOOKS,
            ListingCategory.ITEM_TOOLS,
            ListingCategory.SERVICE_TUTORING,
        ),
        viewModel.uiState.value.categories,
    )
  }

  @Test
  fun loadListings_isLoadingOnlyWhileTheRepositoryAnswers() {
    val gate = CompletableDeferred<Unit>()
    repository.gate = gate

    val viewModel = BrowseViewModel(repository, currentUid, centre)
    assertTrue(viewModel.uiState.value.isLoading)
    assertEquals(emptyList<BrowseListing>(), viewModel.uiState.value.listings)

    gate.complete(Unit)
    assertFalse(viewModel.uiState.value.isLoading)
    assertEquals(listings, viewModel.uiState.value.listings)
  }

  @Test
  fun loadListings_onFailure_setsTheErrorAndStopsLoading() {
    val gate = CompletableDeferred<Unit>()
    repository.gate = gate
    repository.failure = UnknownHostException("offline")

    val viewModel = BrowseViewModel(repository, currentUid, centre)
    assertTrue(viewModel.uiState.value.isLoading)

    gate.complete(Unit)
    val state = viewModel.uiState.value
    assertFalse(state.isLoading)
    assertEquals(AppError.NETWORK, state.error)
    assertEquals(emptyList<BrowseListing>(), state.listings)
  }

  @Test
  fun loadListings_onFailure_keepsTheListingsAlreadyShown() {
    val viewModel = BrowseViewModel(repository, currentUid, centre)
    repository.failure = UnknownHostException("offline")

    viewModel.loadListings()

    val state = viewModel.uiState.value
    assertEquals(AppError.NETWORK, state.error)
    assertEquals(listings, state.listings)
    assertEquals(
        listOf(ListingCategory.ITEM_ELECTRONICS, ListingCategory.ITEM_TOOLS),
        state.categories,
    )
  }

  @Test
  fun loadListings_retryAfterFailure_clearsTheErrorAndShowsTheListings() {
    repository.failure = UnknownHostException("offline")
    val viewModel = BrowseViewModel(repository, currentUid, centre)
    assertEquals(AppError.NETWORK, viewModel.uiState.value.error)

    val gate = CompletableDeferred<Unit>()
    repository.gate = gate
    repository.failure = null
    viewModel.loadListings()
    // The old error goes away as soon as the retry starts.
    assertNull(viewModel.uiState.value.error)
    assertTrue(viewModel.uiState.value.isLoading)

    gate.complete(Unit)
    assertNull(viewModel.uiState.value.error)
    assertEquals(listings, viewModel.uiState.value.listings)
    assertEquals(2, repository.getAllListingsCalls)
  }

  @Test
  fun loadListings_whenCancelled_reportsNoErrorAndStopsLoading() {
    repository.failure = CancellationException("left the screen")

    val viewModel = BrowseViewModel(repository, currentUid, centre)

    assertNull(viewModel.uiState.value.error)
    assertFalse(viewModel.uiState.value.isLoading)
  }

  @Test
  fun loadListings_clearsASelectedCategoryThatNoLongerExists() {
    val viewModel = BrowseViewModel(repository, currentUid, centre)
    viewModel.selectCategory(ListingCategory.ITEM_ELECTRONICS)
    repository.allListings =
        repository.allListings.filter { it.category == ListingCategory.ITEM_TOOLS }

    viewModel.loadListings()

    assertNull(viewModel.uiState.value.filters.category)
    assertEquals(listOf(listings[0]), viewModel.uiState.value.filteredListings)
  }

  @Test
  fun loadListings_keepsASelectedCategoryThatStillExists() {
    val viewModel = BrowseViewModel(repository, currentUid, centre)
    viewModel.selectCategory(ListingCategory.ITEM_TOOLS)
    viewModel.updateQuery("drill")

    viewModel.loadListings()

    assertEquals(ListingCategory.ITEM_TOOLS, viewModel.uiState.value.filters.category)
    assertEquals(listOf(listings[0]), viewModel.uiState.value.filteredListings)
  }

  /** A listing the signed-in user created, so Browse must hide it. */
  private fun own(category: ListingCategory, title: String, id: String) =
      ItemListing(category, 5.0, title, "", listingId = id, ownerUid = currentUid)

  @Test
  fun loadListings_hidesTheUsersOwnListingsAndShowsOthers() {
    repository.allListings += own(ListingCategory.ITEM_TOOLS, "My saw", "saw")

    val viewModel = BrowseViewModel(repository, currentUid, centre)

    assertEquals(listings, viewModel.uiState.value.listings)
  }

  @Test
  fun loadListings_showsAListingWithoutAnOwner() {
    repository.allListings +=
        ItemListing(ListingCategory.ITEM_BOOKS, 3.0, "Novel", "", listingId = "novel")

    val viewModel = BrowseViewModel(repository, currentUid, centre)

    val novel =
        BrowseListing(
            id = "novel",
            title = "Novel",
            category = ListingCategory.ITEM_BOOKS,
            price = 3.0,
        )
    assertEquals(listings + novel, viewModel.uiState.value.listings)
    assertEquals(
        listOf(
            ListingCategory.ITEM_BOOKS,
            ListingCategory.ITEM_ELECTRONICS,
            ListingCategory.ITEM_TOOLS,
        ),
        viewModel.uiState.value.categories,
    )
  }

  @Test
  fun loadListings_whenEveryListingIsTheUsersOwn_showsNothing() {
    repository.allListings =
        listOf(
            own(ListingCategory.ITEM_TOOLS, "My saw", "saw"),
            own(ListingCategory.ITEM_BOOKS, "My novel", "novel"),
        )

    val viewModel = BrowseViewModel(repository, currentUid, centre)

    val state = viewModel.uiState.value
    assertEquals(emptyList<BrowseListing>(), state.listings)
    assertEquals(emptyList<ListingCategory>(), state.categories)
    assertFalse(state.isLoading)
    assertNull(state.error)
  }

  @Test
  fun loadListings_leavesOutACategoryMadeOnlyOfOwnListings() {
    repository.allListings += own(ListingCategory.ITEM_BOOKS, "My novel", "novel")

    val viewModel = BrowseViewModel(repository, currentUid, centre)

    assertEquals(
        listOf(ListingCategory.ITEM_ELECTRONICS, ListingCategory.ITEM_TOOLS),
        viewModel.uiState.value.categories,
    )
  }

  @Test
  fun loadListings_clearsASelectedCategoryLeftWithOnlyOwnListings() {
    val viewModel = BrowseViewModel(repository, currentUid, centre)
    viewModel.selectCategory(ListingCategory.ITEM_ELECTRONICS)
    // The projector now belongs to the signed-in user.
    repository.allListings =
        listOf(
            repository.allListings[0],
            own(ListingCategory.ITEM_ELECTRONICS, "Mini projector", "projector"),
        )

    viewModel.loadListings()

    val state = viewModel.uiState.value
    assertNull(state.filters.category)
    assertEquals(listOf(ListingCategory.ITEM_TOOLS), state.categories)
    assertEquals(listOf(listings[0]), state.filteredListings)
  }

  @Test
  fun searchAndCategory_stillApplyOnTopOfHidingOwnListings() {
    repository.allListings += own(ListingCategory.ITEM_TOOLS, "My drill", "my-drill")
    val viewModel = BrowseViewModel(repository, currentUid, centre)

    viewModel.selectCategory(ListingCategory.ITEM_TOOLS)
    viewModel.updateQuery("drill")

    assertEquals(listOf(listings[0]), viewModel.uiState.value.filteredListings)
  }

  // ---- Blocked users' listings (#37) ----

  private val blocked = MutableStateFlow<Set<String>>(emptySet())

  /** A listing of "uid-blocked", next to the two of [otherUid]. */
  private fun withAListingOfABlockedUser() {
    repository.allListings +=
        ItemListing(
            ListingCategory.ITEM_TOOLS,
            5.0,
            "Hammer",
            "",
            listingId = "hammer",
            ownerUid = "uid-blocked",
            imagePaths = listOf("listings/hammer/0"),
        )
    repository.images["listings/hammer/0"] = byteArrayOf(4)
  }

  @Test
  fun listingsOfUsersIBlocked_areLeftOut() {
    withAListingOfABlockedUser()
    blocked.value = setOf("uid-blocked")

    val viewModel = BrowseViewModel(repository, currentUid, centre, blocked)

    assertEquals(listings, viewModel.uiState.value.listings)
  }

  @Test
  fun blockingAndUnblocking_hidesAndShowsTheirListingsWithoutReloading() {
    withAListingOfABlockedUser()
    val viewModel = BrowseViewModel(repository, currentUid, centre, blocked)
    assertEquals(3, viewModel.uiState.value.listings.size)
    val loads = repository.getAllListingsCalls

    blocked.value = setOf("uid-blocked")
    assertEquals(listings, viewModel.uiState.value.listings)
    assertFalse("listings/hammer/0" in viewModel.uiState.value.photos)

    blocked.value = emptySet()
    assertEquals(3, viewModel.uiState.value.listings.size)
    // Its photo is downloaded again, as its card is shown again.
    assertTrue("listings/hammer/0" in viewModel.uiState.value.photos)
    assertEquals(loads, repository.getAllListingsCalls)
  }

  @Test
  fun aCategoryOnlyABlockedUserOffered_isUnselected() {
    withAListingOfABlockedUser()
    repository.allListings = repository.allListings.filter { it.ownerUid == "uid-blocked" }
    val viewModel = BrowseViewModel(repository, currentUid, centre, blocked)
    viewModel.selectCategory(ListingCategory.ITEM_TOOLS)

    blocked.value = setOf("uid-blocked")

    assertNull(viewModel.uiState.value.filters.category)
  }

  @Test
  fun blocksThatCantBeRead_hideNobody() {
    withAListingOfABlockedUser()
    val failing = flow<Set<String>> { throw IllegalStateException("offline") }

    val viewModel = BrowseViewModel(repository, currentUid, centre, failing)

    assertEquals(3, viewModel.uiState.value.listings.size)
    assertNull(viewModel.uiState.value.error)
  }

  /** The drill with the photos at [paths], the projector unchanged. */
  private fun drillWithPhotos(vararg paths: String) {
    repository.allListings =
        repository.allListings.map {
          if (it is ItemListing && it.listingId == "drill") it.copy(imagePaths = paths.toList())
          else it
        }
  }

  @Test
  fun toBrowseListing_keepsTheFirstPhotoPath() {
    val listing =
        ItemListing(
            ListingCategory.ITEM_TOOLS,
            8.0,
            "Drill",
            "",
            listingId = "drill",
            imagePaths = listOf("listings/drill/0", "listings/drill/1"),
        )

    assertEquals("listings/drill/0", listing.toBrowseListing()?.photoPath)
    assertNull(priced(8.0).toBrowseListing()?.photoPath)
  }

  @Test
  fun loadListings_downloadsTheFirstPhotoOfEachCard() {
    drillWithPhotos("listings/drill/0", "listings/drill/1")
    repository.images["listings/drill/0"] = byteArrayOf(1, 2, 3)

    val viewModel = BrowseViewModel(repository, currentUid, centre)

    // Only the first photo is downloaded, and nothing for the projector, which has none.
    assertEquals(listOf("listings/drill/0"), repository.loadedImagePaths)
    assertArrayEquals(byteArrayOf(1, 2, 3), viewModel.uiState.value.photos["listings/drill/0"])
  }

  @Test
  fun loadListings_showsTheCardsBeforeTheirPhotosArrive() {
    drillWithPhotos("listings/drill/0")
    val imageGate = CompletableDeferred<Unit>()
    repository.imageGate = imageGate

    val viewModel = BrowseViewModel(repository, currentUid, centre)
    assertEquals(2, viewModel.uiState.value.listings.size)
    assertFalse(viewModel.uiState.value.isLoading)
    assertTrue(viewModel.uiState.value.photos.isEmpty())

    imageGate.complete(Unit)
    assertTrue("listings/drill/0" in viewModel.uiState.value.photos)
  }

  @Test
  fun loadListings_whenAPhotoFails_leavesItMissingWithoutAnError() {
    drillWithPhotos("listings/drill/0")
    repository.imageFailure = UnknownHostException("offline")

    val viewModel = BrowseViewModel(repository, currentUid, centre)

    assertTrue(viewModel.uiState.value.photos.isEmpty())
    assertNull(viewModel.uiState.value.error)
  }

  @Test
  fun loadListings_triesAFailedPhotoAgainOnTheNextLoad() {
    drillWithPhotos("listings/drill/0")
    repository.imageFailure = UnknownHostException("offline")
    val viewModel = BrowseViewModel(repository, currentUid, centre)

    repository.imageFailure = null
    repository.images["listings/drill/0"] = byteArrayOf(7)
    viewModel.loadListings()

    assertArrayEquals(byteArrayOf(7), viewModel.uiState.value.photos["listings/drill/0"])
  }

  @Test
  fun loadListings_dropsThePhotoOfACardThatIsGone() {
    drillWithPhotos("listings/drill/0")
    val viewModel = BrowseViewModel(repository, currentUid, centre)
    assertTrue("listings/drill/0" in viewModel.uiState.value.photos)

    repository.allListings = repository.allListings.filter { it.listingId != "drill" }
    viewModel.loadListings()

    assertTrue(viewModel.uiState.value.photos.isEmpty())
  }

  @Test
  fun loadListings_dropsAPhotoArrivingAfterAReloadRemovedItsCard() {
    drillWithPhotos("listings/drill/0")
    val imageGate = CompletableDeferred<Unit>()
    repository.imageGate = imageGate
    val viewModel = BrowseViewModel(repository, currentUid, centre)

    repository.allListings = repository.allListings.filter { it.listingId != "drill" }
    viewModel.loadListings()
    imageGate.complete(Unit)

    assertTrue(viewModel.uiState.value.photos.isEmpty())
  }

  // ---- One load at a time, and the reload on coming back (#209) ----

  /** Another user's listing titled [id], with a photo at "photos/[id]" unless [photo] is false. */
  private fun others(
      id: String,
      category: ListingCategory = ListingCategory.ITEM_TOOLS,
      photo: Boolean = true,
  ) =
      ItemListing(
          category,
          5.0,
          id,
          "",
          listingId = id,
          ownerUid = otherUid,
          imagePaths = if (photo) listOf("photos/$id") else emptyList(),
      )

  @Test
  fun aLoadWhileOneIsRunning_isIgnored_andTheRunningOnesAnswerIsShown() {
    val gate = CompletableDeferred<Unit>()
    repository.gate = gate
    val viewModel = BrowseViewModel(repository, currentUid, centre)
    // Changed after the running load read it: a second load would show only the drill.
    repository.allListings = repository.allListings.take(1)

    viewModel.refreshListings()
    viewModel.loadListings()
    gate.complete(Unit)

    assertEquals(1, repository.getAllListingsCalls)
    assertEquals(listings, viewModel.uiState.value.listings)
    assertFalse(viewModel.uiState.value.isLoading)
  }

  @Test
  fun aLoadRunsAgainAfterASuccess_aFailure_andACancellation() {
    val viewModel = BrowseViewModel(repository, currentUid, centre)

    repository.failure = UnknownHostException("offline")
    viewModel.refreshListings()
    assertEquals(2, repository.getAllListingsCalls)
    assertEquals(AppError.NETWORK, viewModel.uiState.value.error)
    assertFalse(viewModel.uiState.value.isLoading)

    repository.failure = CancellationException("left the screen")
    viewModel.refreshListings()
    assertEquals(3, repository.getAllListingsCalls)
    assertFalse(viewModel.uiState.value.isLoading)

    repository.failure = null
    viewModel.refreshListings()
    assertEquals(4, repository.getAllListingsCalls)
    assertNull(viewModel.uiState.value.error)
    assertFalse(viewModel.uiState.value.isLoading)
  }

  @Test
  fun refreshListings_showsANewListing_andDropsADeletedAndAPausedOne_withTheirPhotos() {
    val projector = others("projector", ListingCategory.ITEM_ELECTRONICS)
    repository.allListings = listOf(others("drill"), projector, others("saw"))
    val viewModel = BrowseViewModel(repository, currentUid, centre)
    viewModel.selectCategory(ListingCategory.ITEM_ELECTRONICS)
    assertEquals(
        setOf("photos/drill", "photos/projector", "photos/saw"),
        viewModel.uiState.value.photos.keys,
    )

    // While the user was away: the projector paused, the saw deleted, a lamp published.
    repository.allListings =
        listOf(others("drill"), projector.copy(isPaused = true), others("lamp"))
    viewModel.refreshListings()

    val state = viewModel.uiState.value
    assertEquals(listOf("drill", "lamp"), state.listings.map { it.id })
    assertEquals(setOf("photos/drill", "photos/lamp"), state.photos.keys)
    // The projector's category has no listing left, so its filter is cleared.
    assertNull(state.filters.category)
    assertEquals(listOf("drill", "lamp"), viewModel.shownIds())
  }

  @Test
  fun refreshListings_downloadsOnlyTheNewPhotos_andKeepsThoseShown() {
    repository.allListings = listOf(others("drill"))
    repository.images["photos/drill"] = byteArrayOf(1)
    val viewModel = BrowseViewModel(repository, currentUid, centre)
    val drillPhoto = viewModel.uiState.value.photos["photos/drill"]
    repository.loadedImagePaths.clear()

    // An edit put a new photo at the drill's path: a reload on return does not fetch it.
    repository.images["photos/drill"] = byteArrayOf(9)
    repository.images["photos/lamp"] = byteArrayOf(2)
    repository.allListings = listOf(others("drill"), others("lamp"))
    viewModel.refreshListings()

    assertEquals(listOf("photos/lamp"), repository.loadedImagePaths)
    val photos = viewModel.uiState.value.photos
    assertSame(drillPhoto, photos["photos/drill"])
    assertArrayEquals(byteArrayOf(2), photos["photos/lamp"])
  }

  @Test
  fun refreshListings_downloadsAPhotoThatFailedBefore() {
    repository.allListings = listOf(others("drill"), others("lamp", photo = false))
    repository.imageFailure = UnknownHostException("offline")
    val viewModel = BrowseViewModel(repository, currentUid, centre)
    assertTrue(viewModel.uiState.value.photos.isEmpty())
    repository.loadedImagePaths.clear()

    repository.imageFailure = null
    repository.images["photos/drill"] = byteArrayOf(7)
    viewModel.refreshListings()

    assertEquals(listOf("photos/drill"), repository.loadedImagePaths)
    assertArrayEquals(byteArrayOf(7), viewModel.uiState.value.photos["photos/drill"])
  }

  @Test
  fun loadListings_downloadsEveryPhotoAgain_soAnEditedOneShows() {
    repository.allListings = listOf(others("drill"), others("lamp"))
    repository.images["photos/drill"] = byteArrayOf(1)
    val viewModel = BrowseViewModel(repository, currentUid, centre)
    repository.loadedImagePaths.clear()

    // An edit put a new photo at the drill's path: Retry fetches every photo again.
    repository.images["photos/drill"] = byteArrayOf(9)
    viewModel.loadListings()

    assertEquals(setOf("photos/drill", "photos/lamp"), repository.loadedImagePaths.toSet())
    assertArrayEquals(byteArrayOf(9), viewModel.uiState.value.photos["photos/drill"])
  }

  @Test
  fun refreshListings_keepsTheSearchTheTypeTheCategoryAndTheMaxPrice() {
    mixedTypes()
    val viewModel = BrowseViewModel(repository, currentUid, centre)
    viewModel.updateQuery("odd")
    viewModel.applyPanelFilters(ListingType.ITEM, ListingCategory.ITEM_OTHER, 5.0)

    repository.allListings +=
        ItemListing(ListingCategory.ITEM_OTHER, 3.0, "Odd lamp", "", listingId = "odd-lamp")
    viewModel.refreshListings()

    assertEquals(
        BrowseFilters("odd", ListingType.ITEM, ListingCategory.ITEM_OTHER, 5.0),
        viewModel.uiState.value.filters,
    )
    assertEquals(listOf("odd-item", "odd-lamp"), viewModel.shownIds())
  }

  @Test
  fun refreshListings_onFailure_keepsTheListingsAndThePhotos() {
    repository.allListings = listOf(others("drill"), others("lamp"))
    repository.images["photos/drill"] = byteArrayOf(1)
    val viewModel = BrowseViewModel(repository, currentUid, centre)
    val before = viewModel.uiState.value

    repository.failure = UnknownHostException("offline")
    viewModel.refreshListings()

    val state = viewModel.uiState.value
    assertEquals(AppError.NETWORK, state.error)
    assertFalse(state.isLoading)
    assertEquals(listOf("drill", "lamp"), state.listings.map { it.id })
    assertEquals(before.listings, state.listings)
    assertEquals(before.photos, state.photos)
  }

  @Test
  fun refreshListings_whileRunning_keepsTheListingsShown() {
    val viewModel = BrowseViewModel(repository, currentUid, centre)
    val gate = CompletableDeferred<Unit>()
    repository.gate = gate

    viewModel.refreshListings()
    // Loading with listings shown: the screen keeps them instead of its spinner.
    assertTrue(viewModel.uiState.value.isLoading)
    assertEquals(listings, viewModel.uiState.value.listings)

    gate.complete(Unit)
    assertFalse(viewModel.uiState.value.isLoading)
    assertEquals(listings, viewModel.uiState.value.listings)
  }

  /** An item and a service in each "Other" category, plus the drill and a tutoring service. */
  private fun mixedTypes() {
    repository.allListings =
        listOf(
            ItemListing(ListingCategory.ITEM_TOOLS, 8.0, "Drill", "", listingId = "drill"),
            ItemListing(ListingCategory.ITEM_OTHER, 4.0, "Odd item", "", listingId = "odd-item"),
            ServiceListing(ListingCategory.SERVICE_TUTORING, 25.0, "Math", "", listingId = "math"),
            ServiceListing(
                ListingCategory.SERVICE_OTHER,
                9.0,
                "Odd job",
                "",
                listingId = "odd-job",
            ),
        )
  }

  private fun BrowseViewModel.shownIds() = uiState.value.filteredListings.map { it.id }

  @Test
  fun filters_startWithEverythingShown() {
    mixedTypes()
    val viewModel = BrowseViewModel(repository, currentUid, centre)

    assertEquals(BrowseFilters(), viewModel.uiState.value.filters)
    assertEquals(listOf("drill", "odd-item", "math", "odd-job"), viewModel.shownIds())
  }

  @Test
  fun selectType_item_showsOnlyItems() {
    mixedTypes()
    val viewModel = BrowseViewModel(repository, currentUid, centre)

    viewModel.selectType(ListingType.ITEM)

    assertEquals(listOf("drill", "odd-item"), viewModel.shownIds())
  }

  @Test
  fun selectType_service_showsOnlyServices() {
    mixedTypes()
    val viewModel = BrowseViewModel(repository, currentUid, centre)

    viewModel.selectType(ListingType.SERVICE)

    assertEquals(listOf("math", "odd-job"), viewModel.shownIds())
  }

  @Test
  fun selectType_null_showsBothTypesAgain() {
    mixedTypes()
    val viewModel = BrowseViewModel(repository, currentUid, centre)

    viewModel.selectType(ListingType.SERVICE)
    viewModel.selectType(null)

    assertEquals(listOf("drill", "odd-item", "math", "odd-job"), viewModel.shownIds())
  }

  @Test
  fun categories_onlyOfferTheSelectedType() {
    mixedTypes()
    val viewModel = BrowseViewModel(repository, currentUid, centre)

    viewModel.selectType(ListingType.ITEM)
    assertEquals(
        listOf(ListingCategory.ITEM_OTHER, ListingCategory.ITEM_TOOLS),
        viewModel.uiState.value.categories,
    )

    viewModel.selectType(ListingType.SERVICE)
    assertEquals(
        listOf(ListingCategory.SERVICE_OTHER, ListingCategory.SERVICE_TUTORING),
        viewModel.uiState.value.categories,
    )
  }

  @Test
  fun categories_keepBothOthers_itemFirst() {
    mixedTypes()
    val viewModel = BrowseViewModel(repository, currentUid, centre)

    assertEquals(
        listOf(
            ListingCategory.ITEM_OTHER,
            ListingCategory.SERVICE_OTHER,
            ListingCategory.ITEM_TOOLS,
            ListingCategory.SERVICE_TUTORING,
        ),
        viewModel.uiState.value.categories,
    )
  }

  @Test
  fun selectCategory_itemOther_doesNotShowTheOtherServices() {
    mixedTypes()
    val viewModel = BrowseViewModel(repository, currentUid, centre)

    viewModel.selectCategory(ListingCategory.ITEM_OTHER)
    assertEquals(listOf("odd-item"), viewModel.shownIds())

    viewModel.selectCategory(ListingCategory.SERVICE_OTHER)
    assertEquals(listOf("odd-job"), viewModel.shownIds())
  }

  @Test
  fun selectType_clearsACategoryOfTheOtherType() {
    mixedTypes()
    val viewModel = BrowseViewModel(repository, currentUid, centre)
    viewModel.selectCategory(ListingCategory.ITEM_TOOLS)

    viewModel.selectType(ListingType.SERVICE)

    assertNull(viewModel.uiState.value.filters.category)
    assertEquals(listOf("math", "odd-job"), viewModel.shownIds())
  }

  @Test
  fun selectType_keepsACategoryOfTheSameType() {
    mixedTypes()
    val viewModel = BrowseViewModel(repository, currentUid, centre)
    viewModel.selectCategory(ListingCategory.ITEM_TOOLS)

    viewModel.selectType(ListingType.ITEM)

    assertEquals(ListingCategory.ITEM_TOOLS, viewModel.uiState.value.filters.category)
    assertEquals(listOf("drill"), viewModel.shownIds())
  }

  @Test
  fun selectType_all_keepsTheCategory() {
    mixedTypes()
    val viewModel = BrowseViewModel(repository, currentUid, centre)
    viewModel.selectType(ListingType.SERVICE)
    viewModel.selectCategory(ListingCategory.SERVICE_TUTORING)

    viewModel.selectType(null)

    assertEquals(ListingCategory.SERVICE_TUTORING, viewModel.uiState.value.filters.category)
    assertEquals(listOf("math"), viewModel.shownIds())
  }

  @Test
  fun typeCategoryAndQuery_applyTogether() {
    mixedTypes()
    val viewModel = BrowseViewModel(repository, currentUid, centre)

    viewModel.selectType(ListingType.SERVICE)
    viewModel.updateQuery("odd")
    assertEquals(listOf("odd-job"), viewModel.shownIds())

    viewModel.selectCategory(ListingCategory.SERVICE_TUTORING)
    assertEquals(emptyList<String>(), viewModel.shownIds())
  }

  @Test
  fun loadListings_keepsTheSelectedType() {
    mixedTypes()
    val viewModel = BrowseViewModel(repository, currentUid, centre)
    viewModel.selectType(ListingType.SERVICE)

    viewModel.loadListings()

    assertEquals(ListingType.SERVICE, viewModel.uiState.value.filters.type)
    assertEquals(listOf("math", "odd-job"), viewModel.shownIds())
  }

  @Test
  fun setMaxPrice_comparesEachListingsOwnPrice() {
    repository.allListings =
        listOf(
            ItemListing(ListingCategory.ITEM_TOOLS, 30.0, "Drill", "", listingId = "drill"),
            ServiceListing(ListingCategory.SERVICE_TUTORING, 25.0, "Math", "", listingId = "math"),
        )
    val viewModel = BrowseViewModel(repository, currentUid, centre)

    // CHF 30 a day for the drill and CHF 25 an hour for tutoring are both at or below 30.
    viewModel.setMaxPrice(30.0)
    assertEquals(listOf("drill", "math"), viewModel.shownIds())

    viewModel.setMaxPrice(25.0)
    assertEquals(listOf("math"), viewModel.shownIds())
  }

  @Test
  fun setMaxPrice_showsOnlyListingsAtOrBelowIt() {
    mixedTypes()
    val viewModel = BrowseViewModel(repository, currentUid, centre)

    viewModel.setMaxPrice(9.0)

    // The odd job costs exactly 9 and stays; the 25 CHF tutoring goes.
    assertEquals(listOf("drill", "odd-item", "odd-job"), viewModel.shownIds())
  }

  @Test
  fun setMaxPrice_null_showsEveryPriceAgain() {
    mixedTypes()
    val viewModel = BrowseViewModel(repository, currentUid, centre)

    viewModel.setMaxPrice(5.0)
    viewModel.setMaxPrice(null)

    assertNull(viewModel.uiState.value.filters.maxPrice)
    assertEquals(listOf("drill", "odd-item", "math", "odd-job"), viewModel.shownIds())
  }

  @Test
  fun maxPrice_appliesTogetherWithQueryTypeAndCategory() {
    mixedTypes()
    val viewModel = BrowseViewModel(repository, currentUid, centre)

    viewModel.setMaxPrice(10.0)
    viewModel.selectType(ListingType.SERVICE)
    assertEquals(listOf("odd-job"), viewModel.shownIds())

    viewModel.selectType(ListingType.ITEM)
    viewModel.updateQuery("odd")
    assertEquals(listOf("odd-item"), viewModel.shownIds())

    viewModel.selectCategory(ListingCategory.ITEM_TOOLS)
    assertEquals(emptyList<String>(), viewModel.shownIds())
  }

  @Test
  fun loadListings_keepsTheMaxPrice() {
    mixedTypes()
    val viewModel = BrowseViewModel(repository, currentUid, centre)
    viewModel.setMaxPrice(5.0)

    viewModel.loadListings()

    assertEquals(5.0, viewModel.uiState.value.filters.maxPrice)
    assertEquals(listOf("odd-item"), viewModel.shownIds())
  }

  @Test
  fun panelFilterCount_countsTheTypeTheCategoryAndTheMaxPrice_notTheSearch() {
    mixedTypes()
    val viewModel = BrowseViewModel(repository, currentUid, centre)
    viewModel.updateQuery("odd")
    assertEquals(0, viewModel.uiState.value.filters.panelFilterCount)

    viewModel.selectType(ListingType.ITEM)
    assertEquals(1, viewModel.uiState.value.filters.panelFilterCount)
    viewModel.selectCategory(ListingCategory.ITEM_OTHER)
    assertEquals(2, viewModel.uiState.value.filters.panelFilterCount)
    viewModel.setMaxPrice(5.0)

    assertEquals(3, viewModel.uiState.value.filters.panelFilterCount)
  }

  @Test
  fun applyPanelFilters_setsTheTypeCategoryAndMaxPrice_andKeepsTheSearch() {
    mixedTypes()
    val viewModel = BrowseViewModel(repository, currentUid, centre)
    viewModel.updateQuery("odd")

    viewModel.applyPanelFilters(ListingType.SERVICE, ListingCategory.SERVICE_OTHER, 10.0)

    assertEquals(
        BrowseFilters("odd", ListingType.SERVICE, ListingCategory.SERVICE_OTHER, 10.0),
        viewModel.uiState.value.filters,
    )
    assertEquals(listOf("odd-job"), viewModel.shownIds())
  }

  @Test
  fun applyPanelFilters_dropsACategoryOfTheOtherType() {
    mixedTypes()
    val viewModel = BrowseViewModel(repository, currentUid, centre)

    viewModel.applyPanelFilters(ListingType.ITEM, ListingCategory.SERVICE_TUTORING, null)

    assertNull(viewModel.uiState.value.filters.category)
    assertEquals(listOf("drill", "odd-item"), viewModel.shownIds())
  }

  @Test
  fun applyPanelFilters_withNothing_showsEveryListingForTheSearch() {
    mixedTypes()
    val viewModel = BrowseViewModel(repository, currentUid, centre)
    viewModel.updateQuery("odd")
    viewModel.applyPanelFilters(ListingType.ITEM, ListingCategory.ITEM_OTHER, 5.0)

    viewModel.applyPanelFilters(null, null, null)

    assertEquals(BrowseFilters(query = "odd"), viewModel.uiState.value.filters)
    assertEquals(listOf("odd-item", "odd-job"), viewModel.shownIds())
  }

  @Test
  fun categoriesOf_offersTheCategoriesOfATypeBeforeItIsApplied() {
    mixedTypes()
    val state = BrowseViewModel(repository, currentUid, centre).uiState.value

    assertEquals(
        listOf(ListingCategory.SERVICE_OTHER, ListingCategory.SERVICE_TUTORING),
        state.categoriesOf(ListingType.SERVICE),
    )
    assertEquals(state.categories, state.categoriesOf(null))
  }

  @Test
  fun isEmptyBecauseOfFilters_onlyWhenTheFiltersHideEveryListing() {
    mixedTypes()
    val viewModel = BrowseViewModel(repository, currentUid, centre)
    assertFalse(viewModel.uiState.value.isEmptyBecauseOfFilters)

    viewModel.setMaxPrice(1.0)
    assertTrue(viewModel.uiState.value.isEmptyBecauseOfFilters)

    // Without any listing there is nothing for the filters to hide.
    assertFalse(BrowseUiState(filters = BrowseFilters(maxPrice = 1.0)).isEmptyBecauseOfFilters)
  }

  @Test
  fun clearFilters_turnsEveryFilterOff() {
    mixedTypes()
    val viewModel = BrowseViewModel(repository, currentUid, centre)
    viewModel.updateQuery("odd")
    viewModel.selectType(ListingType.SERVICE)
    viewModel.selectCategory(ListingCategory.SERVICE_OTHER)
    viewModel.setMaxPrice(1.0)

    viewModel.clearFilters()

    assertEquals(BrowseFilters(), viewModel.uiState.value.filters)
    assertEquals(listOf("drill", "odd-item", "math", "odd-job"), viewModel.shownIds())
  }

  // ---- Reload when back online (#690) ----

  private val isOnline = MutableStateFlow(true)

  private fun browse() = BrowseViewModel(repository, currentUid, centre, isOnline = isOnline)

  /** Follows the connection as the Browse destination does while it is shown, until cancelled. */
  private fun TestScope.whileShown(viewModel: BrowseViewModel) =
      backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
        viewModel.reloadWhenBackOnline()
      }

  @Test
  fun backOnline_showsTheListingsChangedWhileTheResumeReloadAnsweredFromTheCache() = runTest {
    val projector = others("projector", ListingCategory.ITEM_ELECTRONICS)
    repository.allListings = listOf(others("drill"), projector, others("saw"))
    isOnline.value = false
    val viewModel = browse()
    whileShown(viewModel)

    // Back to Browse offline: the resume reload answers with what the cache still has.
    viewModel.refreshListings()
    assertEquals(listOf("drill", "projector", "saw"), viewModel.shownIds())
    // Meanwhile on the server: the projector paused, the saw deleted, a lamp published.
    repository.allListings =
        listOf(others("drill"), projector.copy(isPaused = true), others("lamp"))
    assertEquals(2, repository.getAllListingsCalls)

    isOnline.value = true

    assertEquals(3, repository.getAllListingsCalls)
    assertEquals(listOf("drill", "lamp"), viewModel.shownIds())
    assertFalse(viewModel.uiState.value.isLoading)
    assertNull(viewModel.uiState.value.error)
  }

  @Test
  fun goingOffline_doesNotReload_andKeepsTheListingsShown() = runTest {
    val viewModel = browse()
    whileShown(viewModel)

    isOnline.value = false

    assertEquals(1, repository.getAllListingsCalls)
    assertEquals(listings, viewModel.uiState.value.listings)
    assertNull(viewModel.uiState.value.error)
    assertFalse(viewModel.uiState.value.isLoading)
  }

  @Test
  fun backOnlineDuringALoad_runsOneMoreLoadAfterIt_whoseAnswerIsShown() = runTest {
    isOnline.value = false
    val viewModel = browse()
    whileShown(viewModel)
    val gate = CompletableDeferred<Unit>()
    repository.gate = gate
    viewModel.refreshListings()
    // Changed after the running load read it: only the queued load sees it.
    repository.allListings = repository.allListings.take(1)

    isOnline.value = true
    assertEquals(2, repository.getAllListingsCalls)
    assertTrue(viewModel.uiState.value.isLoading)

    gate.complete(Unit)

    assertEquals(3, repository.getAllListingsCalls)
    assertEquals(listOf(listings[0]), viewModel.uiState.value.listings)
    assertFalse(viewModel.uiState.value.isLoading)
  }

  @Test
  fun severalReconnectsDuringALoad_queueASingleLoad_andTheNextReconnectReloadsAgain() = runTest {
    isOnline.value = false
    val viewModel = browse()
    whileShown(viewModel)
    val gate = CompletableDeferred<Unit>()
    repository.gate = gate
    viewModel.refreshListings()

    repeat(3) {
      isOnline.value = true
      isOnline.value = false
    }
    gate.complete(Unit)
    assertEquals(3, repository.getAllListingsCalls)

    isOnline.value = true
    assertEquals(4, repository.getAllListingsCalls)
  }

  @Test
  fun backOnline_whenTheReloadFails_keepsTheListingsAndShowsTheError() = runTest {
    isOnline.value = false
    val viewModel = browse()
    whileShown(viewModel)
    // The server still can't be reached.
    repository.failure = UnknownHostException("offline")

    isOnline.value = true

    val state = viewModel.uiState.value
    assertEquals(2, repository.getAllListingsCalls)
    assertEquals(AppError.NETWORK, state.error)
    assertEquals(listings, state.listings)
    assertFalse(state.isLoading)
  }

  @Test
  fun backOnline_onceBrowseIsNoLongerShown_doesNotReload() = runTest {
    val viewModel = browse()
    val shown = whileShown(viewModel)

    shown.cancel()
    isOnline.value = false
    isOnline.value = true

    assertEquals(1, repository.getAllListingsCalls)
  }

  @Test
  fun backOnline_downloadsOnlyThePhotosNotShownYet() = runTest {
    repository.allListings = listOf(others("drill"))
    repository.images["photos/drill"] = byteArrayOf(1)
    val viewModel = browse()
    whileShown(viewModel)
    val drillPhoto = viewModel.uiState.value.photos["photos/drill"]

    // Offline, the resume reload shows a lamp from the cache, but its photo can't download.
    isOnline.value = false
    repository.allListings = listOf(others("drill"), others("lamp"))
    repository.imageFailure = UnknownHostException("offline")
    viewModel.refreshListings()
    assertEquals(setOf("photos/drill"), viewModel.uiState.value.photos.keys)
    repository.loadedImagePaths.clear()

    repository.imageFailure = null
    repository.images["photos/lamp"] = byteArrayOf(2)
    isOnline.value = true

    assertEquals(listOf("photos/lamp"), repository.loadedImagePaths)
    val photos = viewModel.uiState.value.photos
    assertSame(drillPhoto, photos["photos/drill"])
    assertArrayEquals(byteArrayOf(2), photos["photos/lamp"])
  }

  @Test
  fun reloadWhenBackOnline_reloadsThenReturns_whenTheOnlineStateEnds() = runTest {
    val viewModel = BrowseViewModel(repository, currentUid, centre, isOnline = flowOf(false, true))

    // Returns, instead of waiting for a change, once the flow has no more values.
    viewModel.reloadWhenBackOnline()

    assertEquals(2, repository.getAllListingsCalls)
    assertFalse(viewModel.uiState.value.isLoading)
  }

  @Test
  fun aLoadQueuedByAReconnect_doesNotRunOnceTheViewModelIsCleared() = runTest {
    isOnline.value = false
    val viewModel = browse()
    val store = ViewModelStore()
    store.put("browse", viewModel)
    whileShown(viewModel)
    val gate = CompletableDeferred<Unit>()
    repository.gate = gate
    viewModel.refreshListings()
    isOnline.value = true

    store.clear()
    gate.complete(Unit)

    assertEquals(2, repository.getAllListingsCalls)
    assertFalse(viewModel.uiState.value.isLoading)
  }
}
