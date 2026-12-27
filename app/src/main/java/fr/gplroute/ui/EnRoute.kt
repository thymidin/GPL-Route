package fr.gplroute.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import fr.gplroute.R
import fr.gplroute.model.Guidage
import fr.gplroute.model.PointGuidage
import fr.gplroute.model.TypeEtape
import kotlin.math.roundToInt

/** Trajet en cours : une étape à la fois, de station en station jusqu'à l'arrivée. */
@Composable
fun EnRouteScreen(vm: MainViewModel, g: Guidage) {
    val ctx = LocalContext.current
    val appli = LocalAppliNav.current
    val a = g.actuelle
    val s = g.suivante
    var panne by rememberSaveable(g.index, a.cle) { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(C.fond)) {
        Row(
            Modifier.fillMaxWidth().background(C.panneau).statusBarsPadding().padding(start = 4.dp, end = 14.dp, top = 8.dp, bottom = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            GlyphButton(R.drawable.ic_back, "Retour", Color.White) { vm.ecran = Ecran.ACCUEIL }
            Row(
                Modifier.weight(1f).border(2.dp, Color.White, RoundedCornerShape(10.dp)).padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(a.lieu, style = Type.panneau, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text("${a.km.roundToInt()}", style = Type.panneau, color = Color.White)
            }
        }

        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    when (a.type) {
                        TypeEtape.STATION -> "Prochain plein : ${a.nom}"
                        TypeEtape.PASSAGE -> "Passage par ${a.nom}"
                        TypeEtape.ARRIVEE -> "Dernière étape : l'arrivée"
                    },
                    style = Type.titre, color = C.encre,
                )
                val reste = g.resteA(a).roundToInt()
                Text(
                    listOfNotNull(a.prix, if (reste > 0) "il vous restera environ $reste\u00A0km de GPL en arrivant" else "vous roulerez à l'essence avant d'arriver")
                        .joinToString(", ").replaceFirstChar { it.uppercase() } + ".",
                    style = Type.corps, color = C.discret,
                )
                a.horaires?.let { Text(it, style = Type.petit, color = if (a.fermee) C.rouge else C.encre) }
            }

            if (panne) {
                Secours(g, onChoix = { panne = false; vm.remplacer(ctx, it) }, onIgnorer = { panne = false; vm.ignorer(ctx) }, onAnnuler = { panne = false })
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (s != null) {
                        BoutonPrincipal(
                            if (a.type == TypeEtape.STATION) "Plein fait, vers ${s.lieu}" else "Continuer vers ${s.lieu}",
                            Modifier.fillMaxWidth(), R.drawable.ic_navigate,
                        ) { vm.etapeSuivante(ctx) }
                    } else {
                        BoutonPrincipal("Je suis arrivé", Modifier.fillMaxWidth(), R.drawable.ic_check) { vm.terminer(ctx, arrive = true) }
                    }
                    ChoixAppli(Modifier.padding(top = 6.dp)) { vm.updateForm(vm.form.copy(appli = it)) }
                    BoutonSecondaire("Relancer ${appli.nom} vers ${a.lieu}", Modifier.fillMaxWidth(), R.drawable.ic_navigate) {
                        Links.naviguer(ctx, appli, a.lat, a.lon)
                    }
                    if (a.type == TypeEtape.STATION) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            a.tel?.let { t -> BoutonSecondaire("Appeler", Modifier.weight(1f), R.drawable.ic_phone) { Links.dial(ctx, t) } }
                            BoutonSecondaire("Pas de GPL ici", Modifier.weight(1f), R.drawable.ic_warning) { panne = true }
                        }
                    }
                }
            }

            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.surface).padding(vertical = 6.dp)) {
                g.etapes.forEachIndexed { i, e -> LigneEtape(e, faite = i < g.index, enCours = i == g.index) }
            }
            Text(
                "Arrêter ce trajet", style = Type.nom, color = C.rouge,
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { vm.terminer(ctx, arrive = false) }.padding(10.dp),
            )
            Spacer(Modifier.navigationBarsPadding())
        }
    }
}

@Composable
private fun LigneEtape(e: PointGuidage, faite: Boolean, enCours: Boolean) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(26.dp).clip(CircleShape).background(if (faite) C.vert else if (enCours) C.jaune else C.trait),
            contentAlignment = Alignment.Center,
        ) {
            if (faite) Glyph(R.drawable.ic_check, C.surface, 17.dp)
            else if (enCours) Glyph(R.drawable.ic_navigate, C.surJaune, 15.dp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(e.lieu, style = Type.nom, color = if (faite) C.discret else C.encre)
            Text(
                when (e.type) {
                    TypeEtape.STATION -> "Plein, ${e.nom}"
                    TypeEtape.PASSAGE -> "Passage"
                    TypeEtape.ARRIVEE -> "Arrivée"
                },
                style = Type.petit, color = C.discret,
            )
        }
        Text("km ${e.km.roundToInt()}", style = Type.petit, color = C.discret)
    }
}

/** Pompe en panne ou station fermée : les stations encore à portée. */
@Composable
private fun Secours(g: Guidage, onChoix: (PointGuidage) -> Unit, onIgnorer: () -> Unit, onAnnuler: () -> Unit) {
    val portee = g.secours()
    val choix = portee.ifEmpty { g.secoursEssence() }
    val a = g.actuelle
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(if (choix.isEmpty()) "Plus de station GPL ensuite" else if (portee.isEmpty()) "Prochaines stations, en roulant à l'essence" else "Où aller à la place ?", style = Type.titre, color = C.encre)
        if (choix.isNotEmpty()) {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(C.surface)) {
                choix.forEachIndexed { i, p ->
                    if (i > 0) HorizontalDivider(color = C.trait, modifier = Modifier.padding(start = 16.dp))
                    Row(
                        Modifier.fillMaxWidth().clickable(role = Role.Button) { onChoix(p) }.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(p.nom, style = Type.nom, color = C.encre)
                            Text("${p.lieu}, ${(p.km - a.km).coerceAtLeast(0.0).roundToInt()} km plus loin", style = Type.petit, color = C.discret)
                            p.horaires?.let { Text(it, style = Type.petit, color = if (p.fermee) C.rouge else C.discret) }
                        }
                        p.prix?.let { Text(it, style = Type.prix, color = C.encre) }
                    }
                }
            }
        } else {
            Text("Continuez à l'essence jusqu'à l'arrivée.", style = Type.corps, color = C.discret)
        }
        g.suivante?.let { BoutonSecondaire("Continuer sans plein vers ${it.lieu}", Modifier.fillMaxWidth(), R.drawable.ic_navigate, onIgnorer) }
        BoutonSecondaire("Annuler", Modifier.fillMaxWidth(), onClick = onAnnuler)
        Spacer(Modifier.height(2.dp))
    }
}
