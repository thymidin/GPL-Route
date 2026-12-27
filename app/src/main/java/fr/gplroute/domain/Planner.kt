package fr.gplroute.domain

import fr.gplroute.model.Params
import fr.gplroute.model.PlannedStop
import fr.gplroute.model.RouteStation
import java.time.LocalDateTime
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Planification : à chaque étape, on va le plus loin possible en gardant la réserve, parmi les stations
 * les plus sûres, sauf si une station un peu plus tôt est moins chère sans ajouter d'arrêt.
 * S'il n'y a pas de station à portée, on roule à l'essence jusqu'à la suivante.
 * Le détour (aller-retour) est déduit de l'autonomie.
 */
object Planner {
    /** On ne s'arrête pas plus de 120 km plus tôt pour un meilleur prix. */
    private const val ECART_PRIX_KM = 120.0
    /** Un arrêt avancé de 100 km doit faire gagner 5 centimes par litre. */
    private const val COUT_KM = 0.0005
    /** Une minute de détour doit faire gagner 0,4 centime par litre. */
    private const val COUT_MIN = 0.004
    /** Inutile de faire le plein juste avant l'arrivée quand on roule déjà à l'essence. */
    private const val FIN_KM = 30.0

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
        val now = LocalDateTime.now()
        val usable = stations
            .filter { it.official != null && !it.official.gplRupture && it.official.gplPrice != null }
            .sortedBy { it.kmAlong }

        /** Pleins encore nécessaires après [s], en allant chaque fois le plus loin possible. */
        fun pleinsApres(s: RouteStation): Int {
            var pos = s.kmAlong
            var range = fullRangeKm - s.extraKm / 2
            var n = 0
            while (totalKm - pos > range - marginKm && n < 30) {
                val c = usable.lastOrNull { it.kmAlong > pos + 1 && it.kmAlong + it.extraKm / 2 <= pos + range - marginKm } ?: return n + 100
                n++
                pos = c.kmAlong
                range = fullRangeKm - c.extraKm / 2
            }
            return n
        }

        /** La station la plus lointaine, ou une plus avantageuse un peu avant. Avec l'explication s'il y a lieu. */
        fun choisir(pool: List<RouteStation>): Pair<RouteStation, String?> {
            val loin = pool.maxBy { it.kmAlong }
            val n = pleinsApres(loin)
            val proches = pool.filter { it === loin || (loin.kmAlong - it.kmAlong <= ECART_PRIX_KM && pleinsApres(it) <= n) }
            val plafond = proches.filter { Reliability.prixRecent(it.official, now) }.maxOfOrNull { it.official?.gplPrice ?: 0.0 } ?: 0.0
            // Un vieux prix ne prouve rien : il ne peut pas faire gagner une station.
            fun prix(s: RouteStation): Double {
                val p = s.official?.gplPrice ?: 0.0
                return if (Reliability.prixRecent(s.official, now)) p else maxOf(p, plafond)
            }
            val c = proches.minBy { prix(it) + (loin.kmAlong - it.kmAlong) * COUT_KM + it.extraMin * COUT_MIN }
            if (c === loin) return c to null
            val raison = if (prix(c) < prix(loin) && Reliability.prixRecent(loin.official, now)) {
                String.format(Locale.FRANCE, "Choisie pour son prix : %.3f € le litre, contre %.3f € au km %d.", prix(c), prix(loin), loin.kmAlong.toInt())
            } else "Choisie parce qu'elle rallonge moins le trajet que les suivantes."
            return c to raison
        }

        var pos = 0.0
        var range = startRangeKm
        var guard = 0
        while (totalKm - pos > range - marginKm && guard++ < 60) {
            val limit = pos + range - marginKm
            // Au départ, une station toute proche compte aussi.
            val apres = if (stops.isEmpty()) -1.0 else pos + 1.0
            val devant = usable.filter { it.kmAlong > apres }
            val reachable = devant.filter { it.kmAlong + it.extraKm / 2 <= limit }
            if (reachable.isEmpty()) {
                // Rien avant la réserve : on prend la première station joignable en l'entamant.
                val proche = devant.filter { it.kmAlong + it.extraKm / 2 <= pos + range }
                    .sortedWith(compareBy({ preferer(it) }, { it.kmAlong })).firstOrNull()
                if (proche != null) {
                    warnings += "Vous entamerez votre réserve avant l'arrêt au km ${proche.kmAlong.toInt()}."
                    stops += PlannedStop(proche, null, range - (proche.kmAlong - pos) - proche.extraKm / 2)
                    pos = proche.kmAlong
                    range = fullRangeKm - proche.extraKm / 2
                    continue
                }
                val panne = pos + range
                if (panne >= totalKm) {
                    warnings += "Vous entamerez votre réserve avant l'arrivée."
                    break
                }
                // Aucune station à portée : on continue à l'essence jusqu'à la prochaine.
                val premiere = devant.firstOrNull { totalKm - it.kmAlong >= FIN_KM }
                if (premiere == null) {
                    warnings += "Pas de station GPL utile après le km ${pos.toInt()} : les ${(totalKm - panne).toInt()} derniers km se feront à l'essence."
                    break
                }
                val suivante = devant.filter { it.kmAlong <= premiere.kmAlong + 40 && totalKm - it.kmAlong >= FIN_KM }
                    .sortedWith(compareBy({ preferer(it) }, { it.kmAlong })).first()
                val essence = (suivante.kmAlong + suivante.extraKm / 2 - panne).coerceAtLeast(1.0)
                warnings += "Pas de station GPL à votre portée avant le km ${suivante.kmAlong.toInt()} : comptez environ ${essence.roundToInt()} km à l'essence."
                stops += PlannedStop(suivante, null, 0.0, essenceKm = essence)
                pos = suivante.kmAlong
                range = fullRangeKm - suivante.extraKm / 2
                continue
            }
            val meilleur = reachable.minOf(preferer)
            val (chosen, raison) = choisir(reachable.filter { preferer(it) == meilleur })
            val backup = reachable.filter { it !== chosen && it.kmAlong <= chosen.kmAlong }
                .sortedWith(compareBy({ preferer(it) }, { -it.kmAlong })).firstOrNull()
            if (chosen.score < Reliability.ACCEPTABLE) {
                warnings += "Arrêt à ${chosen.kmAlong.toInt()} km du départ : aucune station fiable sur cette portion, appelez-la avant."
            }
            val left = range - (chosen.kmAlong - pos) - chosen.extraKm / 2
            stops += PlannedStop(chosen, backup, left, raison)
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
        if (stop.raison != null) return stop.raison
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
