package fr.gplroute.model

import fr.gplroute.domain.Ouverture
import java.time.LocalDateTime

data class LatLon(val lat: Double, val lon: Double)

data class DayHours(val closed: Boolean, val ranges: List<Pair<String, String>>)

/** Point de vente issu du flux officiel prix-carburants (seules les stations GPL sont conservées). */
data class Station(
    val id: String,
    val lat: Double,
    val lon: Double,
    val cp: String,
    val ville: String,
    val adresse: String,
    val autoroute: Boolean,
    val gplPrice: Double?,
    val gplUpdated: LocalDateTime?,
    val gplRupture: Boolean,
    val automate24: Boolean,
    /** Clé : 1 = lundi … 7 = dimanche */
    val hours: Map<Int, DayHours>,
    val services: List<String>,
)

/** Station GPL issue d'OpenStreetMap (amenity=fuel + fuel:lpg=yes). */
data class OsmStation(
    val lat: Double,
    val lon: Double,
    val name: String?,
    val brand: String?,
    val phone: String?,
    val openingHours: String?,
)

data class Route(
    val points: List<LatLon>,
    val distanceKm: Double,
    val durationMin: Double,
    val provider: String,
    val nom: String = "Le plus rapide",
    /** Ville de passage imposée, s'il y en a une */
    val etape: Etape? = null,
    val sansAutoroute: Boolean = false,
)

/** Lieu par lequel le trajet doit passer. */
data class Etape(val nom: String, val point: LatLon)

data class RouteStation(
    val lat: Double,
    val lon: Double,
    val official: Station?,
    val osm: OsmStation?,
    /** Position le long du trajet, en km depuis le départ */
    val kmAlong: Double,
    /** Distance à vol d'oiseau entre la station et la route, en km */
    val crowKm: Double,
    /** Allongement du trajet pour passer par la station (aller + retour sur la route) */
    val extraKm: Double,
    val extraMin: Double,
    /** true si l'allongement n'a pas pu être calculé et a été estimé */
    val estimated: Boolean,
    val score: Int,
    /** Heure de passage estimée, et état de la station à ce moment-là */
    val passage: LocalDateTime? = null,
    val auPassage: Ouverture? = null,
    /** Retirée de la liste par le filtre d'horaires */
    val masquee: Boolean = false,
) {
    val title: String
        get() = osm?.brand?.takeIf { it.isNotBlank() }
            ?: osm?.name?.takeIf { it.isNotBlank() }
            ?: official?.let { "Station GPL – ${it.ville}" }
            ?: "Station GPL"

    val phone: String?
        get() = osm?.phone?.split(";")?.firstOrNull()?.trim()?.takeIf { it.isNotBlank() }
}

data class PlannedStop(
    val station: RouteStation,
    /** Station fiable plus tôt sur le trajet, en cas de problème */
    val backup: RouteStation?,
    /** Autonomie GPL estimée restante à l'arrivée à la station */
    val rangeLeftOnArrivalKm: Double,
    /** Pourquoi s'arrêter ici alors qu'il reste beaucoup de GPL */
    val raison: String? = null,
    /** Km à rouler à l'essence avant d'atteindre la station (0 = atteinte au GPL) */
    val essenceKm: Double = 0.0,
)

data class PlanResult(
    val route: Route,
    val totalKm: Double,
    val displayPoints: List<LatLon>,
    val origin: LatLon,
    val destination: LatLon,
    val stations: List<RouteStation>,
    val stops: List<PlannedStop>,
    val warnings: List<String>,
    val feedDownloadedAt: Long,
    /** Position de la ville de passage, en km depuis le départ */
    val kmEtape: Double = 0.0,
)

data class Params(
    val fullRangeKm: Double,
    val startRangeKm: Double,
    val marginKm: Double,
    /** Allongement maximal accepté, en minutes */
    val maxDetourMin: Double,
    /** Afficher aussi les stations connues d'OpenStreetMap seulement, sans prix officiel */
    val sansPrix: Boolean = false,
    val filtre: FiltreHoraire = FiltreHoraire.TOUTES,
    /** Heure de départ : maintenant, ou l'heure choisie */
    val depart: LocalDateTime = LocalDateTime.now(),
)

/** Quelles stations proposer selon leurs horaires. */
enum class FiltreHoraire { TOUTES, MAINTENANT, HEURE }
