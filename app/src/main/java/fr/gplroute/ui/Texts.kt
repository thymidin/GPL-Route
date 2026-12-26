package fr.gplroute.ui

import fr.gplroute.model.RouteStation
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Locale
import kotlin.math.roundToInt

private val PETITS_MOTS = setOf("de", "du", "des", "la", "le", "les", "sur", "sous", "en", "et", "aux", "au", "lès", "d", "l")

/** « AIX-EN-PROVENCE » → « Aix-en-Provence » (le flux officiel mélange les casses). */
fun nomPropre(brut: String): String {
    val out = StringBuilder()
    val mot = StringBuilder()
    fun vider() {
        if (mot.isEmpty()) return
        val m = mot.toString().lowercase(Locale.FRANCE)
        out.append(if (out.isNotEmpty() && m in PETITS_MOTS) m else m.replaceFirstChar { it.titlecase(Locale.FRANCE) })
        mot.clear()
    }
    for (c in brut.trim()) {
        if (c.isLetterOrDigit()) mot.append(c) else { vider(); out.append(c) }
    }
    vider()
    return out.toString()
}

private val CODE_POSTAL = Regex("""\b\d{5}\s+(.+)$""")

/** Nom de commune à partir d'une adresse : « 12 Rue de la République 69002 Lyon » → « Lyon ». */
fun communeDe(adresse: String): String {
    val a = adresse.trim()
    if (a.equals(MY_POSITION, true)) return MY_POSITION
    CODE_POSTAL.find(a)?.let { return nomPropre(it.groupValues[1]) }
    return nomPropre(a.substringAfterLast(','))
}

val RouteStation.nom: String
    get() = osm?.brand?.takeIf { it.isNotBlank() } ?: osm?.name?.takeIf { it.isNotBlank() } ?: "Station GPL"

val RouteStation.commune: String
    get() = official?.ville?.takeIf { it.isNotBlank() }?.let { nomPropre(it) } ?: ""

/** Libellé court pour le panneau : la commune si on la connaît, sinon l'enseigne. */
val RouteStation.lieu: String get() = commune.ifBlank { nom }

val RouteStation.prix: String?
    get() = official?.gplPrice?.let { String.format(Locale.FRANCE, "%.3f €", it) }

val RouteStation.detour: String
    get() {
        if (estimated) return "détour non calculé"
        val min = extraMin.roundToInt()
        if (min < 1) return "sans détour"
        return "+$min min" + if (extraKm >= 0.95) " et ${extraKm.roundToInt()} km" else ""
    }

val RouteStation.cle: String get() = official?.id ?: "osm-$lat-$lon"

fun duree(minutes: Double): String {
    val m = minutes.roundToInt()
    return if (m < 60) "$m min" else String.format(Locale.FRANCE, "%d h %02d", m / 60, m % 60)
}

fun horairesDuJour(rs: RouteStation): String {
    val st = rs.official ?: return rs.osm?.openingHours?.let { "Horaires : $it" } ?: "Horaires inconnus"
    if (st.automate24) return "Ouverte 24h/24, paiement par carte"
    val jour = st.hours[LocalDate.now().dayOfWeek.value] ?: return "Horaires non communiqués"
    if (jour.closed) return "Fermée aujourd'hui"
    if (jour.ranges.isEmpty()) return "Horaires du jour non communiqués"
    return "Ouverte aujourd'hui de " + jour.ranges.joinToString(" et de ") { "${it.first} à ${it.second}" }
}

fun ilYa(t: LocalDateTime): String {
    val h = Duration.between(t, LocalDateTime.now()).toHours()
    return when {
        h < 1 -> "il y a moins d'une heure"
        h < 24 -> "il y a $h h"
        h < 48 -> "hier"
        else -> "il y a ${h / 24} jours"
    }
}

fun ilYa(millis: Long): String {
    val min = (System.currentTimeMillis() - millis) / 60000
    return when {
        min < 2 -> "à l'instant"
        min < 60 -> "il y a $min min"
        min < 48 * 60 -> "il y a ${min / 60} h"
        else -> "il y a ${min / 1440} jours"
    }
}
