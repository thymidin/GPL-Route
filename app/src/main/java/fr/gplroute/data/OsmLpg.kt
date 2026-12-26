package fr.gplroute.data

import fr.gplroute.model.OsmStation
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale

/** Stations GPL connues d'OpenStreetMap (© contributeurs OSM, licence ODbL) via l'API Overpass. */
object OsmLpg {
    private val SERVERS = listOf(
        "https://overpass-api.de/api/interpreter",
        "https://overpass.private.coffee/api/interpreter",
        "https://overpass.kumi.systems/api/interpreter",
    )

    /** bbox = [sud, ouest, nord, est] */
    fun fetch(bbox: DoubleArray): List<OsmStation> {
        val b = String.format(Locale.US, "%.5f,%.5f,%.5f,%.5f", bbox[0], bbox[1], bbox[2], bbox[3])
        val query = "[out:json][timeout:90];(" +
            "node[\"amenity\"=\"fuel\"][\"fuel:lpg\"=\"yes\"]($b);" +
            "way[\"amenity\"=\"fuel\"][\"fuel:lpg\"=\"yes\"]($b);" +
            ");out center tags;"
        val body = "data=" + URLEncoder.encode(query, "UTF-8")
        val errors = ArrayList<String>()
        var json: JSONObject? = null
        for (url in SERVERS) {
            try {
                json = JSONObject(Http.post(url, body, "application/x-www-form-urlencoded"))
                break
            } catch (e: Exception) {
                errors += (e.message ?: e.toString()).lineSequence().first()
            }
        }
        if (json == null) throw java.io.IOException(errors.joinToString(" / "))
        val elements = json.optJSONArray("elements") ?: return emptyList()
        val out = ArrayList<OsmStation>(elements.length())
        for (i in 0 until elements.length()) {
            val e = elements.getJSONObject(i)
            val center = e.optJSONObject("center")
            val lat = if (e.has("lat")) e.getDouble("lat") else center?.optDouble("lat") ?: continue
            val lon = if (e.has("lon")) e.getDouble("lon") else center?.optDouble("lon") ?: continue
            if (lat.isNaN() || lon.isNaN()) continue
            val tags = e.optJSONObject("tags")
            fun tag(k: String): String? = tags?.optString(k)?.takeIf { it.isNotBlank() }
            out.add(
                OsmStation(
                    lat = lat,
                    lon = lon,
                    name = tag("name"),
                    brand = tag("brand"),
                    phone = tag("phone") ?: tag("contact:phone"),
                    openingHours = tag("opening_hours"),
                )
            )
        }
        return out
    }
}
