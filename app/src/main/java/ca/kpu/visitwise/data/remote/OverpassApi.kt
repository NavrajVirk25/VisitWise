package ca.kpu.visitwise.data.remote

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull
import okhttp3.ResponseBody
import retrofit2.http.Field
import retrofit2.http.FormUrlEncoded
import retrofit2.http.Headers
import retrofit2.http.POST
import java.util.Locale

/**
 * OpenStreetMap's Overpass API, which searches the map's data: here, for hospitals, clinics and
 * doctors' offices around a point. Free and without an API key.
 */
interface OverpassApi {

    /**
     * Runs an Overpass [query] (see [nearbyCareQuery]) and returns its JSON answer.
     *
     * Overpass asks apps to name themselves instead of sending a library's default User-Agent.
     */
    @FormUrlEncoded
    @POST("interpreter")
    @Headers("User-Agent: $USER_AGENT")
    suspend fun query(@Field("data") query: String): ResponseBody

    companion object {
        /** The main Overpass server, run by the Overpass project. */
        const val BASE_URL = "https://overpass-api.de/api/"

        /**
         * A public mirror with the same data, asked when the main server is busy. The main one
         * often turns requests away at busy times of day.
         */
        const val MIRROR_BASE_URL = "https://overpass.kumi.systems/api/"

        /** Names the app only; nothing about the phone or the patient. */
        private const val USER_AGENT = "VisitWise/1.0 (Android)"
    }
}

/** A point on the map, in degrees. */
data class GeoPoint(val latitude: Double, val longitude: Double)

/** The kinds of place the Find care nearby screen lists, most capable first. */
enum class CareKind {
    /** A hospital. */
    HOSPITAL,

    /** A clinic or health centre, including walk-in clinics. */
    CLINIC,

    /** A doctor's office. */
    DOCTOR,
}

/**
 * One hospital, clinic or doctor's office from OpenStreetMap.
 *
 * @property id OpenStreetMap's ID, such as "node/123"; unique among the places in one answer.
 * @property address Street address, or null when the map has none.
 * @property phone The first phone number, or null when the map has none.
 * @property openingHours As written on OpenStreetMap, for example "Mo-Fr 08:00-17:00".
 * @property hasEmergency True when the map says it has an emergency department.
 */
data class MedicalPlace(
    val id: String,
    val name: String,
    val kind: CareKind,
    val location: GeoPoint,
    val address: String? = null,
    val phone: String? = null,
    val openingHours: String? = null,
    val hasEmergency: Boolean = false,
)

/**
 * An Overpass query for hospitals, clinics and doctors' offices within [radiusMetres] of
 * [centre]. Places drawn as an outline (a building) are answered with their centre point.
 *
 * Numbers are written with Locale.ROOT, so a phone set to French still sends "49.1" rather than
 * "49,1", which Overpass would reject.
 */
fun nearbyCareQuery(centre: GeoPoint, radiusMetres: Int): String {
    val around = String.format(Locale.ROOT, "around:%d,%.5f,%.5f", radiusMetres, centre.latitude, centre.longitude)
    return """
        [out:json][timeout:$QUERY_TIMEOUT_SECONDS];
        (
          nwr["amenity"~"^(hospital|clinic|doctors)$"]($around);
          nwr["healthcare"~"^(hospital|clinic|centre|doctor)$"]($around);
        );
        out center tags;
    """.trimIndent()
}

/**
 * How long Overpass may spend running the query before it gives up. A busy server may also keep
 * it waiting in a queue first, so the app waits longer than this for an answer.
 */
const val QUERY_TIMEOUT_SECONDS = 25

/**
 * Overpass answered, but could not run the search: it was too busy or ran out of time. It says
 * so in a "remark" instead of an HTTP error, so without this the patient would be told nothing
 * is nearby.
 */
class OverpassBusyException(remark: String) : Exception(remark)

/**
 * Reads an Overpass answer into places. Places without a name are left out, since the patient
 * could not tell them apart, and so are places that are closed for good.
 *
 * @throws OverpassBusyException when Overpass reports that the search did not run to the end.
 */
fun parseMedicalPlaces(json: String): List<MedicalPlace> {
    val answer = Json.parseToJsonElement(json) as? JsonObject ?: return emptyList()
    val remark = (answer["remark"] as? JsonPrimitive)?.contentOrNull
    if (remark != null && "error" in remark) throw OverpassBusyException(remark)
    val elements = answer["elements"] as? JsonArray ?: return emptyList()
    return elements.filterIsInstance<JsonObject>().mapNotNull(::toMedicalPlace).distinctBy { it.id }
}

private fun toMedicalPlace(element: JsonObject): MedicalPlace? {
    val tags = element["tags"] as? JsonObject ?: return null
    fun tag(key: String): String? = (tags[key] as? JsonPrimitive)?.contentOrNull?.trim()?.ifEmpty { null }

    if (tag("disused:amenity") != null || tag("opening_hours") == "closed") return null
    val name = tag("name") ?: return null
    val kind = careKindOf(tag("amenity"), tag("healthcare")) ?: return null
    // Nodes carry lat and lon; buildings and areas carry them in "center" (asked for by "out center").
    val point = (element["center"] as? JsonObject) ?: element
    val latitude = (point["lat"] as? JsonPrimitive)?.doubleOrNull ?: return null
    val longitude = (point["lon"] as? JsonPrimitive)?.doubleOrNull ?: return null
    val type = (element["type"] as? JsonPrimitive)?.contentOrNull ?: return null
    val number = (element["id"] as? JsonPrimitive)?.longOrNull ?: return null

    return MedicalPlace(
        id = "$type/$number",
        name = name,
        kind = kind,
        location = GeoPoint(latitude, longitude),
        address = addressOf(::tag),
        // OpenStreetMap separates several numbers with ";". The first is the main one.
        phone = (tag("phone") ?: tag("contact:phone"))?.substringBefore(';')?.trim()?.ifEmpty { null },
        openingHours = tag("opening_hours"),
        hasEmergency = kind == CareKind.HOSPITAL && tag("emergency") == "yes",
    )
}

/** The kind of place from its "amenity" or "healthcare" tag; null for anything else. */
private fun careKindOf(amenity: String?, healthcare: String?): CareKind? = when {
    amenity == "hospital" || healthcare == "hospital" -> CareKind.HOSPITAL
    amenity == "clinic" || healthcare == "clinic" || healthcare == "centre" -> CareKind.CLINIC
    amenity == "doctors" || healthcare == "doctor" -> CareKind.DOCTOR
    else -> null
}

/** "12 Main Street, Surrey", or as much of it as the map has; null when it has none. */
private fun addressOf(tag: (String) -> String?): String? {
    val street = listOfNotNull(tag("addr:housenumber"), tag("addr:street")).joinToString(" ").ifEmpty { null }
    return listOfNotNull(street, tag("addr:city")).joinToString(", ").ifEmpty { null }
}
