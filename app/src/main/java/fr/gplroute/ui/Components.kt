package fr.gplroute.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import fr.gplroute.R
import fr.gplroute.model.Guidage
import kotlin.math.roundToInt

@Composable
fun Glyph(@DrawableRes id: Int, tint: Color, size: Dp = 22.dp, description: String? = null) {
    Icon(painterResource(id), contentDescription = description, tint = tint, modifier = Modifier.size(size))
}

/** Bouton rond avec une zone de toucher de 48 dp. */
@Composable
fun GlyphButton(@DrawableRes id: Int, description: String, tint: Color, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Glyph(id, tint, description = description) }
}

private val FormeBouton = RoundedCornerShape(10.dp)

@Composable
fun BoutonPrincipal(texte: String, modifier: Modifier = Modifier, @DrawableRes icone: Int? = null, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        shape = FormeBouton,
        colors = ButtonDefaults.buttonColors(containerColor = C.jaune, contentColor = C.surJaune),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
        modifier = modifier.heightIn(min = 52.dp),
    ) {
        if (icone != null) {
            Glyph(icone, C.surJaune, 20.dp)
            Spacer(Modifier.width(8.dp))
        }
        Text(texte, style = Type.bouton, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun BoutonSecondaire(texte: String, modifier: Modifier = Modifier, @DrawableRes icone: Int? = null, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        shape = FormeBouton,
        border = BorderStroke(1.5.dp, C.trait),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = C.bleu),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
        modifier = modifier.heightIn(min = 48.dp),
    ) {
        if (icone != null) {
            Glyph(icone, C.bleu, 18.dp)
            Spacer(Modifier.width(7.dp))
        }
        Text(texte, style = Type.bouton.copy(fontSize = Type.corps.fontSize), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Choix unique parmi quelques valeurs. */
@Composable
fun <T> Choix(options: List<Pair<T, String>>, choisi: T?, modifier: Modifier = Modifier, onChoix: (T) -> Unit) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(C.creux).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        options.forEach { (valeur, texte) ->
            val actif = valeur == choisi
            Box(
                Modifier.weight(1f).height(42.dp).clip(RoundedCornerShape(8.dp))
                    .background(if (actif) C.panneau else Color.Transparent)
                    .selectable(selected = actif, role = Role.RadioButton) { onChoix(valeur) },
                contentAlignment = Alignment.Center,
            ) {
                Text(texte, style = Type.nom.copy(fontSize = Type.corps.fontSize), color = if (actif) Color.White else C.encre, maxLines = 1)
            }
        }
    }
}

/** Message d'avertissement ou d'erreur. */
@Composable
fun Avis(texte: String, couleur: Color, modifier: Modifier = Modifier) {
    val lignes = texte.trim().split("\n", limit = 2)
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(couleur.copy(alpha = 0.11f)).padding(12.dp),
    ) {
        Glyph(R.drawable.ic_warning, couleur, 20.dp)
        Spacer(Modifier.width(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(lignes[0], style = Type.corps, color = C.encre)
            if (lignes.size > 1) Text(lignes[1], style = Type.petit, color = C.discret)
        }
    }
}

/**
 * Jauge GPL à régler comme celle de la voiture, de vide à plein.
 * Les barrettes sous [reserve] sont orange, comme le dernier voyant d'un commutateur GPL.
 */
@Composable
fun JaugeGpl(niveau: Float, reserve: Float, modifier: Modifier = Modifier, onChange: (Float) -> Unit) {
    val change by rememberUpdatedState(onChange)
    val remplie = C.bleu
    val vide = C.trait
    val basse = C.orange
    val curseur = C.encre
    // Pas de 1/24, la largeur d'une barrette.
    fun versNiveau(x: Float, largeur: Int): Float =
        ((x / largeur.coerceAtLeast(1)).coerceIn(0f, 1f) * 24).roundToInt() / 24f

    Canvas(
        modifier.fillMaxWidth().height(56.dp)
            .semantics {
                contentDescription = "Niveau de la jauge GPL"
                progressBarRangeInfo = ProgressBarRangeInfo(niveau, 0f..1f)
                setProgress { cible -> change(cible.coerceIn(0f, 1f)); true }
            }
            .pointerInput(Unit) { detectTapGestures { change(versNiveau(it.x, size.width)) } }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { ev, _ ->
                    ev.consume()
                    change(versNiveau(ev.position.x, size.width))
                }
            }
    ) {
        val n = 24
        val ecart = 3.dp.toPx()
        val l = (size.width - ecart * (n - 1)) / n
        val haut = 8.dp.toPx()
        val h = size.height - 2 * haut
        val part = niveau.coerceIn(0f, 1f)
        val partReserve = reserve.coerceIn(0f, 1f)
        for (i in 0 until n) {
            val milieu = (i + 0.5f) / n
            drawRoundRect(
                color = if (milieu > part) vide else if (milieu <= partReserve) basse else remplie,
                topLeft = Offset(i * (l + ecart), haut),
                size = Size(l, h),
                cornerRadius = CornerRadius(2.dp.toPx()),
            )
        }
        val lc = 5.dp.toPx()
        drawRoundRect(
            color = curseur,
            topLeft = Offset((part * size.width - lc / 2).coerceIn(0f, size.width - lc), 0f),
            size = Size(lc, size.height),
            cornerRadius = CornerRadius(lc / 2),
        )
    }
}

/** Numéro d'arrêt : pastille jaune, identique sur la carte, le panneau et la feuille de route. */
@Composable
fun Pastille(numero: Int, taille: Dp = 26.dp) {
    Box(Modifier.size(taille).clip(CircleShape).background(C.jaune), contentAlignment = Alignment.Center) {
        Text("$numero", style = Type.panneau.copy(fontSize = Type.corps.fontSize, lineHeight = Type.corps.fontSize), color = C.surJaune)
    }
}

/** Rappel du trajet commencé, à toucher pour y revenir. */
@Composable
fun TrajetEnCours(g: Guidage, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.jaune)
            .clickable(role = Role.Button, onClick = onClick).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text("Trajet en cours", style = Type.nom, color = C.surJaune)
            Text("Prochaine étape : ${g.actuelle.lieu}", style = Type.petit, color = C.surJaune)
        }
        Glyph(R.drawable.ic_open, C.surJaune)
    }
}

/** Choix de l'appli de navigation, parmi celles qui sont installées. */
@Composable
fun ChoixAppli(modifier: Modifier = Modifier, onChoix: (AppliNav) -> Unit) {
    val applis = LocalApplis.current
    if (applis.size > 1) Choix(applis.map { it to it.court }, LocalAppliNav.current, modifier, onChoix)
    else if (applis.isEmpty()) Text(
        "Installez Waze, Google Maps ou Kite pour être guidé.", style = Type.petit, color = C.rouge, modifier = modifier,
    )
}
