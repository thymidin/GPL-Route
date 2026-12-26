package fr.gplroute.data

import fr.gplroute.domain.Geo
import fr.gplroute.model.LatLon
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.Locale

/**
 * Allongement réel du trajet pour passer par une station.
 *
 * Pour chaque station S située au km « a » de la route, on prend un point E sur la route
 * ~15 km avant et un point X ~15 km après, puis :
 *     allongement = (E → S) + (S → X) − (E → X)
 * en temps et en distance, calculés par le service d'itinéraire (matrice OSRM, avec le sens
 * de circulation imposé en E et X pour ne pas s'accrocher à la chaussée opposée d'une autoroute).
 * En secours : matrice OpenRouteService si une clé est fournie.
 */
object Detours {
    data class Extra(val km: Double, val min: Double)

    private const val WINDOW_KM = 15.0
    private const val CHUNK = 15 // 15 stations = 45 points par requête

    private val OSRM_TABLES = listOf(
        "https://router.project-osrm.org/table/v1/driving/",
        "https://routing.openstreetmap.de/routed-car/table/v1/driving/",
    )

    /** @return une valeur par station (null si le calcul a échoué pour elle). */
    fun compute(
        proj: Geo.Projector,
        stations: List<Pair<LatLon, Double>>, // (position, km le long de la route)
        orsKey: String?,
    ): List<Extra?> {
        val out = ArrayList<Extra?>(stations.size)
        for (chunk in stations.chunked(CHUNK)) {
            out += try {
                computeChunk(proj, chunk, orsKey)
            } catch (e: Exception) {
                List(chunk.size) { null }
            }
        }
        return out
    }

    private fun computeChunk(proj: Geo.Projector, chunk: List<Pair<LatLon, Double>>, orsKey: String?): List<Extra?> {
        // Points : E0, S0, X0, E1, S1, X1, …
        val pts = ArrayList<LatLon>()
        val bearings = ArrayList<String>()
        for ((s, along) in chunk) {
            val eKm = (along - WINDOW_KM).coerceAtLeast(0.0)
            val xKm = (along + WINDOW_KM).coerceAtMost(proj.totalKm)
            pts += proj.pointAt(eKm); bearings += "${proj.bearingAt(eKm)},60"
            pts += s; bearings += ""
            pts += proj.pointAt(xKm); bearings += "${proj.bearingAt(xKm)},60"
        }
        val sources = chunk.indices.flatMap { listOf(3 * it, 3 * it + 1) }      // E, S
        val destinations = chunk.indices.flatMap { listOf(3 * it + 1, 3 * it + 2) } // S, X

        var matrix: Pair<JSONArray, JSONArray>? = null
        var lastError: Exception? = null
        for (base in OSRM_TABLES) {
            try {
                matrix = osrmTable(base, pts, sources, destinations, bearings); break
            } catch (e: Exception) {
                lastError = e
            }
        }
        val key = Routing.cleanKey(orsKey)
        if (matrix == null && key.isNotEmpty()) {
            matrix = runCatching { orsMatrix(key, pts, sources, destinations) }.getOrNull()
        }
        val (dur, dist) = matrix ?: throw (lastError ?: IOException("Matrice indisponible"))

        return chunk.indices.map { j ->
            val r = 2 * j
            val es = cell(dur, r, r); val sx = cell(dur, r + 1, r + 1); val ex = cell(dur, r, r + 1)
            val esD = cell(dist, r, r); val sxD = cell(dist, r + 1, r + 1); val exD = cell(dist, r, r + 1)
            if (es == null || sx == null || ex == null || esD == null || sxD == null || exD == null) null
            else Extra(
                km = ((esD + sxD - exD) / 1000.0).coerceAtLeast(0.0),
                min = ((es + sx - ex) / 60.0).coerceAtLeast(0.0),
            )
        }
    }

    private fun cell(m: JSONArray, row: Int, col: Int): Double? {
        val r = m.optJSONArray(row) ?: return null
        if (r.isNull(col)) return null
        val v = r.optDouble(col, Double.NaN)
        return if (v.isNaN()) null else v
    }

    private fun osrmTable(
        base: String, pts: List<LatLon>, sources: List<Int>, destinations: List<Int>, bearings: List<String>,
    ): Pair<JSONArray, JSONArray> {
        val coords = pts.joinToString(";") { String.format(Locale.US, "%.6f,%.6f", it.lon, it.lat) }
        val url = base + coords +
            "?sources=" + sources.joinToString(";") +
            "&destinations=" + destinations.joinToString(";") +
            "&annotations=duration,distance" +
            "&bearings=" + bearings.joinToString(";")
        val json = JSONObject(Http.get(url))
        if (json.optString("code") != "Ok") throw IOException("OSRM table : " + json.optString("message", json.optString("code")))
        return json.getJSONArray("durations") to json.getJSONArray("distances")
    }

    private fun orsMatrix(
        key: String, pts: List<LatLon>, sources: List<Int>, destinations: List<Int>,
    ): Pair<JSONArray, JSONArray> {
        val locs = JSONArray()
        pts.forEach { locs.put(JSONArray().put(it.lon).put(it.lat)) }
        val body = JSONObject()
            .put("locations", locs)
            .put("sources", JSONArray(sources))
            .put("destinations", JSONArray(destinations))
            .put("metrics", JSONArray(listOf("duration", "distance")))
            .put("units", "m")
            .toString()
        val json = JSONObject(
            Http.post(
                "https://api.heigit.org/openrouteservice/v2/matrix/driving-car",
                body, "application/json", mapOf("Authorization" to key),
            )
        )
        return json.getJSONArray("durations") to json.getJSONArray("distances")
    }
}
