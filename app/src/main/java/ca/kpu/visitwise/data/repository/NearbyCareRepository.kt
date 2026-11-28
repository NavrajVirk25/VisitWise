package ca.kpu.visitwise.data.repository

import ca.kpu.visitwise.data.places.GeoPoint
import ca.kpu.visitwise.data.places.MedicalPlace
import ca.kpu.visitwise.data.places.parseMedicalPlaces
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** A place and how far it is from the patient, in a straight line. */
data class NearbyPlace(val place: MedicalPlace, val distanceMetres: Double)

/** The outcome of looking for care near the patient. */
sealed interface NearbyCareResult {
    /** Places to show, nearest first. */
    data class Found(val places: List<NearbyPlace>) : NearbyCareResult

    /** The bundled list has no places. */
    data object NothingFound : NearbyCareResult
}

/**
 * The one place ViewModels go for hospitals, clinics and doctors' offices near the patient.
 *
 * The places in Surrey, BC come with the app (see tools/build_surrey_care.py). Searching
 * OpenStreetMap live from the phone was too slow and often failed, because the free public
 * servers are frequently overloaded. With the list on the phone the search is instant, works
 * offline, and the patient's location never leaves the phone.
 *
 * @param readPlacesJson Reads the bundled list; tests pass their own.
 */
class NearbyCareRepository(private val readPlacesJson: suspend () -> String) {

    /** The bundled places, read once on first use. */
    private var places: List<MedicalPlace>? = null
    private val loading = Mutex()

    /** Every bundled place, nearest to [here] first. */
    suspend fun findNear(here: GeoPoint): NearbyCareResult {
        val all = allPlaces()
        if (all.isEmpty()) return NearbyCareResult.NothingFound
        return NearbyCareResult.Found(
            all.map { NearbyPlace(it, distanceMetres(here, it.location)) }.sortedBy { it.distanceMetres },
        )
    }

    private suspend fun allPlaces(): List<MedicalPlace> = loading.withLock {
        places ?: parseMedicalPlaces(readPlacesJson()).also { places = it }
    }
}

/** The mean radius of the Earth. */
private const val EARTH_RADIUS_METRES = 6_371_000.0

/**
 * The straight-line ("as the crow flies") distance between [from] and [to], by the haversine
 * formula. Off by well under 1% at these distances, which is plenty for sorting a list.
 */
fun distanceMetres(from: GeoPoint, to: GeoPoint): Double {
    val lat1 = Math.toRadians(from.latitude)
    val lat2 = Math.toRadians(to.latitude)
    val dLat = lat2 - lat1
    val dLon = Math.toRadians(to.longitude - from.longitude)
    val h = sin(dLat / 2).pow(2) + cos(lat1) * cos(lat2) * sin(dLon / 2).pow(2)
    return 2 * EARTH_RADIUS_METRES * asin(sqrt(h.coerceIn(0.0, 1.0)))
}
