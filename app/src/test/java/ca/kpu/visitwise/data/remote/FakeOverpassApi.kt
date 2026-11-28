package ca.kpu.visitwise.data.remote

import okhttp3.ResponseBody
import okhttp3.ResponseBody.Companion.toResponseBody

/**
 * Stand-in for the Overpass API. Answers every query with [json], or throws [failure] when it
 * is set, and records the queries asked.
 */
class FakeOverpassApi : OverpassApi {
    var json = """{"elements":[]}"""
    var failure: Exception? = null
    val asked = mutableListOf<String>()

    override suspend fun query(query: String): ResponseBody {
        asked += query
        failure?.let { throw it }
        return json.toResponseBody()
    }
}

/** An Overpass answer holding one node per entry of [places]: name, latitude, longitude. */
fun overpassNodes(vararg places: Triple<String, Double, Double>): String =
    places.withIndex().joinToString(",", prefix = """{"elements":[""", postfix = "]}") { (index, place) ->
        val (name, lat, lon) = place
        """{"type":"node","id":${index + 1},"lat":$lat,"lon":$lon,"tags":{"amenity":"clinic","name":"$name"}}"""
    }
