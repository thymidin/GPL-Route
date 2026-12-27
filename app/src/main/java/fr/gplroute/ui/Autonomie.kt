package fr.gplroute.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import fr.gplroute.model.Params
import fr.gplroute.model.PlanResult
import kotlin.math.roundToInt

/** Autonomie GPL (km) à un endroit du trajet. */
data class PointAutonomie(val km: Double, val autonomie: Double)

/** Profil en dents de scie : descend en roulant, remonte à chaque plein. */
fun profilAutonomie(r: PlanResult, p: Params): List<PointAutonomie> {
    val pts = ArrayList<PointAutonomie>()
    var km = 0.0
    var a = p.startRangeKm
    pts += PointAutonomie(0.0, a)
    for (s in r.stops) {
        if (s.essenceKm > 0) pts += PointAutonomie((km + a).coerceAtMost(s.station.kmAlong), 0.0)
        pts += PointAutonomie(s.station.kmAlong, s.rangeLeftOnArrivalKm.coerceAtLeast(0.0))
        km = s.station.kmAlong
        a = p.fullRangeKm - s.station.extraKm / 2
        pts += PointAutonomie(km, a)
    }
    val reste = r.totalKm - km
    if (a < reste) pts += PointAutonomie(km + a, 0.0)
    pts += PointAutonomie(r.totalKm, (a - reste).coerceAtLeast(0.0))
    return pts
}

/** L'autonomie tout au long du trajet, avec les arrêts et les stations croisées. */
@Composable
fun GrapheAutonomie(r: PlanResult, p: Params, modifier: Modifier = Modifier) {
    val c = C
    val mesure = rememberTextMeasurer()
    val profil = remember(r, p) { profilAutonomie(r, p) }
    val petit = Type.petit
    val numero = Type.panneau.copy(fontSize = Type.corps.fontSize, lineHeight = Type.corps.fontSize)
    val fin = profil.last().autonomie.roundToInt()

    Canvas(
        modifier.fillMaxWidth().height(148.dp).semantics {
            contentDescription = "Autonomie GPL sur le trajet : ${p.startRangeKm.roundToInt()} km au départ, $fin km à l'arrivée"
        }
    ) {
        val haut = 24.dp.toPx()
        val bas = size.height - 30.dp.toPx()
        val total = r.totalKm.coerceAtLeast(1.0)
        val maxi = maxOf(p.fullRangeKm, p.startRangeKm, 1.0)
        val bord = 2.dp.toPx()
        fun x(km: Double) = bord + (km / total).toFloat().coerceIn(0f, 1f) * (size.width - 2 * bord)
        fun y(a: Double) = bas - (a / maxi).toFloat().coerceIn(0f, 1f) * (bas - haut)

        // Aire et courbe
        val courbe = Path()
        profil.forEachIndexed { i, pt -> if (i == 0) courbe.moveTo(x(pt.km), y(pt.autonomie)) else courbe.lineTo(x(pt.km), y(pt.autonomie)) }
        val aire = Path().apply {
            addPath(courbe)
            lineTo(x(total), bas)
            lineTo(x(0.0), bas)
            close()
        }
        drawPath(aire, c.bleu.copy(alpha = 0.13f))

        // Seuil de réserve
        val yr = y(p.marginKm)
        drawLine(
            c.orange, Offset(0f, yr), Offset(size.width, yr), 1.5.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 4.dp.toPx())),
        )
        drawPath(courbe, c.bleu, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))

        // La route, et les stations qu'elle croise
        drawLine(c.discret, Offset(0f, bas), Offset(size.width, bas), 2.dp.toPx())
        val arrets = r.stops.map { it.station.cle }
        r.stations.filter { it.official != null && !it.official.gplRupture && it.cle !in arrets }.forEach {
            drawCircle(c.surface, 5.dp.toPx(), Offset(x(it.kmAlong), bas))
            drawCircle(c.vert, 3.5.dp.toPx(), Offset(x(it.kmAlong), bas))
        }

        // Arrêts
        r.stops.forEachIndexed { i, s ->
            val px = x(s.station.kmAlong)
            val rayon = 11.dp.toPx()
            val cx = px.coerceIn(rayon, size.width - rayon)
            drawCircle(c.surface, rayon + 2.dp.toPx(), Offset(cx, bas))
            drawCircle(c.jaune, rayon, Offset(cx, bas))
            val t = mesure.measure("${i + 1}", numero.copy(color = c.surJaune))
            drawText(t, topLeft = Offset(cx - t.size.width / 2f, bas - t.size.height / 2f))
        }

        // Repères écrits
        fun ecrire(texte: String, px: Float, py: Float, couleur: Color, aDroite: Boolean = false) {
            val t = mesure.measure(texte, petit.copy(color = couleur))
            val gx = if (aDroite) px - t.size.width else px
            drawText(t, topLeft = Offset(gx.coerceIn(0f, (size.width - t.size.width).coerceAtLeast(0f)), py))
        }
        val ligne = 19.dp.toPx()
        ecrire("${p.startRangeKm.roundToInt()} km", 0f, y(p.startRangeKm) - ligne - 4.dp.toPx(), c.encre)
        // La courbe descend vers la droite : on se cale sur sa hauteur au bord gauche du texte.
        val dernier = profil.last()
        val avant = profil[profil.size - 2]
        val kmGauche = (total - 52.dp.toPx() / size.width * total).coerceAtLeast(avant.km)
        val pente = if (total > avant.km) (avant.autonomie - dernier.autonomie) / (total - avant.km) else 0.0
        ecrire("$fin km", size.width, y(dernier.autonomie + pente * (total - kmGauche)) - ligne - 3.dp.toPx(), c.encre, aDroite = true)
        if (dernier.autonomie > p.marginKm * 1.6 || r.stops.isEmpty()) {
            ecrire("réserve", size.width - 4.dp.toPx(), yr - ligne - 1.dp.toPx(), c.orange, aDroite = true)
        }
        ecrire("Départ", 0f, bas + 10.dp.toPx(), c.discret)
        ecrire("Arrivée", size.width, bas + 10.dp.toPx(), c.discret, aDroite = true)
    }
}
