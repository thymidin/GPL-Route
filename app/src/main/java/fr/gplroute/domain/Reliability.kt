package fr.gplroute.domain

import fr.gplroute.model.OsmStation
import fr.gplroute.model.Station
import java.time.Duration
import java.time.LocalDateTime

/**
 * Indice de fiabilité (0–100) :
 * - fraîcheur du prix GPL déclaré à l'État (jusqu'à 55 pts) — le meilleur signe que la station en vend encore ;
 * - présence dans OpenStreetMap comme station GPL (25 pts) ;
 * - automate 24h/24 (10 pts), prix déclaré (10 pts) ;
 * - rupture GPL déclarée → 0 ; prix de plus de 90 jours → jamais mieux que « peu fiable ».
 */
object Reliability {
    const val RELIABLE = 70
    const val ACCEPTABLE = 40

    private const val PRIX_VIEUX_JOURS = 90
    private const val PRIX_RECENT_JOURS = 30

    /** Prix assez récent pour servir de comparaison. */
    fun prixRecent(st: Station?, now: LocalDateTime): Boolean =
        st?.gplPrice != null && !st.gplRupture && st.gplUpdated?.isAfter(now.minusDays(PRIX_RECENT_JOURS.toLong())) == true

    fun score(st: Station?, osm: OsmStation?, now: LocalDateTime): Int {
        if (st == null) return if (osm != null) 15 else 0
        if (st.gplRupture) return 0
        var s = 0
        val days = st.gplUpdated?.let { Duration.between(it, now).toHours() / 24.0 }
        s += when {
            days == null -> 0
            days <= 3 -> 55
            days <= 10 -> 40
            days <= 30 -> 20
            else -> 0
        }
        if (osm != null) s += 25
        if (st.automate24) s += 10
        if (st.gplPrice != null) s += 10
        // Sans nouvelle depuis des mois, rien ne dit que la station vend encore du GPL.
        if (days == null || days > PRIX_VIEUX_JOURS) s = s.coerceAtMost(ACCEPTABLE - 10)
        return s.coerceIn(0, 100)
    }

    fun label(score: Int): String = when {
        score >= RELIABLE -> "Fiable"
        score >= ACCEPTABLE -> "Moyen"
        else -> "Douteux"
    }
}
