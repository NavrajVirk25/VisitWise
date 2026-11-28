package ca.kpu.visitwise.nearby

import ca.kpu.visitwise.core.MainDispatcherRule
import ca.kpu.visitwise.data.remote.FakeOverpassApi
import ca.kpu.visitwise.data.remote.GeoPoint
import ca.kpu.visitwise.data.remote.NetworkError
import ca.kpu.visitwise.data.remote.overpassNodes
import ca.kpu.visitwise.data.repository.NearbyCareRepository
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.net.SocketTimeoutException

/** Checks the Find care nearby screen from opening to picking a place. */
class NearbyCareViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val location = FakeLocationSource()
    private val overpass = FakeOverpassApi()
    private val viewModel =
        NearbyCareViewModel(location, NearbyCareRepository(listOf(overpass), retryDelayMillis = 0))

    private val here = GeoPoint(49.132, -122.871)

    @Test
    fun startsWithoutAsking() {
        assertEquals(NearbyStatus.NotStarted, viewModel.uiState.value.status)
        assertTrue(overpass.asked.isEmpty())
    }

    @Test
    fun found_listsPlacesNearestFirst_andRemembersWhereThePhoneIs() {
        location.answer.complete(here)
        overpass.json = overpassNodes(Triple("Far", 49.150, -122.871), Triple("Near", 49.133, -122.871))

        viewModel.findNearby()

        val state = viewModel.uiState.value
        assertEquals(listOf("Near", "Far"), state.places.map { it.place.name })
        assertEquals(here, state.here)
    }

    @Test
    fun whileLocating_isBusy_thenSearches() {
        viewModel.findNearby()
        assertEquals(NearbyStatus.Locating, viewModel.uiState.value.status)
        assertTrue(viewModel.uiState.value.isBusy)

        location.answer.complete(here)

        assertEquals(NearbyStatus.NothingFound, viewModel.uiState.value.status)
        assertEquals(1, overpass.asked.size)
    }

    @Test
    fun locationTurnedOff_saysSo_withoutSearching() {
        location.isOn = false

        viewModel.findNearby()

        assertEquals(NearbyStatus.LocationOff, viewModel.uiState.value.status)
        assertTrue(overpass.asked.isEmpty())
    }

    @Test
    fun noLocation_isUnavailable() {
        location.answer.complete(null)

        viewModel.findNearby()

        assertEquals(NearbyStatus.LocationUnavailable, viewModel.uiState.value.status)
        assertTrue(overpass.asked.isEmpty())
    }

    @Test
    fun offline_showsWhy_andTryAgainSearchesAgain() {
        location.answer.complete(here)
        overpass.failure = SocketTimeoutException()
        viewModel.findNearby()
        assertEquals(NearbyStatus.Failed(NetworkError.TIMEOUT), viewModel.uiState.value.status)

        overpass.failure = null
        overpass.json = overpassNodes(Triple("Clinic", 49.133, -122.871))
        viewModel.findNearby()

        assertEquals(listOf("Clinic"), viewModel.uiState.value.places.map { it.place.name })
    }

    @Test
    fun permissionNeeded_stopsALocationInProgress() {
        viewModel.findNearby()

        viewModel.onPermissionNeeded()
        location.answer.complete(here)

        assertEquals(NearbyStatus.NeedsPermission, viewModel.uiState.value.status)
        assertTrue(overpass.asked.isEmpty())
    }

    @Test
    fun select_picksAListedPlace_andIgnoresUnknownOnes() {
        location.answer.complete(here)
        overpass.json = overpassNodes(Triple("Clinic", 49.133, -122.871))
        viewModel.findNearby()

        viewModel.select("node/1")
        assertEquals("node/1", viewModel.uiState.value.selectedPlaceId)

        viewModel.select("node/999")
        assertEquals("node/1", viewModel.uiState.value.selectedPlaceId)

        viewModel.select(null)
        assertNull(viewModel.uiState.value.selectedPlaceId)
    }

    @Test
    fun newSearch_clearsTheSelection() {
        location.answer.complete(here)
        overpass.json = overpassNodes(Triple("Clinic", 49.133, -122.871))
        viewModel.findNearby()
        viewModel.select("node/1")

        viewModel.findNearby()

        assertNull(viewModel.uiState.value.selectedPlaceId)
    }
}

/**
 * Stand-in for the phone's location. [currentLocation] waits until the test completes
 * [answer], so a test can look at the screen while the location is still being found.
 */
class FakeLocationSource : LocationSource {
    var isOn = true
    val answer = CompletableDeferred<GeoPoint?>()

    override fun isLocationOn(): Boolean = isOn

    override suspend fun currentLocation(): GeoPoint? = answer.await()
}
