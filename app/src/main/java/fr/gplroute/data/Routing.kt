package fr.gplroute.data

import fr.gplroute.model.LatLon
import fr.gplroute.model.Route
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.Locale

/**
 * Calcul d'itinéraire :
 * - OpenRouteService si une clé (gratuite) est fournie ;
 * - sinon serveur de démonstration OSRM (sans clé, usage modéré uniquement).
 */
object Routing {

    /** [pts] : départ, étapes éventuelles, arrivée. */
    fun route(pts: List<LatLon>, orsKey: String?): Route =
        cleanKey(orsKey).let { k -> if (k.isNotEmpty()) ors(pts, k) else osrm(pts) }

    /** Retire espaces, retours à la ligne et caractères invisibles ajoutés par le copier-coller. */
    fun cleanKey(raw: String?): String =
        raw.orEmpty().filter { it.isLetterOrDigit() || it in "+/=_-." }

    /** Serveurs OSRM publics, essayés dans l'ordre (le second est opéré par FOSSGIS). */
    private val OSRM_SERVERS = listOf(
        "https://router.project-osrm.org/route/v1/driving/",
        "https://routing.openstreetmap.de/routed-car/route/v1/driving/",
    )

    fun osrm(pts: List<LatLon>): Route {
        val errors = ArrayList<String>()
        for (base in OSRM_SERVERS) {
            try {
                return osrmAt(base, pts)
            } catch (e: Exception) {
                errors += "• " + (e.message ?: e.toString())
            }
        }
        throw IOException("Aucun service d'itinéraire gratuit n'a répondu :\n" + errors.joinToString("\n"))
    }

    private fun osrmAt(base: String, pts: List<LatLon>): Route {
        val url = base + pts.joinToString(";") { String.format(Locale.US, "%.6f,%.6f", it.lon, it.lat) } +
            "?overview=full&geometries=geojson&alternatives=false&steps=false"
        val json = JSONObject(Http.get(url))
        if (json.optString("code") != "Ok") {
            throw IOException("Itinéraire impossible (OSRM) : " + json.optString("message", json.optString("code")))
        }
        val r = json.getJSONArray("routes").getJSONObject(0)
        return Route(
            points = coords(r.getJSONObject("geometry").getJSONArray("coordinates")),
            distanceKm = r.getDouble("distance") / 1000.0,
            durationMin = r.getDouble("duration") / 60.0,
            provider = "OSRM, serveur gratuit (${java.net.URL(base).host})",
        )
    }

    private fun ors(pts: List<LatLon>, key: String): Route {
        val body = JSONObject().put(
            "coordinates",
            JSONArray().also { t -> pts.forEach { p -> t.put(JSONArray().put(p.lon).put(p.lat)) } },
        ).toString()
        val json = JSONObject(
            Http.post(
                // api.openrouteservice.org a été coupé le 28/09/2026 au profit de api.heigit.org
                "https://api.heigit.org/openrouteservice/v2/directions/driving-car/geojson",
                body,
                "application/json",
                mapOf("Authorization" to key),
            )
        )
        val f = json.getJSONArray("features").getJSONObject(0)
        val summary = f.getJSONObject("properties").getJSONObject("summary")
        return Route(
            points = coords(f.getJSONObject("geometry").getJSONArray("coordinates")),
            distanceKm = summary.optDouble("distance", 0.0) / 1000.0,
            durationMin = summary.optDouble("duration", 0.0) / 60.0,
            provider = "OpenRouteService",
        )
    }

    fun coords(arr: JSONArray): List<LatLon> {
        val out = ArrayList<LatLon>(arr.length())
        for (i in 0 until arr.length()) {
            val c = arr.getJSONArray(i)
            out.add(LatLon(c.getDouble(1), c.getDouble(0)))
        }
        if (out.size < 2) throw IOException("Itinéraire vide")
        return out
    }
}
