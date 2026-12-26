package fr.gplroute.domain

import fr.gplroute.model.Params
import fr.gplroute.model.PlannedStop
import fr.gplroute.model.RouteStation

/**
 * Planification gloutonne : à chaque étape, on va le plus loin possible
 * en gardant la marge de sécurité, en préférant les stations jugées fiables.
 * Le détour (aller-retour) est déduit de l'autonomie.
 */
object Planner {

    fun plan(
        stations: List<RouteStation>,
        totalKm: Double,
        startRangeKm: Double,
        fullRangeKm: Double,
        marginKm: Double,
        /** Plus petit = préféré */
        preferer: (RouteStation) -> Int = { if (it.score >= Reliability.ACCEPTABLE) 0 else 1 },
    ): Pair<List<PlannedStop>, List<String>> {
        val warnings = ArrayList<String>()
        val stops = ArrayList<PlannedStop>()
        if (fullRangeKm <= marginKm) {
            warnings += "L'autonomie réservoir plein doit être supérieure à la réserve à garder."
            return stops to warnings
        }
        val usable = stations
            .filter { it.official != null && !it.official.gplRupture && it.official.gplPrice != null }
            .sortedBy { it.kmAlong }

        var pos = 0.0
        var range = startRangeKm
        var guard = 0
        while (totalKm - pos > range - marginKm && guard++ < 60) {
            val limit = pos + range - marginKm
            // Au départ, une station toute proche compte aussi.
            val apres = if (stops.isEmpty()) -1.0 else pos + 1.0
            val reachable = usable.filter {
                it.kmAlong > apres && it.kmAlong + it.extraKm / 2 <= limit
            }
            if (reachable.isEmpty()) {
                // Rien avant la réserve : on prend la première station joignable en l'entamant.
                val proche = usable.filter { it.kmAlong > apres && it.kmAlong + it.extraKm / 2 <= pos + range }
                    .sortedWith(compareBy({ preferer(it) }, { it.kmAlong })).firstOrNull()
                if (proche != null) {
                    warnings += "Vous entamerez votre réserve avant l'arrêt au km ${proche.kmAlong.toInt()}."
                    stops += PlannedStop(proche, null, range - (proche.kmAlong - pos) - proche.extraKm / 2)
                    pos = proche.kmAlong
                    range = fullRangeKm - proche.extraKm / 2
                    continue
                }
                warnings += "Aucune station GPL atteignable après le km ${pos.toInt()} : " +
                    "prévoyez de passer à l'essence sur cette portion."
                break
            }
            val meilleur = reachable.minOf(preferer)
            val pool = reachable.filter { preferer(it) == meilleur }
            val chosen = pool.maxBy { it.kmAlong }
            val backup = reachable.filter { it !== chosen && it.kmAlong <= chosen.kmAlong }
                .sortedWith(compareBy({ preferer(it) }, { -it.kmAlong })).firstOrNull()
            if (chosen.score < Reliability.ACCEPTABLE) {
                warnings += "Arrêt à ${chosen.kmAlong.toInt()} km du départ : aucune station fiable sur cette portion, appelez-la avant."
            }
            val left = range - (chosen.kmAlong - pos) - chosen.extraKm / 2
            stops += PlannedStop(chosen, backup, left)
            pos = chosen.kmAlong
            range = fullRangeKm - chosen.extraKm / 2
        }
        return stops to warnings
    }

    /**
     * Explique un arrêt précoce, d'après les stations situées plus loin et encore à portée.
     * [toutes] comprend celles que le filtre d'horaires a masquées.
     */
    fun raison(stop: PlannedStop, toutes: List<RouteStation>, marginKm: Double): String? {
        val marge = stop.rangeLeftOnArrivalKm - marginKm
        if (marge < 40) return null
        val km = stop.station.kmAlong
        val apres = toutes.filter {
            it.official != null && !it.estimated && it.kmAlong > km + 5 && it.kmAlong + it.extraKm / 2 <= km + marge
        }
        if (apres.isEmpty()) return "C'est la dernière station à votre portée sur ce trajet."
        val rupture = apres.count { it.official?.gplRupture == true }
        val reste = apres.filter { it.official?.gplRupture != true }
        val fermees = reste.count { it.auPassage?.etat == Etat.FERMEE || it.masquee }
        val incertaines = reste.count { !it.masquee && (it.auPassage?.etat == Etat.AUTOMATE || it.auPassage?.etat == Etat.INCONNU) }
        val peuFiables = reste.size - fermees - incertaines
        fun n(c: Int, un: String, plusieurs: String) = if (c == 0) null else if (c == 1) "1 $un" else "$c $plusieurs"
        val details = listOfNotNull(
            n(fermees, "fermée", "fermées"),
            n(incertaines, "aux horaires incertains", "aux horaires incertains"),
            n(rupture, "en rupture", "en rupture"),
            n(peuFiables, "peu fiable", "peu fiables"),
        ).joinToString(", ")
        return "Conseillé tôt à cause des stations suivantes à votre portée : $details."
    }

    /** Arrêts à faire quand on impose la station [choisie] : on garde seulement les autres pleins nécessaires. */
    fun avecChoix(choisie: RouteStation, prevus: List<RouteStation>, totalKm: Double, p: Params): List<RouteStation> {
        // Hors de portée depuis le départ : les pleins prévus avant restent indispensables.
        val joignable = choisie.kmAlong + choisie.extraKm / 2 <= p.startRangeKm
        val avant = if (joignable) emptyList() else prevus.filter { it.kmAlong < choisie.kmAlong - 1 }
        val portee = p.fullRangeKm - choisie.extraKm / 2 - p.marginKm
        var apres = prevus.filter { it.kmAlong > choisie.kmAlong + 1 }
        while (apres.isNotEmpty()) {
            val cible = apres.getOrNull(1)?.let { it.kmAlong + it.extraKm / 2 } ?: totalKm
            if (cible - choisie.kmAlong > portee) break
            apres = apres.drop(1)
        }
        return avant + choisie + apres
    }
}
