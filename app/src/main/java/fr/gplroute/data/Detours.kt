package fr.gplroute.data

import fr.gplroute.domain.Geo
import fr.gplroute.model.LatLon
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.Locale
import kotlin.math.abs

/**
 * Allongement réel du trajet, par la route, pour passer par une station.
 *
 * On prend un point E de la route avant la station S, et un point X après, puis :
 *     allongement = (E → S) + (S → X) − (E → X)
 * en temps et en distance. E et X sont des points exacts du tracé : ils tombent donc sur la bonne
 * chaussée d'une autoroute, sans avoir à préciser le sens de circulation.
 *
 * Les requêtes n'ont aucun « ; » après le « ? » : les serveurs OSRM publics les refusent ou les tronquent.
 */
object Detours {
    data class Extra(val km: Double, val min: Double)

    private const val PAR_REQUETE = 10 // 30 points
    private const val MAX_IGN = 20

    private val OSRM_TABLES = listOf(
        "https://router.project-osrm.org/table/v1/driving/",
        "https://routing.openstreetmap.de/routed-car/table/v1/driving/",
    )

    private class Triplet(val e: LatLon, val s: LatLon, val x: LatLon, val kmRoute: Double)

    /** @return une valeur par station, ou null si aucun service n'a pu la calculer. */
    fun compute(
        trace: Geo.Projector,
        stations: List<Pair<LatLon, Double>>, // (position, part du trajet déjà parcourue, de 0 à 1)
        orsKey: String?,
    ): List<Extra?> {
        val out = arrayOfNulls<Extra>(stations.size)
        // Second essai avec des points plus proches pour les stations restées sans réponse.
        for (fenetre in listOf(15.0, 6.0)) {
            val restantes = stations.indices.filter { out[it] == null }
            for (lot in restantes.chunked(PAR_REQUETE)) {
                val t = lot.map { triplet(trace, stations[it].first, stations[it].second * trace.totalKm, fenetre) }
                calculer(t, orsKey).forEachIndexed { i, ex -> out[lot[i]] = ex }
            }
        }
        // Dernier recours : l'IGN, station par station, en respectant sa limite de débit.
        for (i in stations.indices.filter { out[it] == null }.take(MAX_IGN)) {
            val t = triplet(trace, stations[i].first, stations[i].second * trace.totalKm, 15.0)
            out[i] = runCatching {
                val direct = Variantes.ign(listOf(t.e, t.x), sansAutoroute = false)
                Thread.sleep(250)
                val via = Variantes.ign(listOf(t.e, t.s, t.x), sansAutoroute = false)
                Thread.sleep(250)
                Extra((via.distanceKm - direct.distanceKm).coerceAtLeast(0.0), (via.durationMin - direct.durationMin).coerceAtLeast(0.0))
            }.getOrNull()
        }
        return out.toList()
    }

    private fun triplet(trace: Geo.Projector, s: LatLon, km: Double, fenetre: Double): Triplet {
        val (e, kmE) = trace.sommetA((km - fenetre).coerceAtLeast(0.0))
        val (x, kmX) = trace.sommetA((km + fenetre).coerceAtMost(trace.totalKm))
        return Triplet(e, s, x, kmX - kmE)
    }

    /** Un lot refusé est coupé en deux : une seule station inaccessible ne bloque pas les autres. */
    private fun calculer(lot: List<Triplet>, orsKey: String?): List<Extra?> {
        if (lot.isEmpty()) return emptyList()
        val pts = lot.flatMap { listOf(it.e, it.s, it.x) }
        val m = matrice(pts, orsKey)
        if (m == null) {
            if (lot.size == 1) return listOf(null)
            val milieu = lot.size / 2
            return calculer(lot.subList(0, milieu), orsKey) + calculer(lot.subList(milieu, lot.size), orsKey)
        }
        val (dur, dist) = m
        return lot.mapIndexed { j, t -> extraDe(dur, dist, 3 * j, t.kmRoute) }
    }

    private fun extraDe(dur: JSONArray, dist: JSONArray, e: Int, kmRoute: Double): Extra? {
        val s = e + 1
        val x = e + 2
        val es = cell(dur, e, s) ?: return null
        val sx = cell(dur, s, x) ?: return null
        val ex = cell(dur, e, x) ?: return null
        val esD = cell(dist, e, s) ?: return null
        val sxD = cell(dist, s, x) ?: return null
        val exD = cell(dist, e, x) ?: return null
        // E → X doit suivre le trajet affiché ; sinon un des points est accroché à la mauvaise route.
        if (abs(exD / 1000.0 - kmRoute) > maxOf(2.0, kmRoute * 0.25)) return null
        return Extra(((esD + sxD - exD) / 1000.0).coerceAtLeast(0.0), ((es + sx - ex) / 60.0).coerceAtLeast(0.0))
    }

    private fun cell(m: JSONArray, row: Int, col: Int): Double? {
        val r = m.optJSONArray(row) ?: return null
        if (col >= r.length() || r.isNull(col)) return null
        val v = r.optDouble(col, Double.NaN)
        return if (v.isNaN()) null else v
    }

    /** Durées (s) et distances (m) entre tous les points. */
    private fun matrice(pts: List<LatLon>, orsKey: String?): Pair<JSONArray, JSONArray>? {
        val coords = pts.joinToString(";") { String.format(Locale.US, "%.6f,%.6f", it.lon, it.lat) }
        for (base in OSRM_TABLES) {
            try {
                val json = JSONObject(Http.get("$base$coords?annotations=duration,distance"))
                if (json.optString("code") != "Ok") throw IOException(json.optString("code"))
                val dur = json.getJSONArray("durations")
                if (dur.length() != pts.size) throw IOException("Matrice incomplète")
                return dur to json.getJSONArray("distances")
            } catch (e: Exception) {
                // serveur suivant
            }
        }
        val cle = Routing.cleanKey(orsKey)
        return if (cle.isEmpty()) null else runCatching { orsMatrice(cle, pts) }.getOrNull()
    }

    private fun orsMatrice(cle: String, pts: List<LatLon>): Pair<JSONArray, JSONArray> {
        val locs = JSONArray()
        pts.forEach { locs.put(JSONArray().put(it.lon).put(it.lat)) }
        val body = JSONObject()
            .put("locations", locs)
            .put("metrics", JSONArray(listOf("duration", "distance")))
            .put("units", "m")
            .toString()
        val json = JSONObject(
            Http.post(
                "https://api.heigit.org/openrouteservice/v2/matrix/driving-car",
                body, "application/json", mapOf("Authorization" to cle),
            )
        )
        return json.getJSONArray("durations") to json.getJSONArray("distances")
    }
}
