package ca.kpu.visitwise.data.repository

import ca.kpu.visitwise.data.places.GeoPoint
import ca.kpu.visitwise.data.places.placesJson
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** Checks the search for care near the patient in the bundled list. */
class NearbyCareRepositoryTest {

    /** Near KPU Surrey. */
    private val here = GeoPoint(49.132_456, -122.871_234)

    private var json = placesJson()
    private var reads = 0
    private val repository = NearbyCareRepository {
        reads++
        json
    }

    @Test
    fun places_areSortedNearestFirst_withTheirDistance() = runTest {
        json = placesJson(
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
    fun everyPlace_isListed() = runTest {
        // Surrey has well over a hundred; none is cut off.
        val many = (1..150).map { Triple("Clinic $it", 49.1325 + it / 10_000.0, -122.871) }
        json = placesJson(*many.toTypedArray())

        val found = repository.findNear(here) as NearbyCareResult.Found

        assertEquals(150, found.places.size)
    }

    @Test
    fun theList_isReadOnce() = runTest {
        json = placesJson(Triple("Clinic", 49.133, -122.871))

        repository.findNear(here)
        repository.findNear(GeoPoint(49.2, -122.8))

        assertEquals(1, reads)
    }

    @Test
    fun noPlaces_isNothingFound() = runTest {
        assertEquals(NearbyCareResult.NothingFound, repository.findNear(here))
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
