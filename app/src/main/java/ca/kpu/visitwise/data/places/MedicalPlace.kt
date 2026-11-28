package ca.kpu.visitwise.data.places

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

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
 * @property id OpenStreetMap's ID, such as "node/123"; unique among the places in one list.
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
 * Reads the bundled list of places (assets/nearby/surrey_care.json, written by
 * tools/build_surrey_care.py in the Overpass API's JSON shape). Places without a name are left
 * out, since the patient could not tell them apart, and so are places that are closed for good.
 */
fun parseMedicalPlaces(json: String): List<MedicalPlace> {
    val elements = (Json.parseToJsonElement(json) as? JsonObject)?.get("elements") as? JsonArray
        ?: return emptyList()
    return elements.filterIsInstance<JsonObject>().mapNotNull(::toMedicalPlace).distinctBy { it.id }
}

private fun toMedicalPlace(element: JsonObject): MedicalPlace? {
    val tags = element["tags"] as? JsonObject ?: return null
    fun tag(key: String): String? = (tags[key] as? JsonPrimitive)?.contentOrNull?.trim()?.ifEmpty { null }

    if (tag("disused:amenity") != null || tag("opening_hours") == "closed") return null
    val name = tag("name") ?: return null
    val kind = careKindOf(tag("amenity"), tag("healthcare")) ?: return null
    // Nodes carry lat and lon; buildings and areas carry them in "center".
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
