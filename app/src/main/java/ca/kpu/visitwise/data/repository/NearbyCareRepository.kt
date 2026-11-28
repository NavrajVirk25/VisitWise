package ca.kpu.visitwise.data.repository

import ca.kpu.visitwise.data.remote.GeoPoint
import ca.kpu.visitwise.data.remote.MedicalPlace
import ca.kpu.visitwise.data.remote.NetworkError
import ca.kpu.visitwise.data.remote.OverpassApi
import ca.kpu.visitwise.data.remote.OverpassBusyException
import ca.kpu.visitwise.data.remote.nearbyCareQuery
import ca.kpu.visitwise.data.remote.networkErrorFor
import ca.kpu.visitwise.data.remote.parseMedicalPlaces
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

/** A place and how far it is from the patient, in a straight line. */
data class NearbyPlace(val place: MedicalPlace, val distanceMetres: Double)

/** The outcome of looking for care near the patient. */
sealed interface NearbyCareResult {
    /** Places to show, nearest first. */
    data class Found(val places: List<NearbyPlace>) : NearbyCareResult

    /** OpenStreetMap has no hospital, clinic or doctor's office within [SEARCH_RADIUS_METRES]. */
    data object NothingFound : NearbyCareResult

    /** Overpass could not be reached. */
    data class Failed(val error: NetworkError) : NearbyCareResult
}

/**
 * The one place ViewModels go for hospitals, clinics and doctors' offices near the patient,
 * from OpenStreetMap through the Overpass API.
 *
 * Only a rounded location is sent (to about 100 m), never anything else about the patient.
 * Distances are worked out on the phone from the exact location.
 *
 * @param servers Overpass servers in the order to ask them: the main one, then mirrors. The
 * free public servers are often too busy, so when one turns the search away or is too slow the
 * next is asked, after [retryDelayMillis].
 */
class NearbyCareRepository(
    private val servers: List<OverpassApi>,
    private val retryDelayMillis: Long = RETRY_DELAY_MILLIS,
) {

    init {
        require(servers.isNotEmpty()) { "At least one Overpass server is needed" }
    }

    /** Places within [SEARCH_RADIUS_METRES] of [here], nearest first, at most [MAX_PLACES]. */
    suspend fun findNear(here: GeoPoint): NearbyCareResult {
        val query = nearbyCareQuery(rounded(here), SEARCH_RADIUS_METRES)
        var lastError = NetworkError.UNEXPECTED
        servers.forEachIndexed { index, server ->
            if (index > 0) delay(retryDelayMillis)
            try {
                return resultFor(here, parseMedicalPlaces(server.query(query).string()))
            } catch (e: CancellationException) {
                throw e
            } catch (e: OverpassBusyException) {
                lastError = NetworkError.SERVICE_DOWN
            } catch (e: Exception) {
                lastError = networkErrorFor(e)
            }
        }
        return NearbyCareResult.Failed(lastError)
    }

    private fun resultFor(here: GeoPoint, places: List<MedicalPlace>): NearbyCareResult {
        if (places.isEmpty()) return NearbyCareResult.NothingFound
        val nearest = places
            .map { NearbyPlace(it, distanceMetres(here, it.location)) }
            .sortedBy { it.distanceMetres }
            .take(MAX_PLACES)
        return NearbyCareResult.Found(nearest)
    }

    companion object {
        /** The pause before asking the next server, so a busy one is not hit again at once. */
        const val RETRY_DELAY_MILLIS = 2_000L

        /** How far around the patient to look: a short drive or bus ride. */
        const val SEARCH_RADIUS_METRES = 5_000

        /** The most places listed; a city centre can have hundreds of doctors' offices. */
        const val MAX_PLACES = 50

        /**
         * Decimal places kept when sending the location: 3 is about 100 m, close enough to
         * find places within 5 km without pinpointing the patient's home.
         */
        private const val SENT_DECIMALS = 3

        /** [point] rounded to [SENT_DECIMALS] decimal places. */
        fun rounded(point: GeoPoint): GeoPoint {
            val scale = 10.0.pow(SENT_DECIMALS)
            fun round(degrees: Double) = (degrees * scale).roundToLong() / scale
            return GeoPoint(round(point.latitude), round(point.longitude))
        }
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
