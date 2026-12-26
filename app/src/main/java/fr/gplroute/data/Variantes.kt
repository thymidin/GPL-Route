package fr.gplroute.data

import fr.gplroute.domain.Geo
import fr.gplroute.model.Etape
import fr.gplroute.model.LatLon
import fr.gplroute.model.Route
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale

/**
 * Autres trajets possibles. Les serveurs OSRM publics n'en renvoient qu'un seul sur les longues
 * distances : on cherche donc les grandes villes par lesquelles passer sans trop rallonger.
 */
object Variantes {
    private const val MAX = 2
    /** Une variante ne doit pas dépasser de plus de 35 % le trajet le plus rapide. */
    private const val RALLONGE = 1.35
    private const val DISTANCE_MIN_KM = 60.0

    /** Trajets passant par une autre ville, du plus rapide au plus long. */
    fun parVilles(a: LatLon, b: LatLon, principal: Route): List<Route> {
        val direct = Geo.haversineKm(a.lat, a.lon, b.lat, b.lon)
        if (direct < DISTANCE_MIN_KM) return emptyList()
        val candidates = candidates(a, b, principal, direct)
        if (candidates.isEmpty()) return emptyList()

        val pts = listOf(a) + candidates.map { it.point } + b
        val t = durees(pts)
        val n = pts.size - 1
        val total = candidates.indices.mapNotNull { i ->
            val aller = t[0][i + 1]
            val suite = t[i + 1][n]
            if (aller == null || suite == null) null else candidates[i] to aller + suite
        }.filter { it.second <= principal.durationMin * RALLONGE }.sortedBy { it.second }

        val gardees = ArrayList<Route>()
        for ((ville, _) in total) {
            if (gardees.size >= MAX) break
            val r = runCatching { Routing.osrm(listOf(a, ville.point, b)) }.getOrNull() ?: continue
            if ((gardees + principal).all { different(r, it) }) {
                gardees += r.copy(nom = "Par ${ville.nom}", etape = ville)
            }
        }
        return gardees
    }

    /** Villes entre les deux points, mais à l'écart du trajet principal. */
    fun candidates(a: LatLon, b: LatLon, principal: Route, direct: Double): List<Etape> {
        val trace = Geo.Projector(Geo.decimate(principal.points, 1.0))
        val ecartMin = maxOf(12.0, direct * 0.07)
        return VILLES.map { v ->
            v to Geo.haversineKm(a.lat, a.lon, v.point.lat, v.point.lon) + Geo.haversineKm(v.point.lat, v.point.lon, b.lat, b.lon)
        }.filter { (v, total) ->
            total <= direct * 1.45 &&
                Geo.haversineKm(a.lat, a.lon, v.point.lat, v.point.lon) > direct * 0.12 &&
                Geo.haversineKm(b.lat, b.lon, v.point.lat, v.point.lon) > direct * 0.12 &&
                trace.project(v.point.lat, v.point.lon).first > ecartMin
        }.sortedBy { it.second }.take(12).map { it.first }
    }

    /** Vrai si au moins 15 % du trajet [r] s'écarte de plus de 3 km de [autre]. */
    fun different(r: Route, autre: Route): Boolean {
        val trace = Geo.Projector(Geo.decimate(autre.points, 0.5))
        val pts = Geo.decimate(r.points, 2.0)
        return pts.count { trace.project(it.lat, it.lon).first > 3.0 } >= pts.size * 0.15
    }

    /** Matrice des durées en minutes. */
    private fun durees(pts: List<LatLon>): List<List<Double?>> {
        val coords = pts.joinToString(";") { String.format(Locale.US, "%.5f,%.5f", it.lon, it.lat) }
        var erreur: Exception? = null
        for (base in listOf("https://router.project-osrm.org/table/v1/driving/", "https://routing.openstreetmap.de/routed-car/table/v1/driving/")) {
            try {
                val m = JSONObject(Http.get("$base$coords?annotations=duration")).getJSONArray("durations")
                return (0 until m.length()).map { i ->
                    val l = m.getJSONArray(i)
                    (0 until l.length()).map { j -> if (l.isNull(j)) null else l.getDouble(j) / 60.0 }
                }
            } catch (e: Exception) {
                erreur = e
            }
        }
        throw erreur ?: java.io.IOException("Durées indisponibles")
    }

    /**
     * Trajet sans autoroute, par l'IGN (France seulement). Ses durées sont ramenées à la même échelle
     * que le trajet principal, car les deux services n'estiment pas les vitesses de la même façon.
     */
    fun sansAutoroute(pts: List<LatLon>, principal: Route): Route? {
        val libre = ign(pts, sansAutoroute = true)
        val repere = ign(pts, sansAutoroute = false)
        val echelle = if (repere.durationMin > 1) (principal.durationMin / repere.durationMin).coerceIn(0.6, 1.8) else 1.0
        val r = libre.copy(nom = "Sans autoroute", sansAutoroute = true, durationMin = libre.durationMin * echelle)
        return r.takeIf { different(it, principal) }
    }

    private fun ign(pts: List<LatLon>, sansAutoroute: Boolean): Route {
        fun p(l: LatLon) = String.format(Locale.US, "%.6f,%.6f", l.lon, l.lat)
        val url = buildString {
            append("https://data.geopf.fr/navigation/itineraire?resource=bdtopo-osrm&profile=car&optimization=fastest")
            append("&start=").append(p(pts.first())).append("&end=").append(p(pts.last()))
            if (pts.size > 2) append("&intermediates=").append(pts.subList(1, pts.size - 1).joinToString("%7C") { p(it) })
            append("&getSteps=false&getBbox=false&distanceUnit=meter&timeUnit=second&geometryFormat=geojson")
            if (sansAutoroute) {
                append("&constraints=")
                append(URLEncoder.encode("""{"constraintType":"banned","key":"wayType","operator":"=","value":"autoroute"}""", "UTF-8"))
            }
        }
        val j = JSONObject(Http.get(url))
        return Route(
            points = Routing.coords(j.getJSONObject("geometry").getJSONArray("coordinates")),
            distanceKm = j.getDouble("distance") / 1000.0,
            durationMin = j.getDouble("duration") / 60.0,
            provider = "IGN",
        )
    }

    private fun v(nom: String, lat: Double, lon: Double) = Etape(nom, LatLon(lat, lon))

    private val VILLES = listOf(
        v("Agen", 44.203, 0.616), v("Albi", 43.929, 2.148), v("Alençon", 48.432, 0.091), v("Alès", 44.125, 4.081),
        v("Amiens", 49.894, 2.296), v("Angers", 47.471, -0.552), v("Angoulême", 45.649, 0.156), v("Annecy", 45.899, 6.129),
        v("Arras", 50.291, 2.777), v("Aurillac", 44.926, 2.440), v("Auxerre", 47.798, 3.573), v("Avignon", 43.949, 4.806),
        v("Bayonne", 43.493, -1.475), v("Beauvais", 49.430, 2.081), v("Belfort", 47.638, 6.863), v("Bergerac", 44.853, 0.484),
        v("Besançon", 47.238, 6.024), v("Béziers", 43.344, 3.215), v("Bordeaux", 44.838, -0.579), v("Bourg-en-Bresse", 46.205, 5.226),
        v("Bourges", 47.081, 2.399), v("Briançon", 44.899, 6.643), v("Brive", 45.159, 1.533), v("Caen", 49.183, -0.371),
        v("Cahors", 44.448, 1.441), v("Carcassonne", 43.213, 2.352), v("Chalon-sur-Saône", 46.781, 4.854), v("Châlons-en-Champagne", 48.957, 4.363),
        v("Chambéry", 45.565, 5.920), v("Charleville-Mézières", 49.762, 4.726), v("Chartres", 48.444, 1.489), v("Châteauroux", 46.810, 1.691),
        v("Chaumont", 48.111, 5.139), v("Cholet", 47.060, -0.879), v("Clermont-Ferrand", 45.777, 3.087), v("Colmar", 48.079, 7.358),
        v("Digne-les-Bains", 44.092, 6.236), v("Dijon", 47.322, 5.041), v("Épinal", 48.174, 6.449), v("Évreux", 49.024, 1.151),
        v("Foix", 42.964, 1.605), v("Gap", 44.559, 6.079), v("Grenoble", 45.188, 5.724), v("Guéret", 46.171, 1.872),
        v("Laon", 49.564, 3.620), v("La Rochelle", 46.160, -1.151), v("La Roche-sur-Yon", 46.670, -1.426), v("Laval", 48.070, -0.770),
        v("Le Havre", 49.494, 0.107), v("Le Mans", 48.006, 0.199), v("Le Puy-en-Velay", 45.043, 3.885), v("Lille", 50.629, 3.057),
        v("Limoges", 45.833, 1.261), v("Lons-le-Saunier", 46.675, 5.555), v("Lorient", 47.748, -3.366), v("Lyon", 45.764, 4.836),
        v("Mâcon", 46.307, 4.829), v("Marseille", 43.297, 5.370), v("Mende", 44.518, 3.501), v("Metz", 49.119, 6.176),
        v("Millau", 44.100, 3.078), v("Montauban", 44.018, 1.355), v("Mont-de-Marsan", 43.891, -0.500), v("Montélimar", 44.558, 4.751),
        v("Montluçon", 46.340, 2.603), v("Montpellier", 43.611, 3.877), v("Moulins", 46.566, 3.333), v("Mulhouse", 47.750, 7.336),
        v("Nancy", 48.692, 6.184), v("Nantes", 47.218, -1.554), v("Narbonne", 43.184, 3.004), v("Nevers", 46.990, 3.159),
        v("Nice", 43.710, 7.262), v("Nîmes", 43.837, 4.360), v("Niort", 46.323, -0.465), v("Orléans", 47.903, 1.909),
        v("Pau", 43.295, -0.371), v("Périgueux", 45.184, 0.721), v("Perpignan", 42.689, 2.895), v("Poitiers", 46.580, 0.340),
        v("Quimper", 47.996, -4.103), v("Reims", 49.258, 4.032), v("Rennes", 48.117, -1.678), v("Roanne", 46.036, 4.069),
        v("Rodez", 44.350, 2.575), v("Rouen", 49.443, 1.100), v("Saint-Brieuc", 48.514, -2.765), v("Saint-Étienne", 45.440, 4.387),
        v("Saintes", 45.745, -0.633), v("Saint-Lô", 49.116, -1.090), v("Saint-Quentin", 49.848, 3.287), v("Sisteron", 44.198, 5.944),
        v("Strasbourg", 48.574, 7.752), v("Tarbes", 43.233, 0.078), v("Toulon", 43.125, 5.931), v("Toulouse", 43.605, 1.444),
        v("Tours", 47.394, 0.685), v("Troyes", 48.297, 4.074), v("Tulle", 45.267, 1.771), v("Valence", 44.933, 4.892),
        v("Vannes", 47.658, -2.761), v("Verdun", 49.160, 5.383), v("Vesoul", 47.620, 6.155), v("Vierzon", 47.222, 2.069),
    )
}
