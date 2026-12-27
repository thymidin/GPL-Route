package fr.gplroute.domain

import fr.gplroute.model.DayHours
import fr.gplroute.model.OsmStation
import fr.gplroute.model.Station
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** État d'une station à un moment donné. */
enum class Etat {
    OUVERTE,
    /** Guichet fermé, mais automate 24h/24 déclaré : rien ne garantit qu'il serve du GPL. */
    AUTOMATE,
    FERMEE,
    INCONNU,
}

data class Ouverture(val etat: Etat, val texte: String)

/**
 * Les horaires officiels sont ceux du guichet, déclarés par la station, sans les jours fériés.
 */
object Horaires {
    private data class Plage(val debut: LocalDateTime, val fin: LocalDateTime)

    fun a(st: Station?, osm: OsmStation?, t: LocalDateTime): Ouverture {
        if (st == null || st.hours.isEmpty() || st.hours.values.none { !it.closed && it.ranges.isNotEmpty() }) {
            // Fermée 7 jours sur 7 dans le fichier officiel veut dire « non renseigné » : la station vend bien du GPL.
            if (osm?.openingHours?.trim() == "24/7") return Ouverture(Etat.OUVERTE, "Ouverte 24h/24")
            if (st?.automate24 == true) return Ouverture(Etat.AUTOMATE, "Automate 24h/24, GPL à vérifier")
            return Ouverture(Etat.INCONNU, "Horaires inconnus")
        }
        val plages = (-1L..7L).flatMap { plages(st.hours, t.toLocalDate().plusDays(it)) }.sortedBy { it.debut }
        val enCours = plages.filter { !t.isBefore(it.debut) && t.isBefore(it.fin) }
        if (enCours.isNotEmpty()) {
            // Des plages qui se suivent (minuit) comptent comme une seule.
            var fin = enCours.maxOf { it.fin }
            for (p in plages) if (!p.debut.isAfter(fin.plusMinutes(1)) && p.fin.isAfter(fin)) fin = p.fin
            val texte = if (fin.isAfter(t.plusHours(24))) "Ouverte 24h/24" else "Ouverte jusqu'à ${heure(fin)}"
            return Ouverture(Etat.OUVERTE, texte)
        }
        val suite = plages.firstOrNull { it.debut.isAfter(t) }?.let { ", ouvre ${quand(it.debut, t)}" } ?: ""
        if (st.automate24) return Ouverture(Etat.AUTOMATE, "Guichet fermé$suite. Automate 24h/24, GPL à vérifier")
        // Le jour demandé n'est pas renseigné : on ne peut pas conclure.
        val jour = st.hours[t.dayOfWeek.value]
        if (jour == null || (!jour.closed && jour.ranges.isEmpty())) return Ouverture(Etat.INCONNU, "Horaires inconnus ce jour-là")
        return Ouverture(Etat.FERMEE, "Fermée$suite")
    }

    private fun plages(h: Map<Int, DayHours>, d: LocalDate): List<Plage> {
        val j = h[d.dayOfWeek.value] ?: return emptyList()
        if (j.closed) return emptyList()
        return j.ranges.mapNotNull { (o, f) ->
            val a = minutes(o) ?: return@mapNotNull null
            val b = minutes(f) ?: return@mapNotNull null
            val debut = d.atStartOfDay().plusMinutes(a.toLong())
            // Fermeture avant ou à l'heure d'ouverture : la plage passe minuit.
            val fin = d.atStartOfDay().plusMinutes((if (b <= a) b + 24 * 60 else b).toLong())
            Plage(debut, if (b == 23 * 60 + 59) fin.plusMinutes(1) else fin)
        }
    }

    private fun minutes(s: String): Int? {
        val p = s.split(":", ".", "h")
        val h = p.getOrNull(0)?.trim()?.toIntOrNull() ?: return null
        val m = p.getOrNull(1)?.trim()?.toIntOrNull() ?: 0
        return if (h in 0..24 && m in 0..59) h * 60 + m else null
    }

    private val HM = DateTimeFormatter.ofPattern("H'h'mm", Locale.FRANCE)

    fun heure(t: LocalDateTime): String = t.format(HM).removeSuffix("00").let { if (it == "0h") "minuit" else it }

    /** « à 7h », « demain à 7h », « lundi à 7h ». */
    fun quand(t: LocalDateTime, repere: LocalDateTime): String {
        val jours = java.time.Duration.between(repere.toLocalDate().atTime(LocalTime.MIN), t.toLocalDate().atTime(LocalTime.MIN)).toDays()
        val jour = when (jours) {
            0L -> ""
            1L -> if (repere.toLocalDate() == LocalDate.now()) "demain " else "le lendemain "
            else -> t.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.FRANCE) + " "
        }
        return "${jour}à ${heure(t)}"
    }
}
