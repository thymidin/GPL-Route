package fr.gplroute.domain

import fr.gplroute.data.Detours
import fr.gplroute.data.FuelFeed
import fr.gplroute.model.LatLon
import fr.gplroute.model.OsmStation
import fr.gplroute.model.Params
import fr.gplroute.model.PlanResult
import fr.gplroute.model.Route
import fr.gplroute.model.RouteStation
import fr.gplroute.model.Station
import fr.gplroute.model.FiltreHoraire
import java.time.LocalDateTime

object Analyzer {
    private const val MATCH_KM = 0.25

    /** Ordre de préférence pour conseiller un arrêt (0 = idéal). */
    private fun rang(s: RouteStation, f: FiltreHoraire): Int {
        val fiable = if (s.score >= Reliability.ACCEPTABLE) 0 else 1
        if (f == FiltreHoraire.TOUTES) return fiable
        val horaire = when (s.auPassage?.etat) {
            Etat.OUVERTE -> 0
            Etat.AUTOMATE, Etat.INCONNU, null -> 2
            Etat.FERMEE -> 4
        }
        return horaire + fiable
    }

    /** Rayon de présélection à vol d'oiseau, selon le détour accepté. */
    fun searchRadiusKm(p: Params): Double = (p.maxDetourMin * 0.8).coerceIn(2.0, 12.0)

    fun analyze(
        route: Route,
        feed: FuelFeed.Result,
        osm: List<OsmStation>?,
        p: Params,
        origin: LatLon,
        destination: LatLon,
        osmError: String? = null,
        orsKey: String? = null,
    ): PlanResult {
        val now = LocalDateTime.now()
        val simple = Geo.decimate(route.points, 0.2)
        val proj = Geo.Projector(simple)
        val radius = searchRadiusKm(p)
        val bb = Geo.bbox(simple, radius + 0.5)
        fun inBox(lat: Double, lon: Double) =
            lat >= bb[0] && lat <= bb[2] && lon >= bb[1] && lon <= bb[3]

        // 1. Présélection à vol d'oiseau (large), avant le calcul du vrai détour
        val official = ArrayList<Triple<Station, Double, Double>>()
        for (st in feed.stations) {
            if (!inBox(st.lat, st.lon)) continue
            val (d, along) = proj.project(st.lat, st.lon)
            if (d <= radius) official.add(Triple(st, d, along))
        }
        val osmNear = ArrayList<Triple<OsmStation, Double, Double>>()
        for (o in osm.orEmpty()) {
            if (!inBox(o.lat, o.lon)) continue
            val (d, along) = proj.project(o.lat, o.lon)
            if (d <= radius) osmNear.add(Triple(o, d, along))
        }

        // 2. Rapprochement officiel / OSM
        data class Cand(val lat: Double, val lon: Double, val st: Station?, val o: OsmStation?, val crow: Double, val along: Double)
        val usedOsm = HashSet<Int>()
        val cands = ArrayList<Cand>()
        for ((st, d, along) in official) {
            var bestI = -1
            var bestD = MATCH_KM
            osmNear.forEachIndexed { i, t ->
                val dd = Geo.haversineKm(st.lat, st.lon, t.first.lat, t.first.lon)
                if (dd < bestD) {
                    bestD = dd
                    bestI = i
                }
            }
            val o = if (bestI >= 0) {
                usedOsm.add(bestI)
                osmNear[bestI].first
            } else null
            cands.add(Cand(st.lat, st.lon, st, o, d, along))
        }
        osmNear.forEachIndexed { i, t ->
            if (p.sansPrix && i !in usedOsm) cands.add(Cand(t.first.lat, t.first.lon, null, t.first, t.second, t.third))
        }

        // 3. Vrai allongement du trajet (temps et distance) par le service d'itinéraire
        val extras = Detours.compute(
            Geo.Projector(route.points),
            cands.map { LatLon(it.lat, it.lon) to if (proj.totalKm > 0) it.along / proj.totalKm else 0.0 },
            orsKey,
        )
        var estimatedCount = 0
        var fermees = 0
        val masquees = ArrayList<RouteStation>()
        val list = ArrayList<RouteStation>()
        cands.forEachIndexed { i, c ->
            val ex = extras.getOrNull(i)
            val extraKm: Double
            val extraMin: Double
            if (ex != null) {
                extraKm = ex.km; extraMin = ex.min
            } else {
                // Aucun service n'a répondu : valeur prudente pour l'autonomie, jamais affichée comme un détour
                estimatedCount++
                extraKm = c.crow * 2 * 1.4
                extraMin = extraKm / 40.0 * 60.0 + 1.0
            }
            if (extraMin <= p.maxDetourMin) {
                val minutes = if (proj.totalKm > 0) route.durationMin * c.along / proj.totalKm else 0.0
                val passage = p.depart.plusMinutes(minutes.toLong())
                val ouverture = Horaires.a(c.st, c.o, passage)
                // On retire les stations fermées quand on y passera, pas celles fermées au moment du départ.
                val masquee = p.filtre != FiltreHoraire.TOUTES && ouverture.etat == Etat.FERMEE
                if (masquee) fermees++
                (if (masquee) masquees else list).add(
                    RouteStation(
                        c.lat, c.lon, c.st, c.o, c.along, c.crow, extraKm, extraMin, ex == null,
                        Reliability.score(c.st, c.o, now),
                        passage, ouverture, masquee,
                    )
                )
            }
        }
        list.sortBy { it.kmAlong }

        val (arrets, planWarnings) = Planner.plan(
            list, proj.totalKm, p.startRangeKm, p.fullRangeKm, p.marginKm,
            preferer = { rang(it, p.filtre) },
        )

        val stops = arrets.map { it.copy(raison = Planner.raison(it, list + masquees, p.marginKm)) }

        val warnings = ArrayList<String>()
        if (feed.stale) warnings += "Impossible de télécharger les derniers prix : affichage de la dernière version enregistrée."
        if (osm == null) warnings += "OpenStreetMap (serveurs Overpass) ne répond pas : stations non vérifiées par une 2ᵉ source. Le calcul reste valable." +
            (osmError?.let { "\nDétail : $it" } ?: "")
        if (estimatedCount > 0) warnings += "Le détour de $estimatedCount station(s) n'a pas pu être calculé : le service d'itinéraire n'a pas répondu."
        if (list.none { it.official != null }) {
            warnings += if (fermees > 0) "Toutes les stations GPL du trajet seront fermées à votre passage. Affichez « Toutes » pour les voir."
            else "Aucune station GPL à moins de ${p.maxDetourMin.toInt()} min de détour. Augmentez le détour max. accepté."
        }
        warnings += planWarnings

        return PlanResult(
            route = route,
            totalKm = proj.totalKm,
            displayPoints = Geo.decimate(route.points, 0.1),
            origin = origin,
            destination = destination,
            stations = list,
            stops = stops,
            warnings = warnings,
            feedDownloadedAt = feed.downloadedAt,
            kmEtape = route.etape?.let { proj.project(it.point.lat, it.point.lon).second } ?: 0.0,
        )
    }
}
