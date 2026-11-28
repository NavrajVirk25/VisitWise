package ca.kpu.visitwise.data.places

/** A bundled-list file holding one clinic per entry of [places]: name, latitude, longitude. */
fun placesJson(vararg places: Triple<String, Double, Double>): String =
    places.withIndex().joinToString(",", prefix = """{"elements":[""", postfix = "]}") { (index, place) ->
        val (name, lat, lon) = place
        """{"type":"node","id":${index + 1},"lat":$lat,"lon":$lon,"tags":{"amenity":"clinic","name":"$name"}}"""
    }
