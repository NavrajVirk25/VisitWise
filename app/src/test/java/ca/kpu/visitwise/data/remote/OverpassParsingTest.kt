package ca.kpu.visitwise.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

/** Checks how Overpass answers become places, and how the query is written. */
class OverpassParsingTest {

    @Test
    fun node_readsNameKindLocationAndDetails() {
        val json = """
            {"elements":[{"type":"node","id":42,"lat":49.1,"lon":-122.8,"tags":{
              "amenity":"hospital","name":"Surrey Memorial Hospital","emergency":"yes",
              "addr:housenumber":"13750","addr:street":"96 Avenue","addr:city":"Surrey",
              "phone":"+1 604-581-2211;+1 604-588-3328","opening_hours":"24/7"}}]}
        """.trimIndent()

        val place = parseMedicalPlaces(json).single()

        assertEquals("node/42", place.id)
        assertEquals("Surrey Memorial Hospital", place.name)
        assertEquals(CareKind.HOSPITAL, place.kind)
        assertEquals(GeoPoint(49.1, -122.8), place.location)
        assertEquals("13750 96 Avenue, Surrey", place.address)
        assertEquals("+1 604-581-2211", place.phone)
        assertEquals("24/7", place.openingHours)
        assertTrue(place.hasEmergency)
    }

    @Test
    fun building_usesItsCentre() {
        val json = """
            {"elements":[{"type":"way","id":7,"center":{"lat":49.2,"lon":-122.9},
              "tags":{"healthcare":"centre","name":"Health Unit"}}]}
        """.trimIndent()

        val place = parseMedicalPlaces(json).single()

        assertEquals("way/7", place.id)
        assertEquals(GeoPoint(49.2, -122.9), place.location)
        assertEquals(CareKind.CLINIC, place.kind)
    }

    @Test
    fun kinds_comeFromAmenityOrHealthcare() {
        val json = """
            {"elements":[
              {"type":"node","id":1,"lat":0,"lon":0,"tags":{"amenity":"doctors","name":"A"}},
              {"type":"node","id":2,"lat":0,"lon":0,"tags":{"healthcare":"doctor","name":"B"}},
              {"type":"node","id":3,"lat":0,"lon":0,"tags":{"healthcare":"clinic","name":"C"}},
              {"type":"node","id":4,"lat":0,"lon":0,"tags":{"healthcare":"hospital","name":"D"}}
            ]}
        """.trimIndent()

        val kinds = parseMedicalPlaces(json).map { it.kind }

        assertEquals(listOf(CareKind.DOCTOR, CareKind.DOCTOR, CareKind.CLINIC, CareKind.HOSPITAL), kinds)
    }

    @Test
    fun leavesOut_unnamedClosedAndOtherPlaces() {
        val json = """
            {"elements":[
              {"type":"node","id":1,"lat":0,"lon":0,"tags":{"amenity":"clinic"}},
              {"type":"node","id":2,"lat":0,"lon":0,"tags":{"amenity":"clinic","name":"Shut","opening_hours":"closed"}},
              {"type":"node","id":3,"lat":0,"lon":0,"tags":{"amenity":"pharmacy","name":"Drugstore"}},
              {"type":"node","id":4,"lat":0,"lon":0,"tags":{"amenity":"clinic","name":"Open clinic"}}
            ]}
        """.trimIndent()

        assertEquals(listOf("Open clinic"), parseMedicalPlaces(json).map { it.name })
    }

    @Test
    fun emergency_onlyCountsForHospitals_andMissingDetailsAreNull() {
        val json = """
            {"elements":[{"type":"node","id":1,"lat":0,"lon":0,
              "tags":{"amenity":"clinic","name":"Walk-in","emergency":"yes"}}]}
        """.trimIndent()

        val place = parseMedicalPlaces(json).single()

        assertFalse(place.hasEmergency)
        assertNull(place.address)
        assertNull(place.phone)
        assertNull(place.openingHours)
    }

    @Test
    fun unexpectedAnswer_givesNoPlaces() {
        assertTrue(parseMedicalPlaces("""{"version":0.6}""").isEmpty())
        assertTrue(parseMedicalPlaces("[]").isEmpty())
    }

    @Test(expected = OverpassBusyException::class)
    fun searchThatDidNotRun_isBusy_notEmpty() {
        parseMedicalPlaces("""{"elements":[],"remark":"runtime error: open64: 0 Success /osm3s_v0.7.62_osm_base Dispatcher_Client::request_read_and_idx::rate_limited"}""")
    }

    @Test
    fun query_writesNumbersWithAPoint_inAnyLanguage() {
        val before = Locale.getDefault()
        try {
            // French writes 49,1 for 49.1, which Overpass would not understand.
            Locale.setDefault(Locale.FRANCE)

            val query = nearbyCareQuery(GeoPoint(49.1, -122.8), 5_000)

            assertTrue(query, query.contains("around:5000,49.10000,-122.80000"))
        } finally {
            Locale.setDefault(before)
        }
    }
}
