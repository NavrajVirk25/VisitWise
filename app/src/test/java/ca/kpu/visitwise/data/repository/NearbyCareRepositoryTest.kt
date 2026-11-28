package ca.kpu.visitwise.data.repository

import ca.kpu.visitwise.data.remote.FakeOverpassApi
import ca.kpu.visitwise.data.remote.GeoPoint
import ca.kpu.visitwise.data.remote.NetworkError
import ca.kpu.visitwise.data.remote.overpassNodes
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import okhttp3.ResponseBody.Companion.toResponseBody
import retrofit2.HttpException
import retrofit2.Response
import java.net.UnknownHostException

/** Checks the search for care near the patient. */
class NearbyCareRepositoryTest {

    private val api = FakeOverpassApi()
    private val mirror = FakeOverpassApi()
    private val repository = NearbyCareRepository(listOf(api, mirror), retryDelayMillis = 0)

    /** Near KPU Surrey. */
    private val here = GeoPoint(49.132_456, -122.871_234)

    @Test
    fun places_areSortedNearestFirst_withTheirDistance() = runTest {
        api.json = overpassNodes(
            Triple("Far", 49.160, -122.871),
            Triple("Near", 49.133, -122.871),
            Triple("Middle", 49.140, -122.871),
        )

        val found = repository.findNear(here) as NearbyCareResult.Found

        assertEquals(listOf("Near", "Middle", "Far"), found.places.map { it.place.name })
        // About 60 m north and 17 m east.
        assertEquals(63.0, found.places.first().distanceMetres, 3.0)
    }

    @Test
    fun onlyARoundedLocation_isSent() = runTest {
        repository.findNear(here)

        val query = api.asked.single()
        assertTrue(query, query.contains("49.13200,-122.87100"))
        assertFalse(query, query.contains("49.132456"))
    }

    @Test
    fun atMost50Places_areKept() = runTest {
        // All north of here, each farther than the one before.
        val many = (1..80).map { Triple("Clinic $it", 49.1325 + it / 10_000.0, -122.871) }
        api.json = overpassNodes(*many.toTypedArray())

        val found = repository.findNear(here) as NearbyCareResult.Found

        assertEquals(NearbyCareRepository.MAX_PLACES, found.places.size)
        assertEquals("Clinic 1", found.places.first().place.name)
    }

    @Test
    fun noPlaces_isNothingFound() = runTest {
        assertEquals(NearbyCareResult.NothingFound, repository.findNear(here))
    }

    @Test
    fun offline_isFailedWithTheReason_afterTryingEveryServer() = runTest {
        api.failure = UnknownHostException()
        mirror.failure = UnknownHostException()

        assertEquals(NearbyCareResult.Failed(NetworkError.NO_CONNECTION), repository.findNear(here))
        assertEquals(1, mirror.asked.size)
    }

    @Test
    fun busyMainServer_asksTheMirror() = runTest {
        api.failure = HttpException(Response.error<Any>(502, "".toResponseBody()))
        mirror.json = overpassNodes(Triple("Clinic", 49.133, -122.871))

        val found = repository.findNear(here) as NearbyCareResult.Found

        assertEquals(listOf("Clinic"), found.places.map { it.place.name })
        assertEquals(api.asked, mirror.asked)
    }

    @Test
    fun workingMainServer_leavesTheMirrorAlone() = runTest {
        repository.findNear(here)

        assertTrue(mirror.asked.isEmpty())
    }

    @Test
    fun busyRemark_isServiceDown_notNothingFound() = runTest {
        // Overpass can answer 200 with no places and a remark saying the search did not run.
        val busy = """{"elements":[],"remark":"runtime error: Query timed out in \"query\" at line 3"}"""
        api.json = busy
        mirror.json = busy

        assertEquals(NearbyCareResult.Failed(NetworkError.SERVICE_DOWN), repository.findNear(here))
    }

    @Test
    fun distance_matchesAKnownOne() {
        // Vancouver City Hall to Surrey City Hall: about 7.7 km south and 19.2 km east, so
        // about 20.7 km in a straight line.
        val vancouver = GeoPoint(49.2609, -123.1139)
        val surrey = GeoPoint(49.1913, -122.8490)

        assertEquals(20_700.0, distanceMetres(vancouver, surrey), 200.0)
        assertEquals(0.0, distanceMetres(surrey, surrey), 0.001)
    }
}
